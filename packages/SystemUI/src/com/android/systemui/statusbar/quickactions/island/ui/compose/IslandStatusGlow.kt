/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.island.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.android.systemui.qs.composefragment.ColorOSEdgeSweep
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings.observeDynamicIslandFeatureEnabled
import com.android.systemui.statusbar.quickactions.island.shared.DynamicIslandFeatureSettings.readDynamicIslandFeatureEnabled

/**
 * Runs the light of the ColorOS media card once round the edge of the island each time [trigger]
 * changes, which is also when the island first shows. A trigger that already played stays
 * finished while the island is removed with the shade and put back. A change that arrives while
 * a sweep is still running fades that sweep out before the next one starts. The same
 * [ColorOSEdgeSweep] the card uses, with [capsule] to follow the soft ends of the island instead
 * of a rounded rectangle of [corner]. With [clipToCapsule] the light is cut at a capsule of the
 * size of the modified box, for an island that is not clipped itself. Nothing is drawn while the
 * status glow switch of the island is off.
 */
@Composable
internal fun Modifier.islandStatusGlow(
    trigger: Any?,
    corner: Dp,
    capsule: Boolean = false,
    clipToCapsule: Boolean = false,
    startAngle: Float = 0.25f,
): Modifier {
    val enabled = rememberIslandStatusGlow()
    val sweep = remember { runCatching { ColorOSEdgeSweep() }.getOrNull() }
    val progress = remember { Animatable(1f) }
    val restartAlpha = remember { Animatable(1f) }
    val glowEnabled by rememberUpdatedState(enabled)

    // The island leaves composition with the status bar, so this has to outlive the modifier.
    // Marking on dispose covers a sweep that was cancelled when the shade opened. The switch
    // being off does not count, so turning it on later still plays the current trigger.
    DisposableEffect(trigger) {
        onDispose {
            if (trigger != null && glowEnabled) IslandGlowPlayback.markPlayed(trigger)
        }
    }

    LaunchedEffect(trigger, enabled) {
        if (!enabled || sweep == null || trigger == null) return@LaunchedEffect
        if (IslandGlowPlayback.alreadyPlayed(trigger)) return@LaunchedEffect
        if (progress.value < 1f) {
            restartAlpha.animateTo(0f, tween(RESTART_FADE_MS))
        }
        sweep.setStartAngle(startAngle)
        progress.snapTo(0f)
        restartAlpha.snapTo(1f)
        progress.animateTo(1f, tween(ColorOSEdgeSweep.DURATION_MS, easing = LinearEasing))
        IslandGlowPlayback.markPlayed(trigger)
    }

    if (!enabled || sweep == null) return this
    return drawWithContent {
        drawContent()
        val p = progress.value
        val opacity = restartAlpha.value.coerceIn(0f, 1f)
        if (p < 1f && opacity > 0f) {
            sweep.setProgress(p, opacity)
            val radius = minOf(corner.toPx(), size.minDimension / 2)
            val drawSweep: DrawScope.() -> Unit = {
                drawIntoCanvas {
                    sweep.draw(
                        it.nativeCanvas,
                        size.width.toInt(),
                        size.height.toInt(),
                        radius,
                        capsule,
                    )
                }
            }
            if (clipToCapsule) {
                val shape =
                    Path().apply {
                        addRoundRect(
                            RoundRect(
                                0f,
                                0f,
                                size.width,
                                size.height,
                                CornerRadius(size.minDimension / 2),
                            )
                        )
                    }
                clipPath(shape) { drawSweep() }
            } else {
                drawSweep()
            }
        }
    }
}

/** Whether the island plays the status glow; on unless the user turns it off, live. */
@Composable
private fun rememberIslandStatusGlow(): Boolean {
    val context = LocalContext.current
    val key = DynamicIslandFeatureSettings.STATUS_GLOW
    val initial =
        remember(context) { context.contentResolver.readDynamicIslandFeatureEnabled(key, true) }
    val flow = remember(context) { observeDynamicIslandFeatureEnabled(context, key, true) }
    val enabled by flow.collectAsState(initial = initial)
    return enabled
}

private const val RESTART_FADE_MS = 100

/**
 * The last trigger each chip already swept for. Composition state is lost while the shade hides
 * the status bar, and one entry per chip is enough to tell a return of the same chip from a new
 * track or call.
 */
private object IslandGlowPlayback {
    private val played = mutableMapOf<Any, Any>()

    fun alreadyPlayed(trigger: Any): Boolean = played[owner(trigger)] == trigger

    fun markPlayed(trigger: Any) {
        played[owner(trigger)] = trigger
    }

    private fun owner(trigger: Any): Any = (trigger as? Pair<*, *>)?.first ?: trigger
}
