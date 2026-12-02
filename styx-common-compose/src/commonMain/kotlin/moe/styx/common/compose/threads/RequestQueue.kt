package moe.styx.common.compose.threads

import io.github.xxfast.kstore.extensions.getOrEmpty
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import moe.styx.common.compose.files.*
import moe.styx.common.compose.http.Endpoints
import moe.styx.common.compose.http.isLoggedIn
import moe.styx.common.compose.http.login
import moe.styx.common.compose.http.sendObject
import moe.styx.common.compose.utils.ServerStatus
import moe.styx.common.data.*
import moe.styx.common.extension.currentUnixSeconds
import moe.styx.common.extension.eqI
import moe.styx.common.extension.replaceIfNotNull
import moe.styx.common.util.Log
import moe.styx.common.util.launchGlobal
import moe.styx.common.util.launchThreaded

object RequestQueue : LifecycleTrackedJob() {

    private val flushSignal = Channel<Unit>(Channel.CONFLATED)

    fun triggerFlush() {
        flushSignal.trySend(Unit)
    }

    private suspend fun waitForNextCycle(delayMs: Long) {
        withTimeoutOrNull(delayMs) {
            flushSignal.receive()
        }
    }

    override fun createJob(): Job = launchGlobal {
        waitForNextCycle(3000L)
        while (isActive) {
            ensureActive()
            val favStore = Stores.queuedFavStore.getOrDefault()
            val watchedStore = Stores.queuedWatchedStore.getOrDefault()
            val prefStore = Stores.queuedPrefsStore.getOrEmpty()
            val hasPending = favStore.toAdd.isNotEmpty() ||
                favStore.toRemove.isNotEmpty() ||
                watchedStore.toUpdate.isNotEmpty() ||
                watchedStore.toRemove.isNotEmpty() ||
                prefStore.isNotEmpty()

            if (!hasPending) {
                waitForNextCycle(15000L)
                continue
            }

            if (!isLoggedIn()) {
                waitForNextCycle(30000L)
                continue
            }

            // Attempt REST flush even when ServerStatus.lastKnown == UNKNOWN so REST sync remains
            // independent of WebSocket connectivity.
            var anyFailed = false
            if (favStore.toAdd.isNotEmpty() || favStore.toRemove.isNotEmpty()) {
                if (!syncFavs(favStore)) anyFailed = true
            }
            if (watchedStore.toUpdate.isNotEmpty() || watchedStore.toRemove.isNotEmpty()) {
                if (!syncWatched(watchedStore)) anyFailed = true
            }
            if (prefStore.isNotEmpty()) {
                if (!syncPrefs(prefStore)) anyFailed = true
            }
            waitForNextCycle(if (anyFailed || ServerStatus.lastKnown == ServerStatus.UNKNOWN) 30000L else 15000L)
        }
    }

    private suspend fun syncFavs(favs: QueuedFavChanges): Boolean {
        if (isLoggedIn() && sendObject(Endpoints.FAVOURITES_SYNC, favs)) {
            Storage.stores.queuedFavStore.set(QueuedFavChanges())
            Log.i { "Synced queued up favourites" }
            return true
        }
        return false
    }

    private suspend fun syncWatched(watched: QueuedWatchedChanges): Boolean {
        if (isLoggedIn() && sendObject(Endpoints.WATCHED_SYNC, watched)) {
            Stores.queuedWatchedStore.set(QueuedWatchedChanges())
            Log.i { "Synced queued up watch progress" }
            return true
        }
        return false
    }

    private suspend fun syncPrefs(prefs: List<UserMediaPreferences>): Boolean {
        if (!isLoggedIn()) return false
        var allSucceeded = true
        for (pref in prefs) {
            if (sendObject(Endpoints.MEDIA_PREFS_UPDATE, pref)) {
                Storage.stores.queuedPrefsStore.updateList { list ->
                    list.removeAll { it.mediaID eqI pref.mediaID }
                }
            } else {
                allSucceeded = false
            }
        }
        return allSucceeded
    }

