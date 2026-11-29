/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.statusbar.quickactions.island.ui.compose

import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

private const val BAR_COUNT = 5
private const val MIN_LEVEL = 0.18f
private const val ATTACK_SECONDS = 0.07f
private const val RELEASE_SECONDS = 0.22f

/** Short centered dashes, used before the first capture and if the session cannot start. */
private val RestingLevels = floatArrayOf(0.28f, 0.42f, 0.62f, 0.38f, 0.24f)

/**
 * Centered equalizer for the media island. Each capsule grows up and down from the middle, and
 * each one follows its own frequency band so the row does not pulse as a single block.
 */
@Composable
fun AudioReactiveBars(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    barWidth: Dp = 1.5.dp,
    maxBarHeight: Dp = 14.dp,
    spacing: Dp = 1.5.dp,
    startPadding: Dp = 0.dp,
) {
    val levels = remember { mutableStateListOf(*RestingLevels.toTypedArray()) }
    val targets = remember { FloatArray(BAR_COUNT) { RestingLevels[it] } }
    val smoothed = remember { FloatArray(BAR_COUNT) }
    val average = remember { FloatArray(BAR_COUNT) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var lastFrame = 0L
        while (true) {
            withFrameNanos { frameTime ->
                val dt =
                    if (lastFrame == 0L) 0f
                    else ((frameTime - lastFrame) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrame = frameTime
                if (dt <= 0f) return@withFrameNanos
                for (index in 0 until BAR_COUNT) {
                    val current = levels[index]
                    val goal = targets[index]
                    val tau = if (goal > current) ATTACK_SECONDS else RELEASE_SECONDS
                    val next = current + (goal - current) * (1f - exp(-dt / tau))
                    if (abs(next - current) >= 0.002f) {
                        levels[index] = next
                    }
                }
            }
        }
    }

    DisposableEffect(isPlaying) {
        if (!isPlaying) {
            RestingLevels.forEachIndexed { index, level ->
                levels[index] = level
                targets[index] = level
                smoothed[index] = 0f
                average[index] = 0f
            }
            onDispose {}
        } else {
            var visualizer: Visualizer? = null
            val listener =
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) = Unit

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        val safeFft = fft ?: return
                        val raw = safeFft.bandLevels(BAR_COUNT)
                        mainHandler.post { updateTargets(raw, smoothed, average, targets) }
                    }
                }

            runCatching {
                    visualizer =
                        Visualizer(0).apply {
                            val captureSizes = Visualizer.getCaptureSizeRange()
                            captureSize = captureSizes[1].coerceAtMost(512)
                            setDataCaptureListener(
                                listener,
                                Visualizer.getMaxCaptureRate(),
                                false,
                                true,
                            )
                            enabled = true
                        }
                }
                .onFailure {
                    RestingLevels.forEachIndexed { index, level -> levels[index] = level }
                }

            onDispose {
                runCatching { visualizer?.enabled = false }
                runCatching { visualizer?.release() }
            }
        }
    }

    Row(
        modifier = modifier.padding(start = startPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(BAR_COUNT) { index ->
            Box(
                modifier = Modifier.size(width = barWidth, height = maxBarHeight),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier.size(width = barWidth, height = maxBarHeight * levels[index])
                            .clip(RoundedCornerShape(50))
                            .background(color)
                )
            }
        }
    }
}

/**
 * Turns one capture into bar targets. Each band is compared with its own recent loudness, so a
 * steady bass line sits mid-height and a hit rises above it. A little of the shared pulse is
 * mixed back in so the row moves together.
 */
private fun updateTargets(
    raw: FloatArray,
    smoothed: FloatArray,
    average: FloatArray,
    targets: FloatArray,
) {
    val shaped = FloatArray(raw.size)
    var pulse = 0f
    for (index in raw.indices) {
        val follow = 0.42f - index * 0.04f
        smoothed[index] = smoothed[index] * (1f - follow) + raw[index] * follow
        val level = smoothed[index]
        if (average[index] < 0.0001f) {
            average[index] = level.coerceAtLeast(0.01f)
        } else {
            average[index] = average[index] * 0.96f + level * 0.04f
        }
        val relative = level / average[index].coerceAtLeast(0.01f)
        // 1 is the band's recent loudness. Map that to a mid capsule and let beats reach the top.
        val centered = ((relative - 0.45f) / 1.15f).coerceIn(0f, 1f)
        shaped[index] = centered.pow(0.85f)
        pulse += shaped[index]
    }
    pulse /= raw.size.coerceAtLeast(1)
    for (index in raw.indices) {
        val mixed = shaped[index] * 0.78f + pulse * 0.22f
        targets[index] = MIN_LEVEL + (1f - MIN_LEVEL) * mixed
    }
}

/** Log-spaced magnitudes from an Android Visualizer FFT capture. */
private fun ByteArray.bandLevels(barCount: Int): FloatArray {
    val binCount = size / 2
    val levels = FloatArray(barCount)
    if (binCount < barCount + 2) return levels

    val usable = binCount - 1
    for (bar in 0 until barCount) {
        val start = 1 + logEdge(bar, barCount, usable)
        val end = (1 + logEdge(bar + 1, barCount, usable)).coerceAtLeast(start + 1)
        var sum = 0f
        var peak = 0f
        var count = 0
        for (bin in start until end.coerceAtMost(binCount)) {
            val real = this[bin * 2].toFloat()
            val imag = this[bin * 2 + 1].toFloat()
            val magnitude = sqrt(real * real + imag * imag)
            sum += magnitude
            if (magnitude > peak) peak = magnitude
            count++
        }
        if (count == 0) continue
        val mean = sum / count
        // High bands are noisier. Lean on the strongest bin there, and on the average for bass.
        val peakMix = bar / (barCount - 1f).coerceAtLeast(1f)
        levels[bar] = (mean * (1f - peakMix * 0.55f) + peak * peakMix * 0.55f) / 128f
    }
    return levels
}

private fun logEdge(step: Int, steps: Int, usable: Int): Int {
    if (step <= 0) return 0
    if (step >= steps) return usable
    return exp(ln(usable.toFloat()) * step / steps).toInt().coerceIn(0, usable)
}
