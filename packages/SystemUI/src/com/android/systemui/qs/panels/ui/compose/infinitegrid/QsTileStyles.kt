/*
 * SPDX-FileCopyrightText: The Resurrected Remix Project
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.panels.ui.compose.infinitegrid

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Typeface
import android.service.quicksettings.Tile.STATE_ACTIVE
import android.service.quicksettings.Tile.STATE_INACTIVE
import android.text.TextUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.compose.interaction.rememberCancellablePressInteractionSource
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.qs.panels.shared.model.QsTileStyle
import com.android.systemui.qs.ui.compose.QsGradientColors
import com.android.systemui.qs.ui.compose.qsGradientBrush
import com.android.systemui.qs.panels.ui.compose.infinitegrid.CommonTileDefaults.longPressLabelSettings
import com.android.systemui.qs.panels.ui.viewmodel.AccessibilityUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Colors for [style], or null to keep the stock tile colors.
 *
 * Glow, outline, blob, and split-tile drawing below is adapted from Resurrected Remix
 * (Apache-2.0). Fills follow the current Material colors so light and dark themes both read.
 */
@Composable
@ReadOnlyComposable
internal fun styledTileColors(style: QsTileStyle, visualState: Int, iconOnly: Boolean): TileColors? {
    val scheme = MaterialTheme.colorScheme
    val surface = LocalAndroidColorScheme.current.surfaceEffect1
    val active = visualState == STATE_ACTIVE
    val colors =
        when (style) {
            QsTileStyle.STOCK -> return null
            QsTileStyle.NEON ->
                if (active) {
                    TileColors(
                        background = scheme.primary.copy(alpha = .1f),
                        iconBackground = Color.Transparent,
                        label = scheme.onSurface,
                        secondaryLabel = scheme.primary,
                        icon = scheme.primary,
                        outline = scheme.primary,
                    )
                } else {
                    TileColors(
                        background = scheme.onSurface.copy(alpha = .04f),
                        iconBackground = Color.Transparent,
                        label = scheme.onSurface,
                        secondaryLabel = scheme.onSurfaceVariant,
                        icon = scheme.onSurface.copy(alpha = .7f),
                        outline = scheme.onSurface.copy(alpha = .12f),
                    )
                }
            QsTileStyle.BENTO ->
                if (active) {
                    TileColors(
                        background = scheme.primary,
                        iconBackground = scheme.onPrimary.copy(alpha = .14f),
                        label = scheme.onPrimary,
                        secondaryLabel = scheme.onPrimary.copy(alpha = .8f),
                        icon = scheme.onPrimary,
                        outline = scheme.primary,
                    )
                } else {
                    TileColors(
                        background = surface,
                        iconBackground = scheme.onSurface.copy(alpha = .08f),
                        label = scheme.onSurface,
                        secondaryLabel = scheme.onSurfaceVariant,
                        icon = scheme.onSurface,
                        outline = scheme.onSurface,
                    )
                }
            QsTileStyle.BLUEPRINT ->
                TileColors(
                    background = if (active) scheme.primary.copy(alpha = .08f) else Color.Transparent,
                    iconBackground = Color.Transparent,
                    label = scheme.onSurface,
                    secondaryLabel = if (active) scheme.primary else scheme.onSurfaceVariant,
                    icon = if (active) scheme.primary else scheme.onSurface.copy(alpha = .7f),
                    outline = if (active) scheme.primary else scheme.onSurface.copy(alpha = .18f),
                )
            QsTileStyle.DUO -> {
                val segment = if (active) scheme.primary else scheme.onSurface.copy(alpha = .1f)
                val ink = if (active) scheme.onPrimary else scheme.onSurface
                TileColors(
                    background = if (iconOnly) segment else Color.Transparent,
                    iconBackground = if (iconOnly) Color.Transparent else segment,
                    label = scheme.onSurface,
                    secondaryLabel = if (active) scheme.primary else scheme.onSurfaceVariant,
                    icon = ink,
                    outline = Color.Transparent,
                )
            }
            QsTileStyle.SOFT ->
                TileColors(
                    background = surface,
                    iconBackground = Color.Transparent,
                    label = scheme.onSurface,
                    secondaryLabel = if (active) scheme.primary else scheme.onSurfaceVariant,
                    icon = if (active) scheme.primary else scheme.onSurface.copy(alpha = .75f),
                    outline = Color.Transparent,
                )
            QsTileStyle.SHAPES ->
                TileColors(
                    background = Color.Transparent,
                    iconBackground = if (active) scheme.primary else surface,
                    label = scheme.onSurface,
                    secondaryLabel = scheme.onSurfaceVariant,
                    icon = if (active) scheme.onPrimary else scheme.onSurface,
                    outline = if (active) scheme.primary else scheme.onSurfaceVariant,
                )
        }
    return when (visualState) {
        STATE_ACTIVE,
        STATE_INACTIVE -> colors
        else ->
            colors.copy(
                background =
                    if (colors.background.alpha == 0f) colors.background
                    else colors.background.copy(alpha = colors.background.alpha * .5f),
                iconBackground =
                    if (colors.iconBackground.alpha == 0f) colors.iconBackground
                    else colors.iconBackground.copy(alpha = colors.iconBackground.alpha * .5f),
                label = colors.label.copy(alpha = .38f),
                secondaryLabel = colors.secondaryLabel.copy(alpha = .38f),
                icon = colors.icon.copy(alpha = .38f),
                outline = colors.outline.copy(alpha = .38f),
            )
    }
}

