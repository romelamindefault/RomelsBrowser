package com.obsidian.tvbrowser.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.obsidian.tvbrowser.model.SpeedMode

object ObsidianColors {
    val Bg = Color(0xFF090A0D)
    val Surface = Color(0xFF13151B)
    val SurfaceElevated = Color(0xFF1A1D26)
    val SurfaceFocused = Color(0xFF232836)
    val BorderSubtle = Color(0xFF242936)
    val FocusRing = Color(0xFFE2E8F0)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
    val Accent = Color(0xFF7DD3FC)
    val AccentStrong = Color(0xFF38BDF8)
    val ShieldGreen = Color(0xFF34D399)
    val WarningAmber = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
    val OverlayScrim = Color(0xCC06070A)

    val FavoriteBadges = listOf(
        Color(0xFF1E3A5F),
        Color(0xFF2B2D5C),
        Color(0xFF1A433B),
        Color(0xFF472B3F),
        Color(0xFF433520),
        Color(0xFF273647)
    )
}

val LocalSpeedMode = compositionLocalOf { SpeedMode.INSTANT }

fun <T> speedTween(speedMode: SpeedMode, baseDurationMs: Int = 180): FiniteAnimationSpec<T> {
    val scaled = (baseDurationMs * speedMode.scale).toInt()
    return if (scaled <= 0) snap() else tween(durationMillis = scaled)
}

fun speedEnter(speedMode: SpeedMode, baseDurationMs: Int = 140): EnterTransition {
    val scaled = (baseDurationMs * speedMode.scale).toInt()
    return if (scaled <= 0) EnterTransition.None else fadeIn(tween(scaled))
}

fun speedExit(speedMode: SpeedMode, baseDurationMs: Int = 120): ExitTransition {
    val scaled = (baseDurationMs * speedMode.scale).toInt()
    return if (scaled <= 0) ExitTransition.None else fadeOut(tween(scaled))
}

fun speedFocusScale(speedMode: SpeedMode): Float =
    if (speedMode == SpeedMode.INSTANT) 1.0f else 1.03f

@Composable
fun obsidianSurfaceBorder(
    focusedColor: Color = ObsidianColors.FocusRing,
    defaultColor: Color = ObsidianColors.BorderSubtle,
    radiusDp: Int = 12
) = ClickableSurfaceDefaults.border(
    border = Border(
        border = BorderStroke(1.dp, defaultColor),
        shape = RoundedCornerShape(radiusDp.dp)
    ),
    focusedBorder = Border(
        border = BorderStroke(2.dp, focusedColor),
        shape = RoundedCornerShape(radiusDp.dp)
    )
)

@Composable
fun obsidianSurfaceColors(
    containerColor: Color = ObsidianColors.SurfaceElevated,
    focusedContainerColor: Color = ObsidianColors.SurfaceFocused,
    contentColor: Color = ObsidianColors.TextPrimary,
    focusedContentColor: Color = ObsidianColors.TextPrimary
) = ClickableSurfaceDefaults.colors(
    containerColor = containerColor,
    focusedContainerColor = focusedContainerColor,
    pressedContainerColor = focusedContainerColor,
    contentColor = contentColor,
    focusedContentColor = focusedContentColor,
    pressedContentColor = focusedContentColor
)

private val ObsidianColorScheme = darkColorScheme(
    primary = ObsidianColors.Accent,
    onPrimary = Color(0xFF06131C),
    secondary = ObsidianColors.AccentStrong,
    background = ObsidianColors.Bg,
    onBackground = ObsidianColors.TextPrimary,
    surface = ObsidianColors.Surface,
    onSurface = ObsidianColors.TextPrimary,
    surfaceVariant = ObsidianColors.SurfaceElevated,
    onSurfaceVariant = ObsidianColors.TextSecondary,
    error = ObsidianColors.Danger
)

@Composable
fun ObsidianTheme(
    speedMode: SpeedMode,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalSpeedMode provides speedMode) {
        MaterialTheme(
            colorScheme = ObsidianColorScheme,
            content = content
        )
    }
}
