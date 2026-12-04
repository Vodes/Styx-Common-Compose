package moe.styx.common.compose.files

import io.github.xxfast.kstore.extensions.getOrEmpty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.extensions.downloadFile
import moe.styx.common.compose.extensions.getFileName
import moe.styx.common.compose.extensions.getPath
import moe.styx.common.compose.extensions.isCached
import moe.styx.common.compose.extensions.isSelfHosted
import moe.styx.common.compose.http.ImageBatchFetchResult
import moe.styx.common.compose.http.fetchImageBatch
import moe.styx.common.data.Image
import moe.styx.common.util.Log
import moe.styx.common.util.SYSTEMFILES
import okio.Path
import okio.Path.Companion.toPath

object ImageCache {
    internal const val DEFAULT_INITIAL_BATCH_SIZE = 30
    internal const val IMAGE_BATCH_CHUNK_SIZE = 30

    private val defaultCacheDir: Path by lazy {
        "${appConfig().appCachePath}/images".toPath()
    }

    internal var cacheDirOverride: Path? = null

    val cacheDir: Path
        get() = cacheDirOverride ?: defaultCacheDir

    private val imageLoaderDispatcher = Dispatchers.IO.limitedParallelism(8, "Image Downloader")
    private val backgroundScope = CoroutineScope(SupervisorJob() + imageLoaderDispatcher)
    private val backgroundSyncLock = Mutex()
    internal var backgroundSyncJob: Job? = null
        private set

    private val inFlightLock = Mutex()
    private val inFlightDownloads = HashMap<String, CompletableDeferred<Boolean>>()

    private val cachedFileNames = MutableStateFlow<Set<String>?>(null)

    internal fun isFileNameCached(fileName: String): Boolean? = cachedFileNames.value?.contains(fileName.lowercase())

    internal fun markCached(fileName: String) {
        val normalized = fileName.lowercase()
        cachedFileNames.update { current -> current?.plus(normalized) }
    }

    internal fun markRemoved(fileName: String) {
        val normalized = fileName.lowercase()
        cachedFileNames.update { current -> current?.minus(normalized) }
    }