private val MonoFont = FontFamily(Typeface.create("monospace", Typeface.NORMAL))

@Composable
@ReadOnlyComposable
internal fun blueprintLabelStyle(): TextStyle =
    TextStyle(
        fontFamily = MonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = .8.sp,
    )

@Composable
@ReadOnlyComposable
internal fun blueprintSecondaryStyle(): TextStyle =
    blueprintLabelStyle().copy(fontWeight = FontWeight.Normal, fontSize = 10.5.sp)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
@ReadOnlyComposable
internal fun bentoLabelStyle(): TextStyle =
    MaterialTheme.typography.titleSmallEmphasized.copy(fontWeight = FontWeight.Bold)

/** Fixed corner radius for a card look, or null to keep the user's tile shape. */
internal fun QsTileStyle.fixedCornerRadius(): Dp? =
    when (this) {
        QsTileStyle.NEON -> 20.dp
        QsTileStyle.BENTO -> 26.dp
        QsTileStyle.BLUEPRINT -> 10.dp
        QsTileStyle.DUO -> 20.dp
        QsTileStyle.SOFT -> 22.dp
        QsTileStyle.STOCK,
        QsTileStyle.SHAPES -> null
    }

/** Neon: a tight accent glow behind the tile while it is on. Drawn outside the tile clip. */
@Composable
internal fun Modifier.neonGlow(active: Boolean, radius: Dp, color: Color): Modifier {
    val glow = animateFloatAsState(if (active) 1f else 0f, label = "QSTileNeonGlow")
    return glowBehind(glow, color, .55f, 10.dp, radius)
}

private fun Modifier.glowBehind(
    glow: State<Float>,
    color: Color,
    alpha: Float,
    blur: Dp,
    radius: Dp,
): Modifier =
    drawWithCache {
        val paint =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                maskFilter = BlurMaskFilter(blur.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
        val r = radius.toPx()
        onDrawBehind {
            val strength = glow.value
            if (strength > 0f) {
                paint.color = color.copy(alpha = alpha * strength).toArgb()
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
                }
            }
        }
    }

/** Neon and Blueprint: a hairline that takes the accent while the tile is on. */
@Composable
internal fun Modifier.styleOutline(
    active: Boolean,
    shape: Shape,
    off: Color,
    width: Dp,
    accent: Color,
    accentBrush: Brush? = null,
): Modifier {
    val color by animateColorAsState(if (active) accent else off, label = "QSTileStyleOutline")
    return if (active && accentBrush != null) border(width, accentBrush, shape)
    else border(width, color, shape)
}

/**
 * Lets an active styled tile pick up [gradient] without giving up its own look.
 * Filled accents (Bento, the Shapes blob, the Duo segment) take the brush. Neon and Blueprint
 * keep a translucent wash and a gradient hairline. Soft keeps its surface and only tints it.
 */
