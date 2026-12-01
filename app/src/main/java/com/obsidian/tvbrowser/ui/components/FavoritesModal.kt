package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun FavoritesPickerDialog(
    favorites: List<Favorite>,
    onSelect: (Favorite) -> Unit,
    onEdit: (Favorite) -> Unit,
    onDismiss: () -> Unit
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val closeFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { closeFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 580.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.Surface)
                .padding(24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Favorites",
                        color = ObsidianColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Click to open · Hold OK to rename, reorder, or delete",
                        color = ObsidianColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
                Surface(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .focusRequester(closeFocus),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                    colors = obsidianSurfaceColors(),
                    border = obsidianSurfaceBorder(radiusDp = 10)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = ObsidianIcons.Close,
                            contentDescription = "Close",
                            tint = ObsidianColors.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (favorites.isEmpty()) {
                Text(
                    text = "No favorites pinned yet. Use the Star button in the overlay bar to pin a site.",
                    color = ObsidianColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(320.dp)
                ) {
                    items(favorites, key = { it.id }) { fav ->
                        val badgeColor = ObsidianColors.FavoriteBadges[fav.accentIndex]
                        Surface(
                            onClick = { onSelect(fav) },
                            onLongClick = { onEdit(fav) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                            colors = obsidianSurfaceColors(
                                containerColor = ObsidianColors.SurfaceElevated,
                                focusedContainerColor = ObsidianColors.SurfaceFocused
                            ),
                            border = obsidianSurfaceBorder(radiusDp = 12)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = fav.monogram,
                                        color = ObsidianColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = fav.title,
                                        color = ObsidianColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = fav.displayHost,
                                        color = ObsidianColors.TextMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EditFavoriteDialog(
    favorite: Favorite,
    onRename: (String) -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val initialFocus = remember { FocusRequester() }
    var titleText by remember(favorite.id) { mutableStateOf(favorite.title) }

    LaunchedEffect(favorite.id) {
        runCatching { initialFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 380.dp, max = 480.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Edit Favorite",
                color = ObsidianColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = favorite.url,
                color = ObsidianColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianColors.Bg)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                BasicTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = ObsidianColors.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(ObsidianColors.Accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvActionButton(
                    label = "Save Name",
                    focusScale = focusScale,
                    onClick = {
                        onRename(titleText)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(initialFocus),
                    accent = true
                )
                TvActionButton(
                    label = "Move Earlier",
                    focusScale = focusScale,
                    onClick = onMoveEarlier,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvActionButton(
                    label = "Move Later",
                    focusScale = focusScale,
                    onClick = onMoveLater,
                    modifier = Modifier.weight(1f)
                )
                TvActionButton(
                    label = "Delete",
                    focusScale = focusScale,
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    danger = true
                )
            }

            TvActionButton(
                label = "Done",
                focusScale = focusScale,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun TvActionButton(
    label: String,
    focusScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    danger: Boolean = false
) {
    val textColor = when {
        accent -> ObsidianColors.Accent
        danger -> ObsidianColors.Danger
        else -> ObsidianColors.TextPrimary
    }
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
        colors = obsidianSurfaceColors(
            containerColor = ObsidianColors.SurfaceElevated,
            focusedContainerColor = ObsidianColors.SurfaceFocused,
            contentColor = textColor,
            focusedContentColor = textColor
        ),
        border = obsidianSurfaceBorder(
            focusedColor = if (accent) ObsidianColors.Accent else ObsidianColors.FocusRing,
            radiusDp = 10
        )
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
