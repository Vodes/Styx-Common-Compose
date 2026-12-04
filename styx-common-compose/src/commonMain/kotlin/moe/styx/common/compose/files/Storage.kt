package moe.styx.common.compose.files

import io.github.xxfast.kstore.extensions.getOrEmpty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.http.Endpoints
import moe.styx.common.compose.http.getList
import moe.styx.common.compose.http.getObject
import moe.styx.common.compose.threads.DownloadQueue
import moe.styx.common.compose.utils.ServerStatus
import moe.styx.common.data.Changes
import moe.styx.common.data.Media
import moe.styx.common.data.MediaEntry
import moe.styx.common.extension.currentUnixSeconds
import moe.styx.common.util.SYSTEMFILES
import moe.styx.common.util.launchGlobal
import moe.styx.common.util.launchThreaded
import okio.Path.Companion.toPath
import kotlin.math.abs

/**
 * Object for all the basic data storage operations, e.g. refreshing the data from the API.
 */
object Storage {
    var refreshDataJob: Job? = null
    private val refreshDataLock = Mutex()

    /**
     * This property getter ensures presence of data in the stores.
     */
    val stores: Stores
        get() {
            if (refreshDataJob == null || refreshDataJob!!.isCompleted)
                refreshDataJob = launchGlobal {
                    if (Stores.needsRefresh()) {
                        loadDataLocked()
                    }
                }
            return Stores
        }

    val loadingProgress = MutableStateFlow("")
    val isLoaded = MutableStateFlow(false)
    val dataLoaderDispatcher = Dispatchers.IO.limitedParallelism(100, "Storage DataLoader")

    suspend fun refreshData(runPreImages: () -> Unit = {}) = coroutineScope {
        val runningRefreshJob = refreshDataJob
        if (runningRefreshJob != null && !runningRefreshJob.isCompleted) {
            runningRefreshJob.join()
            clearRefreshDataJob(runningRefreshJob)
            return@coroutineScope
        }

        val refreshJob = launch(dataLoaderDispatcher) { loadDataLocked(runPreImages) }
        refreshDataJob = refreshJob
        try {
            refreshJob.join()
        } finally {
            clearRefreshDataJob(refreshJob)
        }
    }

    private suspend fun loadDataLocked(runPreImages: () -> Unit = {}) {
        refreshDataLock.withLock {
            loadData(runPreImages)
        }
    }

    private fun clearRefreshDataJob(job: Job) {
        if (refreshDataJob == job && job.isCompleted)
            refreshDataJob = null
    }

