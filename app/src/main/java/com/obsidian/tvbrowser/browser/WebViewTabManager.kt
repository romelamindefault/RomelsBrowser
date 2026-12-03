package com.obsidian.tvbrowser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.player.DetectedStream
import com.obsidian.tvbrowser.player.ExternalQualitySource
import com.obsidian.tvbrowser.player.ExternalSubtitleTrack
import com.obsidian.tvbrowser.player.WebPageMediaOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class BrowserTabState(
    val id: String,
    val url: String = "",
    val title: String = "New Tab",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 100,
    val isFullscreen: Boolean = false,
    val isYouTubeTv: Boolean = false
)

/**
 * Manages live Chromium [WebView] tabs (up to [MAX_TABS]) with AnantPlay-style cross-frame
 * stream interception, Widevine DRM, desktop/mobile/TV user-agents, and fullscreen hosting.
 */
class WebViewTabManager(
    private val context: Context,
    private val fullscreenContainer: FrameLayout,
    private val adblockEngine: AdblockEngine,
    private val getViewMode: () -> BrowserViewMode,
    private val getAdblockEnabled: () -> Boolean,
    private val getUblockEnabled: () -> Boolean,
    private val getWebpageBoostEnabled: () -> Boolean,
    private val onActiveWebViewChanged: (WebView?) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit,
    private val getOnInterceptCursorClick: () -> ((Float, Float) -> Boolean)?,
    private val getOnFullscreenUserActivity: () -> (() -> Unit)?,
    private val onStreamDetected: (DetectedStream) -> Unit,
    private val onSubtitleDetected: (ExternalSubtitleTrack) -> Unit,
    private val onQualitySourcesDetected: (List<ExternalQualitySource>) -> Unit,
    private val onPageOptionsDetected: (WebPageMediaOptions) -> Unit
) {

    private data class TabEntry(
        val id: String,
        val webView: WebView,
        val webViewClient: AnantWebViewClient,
        val webChromeClient: BrowserWebChromeClient,
        var docStartScriptHandler: ScriptHandler?,
        var state: BrowserTabState
    )

    private val entries = mutableListOf<TabEntry>()

    private val _tabs = MutableStateFlow<List<BrowserTabState>>(emptyList())
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    fun getActiveWebView(): WebView? =
        entries.firstOrNull { it.id == _activeTabId.value }?.webView

    fun getActiveTabState(): BrowserTabState? =
        entries.firstOrNull { it.id == _activeTabId.value }?.state

    fun openOrNavigateActiveTab(url: String, viewMode: BrowserViewMode = getViewMode()): WebView {
        val isYt = YouTubeTvMode.isYouTubeUrl(url)
        val targetUrl = if (isYt) YouTubeTvMode.toYouTubeTvUrl(url) else url
        val current = entries.firstOrNull { it.id == _activeTabId.value }
        if (current != null) {
            applySettingsToWebView(current, viewMode, isYt)
            activateEntry(current)
            if (current.state.isLoading) {
                runCatching { current.webView.stopLoading() }
            }
            updateTab(current.id) { it.copy(isYouTubeTv = isYt) }
            current.webView.loadUrl(targetUrl)
            return current.webView
        }
        return openNewTab(targetUrl, viewMode)
    }

    fun openNewTab(url: String?, viewMode: BrowserViewMode = getViewMode()): WebView {
        val isYt = YouTubeTvMode.isYouTubeUrl(url)
        val targetUrl = if (!url.isNullOrBlank() && isYt) YouTubeTvMode.toYouTubeTvUrl(url) else url
        val entry = createEntry(viewMode)
        applySettingsToWebView(entry, viewMode, isYt)
        updateTab(entry.id) { it.copy(isYouTubeTv = isYt) }
        activateEntry(entry)
        if (!targetUrl.isNullOrBlank()) {
            entry.webView.loadUrl(targetUrl)
        }
        return entry.webView
    }

    fun selectTab(tabId: String): WebView? {
        val entry = entries.firstOrNull { it.id == tabId } ?: return null
        activateEntry(entry)
        return entry.webView
    }

    fun closeTab(tabId: String): WebView? {
        val idx = entries.indexOfFirst { it.id == tabId }
        if (idx < 0) return getActiveWebView()

        val removing = entries.removeAt(idx)
        val wasActive = removing.id == _activeTabId.value
        val wasFullscreen = removing.state.isFullscreen
        destroyEntry(removing)

        if (entries.isEmpty()) {
            _activeTabId.value = null
            publishTabs()
            if (wasFullscreen) {
                onFullscreenChanged(false)
            }
            onActiveWebViewChanged(null)
            return null
        }

        if (wasActive) {
            val next = entries[idx.coerceAtMost(entries.lastIndex)]
            activateEntry(next)
            return next.webView
        }

        publishTabs()
        return getActiveWebView()
    }

    fun applyViewModeToAll(viewMode: BrowserViewMode, reloadActive: Boolean) {
        val activeId = _activeTabId.value
        for (entry in entries) {
            applySettingsToWebView(entry, viewMode)
            if (reloadActive && entry.id == activeId) {
                entry.webView.reload()
            }
        }
    }

    fun applyLiveSettingsToAll() {
        for (entry in entries) {
            val host = entry.webViewClient.currentPageHost
            entry.webViewClient.applyDynamicPageConfig(entry.webView, host)
        }
    }

    fun setActiveTabPaused(paused: Boolean) {
        val active = getActiveWebView() ?: return
        if (paused) {
            runCatching { active.onPause() }
        } else {
            runCatching { active.onResume() }
        }
    }

    fun pauseActiveMedia() {
        getActiveWebView()?.evaluateJavascript(WebViewScripts.PAUSE_ALL_MEDIA_SCRIPT, null)
    }

    fun scanActivePageControls() {
        getActiveWebView()?.evaluateJavascript(WebViewScripts.TRIGGER_SCAN_CONTROLS_SCRIPT, null)
    }

    fun clickActiveServer(serverId: String) {
        getActiveWebView()?.evaluateJavascript(WebViewScripts.buildClickServerScript(serverId), null)
    }

    fun clickActiveEpisode(direction: String) {
        getActiveWebView()?.evaluateJavascript(WebViewScripts.buildClickEpisodeScript(direction), null)
    }

    fun exitVideoFullscreen() {
        val activeEntry = entries.firstOrNull { it.id == _activeTabId.value }
        activeEntry?.webChromeClient?.onHideCustomView()
    }

    fun handleFullscreenKeyEvent(event: KeyEvent): Boolean {
        val activeEntry = entries.firstOrNull { it.id == _activeTabId.value } ?: return false
        return activeEntry.webChromeClient.handleFullscreenKeyEvent(event)
    }

    fun clearBrowsingData() {
        for (entry in entries) {
            runCatching {
                entry.webView.clearCache(true)
                entry.webView.clearHistory()
                entry.webView.clearFormData()
            }
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
    }

    fun closeAllTabs() {
        val copy = entries.toList()
        entries.clear()
        _activeTabId.value = null
        for (entry in copy) {
            destroyEntry(entry)
        }
        publishTabs()
        onFullscreenChanged(false)
        onActiveWebViewChanged(null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createEntry(viewMode: BrowserViewMode): TabEntry {
        while (entries.size >= MAX_TABS) {
            val oldest = entries.firstOrNull { it.id != _activeTabId.value } ?: entries.first()
            entries.remove(oldest)
            destroyEntry(oldest)
        }

        val id = UUID.randomUUID().toString()
        val webView = WebView(context).apply {
            setBackgroundColor(Color.parseColor("#090A0D"))
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            isFocusable = true
            isFocusableInTouchMode = true
        }

        configureWebViewSettings(webView, viewMode)
        val docStartHandler = installDocumentStartScript(webView, viewMode)

        val bridge = WebMediaBridge(
            isTabActive = { _activeTabId.value == id },
            getCurrentPageUrl = { entries.firstOrNull { it.id == id }?.state?.url.orEmpty() },
            getCurrentPageTitle = { entries.firstOrNull { it.id == id }?.state?.title.orEmpty() },
            getViewMode = getViewMode,
            onStreamDetected = onStreamDetected,
            onSubtitleDetected = onSubtitleDetected,
            onQualitySourcesDetected = onQualitySourcesDetected,
            onPageOptionsDetected = onPageOptionsDetected
        )
        webView.addJavascriptInterface(bridge, "__romelsBridge")

        val wvClient = AnantWebViewClient(
            adblockEngine = adblockEngine,
            getViewMode = getViewMode,
            isAdblockEnabled = getAdblockEnabled,
            isUblockEnabled = getUblockEnabled,
            isWebpageBoostEnabled = getWebpageBoostEnabled,
            isTabActive = { _activeTabId.value == id },
            onPageStartedCallback = { url, canBack, canFwd ->
                updateTab(id) {
                    it.copy(
                        url = url,
                        canGoBack = canBack,
                        canGoForward = canFwd,
                        isLoading = true,
                        progress = 8,
                        isYouTubeTv = YouTubeTvMode.isYouTubeUrl(url)
                    )
                }
            },
            onPageFinishedCallback = { url, title, canBack, canFwd ->
                updateTab(id) {
                    it.copy(
                        url = url,
                        title = title?.takeIf { t -> t.isNotBlank() } ?: deriveTabTitle(url, it.title),
                        canGoBack = canBack,
                        canGoForward = canFwd,
                        isLoading = false,
                        progress = 100,
                        isYouTubeTv = YouTubeTvMode.isYouTubeUrl(url)
                    )
                }
            },
            onUrlUpdatedCallback = { url, canBack, canFwd ->
                updateTab(id) {
                    it.copy(
                        url = url,
                        canGoBack = canBack,
                        canGoForward = canFwd,
                        isYouTubeTv = YouTubeTvMode.isYouTubeUrl(url)
                    )
                }
            },
            onStreamDetected = onStreamDetected,
            onSubtitleDetected = onSubtitleDetected
        )

        val wcClient = BrowserWebChromeClient(
            fullscreenContainer = fullscreenContainer,
            onProgressChangedCallback = { progress ->
                updateTab(id) {
                    it.copy(
                        progress = progress.coerceIn(0, 100),
                        isLoading = progress in 1..99
                    )
                }
            },
            onTitleReceivedCallback = { title ->
                updateTab(id) {
                    it.copy(title = title.ifBlank { it.title })
                }
            },
            onFullscreenChanged = { full ->
                updateTab(id) { it.copy(isFullscreen = full) }
                if (_activeTabId.value == id) {
                    onFullscreenChanged(full)
                }
            },
            getOnInterceptCursorClick = getOnInterceptCursorClick,
            getOnFullscreenUserActivity = getOnFullscreenUserActivity
        )

        webView.webViewClient = wvClient
        webView.webChromeClient = wcClient

        val entry = TabEntry(
            id = id,
            webView = webView,
            webViewClient = wvClient,
            webChromeClient = wcClient,
            docStartScriptHandler = docStartHandler,
            state = BrowserTabState(id = id)
        )
        entries.add(entry)
        publishTabs()
        return entry
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebViewSettings(webView: WebView, viewMode: BrowserViewMode) {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = false
            userAgentString = viewMode.userAgent
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, false)
        }
    }

    private fun applySettingsToWebView(
        entry: TabEntry,
        viewMode: BrowserViewMode,
        forceYouTubeTv: Boolean = entry.state.isYouTubeTv
    ) {
        val desiredUa = if (forceYouTubeTv) YouTubeTvMode.COBALT_TV_USER_AGENT else viewMode.userAgent
        if (entry.webView.settings.userAgentString != desiredUa) {
            entry.webView.settings.userAgentString = desiredUa
        }
        runCatching { entry.docStartScriptHandler?.remove() }
        entry.docStartScriptHandler = installDocumentStartScript(entry.webView, viewMode)
    }

    private fun installDocumentStartScript(webView: WebView, viewMode: BrowserViewMode): ScriptHandler? {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            return null
        }
        return runCatching {
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                WebViewScripts.buildAnantDocumentStartScript(viewMode),
                setOf("*")
            )
        }.getOrNull()
    }

    private fun activateEntry(entry: TabEntry) {
        val prevId = _activeTabId.value
        val prev = entries.firstOrNull { it.id == prevId }
        if (prev != null && prev.id != entry.id) {
            prev.webChromeClient.onHideCustomView()
            runCatching { prev.webView.onPause() }
        }
        _activeTabId.value = entry.id
        runCatching { entry.webView.onResume() }
        onFullscreenChanged(entry.state.isFullscreen)
        onActiveWebViewChanged(entry.webView)
        publishTabs()
    }

    private fun destroyEntry(entry: TabEntry) {
        runCatching { entry.webChromeClient.onHideCustomView() }
        runCatching { entry.docStartScriptHandler?.remove() }
        runCatching {
            entry.webView.stopLoading()
            entry.webView.removeJavascriptInterface("__romelsBridge")
            entry.webView.destroy()
        }
    }

    private fun updateTab(id: String, transform: (BrowserTabState) -> BrowserTabState) {
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return
        entries[idx].state = transform(entries[idx].state)
        publishTabs()
    }

    private fun publishTabs() {
        _tabs.value = entries.map { it.state }
    }

    private fun deriveTabTitle(url: String, currentTitle: String): String {
        val host = UrlUtils.extractHost(url)
        return when {
            !host.isNullOrBlank() -> host.removePrefix("www.")
            currentTitle.isNotBlank() -> currentTitle
            else -> "Tab"
        }
    }

    companion object {
        private const val MAX_TABS = 6
    }
}
