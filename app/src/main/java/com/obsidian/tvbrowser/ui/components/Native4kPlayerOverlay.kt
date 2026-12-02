package com.obsidian.tvbrowser.ui.components

import android.content.Context
import android.media.AudioManager
import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.R
import com.obsidian.tvbrowser.browser.NativeQualityVariant
import com.obsidian.tvbrowser.browser.NativeStreamRequest
import com.obsidian.tvbrowser.browser.NativeStreamType
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.speedFocusScale
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Hardware-accelerated Media3 ExoPlayer overlay rendering onto a direct SurfaceView
 * so 4K / high-bitrate playback bypasses WebView texture compositing completely.
 * Mirrors our AnantPlay-style TV remote HUD.
 */
@OptIn(UnstableApi::class)
@Composable
fun Native4kPlayerOverlay(
    request: NativeStreamRequest,
    onHudVisibilityChanged: (Boolean) -> Unit,
    onRegisterHandlers: (onBack: () -> Unit, onMediaKey: (String) -> Unit) -> Unit,
    onExitToWebView: (lastPositionSec: Double, errorMessage: String?) -> Unit
) {
    val context = LocalContext.current
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var isMenuOpen by remember { mutableStateOf(true) }
    var showQualityPicker by remember { mutableStateOf(false) }
    var hudTick by remember { mutableIntStateOf(0) }
    var localToast by remember { mutableStateOf<String?>(null) }
    var localToastTick by remember { mutableIntStateOf(0) }

    var isPaused by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var aspectIndex by remember { mutableIntStateOf(0) } // 0 = Fit, 1 = Fill, 2 = Zoom
    var captionsEnabled by remember { mutableStateOf(false) }
    var hasCaptions by remember { mutableStateOf(false) }

    var currentTimeSec by remember { mutableDoubleStateOf(request.startPositionMs / 1000.0) }
    var durationSec by remember { mutableDoubleStateOf(0.0) }
    var bufferedSec by remember { mutableDoubleStateOf(0.0) }
    var optimisticSeekSec by remember { mutableStateOf<Double?>(null) }
    var activeHeight by remember { mutableIntStateOf(0) }

    var selectedVariantId by remember(request) { mutableStateOf(request.selectedVariantId) }
    var adaptiveQualityOptions by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var adaptiveVideoGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }
    var hasQualityOverride by remember { mutableStateOf(false) }
    var selectedAdaptiveLabel by remember { mutableStateOf<String?>(null) }

    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var wasQualityPickerOpen by remember { mutableStateOf(false) }

    val seekBarFocus = remember { FocusRequester() }
    val rewindFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val forwardFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val captionsFocus = remember { FocusRequester() }
    val speedFocus = remember { FocusRequester() }
    val aspectFocus = remember { FocusRequester() }
    val muteFocus = remember { FocusRequester() }
    val volDownFocus = remember { FocusRequester() }
    val volUpFocus = remember { FocusRequester() }
    val exitFocus = remember { FocusRequester() }

    val trackSelector = remember {
        DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setMaxVideoSize(3840, 2160)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
            )
        }
    }

    val loadControl = remember {
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 2_500, 5_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(10_000, true)
            .build()
    }

    val exoPlayer = remember(request) {
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .build()
    }

    fun buildDataSourceFactory(req: NativeStreamRequest): DefaultHttpDataSource.Factory {
        val headers = HashMap<String, String>()
        req.referer?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }
        req.origin?.takeIf { it.isNotBlank() }?.let { headers["Origin"] = it }
        req.cookie?.takeIf { it.isNotBlank() }?.let { headers["Cookie"] = it }
        return DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent(req.userAgent)
            .apply {
                if (headers.isNotEmpty()) {
                    setDefaultRequestProperties(headers)
                }
            }
    }

    fun buildMediaSource(req: NativeStreamRequest, variant: NativeQualityVariant?): MediaSource {
        val dsFactory = buildDataSourceFactory(req)
        return when (req.type) {
            NativeStreamType.HLS ->
                HlsMediaSource.Factory(dsFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(MediaItem.fromUri(req.url))

            NativeStreamType.DASH ->
                DashMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(req.url))

            NativeStreamType.PROGRESSIVE ->
                ProgressiveMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(req.url))

            NativeStreamType.MERGED_VIDEO_AUDIO -> {
                val videoUrl = variant?.url ?: req.url
                val videoSource = ProgressiveMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(videoUrl))
                val audioUrl = req.audioUrl
                if (audioUrl.isNullOrBlank()) {
                    videoSource
                } else {
                    val audioSource = ProgressiveMediaSource.Factory(dsFactory)
                        .createMediaSource(MediaItem.fromUri(audioUrl))
                    MergingMediaSource(true, videoSource, audioSource)
                }
            }
        }
    }

    fun showPill(text: String) {
        localToast = text
        localToastTick++
    }

    fun syncPlayerPositionState() {
        val durMs = exoPlayer.duration
        if (durMs != C.TIME_UNSET && durMs > 0L) {
            durationSec = durMs / 1000.0
        }
        currentTimeSec = (exoPlayer.currentPosition.coerceAtLeast(0L)) / 1000.0
        bufferedSec = (exoPlayer.bufferedPosition.coerceAtLeast(0L)) / 1000.0
    }

    fun seekBySeconds(deltaSec: Double) {
        val durMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val baseMs = optimisticSeekSec?.let { (it * 1000.0).toLong() } ?: exoPlayer.currentPosition.coerceAtLeast(0L)
        val rawTarget = baseMs + (deltaSec * 1000.0).toLong()
        val maxMs = durMs?.minus(250L)?.coerceAtLeast(0L) ?: Long.MAX_VALUE
        val targetMs = rawTarget.coerceIn(0L, maxMs)
        optimisticSeekSec = targetMs / 1000.0
        exoPlayer.seekTo(targetMs)
        showPill(if (deltaSec > 0) "+${deltaSec.roundToInt()}s" else "${deltaSec.roundToInt()}s")
    }

    fun seekAbsoluteSec(targetSec: Double) {
        val durMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val maxMs = durMs?.minus(250L)?.coerceAtLeast(0L) ?: Long.MAX_VALUE
        val targetMs = (targetSec * 1000.0).toLong().coerceIn(0L, maxMs)
        optimisticSeekSec = targetMs / 1000.0
        exoPlayer.seekTo(targetMs)
    }

    fun exitCleanly(errorMsg: String? = null) {
        val lastSec = (exoPlayer.currentPosition.coerceAtLeast(0L)) / 1000.0
        onExitToWebView(lastSec, errorMsg)
    }

    LaunchedEffect(isMenuOpen) {
        onHudVisibilityChanged(isMenuOpen)
    }

    DisposableEffect(request, exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                syncPlayerPositionState()
                if (playbackState == Player.STATE_ENDED) {
                    isPaused = true
                    isMenuOpen = true
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPaused = !exoPlayer.playWhenReady
                if (isPaused) {
                    isMenuOpen = true
                    hudTick++
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0) {
                    activeHeight = videoSize.height
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                hasCaptions = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.length > 0 }
                if (request.qualityVariants.isEmpty()) {
                    val vGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                    adaptiveVideoGroups = vGroups
                    val collected = mutableListOf<Triple<String, Int, String>>()
                    vGroups.forEachIndexed { gIdx, group ->
                        for (tIdx in 0 until group.length) {
                            if (!group.isTrackSupported(tIdx)) continue
                            val fmt = group.getTrackFormat(tIdx)
                            val h = fmt.height
                            if (h <= 0) continue
                            val fps = if (fmt.frameRate > 47f) fmt.frameRate.roundToInt() else 0
                            val lbl = buildString {
                                append("${h}p")
                                if (fps > 0) append("$fps")
                                if (h >= 2160) append(" 4K")
                            }
                            collected.add(Triple("$gIdx:$tIdx", h, lbl))
                        }
                    }
                    val uniqueByLabel = collected
                        .sortedByDescending { it.second }
                        .distinctBy { it.third }
                    adaptiveQualityOptions = if (uniqueByLabel.isNotEmpty()) {
                        buildList {
                            add(
                                VideoQualityOption(
                                    id = "auto",
                                    label = "Auto",
                                    selected = !hasQualityOverride
                                )
                            )
                            for ((id, _, lbl) in uniqueByLabel) {
                                add(
                                    VideoQualityOption(
                                        id = id,
                                        label = lbl,
                                        selected = hasQualityOverride && selectedAdaptiveLabel == lbl
                                    )
                                )
                            }
                        }
                    } else {
                        emptyList()
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                exitCleanly("Native 4K unavailable — returned to WebView")
            }
        }

        exoPlayer.addListener(listener)
        val initialVariant = request.qualityVariants.firstOrNull { it.id == request.selectedVariantId }
        exoPlayer.setMediaSource(buildMediaSource(request, initialVariant))
        if (request.startPositionMs > 0L) {
            exoPlayer.seekTo(request.startPositionMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true

        onRegisterHandlers(
            {
                when {
                    showQualityPicker -> showQualityPicker = false
                    isMenuOpen -> isMenuOpen = false
                    else -> exitCleanly(null)
                }
            },
            { cmd ->
                when (cmd) {
                    "toggleHud" -> {
                        if (isMenuOpen) {
                            showQualityPicker = false
                            isMenuOpen = false
                        } else {
                            isMenuOpen = true
                            hudTick++
                        }
                    }
                    "showHud" -> {
                        isMenuOpen = true
                        hudTick++
                    }
                    "togglePlay" -> {
                        if (exoPlayer.playWhenReady) {
                            exoPlayer.pause()
                            showPill("Pause")
                            isMenuOpen = true
                        } else {
                            exoPlayer.play()
                            showPill("Play")
                        }
                        hudTick++
                    }
                    "togglePlayAndShowIfPaused" -> {
                        if (exoPlayer.playWhenReady) {
                            exoPlayer.pause()
                            showPill("Pause")
                            isMenuOpen = true
                        } else {
                            exoPlayer.play()
                            showPill("Play")
                        }
                        hudTick++
                    }
                    "seekBack" -> {
                        seekBySeconds(-10.0)
                        hudTick++
                    }
                    "seekForward" -> {
                        seekBySeconds(10.0)
                        hudTick++
                    }
                }
            }
        )

        onDispose {
            onHudVisibilityChanged(false)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(localToastTick) {
        if (localToast != null) {
            delay(1400L)
            localToast = null
        }
    }

    LaunchedEffect(currentTimeSec) {
        optimisticSeekSec = null
    }

    // Poll player clock while HUD is open so seekbar moves smoothly
    LaunchedEffect(isMenuOpen) {
        if (isMenuOpen) {
            while (true) {
                syncPlayerPositionState()
                delay(500L)
            }
        }
    }

    // Auto-hide HUD after 4.5s of inactivity while video is actively playing
    LaunchedEffect(isMenuOpen, hudTick, isPaused, showQualityPicker) {
        if (isMenuOpen && !isPaused && !showQualityPicker) {
            delay(4500L)
            isMenuOpen = false
        }
    }

    LaunchedEffect(isMenuOpen, showQualityPicker) {
        if (isMenuOpen && !showQualityPicker) {
            withFrameNanos { }
            val target = if (wasQualityPickerOpen) qualityFocus else playPauseFocus
            wasQualityPickerOpen = false
            runCatching { target.requestFocus() }
        } else if (isMenuOpen && showQualityPicker) {
            wasQualityPickerOpen = true
        } else {
            wasQualityPickerOpen = false
        }
    }

    val qualityOptions: List<VideoQualityOption> = remember(
        request.qualityVariants,
        selectedVariantId,
        adaptiveQualityOptions
    ) {
        if (request.qualityVariants.isNotEmpty()) {
            request.qualityVariants.map { v ->
                VideoQualityOption(
                    id = v.id,
                    label = v.label,
                    selected = v.id == selectedVariantId
                )
            }
        } else {
            adaptiveQualityOptions
        }
    }

    val qualityBadge = remember(selectedVariantId, selectedAdaptiveLabel, activeHeight, request.qualityVariants) {
        val explicitVariant = request.qualityVariants.firstOrNull { it.id == selectedVariantId }
        when {
            explicitVariant != null -> explicitVariant.label
            selectedAdaptiveLabel != null -> selectedAdaptiveLabel!!
            activeHeight > 0 -> if (activeHeight >= 2160) "${activeHeight}p 4K" else "${activeHeight}p"
            else -> "Auto"
        }
    }

    val aspectLabel = when (aspectIndex % 3) {
        1 -> "Fill"
        2 -> "Zoom"
        else -> "Fit"
    }

    fun volumePercent(): Int {
        if (audioManager == null) return 100
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return ((cur * 100f) / max).roundToInt()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_native_player, null, false) as PlayerView).apply {
                    player = exoPlayer
                    useController = false
                    setKeepContentOnPlayerReset(true)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    playerViewRef = this
                }
            },
            update = { pv ->
                if (pv.player !== exoPlayer) {
                    pv.player = exoPlayer
                }
                pv.resizeMode = when (aspectIndex % 3) {
                    1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            }
        )

        if (isBuffering && localToast == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(
                    text = "Loading Native 4K...",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (localToast != null) {
            Box(
                modifier = Modifier
                    .align(if (isMenuOpen) Alignment.TopCenter else Alignment.Center)
                    .padding(top = if (isMenuOpen) 24.dp else 0.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.80f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(
                    text = localToast ?: "",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isMenuOpen) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.74f),
                                Color.Black.copy(alpha = 0.94f)
                            )
                        )
                    )
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = request.title.ifBlank { "Native 4K Player" },
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(
                            text = "NATIVE 4K HW",
                            bg = ObsidianColors.ShieldGreen.copy(alpha = 0.24f),
                            fg = ObsidianColors.ShieldGreen
                        )
                        if (isPaused) {
                            StatusChip(
                                text = "PAUSED",
                                bg = ObsidianColors.Accent.copy(alpha = 0.24f),
                                fg = ObsidianColors.Accent
                            )
                        }
                        StatusChip(
                            text = qualityBadge,
                            bg = Color.White.copy(alpha = 0.12f),
                            fg = Color.White
                        )
                        StatusChip(
                            text = formatSpeedBadge(speed.toDouble()),
                            bg = Color.White.copy(alpha = 0.12f),
                            fg = Color.White
                        )
                        StatusChip(
                            text = aspectLabel.uppercase(Locale.US),
                            bg = Color.White.copy(alpha = 0.12f),
                            fg = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }

                val displayedSec = optimisticSeekSec ?: currentTimeSec
                VideoProgressSeekBar(
                    currentTimeSec = displayedSec,
                    durationSec = durationSec,
                    bufferedSec = bufferedSec,
                    focusRequester = seekBarFocus,
                    downFocus = playPauseFocus,
                    onStepSeek = { delta ->
                        val base = optimisticSeekSec ?: currentTimeSec
                        val upper = if (durationSec > 0.5) durationSec - 0.25 else Double.MAX_VALUE
                        val nextSec = (base + delta).coerceIn(0.0, upper)
                        seekAbsoluteSec(nextSec)
                        showPill(if (delta > 0) "+${delta.roundToInt()}s" else "${delta.roundToInt()}s")
                        hudTick++
                    },
                    onTogglePlay = {
                        if (exoPlayer.playWhenReady) {
                            exoPlayer.pause()
                            showPill("Pause")
                        } else {
                            exoPlayer.play()
                            showPill("Play")
                        }
                        hudTick++
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudCircleButton(
                            icon = ObsidianIcons.Rewind10,
                            contentDescription = "Rewind 10s",
                            size = 38.dp,
                            iconSize = 17.dp,
                            focusScale = focusScale,
                            modifier = Modifier
                                .focusRequester(rewindFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = FocusRequester.Cancel
                                    right = playPauseFocus
                                },
                            onClick = {
                                seekBySeconds(-10.0)
                                hudTick++
                            }
                        )
                        HudCircleButton(
                            icon = if (isPaused) ObsidianIcons.Play else ObsidianIcons.Pause,
                            contentDescription = if (isPaused) "Play" else "Pause",
                            size = 44.dp,
                            iconSize = 20.dp,
                            primary = true,
                            focusScale = focusScale,
                            modifier = Modifier
                                .focusRequester(playPauseFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = rewindFocus
                                    right = forwardFocus
                                },
                            onClick = {
                                if (exoPlayer.playWhenReady) {
                                    exoPlayer.pause()
                                    showPill("Pause")
                                } else {
                                    exoPlayer.play()
                                    showPill("Play")
                                }
                                hudTick++
                            }
                        )
                        HudCircleButton(
                            icon = ObsidianIcons.Forward10,
                            contentDescription = "Forward 10s",
                            size = 38.dp,
                            iconSize = 17.dp,
                            focusScale = focusScale,
                            modifier = Modifier
                                .focusRequester(forwardFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = playPauseFocus
                                    right = qualityFocus
                                },
                            onClick = {
                                seekBySeconds(10.0)
                                hudTick++
                            }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudPillButton(
                            label = qualityBadge,
                            icon = ObsidianIcons.Tune,
                            focusScale = focusScale,
                            highlighted = showQualityPicker,
                            modifier = Modifier
                                .width(92.dp)
                                .focusRequester(qualityFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = forwardFocus
                                    right = captionsFocus
                                },
                            onClick = {
                                if (qualityOptions.isNotEmpty()) {
                                    showQualityPicker = !showQualityPicker
                                } else {
                                    showPill("Single quality stream")
                                }
                                hudTick++
                            }
                        )
                        HudPillButton(
                            label = "CC",
                            icon = ObsidianIcons.Captions,
                            focusScale = focusScale,
                            highlighted = captionsEnabled,
                            modifier = Modifier
                                .width(56.dp)
                                .focusRequester(captionsFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = qualityFocus
                                    right = speedFocus
                                },
                            onClick = {
                                val nextOn = !captionsEnabled
                                captionsEnabled = nextOn
                                trackSelector.setParameters(
                                    trackSelector.buildUponParameters()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !nextOn)
                                )
                                showPill(
                                    when {
                                        !hasCaptions -> "No captions track"
                                        nextOn -> "Captions ON"
                                        else -> "Captions OFF"
                                    }
                                )
                                hudTick++
                            }
                        )
                        HudPillButton(
                            label = formatSpeedBadge(speed.toDouble()),
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(54.dp)
                                .focusRequester(speedFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = captionsFocus
                                    right = aspectFocus
                                },
                            onClick = {
                                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                val idx = speeds.indexOfFirst { abs(it - speed) < 0.05f }
                                val nextSpeed = speeds[(idx + 1) % speeds.size]
                                speed = nextSpeed
                                exoPlayer.setPlaybackSpeed(nextSpeed)
                                showPill("Speed ${formatSpeedBadge(nextSpeed.toDouble())}")
                                hudTick++
                            }
                        )
                        HudPillButton(
                            label = aspectLabel,
                            icon = ObsidianIcons.AspectRatio,
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(68.dp)
                                .focusRequester(aspectFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = speedFocus
                                    right = muteFocus
                                },
                            onClick = {
                                aspectIndex = (aspectIndex + 1) % 3
                                val nextLabel = when (aspectIndex) {
                                    1 -> "Fill"
                                    2 -> "Zoom"
                                    else -> "Fit"
                                }
                                showPill("Aspect: $nextLabel")
                                hudTick++
                            }
                        )
                        HudCircleButton(
                            icon = if (isMuted) ObsidianIcons.VolumeOff else ObsidianIcons.VolumeOn,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            size = 36.dp,
                            iconSize = 16.dp,
                            focusScale = focusScale,
                            modifier = Modifier
                                .focusRequester(muteFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = aspectFocus
                                    right = volDownFocus
                                },
                            onClick = {
                                isMuted = !isMuted
                                exoPlayer.volume = if (isMuted) 0f else 1f
                                showPill(if (isMuted) "Muted" else "Unmuted")
                                hudTick++
                            }
                        )
                        HudPillButton(
                            label = "Vol-",
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(48.dp)
                                .focusRequester(volDownFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = muteFocus
                                    right = volUpFocus
                                },
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                                showPill("Volume ${volumePercent()}%")
                                hudTick++
                            }
                        )
                        HudPillButton(
                            label = "Vol+",
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(48.dp)
                                .focusRequester(volUpFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = volDownFocus
                                    right = exitFocus
                                },
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                                showPill("Volume ${volumePercent()}%")
                                hudTick++
                            }
                        )
                        HudPillButton(
                            label = "WebView",
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(78.dp)
                                .focusRequester(exitFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = volUpFocus
                                    right = FocusRequester.Cancel
                                },
                            onClick = { exitCleanly(null) }
                        )
                    }
                }
            }

            if (showQualityPicker && qualityOptions.isNotEmpty()) {
                QualityPickerPopup(
                    qualities = qualityOptions,
                    focusScale = focusScale,
                    onSelect = { opt ->
                        if (request.qualityVariants.isNotEmpty()) {
                            val chosen = request.qualityVariants.firstOrNull { it.id == opt.id }
                            if (chosen != null) {
                                val resumeMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                val keepPlaying = exoPlayer.playWhenReady
                                selectedVariantId = chosen.id
                                exoPlayer.setMediaSource(buildMediaSource(request, chosen), resumeMs)
                                exoPlayer.prepare()
                                exoPlayer.playWhenReady = keepPlaying
                                showPill("Quality: ${chosen.label}")
                            }
                        } else {
                            if (opt.id == "auto") {
                                hasQualityOverride = false
                                selectedAdaptiveLabel = null
                                trackSelector.setParameters(
                                    trackSelector.buildUponParameters()
                                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                )
                                showPill("Quality: Auto")
                            } else {
                                val parts = opt.id.split(':')
                                val gIdx = parts.getOrNull(0)?.toIntOrNull()
                                val tIdx = parts.getOrNull(1)?.toIntOrNull()
                                val grp = gIdx?.let { adaptiveVideoGroups.getOrNull(it) }
                                if (grp != null && tIdx != null) {
                                    hasQualityOverride = true
                                    selectedAdaptiveLabel = opt.label
                                    trackSelector.setParameters(
                                        trackSelector.buildUponParameters()
                                            .setOverrideForType(TrackSelectionOverride(grp.mediaTrackGroup, listOf(tIdx)))
                                    )
                                    showPill("Quality: ${opt.label}")
                                }
                            }
                        }
                        showQualityPicker = false
                        hudTick++
                    },
                    onDismiss = { showQualityPicker = false },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 28.dp, bottom = 148.dp)
                )
            }
        }
    }
}
