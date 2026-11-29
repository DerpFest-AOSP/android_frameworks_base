/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.pulse

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min

/** Bars that grow equally above and below the vertical center. */
internal class CenteredStyleRenderer(
    private val settings: PulseSettingsRepository
) : PulseStyleRenderer {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val rect = RectF()
    private var lefts = FloatArray(0)
    private var widths = FloatArray(0)
    private var currentHeights = FloatArray(0)
    private var targetHeights = FloatArray(0)
    private var lastColor = 0
    private val smoothing = 0.2f

    override fun onSizeChanged(viewWidth: Int, viewHeight: Int) {
        val count = settings.getBarCount()
        if (lefts.size != count) {
            lefts = FloatArray(count)
            widths = FloatArray(count)
            currentHeights = FloatArray(count) { 2f }
            targetHeights = FloatArray(count) { 2f }
        }
        val gap = settings.getBarGapPx()
        val barWidth = if (count > 0) {
            max(0f, viewWidth - (count - 1) * gap) / count
        } else {
            0f
        }
        val step = barWidth + gap
        for (i in 0 until count) {
            lefts[i] = i * step
            widths[i] = barWidth
        }
    }

    override fun onColor(color: Int) {
        if (color != lastColor) {
            paint.color = color
            lastColor = color
        }
    }

    override fun onData(heights: FloatArray) {
        if (heights.size != targetHeights.size) {
            targetHeights = FloatArray(heights.size)
            currentHeights = FloatArray(heights.size) { 2f }
        }
        System.arraycopy(heights, 0, targetHeights, 0, heights.size)
    }

    override fun draw(canvas: Canvas, viewWidth: Int, viewHeight: Int) {
        val count = lefts.size
        if (count == 0 || viewHeight <= 0) return
        val center = viewHeight / 2f
        val rounded = settings.isRoundedBarsEnabled()
        for (i in 0 until count) {
            val half = smooth(i, viewHeight.toFloat()) / 2f
            if (half < 1f) continue
            val left = lefts[i]
            val right = left + widths[i]
            rect.set(left, center - half, right, center + half)
            if (rounded) {
                val radius = min(widths[i] / 2f, half)
                path.reset()
                path.addRoundRect(rect, radius, radius, Path.Direction.CW)
                canvas.drawPath(path, paint)
            } else {
                canvas.drawRect(rect, paint)
            }
        }
    }

    private fun smooth(index: Int, maxHeight: Float): Float {
        val target = targetHeights.getOrElse(index) { 2f }
        val current = currentHeights.getOrElse(index) { 2f }
        val next = (current + smoothing * (target - current)).coerceIn(2f, maxHeight)
        currentHeights[index] = next
        return next
    }

    override fun cleanup() {
        lefts = FloatArray(0)
        widths = FloatArray(0)
        currentHeights = FloatArray(0)
        targetHeights = FloatArray(0)
    }
}