    internal fun resetCacheIndexForTest() {
        cachedFileNames.value = null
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

    internal fun writeCachedImageBytes(path: Path, bytes: ByteArray): Boolean {
        path.parent?.let { SYSTEMFILES.createDirectories(it, false) }
        val tempPath = "$path.tmp".toPath()
        try {
            SYSTEMFILES.write(tempPath) {
                write(bytes)
            }
            SYSTEMFILES.atomicMove(tempPath, path)
        } catch (ex: Throwable) {
            runCatching { SYSTEMFILES.delete(tempPath, mustExist = false) }
            throw ex
        }
        val valid = bytes.size > 100
        if (valid) {
            markCached(path.name)
        }
        return valid
    }

    internal suspend fun downloadSingleDeduplicated(
        image: Image,
        singleDownloader: suspend (Image) -> Boolean = {
            it.downloadFile()
            it.isCached()
        }
    ): Boolean {
        if (image.isCached()) return true
        val key = image.getFileName().lowercase()
        val (deferred, isOwner) = inFlightLock.withLock {
            val existing = inFlightDownloads[key]
            if (existing != null) {
                existing to false
            } else {
                val created = CompletableDeferred<Boolean>()
                inFlightDownloads[key] = created
                created to true
            }
        }
        if (!isOwner) {
            return deferred.await()
        }
        return try {
            val success = runCatching { singleDownloader(image) }
                .onFailure { Log.e { "Failed to download image: ${image.getPath().name}" } }
                .getOrDefault(false)
            deferred.complete(success)
            success
        } catch (ex: CancellationException) {
            deferred.cancel(ex)
            throw ex
        } catch (ex: Throwable) {
            deferred.complete(false)
            false
        } finally {
            inFlightLock.withLock {
                if (inFlightDownloads[key] === deferred) {
                    inFlightDownloads.remove(key)
                }
            }
        }
    }

    suspend fun checkForNewImages(initialBatchSize: Int = DEFAULT_INITIAL_BATCH_SIZE) {
        val images = Stores.imageStore.getOrEmpty()
        syncImages(images = images, initialBatchSize = initialBatchSize)
    }

    internal suspend fun syncImages(
        images: List<Image>,
        initialBatchSize: Int = DEFAULT_INITIAL_BATCH_SIZE,
        batchFetcher: suspend (List<String>) -> ImageBatchFetchResult = ::fetchImageBatch,
        singleDownloader: suspend (Image) -> Boolean = {
            it.downloadFile()
            it.isCached()
        }
    ) {
        val (remaining, batchSupported) = withContext(imageLoaderDispatcher) {
            SYSTEMFILES.createDirectories(cacheDir, false)
            refreshCacheIndex()
            val missingImages = images.filterNot { it.isCached() }
            if (missingImages.isEmpty()) {
                return@withContext emptyList<Image>() to true
            }
            val initialBatch = missingImages.take(initialBatchSize.coerceAtLeast(0))
            val rest = missingImages.drop(initialBatch.size)
            var supported = true
            for (chunk in initialBatch.chunked(IMAGE_BATCH_CHUNK_SIZE)) {
                supported = downloadImagesChunk(chunk, supported, batchFetcher, singleDownloader)
            }
            rest to supported
        }

        if (remaining.isEmpty()) {
            deleteUnusedImages(images)
            return
        }

        scheduleBackgroundSync(remaining, images, batchSupported, batchFetcher, singleDownloader)
    }

    private suspend fun scheduleBackgroundSync(
        remaining: List<Image>,
        allImages: List<Image>,
        initialBatchSupported: Boolean,
        batchFetcher: suspend (List<String>) -> ImageBatchFetchResult,
        singleDownloader: suspend (Image) -> Boolean
    ) {
        backgroundSyncLock.withLock {
            backgroundSyncJob?.cancel()
            backgroundSyncJob = backgroundScope.launch {
                var supported = initialBatchSupported
                for (chunk in remaining.chunked(IMAGE_BATCH_CHUNK_SIZE)) {
                    ensureActive()
                    supported = downloadImagesChunk(chunk, supported, batchFetcher, singleDownloader)
                }
                deleteUnusedImages(allImages)
            }
        }
    }

    internal suspend fun awaitBackgroundSync() {
        backgroundSyncJob?.join()
    }

    internal suspend fun cancelBackgroundSync() {
        backgroundSyncLock.withLock {
            backgroundSyncJob?.cancelAndJoin()
            backgroundSyncJob = null
        }
    }

    private suspend fun downloadImagesChunk(
        chunk: List<Image>,
        allowBatchEndpoint: Boolean,
        batchFetcher: suspend (List<String>) -> ImageBatchFetchResult,
        singleDownloader: suspend (Image) -> Boolean
    ): Boolean {
        val pending = chunk.filterNot { it.isCached() }
        if (pending.isEmpty()) return allowBatchEndpoint

        val (selfHosted, externalOnly) = pending.partition { it.isSelfHosted() }
        var batchSupported = allowBatchEndpoint
        val fallbackImages = ArrayList<Image>(externalOnly.size)

        if (batchSupported && selfHosted.isNotEmpty()) {
            val byFileName = selfHosted.associateBy { it.getFileName().lowercase() }
            when (val result = batchFetcher(selfHosted.map { it.getFileName() })) {
                is ImageBatchFetchResult.Success -> {
                    val savedKeys = HashSet<String>(result.files.size)
                    for ((fileName, bytes) in result.files) {
                        val key = fileName.lowercase()
                        val image = byFileName[key] ?: continue
                        runCatching {
                            if (writeCachedImageBytes(image.getPath(), bytes)) {
                                savedKeys.add(key)
                            }
                        }.onFailure {
                            Log.e { "Failed to write batched image: ${image.getPath().name}" }
                        }
                    }
                    for (image in selfHosted) {
                        if (image.getFileName().lowercase() !in savedKeys && !image.isCached()) {
                            fallbackImages.add(image)
                        }
                    }
                }

                ImageBatchFetchResult.Unsupported -> {
                    batchSupported = false
                    fallbackImages.addAll(selfHosted)
                }

                ImageBatchFetchResult.Failed -> {
                    fallbackImages.addAll(selfHosted)
                }
            }
        } else {
            fallbackImages.addAll(selfHosted)
        }

        fallbackImages.addAll(externalOnly)
        if (fallbackImages.isNotEmpty()) {
            coroutineScope {
                val semaphore = Semaphore(5)
                fallbackImages.map { image ->
                    launch(imageLoaderDispatcher) {
                        semaphore.withPermit {
                            downloadSingleDeduplicated(image, singleDownloader)
                        }
                    }
                }.joinAll()
            }
        }
        return batchSupported
    }

    private suspend fun deleteUnusedImages(images: List<Image>) = withContext(Dispatchers.IO) {
        val files = SYSTEMFILES.listOrNull(cacheDir) ?: emptyList()
        if (files.isEmpty()) return@withContext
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
