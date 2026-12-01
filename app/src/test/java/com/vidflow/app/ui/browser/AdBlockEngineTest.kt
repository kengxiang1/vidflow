package com.vidflow.app.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AdBlockEngineTest {

    private lateinit var engine: AdBlockEngine

    @Before
    fun setUp() {
        val testRules = listOf(
            "||doubleclick.net^",
            "||googleadservices.com^",
            "||adtracker.example.org^",
            "/pagead/",
            "/ads/banner.js",
            "@@||allowed-ad-exception.com^",
            "##.ad-banner",
            "##.adsbox"
        )
        engine = AdBlockEngine(testRules)
    }

    @Test
    fun `domain anchor blocks matching request`() {
        val blocked = engine.shouldBlockRequest(
            requestUrl = "https://doubleclick.net/ad.js",
            pageUrl = "https://news.example.com/article",
            adBlockEnabled = true,
            isSiteShieldEnabled = true
        )
        assertTrue(blocked)
    }

    @Test
    fun `domain anchor blocks subdomain of matching domain`() {
        val blocked = engine.shouldBlockRequest(
            requestUrl = "https://sub.doubleclick.net/tracker.gif",
            pageUrl = "https://news.example.com/article",
            adBlockEnabled = true,
            isSiteShieldEnabled = true
        )
        assertTrue(blocked)
    }

    @Test
    fun `exception rule allows request even if domain matches`() {
        val blocked = engine.shouldBlockRequest(
            requestUrl = "https://allowed-ad-exception.com/pagead/script.js",
            pageUrl = "https://news.example.com",
            adBlockEnabled = true,
            isSiteShieldEnabled = true
        )
        assertFalse(blocked)
    }

    @Test
    fun `per-site shield toggle disabled allows request`() {
        val blocked = engine.shouldBlockRequest(
            requestUrl = "https://doubleclick.net/ad.js",
            pageUrl = "https://news.example.com",
            adBlockEnabled = true,
            isSiteShieldEnabled = false
        )
        assertFalse(blocked)
    }

    @Test
    fun `global ad blocking disabled allows request`() {
        val blocked = engine.shouldBlockRequest(
            requestUrl = "https://doubleclick.net/ad.js",
            pageUrl = "https://news.example.com",
            adBlockEnabled = false,
            isSiteShieldEnabled = true
        )
        assertFalse(blocked)
    }

    @Test
    fun `first party media request is not blocked`() {
        val blocked = engine.shouldBlockRequest(
            requestUrl = "https://video.news.example.com/stream/sample.mp4",
            pageUrl = "https://news.example.com/article",
            adBlockEnabled = true,
            isSiteShieldEnabled = true
        )
        assertFalse(blocked)
    }

    @Test
    fun `cosmetic css selector script contains display none and rules`() {
        val script = engine.getCosmeticCssSelectorScript()
        assertTrue(script.contains("display: none !important"))
        assertTrue(script.contains(".ad-banner"))
        assertTrue(script.contains(".adsbox"))
    }

    @Test
    fun `total blocked count increments on blocked request`() {
        val initialCount = engine.totalBlockedCount.value
        engine.shouldBlockRequest(
            requestUrl = "https://doubleclick.net/ad.js",
            pageUrl = "https://news.example.com",
            adBlockEnabled = true,
            isSiteShieldEnabled = true
        )
        assertEquals(initialCount + 1, engine.totalBlockedCount.value)
        assertEquals(1, engine.getHostBlockedCount("news.example.com"))
    }

    @Test
    fun `ads path rule blocks matching third-party url while wildcard ads rule is filtered out`() {
        val pathOnlyEngine = AdBlockEngine(listOf("/ads/"))
        assertEquals(1, pathOnlyEngine.filterRulesCount.value)
        assertTrue(
            pathOnlyEngine.shouldBlockRequest(
                requestUrl = "https://cdn.other.com/ads/banner.js",
                pageUrl = "https://news.example.com/article",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        val wildcardEngine = AdBlockEngine(listOf("/ads/*", "/custom-ad-*"))
        assertEquals(0, wildcardEngine.filterRulesCount.value)
        assertFalse(
            wildcardEngine.shouldBlockRequest(
                requestUrl = "https://cdn.other.com/ads/banner.js",
                pageUrl = "https://news.example.com/article",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            wildcardEngine.shouldBlockRequest(
                requestUrl = "https://cdn.other.com/custom-ad-script.js",
                pageUrl = "https://news.example.com/article",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
    }

    @Test
    fun `ngram indexed path matching matches start-of-string and mid-url substrings`() {
        val customEngine = AdBlockEngine(
            listOf(
                "/pagead/",
                "tracker-beacon",
                "https://blocked-prefix.cdn.net/ad_unit"
            )
        )

        // Start-of-URL rule match
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://blocked-prefix.cdn.net/ad_unit/slot1.js",
                pageUrl = "https://news.example.com",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // Mid-URL substring match (case-insensitive)
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://example.com/static/pagead/view.js",
                pageUrl = "https://news.example.com",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://cdn.example.net/v1/TRACKER-BEACON/ping",
                pageUrl = "https://news.example.com",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // Non-matching URL stays allowed, and default rules are isolated out of test constructor
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://example.com/static/content/view.js",
                pageUrl = "https://news.example.com",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://taboola.com/lib.js",
                pageUrl = "https://news.example.com",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
    }

    @Test
    fun `cosmetic script safely escapes quotes carriage return and script tags and skips invalid selectors`() {
        val cosmeticEngine = AdBlockEngine(
            listOf(
                "##.safe-ad",
                "##[data-ad='single']",
                "##[data-ad=\"double\"]",
                "##.evil{display:block}",
                "##.evil;alert(1)",
                "##<script>alert(1)</script>",
                "##.cr\rbreak"
            )
        )

        val script = cosmeticEngine.getCosmeticCssSelectorScript()
        assertTrue(script.contains(".safe-ad"))
        assertTrue(script.contains("[data-ad=\\'single\\']"))
        assertTrue(script.contains("[data-ad=\\\"double\\\"]"))
        assertFalse(script.contains("{display:block}"))
        assertFalse(script.contains("alert(1)"))
        assertFalse(script.contains("<script>"))
        assertFalse(script.contains("\r"))

        val escaped = cosmeticEngine.escapeJsStringLiteral("a'b\"c\\d\ne\rf\tg\u2028h\u2029<script>alert(1)</script>")
        assertEquals(
            "a\\'b\\\"c\\\\d\\ne\\rf\\tg\\u2028h\\u2029\\u003Cscript\\u003Ealert(1)\\u003C/script\\u003E",
            escaped
        )
    }

    @Test
    fun `chinese media streams and essential cdns are protected from accidental blocking`() {
        val customEngine = AdBlockEngine(
            listOf(
                "||bilivideo.com^",
                "||douyinvod.com^",
                "tracker",
                "/ads/"
            )
        )

        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://upos-sz-mirrorcos.bilivideo.com/upgcxcode/video.mp4",
                pageUrl = "https://www.bilibili.com/video/BV1xx411c7mD",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://v26-web.douyinvod.com/stream/abc/?mime_type=video_mp4",
                pageUrl = "https://www.douyin.com/video/123",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://cdn.other.com/tracker/episode.flv?token=123",
                pageUrl = "https://video.example.cn/watch",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://cdn.other.com/tracker/seg_001.ts?token=123",
                pageUrl = "https://video.example.cn/watch",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://cdn.other.com/tracker/chunk_001.m4s?token=123",
                pageUrl = "https://video.example.cn/watch",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
    }

    @Test
    fun `default rules block magsrv and vast preroll endpoints without blocking first-party hls`() {
        val defaultEngine = AdBlockEngine(AdBlockEngine.DEFAULT_FILTER_RULES)
        val pageUrl = "https://stream.example.com/v/sample123"

        assertTrue(
            defaultEngine.shouldBlockRequest(
                requestUrl = "https://s.magsrv.com/v1/vast.php?idzone=4451942",
                pageUrl = pageUrl,
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertTrue(
            defaultEngine.shouldBlockRequest(
                requestUrl = "https://tsyndicate.com/do2/e2eef76e74d54415966133586306e63f/vast?",
                pageUrl = pageUrl,
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            defaultEngine.shouldBlockRequest(
                requestUrl = "https://stream.example.com/api/hls/sample123",
                pageUrl = pageUrl,
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
    }

    @Test
    fun `domain-scoped exception rule does not globally whitelist ad networks`() {
        val customEngine = AdBlockEngine(
            listOf(
                "||doubleclick.net^",
                "@@||doubleclick.net/|\$xmlhttprequest,domain=tvnz.co.nz"
            )
        )

        // Allowed on the exempted publisher domain
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://g.doubleclick.net/gampad/ads?iu=123",
                pageUrl = "https://www.tvnz.co.nz/shows",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // MUST remain blocked on every other site
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://g.doubleclick.net/gampad/ads?iu=123",
                pageUrl = "https://news.example.com/article",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://doubleclick.net/ad.js",
                pageUrl = "https://stream.example.com/watch",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
    }

    @Test
    fun `domain include exclude third-party badfilter and popup options are respected`() {
        val customEngine = AdBlockEngine(
            listOf(
                "||scoped-ad.example.net^\$domain=alpha.example.com",
                "||negated-ad.example.net^\$domain=~trusted.example.com",
                "cdn-tracker-path\$third-party",
                "||cancelled-ad.example.com^",
                "||cancelled-ad.example.com^\$badfilter",
                "||popunder.example.org^\$popup"
            )
        )

        // $domain=include
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://scoped-ad.example.net/banner.js",
                pageUrl = "https://m.alpha.example.com/home",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://scoped-ad.example.net/banner.js",
                pageUrl = "https://beta.example.com/home",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // $domain=~exclude
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://negated-ad.example.net/ping.js",
                pageUrl = "https://trusted.example.com/home",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://negated-ad.example.net/ping.js",
                pageUrl = "https://untrusted.example.com/home",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // $third-party
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://news.example.com/assets/cdn-tracker-path/ping.js",
                pageUrl = "https://news.example.com/page",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://metrics.other.net/cdn-tracker-path/ping.js",
                pageUrl = "https://news.example.com/page",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // $badfilter cancels matching block rule
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://cancelled-ad.example.com/script.js",
                pageUrl = "https://news.example.com/page",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // $popup blocks top-level popup/redirect without breaking regular subresources
        assertFalse(
            customEngine.shouldBlockRequest(
                requestUrl = "https://popunder.example.org/offer",
                pageUrl = "https://news.example.com/page",
                adBlockEnabled = true,
                isSiteShieldEnabled = true,
                isPopupOrRedirect = false
            )
        )
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://popunder.example.org/offer",
                pageUrl = "https://news.example.com/page",
                adBlockEnabled = true,
                isSiteShieldEnabled = true,
                isPopupOrRedirect = true
            )
        )
    }

    @Test
    fun `generichide hides only generic cosmetic rules without allowing network ads`() {
        val customEngine = AdBlockEngine(
            listOf(
                "||doubleclick.net^",
                "@@||publisher.example.com^\$generichide",
                "##.generic-banner",
                "publisher.example.com##.site-specific-ad"
            )
        )

        // Network blocking still active on publisher.example.com
        assertTrue(
            customEngine.shouldBlockRequest(
                requestUrl = "https://doubleclick.net/ad.js",
                pageUrl = "https://publisher.example.com/article",
                adBlockEnabled = true,
                isSiteShieldEnabled = true
            )
        )

        // Generic cosmetic selector omitted on publisher.example.com, site-specific retained
        val publisherScript = customEngine.getCosmeticCssSelectorScript("https://publisher.example.com/article")
        assertFalse(publisherScript.contains(".generic-banner"))
        assertTrue(publisherScript.contains(".site-specific-ad"))

        // Other sites still get generic cosmetic selector
        val normalScript = customEngine.getCosmeticCssSelectorScript("https://other.example.com/article")
        assertTrue(normalScript.contains(".generic-banner"))
        assertFalse(normalScript.contains(".site-specific-ad"))

        // Removal script cleanly clears style tag
        val removeScript = customEngine.getRemoveCosmeticCssScript()
        assertTrue(removeScript.contains("vidflow-adblock-cosmetic"))
        assertTrue(removeScript.contains("__vidflowCosmeticDisabled = true"))
    }

    @Test
    fun `shield config snapshot matches subdomains consistently and honors global toggle`() {
        val snapshot = ShieldConfigSnapshot(
            adBlockingEnabled = true,
            popupBlockingEnabled = true,
            disabledShieldDomains = setOf("example.com")
        )
        assertFalse(snapshot.isShieldEnabledForUrl("https://m.example.com/watch"))
        assertFalse(snapshot.isEffectiveAdBlockEnabled("https://www.example.com/watch"))
        assertTrue(snapshot.isEffectiveAdBlockEnabled("https://other.org/watch"))

        val globallyDisabled = ShieldConfigSnapshot(
            adBlockingEnabled = false,
            popupBlockingEnabled = true,
            disabledShieldDomains = emptySet()
        )
        assertTrue(globallyDisabled.isShieldEnabledForUrl("https://other.org/watch"))
        assertFalse(globallyDisabled.isEffectiveAdBlockEnabled("https://other.org/watch"))
    }
}
