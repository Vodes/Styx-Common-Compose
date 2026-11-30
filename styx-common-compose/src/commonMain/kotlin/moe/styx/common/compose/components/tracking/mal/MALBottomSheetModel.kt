package moe.styx.common.compose.components.tracking.mal

import kotlinx.coroutines.launch
import moe.styx.common.compose.components.tracking.common.CommonMediaStatus
import moe.styx.common.compose.components.tracking.common.TrackingBottomSheetModel
import moe.styx.common.compose.components.tracking.common.trackingErrorMessage
import moe.styx.common.compose.extensions.minimalSearchString
import moe.styx.common.compose.navigation.screenModelScope
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.data.Media
import moe.styx.common.data.tmdb.decodeMapping
import moe.styx.libs.mal.JikanApiClient
import moe.styx.libs.mal.types.MALMedia

class MALBottomSheetModel : TrackingBottomSheetModel<List<MALMedia>>() {
    val malData = data

    fun fetchMediaStateNonAuth(media: Media) = screenModelScope.launch {
        runTrackingRequest {
            val mappings = media.decodeMapping()?.malMappings
            if (mappings.isNullOrEmpty()) {
                errorString = "No MyAnimeList ids found for: ${media.name}"
                return@runTrackingRequest
            }
            val result = JikanApiClient.searchMedia(media.minimalSearchString(), idsIn = mappings.map { it.remoteID }, filterOutUnnecessary = true)
            if (result.isSuccess)
                mutableData.emit(result.data)
            else
                errorString = trackingErrorMessage(result.readableMessage)
        }
    }

    override fun fetchMediaState(mainVm: MainDataViewModel, media: Media) = screenModelScope.launch {
        runTrackingRequest {
            val result = MALTracking.fetchMALTrackingData(media, mainVm.malApiClient, mainVm.malUser)
            mutableData.emit(result.getOrThrow())
        }
    }

    override fun updateRemoteStatus(mainVm: MainDataViewModel, status: CommonMediaStatus, media: Media) = screenModelScope.launch {
        runTrackingRequest {
            val result = MALTracking.updateRemoteStatus(status, mainVm.malApiClient, mainVm.malUser)
            if (result.success)
                fetchMediaState(mainVm, media).join()
            else
                errorString = trackingErrorMessage(result.message)
        }
    }
}
