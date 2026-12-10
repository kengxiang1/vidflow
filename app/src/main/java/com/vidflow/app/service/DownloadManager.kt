package com.vidflow.app.service

import android.content.Context
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.local.DownloadStatus
import com.vidflow.app.data.network.DownloadEngine
import com.vidflow.app.data.preferences.UserPreferencesRepository
import com.vidflow.app.data.repository.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-level download manager coordinating concurrent active download tasks,
 * enforcing concurrency limits, network constraints (Wi-Fi only), and state transitions.
 */
@Singleton
class DownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DownloadRepository,
    private val downloadEngine: DownloadEngine,
    private val preferencesRepository: UserPreferencesRepository
) {

    private val managerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val downloadOpSeq = ConcurrentHashMap<Long, AtomicLong>()
    private val mutex = Mutex()

    @Volatile
    private var lastKnownWifiState: Boolean? = null

    private fun bumpOpSeq(downloadId: Long): Long =
        downloadOpSeq.computeIfAbsent(downloadId) { AtomicLong(0L) }.incrementAndGet()

    private fun isLatestOpSeq(downloadId: Long, expectedSeq: Long): Boolean =
        (downloadOpSeq[downloadId]?.get() ?: 0L) == expectedSeq

    private val _downloadSpeeds = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val downloadSpeeds: StateFlow<Map<Long, Long>> = _downloadSpeeds.asStateFlow()

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    init {
        // Automatically monitor queue and schedule downloads
        managerScope.launch {
            repository.allDownloads
                .distinctUntilChangedBy { list -> list.map { it.id to it.status } }
                .collect { downloads ->
                    processQueue(downloads)
                }
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                managerScope.launch {
                    val caps = cm.getNetworkCapabilities(network)
                    val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true || isOnWifi()
                    lastKnownWifiState = isWifi
                    if (isWifi) {
                        val all = repository.allDownloads.first()
                        processQueue(all)
                    }
                }
            }

            override fun onLost(network: Network) {
                managerScope.launch {
                    val isWifi = isOnWifi()
                    lastKnownWifiState = isWifi
                    val preferences = preferencesRepository.userPreferencesFlow.first()
                    if (preferences.wifiOnlyDownloads && !isWifi) {
                        cancelActiveJobsAndRequeue()
                    }
                }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                managerScope.launch {
                    val isWifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    if (lastKnownWifiState == isWifi) return@launch
                    lastKnownWifiState = isWifi
                    val preferences = preferencesRepository.userPreferencesFlow.first()
                    if (isWifi) {
                        val all = repository.allDownloads.first()
                        processQueue(all)
                    } else if (preferences.wifiOnlyDownloads) {
                        cancelActiveJobsAndRequeue()
                    }
                }
            }
        })
    }

    /**
     * Checks if there are active download tasks currently running.
     */
    fun hasWork(): Boolean = activeJobs.isNotEmpty()

    /**
     * Resumes downloads that were interrupted (e.g. by process restart or crash).
     * Skips download IDs that are already present in activeJobs.
     */
    fun resumeInterrupted() {
        managerScope.launch {
            mutex.withLock {
                val downloads = repository.allDownloads.first()
                downloads.filter { it.status == DownloadStatus.DOWNLOADING && !activeJobs.containsKey(it.id) }
                    .forEach { download ->
                        repository.updateStatus(download.id, DownloadStatus.PENDING)
                    }
            }
        }
    }

    /**
     * Enqueues or starts a download for the given download ID.
     */
    fun startDownload(downloadId: Long) {
        val seq = bumpOpSeq(downloadId)
        managerScope.launch {
            mutex.withLock {
                if (!isLatestOpSeq(downloadId, seq)) return@withLock
                if (activeJobs.containsKey(downloadId)) return@withLock
                val download = repository.getDownloadById(downloadId).first() ?: return@withLock
                if (download.status == DownloadStatus.COMPLETED) return@withLock

                val preferences = preferencesRepository.userPreferencesFlow.first()
                if (!isLatestOpSeq(downloadId, seq)) return@withLock

                if ((preferences.wifiOnlyDownloads && !isOnWifi()) ||
                    activeJobs.size >= preferences.concurrentDownloads
                ) {
                    if (download.status != DownloadStatus.PENDING) {
                        repository.updateStatus(downloadId, DownloadStatus.PENDING)
                    }
                    return@withLock
                }

                launchDownloadTask(download)
            }
        }
    }

    /**
     * Pauses an active download.
     */
    fun pauseDownload(downloadId: Long) {
        val seq = bumpOpSeq(downloadId)
        managerScope.launch {
            cancelActiveJob(downloadId)
            mutex.withLock {
                if (isLatestOpSeq(downloadId, seq)) {
                    repository.pauseDownload(downloadId)
                }
            }
        }
    }

    /**
     * Resumes a paused or failed download.
     */
    fun resumeDownload(downloadId: Long) {
        startDownload(downloadId)
    }

    /**
     * Deletes a download cleanly, cancelling any active job and removing partial/local files.
     */
    fun deleteDownload(downloadId: Long, deleteLocalFile: Boolean = true) {
        val seq = bumpOpSeq(downloadId)
        managerScope.launch {
            cancelActiveJob(downloadId)
            mutex.withLock {
                if (!isLatestOpSeq(downloadId, seq)) return@withLock
                val download = repository.getDownloadById(downloadId).first()
                if (download != null) {
                    val partFile = File(download.filePath + ".part")
                    if (partFile.exists()) {
                        partFile.delete()
                    }
                    val hlsCheckpointFile = File(download.filePath + ".part.hls")
                    if (hlsCheckpointFile.exists()) {
                        hlsCheckpointFile.delete()
                    }
                }
                repository.deleteDownload(downloadId, deleteLocalFile = deleteLocalFile)
            }
            downloadOpSeq.remove(downloadId)
        }
    }

    /**
     * Cancels an active or queued download and removes its files.
     */
    fun cancelDownload(downloadId: Long) {
        deleteDownload(downloadId, deleteLocalFile = true)
    }

    suspend fun cancelActiveJob(downloadId: Long) {
        val job = mutex.withLock {
            val j = activeJobs.remove(downloadId)
            _downloadSpeeds.update { it - downloadId }
            _activeCount.value = activeJobs.size
            j
        }
        job?.cancelAndJoin()
    }

    private fun launchDownloadTask(entity: DownloadEntity) {
        val downloadId = entity.id
        if (activeJobs.containsKey(downloadId)) return

        val job = managerScope.launch(start = CoroutineStart.LAZY) {
            try {
                repository.resumeDownload(downloadId)

                val result = downloadEngine.executeDownload(entity) { downloadedBytes, totalBytes, speedBytesPerSec ->
                    _downloadSpeeds.update { it + (downloadId to speedBytesPerSec) }
                    repository.updateProgress(downloadId, downloadedBytes, totalBytes)
                }

                result.fold(
                    onSuccess = { downloadResult ->
                        repository.markCompleted(
                            id = downloadId,
                            filePath = downloadResult.downloadedFile.absolutePath,
                            totalBytes = downloadResult.totalBytes
                        )
                        // Update thumbnail if generated
                        downloadResult.thumbnailPath?.let { thumbPath ->
                            repository.updateThumbnail(downloadId, thumbPath)
                        }
                        // Persist extracted duration in milliseconds
                        if (downloadResult.durationMs > 0L) {
                            repository.updatePlaybackPosition(downloadId, 0L, downloadResult.durationMs)
                        }
                        // Index the completed file in Android MediaStore so Gallery, Files, and third-party apps see it immediately
                        runCatching {
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(downloadResult.downloadedFile.absolutePath),
                                arrayOf(entity.mimeType),
                                null
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error !is CancellationException) {
                            Log.e("DownloadManager", "Download failed id=$downloadId file=${entity.fileName} url=${entity.url}: ${error.message}", error)
                            repository.markFailed(downloadId)
                        }
                    }
                )
            } catch (e: CancellationException) {
                // Job cancelled cleanly by user pause/cancel
            } catch (e: Exception) {
                Log.e("DownloadManager", "Download crashed id=$downloadId file=${entity.fileName} url=${entity.url}: ${e.message}", e)
                repository.markFailed(downloadId)
            } finally {
                withContext(NonCancellable) {
                    mutex.withLock {
                        activeJobs.remove(downloadId)
                        _downloadSpeeds.update { it - downloadId }
                        _activeCount.value = activeJobs.size
                    }

                    // Check if queue has next pending items
                    managerScope.launch {
                        val all = repository.allDownloads.first()
                        processQueue(all)
                    }
                }
            }
        }

        activeJobs[downloadId] = job
        _activeCount.value = activeJobs.size
        job.start()
    }

    private suspend fun processQueue(downloads: List<DownloadEntity>) {
        mutex.withLock {
            val preferences = preferencesRepository.userPreferencesFlow.first()
            val maxConcurrent = preferences.concurrentDownloads

            if (preferences.wifiOnlyDownloads && !isOnWifi()) {
                return@withLock
            }

            val availableSlots = maxConcurrent - activeJobs.size
            if (availableSlots <= 0) return@withLock

            val pending = downloads.filter { it.status == DownloadStatus.PENDING && !activeJobs.containsKey(it.id) }
            pending.take(availableSlots).forEach { download ->
                launchDownloadTask(download)
            }
        }
    }

    private suspend fun cancelActiveJobsAndRequeue() {
        val jobsToCancel = mutex.withLock {
            val jobs = activeJobs.toMap()
            activeJobs.clear()
            _downloadSpeeds.value = emptyMap()
            _activeCount.value = activeJobs.size
            jobs
        }
        jobsToCancel.values.forEach { it.cancelAndJoin() }
        jobsToCancel.keys.forEach { id ->
            repository.updateStatus(id, DownloadStatus.PENDING)
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
