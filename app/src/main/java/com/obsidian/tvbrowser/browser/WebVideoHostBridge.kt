package com.obsidian.tvbrowser.browser

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

class WebVideoHostBridge(
    private val onTheaterFullscreenChangedCallback: (Boolean) -> Unit,
    private val onExitVideoFullscreenCallback: () -> Unit,
    private val onVideoPlaybackStateChangedCallback: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onTheaterFullscreenChanged(expanded: Boolean) {
        mainHandler.post {
            onTheaterFullscreenChangedCallback(expanded)
        }
    }

    @JavascriptInterface
    fun onExitVideoFullscreen() {
        mainHandler.post {
            onExitVideoFullscreenCallback()
        }
    }

    @JavascriptInterface
    fun onVideoPlaybackStateChanged(paused: Boolean) {
        mainHandler.post {
            onVideoPlaybackStateChangedCallback(paused)
        }
    }
}
