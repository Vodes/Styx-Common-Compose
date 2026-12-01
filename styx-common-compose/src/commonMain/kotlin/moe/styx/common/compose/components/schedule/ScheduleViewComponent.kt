package moe.styx.common.compose.components.schedule

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.anime.AnimeListItem
import moe.styx.common.compose.extensions.dayOfWeek
import moe.styx.common.compose.extensions.getTargetTime
import moe.styx.common.compose.navigation.rememberNavigatorScreenModel
import moe.styx.common.compose.utils.LocalGlobalNavigator
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.data.Image
import moe.styx.common.data.Media
import moe.styx.common.data.MediaSchedule
import moe.styx.common.data.ScheduleWeekday
import moe.styx.common.extension.capitalize
import moe.styx.common.extension.padString

data class ScheduleDisplayItem(
    val schedule: MediaSchedule,
    val media: Media,
    val image: Image?,
    val formattedTime: String
)

fun moe.styx.common.compose.viewmodels.MainDataViewModelStorage.groupedSchedule(): List<Pair<ScheduleWeekday, List<ScheduleDisplayItem>>> {
    val byDayOfWeek = HashMap<io.islandtime.DayOfWeek, MutableList<ScheduleDisplayItem>>()
    for (schedule in scheduleList) {
        val media = mediaById[schedule.mediaID.lowercase()] ?: continue
        val target = schedule.getTargetTime()
        val formattedTime = "${target.hour.padString(2)}:${target.minute.padString(2)}"
        val image = media.thumbID?.let { imageById[it.lowercase()] }
        byDayOfWeek.getOrPut(target.dayOfWeek) { mutableListOf() }
            .add(ScheduleDisplayItem(schedule, media, image, formattedTime))
    }
    return ScheduleWeekday.entries.mapNotNull { day ->
        val itemsForDay = byDayOfWeek[day.dayOfWeek()]
        if (itemsForDay.isNullOrEmpty()) {
            null
        } else {
            itemsForDay.sortWith(compareBy({ it.schedule.hour }, { it.schedule.minute }, { it.media.name }))
            day to itemsForDay.toList()
        }
    }
}

@Composable
fun ScheduleViewComponent(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    dayLabelModifier: Modifier = Modifier.padding(4.dp, 3.dp),
    itemColModifier: Modifier = Modifier,
    onClick: (Media) -> Unit
) {
    val nav = LocalGlobalNavigator.current
    val sm = nav.rememberNavigatorScreenModel("main-vm") { MainDataViewModel() }
    val storage by sm.storageFlow.collectAsState()

    val mapped = remember(storage.scheduleList, storage.mediaList, storage.imageList) {
        storage.groupedSchedule()
    }

    AnimatedVisibility(mapped.isNotEmpty()) {
        LazyColumn(modifier.fillMaxSize(), contentPadding = contentPadding) {
            mapped.forEachIndexed { index, mappedDay ->
                item(key = "day-${mappedDay.first.name}", contentType = "day-header") {
                    Column {
                        if (index != 0)
                            HorizontalDivider(
                                Modifier.fillMaxWidth().padding(8.dp),
                                thickness = 2.dp,
                                color = MaterialTheme.colorScheme.surfaceColorAtElevation(10.dp)
                            )

                        Text(
                            mappedDay.first.name.capitalize(),
                            modifier = dayLabelModifier,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }
                items(
                    mappedDay.second,
                    key = { it.media.GUID },
                    contentType = { "schedule-item" }
                ) { item ->
                    Column(itemColModifier.fillMaxWidth()) {
                        Text(
                            item.formattedTime,
                            modifier = Modifier.padding(6.dp),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Column(Modifier.padding(6.dp, 1.dp)) {
                            AnimeListItem(
                                item.media,
                                item.image,
                                item.schedule.finalEpisodeCount
                            ) { onClick(item.media) }
                        }
                    }
                }
                if (index == mapped.size - 1)
                    item(key = "bottom-spacer", contentType = "bottom-spacer") { Spacer(Modifier.height(5.dp)) }
            }
        }
    }
}
