package moe.styx.common.compose.components.misc

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.files.collectWithEmptyInitial
import moe.styx.common.compose.threads.StyxGateway
import moe.styx.common.data.Media
import moe.styx.common.data.MediaEntry
import moe.styx.common.data.gateway.PresenceEntry
import moe.styx.common.extension.toBoolean

@Composable
fun OnlineUsersIcon(onClickMedia: (Media) -> Unit) {
    var showUserDropDown by remember { mutableStateOf(false) }
    val users by StyxGateway.onlineDevices.collectAsState()
    val numUsers = remember(users) { users.distinctUserCount() }

    UsersIconWithNum(numUsers) {
        showUserDropDown = if (showUserDropDown) {
            false
        } else {
            numUsers > 0
        }
    }
    DropdownMenu(
        expanded = showUserDropDown,
        onDismissRequest = { showUserDropDown = false },
        modifier = Modifier.defaultMinSize(minWidth = 260.dp).heightIn(max = 300.dp)
    ) {
        Text("Online Users", Modifier.padding(7.dp, 10.dp), style = MaterialTheme.typography.titleLarge)
        HorizontalDivider(Modifier.fillMaxWidth().padding(10.dp, 0.dp, 10.dp, 8.dp), thickness = 3.dp)
        OnlineUsersDropdownContent(users, onClickMedia)
    }
}

@Composable
private fun OnlineUsersDropdownContent(users: List<PresenceEntry>, onClickMedia: (Media) -> Unit) {
    val mediaList by Storage.stores.mediaStore.collectWithEmptyInitial()
    val entryList by Storage.stores.entryStore.collectWithEmptyInitial()
    UserListComponent(users, mediaList, entryList, onClickMedia)
}

@Composable
fun UsersIconWithNum(num: Int, onClick: () -> Unit) {
    BadgedBox(badge = {
        Badge(Modifier.size(22.dp).offset((-8).dp, 4.dp), MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.onSecondary) {
            Text("$num")
        }
    }) {
        IconButton(onClick = onClick, content = { Icon(Icons.Filled.Group, "Online userlist") })
    }
}

@Composable
fun UserListComponent(userList: List<PresenceEntry>, mediaList: List<Media>, entryList: List<MediaEntry>, onClickMedia: (Media) -> Unit) {
    val resolvedUsers = remember(userList, mediaList, entryList) {
        val hasActivity = userList.any { it.activity != null }
        val entryById = if (hasActivity) entryList.associateBy { it.GUID.lowercase() } else emptyMap()
        val mediaById = if (hasActivity) mediaList.associateBy { it.GUID.lowercase() } else emptyMap()
        userList.resolveWithMaps(entryById, mediaById)
    }
    resolvedUsers.forEachIndexed { index, (presence, entry, parentMedia, displayTitle) ->
        if (index != 0)
            HorizontalDivider(Modifier.fillMaxWidth().padding(10.dp, 10.dp), thickness = 1.dp)

        Row(Modifier.padding(10.dp, if (index != 0) 0.dp else 5.dp, 0.dp, 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(deviceTypeIcon(presence.deviceType), presence.deviceType.ifBlank { "Unknown" })
            Column(Modifier.padding(10.dp, 0.dp)) {
                Text(displayTitle, Modifier.padding(3.dp, 0.dp, 0.dp, 0.dp), style = MaterialTheme.typography.titleMedium)
                val activity = presence.activity
                if (activity != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (activity.playing)
                            Icon(Icons.Filled.PlayArrow, "Playing", Modifier.size(30.dp).padding(0.dp, 0.dp, 10.dp, 0.dp))
                        else
                            Icon(Icons.Filled.Pause, "Paused", Modifier.size(30.dp).padding(0.dp, 0.dp, 10.dp, 0.dp))
                        if (entry == null || parentMedia == null)
                            Text("Unknown", style = MaterialTheme.typography.bodyMedium)
                        else
                            Text(
                                "${parentMedia.name}${if (parentMedia.isSeries.toBoolean()) " - ${entry.entryNumber}" else ""}",
                                Modifier.clickable {
                                    onClickMedia(parentMedia)
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                    }
                }
            }
        }
    }
}

private val TvGenIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Outlined.TvGen",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero
        ) {
            moveTo(4f, 21f)
            verticalLineToRelative(-2f)
            quadToRelative(-0.825f, 0f, -1.412f, -0.587f)
            reflectiveQuadTo(2f, 17f)
            verticalLineTo(6f)
            quadToRelative(0f, -0.825f, 0.588f, -1.412f)
            reflectiveQuadTo(4f, 4f)
            horizontalLineToRelative(16f)
            quadToRelative(0.825f, 0f, 1.413f, 0.588f)
            reflectiveQuadTo(22f, 6f)
            verticalLineToRelative(11f)
            quadToRelative(0f, 0.825f, -0.587f, 1.413f)
            reflectiveQuadTo(20f, 19f)
            verticalLineToRelative(2f)
            horizontalLineToRelative(-1f)
            lineToRelative(-0.65f, -2f)
            horizontalLineTo(5.675f)
            lineTo(5f, 21f)
            close()
            moveTo(4f, 17f)
            horizontalLineToRelative(16f)
            verticalLineTo(6f)
            horizontalLineTo(4f)
            close()
        }
    }.build()
}

data class ResolvedPresenceEntry(
    val presence: PresenceEntry,
    val entry: MediaEntry?,
    val media: Media?,
    val displayName: String
)

fun List<PresenceEntry>.distinctUserCount(): Int = distinctBy { it.userId.lowercase() }.size

internal fun List<PresenceEntry>.resolveWithMaps(
    entryById: Map<String, MediaEntry>,
    mediaById: Map<String, Media>
): List<ResolvedPresenceEntry> {
    val deviceCounts = groupingBy { it.userId.lowercase() }.eachCount()
    return map { presence ->
        val entry = presence.activity?.mediaEntryId?.lowercase()?.let(entryById::get)
        val parentMedia = entry?.mediaID?.lowercase()?.let(mediaById::get)
        val showDeviceName = (deviceCounts[presence.userId.lowercase()] ?: 0) > 1 && !presence.deviceName.isNullOrBlank()
        val displayName = if (showDeviceName) "${presence.userName} (${presence.deviceName})" else presence.userName
        ResolvedPresenceEntry(presence, entry, parentMedia, displayName)
    }
}

fun List<PresenceEntry>.resolveWith(storage: moe.styx.common.compose.viewmodels.MainDataViewModelStorage): List<ResolvedPresenceEntry> =
    resolveWithMaps(storage.entryById, storage.mediaById)

fun deviceTypeIcon(deviceType: String?): ImageVector = when (deviceType?.uppercase()) {
    "PC" -> Icons.Outlined.DesktopWindows
    "LAPTOP" -> Icons.Outlined.LaptopChromebook
    "PHONE" -> Icons.Outlined.PhoneAndroid
    "TABLET" -> Icons.Outlined.Tablet
    "TV" -> TvGenIcon
    else -> Icons.Outlined.DeviceUnknown
}
