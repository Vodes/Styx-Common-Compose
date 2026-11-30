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
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.files.collectWithEmptyInitial
import moe.styx.common.compose.threads.Heartbeats
import moe.styx.common.data.ActiveUser
import moe.styx.common.data.Media
import moe.styx.common.data.MediaEntry
import moe.styx.common.extension.toBoolean

@Composable
fun OnlineUsersIcon(onClickMedia: (Media) -> Unit) {
    var showUserDropDown by remember { mutableStateOf(false) }
    val users by Heartbeats.currentUserState.collectAsState()
    val numUsers = remember(users) { users.distinctBy { it.user.GUID }.size }

    UsersIconWithNum(numUsers) {
        showUserDropDown = if (showUserDropDown) false
        else numUsers > 0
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
private fun OnlineUsersDropdownContent(users: List<ActiveUser>, onClickMedia: (Media) -> Unit) {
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
fun UserListComponent(userList: List<ActiveUser>, mediaList: List<Media>, entryList: List<MediaEntry>, onClickMedia: (Media) -> Unit) {
    val resolvedUsers = remember(userList, mediaList, entryList) {
        val hasActivity = userList.any { it.mediaActivity != null }
        val entryById = if (hasActivity) entryList.associateBy { it.GUID.lowercase() } else emptyMap()
        val mediaById = if (hasActivity) mediaList.associateBy { it.GUID.lowercase() } else emptyMap()
        userList.map { user ->
            val activity = user.mediaActivity
            val entry = activity?.mediaEntry?.lowercase()?.let(entryById::get)
            val parentMedia = entry?.mediaID?.lowercase()?.let(mediaById::get)
            Triple(user, entry, parentMedia)
        }
    }
    resolvedUsers.forEachIndexed { index, (user, entry, parentMedia) ->
        if (index != 0)
            HorizontalDivider(Modifier.fillMaxWidth().padding(10.dp, 10.dp), thickness = 1.dp)

        Row(Modifier.padding(10.dp, if (index != 0) 0.dp else 5.dp, 0.dp, 5.dp), verticalAlignment = Alignment.CenterVertically) {
            when (user.deviceType) {
                "PC" -> Icon(Icons.Outlined.DesktopWindows, "PC")
                "Laptop" -> Icon(Icons.Outlined.LaptopChromebook, "Laptop")
                "Phone" -> Icon(Icons.Outlined.PhoneAndroid, "Phone")
                "Tablet" -> Icon(Icons.Outlined.Tablet, "Tablet")
                else -> Icon(Icons.Outlined.DeviceUnknown, "Unknown")
            }
            Column(Modifier.padding(10.dp, 0.dp)) {
                Text(user.user.name, Modifier.padding(3.dp, 0.dp, 0.dp, 0.dp), style = MaterialTheme.typography.titleMedium)
                if (user.mediaActivity != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (user.mediaActivity!!.playing)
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
                                }, style = MaterialTheme.typography.bodyMedium
                            )
                    }
                }
            }
        }
    }
}
