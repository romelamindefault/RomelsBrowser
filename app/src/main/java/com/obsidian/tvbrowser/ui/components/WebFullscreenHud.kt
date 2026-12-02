package com.obsidian.tvbrowser.ui.components

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.speedFocusScale
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class VideoQualityOption(
    val id: String,
    val label: String,
    val selected: Boolean
)

data class FullscreenVideoState(
    val hasVideo: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val bufferedSec: Double = 0.0,
    val isPaused: Boolean = false,
    val isMuted: Boolean = false,
    val speed: Double = 1.0,
    val title: String = "",
    val aspectMode: String = "fit",
    val captionsEnabled: Boolean = false,
    val hasCaptions: Boolean = false,
    val currentQualityLabel: String = "Auto",
    val qualities: List<VideoQualityOption> = emptyList(),
    val hasSettingsButton: Boolean = false,
    val currentSrc: String = ""
)

fun parseFullscreenVideoState(rawJsResult: String?): FullscreenVideoState {
    if (rawJsResult.isNullOrBlank() || rawJsResult == "null") return FullscreenVideoState()
    return runCatching {
        val unwrapped = when (val parsed = JSONTokener(rawJsResult).nextValue()) {
            is String -> if (parsed.isBlank() || parsed == "{}") return FullscreenVideoState() else JSONObject(parsed)
            is JSONObject -> parsed
            else -> return FullscreenVideoState()
        }
        if (!unwrapped.optBoolean("hasVideo", false)) return FullscreenVideoState()

        val rawQualities = unwrapped.optJSONArray("qualities")
        val qualityList = buildList {
            if (rawQualities != null) {
                for (i in 0 until rawQualities.length()) {
                    val item = rawQualities.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val label = item.optString("label")
                    if (id.isNotBlank() && label.isNotBlank()) {
                        add(VideoQualityOption(id = id, label = label, selected = item.optBoolean("selected", false)))
                    }
                }
            }
        }

        FullscreenVideoState(
            hasVideo = true,
            currentTimeSec = unwrapped.optDouble("currentTime", 0.0).coerceAtLeast(0.0),
            durationSec = unwrapped.optDouble("duration", 0.0).coerceAtLeast(0.0),
            bufferedSec = unwrapped.optDouble("buffered", 0.0).coerceAtLeast(0.0),
            isPaused = unwrapped.optBoolean("paused", false),
            isMuted = unwrapped.optBoolean("muted", false),
            speed = unwrapped.optDouble("speed", 1.0).takeIf { it > 0.0 } ?: 1.0,
            title = unwrapped.optString("title", ""),
            aspectMode = unwrapped.optString("aspect", "fit").ifBlank { "fit" },
            captionsEnabled = unwrapped.optBoolean("captionsOn", false),
            hasCaptions = unwrapped.optBoolean("hasCaptions", false),
            currentQualityLabel = unwrapped.optString("qualityLabel", "Auto").ifBlank { "Auto" },
            qualities = qualityList,
            hasSettingsButton = unwrapped.optBoolean("hasSettings", false),
            currentSrc = unwrapped.optString("currentSrc", "")
        )
    }.getOrDefault(FullscreenVideoState())
}

/**
 * AnantPlay-style fullscreen TV overlay layered safely over the webpage's own HTML5 player.
 * Auto-hides while playing; appears on Pause, Menu, or D-pad Up/Down; includes virtual mouse toggle.
 */
