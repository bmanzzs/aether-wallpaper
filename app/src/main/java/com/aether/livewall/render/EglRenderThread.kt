package com.aether.livewall.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Battery-tuned EGL14 render thread driving [AetherSceneRenderer] on either a WallpaperService
 * Surface or a Compose TextureView SurfaceTexture.
 * Uses a Looper + Choreographer to draw strictly on every Nth display vsync, Surface.setFrameRate
 * hints on API 30+, zero per-frame heap allocations, and a fixed 4-slot primitive ripple buffer.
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

    @Volatile
    private var contentDirty: Boolean = true

    @Volatile
    private var configDirty: Boolean = true

    @Volatile
    private var lastInteractionNs: Long = SystemClock.elapsedRealtimeNanos()

    @Volatile
    private var renderHandler: Handler? = null

    private val wakePending = AtomicBoolean(false)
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
        configDirty = true
        contentDirty = true
        lastInteractionNs = SystemClock.elapsedRealtimeNanos()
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
        contentDirty = true
        wake()
    }

    fun updateSize(width: Int, height: Int, logicalWidth: Int = width, logicalHeight: Int = height) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        viewWidth = logicalWidth.coerceAtLeast(1)
        viewHeight = logicalHeight.coerceAtLeast(1)
        sizeChanged = true
        contentDirty = true
        wake()
    }

    fun setVisible(isVisible: Boolean) {
        visible = isVisible
        if (isVisible) {
            contentDirty = true
            lastInteractionNs = SystemClock.elapsedRealtimeNanos()
        }
        wake()
    }

    fun setPausedForPowerSave(paused: Boolean) {
        pausedForPowerSave = paused
        if (!paused) contentDirty = true
        wake()
    }

    fun setSwipeOffset(xOffset: Float) {
        val next = ((xOffset - 0.5f) * 2f).coerceIn(-1f, 1f)
        val delta = abs(next - swipeParallaxX)
        if (delta > 0.001f) {
            swipeParallaxX = next
            if (delta > 0.005f) {
                lastInteractionNs = SystemClock.elapsedRealtimeNanos()
            }
            contentDirty = true
            wake()
        }
    }

    fun setTiltOffset(x: Float, y: Float) {
        val nx = x.coerceIn(-1f, 1f)
        val ny = y.coerceIn(-1f, 1f)
        val dx = abs(nx - tiltParallaxX)
        val dy = abs(ny - tiltParallaxY)
        if (dx > 0.003f || dy > 0.003f) {
            tiltParallaxX = nx
            tiltParallaxY = ny
            if (dx > 0.02f || dy > 0.02f) {
                lastInteractionNs = SystemClock.elapsedRealtimeNanos()
            }
            contentDirty = true
            wake()
        }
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
        lastInteractionNs = SystemClock.elapsedRealtimeNanos()
        contentDirty = true
        wake()
    }

    fun requestStop() {
        running = false
        val h = renderHandler
        if (h != null) {
            h.post {
                stopLoopOnThread()
            }
        }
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

    private fun desiredEffectiveFps(nowNs: Long, hasRipples: Boolean): Int {
        val base = min(targetFps, thermalCapFps).coerceAtLeast(1)
        val photoIdle = config.kind == WallpaperKind.PHOTO &&
            !hasRipples &&
            (nowNs - lastInteractionNs) > PHOTO_IDLE_DELAY_NS
        return if (photoIdle) min(base, PHOTO_IDLE_FPS) else base
    }

    private fun desiredVoteFps(nowNs: Long = SystemClock.elapsedRealtimeNanos()): Float {
        if (!visible || pausedForPowerSave) return 0f
        return desiredEffectiveFps(nowNs, hasActiveRipples()).toFloat()
    }

    private var looperRef: Looper? = null
    private var choreographerRef: Choreographer? = null
    private var frameCallbackRef: Choreographer.FrameCallback? = null
    private var frameScheduled = false
    private var activeWakeFn: (() -> Unit)? = null

    private fun wake() {
        val h = renderHandler ?: return
        val fn = activeWakeFn ?: return
        if (wakePending.compareAndSet(false, true)) {
            h.post(fn)
        }
    }

    private fun stopLoopOnThread() {
        val cb = frameCallbackRef
        if (cb != null && frameScheduled) {
            choreographerRef?.removeFrameCallback(cb)
            frameScheduled = false
        }
        looperRef?.quit()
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
        if (!running) {
            runCatching { onStopped?.invoke() }
            return
        }
        Looper.prepare()
        val looper = Looper.myLooper() ?: return
        val handler = Handler(looper)
        val choreographer = Choreographer.getInstance()
        looperRef = looper
        choreographerRef = choreographer
        renderHandler = handler

        val renderer = AetherSceneRenderer()
        if (!initEgl()) {
            Log.e(TAG, "EGL init failed for $nameTag")
            releaseEgl()
            renderHandler = null
            runCatching { onStopped?.invoke() }
            return
        }

        var lastNs = SystemClock.elapsedRealtimeNanos()
        var mediaPaused = false
        var drewStaticOnce = false
        var vsyncCount = 0L

        fun scheduleNextFrame() {
            val cb = frameCallbackRef ?: return
            if (!frameScheduled && running) {
                frameScheduled = true
                choreographer.postFrameCallback(cb)
            }
        }

        fun drawOrSchedule(frameTimeNanos: Long, force: Boolean) {
            if (!running) {
                stopLoopOnThread()
                return
            }

            if (!visible) {
                if (!mediaPaused) {
                    renderer.pauseMedia()
                    mediaPaused = true
                }
                applySurfaceFrameRate(0f)
                wrapClockIfNeeded()
                lastNs = frameTimeNanos
                return
            }

            if (pausedForPowerSave && drewStaticOnce) {
                if (!mediaPaused) {
                    renderer.pauseMedia()
                    mediaPaused = true
                }
                applySurfaceFrameRate(0f)
                lastNs = frameTimeNanos
                return
            }

            if (mediaPaused) {
                renderer.resumeMedia()
                mediaPaused = false
                lastNs = frameTimeNanos
            }

            val sizeDirty = sizeChanged
            if (sizeDirty) {
                sizeChanged = false
                renderer.setSize(surfaceWidth, surfaceHeight)
            }

            val hasRipples = hasActiveRipples()
            val effectiveFps = desiredEffectiveFps(frameTimeNanos, hasRipples)
            applySurfaceFrameRate(if (!visible || pausedForPowerSave) 0f else effectiveFps.toFloat())
            val vsyncStep = max(1, (displayRefreshHz / effectiveFps.toFloat()).roundToInt())

            vsyncCount++
            val urgent = force || sizeDirty || configDirty || !drewStaticOnce
            if (!urgent && !hasRipples && (vsyncCount % vsyncStep != 0L)) {
                scheduleNextFrame()
                return
            }

            val dtDouble = ((frameTimeNanos - lastNs) / 1_000_000_000.0).coerceIn(0.001, 0.08)
            val dt = dtDouble.toFloat()
            lastNs = frameTimeNanos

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
            configDirty = false
            contentDirty = false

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
                    running = false
                    stopLoopOnThread()
                    return
                }
            }

            val needsNext = renderer.needsAnotherFrame(
                config = config,
                targetParallaxX = parX,
                targetParallaxY = parY,
                hasRipples = rippleCount > 0 || hasActiveRipples()
            )
            if (!pausedForPowerSave && visible && needsNext) {
                scheduleNextFrame()
            }
        }

        val frameCb = Choreographer.FrameCallback { frameTimeNanos ->
            frameScheduled = false
            drawOrSchedule(frameTimeNanos, force = false)
        }
        frameCallbackRef = frameCb

        activeWakeFn = {
            wakePending.set(false)
            if (!running) {
                stopLoopOnThread()
            } else if (visible && (!pausedForPowerSave || !drewStaticOnce)) {
                if (contentDirty || sizeChanged || configDirty || hasActiveRipples()) {
                    scheduleNextFrame()
                }
            } else if (!visible || (pausedForPowerSave && drewStaticOnce)) {
                // Transition cleanly into idle (pause media + release frame rate vote + wrap clock)
                drawOrSchedule(SystemClock.elapsedRealtimeNanos(), force = false)
            }
        }

        try {
            EGL14.eglSwapInterval(eglDisplay, 1)
            renderer.setCallbackHandler(handler) {
                contentDirty = true
                wake()
            }
            renderer.initGl()
            renderer.setSize(surfaceWidth, surfaceHeight)
            applySurfaceFrameRate(desiredVoteFps())
            if (!running) return
            drawOrSchedule(SystemClock.elapsedRealtimeNanos(), force = true)
            if (running) {
                Looper.loop()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Render loop crashed ($nameTag)", t)
        } finally {
            activeWakeFn = null
            frameCallbackRef = null
            choreographerRef = null
            renderHandler = null
            looperRef = null
            runCatching { applySurfaceFrameRate(0f) }
            runCatching { renderer.release() }
            releaseEgl()
            runCatching { onStopped?.invoke() }
        }
    }

    private fun hasActiveRipples(): Boolean {
        synchronized(rippleLock) {
            for (i in 0 until 4) {
                if (rStrength[i] > 0.001f) return true
            }
        }
        return false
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
        private const val PHOTO_IDLE_DELAY_NS = 1_500_000_000L
        private const val PHOTO_IDLE_FPS = 20
    }
}
