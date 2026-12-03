package com.obsidian.tvbrowser.browser

import com.obsidian.tvbrowser.adblock.AdblockSurrogates
import com.obsidian.tvbrowser.adblock.ScriptletEngine
import com.obsidian.tvbrowser.adblock.ScriptletRule
import com.obsidian.tvbrowser.adblock.SurrogateType
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.model.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsAndEs5ScriptsTest {

    @Test
    fun resolveInputToUrl_detectsUrlsVsSearchQueries() {
        assertEquals(
            "https://example.com/path",
            UrlUtils.resolveInputToUrl("https://example.com/path", SearchEngine.DUCKDUCKGO)
        )
        assertEquals(
            "https://news.ycombinator.com",
            UrlUtils.resolveInputToUrl("news.ycombinator.com", SearchEngine.DUCKDUCKGO)
        )
        assertEquals(
            "http://192.168.1.10:8080/ui",
            UrlUtils.resolveInputToUrl("192.168.1.10:8080/ui", SearchEngine.DUCKDUCKGO)
        )
        assertEquals(
            "http://localhost:3000",
            UrlUtils.resolveInputToUrl("localhost:3000", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://duckduckgo.com/?q=android+tv+browser",
            UrlUtils.resolveInputToUrl("android tv browser", SearchEngine.DUCKDUCKGO)
        )
        assertEquals(
            "https://www.google.com/search?q=fire+tv",
            UrlUtils.resolveInputToUrl("fire tv", SearchEngine.GOOGLE)
        )
    }

    @Test
    fun extractHost_andNormalizeForFavorite_handleEdgeCases() {
        assertEquals("sub.example.com", UrlUtils.extractHost("https://SUB.Example.com:8443/a/b?c=1"))
        assertNull(UrlUtils.extractHost("about:blank"))
        assertNull(UrlUtils.extractHost("data:text/html,hello"))

        assertEquals("https://example.com", UrlUtils.normalizeForFavorite("example.com/"))
        assertEquals("https://example.com/watch?v=1", UrlUtils.normalizeForFavorite("https://example.com/watch?v=1"))
    }

    @Test
    fun injectedScripts_useStrictEs5Only() {
        val scripts = listOf(
            WebViewScripts.buildSpeedBoostScript(true),
            WebViewScripts.buildSpeedBoostScript(false),
            WebViewScripts.buildCosmeticCssScript(".ad-banner,.promo{display:none!important;}"),
            WebViewScripts.buildCosmeticCssScript(""),
            WebViewScripts.INPUT_FOCUS_CHECK_SCRIPT,
            WebViewScripts.buildCanScrollUpAtPointScript(0.5f, 0.2f),
            WebViewScripts.buildSetAdblockEnabledScript(true),
            WebViewScripts.buildSetAdblockEnabledScript(false),
            WebViewScripts.AD_SKIP_HELPER_SCRIPT,
            WebViewScripts.buildViewModeScript(BrowserViewMode.DESKTOP),
            WebViewScripts.buildViewModeScript(BrowserViewMode.MOBILE),
            WebViewScripts.buildViewModeScript(BrowserViewMode.TV),
            WebViewScripts.YOUTUBE_4K_HINT_SCRIPT,
            YouTubeTvMode.TIZENTUBE_SCRIPT,
            WebViewScripts.ANANT_MEDIA_INSPECTOR_SCRIPT,
            WebViewScripts.PAUSE_ALL_MEDIA_SCRIPT,
            WebViewScripts.TRIGGER_SCAN_CONTROLS_SCRIPT,
            WebViewScripts.buildClickServerScript("sv_1"),
            WebViewScripts.buildClickEpisodeScript("next"),
            WebViewScripts.buildAnantDocumentStartScript(BrowserViewMode.DESKTOP),
            ScriptletEngine.buildDocumentStartScript(true, true, BrowserViewMode.DESKTOP)
        )

        for (js in scripts) {
            assertFalse("Found ES6 'const ' in: $js", js.contains("const "))
            assertFalse("Found ES6 'let ' in: $js", js.contains("let "))
            assertFalse("Found ES6 arrow '=>' in: $js", js.contains("=>"))
            assertFalse("Found ES6 template backtick in: $js", js.contains("`"))
            assertFalse("Found ES2020 optional chaining '?.' in: $js", js.contains("?."))
            assertFalse("Found ES2020 nullish coalescing '??' in: $js", js.contains("??"))
            assertTrue("Expected IIFE wrapper in: $js", js.contains("(function(){"))
        }

        val docStartNoAdblock = ScriptletEngine.buildDocumentStartScript(false, false, BrowserViewMode.DESKTOP)
        assertFalse(docStartNoAdblock.contains("__romelsVideoTouchInstalled"))
        assertFalse(docStartNoAdblock.contains("isTypeSupported"))
    }

    @Test
    fun scriptletBundles_useStrictEs5AndTargetAdsOnly() {
        val customRules = listOf(
            ScriptletRule("json-prune", listOf("adConfig items.[].ad", "streamingData")),
            ScriptletRule("set-constant", listOf("canRunAds", "true")),
            ScriptletRule("abort-on-property-read", listOf("adblockDetected")),
            ScriptletRule("prevent-window-open", listOf("popunder")),
            ScriptletRule("no-fetch-if", listOf("ad_break")),
            ScriptletRule("no-xhr-if", listOf("vast")),
            ScriptletRule("no-setTimeout-if", listOf("adCheck", "250")),
            ScriptletRule("abort-current-inline-script", listOf("adInit", "promo"))
        )

        val ytBundle = ScriptletEngine.buildScriptletBundle("www.youtube.com", customRules)
        val genericBundle = ScriptletEngine.buildScriptletBundle("video.example.org", customRules)
        val docStartScript = ScriptletEngine.buildDocumentStartScript(
            adblockEnabled = true,
            scriptletsEnabled = true,
            viewMode = BrowserViewMode.DESKTOP
        )
        val imaSurrogate = String(SurrogateType.IMA3_SURROGATE.body, Charsets.UTF_8)

        for (js in listOf(ytBundle, genericBundle, docStartScript, imaSurrogate)) {
            assertFalse("Found ES6 'const ' in scriptlet", js.contains("const "))
            assertFalse("Found ES6 'let ' in scriptlet", js.contains("let "))
            assertFalse("Found ES6 arrow '=>' in scriptlet", js.contains("=>"))
            assertFalse("Found ES6 template backtick in scriptlet", js.contains("`"))
            assertFalse("Found ES2020 '?.' in scriptlet", js.contains("?."))
            assertFalse("Found ES2020 '??' in scriptlet", js.contains("??"))
            assertTrue(js.startsWith("(function(){"))
        }

        assertTrue(docStartScript.contains("Win32"))
        assertTrue(docStartScript.contains("adPlacements"))
        assertTrue(imaSurrogate.contains("ALL_ADS_COMPLETED"))
        assertEquals(
            SurrogateType.IMA3_SURROGATE,
            AdblockSurrogates.resolveForBlockedUrl("https://imasdk.googleapis.com/js/sdkloader/ima3.js")
        )
        assertTrue(genericBundle.contains("ad_break"))
        assertTrue(genericBundle.contains("adCheck"))
        assertTrue(genericBundle.contains("adInit"))
        assertTrue(ytBundle.contains("adPlacements"))
        assertTrue(ytBundle.contains("playerAds"))
        assertTrue(ytBundle.contains("ytInitialPlayerResponse"))
        assertFalse(ytBundle.contains("adInit"))
        assertFalse(ytBundle.contains("adblockDetected"))
        assertFalse(ytBundle.contains("delete node.streamingData"))
        assertFalse(genericBundle.contains("ytInitialPlayerResponse"))

        val safeYt = ScriptletEngine.buildScriptletBundle(
            "www.youtube.com",
            listOf(
                ScriptletRule("abort-current-inline-script", listOf("ytInitialData")),
                ScriptletRule("json-prune", listOf("adPlacements"))
            )
        )
        assertFalse(safeYt.contains("ReferenceError"))
    }

    @Test
    fun adaptUrlForViewMode_rewritesMobileAndTvUrlsAppropriately() {
        assertEquals(
            "https://www.youtube.com/watch?v=123",
            UrlUtils.adaptUrlForViewMode("https://m.youtube.com/watch?v=123", BrowserViewMode.DESKTOP)
        )
        assertEquals(
            "https://www.youtube.com/",
            UrlUtils.adaptUrlForViewMode("https://www.youtube.com/tv#/watch?v=123", BrowserViewMode.DESKTOP)
        )
        assertEquals(
            "https://example.com/news",
            UrlUtils.adaptUrlForViewMode("https://mobile.example.com/news", BrowserViewMode.DESKTOP)
        )
        assertEquals(
            "https://m.youtube.com/",
            UrlUtils.adaptUrlForViewMode("https://www.youtube.com/tv", BrowserViewMode.MOBILE)
        )
        assertEquals(
            "https://example.com/video",
            UrlUtils.adaptUrlForViewMode("https://example.com/video", BrowserViewMode.TV)
        )

        assertEquals(BrowserViewMode.MOBILE, BrowserViewMode.DESKTOP.next())
        assertEquals(BrowserViewMode.TV, BrowserViewMode.MOBILE.next())
        assertEquals(BrowserViewMode.DESKTOP, BrowserViewMode.TV.next())

        assertTrue(WebViewScripts.buildViewModeScript(BrowserViewMode.DESKTOP).contains("Win32"))
        assertTrue(WebViewScripts.buildViewModeScript(BrowserViewMode.MOBILE).contains("Pixel 8"))
        assertTrue(WebViewScripts.buildViewModeScript(BrowserViewMode.TV).contains("Android TV"))
    }

    @Test
    fun youTubeTvMode_rewritesAllYouTubeUrlsAndIgnoresOtherSites() {
        assertTrue(YouTubeTvMode.isYouTubeUrl("https://www.youtube.com/"))
        assertTrue(YouTubeTvMode.isYouTubeUrl("https://m.youtube.com/watch?v=LXb3EKWsInQ"))
        assertTrue(YouTubeTvMode.isYouTubeUrl("https://youtu.be/LXb3EKWsInQ"))
        assertFalse(YouTubeTvMode.isYouTubeUrl("https://vimeo.com/123456"))

        assertEquals(
            "https://www.youtube.com/tv",
            YouTubeTvMode.toYouTubeTvUrl("https://www.youtube.com/")
        )
        assertEquals(
            "https://www.youtube.com/tv#/watch?v=LXb3EKWsInQ",
            YouTubeTvMode.toYouTubeTvUrl("https://www.youtube.com/watch?v=LXb3EKWsInQ&t=5")
        )
        assertEquals(
            "https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ",
            YouTubeTvMode.toYouTubeTvUrl("https://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/tv#/watch?v=dQw4w9WgXcQ",
            YouTubeTvMode.toYouTubeTvUrl("https://www.youtube.com/shorts/dQw4w9WgXcQ")
        )
        assertEquals(
            "https://www.youtube.com/tv#/search?q=4k+hdr",
            YouTubeTvMode.toYouTubeTvUrl("https://www.youtube.com/results?search_query=4k+hdr")
        )
        assertEquals(
            "https://example.org/watch?v=123",
            YouTubeTvMode.toYouTubeTvUrl("https://example.org/watch?v=123")
        )
    }
}
