package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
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
import com.obsidian.tvbrowser.model.SearchEngine
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun HomeScreen(
    favorites: List<Favorite>,
    searchEngine: SearchEngine,
    adblockEnabled: Boolean,
    adblockStats: AdblockStats,
    onNavigate: (String) -> Unit,
    onOpenSettings: (initialTab: Int) -> Unit,
    onLongPressFavorite: (Favorite) -> Unit,
    modifier: Modifier = Modifier
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val searchBarFocusRequester = remember { FocusRequester() }
    val textFieldFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf("") }
    var isEditingQuery by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { searchBarFocusRequester.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianColors.Bg)
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        // Subtle corner triggers: Adblock status + Settings
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { onOpenSettings(1) },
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = ObsidianIcons.Shield,
                        contentDescription = "Adblock Status",
                        tint = if (adblockEnabled) ObsidianColors.ShieldGreen else ObsidianColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (adblockEnabled) {
                            "Shield ON · ${formatRuleCount(adblockStats.totalRuleCount)}"
                        } else {
                            "Shield OFF"
                        },
                        color = if (adblockEnabled) ObsidianColors.TextPrimary else ObsidianColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Surface(
                onClick = { onOpenSettings(0) },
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = ObsidianIcons.Settings,
                        contentDescription = "Settings",
                        tint = ObsidianColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Settings",
                        color = ObsidianColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Centered wordmark, sleek pill address/search bar, and Favorites grid
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 860.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(18.dp))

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

            Spacer(modifier = Modifier.height(24.dp))

            // Sleek pill-shaped Address / Search bar
            Surface(
                onClick = {
                    isEditingQuery = true
                    runCatching { textFieldFocusRequester.requestFocus() }
                    keyboard?.show()
                },
                modifier = Modifier
                    .fillMaxWidth(0.74f)
                    .height(54.dp)
                    .focusRequester(searchBarFocusRequester),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                colors = obsidianSurfaceColors(
                    containerColor = ObsidianColors.Surface,
                    focusedContainerColor = ObsidianColors.SurfaceElevated
                ),
                border = obsidianSurfaceBorder(
                    focusedColor = ObsidianColors.Accent,
                    defaultColor = ObsidianColors.BorderSubtle,
                    radiusDp = 50
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = ObsidianIcons.Search,
                        contentDescription = null,
                        tint = ObsidianColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Enter URL or search with ${searchEngine.label}...",
                                color = ObsidianColors.TextMuted,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = ObsidianColors.TextPrimary,
                                fontSize = 15.sp
                            ),
                            cursorBrush = SolidColor(ObsidianColors.Accent),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    if (query.isNotBlank()) {
                                        keyboard?.hide()
                                        onNavigate(query)
                                    }
                                },
                                onSearch = {
                                    if (query.isNotBlank()) {
                                        keyboard?.hide()
                                        onNavigate(query)
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(textFieldFocusRequester)
                                .onFocusChanged { state ->
                                    isEditingQuery = state.isFocused
                                }
                        )
                    }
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
                }
            }

            Spacer(modifier = Modifier.height(34.dp))

            if (favorites.isNotEmpty()) {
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
                        text = "Hold OK to edit",
                        color = ObsidianColors.TextMuted,
                        fontSize = 11.sp
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(228.dp)
                ) {
                    items(favorites, key = { it.id }) { fav ->
                        FavoriteCard(
                            favorite = fav,
                            focusScale = focusScale,
                            onClick = { onNavigate(fav.url) },
                            onLongClick = { onLongPressFavorite(fav) }
                        )
                    }
                }
            }
        }

        // Minimal bottom remote hint
        Text(
            text = "Menu or hold Back for controls while browsing",
            color = ObsidianColors.TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
fun FavoriteCard(
    favorite: Favorite,
    focusScale: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val badgeColor = ObsidianColors.FavoriteBadges[favorite.accentIndex]
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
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
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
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

private fun formatRuleCount(count: Int): String = when {
    count >= 100_000 -> "${count / 1000}k"
    count >= 1_000 -> String.format("%.1fk", count / 1000f)
    else -> count.toString()
}
