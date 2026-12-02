package moe.styx.common.compose.threads

import io.ktor.client.plugins.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.http.*
import moe.styx.common.compose.utils.ServerStatus
import moe.styx.common.data.LoginResponse
import moe.styx.common.data.gateway.*
import moe.styx.common.http.httpClient
import moe.styx.common.util.Log
import moe.styx.common.util.launchGlobal
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.random.Random

enum class GatewayConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    UNAUTHORIZED
}

internal class PresenceStateStore {
    private val byDeviceId = LinkedHashMap<String, PresenceEntry>()

    fun applySnapshot(devices: List<PresenceEntry>): List<PresenceEntry> {
        byDeviceId.clear()
        for (device in devices) {
            byDeviceId[device.deviceId.lowercase()] = device
        }
        return snapshotSorted()
    }

    fun applyUpdated(device: PresenceEntry): List<PresenceEntry> {
        byDeviceId[device.deviceId.lowercase()] = device
        return snapshotSorted()
    }

    fun applyRemoved(deviceId: String): List<PresenceEntry> {
        byDeviceId.remove(deviceId.lowercase())
        return snapshotSorted()
    }

    fun clear(): List<PresenceEntry> {
        byDeviceId.clear()
        return emptyList()
    }

    private fun snapshotSorted(): List<PresenceEntry> =
        byDeviceId.values.sortedWith(
            compareBy<PresenceEntry> { it.userName.lowercase() }.thenBy { it.deviceId.lowercase() }
        )
}

internal object GatewayBackoff {
    const val BASE_DELAY_MS = 1_000L
    const val MAX_DELAY_MS = 30_000L
    const val JITTER_FRACTION = 0.2

    fun nextDelayMs(attempt: Int, random: Random = Random.Default): Long {
        val clampedAttempt = attempt.coerceIn(0, 10)
        val rawDelay = min(MAX_DELAY_MS, BASE_DELAY_MS shl clampedAttempt)
        val jitterMultiplier = 1.0 + ((random.nextDouble() * 2.0 - 1.0) * JITTER_FRACTION)
        return (rawDelay * jitterMultiplier).roundToLong().coerceIn(BASE_DELAY_MS / 2, MAX_DELAY_MS)
    }
}

internal class ActivityStateHolder {
    private val mutableFlow = MutableStateFlow<GatewayActivity?>(null)
    val flow: StateFlow<GatewayActivity?> = mutableFlow.asStateFlow()

    fun current(): GatewayActivity? = mutableFlow.value

    fun update(activity: GatewayActivity?): Boolean {
        val normalized = activity?.takeIf { it.mediaEntryId.isNotBlank() }?.copy(positionSeconds = null)
        var changed = false
        mutableFlow.update { previous ->
            if (previous.coarseEquals(normalized)) {
                changed = false
                previous
            } else {
                changed = true
                normalized
            }
        }
        return changed
    }
}

object StyxGateway : LifecycleTrackedJob() {

