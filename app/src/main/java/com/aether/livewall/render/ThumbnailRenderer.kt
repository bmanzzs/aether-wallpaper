package com.aether.livewall.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30
import android.util.Log
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

/**
 * Generates crisp offscreen shader thumbnails using an EGL pbuffer so gallery cards
 * show authentic previews without spawning multiple concurrent live GL surfaces.
 */
object ThumbnailRenderer {

    private val memoryCache = ConcurrentHashMap<String, Bitmap>()

    fun cacheKey(config: WallpaperConfig): String =
        "${config.id}_${config.kind.id}_${config.shaderKind.id}_${config.paletteId}_${config.intensity}_${config.dim}_${config.vignette}_${config.posX}_${config.posY}_${config.zoom}_${config.mediaThumbPath}"

    fun getCached(config: WallpaperConfig): Bitmap? = memoryCache[cacheKey(config)]

    fun loadOrRender(config: WallpaperConfig, width: Int = 270, height: Int = 480): Bitmap? {
        val key = cacheKey(config)
        memoryCache[key]?.let { return it }

        val bmp = if (config.kind != WallpaperKind.SHADER && config.mediaThumbPath != null) {
            val file = File(config.mediaThumbPath)
            if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
        } else {
            renderShaderBitmap(config, width, height)
        }
        if (bmp != null) {
            memoryCache[key] = bmp
        }
        return bmp
    }

    private fun renderShaderBitmap(config: WallpaperConfig, width: Int, height: Int): Bitmap? {
        var display = EGL14.EGL_NO_DISPLAY
        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        val renderer = AetherSceneRenderer()
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display === EGL14.EGL_NO_DISPLAY) return null
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null

            val attribs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0) || num[0] == 0) {
                return null
            }
            val cfg = configs[0] ?: return null
            context = EGL14.eglCreateContext(
                display, cfg, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
            )
            if (context === EGL14.EGL_NO_CONTEXT) return null

            val pbAttribs = intArrayOf(
                EGL14.EGL_WIDTH, width,
                EGL14.EGL_HEIGHT, height,
                EGL14.EGL_NONE
            )
            surface = EGL14.eglCreatePbufferSurface(display, cfg, pbAttribs, 0)
            if (surface === EGL14.EGL_NO_SURFACE) return null

            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return null

            renderer.initGl()
            renderer.setSize(width, height)
            renderer.renderFrame(
                config = config.copy(kind = WallpaperKind.SHADER),
                timeSec = 3.2f,
                targetParallaxX = 0f,
                targetParallaxY = 0f,
                rippleUniform = FloatArray(16),
                rippleCount = 0,
                dtSec = 0.016f,
                shaderScale = 1.0f
            )
            GLES30.glFinish()

            val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)

            // Flip rows vertically (OpenGL bottom-left origin -> Android top-left Bitmap)
            val flipped = IntArray(width * height)
            val raw = IntArray(width * height)
            pixels.rewind()
            pixels.asIntBuffer().get(raw)
            for (y in 0 until height) {
                val srcRow = (height - 1 - y) * width
                val dstRow = y * width
                for (x in 0 until width) {
                    val abgr = raw[srcRow + x]
                    val r = abgr and 0xFF
                    val g = (abgr shr 8) and 0xFF
                    val b = (abgr shr 16) and 0xFF
                    val a = (abgr shr 24) and 0xFF
                    flipped[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            Bitmap.createBitmap(flipped, width, height, Bitmap.Config.ARGB_8888)
        } catch (t: Throwable) {
            Log.w("ThumbnailRenderer", "Offscreen shader thumbnail failed", t)
            null
        } finally {
            runCatching { renderer.release() }
            if (display !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                )
                if (surface !== EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                if (context !== EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                EGL14.eglTerminate(display)
            }
        }
    }
}
