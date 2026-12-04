package moe.styx.common.compose.http

import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromByteArray
import moe.styx.common.cbor
import moe.styx.common.compose.utils.ServerStatus
import moe.styx.common.data.ApiResponse
import moe.styx.common.http.httpClient
import moe.styx.common.json
import moe.styx.common.util.Log

@PublishedApi
internal const val ACCEPT_CBOR_OR_JSON = "application/cbor, application/json;q=0.9"

@PublishedApi
@OptIn(ExperimentalSerializationApi::class)
internal suspend inline fun <reified T> decodeListResponse(response: HttpResponse): Result<List<T>> = runCatching {
    if (response.contentType()?.match(ContentType.Application.Cbor) == true) {
        cbor.decodeFromByteArray<List<T>>(response.bodyAsBytes())
    } else {
        json.decodeFromString<List<T>>(response.bodyAsText())
    }
}

/**
 * Function to receive a list of objects from an API endpoint.
 *
 * @param endpoint API Endpoint
 * @param preferCbor When true, requests CBOR with JSON fallback via the Accept header.
 * @return List of objects deserialized with the type defined
 */
suspend inline fun <reified T> getList(endpoint: Endpoints, preferCbor: Boolean = false): ReceiveListResult<List<T>?> {
    val activeLogin = ensureValidLogin()
        ?: return ReceiveListResult(-1, Result.failure(Exception("Not logged in.")))
    Log.d { "getList Request to: ${endpoint.name}" }
    val response = runCatching {
        httpClient.submitForm(
            endpoint.url(),
            formParameters = Parameters.build {
                append("token", activeLogin.accessToken)
            }
        ) {
            if (preferCbor) {
                header(HttpHeaders.Accept, ACCEPT_CBOR_OR_JSON)
            }
        }
    }.onFailure {
        Log.e("getList for Endpoint $endpoint", it) { "Request Failed" }
            .also { ServerStatus.lastKnown = ServerStatus.UNKNOWN }
        return ReceiveListResult(-1, Result.failure(it))
    }.getOrNull()!!

    ServerStatus.setLastKnown(response.status)
    Log.d { "getList Request response code for ${endpoint.name}: ${response.status.value}" }

    if (response.status.value in 200..203)
        return ReceiveListResult(response.status.value, decodeListResponse<T>(response))

    return ReceiveListResult(
        response.status.value,
        Result.failure(Exception("Invalid response from server: ${response.bodyAsText()}"))
    )
}

internal sealed interface ImageBatchFetchResult {
    data class Success(val files: Map<String, ByteArray>) : ImageBatchFetchResult
    data object Unsupported : ImageBatchFetchResult
    data object Failed : ImageBatchFetchResult
}

@OptIn(ExperimentalSerializationApi::class)
internal suspend fun fetchImageBatch(
    fileNames: List<String>,
    url: String = Endpoints.IMAGES_BATCH.url()
): ImageBatchFetchResult {
    if (fileNames.isEmpty()) return ImageBatchFetchResult.Success(emptyMap())
    val activeLogin = ensureValidLogin() ?: return ImageBatchFetchResult.Failed
    val response = runCatching {
        httpClient.submitForm(
            url,
            formParameters = Parameters.build {
                append("token", activeLogin.accessToken)
                fileNames.forEach { append("file", it) }
            }
        )
    }.onFailure {
        Log.e("fetchImageBatch", it) { "Batch image request failed" }
    }.getOrNull() ?: return ImageBatchFetchResult.Failed

    ServerStatus.setLastKnown(response.status)

    if (response.status in listOf(HttpStatusCode.NotFound, HttpStatusCode.MethodNotAllowed, HttpStatusCode.NotImplemented)) {
        return ImageBatchFetchResult.Unsupported
    }
    if (!response.status.isSuccess()) {
        return ImageBatchFetchResult.Failed
    }
    val decoded = runCatching {
        cbor.decodeFromByteArray<Map<String, ByteArray>>(response.bodyAsBytes())
    }.onFailure {
        Log.e("fetchImageBatch", it) { "Failed to decode CBOR batch image response" }
    }.getOrNull() ?: return ImageBatchFetchResult.Failed
    return ImageBatchFetchResult.Success(decoded)
}

/**
 * Function to send a json encoded object to an API endpoint and receive its response.
 *
 * @param endpoint API Endpoint
 * @param data The object to be sent
 * @return Generic ApiResponse or null
 */
inline fun <reified T> sendObjectWithResponse(endpoint: Endpoints, data: T?): ApiResponse? = runBlocking {
    val activeLogin = ensureValidLogin() ?: return@runBlocking null
    Log.d { "sendObjectWithResponse Request to: ${endpoint.name}" }

    val request = runCatching {
        httpClient.submitForm(
            endpoint.url(),
            formParameters = parameters {
                append("token", activeLogin.accessToken)
                append("content", json.encodeToString(data))
            }
        )
    }.onFailure {
        Log.e("sendObjectWithResponse for Endpoint $endpoint", it) { "Request Failed" }
            .also { ServerStatus.lastKnown = ServerStatus.UNKNOWN }
    }.getOrNull() ?: return@runBlocking null

    ServerStatus.setLastKnown(request.status)

    Log.d { "sendObjectWithResponse Request response code for ${endpoint.name}: ${request.status.value}" }

    if (!request.status.isSuccess()) {
        val body = request.bodyAsText()
        Log.e { "Request Failed for Endpoint `$endpoint`\n$body" }
    }

    val response = runCatching {
        json.decodeFromString<ApiResponse>(request.bodyAsText())
    }.getOrNull()

    return@runBlocking response
}

/**
 * Function to send a json encoded object to an API endpoint and check whether the response was a success.
 *
 * @param endpoint API Endpoint
 * @param data The object to be sent
 */
inline fun <reified T> sendObject(endpoint: Endpoints, data: T?): Boolean = runBlocking {
    return@runBlocking sendObjectWithResponse<T>(endpoint, data) != null
}

/**
 * Function to receive a single object from any API endpoint without auth.
 *
 * @param endpoint API Endpoint
 * @return Object deserialized with the type defined
 */
inline fun <reified T> getObject(endpoint: Endpoints, withAuth: Boolean = false): T? = runBlocking {
    val activeLogin = if (withAuth) {
        ensureValidLogin() ?: return@runBlocking null
    } else {
        null
    }
    Log.d { "getObject Request to: ${endpoint.name}" }

    val response = runCatching {
        if (activeLogin == null) {
            httpClient.get {
                url(endpoint.url())
            }
        } else {
            httpClient.submitForm(
                endpoint.url(),
                formParameters = parameters {
                    append("token", activeLogin.accessToken)
                }
            ) {
                method = HttpMethod.Post
            }
        }
    }.onFailure {
        Log.e("getObject for Endpoint $endpoint", it) { "Request Failed" }
            .also { ServerStatus.lastKnown = ServerStatus.UNKNOWN }
    }.getOrNull() ?: return@runBlocking null

    ServerStatus.setLastKnown(response.status)

    Log.d { "getObject Request response code for ${endpoint.name}: ${response.status.value}" }

    if (response.status.value in 200..203) {
        return@runBlocking json.decodeFromString(response.bodyAsText())
    }

    return@runBlocking null
}

data class ReceiveListResult<out T>(val httpCode: Int, val result: Result<T>)
