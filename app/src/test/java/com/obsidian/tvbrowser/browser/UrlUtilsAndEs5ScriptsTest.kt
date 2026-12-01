package com.obsidian.tvbrowser.browser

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
            WebViewScripts.buildSetAutoCatchScript(true),
            WebViewScripts.buildSetAutoCatchScript(false),
            WebViewScripts.PAUSE_PAGE_MEDIA_SCRIPT,
            WebViewScripts.buildWebFullscreenControlScript("togglePlay"),
            WebViewScripts.MEDIA_CATCHER_SCRIPT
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
    }
}
