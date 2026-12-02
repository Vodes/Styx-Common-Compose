package moe.styx.common.compose.viewmodels

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russhwolf.settings.get
import io.github.xxfast.kstore.extensions.getOrEmpty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.components.tracking.anilist.AlUser
import moe.styx.common.compose.files.ImageCache
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.files.Stores
import moe.styx.common.compose.http.Endpoints
import moe.styx.common.compose.http.MalApiClient
import moe.styx.common.compose.http.checkLogin
import moe.styx.common.compose.http.login
import moe.styx.common.compose.navigation.ScreenModel
import moe.styx.common.compose.navigation.screenModelScope
import moe.styx.common.compose.settings
import moe.styx.common.compose.utils.ServerStatus
import moe.styx.common.data.*
import moe.styx.common.extension.currentUnixSeconds
import moe.styx.common.util.Log
import moe.styx.libs.mal.ext.fetching.fetchCurrentUser
import moe.styx.libs.mal.types.MALUser
import pw.vodes.anilistkmp.AnilistApiClient
import pw.vodes.anilistkmp.ext.fetchViewer
import kotlin.time.DurationUnit
import kotlin.time.toDuration

class MainDataViewModel : ScreenModel {
    private val _storageFlow = MutableStateFlow(MainDataViewModelStorage())
    val storageFlow: StateFlow<MainDataViewModelStorage> = _storageFlow.asStateFlow()
    private var storageRevision = 0L

    val loadingStateFlow = Storage.loadingProgress.stateIn(screenModelScope, SharingStarted.WhileSubscribed(2000), "")
    private val _isLoadingStateFlow = MutableStateFlow(false)
    val isLoadingStateFlow = _isLoadingStateFlow.combine(Storage.isLoaded.asStateFlow()) { a, b -> a || !b }
        .stateIn(screenModelScope, SharingStarted.WhileSubscribed(2000), false)

    var anilistApiClient by mutableStateOf<AnilistApiClient?>(null)
        private set
    var anilistUser by mutableStateOf<AlUser?>(null)
        private set

    var malApiClient by mutableStateOf<MalApiClient?>(null)
        private set
    var malUser by mutableStateOf<MALUser?>(null)
        private set

    init {
        Log.d { "Initializing MainDataViewModel" }
        startUpdateLoop()
    }

    private var checkTimeout = 0

    private fun startUpdateLoop() = screenModelScope.launch {
        _isLoadingStateFlow.emit(true)
        emitCachedStorageSnapshot()
        while ((ServerStatus.continueChecking || login == null) && isActive) {
            delay(2000)
            checkTimeout++
            if (ServerStatus.lastKnown in arrayOf(ServerStatus.UNKNOWN, ServerStatus.ERROR) && checkTimeout >= 4) {
                _isLoadingStateFlow.emit(false)
                this.cancel()
            }
        }
        ensureActive()
        updateData(forceUpdate = true, updateStores = true).join()
        _isLoadingStateFlow.emit(false)

        delay(20000)
        while (isActive) {
            delay(5.toDuration(DurationUnit.MINUTES))
            ensureActive()
            Log.d("MainDataViewModel") { "Running automatic data refresh." }
            _isLoadingStateFlow.emit(true)
            updateData(updateStores = true).join()
            _isLoadingStateFlow.emit(false)
        }
    }

    private suspend fun emitCachedStorageSnapshot() {
        Log.d { "Loading cached storage snapshot..." }
        val nextRevision = ++storageRevision
        _storageFlow.emit(withContext(Dispatchers.IO) { getUpdatedStorage(revision = nextRevision) })
    }

    fun updateData(forceUpdate: Boolean = false, updateStores: Boolean = false) = screenModelScope.launch {
        if (updateStores) {
            launch { runAnilistCheck() }
            launch { runMALCheck() }
            Log.d { "Updating storage with stores..." }
            Storage.refreshData()
        } else
            Log.d { "Updating storage without stores..." }
        val previous = _storageFlow.value
        val nextRevision = if (forceUpdate) ++storageRevision else previous.revision
        val nextStorage = withContext(Dispatchers.IO) {
            if (forceUpdate) getUpdatedStorage(revision = nextRevision)
            else getUpdatedStorage(previous.updated, nextRevision)
        }
        _storageFlow.emit(nextStorage)
    }

