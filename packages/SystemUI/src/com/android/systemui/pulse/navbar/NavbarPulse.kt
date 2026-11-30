/*
 * SPDX-FileCopyrightText: DerpFest AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.pulse.navbar

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsets.Type.InsetsType
import android.view.WindowInsetsController.Appearance
import android.view.WindowInsetsController.Behavior
import android.view.WindowManager
import com.android.internal.statusbar.LetterboxDetails
import com.android.internal.view.AppearanceRegion
import com.android.systemui.CoreStartable
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.res.R
import com.android.systemui.pulse.PulseData
import com.android.systemui.pulse.PulseRenderer
import com.android.systemui.pulse.PulseSettingsRepository
import com.android.systemui.pulse.PulseViewController
import com.android.systemui.statusbar.CommandQueue
import javax.inject.Inject
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pulse styles drawn in a strip along the bottom of the screen while media plays outside
 * the lockscreen. Style, color, bar count, rounding, and height come from the Pulse
 * settings. Capture follows the playing audio session, and restarts if that capture
 * stops delivering frames. The overlay hides while the lockscreen visualizer is showing.
 */
@SysUISingleton
class NavbarPulse @Inject constructor(
    private val context: Context,
    private val commandQueue: CommandQueue,
) : CoreStartable {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioThread = HandlerThread("navbar-pulse").apply { start() }
    private val audioHandler = Handler(audioThread.looper)
    private val settings = PulseSettingsRepository(context)
    private var windowContext: Context? = null
    private var windowManager: WindowManager? = null
    @Volatile
    private var view: PulseOverlayView? = null
    // Audio thread only.
    private var visualizer: Visualizer? = null
    private var attachedSession = -1
    @Volatile
    private var captureSession = 0
    @Volatile
    private var lastFftUptime = 0L
    @Volatile
    private var lastLinkUptime = 0L
    @Volatile
    private var mixCaptureFailed = false
    // Audio thread only. Raw FFT frames jump; these hold the eased bar levels.
    private var bandLevels = FloatArray(0)
    private var smoothedLevels = FloatArray(0)
    private var lastLevelUptime = 0L

    private var screenOn = true
    private var powerSave = false
    private var navHidden = false
    private var audioActive = false
    private var pendingMediaColor: Int? = null

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            val playing = isAudible(configs)
            val session = musicSession(configs)
            if (playing == audioActive && session == captureSession) return
            audioActive = playing
            captureSession = session
            update()
        }
    }

    private val captureWatch = object : Runnable {
        override fun run() {
            if (view == null || !audioActive) return
            val now = SystemClock.uptimeMillis()
            // The effect can be disabled by audio flinger while the window is still up.
            // The last frame then sits there until something recreates the capture.
            if (now - lastFftUptime > CAPTURE_STALE_MS && now - lastLinkUptime > CAPTURE_STALE_MS) {
                val session = captureSession
                audioHandler.post { restartVisualizer(session) }
            }
            mainHandler.postDelayed(this, CAPTURE_STALE_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> screenOn = false
                Intent.ACTION_SCREEN_ON -> screenOn = true
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val power = context.getSystemService(PowerManager::class.java)
                    powerSave = power?.isPowerSaveMode == true
                }
                Intent.ACTION_USER_SWITCHED -> settings.invalidateCache()
            }
            update()
        }
    }

    override fun start() {
        val display = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
        val windows = context.createWindowContext(
            display,
            WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
            null,
        )
        windowContext = windows
        windowManager = windows.getSystemService(WindowManager::class.java)

        val power = context.getSystemService(PowerManager::class.java)
        screenOn = power == null || power.isInteractive
        powerSave = power?.isPowerSaveMode == true

        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.PULSE_NAVBAR_ENABLED),
            false,
            object : android.database.ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    update()
                }
            },
            UserHandle.USER_ALL,
        )
        settings.setOnSettingsChangedListener { update() }
        settings.startObserving()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(Intent.ACTION_USER_SWITCHED)
        }
        context.registerReceiver(
            receiver,
            filter,
            null,
            mainHandler,
            Context.RECEIVER_NOT_EXPORTED,
        )

        val audio = context.getSystemService(AudioManager::class.java)
        audio?.registerAudioPlaybackCallback(playbackCallback, mainHandler)
        val configs = audio?.activePlaybackConfigurations
        audioActive = isAudible(configs)
        captureSession = musicSession(configs)

        commandQueue.addCallback(object : CommandQueue.Callbacks {
            override fun onSystemBarAttributesChanged(
                displayId: Int,
                @Appearance appearance: Int,
                appearanceRegions: Array<AppearanceRegion>,
                navbarColorManagedByIme: Boolean,
                @Behavior behavior: Int,
                @InsetsType requestedVisibleTypes: Int,
                packageName: String,
                letterboxDetails: Array<LetterboxDetails>,
            ) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                val hidden =
                    (requestedVisibleTypes and WindowInsets.Type.navigationBars()) == 0
                if (hidden != navHidden) {
                    // Immersive apps hide the bars. Keep the capture running and just stop drawing.
                    navHidden = hidden
                    view?.invalidate()
                }
            }
        })

        instance = this
        update()
    }

    private fun update() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            // Scrim and keyguard callbacks arrive on ScrimUtils-bg. The overlay's view
            // hierarchy belongs to the main thread, and touching it elsewhere crashes SystemUI.
            mainHandler.removeCallbacks(applyUpdateRunnable)
            mainHandler.post(applyUpdateRunnable)
            return
        }
        applyUpdate()
    }

    private val applyUpdateRunnable = Runnable { applyUpdate() }

    private fun applyUpdate() {
        val host = PulseViewController.peek()
        // Audio playback, not the media-session state. Spotify reports BUFFERING between
        // tracks while sound is still coming out, and tearing the window down on that
        // makes the bars vanish.
        val show = isNavbarEnabled()
            && settings.isPulseEnabled()
            && screenOn
            && !powerSave
            && audioActive
            && host?.pulseRunning != true
        if (show && showWindow()) {
            val session = captureSession
            audioHandler.post { linkVisualizer(session) }
            mainHandler.removeCallbacks(captureWatch)
            mainHandler.postDelayed(captureWatch, CAPTURE_STALE_MS)
        } else if (!show) {
            mainHandler.removeCallbacks(captureWatch)
            audioHandler.post { releaseVisualizer() }
            hideWindow()
        }
        // Mix capture feeds this overlay. Session capture is only the fallback, and the lockscreen.
        host?.setNavbarWantsAudio(show && mixCaptureFailed)
    }

    /** 100% is the 48dp of visualizer above the gesture area. */
    private fun barWindowHeight(): Int {
        val windows = windowContext ?: return 0
        val dp = (48f * settings.getHeightMultiplier()).coerceIn(24f, 120f)
        return (dp * windows.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    }

    private fun navigationBarHeight(): Int {
        val windows = windowContext ?: return 0
        return windows.resources.getDimensionPixelSize(R.dimen.navigation_bar_height)
    }

    private fun isAudible(configs: List<AudioPlaybackConfiguration>?): Boolean {
        if (configs == null) return false
        for (config in configs) {
            if (!config.isActive) continue
            when (config.audioAttributes.usage) {
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.USAGE_GAME,
                AudioAttributes.USAGE_UNKNOWN -> return true
            }
        }
        return false
    }

    private fun musicSession(configs: List<AudioPlaybackConfiguration>?): Int {
        if (configs == null) return 0
        for (config in configs) {
            if (!config.isActive) continue
            val session = config.sessionId
            if (session <= 0) continue
            when (config.audioAttributes.usage) {
                AudioAttributes.USAGE_MEDIA,
                AudioAttributes.USAGE_GAME,
                AudioAttributes.USAGE_UNKNOWN -> return session
            }
        }
        return 0
    }

    private fun isNavbarEnabled(): Boolean {
        return Settings.System.getIntForUser(
            context.contentResolver,
            Settings.System.PULSE_NAVBAR_ENABLED,
            0,
            ActivityManager.getCurrentUser(),
        ) == 1
    }

    private fun showWindow(): Boolean {
        val windows = windowContext ?: return false
        val wm = windowManager ?: return false
        // Cover the gesture area as well as the strip above it. A y offset leaves a
        // blank band under the handle, and a short window never clears the gesture area.
        val height = barWindowHeight() + navigationBarHeight()
        if (view == null) {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                height,
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.BOTTOM
                y = 0
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                setTrustedOverlay()
                title = "NavbarPulse"
            }
            val overlay = PulseOverlayView(windows, settings)
            pendingMediaColor?.let { overlay.renderer.onMediaColorsChanged(it) }
            try {
                wm.addView(overlay, lp)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Pulse window not added", e)
                return false
            }
            view = overlay
            return true
        }
        val overlay = view
        val lp = overlay?.layoutParams as? WindowManager.LayoutParams
        if (overlay != null && lp != null && (lp.height != height || lp.y != 0)) {
            lp.height = height
            lp.y = 0
            try {
                wm.updateViewLayout(overlay, lp)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Pulse window not updated", e)
            }
        }
        overlay?.invalidate()
        return true
    }

    private fun hideWindow() {
        val overlay = view ?: return
        view = null
        try {
            windowManager?.removeView(overlay)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Pulse window already gone", e)
        }
        overlay.renderer.cleanup()
    }

    private fun restartVisualizer(session: Int) {
        releaseVisualizer()
        linkVisualizer(session)
    }

    private fun linkVisualizer(session: Int) {
        if (visualizer != null && attachedSession == session) return
        releaseVisualizer()
        if (!attachVisualizer(session) && session != 0) {
            attachVisualizer(0)
        }
    }

    private fun attachVisualizer(session: Int): Boolean {
        var created: Visualizer? = null
        try {
            created = Visualizer(session).apply { enabled = false }
            val range = Visualizer.getCaptureSizeRange()
            created.captureSize = range[1]
            val maxRate = Visualizer.getMaxCaptureRate()
            val rate = if (maxRate > 0) (maxRate * 0.75f).toInt() else 10000
            val status = created.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) {
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (fft != null) onFft(fft)
                    }
                },
                rate,
                false,
                true,
            )
            if (status != Visualizer.SUCCESS) {
                throw IllegalStateException("capture listener $status")
            }
            created.enabled = true
            visualizer = created
            attachedSession = session
            val now = SystemClock.uptimeMillis()
            lastLinkUptime = now
            lastFftUptime = now
            created = null
            if (mixCaptureFailed) {
                mixCaptureFailed = false
                mainHandler.post {
                    PulseViewController.peek()?.setNavbarWantsAudio(false)
                }
            }
            return true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Visualizer unavailable session=$session", e)
            created?.release()
            if (session == 0) {
                mixCaptureFailed = true
                // Session capture still moves the lockscreen visualizer. Use it if the mix is closed.
                mainHandler.post {
                    if (view != null) {
                        PulseViewController.peek()?.setNavbarWantsAudio(true)
                    }
                }
            }
            return false
        }
    }

    private fun releaseVisualizer() {
        val viz = visualizer
        visualizer = null
        attachedSession = -1
        bandLevels = FloatArray(0)
        smoothedLevels = FloatArray(0)
        lastLevelUptime = 0L
        if (viz == null) return
        try {
            viz.enabled = false
            viz.release()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Visualizer release failed", e)
        }
    }

    private fun onFft(fft: ByteArray) {
        lastFftUptime = SystemClock.uptimeMillis()
        val overlay = view ?: return
        val count = settings.getBarCount()
        if (bandLevels.size != count) bandLevels = FloatArray(count)
        decode(fft, bandLevels)
        val levels = ease(bandLevels)
        overlay.post {
            val height = overlay.height
            if (height <= 0) return@post
            for (i in levels.indices) {
                levels[i] *= height
            }
            overlay.renderer.updateHeights(levels)
            overlay.invalidate()
        }
    }

    /**
     * FFT frames arrive already noisy, and a hard cutoff makes quiet bands blink.
     * Rise in about a tenth of a second and fall in about a third, so beats still
     * land but the bars do not chase every sample.
     */
    private fun ease(raw: FloatArray): FloatArray {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastLevelUptime == 0L) {
            16f
        } else {
            (now - lastLevelUptime).coerceIn(8L, 64L).toFloat()
        }
        lastLevelUptime = now
        if (smoothedLevels.size != raw.size) smoothedLevels = FloatArray(raw.size)
        val out = FloatArray(raw.size)
        for (i in raw.indices) {
            val target = raw[i]
            val current = smoothedLevels[i]
            val tau = if (target >= current) ATTACK_MS else RELEASE_MS
            val step = 1f - exp(-dt / tau)
            val next = current + (target - current) * step
            smoothedLevels[i] = next
            out[i] = next
        }
        return out
    }

    /** Log-spaced bands over the lower two thirds of the FFT, tilted up for the treble. */
    private fun decode(fft: ByteArray, out: FloatArray) {
        out.fill(0f)
        if (fft.size < 8) return
        val bins = fft.size / 2 - 1
        val used = min(bins, max(out.size, bins * 2 / 3))
        val n = out.size
        var start = 0
        for (i in 0 until n) {
            var end = used.toDouble().pow((i + 1) / n.toDouble()).roundToInt()
            end = min(used, max(end, start + 1))
            var sum = 0f
            var count = 0
            var bin = start
            while (bin < end) {
                val idx = 2 + bin * 2
                if (idx + 1 >= fft.size) break
                sum += hypot(fft[idx].toDouble(), fft[idx + 1].toDouble()).toFloat()
                count++
                bin++
            }
            start = end
            if (count == 0) continue
            val tilt = 1f + 1.5f * i / n
            val norm = sqrt(min(1.0, (sum / count) * tilt / 140.0)).toFloat()
            // Drop the noise floor, then stretch the rest back to full height.
            out[i] = ((norm - 0.05f).coerceAtLeast(0f) / 0.95f).coerceAtMost(1f)
        }
    }

    private fun deliverAudioData(data: PulseData) {
        val bytes = data.fftBytes
        if (!data.isDataValid || bytes == null) return
        onFft(bytes)
    }

    private fun deliverMediaColor(color: Int) {
        pendingMediaColor = color
        view?.renderer?.onMediaColorsChanged(color)
    }

    private inner class PulseOverlayView(
        context: Context,
        settings: PulseSettingsRepository,
    ) : View(context) {
        val renderer = PulseRenderer(context, settings)

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            if (width <= 0 || height <= 0 || navHidden) return
            renderer.onDraw(canvas, width, height)
            if (isShown) postInvalidateOnAnimation()
        }
    }

    companion object {
        private const val TAG = "NavbarPulse"
        private const val CAPTURE_STALE_MS = 800L
        private const val ATTACK_MS = 110f
        private const val RELEASE_MS = 280f

        @Volatile
        private var instance: NavbarPulse? = null

        @JvmStatic
        fun onHostStateChanged() {
            instance?.update()
        }

        @JvmStatic
        fun onAudioData(data: PulseData) {
            instance?.deliverAudioData(data)
        }

        @JvmStatic
        fun onMediaColor(color: Int) {
            instance?.deliverMediaColor(color)
        }
    }
}
