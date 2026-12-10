package com.vidflow.app.ui.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.vidflow.app.ui.components.VidFlowIcons
import com.vidflow.app.ui.components.pressScale
import com.vidflow.app.ui.theme.AppShapes
import com.vidflow.app.ui.theme.Durations
import com.vidflow.app.ui.theme.Easings
import com.vidflow.app.ui.theme.PressScale
import com.vidflow.app.ui.theme.Sizes
import com.vidflow.app.ui.theme.Spacing
import com.vidflow.app.ui.theme.Springs
import com.vidflow.app.ui.theme.TabularNumbers
import com.vidflow.app.ui.theme.VidFlowTheme
import com.vidflow.app.util.BlockedDomains
import com.vidflow.app.util.UrlUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

private val ShieldIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VidFlowShield",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            moveTo(12f, 2f)
            lineTo(4f, 5f)
            verticalLineTo(11f)
            curveTo(4f, 16.5f, 7.4f, 21.6f, 12f, 23f)
            curveTo(16.6f, 21.6f, 20f, 16.5f, 20f, 11f)
            verticalLineTo(5f)
            lineTo(12f, 2f)
            close()
            moveTo(12f, 7f)
            verticalLineTo(17f)
        }
    }.build()
}

/**
 * JavaScript injected to guarantee 100% reliable link long-press detection
 * on modern websites with complex nested DOM elements, custom touch handlers, or shadow DOM.
 */
private const val SNIFFER_INJECTION_JS = """
(function() {
    if (window.__vidflowLinkHandlerInstalled) {
        if (window.__vidflowEnsureViewport) window.__vidflowEnsureViewport();
        return;
    }
    if (!window.VidFlowBridge && window.VidFlowSniffer) {
        window.VidFlowBridge = window.VidFlowSniffer;
    }

    function extractLinkFromNode(startNode) {
        try {
            var node = startNode;
            var depth = 0;
            while (node && node !== document && node !== document.documentElement && depth < 8) {
                if (node.nodeType === 1) {
                    var tag = (node.tagName || '').toUpperCase();
                    if (tag === 'A' || tag === 'AREA') {
                        var rawHref = node.getAttribute('href') || node.href;
                        if (rawHref && typeof rawHref === 'string') {
                            var trimmed = rawHref.trim();
                            if (trimmed && trimmed !== '#' && trimmed.toLowerCase().indexOf('javascript:') !== 0) {
                                var resolved = node.href || trimmed;
                                try {
                                    resolved = new URL(trimmed, window.location.href).href;
                                } catch (_) {}
                                if (resolved && (resolved.indexOf('http://') === 0 || resolved.indexOf('https://') === 0)) {
                                    var text = (node.innerText || node.textContent || node.getAttribute('title') || node.getAttribute('aria-label') || '').trim();
                                    if (text.length > 140) text = text.substring(0, 140);
                                    return { url: resolved, text: text };
                                }
                            }
                        }
                    }
                }
                node = node.parentNode || node.host;
                depth++;
            }
        } catch (e) {}
        return null;
    }

    function isEditableOrControl(el) {
        try {
            var node = el;
            var depth = 0;
            while (node && node !== document && depth < 4) {
                if (node.nodeType === 1) {
                    var tag = (node.tagName || '').toUpperCase();
                    if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' ||
                        tag === 'VIDEO' || tag === 'AUDIO' || tag === 'CANVAS' || tag === 'BUTTON' ||
                        node.isContentEditable) {
                        return true;
                    }
                    if (typeof node.matches === 'function' &&
                        node.matches('[role="slider"], [role="button"], .vjs-control-bar, .dplayer-controller, .art-bottom, .plyr__controls, .jw-controls, .xgplayer-controls')) {
                        return true;
                    }
                }
                node = node.parentNode || node.host;
                depth++;
            }
        } catch (_) {}
        return false;
    }

    function hasActiveSelection() {
        try {
            var sel = window.getSelection ? window.getSelection() : null;
            return !!(sel && sel.toString().trim().length > 0);
        } catch (_) {
            return false;
        }
    }

    window.__vidflowFindLinkAtPoint = function(x, y) {
        try {
            if (typeof document.elementsFromPoint === 'function') {
                var els = document.elementsFromPoint(x, y);
                if (els && els.length) {
                    for (var i = 0; i < els.length; i++) {
                        var found = extractLinkFromNode(els[i]);
                        if (found) return JSON.stringify(found);
                    }
                }
            }
            var el = document.elementFromPoint(x, y);
            var singleFound = extractLinkFromNode(el);
            if (singleFound) return JSON.stringify(singleFound);
        } catch(e) {}
        return "";
    };

    function enableViewportPinchZoom() {
        try {
            var metas = document.querySelectorAll('meta[name="viewport"], meta[name="VIEWPORT"]');
            if (metas && metas.length > 0) {
                for (var i = 0; i < metas.length; i++) {
                    var meta = metas[i];
                    var content = meta.getAttribute('content') || '';
                    var updated = content
                        .replace(/user-scalable\s*=\s*(no|0|false)/gi, 'user-scalable=yes')
                        .replace(/maximum-scale\s*=\s*[0-9.]+/gi, 'maximum-scale=5.0')
                        .replace(/minimum-scale\s*=\s*[0-9.]+/gi, 'minimum-scale=0.25');
                    if (updated.toLowerCase().indexOf('user-scalable') === -1) {
                        updated = updated ? (updated + ', user-scalable=yes') : 'width=device-width, initial-scale=1.0, user-scalable=yes';
                    }
                    if (updated.toLowerCase().indexOf('maximum-scale') === -1) {
                        updated = updated + ', maximum-scale=5.0';
                    }
                    if (meta.getAttribute('content') !== updated) {
                        meta.setAttribute('content', updated);
                    }
                }
            }
            var styleId = 'vidflow-force-zoom-style';
            if ((document.head || document.documentElement) && !document.getElementById(styleId)) {
                var style = document.createElement('style');
                style.id = styleId;
                style.textContent =
                    'html, body { touch-action: auto !important; } ' +
                    'body, main, article, section, div, p, span, a, li, td, th, dd, dt, blockquote, pre, code, h1, h2, h3, h4, h5, h6, label, em, strong, b, i, font { ' +
                        '-webkit-user-select: text !important; ' +
                        'user-select: text !important; ' +
                        '-webkit-touch-callout: default !important; ' +
                    '} ' +
                    'button, [role="button"], [role="slider"], input[type="button"], input[type="submit"], video, audio, canvas, svg, ' +
                    '.vjs-control-bar, .vjs-control-bar *, .dplayer-controller, .dplayer-controller *, .art-bottom, .art-bottom *, ' +
                    '.plyr__controls, .plyr__controls *, .jw-controls, .jw-controls *, .xgplayer-controls, .xgplayer-controls * { ' +
                        '-webkit-user-select: none !important; ' +
                        'user-select: none !important; ' +
                    '}';
                (document.head || document.documentElement).appendChild(style);
            }
            try {
                if (document.onselectstart) document.onselectstart = null;
                if (document.body && document.body.onselectstart) document.body.onselectstart = null;
                if (document.oncontextmenu) document.oncontextmenu = null;
                if (document.body && document.body.oncontextmenu) document.body.oncontextmenu = null;
            } catch (_) {}
        } catch (e) {}
    }
    window.__vidflowEnsureViewport = enableViewportPinchZoom;
    enableViewportPinchZoom();

    if (!window.__vidflowViewportObserverInstalled && window.MutationObserver) {
        var vpTarget = document.head || document.documentElement;
        if (vpTarget) {
            window.__vidflowViewportObserverInstalled = true;
            try {
                var vpObserver = new MutationObserver(function(mutations) {
                    var relevant = false;
                    for (var i = 0; i < mutations.length; i++) {
                        var m = mutations[i];
                        if (m.type === 'attributes') {
                            var t = m.target;
                            if (t && t.tagName === 'META' && ((t.getAttribute('name') || '').toLowerCase() === 'viewport')) {
                                relevant = true;
                                break;
                            }
                        } else if ((m.addedNodes && m.addedNodes.length) || (m.removedNodes && m.removedNodes.length)) {
                            relevant = true;
                            break;
                        }
                    }
                    if (!relevant) return;
                    if (window.__vidflowVpTimer) clearTimeout(window.__vidflowVpTimer);
                    window.__vidflowVpTimer = setTimeout(enableViewportPinchZoom, 250);
                });
                vpObserver.observe(vpTarget, {
                    childList: true,
                    subtree: vpTarget === document.head,
                    attributes: true,
                    attributeFilter: ['content']
                });
            } catch (e) {}
        }
    }

    if (window.__vidflowLinkHandlerInstalled) return;
    window.__vidflowLinkHandlerInstalled = true;

    function triggerBridgeWithLink(found, e) {
        if (!found || !found.url) return false;
        var bridge = window.VidFlowBridge || window.VidFlowSniffer;
        if (bridge && typeof bridge.onLinkLongPressed === 'function') {
            if (e && e.preventDefault) {
                try { e.preventDefault(); } catch (_) {}
            }
            if (e && e.stopPropagation) {
                try { e.stopPropagation(); } catch (_) {}
            }
            bridge.onLinkLongPressed(found.url, found.text || "");
            return true;
        }
        return false;
    }

    window.addEventListener('selectstart', function(e) {
        if (!isEditableOrControl(e.target)) {
            try { e.stopPropagation(); } catch (_) {}
        }
    }, true);

    window.addEventListener('copy', function(e) {
        if (hasActiveSelection() && !isEditableOrControl(e.target)) {
            try { e.stopPropagation(); } catch (_) {}
        }
    }, true);

    window.addEventListener('contextmenu', function(e) {
        if (hasActiveSelection() || isEditableOrControl(e.target)) {
            try { e.stopPropagation(); } catch (_) {}
            return;
        }
        var found = extractLinkFromNode(e.target);
        if (found) {
            triggerBridgeWithLink(found, e);
        } else {
            try { e.stopPropagation(); } catch (_) {}
        }
    }, true);
})();
"""

/**
 * Static non-media extensions skipped during request sniffing unless explicit video query params exist.
 */
private val STATIC_ASSET_EXTENSIONS = listOf(
    ".ts", ".m4s", ".js", ".css", ".png", ".jpg", ".jpeg", ".gif",
    ".webp", ".svg", ".woff", ".woff2", ".ico"
)

private fun hasExplicitVideoQueryParams(lowerUrl: String): Boolean {
    return lowerUrl.contains("mime=video") ||
        lowerUrl.contains("mime%3dvideo") ||
        lowerUrl.contains("mime_type=video") ||
        lowerUrl.contains("mime_type%3dvideo") ||
        lowerUrl.contains("m3u8=") ||
        lowerUrl.contains("type=m3u8") ||
        lowerUrl.contains("format=m3u8") ||
        lowerUrl.contains("format=mp4") ||
        lowerUrl.contains("videoplayback")
}

