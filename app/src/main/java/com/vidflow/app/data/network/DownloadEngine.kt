package com.vidflow.app.data.network

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.webkit.CookieManager
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.util.UrlUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.security.GeneralSecurityException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Result data class returned when a download completes or fails.
 */
data class DownloadResult(
    val downloadedFile: File,
    val totalBytes: Long,
    val thumbnailPath: String? = null,
    val durationMs: Long = 0L
)

internal class NonRetryableException(message: String) : IOException(message)

internal class HttpStatusException(val code: Int, message: String) : IOException(message)

internal data class HlsKeySpec(
    val uri: String,
    val ivBytes: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HlsKeySpec) return false
        if (uri != other.uri) return false
        if (ivBytes != null) {
            if (other.ivBytes == null) return false
            if (!ivBytes.contentEquals(other.ivBytes)) return false
        } else if (other.ivBytes != null) return false
        return true
    }

    override fun hashCode(): Int {
        var result = uri.hashCode()
        result = 31 * result + (ivBytes?.contentHashCode() ?: 0)
        return result
    }
}

internal data class HlsSegment(
    val url: String,
    val sequenceNumber: Long,
    val keySpec: HlsKeySpec? = null,
    val isInitSegment: Boolean = false,
    val durationSeconds: Double = 0.0,
    val discontinuityGroup: Int = 0
)

internal data class ParsedHlsMediaPlaylist(
    val mediaSequence: Long,
    val segments: List<HlsSegment>,
    val totalDurationSeconds: Double
)

/**
 * Pure-Kotlin HLS media playlist parser and AES-128 CBC decryption helper (RFC 8216).
 */
internal object HlsPlaylistParser {

    internal data class HlsCheckpoint(
        val playlistBasePath: String,
        val totalSegments: Int,
        val completedSegments: Int,
        val byteLength: Long
    )

    fun formatHlsCheckpoint(checkpoint: HlsCheckpoint): String {
        val safePath = checkpoint.playlistBasePath.replace("\r", "").replace("\n", "")
        return "$safePath\n${checkpoint.totalSegments}\n${checkpoint.completedSegments}\n${checkpoint.byteLength}"
    }

    fun parseHlsCheckpoint(raw: String): HlsCheckpoint? {
        val lines = raw.trimEnd('\r', '\n').lines()
        if (lines.size != 4) return null
        val playlistBasePath = lines[0].trim()
        if (playlistBasePath.isBlank()) return null
        val totalSegments = lines[1].trim().toIntOrNull() ?: return null
        val completedSegments = lines[2].trim().toIntOrNull() ?: return null
        val byteLength = lines[3].trim().toLongOrNull() ?: return null
        if (totalSegments <= 0) return null
        if (completedSegments !in 0..totalSegments) return null
        if (byteLength < 0L) return null
        return HlsCheckpoint(
            playlistBasePath = playlistBasePath,
            totalSegments = totalSegments,
            completedSegments = completedSegments,
            byteLength = byteLength
        )
    }

    private fun extractOriginPathDirKey(rawUrl: String): Pair<String, String> {
        val host = UrlUtils.extractHost(rawUrl)
        val path = runCatching { URI(rawUrl.trim()).path }.getOrNull()
            ?: rawUrl.substringBefore('?').substringBefore('#')
                .substringAfter("://", "")
                .substringAfter('/', "")
                .let { if (it.isEmpty()) "" else "/$it" }
        val dir = path.trim().substringBeforeLast('/', "")
        return host to dir
    }

    fun filterAdDiscontinuitySegments(segments: List<HlsSegment>): List<HlsSegment> {
        if (segments.isEmpty()) return segments

        val groups = mutableListOf<List<HlsSegment>>()
        var currentGroup = mutableListOf<HlsSegment>()
        var currentDiscontinuity = segments.first().discontinuityGroup
        for (segment in segments) {
            if (segment.discontinuityGroup != currentDiscontinuity) {
                if (currentGroup.isNotEmpty()) {
                    groups.add(currentGroup)
                }
                currentGroup = mutableListOf()
                currentDiscontinuity = segment.discontinuityGroup
            }
            currentGroup.add(segment)
        }
        if (currentGroup.isNotEmpty()) {
            groups.add(currentGroup)
        }

        if (groups.size < 2) return segments

        val durationByOriginDir = HashMap<Pair<String, String>, Double>()
        var totalDuration = 0.0
        for (segment in segments) {
            if (!segment.isInitSegment && segment.durationSeconds > 0.0) {
                val key = extractOriginPathDirKey(segment.url)
                durationByOriginDir[key] = (durationByOriginDir[key] ?: 0.0) + segment.durationSeconds
                totalDuration += segment.durationSeconds
            }
        }

        if (totalDuration <= 0.0) return segments

        val dominantEntry = durationByOriginDir.maxByOrNull { it.value } ?: return segments
        if (dominantEntry.value / totalDuration < 0.70) {
            return segments
        }
        val dominantKey = dominantEntry.key

        val kept = ArrayList<HlsSegment>(segments.size)
        for (group in groups) {
            val mediaSegments = group.filter { !it.isInitSegment }
            if (mediaSegments.isEmpty()) {
                kept.addAll(group)
                continue
            }
            val groupDuration = mediaSegments.sumOf { if (it.durationSeconds > 0.0) it.durationSeconds else 0.0 }
            val groupCount = mediaSegments.size
            val groupKey = mediaSegments
                .groupBy { extractOriginPathDirKey(it.url) }
                .maxByOrNull { (_, segs) -> segs.sumOf { it.durationSeconds } }
                ?.key
            val isAdSplice = groupKey != null &&
                groupKey != dominantKey &&
                groupDuration <= 45.0 &&
                groupCount <= 10
            if (!isAdSplice) {
                kept.addAll(group)
            }
        }

        return if (kept.isNotEmpty()) kept else segments
    }

