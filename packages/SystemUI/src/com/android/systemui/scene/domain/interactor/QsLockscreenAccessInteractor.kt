/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.scene.domain.interactor

import android.content.Context
import android.database.ContentObserver
import android.os.UserHandle
import com.android.compose.animation.scene.OverlayKey
import com.android.compose.animation.scene.SceneKey
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.scene.data.repository.SceneContainerRepository
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.user.data.repository.UserRepository
import com.android.systemui.utils.coroutines.flow.conflatedCallbackFlow
import dagger.Binds
import dagger.Module
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import lineageos.providers.LineageSettings

interface QsLockscreenAccessInteractor {
    val quickSettingsBlocked: StateFlow<Boolean>
}

@OptIn(ExperimentalCoroutinesApi::class)
@SysUISingleton
class QsLockscreenAccessInteractorImpl
@Inject
constructor(
    @Application private val context: Context,
    userRepository: UserRepository,
    sceneContainerRepository: SceneContainerRepository,
    @Background backgroundDispatcher: CoroutineDispatcher,
    @Background backgroundScope: CoroutineScope,
) : QsLockscreenAccessInteractor {

    override val quickSettingsBlocked: StateFlow<Boolean> =
        combine(
                sceneContainerRepository.currentScene,
                sceneContainerRepository.currentOverlays,
                userRepository.selectedUserInfo.flatMapLatest { user ->
                    observeTilesAllowed(user.id)
                },
            ) { scene, overlays, tilesAllowed ->
                onLockscreen(scene, overlays) && !tilesAllowed
            }
            .flowOn(backgroundDispatcher)
            .stateIn(backgroundScope, SharingStarted.Eagerly, false)

    private fun observeTilesAllowed(userId: Int): Flow<Boolean> = conflatedCallbackFlow {
        val observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    trySend(readTilesAllowed(userId))
                }
            }
        trySend(readTilesAllowed(userId))
        val registered =
            try {
                context.contentResolver.registerContentObserver(
                    LineageSettings.Secure.getUriFor(
                        LineageSettings.Secure.QS_TILES_TOGGLEABLE_ON_LOCK_SCREEN
                    ),
                    false,
                    observer,
                    UserHandle.USER_ALL,
                )
                true
            } catch (_: RuntimeException) {
                false
            }
        awaitClose {
            if (registered) {
                context.contentResolver.unregisterContentObserver(observer)
            }
        }
    }

    private fun onLockscreen(scene: SceneKey, overlays: Set<OverlayKey>): Boolean {
        return scene == Scenes.Lockscreen ||
            scene == Scenes.Occluded ||
            scene == Scenes.Dream ||
            scene == Scenes.Communal ||
            Overlays.Bouncer in overlays
    }

    private fun readTilesAllowed(userId: Int): Boolean {
        return try {
            LineageSettings.Secure.getIntForUser(
                context.contentResolver,
                LineageSettings.Secure.QS_TILES_TOGGLEABLE_ON_LOCK_SCREEN,
                1,
                userId,
            ) == 1
        } catch (_: RuntimeException) {
            true
        }
    }
}

@Module
interface QsLockscreenAccessModule {
    @Binds
    fun bindQsLockscreenAccessInteractor(
        impl: QsLockscreenAccessInteractorImpl
    ): QsLockscreenAccessInteractor
}
