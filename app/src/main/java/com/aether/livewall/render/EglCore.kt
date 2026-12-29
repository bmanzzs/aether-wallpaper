package com.aether.livewall.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface

/**
 * An OpenGL ES 3 context that lets everybody else go first. At low priority the GPU sets our work aside
 * whenever the launcher, the system or an app that is just opening has something to draw.
 *
 * A small off-screen surface keeps the context usable while it has no window.
 */
internal class EglCore private constructor(
    private val display: EGLDisplay,
    private val config: EGLConfig,
    private val context: EGLContext,
    private val offscreen: EGLSurface,
    /** True if the GPU really does put others first. */
    val lowPriority: Boolean
) {
    fun createWindow(surface: Surface): EGLSurface? {
        val created = runCatching {
            EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        }.getOrNull()
        return created?.takeIf { it !== EGL14.EGL_NO_SURFACE }
    }

    /** With no window, draws go to the off-screen surface. */
    fun makeCurrent(window: EGLSurface? = null): Boolean {
        val target = window ?: offscreen
        if (!EGL14.eglMakeCurrent(display, target, target, context)) return false
        EGL14.eglSwapInterval(display, 1)
        return true
    }

    fun destroyWindow(window: EGLSurface) {
        EGL14.eglDestroySurface(display, window)
    }

    /** Returns an EGL error code, or EGL_SUCCESS. */
    fun swap(window: EGLSurface): Int =
        if (EGL14.eglSwapBuffers(display, window)) EGL14.EGL_SUCCESS else EGL14.eglGetError()

    /** Asks Android to show the next swapped picture at [timeNs], not as soon as it happens to be ready. */
    fun presentAt(window: EGLSurface, timeNs: Long) {
        EGLExt.eglPresentationTimeANDROID(display, window, timeNs)
    }

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, offscreen)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
        EGL14.eglTerminate(display)
    }

    companion object {
        // EGL_IMG_context_priority
        private const val CONTEXT_PRIORITY = 0x3100
        private const val PRIORITY_LOW = 0x3103

        /** Creates a context and makes it current on this thread. [width] and [height] size the off-screen surface. */
        fun create(width: Int = 1, height: Int = 1): EglCore? {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display === EGL14.EGL_NO_DISPLAY) return null
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
            val core = create(display, width, height)
            if (core == null) EGL14.eglTerminate(display)
            return core
        }

        private fun create(display: EGLDisplay, width: Int, height: Int): EglCore? {
            val config = chooseConfig(display) ?: return null
            val extensions = EGL14.eglQueryString(display, EGL14.EGL_EXTENSIONS).orEmpty()
            var context: EGLContext? = null
            if (extensions.contains("EGL_IMG_context_priority")) {
                context = createContext(display, config, CONTEXT_PRIORITY, PRIORITY_LOW)
            }
            if (context == null) context = createContext(display, config) ?: return null
            // A phone may accept the request and still ignore it.
            val granted = IntArray(1)
            val lowPriority = EGL14.eglQueryContext(display, context, CONTEXT_PRIORITY, granted, 0) &&
                granted[0] == PRIORITY_LOW
            EGL14.eglGetError()

            val offscreen = EGL14.eglCreatePbufferSurface(
                display, config,
                intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE), 0
            )
            if (offscreen == null || offscreen === EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroyContext(display, context)
                return null
            }
            val core = EglCore(display, config, context, offscreen, lowPriority)
            if (core.makeCurrent()) return core
            EGL14.eglDestroySurface(display, offscreen)
            EGL14.eglDestroyContext(display, context)
            return null
        }

        private fun createContext(display: EGLDisplay, config: EGLConfig, vararg extra: Int): EGLContext? {
            val attributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, *extra, EGL14.EGL_NONE)
            val context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, attributes, 0)
            return context?.takeIf { it !== EGL14.EGL_NO_CONTEXT }
        }

        private fun chooseConfig(display: EGLDisplay): EGLConfig? {
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            for (renderable in intArrayOf(EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_OPENGL_ES2_BIT)) {
                val attributes = intArrayOf(
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RENDERABLE_TYPE, renderable,
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_NONE
                )
                if (EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) {
                    return configs[0]
                }
            }
            return null
        }
    }
}
