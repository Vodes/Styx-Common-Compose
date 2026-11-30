package moe.styx.common.compose.components.tracking.anilist

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.components.tracking.common.TrackingBottomSheet
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.compose.viewmodels.MediaStorage

@Composable
fun AnilistBottomSheet(
    mediaStorage: MediaStorage,
    mainVm: MainDataViewModel,
    sheetModel: AnilistBottomSheetModel,
    onDismiss: () -> Unit
) {
    val media = remember(mediaStorage) { mediaStorage.media }
    val storage by mainVm.storageFlow.collectAsState()

    LaunchedEffect(mainVm.anilistUser, media.GUID) {
        sheetModel.fetchMediaState(mainVm, media)
    }

    TrackingBottomSheet(
        title = "AniList",
        loadingText = "Loading AniList data...",
        errorText = "Unable to load AniList data.",
        canSync = mainVm.anilistUser != null,
        sheetModel = sheetModel,
        onDismiss = onDismiss,
        onSync = { anilistData ->
            AnilistTracking.syncAnilistProgress(
                mediaStorage,
                storage.watchedList,
                anilistData,
                mainVm.anilistApiClient,
                mainVm.anilistUser
            )
        },
        onAfterSync = { sheetModel.fetchMediaState(mainVm, media).join() }
    ) { anilistData ->
        anilistData.entries.forEach { mappedMedia ->
            AnilistMediaComponent(mainVm.anilistUser, mappedMedia.key, mappedMedia.value, !sheetModel.isLoading) {
                sheetModel.updateRemoteStatus(mainVm, it, media)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}
