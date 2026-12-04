package moe.styx.common.compose.files

import io.github.xxfast.kstore.extensions.getOrEmpty
import kotlinx.coroutines.runBlocking
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import moe.styx.common.data.Image
import moe.styx.common.data.Media
import moe.styx.common.data.MediaEntry
import moe.styx.common.data.MediaInfo
import moe.styx.common.data.MediaWatched
import moe.styx.common.json
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CborFileCodecTest {

    @Test
    fun roundTripsHeavyStoreTypesInCbor() = runBlocking {
        val tempDir = Files.createTempDirectory("styx-cbor-codec-test").toFile()
        try {
            val media = listOf(
                Media(
                    GUID = "m-1",
                    name = "Frieren",
                    nameJP = "葬送のフリーレン",
                    nameEN = "Frieren: Beyond Journey's End",
                    synopsisEN = "Synopsis EN",
                    synopsisDE = "Synopsis DE",
                    thumbID = "img-1",
                    isSeries = 1,
                    added = 1_700_000_000L
                )
            )
            val entries = listOf(
                MediaEntry(
                    GUID = "e-1",
                    mediaID = "m-1",
                    timestamp = 1_700_000_100L,
                    entryNumber = "1",
                    nameEN = "The Journey's End",
                    nameDE = null,
                    synopsisEN = null,
                    synopsisDE = null,
                    thumbID = null,
                    filePath = "/anime/frieren/01.mkv",
                    fileSize = 1_000_000L,
                    originalName = "frieren-01.mkv"
                )
            )
            val infos = listOf(MediaInfo("e-1", "HEVC", 10, "1920x1080", 1, 0, 1))
            val images = listOf(Image("img-1", hasWEBP = 1, hasPNG = 0, hasJPG = 1))
            val watched = listOf(MediaWatched("e-1", "u-1", 1_700_000_500L, 1200L, 80f, 95f))

            val mediaPath = Path("${tempDir.absolutePath}/media.cbor")
            val entryPath = Path("${tempDir.absolutePath}/entries.cbor")
            val infoPath = Path("${tempDir.absolutePath}/mediainfo.cbor")
            val imagePath = Path("${tempDir.absolutePath}/images.cbor")
            val watchedPath = Path("${tempDir.absolutePath}/watched.cbor")

            cborListStoreOf<Media>(mediaPath).set(media)
            cborListStoreOf<MediaEntry>(entryPath).set(entries)
            cborListStoreOf<MediaInfo>(infoPath).set(infos)
            cborListStoreOf<Image>(imagePath).set(images)
            cborListStoreOf<MediaWatched>(watchedPath).set(watched)

            assertEquals(media, cborListStoreOf<Media>(mediaPath, enableCache = false).getOrEmpty())
            assertEquals(entries, cborListStoreOf<MediaEntry>(entryPath, enableCache = false).getOrEmpty())
            assertEquals(infos, cborListStoreOf<MediaInfo>(infoPath, enableCache = false).getOrEmpty())
            assertEquals(images, cborListStoreOf<Image>(imagePath, enableCache = false).getOrEmpty())
            assertEquals(watched, cborListStoreOf<MediaWatched>(watchedPath, enableCache = false).getOrEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun migratesLegacyJsonToCborAndDeletesJsonFile() = runBlocking {
        val tempDir = Files.createTempDirectory("styx-cbor-migrate-test").toFile()
        try {
            val legacyJsonPath = Path("${tempDir.absolutePath}/images.json")
            val cborPath = Path("${tempDir.absolutePath}/images.cbor")
            val expected = listOf(
                Image("img-a", hasWEBP = 1),
                Image("img-b", hasJPG = 1)
            )
            SystemFileSystem.sink(legacyJsonPath).buffered().use {
                it.writeString(json.encodeToString(expected))
            }

            val store = cborListStoreOf<Image>(cborPath, legacyJsonFile = legacyJsonPath, enableCache = false)
            assertEquals(expected, store.getOrEmpty())
            assertTrue(SystemFileSystem.exists(cborPath))
            assertFalse(SystemFileSystem.exists(legacyJsonPath))

            // Second cold read reads directly from CBOR
            val coldStore = cborListStoreOf<Image>(cborPath, legacyJsonFile = legacyJsonPath, enableCache = false)
            assertEquals(expected, coldStore.getOrEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun corruptLegacyJsonDoesNotCrashDecode() = runBlocking {
        val tempDir = Files.createTempDirectory("styx-cbor-corrupt-test").toFile()
        try {
            val legacyJsonPath = Path("${tempDir.absolutePath}/media.json")
            val cborPath = Path("${tempDir.absolutePath}/media.cbor")
            SystemFileSystem.sink(legacyJsonPath).buffered().use {
                it.writeString("{not-valid-json")
            }

            val store = cborListStoreOf<Media>(cborPath, legacyJsonFile = legacyJsonPath, enableCache = false)
            assertEquals(emptyList(), store.getOrEmpty())
            assertFalse(SystemFileSystem.exists(cborPath))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
