package com.obsidian.tvbrowser.browser

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout

class BrowserWebChromeClient(
    private val decorRoot: FrameLayout,
    private val onProgressChangedCallback: (Int) -> Unit,
    private val onTitleReceivedCallback: (String) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit
) : WebChromeClient() {

    private var customView: View? = null
    private var customViewCallback: CustomViewCallback? = null
    private var fullscreenHost: FullscreenVideoHost? = null

    val isInFullscreenVideo: Boolean
        get() = customView != null

    fun handleFullscreenKeyEvent(event: KeyEvent): Boolean =
        fullscreenHost?.handleKeyEvent(event) == true

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onProgressChangedCallback(newProgress)
    }

    override fun onReceivedTitle(view: WebView?, title: String?) {
        super.onReceivedTitle(view, title)
        if (!title.isNullOrBlank()) {
            onTitleReceivedCallback(title)
        }
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        if (view == null) {
            callback?.onCustomViewHidden()
            return
        }
        if (customView != null) {
            onHideCustomView()
        }
        val host = FullscreenVideoHost(decorRoot.context, view)
        customView = view
        customViewCallback = callback
        fullscreenHost = host
        decorRoot.addView(
            host,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        onFullscreenChanged(true)
    }

    override fun onHideCustomView() {
        val current = customView ?: return
        val host = fullscreenHost
        customView = null
        fullscreenHost = null
        val cb = customViewCallback
        customViewCallback = null
        if (host != null) {
            host.removeView(current)
            decorRoot.removeView(host)
        }
        cb?.onCustomViewHidden()
        onFullscreenChanged(false)
    }
}
