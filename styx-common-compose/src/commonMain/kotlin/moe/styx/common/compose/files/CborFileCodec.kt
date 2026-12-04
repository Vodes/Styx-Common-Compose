package moe.styx.common.compose.files

import io.github.xxfast.kstore.Codec
import io.github.xxfast.kstore.KStore
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlinx.io.readString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import moe.styx.common.cbor
import moe.styx.common.json
import moe.styx.common.util.Log

@OptIn(ExperimentalSerializationApi::class)
class CborFileCodec<T : @Serializable Any>(
    private val file: Path,
    private val serializer: KSerializer<T>,
    private val format: Cbor = cbor,
    private val legacyJsonFile: Path? = null,
    private val legacyJson: Json = json,
) : Codec<T> {
    private val tempFile = Path("$file.tmp")

    override suspend fun decode(): T? {
        if (SystemFileSystem.exists(file)) {
            val bytes = SystemFileSystem.source(file).buffered().use { it.readByteArray() }
            if (bytes.isEmpty()) return null
            return format.decodeFromByteArray(serializer, bytes)
        }
        return migrateLegacyJsonIfPresent()
    }

    override suspend fun encode(value: T?) {
        if (value == null) {
            if (SystemFileSystem.exists(file)) {
                SystemFileSystem.delete(file, mustExist = false)
            }
            return
        }
        file.parent?.let { parent ->
            if (!SystemFileSystem.exists(parent)) {
                SystemFileSystem.createDirectories(parent)
            }
        }
        val bytes = format.encodeToByteArray(serializer, value)
        SystemFileSystem.sink(tempFile).buffered().use { sink ->
            sink.write(bytes)
            sink.flush()
        }
        SystemFileSystem.atomicMove(tempFile, file)
        deleteLegacyJsonBestEffort()
    }

    private suspend fun migrateLegacyJsonIfPresent(): T? {
        val legacy = legacyJsonFile ?: return null
        if (!SystemFileSystem.exists(legacy)) return null
        return runCatching {
            val content = SystemFileSystem.source(legacy).buffered().use { it.readString() }
            if (content.isBlank()) {
                deleteLegacyJsonBestEffort()
                return null
            }
            val decoded = legacyJson.decodeFromString(serializer, content)
            encode(decoded)
            decoded
        }.onFailure {
            Log.e("CborFileCodec", it) { "Failed to migrate legacy JSON store $legacy to $file" }
        }.getOrNull()
    }

    private fun deleteLegacyJsonBestEffort() {
        val legacy = legacyJsonFile ?: return
        runCatching {
            if (SystemFileSystem.exists(legacy)) {
                SystemFileSystem.delete(legacy, mustExist = false)
            }
        }
    }
}

@OptIn(ExperimentalSerializationApi::class)
inline fun <reified T : @Serializable Any> cborListStoreOf(
    file: Path,
    legacyJsonFile: Path? = null,
    default: List<T> = emptyList(),
    enableCache: Boolean = true,
): KStore<List<T>> = KStore(
    default = default,
    enableCache = enableCache,
    codec = CborFileCodec(
        file = file,
        serializer = serializer(),
        format = cbor,
        legacyJsonFile = legacyJsonFile,
    )
)
