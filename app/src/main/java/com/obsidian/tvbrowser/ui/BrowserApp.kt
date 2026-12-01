package com.obsidian.tvbrowser.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockRepository
import com.obsidian.tvbrowser.browser.BrowserWebChromeClient
import com.obsidian.tvbrowser.browser.BrowserWebViewClient
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.browser.VirtualCursorLayout
import com.obsidian.tvbrowser.browser.WebViewScripts
import com.obsidian.tvbrowser.data.FavoritesRepository
import com.obsidian.tvbrowser.data.SettingsRepository
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.ui.components.EditFavoriteDialog
import com.obsidian.tvbrowser.ui.components.FavoritesPickerDialog
import com.obsidian.tvbrowser.ui.components.FloatingOverlayBar
import com.obsidian.tvbrowser.ui.components.HomeScreen
import com.obsidian.tvbrowser.ui.components.QrImportDialog
import com.obsidian.tvbrowser.ui.components.SettingsDialog
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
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
    var showQrModal by mutableStateOf(false)
    var editingFavorite by mutableStateOf<Favorite?>(null)
    var isVideoFullscreen by mutableStateOf(false)

    val hasAnyModalOpen: Boolean
        get() = showQrModal || editingFavorite != null || showSettings || showFavoritesModal

    fun closeTopModal(): Boolean {
        return when {
            showQrModal -> {
                showQrModal = false
                true
            }
            editingFavorite != null -> {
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

    var latestAdblockEnabled by remember { mutableStateOf(settings.adblockEnabled) }
    var latestWebpageBoost by remember { mutableStateOf(settings.webpageBoostEnabled) }
    latestAdblockEnabled = settings.adblockEnabled
    latestWebpageBoost = settings.webpageBoostEnabled

    fun navigateTo(rawInput: String) {
        val target = UrlUtils.resolveInputToUrl(rawInput, settings.searchEngine)
        controller.isHomeScreen = false
        controller.showOverlay = false
        controller.showFavoritesModal = false
        controller.showSettings = false
        controller.cursorLayout?.webView?.loadUrl(target)
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            navigateTo(pendingExternalUrl)
            onExternalUrlConsumed()
        }
    }

    // Toggle cursor visibility whenever UI state changes
    val shouldShowCursor = !controller.isHomeScreen &&
        !controller.showOverlay &&
        !controller.hasAnyModalOpen &&
        !controller.isVideoFullscreen

    LaunchedEffect(shouldShowCursor) {
        controller.cursorLayout?.setCursorEnabled(shouldShowCursor)
    }

    // Re-apply webpage boost / cosmetic CSS immediately when toggled in Settings/Overlay
    LaunchedEffect(settings.webpageBoostEnabled) {
        if (!controller.isHomeScreen) {
            controller.cursorLayout?.webView?.evaluateJavascript(
                WebViewScripts.buildSpeedBoostScript(settings.webpageBoostEnabled),
                null
            )
        }
    }

    LaunchedEffect(settings.adblockEnabled) {
        if (!controller.isHomeScreen) {
            val host = UrlUtils.extractHost(currentUrl)
            val css = if (settings.adblockEnabled) adblockEngine.getCosmeticCss(host) else ""
            controller.cursorLayout?.webView?.evaluateJavascript(
                WebViewScripts.buildCosmeticCssScript(css),
                null
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            controller.cursorLayout?.webView?.destroy()
        }
    }

    ObsidianTheme(speedMode = settings.speedMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianColors.Bg)
        ) {
            // Fullscreen WebView + Virtual Cursor Container
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val fullscreenHost = FrameLayout(ctx).apply {
                        visibility = View.GONE
                        setBackgroundColor(Color.BLACK)
                    }

                    val cursorLayout = VirtualCursorLayout(ctx).apply {
                        onTopEdgeSummon = {
                            if (!controller.isHomeScreen && !controller.hasAnyModalOpen) {
                                controller.showOverlay = true
                            }
                        }
                    }

                    val webClient = BrowserWebViewClient(
                        adblockEngine = adblockEngine,
                        isAdblockEnabled = { latestAdblockEnabled },
                        isWebpageBoostEnabled = { latestWebpageBoost },
                        onPageStartedCallback = { url, back, fwd ->
                            currentUrl = url
                            canGoBack = back
                            canGoForward = fwd
                            isLoading = true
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
                        fullscreenContainer = fullscreenHost,
                        onProgressChangedCallback = { p ->
                            loadProgress = p
                            if (p >= 100) isLoading = false
                        },
                        onTitleReceivedCallback = { t -> currentTitle = t },
                        onFullscreenChanged = { full -> controller.isVideoFullscreen = full }
                    )

                    configureWebView(cursorLayout.webView, webClient, chromeClient)
                    controller.cursorLayout = cursorLayout
                    controller.webChromeClient = chromeClient

                    FrameLayout(ctx).apply {
                        addView(
                            cursorLayout,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                        addView(
                            fullscreenHost,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )

            // Thin 2dp top loading progress hairline while browsing
            if (!controller.isHomeScreen && isLoading && loadProgress in 1..99) {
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
                    favorites = favorites,
                    searchEngine = settings.searchEngine,
                    adblockEnabled = settings.adblockEnabled,
                    adblockStats = adblockStats,
                    onNavigate = ::navigateTo,
                    onOpenSettings = { tab ->
                        controller.settingsInitialTab = tab
                        controller.showSettings = true
                    },
                    onLongPressFavorite = { fav -> controller.editingFavorite = fav }
                )
            }

            // Floating Overlay Bar (Menu / Long-press Back / Top-edge cursor)
            AnimatedVisibility(
                visible = !controller.isHomeScreen && controller.showOverlay && !controller.hasAnyModalOpen,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                FloatingOverlayBar(
                    currentUrl = currentUrl,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    isLoading = isLoading,
                    isFavorite = favoritesRepo.isFavorite(currentUrl),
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
                    onToggleAdblock = {
                        settingsRepo.setAdblockEnabled(!settings.adblockEnabled)
                    },
                    onOpenFavorites = { controller.showFavoritesModal = true },
                    onOpenSettings = {
                        controller.settingsInitialTab = 0
                        controller.showSettings = true
                    },
                    onDismiss = { controller.showOverlay = false }
                )
            }

            // Favorites Quick-Picker Modal
            AnimatedVisibility(
                visible = controller.showFavoritesModal && controller.editingFavorite == null,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                FavoritesPickerDialog(
                    favorites = favorites,
                    onSelect = { fav -> navigateTo(fav.url) },
                    onEdit = { fav -> controller.editingFavorite = fav },
                    onDismiss = { controller.showFavoritesModal = false }
                )
            }

            // Edit Favorite Modal
            controller.editingFavorite?.let { fav ->
                EditFavoriteDialog(
                    favorite = fav,
                    onRename = { newTitle -> favoritesRepo.rename(fav.id, newTitle) },
                    onMoveEarlier = { favoritesRepo.move(fav.id, -1) },
                    onMoveLater = { favoritesRepo.move(fav.id, 1) },
                    onDelete = { favoritesRepo.delete(fav.id) },
                    onDismiss = { controller.editingFavorite = null }
                )
            }

            // Settings Modal
            AnimatedVisibility(
                visible = controller.showSettings && !controller.showQrModal,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                SettingsDialog(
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
                    onUpdateAllLists = {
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
                    onDismiss = { controller.showSettings = false }
                )
            }

            // Phone QR Import Modal
            AnimatedVisibility(
                visible = controller.showQrModal,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                QrImportDialog(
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
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(
    webView: WebView,
    webClient: BrowserWebViewClient,
    chromeClient: BrowserWebChromeClient
) {
    webView.setBackgroundColor(Color.parseColor("#090A0D"))
    webView.webViewClient = webClient
    webView.webChromeClient = chromeClient

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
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
        // Desktop-class Linux/Chrome UA so TVs get full web layouts rather than cramped mobile views
        userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
