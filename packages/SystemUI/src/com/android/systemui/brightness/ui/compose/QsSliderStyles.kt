/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.brightness.ui.compose

import android.database.ContentObserver
import android.graphics.BlurMaskFilter
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.qs.panels.shared.model.QsTileStyle
import com.android.systemui.qs.ui.compose.rememberContrastColorOn
import com.android.systemui.res.R

/**
 * Track and thumb sizes for a slider look.
 *
 * Adapted from Resurrected Remix slider chrome (Apache-2.0). Colors come from the current
 * Material theme. [hideTrackIcon] moves the glyph out beside the track. Tall tracks keep it inside.
 */
data class QsSliderMetrics(
    val trackHeight: Dp,
    val thumbWidth: Dp,
    val thumbHeight: Dp,
    val verticalPadding: Dp,
    val hideTrackIcon: Boolean,
)

fun QsTileStyle.sliderMetrics(): QsSliderMetrics? =
    when (this) {
        QsTileStyle.STOCK -> null
        QsTileStyle.NEON -> QsSliderMetrics(6.dp, 22.dp, 22.dp, 10.dp, hideTrackIcon = true)
        QsTileStyle.BENTO -> QsSliderMetrics(52.dp, 4.dp, 60.dp, 0.dp, hideTrackIcon = false)
        QsTileStyle.BLUEPRINT -> QsSliderMetrics(2.dp, 2.dp, 26.dp, 10.dp, hideTrackIcon = true)
        QsTileStyle.DUO -> QsSliderMetrics(52.dp, 4.dp, 32.dp, 0.dp, hideTrackIcon = true)
        QsTileStyle.SOFT -> QsSliderMetrics(18.dp, 30.dp, 30.dp, 8.dp, hideTrackIcon = true)
        QsTileStyle.SHAPES -> QsSliderMetrics(52.dp, 4.dp, 64.dp, 0.dp, hideTrackIcon = false)
    }

fun QsTileStyle.neonTrack(): Boolean = this == QsTileStyle.NEON

/**
 * Gap between a side glyph and the track, or null when the glyph stays inside the track.
 * Neon, Blueprint, and Soft are too thin to hold an icon. Duo keeps the glyph in its own segment.
 */
fun QsTileStyle.sliderSideIconGap(): Dp? =
    when (this) {
        QsTileStyle.DUO -> 3.dp
        QsTileStyle.NEON,
        QsTileStyle.BLUEPRINT,
        QsTileStyle.SOFT -> 14.dp
        else -> null
    }

/** Reads and observes [Settings.System.QS_SLIDER_STYLE]. */
@Composable
fun rememberQsSliderStyle(): QsTileStyle {
    val context = LocalContext.current
    val contentResolver = context.contentResolver

    fun readStyle(): QsTileStyle {
        return try {
            QsTileStyle.of(
                Settings.System.getIntForUser(
                    contentResolver,
                    Settings.System.QS_SLIDER_STYLE,
                    QsTileStyle.STOCK.value,
                    UserHandle.USER_CURRENT,
                )
            )
        } catch (_: Throwable) {
            QsTileStyle.STOCK
        }
    }

    var style by remember { mutableStateOf(readStyle()) }

    DisposableEffect(contentResolver) {
        style = readStyle()
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    context.mainExecutor.execute { style = readStyle() }
                }
            }
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.QS_SLIDER_STYLE),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        onDispose { contentResolver.unregisterContentObserver(observer) }
    }
    return style
}

/**
 * Keeps a look's inactive track and lets the active part show a gradient drawn underneath.
 * The thumb takes the gradient's end color.
 */
fun SliderColors.gradientActiveTrack(end: Color): SliderColors =
    copy(
        activeTrackColor = Color.Transparent,
        thumbColor = end,
        disabledThumbColor = end.copy(alpha = .38f),
    )

/** Slider colors for [style], or null to keep the stock slider colors. */
@Composable
fun qsSliderColors(style: QsTileStyle): SliderColors? {
    val scheme = MaterialTheme.colorScheme
    val surface = LocalAndroidColorScheme.current.surfaceEffect1
    val vivid = scheme.primary
    return when (style) {
        QsTileStyle.STOCK -> null
        QsTileStyle.NEON,
        QsTileStyle.BENTO,
        QsTileStyle.SHAPES,
        QsTileStyle.BLUEPRINT,
        QsTileStyle.DUO,
        QsTileStyle.SOFT -> {
            val inactive =
                when (style) {
                    QsTileStyle.BLUEPRINT -> scheme.onSurface.copy(alpha = .25f)
                    QsTileStyle.DUO -> scheme.onSurface.copy(alpha = .07f)
                    QsTileStyle.SOFT -> surface
                    else -> scheme.onSurface.copy(alpha = .1f)
                }
            val active = if (style == QsTileStyle.DUO) vivid.copy(alpha = .3f) else vivid
            val tick =
                if (style == QsTileStyle.BENTO || style == QsTileStyle.SHAPES) {
                    scheme.onPrimary
                } else {
                    scheme.onSurface
                }
            SliderDefaults.colors()
                .copy(
                    thumbColor = vivid,
                    disabledThumbColor = vivid.copy(alpha = .38f),
                    activeTrackColor = active,
                    inactiveTrackColor = inactive,
                    disabledActiveTrackColor = active.copy(alpha = active.alpha * .38f),
                    disabledInactiveTrackColor = inactive,
                    activeTickColor = tick,
                    inactiveTickColor = scheme.onSurface,
                    disabledActiveTickColor = tick.copy(alpha = .38f),
                    disabledInactiveTickColor = scheme.onSurface.copy(alpha = .38f),
                )
        }
    }
}

