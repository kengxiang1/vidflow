package com.vidflow.app.ui.browser

import com.vidflow.app.util.UrlUtils
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VideoSnifferEngineTest {

    private lateinit var sniffer: VideoSnifferEngine

    @Before
    fun setUp() {
        sniffer = VideoSnifferEngine()
    }

    @Test
    fun `direct mp4 url is detected successfully`() {
        val detected = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/videos/sample_nature.mp4?token=abc#section",
            pageUrl = "https://example.com/watch",
            pageTitle = "Sample Nature Video",
            cookies = "auth_token=secret123",
            userAgent = "VidFlowBrowser/1.0"
        )

        assertNotNull(detected)
        assertEquals("sample_nature.mp4", detected?.fileName)
        assertEquals("Sample Nature Video", detected?.title)
        assertEquals("auth_token=secret123", detected?.cookies)
        assertEquals("https://example.com/watch", detected?.referer)
        assertEquals("VidFlowBrowser/1.0", detected?.userAgent)
        assertFalse(detected!!.isDrmOrUnsupported)
        assertNull(detected.statusMessage)
    }

    @Test
    fun `video mime type container is detected even with extensionless url`() {
        val detected = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/media/stream_stream_id_1029",
            pageUrl = "https://example.com/watch",
            pageTitle = "Stream Trailer",
            cookies = null,
            userAgent = null,
            contentTypeHint = "video/mp4; codecs=\"avc1.42E01E, mp4a.40.2\""
        )

        assertNotNull(detected)
        assertEquals("Stream Trailer.mp4", detected?.fileName)
        assertFalse(detected!!.isDrmOrUnsupported)
    }

    @Test
    fun `hls m3u8 url is detected as downloadable video stream`() {
        val detected = sniffer.inspectUrl(
            candidateUrl = "https://streaming.example.com/live/master.m3u8?token=xyz",
            pageUrl = "https://example.com/movie",
            pageTitle = "Action Movie 2026",
            cookies = null,
            userAgent = "VidFlowBrowser/1.0"
        )

        assertNotNull(detected)
        assertEquals("Action Movie 2026.mp4", detected?.fileName)
        assertEquals("Action Movie 2026", detected?.title)
        assertFalse(detected!!.isDrmOrUnsupported)
        assertNull(detected.statusMessage)
        assertEquals("HLS Stream", detected.qualityLabel)
        assertTrue(detected.isPrimaryMovie)
    }

    @Test
    fun `obfuscated cineby and workers hls playlist urls are detected`() {
        val cinebyPlaylist = sniffer.inspectUrl(
            candidateUrl = "https://proxy.cineby-cdn.workers.dev/playlist?url=https%3A%2F%2Fcdn.example.com%2Fmaster.txt",
            pageUrl = "https://www.cineby.app/movie/12345",
            pageTitle = "Dune Part Two",
            cookies = null,
            userAgent = "VidFlowBrowser/1.0"
        )

        assertNotNull(cinebyPlaylist)
        assertEquals("Dune Part Two.mp4", cinebyPlaylist?.fileName)
        assertEquals("HLS Stream", cinebyPlaylist?.qualityLabel)
        assertFalse(cinebyPlaylist!!.isDrmOrUnsupported)
    }

    @Test
    fun `youtube videoplayback url is normalized and detected with resolution`() {
        val youtubeVideo = sniffer.inspectUrl(
            candidateUrl = "https://rr3---sn-4g5edn6z.googlevideo.com/videoplayback?id=123&itag=22&mime=video%2Fmp4&clen=45000000&range=0-65535&rn=1&rbuf=0",
            pageUrl = "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            pageTitle = "Rick Astley - Never Gonna Give You Up - YouTube",
            cookies = null,
            userAgent = "VidFlowBrowser/1.0"
        )

        assertNotNull(youtubeVideo)
        assertEquals("720p", youtubeVideo?.resolution)
        assertEquals(720, youtubeVideo?.height)
        assertEquals("Rick Astley - Never Gonna Give You Up", youtubeVideo?.title)
        assertFalse(youtubeVideo!!.url.contains("range="))
        assertFalse(youtubeVideo.url.contains("rn="))
    }

    @Test
    fun `extractResolution detects 1080p and 720p from url patterns and master playlists`() {
        val (res1080, height1080) = sniffer.extractResolution("https://cdn.example.com/videos/movie_1080p.mp4")
        assertEquals("1080p", res1080)
        assertEquals(1080, height1080)

        val (res720, height720) = sniffer.extractResolution("https://cdn.example.com/720/videoplayback.mp4?res=720p")
        assertEquals("720p", res720)
        assertEquals(720, height720)

        val masterPlaylist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            720p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            1080p/index.m3u8
        """.trimIndent()

        val variants = sniffer.parseHlsMasterVariants(
            playlistContent = masterPlaylist,
            masterUrl = "https://streaming.example.com/vod/master.m3u8",
            baseFileName = "Action Movie 2026.mp4"
        )

        assertEquals(2, variants.size)
        assertEquals("1080p", variants[0].resolution)
        assertEquals("https://streaming.example.com/vod/1080p/index.m3u8", variants[0].url)
        assertEquals("Action Movie 2026_1080p.mp4", variants[0].fileName)
        assertEquals("720p", variants[1].resolution)
        assertEquals("Action Movie 2026_720p.mp4", variants[1].fileName)
    }

    @Test
    fun `ad network video urls and vast prerolls are ignored`() {
        val exoClickAd = sniffer.inspectUrl(
            candidateUrl = "https://ads.exoclick.com/preroll.mp4",
            pageUrl = "https://example.com/watch",
            pageTitle = "Movie",
            cookies = null,
            userAgent = null
        )
        assertNull(exoClickAd)

        val realSrvAd = sniffer.inspectUrl(
            candidateUrl = "https://static.realsrv.com/vast/video_ad.mp4",
            pageUrl = "https://example.com/watch",
            pageTitle = "Movie",
            cookies = null,
            userAgent = null
        )
        assertNull(realSrvAd)

        val adBumper = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/videos/ad_tag_bumper.mp4",
            pageUrl = "https://example.com/watch",
            pageTitle = "Movie",
            cookies = null,
            userAgent = null
        )
        assertNull(adBumper)
    }

    @Test
    fun `isLikelyAdVideo detects ad keywords and tiny tracking clips`() {
        assertTrue(sniffer.isLikelyAdVideo("https://example.com/vast/promo.mp4"))
        assertTrue(sniffer.isLikelyAdVideo("https://example.com/video.mp4", sizeBytes = 50_000L))
        assertFalse(sniffer.isLikelyAdVideo("https://example.com/video.mp4", sizeBytes = 1_500_000L))
        assertFalse(sniffer.isLikelyAdVideo("https://example.com/stream.m3u8", sizeBytes = 0L))
    }

    @Test
    fun `prohibited domains return null adhering to blocked domain policy`() {
        val netflixResult = sniffer.inspectUrl(
            candidateUrl = "https://ipv4-c001-ams001-ix.1.oca.nflxvideo.net/?o=1&v=3",
            pageUrl = "https://www.netflix.com/watch/80057281",
            pageTitle = "Stranger Things",
            cookies = null,
            userAgent = null
        )
        assertNull(netflixResult)

        val disneyResult = sniffer.inspectUrl(
            candidateUrl = "https://disneyplus.com/video/asset.mp4",
            pageUrl = "https://www.disneyplus.com/home",
            pageTitle = "Disney Content",
            cookies = null,
            userAgent = null
        )
        assertNull(disneyResult)

        val spotifyResult = sniffer.inspectUrl(
            candidateUrl = "https://audio-fa.spotifycdn.com/audio/sample.mp4",
            pageUrl = "https://open.spotify.com/track/123",
            pageTitle = "Track",
            cookies = null,
            userAgent = null
        )
        assertNull(spotifyResult)
    }

    @Test
    fun `blob urls are rejected directly`() {
        val blobResult = sniffer.inspectUrl(
            candidateUrl = "blob:https://example.com/4a29a1b9-389d-429a-b892-91f85514f762",
            pageUrl = "https://example.com/player",
            pageTitle = "Dynamic Stream",
            cookies = null,
            userAgent = null
        )
        assertNull(blobResult)
    }

    @Test
    fun `drm and dash streams are flagged with neutral cannot be saved message`() {
        val mpdResult = sniffer.inspectUrl(
            candidateUrl = "https://streaming.example.com/live/manifest.mpd",
            pageUrl = "https://example.com/live",
            pageTitle = "Live DASH Broadcast",
            cookies = null,
            userAgent = null
        )

        assertNotNull(mpdResult)
        assertTrue(mpdResult!!.isDrmOrUnsupported)
        assertEquals("This video can't be saved", mpdResult.statusMessage)

        val ismResult = sniffer.inspectUrl(
            candidateUrl = "https://streaming.example.com/vod/content.ism/Manifest",
            pageUrl = "https://example.com/vod",
            pageTitle = "Smooth Streaming Content",
            cookies = null,
            userAgent = null
        )

        assertNotNull(ismResult)
        assertTrue(ismResult!!.isDrmOrUnsupported)
        assertEquals("This video can't be saved", ismResult.statusMessage)

        val emeDetectedResult = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/video.mp4",
            pageUrl = "https://example.com/video",
            pageTitle = "Protected Stream",
            cookies = null,
            userAgent = null,
            isDrmHint = true
        )

        assertNotNull(emeDetectedResult)
        assertTrue(emeDetectedResult!!.isDrmOrUnsupported)
        assertEquals("This video can't be saved", emeDetectedResult.statusMessage)
    }

    @Test
    fun `non-video url returns null`() {
        val imageResult = sniffer.inspectUrl(
            candidateUrl = "https://example.com/images/banner.jpg",
            pageUrl = "https://example.com",
            pageTitle = "Home",
            cookies = null,
            userAgent = null
        )
        assertNull(imageResult)
    }

    @Test
    fun `sanitizeFileName prevents path traversal sequences`() {
        val sanitizedTraversal = UrlUtils.sanitizeFileName("../../etc/passwd.mp4")
        assertFalse(sanitizedTraversal.contains(".."))
        assertFalse(sanitizedTraversal.contains('/'))
        assertFalse(sanitizedTraversal.contains('\\'))

        assertEquals("video.mp4", UrlUtils.sanitizeFileName(".."))
        assertEquals("video.mp4", UrlUtils.sanitizeFileName("."))
        assertEquals("_", UrlUtils.sanitizeFileName("../.."))

        val inspected = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/videos/master.m3u8",
            pageUrl = "https://example.com/watch",
            pageTitle = "../../secret/movie",
            cookies = null,
            userAgent = null
        )
        assertNotNull(inspected)
        assertFalse(inspected!!.fileName.contains(".."))
        assertFalse(inspected.fileName.contains('/'))
        assertFalse(inspected.fileName.contains('\\'))
    }

    @Test
    fun `probeMetadata skips private and localhost urls without hitting network`() = runTest {
        val failingClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                throw AssertionError("Network must not be hit for SSRF URL: ${chain.request().url}")
            }
            .build()
        val guardedSniffer = VideoSnifferEngine(failingClient)

        val privateUrls = listOf(
            "http://127.0.0.1:8080/video.mp4",
            "http://localhost/live/master.m3u8",
            "http://169.254.169.254/latest/meta-data/video.mp4",
            "http://192.168.1.5/stream.mp4"
        )

        for (url in privateUrls) {
            val candidate = DetectedVideo(
                id = "test-id",
                url = url,
                title = "Local Stream",
                fileName = "local.mp4",
                pageUrl = "https://example.com"
            )
            val result = guardedSniffer.probeMetadata(candidate)
            assertEquals(candidate, result)
        }
    }

    @Test
    fun `download_ and upload_ filenames are not falsely rejected as ads`() {
        assertFalse(sniffer.isLikelyAdVideo("https://cdn.example.com/videos/download_video_720p.mp4"))
        assertFalse(sniffer.isLikelyAdVideo("https://cdn.example.com/hls/upload_master.m3u8"))

        val downloadVideo = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/videos/download_video_720p.mp4",
            pageUrl = "https://example.com/watch",
            pageTitle = "Sample Download",
            cookies = null,
            userAgent = null
        )
        assertNotNull(downloadVideo)
        assertEquals("download_video_720p.mp4", downloadVideo?.fileName)
        assertEquals("720p", downloadVideo?.resolution)

        val uploadStream = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/hls/upload_master.m3u8",
            pageUrl = "https://example.com/watch",
            pageTitle = "Upload Stream",
            cookies = null,
            userAgent = null
        )
        assertNotNull(uploadStream)
        assertEquals("HLS Stream", uploadStream?.qualityLabel)

        val realAdPrefix = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.com/ad_preroll_clip.mp4",
            pageUrl = "https://example.com/watch",
            pageTitle = "Movie",
            cookies = null,
            userAgent = null
        )
        assertNull(realAdPrefix)
    }

    @Test
    fun `chinese video formats cdns and php endpoints are detected cleanly`() {
        val flvResult = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.cn/vod/episode_01.flv?token=123",
            pageUrl = "https://video.example.cn/play/1",
            pageTitle = "Episode 01",
            cookies = null,
            userAgent = null
        )
        assertNotNull(flvResult)
        assertEquals("episode_01.flv", flvResult?.fileName)
        assertEquals("video/x-flv", flvResult?.mimeType)

        val m3uResult = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.cn/hls/master.m3u?auth=xyz",
            pageUrl = "https://video.example.cn/play/1",
            pageTitle = "Live Stream",
            cookies = null,
            userAgent = null
        )
        assertNotNull(m3uResult)
        assertEquals("Live Stream.mp4", m3uResult?.fileName)
        assertEquals("HLS Stream", m3uResult?.qualityLabel)

        val douyinResult = sniffer.inspectUrl(
            candidateUrl = "https://v26-web.douyinvod.com/6f123456/?a=0&br=1000&bt=1000",
            pageUrl = "https://www.douyin.com/video/123",
            pageTitle = "Douyin Clip",
            cookies = null,
            userAgent = null
        )
        assertNotNull(douyinResult)
        assertEquals("video/mp4", douyinResult?.mimeType)

        val bilibiliResult = sniffer.inspectUrl(
            candidateUrl = "https://upos-sz-mirrorcos.bilivideo.com/upgcxcode/12/34/56/78.mp4?e=abc",
            pageUrl = "https://www.bilibili.com/video/BV1xx411c7mD",
            pageTitle = "Bilibili Video",
            cookies = null,
            userAgent = null
        )
        assertNotNull(bilibiliResult)
        assertEquals("Bilibili Video.mp4", bilibiliResult?.fileName)

        val phpM3u8Result = sniffer.inspectUrl(
            candidateUrl = "https://player.example.cn/play.php?vid=123&type=m3u8",
            pageUrl = "https://video.example.cn/detail/123",
            pageTitle = "PHP Stream",
            cookies = null,
            userAgent = null
        )
        assertNotNull(phpM3u8Result)
        assertEquals("HLS Stream", phpM3u8Result?.qualityLabel)
        assertEquals("application/x-mpegurl", phpM3u8Result?.mimeType)
    }

    @Test
    fun `chinese page titles are preserved in sanitized filenames`() {
        val detected = sniffer.inspectUrl(
            candidateUrl = "https://cdn.example.cn/vod/master.m3u8",
            pageUrl = "https://video.example.cn/play/1",
            pageTitle = "第01集 精彩视频",
            cookies = null,
            userAgent = null
        )
        assertNotNull(detected)
        assertEquals("第01集 精彩视频", detected?.title)
        assertEquals("第01集 精彩视频.mp4", detected?.fileName)
    }

    @Test
    fun `probeMetadata retries headers on 403 and tolerates disguised head mime on explicit media`() = runTest {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val acceptLang = req.header("Accept-Language")
                assertTrue(acceptLang?.contains("zh-CN") == true)

                if (req.method == "HEAD") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "image/png")
                        .body(ByteArray(0).toResponseBody(null))
                        .build()
                } else {
                    if (req.header("Origin") != null || req.header("Referer") != null) {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(403)
                            .message("Forbidden")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Type", "video/mp4")
                            .header("Content-Range", "bytes 0-0/12345678")
                            .body(byteArrayOf(0x00).toResponseBody("video/mp4".toMediaType()))
                            .build()
                    }
                }
            }
            .build()

        val probingSniffer = VideoSnifferEngine(mockClient)
        val candidate = DetectedVideo(
            id = "id-1",
            url = "https://cdn.example.cn/vod/movie.mp4",
            title = "电影",
            fileName = "电影.mp4",
            pageUrl = "https://example.cn/watch",
            referer = "https://example.cn/watch",
            cookies = "sid=abc"
        )

        val result = probingSniffer.probeMetadata(candidate)
        assertFalse(result.isAdOrTinyClip)
        assertEquals(12345678L, result.sizeBytes)
        assertEquals("video/mp4", result.mimeType)
    }

    @Test
    fun `probeMetadata peeks EXTM3U on Range GET for extensionless CDN url`() = runTest {
        val masterPlaylist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720
            https://cdn.example.cn/hls/720p.m3u8
        """.trimIndent()
        val mediaPlaylist = """
            #EXTM3U
            #EXTINF:10.0,
            https://cdn.example.cn/hls/seg0.ts
        """.trimIndent()

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                when {
                    req.method == "HEAD" && url.endsWith("seg0.ts") -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Length", "1000000")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    }
                    req.method == "HEAD" -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(405)
                            .message("Method Not Allowed")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    }
                    url.endsWith("720p.m3u8") -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(mediaPlaylist.toResponseBody("application/x-mpegurl".toMediaType()))
                            .build()
                    }
                    else -> {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Type", "text/plain")
                            .body(masterPlaylist.toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                }
            }
            .build()

        val probingSniffer = VideoSnifferEngine(mockClient)
        val candidate = DetectedVideo(
            id = "id-2",
            url = "https://v26-web.douyinvod.com/stream/abc123",
            title = "抖音视频",
            fileName = "抖音视频.mp4",
            pageUrl = "https://www.douyin.com/video/123"
        )

        val result = probingSniffer.probeMetadata(candidate)
        assertFalse(result.isAdOrTinyClip)
        assertEquals("application/x-mpegurl", result.mimeType)
        assertEquals("720p HLS", result.qualityLabel)
        assertEquals(1, result.variants.size)
        assertEquals("720p", result.variants.first().resolution)
    }

    @Test
    fun `hls url is detected while kind thumbs sprite track is excluded`() {
        val hlsUrl = "https://stream.example.com/api/hls/sample123"
        val thumbsUrl = "https://stream.example.com/api/hls/sample123?kind=thumbs"

        val detected = sniffer.inspectUrl(
            candidateUrl = hlsUrl,
            pageUrl = "https://stream.example.com/v/sample123",
            pageTitle = "Sample HLS",
            cookies = null,
            userAgent = "VidFlowBrowser/1.0"
        )
        assertNotNull(detected)
        assertEquals("application/x-mpegurl", detected?.mimeType)
        assertEquals("HLS Stream", detected?.qualityLabel)

        assertFalse(sniffer.isLikelyHlsUrl(thumbsUrl))
        assertFalse(sniffer.isLikelyHlsUrl(thumbsUrl, "application/x-mpegurl"))
        assertNull(
            sniffer.inspectUrl(
                candidateUrl = thumbsUrl,
                pageUrl = "https://stream.example.com/v/sample123",
                pageTitle = "Sample HLS",
                cookies = null,
                userAgent = "VidFlowBrowser/1.0"
            )
        )
    }

    @Test
    fun `dom video sniffer script includes vast png roud ev payload scanners and exact ext check`() {
        val script = sniffer.getDomVideoSnifferScript()
        assertTrue(script.contains("recordVastAdUrls"))
        assertTrue(script.contains("hasPngRoUdChunk"))
        assertTrue(script.contains("scanTextForEncodedVideoPayload"))
        assertTrue(script.contains("hasIgnoredExt"))
        assertFalse(script.contains("lowU.indexOf('.js') === -1"))
    }

    @Test
    fun `probeMetadata sanitizes chinese referer headers and rejects webvtt responses`() = runTest {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val referer = req.header("Referer")
                val origin = req.header("Origin")
                assertNotNull(referer)
                assertTrue(referer!!.all { it in '\u0020'..'\u007E' })
                assertEquals("https://example.cn", origin)

                if (req.method == "HEAD") {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "text/plain")
                        .body(ByteArray(0).toResponseBody(null))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "text/vtt")
                        .body("WEBVTT\n\n00:00:00.000 --> 00:00:05.000\nthumbs.jpg".toResponseBody("text/vtt".toMediaType()))
                        .build()
                }
            }
            .build()

        val probingSniffer = VideoSnifferEngine(mockClient)
        val candidate = DetectedVideo(
            id = "id-vtt",
            url = "https://cdn.example.cn/api/stream/123",
            title = "测试视频",
            fileName = "测试视频.mp4",
            pageUrl = "https://example.cn/电影/第1集",
            referer = "https://example.cn/电影/第1集"
        )

        val result = probingSniffer.probeMetadata(candidate)
        assertTrue(result.isAdOrTinyClip)
    }
}
