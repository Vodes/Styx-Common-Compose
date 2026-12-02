package moe.styx.common.compose.http

import com.russhwolf.settings.get
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.settings
import moe.styx.common.compose.utils.ServerStatus
import moe.styx.common.compose.utils.ServerStatus.Companion.setLastKnown
import moe.styx.common.compose.utils.fetchDeviceInfo
import moe.styx.common.data.CreationResponse
import moe.styx.common.data.LoginResponse
import moe.styx.common.extension.currentUnixSeconds
import moe.styx.common.http.httpClient
import moe.styx.common.json

private const val TOKEN_EXPIRY_SKEW_SECONDS = 30L

private val mutableLoginState = MutableStateFlow<LoginResponse?>(null)
val loginState: StateFlow<LoginResponse?> = mutableLoginState.asStateFlow()

var login: LoginResponse?
    get() = mutableLoginState.value
    set(value) {
        mutableLoginState.value = value
    }

private fun resolveRefreshToken(): String =
    if (!appConfig().debugToken.isNullOrBlank()) {
        appConfig().debugToken!!
    } else {
        settings["refreshToken", ""]
    }

private fun LoginResponse.isTokenFresh(): Boolean =
    currentUnixSeconds() < tokenExpiry - TOKEN_EXPIRY_SKEW_SECONDS

@PublishedApi
internal suspend fun ensureValidLogin(): LoginResponse? {
    val current = login
    if (current != null && current.isTokenFresh()) {
        return current
    }
    return if (isLoggedIn(forceRefresh = true)) login else null
}

suspend fun isLoggedIn(forceRefresh: Boolean = false): Boolean {
    val token = resolveRefreshToken()

    if (token.isBlank()) {
        login = null
        ServerStatus.lastKnown = ServerStatus.UNAUTHORIZED
        return false
    }

    val current = login
    if (!forceRefresh && current != null && current.isTokenFresh())
        return true

    val loginTry = checkLogin(token)
    if (loginTry != null) {
        login = loginTry
        return true
    }

    return false
}

fun generateCode(): CreationResponse? = runBlocking {
    val info = json.encodeToString(fetchDeviceInfo())
    val response: HttpResponse = httpClient.submitForm(
        Endpoints.DEVICE_CREATE.url(),
        formParameters = Parameters.build {
            append("info", info)
        }
    )

    if (response.status.value !in 200..299) {
        return@runBlocking null
    }

    return@runBlocking json.decodeFromString(response.bodyAsText())
}

suspend fun checkLogin(token: String, first: Boolean = false): LoginResponse? {
    val response = runCatching {
        httpClient.submitForm(
            (if (first) Endpoints.DEVICE_FIRST_AUTH else Endpoints.LOGIN).url(),
            formParameters = Parameters.build {
                append("token", token)
                append(
                    "content",
                    runCatching { json.encodeToString(fetchDeviceInfo()) }.onFailure { it.printStackTrace() }
                        .getOrNull() ?: ""
                )
            }
        )
    }.onFailure { it.printStackTrace().also { ServerStatus.lastKnown = ServerStatus.UNKNOWN } }.getOrNull()
        ?: return null

    setLastKnown(response.status)

    if (response.status.value in 200..203) {
        val log = json.decodeFromString<LoginResponse>(response.bodyAsText())
        login = log
        if (first && log.refreshToken != null)
            settings.putString("refreshToken", log.refreshToken!!)
        return login
    } else {
        if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
            login = null
        }
        println(response.bodyAsText())
    }
    return null
}
