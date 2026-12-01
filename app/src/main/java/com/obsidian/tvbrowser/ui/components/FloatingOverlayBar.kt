package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun FloatingOverlayBar(
    isActive: Boolean,
    focusRecoveryTick: Int,
    currentUrl: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isLoading: Boolean,
    isFavorite: Boolean,
    viewMode: BrowserViewMode,
    adblockEnabled: Boolean,
    pageBlockedCount: Int,
    hasDetectedMedia: Boolean,
    onPlayDetectedMedia: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onHome: () -> Unit,
    onNavigate: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    onCycleViewMode: () -> Unit,
    onToggleAdblock: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenSettings: () -> Unit,
    onRegisterTextExit: (((() -> Unit)?) -> Unit),
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val initialFocus = remember { FocusRequester() }
    val urlFocus = remember { FocusRequester() }
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl) }

    LaunchedEffect(isActive, focusRecoveryTick) {
        if (isActive) {
            withFrameNanos { }
            runCatching { urlFocus.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .focusProperties { canFocus = isActive }
            .padding(top = 18.dp, start = 28.dp, end = 28.dp)
    ) {
        // Floating pill toolbar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianColors.Surface.copy(alpha = 0.97f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OverlayIconButton(
                icon = ObsidianIcons.Back,
                contentDescription = "Back",
                enabled = canGoBack,
                focusScale = focusScale,
                onClick = onBack
            )
            OverlayIconButton(
                icon = ObsidianIcons.Forward,
                contentDescription = "Forward",
                enabled = canGoForward,
                focusScale = focusScale,
                onClick = onForward
            )
            OverlayIconButton(
                icon = if (isLoading) ObsidianIcons.Close else ObsidianIcons.Reload,
                contentDescription = if (isLoading) "Stop" else "Reload",
                enabled = true,
                focusScale = focusScale,
                onClick = onReloadOrStop
            )
            OverlayIconButton(
                icon = ObsidianIcons.Home,
                contentDescription = "Home",
                enabled = true,
                focusScale = focusScale,
                onClick = onHome
            )

            // Crash-free Address / Search Pill
            TvTextInputField(
                value = urlInput,
                onValueChange = { urlInput = it },
                placeholder = "URL or search...",
                focusScale = focusScale,
                surfaceFocusRequester = urlFocus,
                singleLine = true,
                height = 40.dp,
                cornerRadiusDp = 50,
                fontSize = 13.sp,
                containerColor = ObsidianColors.Bg,
                focusedContainerColor = ObsidianColors.SurfaceElevated,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                onRegisterTextExit = onRegisterTextExit,
                onSubmit = { submitted ->
                    if (submitted.isNotBlank()) {
                        onNavigate(submitted)
                        onDismiss()
                    }
                },
                modifier = Modifier
                    .widthIn(min = 220.dp)
                    .weight(1f)
            )

            if (hasDetectedMedia) {
                Surface(
                    onClick = onPlayDetectedMedia,
                    modifier = Modifier.height(40.dp),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                    colors = obsidianSurfaceColors(
                        containerColor = ObsidianColors.Accent.copy(alpha = 0.16f),
                        focusedContainerColor = ObsidianColors.SurfaceFocused
                    ),
                    border = obsidianSurfaceBorder(
                        focusedColor = ObsidianColors.FocusRing,
                        defaultColor = ObsidianColors.Accent,
                        radiusDp = 10
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = ObsidianIcons.Play,
                            contentDescription = "Play Media in Built-In Player",
                            tint = ObsidianColors.Accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Play",
                            color = ObsidianColors.Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Star toggle for Favorites
            OverlayIconButton(
                icon = if (isFavorite) ObsidianIcons.StarFilled else ObsidianIcons.StarOutline,
                contentDescription = if (isFavorite) "Remove Favorite" else "Pin Favorite",
                tint = if (isFavorite) ObsidianColors.WarningAmber else ObsidianColors.TextPrimary,
                enabled = true,
                focusScale = focusScale,
                onClick = onToggleFavorite,
                modifier = Modifier.focusRequester(initialFocus)
            )

            // Quick Website View Mode toggle (Desktop / Mobile / TV)
            val modeIcon = when (viewMode) {
                BrowserViewMode.DESKTOP -> ObsidianIcons.Desktop
                BrowserViewMode.MOBILE -> ObsidianIcons.Mobile
                BrowserViewMode.TV -> ObsidianIcons.Tv
            }
            val modeColor = if (viewMode == BrowserViewMode.DESKTOP) {
                ObsidianColors.Accent
            } else {
                ObsidianColors.TextPrimary
            }
            Surface(
                onClick = onCycleViewMode,
                modifier = Modifier.height(40.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                colors = obsidianSurfaceColors(
                    containerColor = ObsidianColors.SurfaceElevated,
                    focusedContainerColor = ObsidianColors.SurfaceFocused
                ),
                border = obsidianSurfaceBorder(radiusDp = 10)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = "Website Mode: ${viewMode.label}",
                        tint = modeColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = viewMode.shortLabel,
                        color = modeColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Quick Adblock On/Off toggle with blocked-request counter badge
            Surface(
                onClick = onToggleAdblock,
                modifier = Modifier.height(40.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                colors = obsidianSurfaceColors(
                    containerColor = ObsidianColors.SurfaceElevated,
                    focusedContainerColor = ObsidianColors.SurfaceFocused
                ),
                border = obsidianSurfaceBorder(radiusDp = 10)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = ObsidianIcons.Shield,
                        contentDescription = "Toggle Adblock",
                        tint = if (adblockEnabled) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (adblockEnabled) "$pageBlockedCount" else "OFF",
                        color = if (adblockEnabled) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            OverlayIconButton(
                icon = ObsidianIcons.Bookmarks,
                contentDescription = "Favorites",
                enabled = true,
                focusScale = focusScale,
                onClick = onOpenFavorites
            )

            OverlayIconButton(
                icon = ObsidianIcons.Settings,
                contentDescription = "Settings",
                enabled = true,
                focusScale = focusScale,
                onClick = onOpenSettings
            )
        }
    }
}

@Composable
private fun OverlayIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = ObsidianColors.TextPrimary
) {
    Surface(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        modifier = modifier.size(40.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused,
            contentColor = if (enabled) tint else ObsidianColors.TextMuted.copy(alpha = 0.45f)
        ),
        border = obsidianSurfaceBorder(radiusDp = 10)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else ObsidianColors.TextMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
