package moe.styx.common.compose.components.anime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.styx.common.compose.components.buttons.IconButtonWithTooltip
import moe.styx.common.compose.components.misc.ScrollToTopContainer
import moe.styx.common.compose.extensions.dynamicClick
import moe.styx.common.compose.extensions.joinAndSyncProgress
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.files.collectWithEmptyInitial
import moe.styx.common.compose.files.updateList
import moe.styx.common.compose.http.login
import moe.styx.common.compose.navigation.Screen
import moe.styx.common.compose.navigation.rememberNavigatorScreenModel
import moe.styx.common.compose.navigation.screenModelScope
import moe.styx.common.compose.threads.DownloadQueue
import moe.styx.common.compose.threads.RequestQueue
import moe.styx.common.compose.utils.LocalGlobalNavigator
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.compose.viewmodels.MainDataViewModelStorage
import moe.styx.common.compose.viewmodels.MediaStorage
import moe.styx.common.data.MediaEntry
import moe.styx.common.data.MediaWatched
import moe.styx.common.extension.currentUnixSeconds
import moe.styx.common.extension.eqI
import moe.styx.common.util.SYSTEMFILES
import moe.styx.common.util.launchThreaded

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeList(
    storage: MainDataViewModelStorage,
    mediaStorage: MediaStorage,
    showSelection: MutableState<Boolean>,
    settingsView: Screen?,
    listState: LazyListState? = null,
    onPlay: (MediaEntry) -> String,
    canShowMediaInfo: Boolean = true,
    focusedEntryId: String? = null,
    onEntryFocused: ((MediaEntry, Int) -> Unit)? = null,
    headerContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val nav = LocalGlobalNavigator.current
    val associatedEntries = remember(storage.watchedList, mediaStorage.entries) {
        val watchedByEntryId = storage.watchedByEntryId
        mediaStorage.entries.map { ent -> ent to watchedByEntryId[ent.GUID.lowercase()] }
    }

    val downloaded by Storage.stores.downloadedStore.collectWithEmptyInitial()
    val downloadedIds = remember(downloaded) {
        downloaded.mapTo(HashSet(downloaded.size)) { it.entryID.lowercase() }
    }
    val downloadQueue by DownloadQueue.queuedEntries.collectAsState()
    val queuedIds = remember(downloadQueue) { downloadQueue.toHashSet() }
    val activeDownloadEntryId by remember {
        DownloadQueue.currentDownload.map { it?.entryID }.distinctUntilChanged()
    }.collectAsState(null)
    Column(Modifier.fillMaxHeight().fillMaxWidth()) {
        val selected = remember { mutableStateListOf<String>() }
        if (!showSelection.value && selected.isNotEmpty())
            selected.clear()
        AnimatedVisibility(showSelection.value) { SelectedCard(selected, mediaStorage.entries) }

        var failedToPlayMessage by remember { mutableStateOf("") }
        if (failedToPlayMessage.isNotBlank()) {
            FailedDialog(
                failedToPlayMessage,
                Modifier.fillMaxWidth(0.6F),
                Modifier.align(Alignment.CenterHorizontally)
            ) {
                failedToPlayMessage = ""
                if (it && settingsView != null) nav.push(settingsView)
            }
        }
        var selectedMedia by remember { mutableStateOf<MediaEntry?>(null) }
        var showMediaInfoDialog by remember { mutableStateOf(false) }

        if (showMediaInfoDialog && selectedMedia != null) {
            MediaInfoDialog(selectedMedia!!) { showMediaInfoDialog = false }
        }

        val lazyListState = listState ?: rememberLazyListState()
        val entryIds = remember(associatedEntries) { associatedEntries.map { it.first.GUID } }
        val focusRequesters = remember(entryIds) {
            List(associatedEntries.size) { FocusRequester() }
        }
        val headerOffset = if (headerContent != null) 1 else 0

        LaunchedEffect(entryIds, focusedEntryId) {
            val targetId = focusedEntryId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
            val targetIndex = associatedEntries.indexOfFirst { it.first.GUID eqI targetId }
            if (targetIndex < 0) {
                return@LaunchedEffect
            }
            lazyListState.scrollToItem(targetIndex + headerOffset)
            delay(32)
            focusRequesters.getOrNull(targetIndex)?.requestFocus()
        }

        ScrollToTopContainer(
            scrollableState = lazyListState,
            enabled = associatedEntries.size >= 18,
            fabModifier = Modifier.size(34.dp)
        ) {
            LazyColumn(state = lazyListState) {
                if (headerContent != null) {
                    item(key = "header", contentType = "header") {
                        Column(Modifier.fillMaxWidth()) { headerContent() }
                    }
                }
                itemsIndexed(
                    associatedEntries,
                    key = { _, item -> item.first.GUID },
                    contentType = { _, _ -> "episode" }
                ) { idx, item ->
                    val entry = item.first
                    val isDownloaded = entry.GUID.lowercase() in downloadedIds
                    val isInQueue = entry.GUID in queuedIds
                    val isActivelyDownloading = activeDownloadEntryId == entry.GUID
                    Column(Modifier.fillMaxWidth()) {
                        val showMediaInfoUnit = remember(entry, canShowMediaInfo) {
                            if (canShowMediaInfo) {
                                {
                                    showMediaInfoDialog = true
                                    selectedMedia = entry
                                }
                            } else {
                                null
                            }
                        }
                        val rowDownloadProgress = if (isActivelyDownloading) {
                            val current by DownloadQueue.currentDownload.collectAsState()
                            current?.takeIf { it.entryID == entry.GUID }
                        } else {
                            null
                        }
                        EpisodeListItem(
                            entry, item.second,
                            showSelection.value, selected,
                            isDownloaded,
                            isInQueue,
                            rowDownloadProgress,
                            Modifier.defaultMinSize(0.dp, 75.dp)
                                .focusRequester(focusRequesters[idx])
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        onEntryFocused?.invoke(entry, idx)
                                    }
                                }
                                .dynamicClick(regularClick = {
                                    if (!showSelection.value)
                                        failedToPlayMessage = onPlay(entry)
                                    else
                                        if (selected.contains(entry.GUID))
                                            selected.remove(entry.GUID)
                                        else
                                            selected.add(entry.GUID)
                                }) {
                                    showSelection.value = !showSelection.value
                                },
                            onMediaInfoClick = showMediaInfoUnit
                        )
                        if (idx != associatedEntries.size - 1) {
                            HorizontalDivider(
                                Modifier.fillMaxWidth().padding(0.dp, 3.dp, 0.dp, 3.dp),
                                thickness = 2.dp,
                                color = MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
                            )
                        }
                    }
                }

                if (associatedEntries.size >= 18) {
                    item(key = "bottom-spacer", contentType = "spacer") {
                        Spacer(Modifier.height(25.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun SelectedCard(selected: SnapshotStateList<String>, entries: List<MediaEntry>, onUpdate: () -> Unit = {}) {
    val nav = LocalGlobalNavigator.current
    val sm = nav.rememberNavigatorScreenModel("main-vm") { MainDataViewModel() }
    val downloaded by Storage.stores.downloadedStore.collectWithEmptyInitial()
    val queued by DownloadQueue.queuedEntries.collectAsState()
    val entriesById = remember(entries) { entries.associateBy { it.GUID.lowercase() } }
    ElevatedCard(Modifier.padding(4.dp).fillMaxWidth().height(30.dp)) {
        Row {
            Text(
                if (selected.isNotEmpty()) "Selected: ${selected.size}" else "Selection",
                modifier = Modifier.padding(6.dp, 5.dp).weight(1f), style = MaterialTheme.typography.labelMedium
            )
            IconButtonWithTooltip(Icons.Default.Visibility, "Set Watched") {
                if (selected.isEmpty())
                    return@IconButtonWithTooltip
                val selectedEntries = selected.mapNotNull { id -> entriesById[id.lowercase()] }
                if (selectedEntries.isEmpty()) return@IconButtonWithTooltip
                val job = if (selectedEntries.size == 1) {
                    val entry = selectedEntries.first()
                    RequestQueue.updateWatched(
                        MediaWatched(entry.GUID, login?.userID ?: "", currentUnixSeconds(), 0, 0F, 100F)
                    ).first
                } else {
                    RequestQueue.addMultipleWatched(selectedEntries)
                }
                sm.screenModelScope.launch {
                    job.join()
                    sm.updateData(true).joinAndSyncProgress(selectedEntries.maxByOrNull { it.entryNumber.toDoubleOrNull() ?: 0.0 }!!, sm)
                }
            }
            IconButtonWithTooltip(Icons.Default.VisibilityOff, "Set Unwatched") {
                if (selected.isEmpty())
                    return@IconButtonWithTooltip
                val selectedEntries = selected.mapNotNull { id -> entriesById[id.lowercase()] }
                if (selectedEntries.isEmpty()) return@IconButtonWithTooltip
                val job = if (selectedEntries.size == 1) {
                    val entry = selectedEntries.first()
                    RequestQueue.removeWatched(entry).first
                } else {
                    RequestQueue.removeMultipleWatched(selectedEntries)
                }
                sm.screenModelScope.launch {
                    job.join()
                    sm.updateData(true).joinAndSyncProgress(selectedEntries.maxByOrNull { it.entryNumber.toDoubleOrNull() ?: 0.0 }!!, sm)
                }
            }

            IconButtonWithTooltip(Icons.Default.DownloadForOffline, "Download") {
                if (selected.isEmpty())
                    return@IconButtonWithTooltip
                if (selected.size == 1) {
                    val entry = entriesById[selected.first().lowercase()]
                    if (entry == null)
                        return@IconButtonWithTooltip
                    DownloadQueue.addToQueue(entry)
                } else {
                    DownloadQueue.addToQueue(selected.mapNotNull { id -> entriesById[id.lowercase()] })
                }
            }
            IconButtonWithTooltip(Icons.Default.Delete, "Delete Downloaded") {
                if (selected.isEmpty())
                    return@IconButtonWithTooltip

                val downloadedByEntryId = downloaded.associateBy { it.entryID.lowercase() }
                val currentSelected = selected.mapNotNull { id -> entriesById[id.lowercase()] }
                currentSelected.forEach { entry ->
                    if (queued.contains(entry.GUID)) {
                        launchThreaded {
                            DownloadQueue.queuedEntries.emit(
                                queued.toMutableList().filterNot { it eqI entry.GUID }.toList()
                            )
                        }
                    }
                    val downloadedEntry = downloadedByEntryId[entry.GUID.lowercase()]
                    if (downloadedEntry != null) {
                        SYSTEMFILES.delete(downloadedEntry.okioPath)
                    }
                    launchThreaded {
                        Storage.stores.downloadedStore.updateList { list ->
                            list.removeAll { it.entryID eqI entry.GUID }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WatchedIndicator(mediaWatched: MediaWatched, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { mediaWatched.progressPercent / 100 },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(7.dp, 2.dp),
            trackColor = MaterialTheme.colorScheme.surfaceColorAtElevation(12.dp)
        )
        if (mediaWatched.maxProgress > 85)
            Icon(
                Icons.Default.CheckCircle,
                "Has been watched",
                Modifier.padding(0.dp, 0.dp, 6.dp, 0.dp).size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
    }
}