    fun updateMediaPreference(preference: UserMediaPreferences): Pair<Job, Job>? {
        val storageUpdateJob = CoroutineScope(Storage.dataLoaderDispatcher).launch {
            Storage.stores.mediaPreferencesStore.updateList { list ->
                val existing = list.find { it.mediaID eqI preference.mediaID }
                list.replaceIfNotNull(existing, preference)
            }
            Storage.stores.queuedPrefsStore.updateList { list ->
                list.removeAll { it.mediaID eqI preference.mediaID }
            }
        }
        return storageUpdateJob to launchThreaded {
            storageUpdateJob.join()
            if (ServerStatus.lastKnown == ServerStatus.UNKNOWN || !isLoggedIn() || !sendObject(
                    Endpoints.MEDIA_PREFS_UPDATE,
                    preference
                )
            ) {
                Storage.stores.queuedPrefsStore.updateList {
                    it.removeAll { existing -> existing.mediaID eqI preference.mediaID }
                    it.add(preference)
                }
            }
        }
    }

    fun addFav(media: Media): Pair<Job, Job>? {
        val fav = Favourite(media.GUID, login?.userID ?: "", currentUnixSeconds())
        var added = false

        val storageUpdateJob = CoroutineScope(Storage.dataLoaderDispatcher).launch {
            Storage.stores.favouriteStore.updateList { list ->
                if (list.none { it.mediaID eqI media.GUID }) {
                    list.add(fav)
                    added = true
                }
            }
            if (added) {
                Storage.stores.queuedFavStore.update { changes ->
                    val current = changes ?: QueuedFavChanges()
                    current.toAdd.removeAll { it.mediaID eqI media.GUID }
                    current.toRemove.removeAll { it.mediaID eqI media.GUID }
                    return@update current
                }
            }
        }

        return storageUpdateJob to launchThreaded {
            storageUpdateJob.join()
            if (!added) return@launchThreaded
            if (ServerStatus.lastKnown == ServerStatus.UNKNOWN || !isLoggedIn() || !sendObject(
                    Endpoints.FAVOURITES_ADD,
                    fav
                )
            ) {
                Storage.stores.queuedFavStore.update { changes ->
                    val current = changes ?: QueuedFavChanges()
                    current.toAdd.add(fav)
                    return@update current
                }
            }
        }
    }

    fun removeFav(media: Media): Pair<Job, Job>? {
        var removedFav: Favourite? = null
        val storageUpdateJob = CoroutineScope(Storage.dataLoaderDispatcher).launch {
            Storage.stores.favouriteStore.updateList { list ->
                val existing = list.find { it.mediaID eqI media.GUID }
                if (existing != null) {
                    list.remove(existing)
                    removedFav = existing
                }
            }
        }
        return storageUpdateJob to launchThreaded {
            storageUpdateJob.join()
            val fav = removedFav ?: return@launchThreaded
            if (ServerStatus.lastKnown == ServerStatus.UNKNOWN || !isLoggedIn() || !sendObject(
                    Endpoints.FAVOURITES_DELETE,
                    fav
                )
            ) {
                Storage.stores.queuedFavStore.update { changes ->
                    val current = changes ?: QueuedFavChanges()
                    current.toRemove.add(fav)
                    return@update current
                }
            }
        }
    }

    fun updateWatched(mediaWatched: MediaWatched): Pair<Job, Job> {
        var new: MediaWatched? = null
        val storageUpdateJob = CoroutineScope(Storage.dataLoaderDispatcher).launch {
            Storage.stores.watchedStore.updateList {
                val existing = it.find { w -> w.entryID eqI mediaWatched.entryID }
                val existingMax = existing?.maxProgress ?: -1F
                new =
                    if (existingMax > mediaWatched.maxProgress) mediaWatched.copy(maxProgress = existingMax) else mediaWatched
                it.replaceIfNotNull(existing, new!!)
            }
        }
        return storageUpdateJob to launchThreaded {
            storageUpdateJob.join()
            new?.let { new ->
                Storage.stores.queuedWatchedStore.update { changes ->
                    val current = changes ?: QueuedWatchedChanges()
                    current.toUpdate.removeAll { it.entryID eqI mediaWatched.entryID }
                    current.toRemove.removeAll { it.entryID eqI mediaWatched.entryID }
                    return@update current
                }
                if (ServerStatus.lastKnown == ServerStatus.UNKNOWN || !isLoggedIn() || !sendObject(
                        Endpoints.WATCHED_ADD,
                        new
                    )
                )
                    Storage.stores.queuedWatchedStore.addWatched(new)
            }
        }
    }