private fun isMediaCandidateRequest(
    url: String,
    acceptHeader: String? = null,
    rangeHeader: String? = null
): Boolean {
    val lowerUrl = url.lowercase(Locale.ROOT)
    val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
    if (lowerUrl.contains("kind=thumbs") ||
        lowerUrl.contains("kind=thumb") ||
        cleanPath.endsWith(".vtt") ||
        cleanPath.endsWith(".srt")
    ) {
        return false
    }
    if (STATIC_ASSET_EXTENSIONS.any { cleanPath.endsWith(it) } && !hasExplicitVideoQueryParams(lowerUrl)) {
        return false
    }
    return cleanPath.endsWith(".mp4") || lowerUrl.contains(".mp4") ||
        cleanPath.endsWith(".m3u8") || lowerUrl.contains(".m3u8") ||
        cleanPath.endsWith(".m3u") || cleanPath.contains(".m3u/") ||
        cleanPath.endsWith(".flv") || lowerUrl.contains(".flv") ||
        cleanPath.endsWith(".f4v") ||
        cleanPath.endsWith(".m4v") || lowerUrl.contains(".m4v") ||
        cleanPath.endsWith(".mov") || lowerUrl.contains(".mov") ||
        cleanPath.endsWith(".webm") || lowerUrl.contains(".webm") ||
        cleanPath.endsWith(".mkv") || lowerUrl.contains(".mkv") ||
        cleanPath.endsWith(".mpd") || lowerUrl.contains(".mpd") ||
        cleanPath.endsWith(".ism") || lowerUrl.contains(".ism") ||
        acceptHeader?.contains("video", ignoreCase = true) == true ||
        acceptHeader?.contains("mpegurl", ignoreCase = true) == true ||
        rangeHeader?.startsWith("bytes=", ignoreCase = true) == true ||
        lowerUrl.contains("mime=video") ||
        lowerUrl.contains("mime%3dvideo") ||
        lowerUrl.contains("mime_type=video") ||
        lowerUrl.contains("mime_type%3dvideo") ||
        lowerUrl.contains("videoplayback") ||
        lowerUrl.contains("playlist") ||
        lowerUrl.contains("master") ||
        lowerUrl.contains("/hls/") ||
        lowerUrl.contains("/m3u8") ||
        lowerUrl.contains("m3u8=") ||
        lowerUrl.contains("type=m3u8") ||
        lowerUrl.contains("format=m3u8") ||
        lowerUrl.contains("format=mp4") ||
        lowerUrl.contains("get_file") ||
        lowerUrl.contains("douyinvod") ||
        lowerUrl.contains("bilivideo") ||
        lowerUrl.contains("xhscdn") ||
        lowerUrl.contains("weibocdn") ||
        lowerUrl.contains("kwimgs")
}

private fun inferMediaContentTypeHint(
    url: String,
    acceptHeader: String? = null,
    rangeHeader: String? = null
): String? {
    val lowerUrl = url.lowercase(Locale.ROOT)
    val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
    return when {
        cleanPath.endsWith(".m3u8") || lowerUrl.contains(".m3u8") ||
            cleanPath.endsWith(".m3u") || cleanPath.contains(".m3u/") ||
            lowerUrl.contains("/m3u8") || lowerUrl.contains("m3u8=") ||
            lowerUrl.contains("type=m3u8") || lowerUrl.contains("format=m3u8") ||
            acceptHeader?.contains("mpegurl", ignoreCase = true) == true -> "application/x-mpegurl"
        cleanPath.endsWith(".flv") || cleanPath.endsWith(".f4v") || lowerUrl.contains(".flv") -> "video/x-flv"
        cleanPath.endsWith(".mov") || lowerUrl.contains(".mov") -> "video/quicktime"
        cleanPath.endsWith(".webm") || lowerUrl.contains(".webm") -> "video/webm"
        cleanPath.endsWith(".mkv") || lowerUrl.contains(".mkv") -> "video/x-matroska"
        cleanPath.endsWith(".mp4") || cleanPath.endsWith(".m4v") ||
            lowerUrl.contains("format=mp4") ||
            lowerUrl.contains("mime=video") || lowerUrl.contains("mime%3dvideo") ||
            lowerUrl.contains("mime_type=video") || lowerUrl.contains("mime_type%3dvideo") ||
            lowerUrl.contains("videoplayback") ||
            acceptHeader?.contains("video", ignoreCase = true) == true ||
            rangeHeader?.startsWith("bytes=", ignoreCase = true) == true -> "video/mp4"
        else -> null
    }
}

