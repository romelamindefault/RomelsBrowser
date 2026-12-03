package com.obsidian.tvbrowser

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockRepository
import com.obsidian.tvbrowser.browser.WebViewVirtualCursorLayout
import com.obsidian.tvbrowser.data.FavoritesRepository
import com.obsidian.tvbrowser.data.SettingsRepository
import com.obsidian.tvbrowser.ui.BrowserApp
import com.obsidian.tvbrowser.ui.BrowserController

class MainActivity : ComponentActivity() {

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var favoritesRepo: FavoritesRepository
    private lateinit var adblockRepo: AdblockRepository
    private lateinit var adblockEngine: AdblockEngine

    private val controller = BrowserController()
    private var pendingExternalUrl by mutableStateOf<String?>(null)

    private val mainHandler = Handler(Looper.getMainLooper())
    private var backLongPressTriggered = false
    private var lastExitBackMs = 0L

    private val backLongPressRunnable = Runnable {
        if (!controller.isHomeScreen &&
            !controller.isVideoFullscreen &&
            !controller.hasAnyModalOpen
        ) {
            backLongPressTriggered = true
            controller.showOverlay = !controller.showOverlay
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)

        settingsRepo = SettingsRepository(applicationContext)
        favoritesRepo = FavoritesRepository(applicationContext)
        adblockRepo = AdblockRepository(applicationContext)
        adblockEngine = AdblockEngine(adblockRepo)

        val initialSettings = settingsRepo.settings.value
        if (!initialSettings.braveAdblockEnabled || !initialSettings.ublockAdblockEnabled) {
            adblockEngine.reloadFromDiskAsync(
                braveEnabled = initialSettings.braveAdblockEnabled,
                ublockEnabled = initialSettings.ublockAdblockEnabled
            )
        }

        extractExternalUrl(intent)?.let { pendingExternalUrl = it }

        val cursorLayout = WebViewVirtualCursorLayout(this)
        val fullscreenVideoContainer = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
        }
        val nativePlayerHost = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
        }
        val composeView = ComposeView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }

        val rootContainer = FrameLayout(this).apply {
            addView(
                cursorLayout,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            addView(
                fullscreenVideoContainer,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            addView(
                nativePlayerHost,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        controller.cursorLayout = cursorLayout
        controller.fullscreenVideoContainer = fullscreenVideoContainer
        controller.nativePlayerHost = nativePlayerHost
        setContentView(rootContainer)

        composeView.setContent {
            BrowserApp(
                controller = controller,
                settingsRepo = settingsRepo,
                favoritesRepo = favoritesRepo,
                adblockRepo = adblockRepo,
                adblockEngine = adblockEngine,
                pendingExternalUrl = pendingExternalUrl,
                onExternalUrlConsumed = { pendingExternalUrl = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractExternalUrl(intent)?.let { pendingExternalUrl = it }
    }

    private fun extractExternalUrl(intent: Intent?): String? {
        if (intent?.action == Intent.ACTION_VIEW) {
            val data = intent.dataString
            if (!data.isNullOrBlank()) return data
        }
        return null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // -1. Native Media3 Hardware 4K Player handles TV remote keys directly
        if (controller.isNativePlayerActive) {
            if (controller.nativePlayerKeyHandler?.invoke(event) == true) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        // 0. WebView Fullscreen Video: Back exits fullscreen; D-pad & OK drive FullscreenVideoHost cursor
        if (controller.isVideoFullscreen) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_DOWN) return true
                if (event.action == KeyEvent.ACTION_UP) {
                    controller.exitVideoFullscreen()
                    return true
                }
            }
            if (controller.tabManager?.handleFullscreenKeyEvent(event) == true) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        // 1. MENU key toggles Brave-style Multi-Tab Floating Overlay Bar while browsing
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                if (!controller.isHomeScreen) {
                    if (controller.hasAnyModalOpen) {
                        controller.closeTopModal()
                    } else {
                        controller.showOverlay = !controller.showOverlay
                    }
                }
            }
            return true
        }

        // 2. BACK key: long-press toggles overlay while browsing; short-press walks priority stack
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (controller.cursorLayout?.isImeVisible == true &&
                !controller.isHomeScreen &&
                !controller.showOverlay &&
                !controller.hasAnyModalOpen
            ) {
                return super.dispatchKeyEvent(event)
            }
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0) {
                    backLongPressTriggered = false
                    if (!controller.isHomeScreen && !controller.hasAnyModalOpen) {
                        mainHandler.postDelayed(backLongPressRunnable, LONG_PRESS_BACK_MS)
                    }
                }
                return true
            } else if (event.action == KeyEvent.ACTION_UP) {
                mainHandler.removeCallbacks(backLongPressRunnable)
                if (backLongPressTriggered) {
                    backLongPressTriggered = false
                    return true
                }
                handleShortBack()
                return true
            }
        }

        // 3. YouTube TV Mode (TizenTube Cobalt) sends D-pad, OK, and media keys straight into WebView;
        // all other browsing routes through the virtual cursor when no modal/overlay is open.
        val isBrowsingCleanly = !controller.isHomeScreen &&
            !controller.showOverlay &&
            !controller.hasAnyModalOpen

        if (isBrowsingCleanly && controller.cursorLayout?.isImeVisible != true) {
            if (controller.isYouTubeTvMode) {
                val webView = controller.tabManager?.getActiveWebView()
                if (webView != null && isYouTubeTvRemoteKey(event.keyCode)) {
                    if (!webView.hasFocus()) {
                        webView.requestFocus()
                    }
                    val mappedEvent = if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                        KeyEvent(
                            event.downTime,
                            event.eventTime,
                            event.action,
                            KeyEvent.KEYCODE_ENTER,
                            event.repeatCount,
                            event.metaState,
                            event.deviceId,
                            event.scanCode,
                            event.flags,
                            event.source
                        )
                    } else {
                        event
                    }
                    return webView.dispatchKeyEvent(mappedEvent)
                }
            } else {
                val handled = controller.cursorLayout?.handleKeyEvent(event) == true
                if (handled) return true
            }
        }

        return super.dispatchKeyEvent(event)
    }

    private fun isYouTubeTvRemoteKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_REWIND,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> true
        else -> false
    }

    private fun handleShortBack() {
        controller.activeTextExitCallback?.let { exitText ->
            exitText()
            return
        }
        if (controller.isVideoFullscreen) {
            controller.exitVideoFullscreen()
            return
        }
        if (controller.closeTopModal()) {
            return
        }
        if (!controller.isHomeScreen && controller.showOverlay) {
            controller.showOverlay = false
            return
        }
        if (!controller.isHomeScreen) {
            val webView = controller.tabManager?.getActiveWebView()
            if (controller.isYouTubeTvMode && webView != null) {
                if (!webView.hasFocus()) {
                    webView.requestFocus()
                }
                val now = android.os.SystemClock.uptimeMillis()
                webView.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE, 0))
                webView.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE, 0))
                return
            }
            if (webView != null && webView.canGoBack()) {
                webView.goBack()
            } else {
                controller.pendingNewTab = false
                controller.isHomeScreen = true
            }
            return
        }
        if (controller.pendingNewTab && (controller.tabManager?.tabs?.value?.isNotEmpty() == true)) {
            controller.pendingNewTab = false
            controller.isHomeScreen = false
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastExitBackMs < 2000L) {
            finish()
        } else {
            lastExitBackMs = now
            Toast.makeText(this, "Press Back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!controller.isNativePlayerActive && !controller.isHomeScreen) {
            controller.tabManager?.setActiveTabPaused(false)
        }
    }

    override fun onStop() {
        super.onStop()
        if (controller.isNativePlayerActive) {
            controller.nativePlayerController?.pause()
        } else {
            controller.tabManager?.setActiveTabPaused(true)
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(backLongPressRunnable)
        controller.nativePlayerController?.release(controller.nativePlayerHost)
        controller.tabManager?.closeAllTabs()
        adblockEngine.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val LONG_PRESS_BACK_MS = 480L
    }
}
