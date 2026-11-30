package moe.styx.common.compose.components.layout

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.components.buttons.PopButton
import moe.styx.common.compose.extensions.clickableNoIndicator

@Composable
fun MainScaffold(
    modifier: Modifier = Modifier,
    title: String,
    addPopButton: Boolean = true,
    actions: @Composable (RowScope.() -> Unit) = {},
    bottomBarContent: (@Composable () -> Unit)? = null,
    addAnimatedTitleBackground: Boolean = false,
    titleClickable: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    MainScaffold(modifier, {
        if (!addAnimatedTitleBackground) {
            Text(title, overflow = TextOverflow.Ellipsis, maxLines = 2)
        } else {
            AnimatedTitleSurface(title = title, titleClickable = titleClickable)
        }
    }, addPopButton, actions, bottomBarContent, content = content)
}

@Composable
private fun AnimatedTitleSurface(
    title: String,
    titleClickable: (() -> Unit)?
) {
    val infiniteTransition = rememberInfiniteTransition(label = "infinite transition")
    val animatedColorState = infiniteTransition.animateColor(
        initialValue = MaterialTheme.colorScheme.surfaceColorAtElevation(5.dp),
        targetValue = MaterialTheme.colorScheme.surfaceColorAtElevation(11.dp),
        animationSpec = infiniteRepeatable(tween(3000), RepeatMode.Reverse),
        label = "title-color"
    )
    val surfaceModifier = Modifier
        .clip(AppShapes.medium)
        .let { mod -> titleClickable?.let { mod.clickableNoIndicator(onClick = it) } ?: mod }
    Surface(
        modifier = surfaceModifier,
        shape = AppShapes.medium,
        shadowElevation = 1.dp,
        color = Color.Transparent
    ) {
        Text(
            title,
            Modifier
                .drawBehind { drawRect(animatedColorState.value) }
                .padding(5.dp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 2
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    modifier: Modifier = Modifier,
    titleContent: @Composable () -> Unit = {},
    addPopButton: Boolean = true,
    actions: @Composable (RowScope.() -> Unit) = {},
    bottomBarContent: (@Composable () -> Unit)? = null,
    topAppBarModifier: Modifier = Modifier,
    topAppBarExpandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    content: @Composable () -> Unit
) {
    Scaffold(modifier = modifier, contentWindowInsets = WindowInsets(0, 0, 0, 0), topBar = {
        TopAppBar(
            title = {
                titleContent()
            },
            actions = {
                actions()
                if (addPopButton)
                    PopButton()
            },
            expandedHeight = topAppBarExpandedHeight,
            modifier = topAppBarModifier
        )
    }, bottomBar = { bottomBarContent?.let { it() } }) {
        Box(Modifier.fillMaxSize().padding(it)) {
            content()
        }
    }
}
