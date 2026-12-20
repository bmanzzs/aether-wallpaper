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
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceHolder
import com.aether.livewall.data.WallpaperRepository
import com.aether.livewall.model.AppPreferences
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.render.EglRenderThread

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
        private val displayManager =
            getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

        private var renderThread: EglRenderThread? = null
        private var currentConfig: WallpaperConfig = repository.getHomeWallpaper()
        private var currentPrefs: AppPreferences = repository.loadPreferences()
        private var showingLockOnSharedEngine = false
        private var screenOn = true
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
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> applyPowerSaveState()
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOn = false
                        showingLockOnSharedEngine = true
                        updateVisibilityAndSensors()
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
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(true)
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
            updateThermalRegistration()
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            stopThread()
            screenOn = powerManager?.isInteractive != false
            showingLockOnSharedEngine = keyguardManager?.isKeyguardLocked == true
            refreshState()
            val frame = holder.surfaceFrame
            val w = frame.width().coerceAtLeast(1)
            val h = frame.height().coerceAtLeast(1)
            val displayHz = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
                ?.takeIf { it >= 24f } ?: 60f
            val thread = EglRenderThread(
                windowSurface = holder.surface,
                initialWidth = w,
                initialHeight = h,
                initialConfig = currentConfig,
                initialFps = currentPrefs.frameRateMode.targetFps,
                initialShaderScale = currentPrefs.shaderQuality.scale,
                displayRefreshHz = displayHz,
                frameRateSurface = holder.surface,
                nameTag = "AetherWallpaperGL"
            )
            thread.setVisible(isVisible && screenOn)
            thread.setPausedForPowerSave(shouldPauseForPowerSave())
            renderThread = thread
            applyCurrentThermalCap()
            thread.start()
            updateSensorRegistration()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            renderThread?.updateSize(width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            unregisterTiltSensor()
            stopThread()
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            screenOn = powerManager?.isInteractive != false
            if (visible && screenOn) {
                showingLockOnSharedEngine = keyguardManager?.isKeyguardLocked == true
                refreshState()
                applyPowerSaveState()
                applyCurrentThermalCap()
            }
            updateVisibilityAndSensors()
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
            if (currentPrefs.swipeParallaxEnabled) {
                renderThread?.setSwipeOffset(xOffset)
            } else {
                renderThread?.setSwipeOffset(0.5f)
            }
        }

        override fun onTouchEvent(event: MotionEvent) {
            if (screenOn && currentPrefs.globalTouchRipples && currentConfig.touchRipples) {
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
            if (!screenOn || !currentPrefs.tiltParallaxEnabled || currentConfig.parallax <= 0.001f) return
            val ax = (-event.values[0] / 5.5f).coerceIn(-1f, 1f)
            val ay = ((event.values[1] - 4.5f) / 6.5f).coerceIn(-1f, 1f)
            renderThread?.setTiltOffset(ax, ay)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
            refreshState()
            updateThermalRegistration()
            applyCurrentThermalCap()
            updateSensorRegistration()
            applyPowerSaveState()
        }

        private fun resolveTargetConfig(): WallpaperConfig {
            if (Build.VERSION.SDK_INT >= 34) {
                val flags = runCatching { wallpaperFlags }.getOrDefault(0)
                val isLock = (flags and WallpaperManager.FLAG_LOCK) != 0
                val isSystem = (flags and WallpaperManager.FLAG_SYSTEM) != 0
                if (isLock && !isSystem) return repository.getLockWallpaper()
                if (isSystem && !isLock) return repository.getHomeWallpaper()
            }
            return if (showingLockOnSharedEngine) {
                repository.getLockWallpaper()
            } else {
                repository.getHomeWallpaper()
            }
        }

        private fun refreshState() {
            currentPrefs = repository.loadPreferences()
            currentConfig = resolveTargetConfig()
            renderThread?.updateConfig(currentConfig)
            renderThread?.updateTargetFps(currentPrefs.frameRateMode.targetFps)
            renderThread?.updateShaderScale(currentPrefs.shaderQuality.scale)
        }

        private fun shouldPauseForPowerSave(): Boolean =
            currentPrefs.pauseOnPowerSaver && (powerManager?.isPowerSaveMode == true)

        private fun applyPowerSaveState() {
            renderThread?.setPausedForPowerSave(shouldPauseForPowerSave())
        }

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
            val cap = when {
                status >= PowerManager.THERMAL_STATUS_SEVERE -> 30
                status >= PowerManager.THERMAL_STATUS_MODERATE -> 60
                else -> 120
            }
            renderThread?.updateThermalCapFps(cap)
        }

        private fun updateThermalRegistration() {
            if (Build.VERSION.SDK_INT < 29) return
            val listener = thermalListener ?: return
            if (currentPrefs.adaptiveThermal && !thermalListenerRegistered) {
                runCatching {
                    powerManager?.addThermalStatusListener(listener)
                    thermalListenerRegistered = true
                }
            } else if (!currentPrefs.adaptiveThermal && thermalListenerRegistered) {
                runCatching { powerManager?.removeThermalStatusListener(listener) }
                thermalListenerRegistered = false
            }
        }

        private fun updateVisibilityAndSensors() {
            renderThread?.setVisible(isVisible && screenOn)
            updateSensorRegistration()
        }

        private fun updateSensorRegistration() {
            val want = isVisible &&
                screenOn &&
                currentPrefs.tiltParallaxEnabled &&
                currentConfig.parallax > 0.001f &&
                accelSensor != null
            if (want && !sensorRegistered) {
                sensorManager?.registerListener(
                    this,
                    accelSensor,
                    SensorManager.SENSOR_DELAY_UI
                )
                sensorRegistered = true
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

        private fun stopThread() {
            val thread = renderThread ?: return
            renderThread = null
            thread.requestStop()
            runCatching { thread.join(900L) }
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
            stopThread()
            super.onDestroy()
        }
    }
}
