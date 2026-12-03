package com.obsidian.tvbrowser.player

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.CookieManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import com.obsidian.tvbrowser.R
import org.json.JSONObject
import java.util.Collections
import java.util.Locale
import java.util.TreeMap
import java.util.regex.Pattern
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exact 1:1 port of AnantPlay's native player (`me.champdev.weblock.PlayerActivity`):
 * - SurfaceView / TextureView hardware pipeline + c2.goldfish adaptive fix
 * - Per-request CookieManager + exact Referer/Origin/User-Agent headers + AnantUnpng unwrapper
 * - Auto-hiding top/center/bottom HUD with #FF3B5C SeekBar, action chips, floating tip badge
 * - 340dp right-edge `#FA16131C` sheets for Servers, Quality, Audio, Sub/Dub, Subtitles & More
 * - Exact TV remote key handling (OK play/pause, Left/Right debounced seek, Up HUD, Down row)
 */
@OptIn(UnstableApi::class)
class AnantPlayerActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var player: ExoPlayer? = null
    private lateinit var surface: SurfaceView
    private lateinit var texture: TextureView
    private var onTexture = false

    private lateinit var rootLayout: FrameLayout
    private lateinit var controls: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private lateinit var chipRow: LinearLayout

    private lateinit var subtitleView: TextView
    private lateinit var titleView: TextView
    private lateinit var epLineView: TextView
    private lateinit var timeView: TextView
    private lateinit var timeTotalView: TextView
    private lateinit var noticeView: TextView
    private lateinit var tipView: TextView
    private var tipFor: View? = null

    private lateinit var spinner: ProgressBar
    private lateinit var playPauseBtn: ImageView
    private lateinit var rewBtn: View
    private lateinit var fwdBtn: View
    private lateinit var seekBar: SeekBar

    private lateinit var gestureBox: LinearLayout
    private lateinit var gestureIcon: ImageView
    private lateinit var gestureFill: View
    private lateinit var gestureText: TextView

    private val chips = ArrayList<LinearLayout>()
    private lateinit var chipPrev: LinearLayout
    private lateinit var chipNext: LinearLayout
    private lateinit var chipDub: LinearLayout
    private lateinit var chipServers: LinearLayout
    private lateinit var chipQuality: LinearLayout
    private lateinit var chipAudio: LinearLayout
    private lateinit var chipSubs: LinearLayout
    private lateinit var chipMore: LinearLayout

    private var baseKey: String = ""
    private var streamUrl: String = ""
    private var streamUa: String = DEFAULT_UA
    private var streamHeaders: Map<String, String> = emptyMap()

    private var dragging = false
    private var pendingSeekMs = -1L
    private var videoRatio = 0f
    private var hideAt = 0L
    private var chipLayoutKey = ""
    private var cutTop = 0
    private var cutRight = 0
    private var readyAt = 0L
    private var startedAt = 0L

    private var zoom = 0 // 0=Fit, 1=Fill, 2=Stretch
    private var barX = -1f
    private var barY = -1f

    private var boostDb = 0
    private var booster: LoudnessEnhancer? = null

    @Volatile
    private var measuredFps = 0f
    private var shownFps = 0f
    private var fpsLastUs = -1L
    private var fpsMinGapUs = Long.MAX_VALUE
    private var fpsFrames = 0

    private var downX = 0f
    private var downY = 0f
    private var startLevel = 0f
    private var swipeKind = 0
    private var taps: GestureDetector? = null
    private var holding = 0
    private var heldSpeed = 1f
    private var backTo = 0L

    private val hideNoticeRunnable = Runnable {
        if (::noticeView.isInitialized) {
            noticeView.visibility = View.GONE
        }
    }

    private val commitSeekRunnable = Runnable { commitSeek() }

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            update()
            if (kotlin.math.round(measuredFps) != kotlin.math.round(shownFps)) {
                shownFps = measuredFps
                refreshChips()
            }
            mainHandler.postDelayed(this, 500L)
        }
    }

    private val backStepRunnable = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (holding != -1) return
            backTo = max(0L, backTo - 500L)
            p.seekTo(backTo)
            if (backTo > 0L) {
                mainHandler.postDelayed(this, 250L)
            }
        }
    }

    private val barLoopRunnable = object : Runnable {
        override fun run() {
            if (zoom == 0 || isFinishing || isDestroyed) return
            mainHandler.postDelayed(this, 2000L)
            val p = player ?: return
            if (!p.isPlaying) return
            if (onTexture) {
                val bmp = if (texture.isAvailable) texture.getBitmap(160, 90) else null
                if (bmp != null) bars(bmp)
                return
            }
            if (surface.width == 0 || !surface.holder.surface.isValid) return
            val bmp = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
            try {
                PixelCopy.request(
                    surface,
                    bmp,
                    { res -> if (res == PixelCopy.SUCCESS) bars(bmp) },
                    mainHandler
                )
            } catch (_: RuntimeException) {
            }
        }
    }

    private val fpsMeter = VideoFrameMetadataListener { ptsUs, _, _, _ ->
        val gap = ptsUs - fpsLastUs
        fpsLastUs = ptsUs
        if (gap in 4_001L..199_999L) {
            fpsMinGapUs = min(fpsMinGapUs, gap)
        }
        if (++fpsFrames < 40 || fpsMinGapUs == Long.MAX_VALUE) return@VideoFrameMetadataListener
        val fps = 1_000_000f / fpsMinGapUs
        var best = fps
        for (r in RATES) {
            if (abs(r - fps) / r < 0.03f) {
                best = r
                break
            }
        }
        measuredFps = max(measuredFps, best)
        fpsMinGapUs = Long.MAX_VALUE
        fpsFrames = 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrBlank()) {
            finish()
            return
        }
        baseKey = AnantSniffer.path(url)
        AnantPlayerPrefs.subDelayMs = 0L
        boostDb = AnantPlayerPrefs.getSoundBoostDb(this)

        buildUi()
        startPlayer(url)
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun rounded(color: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
        }

    private fun circle(iconRes: Int, sizeDp: Int, click: () -> Unit): ImageView {
        val b = ImageView(this)
        b.setImageResource(iconRes)
        b.setColorFilter(Color.WHITE)
        val pad = dp(sizeDp / 6f)
        b.setPadding(pad, pad, pad, pad)
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x40000000)
        }
        b.background = bg
        b.isFocusable = false
        b.setOnClickListener { click() }
        b.layoutParams = LinearLayout.LayoutParams(dp(sizeDp.toFloat()), dp(sizeDp.toFloat()))
        return b
    }

    private fun skipButton(iconRes: Int, ms: Long): View {
        val b = circle(iconRes, 52) { seekBy(ms) }
        val ll = LinearLayout.LayoutParams(dp(52f), dp(52f))
        ll.setMargins(dp(20f), 0, dp(20f), 0)
        b.layoutParams = ll
        return b
    }

    private fun chip(iconRes: Int, action: () -> Unit): LinearLayout {
        val t = LinearLayout(this)
        t.gravity = Gravity.CENTER
        val img = ImageView(this)
        img.setImageResource(iconRes)
        img.setColorFilter(Color.WHITE)
        t.addView(img, LinearLayout.LayoutParams(dp(24f), dp(24f)))

        val focused = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x40FFFFFF)
            setStroke(dp(2f), Color.WHITE)
        }
        val pressed = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x33FFFFFF)
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
        }
        t.background = states
        t.isClickable = true
        t.isFocusable = false
        t.setOnClickListener {
            showControls()
            action()
        }
        t.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) {
                showTip(v)
            } else if (!inRow()) {
                tipView.visibility = View.GONE
            }
        }
        chips.add(t)
        return t
    }

    private fun badge(text: String): Drawable {
        val w = dp(30f)
        val h = dp(20f)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), dp(4f).toFloat(), dp(4f).toFloat(), p)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        p.textSize = dp(11f).toFloat()
        p.textAlign = Paint.Align.CENTER
        p.letterSpacing = 0.04f
        val fm = p.fontMetrics
        c.drawText(text, w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, p)
        return BitmapDrawable(resources, b)
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        rootLayout = root
        root.setBackgroundColor(Color.BLACK)
        root.defaultFocusHighlightEnabled = false

        surface = SurfaceView(this)
        root.addView(surface, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))

        texture = TextureView(this).apply { visibility = View.GONE }
        root.addView(texture, FrameLayout.LayoutParams(-1, -1))

        root.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            fit()
            if (r - l != or - ol) {
                subtitleView.maxWidth = (r - l) * 3 / 4
            }
        }

        subtitleView = TextView(this).apply {
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
            setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            visibility = View.GONE
        }
        root.addView(
            subtitleView,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        )
        placeSubtitle()

        spinner = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(ACCENT)
        }
        root.addView(spinner, FrameLayout.LayoutParams(dp(56f), dp(56f), Gravity.CENTER))

        noticeView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setBackgroundColor(0xAA000000.toInt())
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            visibility = View.GONE
        }
        val np = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        np.topMargin = dp(80f)
        root.addView(noticeView, np)

        // Gesture brightness/volume indicator
        gestureBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(18f).toFloat()
                setColor(0xB0000000.toInt())
            }
            visibility = View.GONE
        }
        gestureIcon = ImageView(this).apply { setColorFilter(Color.WHITE) }
        gestureBox.addView(gestureIcon, LinearLayout.LayoutParams(dp(28f), dp(28f)))

        val track = FrameLayout(this).apply {
            background = rounded(0x40FFFFFF, dp(4f).toFloat())
        }
        gestureFill = View(this).apply {
            background = rounded(ACCENT, dp(4f).toFloat())
        }
        track.addView(gestureFill, FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM))
        val gp = LinearLayout.LayoutParams(dp(8f), dp(GESTURE_BAR_DP.toFloat()))
        gp.topMargin = dp(10f)
        gestureBox.addView(track, gp)

        gestureText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, dp(6f), 0, 0)
            isSingleLine = true
            gravity = Gravity.CENTER
        }
        gestureBox.addView(gestureText, LinearLayout.LayoutParams(dp(48f), -2))
        root.addView(gestureBox, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Overlay HUD
        val overlay = FrameLayout(this)
        controls = overlay

        val pad = dp(16f)
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(10f), pad, dp(26f))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xCC000000.toInt(), 0x00000000)
            )
        }
        topBar = top
        val backBtn = circle(R.drawable.ic_ap_back, 48) { finishWithBack() }
        top.addView(backBtn)

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4f), 0, 0, 0)
        }
        titleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            text = cleanTitle(intent.getStringExtra(EXTRA_TITLE).orEmpty())
        }
        titles.addView(titleView)

        epLineView = TextView(this).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 13f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2f), 0, 0)
            visibility = View.GONE
        }
        titles.addView(epLineView)
        top.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        overlay.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        // Center cluster: -10  PLAY  +10
        val cluster = LinearLayout(this).apply { gravity = Gravity.CENTER }
        rewBtn = skipButton(R.drawable.ic_ap_replay, -10_000L)
        playPauseBtn = circle(R.drawable.ic_ap_play, 68) { toggle() }
        fwdBtn = skipButton(R.drawable.ic_ap_forward, 10_000L)
        cluster.addView(rewBtn)
        cluster.addView(playPauseBtn)
        cluster.addView(fwdBtn)
        overlay.addView(cluster, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Bottom seekbar + chip row
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(30f), pad, dp(10f))
            clipChildren = false
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00000000, 0xCC000000.toInt())
            )
        }
        bottomBar = bar

        val seekRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        timeView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 0, dp(10f), 0)
        }
        seekRow.addView(timeView)

        seekBar = SeekBar(this).apply {
            isFocusable = false
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(ACCENT)
            secondaryProgressTintList = ColorStateList.valueOf(0x66FFFFFF)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) {
                    if (user) pendingSeekMs = p.toLong()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {
                    dragging = true
                }
                override fun onStopTrackingTouch(s: SeekBar?) {
                    dragging = false
                    commitSeek()
                }
            })
        }
        seekRow.addView(seekBar, LinearLayout.LayoutParams(0, -2, 1f))

        timeTotalView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(10f), 0, 0, 0)
        }
        seekRow.addView(timeTotalView)
        bar.addView(seekRow)

        chipRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4f), 0, dp(4f))
            clipChildren = false
            clipToPadding = false
        }
        chipPrev = chip(R.drawable.ic_ap_prev) { /* reserved for episode prev */ }
        chipNext = chip(R.drawable.ic_ap_next) { /* reserved for episode next */ }
        chipQuality = chip(R.drawable.ic_ap_quality) { pickQuality() }
        chipAudio = chip(R.drawable.ic_ap_language) {
            val tracks = player?.currentTracks ?: Tracks.EMPTY
            pickTrack(tracks, C.TRACK_TYPE_AUDIO, "Audio", false)
        }
        chipDub = chip(R.drawable.ic_ap_language) { pickSubDub() }
        chipServers = chip(R.drawable.ic_ap_servers) { pickServer() }
        chipSubs = chip(R.drawable.ic_ap_subs) {
            val tracks = player?.currentTracks ?: Tracks.EMPTY
            pickTrack(tracks, C.TRACK_TYPE_TEXT, "Subtitles", true)
        }
        chipMore = chip(R.drawable.ic_ap_tune) { more() }

        bar.addView(chipRow, LinearLayout.LayoutParams(-1, -2))
        overlay.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        tipView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = rounded(0xFF16131C.toInt(), dp(8f).toFloat())
            visibility = View.GONE
        }
        overlay.addView(tipView, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))

        root.setOnApplyWindowInsetsListener { _, insets ->
            var l = 0
            var t = 0
            var r = 0
            var bt = 0
            if (Build.VERSION.SDK_INT >= 28) {
                insets.displayCutout?.let { dc ->
                    l = dc.safeInsetLeft
                    t = dc.safeInsetTop
                    r = dc.safeInsetRight
                    bt = dc.safeInsetBottom
                }
            }
            cutTop = t
            cutRight = r
            val pad2 = dp(16f)
            topBar.setPadding(dp(4f) + l, dp(10f) + t, pad2 + r, dp(26f))
            bottomBar.setPadding(pad2 + l, dp(30f), pad2 + r, dp(10f) + bt)
            insets
        }
        root.setOnClickListener {
            if (controls.visibility == View.VISIBLE) hideControls() else showControls()
        }
        root.setOnTouchListener { v, ev -> swipe(v, ev) }

        setContentView(root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, root)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun startPlayer(url: String) {
        val parsedHeaders = HashMap<String, String>()
        var ua = DEFAULT_UA
        val headersJson = intent.getStringExtra(EXTRA_HEADERS)
        if (!headersJson.isNullOrBlank()) {
            try {
                val obj = JSONObject(headersJson)
                val it = obj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    val v = obj.optString(k)
                    if (k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) {
                        ua = v
                    } else if (v.isNotBlank()) {
                        parsedHeaders[k] = v
                    }
                }
            } catch (_: Exception) {
            }
        }
        streamUa = ua
        streamHeaders = parsedHeaders
        streamUrl = url

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setDefaultRequestProperties(parsedHeaders)

        // Dynamic per-host WebView CookieManager injection (exact AnantPlay pattern)
        val cookieDataSource: DataSource.Factory = ResolvingDataSource.Factory(httpFactory) { spec ->
            val cookie = runCatching { CookieManager.getInstance().getCookie(spec.uri.toString()) }
                .getOrNull()
            if (cookie.isNullOrEmpty()) {
                spec
            } else {
                spec.withAdditionalHeaders(Collections.singletonMap("Cookie", cookie))
            }
        }
        val unwrappedFactory = DataSource.Factory { AnantUnpng.UnwrappedDataSource(cookieDataSource.createDataSource()) }
        val dataFactory = DefaultDataSource.Factory(this, unwrappedFactory)

        val dash = intent.getBooleanExtra(EXTRA_DASH, false)
        val cleanPath = AnantSniffer.path(url)
        val mime = when {
            dash -> MimeTypes.APPLICATION_MPD
            cleanPath.endsWith(".flv") -> MimeTypes.VIDEO_FLV
            cleanPath.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
            else -> MimeTypes.APPLICATION_M3U8
        }
        val itemBuilder = MediaItem.Builder().setUri(url)
        if (mime.isNotEmpty()) {
            itemBuilder.setMimeType(mime)
        }

        val subs = ArrayList<MediaItem.SubtitleConfiguration>()
        val foundSubs = intent.getStringArrayListExtra(EXTRA_SUBS) ?: arrayListOf()
        val labelsObj = runCatching {
            JSONObject(intent.getStringExtra(EXTRA_SUB_LABELS).orEmpty())
        }.getOrElse { JSONObject() }

        for (i in foundSubs.indices) {
            val s = foundSubs[i]
            val label = labelsObj.optString(s).trim()
            val subPath = AnantSniffer.path(s)
            val subMime = if (subPath.endsWith(".srt")) {
                MimeTypes.APPLICATION_SUBRIP
            } else {
                MimeTypes.TEXT_VTT
            }
            val lang = inferLanguageCode(s, label)
            val displayLabel = label.ifEmpty { "Subtitle ${i + 1}" }
            subs.add(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(s))
                    .setMimeType(subMime)
                    .apply { if (!lang.isNullOrBlank()) setLanguage(lang) }
                    .setLabel(displayLabel)
                    .build()
            )
        }
        itemBuilder.setSubtitleConfigurations(subs)

        // Custom text renderers apply AnantPlayerPrefs.subDelayMs timing offset
        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>
            ) {
                val from = out.size
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out)
                for (i in from until out.size) {
                    val inner = out[i]
                    out[i] = object : ForwardingRenderer(inner) {
                        override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
                            super.render(positionUs - AnantPlayerPrefs.subDelayMs * 1000L, elapsedRealtimeUs)
                        }

                        override fun resetPosition(positionUs: Long, joining: Boolean) {
                            super.resetPosition(positionUs - AnantPlayerPrefs.subDelayMs * 1000L, joining)
                        }
                    }
                }
            }
        }
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(MediaCodecSelector { mimeType, secure, tunneling ->
                decoders(mimeType, secure, tunneling)
            })

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 60_000, 2_500, 4_000)
            .build()

        val exo = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataFactory))
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(loadControl)
            .build()

        exo.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        exo.setVideoSurfaceView(surface)
        exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        exo.setVideoFrameMetadataListener(fpsMeter)

        val audioSession = (getSystemService(AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
        exo.audioSessionId = audioSession
        applyBoost()

        // Unlock up to 4K (3840x2160) on hardware, keep side-loaded subtitles off by default
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setPreferredAudioLanguages(*preferredAudioLanguages())
            .setMaxVideoSize(3840, 2160)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY && readyAt == 0L) {
                    readyAt = SystemClock.elapsedRealtime()
                    AnantPlayerPrefs.setPageOnly(this@AnantPlayerActivity, streamUrl, false)
                }
                spinner.visibility = if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (state == Player.STATE_ENDED) {
                    AnantSessionBus.resumeMap.remove(baseKey)
                    finish()
                    return
                }
                update()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                update()
                if (isPlaying) {
                    hideAt = System.currentTimeMillis() + 3500L
                } else {
                    showControls()
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                measuredFps = 0f
                fpsMinGapUs = Long.MAX_VALUE
                fpsFrames = 0
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    if (abs(ratio - videoRatio) > 0.01f) {
                        barX = -1f
                        barY = -1f
                    }
                    videoRatio = ratio
                }
                fit()
                refreshChips()
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshChips()
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                refreshChips()
            }

            override fun onCues(cueGroup: CueGroup) {
                showCues(cueGroup)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "playback error", error)
                var refused = false
                var status = 0
                var c: Throwable? = error.cause
                while (c != null) {
                    when (c) {
                        is HttpDataSource.InvalidResponseCodeException -> {
                            refused = refused || c.responseCode == 401 || c.responseCode == 403
                            status = c.responseCode
                        }
                        is androidx.media3.common.ParserException -> {
                            refused = refused || c.contentIsMalformed
                        }
                    }
                    c = c.cause
                }
                val detail = if (status > 0) "HTTP $status" else error.errorCodeName
                Toast.makeText(
                    this@AnantPlayerActivity,
                    "Can't play stream ($detail)",
                    Toast.LENGTH_LONG
                ).show()
                setResult(
                    RESULT_FAILED,
                    Intent().putExtra(EXTRA_REFUSED, refused && readyAt == 0L)
                )
                finish()
            }
        })

        player = exo

        var startAt = AnantSessionBus.consumeCarryPosition()
        if (startAt == null) {
            startAt = AnantSessionBus.resumeMap[baseKey]
        }
        startedAt = startAt ?: 0L
        if (startedAt > 10_000L) {
            say("Resumed at ${clock(startedAt)}")
            exo.setMediaItem(itemBuilder.build(), startedAt)
        } else {
            exo.setMediaItem(itemBuilder.build())
        }
        exo.prepare()
        exo.play()
        refreshChips()
        showControls()
        mainHandler.post(tickRunnable)
    }

    private fun preferredAudioLanguages(): Array<String> {
        val set = AnantPlayerPrefs.getAudioLang(this)
        val device = Locale.getDefault().language
        return when {
            set == ORIGINAL_LANG -> emptyArray()
            set.isEmpty() || set == device -> arrayOf(device)
            else -> arrayOf(set, device)
        }
    }

    private fun showCues(group: CueGroup) {
        val sb = StringBuilder()
        for (cue in group.cues) {
            val txt = cue.text ?: continue
            if (sb.isNotEmpty()) sb.append('\n')
            val at = sb.length
            sb.append(txt)
            var i = at
            while (i < sb.length - 1) {
                if (sb[i] == '\n' && sb[i + 1] != '-' && sb[i + 1] != '\u2013') {
                    sb.setCharAt(i, ' ')
                }
                i++
            }
        }
        subtitleView.text = sb
        subtitleView.visibility = if (sb.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun placeSubtitle() {
        val sizePct = AnantPlayerPrefs.getSubSizePct(this)
        val bgPct = AnantPlayerPrefs.getSubBgPct(this)
        val color = AnantPlayerPrefs.getSubColor(this)
        val offsetDp = AnantPlayerPrefs.getSubOffsetDp(this)
        subtitleView.textSize = 22f * sizePct / 100f
        subtitleView.setBackgroundColor((bgPct * 255 / 100) shl 24)
        subtitleView.setTextColor(color)
        val lp = subtitleView.layoutParams as FrameLayout.LayoutParams
        lp.bottomMargin = dp((20 + max(0, offsetDp)).toFloat())
        subtitleView.layoutParams = lp
    }

    private fun fit() {
        val root = surface.parent as? View ?: return
        val w = root.width
        val h = root.height
        if (w == 0 || h == 0 || (videoRatio <= 0f && zoom != 2)) return
        val r = if (videoRatio > 0f) videoRatio else (w.toFloat() / h.toFloat())
        var vw = w
        var vh = h
        if (zoom == 1) {
            val k = max(
                w / (r * (1f - 2f * max(0f, barX))),
                h / (1f - 2f * max(0f, barY))
            )
            vw = (r * k).roundToInt()
            vh = k.roundToInt()
        } else if (zoom == 2) {
            vw = (w / (1f - 2f * max(0f, barX))).roundToInt()
            vh = (h / (1f - 2f * max(0f, barY))).roundToInt()
        } else {
            vh = (w / r).roundToInt()
            if (vh > h) {
                vh = h
                vw = (h * r).roundToInt()
            }
        }
        if (zoom != 0) {
            useTexture(true)
            val m = Matrix()
            m.setScale(vw / w.toFloat(), vh / h.toFloat(), w / 2f, h / 2f)
            texture.setTransform(m)
            return
        }
        useTexture(false)
        val lp = surface.layoutParams as FrameLayout.LayoutParams
        if (lp.width == vw && lp.height == vh) return
        surface.layoutParams = FrameLayout.LayoutParams(vw, vh, Gravity.CENTER)
    }

    private fun useTexture(on: Boolean) {
        val p = player ?: return
        if (on == onTexture) return
        onTexture = on
        (if (on) texture else surface).visibility = View.VISIBLE
        if (on) p.setVideoTextureView(texture) else p.setVideoSurfaceView(surface)
        (if (on) surface else texture).visibility = View.GONE
    }

    private fun bars(b: Bitmap) {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        val rows = IntArray(h)
        val cols = IntArray(w)
        b.getPixels(px, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val p = px[y * w + x]
                if (((p shr 16) and 255) + ((p shr 8) and 255) + (p and 255) > 3 * 28) {
                    rows[y]++
                    cols[x]++
                }
            }
        }
        val ny = barShare(rows, w)
        val nx = barShare(cols, h)
        val oy = barY
        val ox = barX
        if (ny >= 0f) barY = if (barY < 0f) ny else min(barY, ny)
        if (nx >= 0f) barX = if (barX < 0f) nx else min(barX, nx)
        if (abs(barY - oy) > 0.004f || abs(barX - ox) > 0.004f) fit()
    }

    private fun cycleZoom() {
        zoom = (zoom + 1) % ZOOM_LABELS.size
        if (zoom != 0) {
            mainHandler.removeCallbacks(barLoopRunnable)
            mainHandler.post(barLoopRunnable)
        }
        fit()
        say("Zoom: ${ZOOM_LABELS[zoom]}")
        refreshChips()
    }

    private fun applyBoost() {
        val p = player ?: return
        runCatching {
            if (boostDb <= 0) {
                booster?.enabled = false
                return
            }
            val le = booster ?: LoudnessEnhancer(p.audioSessionId).also { booster = it }
            le.setTargetGain(boostDb * 100)
            le.enabled = true
        }
    }

    private fun toggle() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
        showControls()
    }

    private fun seekBy(ms: Long) {
        val p = player ?: return
        val dur = p.duration
        val to = (if (pendingSeekMs >= 0L) pendingSeekMs else p.currentPosition) + ms
        pendingSeekMs = if (dur == C.TIME_UNSET) {
            max(0L, to)
        } else {
            max(0L, min(to, max(0L, dur - 1000L)))
        }
        mainHandler.removeCallbacks(commitSeekRunnable)
        mainHandler.postDelayed(commitSeekRunnable, 400L)
        say(clock(pendingSeekMs))
        showControls()
    }

    private fun commitSeek() {
        mainHandler.removeCallbacks(commitSeekRunnable)
        val p = player
        if (pendingSeekMs >= 0L && p != null) {
            p.seekTo(pendingSeekMs)
        }
        pendingSeekMs = -1L
        update()
    }

    private fun say(s: String, ms: Long = 1200L) {
        noticeView.text = s
        noticeView.visibility = View.VISIBLE
        mainHandler.removeCallbacks(hideNoticeRunnable)
        mainHandler.postDelayed(hideNoticeRunnable, ms)
    }

    private fun showControls() {
        controls.visibility = View.VISIBLE
        hideAt = System.currentTimeMillis() + if (inRow()) 8000L else 3500L
        refreshChips()
        update()
    }

    private fun hideControls() {
        tipView.visibility = View.GONE
        rowFocus(false)
        controls.visibility = View.GONE
    }

    private fun update() {
        val p = player ?: return
        val playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        playPauseBtn.setImageResource(if (playing) R.drawable.ic_ap_pause else R.drawable.ic_ap_play)
        val dur = p.duration
        val pos = if (pendingSeekMs >= 0L) pendingSeekMs else p.currentPosition
        val live = dur == C.TIME_UNSET || p.isCurrentMediaItemLive
        seekBar.visibility = if (live) View.INVISIBLE else View.VISIBLE
        rewBtn.visibility = if (live) View.GONE else View.VISIBLE
        fwdBtn.visibility = if (live) View.GONE else View.VISIBLE
        if (!live && !dragging) {
            seekBar.max = dur.toInt().coerceAtLeast(0)
            seekBar.progress = pos.toInt().coerceAtLeast(0)
            seekBar.secondaryProgress = p.bufferedPosition.toInt().coerceAtLeast(0)
        }
        if (live) {
            val on = SpannableString("\u25CF  LIVE")
            on.setSpan(ForegroundColorSpan(ACCENT), 0, 1, 0)
            timeView.text = on
        } else {
            timeView.text = clock(pos)
        }
        timeTotalView.text = if (live) "" else clock(dur)
        if (playing && controls.visibility == View.VISIBLE && !dragging &&
            hasWindowFocus() && System.currentTimeMillis() > hideAt
        ) {
            hideControls()
        }
    }

    private fun refreshChips() {
        val p = player ?: return
        val tracks = p.currentTracks
        val servers = AnantSessionBus.snapshotServers()
        val pageQualities = AnantSessionBus.snapshotQualities()
        val audios = AnantSessionBus.snapshotAudios()

        val curServer = servers.values.firstOrNull { it.active }?.label.orEmpty()
        showChip(
            chipServers,
            servers.isNotEmpty(),
            if (curServer.isEmpty()) "Servers" else "Server: $curServer"
        )

        var video = 0
        var audio = 0
        var text = 0
        var audioNow = ""
        var textNow: String? = null
        for (g in tracks.groups) {
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                when (g.type) {
                    C.TRACK_TYPE_VIDEO -> video++
                    C.TRACK_TYPE_AUDIO -> {
                        audio++
                        if (g.isTrackSelected(i)) {
                            audioNow = labelOf(g.getTrackFormat(i), "Audio", audio)
                        }
                    }
                    C.TRACK_TYPE_TEXT -> {
                        text++
                        if (g.isTrackSelected(i)) {
                            textNow = labelOf(g.getTrackFormat(i), "Subtitles", text)
                        }
                    }
                }
            }
        }

        val manual = p.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
        val vf = p.videoFormat
        val rate = if (vf != null && vf.frameRate > 0f) vf.frameRate else measuredFps
        val hLabel = if (vf == null) "" else qualityLabel(vf.height, rate)
        val pq = pageQualities.values.firstOrNull { it.active }?.label.orEmpty()

        if (video <= 1 && pageQualities.isNotEmpty()) {
            val qDesc = pq.ifEmpty { hLabel.ifEmpty { "Auto" } }
            showChip(chipQuality, true, "Quality: $qDesc")
        } else {
            val qDesc = when {
                manual -> hLabel.ifEmpty { "Auto" }
                hLabel.isEmpty() -> "Auto"
                else -> "Auto ($hLabel)"
            }
            showChip(chipQuality, video > 1, "Quality: $qDesc")
        }

        showChip(chipAudio, audio > 1, "Audio: $audioNow")
        val subsOn = textNow != null
        showChip(chipSubs, text > 0, "Subtitles: ${textNow ?: "Off"}")

        showChip(chipPrev, false, "")
        showChip(chipNext, false, "")

        val sd = subDubNow(audios)
        showChip(chipDub, audios.size >= 2, "Version: $sd")
        if (audios.size >= 2 && sd != chipDub.tag) {
            chipDub.tag = sd
            val img = chipDub.getChildAt(0) as ImageView
            val shortBadge = sd.ifEmpty { "SUB" }.take(3).uppercase(Locale.ROOT)
            img.setImageDrawable(badge(shortBadge))
            img.layoutParams.width = dp(30f)
            img.requestLayout()
        }

        showChip(chipMore, true, "More")

        val info = ArrayList<String>()
        val qInfo = pq.ifEmpty { hLabel }
        if (qInfo.isNotEmpty()) info.add(qInfo)
        if (audio > 1 && audioNow.isNotEmpty()) info.add(audioNow)
        if (audios.size >= 2 && sd.isNotEmpty()) info.add(sd)
        if (subsOn) info.add("CC $textNow")
        if (curServer.isNotEmpty()) info.add(curServer)
        val sp = p.playbackParameters.speed
        if (sp != 1f) info.add(speedLabel(sp))
        epLineView.text = info.joinToString("  \u00B7  ")
        epLineView.visibility = if (info.isEmpty()) View.GONE else View.VISIBLE

        fitChips()
    }

    private fun showChip(t: LinearLayout, visible: Boolean, label: String) {
        t.visibility = if (visible) View.VISIBLE else View.GONE
        t.contentDescription = label
        if (t === tipFor && tipView.visibility == View.VISIBLE) {
            showTip(t)
        }
    }

    private fun fitChips() {
        val sb = StringBuilder(if (landscape()) "L" else "P")
        for (c in chips) {
            sb.append(if (c.visibility == View.VISIBLE) '1' else '0')
        }
        val key = sb.toString()
        if (key == chipLayoutKey) return
        chipLayoutKey = key

        val had = currentFocus
        chipRow.removeAllViews()
        var n = 0
        for (c in chips) if (c.visibility == View.VISIBLE) n++
        val maxW = resources.displayMetrics.widthPixels - 2 * dp(24f)
        val size = if (n == 0) dp(48f) else min(dp(48f), maxW / n)

        val order = ArrayList<LinearLayout>(listOf(chipPrev, chipNext))
        for (c in chips) {
            if (!order.contains(c)) order.add(c)
        }
        for (i in order.indices) {
            val c = order[i]
            (c.parent as? ViewGroup)?.removeView(c)
            if (i == 2) {
                chipRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            if (c.visibility == View.VISIBLE) {
                chipRow.addView(c, LinearLayout.LayoutParams(size, size))
            }
        }
        if (had != null && chips.contains(had)) {
            had.requestFocus()
        }
    }

    private fun showTip(v: View) {
        val name = v.contentDescription
        if (name.isNullOrEmpty()) {
            tipView.visibility = View.GONE
            return
        }
        tipFor = v
        tipView.text = name
        tipView.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val at = IntArray(2)
        val base = IntArray(2)
        v.getLocationInWindow(at)
        controls.getLocationInWindow(base)
        val w = tipView.measuredWidth
        val x = at[0] - base[0] + v.width / 2 - w / 2
        tipView.translationX = max(dp(8f), min(controls.width - w - dp(8f), x)).toFloat()
        tipView.translationY = (at[1] - base[1] - tipView.measuredHeight - dp(6f)).toFloat()
        tipView.visibility = View.VISIBLE
    }

    private fun rowFocus(on: Boolean) {
        var first: LinearLayout? = null
        for (c in chips) {
            c.isFocusableInTouchMode = on
            c.isFocusable = on
            if (on && first == null && c.visibility == View.VISIBLE) {
                first = c
            }
        }
        if (on) {
            showControls()
            first?.requestFocus()
        }
    }

    private fun inRow(): Boolean {
        val f = currentFocus ?: return false
        return controls.visibility == View.VISIBLE && chips.contains(f)
    }

    private fun pickServer() {
        pickFromPage(AnantSessionBus.snapshotServers(), "Servers", "No alternate servers on this page")
    }

    private fun pickQuality() {
        val p = player ?: return
        val pq = AnantSessionBus.snapshotQualities()
        if (pq.isNotEmpty() && countVideo(p.currentTracks) <= 1) {
            pickFromPage(byHeight(pq), "Quality", "No quality options")
        } else {
            pickVideo(p.currentTracks)
        }
    }

    private fun pickFromPage(list: Map<String, AnantSessionBus.PageItem>, title: String, noneMsg: String) {
        if (list.isEmpty()) {
            say(noneMsg)
            return
        }
        val keys = ArrayList(list.keys)
        val labels = keys.map { k ->
            val it = list.getValue(k)
            it.label + if (it.active) "  \u2713" else ""
        }.toTypedArray()

        sheet(title, labels, null) { i ->
            val p = player ?: return@sheet
            AnantSessionBus.markCarryPosition(p.currentPosition)
            AnantSessionBus.pendingClickKey = keys[i]
            setResult(RESULT_OK)
            finish()
        }
    }

    private fun pickVideo(tracks: Tracks) {
        val p = player ?: return
        val byKey = TreeMap<Int, TrackSelectionOverride>(Collections.reverseOrder())
        val bitrate = HashMap<Int, Int>()
        val names = HashMap<Int, String>()
        val playing = p.videoFormat

        for (g in tracks.groups) {
            if (g.type != C.TRACK_TYPE_VIDEO) continue
            for (t in 0 until g.length) {
                if (!g.isTrackSupported(t)) continue
                val f = g.getTrackFormat(t)
                val h = f.height
                val br = f.bitrate
                val fpsKey = if (f.frameRate > 0f) f.frameRate.roundToInt() else 0
                val key = h * 1000 + fpsKey
                if (h <= 0 || (bitrate[key] != null && bitrate.getValue(key) >= br)) continue
                bitrate[key] = br
                byKey[key] = TrackSelectionOverride(g.mediaTrackGroup, t)
                val isPlayingThis = playing != null && f.height == playing.height && f.bitrate == playing.bitrate
                val rate = when {
                    f.frameRate > 0f -> f.frameRate
                    isPlayingThis -> measuredFps
                    else -> 0f
                }
                names[key] = qualityLabel(h, rate)
            }
        }
        if (byKey.isEmpty()) {
            say("No video qualities")
            return
        }

        val manual = p.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
        val labels = ArrayList<String>()
        val picks = ArrayList<TrackSelectionOverride?>()
        labels.add(if (!manual) "Auto  \u2713" else "Auto")
        picks.add(null)

        for ((key, ov) in byKey) {
            val isSelected = manual && playing != null &&
                playing.height == key / 1000 &&
                (p.trackSelectionParameters.overrides.values.any { it == ov })
            labels.add((names[key] ?: "${key / 1000}p") + if (isSelected) "  \u2713" else "")
            picks.add(ov)
        }

        sheet("Quality", labels.toTypedArray(), null) { i ->
            val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            val chosen = picks[i]
            if (chosen != null) b.addOverride(chosen)
            p.trackSelectionParameters = b.build()
            say(labels[i].replace("  \u2713", ""))
        }
    }

    private fun pickTrack(tracks: Tracks, type: Int, title: String, canOff: Boolean) {
        val p = player ?: return
        val labels = ArrayList<String>()
        val langs = ArrayList<String>()
        val picks = ArrayList<TrackSelectionOverride?>()

        var anySelected = false
        for (g in tracks.groups) {
            if (g.type == type) {
                for (t in 0 until g.length) {
                    if (g.isTrackSelected(t)) anySelected = true
                }
            }
        }
        val textDisabled = type == C.TRACK_TYPE_TEXT &&
            (p.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || !anySelected)

        if (canOff) {
            labels.add(if (textDisabled) "Off  \u2713" else "Off")
            langs.add("")
            picks.add(null)
        }

        var n = 0
        val fallbackPrefix = if (type == C.TRACK_TYPE_TEXT) "Subtitles" else "Audio"
        for (g in tracks.groups) {
            if (g.type != type) continue
            val tg = g.mediaTrackGroup
            for (t in 0 until g.length) {
                if (!g.isTrackSupported(t)) continue
                val f = g.getTrackFormat(t)
                val label = labelOf(f, fallbackPrefix, ++n)
                val selected = g.isTrackSelected(t) && !textDisabled
                labels.add(label + if (selected) "  \u2713" else "")
                langs.add(f.language.orEmpty())
                picks.add(TrackSelectionOverride(tg, t))
            }
        }

        if (labels.isEmpty() || (canOff && labels.size == 1)) {
            say(if (type == C.TRACK_TYPE_TEXT) "No subtitles available" else "No alternate audio tracks")
            return
        }

        val styleAt = if (type == C.TRACK_TYPE_TEXT) {
            labels.add("Subtitle settings")
            -1
        } else {
            -2
        }
        val actualStyleIdx = if (styleAt == -1) labels.lastIndex else -1

        sheet(title, labels.toTypedArray(), null) { i ->
            if (i == actualStyleIdx) {
                subtitleStyle()
                return@sheet
            }
            val chosen = picks[i]
            val b = p.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
            if (chosen == null) {
                b.setTrackTypeDisabled(type, true)
            } else {
                b.setTrackTypeDisabled(type, false).addOverride(chosen)
            }
            p.trackSelectionParameters = b.build()
            if (type == C.TRACK_TYPE_AUDIO && chosen != null) {
                val lang = chosen.mediaTrackGroup.getFormat(chosen.trackIndices[0]).language
                if (!lang.isNullOrEmpty() && lang != "und") {
                    AnantPlayerPrefs.setAudioLang(this, lang)
                }
            }
        }
    }

    private fun subDubNow(audios: Map<String, AnantSessionBus.PageItem>): String {
        for (v in audios.values) if (v.active) return v.label
        val saved = AnantPlayerPrefs.getSiteAudio(this, AnantSessionBus.siteKey)
        return saved.ifEmpty { "Sub" }
    }

    private fun pickSubDub() {
        val audios = AnantSessionBus.snapshotAudios()
        val m = LinkedHashMap<String, String>()
        for ((k, v) in audios) {
            m.putIfAbsent(v.label, k)
        }
        if (m.size < 2) return
        val labels = ArrayList(m.keys)
        val now = subDubNow(audios)
        if (labels.size == 2) {
            val other = labels[if (labels[0].equals(now, ignoreCase = true)) 1 else 0]
            switchSubDub(other, m.getValue(other))
            return
        }
        val shown = labels.map { l -> l + if (l.equals(now, ignoreCase = true)) "  \u2713" else "" }.toTypedArray()
        sheet("Version: $now", shown, null) { i ->
            val label = labels[i]
            switchSubDub(label, m.getValue(label))
        }
    }

    private fun switchSubDub(label: String, key: String) {
        val p = player ?: return
        AnantPlayerPrefs.setSiteAudio(this, AnantSessionBus.siteKey, label)
        AnantSessionBus.markCarryPosition(p.currentPosition)
        AnantSessionBus.pendingRememberAudioLabel = label
        AnantSessionBus.pendingClickKey = key
        say(label)
        setResult(RESULT_OK)
        finish()
    }

    private fun pickSpeed() {
        val p = player ?: return
        val cur = p.playbackParameters.speed
        val labels = SPEEDS.map { s -> speedLabel(s) + if (s == cur) "  \u2713" else "" }.toTypedArray()
        sheet("Speed", labels, null) { i ->
            p.setPlaybackSpeed(SPEEDS[i])
        }
    }

    private fun pickBoost() {
        val levels = intArrayOf(0, 3, 6, 9, 12, 15)
        val labels = levels.map { db ->
            val name = if (db == 0) "Off" else "+$db dB"
            name + if (db == boostDb) "  \u2713" else ""
        }.toTypedArray()
        sheet("Sound boost", labels, null) { i ->
            boostDb = levels[i]
            AnantPlayerPrefs.setSoundBoostDb(this, boostDb)
            applyBoost()
            refreshChips()
            say(if (boostDb == 0) "Sound boost: Off" else "Sound boost: +$boostDb dB")
        }
    }

    private fun subtitleStyle() {
        if (subtitleView.visibility != View.VISIBLE) {
            subtitleView.text = "Sample subtitle line"
            subtitleView.visibility = View.VISIBLE
        }
        val sizePct = AnantPlayerPrefs.getSubSizePct(this)
        val bgPct = AnantPlayerPrefs.getSubBgPct(this)
        val color = AnantPlayerPrefs.getSubColor(this)
        val offsetDp = AnantPlayerPrefs.getSubOffsetDp(this)
        val delayMs = AnantPlayerPrefs.subDelayMs

        val colorName = when (color) {
            Color.YELLOW -> "Yellow"
            Color.CYAN -> "Cyan"
            else -> "White"
        }
        val delayStr = if (delayMs == 0L) "0 s" else String.format(Locale.US, "%+.1f s", delayMs / 1000f)

        val rows = arrayOf(
            "Size \u00B7 $sizePct%",
            "Color \u00B7 $colorName",
            "Background \u00B7 $bgPct%",
            "Position \u00B7 +$offsetDp dp",
            "Timing \u00B7 $delayStr"
        )
        sheet("Subtitle settings", rows, null) { idx ->
            when (idx) {
                0 -> {
                    val sizes = listOf(75, 100, 125, 150)
                    val next = sizes[(sizes.indexOf(sizePct) + 1) % sizes.size]
                    AnantPlayerPrefs.setSubSizePct(this, next)
                    placeSubtitle()
                    subtitleStyle()
                }
                1 -> {
                    val colors = listOf(Color.WHITE, Color.YELLOW, Color.CYAN)
                    val next = colors[(colors.indexOf(color).coerceAtLeast(0) + 1) % colors.size]
                    AnantPlayerPrefs.setSubColor(this, next)
                    placeSubtitle()
                    subtitleStyle()
                }
                2 -> {
                    val bgs = listOf(0, 40, 60, 80)
                    val next = bgs[(bgs.indexOf(bgPct).coerceAtLeast(0) + 1) % bgs.size]
                    AnantPlayerPrefs.setSubBgPct(this, next)
                    placeSubtitle()
                    subtitleStyle()
                }
                3 -> {
                    val offs = listOf(0, 24, 48, 72)
                    val next = offs[(offs.indexOf(offsetDp).coerceAtLeast(0) + 1) % offs.size]
                    AnantPlayerPrefs.setSubOffsetDp(this, next)
                    placeSubtitle()
                    subtitleStyle()
                }
                4 -> {
                    val delays = listOf(0L, 500L, 1000L, -500L, -1000L)
                    val next = delays[(delays.indexOf(delayMs).coerceAtLeast(0) + 1) % delays.size]
                    AnantPlayerPrefs.subDelayMs = next
                    subtitleStyle()
                }
            }
        }
    }

    private fun more() {
        val p = player ?: return
        val labels = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        val icons = ArrayList<Int>()

        labels.add("Speed \u00B7 ${speedLabel(p.playbackParameters.speed)}")
        acts.add { pickSpeed() }
        icons.add(R.drawable.ic_ap_speed)

        labels.add("Sound boost \u00B7 ${if (boostDb == 0) "Off" else "+$boostDb dB"}")
        acts.add { pickBoost() }
        icons.add(R.drawable.ic_ap_volume)

        labels.add("Zoom \u00B7 ${ZOOM_LABELS[zoom]}")
        acts.add { cycleZoom() }
        icons.add(R.drawable.ic_ap_zoom)

        labels.add("Subtitle settings")
        acts.add { subtitleStyle() }
        icons.add(R.drawable.ic_ap_subs)

        if (!p.isCurrentMediaItemLive) {
            labels.add("Restart from beginning")
            acts.add {
                p.seekTo(0L)
                p.play()
                say("Playing from start")
            }
            icons.add(R.drawable.ic_ap_restart)
        }

        labels.add("Use webpage player")
        acts.add {
            setResult(RESULT_USE_WEB_PLAYER)
            finish()
        }
        icons.add(R.drawable.ic_ap_back)

        sheet("More", labels.toTypedArray(), icons.toIntArray()) { i ->
            acts[i]()
        }
    }

    private fun sheet(title: String, items: Array<String>, icons: IntArray?, pick: (Int) -> Unit) {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val wide = landscape()

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val bg = GradientDrawable().apply {
                setColor(0xFA16131C.toInt())
                val r = dp(18f).toFloat()
                cornerRadii = if (wide) {
                    floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                } else {
                    floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                }
            }
            background = bg
            setPadding(0, dp(18f) + if (wide) cutTop else 0, if (wide) cutRight else 0, dp(10f))
        }

        val head = TextView(this).apply {
            text = title
            setTextColor(0xFF9690A3.toInt())
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(22f), 0, dp(22f), dp(10f))
        }
        box.addView(head)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var firstFocus: View? = null

        for (i in items.indices) {
            val raw = items[i]
            val isOn = raw.endsWith("\u2713")
            val text = raw.replace(TRAILING_CHECK_REGEX, "")
            val m = SPLIT_ROW_PATTERN.matcher(text)
            val split = m.matches()

            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(46f)
                setPadding(dp(14f), dp(6f), dp(12f), dp(6f))
            }

            if (icons != null && i < icons.size && icons[i] != 0) {
                val lead = ImageView(this).apply {
                    setImageResource(icons[i])
                    setColorFilter(if (isOn) ACCENT else 0xFF9690A3.toInt())
                }
                val ll = LinearLayout.LayoutParams(dp(22f), dp(22f))
                ll.rightMargin = dp(14f)
                row.addView(lead, ll)
            }

            val nameView = TextView(this).apply {
                this.text = if (split) m.group(1) else text
                setTextColor(if (isOn) ACCENT else Color.WHITE)
                textSize = 15f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(nameView, LinearLayout.LayoutParams(0, -2, 1f))

            if (split) {
                val valView = TextView(this).apply {
                    this.text = m.group(2)
                    setTextColor(0xFF9690A3.toInt())
                    textSize = 14f
                    setPadding(dp(10f), 0, 0, 0)
                }
                row.addView(valView)
            }

            if (isOn) {
                val tick = ImageView(this).apply {
                    setImageResource(R.drawable.ic_ap_check)
                    setColorFilter(ACCENT)
                }
                val tl = LinearLayout.LayoutParams(dp(20f), dp(20f))
                tl.leftMargin = dp(10f)
                row.addView(tick, tl)
            }

            val focusedBg = rounded(0x29FFFFFF, dp(10f).toFloat()).apply {
                setStroke(dp(2f), Color.WHITE)
            }
            val states = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), focusedBg)
                addState(intArrayOf(android.R.attr.state_pressed), rounded(0x1FFFFFFF, dp(10f).toFloat()))
            }
            row.background = states
            row.isFocusable = true
            row.defaultFocusHighlightEnabled = false
            row.setOnClickListener {
                d.dismiss()
                pick(i)
                mainHandler.postDelayed({ backToVideo() }, 150L)
            }

            val rp = LinearLayout.LayoutParams(-1, -2)
            rp.setMargins(dp(8f), dp(1f), dp(8f), dp(1f))
            list.addView(row, rp)
            if (firstFocus == null || isOn) firstFocus = row
        }

        val sc = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        box.addView(
            sc,
            if (wide) LinearLayout.LayoutParams(-1, 0, 1f) else LinearLayout.LayoutParams(-1, -2)
        )
        d.setContentView(box)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            decorView.setPadding(0, 0, 0, 0)
            setGravity(if (wide) Gravity.END else Gravity.BOTTOM)
            setLayout(if (wide) dp(340f) else -1, if (wide) -1 else -2)
            setDimAmount(0.3f)
        }
        d.show()
        firstFocus?.post { firstFocus.requestFocus() }
    }

    private fun backToVideo() {
        if (isFinishing || isDestroyed || !hasWindowFocus()) return
        hideControls()
    }

    private fun holdStart(forward: Boolean) {
        val p = player ?: return
        holding = if (forward) 1 else -1
        hideControls()
        noticeView.text = if (forward) "2x  \u25B6\u25B6" else "\u25C0\u25C0  2x"
        noticeView.visibility = View.VISIBLE
        mainHandler.removeCallbacks(hideNoticeRunnable)
        if (forward) {
            heldSpeed = p.playbackParameters.speed
            p.setPlaybackSpeed(2f)
        } else {
            backTo = p.currentPosition
            mainHandler.post(backStepRunnable)
        }
    }

    private fun holdEnd() {
        val p = player
        if (holding == 1 && p != null) {
            p.setPlaybackSpeed(heldSpeed)
        }
        mainHandler.removeCallbacks(backStepRunnable)
        holding = 0
        noticeView.visibility = View.GONE
    }

    private fun brightnessNow(): Float {
        val b = window.attributes.screenBrightness
        if (b >= 0f) return b
        return runCatching {
            android.provider.Settings.System.getInt(
                contentResolver,
                android.provider.Settings.System.SCREEN_BRIGHTNESS
            ) / 255f
        }.getOrDefault(0.5f)
    }

    private fun volumeNow(): Float {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) /
            am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1).toFloat()
    }

    private fun swipe(v: View, ev: MotionEvent): Boolean {
        val gd = taps ?: GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true

                override fun onLongPress(e: MotionEvent) {
                    val p = player ?: return
                    if (swipeKind != 0 || p.isCurrentMediaItemLive) return
                    val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                    v.onTouchEvent(cancel)
                    cancel.recycle()
                    holdStart(e.x > v.width / 2f)
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val third = v.width / 3f
                    when {
                        e.x < third -> seekBy(-10_000L)
                        e.x > 2f * third -> seekBy(10_000L)
                        else -> toggle()
                    }
                    return true
                }
            }
        ).also { taps = it }

        gd.onTouchEvent(ev)
        if (holding != 0) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                holdEnd()
            }
            return true
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                swipeKind = 0
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (swipeKind < 0) return false
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (swipeKind == 0) {
                    val slop = dp(14f).toFloat()
                    if (abs(dx) > slop && abs(dx) > abs(dy)) {
                        swipeKind = -1
                        return false
                    }
                    if (abs(dy) < slop) return false
                    if (downX < dp(28f) || downX > v.width - dp(28f)) {
                        swipeKind = -1
                        return false
                    }
                    swipeKind = if (downX < v.width / 2f) 1 else 2
                    startLevel = if (swipeKind == 1) brightnessNow() else volumeNow()
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    v.onTouchEvent(cancel)
                    cancel.recycle()
                }
                val level = max(
                    if (swipeKind == 1) 0.02f else 0f,
                    min(1f, startLevel - dy / (v.height * 0.7f))
                )
                if (swipeKind == 1) {
                    val lp = window.attributes
                    lp.screenBrightness = level
                    window.attributes = lp
                } else {
                    val am = getSystemService(AUDIO_SERVICE) as AudioManager
                    am.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        (level * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(),
                        0
                    )
                }
                gestureIcon.setImageResource(if (swipeKind == 1) R.drawable.ic_ap_tune else R.drawable.ic_ap_volume)
                gestureFill.layoutParams.height = (level * dp(GESTURE_BAR_DP.toFloat())).roundToInt()
                gestureFill.requestLayout()
                gestureText.text = "${(level * 100f).roundToInt()}%"
                val gl = gestureBox.layoutParams as FrameLayout.LayoutParams
                gl.gravity = (if (swipeKind == 1) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
                gl.setMargins(dp(48f), 0, dp(48f), 0)
                gestureBox.layoutParams = gl
                gestureBox.visibility = View.VISIBLE
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = swipeKind > 0
                swipeKind = 0
                if (was) {
                    mainHandler.postDelayed({ gestureBox.visibility = View.GONE }, 600L)
                }
                return was
            }
            else -> return swipeKind > 0
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val p = player ?: return super.dispatchKeyEvent(e)
        val k = e.keyCode
        val r = e.repeatCount
        val down = e.action == KeyEvent.ACTION_DOWN

        if (k == KeyEvent.KEYCODE_BACK) {
            if (e.action == KeyEvent.ACTION_UP) {
                if (inRow()) {
                    rowFocus(false)
                } else {
                    finishWithBack()
                }
            }
            return true
        }

        if (inRow()) {
            if (down) showControls()
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT ||
                k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER ||
                k == KeyEvent.KEYCODE_NUMPAD_ENTER
            ) {
                return super.dispatchKeyEvent(e)
            }
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (down) {
                    val at = currentFocus
                    val dir = if (k == KeyEvent.KEYCODE_DPAD_UP) View.FOCUS_UP else View.FOCUS_DOWN
                    val n = at?.focusSearch(dir)
                    if (n != null && chips.contains(n)) {
                        n.requestFocus()
                    } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
                        rowFocus(false)
                    }
                }
                return true
            }
        }

        if (!down) return super.dispatchKeyEvent(e)
        return when (k) {
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_SPACE -> {
                if (r == 0) toggle()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                p.play()
                showControls()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                p.pause()
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (r == 0 || r % 3 == 0) {
                    val back = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_MEDIA_REWIND
                    val step = when {
                        r < 12 -> 10_000L
                        r < 40 -> 30_000L
                        else -> 60_000L
                    }
                    seekBy((if (back) -1L else 1L) * step)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                showControls()
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MENU -> {
                if (r == 0) rowFocus(true)
                true
            }
            else -> super.dispatchKeyEvent(e)
        }
    }

    private fun landscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!::chipRow.isInitialized) return
        val pad = dp(24f)
        chipRow.layoutParams.width = resources.displayMetrics.widthPixels - 2 * pad
        chipLayoutKey = ""
        refreshChips()
    }

    private fun finishWithBack() {
        savePosition()
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun savePosition() {
        val p = player ?: return
        val dur = p.duration
        val pos = p.currentPosition
        if (pos < 10_000L && startedAt > 10_000L) return
        if (dur != C.TIME_UNSET && !p.isCurrentMediaItemLive && pos < dur - 30_000L) {
            AnantSessionBus.resumeMap[baseKey] = pos
        } else {
            AnantSessionBus.resumeMap.remove(baseKey)
        }
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
        savePosition()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(tickRunnable)
        mainHandler.removeCallbacks(hideNoticeRunnable)
        mainHandler.removeCallbacks(commitSeekRunnable)
        mainHandler.removeCallbacks(barLoopRunnable)
        mainHandler.removeCallbacks(backStepRunnable)
        booster?.release()
        booster = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AnantPlayerActivity"
        private const val ACCENT = 0xFFFF3B5C.toInt()
        private const val GESTURE_BAR_DP = 140
        private const val ORIGINAL_LANG = "orig"
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        const val RESULT_FAILED = RESULT_FIRST_USER
        const val RESULT_USE_WEB_PLAYER = RESULT_FIRST_USER + 1
        const val EXTRA_REFUSED = "refused"

        private const val EXTRA_URL = "url"
        private const val EXTRA_DASH = "dash"
        private const val EXTRA_HEADERS = "headers"
        private const val EXTRA_SUBS = "subs"
        private const val EXTRA_SUB_LABELS = "subLabels"
        private const val EXTRA_TITLE = "title"

        private val SPEEDS = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        private val RATES = floatArrayOf(23.976f, 24f, 25f, 29.97f, 30f, 48f, 50f, 59.94f, 60f, 100f, 119.88f, 120f)
        private val ZOOM_LABELS = arrayOf("Fit", "Fill", "Stretch")

        private val HEIGHT_PATTERN = Pattern.compile("(\\d{3,4})p|\\b([48])K\\b", Pattern.CASE_INSENSITIVE)
        private val GENERIC_TRACK_NAME = Pattern.compile("(?i)(stream|audio|track|subtitles?|text)[ _-]?\\d*")
        private val TRAILING_CHECK_REGEX = Regex("\\s*\u2713$")
        private val SPLIT_ROW_PATTERN = Pattern.compile("^(.*?)(?:\\s+\u00B7\\s+|:\\s+)(.*)$")

        fun createIntent(
            context: Context,
            url: String,
            dash: Boolean,
            headers: Map<String, String>,
            subs: List<String>,
            subLabels: Map<String, String>,
            title: String
        ): Intent = Intent(context, AnantPlayerActivity::class.java)
            .putExtra(EXTRA_URL, url)
            .putExtra(EXTRA_DASH, dash)
            .putExtra(EXTRA_HEADERS, JSONObject(headers).toString())
            .putStringArrayListExtra(EXTRA_SUBS, ArrayList(subs))
            .putExtra(EXTRA_SUB_LABELS, JSONObject(subLabels).toString())
            .putExtra(EXTRA_TITLE, title)

        private fun decoders(mime: String, secure: Boolean, tunneling: Boolean): List<MediaCodecInfo> {
            val input = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
            val out = ArrayList<MediaCodecInfo>(input.size)
            for (i in input) {
                out.add(
                    if (i.name.startsWith("c2.goldfish") && i.adaptive) {
                        MediaCodecInfo.newInstance(
                            i.name,
                            i.mimeType,
                            i.codecMimeType,
                            i.capabilities,
                            i.hardwareAccelerated,
                            i.softwareOnly,
                            i.vendor,
                            true,
                            i.secure
                        )
                    } else {
                        i
                    }
                )
            }
            return out
        }

        private fun countVideo(t: Tracks): Int {
            var n = 0
            for (g in t.groups) {
                if (g.type == C.TRACK_TYPE_VIDEO) {
                    for (i in 0 until g.length) {
                        if (g.isTrackSupported(i)) n++
                    }
                }
            }
            return n
        }

        private fun byHeight(list: Map<String, AnantSessionBus.PageItem>): Map<String, AnantSessionBus.PageItem> {
            val all = ArrayList(list.entries)
            all.sortWith { a, b -> heightValue(b.value.label).compareTo(heightValue(a.value.label)) }
            val out = LinkedHashMap<String, AnantSessionBus.PageItem>()
            for (e in all) out[e.key] = e.value
            return out
        }

        private fun heightValue(label: String): Int {
            val m = HEIGHT_PATTERN.matcher(label)
            if (!m.find()) return Int.MAX_VALUE
            return when {
                m.group(1) != null -> m.group(1)?.toIntOrNull() ?: Int.MAX_VALUE
                m.group(2) == "4" -> 2160
                else -> 4320
            }
        }

        private fun heightLabel(h: Int): String = when {
            h <= 0 -> ""
            h >= 2160 -> "4K"
            else -> "${h}p"
        }

        private fun qualityLabel(h: Int, fps: Float): String {
            val base = heightLabel(h)
            return if (base.isEmpty() || fps <= 0f) base else base + fps.roundToInt()
        }

        private fun speedLabel(s: Float): String =
            (if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString()) + "x"

        private fun labelOf(f: Format, fallbackPrefix: String, n: Int): String {
            val lang = if (!f.language.isNullOrBlank() && f.language != "und") {
                Locale.forLanguageTag(f.language!!).displayLanguage.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val label = if (f.label.isNullOrBlank() || GENERIC_TRACK_NAME.matcher(f.label!!).matches()) {
                null
            } else {
                f.label
            }
            val name = when {
                lang == null -> label ?: "$fallbackPrefix $n"
                label == null || label.lowercase(Locale.ROOT).contains(lang.lowercase(Locale.ROOT)) ->
                    label ?: lang
                else -> "$lang \u00B7 $label"
            }
            return if (f.channelCount > 2) {
                val ch = when (f.channelCount) {
                    6 -> "5.1"
                    8 -> "7.1"
                    else -> "${f.channelCount}ch"
                }
                "$name $ch"
            } else {
                name
            }
        }

        private fun clock(ms: Long): String {
            val s = max(0L, ms) / 1000L
            return if (s >= 3600L) {
                String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            } else {
                String.format(Locale.US, "%d:%02d", s / 60, s % 60)
            }
        }

        private fun barShare(lit: IntArray, len: Int): Float {
            val n = lit.size
            val min = max(2, len * 3 / 100)
            var a = 0
            var z = 0
            while (a < n && lit[a] < min) a++
            while (z < n && lit[n - 1 - z] < min) z++
            if (a >= n || abs(a - z) > n * 3 / 100) return -1f
            val edge = min(a, z)
            return min(0.3f, if (edge == 0) 0f else edge / n.toFloat() + 0.004f)
        }

        private fun cleanTitle(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return "AnantPlayer"
            val parts = trimmed.split(" - ", " | ")
            return if (parts.size > 1 && parts[0].isNotBlank()) parts[0].trim() else trimmed
        }

        private fun inferLanguageCode(url: String, label: String): String? {
            val lowerLabel = label.lowercase(Locale.US)
            val lowerUrl = AnantSniffer.path(url)
            val map = mapOf(
                "english" to "en",
                "spanish" to "es",
                "french" to "fr",
                "german" to "de",
                "italian" to "it",
                "portuguese" to "pt",
                "hindi" to "hi",
                "japanese" to "ja",
                "korean" to "ko",
                "chinese" to "zh",
                "arabic" to "ar",
                "russian" to "ru",
                "turkish" to "tr",
                "bengali" to "bn"
            )
            for ((name, code) in map) {
                if (lowerLabel.contains(name) || lowerUrl.contains("/$name.") || lowerUrl.contains(".$code.") || lowerUrl.contains("/$code.")) {
                    return code
                }
            }
            return null
        }
    }
}
