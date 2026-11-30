package moe.styx.common.compose.components.misc

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.utils.LocalIsTv

@Composable
internal fun TvSelectableSurface(
    onActivate: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.large,
    enabled: Boolean = true,
    tvFocusedElevation: Dp = 4.dp,
    tvUnfocusedElevation: Dp = 2.dp,
    nonTvElevation: Dp = 3.dp,
    tvFocusedTonalElevation: Dp = 2.dp,
    tvUnfocusedTonalElevation: Dp = 0.dp,
    nonTvTonalElevation: Dp = 0.dp,
    nonTvShadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    val isTv = LocalIsTv.current
    var isFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }

    fun activate() {
        onActivate()
        if (isTv) {
            scope.launch { focusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier
            .focusRequester(focusRequester)
            .onFocusChanged { isFocused = it.isFocused }
            .onPreviewKeyEvent {
                if (
                    isTv &&
                    enabled &&
                    it.type == KeyEventType.KeyUp &&
                    it.key in arrayOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter)
                ) {
                    activate()
                    true
                } else {
                    false
                }
            }
            .focusable(enabled = enabled, interactionSource = interactionSource)
            .clickable(interactionSource, null, enabled = enabled && !isTv) { activate() }
            .then(
                if (isTv) {
                    Modifier.border(
                        2.dp,
                        when {
                            !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                            isFocused -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                        },
                        shape
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceColorAtElevation(
            if (isTv) {
                if (isFocused) tvFocusedElevation else tvUnfocusedElevation
            } else {
                nonTvElevation
            }
        ),
        tonalElevation = if (isTv) {
            if (isFocused) tvFocusedTonalElevation else tvUnfocusedTonalElevation
        } else {
            nonTvTonalElevation
        },
        shadowElevation = if (isTv) 0.dp else nonTvShadowElevation,
        content = content
    )
}
