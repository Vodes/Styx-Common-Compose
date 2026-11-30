package moe.styx.common.compose.components.anime

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.styx.common.compose.components.buttons.IconButtonWithTooltip
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.files.updateList
import moe.styx.common.compose.threads.DownloadQueue
import moe.styx.common.data.MediaEntry
import moe.styx.common.extension.eqI
import moe.styx.common.util.SYSTEMFILES
import moe.styx.common.util.launchThreaded

@Composable
fun MovieDownloadRow(entry: MediaEntry, modifier: Modifier = Modifier) {
    val downloadedEntryFlow = remember(entry.GUID) {
        Storage.stores.downloadedStore.updates
            .map { list -> list?.find { it.entryID eqI entry.GUID } }
            .distinctUntilChanged()
    }
    val downloadedEntry by downloadedEntryFlow.collectAsState(null)
    val progressFlow = remember(entry.GUID) {
        DownloadQueue.currentDownload
            .map { it?.takeIf { d -> d.entryID eqI entry.GUID } }
            .distinctUntilChanged()
    }
    val progress by progressFlow.collectAsState(null)
    val isQueuedFlow = remember(entry.GUID) {
        DownloadQueue.queuedEntries
            .map { it.any { id -> id eqI entry.GUID } }
            .distinctUntilChanged()
    }
    val isQueued by isQueuedFlow.collectAsState(false)

    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val isDownloaded = downloadedEntry != null
        val activeProgress = progress
        if (isQueued || activeProgress != null) {
            if (isQueued) {
                Icon(Icons.Default.Downloading, "Queued", modifier = Modifier.size(20.dp))
            } else if (activeProgress != null) {
                val progressValue = activeProgress.progressPercent.toFloat() / 100
                Box {
                    Icon(
                        Icons.Default.Download,
                        "Downloading",
                        modifier = Modifier.size(14.dp).zIndex(1F).align(Alignment.Center)
                    )
                    CircularProgressIndicator(
                        { progressValue },
                        modifier = Modifier.size(23.dp).zIndex(2F).align(Alignment.Center),
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(0.4F),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp
                    )
                }
            }
        }
        if (activeProgress == null) {
            if (isDownloaded || isQueued) {
                IconButtonWithTooltip(Icons.Default.Delete, "Delete") {
                    if (isQueued) {
                        launchThreaded {
                            val currentQueue = DownloadQueue.queuedEntries.value
                            DownloadQueue.queuedEntries.emit(currentQueue.filterNot { it eqI entry.GUID })
                        }
                    }
                    val currentDownloaded = downloadedEntry
                    launchThreaded {
                        if (currentDownloaded != null) {
                            SYSTEMFILES.delete(currentDownloaded.okioPath)
                        }
                        Storage.stores.downloadedStore.updateList { list ->
                            list.removeAll { it.entryID eqI entry.GUID }
                        }
                    }
                }
            } else {
                IconButtonWithTooltip(Icons.Default.DownloadForOffline, "Download") {
                    DownloadQueue.addToQueue(entry)
                }
            }
        }
    }
}
