package com.android.systemui.theme.shishufied

import android.content.res.Resources
import com.android.internal.R
import com.android.systemui.monet.PureColorPaletteSpec

enum class PureColorPurity(val value: String) {
    LIGHT("LIGHT"), DARK("DARK"), BOTH("BOTH"), INHERIT("INHERIT");

    fun isPureIn(pureColorIsNightMode: Boolean): Boolean = when (this) {
        LIGHT -> !pureColorIsNightMode
        DARK -> pureColorIsNightMode
        BOTH, INHERIT -> true
    }

    companion object {
        fun parse(value: String?): PureColorPurity =
            entries.find { it.value == value } ?: INHERIT
    }
}

class PureColorSpecResolver(private val pureColorSettingsReader: PureColorSettingsReader) {

    fun resolve(
        pureColorResources: Resources,
        wallpaperSeedColor: Int,
    ): PureColorPaletteSpec {
        val pureColorAccentSource = pureColorSettingsReader.accentSource()
        // Un preset BOALS sólo manda cuando es el origen elegido. Si el usuario
        // cambió a wallpaper, sus claves siguen en el JSON y contaminarían
        // el terciario fallback.
        val preset = if (pureColorAccentSource == PureColorAccentSource.PURE_COLOR_BUNDLE)
            pureColorSettingsReader.preset()
        else null

        val pureColorSeedLight = when (pureColorAccentSource) {
            PureColorAccentSource.USER_COLOR ->
                pureColorSettingsReader.userColor()
                    ?: hex(pureColorResources.getColor(
                            com.android.internal.R.color.pure_color_accent, null))
            PureColorAccentSource.PURE_COLOR_BUNDLE ->
                preset?.pureColorAccent
                    ?: hex(pureColorResources.getColor(
                            com.android.internal.R.color.pure_color_accent, null))
            PureColorAccentSource.WALLPAPER -> hex(wallpaperSeedColor)
        }
        val pureColorPurity = PureColorPurity.parse(
            pureColorSettingsReader.userPurity() ?: preset?.pureColorPurity)
             // La spec es única para light y dark; SchemeBoals decide con isDark.
        val pureColorTertiaryPurity = PureColorPurity.parse(
            pureColorSettingsReader.userTertiaryPurity() ?: preset?.pureColorTertiaryPurity)


        val pureColorTertiaryDerived = pureColorSettingsReader.userTertiaryColor()
            ?: preset?.pureColorTertiary
            ?: derivePureColorTertiary(
                pureColorSeedLight,
                pureColorResources.getInteger(
                    com.android.internal.R.integer.pure_color_tertiary_hue_delta).toDouble(),
                0.65)

        val pureColorAccentAnchorTone = tone(pureColorSeedLight)
        val pureColorTertiaryAnchorTone = tone(pureColorTertiaryDerived)
        val pureColorAutoTone = 55.0

        val pureColorTonalGain = preset?.pureColorTonalGain?.toDoubleOrNull() ?: 1000.0
        val pureColorTonalHueShift = preset?.pureColorTonalHueShift?.toDoubleOrNull() ?: 0.0

        // Si el preset no declara la cadena, la calculamos desde el tone del seed.
        val pureColorTonalDrop = preset?.pureColorTonalDrop?.toDoubleOrNull()
            ?: (pureColorAccentAnchorTone - pureColorAutoTone)
        val pureColorTonalLift = preset?.pureColorTonalLift?.toDoubleOrNull()
            ?: (pureColorAutoTone - pureColorAccentAnchorTone)

        val pureColorTonal = Pair(
            pureColorTonalAccent(pureColorSeedLight, pureColorTonalHueShift, pureColorTonalGain / 100.0,
                    56.0, pureColorTonalDrop, pureColorTonalLift, false),
            pureColorTonalAccent(pureColorSeedLight, pureColorTonalHueShift, pureColorTonalGain / 100.0,
                    56.0, pureColorTonalDrop, pureColorTonalLift, true))

        return PureColorPaletteSpec(
            argb(pureColorSeedLight),
            argb(pureColorSeedLight),
            argb(pureColorTertiaryDerived),
            wallpaperSeedColor,
            pureColorAccentAnchorTone,
            pureColorTertiaryAnchorTone,
            pureColorResources.getInteger(
                com.android.internal.R.integer.pure_color_tertiary_hue_delta).toDouble(),
            0.65,
            0.0, // boalsNeutralChroma: gris real en Fase 1
            0, // boalsNeutralAnchorArgb: sin pin de background
            0.0, // boalsNeutralAnchorTone
        ).apply {
            pureColorPurityValue = pureColorPurity.value
            pureColorTertiaryPurityValue = pureColorTertiaryPurity.value
            pureColorTonalAccentLightArgb = pureColorTonal?.first?.let(::argb) ?: 0
            pureColorTonalAccentDarkArgb = pureColorTonal?.second?.let(::argb) ?: 0
            pureColorTonalAccentLightTone = pureColorTonal?.first?.let(::tone) ?: 0.0
            pureColorTonalAccentDarkTone = pureColorTonal?.second?.let(::tone) ?: 0.0
        }
    }
}
