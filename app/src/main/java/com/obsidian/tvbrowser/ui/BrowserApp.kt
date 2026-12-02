package com.obsidian.tvbrowser.ui

import android.app.Activity
import android.graphics.RectF
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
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
import com.obsidian.tvbrowser.player.DetectedStream
import com.obsidian.tvbrowser.player.ExternalQualitySource
import com.obsidian.tvbrowser.player.ExternalSubtitleTrack
import com.obsidian.tvbrowser.player.NativeVideoPlayerController
import com.obsidian.tvbrowser.player.StreamUrlClassifier
import com.obsidian.tvbrowser.player.WebPageMediaOptions
import com.obsidian.tvbrowser.player.WebServerOption
import com.obsidian.tvbrowser.ui.components.AddEditFavoriteDialog
import com.obsidian.tvbrowser.ui.components.FavoritesPickerDialog
import com.obsidian.tvbrowser.ui.components.FloatingOverlayBar
import com.obsidian.tvbrowser.ui.components.HomeScreen
import com.obsidian.tvbrowser.ui.components.NativeVideoPlayerOverlay
import com.obsidian.tvbrowser.ui.components.QrImportDialog
import com.obsidian.tvbrowser.ui.components.SettingsDialog
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.ObsidianTheme
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedEnter
import com.obsidian.tvbrowser.ui.theme.speedExit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BrowserController {
    var cursorLayout: GeckoVirtualCursorLayout? = null
    var nativePlayerHost: FrameLayout? = null
    var tabManager: BrowserTabManager? = null
    var nativePlayerController: NativeVideoPlayerController? = null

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
    var activeNativeStream by mutableStateOf<DetectedStream?>(null)
    var lastDetectedStream by mutableStateOf<DetectedStream?>(null)
    var detectedSubtitles by mutableStateOf<List<ExternalSubtitleTrack>>(emptyList())
    var detectedQualitySources by mutableStateOf<List<ExternalQualitySource>>(emptyList())
    var webMediaOptions by mutableStateOf(WebPageMediaOptions())
    var isAwaitingServerSwitch by mutableStateOf(false)

    var activeTextExitCallback: (() -> Unit)? = null
    var nativePlayerKeyHandler: ((KeyEvent) -> Boolean)? = null
    var focusRecoveryTick by mutableIntStateOf(0)
    val dismissedStreamKeys = mutableSetOf<String>()

    val isNativePlayerActive: Boolean
        get() = activeNativeStream != null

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
    var latestNativePlayerEnabled by remember { mutableStateOf(settings.nativePlayerEnabled) }
    latestAdblockEnabled = settings.adblockEnabled
    latestViewMode = settings.viewMode
    latestNativePlayerEnabled = settings.nativePlayerEnabled

    val runtime = remember {
        GeckoEngineManager.ensureInitialized(context, adblockEngine, settings)
    }
    val nativePlayerController = remember {
        NativeVideoPlayerController(context).also { controller.nativePlayerController = it }
    }
    val nativePlayerState by nativePlayerController.uiState.collectAsState()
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

    // Wire native GeckoVirtualCursorLayout callbacks once mounted in MainActivity's root FrameLayout
    LaunchedEffect(controller.cursorLayout, tabManager) {
        val cl = controller.cursorLayout ?: return@LaunchedEffect
        cl.onTopEdgeSummon = {
            if (!controller.isHomeScreen &&
                !controller.hasAnyModalOpen &&
                !controller.isVideoFullscreen
            ) {
                controller.showOverlay = true
            }
        }
        cl.onCheckCanScrollUp = { fx, fy, cb ->
            GeckoEngineManager.queryCanScrollUp(fx, fy, cb)
        }
        cl.onCheckInputFocus = { cb ->
            GeckoEngineManager.queryInputFocus(cb)
        }
        tabManager.getActiveSession()?.let { cl.attachSession(it) }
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
    var lastBasePageUrl by remember { mutableStateOf("") }
    var serverSwitchTimeoutJob by remember { mutableStateOf<Job?>(null) }
    var pendingSwitchStartPosMs by remember { mutableStateOf(0L) }
    var floatingPillBounds by remember { mutableStateOf<RectF?>(null) }
    var fullscreenPillVisible by remember { mutableStateOf(true) }
    var fullscreenPillActivityTick by remember { mutableIntStateOf(0) }

    fun cancelServerSwitchTimeout() {
        serverSwitchTimeoutJob?.cancel()
        serverSwitchTimeoutJob = null
        controller.isAwaitingServerSwitch = false
        pendingSwitchStartPosMs = 0L
        nativePlayerController.setSwitchingServer(null)
    }

    fun openNativePlayer(stream: DetectedStream, startPositionMs: Long = 0L) {
        val host = controller.nativePlayerHost ?: return
        val tabTitle = tabManager.getActiveTabState()?.title?.takeIf {
            it.isNotBlank() && it != "New Tab"
        }.orEmpty()
        val enriched = if (stream.title.isBlank()) stream.copy(title = tabTitle) else stream

        cancelServerSwitchTimeout()
        GeckoEngineManager.pausePageMedia()
        GeckoEngineManager.scanPageControls()
        controller.showOverlay = false
        controller.showFavoritesModal = false
        controller.showAddFavorite = false
        controller.editingFavorite = null
        controller.showSettings = false
        controller.exitVideoFullscreen()
        tabManager.getActiveSession()?.setActive(false)
        controller.cursorLayout?.visibility = View.GONE
        host.visibility = View.VISIBLE
        controller.activeNativeStream = enriched
        nativePlayerController.attachAndPlay(
            host = host,
            stream = enriched,
            externalSubtitles = controller.detectedSubtitles,
            externalQualitySources = controller.detectedQualitySources,
            startPositionMs = startPositionMs
        )
    }

    fun switchWebServer(option: WebServerOption) {
        cancelServerSwitchTimeout()
        pendingSwitchStartPosMs = nativePlayerState.positionMs.coerceAtLeast(0L)
        controller.isAwaitingServerSwitch = true
        nativePlayerController.setSwitchingServer(option.label)
        controller.webMediaOptions = controller.webMediaOptions.copy(
            servers = controller.webMediaOptions.servers.map {
                it.copy(isActive = it.id == option.id)
            }
        )
        // Temporarily re-enable active session (with cursorLayout still hidden) so webpage server JS runs
        tabManager.getActiveSession()?.setActive(true)
        GeckoEngineManager.clickPageServer(option.id)

        serverSwitchTimeoutJob = scope.launch {
            delay(12_000L)
            if (controller.isAwaitingServerSwitch) {
                cancelServerSwitchTimeout()
                if (controller.isNativePlayerActive) {
                    tabManager.getActiveSession()?.setActive(false)
                }
            }
        }
    }

    fun switchWebEpisode(direction: String) {
        val label = if (direction == "prev") controller.webMediaOptions.prevLabel else controller.webMediaOptions.nextLabel
        cancelServerSwitchTimeout()
        pendingSwitchStartPosMs = 0L
        controller.isAwaitingServerSwitch = true
        controller.detectedSubtitles = emptyList()
        controller.detectedQualitySources = emptyList()
        controller.dismissedStreamKeys.clear()
        nativePlayerController.setSwitchingServer(label)
        tabManager.getActiveSession()?.setActive(true)
        GeckoEngineManager.clickPageEpisode(direction)

        serverSwitchTimeoutJob = scope.launch {
            delay(12_000L)
            if (controller.isAwaitingServerSwitch) {
                cancelServerSwitchTimeout()
                if (controller.isNativePlayerActive) {
                    tabManager.getActiveSession()?.setActive(false)
                }
            }
        }
    }

    fun closeNativePlayer(markDismissed: Boolean = true) {
        cancelServerSwitchTimeout()
        val current = controller.activeNativeStream
        if (current == null && controller.nativePlayerHost?.visibility != View.VISIBLE) {
            return
        }
        if (markDismissed && current != null) {
            controller.dismissedStreamKeys += StreamUrlClassifier.deduplicationKey(current.url)
        }
        nativePlayerController.release(controller.nativePlayerHost)
        controller.activeNativeStream = null
        controller.nativePlayerHost?.visibility = View.GONE
        controller.cursorLayout?.visibility = View.VISIBLE
        tabManager.getActiveSession()?.setActive(true)
    }

    LaunchedEffect(controller.cursorLayout) {
        val cl = controller.cursorLayout ?: return@LaunchedEffect
        cl.onFullscreenUserActivity = {
            fullscreenPillVisible = true
            fullscreenPillActivityTick++
        }
        cl.onInterceptCursorClick = { x, y ->
            val bounds = floatingPillBounds
            val stream = controller.lastDetectedStream
            if (bounds != null &&
                stream != null &&
                !controller.isHomeScreen &&
                !controller.isNativePlayerActive &&
                !controller.showOverlay &&
                !controller.hasAnyModalOpen &&
                x >= bounds.left - 8f &&
                x <= bounds.right + 8f &&
                y >= bounds.top - 8f &&
                y <= bounds.bottom + 8f
            ) {
                openNativePlayer(stream)
                true
            } else {
                false
            }
        }
    }

    LaunchedEffect(controller.isVideoFullscreen, controller.lastDetectedStream, fullscreenPillActivityTick) {
        if (controller.isVideoFullscreen && controller.lastDetectedStream != null) {
            fullscreenPillVisible = true
            delay(5000L)
            fullscreenPillVisible = false
        } else {
            fullscreenPillVisible = true
        }
    }

    fun clearPageMediaState() {
        cancelServerSwitchTimeout()
        controller.lastDetectedStream = null
        controller.detectedSubtitles = emptyList()
        controller.detectedQualitySources = emptyList()
        controller.webMediaOptions = WebPageMediaOptions()
        controller.dismissedStreamKeys.clear()
    }

    fun navigateTo(rawInput: String) {
        val target = UrlUtils.adaptUrlForViewMode(
            UrlUtils.resolveInputToUrl(rawInput, settings.searchEngine),
            settings.viewMode
        )
        closeNativePlayer(markDismissed = false)
        clearPageMediaState()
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

    LaunchedEffect(currentUrl) {
        val baseUrl = currentUrl.substringBefore('#')
        if (baseUrl != lastBasePageUrl) {
            lastBasePageUrl = baseUrl
            if (!controller.isAwaitingServerSwitch) {
                clearPageMediaState()
            }
        }
    }

    DisposableEffect(tabManager) {
        fun mergeQualitySources(incoming: List<ExternalQualitySource>) {
            val currentList = controller.detectedQualitySources
            val merged = buildList {
                val seenKeys = HashSet<String>()
                for (q in currentList) {
                    if (seenKeys.add(StreamUrlClassifier.deduplicationKey(q.url))) add(q)
                }
                for (q in incoming) {
                    if (seenKeys.add(StreamUrlClassifier.deduplicationKey(q.url))) add(q)
                }
            }
            if (merged.size != currentList.size) {
                controller.detectedQualitySources = merged
                if (controller.isNativePlayerActive) {
                    nativePlayerController.updateExternalQualitySources(merged)
                }
            }
        }

        GeckoEngineManager.onStreamDetected = { stream ->
            val tabTitle = tabManager.getActiveTabState()?.title?.takeIf {
                it.isNotBlank() && it != "New Tab"
            }.orEmpty()
            val enriched = if (stream.title.isBlank()) stream.copy(title = tabTitle) else stream
            val key = StreamUrlClassifier.deduplicationKey(enriched.url)

            // If progressive quality URL includes an explicit height token, record it as a selectable quality option
            val mimeLower = enriched.mimeType.orEmpty().lowercase()
            if (!mimeLower.contains("mpegurl") && !mimeLower.contains("dash")) {
                val inferredH = StreamUrlClassifier.inferHeightFromLabelOrUrl(null, enriched.url)
                if (inferredH > 0) {
                    val qLabel = if (inferredH >= 2160) "2160p 4K" else "${inferredH}p"
                    mergeQualitySources(
                        listOf(
                            ExternalQualitySource(
                                url = enriched.url,
                                label = qLabel,
                                height = inferredH,
                                mimeType = enriched.mimeType,
                                headers = enriched.headers
                            )
                        )
                    )
                }
            }

            if (controller.isAwaitingServerSwitch ||
                StreamUrlClassifier.shouldReplacePrimaryStream(controller.lastDetectedStream, enriched)
            ) {
                controller.lastDetectedStream = enriched
            }

            val currentActiveKey = controller.activeNativeStream?.let {
                StreamUrlClassifier.deduplicationKey(it.url)
            }
            if (controller.isAwaitingServerSwitch && key != currentActiveKey) {
                val resumeMs = pendingSwitchStartPosMs
                openNativePlayer(enriched, startPositionMs = resumeMs)
            } else if (latestNativePlayerEnabled &&
                !controller.isHomeScreen &&
                !controller.isNativePlayerActive &&
                !controller.hasAnyModalOpen &&
                key !in controller.dismissedStreamKeys
            ) {
                openNativePlayer(controller.lastDetectedStream ?: enriched)
            }
        }

        GeckoEngineManager.onSubtitleDetected = { track ->
            val key = StreamUrlClassifier.deduplicationKey(track.url)
            if (controller.detectedSubtitles.none { StreamUrlClassifier.deduplicationKey(it.url) == key }) {
                val updated = controller.detectedSubtitles + track
                controller.detectedSubtitles = updated
                if (controller.isNativePlayerActive) {
                    nativePlayerController.updateExternalSubtitles(updated)
                }
            }
        }

        GeckoEngineManager.onQualitySourcesDetected = { sources ->
            mergeQualitySources(sources)
        }

        GeckoEngineManager.onPageOptionsDetected = { incoming ->
            val prev = controller.webMediaOptions
            val validIncomingServers = if (incoming.servers.size >= 2) incoming.servers else emptyList()
            val mergedServers = if (validIncomingServers.isNotEmpty()) {
                validIncomingServers
            } else {
                prev.servers
            }
            controller.webMediaOptions = WebPageMediaOptions(
                servers = mergedServers,
                hasPrevEpisode = incoming.hasPrevEpisode || prev.hasPrevEpisode,
                hasNextEpisode = incoming.hasNextEpisode || prev.hasNextEpisode,
                prevLabel = if (incoming.hasPrevEpisode) incoming.prevLabel else prev.prevLabel,
                nextLabel = if (incoming.hasNextEpisode) incoming.nextLabel else prev.nextLabel
            )
        }

        onDispose {
            GeckoEngineManager.onStreamDetected = null
            GeckoEngineManager.onSubtitleDetected = null
            GeckoEngineManager.onQualitySourcesDetected = null
            GeckoEngineManager.onPageOptionsDetected = null
        }
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            controller.pendingNewTab = true
            navigateTo(pendingExternalUrl)
            onExternalUrlConsumed()
        }
    }

    // Re-sync Shields rules into background.js whenever disk filter lists finish loading/updating
    LaunchedEffect(adblockStats) {
        GeckoEngineManager.notifyRulesReloaded()
    }

    // Keep screen on and hide system bars during fullscreen video playback (GeckoView or Native ExoPlayer)
    val isAnyFullscreenVideo = controller.isVideoFullscreen || controller.isNativePlayerActive
    LaunchedEffect(isAnyFullscreenVideo) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (isAnyFullscreenVideo) {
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
        !controller.isVideoFullscreen &&
        !controller.isNativePlayerActive

    val showVirtualCursor = !controller.isNativePlayerActive && (allowGeckoFocus || controller.isVideoFullscreen)

    LaunchedEffect(
        showVirtualCursor,
        allowGeckoFocus,
        controller.isHomeScreen,
        controller.isVideoFullscreen,
        controller.isNativePlayerActive
    ) {
        controller.cursorLayout?.let { cl ->
            cl.isVideoFullscreen = controller.isVideoFullscreen
            cl.setCursorEnabled(showVirtualCursor)
            syncCursorLayoutFocus(
                cl = cl,
                allowGeckoFocus = !controller.isNativePlayerActive && (allowGeckoFocus || controller.isVideoFullscreen),
                hideForNativePlayer = controller.isNativePlayerActive
            )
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
            nativePlayerController.release(controller.nativePlayerHost)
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
        // Transparent root Box so the native GeckoVirtualCursorLayout underneath stays 100% visible
        Box(
            modifier = Modifier
                .fillMaxSize()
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
            // Native 4K Hardware Player HUD (mounts transparently over PlayerView SurfaceView)
            if (controller.isNativePlayerActive) {
                NativeVideoPlayerOverlay(
                    uiState = nativePlayerState,
                    webOptions = controller.webMediaOptions,
                    onTogglePlayPause = { nativePlayerController.togglePlayPause() },
                    onSeekBy = { delta -> nativePlayerController.seekBy(delta) },
                    onSelectQuality = { id -> nativePlayerController.selectQuality(id) },
                    onSelectAudio = { id -> nativePlayerController.selectAudio(id) },
                    onSelectSubtitle = { id -> nativePlayerController.selectSubtitle(id) },
                    onCycleSubtitleSize = { nativePlayerController.cycleSubtitleSize() },
                    onSelectWebServer = { srv -> switchWebServer(srv) },
                    onSelectEpisode = { dir -> switchWebEpisode(dir) },
                    onCycleSpeed = { nativePlayerController.cycleSpeed() },
                    onCycleAspectRatio = { nativePlayerController.cycleAspectRatio() },
                    onToggleMute = { nativePlayerController.toggleMute() },
                    onRetry = { nativePlayerController.retry() },
                    onExitToWebPlayer = { closeNativePlayer(markDismissed = true) },
                    onRegisterKeyHandler = { handler -> controller.nativePlayerKeyHandler = handler }
                )
            }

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

            // Floating switch pill to open Native 4K Hardware Player anytime a stream is detected
            val detectedForPill = controller.lastDetectedStream
            val showFloating4kPill = detectedForPill != null &&
                !controller.isHomeScreen &&
                !controller.isNativePlayerActive &&
                !controller.showOverlay &&
                !controller.hasAnyModalOpen &&
                (!controller.isVideoFullscreen || fullscreenPillVisible)

            LaunchedEffect(showFloating4kPill) {
                if (!showFloating4kPill) {
                    floatingPillBounds = null
                }
            }

            if (showFloating4kPill) {
                val streamForPill = detectedForPill ?: return@Box
                Surface(
                    onClick = { openNativePlayer(streamForPill) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 14.dp, end = 20.dp)
                        .height(34.dp)
                        .focusProperties { canFocus = false }
                        .onGloballyPositioned { coords ->
                            val r = coords.boundsInRoot()
                            floatingPillBounds = RectF(r.left, r.top, r.right, r.bottom)
                        },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                    colors = obsidianSurfaceColors(
                        containerColor = ObsidianColors.SurfaceElevated.copy(alpha = 0.92f),
                        focusedContainerColor = ObsidianColors.SurfaceFocused
                    ),
                    border = obsidianSurfaceBorder(
                        focusedColor = ObsidianColors.FocusRing,
                        defaultColor = ObsidianColors.Accent,
                        radiusDp = 50
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = ObsidianIcons.Play,
                            contentDescription = "Open Native 4K Player",
                            tint = ObsidianColors.Accent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "4K Player",
                            color = ObsidianColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Minimal Home Screen (opaque bg inside HomeScreen covers GeckoView only when on Home)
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
                    hasDetectedStream = controller.lastDetectedStream != null,
                    onOpenNativePlayer = {
                        controller.lastDetectedStream?.let { openNativePlayer(it) }
                    },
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
                    onToggleNativePlayer = { settingsRepo.setNativePlayerEnabled(it) },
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
    allowGeckoFocus: Boolean,
    hideForNativePlayer: Boolean
) {
    // Keep GeckoView visible during normal browsing; hide while native SurfaceView player owns the screen
    val desiredVisibility = if (hideForNativePlayer) View.GONE else View.VISIBLE
    if (cl.visibility != desiredVisibility) {
        cl.visibility = desiredVisibility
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