@Composable
fun WebFullscreenHud(
    isMenuOpen: Boolean,
    showQualityPicker: Boolean,
    interactionTick: Int,
    videoState: FullscreenVideoState,
    native4kAvailable: Boolean,
    isLaunchingNative4k: Boolean,
    externalToast: String?,
    externalToastTick: Int,
    onBumpMenu: () -> Unit,
    onDismissHud: () -> Unit,
    onOpenQualityPicker: () -> Unit,
    onCloseQualityPicker: () -> Unit,
    onAction: (action: String, arg: String?) -> Unit,
    onSeekTo: (Double) -> Unit,
    onSkipAd: () -> Unit,
    onLaunchNative4k: () -> Unit,
    onSwitchToMouse: () -> Unit,
    onExitFullscreen: () -> Unit
) {
    val context = LocalContext.current
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var localToast by remember { mutableStateOf<String?>(null) }
    var localToastTick by remember { mutableIntStateOf(0) }
    var optimisticSeekSec by remember { mutableStateOf<Double?>(null) }
    var wasQualityPickerOpen by remember { mutableStateOf(false) }

    val seekBarFocus = remember { FocusRequester() }
    val rewindFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val forwardFocus = remember { FocusRequester() }
    val native4kFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val captionsFocus = remember { FocusRequester() }
    val speedFocus = remember { FocusRequester() }
    val aspectFocus = remember { FocusRequester() }
    val muteFocus = remember { FocusRequester() }
    val volDownFocus = remember { FocusRequester() }
    val volUpFocus = remember { FocusRequester() }
    val skipAdFocus = remember { FocusRequester() }
    val mouseFocus = remember { FocusRequester() }
    val exitFocus = remember { FocusRequester() }

    LaunchedEffect(videoState.currentTimeSec) {
        optimisticSeekSec = null
    }

    LaunchedEffect(externalToastTick) {
        if (!externalToast.isNullOrBlank()) {
            localToast = externalToast
            localToastTick++
        }
    }

    LaunchedEffect(localToastTick) {
        if (localToast != null) {
            delay(1400L)
            localToast = null
        }
    }

    // Auto-hide HUD after 4.5s of inactivity while video is actively playing
    LaunchedEffect(isMenuOpen, interactionTick, videoState.isPaused, showQualityPicker) {
        if (isMenuOpen && !videoState.isPaused && !showQualityPicker) {
            delay(4500L)
            onDismissHud()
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

    fun showPill(text: String) {
        localToast = text
        localToastTick++
    }

    fun volumePercent(): Int {
        if (audioManager == null) return 100
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return ((cur * 100f) / max).roundToInt()
    }

    val displayedSec = optimisticSeekSec ?: videoState.currentTimeSec
    val durationSec = videoState.durationSec
    val aspectLabel = when (videoState.aspectMode.lowercase(Locale.US)) {
        "fill" -> "Fill"
        "zoom" -> "Zoom"
        else -> "Fit"
    }

    if (isMenuOpen || localToast != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (localToast != null) {
            Box(
                modifier = Modifier
                    .align(if (isMenuOpen) Alignment.TopCenter else Alignment.Center)
                    .padding(top = if (isMenuOpen) 24.dp else 0.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.78f))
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
                // Title + status badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = videoState.title.ifBlank { "Playing Video" },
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
                        if (videoState.isPaused) {
                            StatusChip(
                                text = "PAUSED",
                                bg = ObsidianColors.Accent.copy(alpha = 0.24f),
                                fg = ObsidianColors.Accent
                            )
                        }
                        StatusChip(
                            text = videoState.currentQualityLabel,
                            bg = Color.White.copy(alpha = 0.12f),
                            fg = Color.White
                        )
                        StatusChip(
                            text = formatSpeedBadge(videoState.speed),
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

                // Interactive D-pad seek bar with live elapsed / duration times
                VideoProgressSeekBar(
                    currentTimeSec = displayedSec,
                    durationSec = durationSec,
                    bufferedSec = videoState.bufferedSec,
                    focusRequester = seekBarFocus,
                    downFocus = playPauseFocus,
                    onStepSeek = { delta ->
                        val base = optimisticSeekSec ?: videoState.currentTimeSec
                        val upper = if (durationSec > 0.5) durationSec - 0.25 else Double.MAX_VALUE
                        val nextSec = (base + delta).coerceIn(0.0, upper)
                        optimisticSeekSec = nextSec
                        onSeekTo(nextSec)
                        showPill(if (delta > 0) "+${delta.roundToInt()}s" else "${delta.roundToInt()}s")
                        onBumpMenu()
                    },
                    onTogglePlay = {
                        onAction("togglePlay", null)
                        showPill(if (videoState.isPaused) "Play" else "Pause")
                        onBumpMenu()
                    }
                )

                // Remote-friendly TV controls row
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
                                onAction("seekBack", null)
                                showPill("-10s")
                                onBumpMenu()
                            }
                        )
                        HudCircleButton(
                            icon = if (videoState.isPaused) ObsidianIcons.Play else ObsidianIcons.Pause,
                            contentDescription = if (videoState.isPaused) "Play" else "Pause",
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
                                onAction("togglePlay", null)
                                showPill(if (videoState.isPaused) "Play" else "Pause")
                                onBumpMenu()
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
                                    right = native4kFocus
                                },
                            onClick = {
                                onAction("seekForward", null)
                                showPill("+10s")
                                onBumpMenu()
                            }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudPillButton(
                            label = if (isLaunchingNative4k) "Loading..." else "Native 4K",
                            focusScale = focusScale,
                            highlighted = native4kAvailable || isLaunchingNative4k,
                            modifier = Modifier
                                .width(84.dp)
                                .focusRequester(native4kFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = forwardFocus
                                    right = qualityFocus
                                },
                            onClick = {
                                if (!isLaunchingNative4k) {
                                    onLaunchNative4k()
                                    onBumpMenu()
                                }
                            }
                        )
                        HudPillButton(
                            label = videoState.currentQualityLabel,
                            icon = ObsidianIcons.Tune,
                            focusScale = focusScale,
                            highlighted = showQualityPicker,
                            modifier = Modifier
                                .width(76.dp)
                                .focusRequester(qualityFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = native4kFocus
                                    right = captionsFocus
                                },
                            onClick = {
                                if (videoState.qualities.isNotEmpty()) {
                                    if (showQualityPicker) onCloseQualityPicker() else onOpenQualityPicker()
                                    onBumpMenu()
                                } else {
                                    onAction("setQuality", "openSettings")
                                    onSwitchToMouse()
                                }
                            }
                        )
                        HudPillButton(
                            label = "CC",
                            icon = ObsidianIcons.Captions,
                            focusScale = focusScale,
                            highlighted = videoState.captionsEnabled,
                            modifier = Modifier
                                .width(54.dp)
                                .focusRequester(captionsFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = qualityFocus
                                    right = speedFocus
                                },
                            onClick = {
                                onAction("toggleCaptions", null)
                                showPill(if (videoState.captionsEnabled) "Captions OFF" else "Captions ON")
                                onBumpMenu()
                            }
                        )
                        HudPillButton(
                            label = formatSpeedBadge(videoState.speed),
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(52.dp)
                                .focusRequester(speedFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = captionsFocus
                                    right = aspectFocus
                                },
                            onClick = {
                                onAction("cycleSpeed", null)
                                val speeds = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
                                val nextIdx = (speeds.indexOfFirst { abs(it - videoState.speed) < 0.05 } + 1) % speeds.size
                                showPill("Speed ${formatSpeedBadge(speeds[nextIdx])}")
                                onBumpMenu()
                            }
                        )
                        HudPillButton(
                            label = aspectLabel,
                            icon = ObsidianIcons.AspectRatio,
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(66.dp)
                                .focusRequester(aspectFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = speedFocus
                                    right = muteFocus
                                },
                            onClick = {
                                onAction("cycleAspect", null)
                                val nextLabel = when (videoState.aspectMode.lowercase(Locale.US)) {
                                    "fit" -> "Fill"
                                    "fill" -> "Zoom"
                                    else -> "Fit"
                                }
                                showPill("Aspect: $nextLabel")
                                onBumpMenu()
                            }
                        )
                        HudCircleButton(
                            icon = if (videoState.isMuted) ObsidianIcons.VolumeOff else ObsidianIcons.VolumeOn,
                            contentDescription = if (videoState.isMuted) "Unmute" else "Mute",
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
                                onAction("toggleMute", null)
                                showPill(if (videoState.isMuted) "Unmuted" else "Muted")
                                onBumpMenu()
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
                                onBumpMenu()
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
                                    right = skipAdFocus
                                },
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                                showPill("Volume ${volumePercent()}%")
                                onBumpMenu()
                            }
                        )
                        HudPillButton(
                            label = "Skip",
                            focusScale = focusScale,
                            highlighted = true,
                            modifier = Modifier
                                .width(50.dp)
                                .focusRequester(skipAdFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = volUpFocus
                                    right = mouseFocus
                                },
                            onClick = {
                                onSkipAd()
                                showPill("Skip Ad")
                                onBumpMenu()
                            }
                        )
                        HudPillButton(
                            label = "Mouse",
                            focusScale = focusScale,
                            modifier = Modifier
                                .width(60.dp)
                                .focusRequester(mouseFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = skipAdFocus
                                    right = exitFocus
                                },
                            onClick = onSwitchToMouse
                        )
                        HudCircleButton(
                            icon = ObsidianIcons.Close,
                            contentDescription = "Exit Fullscreen",
                            size = 34.dp,
                            iconSize = 16.dp,
                            focusScale = focusScale,
                            modifier = Modifier
                                .focusRequester(exitFocus)
                                .focusProperties {
                                    up = seekBarFocus
                                    down = FocusRequester.Cancel
                                    left = mouseFocus
                                    right = FocusRequester.Cancel
                                },
                            onClick = onExitFullscreen
                        )
                    }
                }
            }

            if (showQualityPicker && videoState.qualities.isNotEmpty()) {
                QualityPickerPopup(
                    qualities = videoState.qualities,
                    focusScale = focusScale,
                    onSelect = { opt ->
                        onAction("setQuality", opt.id)
                        showPill("Quality: ${opt.label}")
                        onCloseQualityPicker()
                        onBumpMenu()
                    },
                    onDismiss = onCloseQualityPicker,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 28.dp, bottom = 148.dp)
                )
            }
        }
        }
    }
}

