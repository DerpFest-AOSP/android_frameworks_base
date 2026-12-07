/*
 * Copyright (C) 2025 The AxionAOSP Project
 *           (C) 2026 DerpFest AOSP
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
package com.android.systemui.pulse

import android.content.Context
import android.media.session.PlaybackState
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.media.MediaSessionManager
import com.android.systemui.pulse.navbar.NavbarPulse
import com.android.systemui.util.ScrimUtils
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@SysUISingleton
class PulseViewController @Inject constructor(
    private val context: Context,
    private val mediaSessionManager: MediaSessionManager,
) : PulseAudioDataProcessor.DataListener,
    MediaSessionManager.MediaDataListener,
    ScrimUtils.ScrimEventListener {

    private val mainScope = MainScope()
    private var scrimRegistered = false
    private var mediaRegistered = false

    private var isMediaPlaying = false
    private var bouncerShowingOrKeyguardDismissing = false
    private var keyguardShowing = false
    private var isDozing = false
    private var isScreenOff = false

    private val settingsRepository: PulseSettingsRepository =
        PulseSettingsRepository(context)

    private val view: PulseView =
        PulseView(context)

    private val audioProcessor: PulseAudioDataProcessor =
        PulseAudioDataProcessor(context).apply {
            setDataListener(this@PulseViewController)
        }

    private val bassHaptics: PulseBassHaptics =
        PulseBassHaptics(context)

    val pulseEnabled: Boolean
        get() = settingsRepository.isPulseEnabled()

    val ambientEnabled: Boolean
        get() = settingsRepository.isPulseAmbientEnabled()

    private val isCollapsed: Boolean
        get() = ScrimUtils.get().isPanelFullyCollapsed()

    private val hapticsMode: Int
        get() = settingsRepository.getPulseHapticsMode()

    var pulseRunning: Boolean = false
        private set

    private var appliedShow: Boolean? = null
    private var appliedKeepCapture: Boolean? = null
    private var navbarWantsAudio = false

    init {
        INSTANCE = this

        view.initialize(settingsRepository)
        settingsRepository.setOnSettingsChangedListener { onSettingsChanged() }
        settingsRepository.startObserving()
        onSettingsChanged()
    }

    fun getPulseView(): PulseView = view

    fun isMediaPlaybackActive(): Boolean = isMediaPlaying

    private fun updateState() {
        if (!pulseEnabled) {
            pulseRunning = false
            NavbarPulse.onHostStateChanged()
            updatePulse(pulseRunning)
            return
        }
        pulseRunning = isMediaPlaying
                && !bouncerShowingOrKeyguardDismissing
                && isCollapsed
                && ((keyguardShowing && !isDozing && !isScreenOff)
                || (isDozing && ambientEnabled))
        // Navbar reads pulseRunning, so publish it before capture is reconciled.
        NavbarPulse.onHostStateChanged()
        updatePulse(pulseRunning)
    }

    private fun onSettingsChanged() {
        syncListeners()
        updateState()
        // Re-apply even when show state is unchanged so always-on haptics can keep capture alive.
        // Turning the lockscreen visualizer off hides it immediately.
        updatePulse(pulseRunning, animated = pulseEnabled)
    }

    /**
     * Keyguard and doze callbacks only matter for the lockscreen visualizer. Album color is
     * shared with the navbar, so the media listener stays while either surface is enabled.
     */
    private fun syncListeners() {
        if (pulseEnabled) {
            if (!scrimRegistered) {
                ScrimUtils.get().addListener(this)
                scrimRegistered = true
            }
        } else if (scrimRegistered) {
            ScrimUtils.get().removeListener(this)
            scrimRegistered = false
            pulseRunning = false
        }

        val wantMedia = pulseEnabled || settingsRepository.isNavbarPulseEnabled()
        if (wantMedia) {
            if (!mediaRegistered) {
                mediaSessionManager.addListener(this)
                mediaRegistered = true
            }
        } else if (mediaRegistered) {
            mediaSessionManager.removeListener(this)
            mediaRegistered = false
        }
    }

    private fun updatePulse(show: Boolean, animated: Boolean = true) {
        // Always-on haptics keep the capture alive for whichever surface is enabled,
        // but only while media is actually playing.
        val hapticsKeepAlive = hapticsMode > 1 &&
            isMediaPlaying &&
            (pulseEnabled || settingsRepository.isNavbarPulseEnabled())
        val keepCapture = navbarWantsAudio || (pulseEnabled && show) || hapticsKeepAlive
        if (show == appliedShow && keepCapture == appliedKeepCapture) return
        appliedShow = show
        appliedKeepCapture = keepCapture

        mainScope.launch {
            if (show || keepCapture) {
                audioProcessor.startCapture()
            }
            view.setShown(shown = show, animated = animated) {
                if (appliedShow != true && appliedKeepCapture != true) {
                    audioProcessor.stopCapture()
                    bassHaptics.reset()
                }
            }
        }
    }

    override fun onDataUpdate(data: PulseData) {
        if (hapticsMode > 0) {
            bassHaptics.process(data.fftBytes)
        }
        // Keep feeding frames through fade-out. pulseRunning is already false by then.
        if (view.isRendering) {
            mainScope.launch {
                view.updateVisualizerData(data)
            }
        }
        if (navbarWantsAudio) {
            NavbarPulse.onAudioData(data)
        }
    }

    /** Keeps the shared capture running while navbar pulse is on screen and the lockscreen one is not. */
    fun setNavbarWantsAudio(wants: Boolean) {
        if (navbarWantsAudio == wants) return
        navbarWantsAudio = wants
        updatePulse(pulseRunning)
    }

    override fun onPlaybackStateChanged(state: Int) {
        isMediaPlaying = state == PlaybackState.STATE_PLAYING
        updateState()
    }

    override fun onMediaColorsChanged(color: Int?) {
        if (color != null) {
            if (pulseEnabled) view.onMediaColorsChanged(color)
            NavbarPulse.onMediaColor(color)
        }
    }

    override fun onKeyguardShowingChanged(showing: Boolean) {
        keyguardShowing = showing
        updateState()
    }

    override fun onDozingChanged(dozing: Boolean) {
        isDozing = dozing
        updateState()
    }

    override fun onExpandedFractionChanged(expandedFraction: Float) {
        updateState()
    }

    override fun onBarStateChanged(state: Int) {
        updateState()
    }

    override fun onQsVisibilityChanged(visible: Boolean) {
        updateState()
    }

    override fun onKeyguardFadingAwayChanged(fadingAway: Boolean) {
        bouncerShowingOrKeyguardDismissing = fadingAway
        updateState()
    }

    override fun onKeyguardGoingAwayChanged(goingAway: Boolean) {
        bouncerShowingOrKeyguardDismissing = goingAway
        updateState()
    }

    override fun onPrimaryBouncerShowingChanged(showing: Boolean) {
        bouncerShowingOrKeyguardDismissing = showing
        updateState()
    }

    override fun onScreenTurnedOff() {
        isScreenOff = true
        updateState()
    }

    override fun onStartedWakingUp() {
        isScreenOff = false
        updateState()
    }

    override fun onUserChanged() {
        settingsRepository.invalidateCache()
        bassHaptics.reset()
        updateState()
    }

    fun destroy() {
        pulseRunning = false
        appliedShow = false
        appliedKeepCapture = false
        mainScope.cancel()
        view.setShown(shown = false, animated = false)
        settingsRepository.stopObserving()
        if (scrimRegistered) {
            ScrimUtils.get().removeListener(this)
            scrimRegistered = false
        }
        if (mediaRegistered) {
            mediaSessionManager.removeListener(this)
            mediaRegistered = false
        }
        audioProcessor.cleanup()
        bassHaptics.reset()
        if (INSTANCE === this) {
            INSTANCE = null
        }
    }

    companion object {
        private const val TAG = "PulseViewController"

        @Volatile
        private var INSTANCE: PulseViewController? = null

        @JvmStatic
        fun get(context: Context): PulseViewController {
            return INSTANCE ?: throw IllegalStateException(
                "PulseViewController not initialized"
            )
        }

        @JvmStatic
        fun peek(): PulseViewController? = INSTANCE
    }
}
