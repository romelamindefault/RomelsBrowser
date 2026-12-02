package com.obsidian.tvbrowser.ui.components

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.player.DetectedStream
import com.obsidian.tvbrowser.player.NativePlayerUiState
import com.obsidian.tvbrowser.player.StreamUrlClassifier
import com.obsidian.tvbrowser.player.TrackChoice
import com.obsidian.tvbrowser.player.WebPageMediaOptions
import com.obsidian.tvbrowser.player.WebServerOption
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedEnter
import com.obsidian.tvbrowser.ui.theme.speedExit
import com.obsidian.tvbrowser.ui.theme.speedFocusScale
import kotlinx.coroutines.delay
import java.util.Locale

private enum class PlayerDrawer {
    NONE,
    SERVERS,
    QUALITY,
    AUDIO,
    SUBTITLES
}

@Composable
fun NativeVideoPlayerOverlay(
    uiState: NativePlayerUiState,
    webOptions: WebPageMediaOptions,
    detectedStreams: List<DetectedStream>,
    activeStreamUrl: String,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSelectAudio: (String) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onCycleSubtitleSize: () -> Unit,
    onSelectWebServer: (WebServerOption) -> Unit,
    onSelectDetectedStream: (DetectedStream) -> Unit,
    onSelectEpisode: (String) -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleAspectRatio: () -> Unit,
    onToggleMute: () -> Unit,
    onRetry: () -> Unit,
    onExitToWebPlayer: () -> Unit,
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    modifier: Modifier = Modifier
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)

    var hudVisible by remember { mutableStateOf(true) }
    var activeDrawer by remember { mutableStateOf(PlayerDrawer.NONE) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var seekBadgeText by remember { mutableStateOf<String?>(null) }
    var seekBadgeTick by remember { mutableIntStateOf(0) }

    val latestState by rememberUpdatedState(uiState)
    val latestHudVisible by rememberUpdatedState(hudVisible)
    val latestDrawer by rememberUpdatedState(activeDrawer)

    val playPauseFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val webPlayerBtnFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }

    LaunchedEffect(
        hudVisible,
        uiState.isPlaying,
        uiState.isBuffering,
        uiState.isSwitchingServer,
        uiState.errorMessage,
        activeDrawer,
        interactionTick
    ) {
        if (hudVisible &&
            uiState.isPlaying &&
            !uiState.isBuffering &&
            !uiState.isSwitchingServer &&
            uiState.errorMessage == null &&
            activeDrawer == PlayerDrawer.NONE
        ) {
            delay(4000L)
            hudVisible = false
        }
    }

    LaunchedEffect(seekBadgeTick) {
        if (seekBadgeTick > 0) {
            delay(1000L)
            seekBadgeText = null
        }
    }

    LaunchedEffect(hudVisible, uiState.errorMessage) {
        if (uiState.errorMessage != null) {
            withFrameNanos { }
            runCatching { retryFocus.requestFocus() }
        } else if (hudVisible && activeDrawer == PlayerDrawer.NONE) {
            withFrameNanos { }
            runCatching { playPauseFocus.requestFocus() }
        }
    }

    LaunchedEffect(activeDrawer) {
        if (activeDrawer != PlayerDrawer.NONE) {
            withFrameNanos { }
            runCatching { drawerFirstFocus.requestFocus() }
        } else if (hudVisible) {
            withFrameNanos { }
            runCatching { playPauseFocus.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        val handler: (KeyEvent) -> Boolean = { ev ->
            val keyCode = ev.keyCode
            when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                        onTogglePlayPause()
                        hudVisible = true
                        interactionTick++
                    }
                    true
                }

                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (ev.action == KeyEvent.ACTION_DOWN) {
                        onSeekBy(-SEEK_STEP_MS)
                        seekBadgeText = "-10s"
                        seekBadgeTick++
                        interactionTick++
                    }
                    true
                }

                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (ev.action == KeyEvent.ACTION_DOWN) {
                        onSeekBy(SEEK_STEP_MS)
                        seekBadgeText = "+10s"
                        seekBadgeTick++
                        interactionTick++
                    }
                    true
                }

                KeyEvent.KEYCODE_BACK -> {
                    if (ev.action == KeyEvent.ACTION_DOWN) {
                        true
                    } else if (ev.action == KeyEvent.ACTION_UP) {
                        if (latestDrawer != PlayerDrawer.NONE) {
                            activeDrawer = PlayerDrawer.NONE
                            interactionTick++
                        } else {
                            onExitToWebPlayer()
                        }
                        true
                    } else {
                        true
                    }
                }

                else -> {
                    if (latestDrawer != PlayerDrawer.NONE) {
                        if (ev.action == KeyEvent.ACTION_DOWN) {
                            interactionTick++
                        }
                        false
                    } else if (!latestHudVisible && latestState.errorMessage == null) {
                        when (keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (ev.action == KeyEvent.ACTION_DOWN) {
                                    onSeekBy(-SEEK_STEP_MS)
                                    seekBadgeText = "-10s"
                                    seekBadgeTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                if (ev.action == KeyEvent.ACTION_DOWN) {
                                    onSeekBy(SEEK_STEP_MS)
                                    seekBadgeText = "+10s"
                                    seekBadgeTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_ENTER -> {
                                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                                    onTogglePlayPause()
                                    hudVisible = true
                                    interactionTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_DPAD_DOWN,
                            KeyEvent.KEYCODE_MENU -> {
                                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                                    hudVisible = true
                                    interactionTick++
                                }
                                true
                            }

                            else -> false
                        }
                    } else {
                        if (keyCode == KeyEvent.KEYCODE_MENU) {
                            if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                                hudVisible = false
                            }
                            true
                        } else {
                            if (ev.action == KeyEvent.ACTION_DOWN) {
                                interactionTick++
                            }
                            false
                        }
                    }
                }
            }
        }
        onRegisterKeyHandler(handler)
        onDispose {
            onRegisterKeyHandler(null)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Brief seek toast when seeking directly with Left/Right while HUD is hidden
        if (seekBadgeText != null && !hudVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(ObsidianColors.Surface.copy(alpha = 0.90f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = seekBadgeText ?: "",
                    color = ObsidianColors.Accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Subtle center status pill while switching server or buffering
        if ((uiState.isSwitchingServer || uiState.isBuffering) && uiState.errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                val statusText = if (uiState.isSwitchingServer) {
                    "Switching to ${uiState.switchingServerLabel ?: "server"}..."
                } else {
                    "Buffering..."
                }
                Text(
                    text = statusText,
                    color = if (uiState.isSwitchingServer) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Error fallback modal with Retry & Return to Web Player
        if (uiState.errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianColors.OverlayScrim),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 380.dp, max = 560.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianColors.Surface)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Hardware Player Could Not Open Stream",
                        color = ObsidianColors.Danger,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = uiState.errorMessage,
                        color = ObsidianColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvActionButton(
                            label = "Retry",
                            focusScale = focusScale,
                            onClick = onRetry,
                            accent = true,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(retryFocus)
                        )
                        TvActionButton(
                            label = "Use Web Player",
                            focusScale = focusScale,
                            onClick = onExitToWebPlayer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // AnantPlay-style Top + Bottom HUD
        AnimatedVisibility(
            visible = (hudVisible || !uiState.isPlaying) && uiState.errorMessage == null,
            enter = speedEnter(speedMode),
            exit = speedExit(speedMode)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top gradient bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.streamTitle.ifBlank { "Hardware 4K Player" },
                            color = ObsidianColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val kindSeg = uiState.streamKindLabel.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                        val resTag = when {
                            uiState.videoHeight >= 2160 -> "2160p 4K$kindSeg · Hardware Surface"
                            uiState.videoHeight > 0 -> "${uiState.videoHeight}p$kindSeg · Hardware Surface"
                            else -> "Hardware Surface$kindSeg · Press Back to Exit"
                        }
                        Text(
                            text = resTag,
                            color = ObsidianColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (webOptions.hasPrevEpisode) {
                            PlayerPillButton(
                                icon = ObsidianIcons.Back,
                                label = webOptions.prevLabel,
                                highlighted = false,
                                focusScale = focusScale,
                                onClick = {
                                    onSelectEpisode("prev")
                                    interactionTick++
                                },
                                modifier = Modifier.focusProperties { down = seekBarFocus }
                            )
                        }
                        if (webOptions.hasNextEpisode) {
                            PlayerPillButton(
                                icon = ObsidianIcons.Forward,
                                label = webOptions.nextLabel,
                                highlighted = false,
                                focusScale = focusScale,
                                onClick = {
                                    onSelectEpisode("next")
                                    interactionTick++
                                },
                                modifier = Modifier.focusProperties { down = seekBarFocus }
                            )
                        }
                        PlayerPillButton(
                            icon = ObsidianIcons.Back,
                            label = "Web Player",
                            highlighted = false,
                            focusScale = focusScale,
                            onClick = onExitToWebPlayer,
                            modifier = Modifier
                                .focusRequester(webPlayerBtnFocus)
                                .focusProperties { down = seekBarFocus }
                        )
                    }
                }

                // Bottom gradient controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))
                            )
                        )
                        .padding(horizontal = 28.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Interactive Seek Bar
                    val duration = uiState.durationMs.coerceAtLeast(0L)
                    val progressFraction = if (duration > 0L) {
                        (uiState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val bufferedFraction = if (duration > 0L) {
                        (uiState.bufferedPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            onClick = onTogglePlayPause,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .focusRequester(seekBarFocus)
                                .focusProperties {
                                    up = webPlayerBtnFocus
                                    down = playPauseFocus
                                }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown) {
                                        when (ev.key) {
                                            Key.DirectionLeft -> {
                                                onSeekBy(-SEEK_STEP_MS)
                                                interactionTick++
                                                return@onPreviewKeyEvent true
                                            }

                                            Key.DirectionRight -> {
                                                onSeekBy(SEEK_STEP_MS)
                                                interactionTick++
                                                return@onPreviewKeyEvent true
                                            }

                                            else -> Unit
                                        }
                                    }
                                    false
                                },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            colors = obsidianSurfaceColors(
                                containerColor = Color.Transparent,
                                focusedContainerColor = Color.White.copy(alpha = 0.08f)
                            ),
                            border = obsidianSurfaceBorder(
                                focusedColor = ObsidianColors.FocusRing,
                                defaultColor = Color.Transparent,
                                radiusDp = 10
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
                                        .background(Color.White.copy(alpha = 0.22f))
                                ) {
                                    if (bufferedFraction > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(bufferedFraction)
                                                .background(Color.White.copy(alpha = 0.30f))
                                        )
                                    }
                                    if (progressFraction > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(progressFraction)
                                                .background(ObsidianColors.AccentStrong)
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatTimeMs(uiState.positionMs),
                                color = ObsidianColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (duration > 0L) formatTimeMs(duration) else "LIVE",
                                color = ObsidianColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Control Buttons Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerIconButton(
                            icon = if (uiState.isPlaying) ObsidianIcons.Pause else ObsidianIcons.Play,
                            contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                            focusScale = focusScale,
                            onClick = {
                                onTogglePlayPause()
                                interactionTick++
                            },
                            modifier = Modifier
                                .focusRequester(playPauseFocus)
                                .focusProperties { up = seekBarFocus }
                        )

                        PlayerIconButton(
                            icon = ObsidianIcons.Rewind10,
                            contentDescription = "Rewind 10s",
                            focusScale = focusScale,
                            onClick = {
                                onSeekBy(-SEEK_STEP_MS)
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )

                        PlayerIconButton(
                            icon = ObsidianIcons.Forward10,
                            contentDescription = "Forward 10s",
                            focusScale = focusScale,
                            onClick = {
                                onSeekBy(SEEK_STEP_MS)
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        val serverCount = webOptions.servers.size + detectedStreams.size
                        if (webOptions.servers.isNotEmpty() || detectedStreams.size > 1) {
                            val activeSrvLabel = webOptions.servers.firstOrNull { it.isActive }?.label
                            PlayerPillButton(
                                icon = ObsidianIcons.ArrowRight,
                                label = if (!activeSrvLabel.isNullOrBlank()) {
                                    "Server: $activeSrvLabel"
                                } else {
                                    "Servers ($serverCount)"
                                },
                                highlighted = activeDrawer == PlayerDrawer.SERVERS,
                                focusScale = focusScale,
                                onClick = {
                                    activeDrawer = if (activeDrawer == PlayerDrawer.SERVERS) {
                                        PlayerDrawer.NONE
                                    } else {
                                        PlayerDrawer.SERVERS
                                    }
                                    interactionTick++
                                },
                                modifier = Modifier.focusProperties { up = seekBarFocus }
                            )
                        }

                        val selectedQualityLabel = uiState.qualityChoices
                            .firstOrNull { it.id == uiState.selectedQualityId }
                            ?.label
                            ?.substringBefore(" ·")
                            ?: "Auto"
                        PlayerPillButton(
                            icon = ObsidianIcons.Tune,
                            label = if (selectedQualityLabel == "Auto" && uiState.videoHeight > 0) {
                                "Auto (${uiState.videoHeight}p)"
                            } else {
                                selectedQualityLabel
                            },
                            highlighted = activeDrawer == PlayerDrawer.QUALITY,
                            focusScale = focusScale,
                            onClick = {
                                activeDrawer = if (activeDrawer == PlayerDrawer.QUALITY) {
                                    PlayerDrawer.NONE
                                } else {
                                    PlayerDrawer.QUALITY
                                }
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )

                        if (uiState.audioChoices.size > 1) {
                            PlayerPillButton(
                                icon = ObsidianIcons.MusicNote,
                                label = "Audio",
                                highlighted = activeDrawer == PlayerDrawer.AUDIO,
                                focusScale = focusScale,
                                onClick = {
                                    activeDrawer = if (activeDrawer == PlayerDrawer.AUDIO) {
                                        PlayerDrawer.NONE
                                    } else {
                                        PlayerDrawer.AUDIO
                                    }
                                    interactionTick++
                                },
                                modifier = Modifier.focusProperties { up = seekBarFocus }
                            )
                        }

                        val availSubs = (uiState.subtitleChoices.size - 1).coerceAtLeast(0)
                        val ccLabel = when {
                            uiState.selectedSubtitleId != "off" -> "CC On"
                            availSubs > 0 -> "CC ($availSubs)"
                            else -> "CC"
                        }
                        PlayerPillButton(
                            icon = ObsidianIcons.Captions,
                            label = ccLabel,
                            highlighted = activeDrawer == PlayerDrawer.SUBTITLES || uiState.selectedSubtitleId != "off",
                            focusScale = focusScale,
                            onClick = {
                                activeDrawer = if (activeDrawer == PlayerDrawer.SUBTITLES) {
                                    PlayerDrawer.NONE
                                } else {
                                    PlayerDrawer.SUBTITLES
                                }
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )

                        PlayerPillButton(
                            icon = null,
                            label = formatSpeedLabel(uiState.playbackSpeed),
                            highlighted = uiState.playbackSpeed != 1.0f,
                            focusScale = focusScale,
                            onClick = {
                                onCycleSpeed()
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )

                        PlayerPillButton(
                            icon = ObsidianIcons.AspectRatio,
                            label = uiState.aspectMode.label,
                            highlighted = false,
                            focusScale = focusScale,
                            onClick = {
                                onCycleAspectRatio()
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )

                        PlayerIconButton(
                            icon = if (uiState.isMuted) ObsidianIcons.VolumeOff else ObsidianIcons.VolumeOn,
                            contentDescription = if (uiState.isMuted) "Unmute" else "Mute",
                            tint = if (uiState.isMuted) ObsidianColors.WarningAmber else ObsidianColors.TextPrimary,
                            focusScale = focusScale,
                            onClick = {
                                onToggleMute()
                                interactionTick++
                            },
                            modifier = Modifier.focusProperties { up = seekBarFocus }
                        )
                    }
                }
            }
        }

        // Right-aligned Options Drawer (Servers & Streams / Quality / Audio / Subtitles & Size)
        if (activeDrawer != PlayerDrawer.NONE) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 28.dp)
                    .widthIn(min = 260.dp, max = 350.dp)
                    .heightIn(max = 400.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianColors.Surface.copy(alpha = 0.96f))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeDrawer) {
                    PlayerDrawer.SERVERS -> {
                        Text(
                            text = "Servers & Streams",
                            color = ObsidianColors.Accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val activeKey = StreamUrlClassifier.deduplicationKey(activeStreamUrl)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (webOptions.servers.isNotEmpty()) {
                                item(key = "hdr_page_srv") {
                                    Text(
                                        text = "PAGE SERVERS",
                                        color = ObsidianColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                itemsIndexed(webOptions.servers, key = { idx, s -> "psrv_${idx}_${s.id}" }) { idx, srv ->
                                    DrawerOptionRow(
                                        label = srv.label,
                                        selected = srv.isActive,
                                        focusScale = focusScale,
                                        onClick = {
                                            activeDrawer = PlayerDrawer.NONE
                                            onSelectWebServer(srv)
                                        },
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                    )
                                }
                            }
                            if (detectedStreams.isNotEmpty()) {
                                item(key = "hdr_det_streams") {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "CAPTURED STREAMS",
                                        color = ObsidianColors.TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                itemsIndexed(detectedStreams, key = { idx, st -> "dstr_${idx}_${st.url}" }) { idx, stream ->
                                    val isCur = StreamUrlClassifier.deduplicationKey(stream.url) == activeKey
                                    val host = UrlUtils.displayHost(stream.url)
                                    val kind = when {
                                        stream.mimeType?.contains("mpegurl", true) == true -> "HLS"
                                        stream.mimeType?.contains("dash", true) == true -> "DASH"
                                        else -> "VIDEO"
                                    }
                                    DrawerOptionRow(
                                        label = "Stream ${idx + 1} · $kind ($host)",
                                        selected = isCur,
                                        focusScale = focusScale,
                                        onClick = {
                                            activeDrawer = PlayerDrawer.NONE
                                            onSelectDetectedStream(stream)
                                        },
                                        modifier = if (webOptions.servers.isEmpty() && idx == 0) {
                                            Modifier.focusRequester(drawerFirstFocus)
                                        } else {
                                            Modifier
                                        }
                                    )
                                }
                            }
                        }
                    }

                    PlayerDrawer.SUBTITLES -> {
                        Text(
                            text = "Subtitles / Closed Captions",
                            color = ObsidianColors.Accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        DrawerOptionRow(
                            label = "Caption Size: ${uiState.subtitleSize.label}",
                            selected = false,
                            focusScale = focusScale,
                            onClick = {
                                onCycleSubtitleSize()
                                interactionTick++
                            },
                            modifier = Modifier.focusRequester(drawerFirstFocus)
                        )
                        if (uiState.subtitleChoices.size <= 1) {
                            Text(
                                text = "No external or embedded captions found on this stream yet.",
                                color = ObsidianColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(uiState.subtitleChoices, key = { _, c -> c.id }) { _, choice ->
                                DrawerOptionRow(
                                    label = choice.label,
                                    selected = choice.id == uiState.selectedSubtitleId,
                                    focusScale = focusScale,
                                    onClick = {
                                        onSelectSubtitle(choice.id)
                                        activeDrawer = PlayerDrawer.NONE
                                    }
                                )
                            }
                        }
                    }

                    PlayerDrawer.QUALITY,
                    PlayerDrawer.AUDIO -> {
                        val (drawerTitle, choices, selectedId, onPick) = if (activeDrawer == PlayerDrawer.QUALITY) {
                            TrackDrawerSpec(
                                title = "Video Quality",
                                choices = uiState.qualityChoices,
                                selectedId = uiState.selectedQualityId,
                                onPick = { id ->
                                    onSelectQuality(id)
                                    activeDrawer = PlayerDrawer.NONE
                                }
                            )
                        } else {
                            TrackDrawerSpec(
                                title = "Audio Track",
                                choices = uiState.audioChoices,
                                selectedId = uiState.selectedAudioId.orEmpty(),
                                onPick = { id ->
                                    onSelectAudio(id)
                                    activeDrawer = PlayerDrawer.NONE
                                }
                            )
                        }
                        Text(
                            text = drawerTitle,
                            color = ObsidianColors.Accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(choices, key = { _, c -> c.id }) { idx, choice ->
                                DrawerOptionRow(
                                    label = choice.label,
                                    selected = choice.id == selectedId,
                                    focusScale = focusScale,
                                    onClick = { onPick(choice.id) },
                                    modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                )
                            }
                        }
                    }

                    PlayerDrawer.NONE -> Unit
                }
            }
        }
    }
}

private data class TrackDrawerSpec(
    val title: String,
    val choices: List<TrackChoice>,
    val selectedId: String,
    val onPick: (String) -> Unit
)

@Composable
private fun DrawerOptionRow(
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
            containerColor = if (selected) ObsidianColors.Accent.copy(alpha = 0.18f) else ObsidianColors.SurfaceElevated,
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = if (selected) ObsidianColors.Accent else ObsidianColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = ObsidianColors.TextPrimary
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(40.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.SurfaceElevated.copy(alpha = 0.88f),
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(radiusDp = 10)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PlayerPillButton(
    icon: ImageVector?,
    label: String,
    highlighted: Boolean,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fg = if (highlighted) ObsidianColors.Accent else ObsidianColors.TextPrimary
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = if (highlighted) ObsidianColors.Accent.copy(alpha = 0.16f) else ObsidianColors.SurfaceElevated.copy(alpha = 0.88f),
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(
            focusedColor = ObsidianColors.FocusRing,
            defaultColor = if (highlighted) ObsidianColors.Accent else ObsidianColors.BorderSubtle,
            radiusDp = 10
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                color = fg,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun formatSpeedLabel(speed: Float): String {
    return if (speed == 1.0f || speed == 2.0f) {
        "${speed.toInt()}.0x"
    } else {
        String.format(Locale.US, "%.2gx", speed)
    }
}

private const val SEEK_STEP_MS = 10_000L
