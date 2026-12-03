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
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.min

/**
 * Hosts WebView's hardware fullscreen [customView] directly above WebView while letting the
 * virtual cursor hide completely ([View.GONE]) after 2.5s of inactivity for zero video stutter.
 */
class FullscreenVideoHost(
    context: Context,
    private val customView: View,
    private val onInterceptCursorClick: ((x: Float, y: Float) -> Boolean)? = null,
    private val onFullscreenUserActivity: (() -> Unit)? = null
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val cursorRadiusPx = 6.5f * density
    private val tapNudgePx = 8f * density
    private val baseSpeedPxPerSec = 240f * density
    private val maxSpeedPxPerSec = 780f * density
    private val holdGlideDelayMs = 110L

    private var cursorX = 0f
    private var cursorY = 0f
    private var cursorInitialized = false

    private var dpadX = 0
    private var dpadY = 0
    private var isMoving = false
    private var lastFrameMs = 0L
    private var moveHoldStartMs = 0L

    private var pendingClickUpRunnable: Runnable? = null

    private val hoverPointerProps = arrayOf(
        MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        }
    )
    private val hoverPointerCoords = arrayOf(MotionEvent.PointerCoords())

    private val cursorOverlay = CursorOverlayView(context).apply {
        visibility = View.GONE
    }

    private val autoHideCursorRunnable = Runnable {
        cursorOverlay.visibility = View.GONE
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isMoving) return
            if (dpadX == 0 && dpadY == 0) {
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

            moveCursor(dpadX * step, dpadY * step)
            cursorOverlay.invalidate()
            postOnAnimation(this)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(
            customView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        addView(
            cursorOverlay,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!cursorInitialized && w > 0 && h > 0) {
            cursorX = w * 0.5f
            cursorY = h * 0.5f
            cursorInitialized = true
        } else if (w > 0 && h > 0) {
            cursorX = cursorX.coerceIn(0f, (w - 1).toFloat())
            cursorY = cursorY.coerceIn(0f, (h - 1).toFloat())
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    revealAndScheduleAutoHide()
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
                            moveCursor(dpadX * tapNudgePx, dpadY * tapNudgePx)
                            cursorOverlay.invalidate()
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
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> dpadY = 0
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
                    revealAndScheduleAutoHide()
                    performCursorClick()
                }
                return true
            }
        }
        return false
    }

    private fun revealAndScheduleAutoHide() {
        if (!cursorInitialized && width > 0 && height > 0) {
            cursorX = width * 0.5f
            cursorY = height * 0.5f
            cursorInitialized = true
        }
        if (cursorOverlay.visibility != View.VISIBLE) {
            cursorOverlay.visibility = View.VISIBLE
        }
        onFullscreenUserActivity?.invoke()
        removeCallbacks(autoHideCursorRunnable)
        postDelayed(autoHideCursorRunnable, AUTO_HIDE_MS)
    }

    private fun stopMovement() {
        isMoving = false
        dpadX = 0
        dpadY = 0
        removeCallbacks(tickRunnable)
    }

    private fun moveCursor(dx: Float, dy: Float) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val prevX = cursorX
        val prevY = cursorY
        val nextX = (cursorX + dx).coerceIn(0f, w - 1f)
        val nextY = (cursorY + dy).coerceIn(0f, h - 1f)
        cursorX = nextX
        cursorY = nextY
        if (abs(nextX - prevX) > 0.25f || abs(nextY - prevY) > 0.25f) {
            dispatchHover(nextX, nextY)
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
            customView.dispatchGenericMotionEvent(hover)
        } finally {
            hover.recycle()
        }
    }

    private fun performCursorClick() {
        pendingClickUpRunnable?.let { pending ->
            removeCallbacks(pending)
            pending.run()
            pendingClickUpRunnable = null
        }

        val x = cursorX
        val y = cursorY
        if (onInterceptCursorClick?.invoke(x, y) == true) {
            return
        }

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        customView.dispatchTouchEvent(down)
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
                customView.dispatchTouchEvent(up)
                up.recycle()
            }
        }
        pendingClickUpRunnable = upRunnable
        postDelayed(upRunnable, 25L)
    }

    override fun onDetachedFromWindow() {
        pendingClickUpRunnable?.let { removeCallbacks(it) }
        pendingClickUpRunnable = null
        stopMovement()
        removeCallbacks(autoHideCursorRunnable)
        super.onDetachedFromWindow()
    }

    private inner class CursorOverlayView(context: Context) : View(context) {
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 56, 189, 248)
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * density
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 241, 245, 249)
            style = Paint.Style.FILL
        }
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 0, 0, 0)
            style = Paint.Style.FILL
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(255, 14, 165, 233)
            style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            if (!cursorInitialized) return
            canvas.drawCircle(cursorX + 1f * density, cursorY + 1.5f * density, cursorRadiusPx + 1f * density, shadowPaint)
            canvas.drawCircle(cursorX, cursorY, cursorRadiusPx, fillPaint)
            canvas.drawCircle(cursorX, cursorY, cursorRadiusPx, ringPaint)
            canvas.drawCircle(cursorX, cursorY, 1.6f * density, dotPaint)
        }
    }

    companion object {
        private const val AUTO_HIDE_MS = 2500L
    }
}
