package moe.styx.common.compose.components.about.sections

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BuildCircle
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import moe.styx.common.compose.AppConfig
import moe.styx.common.compose.components.about.BasicChip
import moe.styx.common.compose.components.misc.deviceTypeIcon
import moe.styx.common.data.DeviceInfo

@Composable
internal fun AppSection(config: AppConfig, deviceInfo: DeviceInfo) {
    val chipColor = MaterialTheme.colorScheme.tertiaryContainer.copy(0.7f)
    Row(Modifier.fillMaxWidth()) {
        BasicChip("Version: ${config.appVersion}", icon = Icons.Default.BuildCircle, "Version", chipColor)
        val deviceString = deviceInfo.osVersion?.let { if (it.isBlank()) null else "${deviceInfo.os} ($it)" } ?: deviceInfo.os
        BasicChip(
            "OS: $deviceString",
            icon = deviceTypeIcon(deviceInfo.type),
            "Device",
            chipColor,
        )
    }
    if (!deviceInfo.jvm.isNullOrBlank()) {
        val jvmString = deviceInfo.jvm?.let { jvm ->
            val jvmVersion = deviceInfo.jvmVersion
            if (!jvmVersion.isNullOrBlank() && !jvm.contains(jvmVersion))
                "$jvm ($jvmVersion)"
            else
                jvm
        }
        BasicChip("JVM: $jvmString", icon = Icons.Default.Coffee, "Java VM", chipColor)
    }
}
