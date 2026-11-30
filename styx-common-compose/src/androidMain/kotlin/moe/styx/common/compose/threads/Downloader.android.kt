package moe.styx.common.compose.threads

import android.app.DownloadManager
import android.net.Uri
import io.github.xxfast.kstore.extensions.getOrEmpty
import moe.styx.common.compose.AppContextImpl
import moe.styx.common.compose.extensions.getPathAndIDFromAndroidURI
import moe.styx.common.compose.files.Storage
import moe.styx.common.compose.http.Endpoints
import moe.styx.common.compose.http.login
import moe.styx.common.data.MediaEntry
import moe.styx.common.util.Log
import moe.styx.common.util.SYSTEMFILES
import moe.styx.common.util.launchThreaded
import okio.Path
import okio.Path.Companion.toOkioPath
import java.io.File

val downloadManager: DownloadManager by lazy {
    AppContextImpl.get().getSystemService(DownloadManager::class.java)
}

actual fun addToSystemDownloaderQueue(entries: List<MediaEntry>) {
    val activeLogin = login ?: return
    launchThreaded {
        val context = AppContextImpl.get()
        val mediaById = Storage.stores.mediaStore.getOrEmpty().associateBy { it.GUID.lowercase() }
        val watchBaseUrl = Endpoints.WATCH.url()
        for (ent in entries) {
            val media = mediaById[ent.mediaID.lowercase()] ?: continue
            val downloadUriString = "$watchBaseUrl/${ent.GUID}?token=${activeLogin.watchToken}"
            val downloadUri = runCatching { Uri.parse(downloadUriString) }.onFailure {
                Log.e("Downloader", it) {
                    "Failed to parse uri from String: $downloadUriString"
                }
            }.getOrNull()

            if (downloadUri == null) {
                Log.e { "Resulting uri ended up being null regardless!" }
                continue
            }

            val downloaderRequest = DownloadManager.Request(downloadUri)
                .setMimeType("video/x-matroska")
                .setTitle("${media.name} - ${ent.entryNumber}")
                .setDestinationInExternalFilesDir(context, null, "downloaded/${ent.GUID}.mkv")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            downloadManager.enqueue(downloaderRequest)
        }
    }
}

actual fun getDownloadPaths(): Pair<Path, Path> {
    val externalFiles = AppContextImpl.get().getExternalFilesDir(null)!!
    return File(externalFiles, "temp").toOkioPath().also { SYSTEMFILES.createDirectories(it) } to
            File(externalFiles, "downloaded").toOkioPath().also { SYSTEMFILES.createDirectories(it) }
}

private fun reset() {
    DownloadQueue.currentDownload.value = null
    DownloadQueue.queuedEntries.value = emptyList()
}

actual fun updateSystemDownloaderQueue() {
    val query = DownloadManager.Query().setFilterByStatus(
        DownloadManager.STATUS_PENDING or DownloadManager.STATUS_PAUSED or DownloadManager.STATUS_RUNNING
    )
    val results = downloadManager.query(query)
    if (results == null) {
        reset()
        return
    }
    results.use { cursor ->
        val statusCol = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
        val uriCol = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

        if (statusCol == -1 || uriCol == -1) {
            reset()
            return
        }
        val currentBytesCol = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
        val totalBytesCol = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
        val pendingEntries = mutableListOf<String>()
        var downloadingEntry: DownloadProgress? = null
        while (cursor.moveToNext()) {
            try {
                val uri = cursor.getString(uriCol) ?: continue
                val status = cursor.getInt(statusCol)
                Log.d { "Downloading: $uri ($status)" }
                val (_, entryID) = uri.getPathAndIDFromAndroidURI()

                when (status) {
                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> {
                        pendingEntries.add(entryID)
                    }

                    DownloadManager.STATUS_RUNNING -> {
                        val currentBytes = if (currentBytesCol >= 0) cursor.getLong(currentBytesCol).coerceAtLeast(1L) else 1L
                        val totalBytes = if (totalBytesCol >= 0) cursor.getLong(totalBytesCol) else 0L
                        val percent = if (totalBytes > 0L) ((currentBytes.toDouble() / totalBytes.toDouble()) * 100).toInt() else 0
                        downloadingEntry = DownloadProgress(entryID, percent)
                        pendingEntries.add(entryID)
                    }
                }
            } catch (ex: Exception) {
                Log.e(exception = ex) { "Failed to fetch download queue and progress!" }
            }
        }
        DownloadQueue.currentDownload.value = downloadingEntry
        DownloadQueue.queuedEntries.value = pendingEntries
    }
}