package com.aether.livewall.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.util.Log
import android.util.LruCache
import com.aether.livewall.BuildConfig
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Generates crisp offscreen shader thumbnails on a single dedicated GL thread reusing one EGL
 * pbuffer context, backed by a bounded in-memory LruCache and a versionCode-keyed disk cache
 * in cacheDir/thumbs so cards load immediately on subsequent launches.
 */
object ThumbnailRenderer {

    private const val TAG = "ThumbnailRenderer"
    private const val MEMORY_CACHE_BYTES = 12 * 1024 * 1024
    private const val THUMB_DIR = "thumbs"
    private const val VERSION_PREFIX = "v${BuildConfig.VERSION_CODE}_"

    private val memoryCache = object : LruCache<String, Bitmap>(MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private val glExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "AetherThumbGL").apply { isDaemon = true }
    }

    private val prunedOldVersions = AtomicBoolean(false)

    // Owned exclusively by glExecutor thread
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var pbufferWidth = 0
    private var pbufferHeight = 0
    private var sharedRenderer: AetherSceneRenderer? = null
    private val emptyRipples = FloatArray(16)
    private var cleanup: ScheduledFuture<*>? = null

    fun cacheKey(config: WallpaperConfig): String =
        "${VERSION_PREFIX}${config.id}_${config.kind.id}_${config.shaderKind.id}_${config.paletteId}_${config.intensity}_${config.dim}_${config.vignette}_${config.posX}_${config.posY}_${config.zoom}_${config.mediaThumbPath}"

    fun getCached(config: WallpaperConfig): Bitmap? {
        val key = cacheKey(config)
        val bmp = memoryCache.get(key)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun loadOrRender(
        context: Context,
        config: WallpaperConfig,
        width: Int = 270,
        height: Int = 480
    ): Bitmap? {
        val key = cacheKey(config)
        getCached(config)?.let { return it }

        val appCtx = context.applicationContext
        val dir = File(appCtx.cacheDir, THUMB_DIR).apply { mkdirs() }
        pruneOldDiskCacheIfNeeded(dir)

        // Media thumbnails already live as files written by WallpaperRepository.
        if (config.kind != WallpaperKind.SHADER && config.mediaThumbPath != null) {
            val file = File(config.mediaThumbPath)
            val bmp = if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
            if (bmp != null) {
                memoryCache.put(key, bmp)
            }
            return bmp
        }

        val diskFile = File(dir, "$VERSION_PREFIX${sha256Short("${key}_${width}x${height}")}.png")
        if (diskFile.isFile && diskFile.length() > 0L) {
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null) {
                memoryCache.put(key, decoded)
                return decoded
            }
        }

        val future = glExecutor.submit(Callable<Bitmap?> {
            getCached(config)?.let { return@Callable it }
            val bitmap = renderShaderOnGlThread(config, width, height) ?: return@Callable null
            // Keep the pbuffer for scrolling, not for the lifetime of the wallpaper service.
            cleanup?.cancel(false)
            cleanup = glExecutor.schedule({ releaseSharedEgl() }, 10L, TimeUnit.SECONDS)
            memoryCache.put(key, bitmap)
            saveDiskThumb(bitmap, diskFile)
            bitmap
        })
        return try {
            future.get()
        } catch (_: InterruptedException) {
            // A card that scrolled away no longer needs to start an expensive shader compile.
            future.cancel(false)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail job failed for ${config.id}", e)
            null
        }
    }

    private fun pruneOldDiskCacheIfNeeded(dir: File) {
        if (!prunedOldVersions.compareAndSet(false, true)) return
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (!file.name.startsWith(VERSION_PREFIX)) {
                    file.delete()
                }
            }
        }
    }

    private fun saveDiskThumb(bitmap: Bitmap, outFile: File) {
        runCatching {
            val tmp = File(outFile.parentFile, outFile.name + ".part")
            FileOutputStream(tmp).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            if (!tmp.renameTo(outFile)) {
                tmp.delete()
            }
        }.onFailure {
            Log.w(TAG, "Failed saving disk thumbnail ${outFile.name}", it)
        }
    }

    private fun ensureSharedEgl(width: Int, height: Int): Boolean {
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY &&
            eglContext !== EGL14.EGL_NO_CONTEXT &&
            eglSurface !== EGL14.EGL_NO_SURFACE &&
            pbufferWidth == width &&
            pbufferHeight == height &&
            sharedRenderer != null
        ) {
            return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        }

        releaseSharedEgl()
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display === EGL14.EGL_NO_DISPLAY) return false
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return false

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
            EGL14.eglTerminate(display)
            return false
        }
        val cfg = configs[0] ?: run {
            EGL14.eglTerminate(display)
            return false
        }
        val ctx = EGL14.eglCreateContext(
            display,
            cfg,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
            0
        )
        if (ctx === EGL14.EGL_NO_CONTEXT) {
            EGL14.eglTerminate(display)
            return false
        }
        val surface = EGL14.eglCreatePbufferSurface(
            display,
            cfg,
            intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE),
            0
        )
        if (surface === EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroyContext(display, ctx)
            EGL14.eglTerminate(display)
            return false
        }
        if (!EGL14.eglMakeCurrent(display, surface, surface, ctx)) {
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, ctx)
            EGL14.eglTerminate(display)
            return false
        }

        val renderer = AetherSceneRenderer()
        renderer.initGl()
        renderer.setSize(width, height)

        eglDisplay = display
        eglContext = ctx
        eglSurface = surface
        pbufferWidth = width
        pbufferHeight = height
        sharedRenderer = renderer
        return true
    }

    private fun releaseSharedEgl() {
        runCatching { sharedRenderer?.release() }
        sharedRenderer = null
        if (eglDisplay !== EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
            )
            if (eglSurface !== EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext !== EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
        pbufferWidth = 0
        pbufferHeight = 0
    }

    private fun renderShaderOnGlThread(config: WallpaperConfig, width: Int, height: Int): Bitmap? {
        return try {
            if (!ensureSharedEgl(width, height)) return null
            val renderer = sharedRenderer ?: return null
            renderer.setSize(width, height)
            renderer.renderFrame(
                config = config.copy(kind = WallpaperKind.SHADER),
                timeSec = 3.2f,
                targetParallaxX = 0f,
                targetParallaxY = 0f,
                rippleUniform = emptyRipples,
                rippleCount = 0,
                dtSec = 0.016f,
                shaderScale = 1.0f
            )
            // glReadPixels already synchronizes this single pbuffer read.
            val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)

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
            Log.w(TAG, "Offscreen shader thumbnail failed", t)
            releaseSharedEgl()
            null
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
