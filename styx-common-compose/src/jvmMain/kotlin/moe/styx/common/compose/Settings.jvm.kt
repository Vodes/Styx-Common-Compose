package moe.styx.common.compose

import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import moe.styx.PreferenceDelegate

actual val settings: Settings by lazy {
    PreferencesSettings(PreferenceDelegate.delegate)
}
