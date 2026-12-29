package com.aether.livewall.render

import android.opengl.EGL14
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import androidx.annotation.RequiresApi
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/**
 * Draws one wallpaper on a thread of its own, for the home screen as well as for the preview in the app.
 *
 * Frames follow the display's VSYNC and each is shown an equal time after it was started, so motion stays even
 * when the GPU is busy with something else. The GL context outlives its window: a surface can be detached and
 * another one attached without compiling anything again.
 */
class EglRenderThread(
    name: String,
    private val programDir: File?,
    initialConfig: WallpaperConfig,
    initialFps: Int,
    initialShaderScale: Float
) : Thread(name) {

    @Volatile
    private var config = initialConfig

    @Volatile
    private var targetFps = initialFps.coerceIn(15, 120)

    @Volatile
    private var thermalCapFps = 120

    @Volatile
    private var shaderScale = initialShaderScale.coerceIn(0.45f, 1.0f)

    @Volatile
    private var visible = true

    @Volatile
    private var pausedForPowerSave = false

    @Volatile
    private var running = true

    @Volatile
    private var swipeParallaxX = 0f

    @Volatile
    private var tiltParallaxX = 0f

    @Volatile
    private var tiltParallaxY = 0f

    @Volatile
    private var contentDirty = true

    @Volatile
    private var stillDirty = true // the last picture no longer matches the config or the size

    @Volatile
    private var lastInteractionNs = System.nanoTime()

    // The window, guarded by windowLock. While this thread holds the lock it may be drawing into the window.
    private val windowLock = ReentrantLock()
    private var window: Surface? = null
    private var windowVersion = 0
    private var windowWidth = 1
    private var windowHeight = 1

    private val wakePending = AtomicBoolean(false)

    @Volatile
    private var loop: Loop? = null

    // A ring of four touch ripples
    private val rippleLock = Any()
    private val rippleX = FloatArray(4)
    private val rippleY = FloatArray(4)
    private val rippleStart = DoubleArray(4)
    private val rippleStrength = FloatArray(4)
    private var rippleNext = 0

    @Volatile
    private var touchClock = 0.0

    /** Called on this thread when the first frame of another scene, video or photo is on its way to the screen. */
    @Volatile
    var onNewScene: ((WallpaperConfig) -> Unit)? = null

    val usable: Boolean get() = running

    fun attach(surface: Surface, width: Int, height: Int) {
        windowLock.lock()
        try {
            window = surface
            windowVersion++
            windowWidth = width.coerceAtLeast(1)
            windowHeight = height.coerceAtLeast(1)
        } finally {
            windowLock.unlock()
        }
        redrawStill()
    }

    fun updateSize(width: Int, height: Int) {
        windowLock.lock()
        try {
            if (width == windowWidth && height == windowHeight) return
            windowWidth = width.coerceAtLeast(1)
            windowHeight = height.coerceAtLeast(1)
        } finally {
            windowLock.unlock()
        }
        redrawStill()
    }

    /** Once this returns nothing is drawn into the window any more, and its owner may destroy it. */
    fun detach() {
        val locked = windowLock.tryLock(900L, TimeUnit.MILLISECONDS)
        window = null
        windowVersion++
        if (locked) windowLock.unlock()
        wake()
    }

    /** Ends the thread. Detach the window first. */
    fun release() {
        running = false
        wake()
    }

    fun updateConfig(newConfig: WallpaperConfig) {
        if (config == newConfig) return
        config = newConfig
        redrawStill()
    }

    fun updateTargetFps(fps: Int) {
        val next = fps.coerceIn(15, 120)
        if (next == targetFps) return
        targetFps = next
        redraw()
    }

    fun updateThermalCapFps(fps: Int) {
        val next = fps.coerceIn(15, 120)
        if (next == thermalCapFps) return
        thermalCapFps = next
        redraw()
    }

    fun updateShaderScale(scale: Float) {
        val next = scale.coerceIn(0.45f, 1.0f)
        if (next == shaderScale) return
        shaderScale = next
        redrawStill()
    }

    fun setVisible(isVisible: Boolean) {
        if (visible == isVisible) return
        if (isVisible) lastInteractionNs = System.nanoTime()
        visible = isVisible
        redraw()
    }

    fun setPausedForPowerSave(paused: Boolean) {
        if (pausedForPowerSave == paused) return
        if (!paused) lastInteractionNs = System.nanoTime()
        pausedForPowerSave = paused
        redraw()
    }

    /** Somebody is using the screen: keep the full frame rate. */
    fun noteInteraction() {
        lastInteractionNs = System.nanoTime()
    }

    fun setSwipeOffset(xOffset: Float) {
        val next = ((xOffset - 0.5f) * 2f).coerceIn(-1f, 1f)
        val delta = abs(next - swipeParallaxX)
        if (delta <= 0.001f) return
        swipeParallaxX = next
        if (delta > 0.005f) noteInteraction()
        redraw()
    }

    fun setTiltOffset(x: Float, y: Float) {
        val nx = x.coerceIn(-1f, 1f)
        val ny = y.coerceIn(-1f, 1f)
        val dx = abs(nx - tiltParallaxX)
        val dy = abs(ny - tiltParallaxY)
        if (dx > 0.012f || dy > 0.012f || (nx == 0f && ny == 0f && dx + dy > 0f)) {
            tiltParallaxX = nx
            tiltParallaxY = ny
            // Sensor noise alone must not count as an interaction.
            redraw()
        }
    }

    fun addRipple(x: Float, y: Float, strength: Float = 1.0f) {
        if (!visible || pausedForPowerSave) return
        val w = windowWidth.toFloat()
        val h = windowHeight.toFloat()
        val minDim = min(w, h)
        synchronized(rippleLock) {
            val i = rippleNext
            rippleX[i] = (x / w - 0.5f) * (w / minDim)
            rippleY[i] = (0.5f - y / h) * (h / minDim)
            rippleStart[i] = touchClock
            rippleStrength[i] = strength.coerceIn(0.2f, 1.4f)
            rippleNext = (i + 1) and 3
        }
        noteInteraction()
        redraw()
    }

    private fun redrawStill() {
        stillDirty = true
        noteInteraction()
        redraw()
    }

    private fun redraw() {
        contentDirty = true
        wake()
    }

    private fun wake() {
        val current = loop ?: return
        if (wakePending.compareAndSet(false, true)) current.handler.post(current)
    }

    override fun run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
        Looper.prepare()
        val current = Loop(Handler(Looper.myLooper()!!))
        try {
            if (!current.start()) return
            loop = current
            current.run()
            if (running) Looper.loop()
        } catch (t: Throwable) {
            Log.e(TAG, "Render loop crashed ($name)", t)
        } finally {
            running = false
            loop = null
            current.end()
        }
    }

    /** Everything that only the render thread touches. */
    private inner class Loop(val handler: Handler) : Runnable {

        private var core: EglCore? = null
        private var renderer = AetherSceneRenderer(programDir)
        private var eglWindow: EGLSurface? = null
        private var eglWindowVersion = 0
        private var windowFailures = 0
        private var voteFps = -1f

        private val vsync: Vsync =
            if (Build.VERSION.SDK_INT >= 33) TimelineVsync() else PlainVsync()
        private var scheduled = false
        private val pacer = FramePacer()
        private val presentClock = PresentClock()
        private val pressure = GpuPressure()

        // Frames the GPU has not finished yet
        private val fences = LongArray(2)
        private var pendingFrames = 0

        private var lastScene = config.shaderKind
        private var lastKind = config.kind
        private var lastMedia = config.mediaPath
        private var lastQuality = shaderScale
        private var lastFps = 0
        private var lastDrawNs = 0L
        private var revealNs = 0L
        private var announced: WallpaperConfig? = null
        private var asleep = true
        private var retrying = false
        private var drewFrame = false
        private var sceneClock = CLOCK_START_SEC
        private var rebuiltNs = 0L
        private val ripples = FloatArray(16)

        fun start(): Boolean {
            core = EglCore.create()
            if (core == null) {
                Log.e(TAG, "No OpenGL ES 3 context for $name")
                return false
            }
            setUpRenderer()
            return true
        }

        private fun setUpRenderer() {
            renderer.setCallbackHandler(handler) {
                if (visible && !pausedForPowerSave) {
                    contentDirty = true
                    schedule(immediate = true)
                }
            }
            renderer.initGl()
        }

        fun end() {
            vsync.cancel()
            handler.removeCallbacksAndMessages(null)
            if (core == null) return
            dropWindow()
            clearFences()
            runCatching { renderer.release() }
            core?.release()
            core = null
        }

        /** Something changed. */
        override fun run() {
            wakePending.set(false)
            when {
                !running -> Looper.myLooper()?.quit()
                window == null -> {
                    sleep()
                    dropWindow()
                }
                !visible || (pausedForPowerSave && !needsStill()) -> {
                    // The next scene is drawn while it is still hidden, so it is there when the screen appears.
                    if (!visible && needsStill()) draw(System.nanoTime(), 0L)
                    sleep()
                }
                contentDirty || asleep -> schedule(immediate = true)
            }
        }

        private fun needsStill() = !drewFrame || stillDirty

        private fun schedule(immediate: Boolean = false) {
            if (scheduled || !running || !visible) return
            scheduled = true
            vsync.request(if (immediate) 0L else pacer.delayMs(System.nanoTime()))
        }

        private fun sleep() {
            if (scheduled) {
                vsync.cancel()
                scheduled = false
            }
            if (asleep) return
            asleep = true
            renderer.pauseMedia()
            synchronized(rippleLock) { rippleStrength.fill(0f) }
            // Keep the clock small, where a 32-bit float still counts every millisecond.
            val excess = sceneClock - CLOCK_START_SEC
            if (excess >= CLOCK_WRAP_SEC) {
                sceneClock -= floor(excess / CLOCK_WRAP_SEC) * CLOCK_WRAP_SEC
                // The next look should not begin with a jump.
                if (!visible && config.kind == WallpaperKind.SHADER) {
                    stillDirty = true
                    wake()
                }
            }
            clearFences()
            pacer.reset()
            presentClock.reset()
            lastDrawNs = 0L
            retrying = false
            vote(0f)
        }

        /** [refreshes] says how many of the coming refreshes [presents] and [deadlines] describe. */
        fun onFrame(now: Long, presents: LongArray, deadlines: LongArray, refreshes: Int) {
            scheduled = false
            if (!running) {
                Looper.myLooper()?.quit()
                return
            }
            val paused = pausedForPowerSave
            if (!visible || window == null || (paused && !needsStill())) {
                sleep()
                return
            }
            val cfg = config
            if (cfg.shaderKind != lastScene || cfg.kind != lastKind || shaderScale != lastQuality) {
                pressure.reset()
                pacer.reset()
                lastDrawNs = 0L
            }
            val idle = now - lastInteractionNs >= FramePolicy.ACTIVE_NS
            val fps = FramePolicy.fps(cfg.kind, cfg.shaderKind, targetFps, thermalCapFps, pressure.level, idle)
            vote(if (paused) 0f else fps.toFloat())
            // Never bypass pacing for accelerometer, touch or slider events.
            if (!paused && !pacer.due(now, fps)) {
                schedule()
                return
            }
            if (!paused && gpuIsBehind() && lastDrawNs != 0L && now - lastDrawNs < 250_000_000L) {
                // Leave the time to the launcher and try again at the next refresh.
                pressure.sample(now, overloaded = true)
                retrying = true
                schedule(immediate = true)
                return
            }
            val period = 1_000_000_000L / fps
            val elapsed = if (lastDrawNs == 0L) 0L else now - lastDrawNs
            if (cfg.kind == WallpaperKind.SHADER && elapsed > 0L && fps == lastFps && !retrying && !paused) {
                // Some drivers wait inside the buffer swap, where the fences show nothing. The margin leaves
                // room for frame rates that do not divide the refresh rate.
                pressure.sample(now, overloaded = elapsed > period + 14_000_000L)
            }
            if (fps != lastFps) presentClock.reset()
            retrying = false
            lastFps = fps
            pacer.submitted(now)
            val presentAt = if (paused || refreshes == 0) 0L else
                presentClock.pick(now, presents, deadlines, refreshes, min(period * 4 / 5, 24_000_000L))
            if (draw(now, presentAt)) schedule() else if (paused) sleep()
        }

        /** Returns true if another frame should follow. */
        private fun draw(now: Long, presentAt: Long): Boolean {
            // From here on another change makes another picture.
            contentDirty = false
            stillDirty = false
            val cfg = config
            val quality = shaderScale
            val paused = pausedForPowerSave || !visible
            val newScene = cfg.shaderKind != lastScene || cfg.kind != lastKind || cfg.mediaPath != lastMedia
            lastScene = cfg.shaderKind
            lastKind = cfg.kind
            lastMedia = cfg.mediaPath
            lastQuality = quality

            // A video opened while frozen has no decoded frame yet. Use its existing still
            // without waking the decoder. On resume the real media path is restored.
            val frameConfig = if (paused && cfg.kind == WallpaperKind.VIDEO && cfg.mediaThumbPath != null) {
                cfg.copy(kind = WallpaperKind.ANIMATED_IMAGE, mediaPath = cfg.mediaThumbPath)
            } else cfg
            // Photos are decoded for the size of the window.
            windowLock.withLock { renderer.setSize(windowWidth, windowHeight) }
            // This may compile shaders. The window stays free meanwhile, so its owner never has to wait.
            renderer.prepare(frameConfig)
            if (asleep || newScene) {
                revealNs = now
                pressure.settle(now)
                if (asleep && !paused && !newScene) renderer.resumeMedia()
                asleep = false
            }

            val dt = if (lastDrawNs == 0L) 0.0 else ((now - lastDrawNs) / 1e9).coerceIn(0.0, 0.05)
            lastDrawNs = now
            if (!paused) {
                touchClock += dt
                // Motion picks up over the first moment. An app closing on top of it keeps the phone busy just
                // then, and what barely moves cannot be seen to stutter.
                val x = ((now - revealNs) / 6e8).coerceIn(0.0, 1.0)
                sceneClock += dt * (0.1 + 0.9 * x * x * (3.0 - 2.0 * x))
            }
            if (!paused && renderer.awaitsVideo) {
                // Rather leave the last picture on screen than show black.
                stillDirty = true
                return true
            }
            val rippleCount = if (paused) 0 else packRipples()
            val parallaxX = (swipeParallaxX * 0.65f + tiltParallaxX * 0.55f).coerceIn(-1f, 1f)
            val parallaxY = tiltParallaxY * 0.55f

            windowLock.lock()
            try {
                val egl = currentWindow()
                val gl = core
                if (egl == null || gl == null) {
                    stillDirty = true
                    return window != null && windowFailures < 30
                }
                renderer.setSize(windowWidth, windowHeight)
                renderer.renderFrame(
                    config = frameConfig,
                    timeSec = sceneClock.toFloat(),
                    targetParallaxX = parallaxX,
                    targetParallaxY = parallaxY,
                    rippleUniform = ripples,
                    rippleCount = rippleCount,
                    dtSec = dt.toFloat(),
                    shaderScale = if (cfg.kind == WallpaperKind.SHADER) FramePolicy.scale(
                        cfg.shaderKind, windowWidth, windowHeight, quality, pressure.level, thermalCapFps
                    ) else quality
                )
                if (cfg.kind == WallpaperKind.SHADER && !paused) addFence()
                if (presentAt != 0L) gl.presentAt(egl, presentAt)
                when (val error = gl.swap(egl)) {
                    EGL14.EGL_SUCCESS -> drewFrame = true
                    EGL14.EGL_CONTEXT_LOST -> {
                        rebuild(now)
                        stillDirty = true
                        return running
                    }
                    else -> {
                        // The window is gone. Its owner is about to say so.
                        Log.w(TAG, "eglSwapBuffers failed: 0x${Integer.toHexString(error)}")
                        dropWindow()
                        stillDirty = true
                        return false
                    }
                }
            } finally {
                windowLock.unlock()
            }
            val before = announced
            if (before !== cfg) {
                announced = cfg
                if (before == null || before.kind != cfg.kind || before.shaderKind != cfg.shaderKind ||
                    before.mediaPath != cfg.mediaPath
                ) onNewScene?.invoke(cfg)
            }
            return !paused && renderer.needsAnotherFrame(cfg, parallaxX, parallaxY, rippleCount > 0)
        }

        /** Call with windowLock held. */
        private fun currentWindow(): EGLSurface? {
            val surface = window
            val gl = core
            if (surface == null || gl == null) return null
            if (eglWindow != null && eglWindowVersion == windowVersion) return eglWindow
            dropWindow()
            if (eglWindowVersion != windowVersion) windowFailures = 0
            eglWindowVersion = windowVersion
            val created = if (surface.isValid) gl.createWindow(surface) else null
            if (created == null || !gl.makeCurrent(created)) {
                created?.let(gl::destroyWindow)
                windowFailures++
                return null
            }
            eglWindow = created
            announced = null
            voteFps = -1f
            return created
        }

        private fun dropWindow() {
            val old = eglWindow ?: return
            eglWindow = null
            core?.makeCurrent()
            core?.destroyWindow(old)
        }

        /** The driver threw everything away, for example after a GPU reset. */
        private fun rebuild(now: Long) {
            Log.w(TAG, "GL context lost ($name)")
            dropWindow()
            renderer.releaseMedia()
            core?.release()
            core = null
            fences.fill(0L)
            pendingFrames = 0
            renderer = AetherSceneRenderer(programDir)
            if (now - rebuiltNs < 5_000_000_000L || !start()) {
                running = false
                Looper.myLooper()?.quit()
            }
            rebuiltNs = now
        }

        private fun addFence() {
            if (pendingFrames == fences.size) dropOldestFence()
            fences[pendingFrames++] = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
        }

        private fun dropOldestFence() {
            GLES30.glDeleteSync(fences[0])
            fences[0] = fences[1]
            fences[1] = 0L
            pendingFrames--
        }

        /**
         * Looks, without waiting, at how many frames the GPU still has to finish. One frame of reserve bridges
         * short interruptions. A GPU that will not interrupt our work for others must not have more than one.
         */
        private fun gpuIsBehind(): Boolean {
            while (pendingFrames > 0 && GLES30.glClientWaitSync(fences[0], 0, 0L) != GLES30.GL_TIMEOUT_EXPIRED) {
                dropOldestFence()
            }
            return pendingFrames >= if (core?.lowPriority == true) 2 else 1
        }

        private fun clearFences() {
            while (pendingFrames > 0) dropOldestFence()
        }

        /** Tells Android which refresh rate suits us. It may slow the display down and save power. */
        private fun vote(fps: Float) {
            if (Build.VERSION.SDK_INT < 30 || abs(fps - voteFps) < 0.1f) return
            voteFps = fps
            val surface = window ?: return
            runCatching {
                if (Build.VERSION.SDK_INT >= 31) {
                    surface.setFrameRate(
                        fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT, Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                    )
                } else {
                    surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                }
            }
        }

        private fun packRipples(): Int {
            var count = 0
            synchronized(rippleLock) {
                for (i in 0 until 4) {
                    if (rippleStrength[i] <= 0f) continue
                    val age = (touchClock - rippleStart[i]).toFloat()
                    if (age < 0f || age > 2.2f) {
                        rippleStrength[i] = 0f
                        continue
                    }
                    val at = count * 4
                    ripples[at] = rippleX[i]
                    ripples[at + 1] = rippleY[i]
                    ripples[at + 2] = age
                    ripples[at + 3] = rippleStrength[i]
                    count++
                }
            }
            return count
        }

        private inner class PlainVsync : Vsync, Choreographer.FrameCallback {
            private val choreographer = Choreographer.getInstance()
            private val none = LongArray(0)

            override fun request(delayMs: Long) {
                if (delayMs == 0L) choreographer.postFrameCallback(this)
                else choreographer.postFrameCallbackDelayed(this, delayMs)
            }

            override fun cancel() = choreographer.removeFrameCallback(this)

            override fun doFrame(frameTimeNanos: Long) = onFrame(frameTimeNanos, none, none, 0)
        }

        /** Android 13 and later also say when each of the coming refreshes will be on screen. */
        @RequiresApi(33)
        private inner class TimelineVsync : Vsync, Choreographer.VsyncCallback, Runnable {
            private val choreographer = Choreographer.getInstance()
            private val presents = LongArray(8)
            private val deadlines = LongArray(8)

            override fun request(delayMs: Long) {
                if (delayMs == 0L) run() else handler.postDelayed(this, delayMs)
            }

            override fun run() = choreographer.postVsyncCallback(this)

            override fun cancel() {
                handler.removeCallbacks(this)
                choreographer.removeVsyncCallback(this)
            }

            override fun onVsync(data: Choreographer.FrameData) {
                val timelines = data.frameTimelines
                val count = min(timelines.size, presents.size)
                for (i in 0 until count) {
                    presents[i] = timelines[i].expectedPresentationTimeNanos
                    deadlines[i] = timelines[i].deadlineNanos
                }
                onFrame(data.frameTimeNanos, presents, deadlines, count)
            }
        }
    }

    private interface Vsync {
        fun request(delayMs: Long)
        fun cancel()
    }

    private companion object {
        const val TAG = "EglRenderThread"
        const val CLOCK_START_SEC = 2.4
        const val CLOCK_WRAP_SEC = 1800.0
    }
}
