package io.github.hypercopy.ui.framework

import io.github.hypercopy.Config

enum class AppColorMode(val value: String) {
    System(Config.COLOR_MODE_SYSTEM),
    Light(Config.COLOR_MODE_LIGHT),
    Dark(Config.COLOR_MODE_DARK),
}

fun appColorModeFromValue(value: String): AppColorMode = when (value) {
    Config.COLOR_MODE_LIGHT -> AppColorMode.Light
    Config.COLOR_MODE_DARK -> AppColorMode.Dark
    else -> AppColorMode.System
}
