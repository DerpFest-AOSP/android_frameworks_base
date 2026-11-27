/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.volume.panel.component.volume.ui.composable

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.android.compose.PlatformSliderColors
import com.android.systemui.brightness.ui.compose.QsSliderSideIcon
import com.android.systemui.brightness.ui.compose.gradientActiveTrack
import com.android.systemui.brightness.ui.compose.neonTrack
import com.android.systemui.brightness.ui.compose.qsSliderColors
import com.android.systemui.brightness.ui.compose.rememberQsSliderStyle
import com.android.systemui.brightness.ui.compose.sliderMetrics
import com.android.systemui.brightness.ui.compose.sliderNeonGlow
import com.android.systemui.brightness.ui.compose.sliderSideIconGap
import com.android.systemui.common.shared.colors.SystemUISliderColors
import com.android.systemui.common.ui.compose.Icon
import com.android.systemui.compose.modifiers.sysuiResTag
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.qs.panels.shared.model.QsTileStyle
import com.android.systemui.qs.ui.compose.borderOnFocus
import com.android.systemui.qs.ui.compose.qsGradientBrush
import com.android.systemui.res.R
import com.android.systemui.volume.dialog.sliders.ui.compose.SliderTrack
import com.android.systemui.volume.dialog.sliders.ui.compose.rememberVolumeSliderGradient
import com.android.systemui.volume.haptics.ui.VolumeHapticsConfigsProvider
import com.android.systemui.volume.panel.component.volume.slider.ui.viewmodel.SliderState
import com.android.systemui.volume.panel.component.volume.ui.composable.InternalDimensions.SliderTrackRoundedCorner
import com.android.systemui.volume.ui.compose.slider.AccessibilityParams
import com.android.systemui.volume.ui.compose.slider.Haptics
import com.android.systemui.volume.ui.compose.slider.Slider
import com.android.systemui.volume.ui.compose.slider.SliderIcon
import com.google.common.annotations.VisibleForTesting

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VolumeSlider(
    state: SliderState,
    onValueChange: (newValue: Float) -> Unit,
    onIconTapped: () -> Unit,
    sliderColors: PlatformSliderColors,
    modifier: Modifier = Modifier,
    hapticsViewModelFactory: SliderHapticsViewModel.Factory?,
    onValueChangeFinished: (() -> Unit)? = null,
    button: (@Composable RowScope.() -> Unit)? = null,
    showLabel: Boolean = true,
    dimensions: VolumeSliderDimensions = VolumeSliderDimensions.Defaults,
    materialSliderColors: SliderColors = SystemUISliderColors.Defaults,
    trackCornerSize: Dp = SliderTrackRoundedCorner,
    hapticOnExternalChange: Boolean = true,
) {
    val sliderStyle = rememberQsSliderStyle()
    val metrics = sliderStyle.sliderMetrics()
    val dimensions =
        if (metrics == null) {
            dimensions
        } else {
            dimensions.copy(
                trackHeight = metrics.trackHeight,
                thumbWidth = metrics.thumbWidth,
                thumbHeight = metrics.thumbHeight,
                verticalPadding = metrics.verticalPadding,
            )
        }
    val trackCornerSize = if (metrics == null) trackCornerSize else metrics.trackHeight / 2
    val sideIconGap = sliderStyle.sliderSideIconGap()
    val materialSliderColors = qsSliderColors(sliderStyle) ?: materialSliderColors
    val gradient = rememberVolumeSliderGradient(isVertical = false)
    val trackAndThumbColors =
        when {
            gradient != null && metrics != null ->
                materialSliderColors.gradientActiveTrack(gradient.endColor)
            gradient != null ->
                materialSliderColors.copy(
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    thumbColor = gradient.endColor,
                    disabledThumbColor = gradient.endColor.copy(alpha = 0.38f),
                )
            else -> materialSliderColors
        }
    Column(
        modifier =
            modifier
                .borderOnFocus(
                    color = MaterialTheme.colorScheme.secondary,
                    cornerSize = CornerSize(trackCornerSize),
                )
                .animateContentSize()
    ) {
        if (showLabel) {
            Text(
                text = state.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            )
        }
        val showSideIcon = sideIconGap != null && state.icon != null
        Row(
            horizontalArrangement = Arrangement.spacedBy(sideIconGap ?: 8.dp),
            modifier =
                Modifier.fillMaxWidth()
                    .padding(vertical = dimensions.verticalPadding)
                    .padding(start = if (showSideIcon && sliderStyle != QsTileStyle.DUO) 8.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showSideIcon) {
                val volumeIcon = state.icon
                if (volumeIcon != null) {
                    QsSliderSideIcon(
                        style = sliderStyle,
                        accent = gradient?.endColor,
                        accentBrush =
                            if (gradient != null && sliderStyle == QsTileStyle.DUO) {
                                qsGradientBrush(gradient.startColor, gradient.endColor)
                            } else {
                                null
                            },
                        onClick = onIconTapped,
                    ) {
                        Icon(icon = volumeIcon, modifier = Modifier.size(22.dp))
                    }
                }
            }
            if (state is SliderState.Empty) {
                // reserve the space for the slider to avoid excess resizing
                Spacer(modifier = Modifier.weight(1f).height(dimensions.thumbHeight))
            } else {
                Slider(
                    value = state.value,
                    valueRange = state.valueRange,
                    onValueChanged = onValueChange,
                    onValueChangeFinished = { onValueChangeFinished?.invoke() },
                    colors = trackAndThumbColors,
                    isEnabled = state.isEnabled,
                    stepDistance = state.step,
                    accessibilityParams =
                        AccessibilityParams(
                            contentDescription = state.a11yContentDescription,
                            stateDescription = state.a11yStateDescription,
                        ),
                    track = { sliderState ->
                        SliderTrack(
                            sliderState = sliderState,
                            modifier =
                                if (sliderStyle.neonTrack()) {
                                    Modifier.sliderNeonGlow(
                                        gradient?.endColor ?: MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Modifier
                                },
                            colors = trackAndThumbColors,
                            isEnabled = state.isEnabled,
                            trackSize = dimensions.trackHeight,
                            allowGradient = true,
                            scrimInactive = metrics == null,
                            activeTrackEndIcon =
                                if (showSideIcon) null
                                else
                                    state.icon?.let { icon ->
                                        { iconsState ->
                                            SliderIcon(
                                                icon = {
                                                    Icon(
                                                        icon = icon,
                                                        tint =
                                                            if (metrics != null) {
                                                                { trackAndThumbColors.activeTickColor }
                                                            } else {
                                                                null
                                                            },
                                                        modifier =
                                                            Modifier.size(dimensions.iconSize)
                                                                .testTag(
                                                                    VolumeSlidersMotionTestKeys
                                                                        .ACTIVE_ICON_TAG
                                                                ),
                                                    )
                                                },
                                                isVisible = !iconsState.isInactiveTrackEndIconVisible,
                                            )
                                        }
                                    },
                            inactiveTrackEndIcon =
                                if (showSideIcon) null
                                else
                                    state.icon?.let { icon ->
                                        { iconsState ->
                                            SliderIcon(
                                                icon = {
                                                    Icon(
                                                        icon = icon,
                                                        tint =
                                                            if (metrics != null) {
                                                                {
                                                                    trackAndThumbColors
                                                                        .inactiveTickColor
                                                                }
                                                            } else {
                                                                null
                                                            },
                                                        modifier =
                                                            Modifier.size(dimensions.iconSize)
                                                                .testTag(
                                                                    VolumeSlidersMotionTestKeys
                                                                        .INACTIVE_ICON_TAG
                                                                ),
                                                    )
                                                },
                                                isVisible = iconsState.isInactiveTrackEndIconVisible,
                                            )
                                        }
                                    },
                            trackCornerSize = trackCornerSize,
                        )
                    },
                    thumb = { sliderState, interactionSource ->
                        SliderDefaults.Thumb(
                            sliderState = sliderState,
                            interactionSource = interactionSource,
                            enabled = state.isEnabled,
                            colors = trackAndThumbColors,
                            thumbSize = DpSize(dimensions.thumbWidth, dimensions.thumbHeight),
                        )
                    },
                    haptics =
                        hapticsViewModelFactory?.let {
                            Haptics.Enabled(
                                hapticsViewModelFactory = it,
                                hapticConfigs =
                                    VolumeHapticsConfigsProvider.continuousConfigs(
                                        state.hapticFilter
                                    ),
                                orientation = Orientation.Horizontal,
                            )
                        } ?: Haptics.Disabled,
                    hapticOnExternalChange = hapticOnExternalChange,
                    modifier =
                        Modifier.weight(1f).height(dimensions.thumbHeight).sysuiResTag(state.label),
                )
            }
            button?.invoke(this)
        }
        state.disabledMessage?.let { disabledMessage ->
            AnimatedVisibility(visible = !state.isEnabled) {
                Row(
                    modifier =
                        Modifier.padding(bottom = 12.dp)
                            .testTag(VolumeSlidersMotionTestKeys.DISABLED_MESSAGE_TAG),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MaterialIcon(
                        painter = painterResource(R.drawable.ic_error_outline),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = disabledMessage,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.basicMarquee().clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}

@VisibleForTesting
object VolumeSlidersMotionTestKeys {
    const val ACTIVE_ICON_TAG = "Volume_Slider_activeStartIcon"
    const val INACTIVE_ICON_TAG = "Volume_Slider_inactiveStartIcon"
    const val DISABLED_MESSAGE_TAG = "disabledMessage"
}

private object InternalDimensions {
    val SliderTrackRoundedCorner = 12.dp
}

data class VolumeSliderDimensions(
    val iconSize: Dp,
    val thumbHeight: Dp,
    val thumbWidth: Dp,
    val trackHeight: Dp,
    val verticalPadding: Dp,
) {
    companion object {
        val Defaults =
            VolumeSliderDimensions(
                iconSize = 24.dp,
                thumbHeight = 52.dp,
                thumbWidth = 4.dp,
                trackHeight = 40.dp,
                verticalPadding = 4.dp,
            )
    }
}

object VolumeSliderColors {
    val Defaults: SliderColors
        @Composable
        get() =
            SliderDefaults.colors()
                .copy(
                    activeTickColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledActiveTickColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledInactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
}
