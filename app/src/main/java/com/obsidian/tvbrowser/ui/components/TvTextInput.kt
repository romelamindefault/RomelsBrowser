package com.obsidian.tvbrowser.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.obsidian.tvbrowser.ui.theme.ObsidianColors
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceBorder
import com.obsidian.tvbrowser.ui.theme.obsidianSurfaceColors
import kotlinx.coroutines.delay

/**
 * Crash-free TV text input that never nests a focusable BasicTextField inside a focusable Surface.
 * D-pad selects the Surface; pressing OK swaps to an active BasicTextField with IME keyboard;
 * pressing Done/Go or Back cleanly swaps back and restores D-pad focus to the Surface.
 */
@Composable
fun TvTextInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    focusScale: Float,
    modifier: Modifier = Modifier,
    surfaceFocusRequester: FocusRequester = remember { FocusRequester() },
    singleLine: Boolean = true,
    height: Dp = 44.dp,
    cornerRadiusDp: Int = 10,
    fontSize: TextUnit = 14.sp,
    containerColor: Color = ObsidianColors.Bg,
    focusedContainerColor: Color = ObsidianColors.SurfaceElevated,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    onRegisterTextExit: (((() -> Unit)?) -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    onSubmit: ((String) -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    var isEditing by remember { mutableStateOf(false) }
    var restoreFocusOnExit by remember { mutableStateOf(false) }
    var isSurfaceFocused by remember { mutableStateOf(false) }
    val textFieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var sawImeVisible by remember(isEditing) { mutableStateOf(false) }

    fun exitEditing() {
        keyboard?.hide()
        restoreFocusOnExit = true
        isEditing = false
        onRegisterTextExit?.invoke(null)
    }

    LaunchedEffect(isEditing, imeVisible) {
        if (isEditing && imeVisible) {
            sawImeVisible = true
        } else if (isEditing && sawImeVisible && !imeVisible) {
            delay(120L)
            if (isEditing) {
                exitEditing()
            }
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            withFrameNanos { }
            runCatching { textFieldFocus.requestFocus() }
            keyboard?.show()
        } else if (restoreFocusOnExit) {
            restoreFocusOnExit = false
            onFocused?.invoke()
            withFrameNanos { }
            withFrameNanos { }
            runCatching { surfaceFocusRequester.requestFocus() }
            val retryDelays = longArrayOf(60L, 120L, 200L)
            for (waitMs in retryDelays) {
                delay(waitMs)
                if (isEditing || isSurfaceFocused) break
                runCatching { surfaceFocusRequester.requestFocus() }
            }
        }
    }

    DisposableEffect(isEditing) {
        if (isEditing) {
            onRegisterTextExit?.invoke { exitEditing() }
        }
        onDispose {
            if (isEditing) {
                onRegisterTextExit?.invoke(null)
            }
        }
    }

    if (isEditing) {
        val shape = RoundedCornerShape(cornerRadiusDp.dp)
        Row(
            modifier = modifier
                .height(height)
                .clip(shape)
                .background(focusedContainerColor)
                .border(2.dp, ObsidianColors.Accent, shape)
                .padding(horizontal = 14.dp, vertical = if (singleLine) 0.dp else 10.dp)
                .onPreviewKeyEvent { ev ->
                    if (ev.key == Key.Back || ev.key == Key.Escape) {
                        if (ev.type == KeyEventType.KeyDown) {
                            true
                        } else if (ev.type == KeyEventType.KeyUp) {
                            exitEditing()
                            true
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                },
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
        ) {
            if (leadingContent != null) {
                leadingContent()
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = ObsidianColors.TextMuted,
                        fontSize = fontSize,
                        maxLines = if (singleLine) 1 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        color = ObsidianColors.TextPrimary,
                        fontSize = fontSize
                    ),
                    cursorBrush = SolidColor(ObsidianColors.Accent),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            exitEditing()
                            onSubmit?.invoke(value)
                        },
                        onSearch = {
                            exitEditing()
                            onSubmit?.invoke(value)
                        },
                        onDone = {
                            exitEditing()
                            onSubmit?.invoke(value)
                        }
                    ),
                    modifier = (if (singleLine) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                        .focusRequester(textFieldFocus)
                )
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    } else {
        Surface(
            onClick = { isEditing = true },
            modifier = modifier
                .height(height)
                .focusRequester(surfaceFocusRequester)
                .onFocusChanged { state ->
                    isSurfaceFocused = state.isFocused
                    if (state.hasFocus) {
                        onFocused?.invoke()
                    }
                },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(cornerRadiusDp.dp)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale),
            colors = obsidianSurfaceColors(
                containerColor = containerColor,
                focusedContainerColor = focusedContainerColor
            ),
            border = obsidianSurfaceBorder(
                focusedColor = ObsidianColors.Accent,
                defaultColor = ObsidianColors.BorderSubtle,
                radiusDp = cornerRadiusDp
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = if (singleLine) 0.dp else 10.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
            ) {
                if (leadingContent != null) {
                    leadingContent()
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
                ) {
                    Text(
                        text = value.ifEmpty { placeholder },
                        color = if (value.isEmpty()) ObsidianColors.TextMuted else ObsidianColors.TextPrimary,
                        fontSize = fontSize,
                        maxLines = if (singleLine) 1 else 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (trailingContent != null) {
                    trailingContent()
                }
            }
        }
    }
}
