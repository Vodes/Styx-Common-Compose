package moe.styx.common.compose.components.misc

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import moe.styx.common.compose.utils.LocalIsTv

@Composable
fun TextWithCheckBox(title: String, value: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onUpdate: (Boolean) -> Unit = {}) {
    val isTv = LocalIsTv.current

    TvSelectableSurface(
        onActivate = { onUpdate(!value) },
        modifier = modifier,
        enabled = enabled,
        tvFocusedElevation = 3.dp,
        tvUnfocusedElevation = 1.dp,
        nonTvElevation = 3.dp
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Checkbox(
                checked = value, enabled = enabled, onCheckedChange = if (isTv) null else { updated -> onUpdate(updated) },
                modifier = Modifier.focusProperties {
                    canFocus = false
                }
            )
        }
    }
}