    fun stripDisguisedImageHeaderIfMpegTs(bytes: ByteArray): ByteArray {
        if (bytes.size < 377 || bytes[0] == 0x47.toByte()) {
            return bytes
        }
        if (bytes.size >= 8) {
            val boxType = String(bytes, 4, 4, Charsets.US_ASCII)
            if (boxType == "ftyp" || boxType == "styp" || boxType == "moof" ||
                boxType == "sidx" || boxType == "free" || boxType == "mdat"
            ) {
                return bytes
            }
        }
        val maxOffset = minOf(16384, bytes.size - 377)
        for (offset in 1..maxOffset) {
            if (bytes[offset] == 0x47.toByte() &&
                bytes[offset + 188] == 0x47.toByte() &&
                bytes[offset + 376] == 0x47.toByte()
            ) {
                return bytes.copyOfRange(offset, bytes.size)
            }
        }
        return bytes
    }

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50.toByte(), 0x4E.toByte(), 0x47.toByte(),
        0x0D.toByte(), 0x0A.toByte(), 0x1A.toByte(), 0x0A.toByte()
    )
    private const val PNG_ROUD_CHUNK_TYPE = 0x726F5564
    private const val MAX_PNG_UNWRAP_BYTES = 32 * 1024 * 1024

    fun startsWithPngSignature(bytes: ByteArray): Boolean {
        if (bytes.size < PNG_SIGNATURE.size) return false
        for (i in PNG_SIGNATURE.indices) {
            if (bytes[i] != PNG_SIGNATURE[i]) return false
        }
        return true
    }

    private fun readInt32BE(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun inflateWithLimit(
        payload: ByteArray,
        nowrap: Boolean,
        maxBytes: Int
    ): ByteArray? {
        val inflater = Inflater(nowrap)
        return try {
            inflater.setInput(payload)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var totalWritten = 0
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0) {
                    if (inflater.finished()) break
                    throw DataFormatException("Incomplete or invalid deflate stream")
                }
                if (totalWritten + n > maxBytes) {
                    return null
                }
                out.write(buffer, 0, n)
                totalWritten += n
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun inflateZlibOrDeflateWithLimit(
        payload: ByteArray,
        maxBytes: Int = MAX_PNG_UNWRAP_BYTES
    ): ByteArray? {
        if (payload.isEmpty()) return null
        return try {
            inflateWithLimit(payload, nowrap = false, maxBytes = maxBytes)
        } catch (_: DataFormatException) {
            try {
                inflateWithLimit(payload, nowrap = true, maxBytes = maxBytes)
            } catch (_: DataFormatException) {
                null
            }
        }
    }

    fun unwrapPngContainerPayload(bytes: ByteArray): ByteArray? {
        if (bytes.size < 20 || !startsWithPngSignature(bytes)) {
            return null
        }
        var offset = 8L
        val totalSize = bytes.size.toLong()
        while (offset + 8L <= totalSize) {
            val intOffset = offset.toInt()
            val length = readInt32BE(bytes, intOffset)
            val lengthLong = length.toLong()
            if (length < 0 || offset + 8L + lengthLong > totalSize) {
                break
            }
            val chunkType = readInt32BE(bytes, intOffset + 4)
            if (chunkType == PNG_ROUD_CHUNK_TYPE && length >= 1) {
                val dataStart = (offset + 8L).toInt()
                val flags = bytes[dataStart].toInt() and 0xFF
                val payload = bytes.copyOfRange(dataStart + 1, dataStart + length)
                return if ((flags and 1) != 0) {
                    inflateZlibOrDeflateWithLimit(payload, maxBytes = MAX_PNG_UNWRAP_BYTES)
                } else {
                    payload
                }
            }
            val nextOffset = offset + 12L + lengthLong
            if (nextOffset <= offset) {
                break
            }
            offset = nextOffset
        }
        return null
    }

    fun resolveUrl(baseUrl: String, relativeUrl: String): String {
        val trimmedRelative = relativeUrl.trim()
        return runCatching {
            val baseUri = URI(baseUrl)
            baseUri.resolve(trimmedRelative).toString()
        }.getOrElse {
            if (trimmedRelative.startsWith("http://", ignoreCase = true) ||
                trimmedRelative.startsWith("https://", ignoreCase = true)
            ) {
                trimmedRelative
            } else {
                val base = baseUrl.substringBeforeLast('/')
                "$base/${trimmedRelative.removePrefix("/")}"
            }
        }
    }

    fun parseAttributes(attrList: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var i = 0
        val n = attrList.length
        while (i < n) {
            while (i < n && (attrList[i] == ',' || attrList[i].isWhitespace())) i++
            if (i >= n) break
            val keyStart = i
            while (i < n && attrList[i] != '=' && attrList[i] != ',') i++
            if (i >= n || attrList[i] != '=') {
                while (i < n && attrList[i] != ',') i++
                continue
            }
            val key = attrList.substring(keyStart, i).trim().uppercase(Locale.ROOT)
            i++ // skip '='
            val value = if (i < n && attrList[i] == '"') {
                i++ // skip opening quote
                val valStart = i
                while (i < n && attrList[i] != '"') i++
                val v = attrList.substring(valStart, i)
                if (i < n && attrList[i] == '"') i++ // skip closing quote
                v
            } else {
                val valStart = i
                while (i < n && attrList[i] != ',') i++
                attrList.substring(valStart, i).trim()
            }
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    fun parseHexIv(rawIv: String): ByteArray {
        val trimmed = rawIv.trim()
        if (!trimmed.startsWith("0x", ignoreCase = true)) {
            throw IOException("Invalid HLS IV format: $rawIv")
        }
        val hex = trimmed.substring(2)
        if (hex.isEmpty() || hex.length > 32 || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            throw IOException("Invalid HLS IV hex value: $rawIv")
        }
        val padded = hex.padStart(32, '0')
        return ByteArray(16) { idx ->
            padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    fun parseMediaPlaylist(
        playlistText: String,
        mediaPlaylistUrl: String
    ): ParsedHlsMediaPlaylist {
        val mediaLines = playlistText.lines()
        var mediaSequence = 0L
        for (rawLine in mediaLines) {
            val line = rawLine.trim()
            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:", ignoreCase = true)) {
                val parsedSeq = line.substringAfter(':', "").trim().toLongOrNull()
                if (parsedSeq != null && parsedSeq >= 0L) {
                    mediaSequence = parsedSeq
                }
                break
            }
        }

        val segments = mutableListOf<HlsSegment>()
        var activeKey: HlsKeySpec? = null
        var segmentIndex = 0L
        var currentDiscontinuityGroup = 0
        var pendingExtInfSeconds = 0.0

        for (rawLine in mediaLines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.equals("#EXT-X-DISCONTINUITY", ignoreCase = true) -> {
                    currentDiscontinuityGroup++
                }
                line.startsWith("#EXT-X-KEY:", ignoreCase = true) ||
                    line.startsWith("#EXT-X-SESSION-KEY:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':', ""))
                    val method = attrs["METHOD"]?.trim()?.uppercase(Locale.ROOT) ?: ""
                    val keyFormat = attrs["KEYFORMAT"]?.trim()?.lowercase(Locale.ROOT)
                    if (keyFormat != null && keyFormat != "identity") {
                        throw NonRetryableException("This video can't be saved")
                    }
                    when (method) {
                        "NONE" -> activeKey = null
                        "AES-128" -> {
                            val rawKeyUri = attrs["URI"]?.trim()
                            if (rawKeyUri.isNullOrBlank()) {
                                throw IOException("Missing URI in AES-128 #EXT-X-KEY")
                            }
                            val resolvedKeyUri = resolveUrl(mediaPlaylistUrl, rawKeyUri)
                            val ivBytes = attrs["IV"]?.let { parseHexIv(it) }
                            activeKey = HlsKeySpec(uri = resolvedKeyUri, ivBytes = ivBytes)
                        }
                        else -> throw NonRetryableException("This video can't be saved")
                    }
                }
                line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':', ""))
                    val rawMapUri = attrs["URI"]?.trim()
                    if (!rawMapUri.isNullOrBlank()) {
                        segments.add(
                            HlsSegment(
                                url = resolveUrl(mediaPlaylistUrl, rawMapUri),
                                sequenceNumber = mediaSequence + segmentIndex,
                                keySpec = activeKey,
                                isInitSegment = true,
                                durationSeconds = 0.0,
                                discontinuityGroup = currentDiscontinuityGroup
                            )
                        )
                    }
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val durStr = line.substringAfter("#EXTINF:", "").substringBefore(',').trim()
                    val segSec = durStr.toDoubleOrNull() ?: 0.0
                    pendingExtInfSeconds = if (segSec > 0.0) segSec else 0.0
                }
                !line.startsWith("#") -> {
                    segments.add(
                        HlsSegment(
                            url = resolveUrl(mediaPlaylistUrl, line),
                            sequenceNumber = mediaSequence + segmentIndex,
                            keySpec = activeKey,
                            isInitSegment = false,
                            durationSeconds = pendingExtInfSeconds,
                            discontinuityGroup = currentDiscontinuityGroup
                        )
                    )
                    pendingExtInfSeconds = 0.0
                    segmentIndex++
                }
            }
        }

        val filteredSegments = filterAdDiscontinuitySegments(segments)
        val totalExtInfSeconds = filteredSegments.sumOf {
            if (!it.isInitSegment && it.durationSeconds > 0.0) it.durationSeconds else 0.0
        }

        return ParsedHlsMediaPlaylist(
            mediaSequence = mediaSequence,
            segments = filteredSegments,
            totalDurationSeconds = totalExtInfSeconds
        )
    }

    /**
     * Derives the 16-byte AES-128 IV from an explicit tag value or from the big-endian
     * 128-bit media sequence number in bytes 8..15 per RFC 8216 §5.2.
     */
    fun resolveIv(keySpec: HlsKeySpec, sequenceNumber: Long): ByteArray {
        keySpec.ivBytes?.let { return it.copyOf() }
        val iv = ByteArray(16)
        var seq = sequenceNumber
        for (i in 15 downTo 8) {
            iv[i] = (seq and 0xFFL).toByte()
            seq = seq ushr 8
        }
        return iv
    }

    fun decryptAes128Cbc(
        encryptedBytes: ByteArray,
        keyBytes: ByteArray,
        ivBytes: ByteArray
    ): ByteArray {
        if (keyBytes.size != 16) {
            throw IOException("Invalid AES-128 key length: ${keyBytes.size}")
        }
        if (ivBytes.size != 16) {
            throw IOException("Invalid AES-128 IV length: ${ivBytes.size}")
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(ivBytes)
        )
        return cipher.doFinal(encryptedBytes)
    }
}

