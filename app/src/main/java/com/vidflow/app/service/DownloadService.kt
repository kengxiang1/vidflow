package com.vidflow.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.vidflow.app.MainActivity
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.local.DownloadStatus
import com.vidflow.app.data.repository.DownloadRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Foreground service managing active background media downloads.
 * Complies with Android 14+ foreground service types (dataSync).
 * Displays Chrome-style live progress, speed, remaining ETA, pause/resume/cancel controls,
 * and completion notifications styled with VidFlow's Titanium Champagne color scheme.
 */
@AndroidEntryPoint
class DownloadService : Service() {

    @Inject
    lateinit var repository: DownloadRepository

    @Inject
    lateinit var downloadManager: DownloadManager

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private lateinit var notificationManager: NotificationManager
    private var stopServiceJob: Job? = null
    private var lastStartId: Int = -1

    // Track previous statuses so we only post a completion notification when transitioning into COMPLETED
    private val previousStatuses = ConcurrentHashMap<Long, DownloadStatus>()
    private var hasSeededInitialStatuses = false
    private var lastForegroundNotifyMs: Long = 0L
    private var lastActiveDownloadIds: List<Long> = emptyList()

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannels()
        startForegroundInitialNotification()

        // Monitor downloads and update Chrome-style foreground / paused / completed notifications
        serviceScope.launch {
            combine(
                repository.allDownloads,
                downloadManager.downloadSpeeds,
                downloadManager.activeCount
            ) { allDownloads, speeds, activeCount ->
                Triple(allDownloads, speeds, activeCount)
            }.collect { (allDownloads, speeds, activeCount) ->
                if (!hasSeededInitialStatuses) {
                    allDownloads.forEach { previousStatuses[it.id] = it.status }
                    hasSeededInitialStatuses = true
                } else {
                    for (item in allDownloads) {
                        val prev = previousStatuses.put(item.id, item.status)
                        if (prev != null && prev != DownloadStatus.COMPLETED && item.status == DownloadStatus.COMPLETED) {
                            notificationManager.cancel(NOTIFICATION_ID_PAUSED_BASE + (item.id.toInt() and 0x7FFF))
                            postCompletedNotification(item)
                        } else if (item.status == DownloadStatus.PAUSED && prev != DownloadStatus.PAUSED) {
                            postPausedNotification(item)
                        } else if (item.status == DownloadStatus.DOWNLOADING) {
                            notificationManager.cancel(NOTIFICATION_ID_PAUSED_BASE + (item.id.toInt() and 0x7FFF))
                        }
                    }

                    // Clean up notifications for deleted downloads
                    val currentIds = allDownloads.map { it.id }.toSet()
                    val removedIds = previousStatuses.keys.filter { it !in currentIds }
                    removedIds.forEach { removedId ->
                        previousStatuses.remove(removedId)
                        notificationManager.cancel(NOTIFICATION_ID_PAUSED_BASE + (removedId.toInt() and 0x7FFF))
                    }
                }

                val activeDownloads = allDownloads.filter { it.status == DownloadStatus.DOWNLOADING }
                if (activeDownloads.isNotEmpty()) {
                    stopServiceJob?.cancel()
                    val activeIds = activeDownloads.map { it.id }
                    val now = SystemClock.elapsedRealtime()
                    if (activeIds != lastActiveDownloadIds || now - lastForegroundNotifyMs >= 600L) {
                        lastActiveDownloadIds = activeIds
                        lastForegroundNotifyMs = now
                        updateForegroundNotification(activeDownloads, speeds)
                    }
                } else {
                    lastActiveDownloadIds = emptyList()
                    if (activeCount == 0 && !downloadManager.hasWork()) {
                        val hasPendingOrDownloading = allDownloads.any {
                            it.status == DownloadStatus.PENDING || it.status == DownloadStatus.DOWNLOADING
                        }
                        if (!hasPendingOrDownloading) {
                            if (stopServiceJob?.isActive != true) {
                                stopServiceJob = serviceScope.launch {
                                    delay(2000L)
                                    val stillNoWork = !downloadManager.hasWork() && downloadManager.activeCount.value == 0
                                    val currentAll = repository.allDownloads.first()
                                    val stillNothing = !currentAll.any { it.status == DownloadStatus.PENDING || it.status == DownloadStatus.DOWNLOADING }
                                    if (stillNoWork && stillNothing) {
                                        withContext(Dispatchers.Main) {
                                            if (!downloadManager.hasWork() && downloadManager.activeCount.value == 0) {
                                                stopServiceSafely()
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            stopServiceJob?.cancel()
                        }
                    } else {
                        stopServiceJob?.cancel()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        startForegroundInitialNotification()

        if (intent == null) {
            stopServiceJob?.cancel()
            downloadManager.resumeInterrupted()
            return START_STICKY
        }

        val action = intent.action
        val downloadId = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)

        when (action) {
            ACTION_RESUME_ALL -> {
                stopServiceJob?.cancel()
                downloadManager.resumeInterrupted()
            }
            ACTION_START_DOWNLOAD -> {
                stopServiceJob?.cancel()
                if (downloadId > 0) {
                    notificationManager.cancel(NOTIFICATION_ID_PAUSED_BASE + (downloadId.toInt() and 0x7FFF))
                    downloadManager.startDownload(downloadId)
                }
            }
            ACTION_PAUSE_DOWNLOAD -> {
                if (downloadId > 0) {
                    downloadManager.pauseDownload(downloadId)
                }
            }
            ACTION_RESUME_DOWNLOAD -> {
                stopServiceJob?.cancel()
                if (downloadId > 0) {
                    notificationManager.cancel(NOTIFICATION_ID_PAUSED_BASE + (downloadId.toInt() and 0x7FFF))
                    downloadManager.resumeDownload(downloadId)
                }
            }
            ACTION_CANCEL_DOWNLOAD -> {
                if (downloadId > 0) {
                    notificationManager.cancel(NOTIFICATION_ID_PAUSED_BASE + (downloadId.toInt() and 0x7FFF))
                    downloadManager.cancelDownload(downloadId)
                }
            }
            ACTION_STOP_SERVICE -> {
                stopServiceSafely()
                return START_NOT_STICKY
            }
        }

        return START_STICKY
    }

    private fun stopServiceSafely() {
        val currentStartId = lastStartId
        if (currentStartId != -1) {
            if (stopSelfResult(currentStartId)) {
                isRunning = false
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        } else {
            isRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startForegroundInitialNotification() {
        try {
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Preparing download...")
                .setContentText("Connecting to server")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setColor(BRAND_CHAMPAGNE_COLOR)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, 0, true)
                .build()

            val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }

            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                foregroundType
            )
        } catch (_: Exception) {
        }
    }

    private fun updateForegroundNotification(
        activeDownloads: List<DownloadEntity>,
        speeds: Map<Long, Long>
    ) {
        val totalSpeedBytes = speeds.values.sum()
        val formattedSpeed = formatSpeed(totalSpeedBytes)

        val notification = if (activeDownloads.size == 1) {
            val single = activeDownloads.first()
            val singleSpeed = speeds[single.id] ?: totalSpeedBytes
            val percent = single.progressPercent
            val isIndeterminate = single.totalBytes <= 0L

            val etaText = formatRemainingEta(
                downloadedBytes = single.downloadedBytes,
                totalBytes = single.totalBytes,
                speedBytesPerSec = singleSpeed
            )

            // Chrome-style notification text: "2.4 MB/s • 14.2 MB of 48.0 MB • 14 secs left"
            val contentText = buildString {
                if (singleSpeed > 0L) {
                    append("${formatSpeed(singleSpeed)} • ")
                }
                if (single.totalBytes > 0L) {
                    append("${single.formattedDownloadedSize} of ${single.formattedTotalSize}")
                } else {
                    append(single.formattedDownloadedSize)
                }
                if (etaText != null) {
                    append(" • $etaText")
                }
            }

            val pauseIntent = PendingIntent.getService(
                this,
                (single.id.hashCode() * 31) + 1,
                Intent(this, DownloadService::class.java).apply {
                    action = ACTION_PAUSE_DOWNLOAD
                    putExtra(EXTRA_DOWNLOAD_ID, single.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val cancelIntent = PendingIntent.getService(
                this,
                (single.id.hashCode() * 31) + 2,
                Intent(this, DownloadService::class.java).apply {
                    action = ACTION_CANCEL_DOWNLOAD
                    putExtra(EXTRA_DOWNLOAD_ID, single.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(single.fileName)
                .setSubText(if (isIndeterminate) "Downloading" else "$percent%")
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setColor(BRAND_CHAMPAGNE_COLOR)
                .setContentIntent(createOpenAppIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setProgress(100, percent, isIndeterminate)
                .addAction(android.R.drawable.ic_media_pause, "Pause", pauseIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
                .build()
        } else {
            val totalDownloaded = activeDownloads.sumOf { it.downloadedBytes }
            val totalExpected = activeDownloads.sumOf { it.totalBytes }
            val combinedPercent = if (totalExpected > 0L) {
                ((totalDownloaded.toFloat() / totalExpected.toFloat()) * 100).toInt().coerceIn(0, 100)
            } else 0
            val isIndeterminate = totalExpected <= 0L

            val title = "Downloading ${activeDownloads.size} videos"
            val contentText = if (totalSpeedBytes > 0L) {
                "$formattedSpeed • $combinedPercent%"
            } else {
                "${activeDownloads.size} active downloads"
            }

            NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setSubText(if (isIndeterminate) "Downloading" else "$combinedPercent%")
                .setContentText(contentText)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setColor(BRAND_CHAMPAGNE_COLOR)
                .setContentIntent(createOpenAppIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setProgress(100, combinedPercent, isIndeterminate)
                .build()
        }

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    /**
     * Posts a Chrome-style Paused notification with Resume and Cancel actions.
     */
    private fun postPausedNotification(download: DownloadEntity) {
        val resumeIntent = PendingIntent.getService(
            this,
            (download.id.hashCode() * 31) + 3,
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_RESUME_DOWNLOAD
                putExtra(EXTRA_DOWNLOAD_ID, download.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            (download.id.hashCode() * 31) + 4,
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
                putExtra(EXTRA_DOWNLOAD_ID, download.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val percent = download.progressPercent
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(download.fileName)
            .setSubText("Paused")
            .setContentText("Paused • ${download.formattedDownloadedSize} of ${download.formattedTotalSize} ($percent%)")
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setColor(BRAND_CHAMPAGNE_COLOR)
            .setContentIntent(createOpenAppIntent())
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(100, percent, false)
            .addAction(android.R.drawable.ic_media_play, "Resume", resumeIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()

        notificationManager.notify(
            NOTIFICATION_ID_PAUSED_BASE + (download.id.toInt() and 0x7FFF),
            notification
        )
    }

    /**
     * Posts a Chrome-style Download Complete notification with thumbnail preview, Open, and Share buttons.
     */
    private fun postCompletedNotification(download: DownloadEntity) {
        val openIntent = createOpenAppIntent()

        val builder = NotificationCompat.Builder(this, CHANNEL_ID_COMPLETE)
            .setContentTitle(download.fileName)
            .setSubText("Download complete")
            .setContentText("${download.formattedTotalSize} • Saved to Downloads/VidFlow")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setColor(BRAND_CHAMPAGNE_COLOR)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_media_play, "Open", openIntent)

        // Attach video thumbnail if available
        if (!download.thumbnailPath.isNullOrBlank()) {
            runCatching {
                val thumbFile = File(download.thumbnailPath)
                if (thumbFile.exists()) {
                    val bmp = BitmapFactory.decodeFile(thumbFile.absolutePath)
                    if (bmp != null) {
                        builder.setLargeIcon(bmp)
                    }
                }
            }
        }

        // Add Share action button if file exists
        runCatching {
            val file = File(download.filePath)
            if (file.exists()) {
                val uri = FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    file
                )
                val shareIntent = Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = download.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Share Video"
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val sharePendingIntent = PendingIntent.getActivity(
                    this,
                    (download.id.hashCode() * 31) + 5,
                    shareIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(android.R.drawable.ic_menu_share, "Share", sharePendingIntent)
            }
        }

        notificationManager.notify(
            NOTIFICATION_ID_COMPLETE_BASE + (download.id.toInt() and 0x7FFF),
            builder.build()
        )
    }

    private fun createOpenAppIntent(): PendingIntent {
        return PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun formatRemainingEta(
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long
    ): String? {
        if (speedBytesPerSec <= 0L || totalBytes <= downloadedBytes) return null
        val remainingSec = ((totalBytes - downloadedBytes) / speedBytesPerSec).coerceAtLeast(1L)
        return when {
            remainingSec < 60L -> "$remainingSec secs left"
            remainingSec < 3600L -> "${remainingSec / 60L} mins left"
            else -> "${remainingSec / 3600L} hr ${(remainingSec % 3600L) / 60L} mins left"
        }
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val kb = bytesPerSec / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mb)
        } else {
            String.format(Locale.US, "%.0f KB/s", kb)
        }
    }

    private fun createNotificationChannels() {
        val activeChannel = NotificationChannel(
            CHANNEL_ID,
            "Active Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows Chrome-style real-time progress of active video downloads"
            setShowBadge(false)
        }
        val completeChannel = NotificationChannel(
            CHANNEL_ID_COMPLETE,
            "Completed Downloads",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifies when a video download finishes"
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(activeChannel)
        notificationManager.createNotificationChannel(completeChannel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        stopServiceJob?.cancel()
        serviceScope.cancel()
    }

    companion object {
        const val CHANNEL_ID = "vidflow_downloads"
        const val CHANNEL_ID_COMPLETE = "vidflow_downloads_complete"
        const val NOTIFICATION_ID = 1001
        private const val NOTIFICATION_ID_PAUSED_BASE = 2000
        private const val NOTIFICATION_ID_COMPLETE_BASE = 3000

        // Titanium Champagne brand accent color (0xFFB89F7D)
        private const val BRAND_CHAMPAGNE_COLOR = 0xFFB89F7D.toInt()

        const val ACTION_START_DOWNLOAD = "com.vidflow.app.action.START_DOWNLOAD"
        const val ACTION_PAUSE_DOWNLOAD = "com.vidflow.app.action.PAUSE_DOWNLOAD"
        const val ACTION_RESUME_DOWNLOAD = "com.vidflow.app.action.RESUME_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.vidflow.app.action.CANCEL_DOWNLOAD"
        const val ACTION_STOP_SERVICE = "com.vidflow.app.action.STOP_SERVICE"
        const val ACTION_RESUME_ALL = "com.vidflow.app.action.RESUME_ALL"

        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        const val EXTRA_DOWNLOAD_URL = "extra_download_url"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context, downloadId: Long, url: String) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
                putExtra(EXTRA_DOWNLOAD_URL, url)
            }
            startServiceCompat(context, intent)
        }

        fun pause(context: Context, downloadId: Long) {
            if (!isRunning) return
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE_DOWNLOAD
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            runCatching { context.startService(intent) }
        }

        fun resume(context: Context, downloadId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_RESUME_DOWNLOAD
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            startServiceCompat(context, intent)
        }

        fun cancel(context: Context, downloadId: Long) {
            if (!isRunning) return
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            runCatching { context.startService(intent) }
        }

        fun resumeAll(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_RESUME_ALL
            }
            startServiceCompat(context, intent)
        }

        private fun startServiceCompat(context: Context, intent: Intent) {
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                runCatching { context.startService(intent) }
            }
        }
    }
}
