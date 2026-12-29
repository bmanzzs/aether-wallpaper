package com.aether.livewall.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.opengl.GLES30
import android.os.Build
import android.util.Log
import android.util.LruCache
import com.aether.livewall.BuildConfig
import com.aether.livewall.model.BuiltInWallpapers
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
 * Small still pictures of the wallpapers. Those of the built-in ones ship with the app. A wallpaper with
 * changed settings is drawn once, on a thread and in a GL context of its own, and then kept on disk.
 */
object ThumbnailRenderer {

    private const val TAG = "ThumbnailRenderer"
    private const val WIDTH = 540
    private const val HEIGHT = 1200
    private const val MEMORY_CACHE_BYTES = 40 * 1024 * 1024
    private const val THUMB_DIR = "thumbs"
    private const val VERSION_PREFIX = "v${BuildConfig.VERSION_CODE}_"

    /** The moment, in seconds, that a still shows. */
    const val STILL_TIME = 3.2f

    private val memoryCache = object : LruCache<String, Bitmap>(MEMORY_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private val glExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "AetherThumbGL").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
    }

    private val prunedOldVersions = AtomicBoolean(false)

    // Owned exclusively by the glExecutor thread
    private var core: EglCore? = null
    private var renderer: AetherSceneRenderer? = null
    private var cleanup: ScheduledFuture<*>? = null
    private val noRipples = FloatArray(16)

    /** The same for all wallpapers that look the same, whatever they are called. */
    fun cacheKey(config: WallpaperConfig): String = with(config) {
        if (kind != WallpaperKind.SHADER && mediaThumbPath != null) mediaThumbPath
        else "${shaderKind.id}_${paletteId}_${intensity}_${dim}_${vignette}_${posX}_${posY}_$zoom"
    }

    fun getCached(config: WallpaperConfig): Bitmap? = memoryCache.get(cacheKey(config))

    /** The picture in the app's assets, if this wallpaper still looks the way it was shipped. */
    fun shippedAsset(config: WallpaperConfig): String? {
        if (config.kind != WallpaperKind.SHADER) return null
        val original = BuiltInWallpapers.ALL.firstOrNull { it.shaderKind == config.shaderKind } ?: return null
        return if (cacheKey(original) == cacheKey(config)) "$THUMB_DIR/${config.shaderKind.id}.webp" else null
    }

    /** Forgets the pictures in memory. The process stays for the wallpaper long after the app was closed. */
    fun trimMemory() = memoryCache.evictAll()

    /** Blocks until the picture is there. Call it from a background thread. */
    fun load(context: Context, config: WallpaperConfig): Bitmap? =
        loadStored(context, config) ?: if (config.kind == WallpaperKind.SHADER) draw(context, config) else null

    /** Like [load], but gives up if the picture would have to be drawn first. */
    fun loadStored(context: Context, config: WallpaperConfig): Bitmap? {
        val key = cacheKey(config)
        memoryCache.get(key)?.let { return it }
        val asset = shippedAsset(config)
        val stored = when {
            asset != null -> decode(ImageDecoder.createSource(context.applicationContext.assets, asset))
            // Videos and photos got a thumbnail when they were imported.
            config.kind != WallpaperKind.SHADER -> config.mediaThumbPath?.let { decode(File(it)) }
            else -> decode(drawnFile(context, key))
        }
        return stored?.also { memoryCache.put(key, it) }
    }

    private fun drawnFile(context: Context, key: String): File {
        val dir = File(context.applicationContext.cacheDir, THUMB_DIR).apply { mkdirs() }
        pruneOldVersions(dir)
        return File(dir, "$VERSION_PREFIX${sha256Short(key)}.webp")
    }

    private fun draw(context: Context, config: WallpaperConfig): Bitmap? {
        val key = cacheKey(config)
        val app = context.applicationContext
        val job = glExecutor.submit(Callable<Bitmap?> {
            memoryCache.get(key)?.let { return@Callable it }
            val bitmap = render(app, config) ?: return@Callable null
            // Keep the context while the user scrolls, not for as long as the wallpaper service lives.
            cleanup?.cancel(false)
            cleanup = glExecutor.schedule(::releaseGl, 10L, TimeUnit.SECONDS)
            save(bitmap, drawnFile(app, key))
            memoryCache.put(key, bitmap)
            bitmap
        })
        return try {
            job.get()
        } catch (_: InterruptedException) {
            // A card that scrolled away no longer needs to start an expensive shader compile.
            job.cancel(false)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail job failed for ${config.id}", e)
            null
        }
    }

    private fun decode(file: File): Bitmap? =
        if (file.isFile && file.length() > 0L) decode(ImageDecoder.createSource(file)) else null

    // Straight into graphics memory, so that no card has to upload its picture while the list scrolls.
    private fun decode(source: ImageDecoder.Source): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(source) { decoder, _, _ -> decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE }
    }.getOrNull()

    private fun pruneOldVersions(dir: File) {
        if (!prunedOldVersions.compareAndSet(false, true)) return
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (!file.name.startsWith(VERSION_PREFIX)) file.delete()
            }
        }
    }

    private fun save(bitmap: Bitmap, file: File) {
        runCatching {
            val part = File(file.parentFile, file.name + ".part")
            FileOutputStream(part).use { out ->
                @Suppress("DEPRECATION")
                val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                bitmap.compress(format, 90, out)
            }
            if (!part.renameTo(file)) part.delete()
        }.onFailure { Log.w(TAG, "Failed saving thumbnail ${file.name}", it) }
    }

    /** Draws four pixels for each one that is kept, which smooths thin lines. */
    private fun render(context: Context, config: WallpaperConfig): Bitmap? {
        try {
            val w = WIDTH * 2
            val h = HEIGHT * 2
            if (core == null) {
                core = EglCore.create(w, h) ?: return null
                renderer = AetherSceneRenderer(shaderCacheDir(context)).apply { initGl() }
            }
            val scene = renderer ?: return null
            scene.setSize(w, h)
            scene.renderFrame(
                config = config.copy(kind = WallpaperKind.SHADER),
                timeSec = STILL_TIME,
                targetParallaxX = 0f,
                targetParallaxY = 0f,
                rippleUniform = noRipples,
                rippleCount = 0,
                dtSec = 0.016f,
                shaderScale = 1f
            )
            val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
            val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(pixels)
            // OpenGL counts rows from the bottom.
            val shrinkAndFlip = Matrix().apply { setScale(0.5f, -0.5f) }
            return Bitmap.createBitmap(full, 0, 0, w, h, shrinkAndFlip, true).also { full.recycle() }
        } catch (t: Throwable) {
            Log.w(TAG, "Offscreen shader thumbnail failed", t)
            releaseGl()
            return null
        }
    }

    private fun releaseGl() {
        runCatching { renderer?.release() }
        renderer = null
        core?.release()
        core = null
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