/**
 * Pure-Kotlin HTTP request header sanitization and Sec-Fetch helpers.
 */
internal object DownloadRequestHeaderUtils {

    private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()

    fun sanitizeHeaderUrl(rawUrl: String): String? {
        val cleaned = buildString(rawUrl.length) {
            for (ch in rawUrl) {
                if (ch >= ' ' && ch != '\u007F') {
                    append(ch)
                }
            }
        }.trim()
        if (cleaned.isEmpty()) return null

        val noSpaces = cleaned.replace(" ", "%20")
        if (noSpaces.all { it in '\u0021'..'\u007E' }) {
            return noSpaces
        }

        val asciiConverted = runCatching {
            URI(noSpaces).toASCIIString()
        }.getOrElse {
            percentEncodeNonAscii(noSpaces)
        }

        val finalSanitized = if (asciiConverted.any { it !in '\u0021'..'\u007E' }) {
            percentEncodeNonAscii(asciiConverted)
        } else {
            asciiConverted
        }
        return finalSanitized.takeIf { it.isNotBlank() }
    }

    fun sanitizeAsciiHeaderValue(raw: String): String? {
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                if (ch == '\t' || ch in '\u0020'..'\u007E') {
                    append(ch)
                }
            }
        }.trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun computeSecFetchSite(targetUrl: String, refererUrl: String): String {
        val targetSanitized = sanitizeHeaderUrl(targetUrl) ?: targetUrl.trim()
        val refererSanitized = sanitizeHeaderUrl(refererUrl) ?: refererUrl.trim()
        val targetUri = runCatching { URI(targetSanitized) }.getOrNull()
        val refererUri = runCatching { URI(refererSanitized) }.getOrNull()

        if (targetUri != null && refererUri != null) {
            val targetScheme = targetUri.scheme?.lowercase(Locale.ROOT)
            val refererScheme = refererUri.scheme?.lowercase(Locale.ROOT)
            val targetHost = targetUri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
            val refererHost = refererUri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
            if (!targetScheme.isNullOrBlank() &&
                !refererScheme.isNullOrBlank() &&
                !targetHost.isNullOrBlank() &&
                !refererHost.isNullOrBlank()
            ) {
                val targetPort = effectivePort(targetScheme, targetUri.port)
                val refererPort = effectivePort(refererScheme, refererUri.port)
                if (targetScheme == refererScheme &&
                    targetHost == refererHost &&
                    targetPort == refererPort
                ) {
                    return "same-origin"
                }
            }
        }

        val targetExtractedHost = UrlUtils.extractHost(targetSanitized)
        val refererExtractedHost = UrlUtils.extractHost(refererSanitized)
        return if (UrlUtils.isSameSiteOrSubdomain(targetExtractedHost, refererExtractedHost)) {
            "same-site"
        } else {
            "cross-site"
        }
    }

    private fun effectivePort(scheme: String, port: Int): Int {
        if (port != -1) return port
        return when (scheme) {
            "http" -> 80
            "https" -> 443
            else -> -1
        }
    }

    private fun percentEncodeNonAscii(input: String): String {
        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch in '\u0021'..'\u007E') {
                sb.append(ch)
                i++
            } else if (ch == ' ') {
                sb.append("%20")
                i++
            } else {
                val end = if (Character.isHighSurrogate(ch) &&
                    i + 1 < input.length &&
                    Character.isLowSurrogate(input[i + 1])
                ) {
                    i + 2
                } else {
                    i + 1
                }
                val bytes = input.substring(i, end).toByteArray(Charsets.UTF_8)
                for (b in bytes) {
                    val v = b.toInt() and 0xFF
                    sb.append('%')
                    sb.append(HEX_DIGITS[v ushr 4])
                    sb.append(HEX_DIGITS[v and 0x0F])
                }
                i = end
            }
        }
        return sb.toString()
    }
}

/**
 * Low-level download engine powered by OkHttp.
 * Supports HTTP Range requests, pause/resume, header injection (Cookies, Referer, Origin, User-Agent),
 * multi-segment HLS stream downloading (including obfuscated .txt/.json/workers.dev manifests),
 * and automatic video thumbnail & duration extraction.
 */
