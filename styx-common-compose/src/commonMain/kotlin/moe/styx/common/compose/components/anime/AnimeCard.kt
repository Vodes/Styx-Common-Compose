package moe.styx.common.compose.components.anime

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.russhwolf.settings.get
import io.kamel.image.KamelImage
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.extensions.desktopPointerEvent
import moe.styx.common.compose.extensions.getPainter
import moe.styx.common.compose.settings
import moe.styx.common.data.Image
import moe.styx.common.data.Media
import moe.styx.common.data.MediaEntry
import moe.styx.common.data.MediaWatched

private val BadgeShape = RoundedCornerShape(40)

private fun countUnseenEntries(
    mediaId: String,
    entryList: List<MediaEntry>,
    watchedEntries: List<MediaWatched>
): Int {
    val completedIds = watchedEntries.asSequence()
        .filter { it.maxProgress >= 85F }
        .mapTo(HashSet()) { it.entryID }
    return entryList.count { it.mediaID == mediaId && it.GUID !in completedIds }
}

@Composable
fun AnimeCard(
    mediaImagePair: Pair<Media, Image?>,
    showUnseenBadge: Boolean = false,
    watchedEntries: List<MediaWatched> = emptyList(),
    entryList: List<MediaEntry> = emptyList(),
    unseenCount: Int? = null,
    onClick: () -> Unit
) {
    val (media, image) = mediaImagePair
    val showNamesAllTheTime = remember { settings["display-names", false] }
    val effectiveUnseenCount = unseenCount ?: remember(showUnseenBadge, media.GUID, entryList, watchedEntries) {
        if (showUnseenBadge) countUnseenEntries(media.GUID, entryList, watchedEntries) else 0
    }
    val painter = image?.getPainter()
    Card(modifier = Modifier.padding(2.dp).aspectRatio(0.71F), onClick = onClick) {
        val showNameState = remember { mutableStateOf(showNamesAllTheTime) }
        Box(
            modifier = Modifier.desktopPointerEvent(
                { showNameState.value = !showNamesAllTheTime },
                { showNameState.value = showNamesAllTheTime }
            ),
            contentAlignment = Alignment.Center
        ) {
            if (image != null && painter != null) {
                KamelImage(
                    { painter },
                    contentDescription = media.name,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.padding(2.dp).align(Alignment.Center)
                        .clip(AppShapes.medium),
                    animationSpec = tween(),
                    onLoading = { CircularProgressIndicator(progress = { it }) }
                )
            }
            if (showUnseenBadge) {
                androidx.compose.animation.AnimatedVisibility(
                    effectiveUnseenCount > 0,
                    Modifier.align(Alignment.TopEnd).zIndex(3f),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (effectiveUnseenCount > 0) {
                        AnimeCardBadge(effectiveUnseenCount)
                    }
                }
            }
            AnimeCardNameOverlay(
                showNameState = showNameState,
                mediaName = media.name
            )
        }
    }
}

@Composable
private fun BoxScope.AnimeCardNameOverlay(
    showNameState: State<Boolean>,
    mediaName: String
) {
    val showName = showNameState.value
    val shadowAlpha: Float by animateFloatAsState(if (showName) 0.8f else 0f)
    val textAlpha: Float by animateFloatAsState(if (showName) 1.0f else 0f)
    if (showName || textAlpha > 0f) {
        AnimeCardName(
            Modifier,
            shadowAlpha,
            textAlpha,
            mediaName
        )
    }
}

@Composable
internal fun AnimeCardBadge(num: Int, modifier: Modifier = Modifier) {
    ElevatedCard(
        modifier.clip(BadgeShape).size(33.dp).padding(4.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondary)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                num.toString(),
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = if (num >= 100) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondary,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
internal fun BoxScope.AnimeCardName(modifier: Modifier = Modifier, shadowAlpha: Float, textAlpha: Float, mediaName: String) {
    Surface(
        modifier = modifier.zIndex(1f).align(Alignment.BottomCenter).padding(0.dp, 0.dp, 0.dp, 5.dp)
            .defaultMinSize(0.dp, 25.dp)
            .fillMaxWidth()
            .clip(AppShapes.small),
        color = MaterialTheme.colorScheme.surface.copy(shadowAlpha * 0.85F)
    ) {
        Surface(
            modifier = Modifier.zIndex(1f).align(Alignment.Center).padding(1.dp)
                .defaultMinSize(0.dp, 25.dp)
                .fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface.copy(shadowAlpha)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(5.dp)) {
                Text(
                    mediaName,
                    modifier = Modifier.zIndex(2f).align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurface.copy(textAlpha),
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}
