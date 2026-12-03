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
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.player.DetectedStream
import com.obsidian.tvbrowser.player.ExternalSubtitleTrack
import com.obsidian.tvbrowser.player.StreamUrlClassifier

/**
 * Unified WebViewClient providing:
 * 1. Synchronous Brave + uBlock + Custom ad/tracker/VAST blocking in [shouldInterceptRequest].
 * 2. AnantPlay-style cross-frame stream & subtitle URL interception with exact request headers + cookies.
 * 3. Strict-ES5 YouTube 4K hints, scriptlet injection, cosmetic CSS, and DOM media option scanning.
 */
class AnantWebViewClient(
    private val adblockEngine: AdblockEngine,
    private val getViewMode: () -> BrowserViewMode,
    private val isAdblockEnabled: () -> Boolean,
    private val isUblockEnabled: () -> Boolean,
    private val isWebpageBoostEnabled: () -> Boolean,
    private val isTabActive: () -> Boolean,
    private val onPageStartedCallback: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onPageFinishedCallback: (url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onUrlUpdatedCallback: (url: String, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
    private val onStreamDetected: (DetectedStream) -> Unit,
    private val onSubtitleDetected: (ExternalSubtitleTrack) -> Unit
) : WebViewClient() {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var currentPageHost: String? = null

    @Volatile
    var currentPageUrl: String? = null

    @Volatile
    var currentPageTitle: String? = null

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val url = request?.url?.toString() ?: return false
        val isHttp = url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("about:", ignoreCase = true)
        if (!isHttp) {
            return true
        }
        if (request.isForMainFrame && YouTubeTvMode.isYouTubeUrl(url)) {
            val rewritten = YouTubeTvMode.toYouTubeTvUrl(url)
            if (rewritten != url && view != null) {
                view.settings.userAgentString = YouTubeTvMode.COBALT_TV_USER_AGENT
                view.loadUrl(rewritten)
                return true
            }
            if (view != null && view.settings.userAgentString != YouTubeTvMode.COBALT_TV_USER_AGENT) {
                view.settings.userAgentString = YouTubeTvMode.COBALT_TV_USER_AGENT
            }
        }
        if (isAdblockEnabled()) {
            val reqHost = UrlUtils.extractHost(url)
            val pageHost = currentPageHost
            if (reqHost != null && reqHost != pageHost) {
                val decision = adblockEngine.evaluateRequest(
                    url = url,
                    pageHost = pageHost,
                    isMainFrame = false,
                    adblockEnabled = true
                )
                if (decision.blocked) {
                    return true
                }
            }
        }
        return false
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val req = request ?: return null
        val url = req.url?.toString() ?: return null
        val isMainFrame = req.isForMainFrame
        if (isMainFrame) {
            currentPageHost = UrlUtils.extractHost(url)
            currentPageUrl = url
        }

        val adblockOn = isAdblockEnabled()
        val pageHost = currentPageHost
        val decision = adblockEngine.evaluateRequest(
            url = url,
            pageHost = pageHost,
            isMainFrame = isMainFrame,
            adblockEnabled = adblockOn
        )
        if (decision.blocked) {
            return AdblockSurrogates.toWebResourceResponse(
                decision.surrogate ?: SurrogateType.EMPTY_TEXT
            )
        }

        // Sniff media & subtitle URLs across top frame and embedded iframes (YouTube excluded cleanly)
        if (!isMainFrame &&
            isTabActive() &&
            !ScriptletEngine.isYouTubeHost(pageHost)
        ) {
            val streamCls = StreamUrlClassifier.classify(url)
            if (streamCls != null) {
                val pageUrl = currentPageUrl.orEmpty()
                val title = currentPageTitle.orEmpty()
                val headers = WebMediaBridge.buildPlaybackHeaders(
                    mediaUrl = url,
                    pageUrl = pageUrl,
                    userAgent = getViewMode().userAgent,
                    interceptedHeaders = req.requestHeaders
                )
                mainHandler.post {
                    if (isTabActive()) {
                        onStreamDetected(
                            DetectedStream(
                                url = url,
                                mimeType = streamCls.mimeType,
                                headers = headers,
                                pageUrl = pageUrl,
                                title = title
                            )
                        )
                    }
                }
            } else {
                val subCls = StreamUrlClassifier.classifySubtitle(url)
                if (subCls != null) {
                    val pageUrl = currentPageUrl.orEmpty()
                    val headers = WebMediaBridge.buildPlaybackHeaders(
                        mediaUrl = url,
                        pageUrl = pageUrl,
                        userAgent = getViewMode().userAgent,
                        interceptedHeaders = req.requestHeaders
                    )
                    mainHandler.post {
                        if (isTabActive()) {
                            onSubtitleDetected(
                                ExternalSubtitleTrack(
                                    url = url,
                                    label = subCls.inferredLabel,
                                    language = subCls.inferredLang,
                                    mimeType = subCls.mimeType,
                                    headers = headers
                                )
                            )
                        }
                    }
                }
            }
        }

        return super.shouldInterceptRequest(view, req)
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        val safeUrl = url ?: return
        currentPageHost = UrlUtils.extractHost(safeUrl)
        currentPageUrl = safeUrl
        currentPageTitle = null
        adblockEngine.resetPageBlockedCount()
        onPageStartedCallback(
            safeUrl,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
        injectEarlyPageScripts(view, currentPageHost)
    }

    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
        super.doUpdateVisitedHistory(view, url, isReload)
        val safeUrl = url ?: return
        currentPageHost = UrlUtils.extractHost(safeUrl)
        currentPageUrl = safeUrl
        injectEarlyPageScripts(view, currentPageHost)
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
            injectEarlyPageScripts(view, host)
            applyDynamicPageConfig(view, host)
            mainHandler.postDelayed({
                if (isTabActive()) {
                    view.evaluateJavascript(WebViewScripts.TRIGGER_SCAN_CONTROLS_SCRIPT, null)
                }
            }, 900L)
            mainHandler.postDelayed({
                if (isTabActive()) {
                    view.evaluateJavascript(WebViewScripts.TRIGGER_SCAN_CONTROLS_SCRIPT, null)
                }
            }, 2800L)
        }

        onPageFinishedCallback(
            safeUrl,
            view?.title,
            view?.canGoBack() == true,
            view?.canGoForward() == true
        )
    }

    fun applyDynamicPageConfig(view: WebView?, host: String?) {
        if (view == null) return
        val adblockOn = isAdblockEnabled()
        val ublockOn = isUblockEnabled()
        if (ScriptletEngine.isYouTubeHost(host)) {
            view.evaluateJavascript(
                WebViewScripts.buildSetAdblockEnabledScript(adblockOn && ublockOn),
                null
            )
            return
        }
        view.evaluateJavascript(
            WebViewScripts.buildSpeedBoostScript(isWebpageBoostEnabled()),
            null
        )
        val cosmeticCss = if (adblockOn) {
            adblockEngine.getCosmeticCss(host)
        } else {
            ""
        }
        view.evaluateJavascript(
            WebViewScripts.buildCosmeticCssScript(cosmeticCss),
            null
        )
        view.evaluateJavascript(
            WebViewScripts.buildSetAdblockEnabledScript(adblockOn && ublockOn),
            null
        )
        if (adblockOn && ublockOn) {
            view.evaluateJavascript(WebViewScripts.AD_SKIP_HELPER_SCRIPT, null)
        }
    }

    private fun injectEarlyPageScripts(view: WebView?, host: String?) {
        if (view == null) return
        if (ScriptletEngine.isYouTubeHost(host)) {
            view.evaluateJavascript(YouTubeTvMode.TIZENTUBE_SCRIPT, null)
            view.evaluateJavascript(
                WebViewScripts.buildSetAdblockEnabledScript(isAdblockEnabled() && isUblockEnabled()),
                null
            )
            return
        }
        view.evaluateJavascript(WebViewScripts.buildViewModeScript(getViewMode()), null)
        view.evaluateJavascript(WebViewScripts.ANANT_MEDIA_INSPECTOR_SCRIPT, null)
        if (isWebpageBoostEnabled()) {
            view.evaluateJavascript(WebViewScripts.buildSpeedBoostScript(true), null)
        }
        if (isAdblockEnabled() && isUblockEnabled()) {
            val rules = adblockEngine.getScriptletsForHost(host)
            val bundle = ScriptletEngine.buildScriptletBundle(host, rules)
            view.evaluateJavascript(bundle, null)
        }
    }
}
