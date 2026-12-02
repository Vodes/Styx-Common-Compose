package moe.styx.common.compose.extensions

import moe.styx.common.data.MappingCollection
import moe.styx.common.data.MediaEntry
import moe.styx.common.data.MediaWatched
import moe.styx.common.data.tmdb.StackType

data class LocalRemoteMapping(val remoteID: Int, val localEntry: MediaEntry, val localWatched: MediaWatched?, val remoteNum: Int)
typealias LocalRemoteMappingGroup = Map<Int, List<LocalRemoteMapping>>

fun MappingCollection.mapLocalToRemote(
    stackType: StackType,
    entries: List<MediaEntry>,
    watched: List<MediaWatched>,
    discardNonWatched: Boolean = false
): LocalRemoteMappingGroup? {
    if (stackType == StackType.TMDB) return null
    val mappings = if (stackType == StackType.MAL) this.malMappings else this.anilistMappings
    if (mappings.isEmpty()) return null

    val fallbackMapping = mappings.find { it.matchFrom == -1.0 && it.matchUntil == -1.0 }
    var rangeMappings = mappings.filter { it.matchFrom != -1.0 && it.matchUntil != -1.0 }
    val specificEpisodeMappings = mappings.filter { it.matchFrom != -1.0 && (it.matchFrom == it.matchUntil || it.matchUntil == -1.0) }

    // Sanitize mappings that specify episode ranges for everything but where I might've forgotten to set an offset.
    if (fallbackMapping == null && rangeMappings.size > 1 && rangeMappings.all { it.offset == 0.0 }) {
        val sorted = rangeMappings.sortedBy { it.matchFrom }.toMutableList()
        sorted.forEachIndexed { i, m ->
            if (i == 0)
                return@forEachIndexed
            sorted[i].offset = -(sorted[i - 1].matchUntil)
        }
        rangeMappings = sorted.toList()
    }

    val watchedByEntryId = HashMap<String, MediaWatched>(watched.size)
    for (w in watched) {
        if (w.entryID !in watchedByEntryId) {
            watchedByEntryId[w.entryID] = w
        }
    }

    val localMappingList = ArrayList<Pair<Double, LocalRemoteMapping>>(entries.size)

    for (entry in entries) {
        val rawNum = entry.entryNumber.toDouble()
        val entryNum = if (rawNum == 0.0 && entries.size == 1) 1.0 else rawNum
        val watchedEntry = watchedByEntryId[entry.GUID]
        if (discardNonWatched && (watchedEntry == null || watchedEntry.maxProgress < 85F))
            continue
        var localMapping: LocalRemoteMapping? = null
        for (mapping in specificEpisodeMappings) {
            if (entryNum == mapping.matchFrom) {
                localMapping = LocalRemoteMapping(mapping.remoteID, entry, watchedEntry, (entryNum + mapping.offset).toInt())
                break
            }
        }
        if (localMapping == null) {
            for (mapping in rangeMappings) {
                if (entryNum >= mapping.matchFrom && entryNum <= mapping.matchUntil) {
                    localMapping = LocalRemoteMapping(mapping.remoteID, entry, watchedEntry, (entryNum + mapping.offset).toInt())
                    break
                }
            }
        }
        if (localMapping == null && fallbackMapping != null) {
            localMapping = LocalRemoteMapping(
                fallbackMapping.remoteID,
                entry,
                watchedEntry,
                (entryNum + fallbackMapping.offset).toInt()
            )
        }
        if (localMapping != null)
            localMappingList.add(rawNum to localMapping)
    }
    localMappingList.sortBy { it.first }
    return localMappingList.map { it.second }.groupBy { it.remoteID }
}
