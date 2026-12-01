package moe.styx.common.compose.extensions

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun FocusRequester.requestFocusSafely(direction: FocusDirection = FocusDirection.Enter): Boolean {
    return runCatching {
        requestFocus(direction)
    }.getOrDefault(false)
}

/**
 * Single-[FocusTargetNode] clickable modifier tailored for Android TV remotes and touch:
 * uses Compose's built-in [combinedClickable] for D-pad Enter/Center short & long press,
 * plus optional hardware `MediaPlayPause` / `MediaPlay` key handling.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvClickable(
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onFocusedChanged: ((Boolean) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPlayPause: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = this
    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
    .then(if (onFocusedChanged != null) Modifier.onFocusChanged { onFocusedChanged(it.isFocused) } else Modifier)
    .then(
        if (onPlayPause != null && enabled) {
            Modifier.onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.MediaPlayPause || event.key == Key.MediaPlay)
                ) {
                    onPlayPause()
                    true
                } else {
                    false
                }
            }
        } else {
            Modifier
        }
    )
    .combinedClickable(
        enabled = enabled,
        onClick = onClick,
        onLongClick = onLongClick,
        interactionSource = null,
        indication = null
    )

/**
 * Applies [focusRequester], optional [onEnter]/[onExit] focus properties (plus optional edge
 * trapping via `cancelFocusChange()` on exit), [focusRestorer], and [focusGroup] in the exact
 * modifier order required by Compose's focus system.
 *
 * Note: edge trapping happens in [onExit] so sibling traversal *inside* the group is never blocked.
 */
fun Modifier.tvFocusGroup(
    focusRequester: FocusRequester? = null,
    restoreFocus: Boolean = true,
    fallback: FocusRequester = FocusRequester.Default,
    trapUp: Boolean = false,
    trapDown: Boolean = false,
    trapLeft: Boolean = false,
    trapRight: Boolean = false,
    onEnter: (FocusEnterExitScope.() -> Unit)? = null,
    onExit: (FocusEnterExitScope.() -> Unit)? = null
): Modifier {
    val hasTraps = trapUp || trapDown || trapLeft || trapRight
    val combinedOnExit: (FocusEnterExitScope.() -> Unit)? = if (hasTraps || onExit != null) {
        {
            val trapped = when (requestedFocusDirection) {
                FocusDirection.Up -> trapUp
                FocusDirection.Down -> trapDown
                FocusDirection.Left -> trapLeft
                FocusDirection.Right -> trapRight
                else -> false
            }
            if (trapped) {
                cancelFocusChange()
            } else {
                onExit?.invoke(this)
            }
        }
    } else {
        null
    }

    return this
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .then(
            if (onEnter != null || combinedOnExit != null) {
                Modifier.focusProperties {
                    if (onEnter != null) this.onEnter = onEnter
                    if (combinedOnExit != null) this.onExit = combinedOnExit
                }
            } else {
                Modifier
            }
        )
        .then(if (restoreFocus) Modifier.focusRestorer(fallback) else Modifier)
        .focusGroup()
}

/**
 * Declaratively blocks focus escape on a LEAF focusable element using [FocusRequester.Cancel].
 * Do not attach to a parent container whose children need to move in the blocked direction;
 * use [tvFocusGroup]'s `trap*` parameters on containers instead.
 */
fun Modifier.tvTrapFocusEdges(
    up: Boolean = false,
    down: Boolean = false,
    left: Boolean = false,
    right: Boolean = false
): Modifier = focusProperties {
    if (up) this.up = FocusRequester.Cancel
    if (down) this.down = FocusRequester.Cancel
    if (left) this.left = FocusRequester.Cancel
    if (right) this.right = FocusRequester.Cancel
}

/**
 * Keep-in-view [BringIntoViewSpec] that never scrolls items already fully within the viewport,
 * avoiding pivot-scroll jitter during horizontal D-pad navigation in lazy grids.
 */
@OptIn(ExperimentalFoundationApi::class)
val TvKeepInViewSpec: BringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailingEdge = offset + size
        return when {
            offset >= 0f && trailingEdge <= containerSize -> 0f
            offset < 0f && trailingEdge > containerSize -> 0f
            offset < 0f -> offset
            else -> trailingEdge - containerSize
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSteadyBringIntoView(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides TvKeepInViewSpec, content = content)
}

/**
 * Row-chunked [LazyColumn] grid for Android TV D-pad navigation.
 *
 * Unlike `LazyVerticalGrid`, whose `BeyondBoundsLayout` composes offscreen cells one item at a time
 * (causing vertical D-pad presses to drift horizontally to column 0 going down or the last column
 * going up), each lazy item here is a complete horizontal row so all columns of the adjacent row
 * are composed together before Compose's 2D spatial focus search selects the next target.
 */
@Composable
fun <T> TvLazyGrid(
    items: List<T>,
    columns: Int,
    state: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalSpacing: Dp = 12.dp,
    verticalSpacing: Dp = 12.dp,
    rowKey: ((rowIndex: Int, rowItems: List<T>) -> Any)? = null,
    contentType: Any? = "tv-grid-row",
    itemContent: @Composable BoxScope.(index: Int, item: T) -> Unit
) {
    val safeColumns = columns.coerceAtLeast(1)
    val rows = remember(items, safeColumns) { items.chunked(safeColumns) }

    TvSteadyBringIntoView {
        LazyColumn(
            state = state,
            modifier = modifier,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(verticalSpacing)
        ) {
            itemsIndexed(
                items = rows,
                key = if (rowKey != null) { rowIndex, rowItems -> rowKey(rowIndex, rowItems) } else null,
                contentType = { _, _ -> contentType }
            ) { rowIndex, rowItems ->
                val baseIndex = rowIndex * safeColumns
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(horizontalSpacing)
                ) {
                    for (col in 0 until safeColumns) {
                        if (col < rowItems.size) {
                            val itemIndex = baseIndex + col
                            Box(modifier = Modifier.weight(1f)) {
                                itemContent(itemIndex, rowItems[col])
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