/**
 * Built-in Google Chrome-styled privacy browser featuring:
 * - Bottom Omnibox bar (URL pill + Privacy Shield) and dedicated 5-button toolbar
 * - 100% reliable DOM-aware long-press link detection and Chrome-style modal popup
 * - Select-all URL text on bar focus for fast thumb navigation
 * - Disk-backed tab preview cache with LRU memory management
 * - Chrome-style animated 2-column Tab Grid Switcher
 * - Detected videos floating action button and download modal sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun BrowserScreen(
    modifier: Modifier = Modifier,
    viewModel: BrowserViewModel = hiltViewModel(),
    onDownloadVideo: (DetectedVideo) -> Unit = {},
    onNavigateToSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsState()
    val activeTab = uiState.activeTab
    val activeTabId = uiState.activeTabId

    var urlInput by remember { mutableStateOf(TextFieldValue("")) }
    var isUrlBarFocused by remember { mutableStateOf(false) }
    var wasUrlBarFocused by remember { mutableStateOf(false) }
    var pendingSelectAllOnFocus by remember { mutableStateOf(false) }
    val urlBarFocusRequester = remember { FocusRequester() }

    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val navInsets = WindowInsets.navigationBars.union(WindowInsets.tappableElement)
    val minBottomPx = remember(density) { with(density) { 10.dp.roundToPx() } }
    // Mirrors VidFlowBottomBar's content height (Sizes.navBar).
    val barContentPx = remember(density) { with(density) { com.vidflow.app.ui.theme.Sizes.navBar.roundToPx() } }
    val isKeyboardOpen by remember(density, imeInsets, navInsets) {
        androidx.compose.runtime.derivedStateOf {
            val imePx = imeInsets.getBottom(density)
            val safeNavPx = maxOf(navInsets.getBottom(density), minBottomPx)
            imePx > (barContentPx + safeNavPx)
        }
    }

    var showShieldDialog by remember { mutableStateOf(false) }
    var showTabSwitcher by remember { mutableStateOf(false) }
    var showVideoSheet by remember { mutableStateOf(false) }

    val longPressedLink by viewModel.longPressedLink.collectAsState()

    LaunchedEffect(longPressedLink) {
        if (longPressedLink != null) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Helper to get or create a live WebView for a given tabId
    fun getOrCreateWebViewForTab(ctx: Context, tab: BrowserTab): WebView {
        val existing = viewModel.liveWebViews[tab.id]
        if (existing != null) {
            (existing.context as? MutableContextWrapper)?.baseContext = ctx
            existing.settings.setSupportZoom(true)
            existing.settings.builtInZoomControls = true
            existing.settings.displayZoomControls = false
            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(existing, true)
                existing.onResume()
                existing.evaluateJavascript(SNIFFER_INJECTION_JS, null)
            }
            return existing
        }

        val appCtx = ctx.applicationContext ?: ctx
        val newWebView = WebView(MutableContextWrapper(ctx)).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true
            isLongClickable = true
            isClickable = true
            isHapticFeedbackEnabled = true

            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mediaPlaybackRequiresUserGesture = false
            settings.setSupportMultipleWindows(true)
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            }
            val cachedUserAgent = settings.userAgentString
            val boundTabId = tab.id

            val touchGate = object {
                @Volatile var lastTouchDownUptimeMs: Long = 0L
                @Volatile var longPressAllowedUntilMs: Long = 0L
            }

            fun probeAndTriggerAnchorLink(
                wv: WebView,
                hitResult: WebView.HitTestResult,
                cssX: Int,
                cssY: Int
            ) {
                touchGate.longPressAllowedUntilMs = SystemClock.uptimeMillis() + 1500L
                val hitExtra = hitResult.extra
                if (hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE &&
                    !hitExtra.isNullOrBlank() &&
                    UrlUtils.isSafePublicHttpUrl(hitExtra)
                ) {
                    viewModel.onLinkLongPressed(hitExtra, null)
                }
                val handler = Handler(Looper.getMainLooper()) { msg ->
                    val linkUrl = msg.data.getString("url") ?: hitExtra
                    val linkTitle = msg.data.getString("title")?.takeIf { it.isNotBlank() }
                    if (!linkUrl.isNullOrBlank() && UrlUtils.isSafePublicHttpUrl(linkUrl)) {
                        viewModel.onLinkLongPressed(linkUrl, linkTitle)
                    }
                    true
                }
                wv.requestFocusNodeHref(handler.obtainMessage())

                wv.evaluateJavascript("window.__vidflowFindLinkAtPoint ? window.__vidflowFindLinkAtPoint($cssX, $cssY) : ''") { resultJson ->
                    if (!resultJson.isNullOrBlank() && resultJson != "null" && resultJson != "\"\"") {
                        try {
                            val raw = if (resultJson.startsWith("\"") && resultJson.endsWith("\"")) {
                                JSONTokener(resultJson).nextValue().toString()
                            } else {
                                resultJson
                            }
                            val json = JSONObject(raw)
                            val url = json.optString("url")
                            val text = json.optString("text")
                            if (url.isNotBlank() && UrlUtils.isSafePublicHttpUrl(url)) {
                                viewModel.onLinkLongPressed(url, text.takeIf { it.isNotBlank() })
                            }
                        } catch (_: Exception) {}
                    }
                }
            }

            var lastTouchDownX = 0f
            var lastTouchDownY = 0f
            var rawTouchStartRawX = 0f
            var rawTouchStartRawY = 0f
            var isMultiTouchGesture = false

            setOnTouchListener { v, event ->
                val wv = v as? WebView
                val effectiveScale = wv?.scale?.takeIf { it > 0f }
                    ?: v.resources.displayMetrics.density.coerceAtLeast(1f)
                val touchSlopPx = android.view.ViewConfiguration.get(v.context).scaledTouchSlop
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        if (!v.hasFocus()) {
                            v.requestFocus()
                        }
                        isMultiTouchGesture = false
                        touchGate.lastTouchDownUptimeMs = SystemClock.uptimeMillis()
                        lastTouchDownX = event.x / effectiveScale
                        lastTouchDownY = event.y / effectiveScale
                        rawTouchStartRawX = event.x
                        rawTouchStartRawY = event.y
                    }
                    android.view.MotionEvent.ACTION_POINTER_DOWN -> {
                        isMultiTouchGesture = true
                        touchGate.lastTouchDownUptimeMs = 0L
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        if (event.pointerCount > 1) {
                            isMultiTouchGesture = true
                            touchGate.lastTouchDownUptimeMs = 0L
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        if (event.pointerCount > 1 ||
                            kotlin.math.abs(event.x - rawTouchStartRawX) > touchSlopPx ||
                            kotlin.math.abs(event.y - rawTouchStartRawY) > touchSlopPx
                        ) {
                            touchGate.lastTouchDownUptimeMs = 0L
                        }
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        touchGate.lastTouchDownUptimeMs = 0L
                    }
                }
                false
            }

            setOnLongClickListener { view ->
                if (isMultiTouchGesture) return@setOnLongClickListener false
                val wv = view as? WebView ?: return@setOnLongClickListener false
                val hitResult = wv.hitTestResult
                val isLinkHit = hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                if (!isLinkHit) {
                    // Allow Chromium native long-press text selection + floating ActionMode toolbar
                    return@setOnLongClickListener false
                }
                touchGate.longPressAllowedUntilMs = SystemClock.uptimeMillis() + 1500L
                probeAndTriggerAnchorLink(wv, hitResult, lastTouchDownX.toInt(), lastTouchDownY.toInt())
                true
            }

            val bridgeObject = object {
                @JavascriptInterface
                fun onVideoDetected(url: String, title: String, isDrm: Boolean) {
                    onVideoDetected(url, title, isDrm, null, 0.0, null)
                }

                @JavascriptInterface
                fun onVideoDetected(url: String, title: String, isDrm: Boolean, resHint: String?) {
                    onVideoDetected(url, title, isDrm, resHint, 0.0, null)
                }

                @JavascriptInterface
                fun onVideoDetected(
                    url: String,
                    title: String,
                    isDrm: Boolean,
                    resHint: String?,
                    durationSec: Double
                ) {
                    onVideoDetected(url, title, isDrm, resHint, durationSec, null)
                }

                @JavascriptInterface
                fun onVideoDetected(
                    url: String,
                    title: String,
                    isDrm: Boolean,
                    resHint: String?,
                    durationSec: Double,
                    mimeHint: String?
                ) {
                    if (!UrlUtils.isSafePublicHttpUrl(url)) return
                    post {
                        val cookies = runCatching {
                            CookieManager.getInstance().getCookie(url)
                        }.getOrNull()
                        viewModel.onMediaCandidateDetected(
                            candidateUrl = url,
                            pageUrl = this@apply.url ?: url,
                            pageTitle = title,
                            cookies = cookies,
                            userAgent = cachedUserAgent,
                            isDrm = isDrm,
                            contentType = mimeHint?.takeIf { it.isNotBlank() },
                            resolutionHint = resHint,
                            durationHintSec = durationSec,
                            tabId = boundTabId
                        )
                    }
                }

                @JavascriptInterface
                fun onAdVideoDetected(url: String) {
                    if (!UrlUtils.isSafePublicHttpUrl(url)) return
                    post {
                        viewModel.markAdCandidateUrl(url, boundTabId)
                    }
                }

                @JavascriptInterface
                fun onLinkLongPressed(url: String?, linkText: String?) {
                    if (url.isNullOrBlank() || !UrlUtils.isSafePublicHttpUrl(url)) return
                    val now = SystemClock.uptimeMillis()
                    val lastDown = touchGate.lastTouchDownUptimeMs
                    val allowedUntil = touchGate.longPressAllowedUntilMs
                    val inHoldWindow = (now <= allowedUntil) || (lastDown > 0L && (now - lastDown) in 350L..2500L)
                    if (!inHoldWindow) return
                    post {
                        viewModel.onLinkLongPressed(url, linkText)
                    }
                }
            }

            addJavascriptInterface(bridgeObject, "VidFlowBridge")
            addJavascriptInterface(bridgeObject, "VidFlowSniffer")

            webViewClient = object : WebViewClient() {
                var lastLoadResourceRescanMs = 0L
                var lastPreviewCaptureMs = 0L

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    val reqUrl = request.url.toString()
                    val isMainFrame = request.isForMainFrame
                    if (isMainFrame && reqUrl.isNotBlank() && reqUrl != "about:blank") {
                        viewModel.setAuthoritativeTabUrl(boundTabId, reqUrl)
                    }

                    val pageUrl = if (isMainFrame) {
                        reqUrl
                    } else {
                        viewModel.getAuthoritativeTabUrl(boundTabId)
                            .ifBlank { request.requestHeaders["Referer"].orEmpty() }
                    }
                    val cfg = viewModel.shieldStateHolder.snapshot
                    val isShieldOn = cfg.isShieldEnabledForUrl(pageUrl)

                    val shouldBlock = if (isMainFrame && !request.isRedirect) {
                        false
                    } else {
                        viewModel.adBlockEngine.shouldBlockRequest(
                            requestUrl = reqUrl,
                            pageUrl = pageUrl,
                            adBlockEnabled = cfg.adBlockingEnabled,
                            isSiteShieldEnabled = isShieldOn,
                            isPopupOrRedirect = isMainFrame && request.isRedirect
                        )
                    }
                    if (shouldBlock) {
                        viewModel.recordTabBlocked(boundTabId)
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }

                    val acceptHeader = request.requestHeaders["Accept"]
                    val rangeHeader = request.requestHeaders["Range"]
                    if (isMediaCandidateRequest(reqUrl, acceptHeader, rangeHeader)) {
                        val cookies = runCatching {
                            CookieManager.getInstance().getCookie(reqUrl)
                        }.getOrNull()
                        val userAgent = request.requestHeaders["User-Agent"] ?: cachedUserAgent
                        val contentTypeHint = inferMediaContentTypeHint(reqUrl, acceptHeader, rangeHeader)
                        post {
                            viewModel.onMediaCandidateDetected(
                                candidateUrl = reqUrl,
                                pageUrl = pageUrl.ifBlank { view.url ?: reqUrl },
                                pageTitle = view.title,
                                cookies = cookies,
                                userAgent = userAgent,
                                contentType = contentTypeHint,
                                tabId = boundTabId
                            )
                        }
                    }

                    return null
                }

                override fun onLoadResource(view: WebView, url: String) {
                    super.onLoadResource(view, url)
                    val cfg = viewModel.shieldStateHolder.snapshot
                    val pageUrl = viewModel.getAuthoritativeTabUrl(boundTabId)
                    if (viewModel.adBlockEngine.shouldBlockRequest(
                            requestUrl = url,
                            pageUrl = pageUrl,
                            adBlockEnabled = cfg.adBlockingEnabled,
                            isSiteShieldEnabled = cfg.isShieldEnabledForUrl(pageUrl),
                            recordMetric = false
                        )
                    ) {
                        return
                    }

                    if (isMediaCandidateRequest(url)) {
                        val cookies = runCatching {
                            CookieManager.getInstance().getCookie(url)
                        }.getOrNull()
                        viewModel.onMediaCandidateDetected(
                            candidateUrl = url,
                            pageUrl = pageUrl.ifBlank { view.url ?: url },
                            pageTitle = view.title,
                            cookies = cookies,
                            userAgent = cachedUserAgent,
                            contentType = inferMediaContentTypeHint(url),
                            tabId = boundTabId
                        )
                        val nowMs = SystemClock.uptimeMillis()
                        if (nowMs - lastLoadResourceRescanMs >= 1500L) {
                            lastLoadResourceRescanMs = nowMs
                            view.evaluateJavascript(viewModel.videoSnifferEngine.getLightweightRescanScript(), null)
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val url = request.url.toString()
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        if (request.isForMainFrame) {
                            val currentPageUrl = viewModel.getAuthoritativeTabUrl(boundTabId)
                                .ifBlank { view.url.orEmpty() }
                            val cfg = viewModel.shieldStateHolder.snapshot
                            val reqHost = UrlUtils.extractHost(url)
                            val pageHost = UrlUtils.extractHost(currentPageUrl)
                            val isCrossSite = reqHost.isNotEmpty() && pageHost.isNotEmpty() &&
                                !UrlUtils.isSameSiteOrSubdomain(reqHost, pageHost)
                            if (isCrossSite && viewModel.adBlockEngine.shouldBlockRequest(
                                    requestUrl = url,
                                    pageUrl = currentPageUrl,
                                    adBlockEnabled = cfg.adBlockingEnabled,
                                    isSiteShieldEnabled = cfg.isShieldEnabledForUrl(currentPageUrl),
                                    isPopupOrRedirect = true
                                )
                            ) {
                                viewModel.recordTabBlocked(boundTabId)
                                viewModel.onPopupBlocked(url)
                                return true
                            }
                            viewModel.setAuthoritativeTabUrl(boundTabId, url)
                        }
                        return false
                    }

                    if (!request.hasGesture()) {
                        return true
                    }

                    return runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, request.url).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                        true
                    }.getOrDefault(true)
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    lastPreviewCaptureMs = 0L
                    lastLoadResourceRescanMs = 0L
                    val currentUrl = url ?: ""
                    if (currentUrl.isNotBlank() && currentUrl != "about:blank") {
                        viewModel.setAuthoritativeTabUrl(boundTabId, currentUrl)
                        viewModel.resetTabBlockedCount(boundTabId)
                        viewModel.updateTabUrl(boundTabId, currentUrl)
                    }
                    viewModel.updateTabProgress(boundTabId, true, view.progress)
                    viewModel.updateTabNavigation(boundTabId, view.canGoBack(), view.canGoForward())
                    view.evaluateJavascript(viewModel.videoSnifferEngine.getDomVideoSnifferScript(), null)
                    view.evaluateJavascript(SNIFFER_INJECTION_JS, null)
                }

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    val currentUrl = url ?: ""
                    if (currentUrl.isNotBlank() && currentUrl != "about:blank") {
                        viewModel.setAuthoritativeTabUrl(boundTabId, currentUrl)
                        viewModel.updateTabUrl(boundTabId, currentUrl)
                        view.postDelayed({
                            if (viewModel.liveWebViews[boundTabId] === view) {
                                view.evaluateJavascript(viewModel.videoSnifferEngine.getDomVideoSnifferScript(), null)
                                view.evaluateJavascript(SNIFFER_INJECTION_JS, null)
                            }
                        }, 400L)
                    }
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    val currentUrl = url ?: ""
                    if (currentUrl.isNotBlank() && currentUrl != "about:blank") {
                        viewModel.setAuthoritativeTabUrl(boundTabId, currentUrl)
                        viewModel.updateTabUrl(boundTabId, currentUrl)
                    }
                    viewModel.updateTabProgress(boundTabId, false, 100)
                    viewModel.updateTabNavigation(boundTabId, view.canGoBack(), view.canGoForward())

                    val effectivePageUrl = currentUrl.takeIf { it.isNotBlank() && it != "about:blank" }
                        ?: viewModel.getAuthoritativeTabUrl(boundTabId)
                    if (viewModel.shieldStateHolder.snapshot.isEffectiveAdBlockEnabled(effectivePageUrl)) {
                        view.evaluateJavascript(viewModel.adBlockEngine.getCosmeticCssSelectorScript(effectivePageUrl), null)
                    } else {
                        view.evaluateJavascript(viewModel.adBlockEngine.getRemoveCosmeticCssScript(), null)
                    }
                    view.evaluateJavascript(viewModel.videoSnifferEngine.getDomVideoSnifferScript(), null)
                    view.evaluateJavascript(SNIFFER_INJECTION_JS, null)

                    // Capture a disk-backed thumbnail preview for the Chrome Tab Switcher on main-looper idle
                    view.postDelayed({
                        val nowMs = SystemClock.uptimeMillis()
                        val shouldCapture = !viewModel.tabPreviewBitmaps.containsKey(boundTabId) ||
                            (nowMs - lastPreviewCaptureMs >= 4_000L)
                        if (shouldCapture && view.isAttachedToWindow && viewModel.liveWebViews[boundTabId] === view) {
                            Looper.myQueue().addIdleHandler {
                                if (view.isAttachedToWindow && viewModel.liveWebViews[boundTabId] === view) {
                                    captureWebViewPreview(view)?.let { bmp ->
                                        lastPreviewCaptureMs = SystemClock.uptimeMillis()
                                        viewModel.saveTabPreview(boundTabId, bmp)
                                    }
                                }
                                false
                            }
                        }
                    }, 600L)
                }
            }

            var hasInjectedMidProgressForCurrentLoad = false
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    super.onProgressChanged(view, newProgress)
                    viewModel.updateTabProgress(boundTabId, newProgress < 100, newProgress)
                    if (newProgress < 20) {
                        hasInjectedMidProgressForCurrentLoad = false
                    } else if (newProgress >= 40 && !hasInjectedMidProgressForCurrentLoad) {
                        hasInjectedMidProgressForCurrentLoad = true
                        val currentPage = viewModel.getAuthoritativeTabUrl(boundTabId).ifBlank { view.url.orEmpty() }
                        if (viewModel.shieldStateHolder.snapshot.isEffectiveAdBlockEnabled(currentPage)) {
                            view.evaluateJavascript(viewModel.adBlockEngine.getCosmeticCssSelectorScript(currentPage), null)
                        }
                        view.evaluateJavascript(viewModel.videoSnifferEngine.getDomVideoSnifferScript(), null)
                        view.evaluateJavascript(SNIFFER_INJECTION_JS, null)
                    }
                }

                override fun onReceivedTitle(view: WebView, title: String?) {
                    super.onReceivedTitle(view, title)
                    if (!title.isNullOrBlank() && title != "about:blank") {
                        viewModel.updateTabTitle(boundTabId, title)
                    }
                }

                override fun onCreateWindow(
                    view: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean {
                    val cfg = viewModel.shieldStateHolder.snapshot
                    val pageUrl = viewModel.getAuthoritativeTabUrl(boundTabId).ifBlank { view.url.orEmpty() }
                    val isShieldOnForSite = cfg.isShieldEnabledForUrl(pageUrl)
                    if (cfg.popupBlockingEnabled && isShieldOnForSite && (!isUserGesture || isDialog)) {
                        viewModel.recordTabBlocked(boundTabId)
                        viewModel.onPopupBlocked(pageUrl.ifBlank { "Pop-up window" })
                        return false
                    }
                    if (resultMsg == null) return false
                    val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false

                    var handled = false
                    lateinit var tmpView: WebView
                    fun handlePopupTarget(target: String) {
                        if (handled) return
                        handled = true
                        val latestCfg = viewModel.shieldStateHolder.snapshot
                        val shieldOn = latestCfg.isShieldEnabledForUrl(pageUrl)
                        val isBlockedByShield = target.isNotBlank() && viewModel.adBlockEngine.shouldBlockRequest(
                            requestUrl = target,
                            pageUrl = pageUrl,
                            adBlockEnabled = latestCfg.adBlockingEnabled,
                            isSiteShieldEnabled = shieldOn,
                            isPopupOrRedirect = true
                        )
                        if (isBlockedByShield) {
                            viewModel.recordTabBlocked(boundTabId)
                            viewModel.onPopupBlocked(target)
                        } else if (UrlUtils.isSafePublicHttpUrl(target)) {
                            viewModel.openNewTab(target, switchToTab = true)
                        }
                        tmpView.post {
                            runCatching {
                                tmpView.stopLoading()
                                tmpView.destroy()
                            }
                        }
                    }

                    tmpView = WebView(appCtx).apply {
                        settings.javaScriptEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                wv: WebView,
                                request: WebResourceRequest
                            ): Boolean {
                                handlePopupTarget(request.url?.toString().orEmpty())
                                return true
                            }

                            override fun onPageStarted(wv: WebView, url: String?, favicon: Bitmap?) {
                                handlePopupTarget(url.orEmpty())
                                runCatching { wv.stopLoading() }
                            }
                        }
                        postDelayed({
                            if (!handled) {
                                handled = true
                                runCatching {
                                    stopLoading()
                                    destroy()
                                }
                            }
                        }, 5000L)
                    }
                    transport.webView = tmpView
                    resultMsg.sendToTarget()
                    return true
                }
            }

            // Restore saved state bundle or load persisted URL from disk
            val savedBundle = viewModel.tabWebViewBundles[boundTabId]
            if (savedBundle != null) {
                restoreState(savedBundle)
            }
            if ((url.isNullOrBlank() || url == "about:blank") && tab.url != "about:blank" && tab.url.isNotBlank()) {
                loadUrl(tab.url)
            }
            runCatching { onResume() }
        }

        viewModel.liveWebViews[tab.id] = newWebView
        viewModel.enforceWebViewMemoryLimit(tab.id)
        return newWebView
    }

    val activeWebView = remember(activeTabId, activeTab?.url) {
        activeTab?.let { getOrCreateWebViewForTab(context, it) }
    }

    // Sync address bar input with active tab URL when not actively focused
    LaunchedEffect(activeTab?.url, isUrlBarFocused) {
        if (!isUrlBarFocused) {
            val currentUrl = activeTab?.url ?: ""
            val displayUrl = if (currentUrl == "about:blank" || currentUrl.isBlank()) "" else currentUrl
            urlInput = TextFieldValue(text = displayUrl, selection = TextRange(displayUrl.length))
        }
    }

    // Enforce selection of all text when URL bar gains focus on a non-blank page
    LaunchedEffect(isUrlBarFocused) {
        if (isUrlBarFocused) {
            val isBlankStartPage = activeTab == null || activeTab.url == "about:blank" || activeTab.url.isBlank()
            if (!isBlankStartPage && urlInput.text.isNotBlank()) {
                delay(16L)
                if (urlInput.text.isNotBlank() && (pendingSelectAllOnFocus || urlInput.selection.collapsed)) {
                    urlInput = urlInput.copy(selection = TextRange(0, urlInput.text.length))
                    pendingSelectAllOnFocus = false
                }
            }
        }
    }

    // Handle system back navigation: URL bar focus -> Tab switcher -> WebView back history
    BackHandler(enabled = isUrlBarFocused || showTabSwitcher || activeTab?.canGoBack == true) {
        if (isUrlBarFocused) {
            isUrlBarFocused = false
            focusManager.clearFocus()
        } else if (showTabSwitcher) {
            showTabSwitcher = false
        } else {
            activeWebView?.goBack()
        }
    }

    // When BrowserScreen leaves composition or switches tabs, detach WebView immediately without blocking the UI thread
    DisposableEffect(activeTabId, activeWebView) {
        val appCtx = context.applicationContext ?: context
        onDispose {
            activeWebView?.let { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
                (wv.context as? MutableContextWrapper)?.baseContext = appCtx
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 4.dp)
        ) {
            // Main Web View Container / Google Chrome Start Page
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val isBlankTab = activeTab == null || activeTab.url == "about:blank" || activeTab.url.isBlank()

                // FrameLayout container that hosts the active tab's live WebView instance
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { container ->
                        val targetWv = activeWebView
                        if (targetWv != null) {
                            (targetWv.context as? MutableContextWrapper)?.baseContext = container.context
                            if (targetWv.parent !== container) {
                                (targetWv.parent as? ViewGroup)?.removeView(targetWv)
                                container.removeAllViews()
                                container.addView(
                                    targetWv,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                            if ((targetWv.url.isNullOrBlank() || targetWv.url == "about:blank") &&
                                activeTab != null && activeTab.url != "about:blank" && activeTab.url.isNotBlank()
                            ) {
                                targetWv.loadUrl(activeTab.url)
                            }
                        } else {
                            container.removeAllViews()
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Clean Google Chrome-inspired Start Page Overlay when on a New Tab ("about:blank")
                if (isBlankTab) {
                    BrowserStartPage(
                        isShieldActive = uiState.isEffectiveShieldActive,
                        isSecureDnsActive = uiState.secureDnsEnabled,
                        tabsCount = uiState.tabs.size,
                        onOpenTabs = {
                            showTabSwitcher = true
                        },
                        onPillClicked = {
                            urlBarFocusRequester.requestFocus()
                        }
                    )
                }

                val reduceMotion = VidFlowTheme.reduceMotion

                // Thin Linear Progress Indicator at the very top edge
                val isPageLoading = activeTab?.isLoading == true
                val targetLoadProgress = ((activeTab?.progress ?: 0) / 100f).coerceIn(0.05f, 1f)
                val animatedLoadProgress by animateFloatAsState(
                    targetValue = if (isPageLoading) targetLoadProgress else 1f,
                    animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
                    label = "webLoadProgress"
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = isPageLoading,
                    enter = fadeIn(tween(Durations.short2, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard)),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    LinearProgressIndicator(
                        progress = { animatedLoadProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent
                    )
                }

                // Pop-up Blocked Notification Toast
                var lastPopupMessage by remember { mutableStateOf("") }
                uiState.isPopupBlockedNotification?.let { lastPopupMessage = it }
                androidx.compose.animation.AnimatedVisibility(
                    visible = uiState.isPopupBlockedNotification != null,
                    enter = if (reduceMotion) {
                        fadeIn(tween(Durations.short3, easing = Easings.standard))
                    } else {
                        fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                            slideInVertically(animationSpec = Springs.smooth()) { -it / 2 }
                    },
                    exit = if (reduceMotion) {
                        fadeOut(tween(Durations.short3, easing = Easings.standard))
                    } else {
                        fadeOut(tween(Durations.short3, easing = Easings.emphasizedAccelerate)) +
                            slideOutVertically(animationSpec = tween(Durations.short3, easing = Easings.emphasizedAccelerate)) { -it / 2 }
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Card(
                        shape = AppShapes.full,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        elevation = CardDefaults.cardElevation(if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow),
                        modifier = Modifier.padding(top = Spacing.s12)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s4, top = Spacing.s4, bottom = Spacing.s4),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = ShieldIcon,
                                contentDescription = null,
                                tint = VidFlowTheme.colors.warning,
                                modifier = Modifier.size(Sizes.iconSmall)
                            )
                            Spacer(modifier = Modifier.width(Spacing.s8))
                            Text(
                                text = lastPopupMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(Sizes.touchTarget)
                                    .clip(AppShapes.full)
                                    .clickable { viewModel.dismissPopupBlockedNotification() }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(Sizes.iconSmall)
                                )
                            }
                        }
                    }
                }

                // Floating Action Button: Download Logo (Primary when video detected, muted when none)
                val hasDetectedVideos = uiState.detectedVideosForActiveTab.isNotEmpty()
                val fabContainerColor by animateColorAsState(
                    targetValue = if (hasDetectedVideos) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    animationSpec = tween(Durations.short4, easing = Easings.standard),
                    label = "browserFabContainer"
                )
                val fabContentColor by animateColorAsState(
                    targetValue = if (hasDetectedVideos) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        VidFlowTheme.colors.textTertiary
                    },
                    animationSpec = tween(Durations.short4, easing = Easings.standard),
                    label = "browserFabContent"
                )
                val fabPopScale = remember { Animatable(1f) }
                var prevHasVideos by remember { mutableStateOf(hasDetectedVideos) }
                LaunchedEffect(hasDetectedVideos, reduceMotion) {
                    if (hasDetectedVideos && !prevHasVideos && !reduceMotion) {
                        fabPopScale.animateTo(1.12f, Springs.snappy())
                        fabPopScale.animateTo(1f, Springs.gentle(reduceMotion = false))
                    } else if (reduceMotion) {
                        fabPopScale.snapTo(1f)
                    }
                    prevHasVideos = hasDetectedVideos
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isBlankTab && !isUrlBarFocused && !isKeyboardOpen,
                    enter = if (reduceMotion) {
                        fadeIn(tween(Durations.short3, easing = Easings.standard))
                    } else {
                        fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                            scaleIn(initialScale = 0.82f, animationSpec = Springs.gentle(reduceMotion = false))
                    },
                    exit = if (reduceMotion) {
                        fadeOut(tween(Durations.short2, easing = Easings.standard))
                    } else {
                        fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate)) +
                            scaleOut(
                                targetScale = 0.82f,
                                animationSpec = tween(Durations.short2, easing = Easings.emphasizedAccelerate)
                            )
                    },
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) {
                    FloatingActionButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (hasDetectedVideos) {
                                showVideoSheet = true
                            } else {
                                activeWebView?.evaluateJavascript(viewModel.videoSnifferEngine.getDomVideoSnifferScript(), null)
                                scope.launch {
                                    snackbarHostState.showSnackbar("No videos detected yet. Play a video on the page first.")
                                }
                            }
                        },
                        containerColor = fabContainerColor,
                        contentColor = fabContentColor,
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow,
                            pressedElevation = if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow
                        ),
                        shape = AppShapes.full,
                        modifier = Modifier
                            .padding(end = Spacing.screen, bottom = Spacing.s16)
                            .size(Sizes.fab)
                            .graphicsLayer {
                                scaleX = fabPopScale.value
                                scaleY = fabPopScale.value
                            }
                            .pressScale(PressScale.button)
                    ) {
                        Icon(
                            imageVector = VidFlowIcons.DownloadFilled,
                            contentDescription = "Detected Videos",
                            modifier = Modifier.size(Sizes.icon)
                        )
                    }
                }

                // Search Suggestions Card anchored right above the bottom URL bar
                var lastSuggestionText by remember { mutableStateOf("") }
                if (urlInput.text.isNotBlank()) {
                    lastSuggestionText = urlInput.text
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = isUrlBarFocused && urlInput.text.isNotBlank(),
                    enter = if (reduceMotion) {
                        fadeIn(tween(Durations.short3, easing = Easings.standard))
                    } else {
                        fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                            slideInVertically(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) { it / 6 }
                    },
                    exit = fadeOut(tween(Durations.short2, easing = Easings.standard)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            val imePx = imeInsets.getBottom(this)
                            val safeNavPx = maxOf(navInsets.getBottom(this), minBottomPx)
                            val extraPx = (imePx - (barContentPx + safeNavPx)).coerceAtLeast(0)
                            translationY = -extraPx.toFloat()
                        }
                ) {
                    Surface(
                        shape = AppShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shadowElevation = if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        isUrlBarFocused = false
                                        focusManager.clearFocus()
                                        val targetUrl = resolveDestinationUrl(lastSuggestionText)
                                        viewModel.updateTabUrl(uiState.activeTabId, targetUrl)
                                        activeWebView?.loadUrl(targetUrl)
                                    }
                                    .padding(horizontal = Spacing.s16, vertical = Spacing.s12),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(Sizes.iconSmall)
                                )
                                Spacer(modifier = Modifier.width(Spacing.s12))
                                Text(
                                    text = "Search web for \"${lastSuggestionText.take(35)}\"",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (!lastSuggestionText.contains(' ') && lastSuggestionText.contains('.')) {
                                HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            isUrlBarFocused = false
                                            focusManager.clearFocus()
                                            val targetUrl = resolveDestinationUrl(lastSuggestionText)
                                            viewModel.updateTabUrl(uiState.activeTabId, targetUrl)
                                            activeWebView?.loadUrl(targetUrl)
                                        }
                                        .padding(horizontal = Spacing.s16, vertical = Spacing.s12),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(Sizes.iconSmall)
                                    )
                                    Spacer(modifier = Modifier.width(Spacing.s12))
                                    Text(
                                        text = "Go to https://${lastSuggestionText.removePrefix("https://").removePrefix("http://")}",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Sleek Bottom Browser Chrome Container (Row 1: URL Bar + Shield, Row 2: 5-Button Toolbar)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val imePx = imeInsets.getBottom(this)
                        val safeNavPx = maxOf(navInsets.getBottom(this), minBottomPx)
                        val extraPx = (imePx - (barContentPx + safeNavPx)).coerceAtLeast(0)
                        translationY = -extraPx.toFloat()
                    }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.s8, bottom = Spacing.s4)
                ) {
                    val reduceMotion = VidFlowTheme.reduceMotion
                    // Row 1: Bottom Address Bar (URL Bar + Shield only)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.screen, end = Spacing.s4),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val omniboxBorderColor by animateColorAsState(
                            targetValue = if (isUrlBarFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                            animationSpec = tween(Durations.short3, easing = Easings.standard),
                            label = "omniboxBorderColor"
                        )
                        // Chrome Pill Omnibox Capsule
                        Surface(
                            shape = AppShapes.full,
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            border = if (omniboxBorderColor.alpha > 0.01f) BorderStroke(1.5.dp, omniboxBorderColor) else null,
                            modifier = Modifier
                                .weight(1f)
                                .height(Sizes.field)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = Spacing.s16, end = Spacing.s4),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val showLockIcon = activeTab?.url?.startsWith("https://") == true && !isUrlBarFocused
                                val connectionIconTint by animateColorAsState(
                                    targetValue = if (showLockIcon) {
                                        VidFlowTheme.colors.success
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                                    label = "connectionIconTint"
                                )
                                Crossfade(
                                    targetState = showLockIcon,
                                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                                    label = "connectionIcon"
                                ) { isSecure ->
                                    Icon(
                                        imageVector = if (isSecure) Icons.Default.Lock else Icons.Default.Search,
                                        contentDescription = "Connection",
                                        tint = connectionIconTint,
                                        modifier = Modifier.size(Sizes.iconSmall)
                                    )
                                }

                                Spacer(modifier = Modifier.width(Spacing.s8))

                                BasicTextField(
                                    value = urlInput,
                                    onValueChange = { newValue ->
                                        if (pendingSelectAllOnFocus && newValue.text == urlInput.text) {
                                            pendingSelectAllOnFocus = false
                                            urlInput = newValue.copy(selection = TextRange(0, newValue.text.length))
                                        } else {
                                            pendingSelectAllOnFocus = false
                                            urlInput = newValue
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            isUrlBarFocused = false
                                            pendingSelectAllOnFocus = false
                                            focusManager.clearFocus()
                                            val targetUrl = resolveDestinationUrl(urlInput.text)
                                            viewModel.updateTabUrl(uiState.activeTabId, targetUrl)
                                            activeWebView?.loadUrl(targetUrl)
                                        }
                                    ),
                                    decorationBox = { innerTextField ->
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (urlInput.text.isEmpty()) {
                                                Text(
                                                    text = "Search or type web address",
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = VidFlowTheme.colors.textTertiary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(urlBarFocusRequester)
                                        .onFocusChanged { focusState ->
                                            val justGainedFocus = !wasUrlBarFocused && focusState.isFocused
                                            wasUrlBarFocused = focusState.isFocused
                                            isUrlBarFocused = focusState.isFocused
                                            if (justGainedFocus) {
                                                val isBlankStartPage = activeTab == null || activeTab.url == "about:blank" || activeTab.url.isBlank()
                                                if (!isBlankStartPage && urlInput.text.isNotBlank()) {
                                                    pendingSelectAllOnFocus = true
                                                    urlInput = urlInput.copy(selection = TextRange(0, urlInput.text.length))
                                                } else if (isBlankStartPage) {
                                                    pendingSelectAllOnFocus = false
                                                    urlInput = TextFieldValue(text = "", selection = TextRange.Zero)
                                                }
                                            } else if (!focusState.isFocused) {
                                                pendingSelectAllOnFocus = false
                                            }
                                        }
                                        .padding(vertical = 4.dp)
                                )

                                if (isUrlBarFocused && urlInput.text.isNotEmpty()) {
                                    IconButton(
                                        onClick = { urlInput = TextFieldValue("", selection = TextRange.Zero) },
                                        modifier = Modifier.size(Sizes.touchTarget)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(Sizes.iconSmall)
                                        )
                                    }
                                } else if (activeTab?.isLoading == true) {
                                    IconButton(
                                        onClick = { activeWebView?.stopLoading() },
                                        modifier = Modifier.size(Sizes.touchTarget)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Stop",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(Sizes.iconSmall)
                                        )
                                    }
                                } else if (activeTab?.url != "about:blank" && !activeTab?.url.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { activeWebView?.reload() },
                                        modifier = Modifier.size(Sizes.touchTarget)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Reload",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(Sizes.iconSmall)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(Spacing.s4))

                        // Per-site Shield Button
                        val effectiveShieldActive = uiState.isEffectiveShieldActive
                        val shieldIconTint by animateColorAsState(
                            targetValue = if (effectiveShieldActive) {
                                VidFlowTheme.colors.success
                            } else {
                                VidFlowTheme.colors.textTertiary
                            },
                            animationSpec = tween(Durations.short4, easing = Easings.standard),
                            label = "shieldIconTint"
                        )
                        val blockedCount = activeTab?.blockedCount ?: 0
                        var lastBlockedCount by remember { mutableIntStateOf(blockedCount) }
                        if (blockedCount > 0) {
                            lastBlockedCount = blockedCount
                        }
                        val showBlockedBadge = blockedCount > 0 && effectiveShieldActive

                        IconButton(
                            onClick = { showShieldDialog = true },
                            modifier = Modifier.size(Sizes.touchTarget)
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = ShieldIcon,
                                    contentDescription = "Privacy Shield",
                                    tint = shieldIconTint,
                                    modifier = Modifier.size(Sizes.icon)
                                )
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = showBlockedBadge,
                                    enter = if (reduceMotion) {
                                        fadeIn(tween(Durations.short2, easing = Easings.standard))
                                    } else {
                                        fadeIn(tween(Durations.short2, easing = Easings.emphasizedDecelerate)) +
                                            scaleIn(initialScale = 0.6f, animationSpec = Springs.gentle(reduceMotion = false))
                                    },
                                    exit = if (reduceMotion) {
                                        fadeOut(tween(Durations.short2, easing = Easings.standard))
                                    } else {
                                        fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate)) +
                                            scaleOut(
                                                targetScale = 0.6f,
                                                animationSpec = tween(Durations.short2, easing = Easings.emphasizedAccelerate)
                                            )
                                    }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = Spacing.s4, y = -Spacing.s4)
                                            .size(16.dp)
                                            .clip(AppShapes.full)
                                            .background(VidFlowTheme.colors.warning),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (lastBlockedCount > 9) "9+" else "$lastBlockedCount",
                                            style = VidFlowTheme.type.captionSmall,
                                            color = if (VidFlowTheme.colors.isDark) Color.Black else Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!isUrlBarFocused && !isKeyboardOpen) {
                        Column {
                            Spacer(modifier = Modifier.height(Spacing.s4))

                            // Row 2: 5-Button Browser Toolbar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(Sizes.touchTarget)
                                    .padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Button 1: Undo / Back
                                val canBack = activeTab?.canGoBack == true || (activeTab?.url != "about:blank" && !activeTab?.url.isNullOrBlank())
                                IconButton(
                                    onClick = {
                                        if (activeWebView?.canGoBack() == true) {
                                            activeWebView.goBack()
                                        } else if (activeTab?.url != "about:blank" && !activeTab?.url.isNullOrBlank()) {
                                            viewModel.navigateToNewTabState(activeTab.id)
                                            activeWebView?.loadUrl("about:blank")
                                        }
                                    },
                                    enabled = canBack,
                                    modifier = Modifier.size(Sizes.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = if (canBack) MaterialTheme.colorScheme.onSurface else VidFlowTheme.colors.textTertiary,
                                        modifier = Modifier.size(Sizes.icon)
                                    )
                                }

                                // Button 2: Redo / Forward
                                val canForward = activeTab?.canGoForward == true
                                IconButton(
                                    onClick = { activeWebView?.goForward() },
                                    enabled = canForward,
                                    modifier = Modifier.size(Sizes.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = "Forward",
                                        tint = if (canForward) MaterialTheme.colorScheme.onSurface else VidFlowTheme.colors.textTertiary,
                                        modifier = Modifier.size(Sizes.icon)
                                    )
                                }

                                // Button 3: Plus / New Tab
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val prevTabId = activeTabId
                                        val prevWv = activeWebView
                                        if (prevWv != null && !viewModel.tabPreviewBitmaps.containsKey(prevTabId)) {
                                            prevWv.post {
                                                captureWebViewPreview(prevWv)?.let { bmp ->
                                                    viewModel.saveTabPreview(prevTabId, bmp)
                                                }
                                            }
                                        }
                                        viewModel.openNewTab("about:blank", switchToTab = true)
                                        showTabSwitcher = false
                                    },
                                    modifier = Modifier.size(Sizes.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "New Tab",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(Sizes.icon)
                                    )
                                }

                                // Button 4: Tabs [N]
                                IconButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        val nextShow = !showTabSwitcher
                                        showTabSwitcher = nextShow
                                        if (nextShow) {
                                            val currentId = activeTabId
                                            val currentWv = activeWebView
                                            if (currentWv != null && !viewModel.tabPreviewBitmaps.containsKey(currentId)) {
                                                currentWv.post {
                                                    captureWebViewPreview(currentWv)?.let { bmp ->
                                                        viewModel.saveTabPreview(currentId, bmp)
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(Sizes.touchTarget)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .border(1.75.dp, MaterialTheme.colorScheme.onSurface, AppShapes.small),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${uiState.tabs.size}",
                                            style = VidFlowTheme.type.captionSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                // Button 5: Home
                                val canGoHome = activeTab?.url != "about:blank" && !activeTab?.url.isNullOrBlank()
                                IconButton(
                                    onClick = {
                                        focusManager.clearFocus()
                                        if (activeTab != null) {
                                            viewModel.navigateToNewTabState(activeTab.id)
                                            activeWebView?.loadUrl("about:blank")
                                        }
                                    },
                                    enabled = canGoHome,
                                    modifier = Modifier.size(Sizes.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = VidFlowIcons.Home,
                                        contentDescription = "Home",
                                        tint = if (canGoHome) MaterialTheme.colorScheme.onSurface else VidFlowTheme.colors.textTertiary,
                                        modifier = Modifier.size(Sizes.icon)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Google Chrome Animated Full-Screen Tab Switcher Grid
        AnimatedVisibility(
            visible = showTabSwitcher,
            enter = fadeIn(animationSpec = tween(Durations.medium1, easing = Easings.emphasizedDecelerate)) + scaleIn(initialScale = if (VidFlowTheme.reduceMotion) 1f else 0.96f, animationSpec = Springs.smooth()),
            exit = fadeOut(animationSpec = tween(Durations.short4, easing = Easings.emphasizedAccelerate)) + scaleOut(targetScale = if (VidFlowTheme.reduceMotion) 1f else 0.96f, animationSpec = tween(Durations.short4, easing = Easings.emphasizedAccelerate)),
            modifier = Modifier.fillMaxSize()
        ) {
            ChromeTabSwitcherOverlay(
                tabs = uiState.tabs,
                activeTabId = uiState.activeTabId,
                getTabPreview = { id -> viewModel.getTabPreview(id) },
                onSelectTab = { tab ->
                    viewModel.selectTab(tab.id)
                    showTabSwitcher = false
                },
                onCloseTab = { tabId ->
                    viewModel.closeTab(tabId)
                },
                onNewTab = {
                    viewModel.openNewTab()
                    showTabSwitcher = false
                },
                onDismiss = {
                    showTabSwitcher = false
                }
            )
        }

        // Chrome-style Centered Modal Popup Card for Long-Pressed Links
        val currentLongPressedLink = longPressedLink
        if (currentLongPressedLink != null) {
            val currentLongPressedUrl = currentLongPressedLink.url
            val currentLongPressedTitle = currentLongPressedLink.title
            Dialog(
                onDismissRequest = {
                    viewModel.dismissLongPressedLink()
                },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    shape = AppShapes.dialog,
                    shadowElevation = if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.s24)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Spacing.s12)
                    ) {
                        // Header showing link title (if any) and full URL
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.s24, vertical = Spacing.s8)
                        ) {
                            if (!currentLongPressedTitle.isNullOrBlank()) {
                                Text(
                                    text = currentLongPressedTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(Spacing.s2))
                            }
                            Text(
                                text = currentLongPressedUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = Spacing.s8),
                            thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant
                        )

                        // 1. Open in new tab (foreground switch)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetUrl = currentLongPressedUrl
                                    viewModel.dismissLongPressedLink()
                                    captureWebViewPreview(activeWebView)?.let { bmp ->
                                        viewModel.saveTabPreview(activeTabId, bmp)
                                    }
                                    viewModel.openNewTab(url = targetUrl, switchToTab = true)
                                }
                                .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.s24, vertical = Spacing.s12),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sizes.icon)
                            )
                            Spacer(modifier = Modifier.width(Spacing.s16))
                            Text(
                                text = "Open in new tab",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 2. Open in background
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetUrl = currentLongPressedUrl
                                    viewModel.dismissLongPressedLink()
                                    viewModel.openNewTab(url = targetUrl, switchToTab = false)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Opened in background")
                                    }
                                }
                                .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.s24, vertical = Spacing.s12),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sizes.icon)
                            )
                            Spacer(modifier = Modifier.width(Spacing.s16))
                            Text(
                                text = "Open in background",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 3. Download video (if direct media link)
                        if (looksLikeDirectMediaUrl(currentLongPressedUrl)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val targetUrl = currentLongPressedUrl
                                        val titleHint = currentLongPressedTitle
                                        val currentPageUrl = activeTab?.url ?: targetUrl
                                        viewModel.dismissLongPressedLink()
                                        if (!UrlUtils.isSafePublicHttpUrl(targetUrl)) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("This video link cannot be downloaded")
                                            }
                                            return@clickable
                                        }
                                        if (BlockedDomains.isBlocked(targetUrl) || BlockedDomains.isBlocked(currentPageUrl)) {
                                            val reason = BlockedDomains.getBlockedReason(targetUrl)
                                                ?: BlockedDomains.getBlockedReason(currentPageUrl)
                                                ?: "Downloading from this site is not supported."
                                            scope.launch {
                                                snackbarHostState.showSnackbar(reason)
                                            }
                                            return@clickable
                                        }
                                        if (BlockedDomains.isUnsupportedOrDrmUrl(targetUrl)) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("This video can't be saved")
                                            }
                                            return@clickable
                                        }
                                        val cookies = runCatching {
                                            CookieManager.getInstance().getCookie(targetUrl)
                                        }.getOrNull()
                                        val userAgent = activeWebView?.settings?.userAgentString
                                        val inspected = viewModel.videoSnifferEngine.inspectUrl(
                                            candidateUrl = targetUrl,
                                            pageUrl = currentPageUrl,
                                            pageTitle = titleHint,
                                            cookies = cookies,
                                            userAgent = userAgent
                                        )
                                        if (inspected?.isDrmOrUnsupported == true) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(inspected.statusMessage ?: "This video can't be saved")
                                            }
                                            return@clickable
                                        }
                                        val rawName = targetUrl.substringBefore('?').substringAfterLast('/')
                                        val safeFileName = UrlUtils.sanitizeFileName(rawName, fallback = "video.mp4")
                                        val videoToDownload = inspected ?: DetectedVideo(
                                            id = UUID.randomUUID().toString(),
                                            url = targetUrl,
                                            title = titleHint ?: safeFileName.substringBeforeLast('.'),
                                            fileName = safeFileName,
                                            pageUrl = currentPageUrl,
                                            cookies = cookies,
                                            referer = currentPageUrl,
                                            userAgent = userAgent
                                        )
                                        onDownloadVideo(videoToDownload)
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Download started: ${videoToDownload.fileName}")
                                        }
                                    }
                                    .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.s24, vertical = Spacing.s12),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = VidFlowIcons.DownloadFilled,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(Sizes.icon)
                                )
                                Spacer(modifier = Modifier.width(Spacing.s16))
                                Text(
                                    text = "Download video",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // 3b. Copy link text (when anchor has visible text/title)
                        if (!currentLongPressedTitle.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val linkText = currentLongPressedTitle
                                        viewModel.dismissLongPressedLink()
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("Text", linkText))
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Text copied to clipboard")
                                        }
                                    }
                                    .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.s24, vertical = Spacing.s12),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(Sizes.icon)
                                )
                                Spacer(modifier = Modifier.width(Spacing.s16))
                                Text(
                                    text = "Copy link text",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        // 4. Copy link address
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetUrl = currentLongPressedUrl
                                    viewModel.dismissLongPressedLink()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("URL", targetUrl))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Link copied to clipboard")
                                    }
                                }
                                .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.s24, vertical = Spacing.s12),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sizes.icon)
                            )
                            Spacer(modifier = Modifier.width(Spacing.s16))
                            Text(
                                text = "Copy link address",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // 5. Share link
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetUrl = currentLongPressedUrl
                                    viewModel.dismissLongPressedLink()
                                    runCatching {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, targetUrl)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(sendIntent, "Share link").apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    }
                                }
                                .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.s24, vertical = Spacing.s12),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sizes.icon)
                            )
                            Spacer(modifier = Modifier.width(Spacing.s16))
                            Text(
                                text = "Share link",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Per-Site Privacy Shield Dialog
        if (showShieldDialog) {
            val activeDialogUrl = activeTab?.let { viewModel.getAuthoritativeTabUrl(it.id).ifBlank { it.url } }.orEmpty()
            val domain = UrlUtils.extractHost(activeDialogUrl)
            AlertDialog(
                onDismissRequest = { showShieldDialog = false },
                shape = AppShapes.dialog,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = ShieldIcon,
                            contentDescription = null,
                            tint = if (uiState.isEffectiveShieldActive) VidFlowTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Sizes.icon)
                        )
                        Spacer(modifier = Modifier.width(Spacing.s12))
                        Text(text = "VidFlow Shield", style = MaterialTheme.typography.titleLarge)
                    }
                },
                text = {
                    Column {
                        Text(
                            text = if (domain.isNotEmpty()) domain else "New Tab",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!uiState.adBlockingEnabled) {
                            Spacer(modifier = Modifier.height(Spacing.s12))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AppShapes.medium)
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .padding(horizontal = Spacing.s12, vertical = Spacing.s8),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Global Ad Blocking is off in Settings",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        viewModel.enableGlobalAdBlocking {
                                            activeWebView?.let { wv ->
                                                val page = viewModel.getAuthoritativeTabUrl(activeTabId).ifBlank { wv.url.orEmpty() }
                                                wv.evaluateJavascript(viewModel.adBlockEngine.getCosmeticCssSelectorScript(page), null)
                                                wv.reload()
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = Spacing.s8, vertical = 0.dp)
                                ) {
                                    Text("Turn On", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(Spacing.s16))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = Spacing.s12)) {
                                Text(
                                    text = "Ad & Tracker Shield",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        domain.isEmpty() -> "Available once a website is loaded"
                                        !uiState.adBlockingEnabled -> "Paused while global blocking is off"
                                        uiState.isSiteShieldEnabled -> "Active on this website"
                                        else -> "Disabled for this site"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.isSiteShieldEnabled,
                                enabled = domain.isNotEmpty(),
                                onCheckedChange = {
                                    viewModel.toggleSiteShield { nowEnabled ->
                                        activeWebView?.let { wv ->
                                            if (nowEnabled && viewModel.shieldStateHolder.snapshot.adBlockingEnabled) {
                                                val page = viewModel.getAuthoritativeTabUrl(activeTabId).ifBlank { wv.url.orEmpty() }
                                                wv.evaluateJavascript(viewModel.adBlockEngine.getCosmeticCssSelectorScript(page), null)
                                            } else {
                                                wv.evaluateJavascript(viewModel.adBlockEngine.getRemoveCosmeticCssScript(), null)
                                            }
                                            wv.reload()
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    checkedBorderColor = MaterialTheme.colorScheme.primary,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(Spacing.s12))
                        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(Spacing.s12))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = Spacing.s12)) {
                                Text(
                                    text = "1.1.1.1 Secure DNS",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (uiState.secureDnsEnabled) "Active (Cloudflare DoH)" else "Using device DNS",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.secureDnsEnabled,
                                onCheckedChange = {
                                    viewModel.toggleSecureDns {
                                        activeWebView?.let { wv ->
                                            val page = wv.url
                                            if (!page.isNullOrBlank() && page != "about:blank") {
                                                wv.reload()
                                            }
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    checkedBorderColor = MaterialTheme.colorScheme.primary,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(Spacing.s16))
                        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(Spacing.s16))

                        Text(
                            text = "Blocked on this page: ${activeTab?.blockedCount ?: 0}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(Spacing.s4))
                        Text(
                            text = "Filter rules active: ${uiState.filterRulesCount}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showShieldDialog = false }) {
                        Text("Done", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        }

        // Detected Videos ModalBottomSheet (Simplified clean layout: Title + Duration + Select Resolution)
        if (showVideoSheet) {
            ModalBottomSheet(
                onDismissRequest = { showVideoSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                shape = AppShapes.sheet,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                scrimColor = Color.Black.copy(alpha = if (VidFlowTheme.colors.isDark) 0.6f else 0.4f),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = Spacing.s12, bottom = Spacing.s8)
                            .size(width = Sizes.dragHandleWidth, height = Sizes.dragHandleHeight)
                            .clip(AppShapes.full)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                }
            ) {
                val reduceMotion = VidFlowTheme.reduceMotion
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.s8)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.sheet, end = Spacing.s8),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Detected Videos (${uiState.detectedVideosForActiveTab.size})",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(onClick = { showVideoSheet = false }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sizes.icon)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing.s16))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(Spacing.s24),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(uiState.detectedVideosForActiveTab, key = { it.id }) { video ->
                            var selectedVariantIndex by remember(video.id, video.variants.size) { mutableIntStateOf(0) }
                            val activeVariant = video.variants.getOrNull(selectedVariantIndex)
                            val activeUrl = activeVariant?.url ?: video.url
                            val activeSize = activeVariant?.sizeBytes?.takeIf { it > 0L } ?: video.sizeBytes
                            val activeResolution = activeVariant?.resolution?.takeIf { it.isNotBlank() }
                                ?: video.resolution.ifBlank { video.qualityLabel }
                            val activeFileName = activeVariant?.fileName?.takeIf { it.isNotBlank() } ?: video.fileName

                            // Content sits directly on the sheet (no inner bordered card) — DESIGN_SYSTEM §6.10
                            Card(
                                shape = RectangleShape,
                                colors = CardDefaults.cardColors(
                                    containerColor = Color.Transparent
                                ),
                                elevation = CardDefaults.cardElevation(0.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(vertical = Spacing.s4)) {
                                    // Clean Header: Only Title and Duration above Select Resolution
                                    Text(
                                        text = video.title.ifBlank { activeFileName.substringBeforeLast('.') },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = Spacing.sheet)
                                    )

                                    if (video.durationSec > 0.0) {
                                        Spacer(modifier = Modifier.height(Spacing.s4))
                                        Text(
                                            text = formatDurationShort(video.durationSec),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = Spacing.sheet)
                                        )
                                    }

                                    // Resolution selector pills (no '~' prefix beside resolution size)
                                    if (video.variants.isNotEmpty() && !video.isDrmOrUnsupported) {
                                        Spacer(modifier = Modifier.height(Spacing.s16))
                                        Text(
                                            text = "Select Resolution",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = Spacing.sheet)
                                        )
                                        Spacer(modifier = Modifier.height(Spacing.s8))
                                        // Chip row bleeds to the sheet edges (content padding, not clipping)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = Spacing.sheet),
                                            horizontalArrangement = Arrangement.spacedBy(Spacing.s8)
                                        ) {
                                            video.variants.forEachIndexed { index, variant ->
                                                val isSelected = index == selectedVariantIndex
                                                val pillLabel = buildString {
                                                    append(variant.resolution.ifBlank { "Option ${index + 1}" })
                                                    if (variant.sizeBytes > 0L) {
                                                        append(" • ")
                                                        append(formatBytes(variant.sizeBytes))
                                                    }
                                                }
                                                val chipColor by animateColorAsState(
                                                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    animationSpec = tween(Durations.short4, easing = Easings.standard),
                                                    label = "chipColor"
                                                )
                                                val chipTextColor by animateColorAsState(
                                                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                    animationSpec = tween(Durations.short4, easing = Easings.standard),
                                                    label = "chipTextColor"
                                                )
                                                // Clickable Surface enforces a 48dp minimum touch target around the 36dp chip
                                                Surface(
                                                    onClick = { selectedVariantIndex = index },
                                                    shape = AppShapes.full,
                                                    color = chipColor,
                                                    modifier = Modifier.pressScale(PressScale.button)
                                                ) {
                                                    Box(
                                                        contentAlignment = Alignment.Center,
                                                        modifier = Modifier
                                                            .height(Sizes.chip)
                                                            .padding(horizontal = Spacing.s12 + Spacing.s2)
                                                    ) {
                                                        Text(
                                                            text = pillLabel,
                                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers),
                                                            color = chipTextColor
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(Spacing.s16))

                                    if (video.isDrmOrUnsupported) {
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = Spacing.sheet)
                                                .fillMaxWidth()
                                                .clip(AppShapes.medium)
                                                .background(MaterialTheme.colorScheme.errorContainer)
                                                .padding(horizontal = Spacing.s12, vertical = Spacing.s8)
                                        ) {
                                            Text(
                                                text = video.statusMessage ?: "This video can't be saved",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    } else {
                                        val downloadInteraction = remember { MutableInteractionSource() }
                                        val downloadPressed by downloadInteraction.collectIsPressedAsState()
                                        val downloadScale by animateFloatAsState(
                                            targetValue = if (downloadPressed && !reduceMotion) PressScale.button else 1f,
                                            animationSpec = Springs.snappy(),
                                            label = "downloadPressScale"
                                        )
                                        Button(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                val videoToDownload = video.copy(
                                                    url = activeUrl,
                                                    fileName = activeFileName,
                                                    sizeBytes = activeSize,
                                                    resolution = activeResolution
                                                )
                                                onDownloadVideo(videoToDownload)
                                                showVideoSheet = false
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Download started: $activeFileName")
                                                }
                                            },
                                            shape = AppShapes.button,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
                                            interactionSource = downloadInteraction,
                                            contentPadding = PaddingValues(horizontal = Spacing.s16),
                                            modifier = Modifier
                                                .padding(horizontal = Spacing.sheet)
                                                .fillMaxWidth()
                                                .height(Sizes.button)
                                                .graphicsLayer {
                                                    scaleX = downloadScale
                                                    scaleY = downloadScale
                                                }
                                        ) {
                                            Icon(
                                                imageVector = VidFlowIcons.DownloadFilled,
                                                contentDescription = null,
                                                modifier = Modifier.size(Sizes.iconSmall)
                                            )
                                            Spacer(modifier = Modifier.width(Spacing.s8))
                                            val btnSizeSuffix = if (activeSize > 0L) " • ${formatBytes(activeSize)}" else ""
                                            Text(
                                                text = if (activeResolution.isNotBlank() && activeResolution != "MP4") {
                                                    "Download ($activeResolution$btnSizeSuffix)"
                                                } else {
                                                    "Download$btnSizeSuffix"
                                                },
                                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TabularNumbers)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(Spacing.s24))
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 110.dp)
        )
    }
}

/**
 * Google Chrome-style 2-column Tab Grid Switcher with live page thumbnails, favicon badges,
 * active tab ring highlight, and smooth zoom-in/zoom-out transitions.
 */
