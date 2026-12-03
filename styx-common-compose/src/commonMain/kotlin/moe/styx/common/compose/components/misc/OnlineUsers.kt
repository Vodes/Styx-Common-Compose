package moe.styx.common.compose.components.misc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.styx.common.Platform
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.threads.StyxGateway
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.compose.viewmodels.MainDataViewModelStorage
import moe.styx.common.data.Media
import moe.styx.common.data.MediaEntry
import moe.styx.common.data.gateway.PresenceEntry
import moe.styx.common.extension.toBoolean

@Composable
fun OnlineUsersIcon(
    sm: MainDataViewModel? = null,
    onClickMedia: (Media) -> Unit
) {
    var showOnlineUsers by remember { mutableStateOf(false) }
    val users by StyxGateway.onlineDevices.collectAsState()
    val numUsers = remember(users) { users.distinctUserCount() }
    val useBottomSheet = Platform.current != Platform.JVM

    Box {
        UsersIconWithNum(numUsers) {
            showOnlineUsers = if (showOnlineUsers) {
                false
            } else {
                numUsers > 0
            }
        }
        if (!useBottomSheet) {
            StyxDropdownMenu(
                expanded = showOnlineUsers,
                onDismissRequest = { showOnlineUsers = false },
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 360.dp)
                    .heightIn(max = 380.dp)
            ) {
                OnlineUsersHeader(
                    numUsers = numUsers,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = styxMenuDividerColor()
                )
                Spacer(Modifier.height(6.dp))
                OnlineUsersResolvedList(
                    users = users,
                    sm = sm,
                    compact = true,
                    onClickMedia = { media ->
                        showOnlineUsers = false
                        onClickMedia(media)
                    }
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (useBottomSheet && showOnlineUsers) {
        OnlineUsersBottomSheet(
            users = users,
            numUsers = numUsers,
            sm = sm,
            onDismiss = { showOnlineUsers = false },
            onClickMedia = { media ->
                showOnlineUsers = false
                onClickMedia(media)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnlineUsersBottomSheet(
    users: List<PresenceEntry>,
    numUsers: Int,
    sm: MainDataViewModel?,
    onDismiss: () -> Unit,
    onClickMedia: (Media) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val (resolvedUsers, isLoading) = rememberResolvedOnlineUsers(users, sm)
    val colors = MaterialTheme.colorScheme

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 480.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            OnlineUsersHeader(
                numUsers = numUsers,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                color = styxMenuDividerColor()
            )
            if (resolvedUsers.isEmpty()) {
                Text(
                    text = "Nobody else is online right now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = resolvedUsers,
                        key = { it.presence.deviceId }
                    ) { resolved ->
                        OnlineUserSheetRow(
                            resolved = resolved,
                            isLoading = isLoading,
                            onClickMedia = onClickMedia
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineUsersHeader(
    numUsers: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Group,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = "Online Users",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Text(
                text = "$numUsers",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun rememberResolvedOnlineUsers(
    users: List<PresenceEntry>,
    sm: MainDataViewModel?
): Pair<List<ResolvedPresenceEntry>, Boolean> {
    if (sm != null) {
        val storage by sm.storageFlow.collectAsState()
        val isLoading = storage.revision == 0L && storage.mediaList.isEmpty()
        val resolved = remember(users, storage) {
            users.resolveWith(storage)
        }
        return resolved to isLoading
    }
    val mediaList by Storage.stores.mediaStore.updates.collectAsState(null)
    val entryList by Storage.stores.entryStore.updates.collectAsState(null)
    val isLoading = mediaList == null || entryList == null
    val resolved = remember(users, mediaList, entryList) {
        val resolvedMedia = mediaList.orEmpty()
        val resolvedEntries = entryList.orEmpty()
        val hasActivity = users.any { it.activity != null }
        val entryById = if (hasActivity) resolvedEntries.associateBy { it.GUID.lowercase() } else emptyMap()
        val mediaById = if (hasActivity) resolvedMedia.associateBy { it.GUID.lowercase() } else emptyMap()
        users.resolveWithMaps(entryById, mediaById)
    }
    return resolved to isLoading
}

@Composable
private fun OnlineUsersResolvedList(
    users: List<PresenceEntry>,
    sm: MainDataViewModel?,
    compact: Boolean,
    onClickMedia: (Media) -> Unit
) {
    val (resolvedUsers, isLoading) = rememberResolvedOnlineUsers(users, sm)
    if (resolvedUsers.isEmpty()) {
        Text(
            text = "Nobody else is online right now.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        resolvedUsers.forEach { resolved ->
            OnlineUserDropdownRow(
                resolved = resolved,
                isLoading = isLoading,
                compact = compact,
                onClickMedia = onClickMedia
            )
        }
    }
}

@Composable
private fun OnlineUserDropdownRow(
    resolved: ResolvedPresenceEntry,
    isLoading: Boolean,
    compact: Boolean,
    onClickMedia: (Media) -> Unit
) {
    val media = resolved.media
    val canOpen = media != null
    val rowModifier = Modifier
        .fillMaxWidth()
        .clip(AppShapes.medium)
        .then(if (canOpen) Modifier.clickable { onClickMedia(media) } else Modifier)
        .padding(horizontal = 10.dp, vertical = if (compact) 8.dp else 10.dp)

    OnlineUserRowContent(
        resolved = resolved,
        isLoading = isLoading,
        compact = compact,
        modifier = rowModifier
    )
}

@Composable
private fun OnlineUserSheetRow(
    resolved: ResolvedPresenceEntry,
    isLoading: Boolean,
    onClickMedia: (Media) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isLight = isLightTheme()
    val media = resolved.media
    val canOpen = media != null

    val rowContainerColor = when {
        canOpen -> colors.surfaceContainerHigh
        else -> colors.surfaceContainer
    }
    val rowBorderColor = when {
        isLight && canOpen -> colors.outline.copy(alpha = 0.32f)
        isLight -> colors.outlineVariant.copy(alpha = 0.75f)
        canOpen -> colors.outlineVariant.copy(alpha = 0.45f)
        else -> colors.outlineVariant.copy(alpha = 0.28f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(if (canOpen) Modifier.clickable { onClickMedia(media) } else Modifier),
        shape = RoundedCornerShape(14.dp),
        color = rowContainerColor,
        border = BorderStroke(1.dp, rowBorderColor)
    ) {
        OnlineUserRowContent(
            resolved = resolved,
            isLoading = isLoading,
            compact = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun OnlineUserRowContent(
    resolved: ResolvedPresenceEntry,
    isLoading: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val isLight = isLightTheme()
    val presence = resolved.presence
    val activity = presence.activity
    val entry = resolved.entry
    val media = resolved.media
    val hasActivity = activity != null
    val canOpen = media != null

    val badgeContainerColor = when {
        hasActivity && isLight -> colors.primary.copy(alpha = 0.14f)
        hasActivity -> colors.primaryContainer.copy(alpha = 0.24f)
        isLight -> colors.surfaceVariant
        else -> colors.surfaceContainerHighest
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.size(if (compact) 34.dp else 38.dp),
            shape = CircleShape,
            color = badgeContainerColor
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = deviceTypeIcon(presence.deviceType),
                    contentDescription = presence.deviceType.ifBlank { "Unknown" },
                    tint = if (hasActivity) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 18.dp else 20.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = resolved.displayName,
                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (activity != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (activity.playing) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (activity.playing) "Playing" else "Paused",
                        tint = colors.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    val activityText = when {
                        entry != null && media != null ->
                            if (media.isSeries.toBoolean()) "${media.name} · Ep ${entry.entryNumber}" else media.name

                        isLoading -> "Loading..."

                        else -> "Watching something"
                    }
                    Text(
                        text = activityText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Text(
                    text = "Browsing",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        if (canOpen) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open title",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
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
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        resolvedUsers.forEach { resolved ->
            OnlineUserDropdownRow(
                resolved = resolved,
                isLoading = false,
                compact = true,
                onClickMedia = onClickMedia
            )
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

fun List<PresenceEntry>.resolveWith(storage: MainDataViewModelStorage): List<ResolvedPresenceEntry> =
    resolveWithMaps(storage.entryById, storage.mediaById)

fun deviceTypeIcon(deviceType: String?): ImageVector = when (deviceType?.uppercase()) {
    "PC" -> Icons.Outlined.DesktopWindows
    "LAPTOP" -> Icons.Outlined.LaptopChromebook
    "PHONE" -> Icons.Outlined.PhoneAndroid
    "TABLET" -> Icons.Outlined.Tablet
    "TV" -> TvGenIcon
    else -> Icons.Outlined.DeviceUnknown
}
