package moe.styx.common.compose.components.misc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.utils.LocalIsTv

@Composable
fun TvSelectableSurface(
    onActivate: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AppShapes.large,
    enabled: Boolean = true,
    nonTvElevation: Dp = 6.dp,
    nonTvTonalElevation: Dp = 0.dp,
    nonTvShadowElevation: Dp = 2.dp,
    focusRequester: FocusRequester? = null,
    onFocusedChanged: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isTv = LocalIsTv.current
    var isFocused by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val containerColor = if (isTv) {
        when {
            !enabled -> colors.surfaceContainer
            isFocused -> colors.primaryContainer
            else -> colors.surfaceContainerHigh
        }
    } else {
        colors.surfaceColorAtElevation(nonTvElevation)
    }

    val contentColor = if (isTv) {
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.68f)
            isFocused -> colors.onPrimaryContainer
            else -> colors.onSurface
        }
    } else {
        colors.onSurface
    }

    val borderStroke = when {
        isTv && isFocused && enabled -> BorderStroke(2.dp, colors.primary)
        isTv && !enabled -> BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.22f))
        isTv -> BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.36f))
        else -> BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.42f))
    }

    Surface(
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                isFocused = it.isFocused
                onFocusedChanged?.invoke(it.isFocused)
            }
            .clickable(
                interactionSource = null,
                indication = null,
                enabled = enabled,
                onClick = onActivate
            ),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = borderStroke,
        tonalElevation = if (isTv) 0.dp else nonTvTonalElevation,
        shadowElevation = if (isTv) (if (isFocused && enabled) 2.dp else 0.dp) else nonTvShadowElevation,
        content = content
    )
}
