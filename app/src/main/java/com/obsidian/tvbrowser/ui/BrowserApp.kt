package com.obsidian.tvbrowser.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockRepository
import com.obsidian.tvbrowser.adblock.ScriptletEngine
import com.obsidian.tvbrowser.browser.BrowserWebChromeClient
import com.obsidian.tvbrowser.browser.BrowserWebViewClient
import com.obsidian.tvbrowser.browser.NativeStreamRequest
import com.obsidian.tvbrowser.browser.StreamSniffer
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.browser.VirtualCursorLayout
import com.obsidian.tvbrowser.browser.WebVideoHostBridge
import com.obsidian.tvbrowser.browser.WebViewScripts
import com.obsidian.tvbrowser.browser.YouTubeStreamResolver
import com.obsidian.tvbrowser.data.FavoritesRepository
import com.obsidian.tvbrowser.data.SettingsRepository
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.ui.components.AddEditFavoriteDialog
import com.obsidian.tvbrowser.ui.components.FavoritesPickerDialog
import com.obsidian.tvbrowser.ui.components.FloatingOverlayBar
import com.obsidian.tvbrowser.ui.components.FullscreenVideoState
import com.obsidian.tvbrowser.ui.components.HomeScreen
import com.obsidian.tvbrowser.ui.components.Native4kPlayerOverlay
import com.obsidian.tvbrowser.ui.components.QrImportDialog
import com.obsidian.tvbrowser.ui.components.SettingsDialog
import com.obsidian.tvbrowser.ui.components.WebFullscreenHud
import com.obsidian.tvbrowser.ui.components.parseFullscreenVideoState
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.ObsidianTheme
import com.obsidian.tvbrowser.ui.theme.speedEnter
import com.obsidian.tvbrowser.ui.theme.speedExit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrowserController {
    var cursorLayout: VirtualCursorLayout? = null
    var webChromeClient: BrowserWebChromeClient? = null

    var isHomeScreen by mutableStateOf(true)
    var showOverlay by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var settingsInitialTab by mutableIntStateOf(0)
    var showFavoritesModal by mutableStateOf(false)
    var showAddFavorite by mutableStateOf(false)
    var showQrModal by mutableStateOf(false)
    var editingFavorite by mutableStateOf<Favorite?>(null)
    var isVideoFullscreen by mutableStateOf(false)
    var isTheaterFullscreen by mutableStateOf(false)
    var showFullscreenHud by mutableStateOf(false)
    var showQualityPicker by mutableStateOf(false)
    var fullscreenMouseMode by mutableStateOf(false)
    var fullscreenHudTick by mutableIntStateOf(0)
    var fullscreenToast by mutableStateOf<String?>(null)
    var fullscreenToastTick by mutableIntStateOf(0)
    var videoState by mutableStateOf(FullscreenVideoState())
    var activeNativeStream by mutableStateOf<NativeStreamRequest?>(null)
    var isNativeHudOpen by mutableStateOf(false)
    var nativePlayerBackHandler: (() -> Unit)? = null
    var nativePlayerActionHandler: ((String) -> Unit)? = null

    val isAnyVideoFullscreen: Boolean
        get() = isVideoFullscreen || isTheaterFullscreen

    val isNativePlayerActive: Boolean
        get() = activeNativeStream != null

    var activeTextExitCallback: (() -> Unit)? = null
    var focusRecoveryTick by mutableIntStateOf(0)

    val hasAnyModalOpen: Boolean
        get() = showQrModal || showAddFavorite || editingFavorite != null || showSettings || showFavoritesModal

    fun showFullscreenToast(message: String) {
        fullscreenToast = message
        fullscreenToastTick++
    }

    fun exitVideoFullscreen() {
        webChromeClient?.onHideCustomView()
        cursorLayout?.webView?.evaluateJavascript(WebViewScripts.EXIT_VIDEO_FULLSCREEN_SCRIPT, null)
        activeNativeStream = null
        isNativeHudOpen = false
        isVideoFullscreen = false
        isTheaterFullscreen = false
        showFullscreenHud = false
        showQualityPicker = false
        fullscreenMouseMode = false
        videoState = FullscreenVideoState()
        cursorLayout?.isExplicitMouseMode = false
    }

    fun closeTopModal(): Boolean {
        return when {
            showQrModal -> {
                showQrModal = false
                true
            }
            showAddFavorite || editingFavorite != null -> {
                showAddFavorite = false
                editingFavorite = null
                true
            }
            showSettings -> {
                showSettings = false
                true
            }
            showFavoritesModal -> {
                showFavoritesModal = false
                true
            }
            else -> false
        }
    }
}

