package com.vidflow.app.ui.browser

import com.vidflow.app.data.network.DownloadRequestHeaderUtils
import com.vidflow.app.data.network.HlsPlaylistParser
import com.vidflow.app.util.BlockedDomains
import com.vidflow.app.util.UrlUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigInteger
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Represents a specific resolution or format variant of a detected media stream.
 */
data class VideoVariant(
    val id: String,
    val url: String,
    val resolution: String, // e.g. "1080p", "720p", "480p", "360p", "4K", or "Auto"
    val height: Int = 0,
    val sizeBytes: Long = 0L,
    val fileName: String = "",
    val mimeType: String = "video/mp4",
    val bandwidth: Long = 0L
)

/**
 * Metadata representation of a detected video stream on a web page.
 */
data class DetectedVideo(
    val id: String,
    val url: String,
    val title: String,
    val fileName: String,
    val sourceHost: String = "",
    val sizeBytes: Long = 0L,
    val durationSec: Double = 0.0,
    val mimeType: String = "video/mp4",
    val pageUrl: String,
    val cookies: String? = null,
    val referer: String? = null,
    val userAgent: String? = null,
    val isDrmOrUnsupported: Boolean = false,
    val statusMessage: String? = null,
    val qualityLabel: String = "MP4",
    val resolution: String = "",
    val height: Int = 0,
    val variants: List<VideoVariant> = emptyList(),
    val isPrimaryMovie: Boolean = false,
    val isAdOrTinyClip: Boolean = false
)

/**
 * Sniffs and extracts media stream candidates from web pages with domain compliance checks,
 * obfuscated HLS manifest detection (Cineby/Vidlink/Workers), YouTube stream extraction,
 * DRM / unsupported stream detection, and lightweight probe verification.
 */
