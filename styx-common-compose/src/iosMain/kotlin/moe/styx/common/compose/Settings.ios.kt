package moe.styx.common.compose

import com.russhwolf.settings.Settings

actual val settings: Settings by lazy { Settings() }
