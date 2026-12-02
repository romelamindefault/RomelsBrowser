package com.obsidian.tvbrowser.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.ViewConfigurationCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs
import kotlin.math.min

/**
 * Hosts a fullscreen [WebView] and renders a lightweight virtual mouse cursor controlled by TV D-pad.
 * Supports smooth hold acceleration, automatic edge scrolling, top-edge overlay summon, and real
 * MotionEvent click/focus dispatch.
 */
class VirtualCursorLayout(context: Context) : FrameLayout(context) {

    val webView: WebView = WebView(context).apply {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    val fullscreenHost: FrameLayout = FrameLayout(context).apply {
        visibility = View.GONE
        setBackgroundColor(Color.BLACK)
    }

    private val activeTouchTarget: View
        get() = if (fullscreenHost.visibility == View.VISIBLE) fullscreenHost else webView

    var isTheaterFullscreen: Boolean = false
        set(value) {
            if (field != value) {
                val wasFullscreen = isInFullscreenMode
                field = value
                onFullscreenModeChanged(wasFullscreen)
            }
        }

    var isNativeVideoFullscreen: Boolean = false
        set(value) {
            if (field != value) {
                val wasFullscreen = isInFullscreenMode
                field = value
                onFullscreenModeChanged(wasFullscreen)
            }
        }

    private val isInFullscreenMode: Boolean
        get() = fullscreenHost.visibility == View.VISIBLE || isTheaterFullscreen || isNativeVideoFullscreen

    private var fullscreenCursorActive: Boolean = false
    var isExplicitMouseMode: Boolean = false

    var isFullscreenVideoPaused: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (isInFullscreenMode) {
                    if (value) {
                        fullscreenCursorActive = true
                        if (cursorAutoHidden) {
                            cursorAutoHidden = false
                            invalidate()
                        }
                        scheduleAutoHideCursor()
                    } else {
                        if (!isMoving && !isExplicitMouseMode) {
                            fullscreenCursorActive = false
                        }
                        scheduleAutoHideCursor()
                    }
                }
            }
        }

    private fun onFullscreenModeChanged(wasFullscreen: Boolean) {
        val nowFullscreen = isInFullscreenMode
        if (!wasFullscreen && nowFullscreen) {
            isExplicitMouseMode = false
            fullscreenCursorActive = false
            isFullscreenVideoPaused = false
            scheduleAutoHideCursor()
        } else if (wasFullscreen && !nowFullscreen) {
            isExplicitMouseMode = false
            fullscreenCursorActive = false
            isFullscreenVideoPaused = false
            cancelAutoHideCursor()
        }
    }

    fun activateMouseModeInFullscreen() {
        isExplicitMouseMode = true
        fullscreenCursorActive = true
        cursorAutoHidden = false
        invalidate()
        notifyFullscreenCursorActivity(cursorX, cursorY, force = true)
        scheduleAutoHideCursor()
    }

    fun shouldSeekWithDpadHorizontal(): Boolean =
        isInFullscreenMode && !isExplicitMouseMode && !fullscreenCursorActive && !isFullscreenVideoPaused

    var onTopEdgeSummon: (() -> Unit)? = null

    @Volatile
    var isImeVisible: Boolean = false
        private set

    private var cursorEnabled = false
    private var cursorAutoHidden = false
    private var cursorX = 0f
    private var cursorY = 0f
    private var cursorInitialized = false

    private val autoHideCursorRunnable = Runnable {
        if (cursorEnabled && isInFullscreenMode) {
            cursorAutoHidden = true
            if (!isExplicitMouseMode) {
                fullscreenCursorActive = false
            }
            invalidate()
        }
    }

    private var dpadX = 0
    private var dpadY = 0
    private var moveHoldStartMs = 0L
    private var lastFrameMs = 0L
    private var topEdgePushAccumMs = 0L
    private var isMoving = false
    private var innerCanScrollUp = false
    private var lastInnerScrollCheckMs = 0L
    private var pendingClickUpRunnable: Runnable? = null

    private val density = resources.displayMetrics.density
    private val cursorRadiusPx = 6.5f * density
    private val edgeMarginPx = 36f * density
    private val baseSpeedPxPerSec = 240f * density
    private val maxSpeedPxPerSec = 780f * density
    private val tapNudgePx = 8f * density
    private val holdGlideDelayMs = 110L

    private val vScrollFactorPx: Float =
        ViewConfigurationCompat.getScaledVerticalScrollFactor(ViewConfiguration.get(context), context)
            .let { if (it > 0f) it else 64f * density }
    private val hScrollFactorPx: Float =
        ViewConfigurationCompat.getScaledHorizontalScrollFactor(ViewConfiguration.get(context), context)
            .let { if (it > 0f) it else 64f * density }

    private val scrollPointerProps = arrayOf(
        MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
    )
    private val scrollPointerCoords = arrayOf(MotionEvent.PointerCoords())
    private val hoverPointerProps = arrayOf(
        MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
    )
    private val hoverPointerCoords = arrayOf(MotionEvent.PointerCoords())
    private var lastFsRevealMs = 0L

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 0, 0, 0)
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 241, 245, 249)
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 56, 189, 248)
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(255, 14, 165, 233)
        style = Paint.Style.FILL
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!cursorEnabled || !isMoving || (dpadX == 0 && dpadY == 0)) {
                isMoving = false
                return
            }
            val now = SystemClock.uptimeMillis()
            val elapsedSinceHold = (now - moveHoldStartMs).coerceAtLeast(0L)
            if (elapsedSinceHold < holdGlideDelayMs) {
                lastFrameMs = now
                postOnAnimation(this)
                return
            }
            val dtSec = ((now - lastFrameMs).coerceIn(1L, 48L)) / 1000f
            lastFrameMs = now

            val heldSec = (elapsedSinceHold - holdGlideDelayMs) / 1000f
            val accelFraction = min(1f, heldSec / 0.65f)
            val speed = baseSpeedPxPerSec + (maxSpeedPxPerSec - baseSpeedPxPerSec) * accelFraction * accelFraction
            val step = speed * dtSec

            moveCursorAndScroll(dpadX * step, dpadY * step, dtMs = (dtSec * 1000f).toLong())
            invalidate()
            postOnAnimation(this)
        }
    }

    init {
        setWillNotDraw(false)
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        addView(
            webView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            fullscreenHost,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val imeOpen = insets.isVisible(WindowInsetsCompat.Type.ime())
            if (isImeVisible != imeOpen) {
                isImeVisible = imeOpen
                if (imeOpen) stopMovement()
                invalidate()
            }
            ViewCompat.onApplyWindowInsets(view, insets)
        }
    }

    fun setCursorEnabled(enabled: Boolean) {
        if (cursorEnabled == enabled) return
        cursorEnabled = enabled
        if (!enabled) {
            stopMovement()
            cancelAutoHideCursor()
        } else {
            cursorAutoHidden = false
            if (!cursorInitialized && width > 0 && height > 0) {
                cursorX = width * 0.5f
                cursorY = height * 0.45f
                cursorInitialized = true
            }
            if (isInFullscreenMode) {
                scheduleAutoHideCursor()
            }
        }
        invalidate()
    }

    private fun revealAndRescheduleAutoHide() {
        val wasHidden = cursorAutoHidden
        cursorAutoHidden = false
        if (wasHidden) invalidate()
        if (isInFullscreenMode) {
            if (wasHidden) {
                notifyFullscreenCursorActivity(cursorX, cursorY, force = true)
            }
            scheduleAutoHideCursor()
        } else {
            cancelAutoHideCursor()
        }
    }

    private fun scheduleAutoHideCursor() {
        removeCallbacks(autoHideCursorRunnable)
        postDelayed(autoHideCursorRunnable, 2500L)
    }

    private fun cancelAutoHideCursor() {
        removeCallbacks(autoHideCursorRunnable)
        cursorAutoHidden = false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!cursorInitialized && w > 0 && h > 0) {
            cursorX = w * 0.5f
            cursorY = h * 0.45f
            cursorInitialized = true
        } else if (w > 0 && h > 0) {
            cursorX = cursorX.coerceIn(0f, w.toFloat())
            cursorY = cursorY.coerceIn(0f, h.toFloat())
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!cursorEnabled || isImeVisible) return false

        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (isInFullscreenMode &&
                        (event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)
                    ) {
                        fullscreenCursorActive = true
                    }
                    revealAndRescheduleAutoHide()
                    val newDx = when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> -1
                        KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                        else -> dpadX
                    }
                    val newDy = when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> -1
                        KeyEvent.KEYCODE_DPAD_DOWN -> 1
                        else -> dpadY
                    }
                    if (!isMoving || newDx != dpadX || newDy != dpadY) {
                        dpadX = newDx
                        dpadY = newDy
                        if (event.repeatCount == 0) {
                            moveHoldStartMs = SystemClock.uptimeMillis()
                            topEdgePushAccumMs = 0L
                            moveCursorAndScroll(dpadX * tapNudgePx, dpadY * tapNudgePx, dtMs = 16L)
                            invalidate()
                        }
                        if (!isMoving) {
                            isMoving = true
                            lastFrameMs = SystemClock.uptimeMillis()
                            postOnAnimation(tickRunnable)
                        }
                    }
                    return true
                } else if (event.action == KeyEvent.ACTION_UP) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> dpadX = 0
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            dpadY = 0
                            topEdgePushAccumMs = 0L
                        }
                    }
                    if (dpadX == 0 && dpadY == 0) {
                        stopMovement()
                    }
                    return true
                }
            }

            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    revealAndRescheduleAutoHide()
                    performCursorClick()
                }
                return true
            }
        }
        return false
    }

    private fun stopMovement() {
        isMoving = false
        dpadX = 0
        dpadY = 0
        topEdgePushAccumMs = 0L
        innerCanScrollUp = false
        removeCallbacks(tickRunnable)
    }

    private fun moveCursorAndScroll(dx: Float, dy: Float, dtMs: Long) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)

        val prevX = cursorX
        val prevY = cursorY
        val nextX = cursorX + dx
        val nextY = cursorY + dy

        val isFullscreen = isInFullscreenMode

        // Edge horizontal scroll via native mouse wheel ACTION_SCROLL
        if (!isFullscreen) {
            if ((nextX < edgeMarginPx && dx < 0f) || (nextX > w - edgeMarginPx && dx > 0f)) {
                dispatchMouseWheelScroll(dx, 0f)
            }
        }

        // Edge vertical scroll via native mouse wheel ACTION_SCROLL + top-edge overlay summon
        val scrollDy = dy * 0.85f
        if (!isFullscreen && nextY < edgeMarginPx && dy < 0f) {
            dispatchMouseWheelScroll(0f, scrollDy)
            val rootCanScrollUp = webView.scrollY > 0 || webView.canScrollVertically(-1)
            if (rootCanScrollUp) {
                innerCanScrollUp = false
                topEdgePushAccumMs = 0L
            } else {
                val nowMs = SystemClock.uptimeMillis()
                if (nowMs - lastInnerScrollCheckMs >= 120L) {
                    lastInnerScrollCheckMs = nowMs
                    webView.evaluateJavascript(
                        WebViewScripts.buildCanScrollUpAtPointScript(cursorX / w, cursorY / h)
                    ) { res ->
                        innerCanScrollUp = (res == "\"1\"" || res == "1")
                    }
                }
                if (!innerCanScrollUp && cursorY <= 6f * density) {
                    topEdgePushAccumMs += dtMs
                    if (topEdgePushAccumMs >= 240L) {
                        stopMovement()
                        onTopEdgeSummon?.invoke()
                        return
                    }
                } else {
                    topEdgePushAccumMs = 0L
                }
            }
        } else if (!isFullscreen && nextY > h - edgeMarginPx && dy > 0f) {
            dispatchMouseWheelScroll(0f, scrollDy)
            topEdgePushAccumMs = 0L
        } else {
            topEdgePushAccumMs = 0L
        }

        val clampedX = nextX.coerceIn(0f, w - 1f)
        val clampedY = nextY.coerceIn(0f, h - 1f)
        cursorX = clampedX
        cursorY = clampedY
        if (abs(clampedX - prevX) > 0.25f || abs(clampedY - prevY) > 0.25f) {
            dispatchHover(clampedX, clampedY)
        }
    }

    private fun dispatchMouseWheelScroll(dxPx: Float, dyPx: Float) {
        if (dxPx == 0f && dyPx == 0f) return
        val now = SystemClock.uptimeMillis()
        val coords = scrollPointerCoords[0]
        coords.clear()
        coords.x = cursorX
        coords.y = cursorY
        coords.setAxisValue(MotionEvent.AXIS_VSCROLL, -dyPx / vScrollFactorPx)
        coords.setAxisValue(MotionEvent.AXIS_HSCROLL, dxPx / hScrollFactorPx)

        val ev = MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_SCROLL,
            1,
            scrollPointerProps,
            scrollPointerCoords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        var handled = false
        try {
            handled = webView.dispatchGenericMotionEvent(ev)
        } finally {
            ev.recycle()
        }
        if (!handled) {
            webView.scrollBy(dxPx.toInt(), dyPx.toInt())
        }
    }

    private fun dispatchHover(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val coords = hoverPointerCoords[0]
        coords.clear()
        coords.x = x
        coords.y = y
        val hover = MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_HOVER_MOVE,
            1,
            hoverPointerProps,
            hoverPointerCoords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        try {
            activeTouchTarget.dispatchGenericMotionEvent(hover)
        } finally {
            hover.recycle()
        }
        if (isInFullscreenMode) {
            notifyFullscreenCursorActivity(x, y)
        }
    }

    private fun notifyFullscreenCursorActivity(x: Float, y: Float, force: Boolean = false) {
        if (!isInFullscreenMode) return
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastFsRevealMs < 100L) return
        lastFsRevealMs = now
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        webView.evaluateJavascript(
            WebViewScripts.buildRevealVideoControlsScript(x / w, y / h),
            null
        )
    }

    private fun performCursorClick() {
        pendingClickUpRunnable?.let { pending ->
            removeCallbacks(pending)
            pending.run()
            pendingClickUpRunnable = null
        }

        val x = cursorX
        val y = cursorY
        val target = activeTouchTarget
        val skipImeCheck = isInFullscreenMode
        if (target !== fullscreenHost && !webView.hasFocus()) {
            webView.requestFocus(View.FOCUS_DOWN)
        }
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        target.dispatchTouchEvent(down)
        down.recycle()

        val upRunnable = object : Runnable {
            override fun run() {
                if (pendingClickUpRunnable === this) {
                    pendingClickUpRunnable = null
                }
                val upTime = SystemClock.uptimeMillis()
                val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, y, 0).apply {
                    source = InputDevice.SOURCE_TOUCHSCREEN
                }
                target.dispatchTouchEvent(up)
                up.recycle()

                if (!skipImeCheck) {
                    // Verify if an editable HTML input received focus; open TV IME only if not already visible
                    postDelayed({
                        webView.evaluateJavascript(WebViewScripts.INPUT_FOCUS_CHECK_SCRIPT) { result ->
                            if ((result == "\"true\"" || result == "true") && !isImeVisible) {
                                if (!webView.hasFocus()) {
                                    webView.requestFocus()
                                }
                                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                imm?.showSoftInput(webView, 0)
                            }
                        }
                    }, 140L)
                }
            }
        }
        pendingClickUpRunnable = upRunnable
        postDelayed(upRunnable, 25L)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!cursorEnabled || !cursorInitialized || isImeVisible || cursorAutoHidden) return

        canvas.drawCircle(cursorX + 1f * density, cursorY + 1.5f * density, cursorRadiusPx + 1f * density, shadowPaint)
        canvas.drawCircle(cursorX, cursorY, cursorRadiusPx, fillPaint)
        canvas.drawCircle(cursorX, cursorY, cursorRadiusPx, ringPaint)
        canvas.drawCircle(cursorX, cursorY, 1.6f * density, dotPaint)
    }

    override fun onDetachedFromWindow() {
        pendingClickUpRunnable?.let { removeCallbacks(it) }
        pendingClickUpRunnable = null
        stopMovement()
        cancelAutoHideCursor()
        super.onDetachedFromWindow()
    }
}
