package com.obsidian.tvbrowser.ui.components

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.media.DetectedMedia
import com.obsidian.tvbrowser.media.MediaKind
import com.obsidian.tvbrowser.media.MediaStreamDetector
import com.obsidian.tvbrowser.media.QualityVariant
import com.obsidian.tvbrowser.media.StreamFormat
import com.obsidian.tvbrowser.media.TrackOption
import com.obsidian.tvbrowser.media.VideoQualityOption
import com.obsidian.tvbrowser.media.VideoResizeMode
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsDrawerPage {
    CLOSED,
    MAIN,
    QUALITY,
    AUDIO,
    CAPTIONS,
    SPEED,
    ASPECT,
    STREAMS
}

@OptIn(UnstableApi::class)
@Composable
fun NativeMediaPlayer(
    initialMedia: DetectedMedia,
    availableStreams: List<DetectedMedia>,
    onSwitchToWebPlayer: () -> Unit,
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var activeMedia by remember(initialMedia.url) { mutableStateOf(initialMedia) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var cueLines by remember { mutableStateOf<List<String>>(emptyList()) }

    var isMuted by remember { mutableStateOf(false) }
    var volumePercent by remember { mutableIntStateOf(readSystemVolumePercent(audioManager)) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var resizeMode by remember { mutableStateOf(VideoResizeMode.FIT) }

    var videoQualities by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var selectedQualityLabel by remember(initialMedia.url) {
        mutableStateOf(initialMedia.qualityLabel ?: "Auto")
    }
    var audioTracks by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<TrackOption>>(emptyList()) }

    val combinedQualities = remember(
        videoQualities,
        activeMedia.variants,
        availableStreams,
        activeMedia.url
    ) {
        buildCombinedQualities(
            adaptiveQualities = videoQualities,
            mediaVariants = activeMedia.variants,
            availableStreams = availableStreams,
            activeUrl = activeMedia.url
        )
    }

    var hudVisible by remember { mutableStateOf(true) }
    var hudInteractionTick by remember { mutableIntStateOf(0) }
    var showVolumePopover by remember { mutableStateOf(false) }
    var drawerPage by remember { mutableStateOf(SettingsDrawerPage.CLOSED) }
    var focusedControlHint by remember { mutableStateOf("") }
    var transientFeedback by remember { mutableStateOf<String?>(null) }
    var transientTick by remember { mutableIntStateOf(0) }

    var scrubberFocused by remember { mutableStateOf(false) }

    val seekBarFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val volumeMuteFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }
    val surfaceHolderRef = remember { arrayOfNulls<SurfaceView>(1) }

    val exoPlayer = remember(context) {
        val headers = HashMap<String, String>()
        runCatching { CookieManager.getInstance().getCookie(initialMedia.url) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { headers["Cookie"] = it }
        initialMedia.pageUrl?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(initialMedia.userAgent ?: "Mozilla/5.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(headers)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .build()
    }

    LaunchedEffect(activeMedia.url) {
        errorMessage = null
        isBuffering = true
        cueLines = emptyList()
        videoQualities = emptyList()
        audioTracks = emptyList()
        subtitleTracks = emptyList()

        val subtitleConfigs = activeMedia.subtitles.mapNotNull { sub ->
            runCatching {
                val mime = if (sub.url.lowercase(Locale.US).contains(".srt")) {
                    MimeTypes.APPLICATION_SUBRIP
                } else {
                    MimeTypes.TEXT_VTT
                }
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(mime)
                    .setLanguage(sub.language)
                    .setLabel(sub.label)
                    .build()
            }.getOrNull()
        }

        val item = MediaItem.Builder()
            .setUri(activeMedia.url)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()

        exoPlayer.setMediaItem(item)
        if (activeMedia.startPositionMs > 0L) {
            exoPlayer.seekTo(activeMedia.startPositionMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
            }

            override fun onCues(cueGroup: CueGroup) {
                cueLines = cueGroup.cues.mapNotNull { cue ->
                    cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val parsed = parseMediaTracks(tracks)
                videoQualities = parsed.videoQualities
                audioTracks = parsed.audioTracks
                subtitleTracks = parsed.subtitleTracks
            }

            override fun onPlayerError(error: PlaybackException) {
                val fallback = activeMedia.fallbackUrl
                if (fallback != null && activeMedia.url != fallback && exoPlayer.currentPosition < 2500L) {
                    selectedQualityLabel = "Auto"
                    activeMedia = activeMedia.copy(
                        url = fallback,
                        format = MediaStreamDetector.inferFormatFromUrl(fallback, activeMedia.kind),
                        qualityHeight = MediaStreamDetector.inferQualityHeight(fallback),
                        qualityLabel = null,
                        fallbackUrl = null
                    )
                    transientFeedback = "Using default quality"
                    transientTick++
                } else {
                    isBuffering = false
                    errorMessage = error.localizedMessage ?: "Unable to play this stream"
                    hudVisible = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Poll playback position & duration
    LaunchedEffect(exoPlayer, activeMedia.url) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            bufferedMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d != C.TIME_UNSET && d > 0L) {
                durationMs = d
            }
            delay(350L)
        }
    }

    // Auto-hide HUD after 4.5s while playing without popovers/drawers open
    LaunchedEffect(hudVisible, isPlaying, drawerPage, showVolumePopover, hudInteractionTick) {
        if (hudVisible &&
            isPlaying &&
            drawerPage == SettingsDrawerPage.CLOSED &&
            !showVolumePopover &&
            errorMessage == null
        ) {
            delay(4500L)
            hudVisible = false
        }
    }

    // Auto-hide transient center feedback pill
    LaunchedEffect(transientTick) {
        if (transientFeedback != null) {
            delay(1300L)
            transientFeedback = null
        }
    }

    // Manage focus smoothly across HUD, Volume popover, and Right Settings Drawer
    LaunchedEffect(hudVisible, drawerPage, showVolumePopover) {
        withFrameNanos { }
        when {
            drawerPage != SettingsDrawerPage.CLOSED -> runCatching { drawerFirstFocus.requestFocus() }
            showVolumePopover -> runCatching { volumeMuteFocus.requestFocus() }
            hudVisible -> runCatching { playPauseFocus.requestFocus() }
        }
    }

    fun showTransient(msg: String) {
        transientFeedback = msg
        transientTick++
    }

    fun bumpHud() {
        hudVisible = true
        hudInteractionTick++
    }

    fun togglePlayPause(revealHud: Boolean = true) {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            if (!revealHud) showTransient("Paused")
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
            if (!revealHud) showTransient("Playing")
        }
        if (revealHud) bumpHud()
    }

    fun seekRelative(deltaMs: Long, revealHud: Boolean = true) {
        val dur = exoPlayer.duration
        val raw = (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
        val target = if (dur != C.TIME_UNSET && dur > 0L) raw.coerceAtMost(dur) else raw
        exoPlayer.seekTo(target)
        positionMs = target
        showTransient(if (deltaMs < 0) "-10s" else "+10s")
        if (revealHud) bumpHud()
    }

    fun adjustVolume(deltaSteps: Int) {
        if (audioManager != null) {
            val dir = if (deltaSteps >= 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
            volumePercent = readSystemVolumePercent(audioManager)
            if (isMuted && deltaSteps > 0) {
                isMuted = false
                exoPlayer.volume = 1f
            }
        } else {
            val next = (volumePercent + deltaSteps * 10).coerceIn(0, 100)
            volumePercent = next
            exoPlayer.volume = next / 100f
            isMuted = next == 0
        }
        showTransient(if (isMuted) "Muted" else "Volume $volumePercent%")
        hudInteractionTick++
    }

    fun toggleMute() {
        isMuted = !isMuted
        exoPlayer.volume = if (isMuted) 0f else 1f
        showTransient(if (isMuted) "Muted" else "Volume $volumePercent%")
        hudInteractionTick++
    }

    // Route TV remote keys cleanly
    DisposableEffect(Unit) {
        onRegisterKeyHandler { event ->
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    when {
                        drawerPage != SettingsDrawerPage.CLOSED && drawerPage != SettingsDrawerPage.MAIN -> {
                            drawerPage = SettingsDrawerPage.MAIN
                        }
                        drawerPage == SettingsDrawerPage.MAIN -> {
                            drawerPage = SettingsDrawerPage.CLOSED
                            bumpHud()
                        }
                        showVolumePopover -> {
                            showVolumePopover = false
                            bumpHud()
                        }
                        hudVisible && activeMedia.kind == MediaKind.VIDEO && isPlaying && errorMessage == null -> {
                            hudVisible = false
                        }
                        else -> onClose()
                    }
                }
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MENU) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    if (drawerPage != SettingsDrawerPage.CLOSED) {
                        drawerPage = SettingsDrawerPage.CLOSED
                    } else if (showVolumePopover) {
                        showVolumePopover = false
                    } else {
                        hudVisible = !hudVisible
                        if (hudVisible) hudInteractionTick++
                    }
                }
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
                event.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
            ) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    togglePlayPause(revealHud = true)
                }
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                if (event.action == KeyEvent.ACTION_DOWN) seekRelative(10_000L, revealHud = hudVisible)
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
                if (event.action == KeyEvent.ACTION_DOWN) seekRelative(-10_000L, revealHud = hudVisible)
                true
            } else if (!hudVisible && drawerPage == SettingsDrawerPage.CLOSED && !showVolumePopover) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            togglePlayPause(revealHud = true)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            seekRelative(-10_000L, revealHud = false)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            seekRelative(10_000L, revealHud = false)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                            bumpHud()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            } else {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    hudInteractionTick++
                }
                false
            }
        }
        onDispose {
            onRegisterKeyHandler(null)
        }
    }

    val isVideoVisible = activeMedia.kind == MediaKind.VIDEO && (videoWidth > 0 || videoHeight > 0 || isBuffering)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video SurfaceView
        if (activeMedia.kind == MediaKind.VIDEO) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val container = FrameLayout(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                    val sv = SurfaceView(ctx).apply {
                        holder.setKeepScreenOn(true)
                    }
                    surfaceHolderRef[0] = sv
                    container.addView(
                        sv,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER
                        )
                    )
                    exoPlayer.setVideoSurfaceView(sv)
                    container
                },
                update = { container ->
                    val sv = surfaceHolderRef[0] ?: return@AndroidView
                    applySurfaceResize(container, sv, videoWidth, videoHeight, resizeMode)
                }
            )
        }

        // Minimal Obsidian Audio-Only Stage
        if (activeMedia.kind == MediaKind.AUDIO || (!isVideoVisible && !isBuffering && errorMessage == null)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF0E1118), Color(0xFF07080B))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 360.dp, max = 560.dp)
                        .padding(bottom = 84.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(CircleShape)
                            .background(ObsidianColors.Accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = ObsidianIcons.MusicNote,
                            contentDescription = null,
                            tint = ObsidianColors.Accent,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    Text(
                        text = activeMedia.title,
                        color = ObsidianColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${activeMedia.format.label} Audio",
                        color = ObsidianColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Live Captions / Subtitles
        if (cueLines.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (hudVisible) 138.dp else 44.dp, start = 56.dp, end = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = cueLines.joinToString("\n"),
                    color = Color.White,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Minimal Buffering Pill
        if (isBuffering && errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Buffering...",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Transient Seek / Volume / Play-Pause Feedback Pill
        if (transientFeedback != null && !hudVisible && !isBuffering) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text(
                    text = transientFeedback ?: "",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Clean Error Card
        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 500.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianColors.Surface.copy(alpha = 0.95f))
                    .padding(24.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Unable to Play Stream",
                        color = ObsidianColors.Danger,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = errorMessage ?: "",
                        color = ObsidianColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Open Settings (gear icon) -> Streams to try another stream, or press Back.",
                        color = ObsidianColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // YouTube-TV Style Minimal Edge-to-Edge Gradient HUD
        if (hudVisible) {
            val isHudFocusable = drawerPage == SettingsDrawerPage.CLOSED && !showVolumePopover

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = isHudFocusable }
            ) {
                // Top Gradient Header
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.76f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 40.dp, vertical = 26.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeMedia.title,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val subtitleText = buildString {
                                append(activeMedia.format.label)
                                if (videoHeight > 0) append(" · ${videoHeight}p")
                                if (selectedQualityLabel != "Auto") append(" · $selectedQualityLabel")
                                if (playbackSpeed != 1.0f) append(" · ${playbackSpeed}x")
                            }
                            Text(
                                text = subtitleText,
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        CircularHudIconButton(
                            icon = ObsidianIcons.Close,
                            contentDescription = "Close Player",
                            size = 40.dp,
                            iconSize = 18.dp,
                            focusScale = focusScale,
                            modifier = Modifier
                                .focusProperties { down = seekBarFocus }
                                .onFocusChanged { if (it.isFocused) focusedControlHint = "Close" },
                            onClick = onClose
                        )
                    }
                }

                // Bottom Gradient Scrubber + Minimal Circular Controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.56f),
                                    Color.Black.copy(alpha = 0.92f)
                                )
                            )
                        )
                        .padding(start = 40.dp, end = 40.dp, top = 48.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Time labels + Focused control label
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatDurationMs(positionMs),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "/",
                                color = Color.White.copy(alpha = 0.45f),
                                fontSize = 12.sp
                            )
                            Text(
                                text = if (durationMs > 0L) formatDurationMs(durationMs) else "LIVE",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp
                            )
                        }

                        if (focusedControlHint.isNotEmpty()) {
                            Text(
                                text = focusedControlHint,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // YouTube-style thin expanding Timeline Scrubber
                    val progressFraction = if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val bufferedFraction = if (durationMs > 0L) {
                        (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    Surface(
                        onClick = { togglePlayPause() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .focusRequester(seekBarFocus)
                            .focusProperties { down = playPauseFocus }
                            .onFocusChanged {
                                scrubberFocused = it.isFocused
                                if (it.isFocused) focusedControlHint = "◄ / ► Seek 10s"
                            }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown) {
                                    when (ev.key) {
                                        Key.DirectionLeft -> {
                                            seekRelative(-10_000L)
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            seekRelative(10_000L)
                                            true
                                        }
                                        else -> false
                                    }
                                } else {
                                    false
                                }
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            pressedContainerColor = Color.Transparent
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(0.dp, Color.Transparent)),
                            focusedBorder = Border(BorderStroke(0.dp, Color.Transparent))
                        )
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            val trackHeight = if (scrubberFocused) 7.dp else 4.dp
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(trackHeight)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.24f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(bufferedFraction)
                                        .background(Color.White.copy(alpha = 0.42f))
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(progressFraction)
                                        .background(
                                            if (scrubberFocused) Color.White else ObsidianColors.AccentStrong
                                        )
                                )
                            }

                            if (scrubberFocused) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (progressFraction > 0.01f) {
                                        Spacer(modifier = Modifier.weight(progressFraction.coerceAtMost(0.99f)))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                    )
                                    val rem = (1f - progressFraction).coerceAtLeast(0.01f)
                                    Spacer(modifier = Modifier.weight(rem))
                                }
                            }
                        }
                    }

                    // Minimal Circular Icon Controls Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left transport & volume cluster
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularHudIconButton(
                                icon = ObsidianIcons.Rewind10,
                                contentDescription = "Rewind 10 seconds",
                                size = 42.dp,
                                iconSize = 18.dp,
                                focusScale = focusScale,
                                modifier = Modifier
                                    .focusProperties { up = seekBarFocus }
                                    .onFocusChanged { if (it.isFocused) focusedControlHint = "Rewind 10s" },
                                onClick = { seekRelative(-10_000L) }
                            )

                            CircularHudIconButton(
                                icon = if (isPlaying) ObsidianIcons.Pause else ObsidianIcons.Play,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                size = 50.dp,
                                iconSize = 22.dp,
                                primary = true,
                                focusScale = focusScale,
                                modifier = Modifier
                                    .focusRequester(playPauseFocus)
                                    .focusProperties { up = seekBarFocus }
                                    .onFocusChanged {
                                        if (it.isFocused) {
                                            focusedControlHint = if (isPlaying) "Pause" else "Play"
                                        }
                                    },
                                onClick = { togglePlayPause() }
                            )

                            CircularHudIconButton(
                                icon = ObsidianIcons.Forward10,
                                contentDescription = "Forward 10 seconds",
                                size = 42.dp,
                                iconSize = 18.dp,
                                focusScale = focusScale,
                                modifier = Modifier
                                    .focusProperties { up = seekBarFocus }
                                    .onFocusChanged { if (it.isFocused) focusedControlHint = "Forward 10s" },
                                onClick = { seekRelative(10_000L) }
                            )

                            CircularHudIconButton(
                                icon = if (isMuted || volumePercent == 0) ObsidianIcons.VolumeOff else ObsidianIcons.VolumeOn,
                                contentDescription = "Volume",
                                size = 42.dp,
                                iconSize = 18.dp,
                                focusScale = focusScale,
                                modifier = Modifier
                                    .focusProperties { up = seekBarFocus }
                                    .onFocusChanged {
                                        if (it.isFocused) {
                                            focusedControlHint = if (isMuted) "Volume (Muted)" else "Volume $volumePercent%"
                                        }
                                    },
                                onClick = {
                                    showVolumePopover = !showVolumePopover
                                    hudInteractionTick++
                                }
                            )
                        }

                        // Right quick toggles & settings gear cluster
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (subtitleTracks.isNotEmpty()) {
                                val ccActive = subtitleTracks.any { it.selected }
                                CircularHudIconButton(
                                    icon = ObsidianIcons.Captions,
                                    contentDescription = "Captions",
                                    size = 42.dp,
                                    iconSize = 18.dp,
                                    highlighted = ccActive,
                                    focusScale = focusScale,
                                    modifier = Modifier
                                        .focusProperties { up = seekBarFocus }
                                        .onFocusChanged {
                                            if (it.isFocused) {
                                                focusedControlHint = if (ccActive) "Captions (ON)" else "Captions (OFF)"
                                            }
                                        },
                                    onClick = { drawerPage = SettingsDrawerPage.CAPTIONS }
                                )
                            }

                            if (activeMedia.kind == MediaKind.VIDEO) {
                                val qualityBadgeText = when {
                                    videoHeight >= 2160 -> "4K"
                                    videoHeight >= 1440 -> "2K"
                                    videoHeight > 0 -> "${videoHeight}p"
                                    selectedQualityLabel.startsWith("Auto") -> "Auto"
                                    else -> selectedQualityLabel.substringBefore(' ')
                                }
                                Surface(
                                    onClick = { drawerPage = SettingsDrawerPage.QUALITY },
                                    modifier = Modifier
                                        .height(36.dp)
                                        .focusProperties { up = seekBarFocus }
                                        .onFocusChanged {
                                            if (it.isFocused) {
                                                focusedControlHint = "Quality: $selectedQualityLabel"
                                            }
                                        },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                                    colors = obsidianSurfaceColors(
                                        containerColor = Color.White.copy(alpha = 0.12f),
                                        focusedContainerColor = Color.White.copy(alpha = 0.26f)
                                    ),
                                    border = obsidianSurfaceBorder(
                                        focusedColor = Color.White,
                                        defaultColor = Color.White.copy(alpha = 0.18f),
                                        radiusDp = 50
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = qualityBadgeText,
                                            color = if (videoHeight >= 2160 || selectedQualityLabel.contains("4K")) {
                                                ObsidianColors.Accent
                                            } else {
                                                Color.White
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                CircularHudIconButton(
                                    icon = ObsidianIcons.AspectRatio,
                                    contentDescription = "Aspect Ratio",
                                    size = 42.dp,
                                    iconSize = 18.dp,
                                    focusScale = focusScale,
                                    modifier = Modifier
                                        .focusProperties { up = seekBarFocus }
                                        .onFocusChanged {
                                            if (it.isFocused) focusedControlHint = "Aspect: ${resizeMode.label}"
                                        },
                                    onClick = {
                                        val next = VideoResizeMode.entries[
                                            (resizeMode.ordinal + 1) % VideoResizeMode.entries.size
                                        ]
                                        resizeMode = next
                                        focusedControlHint = "Aspect: ${next.label}"
                                        bumpHud()
                                    }
                                )
                            }

                            CircularHudIconButton(
                                icon = ObsidianIcons.Settings,
                                contentDescription = "Player Settings",
                                size = 42.dp,
                                iconSize = 18.dp,
                                focusScale = focusScale,
                                modifier = Modifier
                                    .focusProperties { up = seekBarFocus }
                                    .onFocusChanged { if (it.isFocused) focusedControlHint = "Settings" },
                                onClick = { drawerPage = SettingsDrawerPage.MAIN }
                            )
                        }
                    }
                }
            }
        }

        // Sleek Inline Volume Popover (YouTube style, above bottom-left controls)
        if (showVolumePopover) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 40.dp, bottom = 92.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEB0C0E13))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvActionButton(
                        label = "-",
                        focusScale = focusScale,
                        onClick = { adjustVolume(-1) },
                        modifier = Modifier.width(42.dp)
                    )
                    CircularHudIconButton(
                        icon = if (isMuted || volumePercent == 0) ObsidianIcons.VolumeOff else ObsidianIcons.VolumeOn,
                        contentDescription = "Mute",
                        size = 40.dp,
                        iconSize = 18.dp,
                        highlighted = isMuted,
                        focusScale = focusScale,
                        modifier = Modifier.focusRequester(volumeMuteFocus),
                        onClick = { toggleMute() }
                    )
                    Box(
                        modifier = Modifier
                            .width(100.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.2f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(if (isMuted) 0f else (volumePercent / 100f).coerceIn(0f, 1f))
                                .background(ObsidianColors.AccentStrong)
                        )
                    }
                    Text(
                        text = if (isMuted) "Muted" else "$volumePercent%",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(44.dp)
                    )
                    TvActionButton(
                        label = "+",
                        focusScale = focusScale,
                        onClick = { adjustVolume(1) },
                        modifier = Modifier.width(42.dp)
                    )
                    TvActionButton(
                        label = "Done",
                        focusScale = focusScale,
                        onClick = {
                            showVolumePopover = false
                            bumpHud()
                        },
                        modifier = Modifier.width(64.dp),
                        accent = true
                    )
                }
            }
        }

        // Right-Docked Translucent YouTube-TV Settings Drawer
        if (drawerPage != SettingsDrawerPage.CLOSED) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.30f)),
                contentAlignment = Alignment.CenterEnd
            ) {
                Column(
                    modifier = Modifier
                        .width(350.dp)
                        .fillMaxHeight()
                        .background(Color(0xEB0C0E13))
                        .padding(horizontal = 22.dp, vertical = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val drawerTitle = when (drawerPage) {
                        SettingsDrawerPage.MAIN -> "Player Settings"
                        SettingsDrawerPage.QUALITY -> "Quality"
                        SettingsDrawerPage.AUDIO -> "Audio Track"
                        SettingsDrawerPage.CAPTIONS -> "Captions"
                        SettingsDrawerPage.SPEED -> "Playback Speed"
                        SettingsDrawerPage.ASPECT -> "Aspect Ratio"
                        SettingsDrawerPage.STREAMS -> "Streams"
                        SettingsDrawerPage.CLOSED -> ""
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = drawerTitle,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        CircularHudIconButton(
                            icon = if (drawerPage == SettingsDrawerPage.MAIN) ObsidianIcons.Close else ObsidianIcons.Back,
                            contentDescription = "Back",
                            size = 36.dp,
                            iconSize = 16.dp,
                            focusScale = focusScale,
                            onClick = {
                                if (drawerPage == SettingsDrawerPage.MAIN) {
                                    drawerPage = SettingsDrawerPage.CLOSED
                                    bumpHud()
                                } else {
                                    drawerPage = SettingsDrawerPage.MAIN
                                }
                            }
                        )
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        when (drawerPage) {
                            SettingsDrawerPage.MAIN -> {
                                if (activeMedia.kind == MediaKind.VIDEO) {
                                    val mainQualityValue = if (selectedQualityLabel == "Auto" && videoHeight > 0) {
                                        "Auto (${MediaStreamDetector.formatQualityLabel(videoHeight).substringBefore(' ')})"
                                    } else {
                                        selectedQualityLabel
                                    }
                                    item {
                                        DrawerMenuRow(
                                            label = "Quality",
                                            value = mainQualityValue,
                                            focusScale = focusScale,
                                            modifier = Modifier.focusRequester(drawerFirstFocus),
                                            onClick = { drawerPage = SettingsDrawerPage.QUALITY }
                                        )
                                    }
                                    item {
                                        DrawerMenuRow(
                                            label = "Playback Speed",
                                            value = if (playbackSpeed == 1.0f) "Normal" else "${playbackSpeed}x",
                                            focusScale = focusScale,
                                            onClick = { drawerPage = SettingsDrawerPage.SPEED }
                                        )
                                    }
                                    item {
                                        DrawerMenuRow(
                                            label = "Aspect Ratio",
                                            value = resizeMode.label,
                                            focusScale = focusScale,
                                            onClick = { drawerPage = SettingsDrawerPage.ASPECT }
                                        )
                                    }
                                } else {
                                    item {
                                        DrawerMenuRow(
                                            label = "Playback Speed",
                                            value = if (playbackSpeed == 1.0f) "Normal" else "${playbackSpeed}x",
                                            focusScale = focusScale,
                                            modifier = Modifier.focusRequester(drawerFirstFocus),
                                            onClick = { drawerPage = SettingsDrawerPage.SPEED }
                                        )
                                    }
                                }

                                if (audioTracks.size > 1) {
                                    val activeAudio = audioTracks.firstOrNull { it.selected }?.label ?: "Default"
                                    item {
                                        DrawerMenuRow(
                                            label = "Audio Track",
                                            value = activeAudio,
                                            focusScale = focusScale,
                                            onClick = { drawerPage = SettingsDrawerPage.AUDIO }
                                        )
                                    }
                                }

                                if (subtitleTracks.isNotEmpty()) {
                                    val activeSub = subtitleTracks.firstOrNull { it.selected }?.label ?: "Off"
                                    item {
                                        DrawerMenuRow(
                                            label = "Captions",
                                            value = activeSub,
                                            focusScale = focusScale,
                                            onClick = { drawerPage = SettingsDrawerPage.CAPTIONS }
                                        )
                                    }
                                }

                                if (availableStreams.size > 1) {
                                    item {
                                        DrawerMenuRow(
                                            label = "Streams",
                                            value = "${availableStreams.size} found",
                                            focusScale = focusScale,
                                            onClick = { drawerPage = SettingsDrawerPage.STREAMS }
                                        )
                                    }
                                }

                                item {
                                    DrawerMenuRow(
                                        label = "Play in Webpage",
                                        value = "Web",
                                        focusScale = focusScale,
                                        onClick = {
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            onSwitchToWebPlayer()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.QUALITY -> {
                                item {
                                    OptionChoiceRow(
                                        label = "Auto (Adaptive)",
                                        selected = selectedQualityLabel == "Auto",
                                        focusScale = focusScale,
                                        modifier = Modifier.focusRequester(drawerFirstFocus),
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                .build()
                                            val master = activeMedia.variants.firstOrNull { it.isMaster }
                                            selectedQualityLabel = "Auto"
                                            if (master != null && master.url != activeMedia.url) {
                                                activeMedia = activeMedia.copy(
                                                    url = master.url,
                                                    format = master.format,
                                                    startPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                                                    qualityHeight = 0,
                                                    qualityLabel = null,
                                                    isMasterPlaylist = true,
                                                    fallbackUrl = activeMedia.url
                                                )
                                            }
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                                itemsIndexed(combinedQualities) { _, q ->
                                    OptionChoiceRow(
                                        label = q.label,
                                        selected = selectedQualityLabel == q.label ||
                                            (q.variantUrl != null && q.variantUrl == activeMedia.url),
                                        focusScale = focusScale,
                                        onClick = {
                                            if (q.variantUrl == null) {
                                                val groups = exoPlayer.currentTracks.groups
                                                if (q.groupIndex in groups.indices) {
                                                    val group = groups[q.groupIndex].mediaTrackGroup
                                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                        .buildUpon()
                                                        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                                                        .setOverrideForType(
                                                            TrackSelectionOverride(group, listOf(q.trackIndex))
                                                        )
                                                        .build()
                                                    selectedQualityLabel = q.label
                                                }
                                            } else {
                                                selectedQualityLabel = q.label
                                                if (q.variantUrl != activeMedia.url) {
                                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                        .buildUpon()
                                                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                        .build()
                                                    activeMedia = activeMedia.copy(
                                                        url = q.variantUrl,
                                                        format = q.variantFormat ?: activeMedia.format,
                                                        startPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                                                        qualityHeight = q.height,
                                                        qualityLabel = q.label,
                                                        isMasterPlaylist = q.isMaster,
                                                        fallbackUrl = activeMedia.fallbackUrl ?: activeMedia.url
                                                    )
                                                }
                                            }
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.AUDIO -> {
                                itemsIndexed(audioTracks) { idx, track ->
                                    OptionChoiceRow(
                                        label = track.label,
                                        selected = track.selected,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                                        onClick = {
                                            val groups = exoPlayer.currentTracks.groups
                                            if (track.groupIndex in groups.indices) {
                                                val group = groups[track.groupIndex].mediaTrackGroup
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(group, listOf(track.trackIndex))
                                                    )
                                                    .build()
                                            }
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.CAPTIONS -> {
                                item {
                                    OptionChoiceRow(
                                        label = "Off",
                                        selected = subtitleTracks.none { it.selected },
                                        focusScale = focusScale,
                                        modifier = Modifier.focusRequester(drawerFirstFocus),
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                                itemsIndexed(subtitleTracks) { _, sub ->
                                    OptionChoiceRow(
                                        label = sub.label,
                                        selected = sub.selected,
                                        focusScale = focusScale,
                                        onClick = {
                                            val groups = exoPlayer.currentTracks.groups
                                            if (sub.groupIndex in groups.indices) {
                                                val group = groups[sub.groupIndex].mediaTrackGroup
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(group, listOf(sub.trackIndex))
                                                    )
                                                    .build()
                                            }
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.SPEED -> {
                                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                itemsIndexed(speeds) { idx, spd ->
                                    OptionChoiceRow(
                                        label = if (spd == 1.0f) "Normal (1.0x)" else "${spd}x",
                                        selected = playbackSpeed == spd,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                                        onClick = {
                                            playbackSpeed = spd
                                            exoPlayer.setPlaybackSpeed(spd)
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.ASPECT -> {
                                itemsIndexed(VideoResizeMode.entries) { idx, mode ->
                                    OptionChoiceRow(
                                        label = mode.label,
                                        selected = resizeMode == mode,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                                        onClick = {
                                            resizeMode = mode
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.STREAMS -> {
                                itemsIndexed(availableStreams) { idx, stream ->
                                    OptionChoiceRow(
                                        label = "${stream.format.label} · ${stream.url.substringAfter("://").take(38)}",
                                        selected = stream.url == activeMedia.url,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier,
                                        onClick = {
                                            selectedQualityLabel = stream.qualityLabel ?: "Auto"
                                            activeMedia = stream
                                            drawerPage = SettingsDrawerPage.CLOSED
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            SettingsDrawerPage.CLOSED -> Unit
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fullscreen HTML5 / YouTube D-pad controls + Skip Ad + Fullscreen Cursor Mode fallback.
 */
@Composable
fun WebFullscreenFallbackHud(
    isCursorMode: Boolean,
    onToggleCursorMode: (Boolean) -> Unit,
    onSkipAd: () -> Unit,
    onAction: (String) -> Unit,
    onExitFullscreen: () -> Unit,
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    hasDetectedMedia: Boolean = false,
    onOpenNativePlayer: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var feedbackPill by remember { mutableStateOf<String?>(null) }
    var feedbackTick by remember { mutableIntStateOf(0) }
    var webSpeedIdx by remember { mutableIntStateOf(0) }
    val webSpeedLabels = listOf("1x", "1.25x", "1.5x", "2x", "0.75x")

    val primaryFocus = remember { FocusRequester() }

    LaunchedEffect(controlsVisible, isCursorMode, interactionTick) {
        if (controlsVisible && !isCursorMode) {
            withFrameNanos { }
            runCatching { primaryFocus.requestFocus() }
            delay(4500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(feedbackTick) {
        if (feedbackPill != null) {
            delay(1500L)
            feedbackPill = null
        }
    }

    fun showToastPill(text: String) {
        feedbackPill = text
        feedbackTick++
    }

    DisposableEffect(isCursorMode) {
        onRegisterKeyHandler { event ->
            if (isCursorMode) {
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) {
                        onToggleCursorMode(false)
                        controlsVisible = true
                        interactionTick++
                    }
                    true
                } else {
                    false // MainActivity routes D-pad & OK to VirtualCursorLayout over fullscreenHost
                }
            } else if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    if (controlsVisible) {
                        controlsVisible = false
                    } else {
                        onExitFullscreen()
                    }
                }
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MENU) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    controlsVisible = !controlsVisible
                    if (controlsVisible) interactionTick++
                }
                true
            } else if (!controlsVisible) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            onAction("togglePlay")
                            showToastPill("Play / Pause")
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            onAction("seekBack")
                            showToastPill("-10s")
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            onAction("seekForward")
                            showToastPill("+10s")
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                            showToastPill("Volume ${readSystemVolumePercent(audioManager)}%")
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            controlsVisible = true
                            interactionTick++
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            } else {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    interactionTick++
                }
                false
            }
        }
        onDispose {
            onRegisterKeyHandler(null)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isCursorMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Cursor Mode · Click Skip/Controls · Back to exit cursor",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (feedbackPill != null && !controlsVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = feedbackPill ?: "",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (controlsVisible && !isCursorMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .padding(horizontal = 36.dp, vertical = 22.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularHudIconButton(
                            icon = ObsidianIcons.Rewind10,
                            contentDescription = "Rewind 10s",
                            size = 40.dp,
                            iconSize = 18.dp,
                            focusScale = focusScale,
                            onClick = {
                                onAction("seekBack")
                                interactionTick++
                            }
                        )
                        CircularHudIconButton(
                            icon = ObsidianIcons.Play,
                            contentDescription = "Play / Pause",
                            size = 46.dp,
                            iconSize = 20.dp,
                            primary = true,
                            focusScale = focusScale,
                            modifier = Modifier.focusRequester(primaryFocus),
                            onClick = {
                                onAction("togglePlay")
                                interactionTick++
                            }
                        )
                        CircularHudIconButton(
                            icon = ObsidianIcons.Forward10,
                            contentDescription = "Forward 10s",
                            size = 40.dp,
                            iconSize = 18.dp,
                            focusScale = focusScale,
                            onClick = {
                                onAction("seekForward")
                                interactionTick++
                            }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasDetectedMedia && onOpenNativePlayer != null) {
                            TvActionButton(
                                label = "TV Player",
                                focusScale = focusScale,
                                onClick = {
                                    controlsVisible = false
                                    onOpenNativePlayer()
                                },
                                modifier = Modifier.width(104.dp),
                                accent = true
                            )
                        }
                        TvActionButton(
                            label = "Skip Ad",
                            focusScale = focusScale,
                            onClick = {
                                onSkipAd()
                                showToastPill("Tried Skip Ad")
                                interactionTick++
                            },
                            modifier = Modifier.width(96.dp),
                            accent = !hasDetectedMedia || onOpenNativePlayer == null
                        )
                        TvActionButton(
                            label = "Mute",
                            focusScale = focusScale,
                            onClick = {
                                onAction("toggleMute")
                                showToastPill("Mute / Unmute")
                                interactionTick++
                            },
                            modifier = Modifier.width(68.dp)
                        )
                        TvActionButton(
                            label = webSpeedLabels[webSpeedIdx],
                            focusScale = focusScale,
                            onClick = {
                                webSpeedIdx = (webSpeedIdx + 1) % webSpeedLabels.size
                                onAction("cycleSpeed")
                                showToastPill("Speed ${webSpeedLabels[webSpeedIdx]}")
                                interactionTick++
                            },
                            modifier = Modifier.width(64.dp)
                        )
                        TvActionButton(
                            label = "Cursor",
                            focusScale = focusScale,
                            onClick = {
                                controlsVisible = false
                                onToggleCursorMode(true)
                            },
                            modifier = Modifier.width(88.dp)
                        )
                        TvActionButton(
                            label = "Vol -",
                            focusScale = focusScale,
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                                interactionTick++
                            },
                            modifier = Modifier.width(64.dp)
                        )
                        TvActionButton(
                            label = "Vol +",
                            focusScale = focusScale,
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                                interactionTick++
                            },
                            modifier = Modifier.width(64.dp)
                        )
                        CircularHudIconButton(
                            icon = ObsidianIcons.Close,
                            contentDescription = "Exit Fullscreen",
                            size = 40.dp,
                            iconSize = 18.dp,
                            focusScale = focusScale,
                            onClick = onExitFullscreen
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularHudIconButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    highlighted: Boolean = false
) {
    val bg = when {
        primary -> Color.White.copy(alpha = 0.22f)
        highlighted -> ObsidianColors.Accent.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val focusedBg = when {
        primary -> Color.White
        else -> Color.White.copy(alpha = 0.24f)
    }
    val iconTint = when {
        highlighted -> ObsidianColors.Accent
        else -> Color.White
    }
    val focusedIconTint = if (primary) Color.Black else Color.White

    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (focusScale > 1f) 1.08f else 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = bg,
            focusedContainerColor = focusedBg,
            pressedContainerColor = focusedBg,
            contentColor = iconTint,
            focusedContentColor = focusedIconTint,
            pressedContentColor = focusedIconTint
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(0.dp, Color.Transparent), shape = CircleShape),
            focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = CircleShape)
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun DrawerMenuRow(
    label: String,
    value: String,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = Color.White.copy(alpha = 0.06f),
            focusedContainerColor = Color.White.copy(alpha = 0.16f)
        ),
        border = obsidianSurfaceBorder(
            focusedColor = Color.White,
            defaultColor = Color.Transparent,
            radiusDp = 12
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = value,
                    color = ObsidianColors.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = ObsidianIcons.Forward,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun OptionChoiceRow(
    label: String,
    selected: Boolean,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f),
            focusedContainerColor = Color.White.copy(alpha = 0.16f)
        ),
        border = obsidianSurfaceBorder(
            focusedColor = Color.White,
            defaultColor = if (selected) ObsidianColors.Accent else Color.Transparent,
            radiusDp = 12
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = if (selected) ObsidianColors.Accent else Color.White,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.Accent)
                )
            }
        }
    }
}

private data class ParsedTracksResult(
    val videoQualities: List<VideoQualityOption>,
    val audioTracks: List<TrackOption>,
    val subtitleTracks: List<TrackOption>
)

@OptIn(UnstableApi::class)
private fun parseMediaTracks(tracks: Tracks): ParsedTracksResult {
    val qualities = ArrayList<VideoQualityOption>()
    val audio = ArrayList<TrackOption>()
    val subs = ArrayList<TrackOption>()

    for ((groupIdx, group) in tracks.groups.withIndex()) {
        when (group.type) {
            C.TRACK_TYPE_VIDEO -> {
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i, true)) continue
                    val fmt = group.getTrackFormat(i)
                    val h = fmt.height
                    val br = fmt.bitrate
                    val baseLabel = MediaStreamDetector.formatQualityLabel(h, bitrate = br)
                    val label = if (h > 0 && br > 0) {
                        "$baseLabel (${br / 1000} kbps)"
                    } else {
                        baseLabel
                    }
                    qualities.add(VideoQualityOption(label, groupIdx, i, h, br))
                }
            }

            C.TRACK_TYPE_AUDIO -> {
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val fmt = group.getTrackFormat(i)
                    val lang = fmt.language?.uppercase(Locale.US)
                    val lbl = fmt.label ?: lang ?: "Audio ${audio.size + 1}"
                    audio.add(TrackOption(lbl, groupIdx, i, group.isTrackSelected(i)))
                }
            }

            C.TRACK_TYPE_TEXT -> {
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val fmt = group.getTrackFormat(i)
                    val lbl = fmt.label ?: fmt.language?.uppercase(Locale.US) ?: "Captions ${subs.size + 1}"
                    subs.add(TrackOption(lbl, groupIdx, i, group.isTrackSelected(i)))
                }
            }
        }
    }

    val sortedQualities = qualities.sortedWith(
        compareByDescending<VideoQualityOption> { it.height }
            .thenByDescending { it.bitrate }
    )
    return ParsedTracksResult(
        videoQualities = sortedQualities,
        audioTracks = audio,
        subtitleTracks = subs
    )
}

private fun buildCombinedQualities(
    adaptiveQualities: List<VideoQualityOption>,
    mediaVariants: List<QualityVariant>,
    availableStreams: List<DetectedMedia>,
    activeUrl: String
): List<VideoQualityOption> {
    val out = ArrayList<VideoQualityOption>(adaptiveQualities.size + mediaVariants.size + 4)
    out.addAll(adaptiveQualities)

    val byUrl = LinkedHashMap<String, QualityVariant>()
    for (v in mediaVariants) {
        if (!byUrl.containsKey(v.url)) {
            byUrl[v.url] = v
        }
    }
    for (s in availableStreams) {
        if (s.kind != MediaKind.VIDEO) continue
        if (!byUrl.containsKey(s.url)) {
            val h = s.qualityHeight.takeIf { it > 0 } ?: MediaStreamDetector.inferQualityHeight(s.url)
            val lbl = s.qualityLabel ?: if (s.isMasterPlaylist) "Auto (${s.format.label})" else MediaStreamDetector.formatQualityLabel(h, s.format.label)
            byUrl[s.url] = QualityVariant(
                url = s.url,
                label = lbl,
                height = h,
                format = s.format,
                isMaster = s.isMasterPlaylist
            )
        }
    }

    for (v in byUrl.values) {
        if (v.url == activeUrl && adaptiveQualities.isNotEmpty()) continue
        if (v.isMaster && v.height == 0 && v.url == activeUrl) continue
        val fmtSuffix = v.format.label
        val displayLabel = if (v.label.contains(fmtSuffix, ignoreCase = true)) {
            v.label
        } else {
            "${v.label} · $fmtSuffix"
        }
        out.add(
            VideoQualityOption(
                label = displayLabel,
                groupIndex = -1,
                trackIndex = -1,
                height = v.height,
                bitrate = 0,
                variantUrl = v.url,
                variantFormat = v.format,
                isMaster = v.isMaster
            )
        )
    }

    return out.sortedWith(
        compareByDescending<VideoQualityOption> { it.height }
            .thenBy { if (it.variantUrl == null) 0 else 1 }
            .thenByDescending { it.bitrate }
    )
}

private fun applySurfaceResize(
    container: FrameLayout,
    surfaceView: SurfaceView,
    videoWidth: Int,
    videoHeight: Int,
    resizeMode: VideoResizeMode
) {
    val cw = container.width
    val ch = container.height
    if (cw <= 0 || ch <= 0 || videoWidth <= 0 || videoHeight <= 0 || resizeMode == VideoResizeMode.FILL) {
        val lp = surfaceView.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.CENTER
            surfaceView.layoutParams = lp
        }
        return
    }

    val containerAspect = cw.toFloat() / ch.toFloat()
    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
    var targetW = cw
    var targetH = ch

    when (resizeMode) {
        VideoResizeMode.FIT -> {
            if (videoAspect > containerAspect) {
                targetH = (cw / videoAspect).roundToInt()
            } else {
                targetW = (ch * videoAspect).roundToInt()
            }
        }
        VideoResizeMode.ZOOM -> {
            if (videoAspect > containerAspect) {
                targetW = (ch * videoAspect).roundToInt()
            } else {
                targetH = (cw / videoAspect).roundToInt()
            }
        }
        VideoResizeMode.FILL -> Unit
    }

    val lp = surfaceView.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.width != targetW || lp.height != targetH) {
        lp.width = targetW
        lp.height = targetH
        lp.gravity = Gravity.CENTER
        surfaceView.layoutParams = lp
    }
}

private fun readSystemVolumePercent(audioManager: AudioManager?): Int {
    if (audioManager == null) return 100
    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
    return ((cur * 100f) / max).roundToInt()
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