@Composable
fun BrowserApp(
    controller: BrowserController,
    settingsRepo: SettingsRepository,
    favoritesRepo: FavoritesRepository,
    adblockRepo: AdblockRepository,
    adblockEngine: AdblockEngine,
    pendingExternalUrl: String?,
    onExternalUrlConsumed: () -> Unit
) {
    val context = LocalContext.current
    val settings by settingsRepo.settings.collectAsState()
    val favorites by favoritesRepo.favorites.collectAsState()
    val filterLists by adblockRepo.lists.collectAsState()
    val customRules by adblockRepo.customRules.collectAsState()
    val adblockStats by adblockEngine.stats.collectAsState()
    val pageBlockedCount by adblockEngine.pageBlockedCount.collectAsState()
    val totalBlockedSession by adblockEngine.totalBlockedCount.collectAsState()

    val scope = rememberCoroutineScope()

    var currentUrl by remember { mutableStateOf("") }
    var currentTitle by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(100) }
    var isLoading by remember { mutableStateOf(false) }

    var isUpdatingLists by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var docStartScriptHandler by remember { mutableStateOf<ScriptHandler?>(null) }
    val streamSniffer = remember { StreamSniffer() }
    var isLaunchingNative4k by remember { mutableStateOf(false) }

    fun triggerListUpdate() {
        if (isUpdatingLists) return
        isUpdatingLists = true
        updateStatusMessage = "Downloading enabled filter lists..."
        scope.launch {
            val summary = withContext(Dispatchers.IO) {
                adblockRepo.updateAllLists { msg ->
                    scope.launch(Dispatchers.Main) {
                        updateStatusMessage = msg
                    }
                }
            }
            withContext(Dispatchers.IO) {
                adblockEngine.reloadFromDiskSync()
            }
            isUpdatingLists = false
            updateStatusMessage = if (summary.failCount == 0) {
                "Updated ${summary.successCount} list(s)."
            } else {
                "Updated ${summary.successCount}, failed ${summary.failCount}."
            }
        }
    }

    var latestAdblockEnabled by remember { mutableStateOf(settings.adblockEnabled) }
    var latestScriptletsEnabled by remember { mutableStateOf(settings.scriptletsEnabled) }
    var latestWebpageBoost by remember { mutableStateOf(settings.webpageBoostEnabled) }
    var latestViewMode by remember { mutableStateOf(settings.viewMode) }
    latestAdblockEnabled = settings.adblockEnabled
    latestScriptletsEnabled = settings.scriptletsEnabled
    latestWebpageBoost = settings.webpageBoostEnabled
    latestViewMode = settings.viewMode

    var appliedViewMode by remember { mutableStateOf(settings.viewMode) }

    var rootHasFocus by remember { mutableStateOf(false) }

    fun navigateTo(rawInput: String) {
        val target = UrlUtils.adaptUrlForViewMode(
            UrlUtils.resolveInputToUrl(rawInput, settings.searchEngine),
            settings.viewMode
        )
        controller.isHomeScreen = false
        controller.showOverlay = false
        controller.showFavoritesModal = false
        controller.showAddFavorite = false
        controller.editingFavorite = null
        controller.showSettings = false
        controller.exitVideoFullscreen()
        streamSniffer.clear()
        controller.cursorLayout?.webView?.loadUrl(target)
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            navigateTo(pendingExternalUrl)
            onExternalUrlConsumed()
        }
    }

    fun refreshVideoStateNow() {
        val wv = controller.cursorLayout?.webView ?: return
        wv.evaluateJavascript(WebViewScripts.QUERY_VIDEO_STATE_SCRIPT) { raw ->
            val parsed = parseFullscreenVideoState(raw)
            if (parsed.hasVideo) {
                controller.videoState = if (parsed.title.isBlank() && currentTitle.isNotBlank()) {
                    parsed.copy(title = currentTitle)
                } else {
                    parsed
                }
            }
        }
    }

    fun launchNative4kPlayer() {
        if (isLaunchingNative4k) return
        val wv = controller.cursorLayout?.webView ?: return
        isLaunchingNative4k = true
        controller.showFullscreenToast("Preparing Native 4K player...")

        wv.evaluateJavascript(WebViewScripts.QUERY_VIDEO_STATE_SCRIPT) { raw ->
            val parsed = parseFullscreenVideoState(raw)
            val fallbackSrc = parsed.currentSrc.ifBlank { controller.videoState.currentSrc }
            val startSec = if (parsed.hasVideo) parsed.currentTimeSec else controller.videoState.currentTimeSec
            val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
            val title = parsed.title.ifBlank { controller.videoState.title }.ifBlank { currentTitle }
            val pageUrl = currentUrl
            val ua = latestViewMode.userAgent

            scope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    val ytId = YouTubeStreamResolver.extractVideoId(pageUrl)
                    val ytStream = if (ytId != null) {
                        YouTubeStreamResolver.resolve(
                            videoId = ytId,
                            startPositionMs = startMs,
                            fallbackTitle = title
                        )
                    } else {
                        null
                    }
                    ytStream ?: streamSniffer.resolveBestStream(
                        fallbackVideoSrc = fallbackSrc,
                        pageUrl = pageUrl,
                        defaultUserAgent = ua,
                        title = title,
                        startPositionMs = startMs,
                        cookieLookup = { targetUrl ->
                            runCatching { CookieManager.getInstance().getCookie(targetUrl) }.getOrNull()
                        }
                    )
                }

                isLaunchingNative4k = false
                if (resolved != null) {
                    wv.evaluateJavascript(
                        WebViewScripts.buildWebFullscreenControlScript("pause"),
                        null
                    )
                    controller.showQualityPicker = false
                    controller.showFullscreenHud = false
                    controller.activeNativeStream = resolved
                } else {
                    controller.showFullscreenToast("Stream is WebView-only (MSE / DRM)")
                }
            }
        }
    }

    // Keep screen on and hide system bars during fullscreen HTML5 video or Native 4K playback
    LaunchedEffect(controller.isAnyVideoFullscreen, controller.isNativePlayerActive) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (controller.isAnyVideoFullscreen || controller.isNativePlayerActive) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Poll live video telemetry (time, duration, buffered, quality, captions, speed) while HUD is open
    LaunchedEffect(controller.isAnyVideoFullscreen, controller.showFullscreenHud, controller.isNativePlayerActive) {
        if (controller.isAnyVideoFullscreen && controller.showFullscreenHud && !controller.isNativePlayerActive) {
            while (true) {
                refreshVideoStateNow()
                delay(1000L)
            }
        }
    }

    val allowWebViewFocus = !controller.isHomeScreen &&
        !controller.showOverlay &&
        !controller.hasAnyModalOpen &&
        !controller.isAnyVideoFullscreen &&
        !controller.isNativePlayerActive

    val showVirtualCursor = allowWebViewFocus ||
        (controller.isAnyVideoFullscreen && !controller.showFullscreenHud && !controller.isNativePlayerActive)

    LaunchedEffect(
        showVirtualCursor,
        allowWebViewFocus,
        controller.isHomeScreen,
        controller.isTheaterFullscreen,
        controller.isVideoFullscreen
    ) {
        controller.cursorLayout?.isTheaterFullscreen = controller.isTheaterFullscreen
        controller.cursorLayout?.isNativeVideoFullscreen = controller.isVideoFullscreen
        controller.cursorLayout?.setCursorEnabled(showVirtualCursor)
        controller.cursorLayout?.let { cl ->
            syncCursorLayoutFocus(cl, controller.isHomeScreen, allowWebViewFocus)
        }
    }

    // Re-apply webpage boost / cosmetic CSS / media auto-catch when toggled in Settings/Overlay
    LaunchedEffect(settings.webpageBoostEnabled) {
        if (!controller.isHomeScreen) {
            controller.cursorLayout?.webView?.evaluateJavascript(
                WebViewScripts.buildSpeedBoostScript(settings.webpageBoostEnabled),
                null
            )
        }
    }

    LaunchedEffect(
        settings.adblockEnabled,
        settings.scriptletsEnabled,
        settings.viewMode
    ) {
        controller.cursorLayout?.webView?.let { wv ->
            docStartScriptHandler = installDocumentStartScript(
                webView = wv,
                adblockEnabled = settings.adblockEnabled,
                scriptletsEnabled = settings.scriptletsEnabled,
                viewMode = settings.viewMode,
                previousHandler = docStartScriptHandler
            )
            wv.evaluateJavascript(
                WebViewScripts.buildSetAdblockEnabledScript(settings.adblockEnabled),
                null
            )
        }
        if (!controller.isHomeScreen) {
            val host = UrlUtils.extractHost(currentUrl)
            val css = if (settings.adblockEnabled) adblockEngine.getCosmeticCss(host) else ""
            controller.cursorLayout?.webView?.evaluateJavascript(
                WebViewScripts.buildCosmeticCssScript(css),
                null
            )
            if (settings.adblockEnabled && settings.scriptletsEnabled) {
                val bundle = ScriptletEngine.buildScriptletBundle(
                    host,
                    adblockEngine.getScriptletsForHost(host)
                )
                controller.cursorLayout?.webView?.evaluateJavascript(bundle, null)
            }
        }
    }

    LaunchedEffect(settings.viewMode) {
        val wv = controller.cursorLayout?.webView
        if (wv != null) {
            applyViewModeToWebView(wv, settings.viewMode)
        }
        if (settings.viewMode != appliedViewMode) {
            appliedViewMode = settings.viewMode
            if (!controller.isHomeScreen && currentUrl.isNotBlank()) {
                val adapted = UrlUtils.adaptUrlForViewMode(currentUrl, settings.viewMode)
                if (adapted != currentUrl) {
                    wv?.loadUrl(adapted)
                } else {
                    wv?.reload()
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.cursorLayout?.webView?.destroy()
        }
    }

    val isHomeActive = controller.isHomeScreen && !controller.hasAnyModalOpen
    val isOverlayActive = !controller.isHomeScreen &&
        controller.showOverlay &&
        !controller.hasAnyModalOpen
    val isFavoritesModalActive = controller.showFavoritesModal &&
        !controller.showAddFavorite &&
        controller.editingFavorite == null
    val isSettingsActive = controller.showSettings && !controller.showQrModal

    ObsidianTheme(speedMode = settings.speedMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Bg)
                .onFocusChanged { rootHasFocus = it.hasFocus }
                .onPreviewKeyEvent { ev ->
                    if (!allowWebViewFocus &&
                        !rootHasFocus &&
                        ev.type == KeyEventType.KeyDown &&
                        (ev.key == Key.DirectionUp ||
                            ev.key == Key.DirectionDown ||
                            ev.key == Key.DirectionLeft ||
                            ev.key == Key.DirectionRight ||
                            ev.key == Key.DirectionCenter ||
                            ev.key == Key.Enter)
                    ) {
                        controller.focusRecoveryTick++
                        true
                    } else {
                        false
                    }
                }
        ) {
            // Fullscreen WebView + Virtual Cursor Container
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val cursorLayout = VirtualCursorLayout(ctx).apply {
                        onTopEdgeSummon = {
                            if (!controller.isHomeScreen &&
                                !controller.hasAnyModalOpen &&
                                !controller.isAnyVideoFullscreen
                            ) {
                                controller.showOverlay = true
                            }
                        }
                    }

                    val videoHostBridge = WebVideoHostBridge(
                        onTheaterFullscreenChangedCallback = { expanded ->
                            controller.isTheaterFullscreen = expanded
                            if (!expanded) {
                                controller.showFullscreenHud = false
                                controller.showQualityPicker = false
                                controller.fullscreenMouseMode = false
                            }
                        },
                        onExitVideoFullscreenCallback = {
                            controller.exitVideoFullscreen()
                        },
                        onVideoPlaybackStateChangedCallback = { paused ->
                            controller.cursorLayout?.isFullscreenVideoPaused = paused
                            controller.videoState = controller.videoState.copy(isPaused = paused)
                            if (controller.isAnyVideoFullscreen && paused && !controller.fullscreenMouseMode) {
                                controller.showFullscreenHud = true
                                controller.fullscreenHudTick++
                            }
                        }
                    )

                    val webClient = BrowserWebViewClient(
                        adblockEngine = adblockEngine,
                        streamSniffer = streamSniffer,
                        getViewMode = { latestViewMode },
                        isAdblockEnabled = { latestAdblockEnabled },
                        isScriptletsEnabled = { latestScriptletsEnabled },
                        isWebpageBoostEnabled = { latestWebpageBoost },
                        onPageStartedCallback = { url, back, fwd ->
                            currentUrl = url
                            canGoBack = back
                            canGoForward = fwd
                            isLoading = true
                            controller.isTheaterFullscreen = false
                            controller.showFullscreenHud = false
                            controller.showQualityPicker = false
                            controller.fullscreenMouseMode = false
                        },
                        onPageFinishedCallback = { url, title, back, fwd ->
                            currentUrl = url
                            if (!title.isNullOrBlank()) currentTitle = title
                            canGoBack = back
                            canGoForward = fwd
                            isLoading = false
                        },
                        onUrlUpdatedCallback = { url, back, fwd ->
                            currentUrl = url
                            canGoBack = back
                            canGoForward = fwd
                        }
                    )

                    val chromeClient = BrowserWebChromeClient(
                        fullscreenContainer = cursorLayout.fullscreenHost,
                        onProgressChangedCallback = { p ->
                            loadProgress = p
                            if (p >= 100) isLoading = false
                        },
                        onTitleReceivedCallback = { t -> currentTitle = t },
                        onFullscreenChanged = { full ->
                            controller.isVideoFullscreen = full
                            if (!full) {
                                controller.showFullscreenHud = false
                                controller.showQualityPicker = false
                                controller.fullscreenMouseMode = false
                            }
                        }
                    )

                    configureWebView(
                        webView = cursorLayout.webView,
                        webClient = webClient,
                        chromeClient = chromeClient,
                        videoHostBridge = videoHostBridge,
                        viewMode = settings.viewMode
                    )
                    docStartScriptHandler = installDocumentStartScript(
                        webView = cursorLayout.webView,
                        adblockEnabled = settings.adblockEnabled,
                        scriptletsEnabled = settings.scriptletsEnabled,
                        viewMode = settings.viewMode,
                        previousHandler = docStartScriptHandler
                    )
                    controller.cursorLayout = cursorLayout
                    controller.webChromeClient = chromeClient

                    cursorLayout
                },
                update = {
                    controller.cursorLayout?.let { cl ->
                        cl.isTheaterFullscreen = controller.isTheaterFullscreen
                        cl.isNativeVideoFullscreen = controller.isVideoFullscreen
                        syncCursorLayoutFocus(cl, controller.isHomeScreen, allowWebViewFocus)
                    }
                }
            )

            // Thin 2dp top loading progress hairline while browsing
            if (!controller.isHomeScreen &&
                !controller.isAnyVideoFullscreen &&
                isLoading &&
                loadProgress in 1..99
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(ObsidianColors.BorderSubtle)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(loadProgress / 100f)
                            .background(ObsidianColors.AccentStrong)
                    )
                }
            }

            // Minimal Home Screen
            AnimatedVisibility(
                visible = controller.isHomeScreen,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                HomeScreen(
                    isActive = isHomeActive,
                    focusRecoveryTick = controller.focusRecoveryTick,
                    favorites = favorites,
                    searchEngine = settings.searchEngine,
                    adblockEnabled = settings.adblockEnabled,
                    adblockStats = adblockStats,
                    onNavigate = ::navigateTo,
                    onOpenFavoritesMenu = { controller.showFavoritesModal = true },
                    onOpenSettings = { tab ->
                        controller.settingsInitialTab = tab
                        controller.showSettings = true
                    },
                    onLongPressFavorite = { fav -> controller.editingFavorite = fav },
                    onRegisterTextExit = { cb -> controller.activeTextExitCallback = cb }
                )
            }

            // Floating Overlay Bar (Menu / Long-press Back / Top-edge cursor)
            AnimatedVisibility(
                visible = !controller.isHomeScreen &&
                    controller.showOverlay &&
                    !controller.hasAnyModalOpen &&
                    !controller.isAnyVideoFullscreen,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                FloatingOverlayBar(
                    isActive = isOverlayActive,
                    focusRecoveryTick = controller.focusRecoveryTick,
                    currentUrl = currentUrl,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    isLoading = isLoading,
                    isFavorite = favoritesRepo.isFavorite(currentUrl),
                    viewMode = settings.viewMode,
                    adblockEnabled = settings.adblockEnabled,
                    pageBlockedCount = pageBlockedCount,
                    onBack = {
                        controller.cursorLayout?.webView?.let { wv ->
                            if (wv.canGoBack()) wv.goBack()
                        }
                    },
                    onForward = {
                        controller.cursorLayout?.webView?.let { wv ->
                            if (wv.canGoForward()) wv.goForward()
                        }
                    },
                    onReloadOrStop = {
                        controller.cursorLayout?.webView?.let { wv ->
                            if (isLoading) wv.stopLoading() else wv.reload()
                        }
                    },
                    onHome = {
                        controller.showOverlay = false
                        controller.isHomeScreen = true
                    },
                    onNavigate = ::navigateTo,
                    onToggleFavorite = {
                        if (currentUrl.isNotBlank()) {
                            favoritesRepo.toggleFavorite(currentTitle, currentUrl)
                        }
                    },
                    onCycleViewMode = {
                        settingsRepo.setViewMode(settings.viewMode.next())
                    },
                    onToggleAdblock = {
                        settingsRepo.setAdblockEnabled(!settings.adblockEnabled)
                    },
                    onOpenFavorites = { controller.showFavoritesModal = true },
                    onOpenSettings = {
                        controller.settingsInitialTab = 0
                        controller.showSettings = true
                    },
                    onRegisterTextExit = { cb -> controller.activeTextExitCallback = cb },
                    onDismiss = { controller.showOverlay = false }
                )
            }

            // Favorites Menu Modal
            if (controller.showFavoritesModal) {
                FavoritesPickerDialog(
                    isActive = isFavoritesModalActive,
                    focusRecoveryTick = controller.focusRecoveryTick,
                    favorites = favorites,
                    onAddNew = { controller.showAddFavorite = true },
                    onSelect = { fav -> navigateTo(fav.url) },
                    onEdit = { fav -> controller.editingFavorite = fav },
                    onDelete = { fav -> favoritesRepo.delete(fav.id) },
                    onDismiss = { controller.showFavoritesModal = false }
                )
            }

            // Settings Modal
            if (controller.showSettings) {
                SettingsDialog(
                    isActive = isSettingsActive,
                    focusRecoveryTick = controller.focusRecoveryTick,
                    initialTab = controller.settingsInitialTab,
                    settings = settings,
                    adblockStats = adblockStats,
                    totalBlockedSession = totalBlockedSession,
                    filterLists = filterLists,
                    customRules = customRules,
                    isUpdatingLists = isUpdatingLists,
                    updateStatusMessage = updateStatusMessage,
                    onSelectSpeedMode = { settingsRepo.setSpeedMode(it) },
                    onToggleWebpageBoost = { settingsRepo.setWebpageBoostEnabled(it) },
                    onSelectViewMode = { settingsRepo.setViewMode(it) },
                    onSelectSearchEngine = { settingsRepo.setSearchEngine(it) },
                    onClearBrowsingData = {
                        controller.cursorLayout?.webView?.apply {
                            clearCache(true)
                            clearHistory()
                            clearFormData()
                        }
                        CookieManager.getInstance().removeAllCookies(null)
                        WebStorage.getInstance().deleteAllData()
                    },
                    onToggleAdblock = { settingsRepo.setAdblockEnabled(it) },
                    onToggleScriptlets = { settingsRepo.setScriptletsEnabled(it) },
                    onUpdateAllLists = { triggerListUpdate() },
                    onAddBraveLists = {
                        val added = adblockRepo.addRecommendedBraveLists()
                        adblockEngine.reloadFromDiskAsync()
                        updateStatusMessage = if (added > 0) {
                            "Added/enabled $added Brave/uBlock list(s). Syncing..."
                        } else {
                            "Brave/uBlock lists already active. Syncing..."
                        }
                        triggerListUpdate()
                    },
                    onToggleList = { id ->
                        adblockRepo.toggleList(id)
                        adblockEngine.reloadFromDiskAsync()
                    },
                    onRemoveList = { id ->
                        adblockRepo.removeList(id)
                        adblockEngine.reloadFromDiskAsync()
                    },
                    onPasteRulesOrUrls = { raw ->
                        val (urlsAdded, rulesAdded) = adblockRepo.appendPastedInput(raw)
                        adblockEngine.reloadFromDiskAsync()
                        updateStatusMessage = "Added $urlsAdded list URL(s) and $rulesAdded rule line(s)."
                    },
                    onSaveCustomRules = { rules ->
                        adblockRepo.saveCustomRules(rules)
                        adblockEngine.reloadFromDiskAsync()
                    },
                    onOpenQrImport = { controller.showQrModal = true },
                    onRegisterTextExit = { cb -> controller.activeTextExitCallback = cb },
                    onDismiss = { controller.showSettings = false }
                )
            }

            // Add / Edit Favorite Modal
            if (controller.showAddFavorite || controller.editingFavorite != null) {
                val targetFav = controller.editingFavorite
                AddEditFavoriteDialog(
                    favorite = targetFav,
                    focusRecoveryTick = controller.focusRecoveryTick,
                    onSave = { title, url ->
                        if (targetFav == null) {
                            favoritesRepo.add(title, url)
                        } else {
                            favoritesRepo.update(targetFav.id, title, url)
                        }
                    },
                    onMoveEarlier = targetFav?.let { fav -> { favoritesRepo.move(fav.id, -1) } },
                    onMoveLater = targetFav?.let { fav -> { favoritesRepo.move(fav.id, 1) } },
                    onDelete = targetFav?.let { fav -> { favoritesRepo.delete(fav.id) } },
                    onRegisterTextExit = { cb -> controller.activeTextExitCallback = cb },
                    onDismiss = {
                        controller.showAddFavorite = false
                        controller.editingFavorite = null
                    }
                )
            }

            // Phone QR Import Modal
            if (controller.showQrModal) {
                QrImportDialog(
                    focusRecoveryTick = controller.focusRecoveryTick,
                    getLists = { adblockRepo.lists.value },
                    getCustomRules = { adblockRepo.customRules.value },
                    getFavorites = { favoritesRepo.favorites.value },
                    onApplyPayload = { payload ->
                        adblockRepo.replaceListsAndCustomRules(payload.lists, payload.customRules)
                        favoritesRepo.replaceAll(payload.favorites)
                        adblockEngine.reloadFromDiskAsync()
                    },
                    onDismiss = { controller.showQrModal = false }
                )
            }

            // AnantPlay-style Fullscreen TV Overlay + center toast pill
            if (controller.isAnyVideoFullscreen && !controller.isNativePlayerActive) {
                val native4kReady = streamSniffer.hasCandidateStream(currentUrl) ||
                    controller.videoState.currentSrc.startsWith("http", ignoreCase = true)
                WebFullscreenHud(
                    isMenuOpen = controller.showFullscreenHud,
                    showQualityPicker = controller.showQualityPicker,
                    interactionTick = controller.fullscreenHudTick,
                    videoState = controller.videoState,
                    native4kAvailable = native4kReady,
                    isLaunchingNative4k = isLaunchingNative4k,
                    externalToast = controller.fullscreenToast,
                    externalToastTick = controller.fullscreenToastTick,
                    onBumpMenu = { controller.fullscreenHudTick++ },
                    onDismissHud = {
                        controller.showQualityPicker = false
                        controller.showFullscreenHud = false
                    },
                    onOpenQualityPicker = { controller.showQualityPicker = true },
                    onCloseQualityPicker = { controller.showQualityPicker = false },
                    onAction = { action, arg ->
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.buildWebFullscreenControlScript(action, arg),
                            null
                        )
                        scope.launch {
                            delay(180L)
                            refreshVideoStateNow()
                        }
                    },
                    onSeekTo = { targetSec ->
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.buildWebFullscreenControlScript("seekTo", targetSec.toString()),
                            null
                        )
                        scope.launch {
                            delay(180L)
                            refreshVideoStateNow()
                        }
                    },
                    onSkipAd = {
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.SKIP_AD_NOW_SCRIPT,
                            null
                        )
                    },
                    onLaunchNative4k = { launchNative4kPlayer() },
                    onSwitchToMouse = {
                        controller.showQualityPicker = false
                        controller.showFullscreenHud = false
                        controller.fullscreenMouseMode = true
                        controller.cursorLayout?.activateMouseModeInFullscreen()
                        controller.showFullscreenToast("Mouse mode · Press Menu for TV controls")
                    },
                    onExitFullscreen = { controller.exitVideoFullscreen() }
                )
            }

            // Opt-in Native 4K Media3 SurfaceView Hardware Player
            val activeNative = controller.activeNativeStream
            if (activeNative != null) {
                Native4kPlayerOverlay(
                    request = activeNative,
                    onHudVisibilityChanged = { visible ->
                        controller.isNativeHudOpen = visible
                    },
                    onRegisterHandlers = { onBack, onMediaKey ->
                        controller.nativePlayerBackHandler = onBack
                        controller.nativePlayerActionHandler = onMediaKey
                    },
                    onExitToWebView = { lastPositionSec, errorMessage ->
                        controller.activeNativeStream = null
                        controller.isNativeHudOpen = false
                        controller.nativePlayerBackHandler = null
                        controller.nativePlayerActionHandler = null
                        controller.cursorLayout?.webView?.let { wv ->
                            if (lastPositionSec > 0.5) {
                                wv.evaluateJavascript(
                                    WebViewScripts.buildWebFullscreenControlScript("seekTo", lastPositionSec.toString()),
                                    null
                                )
                            }
                            if (errorMessage != null) {
                                wv.evaluateJavascript(
                                    WebViewScripts.buildWebFullscreenControlScript("play"),
                                    null
                                )
                            }
                        }
                        if (errorMessage != null) {
                            controller.showFullscreenToast(errorMessage)
                        }
                        refreshVideoStateNow()
                    }
                )
            }
        }
    }
}

