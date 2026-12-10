package com.vidflow.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.vidflow.app.data.network.SecureDnsManager
import com.vidflow.app.service.DownloadService
import com.vidflow.app.ui.browser.AdBlockEngine
import com.vidflow.app.ui.browser.ShieldStateHolder
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import javax.inject.Inject

/**
 * Main application class for VidFlow.
 * Initializes Hilt dependency injection graph, high-performance Coil ImageLoader,
 * Service Worker ad blocking, 1.1.1.1 Secure DNS, and system notification channels.
 */
@HiltAndroidApp
class VidFlowApp : Application(), ImageLoaderFactory {

    @Inject
    lateinit var adBlockEngine: AdBlockEngine

    @Inject
    lateinit var shieldStateHolder: ShieldStateHolder

    @Inject
    lateinit var secureDnsManager: SecureDnsManager

    @Inject
    lateinit var okHttpClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        secureDnsManager.initialize()
        createNotificationChannels()
        installServiceWorkerAdBlocker()
    }

    private fun installServiceWorkerAdBlocker() {
        runCatching {
            val controller = ServiceWorkerController.getInstance()
            controller.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                    val reqUrl = request.url?.toString().orEmpty()
                    if (reqUrl.isEmpty()) return null
                    val cfg = shieldStateHolder.snapshot
                    val pageUrl = request.requestHeaders?.get("Referer")
                        ?.takeIf { it.isNotBlank() }
                        ?: shieldStateHolder.activePageUrl
                    val isShieldOn = cfg.isShieldEnabledForUrl(pageUrl)
                    if (adBlockEngine.shouldBlockRequest(
                            requestUrl = reqUrl,
                            pageUrl = pageUrl,
                            adBlockEnabled = cfg.adBlockingEnabled,
                            isSiteShieldEnabled = isShieldOn,
                            recordMetric = false
                        )
                    ) {
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    return null
                }
            })
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { okHttpClient }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .allowHardware(true)
            .crossfade(false)
            .build()
    }

    private fun createNotificationChannels() {
        val downloadChannel = NotificationChannel(
            DownloadService.CHANNEL_ID,
            "Active Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows real-time progress for active file and stream downloads"
            setShowBadge(false)
        }

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(downloadChannel)
    }
}
