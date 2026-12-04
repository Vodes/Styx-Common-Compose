package moe.styx.common.compose.http

import com.russhwolf.settings.get
import kotlinx.coroutines.flow.MutableStateFlow
import moe.styx.common.compose.AppContextImpl.appConfig
import moe.styx.common.compose.files.Stores
import moe.styx.common.compose.files.getBlocking
import moe.styx.common.compose.settings
import moe.styx.common.data.ProxyServer
import moe.styx.common.extension.eqI

enum class Endpoints(private val path: String) {
    LOGIN("/login"),
    LOGOUT("/logout"),
    DEVICE_CREATE("/device/create"),
    DEVICE_FIRST_AUTH("/device/firstAuth"),
    GATEWAY("/gateway"),
    PROXY_SERVERS("/proxy-servers"),

    MEDIA("/media/list"),
    MEDIA_ENTRIES("/media/entries"),
    MEDIAINFO("/media/info"),
    IMAGES("/media/images"),
    IMAGES_BATCH("/i/batch"),
    CATEGORIES("/media/categories"),
    SCHEDULES("/media/schedules"),

    MEDIA_PREFS("/media/preferences/list"),
    MEDIA_PREFS_UPDATE("/media/preferences/update"),

    MAL_TOKEN("/mal/fetch-token"),

    FAVOURITES("/favourites/list"),
    FAVOURITES_ADD("/favourites/add"),
    FAVOURITES_DELETE("/favourites/delete"),
    FAVOURITES_SYNC("/favourites/sync"),

    WATCHED("/watched/list"),
    WATCHED_ADD("/watched/add"),
    WATCHED_DELETE("/watched/delete"),
    WATCHED_SYNC("/watched/sync"),

    CHANGES("/changes"),
    WATCH("/watch"),

    MPV("/mpv/v2"),
    MPV_DOWNLOAD("/mpv/v2/download"),
    DOWNLOAD_BUILD_BASE("/download");

    fun url(): String {
        if (this == GATEWAY) {
            return gatewayUrl()
        }
        val default = appConfig().apiBaseURL + this.path
        val selectedServer = settings["selected-server", ""]
        if (selectedServer.isNotBlank()) {
            val servers = cachedProxyServers.value ?: Stores.proxyServerStore.getBlocking().also {
                cachedProxyServers.value = it
            }
            val proxy = servers.find { it.name eqI selectedServer }
            if (proxy != null) {
                return proxy.baseURL.removeSuffix("/") + this.path
            }
        }
        return default
    }

    companion object {
        private val cachedProxyServers = MutableStateFlow<List<ProxyServer>?>(null)

        fun gatewayUrl(apiBaseUrl: String = appConfig().apiBaseURL): String {
            val trimmed = apiBaseUrl.trim().removeSuffix("/")
            val wsBase = when {
                trimmed.startsWith("https://", ignoreCase = true) -> "wss://" + trimmed.substring(8)
                trimmed.startsWith("http://", ignoreCase = true) -> "ws://" + trimmed.substring(7)
                trimmed.startsWith("wss://", ignoreCase = true) || trimmed.startsWith("ws://", ignoreCase = true) -> trimmed
                else -> "wss://$trimmed"
            }
            return "$wsBase${GATEWAY.path}"
        }

        internal fun updateProxyServerCache(servers: List<ProxyServer>) {
            cachedProxyServers.value = servers
        }
    }
}
