package moe.styx.common.compose.files

import io.github.xxfast.kstore.extensions.getOrEmpty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.extensions.downloadFile
import moe.styx.common.compose.extensions.getPath
import moe.styx.common.compose.extensions.isCached
import moe.styx.common.util.Log
import moe.styx.common.util.SYSTEMFILES
import okio.Path
import okio.Path.Companion.toPath

object ImageCache {
    val cacheDir: Path by lazy {
        "${appConfig().appCachePath}/images".toPath()
    }

    private val imageLoaderDispatcher = Dispatchers.IO.limitedParallelism(8, "Image Downloader")
    private val cachedFileNames = MutableStateFlow<Set<String>?>(null)

    internal fun isFileNameCached(fileName: String): Boolean? {
        return cachedFileNames.value?.contains(fileName.lowercase())
    }

    internal fun markCached(fileName: String) {
        val normalized = fileName.lowercase()
        cachedFileNames.update { current -> current?.plus(normalized) }
    }

    internal fun markRemoved(fileName: String) {
        val normalized = fileName.lowercase()
        cachedFileNames.update { current -> current?.minus(normalized) }
    }

    internal suspend fun ensureCacheIndexLoaded() {
        if (cachedFileNames.value == null) {
            refreshCacheIndex()
        }
    }

    internal suspend fun refreshCacheIndex() = withContext(Dispatchers.IO) {
        val files = SYSTEMFILES.listOrNull(cacheDir).orEmpty()
        val valid = HashSet<String>(files.size)
        for (file in files) {
            if ((SYSTEMFILES.metadataOrNull(file)?.size ?: 0L) > 100L) {
                valid.add(file.name.lowercase())
            }
        }
        cachedFileNames.value = valid
    }

    suspend fun checkForNewImages() = coroutineScope {
        withContext(imageLoaderDispatcher) {
            SYSTEMFILES.createDirectories(cacheDir, false)
            refreshCacheIndex()
            val images = Stores.imageStore.getOrEmpty()
            val semaphore = Semaphore(5)
            images.mapNotNull { image ->
                if (image.isCached()) {
                    null
                } else {
                    launch(imageLoaderDispatcher) {
                        semaphore.withPermit {
                            runCatching {
                                image.downloadFile()
                            }.onFailure {
                                Log.e { "Failed to download image: ${image.getPath().name}" }
                            }
                        }
                    }
                }
            }.joinAll()
        }
        deleteUnusedImages()
    }

    private suspend fun deleteUnusedImages() = withContext(Dispatchers.IO) {
        val files = SYSTEMFILES.listOrNull(cacheDir) ?: emptyList()
        if (files.isEmpty()) return@withContext
        val images = Stores.imageStore.getOrEmpty()
        val validNames = images.mapTo(HashSet(images.size)) { it.getPath().name.lowercase() }
        for (file in files) {
            if (file.name.lowercase() !in validNames) {
                runCatching {
                    SYSTEMFILES.delete(file)
                    markRemoved(file.name)
                    Log.i { "Deleted unused image: ${file.name}" }
                }.onFailure {
                    Log.e { "Failed to delete unused image: ${file.name}" }
                }
            }
        }
    }
}