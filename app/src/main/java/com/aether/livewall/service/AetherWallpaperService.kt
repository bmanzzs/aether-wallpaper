package com.aether.livewall.service

import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceHolder
import com.aether.livewall.data.WallpaperRepository
import com.aether.livewall.model.AppPreferences
import com.aether.livewall.model.ScaleMode
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.render.EglRenderThread
import com.aether.livewall.render.FramePolicy
import com.aether.livewall.render.shaderCacheDir
import java.io.File
import kotlin.math.abs

class AetherWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = AetherEngine()

    private inner class AetherEngine : Engine(), SensorEventListener,
        SharedPreferences.OnSharedPreferenceChangeListener {

        private val repository = WallpaperRepository(this@AetherWallpaperService)
        private val sensorManager =
            getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        private val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        private val powerManager =
            getSystemService(Context.POWER_SERVICE) as? PowerManager
        private val keyguardManager =
            getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager

        private val handler = Handler(Looper.getMainLooper())
        private val applySettings = Runnable {
            refreshState()
            updateVisibilityAndSensors()
        }
        private var renderThread: EglRenderThread? = null
        private var rendererAttached = false
        private var directPlayer: MediaPlayer? = null
        private var directVideoPath: String? = null
        private var directPrepared = false
        private var directSpeed = 1.0f
        private var directVideoFailedPath: String? = null
        private var currentHolder: SurfaceHolder? = null
        private var currentPrefs: AppPreferences = repository.loadPreferences()
        private var homeConfig: WallpaperConfig = repository.getHomeWallpaper()
        private var lockConfig: WallpaperConfig = repository.getLockWallpaper()
        private var currentConfig: WallpaperConfig = homeConfig
        private var settingsChanged = false
        private var showingLockOnSharedEngine = false
        private var screenOn = true
        private val showing get() = screenOn && isVisible && currentHolder?.surface?.isValid == true
        private var touchEnabled = false
        private var offsetsEnabled = false
        private var sensorRegistered = false
        private var receiverRegistered = false
        private var thermalListenerRegistered = false
        private var lastMoveRippleMs = 0L

        private val thermalListener: PowerManager.OnThermalStatusChangedListener? =
            if (Build.VERSION.SDK_INT >= 29) {
                PowerManager.OnThermalStatusChangedListener { status ->
                    applyThermalCap(status)
                }
            } else null

        private val systemReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> updateVisibilityAndSensors()
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOn = false
                        showingLockOnSharedEngine = true
                        updateVisibilityAndSensors()
                        // The lock screen wallpaper is then already there when the screen lights up.
                        refreshState()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        screenOn = true
                        showingLockOnSharedEngine = keyguardManager?.isKeyguardLocked == true
                        refreshState()
                        updateVisibilityAndSensors()
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        screenOn = true
                        showingLockOnSharedEngine = false
                        refreshState()
                        updateVisibilityAndSensors()
                    }
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            setOffsetNotificationsEnabled(false)
            screenOn = powerManager?.isInteractive != false
            showingLockOnSharedEngine = keyguardManager?.isKeyguardLocked == true
            repository.prefs.registerOnSharedPreferenceChangeListener(this)
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_USER_PRESENT)
                }
                registerReceiver(systemReceiver, filter)
                receiverRegistered = true
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            currentHolder = holder
            screenOn = powerManager?.isInteractive != false
            showingLockOnSharedEngine = keyguardManager?.isKeyguardLocked == true
            refreshState()
            updateVisibilityAndSensors()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            currentHolder = holder
            renderThread?.updateSize(width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            currentHolder = null
            updateVisibilityAndSensors()
            stopDirectVideo()
            // The render thread keeps its compiled scenes for the next surface.
            detachRenderer()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            screenOn = powerManager?.isInteractive != false
            if (visible && screenOn) {
                showingLockOnSharedEngine = keyguardManager?.isKeyguardLocked == true
                refreshState()
            }
            updateVisibilityAndSensors()
        }

        // A tap on an empty spot of the home screen arrives here even when touch events are off.
        override fun onCommand(
            action: String?, x: Int, y: Int, z: Int, extras: Bundle?, resultRequested: Boolean
        ): Bundle? {
            renderThread?.noteInteraction()
            return super.onCommand(action, x, y, z, extras, resultRequested)
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int
        ) {
            super.onOffsetsChanged(xOffset, yOffset, xOffsetStep, yOffsetStep, xPixelOffset, yPixelOffset)
            if (offsetsEnabled) renderThread?.setSwipeOffset(xOffset)
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (touchEnabled) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        val idx = event.actionIndex
                        renderThread?.addRipple(event.getX(idx), event.getY(idx), 1.0f)
                        lastMoveRippleMs = event.eventTime
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (event.eventTime - lastMoveRippleMs > 180L) {
                            renderThread?.addRipple(event.x, event.y, 0.55f)
                            lastMoveRippleMs = event.eventTime
                        }
                    }
                }
            }
            super.onTouchEvent(event)
        }

        override fun onSensorChanged(event: SensorEvent) {
            if (!sensorRegistered) return
            val ax = (-event.values[0] / 5.5f).coerceIn(-1f, 1f)
            val ay = ((event.values[1] - 4.5f) / 6.5f).coerceIn(-1f, 1f)
            renderThread?.setTiltOffset(ax, ay)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
            settingsChanged = true
            // One change of settings reports several keys. Read them together. A hidden wallpaper draws its
            // new look right away, so that it is there when the app closes.
            handler.removeCallbacks(applySettings)
            handler.postDelayed(applySettings, if (showing) 0L else 250L)
        }

        /** Reading the settings takes a few milliseconds, just when an app closes. So it is done only when they changed. */
        private fun readSettings() {
            if (!settingsChanged) return
            settingsChanged = false
            currentPrefs = repository.loadPreferences()
            homeConfig = repository.getHomeWallpaper()
            lockConfig = repository.getLockWallpaper()
        }

        private fun resolveTargetConfig(): WallpaperConfig {
            if (Build.VERSION.SDK_INT >= 34) {
                val flags = runCatching { wallpaperFlags }.getOrDefault(0)
                val isLock = (flags and WallpaperManager.FLAG_LOCK) != 0
                val isSystem = (flags and WallpaperManager.FLAG_SYSTEM) != 0
                if (isLock && !isSystem) return lockConfig
                if (isSystem && !isLock) return homeConfig
            }
            return if (showingLockOnSharedEngine) lockConfig else homeConfig
        }

        private fun canUseDirectVideo(config: WallpaperConfig, prefs: AppPreferences): Boolean {
            if (config.kind != WallpaperKind.VIDEO) return false
            if (config.mediaPath == directVideoFailedPath) return false
            if (config.dim > 0.001f || config.vignette > 0.001f || config.parallax > 0.001f) return false
            if (prefs.globalTouchRipples && config.touchRipples) return false
            if (config.scaleMode != ScaleMode.FILL) return false
            if (abs(config.zoom - 1.0f) > 0.001f) return false
            if (abs(config.cropOffsetX - 0.5f) > 0.001f || abs(config.cropOffsetY - 0.5f) > 0.001f) return false
            val path = config.mediaPath ?: return false
            return File(path).isFile
        }

        private fun ensureEngineForCurrentConfig(holder: SurfaceHolder) {
            if (canUseDirectVideo(currentConfig, currentPrefs)) {
                val old = renderThread
                stopRenderer()
                // The player cannot use the window before EGL has let go of it.
                if (old != null) runCatching { old.join(900L) }
                startOrUpdateDirectVideo(holder)
                return
            }
            stopDirectVideo()
            val fps = currentPrefs.frameRateMode.targetFps
            val scale = currentPrefs.shaderQuality.scale
            var thread = renderThread
            if (thread == null || !thread.usable) {
                thread = EglRenderThread(
                    "AetherWallpaperGL", shaderCacheDir(this@AetherWallpaperService), currentConfig, fps, scale
                )
                thread.setVisible(showing)
                thread.setPausedForPowerSave(shouldPauseForPowerSave())
                rendererAttached = false
                renderThread = thread
                applyCurrentThermalCap()
                thread.start()
            } else {
                thread.updateConfig(currentConfig)
                thread.updateTargetFps(fps)
                thread.updateShaderScale(scale)
            }
            if (!rendererAttached) {
                rendererAttached = true
                val frame = holder.surfaceFrame
                thread.attach(holder.surface, frame.width(), frame.height())
            }
        }

        private fun detachRenderer() {
            if (!rendererAttached) return
            rendererAttached = false
            renderThread?.detach()
        }

        private fun stopRenderer() {
            detachRenderer()
            renderThread?.release()
            renderThread = null
        }

        private fun startOrUpdateDirectVideo(holder: SurfaceHolder) {
            val path = currentConfig.mediaPath ?: return
            if (directPlayer != null && directVideoPath == path) {
                syncDirectVideoPlayback()
                return
            }
            stopDirectVideo()
            directVideoPath = path
            directSpeed = 1f
            runCatching {
                val mp = MediaPlayer()
                directPlayer = mp
                mp.setDataSource(path)
                mp.setSurface(holder.surface)
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                mp.isLooping = true
                mp.setVolume(0f, 0f)
                mp.setOnErrorListener { failed, what, extra ->
                    if (directPlayer === failed) {
                        Log.w(TAG, "Direct video MediaPlayer error what=$what extra=$extra")
                        directVideoFailedPath = path
                        stopDirectVideo()
                        refreshState()
                        updateVisibilityAndSensors()
                    }
                    true
                }
                // Preparing even a local high-resolution video can block the launcher main thread.
                mp.setOnPreparedListener { prepared ->
                    if (directPlayer === prepared) {
                        directPrepared = true
                        if (showing && shouldPauseForPowerSave()) {
                            runCatching { prepared.seekTo(0) }
                        } else {
                            syncDirectVideoPlayback()
                        }
                    }
                }
                mp.prepareAsync()
            }.onFailure { err ->
                Log.w(TAG, "Direct video fast path failed; falling back to GL", err)
                directVideoFailedPath = path
                stopDirectVideo()
                ensureEngineForCurrentConfig(holder)
            }
        }

        private fun syncDirectVideoPlayback() {
            val mp = directPlayer ?: return
            if (!directPrepared) return
            val shouldPlay = showing && !shouldPauseForPowerSave()
            // Setting playbackParams can itself start playback, so never set it when hidden.
            if (shouldPlay && abs(currentConfig.speed - directSpeed) > 0.02f) {
                runCatching {
                    val speed = currentConfig.speed.coerceIn(0.25f, 2.0f)
                    mp.playbackParams = mp.playbackParams.setSpeed(speed)
                    directSpeed = speed
                }
            }
            runCatching {
                if (shouldPlay && !mp.isPlaying) mp.start()
                else if (!shouldPlay && mp.isPlaying) mp.pause()
            }
        }

        private fun stopDirectVideo() {
            directPrepared = false
            directVideoPath = null
            val player = directPlayer
            directPlayer = null
            runCatching { player?.release() }
        }

        private fun refreshState() {
            readSettings()
            currentConfig = resolveTargetConfig()
            val holder = currentHolder
            if (holder?.surface?.isValid == true) ensureEngineForCurrentConfig(holder)
        }

        private fun shouldPauseForPowerSave(): Boolean =
            currentPrefs.pauseOnPowerSaver && (powerManager?.isPowerSaveMode == true)

        private fun applyCurrentThermalCap() {
            if (Build.VERSION.SDK_INT >= 29 && currentPrefs.adaptiveThermal) {
                val status = runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
                applyThermalCap(status)
            } else {
                renderThread?.updateThermalCapFps(120)
            }
        }

        private fun applyThermalCap(status: Int) {
            if (!currentPrefs.adaptiveThermal) {
                renderThread?.updateThermalCapFps(120)
                return
            }
            renderThread?.updateThermalCapFps(FramePolicy.thermalLimit(status))
        }

        private fun updateThermalRegistration() {
            if (Build.VERSION.SDK_INT < 29) return
            val listener = thermalListener ?: return
            val want = showing && renderThread != null && currentPrefs.adaptiveThermal && !shouldPauseForPowerSave()
            if (want && !thermalListenerRegistered) {
                runCatching {
                    powerManager?.addThermalStatusListener(listener)
                    thermalListenerRegistered = true
                }
            } else if (!want && thermalListenerRegistered) {
                runCatching { powerManager?.removeThermalStatusListener(listener) }
                thermalListenerRegistered = false
            }
        }

        private fun updateVisibilityAndSensors() {
            val visibleNow = showing
            val paused = visibleNow && shouldPauseForPowerSave()
            val moving = visibleNow && !paused && renderThread != null
            if (!visibleNow) renderThread?.setVisible(false)
            if (visibleNow) {
                renderThread?.setPausedForPowerSave(paused)
                applyCurrentThermalCap()
                renderThread?.setVisible(true)
            }
            syncDirectVideoPlayback()
            updateThermalRegistration()
            val touch = moving && currentPrefs.globalTouchRipples && currentConfig.touchRipples
            if (touch != touchEnabled) {
                touchEnabled = touch
                setTouchEventsEnabled(touch)
            }
            val parallax = moving && currentConfig.parallax > 0.001f
            val offsets = parallax && currentPrefs.swipeParallaxEnabled
            if (offsetsEnabled != offsets) {
                offsetsEnabled = offsets
                setOffsetNotificationsEnabled(offsets)
                if (!offsets) renderThread?.setSwipeOffset(0.5f)
            }
            val want = parallax && currentPrefs.tiltParallaxEnabled && accelSensor != null
            if (want && !sensorRegistered) {
                sensorRegistered = sensorManager?.registerListener(
                    this, accelSensor, SensorManager.SENSOR_DELAY_UI
                ) == true
            } else if (!want && sensorRegistered) {
                unregisterTiltSensor()
            }
        }

        private fun unregisterTiltSensor() {
            if (sensorRegistered) {
                sensorManager?.unregisterListener(this)
                sensorRegistered = false
            }
            renderThread?.setTiltOffset(0f, 0f)
        }

        override fun onDestroy() {
            unregisterTiltSensor()
            val listener = thermalListener
            if (Build.VERSION.SDK_INT >= 29 && listener != null && thermalListenerRegistered) {
                runCatching { powerManager?.removeThermalStatusListener(listener) }
                thermalListenerRegistered = false
            }
            if (receiverRegistered) {
                runCatching { unregisterReceiver(systemReceiver) }
                receiverRegistered = false
            }
            repository.prefs.unregisterOnSharedPreferenceChangeListener(this)
            handler.removeCallbacks(applySettings)
            stopDirectVideo()
            stopRenderer()
            super.onDestroy()
        }
    }

    companion object {
        private const val TAG = "AetherWallpaperService"
    }
}
