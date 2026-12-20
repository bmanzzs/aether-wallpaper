package com.aether.livewall.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.aether.livewall.model.WallpaperConfig
import kotlin.math.abs
import kotlin.math.min

/**
 * Battery-tuned EGL14 render thread driving [AetherSceneRenderer] on either a WallpaperService
 * Surface or a Compose TextureView SurfaceTexture.
 * Uses hardware vsync swap interval, zero per-frame heap allocations, a fixed 4-slot primitive
 * ripple ring buffer, and optional thermal frame-rate capping.
 */
class EglRenderThread(
    private val windowSurface: Any,
    private val initialWidth: Int,
    private val initialHeight: Int,
    private val initialConfig: WallpaperConfig,
    private val initialFps: Int = 60,
    private val initialShaderScale: Float = 0.75f,
    private val displayRefreshHz: Float = 60f,
    private val frameRateSurface: Surface? = windowSurface as? Surface,
    private val nameTag: String = "AetherGL",
    private val onStopped: (() -> Unit)? = null
) : Thread(nameTag) {

    @Volatile
    private var config: WallpaperConfig = initialConfig

    @Volatile
    private var targetFps: Int = initialFps.coerceIn(15, 120)

    @Volatile
    private var thermalCapFps: Int = 120

    @Volatile
    private var shaderScale: Float = initialShaderScale.coerceIn(0.45f, 1.0f)

    @Volatile
    private var lastVotedFps: Float = -1f

    @Volatile
    private var surfaceWidth: Int = initialWidth.coerceAtLeast(1)

    @Volatile
    private var surfaceHeight: Int = initialHeight.coerceAtLeast(1)

    @Volatile
    private var viewWidth: Int = initialWidth.coerceAtLeast(1)

    @Volatile
    private var viewHeight: Int = initialHeight.coerceAtLeast(1)

    @Volatile
    private var visible: Boolean = true

    @Volatile
    private var pausedForPowerSave: Boolean = false

    @Volatile
    private var running: Boolean = true

    @Volatile
    private var swipeParallaxX: Float = 0f

    @Volatile
    private var tiltParallaxX: Float = 0f

    @Volatile
    private var tiltParallaxY: Float = 0f

    @Volatile
    private var sizeChanged: Boolean = false

    private val lock = Object()
    private val rippleLock = Object()
    // Zero-allocation fixed 4-slot ring buffer for touch ripples
    private val rX = FloatArray(4)
    private val rY = FloatArray(4)
    private val rStart = DoubleArray(4) { -100.0 }
    private val rStrength = FloatArray(4)
    private val rUniform = FloatArray(16)
    private var rippleWriteIdx = 0

    @Volatile
    private var currentTimeSec: Double = CLOCK_START_SEC

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    fun updateConfig(newConfig: WallpaperConfig) {
        config = newConfig
        wake()
    }

    fun updateTargetFps(fps: Int) {
        targetFps = fps.coerceIn(15, 120)
        wake()
    }

    fun updateThermalCapFps(capFps: Int) {
        thermalCapFps = capFps.coerceIn(15, 120)
        wake()
    }

    fun updateShaderScale(scale: Float) {
        shaderScale = scale.coerceIn(0.45f, 1.0f)
        wake()
    }

    fun updateSize(width: Int, height: Int, logicalWidth: Int = width, logicalHeight: Int = height) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        viewWidth = logicalWidth.coerceAtLeast(1)
        viewHeight = logicalHeight.coerceAtLeast(1)
        sizeChanged = true
        wake()
    }

    fun setVisible(isVisible: Boolean) {
        visible = isVisible
        wake()
    }

    fun setPausedForPowerSave(paused: Boolean) {
        pausedForPowerSave = paused
        wake()
    }

    fun setSwipeOffset(xOffset: Float) {
        swipeParallaxX = ((xOffset - 0.5f) * 2f).coerceIn(-1f, 1f)
    }

    fun setTiltOffset(x: Float, y: Float) {
        tiltParallaxX = x.coerceIn(-1f, 1f)
        tiltParallaxY = y.coerceIn(-1f, 1f)
    }

    fun addRipple(screenX: Float, screenY: Float, strength: Float = 1.0f) {
        val w = viewWidth.toFloat().coerceAtLeast(1f)
        val h = viewHeight.toFloat().coerceAtLeast(1f)
        val minDim = min(w, h)
        val nx = (screenX / w - 0.5f) * (w / minDim)
        val ny = (1f - screenY / h - 0.5f) * (h / minDim)
        synchronized(rippleLock) {
            val i = rippleWriteIdx
            rX[i] = nx
            rY[i] = ny
            rStart[i] = currentTimeSec
            rStrength[i] = strength.coerceIn(0.2f, 1.4f)
            rippleWriteIdx = (i + 1) and 3
        }
        wake()
    }

    fun requestStop() {
        running = false
        wake()
    }

    private fun applySurfaceFrameRate(fps: Float) {
        if (Build.VERSION.SDK_INT < 30) return
        val surf = frameRateSurface ?: return
        if (!surf.isValid) return
        if (abs(fps - lastVotedFps) < 0.1f) return
        lastVotedFps = fps
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                surf.setFrameRate(
                    fps,
                    Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                )
            } else {
                @Suppress("DEPRECATION")
                surf.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
        }
    }

    private fun desiredVoteFps(): Float {
        if (!visible || pausedForPowerSave) return 0f
        return min(targetFps, thermalCapFps).toFloat()
    }

    private fun wake() {
        synchronized(lock) { lock.notifyAll() }
    }

    private fun packActiveRipples(nowSec: Double): Int {
        var count = 0
        synchronized(rippleLock) {
            for (i in 0 until 4) {
                val strength = rStrength[i]
                if (strength <= 0.001f) continue
                val age = nowSec - rStart[i]
                if (age < 0.0 || age > 2.2) {
                    rStrength[i] = 0f
                    continue
                }
                val base = count * 4
                rUniform[base] = rX[i]
                rUniform[base + 1] = rY[i]
                rUniform[base + 2] = age.toFloat()
                rUniform[base + 3] = strength
                count++
            }
        }
        return count
    }

    /**
     * Wraps the Double clock back into a high-precision range while invisible (screen off),
     * shifting active ripple start times identically so ripple ages stay continuous.
     */
    private fun wrapClockIfNeeded() {
        synchronized(rippleLock) {
            val excess = currentTimeSec - CLOCK_START_SEC
            if (excess >= CLOCK_WRAP_SEC) {
                val shift = kotlin.math.floor(excess / CLOCK_WRAP_SEC) * CLOCK_WRAP_SEC
                currentTimeSec -= shift
                for (i in 0 until 4) {
                    rStart[i] -= shift
                }
            }
        }
    }

    override fun run() {
        val renderer = AetherSceneRenderer()
        if (!initEgl()) {
            Log.e(TAG, "EGL init failed for $nameTag")
            releaseEgl()
            return
        }

        try {
            // Lock swaps to hardware display vsync to eliminate wasted off-sync frames.
            EGL14.eglSwapInterval(eglDisplay, 1)
            renderer.initGl()
            renderer.setSize(surfaceWidth, surfaceHeight)
            applySurfaceFrameRate(desiredVoteFps())
            var lastNs = SystemClock.elapsedRealtimeNanos()
            var mediaPaused = false
            var drewStaticOnce = false

            while (running) {
                if (!visible) {
                    if (!mediaPaused) {
                        renderer.pauseMedia()
                        mediaPaused = true
                    }
                    applySurfaceFrameRate(0f)
                    wrapClockIfNeeded()
                    synchronized(lock) {
                        if (running && !visible) {
                            runCatching { lock.wait() }
                        }
                    }
                    lastNs = SystemClock.elapsedRealtimeNanos()
                    continue
                }

                if (pausedForPowerSave && drewStaticOnce) {
                    if (!mediaPaused) {
                        renderer.pauseMedia()
                        mediaPaused = true
                    }
                    applySurfaceFrameRate(0f)
                    synchronized(lock) {
                        if (running && pausedForPowerSave && visible) {
                            runCatching { lock.wait() }
                        }
                    }
                    lastNs = SystemClock.elapsedRealtimeNanos()
                    continue
                }

                applySurfaceFrameRate(desiredVoteFps())

                if (mediaPaused) {
                    renderer.resumeMedia()
                    mediaPaused = false
                }

                if (sizeChanged) {
                    sizeChanged = false
                    renderer.setSize(surfaceWidth, surfaceHeight)
                }

                val nowNs = SystemClock.elapsedRealtimeNanos()
                val dtDouble = ((nowNs - lastNs) / 1_000_000_000.0).coerceIn(0.001, 0.08)
                val dt = dtDouble.toFloat()
                lastNs = nowNs
                val frameTimeSec: Double = if (!pausedForPowerSave) {
                    synchronized(rippleLock) {
                        currentTimeSec += dtDouble
                        currentTimeSec
                    }
                } else {
                    currentTimeSec
                }

                val rippleCount = packActiveRipples(frameTimeSec)
                val parX = (swipeParallaxX * 0.65f + tiltParallaxX * 0.55f).coerceIn(-1f, 1f)
                val parY = (tiltParallaxY * 0.55f).coerceIn(-1f, 1f)

                renderer.renderFrame(
                    config = config,
                    timeSec = frameTimeSec.toFloat(),
                    targetParallaxX = parX,
                    targetParallaxY = parY,
                    rippleUniform = rUniform,
                    rippleCount = rippleCount,
                    dtSec = dt,
                    shaderScale = shaderScale
                )
                drewStaticOnce = true

                if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                    val err = EGL14.eglGetError()
                    Log.w(TAG, "eglSwapBuffers failed: 0x${Integer.toHexString(err)}")
                    if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_CONTEXT_LOST) {
                        break
                    }
                }

                val effectiveFps = min(targetFps, thermalCapFps)
                // For 120 Hz, eglSwapInterval(1) already aligns tightly to the display vsync
                // without extra timer wakeups; for lower targets, sleep exact remaining budget.
                if (effectiveFps < 100) {
                    val budgetNs = 1_000_000_000L / effectiveFps
                    val spentNs = SystemClock.elapsedRealtimeNanos() - nowNs
                    val sleepNs = budgetNs - spentNs
                    if (sleepNs > 1_000_000L) {
                        val ms = sleepNs / 1_000_000L
                        val ns = (sleepNs % 1_000_000L).toInt()
                        synchronized(lock) {
                            if (running) runCatching { lock.wait(ms, ns) }
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Render loop crashed ($nameTag)", t)
        } finally {
            runCatching { applySurfaceFrameRate(0f) }
            runCatching { renderer.release() }
            releaseEgl()
            runCatching { onStopped?.invoke() }
        }
    }

    private fun initEgl(): Boolean {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay === EGL14.EGL_NO_DISPLAY) return false

        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x00000040, // EGL_OPENGL_ES3_BIT_KHR
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 0,
            EGL14.EGL_STENCIL_SIZE, 0,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
            configAttribs[1] = EGL14.EGL_OPENGL_ES2_BIT
            if (!EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0) || numConfigs[0] == 0) {
                return false
            }
        }
        val eglConfig = configs[0] ?: return false

        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext === EGL14.EGL_NO_CONTEXT) return false

        val surfAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, windowSurface, surfAttribs, 0)
        if (eglSurface === EGL14.EGL_NO_SURFACE) return false

        return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
    }

    private fun releaseEgl() {
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT
            )
            if (eglSurface !== EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
                eglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext !== EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    companion object {
        private const val TAG = "EglRenderThread"
        private const val CLOCK_START_SEC = 2.4
        private const val CLOCK_WRAP_SEC = 1800.0
    }
}
