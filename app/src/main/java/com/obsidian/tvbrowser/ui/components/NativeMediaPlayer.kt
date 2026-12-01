package com.obsidian.tvbrowser.ui.components

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.annotation.OptIn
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
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.media.DetectedMedia
import com.obsidian.tvbrowser.media.MediaKind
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

private enum class PlayerOptionPanel {
    NONE,
    QUALITY,
    AUDIO,
    CAPTIONS,
    SPEED,
    STREAMS
}

@OptIn(UnstableApi::class)
@Composable
fun NativeMediaPlayer(
    initialMedia: DetectedMedia,
    availableStreams: List<DetectedMedia>,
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
    var selectedQualityLabel by remember { mutableStateOf("Auto") }
    var audioTracks by remember { mutableStateOf<List<TrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<TrackOption>>(emptyList()) }

    var hudVisible by remember { mutableStateOf(true) }
    var hudInteractionTick by remember { mutableIntStateOf(0) }
    var activePanel by remember { mutableStateOf(PlayerOptionPanel.NONE) }
    var focusRecoveryTick by remember { mutableIntStateOf(0) }

    val playPauseFocus = remember { FocusRequester() }
    val panelItemFocus = remember { FocusRequester() }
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

    // Load active media item whenever stream switches
    LaunchedEffect(activeMedia.url) {
        errorMessage = null
        isBuffering = true
        cueLines = emptyList()
        videoQualities = emptyList()
        selectedQualityLabel = "Auto"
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
                isBuffering = false
                errorMessage = error.localizedMessage ?: "Unable to play this stream"
                hudVisible = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Poll playback position & duration while playing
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

    // Auto-hide HUD after 4.5s while playing without an option panel open
    LaunchedEffect(hudVisible, isPlaying, activePanel, hudInteractionTick) {
        if (hudVisible && isPlaying && activePanel == PlayerOptionPanel.NONE && errorMessage == null) {
            delay(4500L)
            hudVisible = false
        }
    }

    // Request focus onto HUD or option panel cleanly
    LaunchedEffect(hudVisible, activePanel, focusRecoveryTick) {
        if (activePanel != PlayerOptionPanel.NONE) {
            withFrameNanos { }
            runCatching { panelItemFocus.requestFocus() }
        } else if (hudVisible) {
            withFrameNanos { }
            runCatching { playPauseFocus.requestFocus() }
        }
    }

    fun bumpHud() {
        hudVisible = true
        hudInteractionTick++
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
        bumpHud()
    }

    fun seekRelative(deltaMs: Long) {
        val dur = exoPlayer.duration
        val raw = (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
        val target = if (dur != C.TIME_UNSET && dur > 0L) raw.coerceAtMost(dur) else raw
        exoPlayer.seekTo(target)
        positionMs = target
        bumpHud()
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
        bumpHud()
    }

    fun toggleMute() {
        isMuted = !isMuted
        exoPlayer.volume = if (isMuted) 0f else 1f
        bumpHud()
    }

    // Register remote key handler on MainActivity
    DisposableEffect(Unit) {
        onRegisterKeyHandler { event ->
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    if (activePanel != PlayerOptionPanel.NONE) {
                        activePanel = PlayerOptionPanel.NONE
                        bumpHud()
                    } else if (hudVisible && activeMedia.kind == MediaKind.VIDEO && isPlaying && errorMessage == null) {
                        hudVisible = false
                    } else {
                        onClose()
                    }
                }
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MENU) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    if (activePanel != PlayerOptionPanel.NONE) {
                        activePanel = PlayerOptionPanel.NONE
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
                    togglePlayPause()
                }
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                if (event.action == KeyEvent.ACTION_DOWN) seekRelative(10_000L)
                true
            } else if (event.keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
                if (event.action == KeyEvent.ACTION_DOWN) seekRelative(-10_000L)
                true
            } else if (!hudVisible && activePanel == PlayerOptionPanel.NONE) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                            togglePlayPause()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            seekRelative(-10_000L)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            seekRelative(10_000L)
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
                // HUD or panel is visible: let Compose focus system handle D-pad navigation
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

    val isVideo = activeMedia.kind == MediaKind.VIDEO && (videoWidth > 0 || videoHeight > 0 || isBuffering)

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

        // Audio-only centered obsidian card
        if (activeMedia.kind == MediaKind.AUDIO || (!isVideo && !isBuffering && errorMessage == null)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.Bg),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 380.dp, max = 560.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(ObsidianColors.Surface)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(ObsidianColors.Accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = ObsidianIcons.MusicNote,
                            contentDescription = null,
                            tint = ObsidianColors.Accent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = activeMedia.title,
                        color = ObsidianColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${activeMedia.format.label} Audio Stream",
                        color = ObsidianColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Subtitles / Captions overlay
        if (cueLines.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (hudVisible) 146.dp else 44.dp, start = 48.dp, end = 48.dp)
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

        // Buffering or Error pill
        if (isBuffering && errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(ObsidianColors.Surface.copy(alpha = 0.9f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Loading ${activeMedia.format.label} stream...",
                    color = ObsidianColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianColors.Surface.copy(alpha = 0.96f))
                    .padding(24.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Playback Error",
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
                        text = "Tip: If this site uses multiple streams, try Streams below or press Back to return.",
                        color = ObsidianColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Main Player HUD
        if (hudVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .focusProperties { canFocus = activePanel == PlayerOptionPanel.NONE }
                    .padding(horizontal = 32.dp, vertical = 24.dp)
            ) {
                // Top Header Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianColors.Surface.copy(alpha = 0.92f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeMedia.title,
                            color = ObsidianColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val info = buildString {
                            append(activeMedia.format.label)
                            if (videoHeight > 0) append(" · ${videoHeight}p")
                            if (selectedQualityLabel != "Auto") append(" ($selectedQualityLabel)")
                            append(" · ${playbackSpeed}x")
                        }
                        Text(
                            text = info,
                            color = ObsidianColors.Accent,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    TvActionButton(
                        label = "Close Player",
                        focusScale = focusScale,
                        onClick = onClose,
                        modifier = Modifier.width(130.dp)
                    )
                }

                // Bottom Controls Panel
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianColors.Surface.copy(alpha = 0.94f))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Interactive Seek Bar (focusable: Left/Right scrubs -10s / +10s)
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = formatDurationMs(positionMs),
                            color = ObsidianColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Surface(
                            onClick = { togglePlayPause() },
                            modifier = Modifier
                                .weight(1f)
                                .height(22.dp)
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
                            colors = obsidianSurfaceColors(
                                containerColor = ObsidianColors.Bg,
                                focusedContainerColor = ObsidianColors.SurfaceElevated
                            ),
                            border = obsidianSurfaceBorder(
                                focusedColor = ObsidianColors.Accent,
                                defaultColor = ObsidianColors.BorderSubtle,
                                radiusDp = 50
                            )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(ObsidianColors.BorderSubtle)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(bufferedFraction)
                                            .background(ObsidianColors.TextMuted.copy(alpha = 0.45f))
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(progressFraction)
                                            .background(ObsidianColors.AccentStrong)
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (durationMs > 0L) formatDurationMs(durationMs) else "LIVE",
                            color = ObsidianColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Transport + Volume + Quality/Audio/CC/Speed/Aspect/Streams Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left: Transport controls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerIconPill(
                                icon = ObsidianIcons.Rewind10,
                                label = "-10s",
                                focusScale = focusScale,
                                onClick = { seekRelative(-10_000L) }
                            )
                            PlayerIconPill(
                                icon = if (isPlaying) ObsidianIcons.Pause else ObsidianIcons.Play,
                                label = if (isPlaying) "Pause" else "Play",
                                focusScale = focusScale,
                                accent = true,
                                modifier = Modifier.focusRequester(playPauseFocus),
                                onClick = { togglePlayPause() }
                            )
                            PlayerIconPill(
                                icon = ObsidianIcons.Forward10,
                                label = "+10s",
                                focusScale = focusScale,
                                onClick = { seekRelative(10_000L) }
                            )

                            Spacer(modifier = Modifier.width(6.dp))

                            PlayerTextPill(
                                label = "Vol -",
                                focusScale = focusScale,
                                onClick = { adjustVolume(-1) }
                            )
                            PlayerIconPill(
                                icon = if (isMuted) ObsidianIcons.VolumeOff else ObsidianIcons.VolumeOn,
                                label = if (isMuted) "Muted" else "$volumePercent%",
                                focusScale = focusScale,
                                onClick = { toggleMute() }
                            )
                            PlayerTextPill(
                                label = "Vol +",
                                focusScale = focusScale,
                                onClick = { adjustVolume(1) }
                            )
                        }

                        // Right: Quality / Audio / CC / Speed / Aspect / Streams
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (activeMedia.kind == MediaKind.VIDEO) {
                                PlayerIconPill(
                                    icon = ObsidianIcons.Tune,
                                    label = "Quality: $selectedQualityLabel",
                                    focusScale = focusScale,
                                    onClick = { activePanel = PlayerOptionPanel.QUALITY }
                                )
                                PlayerIconPill(
                                    icon = ObsidianIcons.AspectRatio,
                                    label = resizeMode.label,
                                    focusScale = focusScale,
                                    onClick = {
                                        val next = VideoResizeMode.entries[
                                            (resizeMode.ordinal + 1) % VideoResizeMode.entries.size
                                        ]
                                        resizeMode = next
                                        bumpHud()
                                    }
                                )
                            }
                            if (audioTracks.size > 1) {
                                PlayerTextPill(
                                    label = "Audio",
                                    focusScale = focusScale,
                                    onClick = { activePanel = PlayerOptionPanel.AUDIO }
                                )
                            }
                            if (subtitleTracks.isNotEmpty()) {
                                PlayerIconPill(
                                    icon = ObsidianIcons.Captions,
                                    label = "CC",
                                    focusScale = focusScale,
                                    onClick = { activePanel = PlayerOptionPanel.CAPTIONS }
                                )
                            }
                            PlayerTextPill(
                                label = "${playbackSpeed}x",
                                focusScale = focusScale,
                                onClick = { activePanel = PlayerOptionPanel.SPEED }
                            )
                            if (availableStreams.size > 1) {
                                PlayerTextPill(
                                    label = "Streams (${availableStreams.size})",
                                    focusScale = focusScale,
                                    onClick = { activePanel = PlayerOptionPanel.STREAMS }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Sub-panels for Quality / Audio / Captions / Speed / Streams
        if (activePanel != PlayerOptionPanel.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.OverlayScrim),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 360.dp, max = 520.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(ObsidianColors.Surface)
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val panelTitle = when (activePanel) {
                        PlayerOptionPanel.QUALITY -> "Video Quality"
                        PlayerOptionPanel.AUDIO -> "Audio Track"
                        PlayerOptionPanel.CAPTIONS -> "Subtitles / Captions"
                        PlayerOptionPanel.SPEED -> "Playback Speed"
                        PlayerOptionPanel.STREAMS -> "Detected Page Streams"
                        PlayerOptionPanel.NONE -> ""
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = panelTitle,
                            color = ObsidianColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        TvActionButton(
                            label = "Back",
                            focusScale = focusScale,
                            onClick = {
                                activePanel = PlayerOptionPanel.NONE
                                bumpHud()
                            },
                            modifier = Modifier.width(90.dp)
                        )
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(270.dp)
                    ) {
                        when (activePanel) {
                            PlayerOptionPanel.QUALITY -> {
                                item {
                                    OptionChoiceRow(
                                        label = "Auto (Adaptive)",
                                        selected = selectedQualityLabel == "Auto",
                                        focusScale = focusScale,
                                        modifier = Modifier.focusRequester(panelItemFocus),
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                .build()
                                            selectedQualityLabel = "Auto"
                                            activePanel = PlayerOptionPanel.NONE
                                            bumpHud()
                                        }
                                    )
                                }
                                itemsIndexed(videoQualities) { _, q ->
                                    OptionChoiceRow(
                                        label = q.label,
                                        selected = selectedQualityLabel == q.label,
                                        focusScale = focusScale,
                                        onClick = {
                                            val groups = exoPlayer.currentTracks.groups
                                            if (q.groupIndex in groups.indices) {
                                                val group = groups[q.groupIndex].mediaTrackGroup
                                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(group, listOf(q.trackIndex))
                                                    )
                                                    .build()
                                                selectedQualityLabel = q.label
                                            }
                                            activePanel = PlayerOptionPanel.NONE
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            PlayerOptionPanel.AUDIO -> {
                                itemsIndexed(audioTracks) { idx, track ->
                                    OptionChoiceRow(
                                        label = track.label,
                                        selected = track.selected,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(panelItemFocus) else Modifier,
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
                                            activePanel = PlayerOptionPanel.NONE
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            PlayerOptionPanel.CAPTIONS -> {
                                item {
                                    OptionChoiceRow(
                                        label = "Off",
                                        selected = subtitleTracks.none { it.selected },
                                        focusScale = focusScale,
                                        modifier = Modifier.focusRequester(panelItemFocus),
                                        onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            activePanel = PlayerOptionPanel.NONE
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
                                            activePanel = PlayerOptionPanel.NONE
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            PlayerOptionPanel.SPEED -> {
                                val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                                itemsIndexed(speeds) { idx, spd ->
                                    OptionChoiceRow(
                                        label = "${spd}x",
                                        selected = playbackSpeed == spd,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(panelItemFocus) else Modifier,
                                        onClick = {
                                            playbackSpeed = spd
                                            exoPlayer.setPlaybackSpeed(spd)
                                            activePanel = PlayerOptionPanel.NONE
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            PlayerOptionPanel.STREAMS -> {
                                itemsIndexed(availableStreams) { idx, stream ->
                                    OptionChoiceRow(
                                        label = "${stream.format.label} · ${stream.url.substringAfter("://").take(46)}",
                                        selected = stream.url == activeMedia.url,
                                        focusScale = focusScale,
                                        modifier = if (idx == 0) Modifier.focusRequester(panelItemFocus) else Modifier,
                                        onClick = {
                                            activeMedia = stream
                                            activePanel = PlayerOptionPanel.NONE
                                            bumpHud()
                                        }
                                    )
                                }
                            }

                            PlayerOptionPanel.NONE -> Unit
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fallback D-pad controls when an encrypted/DRM HTML5 video stays in WebView fullscreen.
 */
@Composable
fun WebFullscreenFallbackHud(
    onAction: (String) -> Unit,
    onExitFullscreen: () -> Unit,
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var hintVisible by remember { mutableStateOf(true) }
    var lastHintText by remember { mutableStateOf("OK: Play/Pause · ◄/►: ±10s · ▲/▼: Volume · Back: Exit") }

    LaunchedEffect(hintVisible, lastHintText) {
        if (hintVisible) {
            delay(3200L)
            hintVisible = false
        }
    }

    DisposableEffect(Unit) {
        onRegisterKeyHandler { event ->
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    onExitFullscreen()
                }
                true
            } else if (event.action == KeyEvent.ACTION_DOWN) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        onAction("togglePlay")
                        lastHintText = "Play / Pause"
                        hintVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        onAction("seekBack")
                        lastHintText = "-10s"
                        hintVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        onAction("seekForward")
                        lastHintText = "+10s"
                        hintVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                        lastHintText = "Volume ${readSystemVolumePercent(audioManager)}%"
                        hintVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                        lastHintText = "Volume ${readSystemVolumePercent(audioManager)}%"
                        hintVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        hintVisible = !hintVisible
                        true
                    }
                    else -> false
                }
            } else {
                false
            }
        }
        onDispose {
            onRegisterKeyHandler(null)
        }
    }

    if (hintVisible) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 28.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(ObsidianColors.Surface.copy(alpha = 0.9f))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = lastHintText,
                    color = ObsidianColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun PlayerIconPill(
    icon: ImageVector,
    label: String,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = if (accent) ObsidianColors.Accent.copy(alpha = 0.18f) else ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(
            focusedColor = ObsidianColors.FocusRing,
            defaultColor = if (accent) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
            radiusDp = 10
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (accent) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = if (accent) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlayerTextPill(
    label: String,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(38.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(radiusDp = 10)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = ObsidianColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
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
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.16f) else ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(
            focusedColor = ObsidianColors.FocusRing,
            defaultColor = if (selected) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
            radiusDp = 10
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = if (selected) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Text(
                    text = "ACTIVE",
                    color = ObsidianColors.Accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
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
                    if (!group.isTrackSupported(i)) continue
                    val fmt = group.getTrackFormat(i)
                    val h = fmt.height
                    val br = fmt.bitrate
                    val label = when {
                        h > 0 && br > 0 -> "${h}p (${br / 1000} kbps)"
                        h > 0 -> "${h}p"
                        br > 0 -> "${br / 1000} kbps"
                        else -> "Video Track ${i + 1}"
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
