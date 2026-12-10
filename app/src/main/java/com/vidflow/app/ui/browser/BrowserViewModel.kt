package com.vidflow.app.ui.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.FileOutputStream
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vidflow.app.data.network.SecureDnsManager
import com.vidflow.app.data.preferences.BrowsingDataCleaner
import com.vidflow.app.data.preferences.UserPreferencesRepository
import com.vidflow.app.util.UrlUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

data class LongPressedLinkInfo(
    val url: String,
    val title: String? = null
)

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "about:blank",
    val title: String = "New Tab",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val blockedCount: Int = 0
)

data class BrowserUiState(
    val tabs: List<BrowserTab> = emptyList(),
    val activeTabId: String = "",
    val activeTab: BrowserTab? = null,
    val detectedVideosForActiveTab: List<DetectedVideo> = emptyList(),
    val isSiteShieldEnabled: Boolean = true,
    val disabledShieldDomains: Set<String> = emptySet(),
    val adBlockingEnabled: Boolean = true,
    val popupBlockingEnabled: Boolean = true,
    val secureDnsEnabled: Boolean = false,
    val isPopupBlockedNotification: String? = null,
    val filterRulesCount: Int = 0
) {
    val isEffectiveShieldActive: Boolean
        get() = adBlockingEnabled && isSiteShieldEnabled
}

