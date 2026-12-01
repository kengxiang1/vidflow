package com.vidflow.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {

    @Test
    fun `extractHost normalizes scheme, casing, www prefix, port, and blob prefix`() {
        assertEquals("example.com", UrlUtils.extractHost("https://www.example.com/video.mp4?a=1"))
        assertEquals("cdn.sub.example.org", UrlUtils.extractHost("http://CDN.Sub.Example.ORG:8080/stream.m3u8"))
        assertEquals("example.com", UrlUtils.extractHost("blob:https://www.example.com/1234-5678"))
        assertEquals("example.com", UrlUtils.extractHost("www.example.com/watch"))
        assertEquals("example.com", UrlUtils.extractHost("https://example.com./file.mp4"))
        assertEquals("::1", UrlUtils.extractHost("http://[::1]:8080/test"))
        assertEquals("", UrlUtils.extractHost(""))
        assertEquals("", UrlUtils.extractHost("   "))
    }

    @Test
    fun `isSameSiteOrSubdomain matches same site and subdomains while rejecting multi-tenant suffixes`() {
        assertTrue(UrlUtils.isSameSiteOrSubdomain("example.com", "example.com"))
        assertTrue(UrlUtils.isSameSiteOrSubdomain("www.example.com", "example.com"))
        assertTrue(UrlUtils.isSameSiteOrSubdomain("cdn.example.com", "example.com"))
        assertTrue(UrlUtils.isSameSiteOrSubdomain("example.com", "cdn.example.com"))
        assertTrue(UrlUtils.isSameSiteOrSubdomain("a.example.com", "b.example.com"))
        assertTrue(UrlUtils.isSameSiteOrSubdomain("edge.site.workers.dev", "site.workers.dev"))

        // Multi-tenant / public suffix negative cases
        assertFalse(UrlUtils.isSameSiteOrSubdomain("site-a.workers.dev", "site-b.workers.dev"))
        assertFalse(UrlUtils.isSameSiteOrSubdomain("app1.pages.dev", "app2.pages.dev"))
        assertFalse(UrlUtils.isSameSiteOrSubdomain("d111.cloudfront.net", "d222.cloudfront.net"))
        assertFalse(UrlUtils.isSameSiteOrSubdomain("foo.co.uk", "bar.co.uk"))

        // Unrelated domains and blanks
        assertFalse(UrlUtils.isSameSiteOrSubdomain("example.com", "attacker.com"))
        assertFalse(UrlUtils.isSameSiteOrSubdomain("", "example.com"))
        assertFalse(UrlUtils.isSameSiteOrSubdomain("example.com", "   "))
    }

    @Test
    fun `isSafePublicHttpUrl allows public http and https URLs`() {
        assertTrue(UrlUtils.isSafePublicHttpUrl("https://example.com/video.mp4"))
        assertTrue(UrlUtils.isSafePublicHttpUrl("http://cdn.example.org:8080/playlist.m3u8?token=abc"))
        assertTrue(UrlUtils.isSafePublicHttpUrl("https://8.8.8.8/media.mp4"))
        assertTrue(UrlUtils.isSafePublicHttpUrl("https://172.32.0.1/video.mp4"))
        assertTrue(UrlUtils.isSafePublicHttpUrl("https://[2001:4860:4860::8888]/video.mp4"))
    }

    @Test
    fun `isSafePublicHttpUrl rejects localhost, private, link-local, ipv6 local, file, and obfuscated IPs`() {
        val unsafeUrls = listOf(
            "http://localhost/video.mp4",
            "https://sub.localhost:8080/video.mp4",
            "http://printer.local/video.mp4",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://127.0.0.1/secret.mp4",
            "http://10.0.0.1/video.mp4",
            "http://192.168.1.5/video.mp4",
            "http://172.16.0.1/video.mp4",
            "http://172.31.255.1/video.mp4",
            "http://169.254.169.254/latest/meta-data/",
            "http://0.0.0.0/",
            "http://[::1]/",
            "http://[fe80::1]/",
            "http://[fc00::1]/",
            "http://[::ffff:127.0.0.1]/",
            "file:///etc/passwd",
            "http://2130706433/",
            "http://0x7f000001/",
            "http://0177.0.0.1/",
            "javascript:alert(1)",
            "ftp://example.com/video.mp4",
            "",
            "   "
        )

        for (url in unsafeUrls) {
            assertFalse("Expected URL to be rejected: $url", UrlUtils.isSafePublicHttpUrl(url))
        }
    }

    @Test
    fun `sanitizeFileName blocks path traversal, strips invalid characters, and preserves extension on truncation`() {
        val traversed = UrlUtils.sanitizeFileName("../../etc/passwd")
        assertFalse(traversed.contains(".."))
        assertFalse(traversed.contains("/"))
        assertFalse(traversed.contains("\\"))
        assertEquals("_._etc_passwd", traversed)

        assertEquals(
            "a_b_c_d_e_f_g_h_i_j.mp4",
            UrlUtils.sanitizeFileName("a/b\\c:d*e?f\"g<h>i|j.mp4")
        )
        assertEquals(
            "myvideo.mp4",
            UrlUtils.sanitizeFileName("my\u0000video\u0007\n\r.mp4")
        )
        assertEquals("fallback.mp4", UrlUtils.sanitizeFileName("..", "fallback.mp4"))
        assertEquals("fallback.mp4", UrlUtils.sanitizeFileName(".", "fallback.mp4"))
        assertEquals("fallback.mp4", UrlUtils.sanitizeFileName("   ", "fallback.mp4"))

        val longWithExt = "x".repeat(150) + ".mp4"
        val truncated = UrlUtils.sanitizeFileName(longWithExt)
        assertEquals(120, truncated.length)
        assertTrue(truncated.endsWith(".mp4"))

        val longWithoutExt = "y".repeat(150)
        val truncatedNoExt = UrlUtils.sanitizeFileName(longWithoutExt)
        assertEquals(120, truncatedNoExt.length)
    }

    @Test
    fun `extractUrlFromSharedText extracts valid URLs with special chars and trims trailing punctuation`() {
        assertEquals(
            "https://example.com/watch?v=123",
            UrlUtils.extractUrlFromSharedText("Check this video: https://example.com/watch?v=123.")
        )
        assertEquals(
            "https://example.com/clip.mp4",
            UrlUtils.extractUrlFromSharedText("Watch now https://example.com/clip.mp4! Awesome")
        )
        assertEquals(
            "https://example.com/video_(1080p).mp4",
            UrlUtils.extractUrlFromSharedText("(see https://example.com/video_(1080p).mp4)")
        )
        assertEquals(
            "https://example.com:8443/~user/clip+hd@2x(1).mp4#t=10",
            UrlUtils.extractUrlFromSharedText("https://example.com:8443/~user/clip+hd@2x(1).mp4#t=10;")
        )
        assertNull(UrlUtils.extractUrlFromSharedText("http://127.0.0.1/private.mp4"))
        assertNull(UrlUtils.extractUrlFromSharedText("file:///etc/passwd"))
        assertNull(UrlUtils.extractUrlFromSharedText("No links in this text"))
        assertNull(UrlUtils.extractUrlFromSharedText(null))
    }
}