@Singleton
class DownloadEngine internal constructor(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val isUrlAllowed: (String) -> Boolean
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient
    ) : this(context, okHttpClient, UrlUtils::isSafePublicHttpUrl)

    companion object {
        private const val TAG = "DownloadEngine"
        private const val BUFFER_SIZE = 32 * 1024 // 32 KB buffer
        private const val PROGRESS_EMIT_INTERVAL_MS = 400L // Throttle progress to avoid DB churn
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private const val MAX_ATTEMPTS = 5
        private const val MAX_SEGMENT_ATTEMPTS = 5
        private const val HLS_MAX_PREFETCH_WINDOW = 4
        private const val HLS_CHECKPOINT_INTERVAL = 15
        private val BACKOFF_DELAYS = longArrayOf(1500L, 3000L, 6000L, 10000L)
        private val CONTENT_RANGE_REGEX = """bytes\s+(\d+)-(\d+)/(\d+|\*)""".toRegex(RegexOption.IGNORE_CASE)
    }

    private enum class HeaderMode {
        FULL,
        ORIGIN_REFERER,
        REFERER_ONLY,
        MINIMAL
    }

    private data class HlsVariant(
        val bandwidth: Long,
        val resolutionArea: Long,
        val uri: String
    )

    private data class ResolvedHlsPlaylist(
        val parsedPlaylist: ParsedHlsMediaPlaylist,
        val headerMode: HeaderMode,
        val selectedBandwidth: Long,
        val selectedResolutionArea: Long
    )

    private val hostSemaphores = ConcurrentHashMap<String, Semaphore>()
    private val hostCooldownUntilMs = ConcurrentHashMap<String, AtomicLong>()
    private val hostPacingMs = ConcurrentHashMap<String, AtomicLong>()

    private fun normalizedHost(url: String): String =
        UrlUtils.extractHost(url).ifBlank { "_default_" }

    private fun logInfo(msg: String) {
        runCatching { Log.i(TAG, msg) }
    }

    private fun logWarn(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }

    private fun logError(msg: String) {
        runCatching { Log.e(TAG, msg) }
    }

    private fun semaphoreForHost(url: String): Semaphore {
        val host = normalizedHost(url)
        return hostSemaphores.computeIfAbsent(host) { Semaphore(4) }
    }

    private suspend fun awaitHostCooldown(host: String) {
        val until = hostCooldownUntilMs[host]?.get() ?: 0L
        val remaining = until - System.currentTimeMillis()
        if (remaining > 0L) {
            delay(remaining.coerceAtMost(3000L))
        }
    }

    private fun bumpHostCooldown(host: String, durationMs: Long = 1500L) {
        val clamped = durationMs.coerceIn(1000L, 15_000L)
        val targetUntil = System.currentTimeMillis() + clamped
        val atomic = hostCooldownUntilMs.computeIfAbsent(host) { AtomicLong(0L) }
        atomic.updateAndGet { current -> maxOf(current, targetUntil) }
    }

    private fun bumpHostPacing(host: String) {
        val atomic = hostPacingMs.computeIfAbsent(host) { AtomicLong(0L) }
        atomic.updateAndGet { current ->
            when {
                current <= 0L -> 150L
                current < 300L -> 300L
                else -> 500L
            }
        }
    }

    private fun decayHostPacing(host: String) {
        val atomic = hostPacingMs[host] ?: return
        atomic.updateAndGet { current ->
            (current - 50L).coerceAtLeast(0L)
        }
    }

    private fun parseRetryAfterMs(retryAfterHeader: String?): Long? {
        val seconds = retryAfterHeader?.trim()?.toLongOrNull() ?: return null
        return seconds.coerceIn(1L, 15L) * 1000L
    }

    /**
     * Executes a resumable download of the given entity (standard MP4 or multi-segment HLS stream).
     *
     * @param entity The download entity containing URL, destination path, and optional headers.
     * @param onProgress Callback invoked periodically with (downloadedBytes, totalBytes, speedBytesPerSec).
     * @return Result containing [DownloadResult] with completed file, extracted thumbnail path, and duration.
     */
    suspend fun executeDownload(
        entity: DownloadEntity,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, bytesPerSec: Long) -> Unit
    ): Result<DownloadResult> = withContext(Dispatchers.IO) {
        if (!isUrlAllowed(entity.url)) {
            return@withContext Result.failure(NonRetryableException("Unsafe or unsupported URL"))
        }

        val finalFile = File(entity.filePath)
        val partFile = File(entity.filePath + ".part")

        // Ensure parent directory exists
        partFile.parentFile?.mkdirs()
        finalFile.parentFile?.mkdirs()

        // Route HLS (.m3u8) streams to dedicated multi-segment downloader
        val cleanUrlPath = entity.url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val isHlsInitial = cleanUrlPath.endsWith(".m3u8") ||
            cleanUrlPath.contains(".m3u8/") ||
            entity.url.lowercase(Locale.ROOT).contains(".m3u8") ||
            entity.mimeType.contains("mpegurl", ignoreCase = true)
        if (isHlsInitial) {
            return@withContext executeHlsDownload(entity, finalFile, partFile, onProgress)
        }

        var lastException: Throwable? = null
        var downloadedTotalBytes = 0L
        val host = normalizedHost(entity.url)
        var forceNoRangeForRun = false

        for (attempt in 1..MAX_ATTEMPTS) {
            var attemptRetryAfterMs: Long? = null
            try {
                var sendRange = !forceNoRangeForRun
                var headerMode = HeaderMode.FULL

                while (true) {
                    val existingBytes = if (sendRange && partFile.exists()) partFile.length() else 0L
                    val request = buildRequest(entity, if (sendRange && existingBytes > 0L) existingBytes else null, headerMode)
                    val sentRange = sendRange && existingBytes > 0L

                    var restartLoop = false

                    awaitHostCooldown(host)
                    val response = okHttpClient.newCall(request).execute()
                    response.use { resp ->
                        if (!isUrlAllowed(resp.request.url.toString())) {
                            throw NonRetryableException("Unsafe or unsupported URL")
                        }
                        val contentType = resp.header("Content-Type")?.lowercase(Locale.ROOT) ?: ""

                        // If Content-Type or body header indicates HLS playlist (including obfuscated .txt/.json/workers.dev/PNG-wrapped manifests),
                        // delegate to HLS downloader
                        val isLikelyObfuscatedPlaylist = runCatching {
                            val body = resp.body
                            val source = body?.source()
                            if (source != null) {
                                source.request(64L)
                                val peekPrefixBytes = source.buffer.clone().readByteArray(minOf(64L, source.buffer.size))
                                val prefix = String(peekPrefixBytes, Charsets.UTF_8)
                                    .removePrefix("\uFEFF")
                                    .trimStart()
                                if (prefix.startsWith("#EXTM3U", ignoreCase = true)) {
                                    true
                                } else if (
                                    HlsPlaylistParser.startsWithPngSignature(peekPrefixBytes) &&
                                    body.contentLength() <= 524_288L
                                ) {
                                    source.request(524_288L)
                                    val peekBytes = source.buffer.clone()
                                        .readByteArray(minOf(source.buffer.size, 524_288L))
                                    val unwrapped = HlsPlaylistParser.unwrapPngContainerPayload(peekBytes)
                                    unwrapped != null &&
                                        String(unwrapped, Charsets.UTF_8)
                                            .removePrefix("\uFEFF")
                                            .trimStart()
                                            .startsWith("#EXTM3U", ignoreCase = true)
                                } else {
                                    false
                                }
                            } else {
                                false
                            }
                        }.getOrDefault(false)

                        if (contentType.contains("mpegurl") || isLikelyObfuscatedPlaylist) {
                            return@withContext executeHlsDownload(entity, finalFile, partFile, onProgress)
                        }

                        val isUnsupportedContentType = listOf(
                            "application/dash+xml",
                            "video/iso.segment"
                        ).any { contentType.contains(it) }

                        val hasDrmHeader = resp.header("X-DRM") != null ||
                            resp.header("Content-Protection") != null ||
                            resp.headers.any { (name, value) ->
                                name.equals("X-DRM", ignoreCase = true) ||
                                name.equals("Content-Protection", ignoreCase = true) ||
                                value.contains("X-DRM", ignoreCase = true) ||
                                value.contains("Content-Protection", ignoreCase = true)
                            }

                        if (isUnsupportedContentType || hasDrmHeader) {
                            throw NonRetryableException("This video can't be saved")
                        }

                        val code = resp.code

                        // [B-01] If response is 416 (Range Not Satisfiable): delete .part and restart without Range.
                        if (sentRange && code == 416) {
                            logWarn("id=${entity.id} HTTP 416 Range Not Satisfiable, restarting without Range")
                            partFile.delete()
                            sendRange = false
                            restartLoop = true
                            return@use
                        }

                        // Many CDNs reject GET requests with mismatched Origin or strict Referer headers with 403/400.
                        // Automatically fall back: FULL -> ORIGIN_REFERER -> REFERER_ONLY -> MINIMAL before failing.
                        if (code == 403 || code == 400) {
                            val nextMode = nextHeaderMode(headerMode, entity.referer)
                            if (nextMode != null) {
                                logWarn("id=${entity.id} HTTP $code with $headerMode, retrying with $nextMode")
                                headerMode = nextMode
                                restartLoop = true
                                return@use
                            }
                            if (sentRange && code == 403) {
                                if (!forceNoRangeForRun && attempt < MAX_ATTEMPTS) {
                                    bumpHostCooldown(host, 2000L)
                                    throw HttpStatusException(
                                        403,
                                        "HTTP 403 on resumed Range request (attempt $attempt/$MAX_ATTEMPTS)"
                                    )
                                }
                                if (attempt == MAX_ATTEMPTS && !forceNoRangeForRun) {
                                    logWarn(
                                        "id=${entity.id} HTTP 403 persisted on Range request at final attempt, restarting without Range"
                                    )
                                    partFile.delete()
                                    forceNoRangeForRun = true
                                    sendRange = false
                                    headerMode = HeaderMode.FULL
                                    restartLoop = true
                                    return@use
                                }
                            }
                        }

                        // 408 Request Timeout, 429 Too Many Requests & 5xx errors are retryable with backoff
                        if (code == 408 || code == 429 || code in 500..599) {
                            val retryAfterMs = parseRetryAfterMs(resp.header("Retry-After"))
                            if (retryAfterMs != null) {
                                attemptRetryAfterMs = retryAfterMs
                            }
                            if (code == 429 || code == 503) {
                                bumpHostCooldown(host, retryAfterMs ?: 1500L)
                                bumpHostPacing(host)
                            }
                            logWarn("id=${entity.id} Retryable HTTP $code ${resp.message} (attempt $attempt/$MAX_ATTEMPTS)")
                            throw HttpStatusException(code, "HTTP server/rate error code: $code ${resp.message}")
                        }

                        // 4xx errors are non-retryable (except 416/429/fallback handled above)
                        if (code in 400..499) {
                            logError("id=${entity.id} Non-retryable HTTP $code ${resp.message} url=${entity.url}")
                            throw NonRetryableException("HTTP error code: $code ${resp.message}")
                        }

                        if (!resp.isSuccessful && code != 206) {
                            throw NonRetryableException("HTTP error code: $code ${resp.message}")
                        }

                        val body = resp.body ?: throw IOException("Empty response body")

                        val isPartialContent = code == 206
                        var totalFromHeader: Long? = null

                        if (isPartialContent) {
                            val contentRange = resp.header("Content-Range")
                            val rangeMatch = contentRange?.let { CONTENT_RANGE_REGEX.find(it.trim()) }
                            val start = rangeMatch?.groupValues?.get(1)?.toLongOrNull()

                            // [B-01] If START != existingBytes, close response, delete .part, retry without Range
                            if (sentRange && (start == null || start != existingBytes)) {
                                partFile.delete()
                                sendRange = false
                                restartLoop = true
                                return@use
                            }

                            totalFromHeader = rangeMatch?.groupValues?.get(3)?.toLongOrNull()
                        }

                        // [B-01] If response is 200: truncate .part and restart from 0 (write without append, currentDownloaded = 0)
                        val appendToFile = isPartialContent && sentRange
                        val responseContentLength = body.contentLength()

                        val totalBytes = if (isPartialContent) {
                            if (totalFromHeader != null) {
                                totalFromHeader
                            } else if (responseContentLength > 0L) {
                                existingBytes + responseContentLength
                            } else {
                                entity.totalBytes
                            }
                        } else {
                            if (responseContentLength > 0L) responseContentLength else entity.totalBytes
                        }

                        var currentDownloaded = if (appendToFile) existingBytes else 0L
                        var bytesWrittenThisRequest = 0L

                        FileOutputStream(partFile, appendToFile).use { outputStream ->
                            body.byteStream().use { inputStream ->
                                val buffer = ByteArray(BUFFER_SIZE)
                                var read: Int
                                var lastEmitTime = System.currentTimeMillis()
                                var bytesSinceLastEmit = 0L

                                // Initial progress report
                                onProgress(currentDownloaded, totalBytes, 0L)

                                while (inputStream.read(buffer).also { read = it } != -1) {
                                    currentCoroutineContext().ensureActive()

                                    outputStream.write(buffer, 0, read)
                                    bytesWrittenThisRequest += read
                                    currentDownloaded += read
                                    bytesSinceLastEmit += read

                                    val now = System.currentTimeMillis()
                                    val elapsed = now - lastEmitTime
                                    if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                                        val speed = if (elapsed > 0) (bytesSinceLastEmit * 1000L) / elapsed else 0L
                                        onProgress(currentDownloaded, totalBytes, speed)
                                        lastEmitTime = now
                                        bytesSinceLastEmit = 0L
                                    }
                                }
                                outputStream.flush()
                            }
                        }

                        if (responseContentLength > 0L && bytesWrittenThisRequest < responseContentLength) {
                            throw IOException(
                                "Truncated download: received $bytesWrittenThisRequest of $responseContentLength bytes"
                            )
                        }

                        // Final progress update
                        onProgress(currentDownloaded, if (totalBytes > 0L) totalBytes else currentDownloaded, 0L)
                        downloadedTotalBytes = currentDownloaded
                    }

                    if (restartLoop) {
                        continue
                    }

                    // Download completed successfully
                    break
                }

                // File finalization
                try {
                    if (finalFile.exists()) {
                        finalFile.delete()
                    }
                    if (!partFile.renameTo(finalFile)) {
                        // Fallback copy if rename fails across file systems; only delete .part after copy succeeds
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }

                    // Extract video thumbnail and duration
                    val thumbnailPath = extractVideoThumbnail(finalFile)
                    val durationMs = extractVideoDurationMs(finalFile)

                    return@withContext Result.success(
                        DownloadResult(
                            downloadedFile = finalFile,
                            totalBytes = downloadedTotalBytes,
                            thumbnailPath = thumbnailPath,
                            durationMs = durationMs
                        )
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext Result.failure(e)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NonRetryableException) {
                return@withContext Result.failure(e)
            } catch (e: IOException) {
                lastException = e
                if (attempt < MAX_ATTEMPTS) {
                    val delayMs = BACKOFF_DELAYS.getOrElse(attempt - 1) { 10000L } + Random.nextLong(0L, 400L)
                    delay(maxOf(delayMs, attemptRetryAfterMs ?: 0L))
                }
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }

        Result.failure(lastException ?: IOException("Download failed after $MAX_ATTEMPTS attempts"))
    }

    private fun checkHlsDrm(playlistText: String) {
        val hasDrmKey = (playlistText.contains("#EXT-X-KEY", ignoreCase = true) ||
            playlistText.contains("#EXT-X-SESSION-KEY", ignoreCase = true)) && (
            playlistText.contains("SAMPLE-AES", ignoreCase = true) ||
                playlistText.contains("com.widevine", ignoreCase = true) ||
                playlistText.contains("playready", ignoreCase = true) ||
                playlistText.contains("fairplay", ignoreCase = true)
            )
        if (hasDrmKey) {
            throw NonRetryableException("This video can't be saved")
        }
    }

    private suspend fun resolveHlsMediaPlaylist(
        entity: DownloadEntity,
        initialHeaderMode: HeaderMode,
        preferredBandwidth: Long = -1L,
        preferredResolutionArea: Long = -1L
    ): ResolvedHlsPlaylist {
        var activeHeaderMode = initialHeaderMode
        val (playlistText, playlistUrl) = fetchTextWithFallback(entity, entity.url, activeHeaderMode).let { (text, finalUrl, usedMode) ->
            activeHeaderMode = usedMode
            text to finalUrl
        }

        checkHlsDrm(playlistText)

        val isMaster = playlistText.contains("#EXT-X-STREAM-INF", ignoreCase = true)
        val mediaPlaylistText: String
        val mediaPlaylistUrl: String
        var selectedBandwidth = 0L
        var selectedArea = 0L

        if (isMaster) {
            val lines = playlistText.lines()
            val variants = mutableListOf<HlsVariant>()
            var currentBandwidth = 0L
            var currentArea = 0L

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                    val attrs = HlsPlaylistParser.parseAttributes(line.substringAfter(':', ""))
                    currentBandwidth = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                    val resParts = (attrs["RESOLUTION"]?.trim() ?: "").lowercase(Locale.ROOT).split('x')
                    currentArea = if (resParts.size == 2) {
                        val w = resParts[0].trim().toLongOrNull() ?: 0L
                        val h = resParts[1].trim().toLongOrNull() ?: 0L
                        w * h
                    } else 0L
                } else if (line.isNotEmpty() && !line.startsWith("#")) {
                    variants.add(HlsVariant(currentBandwidth, currentArea, line))
                    currentBandwidth = 0L
                    currentArea = 0L
                }
            }

            val bestVariant = if (preferredBandwidth > 0L || preferredResolutionArea > 0L) {
                variants.firstOrNull {
                    it.bandwidth == preferredBandwidth && it.resolutionArea == preferredResolutionArea
                } ?: variants.firstOrNull {
                    preferredResolutionArea > 0L && it.resolutionArea == preferredResolutionArea
                } ?: variants.maxWithOrNull(
                    compareBy<HlsVariant> { it.bandwidth }.thenBy { it.resolutionArea }
                )
            } else {
                variants.maxWithOrNull(
                    compareBy<HlsVariant> { it.bandwidth }.thenBy { it.resolutionArea }
                )
            } ?: throw IOException("No variant streams found in master playlist")

            selectedBandwidth = bestVariant.bandwidth
            selectedArea = bestVariant.resolutionArea

            val resolvedVariantUrl = HlsPlaylistParser.resolveUrl(playlistUrl, bestVariant.uri)
            if (!isUrlAllowed(resolvedVariantUrl)) {
                throw NonRetryableException("Unsafe or unsupported URL")
            }
            val (fetchedMediaText, fetchedMediaUrl, usedVariantMode) = fetchTextWithFallback(
                entity,
                resolvedVariantUrl,
                activeHeaderMode
            )
            activeHeaderMode = usedVariantMode
            mediaPlaylistText = fetchedMediaText
            mediaPlaylistUrl = fetchedMediaUrl

            checkHlsDrm(mediaPlaylistText)
        } else {
            mediaPlaylistText = playlistText
            mediaPlaylistUrl = playlistUrl
        }

        val parsedPlaylist = HlsPlaylistParser.parseMediaPlaylist(mediaPlaylistText, mediaPlaylistUrl)

        // Validate all segment and key URLs against SSRF before fetching
        for (segment in parsedPlaylist.segments) {
            if (!isUrlAllowed(segment.url)) {
                throw NonRetryableException("Unsafe or unsupported URL")
            }
            val keyUri = segment.keySpec?.uri
            if (keyUri != null && !isUrlAllowed(keyUri)) {
                throw NonRetryableException("Unsafe or unsupported URL")
            }
        }

        return ResolvedHlsPlaylist(
            parsedPlaylist = parsedPlaylist,
            headerMode = activeHeaderMode,
            selectedBandwidth = selectedBandwidth,
            selectedResolutionArea = selectedArea
        )
    }

    private suspend fun refreshHlsMediaPlaylist(
        entity: DownloadEntity,
        headerMode: HeaderMode,
        preferredBandwidth: Long,
        preferredResolutionArea: Long
    ): ResolvedHlsPlaylist? {
        return try {
            resolveHlsMediaPlaylist(
                entity = entity,
                initialHeaderMode = headerMode,
                preferredBandwidth = preferredBandwidth,
                preferredResolutionArea = preferredResolutionArea
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: NonRetryableException) {
            throw e
        } catch (e: Exception) {
            logWarn("id=${entity.id} Failed to refresh HLS playlist: ${e.message}")
            null
        }
    }

    /**
     * Downloads a multi-segment HLS (.m3u8) playlist (unencrypted or AES-128 encrypted).
     * Resolves master playlists to highest quality variant, downloads fMP4/TS segments sequentially into partFile,
     * and emits accurate progress and duration based on `#EXTINF` segment durations.
     */
    private suspend fun executeHlsDownload(
        entity: DownloadEntity,
        finalFile: File,
        partFile: File,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, bytesPerSec: Long) -> Unit
    ): Result<DownloadResult> {
        val checkpointFile = File(partFile.absolutePath + ".hls")
        val playlistBasePath = entity.url.substringBefore('?').substringBefore('#')
        var lastException: Throwable? = null
        var totalSkippedAcrossAttempts = 0

        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                // 1. Fetch & resolve playlist text (with 403/400 header fallback: FULL -> ORIGIN_REFERER -> REFERER_ONLY -> MINIMAL)
                val resolved = resolveHlsMediaPlaylist(
                    entity = entity,
                    initialHeaderMode = HeaderMode.FULL
                )
                var activeHeaderMode = resolved.headerMode
                var segments = resolved.parsedPlaylist.segments
                var totalExtInfSeconds = resolved.parsedPlaylist.totalDurationSeconds
                val preferredBandwidth = resolved.selectedBandwidth
                val preferredResolutionArea = resolved.selectedResolutionArea

                if (segments.isEmpty()) {
                    throw IOException("No media segments found in HLS playlist")
                }

                var totalSegments = segments.size
                val existingCheckpoint = if (partFile.exists() && checkpointFile.exists()) {
                    runCatching { HlsPlaylistParser.parseHlsCheckpoint(checkpointFile.readText()) }.getOrNull()
                } else {
                    null
                }
                val validCheckpoint = existingCheckpoint?.takeIf {
                    it.playlistBasePath == playlistBasePath &&
                        it.totalSegments == totalSegments &&
                        it.completedSegments in 1 until totalSegments &&
                        partFile.exists() &&
                        partFile.length() == it.byteLength
                }
                val isResuming = validCheckpoint != null

                val startIndex: Int
                var downloadedBytes: Long
                var headerModeLocked: Boolean
                if (validCheckpoint != null) {
                    startIndex = validCheckpoint.completedSegments
                    downloadedBytes = validCheckpoint.byteLength
                    headerModeLocked = true
                } else {
                    if (checkpointFile.exists()) {
                        checkpointFile.delete()
                    }
                    startIndex = 0
                    downloadedBytes = 0L
                    headerModeLocked = false
                }

                var lastEmitTime = System.currentTimeMillis()
                var bytesSinceLastEmit = 0L
                val keyCache = HashMap<String, ByteArray>()

                var index = startIndex
                var completedUpToSegment = startIndex
                var playlistRefreshCount = 0
                var refreshedForCurrentIndex = false
                var consecutiveFailures = 0
                var cleanSegmentsOnHost = 0
                var lastCleanSegmentHost = ""

                if (isResuming && downloadedBytes > 0L && startIndex > 0) {
                    val estimatedTotal = (downloadedBytes * totalSegments) / startIndex
                    onProgress(downloadedBytes, estimatedTotal, 0L)
                }

                val outputStream = FileOutputStream(partFile, isResuming)
                try {
                    coroutineScope {
                        val inFlight = LinkedHashMap<Int, Deferred<Result<Pair<ByteArray, HeaderMode>>>>()
                        fun cancelPrefetch() {
                            inFlight.values.forEach { it.cancel() }
                            inFlight.clear()
                        }
                        try {
                            while (index < segments.size) {
                                currentCoroutineContext().ensureActive()
                                val segment = segments[index]
                                val segmentHost = normalizedHost(segment.url)
                                val pacingMs = hostPacingMs[segmentHost]?.get() ?: 0L
                                if (pacingMs > 0L) {
                                    cancelPrefetch()
                                    delay(pacingMs)
                                }

                                val desiredWindow = if (!headerModeLocked || pacingMs > 0L) 1 else HLS_MAX_PREFETCH_WINDOW
                                val windowEnd = minOf(segments.size - 1, index + desiredWindow - 1)
                                val launchMode = activeHeaderMode
                                val launchLocked = headerModeLocked
                                for (prefetchIdx in index..windowEnd) {
                                    if (!inFlight.containsKey(prefetchIdx)) {
                                        val segToFetch = segments[prefetchIdx]
                                        inFlight[prefetchIdx] = async(Dispatchers.IO) {
                                            try {
                                                Result.success(
                                                    fetchBytesWithRetry(
                                                        entity = entity,
                                                        url = segToFetch.url,
                                                        initialHeaderMode = launchMode,
                                                        label = "Segment #$prefetchIdx",
                                                        headerModeLocked = launchLocked
                                                    )
                                                )
                                            } catch (ce: CancellationException) {
                                                throw ce
                                            } catch (t: Throwable) {
                                                Result.failure(t)
                                            }
                                        }
                                    }
                                }

                                try {
                                    val (rawSegmentBytes, segHeaderMode) = inFlight.remove(index)!!
                                        .await()
                                        .getOrThrow()
                                    if (!headerModeLocked || segHeaderMode != HeaderMode.MINIMAL) {
                                        activeHeaderMode = segHeaderMode
                                    }

                                    val keySpec = segment.keySpec
                                    val decryptedBytes = if (keySpec != null) {
                                        val keyBytes = keyCache[keySpec.uri] ?: run {
                                            val (fetchedKey, keyHeaderMode) = fetchBytesWithRetry(
                                                entity = entity,
                                                url = keySpec.uri,
                                                initialHeaderMode = activeHeaderMode,
                                                label = "HLS key",
                                                headerModeLocked = headerModeLocked
                                            )
                                            if (!headerModeLocked || keyHeaderMode != HeaderMode.MINIMAL) {
                                                activeHeaderMode = keyHeaderMode
                                            }
                                            if (fetchedKey.size != 16) {
                                                throw IOException("Invalid AES-128 key length: ${fetchedKey.size}")
                                            }
                                            keyCache[keySpec.uri] = fetchedKey
                                            fetchedKey
                                        }
                                        val ivBytes = HlsPlaylistParser.resolveIv(keySpec, segment.sequenceNumber)
                                        try {
                                            HlsPlaylistParser.decryptAes128Cbc(rawSegmentBytes, keyBytes, ivBytes)
                                        } catch (e: GeneralSecurityException) {
                                            throw IOException("Failed to decrypt HLS segment #$index", e)
                                        }
                                    } else {
                                        rawSegmentBytes
                                    }

                                    val outputBytes = HlsPlaylistParser.unwrapPngContainerPayload(decryptedBytes)
                                        ?: if (!segment.isInitSegment) {
                                            HlsPlaylistParser.stripDisguisedImageHeaderIfMpegTs(decryptedBytes)
                                        } else {
                                            decryptedBytes
                                        }

                                    outputStream.write(outputBytes)
                                    downloadedBytes += outputBytes.size
                                    bytesSinceLastEmit += outputBytes.size

                                    consecutiveFailures = 0
                                    refreshedForCurrentIndex = false
                                    headerModeLocked = true
                                    completedUpToSegment = index + 1

                                    if (segmentHost == lastCleanSegmentHost) {
                                        cleanSegmentsOnHost++
                                    } else {
                                        lastCleanSegmentHost = segmentHost
                                        cleanSegmentsOnHost = 1
                                    }
                                    if (cleanSegmentsOnHost >= 10) {
                                        cleanSegmentsOnHost = 0
                                        decayHostPacing(segmentHost)
                                    }

                                    if (index > startIndex && (index + 1) % HLS_CHECKPOINT_INTERVAL == 0) {
                                        outputStream.flush()
                                        val syncedBytes = partFile.length()
                                        if (syncedBytes > 0L) {
                                            downloadedBytes = syncedBytes
                                        }
                                        runCatching {
                                            checkpointFile.writeText(
                                                HlsPlaylistParser.formatHlsCheckpoint(
                                                    HlsPlaylistParser.HlsCheckpoint(
                                                        playlistBasePath = playlistBasePath,
                                                        totalSegments = totalSegments,
                                                        completedSegments = completedUpToSegment,
                                                        byteLength = syncedBytes
                                                    )
                                                )
                                            )
                                        }
                                    }

                                    val now = System.currentTimeMillis()
                                    val elapsed = now - lastEmitTime
                                    val currentSegmentIndex = index + 1
                                    val estimatedTotalBytes = if (currentSegmentIndex > 0) {
                                        (downloadedBytes * totalSegments) / currentSegmentIndex
                                    } else 0L

                                    if (elapsed >= PROGRESS_EMIT_INTERVAL_MS) {
                                        val speed = if (elapsed > 0) (bytesSinceLastEmit * 1000L) / elapsed else 0L
                                        onProgress(downloadedBytes, estimatedTotalBytes, speed)
                                        lastEmitTime = now
                                        bytesSinceLastEmit = 0L
                                    }

                                    index++
                                } catch (err: HttpStatusException) {
                                    cleanSegmentsOnHost = 0
                                    if (err.code in setOf(401, 403, 410) && index > 0) {
                                        if (playlistRefreshCount < 3 && !refreshedForCurrentIndex) {
                                            cancelPrefetch()
                                            val refreshed = refreshHlsMediaPlaylist(
                                                entity = entity,
                                                headerMode = activeHeaderMode,
                                                preferredBandwidth = preferredBandwidth,
                                                preferredResolutionArea = preferredResolutionArea
                                            )
                                            if (refreshed != null && refreshed.parsedPlaylist.segments.size > index) {
                                                segments = refreshed.parsedPlaylist.segments
                                                totalSegments = segments.size
                                                if (refreshed.parsedPlaylist.totalDurationSeconds > 0.0) {
                                                    totalExtInfSeconds = refreshed.parsedPlaylist.totalDurationSeconds
                                                }
                                                if (!headerModeLocked || refreshed.headerMode != HeaderMode.MINIMAL) {
                                                    activeHeaderMode = refreshed.headerMode
                                                }
                                                keyCache.clear()
                                                playlistRefreshCount++
                                                refreshedForCurrentIndex = true
                                                logInfo("id=${entity.id} Refreshed HLS playlist ($playlistRefreshCount/3) at segment #$index")
                                                continue
                                            }
                                        }
                                    }

                                    if (index > 0 && !segment.isInitSegment && err.code in setOf(403, 404, 410)) {
                                        val maxSkippable = if (totalSegments >= 20) minOf(5, maxOf(1, totalSegments / 50)) else 0
                                        if (totalSkippedAcrossAttempts < maxSkippable && consecutiveFailures < 1) {
                                            totalSkippedAcrossAttempts++
                                            consecutiveFailures++
                                            completedUpToSegment = index + 1
                                            logWarn(
                                                "id=${entity.id} Skipping unavailable segment #$index (HTTP ${err.code}); skipped=$totalSkippedAcrossAttempts/$maxSkippable"
                                            )
                                            refreshedForCurrentIndex = false
                                            index++
                                            continue
                                        }
                                    }

                                    cancelPrefetch()
                                    throw err
                                } catch (err: Throwable) {
                                    cancelPrefetch()
                                    throw err
                                }
                            }
                        } finally {
                            cancelPrefetch()
                        }
                    }
                    outputStream.flush()
                } finally {
                    runCatching { outputStream.flush() }
                    runCatching { outputStream.close() }
                    val syncedBytes = partFile.length()
                    if (syncedBytes > 0L) {
                        downloadedBytes = syncedBytes
                    }
                    if (completedUpToSegment > 0 && syncedBytes > 0L) {
                        runCatching {
                            checkpointFile.writeText(
                                HlsPlaylistParser.formatHlsCheckpoint(
                                    HlsPlaylistParser.HlsCheckpoint(
                                        playlistBasePath = playlistBasePath,
                                        totalSegments = totalSegments,
                                        completedSegments = completedUpToSegment,
                                        byteLength = syncedBytes
                                    )
                                )
                            )
                        }
                    }
                }

                // Final progress
                onProgress(downloadedBytes, downloadedBytes, 0L)

                // Finalize file
                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                runCatching {
                    if (checkpointFile.exists()) {
                        checkpointFile.delete()
                    }
                }

                val thumbnailPath = extractVideoThumbnail(finalFile)
                val probedDurationMs = extractVideoDurationMs(finalFile)
                val hlsDurationMs = (totalExtInfSeconds * 1000.0).toLong()
                val finalDurationMs = if (probedDurationMs > 0L) probedDurationMs else hlsDurationMs

                return Result.success(
                    DownloadResult(
                        downloadedFile = finalFile,
                        totalBytes = downloadedBytes,
                        thumbnailPath = thumbnailPath,
                        durationMs = finalDurationMs
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: NonRetryableException) {
                return Result.failure(e)
            } catch (e: IOException) {
                lastException = e
                if (attempt < MAX_ATTEMPTS) {
                    val delayMs = BACKOFF_DELAYS.getOrElse(attempt - 1) { 10000L } + Random.nextLong(0L, 400L)
                    delay(delayMs)
                }
            } catch (e: Exception) {
                return Result.failure(e)
            }
        }
        return Result.failure(lastException ?: IOException("HLS download failed after $MAX_ATTEMPTS attempts"))
    }

    private fun extractOrigin(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return ""
        return runCatching {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme ?: "https"
            val host = uri.host ?: return ""
            val port = if (uri.port != -1 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            "$scheme://$host$port"
        }.getOrDefault("")
    }

    private fun nextHeaderMode(current: HeaderMode, refererUrl: String? = null): HeaderMode? {
        val sanitizedReferer = refererUrl?.let { DownloadRequestHeaderUtils.sanitizeHeaderUrl(it) }
        if (sanitizedReferer == null) {
            return null
        }
        val origin = extractOrigin(sanitizedReferer)
        return when (current) {
            HeaderMode.FULL -> {
                if (origin.isNotEmpty() && sanitizedReferer != "$origin/") {
                    HeaderMode.ORIGIN_REFERER
                } else {
                    HeaderMode.REFERER_ONLY
                }
            }
            HeaderMode.ORIGIN_REFERER -> HeaderMode.REFERER_ONLY
            HeaderMode.REFERER_ONLY -> HeaderMode.MINIMAL
            HeaderMode.MINIMAL -> null
        }
    }

    private suspend fun fetchBytesWithRetry(
        entity: DownloadEntity,
        url: String,
        initialHeaderMode: HeaderMode,
        label: String,
        headerModeLocked: Boolean
    ): Pair<ByteArray, HeaderMode> {
        if (!isUrlAllowed(url)) {
            throw NonRetryableException("Unsafe or unsupported URL")
        }
        val host = normalizedHost(url)
        var lastError: Throwable? = null
        for (attempt in 1..MAX_SEGMENT_ATTEMPTS) {
            currentCoroutineContext().ensureActive()
            var workingMode = initialHeaderMode
            var probedAlternateThisAttempt = false
            var attemptRetryAfterMs: Long? = null
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    awaitHostCooldown(host)
                    var probeAgain = false
                    val result = semaphoreForHost(url).withPermit {
                        awaitHostCooldown(host)
                        val req = buildRequestForUrl(
                            url = url,
                            entity = entity,
                            rangeBytes = null,
                            headerMode = workingMode
                        )
                        okHttpClient.newCall(req).execute().use { resp ->
                            if (!isUrlAllowed(resp.request.url.toString())) {
                                throw NonRetryableException("Unsafe or unsupported URL")
                            }
                            val code = resp.code
                            val retryAfterMs = parseRetryAfterMs(resp.header("Retry-After"))
                            if (retryAfterMs != null) {
                                attemptRetryAfterMs = retryAfterMs
                            }
                            if (code == 429 || code == 503) {
                                bumpHostCooldown(host, retryAfterMs ?: 1500L)
                                bumpHostPacing(host)
                                throw HttpStatusException(code, "$label failed with HTTP $code for $url")
                            }
                            if (code == 403 || code == 400) {
                                if (!headerModeLocked) {
                                    val nextMode = nextHeaderMode(workingMode, entity.referer)
                                    if (nextMode != null) {
                                        logWarn("id=${entity.id} $label HTTP $code with $workingMode, switching to $nextMode")
                                        workingMode = nextMode
                                        probeAgain = true
                                        return@use null
                                    }
                                } else if (attempt == 1 && !probedAlternateThisAttempt) {
                                    probedAlternateThisAttempt = true
                                    val altMode = when (initialHeaderMode) {
                                        HeaderMode.FULL -> {
                                            val sanitizedRef = entity.referer?.let { DownloadRequestHeaderUtils.sanitizeHeaderUrl(it) }
                                            val origin = extractOrigin(sanitizedRef)
                                            if (origin.isNotEmpty() && sanitizedRef != null && sanitizedRef != "$origin/") {
                                                HeaderMode.ORIGIN_REFERER
                                            } else {
                                                HeaderMode.REFERER_ONLY
                                            }
                                        }
                                        HeaderMode.ORIGIN_REFERER -> HeaderMode.REFERER_ONLY
                                        HeaderMode.REFERER_ONLY, HeaderMode.MINIMAL -> HeaderMode.FULL
                                    }
                                    if (altMode != workingMode) {
                                        logWarn("id=${entity.id} $label HTTP $code (locked), probing alternate $altMode once")
                                        workingMode = altMode
                                        probeAgain = true
                                        return@use null
                                    }
                                }
                                if (code == 403) {
                                    bumpHostCooldown(host, retryAfterMs ?: 1500L)
                                    if (headerModeLocked) {
                                        bumpHostPacing(host)
                                    }
                                }
                                if (headerModeLocked) {
                                    workingMode = initialHeaderMode
                                }
                                throw HttpStatusException(code, "$label failed with HTTP $code for $url")
                            }
                            if (!resp.isSuccessful) {
                                throw HttpStatusException(code, "$label failed with HTTP $code for $url")
                            }
                            val contentType = resp.header("Content-Type")?.trim()?.lowercase(Locale.ROOT) ?: ""
                            if (contentType.startsWith("text/html")) {
                                bumpHostPacing(host)
                                throw HttpStatusException(
                                    403,
                                    "Received HTML page instead of media segment for $label"
                                )
                            }
                            val body = resp.body ?: throw IOException("Empty body for $label")
                            val bytes = body.bytes()
                            if (bytes.isEmpty()) {
                                throw IOException("Empty segment body for $label")
                            }
                            bytes to workingMode
                        }
                    }
                    if (!probeAgain && result != null) {
                        return result
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NonRetryableException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                logWarn("id=${entity.id} $label attempt $attempt/$MAX_SEGMENT_ATTEMPTS failed: ${e.message}")
                if (attempt < MAX_SEGMENT_ATTEMPTS) {
                    val delayMs = BACKOFF_DELAYS.getOrElse(attempt - 1) { 10000L } + Random.nextLong(0L, 400L)
                    delay(maxOf(delayMs, attemptRetryAfterMs ?: 0L))
                }
            }
        }
        throw (lastError ?: IOException("$label failed after $MAX_SEGMENT_ATTEMPTS attempts"))
    }

    private suspend fun fetchTextWithFallback(
        entity: DownloadEntity,
        url: String,
        initialMode: HeaderMode
    ): Triple<String, String, HeaderMode> {
        if (!isUrlAllowed(url)) {
            throw NonRetryableException("Unsafe or unsupported URL")
        }
        val host = normalizedHost(url)
        var mode = initialMode
        while (true) {
            currentCoroutineContext().ensureActive()
            awaitHostCooldown(host)
            val result = semaphoreForHost(url).withPermit {
                awaitHostCooldown(host)
                val req = buildRequestForUrl(url = url, entity = entity, rangeBytes = null, headerMode = mode)
                okHttpClient.newCall(req).execute().use { r ->
                    if (!isUrlAllowed(r.request.url.toString())) {
                        throw NonRetryableException("Unsafe or unsupported URL")
                    }
                    if (r.code == 429 || r.code == 503) {
                        bumpHostCooldown(host, parseRetryAfterMs(r.header("Retry-After")) ?: 1500L)
                        bumpHostPacing(host)
                    }
                    if (r.code == 403 || r.code == 400) {
                        val nextMode = nextHeaderMode(mode, entity.referer)
                        if (nextMode != null) {
                            logWarn("id=${entity.id} HLS playlist HTTP ${r.code} with $mode, retrying with $nextMode")
                            mode = nextMode
                            return@use null
                        }
                    }
                    if (!r.isSuccessful) {
                        throw HttpStatusException(r.code, "HTTP error fetching HLS playlist: ${r.code} ${r.message}")
                    }
                    val rawBytes = r.body?.bytes() ?: throw IOException("Empty HLS playlist body")
                    val unwrapped = HlsPlaylistParser.unwrapPngContainerPayload(rawBytes)
                    val text = String(unwrapped ?: rawBytes, Charsets.UTF_8).removePrefix("\uFEFF")
                    Triple(text, r.request.url.toString(), mode)
                }
            }
            if (result != null) {
                return result
            }
        }
    }

    private fun resolveLiveCookies(
        url: String,
        fallbackCookies: String?,
        originalUrl: String
    ): String? {
        val live = runCatching {
            CookieManager.getInstance().getCookie(url)
        }.getOrNull()
        if (!live.isNullOrBlank()) {
            return live
        }
        val sameSite = UrlUtils.isSameSiteOrSubdomain(
            UrlUtils.extractHost(url),
            UrlUtils.extractHost(originalUrl)
        )
        return if (sameSite) fallbackCookies?.takeIf { it.isNotBlank() } else null
    }

    private fun buildRequest(
        entity: DownloadEntity,
        rangeBytes: Long?,
        headerMode: HeaderMode = HeaderMode.FULL
    ): Request = buildRequestForUrl(
        url = entity.url,
        entity = entity,
        rangeBytes = rangeBytes,
        headerMode = headerMode
    )

    private fun buildRequestForUrl(
        url: String,
        entity: DownloadEntity,
        rangeBytes: Long?,
        headerMode: HeaderMode
    ): Request {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en-US;q=0.8,en;q=0.7")

        if (rangeBytes != null && rangeBytes > 0L) {
            requestBuilder.header("Range", "bytes=$rangeBytes-")
        }

        val userAgent = entity.userAgent
            ?.let { DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(it) }
            ?: DEFAULT_USER_AGENT
        requestBuilder.header("User-Agent", userAgent)

        val sanitizedReferer = entity.referer?.let { DownloadRequestHeaderUtils.sanitizeHeaderUrl(it) }
        if (headerMode != HeaderMode.MINIMAL && sanitizedReferer != null) {
            val rawOrigin = extractOrigin(sanitizedReferer)
            val origin = if (rawOrigin.isNotEmpty()) {
                DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(rawOrigin) ?: ""
            } else {
                ""
            }
            when (headerMode) {
                HeaderMode.FULL, HeaderMode.ORIGIN_REFERER -> {
                    val effectiveReferer = if (headerMode == HeaderMode.ORIGIN_REFERER && origin.isNotEmpty()) {
                        "$origin/"
                    } else {
                        sanitizedReferer
                    }
                    requestBuilder.header("Referer", effectiveReferer)
                    if (origin.isNotEmpty()) {
                        requestBuilder.header("Origin", origin)
                    }
                    requestBuilder.header("Sec-Fetch-Dest", "empty")
                    requestBuilder.header("Sec-Fetch-Mode", "cors")
                    requestBuilder.header(
                        "Sec-Fetch-Site",
                        DownloadRequestHeaderUtils.computeSecFetchSite(url, effectiveReferer)
                    )
                }
                HeaderMode.REFERER_ONLY -> {
                    requestBuilder.header("Referer", sanitizedReferer)
                }
                HeaderMode.MINIMAL -> Unit
            }
        }

        resolveLiveCookies(url, entity.cookies, entity.url)?.let { rawCookie ->
            DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(rawCookie)?.let { safeCookie ->
                requestBuilder.header("Cookie", safeCookie)
            }
        }

        return requestBuilder.build()
    }

    /**
     * Extracts video duration in milliseconds from a completed video file.
     */
    private fun extractVideoDurationMs(videoFile: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Extracts a frame thumbnail from the completed video file.
     */
    private fun extractVideoThumbnail(videoFile: File): String? {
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
                    1_500_000L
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
                val thumbFile = File(thumbDir, "thumb_${videoFile.nameWithoutExtension}_${System.currentTimeMillis()}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                thumbFile.absolutePath
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
