package com.obsidian.tvbrowser

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.obsidian.tvbrowser.adblock.AdblockEngine
import com.obsidian.tvbrowser.adblock.AdblockRepository
import com.obsidian.tvbrowser.browser.WebViewScripts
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
            !controller.isAnyVideoFullscreen &&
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

        extractExternalUrl(intent)?.let { pendingExternalUrl = it }

        setContent {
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
        // -1. Opt-in Native 4K Media3 ExoPlayer overlay key handling
        if (controller.isNativePlayerActive) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_BACK -> {
                    if (event.action == KeyEvent.ACTION_DOWN) return true
                    if (event.action == KeyEvent.ACTION_UP) {
                        controller.nativePlayerBackHandler?.invoke()
                        return true
                    }
                }

                KeyEvent.KEYCODE_MENU -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        controller.nativePlayerActionHandler?.invoke("toggleHud")
                    }
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        controller.nativePlayerActionHandler?.invoke("togglePlay")
                    }
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        controller.nativePlayerActionHandler?.invoke("seekBack")
                    }
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        controller.nativePlayerActionHandler?.invoke("seekForward")
                    }
                    return true
                }
            }

            if (controller.isNativeHudOpen) {
                return super.dispatchKeyEvent(event)
            }

            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        controller.nativePlayerActionHandler?.invoke("showHud")
                    }
                    return true
                }

                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        controller.nativePlayerActionHandler?.invoke("seekBack")
                    }
                    return true
                }

                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        controller.nativePlayerActionHandler?.invoke("seekForward")
                    }
                    return true
                }

                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        controller.nativePlayerActionHandler?.invoke("togglePlayAndShowIfPaused")
                    }
                    return true
                }
            }
            return super.dispatchKeyEvent(event)
        }

        // 0. Brave-style HTML5 Fullscreen: MENU toggles HUD, BACK exits fullscreen cleanly, cursor controls native site player
        if (controller.isAnyVideoFullscreen) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        if (controller.showFullscreenHud) {
                            controller.showQualityPicker = false
                            controller.showFullscreenHud = false
                        } else {
                            controller.fullscreenMouseMode = false
                            controller.cursorLayout?.isExplicitMouseMode = false
                            controller.showFullscreenHud = true
                            controller.fullscreenHudTick++
                        }
                    }
                    return true
                }

                KeyEvent.KEYCODE_BACK -> {
                    if (event.action == KeyEvent.ACTION_DOWN) return true
                    if (event.action == KeyEvent.ACTION_UP) {
                        when {
                            controller.showQualityPicker -> controller.showQualityPicker = false
                            controller.showFullscreenHud -> controller.showFullscreenHud = false
                            else -> controller.exitVideoFullscreen()
                        }
                        return true
                    }
                }

                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.buildWebFullscreenControlScript("togglePlay"),
                            null
                        )
                        controller.showFullscreenToast("Play / Pause")
                    }
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.buildWebFullscreenControlScript("seekBack"),
                            null
                        )
                        controller.showFullscreenToast("-10s")
                    }
                    return true
                }

                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        controller.cursorLayout?.webView?.evaluateJavascript(
                            WebViewScripts.buildWebFullscreenControlScript("seekForward"),
                            null
                        )
                        controller.showFullscreenToast("+10s")
                    }
                    return true
                }
            }

            if (controller.showFullscreenHud) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    controller.fullscreenHudTick++
                }
                return super.dispatchKeyEvent(event)
            }

            if ((event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) &&
                !controller.fullscreenMouseMode
            ) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    controller.showFullscreenHud = true
                    controller.fullscreenHudTick++
                }
                return true
            }

            if ((event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) &&
                controller.cursorLayout?.shouldSeekWithDpadHorizontal() == true
            ) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val isForward = event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    controller.cursorLayout?.webView?.evaluateJavascript(
                        WebViewScripts.buildWebFullscreenControlScript(if (isForward) "seekForward" else "seekBack"),
                        null
                    )
                    controller.showFullscreenToast(if (isForward) "+10s" else "-10s")
                }
                return true
            }

            if (controller.cursorLayout?.handleKeyEvent(event) == true) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        // 1. MENU key toggles Floating Overlay Bar while browsing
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
            // Let the system dismiss an active WebView on-screen keyboard first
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

        // 3. Hardware Media Play/Pause controls HTML5 video when browsing
        val isBrowsingWithCursor = !controller.isHomeScreen &&
            !controller.showOverlay &&
            !controller.hasAnyModalOpen

        if (isBrowsingWithCursor &&
            (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY)
        ) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                controller.cursorLayout?.webView?.evaluateJavascript(
                    WebViewScripts.buildWebFullscreenControlScript("togglePlay"),
                    null
                )
                return true
            }
        }

        // 4. Route D-pad & Center/Enter to virtual cursor when browsing cleanly (yield while IME is open)
        if (isBrowsingWithCursor && controller.cursorLayout?.isImeVisible != true) {
            val handled = controller.cursorLayout?.handleKeyEvent(event) == true
            if (handled) return true
        }

        return super.dispatchKeyEvent(event)
    }

    private fun handleShortBack() {
        controller.activeTextExitCallback?.let { exitText ->
            exitText()
            return
        }
        if (controller.isNativePlayerActive) {
            controller.nativePlayerBackHandler?.invoke()
            return
        }
        if (controller.isAnyVideoFullscreen) {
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
            val webView = controller.cursorLayout?.webView
            if (webView != null && webView.canGoBack()) {
                webView.goBack()
            } else {
                controller.isHomeScreen = true
            }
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

    override fun onDestroy() {
        mainHandler.removeCallbacks(backLongPressRunnable)
        adblockEngine.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val LONG_PRESS_BACK_MS = 480L
    }
}
