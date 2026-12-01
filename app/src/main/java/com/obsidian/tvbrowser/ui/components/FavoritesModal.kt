package com.obsidian.tvbrowser.ui.components

import android.os.SystemClock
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
    val closeFocus = remember { FocusRequester() }
    val rowRequesters = remember(favorites.map { it.id }) {
        favorites.map { Triple(FocusRequester(), FocusRequester(), FocusRequester()) }
    }
    val openedAtMs = remember { SystemClock.uptimeMillis() }
    var lastFocusedTarget by remember { mutableStateOf<FocusRequester?>(null) }
    var pendingFocusIndexAfterDelete by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(isActive) {
        if (isActive) {
            withFrameNanos { }
            val fallback = rowRequesters.firstOrNull()?.first ?: addFocus
            val target = lastFocusedTarget ?: fallback
            val ok = runCatching { target.requestFocus(); true }.getOrDefault(false)
            if (!ok) {
                runCatching { fallback.requestFocus() }
            }
        }
    }

    LaunchedEffect(focusRecoveryTick) {
        if (isActive && focusRecoveryTick > 0) {
            withFrameNanos { }
            val fallback = rowRequesters.firstOrNull()?.first ?: addFocus
            val target = lastFocusedTarget ?: fallback
            val ok = runCatching { target.requestFocus(); true }.getOrDefault(false)
            if (!ok) {
                runCatching { fallback.requestFocus() }
            }
        }
    }

    LaunchedEffect(favorites.size) {
        val targetIdx = pendingFocusIndexAfterDelete ?: return@LaunchedEffect
        pendingFocusIndexAfterDelete = null
        withFrameNanos { }
        val nextTarget = rowRequesters.getOrNull(targetIdx.coerceAtMost(rowRequesters.lastIndex))?.first
            ?: addFocus
        lastFocusedTarget = nextTarget
        runCatching { nextTarget.requestFocus() }
    }

    val firstOpenFocus = rowRequesters.firstOrNull()?.first
    val firstDeleteFocus = rowRequesters.firstOrNull()?.third

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim)
            .focusProperties { canFocus = isActive }
            .onPreviewKeyEvent { ev ->
                val isConfirmKey = ev.key == Key.DirectionCenter ||
                    ev.key == Key.Enter ||
                    ev.key == Key.NumPadEnter
                if (isConfirmKey &&
                    ev.type == KeyEventType.KeyUp &&
                    SystemClock.uptimeMillis() - openedAtMs < 300L
                ) {
                    true
                } else {
                    false
                }
            },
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
                            .focusRequester(addFocus)
                            .onFocusChanged { if (it.hasFocus) lastFocusedTarget = addFocus }
                            .focusProperties {
                                up = FocusRequester.Cancel
                                left = FocusRequester.Cancel
                                right = closeFocus
                                down = firstOpenFocus ?: FocusRequester.Cancel
                            },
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
                        modifier = Modifier
                            .size(36.dp)
                            .focusRequester(closeFocus)
                            .onFocusChanged { if (it.hasFocus) lastFocusedTarget = closeFocus }
                            .focusProperties {
                                up = FocusRequester.Cancel
                                left = addFocus
                                right = FocusRequester.Cancel
                                down = firstDeleteFocus ?: FocusRequester.Cancel
                            },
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
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 336.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    favorites.forEachIndexed { index, fav ->
                        val badgeColor = ObsidianColors.FavoriteBadges[fav.accentIndex]
                        val (openReq, editReq, deleteReq) = rowRequesters[index]
                        val prevOpen = if (index > 0) rowRequesters[index - 1].first else addFocus
                        val prevEdit = if (index > 0) rowRequesters[index - 1].second else addFocus
                        val prevDelete = if (index > 0) rowRequesters[index - 1].third else closeFocus
                        val nextOpen = rowRequesters.getOrNull(index + 1)?.first ?: FocusRequester.Cancel
                        val nextEdit = rowRequesters.getOrNull(index + 1)?.second ?: FocusRequester.Cancel
                        val nextDelete = rowRequesters.getOrNull(index + 1)?.third ?: FocusRequester.Cancel

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { onSelect(fav) },
                                onLongClick = { onEdit(fav) },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(openReq)
                                    .onFocusChanged { if (it.hasFocus) lastFocusedTarget = openReq }
                                    .focusProperties {
                                        up = prevOpen
                                        down = nextOpen
                                        left = FocusRequester.Cancel
                                        right = editReq
                                    },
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
                                modifier = Modifier
                                    .size(44.dp)
                                    .focusRequester(editReq)
                                    .onFocusChanged { if (it.hasFocus) lastFocusedTarget = editReq }
                                    .focusProperties {
                                        up = prevEdit
                                        down = nextEdit
                                        left = openReq
                                        right = deleteReq
                                    },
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
                                onClick = {
                                    pendingFocusIndexAfterDelete = index
                                    onDelete(fav)
                                },
                                modifier = Modifier
                                    .size(44.dp)
                                    .focusRequester(deleteReq)
                                    .onFocusChanged { if (it.hasFocus) lastFocusedTarget = deleteReq }
                                    .focusProperties {
                                        up = prevDelete
                                        down = nextDelete
                                        left = editReq
                                        right = FocusRequester.Cancel
                                    },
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
    val titleFocus = remember { FocusRequester() }
    val urlFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val moveEarlierFocus = remember { FocusRequester() }
    val moveLaterFocus = remember { FocusRequester() }
    val deleteFocus = remember { FocusRequester() }

    val openedAtMs = remember(favorite?.id) { SystemClock.uptimeMillis() }
    var lastFocusedTarget by remember(favorite?.id) { mutableStateOf<FocusRequester?>(null) }

    fun canConfirmAction(): Boolean = SystemClock.uptimeMillis() - openedAtMs >= 350L

    var titleText by remember(favorite?.id) { mutableStateOf(favorite?.title ?: "") }
    var urlText by remember(favorite?.id) { mutableStateOf(favorite?.url ?: "") }
    var validationError by remember(favorite?.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(favorite?.id) {
        withFrameNanos { }
        val target = if (isEditingExisting) titleFocus else urlFocus
        lastFocusedTarget = target
        runCatching { target.requestFocus() }
    }

    LaunchedEffect(focusRecoveryTick) {
        if (focusRecoveryTick > 0) {
            withFrameNanos { }
            val fallback = if (isEditingExisting) titleFocus else urlFocus
            val target = lastFocusedTarget ?: fallback
            val ok = runCatching { target.requestFocus(); true }.getOrDefault(false)
            if (!ok) {
                runCatching { fallback.requestFocus() }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.OverlayScrim)
            .onPreviewKeyEvent { ev ->
                val isConfirmKey = ev.key == Key.DirectionCenter ||
                    ev.key == Key.Enter ||
                    ev.key == Key.NumPadEnter
                if (isConfirmKey &&
                    ev.type == KeyEventType.KeyUp &&
                    SystemClock.uptimeMillis() - openedAtMs < 400L
                ) {
                    true
                } else {
                    false
                }
            },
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
                surfaceFocusRequester = titleFocus,
                singleLine = true,
                height = 44.dp,
                imeAction = ImeAction.Done,
                onRegisterTextExit = onRegisterTextExit,
                onFocused = { lastFocusedTarget = titleFocus },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties {
                        up = FocusRequester.Cancel
                        down = urlFocus
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    }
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
                onFocused = { lastFocusedTarget = urlFocus },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties {
                        up = titleFocus
                        down = saveFocus
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    }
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
                        if (!canConfirmAction()) return@TvActionButton
                        if (urlText.trim().isEmpty()) {
                            validationError = "Please enter a website URL."
                        } else {
                            onSave(titleText, urlText)
                            onDismiss()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(saveFocus)
                        .onFocusChanged { if (it.hasFocus) lastFocusedTarget = saveFocus }
                        .focusProperties {
                            up = urlFocus
                            left = FocusRequester.Cancel
                            right = cancelFocus
                            down = if (isEditingExisting && onMoveEarlier != null) {
                                moveEarlierFocus
                            } else if (isEditingExisting && onMoveLater != null) {
                                moveLaterFocus
                            } else if (isEditingExisting && onDelete != null) {
                                deleteFocus
                            } else {
                                FocusRequester.Cancel
                            }
                        },
                    accent = true
                )
                TvActionButton(
                    label = "Cancel",
                    focusScale = focusScale,
                    onClick = {
                        if (!canConfirmAction()) return@TvActionButton
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(cancelFocus)
                        .onFocusChanged { if (it.hasFocus) lastFocusedTarget = cancelFocus }
                        .focusProperties {
                            up = urlFocus
                            left = saveFocus
                            right = FocusRequester.Cancel
                            down = if (isEditingExisting && onDelete != null) {
                                deleteFocus
                            } else if (isEditingExisting && onMoveLater != null) {
                                moveLaterFocus
                            } else if (isEditingExisting && onMoveEarlier != null) {
                                moveEarlierFocus
                            } else {
                                FocusRequester.Cancel
                            }
                        }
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
                            onClick = {
                                if (!canConfirmAction()) return@TvActionButton
                                onMoveEarlier()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(moveEarlierFocus)
                                .onFocusChanged { if (it.hasFocus) lastFocusedTarget = moveEarlierFocus }
                                .focusProperties {
                                    up = saveFocus
                                    down = FocusRequester.Cancel
                                    left = FocusRequester.Cancel
                                    right = when {
                                        onMoveLater != null -> moveLaterFocus
                                        onDelete != null -> deleteFocus
                                        else -> FocusRequester.Cancel
                                    }
                                }
                        )
                    }
                    if (onMoveLater != null) {
                        TvActionButton(
                            label = "Move Later",
                            focusScale = focusScale,
                            onClick = {
                                if (!canConfirmAction()) return@TvActionButton
                                onMoveLater()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(moveLaterFocus)
                                .onFocusChanged { if (it.hasFocus) lastFocusedTarget = moveLaterFocus }
                                .focusProperties {
                                    up = saveFocus
                                    down = FocusRequester.Cancel
                                    left = if (onMoveEarlier != null) moveEarlierFocus else FocusRequester.Cancel
                                    right = if (onDelete != null) deleteFocus else FocusRequester.Cancel
                                }
                        )
                    }
                    if (onDelete != null) {
                        TvActionButton(
                            label = "Delete",
                            focusScale = focusScale,
                            onClick = {
                                if (!canConfirmAction()) return@TvActionButton
                                onDelete()
                                onDismiss()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(deleteFocus)
                                .onFocusChanged { if (it.hasFocus) lastFocusedTarget = deleteFocus }
                                .focusProperties {
                                    up = cancelFocus
                                    down = FocusRequester.Cancel
                                    left = when {
                                        onMoveLater != null -> moveLaterFocus
                                        onMoveEarlier != null -> moveEarlierFocus
                                        else -> FocusRequester.Cancel
                                    }
                                    right = FocusRequester.Cancel
                                },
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