    private suspend fun getUpdatedStorage(unixSeconds: Long? = null, revision: Long = 0L): MainDataViewModelStorage = coroutineScope {
        val mediaDeferred = async { Stores.mediaStore.getOrEmpty() }
        val entryDeferred = async { Stores.entryStore.getOrEmpty() }
        val imageDeferred = async { Stores.imageStore.getOrEmpty() }
        val categoryDeferred = async { Stores.categoryStore.getOrEmpty() }
        val favouriteDeferred = async { Stores.favouriteStore.getOrEmpty() }
        val watchedDeferred = async { Stores.watchedStore.getOrEmpty() }
        val scheduleDeferred = async { Stores.scheduleStore.getOrEmpty() }
        val proxyDeferred = async { Stores.proxyServerStore.getOrEmpty() }
        val prefsDeferred = async { Stores.mediaPreferencesStore.getOrEmpty() }
        val imageIndexJob = launch { ImageCache.ensureCacheIndexLoaded() }

        val proxyServers = proxyDeferred.await()
        Endpoints.updateProxyServerCache(proxyServers)
        imageIndexJob.join()

        MainDataViewModelStorage(
            mediaDeferred.await(),
            entryDeferred.await(),
            imageDeferred.await(),
            categoryDeferred.await(),
            favouriteDeferred.await(),
            watchedDeferred.await(),
            scheduleDeferred.await(),
            proxyServers,
            prefsDeferred.await(),
            unixSeconds ?: currentUnixSeconds(),
            revision
        )
    }

    fun getMediaStorageForEntryID(entryID: String, storage: MainDataViewModelStorage): Pair<MediaEntry, MediaStorage> {
        val entry = storage.entryById[entryID.lowercase()]!!
        return entry to getMediaStorageForID(entry.mediaID, storage)
    }

    fun getMediaStorageForID(id: String, storage: MainDataViewModelStorage): MediaStorage {
        Log.d { "Fetching metadata for: $id" }
        val media = storage.mediaById[id.lowercase()]!!
        val prequel = media.prequel?.takeIf { it.isNotBlank() }?.let { storage.mediaById[it.lowercase()] }
        val sequel = media.sequel?.takeIf { it.isNotBlank() }?.let { storage.mediaById[it.lowercase()] }
        val mediaKey = media.GUID.lowercase()
        val filtered = storage.entriesByMediaId[mediaKey].orEmpty()
        val prefs = storage.preferencesByMediaId[mediaKey]
        val sortAsc = prefs?.mediaPreferences?.sortEpisodesAscendingly ?: settings["episode-asc", false]
        val entries = if (sortAsc) filtered.sortedBy {
            it.entryNumber.toDoubleOrNull() ?: 0.0
        } else filtered.sortedByDescending { it.entryNumber.toDoubleOrNull() ?: 0.0 }
        return MediaStorage(
            media,
            media.thumbID?.let { storage.imageById[it.lowercase()] },
            prequel,
            prequel?.thumbID?.let { storage.imageById[it.lowercase()] },
            sequel,
            sequel?.thumbID?.let { storage.imageById[it.lowercase()] },
            entries,
            prefs?.mediaPreferences
        )
    }

    fun reauthorizeStyx() = screenModelScope.launch {
        val token = if (!appConfig().debugToken.isNullOrBlank()) {
            appConfig().debugToken!!
        } else {
            settings["refreshToken", ""]
        }
        val attempt = checkLogin(token)
        if (attempt != null) {
            login = attempt
            runAnilistCheck()
            runMALCheck()
        }
    }

    internal suspend fun runAnilistCheck() {
        if (login != null && ServerStatus.lastKnown != ServerStatus.UNKNOWN) {
            if (login?.anilistData == null) {
                anilistApiClient = AnilistApiClient().also { publicAnilistApiClient = it }
                anilistUser = null
                publicAnilistUser = null
                return
            } else if (anilistUser == null) {
                Log.d { "Logging in to AniList..." }
                anilistApiClient = AnilistApiClient(login!!.anilistData!!.accessToken).also { publicAnilistApiClient = it }
                val viewerResp = anilistApiClient!!.fetchViewer()
                if (viewerResp.data == null) {
                    Log.e(exception = viewerResp.exception) { "Could not login to AniList user!" }
                } else {
                    anilistUser = viewerResp.data.also { publicAnilistUser = it }
                    Log.d { "Logged in to AniList as: ${anilistUser!!.name} (${anilistUser!!.id})" }
                }
            }
        }
    }