    private val _connectionState = MutableStateFlow(GatewayConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GatewayConnectionState> = _connectionState.asStateFlow()

    private val _onlineDevices = MutableStateFlow<List<PresenceEntry>>(emptyList())
    val onlineDevices: StateFlow<List<PresenceEntry>> = _onlineDevices.asStateFlow()

    private val _sessionDeviceId = MutableStateFlow<String?>(null)
    val sessionDeviceId: StateFlow<String?> = _sessionDeviceId.asStateFlow()

    private val presenceStore = PresenceStateStore()
    private val activityState = ActivityStateHolder()

    private var capabilities: Set<String> = setOf(GatewayCapabilities.PRESENCE)

    fun configure(capabilities: Set<String>) {
        this.capabilities = capabilities + GatewayCapabilities.PRESENCE
    }

    fun updateActivity(activity: GatewayActivity?) {
        activityState.update(activity)
    }

    override fun createJob(): Job = launchGlobal {
        var attempt = 0
        var consecutiveUnchangedTokenAuthFailures = 0
        try {
            while (isActive) {
                val activeLogin = loginState.value ?: run {
                    clearPresenceState(GatewayConnectionState.DISCONNECTED)
                    loginState.filterNotNull().first()
                }
                ensureActive()

                val validLogin = ensureValidLogin()
                if (validLogin == null) {
                    if (isAuthRejectedStatus()) {
                        awaitReauth(activeLogin)
                        attempt = 0
                        consecutiveUnchangedTokenAuthFailures = 0
                        continue
                    }
                    clearPresenceState(GatewayConnectionState.RECONNECTING)
                    delayWithLoginWake(GatewayBackoff.nextDelayMs(attempt++))
                    continue
                }

                val token = validLogin.accessToken
                if (token.isBlank()) {
                    awaitReauth(validLogin)
                    attempt = 0
                    consecutiveUnchangedTokenAuthFailures = 0
                    continue
                }

                _connectionState.value = if (attempt == 0) {
                    GatewayConnectionState.CONNECTING
                } else {
                    GatewayConnectionState.RECONNECTING
                }

                when (val outcome = runSession(token)) {
                    SessionOutcome.LoggedOut -> {
                        clearPresenceState(GatewayConnectionState.DISCONNECTED)
                        attempt = 0
                        consecutiveUnchangedTokenAuthFailures = 0
                    }

                    is SessionOutcome.Retry -> {
                        if (outcome.wasConnected) {
                            attempt = 0
                            consecutiveUnchangedTokenAuthFailures = 0
                        }
                        clearPresenceState(GatewayConnectionState.RECONNECTING)
                        val delayMs = GatewayBackoff.nextDelayMs(attempt++)
                        Log.d("StyxGateway") { "Gateway disconnected; reconnecting in ${delayMs}ms (attempt=$attempt)" }
                        delayWithLoginWake(delayMs)
                    }

                    SessionOutcome.Unauthorized -> {
                        val refreshed = runCatching { isLoggedIn(forceRefresh = true) }.getOrDefault(false)
                        val refreshedToken = login?.accessToken
                        Log.d("StyxGateway") {
                            "Gateway unauthorized; refreshed=$refreshed, tokenChanged=${!refreshedToken.isNullOrBlank() && refreshedToken != token}"
                        }
                        if (refreshed && !refreshedToken.isNullOrBlank() && refreshedToken != token) {
                            attempt = 0
                            consecutiveUnchangedTokenAuthFailures = 0
                        } else if (refreshed) {
                            consecutiveUnchangedTokenAuthFailures++
                            if (consecutiveUnchangedTokenAuthFailures >= 2) {
                                awaitReauth(loginState.value)
                                attempt = 0
                                consecutiveUnchangedTokenAuthFailures = 0
                            } else {
                                clearPresenceState(GatewayConnectionState.RECONNECTING)
                                val delayMs = GatewayBackoff.nextDelayMs(attempt++)
                                Log.d("StyxGateway") { "Retrying gateway after unchanged token in ${delayMs}ms (attempt=$attempt)" }
                                delayWithLoginWake(delayMs)
                            }
                        } else if (isAuthRejectedStatus()) {
                            awaitReauth(loginState.value)
                            attempt = 0
                            consecutiveUnchangedTokenAuthFailures = 0
                        } else {
                            clearPresenceState(GatewayConnectionState.RECONNECTING)
                            val delayMs = GatewayBackoff.nextDelayMs(attempt++)
                            Log.d("StyxGateway") { "Token refresh failed transiently; retrying gateway in ${delayMs}ms (attempt=$attempt)" }
                            delayWithLoginWake(delayMs)
                        }
                    }

                    SessionOutcome.FatalStop -> {
                        awaitReauth(loginState.value)
                        attempt = 0
                        consecutiveUnchangedTokenAuthFailures = 0
                    }
                }
            }
        } finally {
            Log.d("StyxGateway") { "Gateway stopped" }
            clearPresenceState(GatewayConnectionState.DISCONNECTED)
        }
    }

    private suspend fun runSession(accessToken: String): SessionOutcome {
        val url = Endpoints.gatewayUrl()
        var session: DefaultClientWebSocketSession? = null
        var closeReason: CloseReason? = null
        var wasConnected = false
        var fatalCode: String? = null
        var loggedOutDuringSession = false

        try {
            Log.d("StyxGateway") { "Connecting to gateway ($url)..." }
            session = httpClient.webSocketSession(url)
            val activeSession = session

            val initialActivity = activityState.current()
            activeSession.send(
                Frame.Text(
                    encodeGatewayClientMessage(
                        GatewayClientMessage.Identify(
                            token = accessToken,
                            protocolVersion = GATEWAY_PROTOCOL_VERSION,
                            capabilities = capabilities,
                            appVersion = appConfig().appVersion.ifBlank { null },
                            activity = initialActivity
                        )
                    )
                )
            )

            coroutineScope {
                val logoutMonitor = launch {
                    loginState.first { it == null }
                    loggedOutDuringSession = true
                    Log.d("StyxGateway") { "Login cleared; closing gateway session" }
                    closeSessionBounded(activeSession, CloseReason(CloseReason.Codes.NORMAL, "Logged out"))
                }

                var writerJob: Job? = null

                try {
                    for (frame in activeSession.incoming) {
                        if (frame !is Frame.Text) continue
                        when (val decoded = decodeGatewayServerMessage(frame.readText())) {
                            is GatewayDecodeResult.Decoded -> when (val msg = decoded.message) {
                                is GatewayServerMessage.Ready -> {
                                    wasConnected = true
                                    _sessionDeviceId.value = msg.deviceId
                                    _connectionState.value = GatewayConnectionState.CONNECTED
                                    ServerStatus.lastKnown = ServerStatus.ONLINE
                                    RequestQueue.triggerFlush()
                                    Log.i("StyxGateway") {
                                        "Connected to gateway (session=${msg.sessionId}, device=${msg.deviceId}, protocol=v${msg.protocolVersion})"
                                    }

                                    if (writerJob == null) {
                                        writerJob = launchActivityWriter(activeSession, initialActivity)
                                    }
                                }

                                is GatewayServerMessage.PresenceSnapshot -> {
                                    _onlineDevices.value = presenceStore.applySnapshot(msg.devices)
                                    Log.d("StyxGateway") { "Received presence snapshot (${msg.devices.size} online device(s))" }
                                }

                                is GatewayServerMessage.PresenceUpdated -> {
                                    _onlineDevices.value = presenceStore.applyUpdated(msg.device)
                                }

                                is GatewayServerMessage.PresenceRemoved -> {
                                    _onlineDevices.value = presenceStore.applyRemoved(msg.deviceId)
                                }

                                is GatewayServerMessage.GatewayError -> {
                                    Log.w("StyxGateway") { "Gateway error [${msg.code}] (fatal=${msg.fatal}): ${msg.message}" }
                                    if (msg.fatal) {
                                        fatalCode = msg.code
                                        closeReason = CloseReason(CloseReason.Codes.NORMAL, msg.code)
                                        break
                                    }
                                }

                                is GatewayServerMessage.ListenerCountChanged,
                                is GatewayServerMessage.RequestPlaybackSnapshot,
                                is GatewayServerMessage.FollowingStarted,
                                is GatewayServerMessage.PlaybackStateUpdated,
                                is GatewayServerMessage.FollowingEnded,
                                is GatewayServerMessage.ClockSyncResponse -> {
                                    Log.d("StyxGateway") { "Ignoring Watch Together message in current client build: $msg" }
                                }
                            }

                            is GatewayDecodeResult.UnknownType -> {
                                Log.d("StyxGateway") { "Ignoring unknown gateway message type '${decoded.type}'" }
                            }

                            is GatewayDecodeResult.Malformed -> {
                                Log.w("StyxGateway") { "Malformed gateway message: ${decoded.reason}" }
                            }
                        }
                    }
                } finally {
                    logoutMonitor.cancel()
                    writerJob?.cancel()
                }
            }
        } catch (ce: CancellationException) {
            closeReason = CloseReason(CloseReason.Codes.NORMAL, "Client stopped")
            throw ce
        } catch (ex: Exception) {
            Log.d("StyxGateway") { "Gateway connection error ($url): ${ex.message}" }
        } finally {
            closeSessionBounded(session, closeReason)
        }

        if (loggedOutDuringSession || loginState.value == null) return SessionOutcome.LoggedOut

        return when (fatalCode) {
            GatewayErrorCodes.UNAUTHORIZED -> SessionOutcome.Unauthorized
            GatewayErrorCodes.BANNED, GatewayErrorCodes.UNSUPPORTED_VERSION -> SessionOutcome.FatalStop
            else -> SessionOutcome.Retry(wasConnected)
        }
    }

    private fun CoroutineScope.launchActivityWriter(
        session: DefaultClientWebSocketSession,
        initialSent: GatewayActivity?
    ): Job = launch {
        var lastSent = initialSent
        try {
            activityState.flow.collect { current ->
                if (!lastSent.coarseEquals(current)) {
                    session.send(Frame.Text(encodeGatewayClientMessage(GatewayClientMessage.ActivityChanged(current))))
                    lastSent = current
                    Log.d("StyxGateway") {
                        "Sent activity update: ${current?.let { "${it.mediaEntryId} (playing=${it.playing})" } ?: "cleared"}"
                    }
                }
            }
        } catch (_: CancellationException) {
            // Normal writer shutdown.
        } catch (ex: Exception) {
            Log.d("StyxGateway") { "Gateway writer failed; closing session: ${ex.message}" }
            closeSessionBounded(session, null)
        }
    }

    private suspend fun closeSessionBounded(session: DefaultClientWebSocketSession?, reason: CloseReason?) {
        if (session == null || !session.isActive) return
        withContext(NonCancellable) {
            val closed = withTimeoutOrNull(1_500L) {
                runCatching {
                    if (reason != null) session.close(reason) else session.close()
                }
                true
            }
            if (closed == null) {
                session.cancel()
            }
        }
    }

    private fun isAuthRejectedStatus(): Boolean =
        ServerStatus.lastKnown == ServerStatus.UNAUTHORIZED || ServerStatus.lastKnown == ServerStatus.BANNED

    private suspend fun awaitReauth(previous: LoginResponse?) {
        clearPresenceState(GatewayConnectionState.UNAUTHORIZED)
        loginState.first { it != null && it != previous }
    }

    private suspend fun delayWithLoginWake(delayMs: Long) {
        val current = loginState.value
        withTimeoutOrNull(delayMs) {
            loginState.first { it != current }
        }
    }

    private fun clearPresenceState(state: GatewayConnectionState) {
        _connectionState.value = state
        _sessionDeviceId.value = null
        _onlineDevices.value = presenceStore.clear()
    }

    private sealed interface SessionOutcome {
        data object LoggedOut : SessionOutcome
        data class Retry(val wasConnected: Boolean) : SessionOutcome
        data object Unauthorized : SessionOutcome
        data object FatalStop : SessionOutcome
    }
}
