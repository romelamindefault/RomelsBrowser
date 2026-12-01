package com.obsidian.tvbrowser.ui.components

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import kotlin.math.roundToInt

/**
 * Clean optional MENU quick-control bar and center toast pill while watching fullscreen HTML5 video.
 * When closed, all D-pad/OK input flows straight to the webpage player's own native controls.
 */
@Composable
fun WebFullscreenHud(
    isMenuOpen: Boolean,
    interactionTick: Int,
    externalToast: String?,
    externalToastTick: Int,
    onBumpMenu: () -> Unit,
    onAction: (String) -> Unit,
    onSkipAd: () -> Unit,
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
    var speedIdx by remember { mutableIntStateOf(0) }
    val speedLabels = listOf("1x", "1.25x", "1.5x", "2x", "0.75x")
    val primaryFocus = remember { FocusRequester() }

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

    LaunchedEffect(isMenuOpen, interactionTick) {
        if (isMenuOpen) {
            withFrameNanos { }
            runCatching { primaryFocus.requestFocus() }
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

    Box(modifier = Modifier.fillMaxSize()) {
        if (localToast != null && !isMenuOpen) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.74f))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = localToast ?: "",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (isMenuOpen) {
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HudCircleButton(
                            icon = ObsidianIcons.Rewind10,
                            contentDescription = "Rewind 10s",
                            size = 42.dp,
                            iconSize = 18.dp,
                            focusScale = focusScale,
                            onClick = {
                                onAction("seekBack")
                                showPill("-10s")
                                onBumpMenu()
                            }
                        )
                        HudCircleButton(
                            icon = ObsidianIcons.Play,
                            contentDescription = "Play / Pause",
                            size = 48.dp,
                            iconSize = 20.dp,
                            primary = true,
                            focusScale = focusScale,
                            modifier = Modifier.focusRequester(primaryFocus),
                            onClick = {
                                onAction("togglePlay")
                                showPill("Play / Pause")
                                onBumpMenu()
                            }
                        )
                        HudCircleButton(
                            icon = ObsidianIcons.Forward10,
                            contentDescription = "Forward 10s",
                            size = 42.dp,
                            iconSize = 18.dp,
                            focusScale = focusScale,
                            onClick = {
                                onAction("seekForward")
                                showPill("+10s")
                                onBumpMenu()
                            }
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvActionButton(
                            label = "Skip Ad",
                            focusScale = focusScale,
                            onClick = {
                                onSkipAd()
                                showPill("Tried Skip Ad")
                                onBumpMenu()
                            },
                            modifier = Modifier.width(92.dp),
                            accent = true
                        )
                        TvActionButton(
                            label = "Mute",
                            focusScale = focusScale,
                            onClick = {
                                onAction("toggleMute")
                                showPill("Mute / Unmute")
                                onBumpMenu()
                            },
                            modifier = Modifier.width(68.dp)
                        )
                        TvActionButton(
                            label = speedLabels[speedIdx],
                            focusScale = focusScale,
                            onClick = {
                                speedIdx = (speedIdx + 1) % speedLabels.size
                                onAction("cycleSpeed")
                                showPill("Speed ${speedLabels[speedIdx]}")
                                onBumpMenu()
                            },
                            modifier = Modifier.width(64.dp)
                        )
                        TvActionButton(
                            label = "Vol -",
                            focusScale = focusScale,
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
                                showPill("Volume ${volumePercent()}%")
                                onBumpMenu()
                            },
                            modifier = Modifier.width(64.dp)
                        )
                        TvActionButton(
                            label = "Vol +",
                            focusScale = focusScale,
                            onClick = {
                                audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
                                showPill("Volume ${volumePercent()}%")
                                onBumpMenu()
                            },
                            modifier = Modifier.width(64.dp)
                        )
                        HudCircleButton(
                            icon = ObsidianIcons.Close,
                            contentDescription = "Exit Fullscreen",
                            size = 42.dp,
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
private fun HudCircleButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false
) {
    val bg = if (primary) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.12f)
    val focusedBg = if (primary) Color.White else Color.White.copy(alpha = 0.26f)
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
