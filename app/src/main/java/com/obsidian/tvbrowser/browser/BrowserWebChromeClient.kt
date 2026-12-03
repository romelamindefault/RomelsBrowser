package com.obsidian.tvbrowser.browser

import android.graphics.Bitmap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout

class BrowserWebChromeClient(
    private val fullscreenContainer: FrameLayout,
    private val onProgressChangedCallback: (Int) -> Unit,
    private val onTitleReceivedCallback: (String) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit,
    private val getOnInterceptCursorClick: () -> ((Float, Float) -> Boolean)?,
    private val getOnFullscreenUserActivity: () -> (() -> Unit)?
) : WebChromeClient() {

    private var customView: View? = null
    private var customViewCallback: CustomViewCallback? = null
    private var fullscreenHost: FullscreenVideoHost? = null

    val isInFullscreenVideo: Boolean
        get() = customView != null

    fun handleFullscreenKeyEvent(event: KeyEvent): Boolean =
        fullscreenHost?.handleKeyEvent(event) == true

    override fun getDefaultVideoPoster(): Bitmap =
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    override fun onPermissionRequest(request: PermissionRequest?) {
        val req = request ?: return
        val resources = req.resources ?: emptyArray()
        if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in resources) {
            req.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
        } else {
            req.deny()
        }
    }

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
        val host = FullscreenVideoHost(
            context = fullscreenContainer.context,
            customView = view,
            onInterceptCursorClick = { x, y -> getOnInterceptCursorClick()?.invoke(x, y) == true },
            onFullscreenUserActivity = { getOnFullscreenUserActivity()?.invoke() }
        )
        customView = view
        customViewCallback = callback
        fullscreenHost = host
        fullscreenContainer.removeAllViews()
        fullscreenContainer.addView(
            host,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        fullscreenContainer.visibility = View.VISIBLE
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
            fullscreenContainer.removeView(host)
        }
        fullscreenContainer.visibility = View.GONE
        cb?.onCustomViewHidden()
        onFullscreenChanged(false)
    }
}
