package com.obsidian.tvbrowser.ui

import android.app.Activity
import android.graphics.RectF
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockRepository
import com.obsidian.tvbrowser.browser.BrowserTabState
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.browser.WebViewTabManager
import com.obsidian.tvbrowser.browser.WebViewVirtualCursorLayout
import com.obsidian.tvbrowser.data.FavoritesRepository
import com.obsidian.tvbrowser.data.SettingsRepository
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
    var cursorLayout: WebViewVirtualCursorLayout? = null
    var fullscreenVideoContainer: FrameLayout? = null
    var nativePlayerHost: FrameLayout? = null
    var tabManager: WebViewTabManager? = null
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
    var isYouTubeTvMode by mutableStateOf(false)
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
        tabManager?.exitVideoFullscreen()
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
    var latestBraveEnabled by remember { mutableStateOf(settings.braveAdblockEnabled) }
    var latestUblockEnabled by remember { mutableStateOf(settings.ublockAdblockEnabled) }
    var latestWebpageBoostEnabled by remember { mutableStateOf(settings.webpageBoostEnabled) }
    var latestViewMode by remember { mutableStateOf(settings.viewMode) }
    var latestNativePlayerEnabled by remember { mutableStateOf(settings.nativePlayerEnabled) }

    latestAdblockEnabled = settings.adblockEnabled
    latestBraveEnabled = settings.braveAdblockEnabled
    latestUblockEnabled = settings.ublockAdblockEnabled
    latestWebpageBoostEnabled = settings.webpageBoostEnabled
    latestViewMode = settings.viewMode
    latestNativePlayerEnabled = settings.nativePlayerEnabled

    val nativePlayerController = remember {
        NativeVideoPlayerController(context).also { controller.nativePlayerController = it }
    }
    val nativePlayerState by nativePlayerController.uiState.collectAsState()

    var appliedViewMode by remember { mutableStateOf(settings.viewMode) }
    var appliedBraveEnabled by remember { mutableStateOf(settings.braveAdblockEnabled) }
    var appliedUblockEnabled by remember { mutableStateOf(settings.ublockAdblockEnabled) }
    var rootHasFocus by remember { mutableStateOf(false) }
    var lastBasePageUrl by remember { mutableStateOf("") }
    var serverSwitchTimeoutJob by remember { mutableStateOf<Job?>(null) }
    var pendingAutoOpenJob by remember { mutableStateOf<Job?>(null) }
    var pendingSwitchStartPosMs by remember { mutableStateOf(0L) }
    var shownYouTubeHint by remember { mutableStateOf(false) }
    var floatingPillBounds by remember { mutableStateOf<RectF?>(null) }
    var fullscreenPillVisible by remember { mutableStateOf(true) }
    var fullscreenPillActivityTick by remember { mutableIntStateOf(0) }
    var fullscreenClickInterceptor by remember { mutableStateOf<((Float, Float) -> Boolean)?>(null) }
    var fullscreenActivityNotifier by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun streamDismissKey(stream: DetectedStream): String =
        stream.streamKey ?: StreamUrlClassifier.deduplicationKey(stream.url)

    fun cancelServerSwitchTimeout() {
        serverSwitchTimeoutJob?.cancel()
        serverSwitchTimeoutJob = null
        controller.isAwaitingServerSwitch = false
        pendingSwitchStartPosMs = 0L
        nativePlayerController.setSwitchingServer(null)
    }

    fun openNativePlayer(stream: DetectedStream, startPositionMs: Long = 0L) {
        val host = controller.nativePlayerHost ?: return
        pendingAutoOpenJob?.cancel()
        pendingAutoOpenJob = null
        val tabTitle = controller.tabManager?.getActiveTabState()?.title?.takeIf {
            it.isNotBlank() && it != "New Tab"
        }.orEmpty()
        val enriched = if (stream.title.isBlank()) stream.copy(title = tabTitle) else stream

        cancelServerSwitchTimeout()
        controller.tabManager?.pauseActiveMedia()
        controller.tabManager?.scanActivePageControls()
        controller.showOverlay = false
        controller.showFavoritesModal = false
        controller.showAddFavorite = false
        controller.editingFavorite = null
        controller.showSettings = false
        controller.exitVideoFullscreen()
        controller.tabManager?.setActiveTabPaused(true)
        controller.fullscreenVideoContainer?.visibility = View.GONE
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

    fun handleStreamDetected(stream: DetectedStream) {
        val tabTitle = controller.tabManager?.getActiveTabState()?.title?.takeIf {
            it.isNotBlank() && it != "New Tab"
        }.orEmpty()
        val enriched = if (stream.title.isBlank()) stream.copy(title = tabTitle) else stream
        val key = streamDismissKey(enriched)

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

        val currentActiveKey = controller.activeNativeStream?.let { streamDismissKey(it) }
        if (controller.isAwaitingServerSwitch && key != currentActiveKey) {
            val resumeMs = pendingSwitchStartPosMs
            openNativePlayer(enriched, startPositionMs = resumeMs)
        } else if (latestNativePlayerEnabled &&
            !controller.isHomeScreen &&
            !controller.isYouTubeTvMode &&
            !controller.isNativePlayerActive &&
            !controller.hasAnyModalOpen &&
            key !in controller.dismissedStreamKeys
        ) {
            // AnantPlay-style 700ms debounced hand-off: let webpage master.m3u8, subtitles & servers finish settling
            controller.tabManager?.scanActivePageControls()
            pendingAutoOpenJob?.cancel()
            pendingAutoOpenJob = scope.launch {
                delay(700L)
                val target = controller.lastDetectedStream ?: enriched
                val targetKey = streamDismissKey(target)
                if (latestNativePlayerEnabled &&
                    !controller.isHomeScreen &&
                    !controller.isYouTubeTvMode &&
                    !controller.isNativePlayerActive &&
                    !controller.hasAnyModalOpen &&
                    targetKey !in controller.dismissedStreamKeys
                ) {
                    openNativePlayer(target)
                }
            }
        }
    }

    fun handleSubtitleDetected(track: ExternalSubtitleTrack) {
        val key = StreamUrlClassifier.deduplicationKey(track.url)
        if (controller.detectedSubtitles.none { StreamUrlClassifier.deduplicationKey(it.url) == key }) {
            val updated = controller.detectedSubtitles + track
            controller.detectedSubtitles = updated
            if (controller.isNativePlayerActive) {
                nativePlayerController.updateExternalSubtitles(updated)
            }
        }
    }

    fun handlePageOptionsDetected(incoming: WebPageMediaOptions) {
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

    val fullscreenContainer = controller.fullscreenVideoContainer ?: remember { FrameLayout(context) }
    val tabManager = remember(fullscreenContainer) {
        WebViewTabManager(
            context = context,
            fullscreenContainer = fullscreenContainer,
            adblockEngine = adblockEngine,
            getViewMode = { latestViewMode },
            getAdblockEnabled = {
                latestAdblockEnabled && (latestBraveEnabled || latestUblockEnabled)
            },
            getUblockEnabled = { latestUblockEnabled },
            getWebpageBoostEnabled = { latestWebpageBoostEnabled },
            onActiveWebViewChanged = { wv ->
                controller.cursorLayout?.attachWebView(wv)
            },
            onFullscreenChanged = { full ->
                controller.isVideoFullscreen = full
            },
            getOnInterceptCursorClick = { fullscreenClickInterceptor },
            getOnFullscreenUserActivity = { fullscreenActivityNotifier },
            onStreamDetected = { handleStreamDetected(it) },
            onSubtitleDetected = { handleSubtitleDetected(it) },
            onQualitySourcesDetected = { mergeQualitySources(it) },
            onPageOptionsDetected = { handlePageOptionsDetected(it) }
        ).also { controller.tabManager = it }
    }

    // Wire native WebViewVirtualCursorLayout callbacks once mounted in MainActivity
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
        tabManager.getActiveWebView()?.let { cl.attachWebView(it) }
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
    controller.isYouTubeTvMode = activeTab?.isYouTubeTv == true

    var isUpdatingLists by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }

    fun triggerListUpdate() {
        if (isUpdatingLists) return
        isUpdatingLists = true
        updateStatusMessage = "Downloading enabled filter lists..."
        scope.launch {
            val summary = withContext(Dispatchers.IO) {
                adblockRepo.updateAllLists(
                    braveEnabled = settings.braveAdblockEnabled,
                    ublockEnabled = settings.ublockAdblockEnabled
                ) { msg ->
                    scope.launch(Dispatchers.Main) {
                        updateStatusMessage = msg
                    }
                }
            }
            withContext(Dispatchers.IO) {
                adblockEngine.reloadFromDiskSync(
                    braveEnabled = settings.braveAdblockEnabled,
                    ublockEnabled = settings.ublockAdblockEnabled
                )
            }
            tabManager.applyLiveSettingsToAll()
            isUpdatingLists = false
            updateStatusMessage = if (summary.failCount == 0) {
                "Updated ${summary.successCount} list(s)."
            } else {
                "Updated ${summary.successCount}, failed ${summary.failCount}."
            }
        }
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
        tabManager.setActiveTabPaused(false)
        tabManager.clickActiveServer(option.id)

        serverSwitchTimeoutJob = scope.launch {
            delay(12_000L)
            if (controller.isAwaitingServerSwitch) {
                cancelServerSwitchTimeout()
                if (controller.isNativePlayerActive) {
                    tabManager.setActiveTabPaused(true)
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
        tabManager.setActiveTabPaused(false)
        tabManager.clickActiveEpisode(direction)

        serverSwitchTimeoutJob = scope.launch {
            delay(12_000L)
            if (controller.isAwaitingServerSwitch) {
                cancelServerSwitchTimeout()
                if (controller.isNativePlayerActive) {
                    tabManager.setActiveTabPaused(true)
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
            controller.dismissedStreamKeys += streamDismissKey(current)
        }
        nativePlayerController.release(controller.nativePlayerHost)
        controller.activeNativeStream = null
        controller.nativePlayerHost?.visibility = View.GONE
        controller.cursorLayout?.visibility = View.VISIBLE
        tabManager.setActiveTabPaused(false)
    }

    LaunchedEffect(controller.cursorLayout) {
        val cl = controller.cursorLayout ?: return@LaunchedEffect
        val interceptor: (Float, Float) -> Boolean = { x, y ->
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
        cl.onInterceptCursorClick = interceptor
        fullscreenClickInterceptor = interceptor
        fullscreenActivityNotifier = {
            fullscreenPillVisible = true
            fullscreenPillActivityTick++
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
        pendingAutoOpenJob?.cancel()
        pendingAutoOpenJob = null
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
        val wv = if (shouldOpenNew) {
            tabManager.openNewTab(target, settings.viewMode)
        } else {
            tabManager.openOrNavigateActiveTab(target, settings.viewMode)
        }
        controller.cursorLayout?.attachWebView(wv)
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

    LaunchedEffect(controller.isYouTubeTvMode, controller.isHomeScreen) {
        if (controller.isYouTubeTvMode && !controller.isHomeScreen && !shownYouTubeHint) {
            shownYouTubeHint = true
            Toast.makeText(
                context,
                "YouTube TV Mode · Remote D-Pad active · Hold Back or Menu for Browser Bar",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(pendingExternalUrl) {
        if (!pendingExternalUrl.isNullOrBlank()) {
            controller.pendingNewTab = true
            navigateTo(pendingExternalUrl)
            onExternalUrlConsumed()
        }
    }

    // Keep screen on and hide system bars during fullscreen video playback (WebView or Native ExoPlayer)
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

    val allowWebFocus = !controller.isHomeScreen &&
        !controller.showOverlay &&
        !controller.hasAnyModalOpen &&
        !controller.isVideoFullscreen &&
        !controller.isNativePlayerActive

    LaunchedEffect(
        allowWebFocus,
        controller.isYouTubeTvMode,
        controller.isHomeScreen,
        controller.isVideoFullscreen,
        controller.isNativePlayerActive
    ) {
        controller.cursorLayout?.let { cl ->
            cl.setCursorEnabled(allowWebFocus && !controller.isYouTubeTvMode)
            syncCursorLayoutFocus(
                cl = cl,
                allowWebFocus = allowWebFocus,
                hideForNativeOrFullscreen = controller.isNativePlayerActive || controller.isVideoFullscreen
            )
        }
    }

    // Sync Brave / uBlock / Webpage Boost live to active tabs & rule engine
    LaunchedEffect(
        settings.adblockEnabled,
        settings.braveAdblockEnabled,
        settings.ublockAdblockEnabled,
        settings.webpageBoostEnabled
    ) {
        val presetsChanged = settings.braveAdblockEnabled != appliedBraveEnabled ||
            settings.ublockAdblockEnabled != appliedUblockEnabled
        if (presetsChanged) {
            appliedBraveEnabled = settings.braveAdblockEnabled
            appliedUblockEnabled = settings.ublockAdblockEnabled
            adblockEngine.reloadFromDiskAsync(
                braveEnabled = settings.braveAdblockEnabled,
                ublockEnabled = settings.ublockAdblockEnabled
            ) {
                scope.launch(Dispatchers.Main) {
                    tabManager.applyLiveSettingsToAll()
                }
            }
        } else {
            tabManager.applyLiveSettingsToAll()
        }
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
                    tabManager.getActiveWebView()?.loadUrl(adapted)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            nativePlayerController.release(controller.nativePlayerHost)
            tabManager.closeAllTabs()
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
    val effectiveAdblockOn = settings.adblockEnabled &&
        (settings.braveAdblockEnabled || settings.ublockAdblockEnabled)

    ObsidianTheme(speedMode = settings.speedMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { rootHasFocus = it.hasFocus }
                .onPreviewKeyEvent { ev ->
                    if (!allowWebFocus &&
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
            // Native 4K Hardware Player HUD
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

            // Floating pill to open Native 4K Hardware Player anytime a stream is detected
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
                    adblockEnabled = effectiveAdblockOn,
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
                    adblockEnabled = effectiveAdblockOn,
                    pageBlockedCount = pageBlockedCount,
                    hasDetectedStream = controller.lastDetectedStream != null,
                    onOpenNativePlayer = {
                        controller.lastDetectedStream?.let { openNativePlayer(it) }
                    },
                    onSelectTab = { tabId ->
                        controller.pendingNewTab = false
                        val wv = tabManager.selectTab(tabId)
                        controller.cursorLayout?.attachWebView(wv)
                        controller.showOverlay = false
                    },
                    onCloseTab = { tabId ->
                        val nextWv = tabManager.closeTab(tabId)
                        controller.cursorLayout?.attachWebView(nextWv)
                        if (nextWv == null) {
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
                        tabManager.getActiveWebView()?.let { wv ->
                            if (canGoBack) wv.goBack()
                        }
                    },
                    onForward = {
                        tabManager.getActiveWebView()?.let { wv ->
                            if (canGoForward) wv.goForward()
                        }
                    },
                    onReloadOrStop = {
                        tabManager.getActiveWebView()?.let { wv ->
                            if (isLoading) wv.stopLoading() else wv.reload()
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
                        tabManager.clearBrowsingData()
                    },
                    onToggleAdblock = { settingsRepo.setAdblockEnabled(it) },
                    onToggleBraveAdblock = { settingsRepo.setBraveAdblockEnabled(it) },
                    onToggleUblockAdblock = { settingsRepo.setUblockAdblockEnabled(it) },
                    onUpdateAllLists = { triggerListUpdate() },
                    onToggleList = { id ->
                        adblockRepo.toggleList(id)
                        adblockEngine.reloadFromDiskAsync(
                            braveEnabled = settings.braveAdblockEnabled,
                            ublockEnabled = settings.ublockAdblockEnabled
                        ) {
                            scope.launch(Dispatchers.Main) { tabManager.applyLiveSettingsToAll() }
                        }
                    },
                    onRemoveList = { id ->
                        adblockRepo.removeList(id)
                        adblockEngine.reloadFromDiskAsync(
                            braveEnabled = settings.braveAdblockEnabled,
                            ublockEnabled = settings.ublockAdblockEnabled
                        ) {
                            scope.launch(Dispatchers.Main) { tabManager.applyLiveSettingsToAll() }
                        }
                    },
                    onPasteRulesOrUrls = { raw ->
                        val (urlsAdded, rulesAdded) = adblockRepo.appendPastedInput(raw)
                        adblockEngine.reloadFromDiskAsync(
                            braveEnabled = settings.braveAdblockEnabled,
                            ublockEnabled = settings.ublockAdblockEnabled
                        ) {
                            scope.launch(Dispatchers.Main) { tabManager.applyLiveSettingsToAll() }
                        }
                        updateStatusMessage = "Added $urlsAdded list URL(s) and $rulesAdded rule line(s)."
                    },
                    onSaveCustomRules = { rules ->
                        adblockRepo.saveCustomRules(rules)
                        adblockEngine.reloadFromDiskAsync(
                            braveEnabled = settings.braveAdblockEnabled,
                            ublockEnabled = settings.ublockAdblockEnabled
                        ) {
                            scope.launch(Dispatchers.Main) { tabManager.applyLiveSettingsToAll() }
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
                        adblockEngine.reloadFromDiskAsync(
                            braveEnabled = settings.braveAdblockEnabled,
                            ublockEnabled = settings.ublockAdblockEnabled
                        ) {
                            scope.launch(Dispatchers.Main) { tabManager.applyLiveSettingsToAll() }
                        }
                    },
                    onDismiss = { controller.showQrModal = false }
                )
            }
        }
    }
}

private fun syncCursorLayoutFocus(
    cl: WebViewVirtualCursorLayout,
    allowWebFocus: Boolean,
    hideForNativeOrFullscreen: Boolean
) {
    val desiredVisibility = if (hideForNativeOrFullscreen) View.GONE else View.VISIBLE
    if (cl.visibility != desiredVisibility) {
        cl.visibility = desiredVisibility
    }
    val targetDesc = if (allowWebFocus) {
        ViewGroup.FOCUS_AFTER_DESCENDANTS
    } else {
        ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
    if (cl.descendantFocusability != targetDesc) {
        cl.descendantFocusability = targetDesc
    }
    val wv = cl.activeWebView
    if (wv != null) {
        if (wv.isFocusable != allowWebFocus) {
            wv.isFocusable = allowWebFocus
        }
        if (wv.isFocusableInTouchMode != allowWebFocus) {
            wv.isFocusableInTouchMode = allowWebFocus
        }
        if (!allowWebFocus && wv.hasFocus()) {
            wv.clearFocus()
        }
    }
}
