package moe.styx.common.compose.components.misc

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.get
import com.russhwolf.settings.set
import moe.styx.common.compose.components.misc.Toggles.settingsContainer
import moe.styx.common.compose.navigation.rememberNavigatorScreenModel
import moe.styx.common.compose.settings
import moe.styx.common.compose.utils.LocalGlobalNavigator
import moe.styx.common.compose.utils.LocalIsTv
import moe.styx.common.compose.viewmodels.MainDataViewModel
import moe.styx.common.extension.eqI

@Composable
fun ServerSelection() {
    val nav = LocalGlobalNavigator.current
    val sm = nav.rememberNavigatorScreenModel("main-vm") { MainDataViewModel() }
    val storage by sm.storageFlow.collectAsState()
    var selectedServerString by remember { mutableStateOf(settings["selected-server", ""]) }
    Text("Server Selector", Modifier.padding(10.dp, 5.dp), style = MaterialTheme.typography.titleLarge)
    Column(Modifier.settingsContainer()) {
        ServerItem("Main", "DE", selectedServerString.isBlank() || storage.proxyServerList.isEmpty()) {
            settings["selected-server"] = "".also { selectedServerString = it }
        }
        storage.proxyServerList.forEach { server ->
            ServerItem(server.name, server.country, selectedServerString eqI server.name) {
                settings["selected-server"] = server.name.also { selectedServerString = server.name }
            }
        }
    }
}

@Composable
fun ServerItem(name: String, country: String, isSelected: Boolean, onSelect: () -> Unit) {
    val isTv = LocalIsTv.current

    TvSelectableSurface(
        onActivate = onSelect,
        modifier = Modifier.fillMaxWidth().padding(6.dp, 4.dp),
        nonTvElevation = 1.dp,
        nonTvTonalElevation = 1.dp,
        nonTvShadowElevation = 1.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                isSelected,
                onClick = if (isTv) null else onSelect,
                modifier = Modifier.focusProperties { canFocus = !isTv }
            )
            Text(name, modifier = Modifier.weight(1f))
            Text(country, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