fun qsBrightnessDimensions(
    style: QsTileStyle,
    default: BrightnessSliderDimensions,
): BrightnessSliderDimensions {
    val metrics = style.sliderMetrics() ?: return default
    return default.copy(
        iconSize = if (metrics.hideTrackIcon) DpSize.Zero else default.iconSize,
        thumbHeight = metrics.thumbHeight,
        thumbWidth = metrics.thumbWidth,
        trackHeight = metrics.trackHeight,
        verticalPadding = metrics.verticalPadding,
    )
}

/** Stadium corners for a look. The stock slider keeps [shapeMode]. */
fun qsSliderTrackCorner(style: QsTileStyle, shapeMode: Int, trackHeight: Dp): Dp =
    if (style.sliderMetrics() == null) qsSliderTrackCornerSize(shapeMode) else trackHeight / 2

/** Accent glow behind a neon track. */
fun Modifier.sliderNeonGlow(color: Color): Modifier =
    drawBehind {
        val paint =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 4.dp.toPx()
                this.color = color.copy(alpha = .55f).toArgb()
                maskFilter = BlurMaskFilter(8.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
        val radius = size.minDimension / 2f
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, radius, radius, paint)
        }
    }

/**
 * Outline for a volume track that keeps its normal thickness. The brightness bar is already
 * resized, so it only needs the neon glow.
 */
@Composable
fun Modifier.qsSliderTrackDecoration(style: QsTileStyle, accent: Color? = null): Modifier {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val ink = accent ?: scheme.primary
    return when (style) {
        QsTileStyle.NEON -> this.sliderNeonGlow(ink).border(1.5.dp, ink, shape)
        QsTileStyle.BLUEPRINT ->
            this.border(
                1.dp,
                if (accent != null) accent.copy(alpha = .7f) else scheme.onSurface.copy(alpha = .28f),
                shape,
            )
        QsTileStyle.SOFT -> this.border(1.dp, scheme.onSurface.copy(alpha = .08f), shape)
        else -> this
    }
}

/** Sun beside the brightness slider, or in its own accent segment for Duo. */
@Composable
fun QsBrightnessSliderFrame(
    style: QsTileStyle,
    accent: Color? = null,
    accentBrush: Brush? = null,
    content: @Composable () -> Unit,
) {
    val gap = style.sliderSideIconGap()
    if (gap == null) {
        content()
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
        modifier =
            Modifier.fillMaxWidth()
                .then(if (style != QsTileStyle.DUO) Modifier.padding(start = 8.dp) else Modifier),
    ) {
        QsSliderSideIcon(style, accent, accentBrush) {
            Icon(
                painter = painterResource(R.drawable.ic_brightness_full),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        }
        Box(modifier = Modifier.weight(1f)) { content() }
    }
}

/**
 * Glyph beside a thin slider track. Neon, Blueprint, and Soft draw it in the accent. Duo draws it
 * in the accent segment. The icon uses [LocalContentColor], so it stays readable on that fill.
 */
@Composable
fun QsSliderSideIcon(
    style: QsTileStyle,
    accent: Color? = null,
    accentBrush: Brush? = null,
    onClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val ink = rememberContrastColorOn(accent ?: scheme.primary)
    val click =
        if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    when (style) {
        QsTileStyle.NEON,
        QsTileStyle.BLUEPRINT,
        QsTileStyle.SOFT -> {
            val sun =
                accent
                    ?: if (style == QsTileStyle.NEON) scheme.primary
                    else scheme.onSurface.copy(alpha = .7f)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(22.dp).then(click),
            ) {
                CompositionLocalProvider(LocalContentColor provides sun) { icon() }
            }
        }
        QsTileStyle.DUO -> {
            val segment = RoundedCornerShape(18.dp, 6.dp, 6.dp, 18.dp)
            val onSegment = if (accent == null) scheme.onPrimary else ink
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(52.dp)
                        .then(
                            if (accentBrush != null) Modifier.background(accentBrush, segment)
                            else Modifier.background(accent ?: scheme.primary, segment)
                        )
                        .then(click),
            ) {
                CompositionLocalProvider(LocalContentColor provides onSegment) { icon() }
            }
        }
        else -> Unit
    }
}
