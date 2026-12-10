package com.vidflow.app.data.network

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.vidflow.app.data.preferences.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.Inet4Address
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates VidFlow's built-in Cloudflare 1.1.1.1 DNS-over-HTTPS (DoH) resolver for both
 * OkHttp requests (downloads, video probing, AdBlock updates, Coil) and Android WebView traffic
 * (via [ProxyController] + [LocalDohProxyServer]).
 */
@Singleton
class SecureDnsManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository
) {
    companion object {
        private const val TAG = "SecureDnsManager"
        private const val DOH_URL = "https://1.1.1.1/dns-query"
        private const val CACHE_TTL_MS = 60_000L
        private const val MAX_CACHE_ENTRIES = 256
        private val IPV4_LITERAL_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    }

    private data class CachedDnsEntry(
        val addresses: List<InetAddress>,
        val expiresAtMs: Long
    )

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initialized = AtomicBoolean(false)
    private val proxyStateLock = Any()

    // Dedicated bootstrap client using system DNS to avoid circular dependency with app OkHttpClient.
    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .dns(Dns.SYSTEM)
            .build()
    }

    private val dohResolver: DnsOverHttps by lazy {
        DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url(DOH_URL.toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1"),
                InetAddress.getByName("2606:4700:4700::1111"),
                InetAddress.getByName("2606:4700:4700::1001")
            )
            .includeIPv6(true)
            .build()
    }

    private val dnsCache = ConcurrentHashMap<String, CachedDnsEntry>()

    private val initialEnabled = preferencesRepository.getCachedInitialPreferences().secureDnsEnabled
    private val _isEnabled = MutableStateFlow(initialEnabled)
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    @Volatile
    private var desiredEnabled: Boolean = initialEnabled

    private val proxyServer = LocalDohProxyServer { host ->
        resolveForProxy(host)
    }

    /**
     * Dynamic [Dns] implementation attached to the app's singleton [OkHttpClient].
     */
    val dynamicDns: Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return if (!_isEnabled.value || shouldBypassDoH(hostname)) {
                Dns.SYSTEM.lookup(hostname)
            } else {
                resolveViaDoHWithFallback(hostname)
            }
        }
    }

    fun initialize() {
        if (!initialized.compareAndSet(false, true)) return
        val cached = preferencesRepository.getCachedInitialPreferences().secureDnsEnabled
        applyEnabledState(cached)
        scope.launch {
            preferencesRepository.userPreferencesFlow
                .map { it.secureDnsEnabled }
                .distinctUntilChanged()
                .collect { enabled ->
                    applyEnabledState(enabled)
                }
        }
    }

    /**
     * Immediately updates [isEnabled] and applies/clears WebView [ProxyController] + [LocalDohProxyServer].
     * Safe to invoke from any thread; [onApplied] runs once WebView proxy state finishes updating.
     */
    fun applyEnabledState(enabled: Boolean, onApplied: (() -> Unit)? = null) {
        desiredEnabled = enabled
        _isEnabled.value = enabled
        if (!enabled) {
            dnsCache.clear()
        }

        scope.launch {
            if (enabled) {
                val port = runCatching {
                    synchronized(proxyStateLock) {
                        proxyServer.start()
                    }
                }.getOrElse { err ->
                    Log.w(TAG, "Failed to start LocalDohProxyServer: ${err.message}")
                    -1
                }

                mainHandler.post {
                    if (!desiredEnabled || port <= 0) {
                        onApplied?.invoke()
                        return@post
                    }
                    val supported = runCatching {
                        WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
                    }.getOrDefault(false)
                    if (!supported) {
                        onApplied?.invoke()
                        return@post
                    }
                    val proxyConfig = ProxyConfig.Builder()
                        .addProxyRule("127.0.0.1:$port")
                        .addBypassRule("localhost")
                        .addBypassRule("127.0.0.1")
                        .addBypassRule("[::1]")
                        .addBypassRule("<local>")
                        .build()
                    val applied = runCatching {
                        ProxyController.getInstance().setProxyOverride(
                            proxyConfig,
                            ContextCompat.getMainExecutor(context)
                        ) {
                            onApplied?.invoke()
                        }
                        true
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to apply WebView proxy override: ${err.message}")
                    }.getOrDefault(false)
                    if (!applied) {
                        onApplied?.invoke()
                    }
                }
            } else {
                mainHandler.post {
                    if (desiredEnabled) {
                        onApplied?.invoke()
                        return@post
                    }
                    val supported = runCatching {
                        WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
                    }.getOrDefault(false)
                    if (!supported) {
                        stopProxyServerAsync()
                        onApplied?.invoke()
                        return@post
                    }
                    val cleared = runCatching {
                        ProxyController.getInstance().clearProxyOverride(
                            ContextCompat.getMainExecutor(context)
                        ) {
                            stopProxyServerAsync()
                            onApplied?.invoke()
                        }
                        true
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to clear WebView proxy override: ${err.message}")
                    }.getOrDefault(false)
                    if (!cleared) {
                        stopProxyServerAsync()
                        onApplied?.invoke()
                    }
                }
            }
        }
    }

    private fun stopProxyServerAsync() {
        scope.launch {
            if (!desiredEnabled) {
                synchronized(proxyStateLock) {
                    if (!desiredEnabled) {
                        proxyServer.stop()
                    }
                }
            }
        }
    }

    private fun resolveForProxy(host: String): List<InetAddress> {
        val cleanHost = host.trim().removeSurrounding("[", "]")
        if (cleanHost.isEmpty()) throw UnknownHostException("Blank host")
        if (shouldBypassDoH(cleanHost) || !_isEnabled.value) {
            return sortIpv4First(Dns.SYSTEM.lookup(cleanHost))
        }
        return resolveViaDoHWithFallback(cleanHost)
    }

    private fun resolveViaDoHWithFallback(hostname: String): List<InetAddress> {
        val normalized = hostname.trim().removeSurrounding("[", "]")
            .lowercase(Locale.ROOT)
            .trimEnd('.')
        if (normalized.isEmpty()) throw UnknownHostException("Blank host")

        val now = System.currentTimeMillis()
        dnsCache[normalized]?.let { entry ->
            if (now < entry.expiresAtMs && entry.addresses.isNotEmpty()) {
                return entry.addresses
            }
        }

        return try {
            val resolved = sortIpv4First(dohResolver.lookup(normalized))
            if (resolved.isNotEmpty()) {
                if (dnsCache.size >= MAX_CACHE_ENTRIES) {
                    pruneCache(now)
                }
                dnsCache[normalized] = CachedDnsEntry(
                    addresses = resolved,
                    expiresAtMs = now + CACHE_TTL_MS
                )
            }
            resolved
        } catch (dohError: UnknownHostException) {
            Log.w(TAG, "1.1.1.1 DoH lookup failed for $normalized (${dohError.message}); falling back to system DNS")
            sortIpv4First(Dns.SYSTEM.lookup(normalized))
        } catch (err: Exception) {
            Log.w(TAG, "1.1.1.1 DoH error for $normalized (${err.message}); falling back to system DNS")
            sortIpv4First(Dns.SYSTEM.lookup(normalized))
        }
    }

    private fun pruneCache(now: Long) {
        val iterator = dnsCache.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now >= entry.value.expiresAtMs) {
                iterator.remove()
            }
        }
        if (dnsCache.size >= MAX_CACHE_ENTRIES) {
            dnsCache.clear()
        }
    }

    private fun sortIpv4First(addresses: List<InetAddress>): List<InetAddress> {
        if (addresses.size <= 1) return addresses
        return addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
    }

    private fun shouldBypassDoH(hostname: String): Boolean {
        val clean = hostname.trim().removeSurrounding("[", "]").lowercase(Locale.ROOT).trimEnd('.')
        if (clean.isEmpty()) return true
        if (clean == "localhost" || clean == "localhost.localdomain" || clean.endsWith(".local")) {
            return true
        }
        if (IPV4_LITERAL_REGEX.matches(clean)) {
            val parts = clean.split('.')
            if (parts.all { (it.toIntOrNull() ?: -1) in 0..255 }) {
                return true
            }
        }
        if (clean.contains(':')) {
            return true
        }
        return false
    }
}
