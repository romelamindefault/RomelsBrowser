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
import com.obsidian.tvbrowser.browser.MediaJsBridge
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.browser.VirtualCursorLayout
import com.obsidian.tvbrowser.browser.WebViewScripts
import com.obsidian.tvbrowser.data.FavoritesRepository
import com.obsidian.tvbrowser.data.SettingsRepository
import com.obsidian.tvbrowser.media.DetectedMedia
import com.obsidian.tvbrowser.media.PageMediaRegistry
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.ui.components.AddEditFavoriteDialog
import com.obsidian.tvbrowser.ui.components.FavoritesPickerDialog
import com.obsidian.tvbrowser.ui.components.FloatingOverlayBar
import com.obsidian.tvbrowser.ui.components.HomeScreen
import com.obsidian.tvbrowser.ui.components.NativeMediaPlayer
import com.obsidian.tvbrowser.ui.components.QrImportDialog
import com.obsidian.tvbrowser.ui.components.SettingsDialog
import com.obsidian.tvbrowser.ui.components.WebFullscreenFallbackHud
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.ObsidianTheme
import com.obsidian.tvbrowser.ui.theme.speedEnter
import com.obsidian.tvbrowser.ui.theme.speedExit
import kotlinx.coroutines.Dispatchers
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
    var isFullscreenCursorMode by mutableStateOf(false)

    var activeMedia by mutableStateOf<DetectedMedia?>(null)
    var detectedStreams by mutableStateOf<List<DetectedMedia>>(emptyList())
    var mediaJsBridge: MediaJsBridge? = null
    var mediaKeyHandler: ((AndroidKeyEvent) -> Boolean)? = null
    var webFullscreenKeyHandler: ((AndroidKeyEvent) -> Boolean)? = null

    var activeTextExitCallback: (() -> Unit)? = null
    var focusRecoveryTick by mutableIntStateOf(0)

    val hasAnyModalOpen: Boolean
        get() = showQrModal || showAddFavorite || editingFavorite != null || showSettings || showFavoritesModal

    fun launchMedia(media: DetectedMedia) {
        cursorLayout?.webView?.evaluateJavascript(WebViewScripts.PAUSE_PAGE_MEDIA_SCRIPT, null)
        showOverlay = false
        showFavoritesModal = false
        showSettings = false
        activeMedia = media
    }

    fun closeTopModal(): Boolean {
        return when {
            activeMedia != null -> {
                activeMedia = null
                true
            }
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
    val mediaRegistry = remember { PageMediaRegistry() }

    var currentUrl by remember { mutableStateOf("") }
    var currentTitle by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var loadProgress by remember { mutableIntStateOf(100) }
    var isLoading by remember { mutableStateOf(false) }

    var isUpdatingLists by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var docStartScriptHandler by remember { mutableStateOf<ScriptHandler?>(null) }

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
    var latestBuiltInMediaPlayer by remember { mutableStateOf(settings.builtInMediaPlayerEnabled) }
    var latestAutoCatchMedia by remember { mutableStateOf(settings.autoCatchMediaEnabled) }
    var latestViewMode by remember { mutableStateOf(settings.viewMode) }
    latestAdblockEnabled = settings.adblockEnabled
    latestScriptletsEnabled = settings.scriptletsEnabled
    latestWebpageBoost = settings.webpageBoostEnabled
    latestBuiltInMediaPlayer = settings.builtInMediaPlayerEnabled
    latestAutoCatchMedia = settings.autoCatchMediaEnabled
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
        controller.activeMedia = null
        controller.cursorLayout?.webView?.loadUrl(target)
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            navigateTo(pendingExternalUrl)
            onExternalUrlConsumed()
        }
    }

    // Keep screen on during native player or HTML5 fullscreen video playback
    LaunchedEffect(controller.activeMedia, controller.isVideoFullscreen) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        if (controller.activeMedia != null || controller.isVideoFullscreen) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val allowWebViewFocus = !controller.isHomeScreen &&
        !controller.showOverlay &&
        !controller.hasAnyModalOpen &&
        !controller.isVideoFullscreen &&
        controller.activeMedia == null

    val showVirtualCursor = allowWebViewFocus ||
        (controller.isVideoFullscreen && controller.isFullscreenCursorMode && controller.activeMedia == null)

    LaunchedEffect(showVirtualCursor, allowWebViewFocus, controller.isHomeScreen, controller.activeMedia) {
        controller.cursorLayout?.setCursorEnabled(showVirtualCursor)
        controller.cursorLayout?.let { cl ->
            syncCursorLayoutFocus(cl, controller.isHomeScreen || controller.activeMedia != null, allowWebViewFocus)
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

    LaunchedEffect(settings.adblockEnabled, settings.scriptletsEnabled, settings.viewMode) {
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

    LaunchedEffect(settings.builtInMediaPlayerEnabled, settings.autoCatchMediaEnabled) {
        controller.cursorLayout?.webView?.evaluateJavascript(
            WebViewScripts.buildSetAutoCatchScript(
                settings.builtInMediaPlayerEnabled && settings.autoCatchMediaEnabled
            ),
            null
        )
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

    val isHomeActive = controller.isHomeScreen && !controller.hasAnyModalOpen && controller.activeMedia == null
    val isOverlayActive = !controller.isHomeScreen &&
        controller.showOverlay &&
        !controller.hasAnyModalOpen &&
        controller.activeMedia == null
    val isFavoritesModalActive = controller.showFavoritesModal &&
        !controller.showAddFavorite &&
        controller.editingFavorite == null &&
        controller.activeMedia == null
    val isSettingsActive = controller.showSettings && !controller.showQrModal && controller.activeMedia == null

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
                                controller.activeMedia == null
                            ) {
                                controller.showOverlay = true
                            }
                        }
                    }

                    val jsBridge = MediaJsBridge(
                        mediaRegistry = mediaRegistry,
                        getUserAgent = { latestViewMode.userAgent },
                        getPageUrl = { currentUrl.ifBlank { null } },
                        isAutoCatchEnabled = { latestBuiltInMediaPlayer && latestAutoCatchMedia },
                        isBlockedByAdblock = { url ->
                            adblockEngine.shouldBlockRequest(
                                url = url,
                                pageHost = UrlUtils.extractHost(currentUrl),
                                isMainFrame = false,
                                adblockEnabled = latestAdblockEnabled
                            )
                        },
                        onStreamsUpdated = { streams -> controller.detectedStreams = streams },
                        onLaunchPlayer = { media ->
                            if (!controller.isHomeScreen) {
                                controller.launchMedia(media)
                            }
                        }
                    )
                    controller.mediaJsBridge = jsBridge

                    val webClient = BrowserWebViewClient(
                        adblockEngine = adblockEngine,
                        mediaRegistry = mediaRegistry,
                        getUserAgent = { latestViewMode.userAgent },
                        getViewMode = { latestViewMode },
                        isAdblockEnabled = { latestAdblockEnabled },
                        isScriptletsEnabled = { latestScriptletsEnabled },
                        isWebpageBoostEnabled = { latestWebpageBoost },
                        isBuiltInPlayerEnabled = { latestBuiltInMediaPlayer },
                        isAutoCatchEnabled = { latestBuiltInMediaPlayer && latestAutoCatchMedia },
                        onPageStartedCallback = { url, back, fwd ->
                            currentUrl = url
                            canGoBack = back
                            canGoForward = fwd
                            isLoading = true
                            jsBridge.resetLaunchThrottle()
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
                        },
                        onStreamsUpdated = { streams -> controller.detectedStreams = streams }
                    )

                    val chromeClient = BrowserWebChromeClient(
                        fullscreenContainer = cursorLayout.fullscreenHost,
                        onProgressChangedCallback = { p ->
                            loadProgress = p
                            if (p >= 100) isLoading = false
                        },
                        onTitleReceivedCallback = { t -> currentTitle = t },
                        onFullscreenChanged = { full ->
                            if (full &&
                                latestBuiltInMediaPlayer &&
                                latestAutoCatchMedia &&
                                controller.activeMedia == null &&
                                jsBridge.shouldAutoCatchNow()
                            ) {
                                val caught = mediaRegistry.bestVideoStream()
                                if (caught != null) {
                                    controller.isVideoFullscreen = false
                                    controller.isFullscreenCursorMode = false
                                    cursorLayout.post {
                                        controller.webChromeClient?.onHideCustomView()
                                        controller.launchMedia(caught)
                                    }
                                    return@BrowserWebChromeClient
                                }
                            }
                            if (!full) {
                                controller.isFullscreenCursorMode = false
                            }
                            controller.isVideoFullscreen = full
                        }
                    )

                    configureWebView(
                        webView = cursorLayout.webView,
                        webClient = webClient,
                        chromeClient = chromeClient,
                        mediaJsBridge = jsBridge,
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
                        syncCursorLayoutFocus(cl, controller.isHomeScreen || controller.activeMedia != null, allowWebViewFocus)
                    }
                }
            )

            // Thin 2dp top loading progress hairline while browsing
            if (!controller.isHomeScreen &&
                controller.activeMedia == null &&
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

            // Subtle non-intrusive media badge when a webpage stream is detected
            if (allowWebViewFocus && settings.builtInMediaPlayerEnabled && controller.detectedStreams.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 22.dp, bottom = 18.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ObsidianColors.Surface.copy(alpha = 0.88f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = ObsidianIcons.Play,
                        contentDescription = null,
                        tint = ObsidianColors.Accent,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "TV Player ready · Menu → Play",
                        color = ObsidianColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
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
                    controller.activeMedia == null,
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
                    hasDetectedMedia = settings.builtInMediaPlayerEnabled && controller.detectedStreams.isNotEmpty(),
                    onPlayDetectedMedia = {
                        controller.detectedStreams.firstOrNull()?.let { controller.launchMedia(it) }
                    },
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
                    onToggleBuiltInMediaPlayer = { settingsRepo.setBuiltInMediaPlayerEnabled(it) },
                    onToggleAutoCatchMedia = { settingsRepo.setAutoCatchMediaEnabled(it) },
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

            // Fallback D-Pad HUD when encrypted/DRM HTML5 video stays in WebView fullscreen
            if (controller.isVideoFullscreen && controller.activeMedia == null) {
                WebFullscreenFallbackHud(
                    isCursorMode = controller.isFullscreenCursorMode,
                    onToggleCursorMode = { enabled -> controller.isFullscreenCursorMode = enabled },
                    onSkipAd = {
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.SKIP_AD_NOW_SCRIPT,
                            null
                        )
                    },
                    onAction = { action ->
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.buildWebFullscreenControlScript(action),
                            null
                        )
                    },
                    onExitFullscreen = {
                        controller.isFullscreenCursorMode = false
                        controller.webChromeClient?.onHideCustomView()
                    },
                    onRegisterKeyHandler = { handler -> controller.webFullscreenKeyHandler = handler },
                    hasDetectedMedia = settings.builtInMediaPlayerEnabled && controller.detectedStreams.isNotEmpty(),
                    onOpenNativePlayer = {
                        controller.detectedStreams.firstOrNull()?.let { media ->
                            controller.isVideoFullscreen = false
                            controller.isFullscreenCursorMode = false
                            controller.webChromeClient?.onHideCustomView()
                            controller.launchMedia(media)
                        }
                    }
                )
            }

            // Unified Built-In Media3 Video & Audio Player
            controller.activeMedia?.let { media ->
                NativeMediaPlayer(
                    initialMedia = media,
                    availableStreams = controller.detectedStreams,
                    onSwitchToWebPlayer = {
                        controller.mediaJsBridge?.suppressAutoCatchFor(10_000L)
                        controller.activeMedia = null
                    },
                    onRegisterKeyHandler = { handler -> controller.mediaKeyHandler = handler },
                    onClose = { controller.activeMedia = null }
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
    mediaJsBridge: MediaJsBridge,
    viewMode: BrowserViewMode
) {
    webView.setBackgroundColor(Color.parseColor("#090A0D"))
    webView.webViewClient = webClient
    webView.webChromeClient = chromeClient
    webView.addJavascriptInterface(mediaJsBridge, "__romelsMediaBridge")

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
