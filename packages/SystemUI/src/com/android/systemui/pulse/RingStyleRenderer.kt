/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.pulse

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Short marks around a circle near the bottom. One mark per band. */
internal class RingStyleRenderer(
    private val settings: PulseSettingsRepository
) : PulseStyleRenderer {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private var currentHeights = FloatArray(0)
    private var targetHeights = FloatArray(0)
    private var lastColor = 0
    private val smoothing = 0.2f

    override fun onSizeChanged(viewWidth: Int, viewHeight: Int) {
        val count = settings.getBarCount()
        if (currentHeights.size != count) {
            currentHeights = FloatArray(count) { 2f }
            targetHeights = FloatArray(count) { 2f }
        }
        paint.strokeWidth = maxOf(2f, settings.displayDensity() * 2.5f)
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
        val count = currentHeights.size
        if (count == 0 || viewWidth <= 0 || viewHeight <= 0) return
        val density = settings.displayDensity()
        val radius = min(viewWidth * 0.42f, viewHeight * 0.28f).coerceAtLeast(density * 8f)
        val cx = viewWidth / 2f
        val cy = (viewHeight - radius - density * 4f).coerceAtLeast(radius)
        val maxLen = radius * 0.65f
        for (i in 0 until count) {
            val len = (smooth(i, viewHeight.toFloat()) / viewHeight * maxLen).coerceIn(2f, maxLen)
            val angle = -Math.PI / 2.0 + i * (Math.PI * 2.0) / count
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            val inner = radius * 0.55f
            canvas.drawLine(
                cx + cosA * inner,
                cy + sinA * inner,
                cx + cosA * (inner + len),
                cy + sinA * (inner + len),
                paint,
            )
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
        currentHeights = FloatArray(0)
        targetHeights = FloatArray(0)
    }
}
