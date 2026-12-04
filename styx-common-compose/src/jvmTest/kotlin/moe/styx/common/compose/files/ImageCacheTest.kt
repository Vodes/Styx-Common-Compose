package moe.styx.common.compose.files

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import moe.styx.common.compose.extensions.getFileName
import moe.styx.common.compose.extensions.getPath
import moe.styx.common.compose.extensions.isCached
import moe.styx.common.compose.http.ImageBatchFetchResult
import moe.styx.common.data.Image
import moe.styx.common.util.SYSTEMFILES
import okio.Path.Companion.toPath
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageCacheTest {

    private fun sampleBytes(seed: Int): ByteArray = ByteArray(256) { ((it + seed) % 251).toByte() }

    @Test
    fun syncImagesAwaitsInitialBatchAndCachesRemainingInBackground() = runBlocking {
        val tempDir = Files.createTempDirectory("styx-image-cache-split").toFile()
        val cachePath = tempDir.absolutePath.toPath()
        val staleFile = cachePath / "stale-unused.webp"
        SYSTEMFILES.write(staleFile) { write(sampleBytes(99)) }

        ImageCache.cacheDirOverride = cachePath
        ImageCache.resetCacheIndexForTest()

        try {
            val images = List(45) { idx -> Image(GUID = "img-$idx", hasWEBP = 1) }
            val batchCalls = mutableListOf<List<String>>()
            val backgroundGate = CompletableDeferred<Unit>()

            ImageCache.syncImages(
                images = images,
                initialBatchSize = 30,
                batchFetcher = { requested ->
                    synchronized(batchCalls) { batchCalls.add(requested) }
                    if (synchronized(batchCalls) { batchCalls.size } > 1) {
                        backgroundGate.await()
                    }
                    ImageBatchFetchResult.Success(requested.associateWith { sampleBytes(it.hashCode()) })
                },
                singleDownloader = { false }
            )

            // Initial 30 must already be cached when syncImages returns
            assertEquals(1, synchronized(batchCalls) { batchCalls.size })
            assertEquals(30, synchronized(batchCalls) { batchCalls.first().size })
            for (idx in 0 until 30) {
                assertTrue(images[idx].isCached(), "Image $idx should be cached in initial batch")
            }
            assertFalse(images[30].isCached(), "Image 30 should still be waiting in background")

            // Release background sync and wait for completion
            backgroundGate.complete(Unit)
            ImageCache.awaitBackgroundSync()

            assertEquals(2, synchronized(batchCalls) { batchCalls.size })
            assertEquals(15, synchronized(batchCalls) { batchCalls[1].size })
            for (idx in 0 until 45) {
                assertTrue(images[idx].isCached(), "Image $idx should be cached after background sync")
            }
            assertFalse(SYSTEMFILES.exists(staleFile), "Unused image should be deleted after sync completes")
        } finally {
            ImageCache.cancelBackgroundSync()
            ImageCache.cacheDirOverride = null
            ImageCache.resetCacheIndexForTest()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun syncImagesFallsBackWhenBatchEndpointUnsupportedOrPartial() = runBlocking {
        val tempDir = Files.createTempDirectory("styx-image-cache-fallback").toFile()
        ImageCache.cacheDirOverride = tempDir.absolutePath.toPath()
        ImageCache.resetCacheIndexForTest()

        try {
            val images = listOf(
                Image(GUID = "self-1", hasWEBP = 1),
                Image(GUID = "self-2", hasJPG = 1),
                Image(GUID = "ext-1", hasWEBP = 0, hasJPG = 0, hasPNG = 0, externalURL = "https://example.com/ext-1.png")
            )
            val batchAttempts = AtomicInteger(0)
            val singleCalls = mutableListOf<String>()

            ImageCache.syncImages(
                images = images,
                initialBatchSize = 1,
                batchFetcher = {
                    batchAttempts.incrementAndGet()
                    ImageBatchFetchResult.Unsupported
                },
                singleDownloader = { image ->
                    synchronized(singleCalls) { singleCalls.add(image.getFileName()) }
                    ImageCache.writeCachedImageBytes(image.getPath(), sampleBytes(image.GUID.hashCode()))
                }
            )
            ImageCache.awaitBackgroundSync()

            // Unsupported disables further batch requests in the same sync
            assertEquals(1, batchAttempts.get())
            assertEquals(setOf("self-1.webp", "self-2.jpg", "ext-1.png"), synchronized(singleCalls) { singleCalls.toSet() })
            images.forEach { assertTrue(it.isCached()) }
        } finally {
            ImageCache.cancelBackgroundSync()
            ImageCache.cacheDirOverride = null
            ImageCache.resetCacheIndexForTest()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun downloadSingleDeduplicatedSharesInFlightDownload() = runBlocking {
        val tempDir = Files.createTempDirectory("styx-image-cache-dedup").toFile()
        ImageCache.cacheDirOverride = tempDir.absolutePath.toPath()
        ImageCache.resetCacheIndexForTest()

        try {
            val image = Image(GUID = "shared-1", hasWEBP = 1)
            val downloadCount = AtomicInteger(0)
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()

            val jobs = List(5) {
                async(Dispatchers.IO) {
                    ImageCache.downloadSingleDeduplicated(image) { target ->
                        downloadCount.incrementAndGet()
                        started.complete(Unit)
                        finish.await()
                        ImageCache.writeCachedImageBytes(target.getPath(), sampleBytes(7))
                    }
                }
            }

            started.await()
            finish.complete(Unit)
            val results = jobs.awaitAll()

            assertEquals(1, downloadCount.get(), "Concurrent requests for the same image should download only once")
            assertTrue(results.all { it })
            assertTrue(image.isCached())
        } finally {
            ImageCache.cancelBackgroundSync()
            ImageCache.cacheDirOverride = null
            ImageCache.resetCacheIndexForTest()
            tempDir.deleteRecursively()
        }
    }
}
