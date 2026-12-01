package com.vidflow.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.media.ThumbnailUtils
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import com.vidflow.app.data.local.DownloadDao
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.local.DownloadStatus
import com.vidflow.app.util.BlockedDomains
import com.vidflow.app.util.UrlUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

interface DownloadRepository {
    val allDownloads: Flow<List<DownloadEntity>>
    fun getDownloadById(id: Long): Flow<DownloadEntity?>
    suspend fun enqueueDownload(
        url: String,
        fileName: String? = null,
        cookies: String? = null,
        referer: String? = null,
        userAgent: String? = null
    ): Result<Long>
    suspend fun pauseDownload(id: Long)
    suspend fun resumeDownload(id: Long)
    suspend fun deleteDownload(id: Long, deleteLocalFile: Boolean = true)
    suspend fun renameDownload(id: Long, newName: String): Result<Unit>
    suspend fun updateProgress(id: Long, downloadedBytes: Long, totalBytes: Long)
    suspend fun markCompleted(id: Long, filePath: String, totalBytes: Long)
    suspend fun markFailed(id: Long)
    suspend fun updateThumbnail(id: Long, thumbnailPath: String)
    suspend fun updateStatus(id: Long, status: DownloadStatus)
    suspend fun requeueInterrupted()
    suspend fun clearStoredCookies()
    suspend fun updatePlaybackPosition(id: Long, positionMs: Long, durationMs: Long)
    suspend fun updateDecoderOverride(id: Long, decoderOverride: String?)
}

