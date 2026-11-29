/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.pulse

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.max

/** Columns of dots. Loud bands light more dots, and the hue drifts across the row. */
internal class StackedStyleRenderer(
    private val settings: PulseSettingsRepository
) : PulseStyleRenderer {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var currentHeights = FloatArray(0)
    private var targetHeights = FloatArray(0)
    private var columnCount = 0
    private var columnWidth = 0f
    private var pitch = 0f
    private var rows = 0
    private var radius = 2f
    private var lastColor = Color.WHITE
    private val hsv = FloatArray(3)
    private val smoothing = 0.2f

    override fun onSizeChanged(viewWidth: Int, viewHeight: Int) {
        columnCount = settings.getBarCount()
        if (currentHeights.size != columnCount) {
            currentHeights = FloatArray(columnCount) { 2f }
            targetHeights = FloatArray(columnCount) { 2f }
        }
        columnWidth = if (columnCount > 0) viewWidth.toFloat() / columnCount else 0f
        // Square cells. Stretching the rows across a full-screen lockscreen view
        // leaves a wide gap between dots. The navbar strip is short, so it never showed.
        pitch = max(columnWidth, 1f)
        rows = (viewHeight / pitch).toInt().coerceAtLeast(1)
        radius = (pitch * 0.34f).coerceAtLeast(1.5f)
    }

    override fun onColor(color: Int) {
        lastColor = color
    }

    override fun onData(heights: FloatArray) {
        if (heights.size != targetHeights.size) {
            targetHeights = FloatArray(heights.size)
            currentHeights = FloatArray(heights.size) { 2f }
        }
        System.arraycopy(heights, 0, targetHeights, 0, heights.size)
    }

    override fun draw(canvas: Canvas, viewWidth: Int, viewHeight: Int) {
        if (columnCount == 0 || rows <= 0 || viewHeight <= 0) return
        Color.colorToHSV(lastColor, hsv)
        val baseHue = hsv[0]
        val bottom = viewHeight.toFloat()
        val cell = pitch
        for (i in 0 until columnCount) {
            val lit = (smooth(i, bottom) / cell).coerceAtMost(rows.toFloat())
            val cx = (i + 0.5f) * columnWidth
            hsv[0] = (baseHue + i * 120f / columnCount) % 360f
            for (row in 0 until rows) {
                val strength = (lit - row).coerceIn(0f, 1f)
                val alpha = if (strength > 0f) {
                    (70 + 185 * strength).toInt()
                } else {
                    36
                }
                hsv[2] = if (strength > 0f) 0.55f + 0.45f * strength else 0.35f
                paint.color = Color.HSVToColor(alpha, hsv)
                val cy = bottom - (row + 0.5f) * cell
                val scale = if (strength > 0f) 0.65f + 0.55f * strength else 0.45f
                canvas.drawCircle(cx, cy, radius * scale, paint)
            }
        }
        hsv[0] = baseHue
        hsv[2] = 1f
    }

    private fun smooth(index: Int, maxHeight: Float): Float {
        val target = targetHeights.getOrElse(index) { 2f }
        val current = currentHeights.getOrElse(index) { 2f }
        val next = (current + smoothing * (target - current)).coerceIn(2f, maxHeight)
        currentHeights[index] = next
        return next
    }

    override fun cleanup() {
        currentHeights = FloatArray(0)
        targetHeights = FloatArray(0)
        columnCount = 0
    }
}