@Composable
internal fun VideoProgressSeekBar(
    currentTimeSec: Double,
    durationSec: Double,
    bufferedSec: Double,
    focusRequester: FocusRequester,
    downFocus: FocusRequester,
    onStepSeek: (Double) -> Unit,
    onTogglePlay: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val playedFraction = if (durationSec > 0.5) (currentTimeSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
    val bufferedFraction = if (durationSec > 0.5) (bufferedSec / durationSec).toFloat().coerceIn(playedFraction, 1f) else 0f

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = formatMediaTime(currentTimeSec),
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )

        Surface(
            onClick = onTogglePlay,
            modifier = Modifier
                .weight(1f)
                .height(22.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.hasFocus }
                .focusProperties {
                    up = FocusRequester.Cancel
                    down = downFocus
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                }
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when (ev.key) {
                            Key.DirectionLeft -> {
                                val step = if (ev.nativeKeyEvent.repeatCount > 0) -25.0 else -10.0
                                onStepSeek(step)
                                true
                            }
                            Key.DirectionRight -> {
                                val step = if (ev.nativeKeyEvent.repeatCount > 0) 25.0 else 10.0
                                onStepSeek(step)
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
                focusedContainerColor = Color.White.copy(alpha = 0.08f)
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(0.dp, Color.Transparent), shape = RoundedCornerShape(50)),
                focusedBorder = Border(BorderStroke(1.5.dp, ObsidianColors.Accent.copy(alpha = 0.7f)), shape = RoundedCornerShape(50))
            )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val trackHeight = if (isFocused) 7.dp else 5.dp
                val thumbSize = if (isFocused) 16.dp else 12.dp
                val usableWidth = (maxWidth - thumbSize).coerceAtLeast(1.dp)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    if (bufferedFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(bufferedFraction)
                                .background(Color.White.copy(alpha = 0.34f))
                        )
                    }
                    if (playedFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(playedFraction)
                                .background(ObsidianColors.Accent)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .offset(x = usableWidth * playedFraction)
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(if (isFocused) Color.White else ObsidianColors.Accent)
                )
            }
        }

        Text(
            text = if (durationSec > 0.5) formatMediaTime(durationSec) else "--:--",
            color = Color.White.copy(alpha = 0.78f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun QualityPickerPopup(
    qualities: List<VideoQualityOption>,
    focusScale: Float,
    onSelect: (VideoQualityOption) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val requesters = remember(qualities.map { it.id }) {
        qualities.map { FocusRequester() }
    }
    LaunchedEffect(qualities) {
        withFrameNanos { }
        val selIdx = qualities.indexOfFirst { it.selected }.takeIf { it >= 0 } ?: 0
        runCatching { requesters.getOrNull(selIdx)?.requestFocus() }
    }

    Column(
        modifier = modifier
            .width(196.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF011161F))
            .border(1.dp, ObsidianColors.BorderSubtle, RoundedCornerShape(14.dp))
            .padding(10.dp)
            .onPreviewKeyEvent { ev ->
                if ((ev.key == Key.Back || ev.key == Key.Escape) && ev.type == KeyEventType.KeyUp) {
                    onDismiss()
                    true
                } else {
                    false
                }
            },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "VIDEO QUALITY",
            color = ObsidianColors.TextMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            qualities.forEachIndexed { idx, opt ->
                val upReq = if (idx > 0) requesters[idx - 1] else FocusRequester.Cancel
                val downReq = if (idx < requesters.lastIndex) requesters[idx + 1] else FocusRequester.Cancel
                Surface(
                    onClick = { onSelect(opt) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .focusRequester(requesters[idx])
                        .focusProperties {
                            up = upReq
                            down = downReq
                            left = FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (opt.selected) ObsidianColors.Accent.copy(alpha = 0.22f) else Color.Transparent,
                        focusedContainerColor = ObsidianColors.SurfaceFocused,
                        contentColor = if (opt.selected) ObsidianColors.Accent else Color.White,
                        focusedContentColor = Color.White
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(0.dp, Color.Transparent), shape = RoundedCornerShape(8.dp)),
                        focusedBorder = Border(BorderStroke(1.5.dp, ObsidianColors.Accent), shape = RoundedCornerShape(8.dp))
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = opt.label,
                            fontSize = 12.sp,
                            fontWeight = if (opt.selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (opt.selected) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianColors.Accent)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatusChip(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
internal fun HudPillButton(
    label: String,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    highlighted: Boolean = false
) {
    val bg = if (highlighted) ObsidianColors.Accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.12f)
    val fg = if (highlighted) ObsidianColors.Accent else Color.White
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (focusScale > 1f) 1.05f else 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = bg,
            focusedContainerColor = ObsidianColors.SurfaceFocused,
            pressedContainerColor = ObsidianColors.SurfaceFocused,
            contentColor = fg,
            focusedContentColor = Color.White,
            pressedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), shape = RoundedCornerShape(9.dp)),
            focusedBorder = Border(BorderStroke(2.dp, ObsidianColors.Accent), shape = RoundedCornerShape(9.dp))
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun HudCircleButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    val bg = if (primary) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.12f)
    val focusedBg = if (primary) Color.White else Color.White.copy(alpha = 0.28f)
    val focusedTint = if (primary) Color.Black else Color.White

    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (focusScale > 1f) 1.08f else 1.0f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = bg,
            focusedContainerColor = focusedBg,
            pressedContainerColor = focusedBg,
            contentColor = Color.White,
            focusedContentColor = focusedTint,
            pressedContentColor = focusedTint
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(0.dp, Color.Transparent), shape = CircleShape),
            focusedBorder = Border(BorderStroke(2.dp, ObsidianColors.Accent), shape = CircleShape)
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

internal fun formatMediaTime(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toLong()
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

internal fun formatSpeedBadge(speed: Double): String {
    val r = (speed * 100.0).roundToInt() / 100.0
    return if (abs(r - r.toLong()) < 0.01) "${r.toLong()}x" else "${r}x"
}