internal fun TileColors.withActiveGradient(
    style: QsTileStyle,
    gradient: QsGradientColors,
    onGradient: Color,
    iconOnly: Boolean,
): TileColors {
    val solid = qsGradientBrush(gradient.start, gradient.end)
    return when (style) {
        QsTileStyle.BENTO ->
            copy(
                backgroundBrush = solid,
                label = onGradient,
                secondaryLabel = onGradient.copy(alpha = .8f),
                icon = onGradient,
            )
        QsTileStyle.SHAPES -> copy(iconBackgroundBrush = solid, icon = onGradient)
        QsTileStyle.DUO ->
            if (iconOnly) {
                copy(backgroundBrush = solid, icon = onGradient)
            } else {
                copy(
                    iconBackgroundBrush = solid,
                    icon = onGradient,
                    secondaryLabel = gradient.end,
                )
            }
        QsTileStyle.NEON ->
            copy(
                backgroundBrush = gradient.wash(.14f),
                icon = gradient.end,
                secondaryLabel = gradient.start,
                outline = gradient.end,
            )
        QsTileStyle.BLUEPRINT ->
            copy(
                backgroundBrush = gradient.wash(.1f),
                icon = gradient.end,
                secondaryLabel = gradient.start,
                outline = gradient.end,
            )
        QsTileStyle.SOFT ->
            copy(
                background = lerp(background, gradient.mid, .45f),
                icon = gradient.end,
                secondaryLabel = gradient.end,
            )
        QsTileStyle.STOCK -> this
    }
}

private fun QsGradientColors.wash(alpha: Float): Brush =
    Brush.horizontalGradient(listOf(start.copy(alpha = alpha), end.copy(alpha = alpha)))

/**
 * Soft, off: a dark shadow down-right and a light one up-left. Drawn outside the tile clip, and
 * cut out of the tile face so the fill stays flat.
 */
@Composable
internal fun Modifier.softRaise(pressed: Boolean, shape: Shape): Modifier {
    val raise by animateFloatAsState(if (pressed) 0f else 1f, label = "QSTileSoftRaise")
    val shadow = MaterialTheme.colorScheme.onSurface
    val highlight = Color.White
    return drawWithCache {
        val path =
            Path()
                .apply {
                    addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache))
                }
                .asAndroidPath()
        val paint =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                maskFilter = BlurMaskFilter(7.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
        val offset = 4.dp.toPx()
        onDrawBehind {
            if (raise <= 0f) return@onDrawBehind
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                native.save()
                native.clipOutPath(path)
                paint.color = shadow.copy(alpha = .45f * raise).toArgb()
                native.save()
                native.translate(offset, offset)
                native.drawPath(path, paint)
                native.restore()
                paint.color = highlight.copy(alpha = .55f * raise).toArgb()
                native.save()
                native.translate(-offset * .8f, -offset * .8f)
                native.drawPath(path, paint)
                native.restore()
                native.restore()
            }
        }
    }
}

/** Soft, on: the same shadows pulled inside the edges so the tile looks pressed in. */
@Composable
internal fun Modifier.softInset(pressed: Boolean, shape: Shape): Modifier {
    val press by animateFloatAsState(if (pressed) 1f else 0f, label = "QSTileSoftInset")
    val shadow = MaterialTheme.colorScheme.onSurface
    val highlight = Color.White
    return drawWithCache {
        val tile =
            Path()
                .apply {
                    addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache))
                }
                .asAndroidPath()
        val frame =
            android.graphics.Path().apply {
                val grow = 24.dp.toPx()
                addRect(
                    -grow,
                    -grow,
                    size.width + grow,
                    size.height + grow,
                    android.graphics.Path.Direction.CW,
                )
                op(tile, android.graphics.Path.Op.DIFFERENCE)
            }
        val paint =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                maskFilter = BlurMaskFilter(6.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
        val offset = 4.dp.toPx()
        onDrawWithContent {
            if (press > 0f) {
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.save()
                    native.clipPath(tile)
                    paint.color = shadow.copy(alpha = .55f * press).toArgb()
                    native.save()
                    native.translate(offset, offset)
                    native.drawPath(frame, paint)
                    native.restore()
                    paint.color = highlight.copy(alpha = .4f * press).toArgb()
                    native.translate(-offset * .8f, -offset * .8f)
                    native.drawPath(frame, paint)
                    native.restore()
                }
            }
            drawContent()
        }
    }
}

/** Lobes and depth of the badge an on tile takes in Shapes, stable per label. */
private val ShapeLobes = listOf(8 to .07f, 4 to .13f, 6 to .09f, 12 to .045f, 5 to .1f)

