package com.aether.livewall.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.opengl.GLES30
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min

/**
 * Battery-tuned EGL14 render thread driving [AetherSceneRenderer] on either a WallpaperService
 * Surface or a Compose-hosted SurfaceView.
 * Paces frames by monotonic VSYNC timestamps across variable refresh rates, with Surface.setFrameRate
 * hints on API 30+, zero per-frame heap allocations, and a fixed 4-slot primitive ripple buffer.
 */
class EglRenderThread(
    private val windowSurface: Surface,
    private val initialWidth: Int,
    private val initialHeight: Int,
    private val initialConfig: WallpaperConfig,
    private val initialFps: Int = 60,
    private val initialShaderScale: Float = 0.75f,
    private val nameTag: String = "AetherGL"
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
    private var lastInteractionNs: Long = System.nanoTime()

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
        if (config == newConfig) return
        config = newConfig
        configDirty = true
        contentDirty = true
        lastInteractionNs = System.nanoTime()
        wake()
    }

    fun updateTargetFps(fps: Int) {
        if (fps == targetFps) return
        targetFps = fps.coerceIn(15, 120)
        contentDirty = true
        wake()
    }

    fun updateThermalCapFps(capFps: Int) {
        if (thermalCapFps == capFps) return
        thermalCapFps = capFps.coerceIn(15, 120)
        contentDirty = true
        wake()
    }

    fun updateShaderScale(scale: Float) {
        if (scale == shaderScale) return
        shaderScale = scale.coerceIn(0.45f, 1.0f)
        configDirty = true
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
        if (visible == isVisible) return
        visible = isVisible
        if (isVisible) {
            contentDirty = true
            lastInteractionNs = System.nanoTime()
        }
        wake()
    }

    fun setPausedForPowerSave(paused: Boolean) {
        if (pausedForPowerSave == paused) return
        pausedForPowerSave = paused
        if (!paused) {
            contentDirty = true
            lastInteractionNs = System.nanoTime()
        }
        wake()
    }

    fun setSwipeOffset(xOffset: Float) {
        val next = ((xOffset - 0.5f) * 2f).coerceIn(-1f, 1f)
        val delta = abs(next - swipeParallaxX)
        if (delta > 0.001f) {
            swipeParallaxX = next
            if (delta > 0.005f) {
                lastInteractionNs = System.nanoTime()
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
        if (dx > 0.012f || dy > 0.012f || (nx == 0f && ny == 0f && dx + dy > 0f)) {
            tiltParallaxX = nx
            tiltParallaxY = ny
            // Sensor noise alone must not keep the wallpaper at its interaction frame rate.
            contentDirty = true
            wake()
        }
    }

    fun addRipple(screenX: Float, screenY: Float, strength: Float = 1.0f) {
        if (!visible || pausedForPowerSave) return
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
        lastInteractionNs = System.nanoTime()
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
        val surf = windowSurface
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

    private var looperRef: Looper? = null
    private var choreographerRef: Choreographer? = null
    private var frameCallbackRef: Choreographer.FrameCallback? = null
    private var frameScheduled = false
    @Volatile
    private var activeWakeFn: Runnable? = null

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
        if (!running) return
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
            return
        }

        val pacer = FramePacer()
        val pressure = GpuPressure()
        var lastDrawNs = 0L
        var lastScene = initialConfig.shaderKind
        var lastKind = initialConfig.kind
        var lastScale = shaderScale
        var lastFps = 0
        var mediaPaused = false
        var drewFrame = false
        var gpuFence = 0L
        var retrying = false

        fun clearFence() {
            if (gpuFence != 0L) {
                GLES30.glDeleteSync(gpuFence)
                gpuFence = 0L
            }
        }

        fun scheduleNextFrame(immediate: Boolean = false) {
            val cb = frameCallbackRef ?: return
            if (frameScheduled || !running || !visible) return
            frameScheduled = true
            val delay = if (immediate) 0L else pacer.delayMs(System.nanoTime())
            if (delay == 0L) choreographer.postFrameCallback(cb)
            else choreographer.postFrameCallbackDelayed(cb, delay)
        }

        fun sleep() {
            if (frameScheduled) {
                frameCallbackRef?.let { choreographer.removeFrameCallback(it) }
                frameScheduled = false
            }
            if (!mediaPaused) {
                renderer.pauseMedia()
                mediaPaused = true
                synchronized(rippleLock) { rStrength.fill(0f) }
                wrapClockIfNeeded()
                clearFence()
                pacer.reset()
                lastDrawNs = 0L
                retrying = false
            }
            applySurfaceFrameRate(0f)
        }

        fun needsStill(): Boolean = !drewFrame || sizeChanged || configDirty

        fun drawOrSchedule(now: Long) {
            if (!running) {
                stopLoopOnThread()
                return
            }
            val paused = pausedForPowerSave
            if (!visible || (paused && !needsStill())) {
                sleep()
                return
            }

            val cfg = config
            val quality = shaderScale
            val sceneChanged = cfg.shaderKind != lastScene || cfg.kind != lastKind
            if (sceneChanged || quality != lastScale || sizeChanged) {
                pressure.reset()
                pacer.reset()
                lastScene = cfg.shaderKind
                lastKind = cfg.kind
                lastScale = quality
                lastDrawNs = 0L
            }
            val idle = now - lastInteractionNs >= FramePolicy.ACTIVE_NS
            val thermal = thermalCapFps
            val fps = FramePolicy.fps(cfg.kind, cfg.shaderKind, targetFps, thermal, pressure.level, idle)
            applySurfaceFrameRate(if (paused) 0f else fps.toFloat())
            // Never bypass pacing for accelerometer, touch or slider events.
            if (!pacer.due(now, fps) && !paused) {
                scheduleNextFrame()
                return
            }

            // Keep at most one expensive shader draw in flight. Poll once without waiting on
            // the GPU. If it is still busy, leave time for the launcher and retry next VSYNC.
            if (gpuFence != 0L) {
                val busy = GLES30.glClientWaitSync(gpuFence, 0, 0L) == GLES30.GL_TIMEOUT_EXPIRED
                if (busy && !paused && !sceneChanged && lastDrawNs != 0L && now - lastDrawNs < 250_000_000L) {
                    pressure.sample(now, overloaded = true)
                    retrying = true
                    scheduleNextFrame(immediate = true)
                    return
                }
                clearFence()
            }
            if (mediaPaused) {
                if (!paused && !sceneChanged) renderer.resumeMedia()
                mediaPaused = false
            }
            if (sizeChanged) {
                sizeChanged = false
                renderer.setSize(surfaceWidth, surfaceHeight)
            }
            val elapsed = if (lastDrawNs == 0L) 0L else now - lastDrawNs
            if (cfg.kind == WallpaperKind.SHADER && elapsed > 0L && fps == lastFps && !retrying && !paused) {
                // Some EGL drivers absorb backpressure inside swapBuffers before the fence
                // check. Also detect repeated long gaps without treating normal VSYNC rounding as load.
                pressure.sample(now, overloaded = elapsed > 1_000_000_000L / fps + 14_000_000L)
            }
            retrying = false
            lastFps = fps
            lastDrawNs = now
            pacer.submitted(now)
            val dt = (elapsed / 1_000_000_000.0).coerceIn(0.0, 0.10)
            if (!paused) currentTimeSec += dt
            val rippleCount = if (paused) 0 else packActiveRipples(currentTimeSec)
            val parX = (swipeParallaxX * 0.65f + tiltParallaxX * 0.55f).coerceIn(-1f, 1f)
            val parY = tiltParallaxY * 0.55f
            val scale = if (cfg.kind == WallpaperKind.SHADER) {
                FramePolicy.scale(cfg.shaderKind, surfaceWidth, surfaceHeight, quality, pressure.level, thermal)
            } else quality
            // Clear only the version we're about to draw. A racing edit must wake a held still.
            configDirty = false
            if (config !== cfg || quality != shaderScale) configDirty = true
            contentDirty = false
            // A video opened while frozen has no decoded frame yet. Use its existing still
            // without waking the decoder. On resume the real media path is restored.
            val frameConfig = if (paused && cfg.kind == WallpaperKind.VIDEO && cfg.mediaThumbPath != null) {
                cfg.copy(kind = WallpaperKind.ANIMATED_IMAGE, mediaPath = cfg.mediaThumbPath)
            } else cfg
            renderer.renderFrame(
                config = frameConfig,
                timeSec = currentTimeSec.toFloat(),
                targetParallaxX = parX,
                targetParallaxY = parY,
                rippleUniform = rUniform,
                rippleCount = rippleCount,
                dtSec = dt.toFloat(),
                shaderScale = scale
            )
            drewFrame = true
            if (cfg.kind == WallpaperKind.SHADER && !paused) {
                gpuFence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
            }
            if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                val err = EGL14.eglGetError()
                Log.w(TAG, "eglSwapBuffers failed: 0x${Integer.toHexString(err)}")
                if (err == EGL14.EGL_BAD_SURFACE || err == EGL14.EGL_CONTEXT_LOST) {
                    running = false
                    stopLoopOnThread()
                    return
                }
            }
            if (paused || !visible) {
                sleep()
            } else if (renderer.needsAnotherFrame(cfg, parX, parY, rippleCount > 0)) {
                scheduleNextFrame()
            }
        }

        frameCallbackRef = Choreographer.FrameCallback { frameTimeNanos ->
            frameScheduled = false
            drawOrSchedule(frameTimeNanos)
        }

        activeWakeFn = Runnable {
            wakePending.set(false)
            when {
                !running -> stopLoopOnThread()
                !visible || (pausedForPowerSave && !needsStill()) -> sleep()
                contentDirty || sizeChanged || configDirty || mediaPaused -> scheduleNextFrame(immediate = true)
            }
        }

        try {
            EGL14.eglSwapInterval(eglDisplay, 1)
            renderer.setCallbackHandler(handler) {
                if (visible && !pausedForPowerSave) {
                    contentDirty = true
                    scheduleNextFrame(immediate = true)
                }
            }
            renderer.initGl()
            renderer.setSize(surfaceWidth, surfaceHeight)
            if (!running) return
            if (visible) scheduleNextFrame(immediate = true) else sleep()
            if (running) Looper.loop()
        } catch (t: Throwable) {
            Log.e(TAG, "Render loop crashed ($nameTag)", t)
        } finally {
            activeWakeFn = null
            frameCallbackRef = null
            choreographerRef = null
            renderHandler = null
            looperRef = null
            runCatching { applySurfaceFrameRate(0f) }
            runCatching { clearFence() }
            runCatching { renderer.release() }
            releaseEgl()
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
