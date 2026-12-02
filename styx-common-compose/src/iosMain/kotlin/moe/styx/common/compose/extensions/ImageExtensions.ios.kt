package moe.styx.common.compose.extensions

import okio.Path

internal actual fun Path.toKamelResourceData(): Any = "file:/$this"
