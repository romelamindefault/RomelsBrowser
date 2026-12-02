package com.obsidian.tvbrowser.gecko

import android.util.Base64
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.model.BrowserViewMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebRequestError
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
 * Manages live GeckoSession tabs cleanly (up to [MAX_TABS]) with Brave-style tab switching,
 * Shields tracking/popup protection, Widevine DRM + autoplay support, and fullscreen hooks.
 */
class BrowserTabManager(
    private val runtime: GeckoRuntime,
    private val adblockEngine: AdblockEngine,
    private val getAdblockEnabled: () -> Boolean,
    private val getViewMode: () -> BrowserViewMode,
    private val onActiveSessionChanged: (GeckoSession?) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit
) {

    private data class TabEntry(
        val id: String,
        var session: GeckoSession,
        var state: BrowserTabState,
        var lastCrashMs: Long = 0L,
        var recentCrashCount: Int = 0
    )

    private val entries = mutableListOf<TabEntry>()

    private val _tabs = MutableStateFlow<List<BrowserTabState>>(emptyList())
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    fun getActiveSession(): GeckoSession? =
        entries.firstOrNull { it.id == _activeTabId.value }?.session

    fun getActiveTabState(): BrowserTabState? =
        entries.firstOrNull { it.id == _activeTabId.value }?.state

    fun openOrNavigateActiveTab(
        url: String,
        viewMode: BrowserViewMode = getViewMode(),
        adblockEnabled: Boolean = getAdblockEnabled()
    ): GeckoSession {
        val current = entries.firstOrNull { it.id == _activeTabId.value }
        if (current != null) {
            if (!current.session.isOpen) {
                replaceEntrySession(current)
            }
            applySettingsToSession(current.session, viewMode, adblockEnabled)
            activateEntry(current)
            if (current.state.isLoading) {
                runCatching { current.session.stop() }
            }
            current.session.loadUri(url)
            return current.session
        }
        return openNewTab(url, viewMode, adblockEnabled)
    }

    fun openNewTab(
        url: String?,
        viewMode: BrowserViewMode = getViewMode(),
        adblockEnabled: Boolean = getAdblockEnabled()
    ): GeckoSession {
        val entry = createEntry(viewMode, adblockEnabled)
        activateEntry(entry)
        if (!url.isNullOrBlank()) {
            entry.session.loadUri(url)
        }
        return entry.session
    }

    fun selectTab(tabId: String): GeckoSession? {
        val entry = entries.firstOrNull { it.id == tabId } ?: return null
        activateEntry(entry)
        return entry.session
    }

    fun closeTab(tabId: String): GeckoSession? {
        val idx = entries.indexOfFirst { it.id == tabId }
        if (idx < 0) return getActiveSession()

        val removing = entries.removeAt(idx)
        val wasActive = removing.id == _activeTabId.value
        val wasFullscreen = removing.state.isFullscreen
        runCatching {
            if (wasActive) {
                removing.session.setActive(false)
                GeckoEngineManager.setActiveTabSession(null)
            }
            removing.session.close()
        }

        if (entries.isEmpty()) {
            _activeTabId.value = null
            publishTabs()
            onActiveSessionChanged(null)
            if (wasFullscreen) onFullscreenChanged(false)
            return null
        }

        return if (wasActive) {
            val nextIdx = idx.coerceAtMost(entries.lastIndex)
            val next = entries[nextIdx]
            activateEntry(next)
            next.session
        } else {
            publishTabs()
            getActiveSession()
        }
    }

    fun applyViewModeToAll(viewMode: BrowserViewMode, reloadActive: Boolean) {
        val adblockOn = getAdblockEnabled()
        for (entry in entries) {
            applySettingsToSession(entry.session, viewMode, adblockOn)
        }
        if (reloadActive) {
            getActiveSession()?.reload()
        }
    }

    fun applyShieldsToAll(adblockEnabled: Boolean) {
        for (entry in entries) {
            entry.session.settings.setUseTrackingProtection(adblockEnabled)
        }
    }

    fun closeAllSessions() {
        GeckoEngineManager.setActiveTabSession(null)
        for (entry in entries) {
            runCatching {
                entry.session.setActive(false)
                entry.session.close()
            }
        }
        entries.clear()
        _activeTabId.value = null
        publishTabs()
    }

    private fun activateEntry(target: TabEntry) {
        val prevId = _activeTabId.value
        val prevEntry = entries.firstOrNull { it.id == prevId }
        if (prevEntry != null && prevEntry !== target) {
            prevEntry.session.setActive(false)
        }
        _activeTabId.value = target.id
        target.session.setActive(true)
        GeckoEngineManager.setActiveTabSession(target.session)
        publishTabs()
        onActiveSessionChanged(target.session)
        onFullscreenChanged(target.state.isFullscreen)
    }

    private fun buildSession(viewMode: BrowserViewMode, adblockEnabled: Boolean): GeckoSession {
        val settings = GeckoSessionSettings.Builder()
            .useTrackingProtection(adblockEnabled)
            .userAgentMode(
                if (viewMode == BrowserViewMode.MOBILE) {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                }
            )
            .viewportMode(
                if (viewMode == BrowserViewMode.MOBILE) {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                }
            )
            .apply {
                if (viewMode == BrowserViewMode.TV) {
                    userAgentOverride(viewMode.userAgent)
                }
            }
            .suspendMediaWhenInactive(true)
            .build()
        return GeckoSession(settings)
    }

    private fun createEntry(viewMode: BrowserViewMode, adblockEnabled: Boolean): TabEntry {
        while (entries.size >= MAX_TABS) {
            val evict = entries.firstOrNull { it.id != _activeTabId.value } ?: entries.first()
            entries.remove(evict)
            runCatching { evict.session.close() }
        }

        val tabId = UUID.randomUUID().toString()
        val session = buildSession(viewMode, adblockEnabled)
        val initialState = BrowserTabState(id = tabId)
        val entry = TabEntry(id = tabId, session = session, state = initialState)
        attachDelegates(entry)
        session.open(runtime)
        entries.add(entry)
        publishTabs()
        return entry
    }

    private fun replaceEntrySession(entry: TabEntry): GeckoSession {
        val old = entry.session
        runCatching {
            old.setActive(false)
            if (old.isOpen) {
                old.close()
            }
        }
        val fresh = buildSession(getViewMode(), getAdblockEnabled())
        entry.session = fresh
        entry.state = entry.state.copy(
            canGoBack = false,
            canGoForward = false,
            isLoading = false,
            progress = 100,
            isFullscreen = false
        )
        attachDelegates(entry)
        fresh.open(runtime)
        if (_activeTabId.value == entry.id) {
            activateEntry(entry)
        } else {
            publishTabs()
        }
        return fresh
    }

    private fun attachDelegates(entry: TabEntry) {
        val session = entry.session
        val id = entry.id

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(s: GeckoSession, title: String?) {
                val safeTitle = title?.trim().orEmpty()
                if (safeTitle.isNotEmpty()) {
                    updateTabState(id) { it.copy(title = safeTitle) }
                }
            }

            override fun onFullScreen(s: GeckoSession, fullScreen: Boolean) {
                updateTabState(id) { it.copy(isFullscreen = fullScreen) }
                if (_activeTabId.value == id) {
                    onFullscreenChanged(fullScreen)
                }
            }

            override fun onCloseRequest(s: GeckoSession) {
                closeTab(id)
            }

            override fun onCrash(s: GeckoSession) {
                recoverSessionAfterTermination(id, s)
            }

            override fun onKill(s: GeckoSession) {
                recoverSessionAfterTermination(id, s)
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                s: GeckoSession,
                url: String?,
                perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val safeUrl = url ?: return
                val prevUrl = entry.state.url
                if (safeUrl != prevUrl) {
                    adblockEngine.resetPageBlockedCount()
                }
                val fallbackTitle = entry.state.title.takeIf { it.isNotBlank() && it != "New Tab" }
                    ?: UrlUtils.extractHost(safeUrl)
                    ?: "Tab"
                updateTabState(id) { it.copy(url = safeUrl, title = fallbackTitle) }
            }

            override fun onCanGoBack(s: GeckoSession, canGoBack: Boolean) {
                updateTabState(id) { it.copy(canGoBack = canGoBack) }
            }

            override fun onCanGoForward(s: GeckoSession, canGoForward: Boolean) {
                updateTabState(id) { it.copy(canGoForward = canGoForward) }
            }

            override fun onLoadRequest(
                s: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                val uri = request.uri
                val allowed = uri.startsWith("http://", ignoreCase = true) ||
                    uri.startsWith("https://", ignoreCase = true) ||
                    uri.startsWith("about:", ignoreCase = true) ||
                    uri.startsWith("blob:", ignoreCase = true) ||
                    uri.startsWith("data:", ignoreCase = true)
                return GeckoResult.fromValue(if (allowed) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
            }

            override fun onNewSession(s: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val pageHost = UrlUtils.extractHost(entry.state.url)
                val blocked = adblockEngine.evaluateRequest(
                    url = uri,
                    pageHost = pageHost,
                    isMainFrame = false,
                    adblockEnabled = getAdblockEnabled()
                ).blocked
                if (blocked) {
                    return GeckoResult.fromValue(null)
                }
                val newEntry = createEntry(getViewMode(), getAdblockEnabled())
                activateEntry(newEntry)
                return GeckoResult.fromValue(newEntry.session)
            }

            override fun onLoadError(
                s: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                updateTabState(id) { it.copy(isLoading = false, progress = 100) }
                val html = buildErrorHtml(uri, error)
                val b64 = Base64.encodeToString(html.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                return GeckoResult.fromValue("data:text/html;charset=utf-8;base64,$b64")
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(s: GeckoSession, url: String) {
                updateTabState(id) {
                    it.copy(
                        url = url,
                        isLoading = true,
                        progress = 10,
                        isFullscreen = false
                    )
                }
                if (_activeTabId.value == id) {
                    onFullscreenChanged(false)
                }
            }

            override fun onPageStop(s: GeckoSession, success: Boolean) {
                updateTabState(id) { it.copy(isLoading = false, progress = 100) }
            }

            override fun onProgressChange(s: GeckoSession, progress: Int) {
                updateTabState(id) {
                    it.copy(
                        progress = progress.coerceIn(0, 100),
                        isLoading = progress < 100
                    )
                }
            }
        }

        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(
                s: GeckoSession,
                event: ContentBlocking.BlockEvent
            ) {
                adblockEngine.recordExternalBlock()
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                s: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int>? {
                val decision = when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> {
                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    }
                    else -> GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                }
                return GeckoResult.fromValue(decision)
            }
        }
    }

    private fun applySettingsToSession(
        session: GeckoSession,
        viewMode: BrowserViewMode,
        adblockEnabled: Boolean
    ) {
        session.settings.apply {
            setUseTrackingProtection(adblockEnabled)
            setUserAgentMode(
                if (viewMode == BrowserViewMode.MOBILE) {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                }
            )
            setViewportMode(
                if (viewMode == BrowserViewMode.MOBILE) {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                }
            )
            setUserAgentOverride(if (viewMode == BrowserViewMode.TV) viewMode.userAgent else null)
        }
    }

    private fun recoverSessionAfterTermination(id: String, deadSession: GeckoSession) {
        val entry = entries.firstOrNull { it.id == id } ?: return
        if (entry.session !== deadSession) return

        val now = System.currentTimeMillis()
        if (now - entry.lastCrashMs < 20_000L) {
            entry.recentCrashCount += 1
        } else {
            entry.recentCrashCount = 1
        }
        entry.lastCrashMs = now

        val lastUrl = entry.state.url
        val fresh = replaceEntrySession(entry)
        if (entry.recentCrashCount <= 1 && lastUrl.isNotBlank() && !lastUrl.startsWith("data:")) {
            fresh.loadUri(lastUrl)
        } else {
            val html = buildCrashRecoveryHtml(lastUrl)
            val b64 = Base64.encodeToString(html.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            fresh.loadUri("data:text/html;charset=utf-8;base64,$b64")
        }
    }

    private fun buildCrashRecoveryHtml(url: String): String {
        val safeUri = escapeHtml(url.takeIf { it.isNotBlank() } ?: "Current page")
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <style>
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  background: #090A0D;
                  color: #F1F5F9;
                  font-family: sans-serif;
                }
                .card {
                  max-width: 560px;
                  padding: 28px 32px;
                  border-radius: 14px;
                  background: #12151C;
                  border: 1px solid #262C3A;
                }
                h1 { margin: 0 0 10px; font-size: 20px; color: #38BDF8; }
                p { margin: 8px 0; font-size: 14px; line-height: 1.5; color: #CBD5E1; word-break: break-all; }
                .hint { margin-top: 14px; font-size: 13px; color: #94A3B8; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>This page ran out of memory on TV</h1>
                <p>$safeUri</p>
                <div class="hint">Press Back or open another site from Home.</div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun buildErrorHtml(uri: String?, error: WebRequestError): String {
        val safeUri = escapeHtml(uri?.takeIf { it.isNotBlank() } ?: "Unknown URL")
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <style>
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  background: #090A0D;
                  color: #F1F5F9;
                  font-family: sans-serif;
                }
                .card {
                  max-width: 560px;
                  padding: 28px 32px;
                  border-radius: 14px;
                  background: #12151C;
                  border: 1px solid #262C3A;
                }
                h1 { margin: 0 0 10px; font-size: 20px; color: #38BDF8; }
                p { margin: 8px 0; font-size: 14px; line-height: 1.5; color: #CBD5E1; word-break: break-all; }
                .code { margin-top: 14px; font-size: 12px; color: #94A3B8; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Unable to load page</h1>
                <p>$safeUri</p>
                <div class="code">Error code: ${error.code} &middot; Category: ${error.category}</div>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String =
        input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")

    private fun updateTabState(id: String, transform: (BrowserTabState) -> BrowserTabState) {
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return
        val updated = transform(entries[idx].state)
        entries[idx].state = updated
        publishTabs()
    }

    private fun publishTabs() {
        _tabs.value = entries.map { it.state }
    }

    companion object {
        private const val MAX_TABS = 8
    }
}
