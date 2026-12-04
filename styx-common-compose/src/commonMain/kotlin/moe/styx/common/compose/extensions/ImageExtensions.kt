package moe.styx.common.compose.extensions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import io.kamel.core.DataSource
import io.kamel.core.Resource
import io.kamel.core.config.KamelConfig
import io.kamel.core.config.ResourceConfig
import io.kamel.core.config.httpUrlFetcher
import io.kamel.core.config.takeFrom
import io.kamel.core.fetcher.Fetcher
import io.kamel.image.asyncPainterResource
import io.kamel.image.config.Default
import io.kamel.image.config.LocalKamelConfig
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.readByteArray
import moe.styx.common.Platform
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.files.ImageCache
import moe.styx.common.data.Image
import moe.styx.common.extension.toBoolean
import moe.styx.common.http.httpClient
import moe.styx.common.util.SYSTEMFILES
import okio.Path
import kotlin.reflect.KClass

private object StyxImageFetcher : Fetcher<Image> {
    override val inputDataKClass: KClass<Image> = Image::class
    override val source: DataSource = DataSource.Disk
    override val Image.isSupported: Boolean
        get() = GUID.isNotBlank()

    override fun fetch(data: Image, resourceConfig: ResourceConfig): Flow<Resource<ByteReadChannel>> = flow {
        if (!data.isCached()) {
            ImageCache.downloadSingleDeduplicated(data)
        }
        val path = data.getPath()
        if (SYSTEMFILES.exists(path)) {
            val bytes = SYSTEMFILES.read(path) { readByteArray() }
            emit(Resource.Success(ByteReadChannel(bytes), DataSource.Disk))
        } else {
            emit(Resource.Failure(IllegalStateException("Image ${data.GUID} could not be fetched.")))
        }
    }
}

val kamelConfig by lazy {
    KamelConfig {
        takeFrom(KamelConfig.Default)
        imageBitmapCacheSize = if (Platform.current == Platform.JVM) 400 else 150
        svgCacheSize = if (Platform.current == Platform.JVM) 100 else 75
        imageVectorCacheSize = if (Platform.current == Platform.JVM) 275 else 150
        fetcher(StyxImageFetcher)
        httpUrlFetcher(httpClient)
    }
}

internal fun Image.isSelfHosted(): Boolean =
    hasWEBP?.toBoolean() == true || hasJPG?.toBoolean() == true || hasPNG?.toBoolean() == true

/**
 * Extension to get the remote URL for the image.
 */
fun Image.getURL(): String {
    return if (hasWEBP?.toBoolean() == true) {
        "${appConfig().imageBaseURL}/$GUID.webp"
    } else if (hasJPG?.toBoolean() == true) {
        "${appConfig().imageBaseURL}/$GUID.jpg"
    } else if (hasPNG?.toBoolean() == true) {
        "${appConfig().imageBaseURL}/$GUID.png"
    } else {
        return externalURL as String
    }
}

internal fun Image.getFileName(): String = if (hasWEBP?.toBoolean() == true)
    "$GUID.webp"
else if (hasJPG?.toBoolean() == true)
    "$GUID.jpg"
else
    "$GUID.png"

/**
 * Extension to get the okio path for the image in the cacheDir.
 */
fun Image.getPath(): Path = ImageCache.cacheDir / getFileName()

internal expect fun Path.toKamelResourceData(): Any

@Composable
fun Image.getPainter(): Resource<Painter> {
    val currentConfig = LocalKamelConfig.current
    val useDeduplicatedFetcher = remember(currentConfig) {
        currentConfig.fetchers.any { it is StyxImageFetcher }
    }
    val resourceData: Any = remember(GUID, hasWEBP, hasJPG, hasPNG, externalURL, useDeduplicatedFetcher) {
        if (useDeduplicatedFetcher && GUID.isNotBlank()) {
            this
        } else if (isCached()) {
            getPath().toKamelResourceData()
        } else {
            Url(getURL())
        }
    }
    return asyncPainterResource(resourceData, key = GUID, filterQuality = FilterQuality.Low)
}

/**
 * Extension to check if the file exists locally and isn't empty.
 */
fun Image.isCached(): Boolean {
    if (GUID.isBlank()) return false
    val fileName = getFileName()
    ImageCache.isFileNameCached(fileName)?.let { return it }
    val path = ImageCache.cacheDir / fileName
    val cached = (SYSTEMFILES.metadataOrNull(path)?.size ?: 0L) > 100L
    if (cached) {
        ImageCache.markCached(fileName)
    }
    return cached
}

/**
 * Function to download the image via ktor and write it to the local cache.
 */
suspend fun Image.downloadFile() {
    val response = httpClient.get(this.getURL())
    if (response.status.isSuccess()) {
        val bytes = response.bodyAsChannel().readRemaining().readByteArray()
        ImageCache.writeCachedImageBytes(this.getPath(), bytes)
    }
}