/** A circle whose edge bulges into [lobes] soft lobes, [depth] of its radius deep. */
internal fun blobPath(width: Float, height: Float, lobes: Int, depth: Float, path: Path) {
    path.reset()
    val cx = width / 2f
    val cy = height / 2f
    val base = minOf(cx, cy) / (1f + depth)
    val steps = 96
    for (i in 0 until steps) {
        val angle = i * 2.0 * PI / steps
        val r = base * (1f + depth * cos(lobes * angle).toFloat())
        val x = cx + r * sin(angle).toFloat()
        val y = cy - r * cos(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

/** Shapes: a circle that grows lobes while on, with its label underneath. */
@Composable
internal fun ShapeTileContent(
    label: String,
    iconProvider: Context.() -> Icon,
    colors: TileColors,
    active: Boolean,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
) {
    val (lobes, depth) = ShapeLobes[Math.floorMod(label.hashCode(), ShapeLobes.size)]
    val morph by animateFloatAsState(if (active) 1f else 0f, label = "QSTileShapeMorph")
    val fill by animateColorAsState(colors.iconBackground, label = "QSTileShapeColor")
    val path = remember { Path() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                iconModifier.size(52.dp).drawBehind {
                    blobPath(size.width, size.height, lobes, depth * morph, path)
                    val brush = colors.iconBackgroundBrush
                    if (brush != null) drawPath(path, brush) else drawPath(path, fill)
                },
        ) {
            SmallTileContent(iconProvider = iconProvider, color = colors.icon, size = { iconSize })
        }
        BasicText(
            text = label,
            style =
                TextStyle(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                ),
            color = { colors.label },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
        )
    }
}

/**
 * Duo: a large tile split in two. The icon segment is the toggle on dual-target tiles and takes
 * the accent while the tile is on.
 */
@Composable
internal fun DuoTileContent(
    label: String,
    secondaryLabel: String?,
    iconProvider: Context.() -> Icon,
    colors: TileColors,
    radius: Dp,
    accessibilityUiState: AccessibilityUiState?,
    toggleClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    labelStyle: TextStyle? = null,
    secondaryLabelStyle: TextStyle? = null,
) {
    val segment by animateColorAsState(colors.iconBackground, label = "QSTileDuoSegment")
    val plate = MaterialTheme.colorScheme.onSurface.copy(alpha = .06f)
    val longPressLabel = longPressLabelSettings().takeIf { onLongClick != null }
    val toggleInteractionSource = rememberCancellablePressInteractionSource()
    val toggleLongClick =
        onLongClick?.let { onLongClick ->
            {
                onLongClick()
                // The long click action may open a new window before the pointer is released,
                // in which case the clickable never receives the up event and the ripple stays
                // visible. End the press explicitly.
                toggleInteractionSource.cancelActivePresses()
            }
        }
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = modifier.fillMaxSize()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.fillMaxHeight()
                    .width(CommonTileDefaults.ToggleTargetSize)
                    .clip(RoundedCornerShape(radius, 6.dp, 6.dp, radius))
                    .drawBehind {
                        val brush = colors.iconBackgroundBrush
                        if (brush != null) drawRect(brush) else drawRect(segment)
                    }
                    .then(
                        if (toggleClick == null) {
                            Modifier
                        } else {
                            Modifier.combinedClickable(
                                    onClick = toggleClick,
                                    onLongClick = toggleLongClick,
                                    onLongClickLabel = longPressLabel,
                                    hapticFeedbackEnabled = false,
                                    interactionSource = toggleInteractionSource,
                                )
                                .semantics {
                                    accessibilityUiState?.let {
                                        contentDescription = it.contentDescription
                                        stateDescription = it.stateDescription
                                        it.toggleableState?.let { state -> toggleableState = state }
                                    }
                                    role = Role.Switch
                                }
                        }
                    ),
        ) {
            SmallTileContent(
                iconProvider = iconProvider,
                color = colors.icon,
                size = { CommonTileDefaults.LargeTileIconSize },
                modifier = iconModifier,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp, radius, radius, 6.dp))
                    .drawBehind { drawRect(plate) }
                    .padding(horizontal = 12.dp),
        ) {
            LargeTileLabels(
                label = label,
                secondaryLabel = secondaryLabel?.takeIf { !TextUtils.isEmpty(it) },
                colors = colors,
                accessibilityUiState = accessibilityUiState,
                labelStyle = labelStyle,
                secondaryLabelStyle = secondaryLabelStyle,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