    fun addMultipleWatched(entries: List<MediaEntry>): Job {
        val now = currentUnixSeconds()
        val userID = login?.userID ?: ""
        return launchThreaded {
            if (entries.isEmpty()) return@launchThreaded
            val updated = ArrayList<MediaWatched>(entries.size)
            Storage.stores.watchedStore.updateList { watched ->
                val indexByEntryId = HashMap<String, Int>(watched.size)
                watched.forEachIndexed { index, item ->
                    val key = item.entryID.lowercase()
                    if (key !in indexByEntryId) indexByEntryId[key] = index
                }
                entries.forEach { entry ->
                    val new = MediaWatched(entry.GUID, userID, now, 0, 0F, 100F)
                    val key = entry.GUID.lowercase()
                    val existingIdx = indexByEntryId[key]
                    if (existingIdx != null) {
                        watched[existingIdx] = new
                    } else {
                        indexByEntryId[key] = watched.size
                        watched.add(new)
                    }
                    updated.add(new)
                }
            }
            val updatedIds = updated.mapTo(HashSet(updated.size)) { it.entryID.lowercase() }
            Storage.stores.queuedWatchedStore.update { changes ->
                val current = changes ?: QueuedWatchedChanges()
                current.toUpdate.removeAll { it.entryID.lowercase() in updatedIds }
                current.toRemove.removeAll { it.entryID.lowercase() in updatedIds }
                current.toUpdate.addAll(updated)
                current
            }
        }
    }

    fun removeMultipleWatched(entries: List<MediaEntry>): Job {
        return launchThreaded {
            if (entries.isEmpty()) return@launchThreaded
            val targetIds = entries.mapTo(HashSet(entries.size)) { it.GUID.lowercase() }
            val removed = ArrayList<MediaWatched>()
            Storage.stores.watchedStore.updateList { watched ->
                val iterator = watched.iterator()
                while (iterator.hasNext()) {
                    val item = iterator.next()
                    if (item.entryID.lowercase() in targetIds) {
                        removed.add(item)
                        iterator.remove()
                    }
                }
            }
            if (removed.isEmpty()) return@launchThreaded
            val removedIds = removed.mapTo(HashSet(removed.size)) { it.entryID.lowercase() }
            Storage.stores.queuedWatchedStore.update { changes ->
                val current = changes ?: QueuedWatchedChanges()
                current.toUpdate.removeAll { it.entryID.lowercase() in removedIds }
                current.toRemove.removeAll { it.entryID.lowercase() in removedIds }
                current.toRemove.addAll(removed)
                current
            }
        }
    }

    fun removeWatched(entry: MediaEntry): Pair<Job, Job> {
        var existing: MediaWatched? = null
        val storageUpdateJob = CoroutineScope(Storage.dataLoaderDispatcher).launch {
            Storage.stores.watchedStore.updateList { list ->
                existing = list.find { it.entryID eqI entry.GUID }
                existing?.let { list.remove(it) }
            }
        }
        return storageUpdateJob to launchThreaded {
            storageUpdateJob.join()
            existing?.let { existing ->
                Storage.stores.queuedWatchedStore.update { changes ->
                    val current = changes ?: QueuedWatchedChanges()
                    current.toUpdate.removeAll { it.entryID eqI entry.GUID }
                    current.toRemove.removeAll { it.entryID eqI entry.GUID }
                    return@update current
                }
                if (ServerStatus.lastKnown == ServerStatus.UNKNOWN || !isLoggedIn() || !sendObject(
                        Endpoints.WATCHED_DELETE,
                        existing
                    )
                )
                    Storage.stores.queuedWatchedStore.removeWatched(existing)
            }
        }
    }
}