    suspend fun loadData(runPreImages: () -> Unit = {}) = coroutineScope {
        // This is a bad workaround to avoid insane amounts of reads and requests
        if (abs(Stores.lastLoaded - currentUnixSeconds()) < 2)
            if (Stores.loadBuffer > 1)
                return@coroutineScope
            else
                Stores.loadBuffer++
        else
            Stores.loadBuffer = 0

        createDirectories()
        isLoaded.emit(false)
        loadingProgress.emit("")
        val serverOnline = ServerStatus.lastKnown == ServerStatus.ONLINE
        val lastChanges = (if (serverOnline) getObject<Changes>(Endpoints.CHANGES) else null) ?: Changes(0, 0)

        val localChange = Stores.changesStore.getOrDefault()
        val shouldUpdateMedia = lastChanges.media > localChange.media || Stores.mediaStore.getOrEmpty().isEmpty()
        val shouldUpdateEntries = lastChanges.entry > localChange.entry || Stores.entryStore.getOrEmpty().isEmpty()
        val shouldUpdateImages = shouldUpdateMedia || shouldUpdateEntries || Stores.imageStore.getOrEmpty().isEmpty()
        val shouldUpdateMediaInfo = shouldUpdateMedia || shouldUpdateEntries || Stores.mediainfoStore.getOrEmpty().isEmpty()

        if (serverOnline) {
            loadingProgress.emit("Loading media...")
            var (mediaFailed, entriesFailed) = false to false
            val jobs = mutableSetOf(
                launch(dataLoaderDispatcher) { Stores.scheduleStore.updateFromEndpoint(Endpoints.SCHEDULES) },
                launch(dataLoaderDispatcher) { Stores.categoryStore.updateFromEndpoint(Endpoints.CATEGORIES) },
                launch(dataLoaderDispatcher) { Stores.favouriteStore.updateFromEndpoint(Endpoints.FAVOURITES) },
                launch(dataLoaderDispatcher) { Stores.watchedStore.updateFromEndpoint(Endpoints.WATCHED, preferCbor = true) },
                launch(dataLoaderDispatcher) {
                    Stores.proxyServerStore.updateFromEndpoint(Endpoints.PROXY_SERVERS)
                    Endpoints.updateProxyServerCache(Stores.proxyServerStore.getOrEmpty())
                },
                launch(dataLoaderDispatcher) { Stores.mediaPreferencesStore.updateFromEndpoint(Endpoints.MEDIA_PREFS) },
            )
            if (shouldUpdateImages) {
                jobs.add(launch(dataLoaderDispatcher) { Stores.imageStore.updateFromEndpoint(Endpoints.IMAGES, preferCbor = true) })
            }
            if (shouldUpdateMediaInfo) {
                jobs.add(launch(dataLoaderDispatcher) { Stores.mediainfoStore.updateFromEndpoint(Endpoints.MEDIAINFO, preferCbor = true) })
            }
            if (shouldUpdateMedia) {
                jobs.add(
                    launch(dataLoaderDispatcher) {
                        val mediaResult = getList<Media>(Endpoints.MEDIA, preferCbor = true)
                        if (mediaResult.httpCode !in 200..203 || mediaResult.result.isFailure)
                            mediaFailed = true
                        else
                            runCatching { Stores.mediaStore.set(mediaResult.result.getOrNull()!!) }.onFailure {
                                mediaFailed = true
                            }
                    }
                )
            }
            if (shouldUpdateEntries) {
                jobs.add(
                    launch(dataLoaderDispatcher) {
                        val entryResult = getList<MediaEntry>(Endpoints.MEDIA_ENTRIES, preferCbor = true)
                        if (entryResult.httpCode !in 200..203 || entryResult.result.isFailure)
                            entriesFailed = true
                        else
                            runCatching { Stores.entryStore.set(entryResult.result.getOrNull()!!) }.onFailure {
                                entriesFailed = true
                            }
                    }
                )
            }
            jobs.joinAll()
            val current = currentUnixSeconds()
            Stores.lastLoaded = current
            Stores.changesStore.set(
                localChange.copy(
                    if (mediaFailed) 0 else (if (shouldUpdateMedia) current else localChange.media),
                    if (entriesFailed) 0 else (if (shouldUpdateEntries) current else localChange.entry)
                )
            )
            runPreImages()
            loadingProgress.emit("Updating image cache...")
            if (!Stores.mediaStore.get().isNullOrEmpty()) {
                ImageCache.checkForNewImages()
                if (!Stores.entryStore.get().isNullOrEmpty())
                    deleteFilesForDeletedEntries()
            }
        }
        isLoaded.emit(true)
    }

    private fun deleteFilesForDeletedEntries() = launchThreaded {
        if (!SYSTEMFILES.exists(DownloadQueue.downloadedDir)) return@launchThreaded
        val files = SYSTEMFILES.listRecursively(DownloadQueue.downloadedDir).toList()
        if (files.isEmpty()) return@launchThreaded
        val entryIds = stores.entryStore.getOrEmpty().mapTo(HashSet()) { it.GUID.lowercase() }
        for (file in files) {
            val nameWithoutExt = file.name.substringBeforeLast(".")
            if (nameWithoutExt.lowercase() !in entryIds)
                SYSTEMFILES.delete(file)
        }
    }

    private fun createDirectories() {
        SYSTEMFILES.createDirectories("${appConfig().appStoragePath}/store".toPath())
        SYSTEMFILES.createDirectories("${appConfig().appStoragePath}/queued".toPath())
    }
}
