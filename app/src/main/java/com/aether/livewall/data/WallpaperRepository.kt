package com.aether.livewall.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.aether.livewall.model.AppPreferences
import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.FrameRateMode
import com.aether.livewall.model.ScaleMode
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.ShaderQuality
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class WallpaperRepository(context: Context) {

    private val appContext = context.applicationContext
    val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val mediaDir: File
        get() = File(appContext.filesDir, "media").apply { mkdirs() }

    private val thumbDir: File
        get() = File(appContext.filesDir, "thumbs").apply { mkdirs() }

    fun loadPreferences(): AppPreferences {
        val activeId = prefs.getString(KEY_ACTIVE_ID, BuiltInWallpapers.SANCTUARY_ID)
            ?: BuiltInWallpapers.SANCTUARY_ID
        val lockId = prefs.getString(KEY_LOCK_ID, null)?.takeIf { it.isNotBlank() }
        val fpsMode = FrameRateMode.fromId(prefs.getString(KEY_FPS_MODE, FrameRateMode.BALANCED.id))
        val quality = ShaderQuality.fromId(prefs.getString(KEY_SHADER_QUALITY, ShaderQuality.SMART.id))
        return AppPreferences(
            activeWallpaperId = activeId,
            lockWallpaperId = lockId,
            frameRateMode = fpsMode,
            shaderQuality = quality,
            pauseOnPowerSaver = prefs.getBoolean(KEY_PAUSE_POWER_SAVER, true),
            adaptiveThermal = prefs.getBoolean(KEY_ADAPTIVE_THERMAL, true),
            tiltParallaxEnabled = prefs.getBoolean(KEY_TILT_PARALLAX, true),
            swipeParallaxEnabled = prefs.getBoolean(KEY_SWIPE_PARALLAX, true),
            globalTouchRipples = prefs.getBoolean(KEY_GLOBAL_RIPPLES, true),
            showClockOverlayInPreview = prefs.getBoolean(KEY_PREVIEW_CLOCK, true)
        )
    }

    fun savePreferences(updated: AppPreferences) {
        prefs.edit()
            .putString(KEY_ACTIVE_ID, updated.activeWallpaperId)
            .putString(KEY_LOCK_ID, updated.lockWallpaperId)
            .putString(KEY_FPS_MODE, updated.frameRateMode.id)
            .putString(KEY_SHADER_QUALITY, updated.shaderQuality.id)
            .putBoolean(KEY_PAUSE_POWER_SAVER, updated.pauseOnPowerSaver)
            .putBoolean(KEY_ADAPTIVE_THERMAL, updated.adaptiveThermal)
            .putBoolean(KEY_TILT_PARALLAX, updated.tiltParallaxEnabled)
            .putBoolean(KEY_SWIPE_PARALLAX, updated.swipeParallaxEnabled)
            .putBoolean(KEY_GLOBAL_RIPPLES, updated.globalTouchRipples)
            .putBoolean(KEY_PREVIEW_CLOCK, updated.showClockOverlayInPreview)
            .putLong(KEY_REVISION, System.currentTimeMillis())
            .apply()
    }

    fun setActiveWallpaper(id: String) {
        setBothWallpapers(id)
    }

    fun setHomeWallpaper(id: String) {
        // If user previously mirrored Lock to Home (null), keep the previous Home on Lock?
        // No: explicit "Home only" preserves whatever Lock was actually showing right now!
        val cur = loadPreferences()
        val preservedLock = cur.lockWallpaperId ?: cur.activeWallpaperId
        val nextLock = if (preservedLock == id) null else preservedLock
        prefs.edit()
            .putString(KEY_ACTIVE_ID, id)
            .putString(KEY_LOCK_ID, nextLock)
            .putLong(KEY_REVISION, System.currentTimeMillis())
            .apply()
    }

    fun setLockWallpaper(id: String) {
        val cur = loadPreferences()
        val nextLock = if (id == cur.activeWallpaperId) null else id
        prefs.edit()
            .putString(KEY_LOCK_ID, nextLock)
            .putLong(KEY_REVISION, System.currentTimeMillis())
            .apply()
    }

    fun setBothWallpapers(id: String) {
        prefs.edit()
            .putString(KEY_ACTIVE_ID, id)
            .remove(KEY_LOCK_ID)
            .putLong(KEY_REVISION, System.currentTimeMillis())
            .apply()
    }

    fun loadBuiltInOverrides(): List<WallpaperConfig> {
        val raw = prefs.getString(KEY_BUILTIN_OVERRIDES, null) ?: return BuiltInWallpapers.ALL
        val overrides = runCatching {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val item = obj.toWallpaperConfig()
                    put(item.id, item)
                }
            }
        }.getOrDefault(emptyMap())
        return BuiltInWallpapers.ALL.map { overrides[it.id]?.copy(builtIn = true) ?: it }
    }

    fun loadCustomWallpapers(): List<WallpaperConfig> {
        val raw = prefs.getString(KEY_CUSTOM_LIST, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i).toWallpaperConfig()
                    val mediaOk = item.kind == WallpaperKind.SHADER ||
                        (item.mediaPath != null && File(item.mediaPath).isFile)
                    if (mediaOk) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun loadAllWallpapers(): List<WallpaperConfig> =
        loadBuiltInOverrides() + loadCustomWallpapers()

    fun getActiveWallpaper(): WallpaperConfig = getHomeWallpaper()

    fun getHomeWallpaper(): WallpaperConfig {
        val activeId = loadPreferences().activeWallpaperId
        return loadAllWallpapers().firstOrNull { it.id == activeId }
            ?: loadBuiltInOverrides().first()
    }

    fun getLockWallpaper(): WallpaperConfig {
        val lockId = loadPreferences().effectiveLockWallpaperId
        return loadAllWallpapers().firstOrNull { it.id == lockId }
            ?: getHomeWallpaper()
    }

    fun upsertWallpaper(config: WallpaperConfig) {
        if (config.builtIn) {
            val list = loadBuiltInOverrides().map { if (it.id == config.id) config else it }
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            prefs.edit()
                .putString(KEY_BUILTIN_OVERRIDES, arr.toString())
                .putLong(KEY_REVISION, System.currentTimeMillis())
                .apply()
        } else {
            val existing = loadCustomWallpapers().toMutableList()
            val index = existing.indexOfFirst { it.id == config.id }
            if (index >= 0) existing[index] = config else existing.add(0, config)
            saveCustomList(existing)
        }
    }

    fun resetBuiltIn(id: String) {
        val defaults = BuiltInWallpapers.ALL.firstOrNull { it.id == id } ?: return
        upsertWallpaper(defaults)
    }

    fun deleteCustomWallpaper(id: String) {
        val existing = loadCustomWallpapers()
        val target = existing.firstOrNull { it.id == id } ?: return
        target.mediaPath?.let { path -> runCatching { File(path).delete() } }
        target.mediaThumbPath?.let { path -> runCatching { File(path).delete() } }
        val remaining = existing.filterNot { it.id == id }
        saveCustomList(remaining)
        val cur = loadPreferences()
        if (cur.activeWallpaperId == id) {
            setHomeWallpaper(BuiltInWallpapers.SANCTUARY_ID)
        }
        if (cur.lockWallpaperId == id) {
            prefs.edit().remove(KEY_LOCK_ID).putLong(KEY_REVISION, System.currentTimeMillis()).apply()
        }
    }

    fun duplicateAsCustom(source: WallpaperConfig, newTitle: String): WallpaperConfig {
        val id = "custom_${UUID.randomUUID().toString().take(8)}"
        val copy = source.copy(
            id = id,
            title = newTitle.trim().ifEmpty { "${source.title} Remix" },
            builtIn = false,
            createdAtMs = System.currentTimeMillis()
        )
        upsertWallpaper(copy)
        return copy
    }

    fun importMedia(uri: Uri): Result<WallpaperConfig> = runCatching {
        val resolver = appContext.contentResolver
        val displayName = queryDisplayName(uri) ?: "Custom wallpaper"
        val mime = resolver.getType(uri).orEmpty().lowercase()
        val ext = guessExtension(displayName, mime)
        val kind = detectKind(mime, ext)
        val id = "media_${UUID.randomUUID().toString().take(8)}"
        val destFile = File(mediaDir, "$id.$ext")

        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: error("Could not open the selected file.")

        if (!destFile.exists() || destFile.length() == 0L) {
            destFile.delete()
            error("The selected file appears empty.")
        }

        val thumbFile = File(thumbDir, "$id.jpg")
        var width = 0
        var height = 0
        var durationMs = 0L

        when (kind) {
            WallpaperKind.VIDEO -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(destFile.absolutePath)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (rot == 90 || rot == 270) {
                        width = h
                        height = w
                    } else {
                        width = w
                        height = h
                    }
                    if (width <= 0 || height <= 0) {
                        destFile.delete()
                        error("This video format isn't supported by your phone's decoder. Try MP4 (H.264/HEVC).")
                    }
                    val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                    if (frame != null) {
                        saveThumbnail(frame, thumbFile)
                        frame.recycle()
                    }
                } catch (t: Throwable) {
                    destFile.delete()
                    thumbFile.delete()
                    throw t
                } finally {
                    runCatching { retriever.release() }
                }
            }

            WallpaperKind.ANIMATED_IMAGE, WallpaperKind.PHOTO -> {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(destFile.absolutePath, bounds)
                width = bounds.outWidth
                height = bounds.outHeight
                val bmp = runCatching {
                    val source = ImageDecoder.createSource(destFile)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val maxSide = 720
                        val longest = maxOf(info.size.width, info.size.height)
                        if (longest > maxSide) {
                            val scale = maxSide.toFloat() / longest
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1)
                            )
                        }
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                }.getOrNull()
                if (bmp != null) {
                    if (width <= 0) width = bmp.width
                    if (height <= 0) height = bmp.height
                    saveThumbnail(bmp, thumbFile)
                    bmp.recycle()
                } else {
                    destFile.delete()
                    error("Could not decode the selected image.")
                }
            }

            WallpaperKind.SHADER -> error("Unexpected media kind.")
        }

        val cleanTitle = displayName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(36)
            .ifEmpty { "My Wallpaper" }

        val subtitle = when (kind) {
            WallpaperKind.VIDEO -> {
                val secs = (durationMs / 1000L).coerceAtLeast(1L)
                "${width}×${height} · ${secs}s video"
            }
            WallpaperKind.ANIMATED_IMAGE -> "${width}×${height} · Animated image"
            WallpaperKind.PHOTO -> "${width}×${height} · Living parallax photo"
            WallpaperKind.SHADER -> ""
        }

        val config = WallpaperConfig(
            id = id,
            title = cleanTitle,
            subtitle = subtitle,
            kind = kind,
            builtIn = false,
            shaderKind = ShaderKind.AETHER_SANCTUARY,
            paletteId = "celestial",
            mediaPath = destFile.absolutePath,
            mediaThumbPath = thumbFile.takeIf { it.isFile }?.absolutePath,
            mediaWidth = width,
            mediaHeight = height,
            mediaDurationMs = durationMs,
            mediaSizeBytes = destFile.length(),
            speed = 1.0f,
            intensity = 1.0f,
            dim = 0.08f,
            vignette = 0.22f,
            parallax = if (kind == WallpaperKind.PHOTO) 0.75f else 0.35f,
            scaleMode = ScaleMode.FILL,
            touchRipples = true,
            createdAtMs = System.currentTimeMillis()
        )
        upsertWallpaper(config)
        config
    }

    private fun saveThumbnail(source: Bitmap, outFile: File) {
        val maxSide = 640
        val longest = maxOf(source.width, source.height)
        val scaled = if (longest > maxSide) {
            val scale = maxSide.toFloat() / longest
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else source
        FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 86, fos)
        }
        if (scaled !== source) scaled.recycle()
    }

    private fun saveCustomList(list: List<WallpaperConfig>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit()
            .putString(KEY_CUSTOM_LIST, arr.toString())
            .putLong(KEY_REVISION, System.currentTimeMillis())
            .apply()
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun guessExtension(name: String, mime: String): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        if (fromName in KNOWN_EXTS) return fromName
        return when {
            mime.contains("webm") -> "webm"
            mime.contains("quicktime") -> "mov"
            mime.contains("matroska") -> "mkv"
            mime.contains("mp4") || mime.startsWith("video/") -> "mp4"
            mime.contains("gif") -> "gif"
            mime.contains("webp") -> "webp"
            mime.contains("png") -> "png"
            else -> "jpg"
        }
    }

    private fun detectKind(mime: String, ext: String): WallpaperKind = when {
        mime.startsWith("video/") || ext in VIDEO_EXTS -> WallpaperKind.VIDEO
        mime.contains("gif") || ext == "gif" -> WallpaperKind.ANIMATED_IMAGE
        mime.contains("webp") || ext == "webp" -> WallpaperKind.ANIMATED_IMAGE
        else -> WallpaperKind.PHOTO
    }

    private fun WallpaperConfig.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("subtitle", subtitle)
        put("kind", kind.id)
        put("builtIn", builtIn)
        put("shaderKind", shaderKind.id)
        put("paletteId", paletteId)
        put("mediaPath", mediaPath ?: JSONObject.NULL)
        put("mediaThumbPath", mediaThumbPath ?: JSONObject.NULL)
        put("mediaWidth", mediaWidth)
        put("mediaHeight", mediaHeight)
        put("mediaDurationMs", mediaDurationMs)
        put("mediaSizeBytes", mediaSizeBytes)
        put("speed", speed.toDouble())
        put("intensity", intensity.toDouble())
        put("dim", dim.toDouble())
        put("vignette", vignette.toDouble())
        put("parallax", parallax.toDouble())
        put("scaleMode", scaleMode.id)
        put("cropOffsetX", cropOffsetX.toDouble())
        put("cropOffsetY", cropOffsetY.toDouble())
        put("posX", posX.toDouble())
        put("posY", posY.toDouble())
        put("zoom", zoom.toDouble())
        put("touchRipples", touchRipples)
        put("createdAtMs", createdAtMs)
    }

    private fun JSONObject.toWallpaperConfig(): WallpaperConfig = WallpaperConfig(
        id = getString("id"),
        title = optString("title", "Wallpaper"),
        subtitle = optString("subtitle", ""),
        kind = WallpaperKind.fromId(optString("kind")),
        builtIn = optBoolean("builtIn", false),
        shaderKind = ShaderKind.fromId(optString("shaderKind")),
        paletteId = optString("paletteId", "celestial"),
        mediaPath = optString("mediaPath").takeIf { it.isNotBlank() && it != "null" },
        mediaThumbPath = optString("mediaThumbPath").takeIf { it.isNotBlank() && it != "null" },
        mediaWidth = optInt("mediaWidth", 0),
        mediaHeight = optInt("mediaHeight", 0),
        mediaDurationMs = optLong("mediaDurationMs", 0L),
        mediaSizeBytes = optLong("mediaSizeBytes", 0L),
        speed = optDouble("speed", 1.0).toFloat().coerceIn(0.2f, 2.5f),
        intensity = optDouble("intensity", 1.0).toFloat().coerceIn(0.4f, 1.8f),
        dim = optDouble("dim", 0.08).toFloat().coerceIn(0.0f, 0.7f),
        vignette = optDouble("vignette", 0.25).toFloat().coerceIn(0.0f, 0.8f),
        parallax = optDouble("parallax", 0.7).toFloat().coerceIn(0.0f, 1.0f),
        scaleMode = ScaleMode.fromId(optString("scaleMode")),
        cropOffsetX = optDouble("cropOffsetX", 0.5).toFloat().coerceIn(0f, 1f),
        cropOffsetY = optDouble("cropOffsetY", 0.5).toFloat().coerceIn(0f, 1f),
        posX = optDouble("posX", 0.0).toFloat().coerceIn(-0.45f, 0.45f),
        posY = optDouble("posY", 0.0).toFloat().coerceIn(-0.55f, 0.45f),
        zoom = optDouble("zoom", 1.0).toFloat().coerceIn(0.60f, 1.65f),
        touchRipples = optBoolean("touchRipples", true),
        createdAtMs = optLong("createdAtMs", 0L)
    )

    companion object {
        const val PREFS_NAME = "aether_wallpaper_prefs"
        const val KEY_ACTIVE_ID = "active_wallpaper_id"
        const val KEY_LOCK_ID = "lock_wallpaper_id"
        const val KEY_FPS_MODE = "fps_mode"
        const val KEY_SHADER_QUALITY = "shader_quality"
        const val KEY_PAUSE_POWER_SAVER = "pause_on_power_saver"
        const val KEY_ADAPTIVE_THERMAL = "adaptive_thermal"
        const val KEY_TILT_PARALLAX = "tilt_parallax"
        const val KEY_SWIPE_PARALLAX = "swipe_parallax"
        const val KEY_GLOBAL_RIPPLES = "global_touch_ripples"
        const val KEY_PREVIEW_CLOCK = "preview_clock"
        const val KEY_BUILTIN_OVERRIDES = "builtin_overrides"
        const val KEY_CUSTOM_LIST = "custom_list"
        const val KEY_REVISION = "config_revision"

        private val VIDEO_EXTS = setOf("mp4", "webm", "mov", "mkv", "m4v", "3gp")
        private val KNOWN_EXTS = VIDEO_EXTS + setOf("gif", "webp", "jpg", "jpeg", "png")
    }
}
