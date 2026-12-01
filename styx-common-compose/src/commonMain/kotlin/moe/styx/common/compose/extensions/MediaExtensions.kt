package moe.styx.common.compose.extensions

import io.islandtime.*
import io.islandtime.clock.now
import moe.styx.common.data.*
import moe.styx.common.extension.toBoolean
import moe.styx.common.util.isClose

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
    val split = name.split(" ")
    return when {
        split.size < 2 -> name
        split[0].length <= 2 -> split.getOrElse(2) { split[1] }
        else -> split[0]
    }
}

fun Media.localizedSynopsis(preferGerman: Boolean): String? {
    val raw = if (preferGerman && !synopsisDE.isNullOrBlank()) synopsisDE else synopsisEN
    return raw?.takeIf { it.isNotBlank() }?.removeSomeHTMLTags()
}

fun Media.secondaryTitle(): String? {
    return listOfNotNull(nameJP, nameEN)
        .firstOrNull { it.isNotBlank() && !it.equals(name, ignoreCase = true) }
}

fun Media.genreList(limit: Int = Int.MAX_VALUE): List<String> {
    return genres?.splitToSequence(",")
        ?.map(String::trim)
        ?.filter(String::isNotEmpty)
        ?.take(limit)
        ?.toList()
        .orEmpty()
}

fun MediaEntry.localizedName(preferGerman: Boolean): String? {
    val raw = if (preferGerman && !nameDE.isNullOrBlank()) nameDE else nameEN
    return raw?.takeIf { it.isNotBlank() }
}

fun MediaEntry.localizedSynopsis(preferGerman: Boolean): String? {
    val raw = if (preferGerman && !synopsisDE.isNullOrBlank()) synopsisDE else synopsisEN
    return raw?.takeIf { it.isNotBlank() }?.removeSomeHTMLTags()
}

fun MediaWatched.extrapolatedDurationSeconds(): Long? {
    if (progress < 30L || progressPercent < 1f || progressPercent > 100f) {
        return null
    }
    return (progress / (progressPercent / 100f)).toLong().takeIf { it >= progress }
}

fun List<MediaEntry>.findNext(currentEntry: MediaEntry, parentMedia: Media): MediaEntry? {
    val currentNum = currentEntry.entryNumber.toDoubleOrNull() ?: 0.0
    return asSequence()
        .filter { it.mediaID == parentMedia.GUID && (it.entryNumber.toDoubleOrNull() ?: 0.0) > currentNum }
        .minByOrNull { it.entryNumber.toDoubleOrNull() ?: Double.POSITIVE_INFINITY }
}

fun List<MediaEntry>.findPrevious(currentEntry: MediaEntry, parentMedia: Media): MediaEntry? {
    val currentNum = currentEntry.entryNumber.toDoubleOrNull() ?: 0.0
    return asSequence()
        .filter { it.mediaID == parentMedia.GUID && (it.entryNumber.toDoubleOrNull() ?: 0.0) < currentNum }
        .maxByOrNull { it.entryNumber.toDoubleOrNull() ?: Double.NEGATIVE_INFINITY }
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