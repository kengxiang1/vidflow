package com.vidflow.app.data.network

import android.content.Context
import android.content.ContextWrapper
import com.vidflow.app.data.local.DownloadEntity
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.Deflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration.Companion.seconds

class DownloadEngineHlsTest {

    @Test
    fun `parseMediaPlaylist parses media sequence, init map, AES-128 explicit and implicit IVs, and METHOD=NONE`() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:42
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="keys/k1.bin"
            #EXTINF:5.5,
            seg42.m4s
            #EXT-X-KEY:METHOD=AES-128,URI="https://keys.example.com/k2.bin?token=a,b",IV=0x000102030405060708090a0b0c0d0e0f
            #EXTINF:6.0,
            seg43.m4s
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:4.5,
            seg44.m4s
            #EXT-X-ENDLIST
        """.trimIndent()

        val parsed = HlsPlaylistParser.parseMediaPlaylist(
            playlistText = playlist,
            mediaPlaylistUrl = "https://cdn.example.com/videos/stream/playlist.m3u8"
        )

        assertEquals(42L, parsed.mediaSequence)
        assertEquals(16.0, parsed.totalDurationSeconds, 0.001)
        assertEquals(4, parsed.segments.size)

        // Init segment precedes key tag and should not increment sequence index
        val initSeg = parsed.segments[0]
        assertEquals("https://cdn.example.com/videos/stream/init.mp4", initSeg.url)
        assertTrue(initSeg.isInitSegment)
        assertNull(initSeg.keySpec)
        assertEquals(42L, initSeg.sequenceNumber)

        // Segment 42: implicit IV from sequence number 42
        val seg42 = parsed.segments[1]
        assertEquals("https://cdn.example.com/videos/stream/seg42.m4s", seg42.url)
        assertEquals(42L, seg42.sequenceNumber)
        assertEquals("https://cdn.example.com/videos/stream/keys/k1.bin", seg42.keySpec?.uri)
        assertNull(seg42.keySpec?.ivBytes)

        // Segment 43: explicit IV and quoted URI containing a comma
        val seg43 = parsed.segments[2]
        assertEquals("https://cdn.example.com/videos/stream/seg43.m4s", seg43.url)
        assertEquals(43L, seg43.sequenceNumber)
        assertEquals("https://keys.example.com/k2.bin?token=a,b", seg43.keySpec?.uri)
        assertNotNull(seg43.keySpec?.ivBytes)
        assertArrayEquals(
            byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
            seg43.keySpec?.ivBytes
        )

        // Segment 44: cleared via METHOD=NONE
        val seg44 = parsed.segments[3]
        assertEquals("https://cdn.example.com/videos/stream/seg44.m4s", seg44.url)
        assertEquals(44L, seg44.sequenceNumber)
        assertNull(seg44.keySpec)
    }

    @Test
    fun `parseMediaPlaylist defaults media sequence to zero and rejects SAMPLE-AES DRM`() {
        val simplePlaylist = """
            #EXTM3U
            #EXTINF:4.0,
            seg0.ts
        """.trimIndent()
        val parsed = HlsPlaylistParser.parseMediaPlaylist(simplePlaylist, "https://example.com/a.m3u8")
        assertEquals(0L, parsed.mediaSequence)
        assertEquals(0L, parsed.segments.single().sequenceNumber)

        val drmPlaylist = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://fairplay"
            #EXTINF:4.0,
            seg0.ts
        """.trimIndent()
        try {
            HlsPlaylistParser.parseMediaPlaylist(drmPlaylist, "https://example.com/drm.m3u8")
            fail("Expected NonRetryableException for SAMPLE-AES playlist")
        } catch (expected: NonRetryableException) {
            assertEquals("This video can't be saved", expected.message)
        }
    }

    @Test
    fun `resolveIv derives big-endian 128-bit sequence number IV per RFC 8216 or uses explicit IV`() {
        val implicitSpec = HlsKeySpec(uri = "https://example.com/key")
        assertArrayEquals(
            ByteArray(16),
            HlsPlaylistParser.resolveIv(implicitSpec, 0L)
        )
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 42),
            HlsPlaylistParser.resolveIv(implicitSpec, 42L)
        )
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8),
            HlsPlaylistParser.resolveIv(implicitSpec, 0x0102030405060708L)
        )

        val explicitIv = byteArrayOf(15, 14, 13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1, 0)
        val explicitSpec = HlsKeySpec(uri = "https://example.com/key", ivBytes = explicitIv)
        assertArrayEquals(explicitIv, HlsPlaylistParser.resolveIv(explicitSpec, 999L))
    }

    @Test
    fun `decryptAes128Cbc round-trips AES-128 CBC PKCS5Padding segment decryption`() {
        val keyBytes = "0123456789abcdef".toByteArray(Charsets.US_ASCII)
        val keySpec = HlsKeySpec(uri = "https://example.com/key.bin")
        val ivBytes = HlsPlaylistParser.resolveIv(keySpec, sequenceNumber = 1337L)

        // Realistic non-block-aligned payload (37 bytes)
        val plainSegment = "TS_SEGMENT_PAYLOAD_0123456789_END_TAG".toByteArray(Charsets.UTF_8)

        val encryptCipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        encryptCipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(ivBytes)
        )
        val encryptedSegment = encryptCipher.doFinal(plainSegment)

        val decrypted = HlsPlaylistParser.decryptAes128Cbc(encryptedSegment, keyBytes, ivBytes)
        assertArrayEquals(plainSegment, decrypted)
    }

    @Test(expected = IOException::class)
    fun `decryptAes128Cbc rejects non-16-byte key`() {
        HlsPlaylistParser.decryptAes128Cbc(
            encryptedBytes = ByteArray(16),
            keyBytes = ByteArray(8),
            ivBytes = ByteArray(16)
        )
    }

    @Test
    fun `filterAdDiscontinuitySegments drops short cross-origin and cross-path ad splice while keeping main content`() {
        val playlist = buildString {
            appendLine("#EXTM3U")
            appendLine("#EXT-X-VERSION:3")
            appendLine("#EXT-X-MEDIA-SEQUENCE:0")
            for (i in 0 until 10) {
                appendLine("#EXTINF:6.0,")
                appendLine("https://cdn.example.com/movies/1080p/seg_$i.ts")
            }
            appendLine("#EXT-X-DISCONTINUITY")
            for (a in 0 until 3) {
                appendLine("#EXTINF:5.0,")
                appendLine("https://ads.tracker.net/promo/ad_$a.ts")
            }
            appendLine("#EXT-X-DISCONTINUITY")
            for (i in 10 until 20) {
                appendLine("#EXTINF:6.0,")
                appendLine("https://cdn.example.com/movies/1080p/seg_$i.ts")
            }
            appendLine("#EXT-X-ENDLIST")
        }

        val parsed = HlsPlaylistParser.parseMediaPlaylist(
            playlistText = playlist,
            mediaPlaylistUrl = "https://cdn.example.com/movies/1080p/index.m3u8"
        )

        assertEquals(20, parsed.segments.size)
        assertEquals(120.0, parsed.totalDurationSeconds, 0.001)
        assertTrue(parsed.segments.none { it.url.contains("ads.tracker.net") })
        // Sequence numbers for retained main segments remain intact for RFC 8216 IV derivation
        assertEquals(0L, parsed.segments.first().sequenceNumber)
        assertEquals(13L, parsed.segments[10].sequenceNumber)
        assertEquals(22L, parsed.segments.last().sequenceNumber)
    }

    @Test
    fun `filterAdDiscontinuitySegments keeps same-path multi-discontinuity segments intact`() {
        val playlist = buildString {
            appendLine("#EXTM3U")
            appendLine("#EXT-X-VERSION:3")
            for (i in 0 until 3) {
                appendLine("#EXTINF:5.0,")
                appendLine("seg_$i.ts")
            }
            appendLine("#EXT-X-DISCONTINUITY")
            for (i in 3 until 20) {
                appendLine("#EXTINF:6.0,")
                appendLine("seg_$i.ts")
            }
            appendLine("#EXT-X-ENDLIST")
        }

        val parsed = HlsPlaylistParser.parseMediaPlaylist(
            playlistText = playlist,
            mediaPlaylistUrl = "https://cdn.example.com/movies/1080p/index.m3u8"
        )

        assertEquals(20, parsed.segments.size)
        assertEquals(117.0, parsed.totalDurationSeconds, 0.001)
    }

    @Test
    fun `stripDisguisedImageHeaderIfMpegTs strips fake image header and preserves clean TS and fMP4`() {
        // Build 3 valid 188-byte MPEG-TS packets preceded by a 64-byte fake PNG header
        val headerSize = 64
        val tsPayload = ByteArray(188 * 3) { idx -> (idx % 251).toByte() }
        tsPayload[0] = 0x47
        tsPayload[188] = 0x47
        tsPayload[376] = 0x47

        val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val disguised = ByteArray(headerSize + tsPayload.size)
        System.arraycopy(fakePng, 0, disguised, 0, fakePng.size)
        System.arraycopy(tsPayload, 0, disguised, headerSize, tsPayload.size)

        val stripped = HlsPlaylistParser.stripDisguisedImageHeaderIfMpegTs(disguised)
        assertArrayEquals(tsPayload, stripped)

        // Clean MPEG-TS already starting with 0x47 should be returned unchanged
        val cleanResult = HlsPlaylistParser.stripDisguisedImageHeaderIfMpegTs(tsPayload)
        assertArrayEquals(tsPayload, cleanResult)

        // fMP4 box ("ftyp") with embedded 0x47 bytes should remain untouched
        val fmp4 = ByteArray(512)
        fmp4[3] = 0x18
        "ftyp".toByteArray(Charsets.US_ASCII).copyInto(fmp4, 4)
        fmp4[32] = 0x47
        fmp4[32 + 188] = 0x47
        fmp4[32 + 376] = 0x47
        val fmp4Result = HlsPlaylistParser.stripDisguisedImageHeaderIfMpegTs(fmp4)
        assertArrayEquals(fmp4, fmp4Result)

        // Short buffers (< 377 bytes) remain untouched
        val shortBuf = ByteArray(100) { 0x01 }
        assertArrayEquals(shortBuf, HlsPlaylistParser.stripDisguisedImageHeaderIfMpegTs(shortBuf))
    }

    @Test
    fun `formatHlsCheckpoint and parseHlsCheckpoint round-trip and reject invalid inputs`() {
        val original = HlsPlaylistParser.HlsCheckpoint(
            playlistBasePath = "https://cdn.example.com/hls/video/index.m3u8",
            totalSegments = 240,
            completedSegments = 115,
            byteLength = 48_123_456L
        )
        val formatted = HlsPlaylistParser.formatHlsCheckpoint(original)
        val parsed = HlsPlaylistParser.parseHlsCheckpoint(formatted)
        assertEquals(original, parsed)

        // Trailing newline / CRLF still parses cleanly
        assertEquals(original, HlsPlaylistParser.parseHlsCheckpoint(formatted.replace("\n", "\r\n") + "\r\n"))

        // Reject invalid inputs
        assertNull(HlsPlaylistParser.parseHlsCheckpoint(""))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("\n10\n5\n100"))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("https://cdn.example.com/a.m3u8\n10\n5"))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("https://cdn.example.com/a.m3u8\n0\n0\n0"))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("https://cdn.example.com/a.m3u8\n10\n11\n100"))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("https://cdn.example.com/a.m3u8\n10\n-1\n100"))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("https://cdn.example.com/a.m3u8\n10\n5\n-1"))
        assertNull(HlsPlaylistParser.parseHlsCheckpoint("https://cdn.example.com/a.m3u8\nabc\n5\n100"))
    }

    @Test
    fun `sanitizeHeaderUrl encodes Chinese UTF-8 URLs, strips CRLF, and preserves plain ASCII`() {
        val chineseUrl = "https://示例.com/电影/第1集.html?q=测试 1080p"
        val sanitizedChinese = DownloadRequestHeaderUtils.sanitizeHeaderUrl(chineseUrl)
        assertNotNull(sanitizedChinese)
        assertTrue(sanitizedChinese!!.startsWith("https://"))
        assertTrue(sanitizedChinese.contains("%20"))
        assertFalse(sanitizedChinese.contains(' '))
        assertTrue(sanitizedChinese.all { it in '\u0021'..'\u007E' })

        val asciiHostChinesePath = "https://vod.example.com/电影/第1集.html?q=测试 1080p"
        assertEquals(
            "https://vod.example.com/%E7%94%B5%E5%BD%B1/%E7%AC%AC1%E9%9B%86.html?q=%E6%B5%8B%E8%AF%95%201080p",
            DownloadRequestHeaderUtils.sanitizeHeaderUrl(asciiHostChinesePath)
        )

        // Malformed URI characters ([], raw %) trigger percent-encoding fallback without throwing
        val malformedWithChinese = "https://vod.example.com/电影/第1集[1080p].html?q=100%测试 2"
        val sanitizedFallback = DownloadRequestHeaderUtils.sanitizeHeaderUrl(malformedWithChinese)
        assertNotNull(sanitizedFallback)
        assertTrue(sanitizedFallback!!.contains("vod.example.com"))
        assertTrue(sanitizedFallback.contains("%202"))
        assertTrue(sanitizedFallback.all { it in '\u0021'..'\u007E' })

        val plainAscii = "https://cdn.example.com/movies/video.mp4?token=abc_123&hd=1"
        assertEquals(plainAscii, DownloadRequestHeaderUtils.sanitizeHeaderUrl(plainAscii))

        val withCrlf = "  https://cdn.example.com/watch\r\n?id=42\n  "
        assertEquals("https://cdn.example.com/watch?id=42", DownloadRequestHeaderUtils.sanitizeHeaderUrl(withCrlf))

        assertNull(DownloadRequestHeaderUtils.sanitizeHeaderUrl("  \r\n \t "))
    }

    @Test
    fun `sanitizeAsciiHeaderValue strips CRLF and non-ASCII characters while preserving valid values`() {
        val userAgent = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0"
        assertEquals(userAgent, DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(userAgent))

        val uaWithCrlf = "Mozilla/5.0 (Linux; Android 14)\r\nX-Injected: evil\n"
        assertEquals(
            "Mozilla/5.0 (Linux; Android 14)X-Injected: evil",
            DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(uaWithCrlf)
        )

        val cookieWithNonAscii = "session=abc123; lang=zh_CN; nick=张三; theme=dark\r\n"
        assertEquals(
            "session=abc123; lang=zh_CN; nick=; theme=dark",
            DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue(cookieWithNonAscii)
        )

        assertNull(DownloadRequestHeaderUtils.sanitizeAsciiHeaderValue("\r\n\u0000中文   "))
    }

    @Test
    fun `computeSecFetchSite distinguishes same-origin, same-site, and cross-site`() {
        assertEquals(
            "same-origin",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "https://cdn.example.com/hls/seg0.ts",
                refererUrl = "https://CDN.EXAMPLE.COM:443/watch/第1集.html?q=测试 1080p"
            )
        )
        assertEquals(
            "same-origin",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "http://example.com:80/video.mp4",
                refererUrl = "http://example.com/index.html"
            )
        )

        assertEquals(
            "same-site",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "https://cdn.example.com/hls/seg0.ts",
                refererUrl = "https://www.example.com/watch.html"
            )
        )
        assertEquals(
            "same-site",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "http://cdn.example.com/hls/seg0.ts",
                refererUrl = "https://cdn.example.com/watch.html"
            )
        )
        assertEquals(
            "same-site",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "https://example.com:8443/hls/seg0.ts",
                refererUrl = "https://example.com/watch.html"
            )
        )

        assertEquals(
            "cross-site",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "https://media.othercdn.net/hls/seg0.ts",
                refererUrl = "https://www.example.com/watch.html"
            )
        )
        assertEquals(
            "cross-site",
            DownloadRequestHeaderUtils.computeSecFetchSite(
                targetUrl = "https://stream1.workers.dev/hls/seg0.ts",
                refererUrl = "https://player2.workers.dev/watch.html"
            )
        )
    }

    @Test
    fun `unwrapPngContainerPayload inflates deflated roUd manifest PNG to exact UTF-8 EXTM3U text`() {
        val manifestText = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            https://cdn.example.com/segment_0.png
            #EXT-X-ENDLIST
        """.trimIndent()
        val manifestBytes = manifestText.toByteArray(Charsets.UTF_8)

        val zlibPng = buildTestPng(
            roudPayload = manifestBytes,
            roudFlags = 1,
            includeIdat = true
        )
        val unwrappedZlib = HlsPlaylistParser.unwrapPngContainerPayload(zlibPng)
        assertNotNull(unwrappedZlib)
        assertEquals(manifestText, String(unwrappedZlib!!, Charsets.UTF_8))

        val rawDeflatePng = buildTestPng(
            roudPayload = manifestBytes,
            roudFlags = 1,
            nowrapDeflate = true,
            includeIdat = false
        )
        val unwrappedRawDeflate = HlsPlaylistParser.unwrapPngContainerPayload(rawDeflatePng)
        assertNotNull(unwrappedRawDeflate)
        assertEquals(manifestText, String(unwrappedRawDeflate!!, Charsets.UTF_8))
    }

    @Test
    fun `unwrapPngContainerPayload extracts uncompressed roUd segment PNG without trailing CRC or IEND`() {
        val tsSegment = ByteArray(188 * 3) { idx -> ((idx * 7 + 13) % 256).toByte() }
        tsSegment[0] = 0x47
        tsSegment[188] = 0x47
        tsSegment[376] = 0x47

        val segmentPng = buildTestPng(
            roudPayload = tsSegment,
            roudFlags = 0,
            includeIdat = true
        )

        val extracted = HlsPlaylistParser.unwrapPngContainerPayload(segmentPng)
        assertNotNull(extracted)
        assertArrayEquals(tsSegment, extracted)
    }

    @Test
    fun `unwrapPngContainerPayload returns null for regular PNG, non-PNG bytes, and malformed or truncated roUd chunks`() {
        val regularPng = buildTestPng(roudPayload = null, includeIdat = true)
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(regularPng))

        val nonPng = "#EXTM3U\n#EXTINF:4.0,\nseg0.ts".toByteArray(Charsets.UTF_8)
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(nonPng))
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(ByteArray(10)))

        // Truncated roUd chunk payload (declared length > remaining bytes)
        val validSegmentPng = buildTestPng(
            roudPayload = ByteArray(128) { 0x47 },
            roudFlags = 0,
            includeIdat = false
        )
        val truncatedRoudPng = validSegmentPng.copyOf(validSegmentPng.size - 32)
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(truncatedRoudPng))

        // Empty roUd chunk (length == 0, missing flags byte)
        val emptyRoudPng = buildRawChunkPng("roUd", ByteArray(0))
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(emptyRoudPng))

        // Malformed deflated roUd chunk (flags=1 with invalid/truncated deflate bytes)
        val corruptedDeflatePng = buildRawChunkPng("roUd", byteArrayOf(1, 0x00, 0x01, 0x02))
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(corruptedDeflatePng))

        // Negative chunk length (high bit set)
        val negativeLenPng = buildRawChunkPng("roUd", byteArrayOf(0, 1, 2, 3))
        val roudLengthOffset = 8 + (12 + 13) // signature + IHDR chunk
        negativeLenPng[roudLengthOffset] = 0x80.toByte()
        assertNull(HlsPlaylistParser.unwrapPngContainerPayload(negativeLenPng))
    }

    @Test
    fun `stripDisguisedImageHeaderIfMpegTs strips 5000-byte fake header before 3 TS sync packets`() {
        val fakeHeaderSize = 5000
        val tsPayload = ByteArray(188 * 3) { idx -> (idx % 251).toByte() }
        tsPayload[0] = 0x47
        tsPayload[188] = 0x47
        tsPayload[376] = 0x47

        val disguised = ByteArray(fakeHeaderSize + tsPayload.size) { idx ->
            if (idx < fakeHeaderSize) 0x20 else 0
        }
        // Prefix with a generic non-fMP4 binary header (e.g. PNG without roUd chunk)
        byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        ).copyInto(disguised, 0)
        tsPayload.copyInto(disguised, fakeHeaderSize)

        val stripped = HlsPlaylistParser.stripDisguisedImageHeaderIfMpegTs(disguised)
        assertArrayEquals(tsPayload, stripped)
    }

    private fun buildTestPng(
        roudPayload: ByteArray?,
        roudFlags: Int = 0,
        nowrapDeflate: Boolean = false,
        includeIdat: Boolean = true
    ): ByteArray {
        val roudChunkData = roudPayload?.let { payload ->
            val encodedPayload = if ((roudFlags and 1) != 0) {
                deflateBytes(payload, nowrap = nowrapDeflate)
            } else {
                payload
            }
            ByteArray(1 + encodedPayload.size).apply {
                this[0] = roudFlags.toByte()
                encodedPayload.copyInto(this, destinationOffset = 1)
            }
        }
        return buildRawChunkPng(
            customChunkType = if (roudChunkData != null) "roUd" else null,
            customChunkData = roudChunkData,
            includeIdat = includeIdat
        )
    }

    private fun buildRawChunkPng(
        customChunkType: String?,
        customChunkData: ByteArray?,
        includeIdat: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(
            byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47,
                0x0D, 0x0A, 0x1A, 0x0A
            )
        )
        // Minimal 1x1 RGB 8-bit IHDR chunk
        val ihdr = byteArrayOf(
            0, 0, 0, 1, // width = 1
            0, 0, 0, 1, // height = 1
            8,          // bit depth
            2,          // color type = RGB
            0, 0, 0     // compression, filter, interlace
        )
        writePngChunk(out, "IHDR", ihdr)
        if (includeIdat) {
            writePngChunk(out, "IDAT", deflateBytes(byteArrayOf(0, 0, 0, 0)))
        }
        if (customChunkType != null && customChunkData != null) {
            writePngChunk(out, customChunkType, customChunkData)
        }
        writePngChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        writeInt32BE(out, data.size)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value.toInt()
        writeInt32BE(out, crc)
    }

    private fun writeInt32BE(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun deflateBytes(input: ByteArray, nowrap: Boolean = false): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, nowrap)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                if (n > 0) {
                    out.write(buffer, 0, n)
                }
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun startMiniHttpServer(
        handler: (path: String) -> Triple<Int, String, ByteArray>
    ): Pair<Int, Closeable> {
        val serverSocket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val pool = Executors.newFixedThreadPool(8)
        Thread {
            while (!serverSocket.isClosed) {
                val client = try {
                    serverSocket.accept()
                } catch (_: IOException) {
                    break
                }
                pool.execute {
                    client.use { sock ->
                        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.US_ASCII))
                        val requestLine = reader.readLine() ?: return@use
                        val path = requestLine.split(' ').getOrNull(1) ?: "/"
                        while (true) {
                            val headerLine = reader.readLine() ?: break
                            if (headerLine.isEmpty()) break
                        }
                        val (code, contentType, body) = handler(path)
                        val reason = when (code) {
                            200 -> "OK"
                            403 -> "Forbidden"
                            else -> "Error"
                        }
                        val out = sock.getOutputStream()
                        val header = "HTTP/1.1 $code $reason\r\n" +
                            "Content-Type: $contentType\r\n" +
                            "Content-Length: ${body.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(header.toByteArray(Charsets.US_ASCII))
                        if (body.isNotEmpty()) {
                            out.write(body)
                        }
                        out.flush()
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        return serverSocket.localPort to Closeable {
            runCatching { serverSocket.close() }
            runCatching { pool.shutdownNow() }
        }
    }

    @Test
    fun `parallel HLS sliding-window prefetch downloads AES-128 segments in exact order with peak concurrency ge 2`() = runTest {
        val tempRoot = Files.createTempDirectory("hls_parallel_test").toFile()
        val fakeCtx = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = tempRoot
            override fun getCacheDir(): File = tempRoot
        }

        val segmentCount = 8
        val keyBytes = "0123456789abcdef".toByteArray(Charsets.US_ASCII)
        val plainSegments = List(segmentCount) { idx ->
            "SEGMENT_${idx}_".padEnd(64, ('A' + idx)).toByteArray(Charsets.UTF_8)
        }
        val expectedJoined = ByteArrayOutputStream().apply {
            plainSegments.forEach { write(it) }
        }.toByteArray()

        val inFlightCounter = AtomicInteger(0)
        val peakConcurrency = AtomicInteger(0)

        val (port, serverCloseable) = startMiniHttpServer { path ->
            when {
                path == "/index.m3u8" -> {
                    val playlist = buildString {
                        appendLine("#EXTM3U")
                        appendLine("#EXT-X-VERSION:3")
                        appendLine("#EXT-X-MEDIA-SEQUENCE:0")
                        appendLine("#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"")
                        for (i in 0 until segmentCount) {
                            appendLine("#EXTINF:2.0,")
                            appendLine("seg_$i.ts")
                        }
                        appendLine("#EXT-X-ENDLIST")
                    }.toByteArray(Charsets.UTF_8)
                    Triple(200, "application/vnd.apple.mpegurl", playlist)
                }
                path == "/key.bin" -> Triple(200, "application/octet-stream", keyBytes)
                path.startsWith("/seg_") && path.endsWith(".ts") -> {
                    val idx = path.removePrefix("/seg_").removeSuffix(".ts").toInt()
                    val active = inFlightCounter.incrementAndGet()
                    peakConcurrency.updateAndGet { prev -> maxOf(prev, active) }
                    try {
                        Thread.sleep(60L)
                        val iv = HlsPlaylistParser.resolveIv(HlsKeySpec(uri = "key.bin"), idx.toLong())
                        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
                        val encrypted = cipher.doFinal(plainSegments[idx])
                        Triple(200, "video/mp2t", encrypted)
                    } finally {
                        inFlightCounter.decrementAndGet()
                    }
                }
                else -> Triple(404, "text/plain", ByteArray(0))
            }
        }

        try {
            val outFile = File(tempRoot, "parallel_out.mp4")
            val engine = DownloadEngine(fakeCtx, OkHttpClient()) { true }
            val entity = DownloadEntity(
                id = 77L,
                url = "http://127.0.0.1:$port/index.m3u8",
                fileName = "parallel_out.mp4",
                filePath = outFile.absolutePath,
                mimeType = "application/x-mpegurl"
            )

            val result = engine.executeDownload(entity) { _, _, _ -> }
            assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
            assertTrue(outFile.exists())
            assertArrayEquals(expectedJoined, outFile.readBytes())
            assertTrue(
                "Expected parallel HLS prefetch peak concurrency >= 2, was ${peakConcurrency.get()}",
                peakConcurrency.get() >= 2
            )
        } finally {
            serverCloseable.close()
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `mid-stream 403 triggers playlist refresh and reassembles segments in exact byte order`() = runTest(timeout = 90.seconds) {
        val tempRoot = Files.createTempDirectory("hls_refresh_test").toFile()
        val fakeCtx = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = tempRoot
            override fun getCacheDir(): File = tempRoot
        }

        val segmentCount = 6
        val plainSegments = List(segmentCount) { idx ->
            "REFRESH_SEG_${idx}_".padEnd(48, ('0' + idx)).toByteArray(Charsets.UTF_8)
        }
        val expectedJoined = ByteArrayOutputStream().apply {
            plainSegments.forEach { write(it) }
        }.toByteArray()

        val playlistFetches = AtomicInteger(0)
        val (port, serverCloseable) = startMiniHttpServer { path ->
            when {
                path == "/index.m3u8" -> {
                    val gen = playlistFetches.incrementAndGet()
                    val prefix = if (gen == 1) "v1" else "v2"
                    val playlist = buildString {
                        appendLine("#EXTM3U")
                        appendLine("#EXT-X-VERSION:3")
                        for (i in 0 until segmentCount) {
                            appendLine("#EXTINF:2.0,")
                            appendLine("${prefix}_seg_$i.ts")
                        }
                        appendLine("#EXT-X-ENDLIST")
                    }.toByteArray(Charsets.UTF_8)
                    Triple(200, "application/vnd.apple.mpegurl", playlist)
                }
                path.startsWith("/v1_seg_") && path.endsWith(".ts") -> {
                    val idx = path.removePrefix("/v1_seg_").removeSuffix(".ts").toInt()
                    if (idx >= 2) {
                        Triple(403, "text/plain", ByteArray(0))
                    } else {
                        Triple(200, "video/mp2t", plainSegments[idx])
                    }
                }
                path.startsWith("/v2_seg_") && path.endsWith(".ts") -> {
                    val idx = path.removePrefix("/v2_seg_").removeSuffix(".ts").toInt()
                    Triple(200, "video/mp2t", plainSegments[idx])
                }
                else -> Triple(404, "text/plain", ByteArray(0))
            }
        }

        try {
            val outFile = File(tempRoot, "refresh_out.mp4")
            val engine = DownloadEngine(fakeCtx, OkHttpClient()) { true }
            val entity = DownloadEntity(
                id = 88L,
                url = "http://127.0.0.1:$port/index.m3u8",
                fileName = "refresh_out.mp4",
                filePath = outFile.absolutePath,
                mimeType = "application/x-mpegurl"
            )

            val result = engine.executeDownload(entity) { _, _, _ -> }
            assertTrue("Expected success, got ${result.exceptionOrNull()}", result.isSuccess)
            assertTrue("Expected playlist refresh (>=2 fetches)", playlistFetches.get() >= 2)
            assertArrayEquals(expectedJoined, outFile.readBytes())
        } finally {
            serverCloseable.close()
            tempRoot.deleteRecursively()
        }
    }
}