    internal suspend fun runMALCheck() {
        if (login != null && ServerStatus.lastKnown != ServerStatus.UNKNOWN) {
            if (login?.malData == null) {
                malApiClient = null
                publicMalApiClient = null
                malUser = null
                publicMalUser = null
                return
            } else if (malUser == null) {
                Log.d { "Logging in to MyAnimeList..." }
                malApiClient = MalApiClient(login!!.malData!!).also { publicMalApiClient = it }
                val userResp = malApiClient!!.fetchCurrentUser()
                if (!userResp.isSuccess || userResp.data == null) {
                    return
                }
                malUser = userResp.data!!.also { publicMalUser = it }
                Log.d { "Logged in to MyAnimeList as: ${malUser!!.name} (${malUser!!.id})" }
            }
        }
    }

    companion object {
        var publicAnilistApiClient: AnilistApiClient? = null
        var publicAnilistUser: AlUser? = null

        var publicMalApiClient: MalApiClient? = null
        var publicMalUser: MALUser? = null
    }
}

data class MediaStorage(
    val media: Media,
    val image: Image?,
    val prequel: Media?,
    val prequelImage: Image?,
    val sequel: Media?,
    val sequelImage: Image?,
    val entries: List<MediaEntry>,
    val preferences: MediaPreferences?,
) {
    fun hasPrequel(): Boolean = prequel != null && prequelImage != null
    fun hasSequel(): Boolean = sequel != null && sequelImage != null
}

data class MainDataViewModelStorage(
    val mediaList: List<Media> = emptyList(),
    val entryList: List<MediaEntry> = emptyList(),
    val imageList: List<Image> = emptyList(),
    val categoryList: List<Category> = emptyList(),
    val favouritesList: List<Favourite> = emptyList(),
    val watchedList: List<MediaWatched> = emptyList(),
    val scheduleList: List<MediaSchedule> = emptyList(),
    val proxyServerList: List<ProxyServer> = emptyList(),
    val userMediaPreferences: List<UserMediaPreferences> = emptyList(),
    val updated: Long = 0L,
    val revision: Long = 0L
) {
    val mediaById: Map<String, Media> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        mediaList.associateFirstBy { it.GUID.lowercase() }
    }
    val entryById: Map<String, MediaEntry> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        entryList.associateFirstBy { it.GUID.lowercase() }
    }
    val entriesByMediaId: Map<String, List<MediaEntry>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        entryList.groupBy { it.mediaID.lowercase() }
    }
    val imageById: Map<String, Image> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        imageList.associateFirstBy { it.GUID.lowercase() }
    }
    val categoryById: Map<String, Category> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        categoryList.associateFirstBy { it.GUID.lowercase() }
    }
    val favouriteByMediaId: Map<String, Favourite> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        favouritesList.associateFirstBy { it.mediaID.lowercase() }
    }
    val watchedByEntryId: Map<String, MediaWatched> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        watchedList.associateFirstBy { it.entryID.lowercase() }
    }
    val preferencesByMediaId: Map<String, UserMediaPreferences> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        userMediaPreferences.associateFirstBy { it.mediaID.lowercase() }
    }
    val unseenCountByMediaId: Map<String, Int> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        entriesByMediaId.mapValues { (_, entries) ->
            entries.count { entry ->
                val watched = watchedByEntryId[entry.GUID.lowercase()]
                watched == null || watched.maxProgress < 85F
            }
        }
    }

    override fun hashCode() =
        (
            updated + revision + mediaList.size + entryList.size + imageList.size + categoryList.size + favouritesList.size + watchedList.size +
                scheduleList.size +
                proxyServerList.size +
                userMediaPreferences.size
            ).hashCode()

    override fun equals(other: Any?): Boolean {
        if (other !is MainDataViewModelStorage)
            return super.equals(other)
        return updated == other.updated &&
            revision == other.revision &&
            mediaList.size == other.mediaList.size &&
            entryList.size == other.entryList.size &&
            imageList.size == other.imageList.size &&
            watchedList.size == other.watchedList.size &&
            favouritesList.size == other.favouritesList.size &&
            categoryList.size == other.categoryList.size &&
            scheduleList.size == other.scheduleList.size &&
            proxyServerList.size == other.proxyServerList.size &&
            userMediaPreferences.size == other.userMediaPreferences.size
    }
}

private inline fun <T> List<T>.associateFirstBy(keySelector: (T) -> String): Map<String, T> {
    val map = LinkedHashMap<String, T>(size)
    for (item in this) {
        val key = keySelector(item)
        if (key !in map) {
            map[key] = item
        }
    }
    return map
}
