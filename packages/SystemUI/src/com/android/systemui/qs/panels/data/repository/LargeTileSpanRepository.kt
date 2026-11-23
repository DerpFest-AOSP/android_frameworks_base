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

package com.android.systemui.qs.panels.data.repository

import android.content.Context
import android.content.res.Resources
import android.database.ContentObserver
import android.net.Uri
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.common.ui.data.repository.ConfigurationRepository
import com.android.systemui.qs.panels.shared.model.QsTileStyle
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.util.kotlin.emitOnStart
import com.android.systemui.util.kotlin.mapDirect
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class LargeTileSpanRepository
@Inject
constructor(
    @Application private val context: Context,
    @ShadeDisplayAware private val resources: Resources,
    @ShadeDisplayAware configurationRepository: ConfigurationRepository,
) {
    val useExtraLargeTiles: Flow<Boolean> =
        configurationRepository.onConfigurationChange
            .emitOnStart()
            .mapDirect { currentUseExtraLargeTiles }
            .distinctUntilChanged()

    val tileMaxWidth: Flow<Int> =
        configurationRepository.onConfigurationChange
            .emitOnStart()
            .mapDirect { currentTileMaxWidth }
            .distinctUntilChanged()

    val defaultTileMaxWidth: Int = DEFAULT_LARGE_TILE_WIDTH

    val currentUseExtraLargeTiles: Boolean
        get() = resources.configuration.fontScale >= FONT_SCALE_THRESHOLD

    val currentTileMaxWidth: Int
        get() = resources.getInteger(R.integer.quick_settings_infinite_grid_tile_max_width)

    private fun settingsChanges(): Flow<Unit> = callbackFlow {
        val observer =
            object : ContentObserver(/* handler */ null) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    trySend(Unit)
                }
            }
        val cr = context.contentResolver
        cr.registerContentObserver(
            Settings.Secure.getUriFor(QS_PANEL_STYLE),
            /* notifyForDescendants */ false,
            observer,
            UserHandle.USER_ALL,
        )
        cr.registerContentObserver(
            Settings.System.getUriFor(Settings.System.QS_TILE_STYLE),
            /* notifyForDescendants */ false,
            observer,
            UserHandle.USER_ALL,
        )
        awaitClose { cr.unregisterContentObserver(observer) }
    }

    private fun readQSPanelStyleEnabled(): Boolean {
        return try {
            Settings.Secure.getIntForUser(
                context.contentResolver,
                QS_PANEL_STYLE,
                0,
                UserHandle.USER_CURRENT,
            ) != 0
        } catch (_: Throwable) {
            false
        }
    }

    /** Classic circles, or the Shapes look, both of which force every tile to one column. */
    private fun readIconGrid(): Boolean {
        if (readQSPanelStyleEnabled()) return true
        return try {
            Settings.System.getIntForUser(
                context.contentResolver,
                Settings.System.QS_TILE_STYLE,
                QsTileStyle.STOCK.value,
                UserHandle.USER_CURRENT,
            ) == QsTileStyle.SHAPES.value
        } catch (_: Throwable) {
            false
        }
    }

    /** Whether tiles are forced to a single column (classic circles or Shapes). */
    val classicStyle: Flow<Boolean> =
        settingsChanges()
            .emitOnStart()
            .mapDirect { readIconGrid() }
            .distinctUntilChanged()

    private companion object {
        const val FONT_SCALE_THRESHOLD = 1.8f
        const val DEFAULT_LARGE_TILE_WIDTH = 2
        const val QS_PANEL_STYLE = "qs_panel_style"
    }
}
