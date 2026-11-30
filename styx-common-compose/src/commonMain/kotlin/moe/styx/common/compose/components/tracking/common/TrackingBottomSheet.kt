package moe.styx.common.compose.components.tracking.common

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dokar.sonner.ToastType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import moe.styx.common.compose.components.buttons.IconButtonWithTooltip
import moe.styx.common.compose.navigation.ScreenModel
import moe.styx.common.compose.navigation.screenModelScope
import moe.styx.common.compose.utils.LocalToaster
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.data.Media

abstract class TrackingBottomSheetModel<T> : ScreenModel {
    var errorString by mutableStateOf<String?>(null)
    var isLoading by mutableStateOf(true)

    private val requests = TrackingSheetRequests({ isLoading = it }, { errorString = it })

    protected val mutableData = MutableStateFlow<T?>(null)
    internal val data = mutableData.stateIn(screenModelScope, SharingStarted.WhileSubscribed(2000), null)

    abstract fun fetchMediaState(mainVm: MainDataViewModel, media: Media): Job

    abstract fun updateRemoteStatus(mainVm: MainDataViewModel, status: CommonMediaStatus, media: Media): Job

    internal suspend fun runTrackingRequest(action: suspend () -> Unit) =
        requests.run(action)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> TrackingBottomSheet(
    title: String,
    loadingText: String,
    errorText: String,
    canSync: Boolean,
    sheetModel: TrackingBottomSheetModel<T>,
    onDismiss: () -> Unit,
    onSync: suspend (T) -> CommonTrackingResult,
    onAfterSync: suspend () -> Unit,
    content: @Composable ColumnScope.(T) -> Unit
) {
    val toaster = LocalToaster.current
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val data by sheetModel.data.collectAsState()

    LaunchedEffect(sheetModel.errorString) {
        val error = sheetModel.errorString
        if (!error.isNullOrBlank()) {
            toaster.show(error, type = ToastType.Error)
            sheetModel.errorString = null
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val currentData = data
            if (currentData == null) {
                Text(
                    if (sheetModel.isLoading) loadingText else errorText,
                    style = MaterialTheme.typography.headlineMedium
                )
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.padding(10.dp, 3.dp).weight(1f), style = MaterialTheme.typography.headlineMedium)
                    if (sheetModel.isLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier.padding(7.dp, 3.dp).width(25.dp),
                            trackColor = MaterialTheme.colorScheme.surfaceColorAtElevation(12.dp)
                        )
                    }
                    if (canSync) {
                        IconButtonWithTooltip(Icons.Default.Sync, "Sync progress", modifier = Modifier.padding(5.dp, 0.dp)) {
                            scope.launch {
                                sheetModel.runTrackingRequest {
                                    val result = onSync(currentData)
                                    if (!result.success) {
                                        sheetModel.errorString = trackingErrorMessage(result.message)
                                    } else {
                                        delay(300)
                                        onAfterSync()
                                    }
                                }
                            }
                        }
                    }
                }
                content(currentData)
            }
        }
    }
}
