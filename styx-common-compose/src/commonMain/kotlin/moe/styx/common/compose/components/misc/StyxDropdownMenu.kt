package moe.styx.common.compose.components.misc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import moe.styx.common.compose.components.AppShapes

@Composable
internal fun isLightTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() > 0.5f

@Composable
internal fun styxMenuContainerColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (isLightTheme()) colors.surfaceContainerLow else colors.surfaceContainerHigh
}

@Composable
internal fun styxMenuBorderColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (isLightTheme()) colors.outline.copy(alpha = 0.38f) else colors.outlineVariant.copy(alpha = 0.65f)
}

@Composable
internal fun styxMenuDividerColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (isLightTheme()) colors.outlineVariant.copy(alpha = 0.85f) else colors.outlineVariant.copy(alpha = 0.5f)
}

@Composable
fun StyxDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 4.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    shape: Shape = AppShapes.large,
    containerColor: Color = styxMenuContainerColor(),
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 8.dp,
    border: BorderStroke? = BorderStroke(1.dp, styxMenuBorderColor()),
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        shape = shape,
        containerColor = containerColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        content = content
    )
}
