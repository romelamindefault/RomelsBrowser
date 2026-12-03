package com.obsidian.tvbrowser.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
import com.obsidian.tvbrowser.adblock.ScriptletEngine
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.player.AnantPlayBridge
import com.obsidian.tvbrowser.player.AnantPlayerActivity
import com.obsidian.tvbrowser.player.AnantPlayerPrefs
import com.obsidian.tvbrowser.player.AnantSessionBus
import com.obsidian.tvbrowser.player.AnantSniffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class BrowserTabState(
    val id: String,
    val url: String = "",
    val title: String = "New Tab",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Int = 100,
    val isFullscreen: Boolean = false
)

/**
 * Manages live Chromium [WebView] tabs (up to [MAX_TABS]) with:
 * - Document-start scriptlet injection for ad/VAST blocking & YouTube ad pruning/skipping
 * - AnantPlay's exact cross-frame `anant_frame.js` + `AnantPlay` bridge + [AnantSniffer]
 * - Automatic 700ms debounced launch into [AnantPlayerActivity] with exact Referer/Origin/Cookie replay
 */
class WebViewTabManager(
    private val context: Context,
    private val fullscreenContainer: FrameLayout,
    private val adblockEngine: AdblockEngine,
    private val getViewMode: () -> BrowserViewMode,
    private val getAdblockEnabled: () -> Boolean,
    private val getUblockEnabled: () -> Boolean,
    private val getWebpageBoostEnabled: () -> Boolean,
    private val getNativePlayerEnabled: () -> Boolean,
    private val isBrowsingAllowedForAutoOpen: () -> Boolean,
    private val onActiveWebViewChanged: (WebView?) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit,
    private val getOnInterceptCursorClick: () -> ((Float, Float) -> Boolean)?,
    private val getOnFullscreenUserActivity: () -> (() -> Unit)?,
    private val onStreamAvailableChanged: (hasStream: Boolean, title: String?) -> Unit,
    private val onLaunchAnantPlayer: (Intent, streamUrl: String) -> Unit
) {

    private class TabEntry(
        val id: String,
        val webView: WebView,
        val sniffer: AnantSniffer,
        val webViewClient: AnantWebViewClient,
        val webChromeClient: BrowserWebChromeClient,
        var docStartScriptHandler: ScriptHandler?,
        var frameHookHandler: ScriptHandler?,
        var state: BrowserTabState,
        var listPathKey: String = "",
        var scanGen: Int = 0,
        @Volatile var scanDone: Boolean = false,
        @Volatile var handoffWaiting: Boolean = false,
        var audioNoop: String = "",
        var audioTriedAt: String = ""
    ) {
        var waitedHandoffRunnable: Runnable? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val entries = mutableListOf<TabEntry>()

    private val anantFrameJs: String by lazy {
        runCatching {
            val raw = context.assets.open("anant_frame.js").bufferedReader().use { it.readText() }
            "window.__apLate=[];\n$raw"
        }.getOrDefault("")
    }

    private val _tabs = MutableStateFlow<List<BrowserTabState>>(emptyList())
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private fun activeEntry(): TabEntry? =
        entries.firstOrNull { it.id == _activeTabId.value }

    fun getActiveWebView(): WebView? = activeEntry()?.webView

    fun getActiveTabState(): BrowserTabState? = activeEntry()?.state

    fun openOrNavigateActiveTab(url: String, viewMode: BrowserViewMode = getViewMode()): WebView {
        val current = activeEntry()
        if (current != null) {
            applySettingsToWebView(current, viewMode)
            activateEntry(current)
            if (current.state.isLoading) {
                runCatching { current.webView.stopLoading() }
            }
            current.webView.loadUrl(url)
            return current.webView
        }
        return openNewTab(url, viewMode)
    }

    fun openNewTab(url: String?, viewMode: BrowserViewMode = getViewMode()): WebView {
        val entry = createEntry(viewMode)
        activateEntry(entry)
        if (!url.isNullOrBlank()) {
            entry.webView.loadUrl(url)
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
            onStreamAvailableChanged(false, null)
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
        val viewMode = getViewMode()
        for (entry in entries) {
            applySettingsToWebView(entry, viewMode)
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
        getActiveWebView()?.evaluateJavascript(
            "postMessage({fp:'pause',hold:1},'*');document.querySelectorAll('video,audio').forEach(function(m){m.pause();});",
            null
        )
    }

    fun openActiveNativePlayer(): Boolean {
        val entry = activeEntry() ?: return false
        if (entry.sniffer.lastSeen() == null) return false
        launchAnantPlayerForEntry(entry)
        return true
    }

    fun handleAnantPlayerReturned(resultCode: Int, refused: Boolean, lastStreamUrl: String?) {
        val entry = activeEntry() ?: return
        val pendingKey = AnantSessionBus.pendingClickKey
        AnantSessionBus.pendingClickKey = null
        AnantSessionBus.pendingRememberAudioLabel = null

        if (!pendingKey.isNullOrBlank()) {
            val clickJs = AnantSessionBus.buildClickJs(pendingKey)
            entry.sniffer.fresh()
            onStreamAvailableChanged(false, null)
            entry.webView.evaluateJavascript(
                "postMessage({fp:'release'},'*');$clickJs",
                null
            )
            return
        }

        if (resultCode == AnantPlayerActivity.RESULT_FAILED) {
            if (refused && !lastStreamUrl.isNullOrBlank()) {
                AnantPlayerPrefs.setPageOnly(context, lastStreamUrl, true)
            }
            entry.webView.evaluateJavascript("postMessage({fp:'play'},'*')", null)
        } else if (resultCode == AnantPlayerActivity.RESULT_USE_WEB_PLAYER) {
            entry.webView.evaluateJavascript("postMessage({fp:'play'},'*')", null)
        } else {
            entry.webView.evaluateJavascript("postMessage({fp:'pause'},'*')", null)
        }
    }

    fun exitVideoFullscreen() {
        activeEntry()?.webChromeClient?.onHideCustomView()
    }

    fun handleFullscreenKeyEvent(event: KeyEvent): Boolean {
        val entry = activeEntry() ?: return false
        return entry.webChromeClient.handleFullscreenKeyEvent(event)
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
        AnantSessionBus.clearPageLists()
        publishTabs()
        onStreamAvailableChanged(false, null)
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
        val (docHandler, frameHandler) = installDocumentStartScripts(webView, viewMode)

        lateinit var entryRef: TabEntry

        val sniffer = AnantSniffer(
            isBlockedHost = { host ->
                getAdblockEnabled() && adblockEngine.evaluateRequest(
                    url = "https://$host/",
                    pageHost = entryRef.webViewClient.currentPageHost,
                    isMainFrame = false,
                    adblockEnabled = true
                ).blocked
            },
            onSeen = {
                if (_activeTabId.value == id) {
                    onSeen(entryRef)
                }
            },
            onFound = {
                if (_activeTabId.value == id) {
                    onStreamFound(entryRef)
                }
            }
        )

        val bridge = AnantPlayBridge(
            isTabActive = { _activeTabId.value == id },
            getCurrentPageUrl = { entryRef.state.url },
            sniffer = sniffer,
            onServersReceived = { json, gen ->
                AnantSessionBus.applyBridgeServers(json, gen)
            },
            onScanDone = {
                entryRef.scanDone = true
                if (!tryPreferredAudio(entryRef) && entryRef.handoffWaiting) {
                    entryRef.waitedHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
                    entryRef.handoffWaiting = false
                    if (entryRef.sniffer.best() != null &&
                        getNativePlayerEnabled() &&
                        isBrowsingAllowedForAutoOpen()
                    ) {
                        launchAnantPlayerForEntry(entryRef)
                    }
                }
            },
            onOpenNative = {
                if (_activeTabId.value == id && entryRef.sniffer.lastSeen() != null) {
                    launchAnantPlayerForEntry(entryRef)
                }
            },
            onClickedHref = {
                // Recorded for diagnostics if needed
            }
        )
        webView.addJavascriptInterface(bridge, "AnantPlay")

        val wvClient = AnantWebViewClient(
            adblockEngine = adblockEngine,
            sniffer = sniffer,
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
                        progress = 8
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
                        progress = 100
                    )
                }
            },
            onUrlUpdatedCallback = { url, canBack, canFwd ->
                updateTab(id) {
                    it.copy(
                        url = url,
                        canGoBack = canBack,
                        canGoForward = canFwd
                    )
                }
            },
            onPageNavigatedForSession = { url ->
                val newKey = AnantSniffer.path(url)
                if (newKey != entryRef.listPathKey) {
                    entryRef.listPathKey = newKey
                    AnantSessionBus.clearPageLists()
                    AnantSessionBus.siteKey = siteKeyOf(url)
                    if (_activeTabId.value == id) {
                        onStreamAvailableChanged(entryRef.sniffer.has(), entryRef.state.title)
                    }
                }
            }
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

        entryRef = TabEntry(
            id = id,
            webView = webView,
            sniffer = sniffer,
            webViewClient = wvClient,
            webChromeClient = wcClient,
            docStartScriptHandler = docHandler,
            frameHookHandler = frameHandler,
            state = BrowserTabState(id = id)
        )
        entries.add(entryRef)
        publishTabs()
        return entryRef
    }

    private fun onSeen(entry: TabEntry) {
        entry.scanDone = false
        entry.scanGen++
        AnantSessionBus.siteKey = siteKeyOf(entry.state.url)
        entry.webView.evaluateJavascript("postMessage({fp:'servers',gen:${entry.scanGen}},'*')", null)
        onStreamAvailableChanged(true, entry.state.title)
    }

    private fun onStreamFound(entry: TabEntry) {
        val hit = entry.sniffer.best() ?: return
        onStreamAvailableChanged(true, entry.state.title)
        if (!getNativePlayerEnabled() ||
            AnantPlayerPrefs.pageOnly(context, hit.url) ||
            !isBrowsingAllowedForAutoOpen()
        ) {
            return
        }
        if (entry.scanDone) {
            launchAnantPlayerForEntry(entry)
        } else {
            entry.handoffWaiting = true
            entry.waitedHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
            val r = Runnable {
                entry.handoffWaiting = false
                if (_activeTabId.value == entry.id &&
                    entry.sniffer.best() != null &&
                    getNativePlayerEnabled() &&
                    isBrowsingAllowedForAutoOpen()
                ) {
                    launchAnantPlayerForEntry(entry)
                }
            }
            entry.waitedHandoffRunnable = r
            mainHandler.postDelayed(r, 3000L)
        }
    }

    private fun tryPreferredAudio(entry: TabEntry): Boolean {
        val site = siteKeyOf(entry.state.url)
        var picked = AnantPlayerPrefs.getSiteAudio(context, site)
        val audios = AnantSessionBus.snapshotAudios()
        if (picked.isEmpty()) {
            val wantLang = AnantPlayerPrefs.getAudioLang(context)
            if (wantLang != "orig") {
                val loc = Locale.forLanguageTag(wantLang.ifEmpty { Locale.getDefault().language })
                val engName = loc.getDisplayLanguage(Locale.ENGLISH).lowercase(Locale.ROOT)
                val locName = loc.getDisplayLanguage(loc).lowercase(Locale.ROOT)
                for ((_, item) in audios) {
                    val have = item.label.trim().lowercase(Locale.ROOT)
                    val matched = listOf(engName, locName).any { n ->
                        n.isNotEmpty() && (have == n || have.startsWith("$n ") || have.startsWith("$n("))
                    }
                    if (matched) {
                        picked = item.label
                        break
                    }
                }
            }
        }
        val want = picked
        val url = entry.state.url
        if (want.isEmpty() || audios.size < 2 || url == entry.audioTriedAt || want == entry.audioNoop) {
            return false
        }
        entry.audioTriedAt = url
        var wantKey: String? = null
        var nowKey: String? = null
        for ((k, item) in audios) {
            if (item.label.equals(want, ignoreCase = true)) wantKey = k
            if (item.active) nowKey = k
        }
        if (wantKey == null || wantKey == nowKey) return false

        entry.waitedHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
        entry.handoffWaiting = false
        entry.sniffer.switching()
        entry.webView.evaluateJavascript(AnantSessionBus.buildClickJs(wantKey), null)
        val backKey = nowKey
        mainHandler.postDelayed({
            if (_activeTabId.value != entry.id || entry.sniffer.has()) return@postDelayed
            if (backKey != null) {
                entry.webView.evaluateJavascript(AnantSessionBus.buildClickJs(backKey), null)
            } else {
                entry.audioNoop = want
            }
            entry.sniffer.unswitch()
        }, 3500L)
        return true
    }

    private fun launchAnantPlayerForEntry(entry: TabEntry) {
        entry.waitedHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
        entry.handoffWaiting = false
        val h = entry.sniffer.lastSeen() ?: return
        entry.sniffer.handedOff(h)
        entry.webChromeClient.onHideCustomView()

        val hd = HashMap<String, String>()
        hd["User-Agent"] = entry.webView.settings.userAgentString
        var ref = headerIgnoreCase(h.headers, "Referer")
        var origin = headerIgnoreCase(h.headers, "Origin")
        if (ref == null) ref = entry.webView.url
        if (!ref.isNullOrBlank()) hd["Referer"] = ref
        if (origin == null && !ref.isNullOrBlank() && originOf(ref) != originOf(h.url)) {
            origin = originOf(ref)
        }
        if (!origin.isNullOrBlank()) hd["Origin"] = origin

        entry.webView.evaluateJavascript(
            "postMessage({fp:'pause',hold:1},'*');document.querySelectorAll('video,audio').forEach(function(m){m.pause();});",
            null
        )

        val title = entry.state.title.takeIf { it.isNotBlank() && it != "New Tab" }
            ?: entry.webView.title.orEmpty()
        val intent = AnantPlayerActivity.createIntent(
            context = context,
            url = h.url,
            dash = h.dash,
            headers = hd,
            subs = entry.sniffer.subtitles(),
            subLabels = entry.sniffer.subLabels,
            title = title
        )
        onLaunchAnantPlayer(intent, h.url)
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

    private fun applySettingsToWebView(entry: TabEntry, viewMode: BrowserViewMode) {
        if (entry.webView.settings.userAgentString != viewMode.userAgent) {
            entry.webView.settings.userAgentString = viewMode.userAgent
        }
        runCatching { entry.docStartScriptHandler?.remove() }
        runCatching { entry.frameHookHandler?.remove() }
        val (docHandler, frameHandler) = installDocumentStartScripts(entry.webView, viewMode)
        entry.docStartScriptHandler = docHandler
        entry.frameHookHandler = frameHandler
    }

    private fun installDocumentStartScripts(
        webView: WebView,
        viewMode: BrowserViewMode
    ): Pair<ScriptHandler?, ScriptHandler?> {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            return null to null
        }
        val adScript = ScriptletEngine.buildDocumentStartScript(
            adblockEnabled = getAdblockEnabled(),
            scriptletsEnabled = getUblockEnabled(),
            viewMode = viewMode
        )
        val docHandler = runCatching {
            WebViewCompat.addDocumentStartJavaScript(webView, adScript, setOf("*"))
        }.getOrNull()
        val frameJs = anantFrameJs
        val frameHandler = if (frameJs.isNotEmpty()) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(webView, frameJs, setOf("*"))
            }.getOrNull()
        } else {
            null
        }
        return docHandler to frameHandler
    }

    private fun activateEntry(entry: TabEntry) {
        val prevId = _activeTabId.value
        val prev = entries.firstOrNull { it.id == prevId }
        if (prev != null && prev.id != entry.id) {
            prev.webChromeClient.onHideCustomView()
            runCatching { prev.webView.onPause() }
        }
        _activeTabId.value = entry.id
        AnantSessionBus.siteKey = siteKeyOf(entry.state.url)
        onStreamAvailableChanged(entry.sniffer.has(), entry.state.title)
        runCatching { entry.webView.onResume() }
        onFullscreenChanged(entry.state.isFullscreen)
        onActiveWebViewChanged(entry.webView)
        publishTabs()
    }

    private fun destroyEntry(entry: TabEntry) {
        entry.waitedHandoffRunnable?.let { mainHandler.removeCallbacks(it) }
        runCatching { entry.webChromeClient.onHideCustomView() }
        runCatching { entry.docStartScriptHandler?.remove() }
        runCatching { entry.frameHookHandler?.remove() }
        runCatching {
            entry.webView.stopLoading()
            entry.webView.removeJavascriptInterface("AnantPlay")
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

        private fun headerIgnoreCase(map: Map<String, String>, key: String): String? =
            map.entries.firstOrNull { it.key.equals(key, ignoreCase = true) && it.value.isNotBlank() }?.value

        private fun originOf(url: String): String {
            return try {
                val u = Uri.parse(url)
                val auth = u.authority ?: return ""
                val scheme = u.scheme ?: "https"
                "$scheme://$auth"
            } catch (_: Exception) {
                ""
            }
        }

        private fun siteKeyOf(url: String): String {
            val host = UrlUtils.extractHost(url) ?: return ""
            val parts = host.split('.')
            return if (parts.size < 2) host else "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        }
    }
}
