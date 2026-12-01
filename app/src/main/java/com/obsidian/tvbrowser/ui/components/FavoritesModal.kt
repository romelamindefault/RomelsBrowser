package com.obsidian.tvbrowser.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.obsidian.tvbrowser.model.Favorite
import com.obsidian.tvbrowser.ui.theme.LocalSpeedMode
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.ObsidianIcons
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import com.obsidian.tvbrowser.ui.theme.speedFocusScale

@Composable
fun FavoritesPickerDialog(
    isActive: Boolean,
    focusRecoveryTick: Int,
    favorites: List<Favorite>,
    onAddNew: () -> Unit,
    onSelect: (Favorite) -> Unit,
    onEdit: (Favorite) -> Unit,
    onDelete: (Favorite) -> Unit,
    onDismiss: () -> Unit
) {
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val addFocus = remember { FocusRequester() }

    LaunchedEffect(isActive, focusRecoveryTick) {
        if (isActive) {
            withFrameNanos { }
            runCatching { addFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim)
            .focusProperties { canFocus = isActive },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 480.dp, max = 660.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.Surface)
                .padding(24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Favorites (${favorites.size})",
                        color = ObsidianColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Select to open, add new shortcuts, or edit/remove existing ones",
                        color = ObsidianColors.TextMuted,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onAddNew,
                        modifier = Modifier
                            .height(36.dp)
                            .focusRequester(addFocus),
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
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = ObsidianIcons.Plus,
                                contentDescription = "Add Favorite",
                                tint = ObsidianColors.Accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Add Favorite",
                                color = ObsidianColors.Accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.size(36.dp),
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
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (favorites.isEmpty()) {
                Text(
                    text = "No favorites saved yet. Select \"Add Favorite\" above to create one.",
                    color = ObsidianColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 28.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(336.dp)
                ) {
                    items(favorites, key = { it.id }) { fav ->
                        val badgeColor = ObsidianColors.FavoriteBadges[fav.accentIndex]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { onSelect(fav) },
                                onLongClick = { onEdit(fav) },
                                modifier = Modifier.weight(1f),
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
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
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

                            Surface(
                                onClick = { onEdit(fav) },
                                modifier = Modifier.size(44.dp),
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                                colors = obsidianSurfaceColors(
                                    containerColor = ObsidianColors.SurfaceElevated,
                                    focusedContainerColor = ObsidianColors.SurfaceFocused
                                ),
                                border = obsidianSurfaceBorder(radiusDp = 12)
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ObsidianIcons.Edit,
                                        contentDescription = "Edit ${fav.title}",
                                        tint = ObsidianColors.Accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = { onDelete(fav) },
                                modifier = Modifier.size(44.dp),
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
                                colors = obsidianSurfaceColors(
                                    containerColor = ObsidianColors.SurfaceElevated,
                                    focusedContainerColor = ObsidianColors.SurfaceFocused
                                ),
                                border = obsidianSurfaceBorder(radiusDp = 12)
                            ) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = ObsidianIcons.Trash,
                                        contentDescription = "Delete ${fav.title}",
                                        tint = ObsidianColors.Danger,
                                        modifier = Modifier.size(16.dp)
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
fun AddEditFavoriteDialog(
    favorite: Favorite?,
    focusRecoveryTick: Int,
    onSave: (title: String, url: String) -> Unit,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onRegisterTextExit: (((() -> Unit)?) -> Unit),
    onDismiss: () -> Unit
) {
    val isEditingExisting = favorite != null
    val speedMode = LocalSpeedMode.current
    val focusScale = speedFocusScale(speedMode)
    val urlFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }

    var titleText by remember(favorite?.id) { mutableStateOf(favorite?.title ?: "") }
    var urlText by remember(favorite?.id) { mutableStateOf(favorite?.url ?: "") }
    var validationError by remember(favorite?.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(favorite?.id, focusRecoveryTick) {
        withFrameNanos { }
        val target = if (isEditingExisting) saveFocus else urlFocus
        runCatching { target.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianColors.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isEditingExisting) "Edit Favorite" else "Add Favorite",
                color = ObsidianColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = "TITLE",
                color = ObsidianColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp
            )
            TvTextInputField(
                value = titleText,
                onValueChange = { titleText = it },
                placeholder = "Site name (optional, e.g. YouTube)",
                focusScale = focusScale,
                singleLine = true,
                height = 44.dp,
                imeAction = ImeAction.Done,
                onRegisterTextExit = onRegisterTextExit,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "URL",
                color = ObsidianColors.TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp
            )
            TvTextInputField(
                value = urlText,
                onValueChange = {
                    urlText = it
                    validationError = null
                },
                placeholder = "https://example.com",
                focusScale = focusScale,
                surfaceFocusRequester = urlFocus,
                singleLine = true,
                height = 44.dp,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                onRegisterTextExit = onRegisterTextExit,
                modifier = Modifier.fillMaxWidth()
            )

            if (validationError != null) {
                Text(
                    text = validationError ?: "",
                    color = ObsidianColors.Danger,
                    fontSize = 12.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvActionButton(
                    label = if (isEditingExisting) "Save Changes" else "Add Shortcut",
                    focusScale = focusScale,
                    onClick = {
                        if (urlText.trim().isEmpty()) {
                            validationError = "Please enter a website URL."
                        } else {
                            onSave(titleText, urlText)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(saveFocus),
                    accent = true
                )
                TvActionButton(
                    label = "Cancel",
                    focusScale = focusScale,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                )
            }

            if (isEditingExisting) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onMoveEarlier != null) {
                        TvActionButton(
                            label = "Move Earlier",
                            focusScale = focusScale,
                            onClick = onMoveEarlier,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (onMoveLater != null) {
                        TvActionButton(
                            label = "Move Later",
                            focusScale = focusScale,
                            onClick = onMoveLater,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (onDelete != null) {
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
                }
            }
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
