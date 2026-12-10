package com.vidflow.app.ui.downloads

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import android.util.Size
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.local.DownloadStatus
import com.vidflow.app.data.repository.DownloadRepository
import com.vidflow.app.service.DownloadManager
import com.vidflow.app.service.DownloadService
import com.vidflow.app.util.BlockedDomains
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class DownloadSortOption(val displayName: String) {
    DATE("Date"),
    DURATION("Duration"),
    NAME("Name"),
    SIZE("File size")
}

enum class DownloadViewMode(val label: String) {
    LARGE("Large view"),
    GRID_2("Tiles"),
    LIST("Compact list")
}

data class DownloadsUiState(
    val downloads: List<DownloadEntity> = emptyList(),
    val searchQuery: String = "",
    val sortOption: DownloadSortOption = DownloadSortOption.DATE,
    val isSortAscending: Boolean = false,
    val isSearchActive: Boolean = false,
    val errorMessage: String? = null,
    val viewMode: DownloadViewMode = DownloadViewMode.LARGE,
    val isInitialLoading: Boolean = true
)

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val downloadManager: DownloadManager,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _sortOption = MutableStateFlow(DownloadSortOption.DATE)
    private val _isSortAscending = MutableStateFlow(false)
    private val _isSearchActive = MutableStateFlow(false)
    private val _errorMessage = MutableStateFlow<String?>(null)

    private val uiPrefs by lazy {
        context.getSharedPreferences("vidflow_downloads_ui_prefs", Context.MODE_PRIVATE)
    }

    private val initialViewMode: DownloadViewMode = runCatching {
        val name = uiPrefs.getString("download_view_mode", DownloadViewMode.LARGE.name)
        DownloadViewMode.valueOf(name ?: DownloadViewMode.LARGE.name)
    }.getOrDefault(DownloadViewMode.LARGE)

    private val _viewMode = MutableStateFlow(initialViewMode)

    var savedListScrollIndex: Int = 0
        private set
    var savedListScrollOffset: Int = 0
        private set
    var savedGridScrollIndex: Int = 0
        private set
    var savedGridScrollOffset: Int = 0
        private set

    fun saveScrollPosition(
        listIndex: Int,
        listOffset: Int,
        gridIndex: Int,
        gridOffset: Int
    ) {
        savedListScrollIndex = listIndex
        savedListScrollOffset = listOffset
        savedGridScrollIndex = gridIndex
        savedGridScrollOffset = gridOffset
    }

    fun setViewMode(mode: DownloadViewMode) {
        _viewMode.value = mode
        runCatching {
            uiPrefs.edit().putString("download_view_mode", mode.name).apply()
        }
    }

    init {
        viewModelScope.launch {
            val downloads = repository.allDownloads.first()
            val hasPendingOrDownloading = downloads.any {
                it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PENDING
            }
            if (hasPendingOrDownloading) {
                DownloadService.resumeAll(context)
            }
        }
    }

    val uiState: StateFlow<DownloadsUiState> = combine(
        combine(
            repository.allDownloads,
            _searchQuery,
            combine(_sortOption, _isSortAscending) { sort, asc -> sort to asc },
            _isSearchActive,
            _errorMessage
        ) { downloads, query, (sort, isAscending), isSearch, error ->
            val filtered = if (query.isBlank()) {
                downloads
            } else {
                downloads.filter {
                    it.fileName.contains(query, ignoreCase = true) ||
                        it.url.contains(query, ignoreCase = true)
                }
            }

            val sorted = when (sort) {
                DownloadSortOption.DATE -> if (isAscending) {
                    filtered.sortedBy { it.createdAt }
                } else {
                    filtered.sortedByDescending { it.createdAt }
                }
                DownloadSortOption.DURATION -> if (isAscending) {
                    filtered.sortedBy { it.durationMs }
                } else {
                    filtered.sortedByDescending { it.durationMs }
                }
                DownloadSortOption.NAME -> if (isAscending) {
                    filtered.sortedBy { it.fileName.lowercase() }
                } else {
                    filtered.sortedByDescending { it.fileName.lowercase() }
                }
                DownloadSortOption.SIZE -> if (isAscending) {
                    filtered.sortedBy { it.totalBytes }
                } else {
                    filtered.sortedByDescending { it.totalBytes }
                }
            }

            DownloadsUiState(
                downloads = sorted,
                searchQuery = query,
                sortOption = sort,
                isSortAscending = isAscending,
                isSearchActive = isSearch,
                errorMessage = error,
                isInitialLoading = false
            )
        },
        _viewMode
    ) { baseState, mode ->
        baseState.copy(viewMode = mode)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = DownloadsUiState(viewMode = initialViewMode, isInitialLoading = true)
        )

    fun addDownload(
        url: String,
        fileName: String? = null,
        cookies: String? = null,
        referer: String? = null,
        userAgent: String? = null,
        onComplete: ((Result<Long>) -> Unit)? = null
    ) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            _errorMessage.value = "Please enter a valid video link"
            onComplete?.invoke(Result.failure(IllegalArgumentException("URL is blank")))
            return
        }

        if (BlockedDomains.isUnsupportedOrDrmUrl(trimmed)) {
            val message = "This video can't be saved"
            _errorMessage.value = message
            onComplete?.invoke(Result.failure(SecurityException(message)))
            return
        }

        if (BlockedDomains.isBlocked(trimmed)) {
            val reason = BlockedDomains.getBlockedReason(trimmed)
                ?: "Downloads from this domain are prohibited."
            _errorMessage.value = reason
            onComplete?.invoke(Result.failure(SecurityException(reason)))
            return
        }

        viewModelScope.launch {
            val result = repository.enqueueDownload(
                url = trimmed,
                fileName = fileName,
                cookies = cookies,
                referer = referer,
                userAgent = userAgent
            )
            result.onSuccess { downloadId ->
                DownloadService.start(context, downloadId, trimmed)
            }.onFailure { error ->
                _errorMessage.value = error.localizedMessage ?: "Failed to add download"
            }
            onComplete?.invoke(result)
        }
    }

    fun pauseDownload(id: Long) {
        downloadManager.pauseDownload(id)
    }

    fun resumeDownload(id: Long) {
        DownloadService.resume(context, id)
    }

    fun deleteDownload(id: Long, deleteLocalFile: Boolean = true) {
        downloadManager.deleteDownload(id, deleteLocalFile)
    }

    fun renameDownload(id: Long, newName: String) {
        viewModelScope.launch {
            repository.renameDownload(id, newName).onFailure { error ->
                _errorMessage.value = error.localizedMessage ?: "Failed to rename video"
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) {
            _searchQuery.value = ""
        }
    }

    fun setSortOption(sortOption: DownloadSortOption) {
        if (_sortOption.value == sortOption) {
            _isSortAscending.value = !_isSortAscending.value
        } else {
            _sortOption.value = sortOption
            _isSortAscending.value = (sortOption == DownloadSortOption.NAME)
        }
        saveScrollPosition(0, 0, 0, 0)
    }

    /**
     * Saves a custom thumbnail for [download] either directly from [capturedBitmap] (instant!)
     * or by extracting a frame at [timeMs] from the completed video, and updates Room.
     */
    fun updateVideoThumbnailFromFrame(
        download: DownloadEntity,
        timeMs: Long,
        capturedBitmap: Bitmap? = null,
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val videoFile = File(download.filePath)
            if (!videoFile.exists() && capturedBitmap == null) {
                _errorMessage.value = "Video file not found"
                withContext(Dispatchers.Main) { onDone() }
                return@launch
            }

            // Fast Path: If ChooseThumbnailDialog already captured the rendered frame from TextureView/preview,
            // compress and save it directly in <15ms without touching MediaMetadataRetriever!
            if (capturedBitmap != null && !capturedBitmap.isRecycled && capturedBitmap.width > 0 && capturedBitmap.height > 0) {
                try {
                    val maxW = 640
                    val scaled = if (capturedBitmap.width > maxW) {
                        val targetH = (capturedBitmap.height * (maxW.toFloat() / capturedBitmap.width)).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(capturedBitmap, maxW, targetH, true)
                    } else {
                        capturedBitmap
                    }

                    val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
                    download.thumbnailPath?.let { oldPath ->
                        val oldFile = File(oldPath)
                        if (oldFile.exists()) {
                            runCatching { oldFile.delete() }
                        }
                    }

                    val newThumbFile = File(thumbDir, "thumb_${download.id}_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(newThumbFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    }

                    if (scaled !== capturedBitmap && !scaled.isRecycled) {
                        scaled.recycle()
                    }

                    repository.updateThumbnail(download.id, newThumbFile.absolutePath)
                    withContext(Dispatchers.Main) { onDone() }
                    return@launch
                } catch (_: Exception) {
                    // Fall through to MediaMetadataRetriever if direct bitmap save failed
                }
            }

            val retriever = MediaMetadataRetriever()
            var scaledBitmap: Bitmap? = null
            try {
                retriever.setDataSource(videoFile.absolutePath)
                val frameUs = (timeMs * 1000L).coerceAtLeast(0L)
                val rawFrame = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    // Prefer OPTION_CLOSEST_SYNC first so save doesn't hang for seconds on long GOP videos
                    retriever.getScaledFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 360)
                        ?: retriever.getScaledFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST, 640, 360)
                } else null)
                    ?: retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.frameAtTime
                    ?: runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ThumbnailUtils.createVideoThumbnail(videoFile, Size(640, 360), null)
                        } else null
                    }.getOrNull()

                if (rawFrame != null) {
                    if (download.durationMs <= 0L) {
                        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        if (durMs > 0L) {
                            repository.updatePlaybackPosition(download.id, download.lastPositionMs, durMs)
                        }
                    }

                    val maxW = 640
                    scaledBitmap = if (rawFrame.width > maxW) {
                        val targetH = (rawFrame.height * (maxW.toFloat() / rawFrame.width)).toInt()
                        Bitmap.createScaledBitmap(rawFrame, maxW, targetH, true)
                    } else {
                        rawFrame
                    }

                    val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
                    download.thumbnailPath?.let { oldPath ->
                        val oldFile = File(oldPath)
                        if (oldFile.exists()) {
                            runCatching { oldFile.delete() }
                        }
                    }

                    val newThumbFile = File(thumbDir, "thumb_${download.id}_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(newThumbFile).use { out ->
                        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    }

                    repository.updateThumbnail(download.id, newThumbFile.absolutePath)
                } else {
                    _errorMessage.value = "Failed to extract video frame"
                }
            } catch (e: Exception) {
                _errorMessage.value = "Thumbnail error: ${e.localizedMessage ?: "Unknown"}"
            } finally {
                if (scaledBitmap != null && scaledBitmap !== capturedBitmap && !scaledBitmap.isRecycled) {
                    scaledBitmap.recycle()
                }
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
                withContext(Dispatchers.Main) { onDone() }
            }
        }
    }

    private val inFlightFallbackThumbs = ConcurrentHashMap.newKeySet<Long>()
    private val failedFallbackThumbIds = ConcurrentHashMap.newKeySet<Long>()

    /**
     * Generates and persists a fallback thumbnail once for completed videos that don't yet have one,
     * avoiding repeated MediaMetadataRetriever decoding during list scrolling.
     */
    fun ensureFallbackThumbnail(download: DownloadEntity) {
        if (download.status != DownloadStatus.COMPLETED || download.filePath.isBlank()) return
        if (failedFallbackThumbIds.contains(download.id)) return
        if (!inFlightFallbackThumbs.add(download.id)) return

        viewModelScope.launch(Dispatchers.IO) {
            val videoFile = File(download.filePath)
            if (!videoFile.exists() || videoFile.length() <= 0L) {
                failedFallbackThumbIds.add(download.id)
                inFlightFallbackThumbs.remove(download.id)
                return@launch
            }
            val retriever = MediaMetadataRetriever()
            var bitmap: Bitmap? = null
            try {
                var extractedDurMs = 0L
                runCatching {
                    retriever.setDataSource(videoFile.absolutePath)
                    extractedDurMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val targetTimeUs = if (extractedDurMs > 10_000L) {
                        (extractedDurMs * 0.15).toLong().coerceAtMost(30_000L) * 1000L
                    } else {
                        1_000_000L
                    }
                    bitmap = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                            ?: retriever.getScaledFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST, 480, 270)
                    } else null)
                        ?: retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                }

                if (bitmap == null) {
                    bitmap = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ThumbnailUtils.createVideoThumbnail(videoFile, Size(480, 270), null)
                        } else {
                            @Suppress("DEPRECATION")
                            ThumbnailUtils.createVideoThumbnail(videoFile.absolutePath, android.provider.MediaStore.Images.Thumbnails.MINI_KIND)
                        }
                    }.getOrNull()
                }

                val finalBmp = bitmap
                if (finalBmp != null && !finalBmp.isRecycled) {
                    val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
                    download.thumbnailPath?.let { oldPath ->
                        val oldFile = File(oldPath)
                        if (oldFile.exists()) {
                            runCatching { oldFile.delete() }
                        }
                    }
                    val newThumbFile = File(thumbDir, "thumb_${download.id}_fallback_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(newThumbFile).use { out ->
                        finalBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    repository.updateThumbnail(download.id, newThumbFile.absolutePath)
                    if (download.durationMs <= 0L && extractedDurMs > 0L) {
                        repository.updatePlaybackPosition(download.id, download.lastPositionMs, extractedDurMs)
                    }
                } else {
                    failedFallbackThumbIds.add(download.id)
                }
            } catch (_: Exception) {
                failedFallbackThumbIds.add(download.id)
            } finally {
                if (bitmap != null && !bitmap.isRecycled) {
                    bitmap?.recycle()
                }
                runCatching { retriever.release() }
                inFlightFallbackThumbs.remove(download.id)
            }
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }
}
