package moe.styx.common.compose.components.tracking.mal

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.tracking.common.TrackingBottomSheet
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.compose.viewmodels.MediaStorage

@Composable
fun MALBottomSheet(
    mediaStorage: MediaStorage,
    mainVm: MainDataViewModel,
    sheetModel: MALBottomSheetModel,
    onDismiss: () -> Unit
) {
    val media = remember(mediaStorage) { mediaStorage.media }
    val storage by mainVm.storageFlow.collectAsState()

    LaunchedEffect(mainVm.malUser, media.GUID) {
        if (mainVm.malUser == null)
            sheetModel.fetchMediaStateNonAuth(media)
        else
            sheetModel.fetchMediaState(mainVm, media)
    }

    TrackingBottomSheet(
        title = "MyAnimeList",
        loadingText = "Loading MAL data...",
        errorText = "Unable to load MAL data.",
        canSync = mainVm.malUser != null,
        sheetModel = sheetModel,
        onDismiss = onDismiss,
        onSync = { malData ->
            MALTracking.syncMALProgress(
                mediaStorage,
                storage.watchedList,
                malData,
                mainVm.malApiClient,
                mainVm.malUser
            )
        },
        onAfterSync = { sheetModel.fetchMediaState(mainVm, media).join() }
    ) { malData ->
        if (malData.isNotEmpty()) {
            malData.sortedBy { it.id }.forEach { malMedia ->
                MALMediaComponent(mainVm.malUser, malMedia, !sheetModel.isLoading) {
                    sheetModel.updateRemoteStatus(mainVm, it, media)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
