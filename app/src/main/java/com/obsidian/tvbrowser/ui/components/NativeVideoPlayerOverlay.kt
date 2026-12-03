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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.player.NativePlayerUiState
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
import kotlin.math.roundToInt

private enum class PlayerDrawer {
    NONE,
    SERVERS,
    QUALITY,
    AUDIO,
    SUBTITLES,
    SETTINGS
}

private val AnantAccent = Color(0xFFFF3B5C)
private val AnantSheetBg = Color(0xFA16131C)
private val AnantTooltipBg = Color(0xFF16131C)
private val AnantMuted = Color(0xFF9690A3)
private val AnantCircleBg = Color(0x40000000)
private val AnantFocusFill = Color(0x40FFFFFF)
private val AnantRowFocusFill = Color(0x29FFFFFF)

/**
 * Native Media3 ExoPlayer HUD styled to match AnantPlay's player skin:
 * top-left circle Back + title/resolution, dead-center Rewind / Play / Forward discs,
 * crimson-coral `#FF3B5C` seekbar, bottom-right icon chips with dark tooltip,
 * and full-height `#FA16131C` right-edge drawer sheets.
 */
@Composable
fun NativeVideoPlayerOverlay(
    uiState: NativePlayerUiState,
    webOptions: WebPageMediaOptions,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSelectQuality: (String) -> Unit,
    onSelectAudio: (String) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onCycleSubtitleSize: () -> Unit,
    onSelectWebServer: (WebServerOption) -> Unit,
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
    var focusedChipTip by remember { mutableStateOf<String?>(null) }
    var focusBottomChipOnReveal by remember { mutableStateOf(false) }

    val latestState by rememberUpdatedState(uiState)
    val latestHudVisible by rememberUpdatedState(hudVisible)
    val latestDrawer by rememberUpdatedState(activeDrawer)

    val backBtnFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val qualityChipFocus = remember { FocusRequester() }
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
            focusedChipTip = null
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
            if (focusBottomChipOnReveal) {
                focusBottomChipOnReveal = false
                runCatching { qualityChipFocus.requestFocus() }
            } else {
                runCatching { playPauseFocus.requestFocus() }
            }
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

    fun hideBackToVideoAfterPick() {
        activeDrawer = PlayerDrawer.NONE
        focusedChipTip = null
        hudVisible = false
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
                                    seekBadgeText = "\u25C0\u25C0  -10s"
                                    seekBadgeTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                if (ev.action == KeyEvent.ACTION_DOWN) {
                                    onSeekBy(SEEK_STEP_MS)
                                    seekBadgeText = "+10s  \u25B6\u25B6"
                                    seekBadgeTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_ENTER -> {
                                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                                    onTogglePlayPause()
                                    focusBottomChipOnReveal = false
                                    hudVisible = true
                                    interactionTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                                    focusBottomChipOnReveal = true
                                    hudVisible = true
                                    interactionTick++
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_MENU -> {
                                if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0) {
                                    focusBottomChipOnReveal = false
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
                                focusedChipTip = null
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

    val activeSrvLabel = webOptions.servers.firstOrNull { it.isActive }?.label
    val selectedQualityLabel = uiState.qualityChoices
        .firstOrNull { it.id == uiState.selectedQualityId }
        ?.label
        ?.substringBefore(" \u00B7")
        ?: "Auto"
    val qualityTipValue = if (selectedQualityLabel == "Auto" && uiState.videoHeight > 0) {
        if (uiState.videoHeight >= 2160) "2160p 4K" else "${uiState.videoHeight}p"
    } else {
        selectedQualityLabel
    }
    val selectedSubtitleLabel = uiState.subtitleChoices
        .firstOrNull { it.id == uiState.selectedSubtitleId }
        ?.label
        ?: "Off"

    Box(modifier = modifier.fillMaxSize()) {
        // AnantPlay seek / status notice pill (top-center)
        if (seekBadgeText != null && !hudVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = seekBadgeText ?: "",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Buffering / switching indicator
        if ((uiState.isSwitchingServer || uiState.isBuffering) && uiState.errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xB3000000))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                val statusText = if (uiState.isSwitchingServer) {
                    "Switching to ${uiState.switchingServerLabel ?: "server"}..."
                } else {
                    "Buffering..."
                }
                Text(
                    text = statusText,
                    color = if (uiState.isSwitchingServer) AnantAccent else Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Error overlay with Retry / Open Web Player fallback
        if (uiState.errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD6000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 380.dp, max = 560.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AnantSheetBg)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Hardware Player Could Not Open Stream",
                        color = AnantAccent,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = uiState.errorMessage,
                        color = AnantMuted,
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

        // Main AnantPlay Overlay HUD (visible while paused or interacting; hidden during drawer)
        AnimatedVisibility(
            visible = (hudVisible || !uiState.isPlaying) &&
                uiState.errorMessage == null &&
                activeDrawer == PlayerDrawer.NONE,
            enter = speedEnter(speedMode),
            exit = speedExit(speedMode)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Gradient Bar: 48dp Circle Back + Title + Resolution / Metadata subtitle
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xCC000000), Color.Transparent)
                            )
                        )
                        .padding(start = 16.dp, top = 14.dp, end = 24.dp, bottom = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AnantCircleButton(
                        icon = ObsidianIcons.ArrowLeft,
                        contentDescription = "Back to webpage",
                        circleSizeDp = 46,
                        iconSizeDp = 22,
                        focusScale = focusScale,
                        onClick = onExitToWebPlayer,
                        onFocused = { focusedChipTip = null },
                        modifier = Modifier
                            .focusRequester(backBtnFocus)
                            .focusProperties { down = playPauseFocus }
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.streamTitle.ifBlank { "AnantPlayer" },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val metaParts = buildList {
                            when {
                                uiState.videoHeight >= 2160 -> add("2160p 4K")
                                uiState.videoHeight > 0 -> add("${uiState.videoHeight}p")
                                uiState.streamKindLabel.isNotBlank() -> add(uiState.streamKindLabel)
                            }
                            if (!activeSrvLabel.isNullOrBlank()) add(activeSrvLabel)
                            if (uiState.playbackSpeed != 1.0f) add(formatSpeedLabel(uiState.playbackSpeed))
                            if (uiState.selectedSubtitleId != "off") add("CC: $selectedSubtitleLabel")
                        }
                        if (metaParts.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = metaParts.joinToString("  \u00B7  "),
                                color = Color(0xCCFFFFFF),
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Dead-Center Transport Cluster: -10s (52dp) · Play/Pause (68dp) · +10s (52dp)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    AnantCircleButton(
                        icon = ObsidianIcons.Rewind10,
                        contentDescription = "Rewind 10s",
                        circleSizeDp = 52,
                        iconSizeDp = 26,
                        focusScale = focusScale,
                        onClick = {
                            onSeekBy(-SEEK_STEP_MS)
                            interactionTick++
                        },
                        onFocused = { focusedChipTip = null },
                        modifier = Modifier.focusProperties {
                            up = backBtnFocus
                            down = seekBarFocus
                        }
                    )

                    AnantCircleButton(
                        icon = if (uiState.isPlaying) ObsidianIcons.Pause else ObsidianIcons.Play,
                        contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                        circleSizeDp = 68,
                        iconSizeDp = 32,
                        focusScale = focusScale,
                        onClick = {
                            onTogglePlayPause()
                            interactionTick++
                        },
                        onFocused = { focusedChipTip = null },
                        modifier = Modifier
                            .focusRequester(playPauseFocus)
                            .focusProperties {
                                up = backBtnFocus
                                down = seekBarFocus
                            }
                    )

                    AnantCircleButton(
                        icon = ObsidianIcons.Forward10,
                        contentDescription = "Forward 10s",
                        circleSizeDp = 52,
                        iconSizeDp = 26,
                        focusScale = focusScale,
                        onClick = {
                            onSeekBy(SEEK_STEP_MS)
                            interactionTick++
                        },
                        onFocused = { focusedChipTip = null },
                        modifier = Modifier.focusProperties {
                            up = backBtnFocus
                            down = seekBarFocus
                        }
                    )
                }

                // Bottom Bar: Seekbar with #FF3B5C track/thumb + Bottom-Right Chip Row + Focused Tooltip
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

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xCC000000))
                            )
                        )
                        .padding(start = 20.dp, top = 28.dp, end = 20.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tooltip badge right above the bottom-right icon chips (AnantPlay style)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (!focusedChipTip.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AnantTooltipBg)
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = focusedChipTip ?: "",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // AnantPlay Seekbar Row: 0:14 -----(●)--------------- 10:34
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatTimeMs(uiState.positionMs),
                            color = Color.White,
                            fontSize = 14.sp
                        )

                        AnantSeekBar(
                            progressFraction = progressFraction,
                            bufferedFraction = bufferedFraction,
                            onTogglePlayPause = {
                                onTogglePlayPause()
                                interactionTick++
                            },
                            onSeekBy = { delta ->
                                onSeekBy(delta)
                                interactionTick++
                            },
                            onFocused = { focusedChipTip = null },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(seekBarFocus)
                                .focusProperties {
                                    up = playPauseFocus
                                    down = qualityChipFocus
                                }
                        )

                        Text(
                            text = if (duration > 0L) formatTimeMs(duration) else "LIVE",
                            color = Color.White,
                            fontSize = 14.sp
                        )
                    }

                    // Bottom-Right AnantPlay Chip Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (webOptions.hasPrevEpisode) {
                                AnantChipIconButton(
                                    icon = ObsidianIcons.SkipPrev,
                                    contentDescription = webOptions.prevLabel,
                                    active = false,
                                    focusScale = focusScale,
                                    onFocused = { focusedChipTip = webOptions.prevLabel },
                                    onClick = {
                                        onSelectEpisode("prev")
                                        interactionTick++
                                    },
                                    modifier = Modifier.focusProperties { up = seekBarFocus }
                                )
                            }

                            if (webOptions.hasNextEpisode) {
                                AnantChipIconButton(
                                    icon = ObsidianIcons.SkipNext,
                                    contentDescription = webOptions.nextLabel,
                                    active = false,
                                    focusScale = focusScale,
                                    onFocused = { focusedChipTip = webOptions.nextLabel },
                                    onClick = {
                                        onSelectEpisode("next")
                                        interactionTick++
                                    },
                                    modifier = Modifier.focusProperties { up = seekBarFocus }
                                )
                            }

                            if (webOptions.servers.size >= 2) {
                                AnantChipIconButton(
                                    icon = ObsidianIcons.Servers,
                                    contentDescription = "Servers",
                                    active = false,
                                    focusScale = focusScale,
                                    onFocused = {
                                        focusedChipTip = if (!activeSrvLabel.isNullOrBlank()) {
                                            "Servers  \u00B7  $activeSrvLabel"
                                        } else {
                                            "Servers (${webOptions.servers.size})"
                                        }
                                    },
                                    onClick = {
                                        activeDrawer = PlayerDrawer.SERVERS
                                        interactionTick++
                                    },
                                    modifier = Modifier.focusProperties { up = seekBarFocus }
                                )
                            }

                            // HD Quality chip — always present in AnantPlay bar
                            AnantChipIconButton(
                                icon = ObsidianIcons.HdBadge,
                                contentDescription = "Quality",
                                active = uiState.selectedQualityId != "auto",
                                focusScale = focusScale,
                                onFocused = { focusedChipTip = "Quality  \u00B7  $qualityTipValue" },
                                onClick = {
                                    activeDrawer = PlayerDrawer.QUALITY
                                    interactionTick++
                                },
                                modifier = Modifier
                                    .focusRequester(qualityChipFocus)
                                    .focusProperties { up = seekBarFocus }
                            )

                            if (uiState.audioChoices.size > 1) {
                                val selectedAudioLabel = uiState.audioChoices
                                    .firstOrNull { it.id == uiState.selectedAudioId }
                                    ?.label
                                    ?: "Default"
                                AnantChipIconButton(
                                    icon = ObsidianIcons.MusicNote,
                                    contentDescription = "Audio",
                                    active = false,
                                    focusScale = focusScale,
                                    onFocused = { focusedChipTip = "Audio  \u00B7  $selectedAudioLabel" },
                                    onClick = {
                                        activeDrawer = PlayerDrawer.AUDIO
                                        interactionTick++
                                    },
                                    modifier = Modifier.focusProperties { up = seekBarFocus }
                                )
                            }

                            // Subtitles / CC chip — always present in AnantPlay bar
                            AnantChipIconButton(
                                icon = ObsidianIcons.Captions,
                                contentDescription = "Subtitles",
                                active = uiState.selectedSubtitleId != "off",
                                focusScale = focusScale,
                                onFocused = { focusedChipTip = "Subtitles  \u00B7  $selectedSubtitleLabel" },
                                onClick = {
                                    activeDrawer = PlayerDrawer.SUBTITLES
                                    interactionTick++
                                },
                                modifier = Modifier.focusProperties { up = seekBarFocus }
                            )

                            // More / Settings chip (Speed, Zoom Fit/Fill/Stretch, Sound, Web Player) — always present
                            AnantChipIconButton(
                                icon = ObsidianIcons.Tune,
                                contentDescription = "Settings",
                                active = uiState.playbackSpeed != 1.0f || uiState.isMuted,
                                focusScale = focusScale,
                                onFocused = { focusedChipTip = "Settings" },
                                onClick = {
                                    activeDrawer = PlayerDrawer.SETTINGS
                                    interactionTick++
                                },
                                modifier = Modifier.focusProperties { up = seekBarFocus }
                            )
                        }
                    }
                }
            }
        }

        // AnantPlay Full-Height Right-Edge Sheet Drawer (#FA16131C, 340dp)
        if (activeDrawer != PlayerDrawer.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x4D000000))
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(340.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))
                        .background(AnantSheetBg)
                        .padding(top = 20.dp, bottom = 14.dp, start = 8.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (activeDrawer) {
                        PlayerDrawer.SERVERS -> {
                            SheetHeader("Servers")
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                itemsIndexed(webOptions.servers, key = { idx, s -> "psrv_${idx}_${s.id}" }) { idx, srv ->
                                    AnantSheetRow(
                                        label = srv.label,
                                        selected = srv.isActive,
                                        focusScale = focusScale,
                                        onClick = {
                                            hideBackToVideoAfterPick()
                                            onSelectWebServer(srv)
                                        },
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                    )
                                }
                            }
                        }

                        PlayerDrawer.QUALITY -> {
                            SheetHeader("Quality")
                            val displayQualities = if (uiState.qualityChoices.size <= 1 && uiState.videoHeight > 0) {
                                val resStr = if (uiState.videoHeight >= 2160) "2160p 4K" else "${uiState.videoHeight}p"
                                listOf(TrackChoice("auto", "Auto ($resStr)", -1, -1))
                            } else {
                                uiState.qualityChoices
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                itemsIndexed(displayQualities, key = { _, c -> c.id }) { idx, choice ->
                                    AnantSheetRow(
                                        label = choice.label,
                                        selected = choice.id == uiState.selectedQualityId,
                                        focusScale = focusScale,
                                        onClick = {
                                            onSelectQuality(choice.id)
                                            hideBackToVideoAfterPick()
                                        },
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                    )
                                }
                            }
                            if (displayQualities.size <= 1) {
                                Text(
                                    text = "Single resolution provided by this stream.",
                                    color = AnantMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        PlayerDrawer.AUDIO -> {
                            SheetHeader("Audio")
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                itemsIndexed(uiState.audioChoices, key = { _, c -> c.id }) { idx, choice ->
                                    AnantSheetRow(
                                        label = choice.label,
                                        selected = choice.id == uiState.selectedAudioId,
                                        focusScale = focusScale,
                                        onClick = {
                                            onSelectAudio(choice.id)
                                            hideBackToVideoAfterPick()
                                        },
                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                    )
                                }
                            }
                        }

                        PlayerDrawer.SUBTITLES -> {
                            SheetHeader("Subtitles")
                            AnantSheetRow(
                                label = "Caption Size",
                                value = uiState.subtitleSize.label,
                                selected = false,
                                focusScale = focusScale,
                                onClick = {
                                    onCycleSubtitleSize()
                                    interactionTick++
                                },
                                modifier = Modifier.focusRequester(drawerFirstFocus)
                            )
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                itemsIndexed(uiState.subtitleChoices, key = { _, c -> c.id }) { _, choice ->
                                    AnantSheetRow(
                                        label = choice.label,
                                        selected = choice.id == uiState.selectedSubtitleId,
                                        focusScale = focusScale,
                                        onClick = {
                                            onSelectSubtitle(choice.id)
                                            hideBackToVideoAfterPick()
                                        }
                                    )
                                }
                            }
                            if (uiState.subtitleChoices.size <= 1) {
                                Text(
                                    text = "No subtitle tracks detected for this video.",
                                    color = AnantMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        PlayerDrawer.SETTINGS -> {
                            SheetHeader("Player Settings")
                            AnantSheetRow(
                                label = "Speed",
                                value = formatSpeedLabel(uiState.playbackSpeed),
                                selected = uiState.playbackSpeed != 1.0f,
                                focusScale = focusScale,
                                onClick = {
                                    onCycleSpeed()
                                    interactionTick++
                                },
                                modifier = Modifier.focusRequester(drawerFirstFocus)
                            )
                            AnantSheetRow(
                                label = "Zoom",
                                value = uiState.aspectMode.label,
                                selected = uiState.aspectMode.label != "Fit",
                                focusScale = focusScale,
                                onClick = {
                                    onCycleAspectRatio()
                                    interactionTick++
                                }
                            )
                            AnantSheetRow(
                                label = "Sound",
                                value = if (uiState.isMuted) "Muted" else "On",
                                selected = uiState.isMuted,
                                focusScale = focusScale,
                                onClick = {
                                    onToggleMute()
                                    interactionTick++
                                }
                            )
                            AnantSheetRow(
                                label = "Open in Web Player",
                                selected = false,
                                focusScale = focusScale,
                                onClick = {
                                    activeDrawer = PlayerDrawer.NONE
                                    onExitToWebPlayer()
                                }
                            )
                        }

                        PlayerDrawer.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(title: String) {
    Text(
        text = title,
        color = AnantMuted,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun AnantSheetRow(
    label: String,
    selected: Boolean,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = Color.Transparent,
            focusedContainerColor = AnantRowFocusFill
        ),
        border = obsidianSurfaceBorder(
            focusedColor = Color.White,
            defaultColor = Color.Transparent,
            radiusDp = 10
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = if (selected) AnantAccent else Color.White,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    color = AnantMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
            if (selected) {
                Icon(
                    imageVector = ObsidianIcons.Check,
                    contentDescription = "Selected",
                    tint = AnantAccent,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun AnantCircleButton(
    icon: ImageVector,
    contentDescription: String,
    circleSizeDp: Int,
    iconSizeDp: Int,
    focusScale: Float,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(circleSizeDp.dp)
            .onFocusChanged { if (it.hasFocus) onFocused() },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = AnantCircleBg,
            focusedContainerColor = AnantFocusFill
        ),
        border = obsidianSurfaceBorder(
            focusedColor = Color.White,
            defaultColor = Color.Transparent,
            radiusDp = 50
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(iconSizeDp.dp)
            )
        }
    }
}

@Composable
private fun AnantChipIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    focusScale: Float,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(42.dp)
            .onFocusChanged { if (it.hasFocus) onFocused() },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = Color.Transparent,
            focusedContainerColor = AnantFocusFill
        ),
        border = obsidianSurfaceBorder(
            focusedColor = Color.White,
            defaultColor = Color.Transparent,
            radiusDp = 50
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) AnantAccent else Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun AnantSeekBar(
    progressFraction: Float,
    bufferedFraction: Float,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier
) {
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    Surface(
        onClick = onTogglePlayPause,
        modifier = modifier
            .height(22.dp)
            .onFocusChanged { if (it.hasFocus) onFocused() }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            onSeekBy(-SEEK_STEP_MS)
                            return@onPreviewKeyEvent true
                        }

                        Key.DirectionRight -> {
                            onSeekBy(SEEK_STEP_MS)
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
            focusedContainerColor = Color(0x18FFFFFF)
        ),
        border = obsidianSurfaceBorder(
            focusedColor = Color.White,
            defaultColor = Color.Transparent,
            radiusDp = 10
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp)
                .onSizeChanged { trackWidthPx = it.width },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x4DFFFFFF))
            ) {
                if (bufferedFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(bufferedFraction)
                            .background(Color(0x55FFFFFF))
                    )
                }
                if (progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progressFraction)
                            .background(AnantAccent)
                    )
                }
            }
            if (trackWidthPx > 0) {
                val thumbSizePx = with(density) { 12.dp.toPx() }
                val thumbX = ((trackWidthPx - thumbSizePx) * progressFraction)
                    .roundToInt()
                    .coerceIn(0, (trackWidthPx - thumbSizePx.roundToInt()).coerceAtLeast(0))
                Box(
                    modifier = Modifier
                        .offset { IntOffset(thumbX, 0) }
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(AnantAccent)
                )
            }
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
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

private fun formatSpeedLabel(speed: Float): String {
    return if (speed == 1.0f || speed == 2.0f) {
        "${speed.toInt()}x"
    } else {
        String.format(Locale.US, "%.2gx", speed)
    }
}

private const val SEEK_STEP_MS = 10_000L
