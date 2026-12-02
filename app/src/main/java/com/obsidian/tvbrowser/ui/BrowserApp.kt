package com.obsidian.tvbrowser.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockRepository
import com.obsidian.tvbrowser.browser.GeckoVirtualCursorLayout
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.data.FavoritesRepository
import com.obsidian.tvbrowser.data.SettingsRepository
import com.obsidian.tvbrowser.gecko.BrowserTabManager
import com.obsidian.tvbrowser.gecko.BrowserTabState
import com.obsidian.tvbrowser.gecko.GeckoEngineManager
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.ui.components.AddEditFavoriteDialog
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
    var cursorLayout: GeckoVirtualCursorLayout? = null
    var tabManager: BrowserTabManager? = null

    var isHomeScreen by mutableStateOf(true)
    var pendingNewTab by mutableStateOf(false)
    var showOverlay by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var settingsInitialTab by mutableIntStateOf(0)
    var showFavoritesModal by mutableStateOf(false)
    var showAddFavorite by mutableStateOf(false)
    var showQrModal by mutableStateOf(false)
    var editingFavorite by mutableStateOf<Favorite?>(null)
    var isVideoFullscreen by mutableStateOf(false)

    var activeTextExitCallback: (() -> Unit)? = null
    var focusRecoveryTick by mutableIntStateOf(0)

    val hasAnyModalOpen: Boolean
        get() = showQrModal || showAddFavorite || editingFavorite != null || showSettings || showFavoritesModal

    fun exitVideoFullscreen() {
        tabManager?.getActiveSession()?.exitFullScreen()
        isVideoFullscreen = false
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

    var latestAdblockEnabled by remember { mutableStateOf(settings.adblockEnabled) }
    var latestViewMode by remember { mutableStateOf(settings.viewMode) }
    latestAdblockEnabled = settings.adblockEnabled
    latestViewMode = settings.viewMode

    val runtime = remember {
        GeckoEngineManager.ensureInitialized(context, adblockEngine, settings)
    }
    val tabManager = remember(runtime) {
        BrowserTabManager(
            runtime = runtime,
            adblockEngine = adblockEngine,
            getAdblockEnabled = { latestAdblockEnabled },
            getViewMode = { latestViewMode },
            onActiveSessionChanged = { session ->
                controller.cursorLayout?.attachSession(session)
            },
            onFullscreenChanged = { full ->
                controller.isVideoFullscreen = full
            }
        ).also { controller.tabManager = it }
    }

    val tabs by tabManager.tabs.collectAsState()
    val activeTabId by tabManager.activeTabId.collectAsState()
    val activeTab: BrowserTabState? = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
    val currentUrl = activeTab?.url.orEmpty()
    val currentTitle = activeTab?.title.orEmpty()
    val canGoBack = activeTab?.canGoBack == true
    val canGoForward = activeTab?.canGoForward == true
    val isLoading = activeTab?.isLoading == true
    val loadProgress = activeTab?.progress ?: 100

    var isUpdatingLists by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }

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
            GeckoEngineManager.notifyRulesReloaded()
            isUpdatingLists = false
            updateStatusMessage = if (summary.failCount == 0) {
                "Updated ${summary.successCount} list(s)."
            } else {
                "Updated ${summary.successCount}, failed ${summary.failCount}."
            }
        }
    }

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

        val shouldOpenNew = controller.pendingNewTab
        controller.pendingNewTab = false
        val session = if (shouldOpenNew) {
            tabManager.openNewTab(target, settings.viewMode, settings.adblockEnabled)
        } else {
            tabManager.openOrNavigateActiveTab(target, settings.viewMode, settings.adblockEnabled)
        }
        controller.cursorLayout?.attachSession(session)
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            controller.pendingNewTab = true
            navigateTo(pendingExternalUrl)
            onExternalUrlConsumed()
        }
    }

    // Keep screen on and hide system bars during fullscreen video playback
    LaunchedEffect(controller.isVideoFullscreen) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (controller.isVideoFullscreen) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val allowGeckoFocus = !controller.isHomeScreen &&
        !controller.showOverlay &&
        !controller.hasAnyModalOpen &&
        !controller.isVideoFullscreen

    val showVirtualCursor = allowGeckoFocus || controller.isVideoFullscreen

    LaunchedEffect(
        showVirtualCursor,
        allowGeckoFocus,
        controller.isHomeScreen,
        controller.isVideoFullscreen
    ) {
        controller.cursorLayout?.let { cl ->
            cl.isVideoFullscreen = controller.isVideoFullscreen
            cl.setCursorEnabled(showVirtualCursor)
            syncCursorLayoutFocus(cl, controller.isHomeScreen, allowGeckoFocus || controller.isVideoFullscreen)
        }
    }

    // Sync Shields, scriptlets, and webpage boost live to GeckoRuntime + built-in Shields extension
    LaunchedEffect(
        settings.adblockEnabled,
        settings.scriptletsEnabled,
        settings.webpageBoostEnabled
    ) {
        GeckoEngineManager.updateSettings(
            adblockEnabled = settings.adblockEnabled,
            scriptletsEnabled = settings.scriptletsEnabled,
            webpageBoostEnabled = settings.webpageBoostEnabled
        )
        tabManager.applyShieldsToAll(settings.adblockEnabled)
    }

    LaunchedEffect(settings.viewMode) {
        if (settings.viewMode != appliedViewMode) {
            appliedViewMode = settings.viewMode
            tabManager.applyViewModeToAll(
                viewMode = settings.viewMode,
                reloadActive = !controller.isHomeScreen && currentUrl.isNotBlank()
            )
            if (!controller.isHomeScreen && currentUrl.isNotBlank()) {
                val adapted = UrlUtils.adaptUrlForViewMode(currentUrl, settings.viewMode)
                if (adapted != currentUrl) {
                    tabManager.getActiveSession()?.loadUri(adapted)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            tabManager.closeAllSessions()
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
                    if (!allowGeckoFocus &&
                        !controller.isVideoFullscreen &&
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
            // Hardware-accelerated GeckoView + TV Virtual Cursor Container
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    GeckoVirtualCursorLayout(ctx).apply {
                        onTopEdgeSummon = {
                            if (!controller.isHomeScreen &&
                                !controller.hasAnyModalOpen &&
                                !controller.isVideoFullscreen
                            ) {
                                controller.showOverlay = true
                            }
                        }
                        onCheckCanScrollUp = { fx, fy, cb ->
                            GeckoEngineManager.queryCanScrollUp(fx, fy, cb)
                        }
                        onCheckInputFocus = { cb ->
                            GeckoEngineManager.queryInputFocus(cb)
                        }
                        controller.cursorLayout = this
                        tabManager.getActiveSession()?.let { attachSession(it) }
                    }
                },
                update = { cl ->
                    cl.isVideoFullscreen = controller.isVideoFullscreen
                    syncCursorLayoutFocus(cl, controller.isHomeScreen, allowGeckoFocus || controller.isVideoFullscreen)
                }
            )

            // Thin 2dp top loading progress hairline while browsing
            if (!controller.isHomeScreen &&
                !controller.isVideoFullscreen &&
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

            // Brave-style Multi-Tab + Shields Floating Overlay Bar
            AnimatedVisibility(
                visible = !controller.isHomeScreen &&
                    controller.showOverlay &&
                    !controller.hasAnyModalOpen &&
                    !controller.isVideoFullscreen,
                enter = speedEnter(settings.speedMode),
                exit = speedExit(settings.speedMode)
            ) {
                FloatingOverlayBar(
                    isActive = isOverlayActive,
                    focusRecoveryTick = controller.focusRecoveryTick,
                    tabs = tabs,
                    activeTabId = activeTabId,
                    currentUrl = currentUrl,
                    canGoBack = canGoBack,
                    canGoForward = canGoForward,
                    isLoading = isLoading,
                    isFavorite = favoritesRepo.isFavorite(currentUrl),
                    viewMode = settings.viewMode,
                    adblockEnabled = settings.adblockEnabled,
                    pageBlockedCount = pageBlockedCount,
                    onSelectTab = { tabId ->
                        controller.pendingNewTab = false
                        val session = tabManager.selectTab(tabId)
                        controller.cursorLayout?.attachSession(session)
                        controller.showOverlay = false
                    },
                    onCloseTab = { tabId ->
                        val nextSession = tabManager.closeTab(tabId)
                        controller.cursorLayout?.attachSession(nextSession)
                        if (nextSession == null) {
                            controller.showOverlay = false
                            controller.isHomeScreen = true
                        }
                    },
                    onNewTab = {
                        controller.pendingNewTab = true
                        controller.showOverlay = false
                        controller.isHomeScreen = true
                    },
                    onBack = {
                        tabManager.getActiveSession()?.let { s ->
                            if (canGoBack) s.goBack()
                        }
                    },
                    onForward = {
                        tabManager.getActiveSession()?.let { s ->
                            if (canGoForward) s.goForward()
                        }
                    },
                    onReloadOrStop = {
                        tabManager.getActiveSession()?.let { s ->
                            if (isLoading) s.stop() else s.reload()
                        }
                    },
                    onHome = {
                        controller.pendingNewTab = false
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
                        GeckoEngineManager.clearBrowsingData()
                    },
                    onToggleAdblock = { settingsRepo.setAdblockEnabled(it) },
                    onToggleScriptlets = { settingsRepo.setScriptletsEnabled(it) },
                    onUpdateAllLists = { triggerListUpdate() },
                    onAddBraveLists = {
                        val added = adblockRepo.addRecommendedBraveLists()
                        adblockEngine.reloadFromDiskAsync {
                            GeckoEngineManager.notifyRulesReloaded()
                        }
                        updateStatusMessage = if (added > 0) {
                            "Added/enabled $added Brave/uBlock list(s). Syncing..."
                        } else {
                            "Brave/uBlock lists already active. Syncing..."
                        }
                        triggerListUpdate()
                    },
                    onToggleList = { id ->
                        adblockRepo.toggleList(id)
                        adblockEngine.reloadFromDiskAsync {
                            GeckoEngineManager.notifyRulesReloaded()
                        }
                    },
                    onRemoveList = { id ->
                        adblockRepo.removeList(id)
                        adblockEngine.reloadFromDiskAsync {
                            GeckoEngineManager.notifyRulesReloaded()
                        }
                    },
                    onPasteRulesOrUrls = { raw ->
                        val (urlsAdded, rulesAdded) = adblockRepo.appendPastedInput(raw)
                        adblockEngine.reloadFromDiskAsync {
                            GeckoEngineManager.notifyRulesReloaded()
                        }
                        updateStatusMessage = "Added $urlsAdded list URL(s) and $rulesAdded rule line(s)."
                    },
                    onSaveCustomRules = { rules ->
                        adblockRepo.saveCustomRules(rules)
                        adblockEngine.reloadFromDiskAsync {
                            GeckoEngineManager.notifyRulesReloaded()
                        }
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
                        adblockEngine.reloadFromDiskAsync {
                            GeckoEngineManager.notifyRulesReloaded()
                        }
                    },
                    onDismiss = { controller.showQrModal = false }
                )
            }
        }
    }
}

private fun syncCursorLayoutFocus(
    cl: GeckoVirtualCursorLayout,
    hideLayout: Boolean,
    allowGeckoFocus: Boolean
) {
    val targetVis = if (hideLayout) View.INVISIBLE else View.VISIBLE
    if (cl.visibility != targetVis) {
        cl.visibility = targetVis
    }
    val targetDesc = if (allowGeckoFocus) {
        ViewGroup.FOCUS_AFTER_DESCENDANTS
    } else {
        ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
    if (cl.descendantFocusability != targetDesc) {
        cl.descendantFocusability = targetDesc
    }
    if (cl.geckoView.isFocusable != allowGeckoFocus) {
        cl.geckoView.isFocusable = allowGeckoFocus
    }
    if (cl.geckoView.isFocusableInTouchMode != allowGeckoFocus) {
        cl.geckoView.isFocusableInTouchMode = allowGeckoFocus
    }
    if (!allowGeckoFocus && cl.geckoView.hasFocus()) {
        cl.geckoView.clearFocus()
    }
}
