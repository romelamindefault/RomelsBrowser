package com.obsidian.tvbrowser.browser

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockSurrogates
import com.obsidian.tvbrowser.adblock.ScriptletEngine
import com.obsidian.tvbrowser.adblock.SurrogateType
import com.obsidian.tvbrowser.media.DetectedMedia
import com.obsidian.tvbrowser.media.MediaStreamDetector
import com.obsidian.tvbrowser.media.PageMediaRegistry
import com.obsidian.tvbrowser.model.BrowserViewMode
import java.io.ByteArrayInputStream

class BrowserWebViewClient(
    private val adblockEngine: AdblockEngine,
    private val mediaRegistry: PageMediaRegistry,
    private val getUserAgent: () -> String,
    private val getViewMode: () -> BrowserViewMode,
    private val isAdblockEnabled: () -> Boolean,
    private val isScriptletsEnabled: () -> Boolean,
    private val isWebpageBoostEnabled: () -> Boolean,
    private val isBuiltInPlayerEnabled: () -> Boolean,
    private val isAutoCatchEnabled: () -> Boolean,
    private val onPageStartedCallback: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onPageFinishedCallback: (url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onUrlUpdatedCallback: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onStreamsUpdated: (List<DetectedMedia>) -> Unit
) : WebViewClient() {

    @Volatile
    var currentPageHost: String? = null

    @Volatile
    var currentPageUrl: String? = null

    @Volatile
    var currentPageTitle: String? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        return !(url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("about:", ignoreCase = true))
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val url = request?.url?.toString() ?: return null
        val isMainFrame = request.isForMainFrame
        if (isMainFrame) {
            currentPageHost = UrlUtils.extractHost(url)
            currentPageUrl = url
        }
        val decision = adblockEngine.evaluateRequest(
            url = url,
            pageHost = currentPageHost,
            isMainFrame = isMainFrame,
            adblockEnabled = isAdblockEnabled()
        )
        if (decision.blocked) {
            return AdblockSurrogates.toWebResourceResponse(
                decision.surrogate ?: SurrogateType.EMPTY_TEXT
            )
        }

        if (!isMainFrame && isBuiltInPlayerEnabled()) {
            val detected = MediaStreamDetector.detectFromUrl(
                url = url,
                pageUrl = currentPageUrl,
                pageTitle = currentPageTitle,
                userAgent = getUserAgent()
            )
            if (detected != null) {
                val updated = mediaRegistry.record(detected)
                mainHandler.post { onStreamsUpdated(updated) }
            }
        }

        return super.shouldInterceptRequest(view, request)
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        val safeUrl = url ?: return
        currentPageHost = UrlUtils.extractHost(safeUrl)
        currentPageUrl = safeUrl
        currentPageTitle = null
        adblockEngine.resetPageBlockedCount()
        mediaRegistry.clear()
        onStreamsUpdated(emptyList())
        onPageStartedCallback(
            safeUrl,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
        injectViewMode(view)
        if (isWebpageBoostEnabled()) {
            view?.evaluateJavascript(WebViewScripts.buildSpeedBoostScript(true), null)
        }
        injectScriptlets(view, currentPageHost)
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        val safeUrl = url ?: return
        currentPageHost = UrlUtils.extractHost(safeUrl)
        currentPageUrl = safeUrl
        injectViewMode(view)
        injectScriptlets(view, currentPageHost)
        onUrlUpdatedCallback(
            safeUrl,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        val safeUrl = url ?: ""
        val host = UrlUtils.extractHost(safeUrl)
        currentPageHost = host
        currentPageUrl = safeUrl
        currentPageTitle = view?.title

        if (view != null) {
            injectViewMode(view)
            injectScriptlets(view, host)
            view.evaluateJavascript(
                WebViewScripts.buildSpeedBoostScript(isWebpageBoostEnabled()),
                null
            )
            val cosmeticCss = if (isAdblockEnabled()) {
                adblockEngine.getCosmeticCss(host)
            } else {
                ""
            }
            view.evaluateJavascript(
                WebViewScripts.buildCosmeticCssScript(cosmeticCss),
                null
            )
            view.evaluateJavascript(
                WebViewScripts.buildSetAutoCatchScript(isAutoCatchEnabled()),
                null
            )
            view.evaluateJavascript(
                WebViewScripts.buildSetAdblockEnabledScript(isAdblockEnabled()),
                null
            )
            if (isBuiltInPlayerEnabled()) {
                view.evaluateJavascript(WebViewScripts.MEDIA_CATCHER_SCRIPT, null)
            }
            view.evaluateJavascript(WebViewScripts.AD_SKIP_HELPER_SCRIPT, null)
        }

        onPageFinishedCallback(
            safeUrl,
            view?.title,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
    }

    private fun injectViewMode(view: WebView?) {
        view?.evaluateJavascript(WebViewScripts.buildViewModeScript(getViewMode()), null)
    }

    private fun injectScriptlets(view: WebView?, host: String?) {
        if (view == null || !isAdblockEnabled() || !isScriptletsEnabled()) return
        val rules = adblockEngine.getScriptletsForHost(host)
        val bundle = ScriptletEngine.buildScriptletBundle(host, rules)
        view.evaluateJavascript(bundle, null)
    }
}
