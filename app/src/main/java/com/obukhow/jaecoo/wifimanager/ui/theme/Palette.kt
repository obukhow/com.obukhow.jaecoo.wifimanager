package com.obukhow.jaecoo.wifimanager.ui.theme

import android.graphics.Color

/** DiPlay chrome palette (dark automotive default). */
data class AppPalette(
    val background: Int,
    val surface: Int,
    val button: Int,
    val outline: Int,
    val primaryText: Int,
    val secondaryText: Int,
    val accent: Int,
    val onAccent: Int,
    val accentTrack: Int,
    val trackOff: Int,
    val success: Int,
    val warning: Int,
    val danger: Int,
    val ripple: Int,
    val focusRing: Int,
) {
    companion object {
        val DARK = AppPalette(
            background = Color.rgb(12, 17, 27),
            surface = Color.rgb(21, 30, 44),
            button = Color.rgb(31, 43, 61),
            outline = Color.rgb(42, 56, 75),
            primaryText = Color.rgb(241, 245, 252),
            secondaryText = Color.rgb(168, 182, 202),
            accent = Color.rgb(166, 200, 255),
            onAccent = Color.rgb(12, 17, 27),
            accentTrack = Color.rgb(50, 88, 140),
            trackOff = Color.rgb(42, 56, 75),
            success = Color.rgb(127, 205, 154),
            warning = Color.rgb(255, 196, 128),
            danger = Color.rgb(190, 45, 45),
            ripple = 0x336F9FD9.toInt(),
            focusRing = Color.rgb(166, 200, 255),
        )

        val LIGHT = AppPalette(
            background = Color.rgb(233, 238, 246),
            surface = Color.rgb(248, 250, 253),
            button = Color.rgb(220, 229, 241),
            outline = Color.rgb(167, 181, 199),
            primaryText = Color.rgb(28, 28, 30),
            secondaryText = Color.rgb(90, 100, 116),
            accent = Color.rgb(36, 90, 156),
            onAccent = Color.WHITE,
            accentTrack = Color.rgb(36, 90, 156),
            trackOff = Color.rgb(167, 181, 199),
            success = Color.rgb(40, 107, 63),
            warning = Color.rgb(122, 69, 0),
            danger = Color.rgb(155, 48, 48),
            ripple = 0x33245A9C.toInt(),
            focusRing = Color.rgb(36, 90, 156),
        )

        fun of(night: Boolean): AppPalette = if (night) DARK else LIGHT
    }
}