@Composable
private fun ChromeTabSwitcherOverlay(
    tabs: List<BrowserTab>,
    activeTabId: String,
    getTabPreview: (String) -> Bitmap?,
    onSelectTab: (BrowserTab) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit
) {
    val reduceMotion = VidFlowTheme.reduceMotion
    val itemFadeMs = if (reduceMotion) Durations.short3 else Durations.short4
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Chrome Tab Switcher Top Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.screen, end = Spacing.s4, top = Spacing.s8, bottom = Spacing.s8),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // "+ New tab" pill button (Chrome top-left style)
                Surface(
                    shape = AppShapes.full,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .pressScale(PressScale.button)
                        .clip(AppShapes.full)
                        .clickable { onNewTab() }
                ) {
                    Row(
                        modifier = Modifier.height(Sizes.touchTarget - Spacing.s8).padding(horizontal = Spacing.s16),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New Tab",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(Sizes.iconSmall)
                        )
                        Spacer(modifier = Modifier.width(Spacing.s8))
                        Text(
                            text = "New tab",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Text(
                    text = "${tabs.size} ${if (tabs.size == 1) "Tab" else "Tabs"}",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TabularNumbers),
                    color = MaterialTheme.colorScheme.onBackground
                )

                TextButton(onClick = onDismiss) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // 2-Column Chrome Tab Cards Grid
            val activeIndex = remember(tabs, activeTabId) {
                tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
            }
            val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = activeIndex)

            LaunchedEffect(activeTabId, tabs.size) {
                val targetIdx = tabs.indexOfFirst { it.id == activeTabId }
                if (targetIdx >= 0) {
                    gridState.scrollToItem(targetIdx)
                }
            }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = Spacing.s8),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
                verticalArrangement = Arrangement.spacedBy(Spacing.s12),
                modifier = Modifier.fillMaxSize()
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == activeTabId
                    val host = UrlUtils.extractHost(tab.url)
                    val previewBitmap = remember(tab.id, tab.url, tab.progress) { getTabPreview(tab.id) }
                    val isBlank = tab.url == "about:blank" || tab.url.isBlank()
                    val cardBorderColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        animationSpec = tween(Durations.short4, easing = Easings.standard),
                        label = "tabCardBorder"
                    )

                    Card(
                        shape = AppShapes.card,
                        border = if (cardBorderColor.alpha > 0.01f) {
                            BorderStroke(width = 2.dp, color = cardBorderColor)
                        } else {
                            null
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = tween(itemFadeMs, easing = Easings.standard),
                                placementSpec = if (reduceMotion) null else Springs.smooth(),
                                fadeOutSpec = tween(itemFadeMs, easing = Easings.standard)
                            )
                            .fillMaxWidth()
                            .height(225.dp)
                            .pressScale()
                            .clip(AppShapes.card)
                            .clickable { onSelectTab(tab) }
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Card Header Bar (Favicon + Title + Close X)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = Spacing.s12, end = 0.dp, top = 0.dp, bottom = 0.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Favicon circle badge
                                Box(
                                    modifier = Modifier
                                        .size(Sizes.icon)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isBlank) {
                                        Icon(
                                            imageVector = Icons.Default.Public,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    } else {
                                        Text(
                                            text = (host.firstOrNull()?.uppercaseChar() ?: 'W').toString(),
                                            style = VidFlowTheme.type.caption,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(Spacing.s8))

                                Text(
                                    text = if (isBlank) "New Tab" else tab.title.ifBlank { host.ifBlank { "Web Page" } },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )

                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier.size(Sizes.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close Tab",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(Sizes.iconSmall)
                                    )
                                }
                            }

                            // Card Body Preview Area
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(start = Spacing.s4, end = Spacing.s4, bottom = Spacing.s4)
                                    .clip(AppShapes.medium)
                                    .background(MaterialTheme.colorScheme.background),
                                contentAlignment = Alignment.Center
                            ) {
                                if (previewBitmap != null && !isBlank) {
                                    Image(
                                        bitmap = previewBitmap.asImageBitmap(),
                                        contentDescription = tab.title,
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(Spacing.s12)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isBlank) Icons.Default.Search else Icons.Default.Public,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(Sizes.icon)
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(Spacing.s8))
                                        Text(
                                            text = if (isBlank) "New Tab" else host.ifBlank { tab.title },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                        if (!isBlank) {
                                            Spacer(modifier = Modifier.height(Spacing.s2))
                                            Text(
                                                text = tab.url,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Clean Google Chrome-styled New Tab start page shown when a tab is on "about:blank".
 * Strictly adheres to Google Play Compliance (no quick-link tiles to prohibited sites).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowserStartPage(
    isShieldActive: Boolean,
    isSecureDnsActive: Boolean,
    tabsCount: Int,
    onOpenTabs: () -> Unit,
    onPillClicked: () -> Unit = {}
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = Spacing.screen, vertical = Spacing.s16),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = VidFlowIcons.Browser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(Sizes.icon + Spacing.s12)
                )
            }

            Spacer(modifier = Modifier.height(Spacing.s16))

            Text(
                text = "VidFlow",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(modifier = Modifier.height(Spacing.s8))

            Text(
                text = "Fast, ad-free browsing with automatic video sniffer",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(Spacing.s32))

            // Chrome-styled Elevated Search Pill
            Surface(
                shape = AppShapes.full,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Sizes.fieldHero)
                    .pressScale(PressScale.card)
                    .clip(AppShapes.full)
                    .clickable { onPillClicked() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = Spacing.s16 + Spacing.s4),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(Sizes.icon)
                    )
                    Spacer(modifier = Modifier.width(Spacing.s12))
                    Text(
                        text = "Search the web or type URL",
                        style = MaterialTheme.typography.bodyLarge,
                        color = VidFlowTheme.colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(Spacing.s24))

            // Status & Open Tabs Row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s8, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(Spacing.s8),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(AppShapes.full)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .height(Sizes.chip).padding(horizontal = Spacing.s12 + Spacing.s2)
                ) {
                    Icon(
                        imageVector = ShieldIcon,
                        contentDescription = null,
                        tint = if (isShieldActive) VidFlowTheme.colors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.iconSmall)
                    )
                    Spacer(modifier = Modifier.width(Spacing.s8))
                    Text(
                        text = if (isShieldActive) "Ad Shield Active" else "Shield Off",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isShieldActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (isSecureDnsActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(AppShapes.full)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .height(Sizes.chip).padding(horizontal = Spacing.s12 + Spacing.s2)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = null,
                            tint = VidFlowTheme.colors.success,
                            modifier = Modifier.size(Sizes.iconSmall)
                        )
                        Spacer(modifier = Modifier.width(Spacing.s8))
                        Text(
                            text = "1.1.1.1 DNS",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (tabsCount > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .pressScale(PressScale.button)
                            .clip(AppShapes.full)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable { onOpenTabs() }
                            .height(Sizes.chip).padding(horizontal = Spacing.s12 + Spacing.s2)
                    ) {
                        Text(
                            text = "$tabsCount Open Tabs",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

private fun looksLikeDirectMediaUrl(url: String): Boolean {
    val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
    return clean.endsWith(".mp4") || clean.endsWith(".m3u8") || clean.endsWith(".webm") ||
        clean.endsWith(".mkv") || clean.endsWith(".mov") || clean.endsWith(".avi") ||
        clean.endsWith(".flv") || clean.endsWith(".3gp") || clean.endsWith(".ts") ||
        clean.endsWith(".mpd") || url.contains("mime=video", ignoreCase = true) ||
        url.contains("videoplayback", ignoreCase = true)
}

private fun captureWebViewPreview(webView: WebView?): Bitmap? {
    if (webView == null || webView.width <= 0 || webView.height <= 0) return null
    return runCatching {
        val scale = 0.35f
        val bmpWidth = (webView.width * scale).toInt().coerceAtLeast(1)
        val bmpHeight = (webView.height * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
        webView.draw(canvas)
        bitmap
    }.getOrNull()
}

private fun resolveDestinationUrl(input: String): String {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return "about:blank"
    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }
    if (trimmed.contains('.') && !trimmed.contains(' ')) {
        return "https://$trimmed"
    }
    return "https://search.brave.com/search?q=" + URLEncoder.encode(trimmed, "UTF-8")
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "Size unknown"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatDurationShort(durationSec: Double): String {
    val totalSec = durationSec.toLong().coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return when {
        h > 0 -> String.format(Locale.US, "%dh %02dm", h, m)
        m > 0 -> String.format(Locale.US, "%dm %02ds", m, s)
        else -> String.format(Locale.US, "%ds", s)
    }
}
