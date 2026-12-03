package com.obsidian.tvbrowser.player

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import com.obsidian.tvbrowser.adblock.ScriptletEngine
import com.obsidian.tvbrowser.browser.UrlUtils

/**
 * Exact `@JavascriptInterface` (`"AnantPlay"`) expected by `assets/anant_frame.js` across
 * top-level pages and nested cross-origin iframes.
 */
class AnantPlayBridge(
    private val isTabActive: () -> Boolean,
    private val getCurrentPageUrl: () -> String,
    private val sniffer: AnantSniffer,
    private val onServersReceived: (json: String, gen: Int) -> Unit,
    private val onScanDone: () -> Unit,
    private val onOpenNative: () -> Unit,
    private val onClickedHref: (String) -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun servers(json: String?, gen: Int) {
        if (!isTabActive() || json.isNullOrBlank()) return
        mainHandler.post {
            if (isTabActive()) {
                onServersReceived(json, gen)
            }
        }
    }

    @JavascriptInterface
    fun subtitle(url: String?, label: String?, page: String?) {
        if (!isTabActive() || url.isNullOrBlank()) return
        if (url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
        ) {
            sniffer.subtitle(url, label.orEmpty())
        }
    }

    @JavascriptInterface
    fun stream(url: String?, dash: Boolean, referer: String?, origin: String?) {
        if (!isTabActive() || url.isNullOrBlank()) return
        val pageHost = UrlUtils.extractHost(getCurrentPageUrl())
        if (ScriptletEngine.isYouTubeHost(pageHost)) return
        val headers = HashMap<String, String>()
        if (!referer.isNullOrBlank()) headers["Referer"] = referer
        if (!origin.isNullOrBlank()) headers["Origin"] = origin
        sniffer.manifest(url, dash, headers)
    }

    @JavascriptInterface
    fun scanDone() {
        if (!isTabActive()) return
        mainHandler.postDelayed({
            if (isTabActive()) {
                onScanDone()
            }
        }, 250L)
    }

    @JavascriptInterface
    fun episodeFound() {
        // Episode selection acknowledgement from anant_frame.js
    }

    @JavascriptInterface
    fun openNative() {
        if (!isTabActive()) return
        mainHandler.post {
            if (isTabActive()) {
                onOpenNative()
            }
        }
    }

    @JavascriptInterface
    fun poster(src: String?) {
        // Handled cleanly as no-op in browser mode
    }

    @JavascriptInterface
    fun videoPlaying() {
        // Active video heartbeat from anant_frame.js
    }

    @JavascriptInterface
    fun cleanVideo(): Boolean = true

    @JavascriptInterface
    fun pointer(): Boolean = true

    @JavascriptInterface
    fun clicked(href: String?) {
        if (!isTabActive() || href.isNullOrBlank()) return
        mainHandler.post {
            if (isTabActive()) {
                onClickedHref(href)
            }
        }
    }
}
