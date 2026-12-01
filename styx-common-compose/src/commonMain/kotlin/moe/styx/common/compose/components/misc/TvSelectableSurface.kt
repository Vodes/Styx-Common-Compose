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

    val containerColor = if (isTv) {
        when {
            !enabled -> MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp).copy(alpha = 0.5f)
            isFocused -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
        }
    } else {
        MaterialTheme.colorScheme.surfaceColorAtElevation(nonTvElevation)
    }

    val contentColor = if (isTv) {
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            isFocused -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    val borderStroke = when {
        isTv && isFocused && enabled -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f))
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
        shadowElevation = if (isTv) 2.dp else nonTvShadowElevation,
        content = content
    )
}
