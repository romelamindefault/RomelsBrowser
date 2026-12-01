package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun FloatingOverlayBar(
    currentUrl: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isLoading: Boolean,
    isFavorite: Boolean,
    adblockEnabled: Boolean,
    pageBlockedCount: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onHome: () -> Unit,
    onNavigate: (String) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleAdblock: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val initialFocus = remember { FocusRequester() }
    val urlTextFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl) }

    LaunchedEffect(Unit) {
        runCatching { initialFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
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
                onClick = onBack,
                modifier = Modifier.focusRequester(initialFocus)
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

            // Address / Search Pill
            Surface(
                onClick = {
                    runCatching { urlTextFocus.requestFocus() }
                    keyboard?.show()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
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
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (urlInput.isEmpty()) {
                        Text(
                            text = "URL or search...",
                            color = ObsidianColors.TextMuted,
                            fontSize = 13.sp
                        )
                    }
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = ObsidianColors.TextPrimary,
                            fontSize = 13.sp
                        ),
                        cursorBrush = SolidColor(ObsidianColors.Accent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (urlInput.isNotBlank()) {
                                    keyboard?.hide()
                                    onNavigate(urlInput)
                                    onDismiss()
                                }
                            },
                            onSearch = {
                                if (urlInput.isNotBlank()) {
                                    keyboard?.hide()
                                    onNavigate(urlInput)
                                    onDismiss()
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(urlTextFocus)
                    )
                }
            }

            // Star toggle for Favorites
            OverlayIconButton(
                icon = if (isFavorite) ObsidianIcons.StarFilled else ObsidianIcons.StarOutline,
                contentDescription = if (isFavorite) "Remove Favorite" else "Pin Favorite",
                tint = if (isFavorite) ObsidianColors.WarningAmber else ObsidianColors.TextPrimary,
                enabled = true,
                focusScale = focusScale,
                onClick = onToggleFavorite
            )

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
                        .fillMaxSize()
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
