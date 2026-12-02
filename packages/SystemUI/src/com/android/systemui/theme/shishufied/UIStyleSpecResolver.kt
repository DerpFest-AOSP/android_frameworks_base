package com.android.systemui.theme.shishufied

import android.content.res.Resources
import com.android.internal.R
import com.android.systemui.monet.PureColorPaletteSpec
import com.google.ux.material.libmonet.hct.Hct

object UIStyleSpecResolver {

    fun resolve(uiStyleResources: Resources): UIStyleSpec = UIStyleSpec(
        uiStyleLightColor = uiStyleResources.getColor(
            R.color.uistyle_color_light, null),
        uiStyleDarkColor = uiStyleResources.getColor(
            R.color.uistyle_color_dark, null),
        uiStyleColorProfile = UIStyleColorProfile.fromValue(
            uiStyleResources.getInteger(R.integer.uistyle_color_profile)),
    )

    fun injectNeutralSeed(
        uiStyleResources: Resources,
        pureColorSpec: PureColorPaletteSpec,
        uiStyleIsNightMode: Boolean,
    ): PureColorPaletteSpec {
        val spec = resolve(uiStyleResources)
        if (!spec.uiStyleColorProfile.usesUIStyleIn(uiStyleIsNightMode)) {
            return pureColorSpec
        }
        val uiStyleNeutral = if (uiStyleIsNightMode) {
            spec.uiStyleDarkColor
        } else {
            spec.uiStyleLightColor
        }
        return pureColorSpec.withNeutralSeed(
            uiStyleNeutral,
            Hct.fromInt(uiStyleNeutral).chroma,
            uiStyleNeutral,
        )
    }
}