package moe.styx.common.compose.components.anime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.styx.common.compose.components.AppShapes
import moe.styx.common.compose.components.buttons.IconButtonWithTooltip
import moe.styx.common.compose.components.misc.StyxDropdownMenu
import moe.styx.common.compose.components.misc.styxMenuDividerColor
import moe.styx.common.compose.http.login
import moe.styx.common.compose.threads.RequestQueue
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.data.Media
import moe.styx.common.data.MediaPreferences
import moe.styx.common.data.UserMediaPreferences
import moe.styx.common.util.launchThreaded

@Composable
fun MediaPreferencesIconButton(preferences: MediaPreferences?, media: Media, mainvm: MainDataViewModel) {
    val upstreamPrefs = preferences ?: MediaPreferences(null, null, null, null, null)
    var expanded by remember { mutableStateOf(false) }
    var localPrefs by remember(media.GUID) { mutableStateOf(upstreamPrefs) }
    var pendingSubmit by remember(media.GUID) { mutableStateOf<MediaPreferences?>(null) }
    var savedTarget by remember(media.GUID) { mutableStateOf<MediaPreferences?>(null) }

    LaunchedEffect(upstreamPrefs) {
        if (pendingSubmit == null && (savedTarget == null || upstreamPrefs == savedTarget)) {
            savedTarget = null
            localPrefs = upstreamPrefs
        }
    }

    fun flushPending() {
        val target = pendingSubmit ?: return
        pendingSubmit = null
        if (target == upstreamPrefs && savedTarget == null) {
            return
        }
        savedTarget = target
        val new = UserMediaPreferences(login?.userID ?: "", media.GUID, target)
        launchThreaded {
            RequestQueue.updateMediaPreference(new)?.first?.join()
            mainvm.updateData(true)
        }
    }

    LaunchedEffect(pendingSubmit) {
        if (pendingSubmit != null) {
            delay(600L)
            flushPending()
        }
    }

    DisposableEffect(media.GUID) {
        onDispose { flushPending() }
    }

    Box {
        IconButtonWithTooltip(Icons.Default.Tune, "Open media preferences") {
            expanded = !expanded
        }
        MediaPreferencesDropdown(
            expanded = expanded,
            onDismiss = {
                expanded = false
                flushPending()
            },
            preferences = localPrefs,
            onUpdatePrefs = { prefs ->
                localPrefs = prefs
                pendingSubmit = prefs
            }
        )
    }
}

@Composable
fun MediaPreferencesDropdown(
    modifier: Modifier = Modifier,
    expanded: Boolean,
    onDismiss: () -> Unit,
    preferences: MediaPreferences,
    onUpdatePrefs: (MediaPreferences) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    StyxDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier.widthIn(min = 270.dp, max = 340.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Media Preferences",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            Text(
                text = "Indeterminate falls back to your general settings.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            color = styxMenuDividerColor()
        )
        TristateCheckboxItem("Auto-Sync enabled", preferences.autoSyncEnabled) { onUpdatePrefs(preferences.copy(autoSyncEnabled = it)) }
        TristateCheckboxItem("Sort episodes ascendingly", preferences.sortEpisodesAscendingly) {
            onUpdatePrefs(preferences.copy(sortEpisodesAscendingly = it))
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            color = styxMenuDividerColor()
        )

        TristateCheckboxItem("Prefer German subs", preferences.preferGermanSub) {
            onUpdatePrefs(preferences.copy(preferGermanSub = it))
        }
        TristateCheckboxItem("Prefer German dub", preferences.preferGermanDub) {
            onUpdatePrefs(preferences.copy(preferGermanDub = it))
        }
        TristateCheckboxItem("Prefer English dub", preferences.preferEnglishDub) {
            onUpdatePrefs(preferences.copy(preferEnglishDub = it))
        }
    }
}

@Composable
fun TristateCheckboxItem(name: String, value: Boolean?, onValueChange: (Boolean?) -> Unit) {
    val state = if (value == null) ToggleableState.Indeterminate else (if (value) ToggleableState.On else ToggleableState.Off)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(AppShapes.medium)
            .clickable { onValueChange(state.next().toBoolean()) }
            .padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TriStateCheckbox(state, onClick = {
            onValueChange(state.next().toBoolean())
        })
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

fun ToggleableState.next() = when (this) {
    ToggleableState.Off -> ToggleableState.On
    ToggleableState.On -> ToggleableState.Indeterminate
    ToggleableState.Indeterminate -> ToggleableState.Off
}

fun ToggleableState.toBoolean() = when (this) {
    ToggleableState.On -> true
    ToggleableState.Off -> false
    ToggleableState.Indeterminate -> null
}