@Singleton
class VideoSnifferEngine @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    internal constructor() : this(OkHttpClient())

    /**
     * Identifies likely video ads, pre-rolls, bumper clips, or known ad network trackers.
     */
    fun isLikelyAdVideo(url: String, sizeBytes: Long = 0L, durationSec: Double = 0.0): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        // YouTube ad playback streams have adformat or ctv_ad or googlesyndication
        if (lower.contains("googlevideo.com") && (lower.contains("&adformat=") || lower.contains("?adformat=") || lower.contains("&ctier=l"))) {
            return true
        }
        val adKeywords = listOf(
            "doubleclick", "googlesyndication", "2mdn.net", "imasdk", "exoclick",
            "exosrv", "magsrv", "realsrv", "tsyndicate", "aucdn", "fluidplayer",
            "propellerads", "popads", "popunder", "juicyads", "adtng", "clickadu",
            "hilltopads", "adsterra", "spotx", "springserve", "teads.tv", "vidoomy",
            "/ad/", "_ad.", "-ad.", "/ad_", "ad_tag", "/ads/", "adserver", "adbreak",
            "preroll", "midroll", "postroll", "/vast/", "/vast?", "vast_", "vpaid",
            "promo_ad", "bumper", "outstream", "ctv_ad", "video_ad",
            "ad-delivery", "ad_creative", "creative_id", "adtag"
        )
        if (adKeywords.any { lower.contains(it) }) {
            return true
        }
        val isHls = isLikelyHlsUrl(lower)
        // Only treat tiny files (< 150 KB, e.g. tracking pixels or tiny audio/video chunks) as non-video/ad clips
        // when no duration hint indicates a valid clip
        if (!isHls && durationSec <= 0.0 && sizeBytes in 1L until 150_000L) {
            return true
        }
        return false
    }

    private val staticHlsExcludedExtensions = listOf(
        ".js", ".css", ".ts", ".m4s", ".mp4", ".flv", ".f4v", ".webm", ".mkv", ".m4v", ".mov",
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".woff", ".woff2", ".ico",
        ".html", ".htm"
    )

    private fun isThumbnailOrSubtitleTrackUrl(lowerUrl: String, cleanPath: String): Boolean {
        return lowerUrl.contains("kind=thumbs") ||
            lowerUrl.contains("kind=thumb") ||
            cleanPath.endsWith(".vtt") ||
            cleanPath.endsWith(".srt")
    }

    /**
     * Checks if a URL looks like a standard or obfuscated HLS manifest (such as Cineby / Vidlink / Cloudflare Workers
     * or Chinese streaming endpoints using .m3u8, .m3u, play.php, /hls/, /playlist, /master, /manifest, or proxy URLs).
     */
    fun isLikelyHlsUrl(url: String, contentTypeHint: String? = null): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        val cleanPath = lower.substringBefore('?').substringBefore('#')
        if (isThumbnailOrSubtitleTrackUrl(lower, cleanPath)) {
            return false
        }
        if (contentTypeHint?.contains("mpegurl", ignoreCase = true) == true) {
            return true
        }
        if (staticHlsExcludedExtensions.any { cleanPath.endsWith(it) }) {
            return false
        }
        if (cleanPath.endsWith(".m3u8") ||
            cleanPath.contains(".m3u8/") ||
            lower.contains(".m3u8") ||
            cleanPath.endsWith(".m3u") ||
            cleanPath.contains(".m3u/")
        ) {
            return true
        }
        // Obfuscated HLS and Chinese streaming manifest patterns
        return cleanPath.contains("/m3u8") ||
            lower.contains("m3u8=") ||
            lower.contains("type=m3u8") ||
            lower.contains("format=m3u8") ||
            cleanPath.contains("m3u8.php") ||
            cleanPath.contains("play.php") ||
            cleanPath.contains("video.php") ||
            lower.contains("get_file") ||
            cleanPath.contains("/hls/") ||
            cleanPath.contains("/playlist") ||
            cleanPath.contains("/master") ||
            cleanPath.contains("/manifest") ||
            cleanPath.contains("/mixed") ||
            cleanPath.contains("chunklist") ||
            cleanPath.contains("index.txt") ||
            cleanPath.contains("playlist.txt") ||
            lower.contains("workers.dev")
    }

    /**
     * Extracts a human-readable resolution label (e.g. "1080p", "720p", "4K") and vertical pixel height
     * from DOM hints, YouTube itag parameters, or URL patterns.
     */
    fun extractResolution(url: String, heightHint: Int = 0, resLabelHint: String? = null): Pair<String, Int> {
        if (heightHint > 0) {
            return mapHeightToLabel(heightHint)
        }

        if (!resLabelHint.isNullOrBlank()) {
            val hintNum = Regex("(\\d{3,4})").find(resLabelHint)?.groupValues?.get(1)?.toIntOrNull()
            if (hintNum != null && hintNum >= 144) {
                return mapHeightToLabel(hintNum)
            }
            if (resLabelHint.contains("4k", ignoreCase = true) || resLabelHint.contains("uhd", ignoreCase = true)) {
                return "4K" to 2160
            }
        }

        val lowerUrl = url.lowercase(Locale.ROOT)

        // YouTube itag resolution mapping
        val itagMatch = Regex("[?&]itag=(\\d+)").find(lowerUrl)
        if (itagMatch != null) {
            when (itagMatch.groupValues[1].toIntOrNull()) {
                18 -> return "360p" to 360
                22 -> return "720p" to 720
                37, 137, 248, 299, 399 -> return "1080p" to 1080
                136, 247, 298, 398 -> return "720p" to 720
                135, 244, 397 -> return "480p" to 480
                134, 243, 396 -> return "360p" to 360
                133, 242, 395 -> return "240p" to 240
                264, 271, 308, 400 -> return "1440p" to 1440
                266, 313, 315, 401 -> return "4K" to 2160
            }
        }

        // Check WxH patterns first (e.g. 1920x1080, 1280x720, 854x480, 640x360, 3840x2160)
        val dimMatch = Regex("(\\d{3,4})x(\\d{3,4})").find(lowerUrl)
        if (dimMatch != null) {
            val w = dimMatch.groupValues[1].toIntOrNull() ?: 0
            val h = dimMatch.groupValues[2].toIntOrNull() ?: 0
            val minDim = minOf(w, h)
            if (minDim in listOf(2160, 1440, 1080, 720, 540, 480, 360, 240)) {
                return mapHeightToLabel(minDim)
            }
        }

        // Check query params like res=1080, quality=720p, label=480p
        val queryMatch = Regex("[?&](?:res|resolution|quality|label|q)=(2160|1440|1080|720|540|480|360|240)[pP]?").find(lowerUrl)
        if (queryMatch != null) {
            val h = queryMatch.groupValues[1].toIntOrNull() ?: 0
            if (h > 0) return mapHeightToLabel(h)
        }

        // Check path/filename resolution tokens like _1080p, -720p, /1080/, .720p., 1080p
        val pMatch = Regex("(?<!\\d)(2160|1440|1080|720|540|480|360|240)[pP](?!\\d)").find(lowerUrl)
        if (pMatch != null) {
            val h = pMatch.groupValues[1].toIntOrNull() ?: 0
            if (h > 0) return mapHeightToLabel(h)
        }

        val folderOrTokenMatch = Regex("[/_.-](2160|1440|1080|720|540|480|360|240)(?:[/_.-]|$)").find(lowerUrl.substringBefore('?'))
        if (folderOrTokenMatch != null) {
            val h = folderOrTokenMatch.groupValues[1].toIntOrNull() ?: 0
            if (h > 0) return mapHeightToLabel(h)
        }

        if (Regex("(?<![a-z0-9])(4k|uhd)(?![a-z0-9])").containsMatchIn(lowerUrl)) {
            return "4K" to 2160
        }

        return "" to 0
    }

    private fun mapHeightToLabel(height: Int): Pair<String, Int> {
        return when {
            height >= 2160 -> "4K" to 2160
            height >= 1440 -> "1440p" to 1440
            height >= 1080 -> "1080p" to 1080
            height >= 720 -> "720p" to 720
            height >= 540 -> "540p" to 540
            height >= 480 -> "480p" to 480
            height >= 360 -> "360p" to 360
            height >= 240 -> "240p" to 240
            height > 0 -> "${height}p" to height
            else -> "" to 0
        }
    }

    /**
     * Normalizes a YouTube `googlevideo.com/videoplayback` URL by stripping chunk-range parameters
     * (`range`, `rn`, `rbuf`, `ump`, `srfvp`) so the full file is downloaded instead of a single chunk.
     */
    fun normalizeYouTubePlaybackUrl(rawUrl: String): String {
        if (!rawUrl.contains("googlevideo.com/videoplayback", ignoreCase = true)) {
            return rawUrl
        }
        return runCatching {
            val base = rawUrl.substringBefore('?')
            val query = rawUrl.substringAfter('?', "")
            if (query.isEmpty()) return@runCatching rawUrl
            val strippedParams = setOf("range", "rn", "rbuf", "ump", "srfvp", "alr")
            val filteredParams = query.split('&').filter { param ->
                val key = param.substringBefore('=').lowercase(Locale.ROOT)
                key.isNotEmpty() && key !in strippedParams
            }
            if (filteredParams.isEmpty()) base else "$base?${filteredParams.joinToString("&")}"
        }.getOrDefault(rawUrl)
    }

    /**
     * Inspects a candidate media URL intercepted from network requests or DOM scanning.
     * - Returns null if the page or candidate URL is from a prohibited domain in BlockedDomains
     * - Returns null for blob: URLs
     * - Returns null for video ads / ad networks
     * - Returns a flag-marked DetectedVideo with "This video can't be saved" for DRM or unsupported formats (.mpd, .ism, etc.)
     */
    fun inspectUrl(
        candidateUrl: String,
        pageUrl: String,
        pageTitle: String?,
        cookies: String?,
        userAgent: String?,
        contentTypeHint: String? = null,
        contentLengthHint: Long = 0L,
        isDrmHint: Boolean = false,
        resolutionHint: String? = null,
        durationHintSec: Double = 0.0
    ): DetectedVideo? {
        val rawTrimmed = candidateUrl.trim()
        if (rawTrimmed.isBlank()) return null

        // Ignore audio-only YouTube adaptive streams so only playable video streams are listed
        if (rawTrimmed.contains("googlevideo.com/videoplayback", ignoreCase = true) &&
            (rawTrimmed.contains("mime=audio", ignoreCase = true) || rawTrimmed.contains("mime%3Daudio", ignoreCase = true))
        ) {
            return null
        }

        val trimmed = normalizeYouTubePlaybackUrl(rawTrimmed)

        // 1. Blocked domain check
        if (BlockedDomains.isBlocked(pageUrl) || BlockedDomains.isBlocked(trimmed)) {
            return null
        }

        // 2. Ignore blob URLs directly (actual underlying m3u8/mp4 is caught via Fetch/XHR/shouldInterceptRequest)
        if (BlockedDomains.isBlobUrl(trimmed)) {
            return null
        }

        val cleanPath = trimmed.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        // Ignore individual HLS/DASH media segments (.ts, .m4s) and thumbnail/subtitle tracks (.vtt, .srt, kind=thumbs)
        if (cleanPath.endsWith(".ts") ||
            cleanPath.endsWith(".m4s") ||
            isThumbnailOrSubtitleTrackUrl(trimmed.lowercase(Locale.ROOT), cleanPath) ||
            rawTrimmed.contains("kind=thumbs", ignoreCase = true) ||
            rawTrimmed.contains("kind=thumb", ignoreCase = true)
        ) {
            return null
        }

        // 3. Ad check: filter out video ads and ad network streams
        if (isLikelyAdVideo(trimmed, contentLengthHint, durationHintSec)) {
            return null
        }

        val videoId = generateId(trimmed)
        val streamHost = UrlUtils.extractHost(trimmed)
        val cleanedPageTitle = cleanPageTitle(pageTitle)
        val derivedFileName = extractFileName(trimmed, cleanedPageTitle)
        val displayTitle = cleanedPageTitle?.takeIf { it.isNotBlank() } ?: derivedFileName.substringBeforeLast('.')

        // 4. DRM or Unsupported Stream Protocol Detection (.mpd, .ism, DRM tokens, or EME flag)
        val isUnsupportedOrDrm = isDrmHint ||
            BlockedDomains.isUnsupportedOrDrmUrl(trimmed) ||
            cleanPath.endsWith(".mpd") ||
            cleanPath.endsWith(".ism") ||
            cleanPath.contains(".ism/") ||
            cleanPath.contains(".mpd/") ||
            cleanPath.endsWith(".dash")

        if (isUnsupportedOrDrm) {
            return DetectedVideo(
                id = videoId,
                url = trimmed,
                title = displayTitle,
                fileName = derivedFileName,
                sourceHost = streamHost,
                sizeBytes = contentLengthHint,
                durationSec = durationHintSec,
                mimeType = contentTypeHint ?: "video/mp4",
                pageUrl = pageUrl,
                cookies = cookies,
                referer = pageUrl,
                userAgent = userAgent,
                isDrmOrUnsupported = true,
                statusMessage = "This video can't be saved"
            )
        }

        val chineseVodHosts = listOf(
            "douyinvod.com", "iesdouyin.com", "bilivideo.com", "bilivideo.cn",
            "xhscdn.com", "weibocdn.com", "kwimgs.com"
        )
        val nonMediaAssetExtensions = listOf(
            ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".ico",
            ".css", ".js", ".woff", ".woff2", ".html", ".htm", ".json", ".xml"
        )
        val lowerTrimmed = trimmed.lowercase(Locale.ROOT)
        val lowerHost = streamHost.lowercase(Locale.ROOT)
        val isNonMediaAsset = nonMediaAssetExtensions.any { cleanPath.endsWith(it) } ||
            (contentTypeHint != null && (
                contentTypeHint.startsWith("image/", ignoreCase = true) ||
                    contentTypeHint.startsWith("text/", ignoreCase = true) ||
                    contentTypeHint.startsWith("font/", ignoreCase = true) ||
                    contentTypeHint.contains("javascript", ignoreCase = true) ||
                    contentTypeHint.contains("json", ignoreCase = true)
                ))
        val isChineseVodCdn = !isNonMediaAsset && chineseVodHosts.any { h ->
            lowerHost == h || lowerHost.endsWith(".$h")
        }

        // 5. Video format identification (.m3u8, .m3u, obfuscated HLS, .mp4, .flv, .m4v, .mov, .mkv, .webm, etc.)
        val isHls = isLikelyHlsUrl(trimmed, contentTypeHint)
        val isYouTubePlayback = lowerTrimmed.contains("googlevideo.com/videoplayback") ||
            lowerTrimmed.contains("mime=video") ||
            lowerTrimmed.contains("mime%3dvideo")
        val isVideoQueryHint = lowerTrimmed.contains("mime_type=video") ||
            lowerTrimmed.contains("mime_type%3dvideo") ||
            lowerTrimmed.contains("format=mp4")
        val isFlv = cleanPath.endsWith(".flv") ||
            cleanPath.endsWith(".f4v") ||
            contentTypeHint?.contains("flv", ignoreCase = true) == true ||
            lowerTrimmed.contains("video/x-flv")
        val isMov = cleanPath.endsWith(".mov") ||
            contentTypeHint?.contains("quicktime", ignoreCase = true) == true ||
            lowerTrimmed.contains("video/quicktime")
        val isM4v = cleanPath.endsWith(".m4v") ||
            contentTypeHint?.contains("m4v", ignoreCase = true) == true
        val isMp4 = cleanPath.endsWith(".mp4") ||
            contentTypeHint?.contains("mp4", ignoreCase = true) == true ||
            isYouTubePlayback ||
            isVideoQueryHint ||
            isM4v ||
            isChineseVodCdn
        val isWebm = cleanPath.endsWith(".webm") || contentTypeHint?.contains("webm", ignoreCase = true) == true
        val isMkv = cleanPath.endsWith(".mkv") || contentTypeHint?.contains("matroska", ignoreCase = true) == true
        val isGenericVideoMime = contentTypeHint != null && contentTypeHint.startsWith("video/", ignoreCase = true)

        if (!isHls && !isMp4 && !isFlv && !isMov && !isWebm && !isMkv && !isGenericVideoMime) {
            return null
        }

        val resolvedMime = contentTypeHint ?: when {
            isHls -> "application/x-mpegurl"
            isFlv -> "video/x-flv"
            isMov -> "video/quicktime"
            isWebm -> "video/webm"
            isMkv -> "video/x-matroska"
            else -> "video/mp4"
        }

        // Extract clen=... size hint from YouTube / CDN query parameters if present
        val clenFromQuery = Regex("[?&]clen=(\\d+)").find(trimmed)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val durFromQuery = Regex("[?&]dur=([0-9.]+)").find(trimmed)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val effectiveSize = if (contentLengthHint > 0L) contentLengthHint else clenFromQuery
        val effectiveDuration = if (durationHintSec > 0.0) durationHintSec else durFromQuery

        val (resLabel, resHeight) = extractResolution(trimmed, resLabelHint = resolutionHint)

        val resolvedQuality = when {
            isHls -> "HLS Stream"
            resLabel.isNotBlank() -> when {
                isFlv -> "$resLabel FLV"
                isMov -> "$resLabel MOV"
                else -> "$resLabel MP4"
            }
            effectiveSize > 50_000_000L -> "HD MP4"
            isFlv -> "FLV"
            isMov -> "MOV"
            isWebm -> "WebM"
            isMkv -> "MKV"
            else -> "MP4"
        }

        val initialVariant = VideoVariant(
            id = videoId,
            url = trimmed,
            resolution = resLabel.ifBlank {
                when {
                    isHls -> "Auto"
                    isFlv -> "FLV"
                    isMov -> "MOV"
                    else -> "MP4"
                }
            },
            height = resHeight,
            sizeBytes = effectiveSize,
            fileName = derivedFileName,
            mimeType = resolvedMime
        )

        return DetectedVideo(
            id = videoId,
            url = trimmed,
            title = displayTitle,
            fileName = derivedFileName,
            sourceHost = streamHost,
            sizeBytes = effectiveSize,
            durationSec = effectiveDuration,
            mimeType = resolvedMime,
            pageUrl = pageUrl,
            cookies = cookies,
            referer = pageUrl,
            userAgent = userAgent,
            isDrmOrUnsupported = false,
            statusMessage = null,
            qualityLabel = resolvedQuality,
            resolution = resLabel,
            height = resHeight,
            variants = listOf(initialVariant),
            isPrimaryMovie = isHls || effectiveSize > 5_000_000L || effectiveDuration >= 60.0 || resHeight >= 720
        )
    }

    private enum class ProbeHeaderMode {
        FULL,
        REFERER_ONLY,
        MINIMAL
    }

    private fun buildProbeRequestBuilder(
        url: String,
        video: DetectedVideo,
        mode: ProbeHeaderMode
    ): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .addHeader("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7")
        video.userAgent
            ?.let { DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(it) }
            ?.let { builder.addHeader("User-Agent", it) }

        val sanitizedCookies = video.cookies?.let { DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(it) }
        val sanitizedReferer = video.referer?.let { DownloadRequestHeaderUtils.sanitizeHeaderUrl(it) }
        val sanitizedPageUrl = DownloadRequestHeaderUtils.sanitizeHeaderUrl(video.pageUrl)
        val rawOrigin = extractOrigin(sanitizedReferer ?: sanitizedPageUrl ?: video.pageUrl)
        val originHeader = DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(rawOrigin)

        when (mode) {
            ProbeHeaderMode.FULL -> {
                sanitizedCookies?.let { builder.addHeader("Cookie", it) }
                sanitizedReferer?.let { builder.addHeader("Referer", it) }
                originHeader?.let { builder.addHeader("Origin", it) }
            }
            ProbeHeaderMode.REFERER_ONLY -> {
                sanitizedReferer?.let { builder.addHeader("Referer", it) }
            }
            ProbeHeaderMode.MINIMAL -> Unit
        }
        return builder
    }

    /**
     * Probes candidate video metadata via lightweight HTTP HEAD or Range bytes=0-0 requests
     * to resolve Content-Length, Content-Type, Content-Disposition filename, verify DRM headers,
     * and parse HLS master playlist resolution variants and estimated file sizes.
     */
    suspend fun probeMetadata(video: DetectedVideo): DetectedVideo = withContext(Dispatchers.IO) {
        if (video.isDrmOrUnsupported) return@withContext video
        if (!UrlUtils.isSafePublicHttpUrl(video.url)) return@withContext video

        try {
            val lowerUrl = video.url.lowercase(Locale.ROOT)
            val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
            val hasExplicitMediaExtension = cleanPath.endsWith(".m3u8") ||
                cleanPath.endsWith(".m3u") ||
                cleanPath.endsWith(".mp4") ||
                cleanPath.endsWith(".flv") ||
                cleanPath.endsWith(".f4v") ||
                cleanPath.endsWith(".webm") ||
                cleanPath.endsWith(".mkv") ||
                cleanPath.endsWith(".m4v") ||
                cleanPath.endsWith(".mov")
            val isExplicitHls = cleanPath.endsWith(".m3u8") ||
                cleanPath.contains(".m3u8/") ||
                lowerUrl.contains(".m3u8") ||
                cleanPath.endsWith(".m3u") ||
                cleanPath.contains(".m3u/") ||
                video.mimeType.contains("mpegurl", ignoreCase = true)
            val isCandidateHls = isLikelyHlsUrl(video.url, video.mimeType)

            if (isExplicitHls || isCandidateHls) {
                val hlsProbed = probeHlsPlaylist(video, requireValidM3uHeader = !isExplicitHls)
                if (hlsProbed != null) {
                    return@withContext hlsProbed
                } else if (!isExplicitHls) {
                    // Was an obfuscated candidate (/playlist, /manifest, workers.dev, play.php) that did not return #EXTM3U;
                    // continue to standard HEAD/Range probe in case it's a direct MP4/FLV stream
                }
            }

            var resolvedSize = video.sizeBytes
            var resolvedMime = video.mimeType
            var resolvedDispositionName: String? = null
            var headSucceeded = false
            var headSawNonVideoMime = false
            var headDetectedHls = false
            var headSawPngImage = false
            var triedPngHlsProbe = false

            for (mode in ProbeHeaderMode.values()) {
                val headReq = buildProbeRequestBuilder(video.url, video, mode).head().build()
                val shouldRetry = runCatching {
                    okHttpClient.newCall(headReq).execute().use { resp ->
                        if (!UrlUtils.isSafePublicHttpUrl(resp.request.url.toString())) {
                            return@withContext video
                        }
                        if (resp.isSuccessful) {
                            headSucceeded = true
                            val isDrmHeader = resp.header("X-DRM") != null ||
                                resp.header("Content-Protection") != null ||
                                resp.header("drm-token") != null

                            val rawCType = resp.header("Content-Type")
                            val cType = rawCType?.lowercase(Locale.ROOT)
                            if (isDrmHeader || cType?.contains("dash") == true) {
                                return@withContext video.copy(
                                    isDrmOrUnsupported = true,
                                    statusMessage = "This video can't be saved"
                                )
                            }

                            if (isExplicitHls || (cType?.contains("mpegurl") == true)) {
                                headDetectedHls = true
                                return@use false
                            }

                            val headContentLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L
                            if (cType?.startsWith("image/png") == true && headContentLength in 1L..524_288L) {
                                headSawPngImage = true
                            }

                            val isNonVideoMime = cType != null && (
                                cType.startsWith("text/html") ||
                                    cType.startsWith("text/css") ||
                                    cType.contains("javascript") ||
                                    cType.contains("json") ||
                                    cType.startsWith("image/") ||
                                    cType.startsWith("font/")
                                )
                            if (isNonVideoMime) {
                                // Do not drop URLs from HEAD non-video/disguised MIME; fall through to Range GET
                                headSawNonVideoMime = true
                                false
                            } else {
                                resolvedSize = resp.header("Content-Length")?.toLongOrNull() ?: resolvedSize
                                resolvedDispositionName = parseFileNameFromContentDisposition(resp.header("Content-Disposition"))
                                if (!rawCType.isNullOrBlank()) {
                                    resolvedMime = rawCType
                                }
                                false
                            }
                        } else {
                            resp.code == 403 || resp.code == 400 || resp.code == 405
                        }
                    }
                }.getOrDefault(false)

                if (headDetectedHls || (headSawPngImage && !hasExplicitMediaExtension)) {
                    if (headSawPngImage && !hasExplicitMediaExtension) {
                        triedPngHlsProbe = true
                    }
                    probeHlsPlaylist(video, requireValidM3uHeader = !headDetectedHls)?.let {
                        return@withContext it
                    }
                }
                if (!shouldRetry) break
            }

            // If HEAD failed, returned non-video MIME, or did not return Content-Length (<= 0L),
            // try GET with Range: bytes=0-0 across header modes.
            if (resolvedSize <= 0L || !headSucceeded || headSawNonVideoMime) {
                var detectedExtM3u = false
                var detectedPngHlsCandidate = false
                for (mode in ProbeHeaderMode.values()) {
                    val rangeReq = buildProbeRequestBuilder(video.url, video, mode)
                        .addHeader("Range", "bytes=0-0")
                        .build()

                    val shouldRetry = runCatching {
                        okHttpClient.newCall(rangeReq).execute().use { resp ->
                            if (!UrlUtils.isSafePublicHttpUrl(resp.request.url.toString())) {
                                return@withContext video
                            }
                            if (resp.isSuccessful || resp.code == 206) {
                                val isDrmHeader = resp.header("X-DRM") != null ||
                                    resp.header("Content-Protection") != null ||
                                    resp.header("drm-token") != null

                                val rawCType = resp.header("Content-Type")
                                val cType = rawCType?.lowercase(Locale.ROOT)
                                if (isDrmHeader || cType?.contains("dash") == true) {
                                    return@withContext video.copy(
                                        isDrmOrUnsupported = true,
                                        statusMessage = "This video can't be saved"
                                    )
                                }

                                val peekedBytes = runCatching {
                                    resp.body?.source()?.let { source ->
                                        val peek = source.peek()
                                        peek.request(64L)
                                        val toRead = minOf(peek.buffer.size, 64L)
                                        if (toRead > 0L) peek.readByteArray(toRead) else ByteArray(0)
                                    } ?: ByteArray(0)
                                }.getOrDefault(ByteArray(0))
                                val peekedPrefix = peekedBytes.toString(Charsets.UTF_8)
                                    .removePrefix("\uFEFF")
                                    .trimStart()

                                if (peekedPrefix.startsWith("#EXTM3U") || isExplicitHls || (cType?.contains("mpegurl") == true)) {
                                    detectedExtM3u = true
                                    return@use false
                                }

                                if (peekedPrefix.startsWith("WEBVTT", ignoreCase = true) ||
                                    cType?.contains("vtt", ignoreCase = true) == true
                                ) {
                                    return@withContext video.copy(isAdOrTinyClip = true)
                                }

                                val isHardWebAsset = cType != null && (
                                    cType.startsWith("text/css") ||
                                        cType.contains("javascript") ||
                                        cType.startsWith("font/")
                                    )
                                val isHtmlOrJson = cType != null &&
                                    (cType.startsWith("text/html") || cType.contains("json"))
                                if (isHardWebAsset || (!hasExplicitMediaExtension && isHtmlOrJson && !peekedPrefix.contains("#EXTM3U"))) {
                                    return@withContext video.copy(isAdOrTinyClip = true)
                                }

                                val isImageMime = cType != null && cType.startsWith("image/")
                                if (!isHtmlOrJson) {
                                    val contentRange = resp.header("Content-Range")
                                    resolvedSize = contentRange?.substringAfterLast('/')?.toLongOrNull()
                                        ?: resp.header("Content-Length")?.toLongOrNull()
                                        ?: resolvedSize
                                }

                                val isPngMagicBytes = peekedBytes.size >= 4 &&
                                    peekedBytes[0] == 0x89.toByte() &&
                                    peekedBytes[1] == 0x50.toByte() &&
                                    peekedBytes[2] == 0x4E.toByte() &&
                                    peekedBytes[3] == 0x47.toByte()
                                val isSingleBytePng206 = resp.code == 206 &&
                                    peekedBytes.size == 1 &&
                                    peekedBytes[0] == 0x89.toByte()
                                val isPngPrefixStr = peekedPrefix.startsWith("\u0089PNG") ||
                                    peekedPrefix.startsWith("\uFFFDPNG")
                                if (!triedPngHlsProbe &&
                                    !hasExplicitMediaExtension &&
                                    cType?.startsWith("image/png") == true &&
                                    (isPngMagicBytes || isSingleBytePng206 || isPngPrefixStr)
                                ) {
                                    detectedPngHlsCandidate = true
                                }

                                if (!rawCType.isNullOrBlank() && !isHtmlOrJson && !isImageMime) {
                                    resolvedMime = rawCType
                                }
                                if (resolvedDispositionName == null) {
                                    resolvedDispositionName = parseFileNameFromContentDisposition(resp.header("Content-Disposition"))
                                }
                                false
                            } else {
                                resp.code == 403 || resp.code == 400 || resp.code == 405
                            }
                        }
                    }.getOrDefault(false)

                    if (detectedExtM3u) {
                        return@withContext probeHlsPlaylist(video, requireValidM3uHeader = false) ?: video
                    }
                    if (detectedPngHlsCandidate && !triedPngHlsProbe) {
                        triedPngHlsProbe = true
                        probeHlsPlaylist(video, requireValidM3uHeader = true)?.let {
                            return@withContext it
                        }
                    }
                    if (!shouldRetry) break
                }
            }

            val parsedName = resolvedDispositionName ?: video.fileName
            val isAd = isLikelyAdVideo(video.url, resolvedSize, video.durationSec)

            val (resLabel, resHeight) = if (video.resolution.isNotBlank()) {
                video.resolution to video.height
            } else {
                extractResolution(parsedName).takeIf { it.first.isNotBlank() }
                    ?: extractResolution(video.url)
            }

            val isFlv = resolvedMime.contains("flv", ignoreCase = true) || cleanPath.endsWith(".flv") || cleanPath.endsWith(".f4v")
            val isMov = resolvedMime.contains("quicktime", ignoreCase = true) || cleanPath.endsWith(".mov")
            val resolvedQuality = when {
                resLabel.isNotBlank() -> when {
                    isFlv -> "$resLabel FLV"
                    isMov -> "$resLabel MOV"
                    else -> "$resLabel MP4"
                }
                resolvedSize > 50_000_000L -> "HD MP4"
                isFlv -> "FLV"
                isMov -> "MOV"
                resolvedMime.contains("webm", ignoreCase = true) -> "WebM"
                resolvedMime.contains("matroska", ignoreCase = true) -> "MKV"
                resolvedSize > 0L -> "MP4"
                else -> video.qualityLabel
            }

            val updatedVariant = VideoVariant(
                id = video.id,
                url = video.url,
                resolution = resLabel.ifBlank {
                    if (resolvedSize > 50_000_000L) "HD"
                    else when {
                        isFlv -> "FLV"
                        isMov -> "MOV"
                        else -> "MP4"
                    }
                },
                height = resHeight,
                sizeBytes = resolvedSize,
                fileName = parsedName,
                mimeType = resolvedMime
            )

            return@withContext video.copy(
                title = video.title,
                fileName = parsedName,
                sizeBytes = resolvedSize,
                mimeType = resolvedMime,
                qualityLabel = resolvedQuality,
                resolution = resLabel,
                height = resHeight,
                variants = listOf(updatedVariant),
                isPrimaryMovie = resolvedSize > 5_000_000L || resHeight >= 720 || video.durationSec >= 60.0,
                isAdOrTinyClip = isAd
            )
        } catch (e: Exception) {
            // Keep original video if probe encounters network error
        }

        video
    }

    /**
     * Fetches an HLS .m3u8 playlist (including obfuscated .txt/.json/workers.dev HLS manifests),
     * extracts master playlist resolution variants (#EXT-X-STREAM-INF),
     * and calculates total duration and estimated byte size for every resolution variant.
     */
    private fun probeHlsPlaylist(video: DetectedVideo, requireValidM3uHeader: Boolean = false): DetectedVideo? {
        if (!UrlUtils.isSafePublicHttpUrl(video.url)) return null
        return runCatching {
            val bodyText = fetchPlaylistText(video.url, video)
            if (bodyText == null) {
                return@runCatching if (requireValidM3uHeader) null else video
            }

            val isValidM3u = bodyText.contains("#EXTM3U") ||
                bodyText.contains("#EXT-X-STREAM-INF") ||
                bodyText.contains("#EXTINF")

            if (!isValidM3u) {
                return@runCatching if (requireValidM3uHeader) null else video
            }

            if (bodyText.contains("#EXT-X-KEY") &&
                (bodyText.contains("SAMPLE-AES", ignoreCase = true) || bodyText.contains("skd://", ignoreCase = true) || bodyText.contains("widevine", ignoreCase = true))
            ) {
                return@runCatching video.copy(
                    isDrmOrUnsupported = true,
                    statusMessage = "This video can't be saved"
                )
            }

            if (bodyText.contains("#EXT-X-STREAM-INF")) {
                var parsedVariants = parseHlsMasterVariants(bodyText, video.url, video.fileName)
                if (parsedVariants.isNotEmpty()) {
                    // Fetch the first variant's media playlist to calculate total duration (#EXTINF)
                    val firstVariant = parsedVariants.first()
                    val subPlaylistText = fetchPlaylistText(firstVariant.url, video)
                    val (durationSec, segmentCount, firstSegmentUrl) = if (subPlaylistText != null) {
                        parseMediaPlaylistStats(subPlaylistText, firstVariant.url)
                    } else {
                        Triple(video.durationSec, 0, null)
                    }

                    // If we have a sample segment and bandwidth wasn't in the master playlist, probe 1 segment size
                    val sampleSegBytes = if (firstSegmentUrl != null && parsedVariants.all { it.bandwidth <= 0L }) {
                        probeSingleSegmentSize(firstSegmentUrl, video)
                    } else 0L

                    parsedVariants = parsedVariants.map { v ->
                        val estimatedSize = estimateVariantSizeBytes(
                            bandwidth = v.bandwidth,
                            height = v.height,
                            durationSec = durationSec,
                            segmentCount = segmentCount,
                            sampleSegmentBytes = sampleSegBytes
                        )
                        v.copy(sizeBytes = estimatedSize)
                    }

                    val best = parsedVariants.first()
                    return@runCatching video.copy(
                        sizeBytes = best.sizeBytes,
                        durationSec = durationSec,
                        mimeType = "application/x-mpegurl",
                        resolution = best.resolution,
                        height = best.height,
                        qualityLabel = "${best.resolution} HLS",
                        variants = parsedVariants,
                        isPrimaryMovie = true
                    )
                }
            } else if (bodyText.contains("#EXTINF")) {
                val (durationSec, segmentCount, firstSegmentUrl) = parseMediaPlaylistStats(bodyText, video.url)

                val sampleSegBytes = if (firstSegmentUrl != null) {
                    probeSingleSegmentSize(firstSegmentUrl, video)
                } else 0L

                val estimatedSize = estimateVariantSizeBytes(
                    bandwidth = 0L,
                    height = video.height.takeIf { it > 0 } ?: 720,
                    durationSec = durationSec,
                    segmentCount = segmentCount,
                    sampleSegmentBytes = sampleSegBytes
                )
                val resLabel = video.resolution.ifBlank { "HLS" }
                val updatedVariant = VideoVariant(
                    id = video.id,
                    url = video.url,
                    resolution = resLabel,
                    height = video.height,
                    sizeBytes = estimatedSize,
                    fileName = video.fileName,
                    mimeType = "application/x-mpegurl"
                )
                return@runCatching video.copy(
                    sizeBytes = estimatedSize,
                    durationSec = durationSec,
                    mimeType = "application/x-mpegurl",
                    variants = listOf(updatedVariant),
                    isPrimaryMovie = true
                )
            }

            video.copy(mimeType = "application/x-mpegurl", isPrimaryMovie = true)
        }.getOrDefault(if (requireValidM3uHeader) null else video)
    }

    private fun extractOrigin(rawUrl: String): String {
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: return ""
            val port = if (uri.port != -1 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            "$scheme://$host$port"
        }.getOrDefault("")
    }

    private fun fetchPlaylistText(url: String, video: DetectedVideo): String? {
        if (!UrlUtils.isSafePublicHttpUrl(url)) return null
        for (mode in ProbeHeaderMode.values()) {
            val req = buildProbeRequestBuilder(url, video, mode).get().build()
            val result = runCatching {
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!UrlUtils.isSafePublicHttpUrl(resp.request.url.toString())) {
                        return@use false to null
                    }
                    if (resp.isSuccessful) {
                        val bodyText = resp.body?.source()?.let { source ->
                            source.request(524_288L)
                            val toRead = minOf(source.buffer.size, 524_288L)
                            val rawBytes = if (toRead > 0L) {
                                source.buffer.clone().readByteArray(toRead)
                            } else {
                                ByteArray(0)
                            }
                            val unwrapped = HlsPlaylistParser.unwrapPngContainerPayload(rawBytes)
                            String(unwrapped ?: rawBytes, Charsets.UTF_8)
                        }
                        false to bodyText
                    } else {
                        val shouldRetry = resp.code == 403 || resp.code == 400 || resp.code == 405
                        shouldRetry to null
                    }
                }
            }.getOrElse { false to null }

            if (!result.first) {
                return result.second
            }
        }
        return null
    }

    private fun parseMediaPlaylistStats(playlistText: String, playlistUrl: String): Triple<Double, Int, String?> {
        var totalDuration = 0.0
        var segmentCount = 0
        var sampleSegmentUrl: String? = null
        val lines = playlistText.lines()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXTINF:", ignoreCase = true)) {
                val durStr = trimmed.substringAfter("#EXTINF:").substringBefore(',').trim()
                val dur = durStr.toDoubleOrNull() ?: 0.0
                totalDuration += dur
                segmentCount++
            } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                if (sampleSegmentUrl == null) {
                    sampleSegmentUrl = runCatching {
                        URI(playlistUrl).resolve(trimmed).toString()
                    }.getOrDefault(trimmed)
                }
            }
        }
        return Triple(totalDuration, segmentCount, sampleSegmentUrl)
    }

    private fun probeSingleSegmentSize(segmentUrl: String, video: DetectedVideo): Long {
        if (!UrlUtils.isSafePublicHttpUrl(segmentUrl)) return 0L
        for (mode in ProbeHeaderMode.values()) {
            val headReq = buildProbeRequestBuilder(segmentUrl, video, mode).head().build()
            val result = runCatching {
                okHttpClient.newCall(headReq).execute().use { resp ->
                    if (!UrlUtils.isSafePublicHttpUrl(resp.request.url.toString())) {
                        return@use false to 0L
                    }
                    if (resp.isSuccessful) {
                        false to (resp.header("Content-Length")?.toLongOrNull() ?: 0L)
                    } else {
                        val shouldRetry = resp.code == 403 || resp.code == 400 || resp.code == 405
                        shouldRetry to 0L
                    }
                }
            }.getOrElse { false to 0L }

            if (!result.first) {
                return result.second
            }
        }
        return 0L
    }

    private fun estimateVariantSizeBytes(
        bandwidth: Long,
        height: Int,
        durationSec: Double,
        segmentCount: Int,
        sampleSegmentBytes: Long
    ): Long {
        if (bandwidth > 0L && durationSec > 0.0) {
            return ((bandwidth.toDouble() * durationSec) / 8.0).toLong()
        }
        if (sampleSegmentBytes > 0L && segmentCount > 0) {
            return sampleSegmentBytes * segmentCount
        }
        if (durationSec > 0.0) {
            val estimatedBitrate = when {
                height >= 2160 -> 8_000_000L
                height >= 1440 -> 5_000_000L
                height >= 1080 -> 3_200_000L
                height >= 720 -> 1_800_000L
                height >= 480 -> 950_000L
                height >= 360 -> 550_000L
                else -> 1_500_000L
            }
            return ((estimatedBitrate.toDouble() * durationSec) / 8.0).toLong()
        }
        return 0L
    }

    internal fun parseHlsMasterVariants(
        playlistContent: String,
        masterUrl: String,
        baseFileName: String
    ): List<VideoVariant> {
        val lines = playlistContent.lines()
        val variantsByRes = linkedMapOf<String, VideoVariant>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) {
                var height = 0
                var resLabel = ""

                val bwMatch = Regex("(?:AVERAGE-)?BANDWIDTH=(\\d+)", RegexOption.IGNORE_CASE).find(line)
                val bandwidth = bwMatch?.groupValues?.get(1)?.toLongOrNull() ?: 0L

                val resMatch = Regex("RESOLUTION=(\\d+)x(\\d+)", RegexOption.IGNORE_CASE).find(line)
                if (resMatch != null) {
                    val w = resMatch.groupValues[1].toIntOrNull() ?: 0
                    val h = resMatch.groupValues[2].toIntOrNull() ?: 0
                    val minDim = minOf(w, h)
                    val mapped = mapHeightToLabel(if (minDim > 0) minDim else h)
                    resLabel = mapped.first
                    height = mapped.second
                }

                if (resLabel.isBlank()) {
                    val nameMatch = Regex("NAME=\"?(\\d{3,4}[pP]?)\"?", RegexOption.IGNORE_CASE).find(line)
                    if (nameMatch != null) {
                        val h = nameMatch.groupValues[1].lowercase(Locale.ROOT).removeSuffix("p").toIntOrNull() ?: 0
                        val mapped = mapHeightToLabel(h)
                        resLabel = mapped.first
                        height = mapped.second
                    }
                }

                // Find next non-empty, non-comment URI line
                var j = i + 1
                var uriLine: String? = null
                while (j < lines.size) {
                    val candidate = lines[j].trim()
                    if (candidate.isNotEmpty() && !candidate.startsWith("#")) {
                        uriLine = candidate
                        break
                    }
                    j++
                }

                if (uriLine != null) {
                    val resolvedUrl = runCatching {
                        URI(masterUrl).resolve(uriLine).toString()
                    }.getOrDefault(uriLine)

                    if (UrlUtils.isSafePublicHttpUrl(resolvedUrl)) {
                        if (resLabel.isBlank()) {
                            val fromUrl = extractResolution(resolvedUrl)
                            resLabel = fromUrl.first
                            height = fromUrl.second
                        }

                        if (resLabel.isBlank()) {
                            val mapped = when {
                                bandwidth >= 4_500_000L -> "1080p" to 1080
                                bandwidth >= 2_200_000L -> "720p" to 720
                                bandwidth >= 1_000_000L -> "480p" to 480
                                bandwidth > 0L -> "360p" to 360
                                else -> "Auto" to 0
                            }
                            resLabel = mapped.first
                            height = mapped.second
                        }

                        val variantFileName = buildFileNameWithResolution(baseFileName, resLabel)
                        val variant = VideoVariant(
                            id = generateId(resolvedUrl),
                            url = resolvedUrl,
                            resolution = resLabel,
                            height = height,
                            sizeBytes = 0L,
                            fileName = variantFileName,
                            mimeType = "application/x-mpegurl",
                            bandwidth = bandwidth
                        )

                        val existing = variantsByRes[resLabel]
                        if (existing == null || bandwidth > existing.bandwidth) {
                            variantsByRes[resLabel] = variant
                        }
                    }
                    i = j
                }
            }
            i++
        }

        return variantsByRes.values.sortedByDescending { it.height }
    }

    /**
     * Builds an MP4 filename suffixed with the resolution (e.g. `Action_Movie_1080p.mp4`) if not already present.
     */
    fun buildFileNameWithResolution(baseFileName: String, resolution: String): String {
        val cleanRes = resolution.trim()
        if (cleanRes.isBlank() || cleanRes.equals("MP4", ignoreCase = true) || cleanRes.equals("Auto", ignoreCase = true)) {
            return baseFileName
        }
        val ext = if (baseFileName.contains('.')) "." + baseFileName.substringAfterLast('.') else ".mp4"
        val stem = baseFileName.substringBeforeLast('.', baseFileName)
        if (stem.contains(cleanRes, ignoreCase = true)) {
            return "$stem$ext"
        }
        return "${stem}_${cleanRes}$ext"
    }

    /**
     * Lightweight invocation triggering a DOM/player rescan without re-parsing the full injected script.
     */
    fun getLightweightRescanScript(): String = "if(window.__vidflowRescan){window.__vidflowRescan();}"

    /**
     * DOM sniffer JavaScript that observes <video> and <source> elements, monitors DOM mutations,
     * hooks fetch/XHR (including obfuscated #EXTM3U response bodies used by Cineby/Vidlink),
     * extracts YouTube progressive & adaptive streams from ytInitialPlayerResponse,
     * and intercepts candidate media streams from dynamic players.
     */
    fun getDomVideoSnifferScript(): String {
        return """
            (function() {
                try {
                    if (window.__vidflowSnifferInstalled) {
                        if (window.__vidflowRescan) window.__vidflowRescan();
                        return;
                    }
                    window.__vidflowSnifferInstalled = true;
                    window.__vidflowVastAdUrls = window.__vidflowVastAdUrls || {};

                    function isAdUrl(u) {
                        if (!u || typeof u !== 'string') return true;
                        var low = u.toLowerCase();
                        if (low.indexOf('googlevideo.com') !== -1 && (low.indexOf('&adformat=') !== -1 || low.indexOf('?adformat=') !== -1)) return true;
                        var adTerms = ['doubleclick', 'googlesyndication', '2mdn.net', 'imasdk', 'exoclick', 'exosrv', 'magsrv', 'realsrv', 'tsyndicate', 'aucdn', 'fluidplayer', 'propellerads', 'popads', 'popunder', 'juicyads', 'adtng', 'clickadu', 'hilltopads', 'adsterra', 'spotx', 'springserve', 'teads.tv', 'vidoomy', '/ad/', '_ad.', '-ad.', '/ad_', 'ad_tag', '/ads/', 'adserver', 'adbreak', 'preroll', 'midroll', 'postroll', '/vast/', '/vast.php', '/vast?', 'vpaid', 'promo_ad', 'bumper', 'outstream', 'ctv_ad', 'video_ad', 'ad-delivery', 'ad_creative', 'creative_id', 'adtag'];
                        for (var i = 0; i < adTerms.length; i++) {
                            if (low.indexOf(adTerms[i]) !== -1) return true;
                        }
                        return false;
                    }

                    function isNonVideoTrackUrl(u) {
                        if (!u || typeof u !== 'string') return false;
                        var low = u.toLowerCase();
                        if (low.indexOf('kind=thumbs') !== -1 || low.indexOf('kind=thumb') !== -1) return true;
                        var cleanPath = low.split('?')[0].split('#')[0];
                        return (cleanPath.length >= 4 && cleanPath.slice(-4) === '.vtt') ||
                            (cleanPath.length >= 4 && cleanPath.slice(-4) === '.srt');
                    }

                    function hasIgnoredExt(cleanPath) {
                        var ignored = ['.js', '.css', '.ts', '.m4s', '.m4a', '.mp4', '.flv', '.f4v', '.m4v', '.mov', '.webm', '.mkv', '.bin', '.png', '.jpg', '.jpeg', '.webp', '.gif', '.svg', '.woff', '.woff2', '.ico'];
                        for (var i = 0; i < ignored.length; i++) {
                            var ext = ignored[i];
                            if (cleanPath.length >= ext.length && cleanPath.slice(-ext.length) === ext) return true;
                        }
                        return false;
                    }

                    function hasPngRoUdChunk(buf) {
                        try {
                            if (!buf || buf.byteLength < 20) return false;
                            var u8 = new Uint8Array(buf);
                            var sig = [137, 80, 78, 71, 13, 10, 26, 10];
                            for (var i = 0; i < 8; i++) {
                                if (u8[i] !== sig[i]) return false;
                            }
                            var dv = new DataView(buf);
                            var off = 8;
                            while (off + 8 <= buf.byteLength) {
                                var len = dv.getUint32(off);
                                var ctype = dv.getUint32(off + 4);
                                if (len < 0 || off + 8 + len > buf.byteLength) break;
                                if (ctype === 0x726F5564) return true; // 'roUd'
                                off += 12 + len;
                            }
                        } catch(e) {}
                        return false;
                    }

                    function cleanEscapedUrl(u) {
                        if (!u || typeof u !== 'string') return '';
                        return u.replace(/\\+\//g, '/')
                            .replace(/\\{1,2}u002[fF]/g, '/')
                            .replace(/\\{1,2}u0026/g, '&')
                            .replace(/&amp;/g, '&')
                            .trim();
                    }

                    function recordVastAdUrls(xmlText) {
                        try {
                            if (!xmlText || typeof xmlText !== 'string' || xmlText.length > 524288) return;
                            var lowXml = xmlText.toLowerCase();
                            if (lowXml.indexOf('<vast') === -1 || lowXml.indexOf('<mediafile') === -1) return;
                            var mfRe = /<MediaFile\b[^>]*>([\s\S]*?)<\/MediaFile>/gi;
                            var m;
                            while ((m = mfRe.exec(xmlText)) !== null) {
                                var body = (m[1] || '').replace(/<!\[CDATA\[/gi, '').replace(/\]\]>/g, '').trim();
                                if (!body) continue;
                                var cleanedBody = cleanEscapedUrl(body);
                                var urlRe = /https?:\/\/[^\s"'<>]+/gi;
                                var um;
                                while ((um = urlRe.exec(cleanedBody)) !== null) {
                                    try {
                                        var resolved = new URL(um[0], window.location.href).href;
                                        window.__vidflowVastAdUrls[resolved] = true;
                                        window.__vidflowVastAdUrls[um[0]] = true;
                                        var bridge = window.VidFlowSniffer || window.VidFlowBridge;
                                        if (bridge && bridge.onAdVideoDetected) {
                                            bridge.onAdVideoDetected(resolved);
                                        }
                                    } catch(eUrl) {}
                                }
                            }
                        } catch(e) {}
                    }

                    function isMediaTriggerUrl(url) {
                        if (!url || typeof url !== 'string') return false;
                        if (isNonVideoTrackUrl(url)) return false;
                        var low = url.toLowerCase();
                        var cleanPath = low.split('?')[0].split('#')[0];
                        var ignoredExts = ['.js', '.css', '.ts', '.m4s', '.vtt', '.srt', '.png', '.jpg', '.jpeg', '.webp', '.gif', '.svg', '.woff', '.woff2', '.ico'];
                        for (var i = 0; i < ignoredExts.length; i++) {
                            var ext = ignoredExts[i];
                            if (cleanPath.length >= ext.length && cleanPath.slice(-ext.length) === ext) {
                                return false;
                            }
                        }
                        return low.indexOf('.m3u8') !== -1 ||
                            cleanPath.slice(-4) === '.m3u' ||
                            cleanPath.indexOf('.m3u/') !== -1 ||
                            low.indexOf('.mp4') !== -1 ||
                            low.indexOf('.flv') !== -1 ||
                            low.indexOf('.m4v') !== -1 ||
                            low.indexOf('.mov') !== -1 ||
                            low.indexOf('/master') !== -1 ||
                            low.indexOf('/playlist') !== -1 ||
                            low.indexOf('/manifest') !== -1 ||
                            low.indexOf('/hls/') !== -1 ||
                            low.indexOf('/m3u8') !== -1 ||
                            low.indexOf('get_file') !== -1 ||
                            low.indexOf('videoplayback') !== -1 ||
                            low.indexOf('mime_type=video') !== -1 ||
                            low.indexOf('workers.dev') !== -1 ||
                            low.indexOf('douyinvod') !== -1 ||
                            low.indexOf('bilivideo') !== -1 ||
                            low.indexOf('xhscdn') !== -1 ||
                            low.indexOf('weibocdn') !== -1;
                    }

                    function scanTextForEncodedVideoPayload(txt) {
                        if (!txt || typeof txt !== 'string' || txt.length > 262144) return 0;
                        var srcTxt = (txt.indexOf('\\"') !== -1) ? txt.replace(/\\+"/g, '"') : txt;
                        if (srcTxt.indexOf('"d"') === -1 && srcTxt.indexOf("'d'") === -1 && srcTxt.indexOf('d:') === -1) return 0;
                        var evRe = /["']?ev["']?\s*:\s*(?:\${'$'}[A-Za-z0-9_]+\[\d+\]\s*=\s*)?\{\s*["']?d["']?\s*:\s*["']([A-Za-z0-9+/=_-]{24,})["']\s*,\s*["']?k["']?\s*:\s*(\d{1,3})\s*\}/g;
                        var count = 0;
                        var m;
                        while ((m = evRe.exec(srcTxt)) !== null && count < 10) {
                            try {
                                var b64 = m[1].replace(/-/g, '+').replace(/_/g, '/');
                                while (b64.length % 4 !== 0) { b64 += '='; }
                                var b = atob(b64);
                                var shift = parseInt(m[2], 10);
                                var out = '';
                                for (var si = 0; si < b.length; si++) {
                                    out += String.fromCharCode(b.charCodeAt(si) - shift);
                                }
                                var obj = JSON.parse(out);
                                if (obj && typeof obj.videoUrl === 'string' && obj.videoUrl.trim()) {
                                    var vu = obj.videoUrl.trim();
                                    var lowVu = vu.toLowerCase();
                                    var mimeHint = (lowVu.indexOf('/hls/') !== -1 || lowVu.indexOf('.m3u8') !== -1) ? 'application/x-mpegurl' : '';
                                    notify(vu, false, "Auto", "", 0, mimeHint);
                                    count++;
                                }
                            } catch(eEv) {}
                        }
                        return count;
                    }

                    function scanTextForStreamUrls(txt, maxMatches) {
                        if (!txt || typeof txt !== 'string' || txt.length > 262144) return 0;
                        var count = scanTextForEncodedVideoPayload(txt);
                        if (txt.indexOf('http') === -1) return count;
                        var normalized = cleanEscapedUrl(txt);
                        var streamRe = /https?:\/\/[^\s"'<>\\]+?\.(?:m3u8|m3u|mp4|flv)(?=[\s"'<>\\?#]|$)(?:\?[^\s"'<>\\]*)?/gi;
                        var limit = maxMatches || 10;
                        var m;
                        while ((m = streamRe.exec(normalized)) !== null && count < limit) {
                            count++;
                            notify(m[0], false, "", "", 0);
                        }
                        return count;
                    }

                    function extractMediaTitle(el) {
                        try {
                            if (el) {
                                var attrTitle = el.getAttribute('title') || el.getAttribute('data-title') || el.getAttribute('aria-label') || el.getAttribute('alt');
                                if (attrTitle && attrTitle.trim().length > 2) return attrTitle.trim();
                            }
                            var ogTitle = document.querySelector('meta[property="og:title"], meta[name="twitter:title"]');
                            if (ogTitle && ogTitle.content && ogTitle.content.trim().length > 2) {
                                return ogTitle.content.trim();
                            }
                            var h1 = document.querySelector('h1, .ytm-slim-video-metadata-header .slim-video-information-title');
                            if (h1 && h1.textContent && h1.textContent.trim().length > 2 && h1.textContent.trim().length < 140) {
                                return h1.textContent.trim();
                            }
                        } catch(e) {}
                        return document.title || "";
                    }

                    function notify(src, isDrm, resHint, customTitle, durationSec, mimeHint) {
                        if (!src || typeof src !== 'string') return;
                        var clean = cleanEscapedUrl(src);
                        if (clean.length === 0 || clean.indexOf('blob:') === 0 || clean.indexOf('data:') === 0) return;
                        if (isNonVideoTrackUrl(clean)) return;
                        if (isAdUrl(clean)) return;
                        if (window.__vidflowVastAdUrls && window.__vidflowVastAdUrls[clean]) return;
                        try {
                            var resolved = new URL(clean, window.location.href).href;
                            if (resolved.indexOf('http://') !== 0 && resolved.indexOf('https://') !== 0) return;
                            if (isNonVideoTrackUrl(resolved)) return;
                            if (isAdUrl(resolved)) return;
                            if (window.__vidflowVastAdUrls && window.__vidflowVastAdUrls[resolved]) return;
                            var pageTitle = customTitle || extractMediaTitle(null);
                            var dur = (typeof durationSec === 'number' && !isNaN(durationSec) && isFinite(durationSec)) ? durationSec : 0;
                            var bridge = window.VidFlowSniffer || window.VidFlowBridge;
                            if (bridge && bridge.onVideoDetected) {
                                bridge.onVideoDetected(resolved, pageTitle, Boolean(isDrm), resHint || "", dur, mimeHint || "");
                            }
                        } catch(e) {}
                    }

                    function inspectYouTubePlayerResponse() {
                        try {
                            if (window.location.hostname.indexOf('youtube.com') === -1 && window.location.hostname.indexOf('youtu.be') === -1) return;
                            var pr = window.ytInitialPlayerResponse;
                            if (!pr && window.ytplayer && window.ytplayer.config && window.ytplayer.config.args && window.ytplayer.config.args.raw_player_response) {
                                pr = window.ytplayer.config.args.raw_player_response;
                            }
                            if (!pr || !pr.streamingData) return;
                            var sd = pr.streamingData;
                            var title = (pr.videoDetails && pr.videoDetails.title) ? pr.videoDetails.title : extractMediaTitle(null);
                            var dur = (pr.videoDetails && pr.videoDetails.lengthSeconds) ? parseFloat(pr.videoDetails.lengthSeconds) : 0;
                            if (sd.hlsManifestUrl) {
                                notify(sd.hlsManifestUrl, false, "Auto", title, dur);
                            }
                            var formats = (sd.formats || []).concat(sd.adaptiveFormats || []);
                            for (var i = 0; i < formats.length; i++) {
                                var f = formats[i];
                                if (f && f.url && f.mimeType && f.mimeType.indexOf('video/') === 0) {
                                    var qLabel = f.qualityLabel || (f.height ? (f.height + 'p') : '');
                                    notify(f.url, false, qLabel, title, dur);
                                }
                            }
                        } catch(e) {}
                    }

                    function inspectVideo(el) {
                        if (!el) return;
                        var dur = (typeof el.duration === 'number' && !isNaN(el.duration) && isFinite(el.duration)) ? el.duration : 0;
                        var hasDrm = Boolean(el.mediaKeys || el.webkitMediaKeys || (el.dataset && el.dataset.vidflowDrm === "true"));
                        var vHeight = (el.videoHeight && el.videoHeight > 0) ? (el.videoHeight + "p") : "";
                        var mediaTitle = extractMediaTitle(el);
                        if (el.currentSrc) notify(el.currentSrc, hasDrm, vHeight, mediaTitle, dur);
                        else if (el.src) notify(el.src, hasDrm, vHeight, mediaTitle, dur);

                        var dataAttrs = ['data-src', 'data-url', 'data-video', 'data-play-url'];
                        for (var a = 0; a < dataAttrs.length; a++) {
                            var dv = el.getAttribute ? el.getAttribute(dataAttrs[a]) : null;
                            if (dv) notify(dv, hasDrm, vHeight, mediaTitle, dur);
                        }

                        var sources = el.querySelectorAll ? el.querySelectorAll('source') : [];
                        for (var i = 0; i < sources.length; i++) {
                            var s = sources[i];
                            var sRes = s.getAttribute('label') || s.getAttribute('res') || s.getAttribute('size') || vHeight;
                            if (s.src) notify(s.src, hasDrm, sRes, mediaTitle, dur);
                        }
                        inspectYouTubePlayerResponse();
                    }

                    function decodeMacPlayerUrl(rawUrl, encryptFlag) {
                        if (!rawUrl || typeof rawUrl !== 'string') return '';
                        var u = rawUrl.trim();
                        if (!u) return '';
                        try {
                            if (encryptFlag == 1) {
                                try { return decodeURIComponent(unescape(u)); } catch(e1) { return unescape(u); }
                            } else if (encryptFlag == 2) {
                                var b = atob(u);
                                try { return decodeURIComponent(unescape(b)); } catch(e2) { return unescape(b); }
                            }
                        } catch(e) {}
                        return u;
                    }

                    function inspectChineseAndEmbeddedPlayers() {
                        // 1. MacCMS and common Chinese player globals
                        try {
                            var macObjs = [window.player_aaaa, window.player_data, window.MacPlayer, window.cms_player, window.play_info];
                            for (var mi = 0; mi < macObjs.length; mi++) {
                                var mo = macObjs[mi];
                                if (mo && typeof mo === 'object') {
                                    var enc = mo.encrypt !== undefined ? mo.encrypt : mo.Encrypt;
                                    var rawU = mo.url || mo.PlayUrl || mo.play_url;
                                    if (typeof rawU === 'string' && rawU.trim()) {
                                        var decU = decodeMacPlayerUrl(rawU, enc);
                                        if (decU) notify(decU, false, "", "", 0);
                                    }
                                }
                            }
                        } catch(e) {}

                        // 2. Bilibili __playinfo__
                        try {
                            var pi = window.__playinfo__;
                            if (pi && pi.data) {
                                if (pi.data.durl && pi.data.durl.length) {
                                    for (var di = 0; di < pi.data.durl.length; di++) {
                                        var du = pi.data.durl[di];
                                        if (du && du.url) notify(du.url, false, "", "", 0);
                                    }
                                }
                                if (pi.data.dash && pi.data.dash.video && pi.data.dash.video.length) {
                                    for (var vi = 0; vi < pi.data.dash.video.length; vi++) {
                                        var dv = pi.data.dash.video[vi];
                                        var bUrl = dv && (dv.baseUrl || dv.base_url);
                                        if (bUrl) {
                                            var hHint = dv.height ? (dv.height + 'p') : '';
                                            notify(bUrl, false, hHint, "", 0);
                                        }
                                    }
                                }
                            }
                        } catch(e) {}

                        // 3. Common global player URLs & DPlayer / ArtPlayer / generic player instances
                        try {
                            var strGlobals = [window.video_url, window.playUrl, window.m3u8_url, window.videoUrl];
                            for (var gi = 0; gi < strGlobals.length; gi++) {
                                if (typeof strGlobals[gi] === 'string' && strGlobals[gi].trim()) {
                                    notify(strGlobals[gi], false, "", "", 0);
                                }
                            }
                            if (window.dp) {
                                if (window.dp.options && window.dp.options.video && window.dp.options.video.url) {
                                    notify(window.dp.options.video.url, false, "", "", 0);
                                }
                                if (window.dp.video) {
                                    if (typeof window.dp.video === 'string') notify(window.dp.video, false, "", "", 0);
                                    else inspectVideo(window.dp.video);
                                }
                            }
                            if (window.art) {
                                if (window.art.option && window.art.option.url) {
                                    notify(window.art.option.url, false, "", "", 0);
                                }
                                if (window.art.video) {
                                    if (typeof window.art.video === 'string') notify(window.art.video, false, "", "", 0);
                                    else inspectVideo(window.art.video);
                                }
                            }
                            if (window.player && typeof window.player === 'object') {
                                var pCands = [window.player.url, window.player.src, window.player.videoUrl];
                                for (var pci = 0; pci < pCands.length; pci++) {
                                    if (typeof pCands[pci] === 'string' && pCands[pci].trim()) {
                                        notify(pCands[pci], false, "", "", 0);
                                    }
                                }
                            }
                        } catch(e) {}

                        // 4. Inspect iframes (query parameter URL extraction + same-origin DOM inspection)
                        try {
                            var iframes = document.querySelectorAll('iframe');
                            var ifrParamNames = ['url', 'v', 'src', 'play', 'video', 'm3u8', 'mp4', 'file', 'link'];
                            for (var fi = 0; fi < iframes.length; fi++) {
                                var ifr = iframes[fi];
                                var ifrSrc = (ifr.getAttribute && ifr.getAttribute('src')) || ifr.src || '';
                                if (ifrSrc && ifrSrc.indexOf('?') !== -1) {
                                    try {
                                        var parsedIfr = new URL(ifrSrc, window.location.href);
                                        for (var piIdx = 0; piIdx < ifrParamNames.length; piIdx++) {
                                            var rawParam = parsedIfr.searchParams.get(ifrParamNames[piIdx]);
                                            if (rawParam) {
                                                var cand = rawParam.trim();
                                                if (cand.indexOf('http://') !== 0 && cand.indexOf('https://') !== 0 && cand.indexOf('%') !== -1) {
                                                    try { cand = decodeURIComponent(cand); } catch(eDec) {}
                                                }
                                                if (cand.indexOf('http://') !== 0 && cand.indexOf('https://') !== 0) {
                                                    try {
                                                        var b64 = atob(cand);
                                                        if (b64 && (b64.indexOf('http://') === 0 || b64.indexOf('https://') === 0)) {
                                                            cand = b64;
                                                        }
                                                    } catch(eB64) {}
                                                }
                                                var lowCand = cand.toLowerCase();
                                                if ((lowCand.indexOf('http://') === 0 || lowCand.indexOf('https://') === 0) &&
                                                    (lowCand.indexOf('.m3u8') !== -1 || lowCand.indexOf('.m3u') !== -1 ||
                                                     lowCand.indexOf('.mp4') !== -1 || lowCand.indexOf('.flv') !== -1 ||
                                                     lowCand.indexOf('/hls/') !== -1)) {
                                                    notify(cand, false, "", "", 0);
                                                }
                                            }
                                        }
                                    } catch(eUrl) {}
                                }
                                try {
                                    var ifrDoc = ifr.contentDocument || (ifr.contentWindow && ifr.contentWindow.document);
                                    if (ifrDoc && ifrDoc.querySelectorAll) {
                                        var ifrVids = ifrDoc.querySelectorAll('video');
                                        for (var iv = 0; iv < ifrVids.length; iv++) {
                                            inspectVideo(ifrVids[iv]);
                                        }
                                    }
                                } catch(eSameOrigin) {}
                            }
                        } catch(e) {}

                        // 5. Inspect data-* stream attributes on video and player elements
                        try {
                            var attrNames = ['data-src', 'data-url', 'data-video', 'data-play-url'];
                            var dataEls = document.querySelectorAll('video, [data-video], [data-play-url], [data-src], [data-url]');
                            var maxDataEls = Math.min(dataEls.length, 200);
                            for (var de = 0; de < maxDataEls; de++) {
                                var del = dataEls[de];
                                if (!del || del.tagName === 'IMG') continue;
                                for (var an = 0; an < attrNames.length; an++) {
                                    var av = del.getAttribute ? del.getAttribute(attrNames[an]) : null;
                                    if (av) {
                                        var lowAv = av.toLowerCase();
                                        if (lowAv.indexOf('.m3u8') !== -1 || lowAv.indexOf('.m3u') !== -1 ||
                                            lowAv.indexOf('.mp4') !== -1 || lowAv.indexOf('.flv') !== -1 ||
                                            lowAv.indexOf('.m4v') !== -1 || lowAv.indexOf('.mov') !== -1 ||
                                            lowAv.indexOf('/hls/') !== -1) {
                                            notify(av, false, "", extractMediaTitle(del), 0);
                                        }
                                    }
                                }
                            }
                        } catch(e) {}

                        // 6. Bounded scan of inline <script> tags
                        try {
                            var scripts = document.querySelectorAll('script:not([src])');
                            var scannedScripts = 0;
                            var matchedUrls = 0;
                            for (var si = 0; si < scripts.length && scannedScripts < 40 && matchedUrls < 10; si++) {
                                var sc = scripts[si];
                                if (sc.src) continue;
                                scannedScripts++;
                                var body = sc.textContent;
                                if (!body || body.length >= 200000) continue;
                                matchedUrls += scanTextForStreamUrls(body, 10 - matchedUrls);
                            }
                        } catch(e) {}
                    }

                    function rescanDomAndPlayers() {
                        try {
                            var currentVids = document.querySelectorAll('video');
                            for (var k = 0; k < currentVids.length; k++) {
                                inspectVideo(currentVids[k]);
                            }
                            inspectYouTubePlayerResponse();
                            inspectChineseAndEmbeddedPlayers();
                        } catch(e) {}
                    }
                    window.__vidflowRescan = rescanDomAndPlayers;

                    if (window.HTMLMediaElement && !window.__vidflowMediaHooked) {
                        window.__vidflowMediaHooked = true;
                        var origPlay = HTMLMediaElement.prototype.play;
                        HTMLMediaElement.prototype.play = function() {
                            try { inspectVideo(this); } catch(e) {}
                            return origPlay.apply(this, arguments);
                        };
                        var origLoad = HTMLMediaElement.prototype.load;
                        HTMLMediaElement.prototype.load = function() {
                            try { inspectVideo(this); } catch(e) {}
                            return origLoad.apply(this, arguments);
                        };
                    }

                    if (!window.__vidflowMediaEventsHooked) {
                        window.__vidflowMediaEventsHooked = true;
                        var onMediaEvent = function(e) {
                            try {
                                if (e && e.target && e.target.tagName === 'VIDEO') {
                                    inspectVideo(e.target);
                                }
                            } catch(err) {}
                        };
                        document.addEventListener('play', onMediaEvent, true);
                        document.addEventListener('loadedmetadata', onMediaEvent, true);
                    }

                    if (window.fetch && !window.__vidflowFetchHooked) {
                        window.__vidflowFetchHooked = true;
                        var origFetch = window.fetch;
                        window.fetch = function(input, init) {
                            var url = '';
                            try {
                                url = typeof input === 'string' ? input : (input && input.url ? input.url : '');
                                if (url && isMediaTriggerUrl(url)) {
                                    notify(url, false, "", "", 0);
                                }
                            } catch(e) {}
                            var p = origFetch.apply(this, arguments);
                            if (p && typeof p.then === 'function' && url && url.indexOf('blob:') !== 0) {
                                p.then(function(resp) {
                                    try {
                                        if (!resp || !resp.clone) return;
                                        var ct = (resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '').toLowerCase() : '';
                                        if (ct.indexOf('mpegurl') !== -1 || ct.indexOf('video/') === 0) {
                                            notify(resp.url || url, false, "", "", 0, ct.indexOf('mpegurl') !== -1 ? "application/x-mpegurl" : "");
                                            return;
                                        }
                                        var cl = (resp.headers && resp.headers.get) ? resp.headers.get('content-length') : null;
                                        var clNum = cl ? parseInt(cl, 10) : 0;
                                        var withinLimit = (!cl || isNaN(clNum) || clNum <= 524288);
                                        var respUrl = resp.url || url;
                                        var lowU = respUrl.toLowerCase().split('?')[0].split('#')[0];
                                        if ((ct.indexOf('image/png') !== -1 || ct.indexOf('octet-stream') !== -1) &&
                                            withinLimit &&
                                            lowU.slice(-4) !== '.ts' &&
                                            lowU.slice(-4) !== '.m4s') {
                                            resp.clone().arrayBuffer().then(function(buf) {
                                                if (hasPngRoUdChunk(buf)) {
                                                    notify(respUrl, false, "Auto", "", 0, "application/x-mpegurl");
                                                }
                                            }).catch(function(){});
                                        }
                                        if ((ct.indexOf('text/') !== -1 || ct.indexOf('json') !== -1 || ct.indexOf('xml') !== -1 || ct.indexOf('javascript') !== -1 || ct.indexOf('octet-stream') !== -1 || ct === '') &&
                                            withinLimit &&
                                            !hasIgnoredExt(lowU) &&
                                            !isNonVideoTrackUrl(respUrl)) {
                                            resp.clone().text().then(function(txt) {
                                                if (!txt) return;
                                                recordVastAdUrls(txt);
                                                if (txt.indexOf('#EXTM3U') !== -1 && (txt.indexOf('#EXT-X-STREAM-INF') !== -1 || txt.indexOf('#EXTINF') !== -1)) {
                                                    notify(respUrl, false, "Auto", "", 0, "application/x-mpegurl");
                                                } else if (txt.length <= 262144) {
                                                    scanTextForStreamUrls(txt, 10);
                                                }
                                            }).catch(function(){});
                                        }
                                    } catch(e) {}
                                }).catch(function(){});
                            }
                            return p;
                        };
                    }

                    if (window.XMLHttpRequest && !window.__vidflowXhrHooked) {
                        window.__vidflowXhrHooked = true;
                        var origOpen = XMLHttpRequest.prototype.open;
                        XMLHttpRequest.prototype.open = function(method, url) {
                            try {
                                if (typeof url === 'string') {
                                    this.__vidflowUrl = url;
                                    if (isMediaTriggerUrl(url)) {
                                        notify(url, false, "", "", 0);
                                    }
                                    if (!this.__vidflowLoadHooked) {
                                        this.__vidflowLoadHooked = true;
                                        this.addEventListener('load', function() {
                                            try {
                                                var resolvedXhrUrl = this.responseURL || this.__vidflowUrl;
                                                if (!this.responseType || this.responseType === 'text') {
                                                    var txt = this.responseText;
                                                    if (txt) {
                                                        recordVastAdUrls(txt);
                                                        if (txt.indexOf('#EXTM3U') !== -1 && (txt.indexOf('#EXT-X-STREAM-INF') !== -1 || txt.indexOf('#EXTINF') !== -1)) {
                                                            if (resolvedXhrUrl) notify(resolvedXhrUrl, false, "Auto", "", 0, "application/x-mpegurl");
                                                        } else if (txt.length <= 262144) {
                                                            scanTextForStreamUrls(txt, 10);
                                                        }
                                                    }
                                                } else if (this.responseType === 'arraybuffer' && this.response) {
                                                    var buf = this.response;
                                                    if (buf.byteLength > 10 && buf.byteLength <= 524288) {
                                                        var bytes = new Uint8Array(buf, 0, Math.min(buf.byteLength, 256));
                                                        var headStr = '';
                                                        for (var bi = 0; bi < bytes.length; bi++) {
                                                            headStr += String.fromCharCode(bytes[bi]);
                                                        }
                                                        if (headStr.indexOf('#EXTM3U') !== -1 && resolvedXhrUrl) {
                                                            notify(resolvedXhrUrl, false, "Auto", "", 0, "application/x-mpegurl");
                                                        } else if (buf.byteLength > 20 && hasPngRoUdChunk(buf) && resolvedXhrUrl) {
                                                            notify(resolvedXhrUrl, false, "Auto", "", 0, "application/x-mpegurl");
                                                        }
                                                    }
                                                }
                                            } catch(e) {}
                                        });
                                    }
                                }
                            } catch(e) {}
                            return origOpen.apply(this, arguments);
                        };
                    }

                    if (window.performance && window.performance.getEntriesByType) {
                        var entries = window.performance.getEntriesByType('resource');
                        for (var r = 0; r < entries.length; r++) {
                            var entryUrl = entries[r].name;
                            if (entryUrl && isMediaTriggerUrl(entryUrl)) {
                                notify(entryUrl, false, "", "", 0);
                            }
                        }
                    }

                    if (navigator.requestMediaKeySystemAccess && !window.__vidflowEmeHooked) {
                        window.__vidflowEmeHooked = true;
                        var origReq = navigator.requestMediaKeySystemAccess.bind(navigator);
                        navigator.requestMediaKeySystemAccess = function(keySystem, configs) {
                            var vids = document.querySelectorAll('video');
                            for (var j = 0; j < vids.length; j++) {
                                vids[j].dataset.vidflowDrm = "true";
                            }
                            return origReq(keySystem, configs);
                        };
                    }

                    rescanDomAndPlayers();

                    if (!window.__vidflowHistoryHooked && window.history) {
                        window.__vidflowHistoryHooked = true;
                        var scheduleRescan = function() {
                            setTimeout(rescanDomAndPlayers, 500);
                        };
                        if (typeof history.pushState === 'function') {
                            var origPushState = history.pushState;
                            history.pushState = function() {
                                var ret = origPushState.apply(this, arguments);
                                scheduleRescan();
                                return ret;
                            };
                        }
                        if (typeof history.replaceState === 'function') {
                            var origReplaceState = history.replaceState;
                            history.replaceState = function() {
                                var ret = origReplaceState.apply(this, arguments);
                                scheduleRescan();
                                return ret;
                            };
                        }
                        window.addEventListener('hashchange', scheduleRescan);
                    }

                    if (!window.__vidflowObserverActive && window.MutationObserver) {
                        window.__vidflowObserverActive = true;
                        var embeddedInspectTimer = null;
                        var scheduleEmbeddedInspect = function() {
                            if (embeddedInspectTimer) return;
                            embeddedInspectTimer = setTimeout(function() {
                                embeddedInspectTimer = null;
                                inspectChineseAndEmbeddedPlayers();
                            }, 350);
                        };
                        var observer = new MutationObserver(function(mutations) {
                            var sawIframe = false;
                            for (var m = 0; m < mutations.length; m++) {
                                var nodes = mutations[m].addedNodes;
                                for (var n = 0; n < nodes.length; n++) {
                                    var node = nodes[n];
                                    if (node.nodeType === 1) {
                                        if (node.tagName === 'VIDEO') {
                                            inspectVideo(node);
                                        } else if (node.tagName === 'IFRAME') {
                                            sawIframe = true;
                                        } else if (node.querySelectorAll) {
                                            var nested = node.querySelectorAll('video');
                                            for (var p = 0; p < nested.length; p++) {
                                                inspectVideo(nested[p]);
                                            }
                                            if (!sawIframe && node.querySelector && node.querySelector('iframe')) {
                                                sawIframe = true;
                                            }
                                        }
                                    }
                                }
                            }
                            if (sawIframe) {
                                scheduleEmbeddedInspect();
                            }
                        });
                        observer.observe(document.documentElement || document.body, { childList: true, subtree: true });
                    }
                } catch(e) {}
            })();
        """.trimIndent()
    }

    private fun generateId(url: String): String {
        return runCatching {
            val md = MessageDigest.getInstance("MD5")
            val digest = md.digest(url.toByteArray(Charsets.UTF_8))
            val number = BigInteger(1, digest)
            String.format(Locale.ROOT, "%032x", number)
        }.getOrDefault(url.hashCode().toString())
    }

    internal fun cleanPageTitle(rawTitle: String?): String? {
        if (rawTitle.isNullOrBlank()) return null
        var cleaned = rawTitle.trim()
        if (cleaned.contains(" - YouTube", ignoreCase = true)) {
            cleaned = cleaned.substringBefore(" - YouTube").trim()
        }
        if (cleaned.contains(" | ")) {
            cleaned = cleaned.substringBefore(" | ").trim()
        }
        cleaned = cleaned.replace(Regex("\\s+-\\s+(?:Watch|Free|Online|HD|Stream).*$", RegexOption.IGNORE_CASE), "").trim()
        return cleaned.ifBlank { rawTitle.trim() }
    }

    private fun isGenericStreamFileName(stem: String): Boolean {
        val lower = stem.lowercase(Locale.ROOT).trim()
        val genericNames = setOf(
            "videoplayback", "master", "index", "playlist", "stream",
            "play", "video", "output", "media", "manifest", "chunklist", "av", "file"
        )
        if (lower in genericNames) return true
        if (lower.matches(Regex("^[0-9_-]+$"))) return true
        if (lower.matches(Regex("^[0-9a-f_-]{12,}$"))) return true
        return false
    }

    private fun extractFileName(url: String, pageTitle: String?): String {
        val path = url.substringBefore('?').substringBefore('#')
        val lastSegment = path.substringAfterLast('/').trim()
        if (lastSegment.isNotEmpty() && lastSegment.contains('.')) {
            val sanitized = UrlUtils.sanitizeFileName(lastSegment)
            val lower = sanitized.lowercase(Locale.ROOT)
            if (lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".ts") ||
                lower.endsWith(".flv") || lower.endsWith(".f4v") || lower.endsWith(".m4v") || lower.endsWith(".mov")
            ) {
                val stem = sanitized.substringBeforeLast('.')
                val ext = "." + sanitized.substringAfterLast('.')
                if (isGenericStreamFileName(stem) && !pageTitle.isNullOrBlank()) {
                    val sanitizedTitle = UrlUtils.sanitizeFileName(pageTitle, fallback = "video")
                    if (sanitizedTitle.isNotBlank()) {
                        return "$sanitizedTitle$ext"
                    }
                }
                return sanitized
            }
            if (lower.endsWith(".m3u8") || lower.endsWith(".m3u")) {
                val base = sanitized.substringBeforeLast('.').ifBlank { "video" }
                return if (!pageTitle.isNullOrBlank()) "${UrlUtils.sanitizeFileName(pageTitle, fallback = "video")}.mp4" else "$base.mp4"
            }
        }

        if (!pageTitle.isNullOrBlank()) {
            val sanitizedTitle = UrlUtils.sanitizeFileName(pageTitle, fallback = "video")
            if (sanitizedTitle.isNotBlank()) {
                return "$sanitizedTitle.mp4"
            }
        }

        return "video_${System.currentTimeMillis()}.mp4"
    }

    private fun parseFileNameFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val filenameMatch = Regex("filename\\*?=['\"]?(?:UTF-8'')?([^;'\"]+)").find(header)
        return filenameMatch?.groupValues?.get(1)?.let { UrlUtils.sanitizeFileName(it) }
    }
}
