package moe.styx.common.compose.extensions

import io.github.xxfast.kstore.extensions.getOrEmpty
import io.islandtime.*
import io.islandtime.clock.now
import kotlinx.coroutines.runBlocking
import moe.styx.common.compose.files.Storage
import moe.styx.common.data.Category
import moe.styx.common.data.Media
import moe.styx.common.data.MediaSchedule
import moe.styx.common.data.ScheduleWeekday
import moe.styx.common.extension.eqI
import moe.styx.common.extension.toBoolean
import moe.styx.common.util.isClose

fun Media.isFav(): Boolean = runBlocking {
    val favs = Storage.stores.favouriteStore.getOrEmpty()
    return@runBlocking favs.find { it.mediaID eqI this@isFav.GUID } != null
}

fun ScheduleWeekday.dayOfWeek(): DayOfWeek {
    return when (this) {
        ScheduleWeekday.MONDAY -> DayOfWeek.MONDAY
        ScheduleWeekday.TUESDAY -> DayOfWeek.TUESDAY
        ScheduleWeekday.WEDNESDAY -> DayOfWeek.WEDNESDAY
        ScheduleWeekday.THURSDAY -> DayOfWeek.THURSDAY
        ScheduleWeekday.FRIDAY -> DayOfWeek.FRIDAY
        ScheduleWeekday.SATURDAY -> DayOfWeek.SATURDAY
        else -> DayOfWeek.SUNDAY
    }
}

fun Media.minimalSearchString(): String {
    return this.name.let {
        val split = it.split(" ")
        if (split.size < 2)
            it
        else
            if (split[0].length <= 2) split[2] else split[0]
    }
}

fun MediaSchedule.getTargetTime(): ZonedDateTime {
    val now = DateTime.now().at(TimeZone("Europe/Berlin"))
    val adjusted = now.copy(hour = this.hour, minute = this.minute)
    val target = adjusted.next(this.day.dayOfWeek())
    return target.adjustedTo(TimeZone.systemDefault())
}

fun Media.find(search: String): Boolean {
    val trimmed = search.trim()
    return name.isClose(trimmed) || nameEN.isClose(trimmed) || nameJP.isClose(trimmed)
}

fun List<Media>.getDistinctGenres(): List<String> {
    val seen = HashSet<String>()
    for (m in this) {
        val genres = m.genres ?: continue
        for (raw in genres.splitToSequence(",")) {
            val trimmed = raw.trim()
            if (trimmed.isNotBlank()) {
                seen.add(trimmed)
            }
        }
    }
    return seen.sorted()
}

fun List<Media>.getDistinctCategories(allCategories: List<Category>): List<Category> {
    if (isEmpty() || allCategories.isEmpty()) return emptyList()
    val categoriesById = HashMap<String, Category>(allCategories.size)
    for (cat in allCategories) {
        val key = cat.GUID.lowercase()
        if (key !in categoriesById) {
            categoriesById[key] = cat
        }
    }
    val seenIds = HashSet<String>()
    val result = ArrayList<Category>()
    for (media in this) {
        val rawId = media.categoryID?.trim()
        if (rawId.isNullOrBlank()) continue
        val key = rawId.lowercase()
        if (seenIds.add(key)) {
            val cat = categoriesById[key]
            if (cat != null && cat.isVisible.toBoolean()) {
                result.add(cat)
            }
        }
    }
    result.sortBy { it.sort }
    return result
}