private fun syncCursorLayoutFocus(
    cl: VirtualCursorLayout,
    hideLayout: Boolean,
    allowWebViewFocus: Boolean
) {
    val targetVis = if (hideLayout) View.INVISIBLE else View.VISIBLE
    if (cl.visibility != targetVis) {
        cl.visibility = targetVis
    }
    val targetDesc = if (allowWebViewFocus) {
        ViewGroup.FOCUS_AFTER_DESCENDANTS
    } else {
        ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
    if (cl.descendantFocusability != targetDesc) {
        cl.descendantFocusability = targetDesc
    }
    if (cl.webView.isFocusable != allowWebViewFocus) {
        cl.webView.isFocusable = allowWebViewFocus
    }
    if (cl.webView.isFocusableInTouchMode != allowWebViewFocus) {
        cl.webView.isFocusableInTouchMode = allowWebViewFocus
    }
    if (!allowWebViewFocus && cl.webView.hasFocus()) {
        cl.webView.clearFocus()
    }
}

private fun applyViewModeToWebView(webView: WebView, mode: BrowserViewMode) {
    webView.settings.apply {
        userAgentString = mode.userAgent
        useWideViewPort = true
        loadWithOverviewMode = mode != BrowserViewMode.MOBILE
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(
    webView: WebView,
    webClient: BrowserWebViewClient,
    chromeClient: BrowserWebChromeClient,
    videoHostBridge: WebVideoHostBridge,
    viewMode: BrowserViewMode
) {
    webView.setBackgroundColor(Color.parseColor("#090A0D"))
    webView.webViewClient = webClient
    webView.webChromeClient = chromeClient
    webView.addJavascriptInterface(videoHostBridge, "__romelsVideoHost")

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        mediaPlaybackRequiresUserGesture = false
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        allowFileAccess = false
        allowContentAccess = false
        cacheMode = WebSettings.LOAD_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            safeBrowsingEnabled = false
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
    }
    applyViewModeToWebView(webView, viewMode)
}

private fun installDocumentStartScript(
    webView: WebView,
    adblockEnabled: Boolean,
    scriptletsEnabled: Boolean,
    viewMode: BrowserViewMode,
    previousHandler: ScriptHandler?
): ScriptHandler? {
    runCatching { previousHandler?.remove() }
    return runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val script = ScriptletEngine.buildDocumentStartScript(
                adblockEnabled = adblockEnabled,
                scriptletsEnabled = scriptletsEnabled,
                viewMode = viewMode
            )
            WebViewCompat.addDocumentStartJavaScript(webView, script, setOf("*"))
        } else {
            null
        }
    }.getOrNull()
}
