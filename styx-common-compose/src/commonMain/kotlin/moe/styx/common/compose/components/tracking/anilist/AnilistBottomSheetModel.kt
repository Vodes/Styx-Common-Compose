package moe.styx.common.compose.components.tracking.anilist

import kotlinx.coroutines.launch
import moe.styx.common.compose.components.tracking.common.CommonMediaStatus
import moe.styx.common.compose.components.tracking.common.TrackingBottomSheetModel
import moe.styx.common.compose.components.tracking.common.trackingErrorMessage
import moe.styx.common.compose.navigation.screenModelScope
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.data.Media

class AnilistBottomSheetModel : TrackingBottomSheetModel<AlTrackingData>() {
    val anilistData = data

    override fun fetchMediaState(mainVm: MainDataViewModel, media: Media) = screenModelScope.launch {
        runTrackingRequest {
            val result = AnilistTracking.fetchAnilistTrackingData(media, mainVm.anilistApiClient, mainVm.anilistUser)
            mutableData.emit(result.getOrThrow())
        }
    }

    override fun updateRemoteStatus(mainVm: MainDataViewModel, status: CommonMediaStatus, media: Media) = screenModelScope.launch {
        runTrackingRequest {
            val result = AnilistTracking.updateRemoteStatus(status, mainVm.anilistApiClient, mainVm.anilistUser)
            if (result.success)
                fetchMediaState(mainVm, media).join()
            else
                errorString = trackingErrorMessage(result.message)
        }
    }
}
