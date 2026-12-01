package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.adblock.AdblockStats
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.model.HomeFavoritesLayout
import com.obsidian.tvbrowser.model.SearchEngine
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun HomeScreen(
    isActive: Boolean,
    focusRecoveryTick: Int,
    favorites: List<Favorite>,
    searchEngine: SearchEngine,
    adblockEnabled: Boolean,
    adblockStats: AdblockStats,
    onNavigate: (String) -> Unit,
    onOpenFavoritesMenu: () -> Unit,
    onOpenSettings: (initialTab: Int) -> Unit,
    onLongPressFavorite: (Favorite) -> Unit,
    onRegisterTextExit: (((() -> Unit)?) -> Unit),
    modifier: Modifier = Modifier
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val searchBarFocusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(isActive, focusRecoveryTick) {
        if (isActive) {
            withFrameNanos { }
            runCatching { searchBarFocusRequester.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianColors.Bg)
            .focusProperties { canFocus = isActive }
            .padding(horizontal = 48.dp, vertical = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Shield Status | Favorites | Settings
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopPillButton(
                        icon = ObsidianIcons.Shield,
                        iconTint = if (adblockEnabled) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                        label = if (adblockEnabled) {
                            "Shield ON · ${formatRuleCount(adblockStats.totalRuleCount)}"
                        } else {
                            "Shield OFF"
                        },
                        labelColor = if (adblockEnabled) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                        focusScale = focusScale,
                        onClick = { onOpenSettings(1) }
                    )

                    TopPillButton(
                        icon = ObsidianIcons.StarOutline,
                        iconTint = ObsidianColors.Accent,
                        label = "Favorites",
                        labelColor = ObsidianColors.TextPrimary,
                        focusScale = focusScale,
                        onClick = onOpenFavoritesMenu
                    )

                    TopPillButton(
                        icon = ObsidianIcons.Settings,
                        iconTint = ObsidianColors.TextSecondary,
                        label = "Settings",
                        labelColor = ObsidianColors.TextSecondary,
                        focusScale = focusScale,
                        onClick = { onOpenSettings(0) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(26.dp))

            // Wordmark
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(ObsidianColors.AccentStrong)
                )
                Text(
                    text = "ROMELSBROWSER",
                    color = ObsidianColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 4.sp
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Crash-free pill Address / Search bar
            TvTextInputField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Enter URL or search with ${searchEngine.label}...",
                focusScale = focusScale,
                surfaceFocusRequester = searchBarFocusRequester,
                singleLine = true,
                height = 54.dp,
                cornerRadiusDp = 50,
                fontSize = 15.sp,
                containerColor = ObsidianColors.Surface,
                focusedContainerColor = ObsidianColors.SurfaceElevated,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                onRegisterTextExit = onRegisterTextExit,
                onSubmit = { submitted ->
                    if (submitted.isNotBlank()) {
                        onNavigate(submitted)
                    }
                },
                leadingContent = {
                    Icon(
                        imageVector = ObsidianIcons.Search,
                        contentDescription = null,
                        tint = ObsidianColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                },
                trailingContent = {
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(ObsidianColors.SurfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = searchEngine.shortLabel,
                            color = ObsidianColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                },
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(0.76f)
            )

            Spacer(modifier = Modifier.height(30.dp))

            // Responsive, non-scrolling Favorites section
            Column(
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FAVORITES",
                        color = ObsidianColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.8.sp
                    )
                    Text(
                        text = "Hold OK to edit · Select Favorites above to add/manage",
                        color = ObsidianColors.TextMuted,
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (favorites.isEmpty()) {
                    Surface(
                        onClick = onOpenFavoritesMenu,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                        colors = obsidianSurfaceColors(
                            containerColor = ObsidianColors.Surface,
                            focusedContainerColor = ObsidianColors.SurfaceFocused
                        ),
                        border = obsidianSurfaceBorder(radiusDp = 14)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = ObsidianIcons.Plus,
                                contentDescription = "Add Favorite",
                                tint = ObsidianColors.Accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Add your first favorite shortcut",
                                color = ObsidianColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val slice = remember(favorites, maxWidth, maxHeight) {
                            HomeFavoritesLayout.computeSlice(
                                favorites = favorites,
                                availableWidthDp = maxWidth.value,
                                availableHeightDp = maxHeight.value
                            )
                        }

                        val slots = buildList<Favorite?> {
                            addAll(slice.visibleFavorites)
                            if (slice.hasOverflow) add(null) // null represents the Overflow Arrow card
                        }
                        val chunkedRows = slots.chunked(slice.columns)

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            chunkedRows.forEach { rowSlots ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    for (colIdx in 0 until slice.columns) {
                                        if (colIdx < rowSlots.size) {
                                            val item = rowSlots[colIdx]
                                            if (item != null) {
                                                FavoriteCard(
                                                    favorite = item,
                                                    focusScale = focusScale,
                                                    onClick = { onNavigate(item.url) },
                                                    onLongClick = { onLongPressFavorite(item) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            } else {
                                                OverflowFavoritesCard(
                                                    overflowCount = slice.overflowCount,
                                                    focusScale = focusScale,
                                                    onClick = onOpenFavoritesMenu,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Menu or hold Back for controls while browsing",
                color = ObsidianColors.TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TopPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    label: String,
    labelColor: androidx.compose.ui.graphics.Color,
    focusScale: Float,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.Surface,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(radiusDp = 50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = labelColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
fun FavoriteCard(
    favorite: Favorite,
    focusScale: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeColor = ObsidianColors.FavoriteBadges[favorite.accentIndex]
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.height(66.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.Surface,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(
            focusedColor = ObsidianColors.FocusRing,
            defaultColor = ObsidianColors.BorderSubtle,
            radiusDp = 14
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = favorite.monogram,
                    color = ObsidianColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = favorite.title,
                    color = ObsidianColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = favorite.displayHost,
                    color = ObsidianColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OverflowFavoritesCard(
    overflowCount: Int,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(66.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused
        ),
        border = obsidianSurfaceBorder(
            focusedColor = ObsidianColors.Accent,
            defaultColor = ObsidianColors.BorderSubtle,
            radiusDp = 14
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(ObsidianColors.Accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = ObsidianIcons.ArrowRight,
                    contentDescription = "All Favorites",
                    tint = ObsidianColors.Accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "All Favorites",
                    color = ObsidianColors.Accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "+$overflowCount more",
                    color = ObsidianColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }
}

private fun formatRuleCount(count: Int): String = when {
    count >= 100_000 -> "${count / 1000}k"
    count >= 1_000 -> String.format("%.1fk", count / 1000f)
    else -> count.toString()
}