@Singleton
class DownloadRepositoryImpl @Inject constructor(
    private val downloadDao: DownloadDao,
    @ApplicationContext private val context: Context
) : DownloadRepository {

    private val repoScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override val allDownloads: Flow<List<DownloadEntity>> = downloadDao.getAllDownloads()

    init {
        repoScope.launch {
            requeueInterrupted()
            migrateExistingPrivateDownloadsAndBackfillDurations()
        }
    }

    /**
     * Resolves the shared public `/storage/emulated/0/Download/VidFlow` directory so downloaded videos
     * are directly visible in the phone's Files app, Gallery, and other apps with storage permission.
     * Falls back to app-specific external storage if public storage cannot be written.
     */
    private fun resolvePublicDownloadDir(): File {
        val publicDir = runCatching {
            val baseDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (baseDownloads != null) {
                val vidFlowDir = File(baseDownloads, "VidFlow")
                if (vidFlowDir.exists() || vidFlowDir.mkdirs()) {
                    vidFlowDir
                } else null
            } else null
        }.getOrNull()

        if (publicDir != null && publicDir.canWrite()) {
            return publicDir
        }

        return context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.filesDir
    }

    /**
     * Migrates any previously downloaded videos from hidden app-private `/Android/data/...` storage
     * into public `/storage/emulated/0/Download/VidFlow/`, indexes them in MediaStore, and backfills
     * missing `durationMs` so existing videos show their duration badge and play properly.
     */
    private suspend fun migrateExistingPrivateDownloadsAndBackfillDurations() {
        runCatching {
            val publicDir = resolvePublicDownloadDir()
            val privateDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            val all = downloadDao.getAllDownloads().first()

            for (item in all) {
                if (item.status != DownloadStatus.COMPLETED) continue
                var currentFile = File(item.filePath)
                var migrated = false

                // Migrate from private /Android/data/ folder to public /Download/VidFlow/ folder
                if (privateDir != null &&
                    publicDir.absolutePath != privateDir.absolutePath &&
                    currentFile.exists() &&
                    currentFile.absolutePath.startsWith(privateDir.absolutePath)
                ) {
                    var targetFile = File(publicDir, item.fileName)
                    if (targetFile.exists() && targetFile.absolutePath != currentFile.absolutePath) {
                        val nameNoExt = item.fileName.substringBeforeLast('.', item.fileName)
                        val ext = if (item.fileName.contains('.')) "." + item.fileName.substringAfterLast('.') else ".mp4"
                        targetFile = File(publicDir, "${nameNoExt}_${item.id}$ext")
                    }

                    val moved = runCatching {
                        if (currentFile.renameTo(targetFile)) {
                            true
                        } else {
                            currentFile.copyTo(targetFile, overwrite = true)
                            currentFile.delete()
                            true
                        }
                    }.getOrDefault(false)

                    if (moved && targetFile.exists()) {
                        currentFile = targetFile
                        migrated = true
                        downloadDao.updateFileNameAndPath(item.id, targetFile.name, targetFile.absolutePath)
                    }
                }

                if (currentFile.exists()) {
                    if (migrated) {
                        // Index newly migrated file in Android MediaStore so Gallery and Files app show it
                        runCatching {
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(currentFile.absolutePath),
                                arrayOf(item.mimeType),
                                null
                            )
                        }
                    }

                    // Backfill durationMs if missing
                    if (item.durationMs <= 0L) {
                        val durMs = runCatching {
                            val retriever = MediaMetadataRetriever()
                            try {
                                retriever.setDataSource(currentFile.absolutePath)
                                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                            } finally {
                                runCatching { retriever.release() }
                            }
                        }.getOrDefault(0L)

                        if (durMs > 0L) {
                            downloadDao.updatePlaybackPosition(item.id, item.lastPositionMs, durMs)
                        }
                    }

                    // Backfill missing thumbnail if thumbnailPath is null/blank or the file no longer exists
                    val hasValidThumb = !item.thumbnailPath.isNullOrBlank() && File(item.thumbnailPath).exists() && File(item.thumbnailPath).length() > 0L
                    if (!hasValidThumb) {
                        val generatedThumbPath = extractFallbackThumbnail(currentFile, item.id)
                        if (generatedThumbPath != null) {
                            downloadDao.updateThumbnail(item.id, generatedThumbPath)
                        }
                    }
                }
            }
        }
    }

    override fun getDownloadById(id: Long): Flow<DownloadEntity?> =
        downloadDao.getDownloadById(id)

    override suspend fun enqueueDownload(
        url: String,
        fileName: String?,
        cookies: String?,
        referer: String?,
        userAgent: String?
    ): Result<Long> =
        withContext(Dispatchers.IO) {
            val trimmedUrl = url.trim()
            if (trimmedUrl.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("URL cannot be empty"))
            }

            if (BlockedDomains.isUnsupportedOrDrmUrl(trimmedUrl)) {
                return@withContext Result.failure(SecurityException("This video can't be saved"))
            }

            if (BlockedDomains.isBlocked(trimmedUrl)) {
                val reason = BlockedDomains.getBlockedReason(trimmedUrl)
                    ?: "Downloads from this service are prohibited."
                return@withContext Result.failure(SecurityException(reason))
            }

            if (!UrlUtils.isSafePublicHttpUrl(trimmedUrl)) {
                return@withContext Result.failure(SecurityException("Unsupported or unsafe URL"))
            }

            val fallbackName = deriveFileNameFromUrl(trimmedUrl)
            val rawName = fileName?.takeIf { it.isNotBlank() } ?: fallbackName
            val initialName = UrlUtils.sanitizeFileName(rawName, fallbackName)

            val downloadDir = resolvePublicDownloadDir()

            var resolvedName = initialName
            var destinationFile = File(downloadDir, resolvedName)

            if (destinationFile.exists() || File(destinationFile.absolutePath + ".part").exists()) {
                val nameWithoutExt = initialName.substringBeforeLast('.', initialName)
                val ext = if (initialName.contains('.')) "." + initialName.substringAfterLast('.') else ""
                var counter = 1
                while (true) {
                    val candidateName = "${nameWithoutExt}_$counter$ext"
                    val candidateFile = File(downloadDir, candidateName)
                    if (!candidateFile.exists() && !File(candidateFile.absolutePath + ".part").exists()) {
                        resolvedName = candidateName
                        destinationFile = candidateFile
                        break
                    }
                    counter++
                }
            }

            val canonicalDirPrefix = downloadDir.canonicalFile.path.let {
                if (it.endsWith(File.separator)) it else it + File.separator
            }
            if (!destinationFile.canonicalFile.path.startsWith(canonicalDirPrefix)) {
                return@withContext Result.failure(SecurityException("Invalid destination path"))
            }

            val entity = DownloadEntity(
                url = trimmedUrl,
                fileName = resolvedName,
                filePath = destinationFile.absolutePath,
                mimeType = inferMimeType(resolvedName),
                totalBytes = 0L,
                downloadedBytes = 0L,
                status = DownloadStatus.PENDING,
                createdAt = System.currentTimeMillis(),
                cookies = cookies,
                referer = referer,
                userAgent = userAgent
            )

            val insertedId = downloadDao.insert(entity)
            Result.success(insertedId)
        }

    override suspend fun pauseDownload(id: Long) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, DownloadStatus.PAUSED)
    }

    override suspend fun resumeDownload(id: Long) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, DownloadStatus.DOWNLOADING)
    }

    override suspend fun deleteDownload(id: Long, deleteLocalFile: Boolean): Unit = withContext(Dispatchers.IO) {
        val download = downloadDao.getDownloadByIdDirect(id)
        if (download != null) {
            if (download.filePath.isNotBlank()) {
                runCatching {
                    val partFile = File(download.filePath + ".part")
                    if (partFile.exists()) {
                        partFile.delete()
                    }
                    val hlsCheckpointFile = File(download.filePath + ".part.hls")
                    if (hlsCheckpointFile.exists()) {
                        hlsCheckpointFile.delete()
                    }
                    if (deleteLocalFile) {
                        val file = File(download.filePath)
                        if (file.exists()) {
                            file.delete()
                        }
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(download.filePath),
                            null,
                            null
                        )
                    }
                }
            }
            val thumbPath = download.thumbnailPath
            if (!thumbPath.isNullOrBlank()) {
                runCatching {
                    val thumbFile = File(thumbPath).canonicalFile
                    val filesDirPrefix = context.filesDir.canonicalFile.path.let {
                        if (it.endsWith(File.separator)) it else it + File.separator
                    }
                    if (thumbFile.path.startsWith(filesDirPrefix) && thumbFile.exists()) {
                        thumbFile.delete()
                    }
                }
            }
            downloadDao.delete(download)
        }
    }

    override suspend fun renameDownload(id: Long, newName: String): Result<Unit> = withContext(Dispatchers.IO) {
        val download = downloadDao.getDownloadByIdDirect(id)
            ?: return@withContext Result.failure(NoSuchElementException("Download not found"))

        val sanitized = UrlUtils.sanitizeFileName(newName, "")
        if (sanitized.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid file name"))
        }

        val currentFile = File(download.filePath)
        val originalName = download.fileName.ifBlank { currentFile.name }
        val originalExt = originalName.substringAfterLast('.', "").takeIf {
            originalName.contains('.') && it.isNotBlank() && it.length <= 10
        }
        val finalName = if (!sanitized.contains('.') && !originalExt.isNullOrBlank()) {
            UrlUtils.sanitizeFileName("$sanitized.$originalExt", sanitized)
        } else {
            sanitized
        }

        val parentDir = currentFile.parentFile ?: resolvePublicDownloadDir()
        val newFile = File(parentDir, finalName)

        val parentCanonicalPrefix = parentDir.canonicalFile.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        if (!newFile.canonicalFile.path.startsWith(parentCanonicalPrefix)) {
            return@withContext Result.failure(SecurityException("Invalid file path"))
        }

        if (newFile.exists() && newFile.canonicalFile != currentFile.canonicalFile) {
            return@withContext Result.failure(IllegalStateException("A file with that name already exists"))
        }

        if (currentFile.canonicalFile != newFile.canonicalFile) {
            if (currentFile.exists()) {
                val renamed = currentFile.renameTo(newFile)
                if (!renamed) {
                    return@withContext Result.failure(IOException("Failed to rename file"))
                }
            }
            val partFile = File(download.filePath + ".part")
            val newPartFile = File(newFile.absolutePath + ".part")
            if (partFile.exists()) {
                val partRenamed = partFile.renameTo(newPartFile)
                if (!partRenamed) {
                    if (newFile.exists() && !currentFile.exists()) {
                        newFile.renameTo(currentFile)
                    }
                    return@withContext Result.failure(IOException("Failed to rename file"))
                }
            }
            val hlsCheckpointFile = File(download.filePath + ".part.hls")
            if (hlsCheckpointFile.exists()) {
                val newHlsCheckpointFile = File(newFile.absolutePath + ".part.hls")
                val checkpointRenamed = hlsCheckpointFile.renameTo(newHlsCheckpointFile)
                if (!checkpointRenamed) {
                    if (newPartFile.exists() && !partFile.exists()) {
                        newPartFile.renameTo(partFile)
                    }
                    if (newFile.exists() && !currentFile.exists()) {
                        newFile.renameTo(currentFile)
                    }
                    return@withContext Result.failure(IOException("Failed to rename file"))
                }
            }
        }

        downloadDao.updateFileNameAndPath(id, finalName, newFile.absolutePath)
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(download.filePath, newFile.absolutePath),
                arrayOf(download.mimeType, download.mimeType),
                null
            )
        }
        Result.success(Unit)
    }

    override suspend fun updateProgress(id: Long, downloadedBytes: Long, totalBytes: Long) =
        withContext(Dispatchers.IO) {
            downloadDao.updateProgress(
                id = id,
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                status = DownloadStatus.DOWNLOADING
            )
        }

    override suspend fun markCompleted(id: Long, filePath: String, totalBytes: Long) =
        withContext(Dispatchers.IO) {
            downloadDao.markCompleted(
                id = id,
                filePath = filePath,
                totalBytes = totalBytes,
                completedAt = System.currentTimeMillis()
            )
        }

    override suspend fun markFailed(id: Long) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, DownloadStatus.FAILED)
    }

    override suspend fun updateThumbnail(id: Long, thumbnailPath: String) = withContext(Dispatchers.IO) {
        downloadDao.updateThumbnail(id, thumbnailPath)
    }

    override suspend fun updateStatus(id: Long, status: DownloadStatus) = withContext(Dispatchers.IO) {
        downloadDao.updateStatus(id, status)
    }

    override suspend fun requeueInterrupted() = withContext(Dispatchers.IO) {
        downloadDao.moveStatus(DownloadStatus.DOWNLOADING, DownloadStatus.PENDING)
    }

    override suspend fun clearStoredCookies() = withContext(Dispatchers.IO) {
        downloadDao.clearAllCookies()
    }

    override suspend fun updatePlaybackPosition(id: Long, positionMs: Long, durationMs: Long) =
        withContext(Dispatchers.IO) {
            downloadDao.updatePlaybackPosition(id, positionMs, durationMs)
        }

    override suspend fun updateDecoderOverride(id: Long, decoderOverride: String?) =
        withContext(Dispatchers.IO) {
            downloadDao.updateDecoderOverride(id, decoderOverride)
        }

    companion object {
        private val VALID_EXTENSIONS = setOf(
            "mp4", "mkv", "webm", "avi", "mov", "mp3", "m4a",
            "flv", "3gp", "ts", "wav", "ogg", "m4v", "mpeg", "mpg", "wmv"
        )
    }

    private fun deriveFileNameFromUrl(url: String): String {
        val defaultName = "video_${System.currentTimeMillis()}.mp4"
        return runCatching {
            val uri = runCatching { URI(url) }.getOrNull()
            val path = uri?.path ?: url.substringBefore('?').substringBefore('#')
            val rawSegment = path.substringAfterLast('/').takeIf { it.isNotBlank() }
                ?: return@runCatching defaultName

            val decoded = runCatching {
                URLDecoder.decode(rawSegment, "UTF-8")
            }.getOrDefault(rawSegment)

            val sanitized = UrlUtils.sanitizeFileName(decoded, "")
            if (sanitized.isBlank()) {
                return@runCatching defaultName
            }

            val ext = if (sanitized.contains('.')) {
                sanitized.substringAfterLast('.').lowercase(Locale.ROOT)
            } else {
                ""
            }

            if (ext.isNotBlank() && VALID_EXTENSIONS.contains(ext)) {
                sanitized
            } else {
                UrlUtils.sanitizeFileName("$sanitized.mp4", defaultName)
            }
        }.getOrDefault(defaultName)
    }

    private fun inferMimeType(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            else -> "video/mp4"
        }
    }

    private fun extractFallbackThumbnail(videoFile: File, downloadId: Long): String? {
        val retriever = MediaMetadataRetriever()
        var bitmap: Bitmap? = null
        return try {
            try {
                retriever.setDataSource(videoFile.absolutePath)
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val targetTimeUs = if (durMs > 10_000L) {
                    val fifteenPercentUs = (durMs * 0.15).toLong() * 1000L
                    fifteenPercentUs.coerceAtMost(30_000_000L)
                } else {
                    1_000_000L
                }
                bitmap = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 360)
                        ?: retriever.getScaledFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST, 640, 360)
                } else null)
                    ?: retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            } catch (_: Exception) {
            }

            if (bitmap == null) {
                bitmap = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ThumbnailUtils.createVideoThumbnail(videoFile, Size(640, 360), null)
                    } else {
                        @Suppress("DEPRECATION")
                        ThumbnailUtils.createVideoThumbnail(videoFile.absolutePath, MediaStore.Images.Thumbnails.MINI_KIND)
                    }
                }.getOrNull()
            }

            bitmap?.let { bmp ->
                val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
                val thumbFile = File(thumbDir, "thumb_${downloadId}_${System.currentTimeMillis()}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                thumbFile.absolutePath
            }
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