@HiltViewModel
class BrowserViewModel @Inject constructor(
    val adBlockEngine: AdBlockEngine,
    val videoSnifferEngine: VideoSnifferEngine,
    val shieldStateHolder: ShieldStateHolder,
    val secureDnsManager: SecureDnsManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val browsingDataCleaner: BrowsingDataCleaner,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val prefs by lazy {
        runCatching {
            context.getSharedPreferences("vidflow_browser_tabs_store", Context.MODE_PRIVATE)
        }.getOrNull()
    }

    private val initialTab = BrowserTab()
    private val _tabs = MutableStateFlow<List<BrowserTab>>(listOf(initialTab))
    private val _activeTabId = MutableStateFlow<String>(initialTab.id)

    // Tab ID -> List of Detected Videos on that tab
    private val tabDetectedVideos = ConcurrentHashMap<String, MutableList<DetectedVideo>>()

    // Tab ID -> Set of deduplication keys currently being probed so we don't launch duplicate probes
    private val tabPendingProbeUrls = ConcurrentHashMap<String, MutableSet<String>>()

    // Tab ID -> Set of deduplication keys identified as VAST/ad video URLs for that tab
    private val tabKnownAdUrls = ConcurrentHashMap<String, MutableSet<String>>()

    // Tab ID -> Live authoritative top-level URL & per-tab blocked request counts (safe for WebView IO thread)
    private val tabCurrentUrls = ConcurrentHashMap<String, String>()
    private val tabBlockedCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val dirtyBlockedTabIds = ConcurrentHashMap.newKeySet<String>()
    private val blockedFlushScheduled = AtomicBoolean(false)
    private var blockedCountFlushJob: Job? = null
    private var persistTabsJob: Job? = null

    // Per-tab page generation & parent jobs so stale metadata probes never leak across navigations
    private val tabPageGeneration = ConcurrentHashMap<String, AtomicInteger>()
    private val tabProbeParentJobs = ConcurrentHashMap<String, Job>()

    // Tab ID -> Live WebView instance so switching BottomNav or switching tabs never reloads or blanks out!
    val liveWebViews = ConcurrentHashMap<String, WebView>()

    // Tab ID -> Saved WebView state Bundle fallback
    val tabWebViewBundles = ConcurrentHashMap<String, Bundle>()

    // Tab ID -> Captured Thumbnail Bitmap for Chrome Tab Grid Switcher
    val tabPreviewBitmaps = ConcurrentHashMap<String, Bitmap>()

    private val tabPreviewsDir by lazy { File(context.cacheDir, "tab_previews").apply { mkdirs() } }
    private val tabAccessOrder = java.util.concurrent.CopyOnWriteArrayList<String>()

    private val _detectedVideosFlow = MutableStateFlow<List<DetectedVideo>>(emptyList())
    private val _isPopupBlockedNotification = MutableStateFlow<String?>(null)

    private val _longPressedLink = MutableStateFlow<LongPressedLinkInfo?>(null)
    val longPressedLink: StateFlow<LongPressedLinkInfo?> = _longPressedLink.asStateFlow()
    private var lastLongPressTimestamp = 0L

    fun onLinkLongPressed(url: String, title: String? = null) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true))) {
            return
        }
        val now = System.currentTimeMillis()
        val current = _longPressedLink.value
        if (now - lastLongPressTimestamp < 320L && current?.url == cleanUrl) {
            if (current.title.isNullOrBlank() && !title.isNullOrBlank()) {
                _longPressedLink.value = LongPressedLinkInfo(cleanUrl, title.trim())
            }
            return
        }
        lastLongPressTimestamp = now
        _longPressedLink.value = LongPressedLinkInfo(cleanUrl, title?.trim()?.takeIf { it.isNotBlank() })
    }

    fun dismissLongPressedLink() {
        _longPressedLink.value = null
    }

    private var popupDismissJob: Job? = null

    init {
        restoreTabsFromDisk()
        viewModelScope.launch {
            browsingDataCleaner.clearEvents.collect {
                clearBrowsingDataInternal()
            }
        }
    }

    private val initialShield = shieldStateHolder.snapshot

    val uiState: StateFlow<BrowserUiState> = combine(
        combine(
            _tabs,
            _activeTabId,
            _detectedVideosFlow,
            shieldStateHolder.state
        ) { tabs, activeId, detectedVideos, shieldCfg ->
            val currentTab = tabs.firstOrNull { it.id == activeId } ?: tabs.firstOrNull()
            val currentUrl = currentTab?.url ?: ""

            BrowserUiState(
                tabs = tabs,
                activeTabId = currentTab?.id ?: "",
                activeTab = currentTab,
                detectedVideosForActiveTab = detectedVideos,
                isSiteShieldEnabled = shieldCfg.isShieldEnabledForUrl(currentUrl),
                disabledShieldDomains = shieldCfg.disabledShieldDomains,
                adBlockingEnabled = shieldCfg.adBlockingEnabled,
                popupBlockingEnabled = shieldCfg.popupBlockingEnabled
            )
        },
        _isPopupBlockedNotification,
        adBlockEngine.filterRulesCount,
        secureDnsManager.isEnabled
    ) { baseState, popupNotif, filterRules, secureDnsEnabled ->
        baseState.copy(
            isPopupBlockedNotification = popupNotif,
            filterRulesCount = filterRules,
            secureDnsEnabled = secureDnsEnabled
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BrowserUiState(
            tabs = _tabs.value,
            activeTabId = _activeTabId.value,
            activeTab = _tabs.value.firstOrNull { it.id == _activeTabId.value } ?: _tabs.value.firstOrNull(),
            isSiteShieldEnabled = initialShield.isShieldEnabledForUrl(
                _tabs.value.firstOrNull { it.id == _activeTabId.value }?.url ?: ""
            ),
            disabledShieldDomains = initialShield.disabledShieldDomains,
            adBlockingEnabled = initialShield.adBlockingEnabled,
            popupBlockingEnabled = initialShield.popupBlockingEnabled,
            secureDnsEnabled = secureDnsManager.isEnabled.value
        )
    )

    fun isShieldEnabledForUrl(url: String): Boolean {
        return shieldStateHolder.snapshot.isShieldEnabledForUrl(url)
    }

    fun setAuthoritativeTabUrl(tabId: String, url: String) {
        val clean = url.trim()
        if (clean.isBlank() || clean == "about:blank") return
        tabCurrentUrls[tabId] = clean
        if (_activeTabId.value == tabId) {
            shieldStateHolder.activePageUrl = clean
        }
    }

    fun getAuthoritativeTabUrl(tabId: String): String {
        return tabCurrentUrls[tabId]
            ?: _tabs.value.firstOrNull { it.id == tabId }?.url.orEmpty()
    }

    fun resetTabBlockedCount(tabId: String) {
        dirtyBlockedTabIds.remove(tabId)
        tabBlockedCounts[tabId]?.set(0)
        _tabs.update { list ->
            list.map { if (it.id == tabId && it.blockedCount != 0) it.copy(blockedCount = 0) else it }
        }
    }

    fun recordTabBlocked(tabId: String) {
        tabBlockedCounts.computeIfAbsent(tabId) { AtomicInteger(0) }.incrementAndGet()
        dirtyBlockedTabIds.add(tabId)
        scheduleBlockedCountFlush()
    }

    private fun scheduleBlockedCountFlush() {
        if (!blockedFlushScheduled.compareAndSet(false, true)) return
        blockedCountFlushJob = viewModelScope.launch {
            try {
                delay(250L)
                val flushedIds = dirtyBlockedTabIds.toSet()
                if (flushedIds.isNotEmpty()) {
                    dirtyBlockedTabIds.removeAll(flushedIds)
                    _tabs.update { list ->
                        list.map { tab ->
                            if (tab.id in flushedIds) {
                                val latest = tabBlockedCounts[tab.id]?.get() ?: tab.blockedCount
                                if (tab.blockedCount != latest) tab.copy(blockedCount = latest) else tab
                            } else {
                                tab
                            }
                        }
                    }
                }
            } finally {
                blockedFlushScheduled.set(false)
                if (dirtyBlockedTabIds.isNotEmpty()) {
                    scheduleBlockedCountFlush()
                }
            }
        }
    }

    private fun cancelTabProbesAndBumpGeneration(tabId: String) {
        tabPageGeneration.computeIfAbsent(tabId) { AtomicInteger(0) }.incrementAndGet()
        tabProbeParentJobs.remove(tabId)?.cancel()
        tabPendingProbeUrls[tabId]?.clear()
    }

    private fun restoreTabsFromDisk() {
        runCatching {
            val sp = prefs ?: return
            val rawJson = sp.getString("saved_tabs_json", null) ?: return
            val savedActiveId = sp.getString("saved_active_tab_id", null)
            val arr = JSONArray(rawJson)
            val restored = mutableListOf<BrowserTab>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                val url = obj.optString("url", "about:blank").ifBlank { "about:blank" }
                val title = obj.optString("title", "New Tab").ifBlank { "New Tab" }
                val host = UrlUtils.extractHost(url)
                restored.add(
                    BrowserTab(
                        id = id,
                        url = url,
                        title = title,
                        blockedCount = 0
                    )
                )
                if (url.isNotBlank() && url != "about:blank") {
                    tabCurrentUrls[id] = url
                }
                tabDetectedVideos.putIfAbsent(id, mutableListOf())
            }
            if (restored.isNotEmpty()) {
                _tabs.value = restored
                val targetActive = if (savedActiveId != null && restored.any { it.id == savedActiveId }) {
                    savedActiveId
                } else {
                    restored.last().id
                }
                _activeTabId.value = targetActive
                shieldStateHolder.activePageUrl = tabCurrentUrls[targetActive].orEmpty()
                for (tab in restored) {
                    tabAccessOrder.add(tab.id)
                }
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        val files = tabPreviewsDir.listFiles { _, name -> name.startsWith("preview_") && name.endsWith(".jpg") }
                        files?.forEach { file ->
                            val tabId = file.name.removePrefix("preview_").removeSuffix(".jpg")
                            if (tabId.isNotBlank() && !tabPreviewBitmaps.containsKey(tabId)) {
                                val bmp = BitmapFactory.decodeFile(file.absolutePath)
                                if (bmp != null) {
                                    tabPreviewBitmaps[tabId] = bmp
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun persistTabsToDisk() {
        persistTabsJob?.cancel()
        persistTabsJob = viewModelScope.launch {
            delay(300L)
            val currentTabs = _tabs.value
            val activeId = _activeTabId.value
            withContext(Dispatchers.IO) {
                writeTabsSnapshotToPrefs(currentTabs, activeId)
            }
        }
    }

    private fun writeTabsSnapshotToPrefs(currentTabs: List<BrowserTab>, activeId: String) {
        runCatching {
            val sp = prefs ?: return
            val arr = JSONArray()
            for (tab in currentTabs) {
                val obj = JSONObject().apply {
                    put("id", tab.id)
                    put("url", tab.url)
                    put("title", tab.title)
                }
                arr.put(obj)
            }
            sp.edit()
                .putString("saved_tabs_json", arr.toString())
                .putString("saved_active_tab_id", activeId)
                .apply()
        }
    }

    fun saveTabPreview(tabId: String, bitmap: Bitmap) {
        if (tabId.isBlank() || bitmap.isRecycled) return
        viewModelScope.launch(Dispatchers.Default) {
            runCatching {
                val scaled = scaleThumbnailIfNeeded(bitmap, 540)
                tabPreviewBitmaps[tabId] = scaled
                withContext(Dispatchers.IO) {
                    val file = File(tabPreviewsDir, "preview_$tabId.jpg")
                    FileOutputStream(file).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 78, fos)
                        fos.flush()
                    }
                }
            }
        }
    }

    fun getTabPreview(tabId: String): Bitmap? {
        val inMem = tabPreviewBitmaps[tabId]
        if (inMem != null && !inMem.isRecycled) return inMem
        val file = File(tabPreviewsDir, "preview_$tabId.jpg")
        if (file.exists()) {
            val decoded = runCatching {
                BitmapFactory.decodeFile(file.absolutePath)
            }.getOrNull()
            if (decoded != null) {
                tabPreviewBitmaps[tabId] = decoded
                return decoded
            }
        }
        return null
    }

    private fun scaleThumbnailIfNeeded(bitmap: Bitmap, maxDimension: Int = 540): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDimension && height <= maxDimension) return bitmap
        val scale = if (width > height) {
            maxDimension.toFloat() / width
        } else {
            maxDimension.toFloat() / height
        }
        val newWidth = (width * scale).toInt().coerceAtLeast(1)
        val newHeight = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    fun openNewTab(url: String = "about:blank", switchToTab: Boolean = true) {
        val newTab = BrowserTab(
            url = url,
            title = if (url == "about:blank") "New Tab" else UrlUtils.extractHost(url).ifBlank { url }
        )
        tabDetectedVideos[newTab.id] = mutableListOf()
        if (url.isNotBlank() && url != "about:blank") {
            tabCurrentUrls[newTab.id] = url
        }
        tabAccessOrder.add(newTab.id)
        _tabs.update { it + newTab }
        if (switchToTab) {
            selectTab(newTab.id)
        } else {
            persistTabsToDisk()
        }
    }

    private fun detachAndReleaseWebViewContext(wv: WebView) {
        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
        (wv.context as? android.content.MutableContextWrapper)?.baseContext = context
    }

    fun closeTab(tabId: String) {
        // Clean up WebView & preview resources for closed tab
        runCatching {
            liveWebViews.remove(tabId)?.apply {
                detachAndReleaseWebViewContext(this)
                stopLoading()
                destroy()
            }
            tabWebViewBundles.remove(tabId)
            tabPreviewBitmaps.remove(tabId)
            tabPendingProbeUrls.remove(tabId)
            tabKnownAdUrls.remove(tabId)
        }
        tabAccessOrder.remove(tabId)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                File(tabPreviewsDir, "preview_$tabId.jpg").delete()
            }
        }

        val currentTabs = _tabs.value
        if (currentTabs.size <= 1) {
            // Keep at least one tab open
            val freshTab = BrowserTab()
            tabAccessOrder.clear()
            tabProbeParentJobs.keys.toList().forEach { cancelTabProbesAndBumpGeneration(it) }
            tabPageGeneration.clear()
            dirtyBlockedTabIds.clear()
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    tabPreviewsDir.listFiles()?.forEach { it.delete() }
                }
            }
            tabDetectedVideos.clear()
            tabPendingProbeUrls.clear()
            tabKnownAdUrls.clear()
            tabCurrentUrls.clear()
            tabBlockedCounts.clear()
            tabDetectedVideos[freshTab.id] = mutableListOf()
            _tabs.value = listOf(freshTab)
            selectTab(freshTab.id)
            persistTabsToDisk()
            return
        }

        cancelTabProbesAndBumpGeneration(tabId)
        tabPageGeneration.remove(tabId)
        dirtyBlockedTabIds.remove(tabId)
        tabDetectedVideos.remove(tabId)
        tabCurrentUrls.remove(tabId)
        tabBlockedCounts.remove(tabId)
        val filtered = currentTabs.filter { it.id != tabId }
        _tabs.value = filtered

        if (_activeTabId.value == tabId) {
            val nextActive = filtered.lastOrNull()?.id ?: ""
            selectTab(nextActive)
        } else {
            persistTabsToDisk()
        }
    }

    fun selectTab(tabId: String) {
        _activeTabId.value = tabId
        shieldStateHolder.activePageUrl = tabCurrentUrls[tabId]
            ?: _tabs.value.firstOrNull { it.id == tabId }?.url.orEmpty()
        tabAccessOrder.remove(tabId)
        tabAccessOrder.add(tabId)
        val currentList = tabDetectedVideos[tabId] ?: mutableListOf()
        synchronized(currentList) {
            sortAndEmitDetectedVideos(currentList)
        }
        persistTabsToDisk()
        enforceWebViewMemoryLimit(tabId)
    }

    fun enforceWebViewMemoryLimit(activeTabId: String, maxLiveWebViews: Int = 3) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                enforceWebViewMemoryLimit(activeTabId, maxLiveWebViews)
            }
            return
        }

        // Pause background WebViews to freeze GPU/CPU; resume active WebView
        liveWebViews.forEach { (id, wv) ->
            if (id == activeTabId) {
                runCatching { wv.onResume() }
            } else {
                runCatching { wv.onPause() }
            }
        }

        if (liveWebViews.size <= maxLiveWebViews) return

        // Evict least-recently-used webviews not equal to activeTabId
        val candidatesToEvict = tabAccessOrder
            .filter { it != activeTabId && liveWebViews.containsKey(it) }
            .take(liveWebViews.size - maxLiveWebViews)

        for (evictId in candidatesToEvict) {
            val wv = liveWebViews.remove(evictId) ?: continue
            runCatching {
                if (!tabPreviewBitmaps.containsKey(evictId)) {
                    captureWebViewBitmap(wv)?.let { bmp ->
                        saveTabPreview(evictId, bmp)
                    }
                }
                val bundle = Bundle()
                wv.saveState(bundle)
                tabWebViewBundles[evictId] = bundle

                detachAndReleaseWebViewContext(wv)
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
    }

    private fun captureWebViewBitmap(wv: WebView): Bitmap? {
        if (wv.width <= 0 || wv.height <= 0) return null
        return runCatching {
            val scale = 0.35f
            val w = (wv.width * scale).toInt().coerceAtLeast(1)
            val h = (wv.height * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            val canvas = android.graphics.Canvas(bmp)
            canvas.scale(scale, scale)
            canvas.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
            wv.draw(canvas)
            bmp
        }.getOrNull()
    }

    fun updateTabUrl(tabId: String, newUrl: String) {
        val trimmed = newUrl.trim()
        if (trimmed.isBlank()) return
        val existingTab = _tabs.value.firstOrNull { it.id == tabId }
        val previousUrl = existingTab?.url

        // Never let an initial "about:blank" event from a newly created WebView overwrite a saved URL!
        if (trimmed == "about:blank" && previousUrl != null && previousUrl != "about:blank" && previousUrl.isNotBlank()) {
            return
        }

        // Reset detected videos for this tab if navigating to a different page
        if (previousUrl != null && previousUrl != "about:blank" && !isSamePage(previousUrl, trimmed)) {
            cancelTabProbesAndBumpGeneration(tabId)
            tabDetectedVideos[tabId]?.clear()
            tabKnownAdUrls[tabId]?.clear()
            if (_activeTabId.value == tabId) {
                _detectedVideosFlow.value = emptyList()
            }
        }

        if (trimmed != "about:blank") {
            setAuthoritativeTabUrl(tabId, trimmed)
        }

        val host = UrlUtils.extractHost(trimmed)
        val tabBlocked = tabBlockedCounts[tabId]?.get() ?: 0

        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    val updatedTitle = if (trimmed == "about:blank") {
                        "New Tab"
                    } else if (tab.title == "New Tab" || tab.title == "about:blank") {
                        host.ifBlank { trimmed }
                    } else {
                        tab.title
                    }
                    tab.copy(url = trimmed, title = updatedTitle, blockedCount = tabBlocked)
                } else tab
            }
        }
        persistTabsToDisk()
    }

    fun navigateToNewTabState(tabId: String) {
        cancelTabProbesAndBumpGeneration(tabId)
        dirtyBlockedTabIds.remove(tabId)
        tabDetectedVideos[tabId]?.clear()
        tabKnownAdUrls[tabId]?.clear()
        tabCurrentUrls.remove(tabId)
        tabBlockedCounts.remove(tabId)
        if (_activeTabId.value == tabId) {
            _detectedVideosFlow.value = emptyList()
            shieldStateHolder.activePageUrl = ""
        }
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(url = "about:blank", title = "New Tab", isLoading = false, progress = 0, canGoBack = false, blockedCount = 0)
                } else tab
            }
        }
        persistTabsToDisk()
    }

    fun updateTabTitle(tabId: String, title: String) {
        if (title.isBlank() || title == "about:blank") return
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) tab.copy(title = title) else tab
            }
        }
        persistTabsToDisk()
    }

    fun updateTabProgress(tabId: String, isLoading: Boolean, progress: Int) {
        val tabBlocked = tabBlockedCounts[tabId]?.get() ?: 0
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(isLoading = isLoading, progress = progress, blockedCount = tabBlocked)
                } else tab
            }
        }
    }

    fun updateTabNavigation(tabId: String, canGoBack: Boolean, canGoForward: Boolean) {
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(canGoBack = canGoBack, canGoForward = canGoForward)
                } else tab
            }
        }
    }

    fun toggleSiteShield(onUpdated: ((nowEnabled: Boolean) -> Unit)? = null) {
        val activeTab = uiState.value.activeTab ?: return
        val activeUrl = getAuthoritativeTabUrl(activeTab.id).ifBlank { activeTab.url }
        val host = UrlUtils.extractHost(activeUrl)
        if (host.isEmpty()) return
        viewModelScope.launch {
            val updated = preferencesRepository.toggleSiteShield(host)
            shieldStateHolder.updateDisabledDomains(updated)
            val nowEnabled = shieldStateHolder.snapshot.isShieldEnabledForUrl(activeUrl)
            if (nowEnabled) {
                resetTabBlockedCount(activeTab.id)
            }
            onUpdated?.invoke(nowEnabled)
        }
    }

    fun enableGlobalAdBlocking(onUpdated: (() -> Unit)? = null) {
        viewModelScope.launch {
            shieldStateHolder.updateAdBlocking(true)
            preferencesRepository.setAdBlockingEnabled(true)
            onUpdated?.invoke()
        }
    }

    fun toggleSecureDns(onApplied: ((nowEnabled: Boolean) -> Unit)? = null) {
        val nextEnabled = !secureDnsManager.isEnabled.value
        secureDnsManager.applyEnabledState(nextEnabled) {
            onApplied?.invoke(nextEnabled)
        }
        viewModelScope.launch {
            preferencesRepository.setSecureDnsEnabled(nextEnabled)
        }
    }

    private val distinguishingQueryKeys = setOf(
        "itag", "url", "src", "file", "vid", "id", "video_id",
        "item_id", "bvid", "cid", "aid", "v", "key", "hash", "media_id"
    )

    /**
     * Computes a canonical deduplication key for a stream URL so that different resolutions (`itag=...`),
     * proxy query parameters (`?url=...`), or PHP/API endpoint IDs (`vid=...`, `bvid=...`, `cid=...`)
     * are never collapsed into the same key before merging.
     */
    private fun streamDedupKey(url: String): String {
        val base = url.substringBefore('?').substringBefore('#')
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return base
        val distinguishing = query.split('&')
            .mapNotNull { param ->
                val eqIdx = param.indexOf('=')
                if (eqIdx <= 0) return@mapNotNull null
                val key = param.substring(0, eqIdx).lowercase(Locale.ROOT)
                val value = param.substring(eqIdx + 1)
                if (key in distinguishingQueryKeys && value.isNotEmpty()) key to value else null
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
        return buildString {
            append(base)
            for ((k, v) in distinguishing) {
                append('|').append(k).append('=').append(v)
            }
        }
    }

    fun markAdCandidateUrl(adUrl: String, tabId: String = _activeTabId.value) {
        val trimmed = adUrl.trim()
        if (trimmed.isBlank() || !UrlUtils.isSafePublicHttpUrl(trimmed)) return
        val targetTabId = tabId.ifBlank { _activeTabId.value }
        val key = streamDedupKey(trimmed)
        tabKnownAdUrls.computeIfAbsent(targetTabId) { ConcurrentHashMap.newKeySet() }.add(key)

        val currentList = tabDetectedVideos[targetTabId] ?: return
        synchronized(currentList) {
            val removed = currentList.removeAll { video ->
                streamDedupKey(video.url) == key ||
                    video.variants.any { v -> streamDedupKey(v.url) == key }
            }
            if (removed && _activeTabId.value == targetTabId) {
                sortAndEmitDetectedVideos(currentList)
            }
        }
    }

    fun onMediaCandidateDetected(
        candidateUrl: String,
        pageUrl: String,
        pageTitle: String?,
        cookies: String?,
        userAgent: String?,
        isDrm: Boolean = false,
        contentType: String? = null,
        contentLength: Long = 0L,
        resolutionHint: String? = null,
        durationHintSec: Double = 0.0,
        tabId: String = _activeTabId.value
    ) {
        if (!UrlUtils.isSafePublicHttpUrl(candidateUrl)) return
        val targetTabId = tabId.ifBlank { _activeTabId.value }
        val rawDedupKey = streamDedupKey(candidateUrl.trim())
        if (tabKnownAdUrls[targetTabId]?.contains(rawDedupKey) == true) return

        val existingCount = tabDetectedVideos[targetTabId]?.let { list ->
            synchronized(list) { list.size }
        } ?: 0
        if (existingCount >= 50) return

        val activeTabTitle = _tabs.value.firstOrNull { it.id == targetTabId }?.title?.takeIf {
            it.isNotBlank() && it != "New Tab" && it != "about:blank"
        }
        val effectivePageTitle = pageTitle?.takeIf { it.isNotBlank() && it != "about:blank" } ?: activeTabTitle

        val inspected = videoSnifferEngine.inspectUrl(
            candidateUrl = candidateUrl,
            pageUrl = pageUrl,
            pageTitle = effectivePageTitle,
            cookies = cookies,
            userAgent = userAgent,
            contentTypeHint = contentType,
            contentLengthHint = contentLength,
            isDrmHint = isDrm,
            resolutionHint = resolutionHint,
            durationHintSec = durationHintSec
        ) ?: return

        if (inspected.isAdOrTinyClip) return

        val dedupKey = streamDedupKey(inspected.url)
        if (tabKnownAdUrls[targetTabId]?.contains(dedupKey) == true) return

        val currentList = tabDetectedVideos.computeIfAbsent(targetTabId) { mutableListOf() }
        val pendingSet = tabPendingProbeUrls.computeIfAbsent(targetTabId) { ConcurrentHashMap.newKeySet() }

        synchronized(currentList) {
            if (currentList.size >= 50) return
            val existingIdx = currentList.indexOfFirst { video ->
                video.id == inspected.id ||
                    streamDedupKey(video.url) == dedupKey ||
                    video.variants.any { v -> streamDedupKey(v.url) == dedupKey }
            }
            if (existingIdx != -1) {
                val existing = currentList[existingIdx]
                val activeTabUrl = _tabs.value.firstOrNull { it.id == targetTabId }?.url
                val newReferer = inspected.referer?.takeIf { it.isNotBlank() }
                val existingReferer = existing.referer?.takeIf { it.isNotBlank() }
                val hasBetterReferer = newReferer != null && (
                    existingReferer == null ||
                        (newReferer != existingReferer &&
                            newReferer != activeTabUrl &&
                            (existingReferer == activeTabUrl || existingReferer == existing.pageUrl))
                    )
                val newCookies = inspected.cookies?.takeIf { it.isNotBlank() }
                val hasBetterCookies = newCookies != null && newCookies != existing.cookies
                if (hasBetterReferer || hasBetterCookies) {
                    currentList[existingIdx] = existing.copy(
                        referer = if (hasBetterReferer) newReferer else existing.referer,
                        cookies = if (hasBetterCookies) newCookies else existing.cookies
                    )
                    if (_activeTabId.value == targetTabId) {
                        sortAndEmitDetectedVideos(currentList)
                    }
                }
                return
            }
        }

        // Check if this is an unambiguous media stream (e.g. .mp4, .m3u8, .m3u, .flv, .m4v, .mov, .webm, .mkv, videoplayback, or DRM)
        // vs a speculative obfuscated URL (/playlist, /manifest, workers.dev) that needs probe verification first.
        val lowerUrl = inspected.url.lowercase(Locale.ROOT)
        val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
        val isUnambiguousMedia = inspected.isDrmOrUnsupported ||
            cleanPath.endsWith(".mp4") ||
            cleanPath.endsWith(".m3u8") ||
            cleanPath.endsWith(".m3u") ||
            cleanPath.endsWith(".flv") ||
            cleanPath.endsWith(".f4v") ||
            cleanPath.endsWith(".m4v") ||
            cleanPath.endsWith(".mov") ||
            cleanPath.endsWith(".webm") ||
            cleanPath.endsWith(".mkv") ||
            lowerUrl.contains(".m3u8") ||
            lowerUrl.contains("videoplayback") ||
            lowerUrl.contains("mime=video") ||
            lowerUrl.contains("mime_type=video") ||
            lowerUrl.contains("mime_type%3dvideo") ||
            inspected.sizeBytes >= 200_000L ||
            inspected.durationSec > 0.0

        if (isUnambiguousMedia) {
            synchronized(currentList) {
                val alreadyExists = currentList.any { video ->
                    video.id == inspected.id ||
                        streamDedupKey(video.url) == dedupKey ||
                        video.variants.any { v -> streamDedupKey(v.url) == dedupKey }
                }
                if (!alreadyExists && currentList.size < 50) {
                    currentList.add(inspected)
                    if (_activeTabId.value == targetTabId) {
                        sortAndEmitDetectedVideos(currentList)
                    }
                }
            }
        }

        if (!inspected.isDrmOrUnsupported) {
            if (!pendingSet.add(dedupKey)) return
            val probeGen = tabPageGeneration.computeIfAbsent(targetTabId) { AtomicInteger(0) }.get()
            val probeParentJob = tabProbeParentJobs.compute(targetTabId) { _, existing ->
                if (existing != null && existing.isActive) {
                    existing
                } else {
                    SupervisorJob(viewModelScope.coroutineContext[Job])
                }
            }!!
            viewModelScope.launch(probeParentJob) {
                try {
                    val probed = videoSnifferEngine.probeMetadata(inspected)
                    if (tabPageGeneration[targetTabId]?.get() != probeGen) {
                        return@launch
                    }
                    val probedLower = probed.url.lowercase(Locale.ROOT)
                    val probedCleanPath = probedLower.substringBefore('?').substringBefore('#')
                    val isExplicitHls = probedLower.contains(".m3u8") ||
                        probedCleanPath.endsWith(".m3u") ||
                        probed.mimeType.contains("mpegurl", ignoreCase = true)

                    // If this was a speculative obfuscated URL and probing did not confirm it as HLS or video, drop it
                    if (!isUnambiguousMedia && !isExplicitHls && probed.sizeBytes <= 0L && !probed.mimeType.startsWith("video/", ignoreCase = true)) {
                        return@launch
                    }

                    val isAd = probed.isAdOrTinyClip ||
                        tabKnownAdUrls[targetTabId]?.contains(dedupKey) == true ||
                        tabKnownAdUrls[targetTabId]?.contains(streamDedupKey(probed.url)) == true ||
                        videoSnifferEngine.isLikelyAdVideo(probed.url, probed.sizeBytes, probed.durationSec)

                    if (isAd) {
                        synchronized(currentList) {
                            if (tabPageGeneration[targetTabId]?.get() != probeGen) {
                                return@synchronized
                            }
                            val removed = currentList.removeAll { it.id == inspected.id || streamDedupKey(it.url) == dedupKey }
                            if (removed && _activeTabId.value == targetTabId) {
                                sortAndEmitDetectedVideos(currentList)
                            }
                        }
                        return@launch
                    }

                    synchronized(currentList) {
                        if (tabPageGeneration[targetTabId]?.get() != probeGen) {
                            return@synchronized
                        }
                        val idx = currentList.indexOfFirst { video ->
                            video.id == inspected.id ||
                                streamDedupKey(video.url) == dedupKey ||
                                video.variants.any { v -> v.id == inspected.id || streamDedupKey(v.url) == dedupKey }
                        }
                        if (idx != -1) {
                            val existing = currentList[idx]
                            if (existing.id == inspected.id && existing.variants.size <= 1) {
                                val bestReferer = existing.referer?.takeIf { it.isNotBlank() && it != existing.pageUrl }
                                    ?: probed.referer?.takeIf { it.isNotBlank() }
                                    ?: existing.referer
                                val bestCookies = existing.cookies?.takeIf { it.isNotBlank() } ?: probed.cookies
                                currentList[idx] = probed.copy(referer = bestReferer, cookies = bestCookies)
                            } else if (currentList.size < 50) {
                                currentList.add(probed)
                            }
                        } else if (currentList.size < 50) {
                            currentList.add(probed)
                        }
                        if (_activeTabId.value == targetTabId) {
                            sortAndEmitDetectedVideos(currentList)
                        }
                    }
                } finally {
                    pendingSet.remove(dedupKey)
                }
            }
        }
    }

    private fun sortAndEmitDetectedVideos(list: MutableList<DetectedVideo>) {
        mergeSameMediaVideos(list)
        // Preserve stable insertion order among downloadable videos so cards never jump around
        // while probes finish, keeping only DRM/unsupported items at the bottom.
        val validItems = list.filter { !it.isDrmOrUnsupported }
        val drmItems = list.filter { it.isDrmOrUnsupported }
        list.clear()
        list.addAll(validItems)
        list.addAll(drmItems)
        _detectedVideosFlow.value = list.toList()
    }

    private fun mergeSameMediaVideos(list: MutableList<DetectedVideo>) {
        if (list.size <= 1) return

        val drmItems = list.filter { it.isDrmOrUnsupported }
        val downloadableItems = list.filter { !it.isDrmOrUnsupported }
        if (downloadableItems.size <= 1) return

        // LinkedHashMap via groupBy preserves first-seen insertion order of each media group
        val grouped = downloadableItems.groupBy { video ->
            val pageKey = video.pageUrl.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
            val hostKey = video.sourceHost.lowercase(Locale.ROOT)
            val cleanUrlPath = video.url.lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
            val isHls = video.url.lowercase(Locale.ROOT).contains(".m3u8") ||
                cleanUrlPath.endsWith(".m3u") ||
                video.mimeType.contains("mpegurl", ignoreCase = true) ||
                video.qualityLabel.contains("HLS", ignoreCase = true)
            val mediaStem = normalizeMediaStem(video.title, video.fileName, video.url)
            "$pageKey|$hostKey|$isHls|$mediaStem"
        }

        val mergedList = mutableListOf<DetectedVideo>()
        for ((_, group) in grouped) {
            if (group.size == 1) {
                mergedList.add(group.first())
                continue
            }

            // Preserve the first-detected item's ID so Compose LazyColumn item key remains stable
            val stableFirst = group.first()

            val allVariants = mutableListOf<VideoVariant>()
            for (item in group) {
                if (item.variants.isNotEmpty()) {
                    allVariants.addAll(item.variants)
                } else {
                    allVariants.add(
                        VideoVariant(
                            id = item.id,
                            url = item.url,
                            resolution = item.resolution.ifBlank { item.qualityLabel },
                            height = item.height,
                            sizeBytes = item.sizeBytes,
                            fileName = item.fileName,
                            mimeType = item.mimeType
                        )
                    )
                }
            }

            val dedupedByUrl = allVariants
                .groupBy { streamDedupKey(it.url) }
                .map { (_, variantsForUrl) ->
                    variantsForUrl.maxWithOrNull(
                        compareBy<VideoVariant> { it.sizeBytes }
                            .thenBy { it.height }
                    ) ?: variantsForUrl.first()
                }
                .sortedWith(
                    compareByDescending<VideoVariant> { it.height }
                        .thenByDescending { it.sizeBytes }
                )

            val primaryBase = group.maxWithOrNull(
                compareBy<DetectedVideo> { it.height }
                    .thenBy { it.sizeBytes }
            ) ?: stableFirst

            val formattedVariants = if (dedupedByUrl.size > 1) {
                dedupedByUrl.mapIndexed { index, v ->
                    val label = v.resolution.takeIf { it.isNotBlank() && it != "MP4" }
                        ?: if (v.height > 0) "${v.height}p" else "Source ${index + 1}"
                    val updatedFileName = videoSnifferEngine.buildFileNameWithResolution(
                        baseFileName = v.fileName.ifBlank { primaryBase.fileName },
                        resolution = label
                    )
                    v.copy(resolution = label, fileName = updatedFileName)
                }
            } else {
                dedupedByUrl
            }

            val bestVariant = formattedVariants.first()
            val bestCleanPath = bestVariant.url.lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
            val isHls = bestVariant.url.lowercase(Locale.ROOT).contains(".m3u8") ||
                bestCleanPath.endsWith(".m3u") ||
                bestVariant.mimeType.contains("mpegurl", ignoreCase = true)
            val bestRes = bestVariant.resolution.takeIf { it.isNotBlank() } ?: primaryBase.resolution
            val qualityText = when {
                isHls && bestRes.isNotBlank() -> "$bestRes HLS"
                isHls -> "HLS Stream"
                bestRes.isNotBlank() && !bestRes.contains("MP4", ignoreCase = true) -> "$bestRes MP4"
                else -> primaryBase.qualityLabel
            }

            mergedList.add(
                primaryBase.copy(
                    id = stableFirst.id,
                    url = bestVariant.url,
                    fileName = bestVariant.fileName.ifBlank { primaryBase.fileName },
                    sizeBytes = bestVariant.sizeBytes.takeIf { it > 0L } ?: primaryBase.sizeBytes,
                    mimeType = bestVariant.mimeType,
                    resolution = bestRes,
                    height = bestVariant.height,
                    qualityLabel = qualityText,
                    variants = formattedVariants,
                    isPrimaryMovie = primaryBase.isPrimaryMovie || bestVariant.height >= 720 || bestVariant.sizeBytes > 5_000_000L
                )
            )
        }

        list.clear()
        list.addAll(mergedList)
        list.addAll(drmItems)
    }

    private fun normalizeMediaStem(title: String, fileName: String, url: String): String {
        val raw = title.ifBlank { fileName.substringBeforeLast('.') }.ifBlank {
            url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
        }
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("(?<!\\d)(2160|1440|1080|720|540|480|360|240)[pP]?(?!\\d)"), "")
            .replace(Regex("\\b(4k|uhd|fhd|hd|sd)\\b"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), "")
            .ifBlank { "media" }
    }

    fun onPopupBlocked(url: String) {
        _isPopupBlockedNotification.value = "Pop-up blocked: ${url.take(45)}"
        popupDismissJob?.cancel()
        popupDismissJob = viewModelScope.launch {
            delay(3500)
            _isPopupBlockedNotification.value = null
        }
    }

    fun dismissPopupBlockedNotification() {
        popupDismissJob?.cancel()
        _isPopupBlockedNotification.value = null
    }

    private fun clearBrowsingDataInternal() {
        tabProbeParentJobs.keys.toList().forEach { cancelTabProbesAndBumpGeneration(it) }
        tabPageGeneration.clear()
        dirtyBlockedTabIds.clear()
        runCatching {
            liveWebViews.values.forEach { wv ->
                detachAndReleaseWebViewContext(wv)
                wv.stopLoading()
                wv.clearCache(true)
                wv.clearHistory()
                wv.destroy()
            }
            liveWebViews.clear()
            tabWebViewBundles.clear()
            tabPreviewBitmaps.clear()
            tabPendingProbeUrls.clear()
            tabKnownAdUrls.clear()
        }
        tabAccessOrder.clear()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                tabPreviewsDir.listFiles()?.forEach { it.delete() }
            }
        }
        tabDetectedVideos.clear()
        tabCurrentUrls.clear()
        tabBlockedCounts.clear()
        shieldStateHolder.activePageUrl = ""
        shieldStateHolder.updateDisabledDomains(emptySet())
        _detectedVideosFlow.value = emptyList()
        adBlockEngine.resetBlockedCounts()

        val freshTab = BrowserTab()
        tabDetectedVideos[freshTab.id] = mutableListOf()
        _tabs.value = listOf(freshTab)
        _activeTabId.value = freshTab.id
        persistTabsToDisk()

        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        runCatching {
            WebStorage.getInstance().deleteAllData()
        }

        viewModelScope.launch {
            preferencesRepository.clearBrowsingPreferences()
        }
    }

    override fun onCleared() {
        super.onCleared()
        persistTabsJob?.cancel()
        writeTabsSnapshotToPrefs(_tabs.value, _activeTabId.value)
        tabProbeParentJobs.values.forEach { it.cancel() }
        tabProbeParentJobs.clear()
        runCatching {
            liveWebViews.values.forEach { wv ->
                detachAndReleaseWebViewContext(wv)
                wv.destroy()
            }
            liveWebViews.clear()
        }
    }

    private fun isSamePage(url1: String, url2: String): Boolean {
        val clean1 = url1.substringBefore('#').removeSuffix("/")
        val clean2 = url2.substringBefore('#').removeSuffix("/")
        return clean1.equals(clean2, ignoreCase = true)
    }
}
