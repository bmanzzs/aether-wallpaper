package com.aether.livewall.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.util.Log
import android.view.Surface
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ScaleMode
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws scenes, videos and photos for the wallpaper, the in-app preview and the thumbnails alike.
 *
 * A scene takes up to three passes: its blurry parts at a fraction of the size, the scene itself into a 10-bit
 * picture somewhat smaller than the screen, and a last pass that enlarges it. Videos and photos are always
 * drawn at full size. Nothing is allocated per frame.
 *
 * Must only be used from the thread that owns the current EGL context. Compiled shaders are kept in [programDir].
 */
class AetherSceneRenderer(programDir: File? = null) {

    private val programs = ProgramCache(programDir)
    private var vertexBuffer = 0
    private var vertexArray = 0

    private val scenes = arrayOfNulls<Scene>(ShaderKind.entries.size)
    private val sceneFailed = BooleanArray(ShaderKind.entries.size)
    private val mapped = ArrayList<Scene>(MAPS_KEPT + 1) // scenes with a map, the last used one at the end
    private var boundMap: Scene? = null
    private var volumeTexture = 0
    private var noiseTexture = 0

    private var videoProgram: MediaProgram? = null
    private var videoProgramFailed = false
    private var imageProgram: MediaProgram? = null
    private var imageProgramFailed = false
    // [0] plain, [1] sharp
    private val presentPrograms = arrayOfNulls<PresentProgram>(2)
    private val presentFailed = BooleanArray(2)
    private var frameCount = 0

    private var width = 1
    private var height = 1

    private val picture = Target()
    private val softPicture = Target()

    // Cached palette RGB floats (avoids 4 FloatArray allocations per frame!)
    private var cachedPaletteId: String? = null
    private var bgR = 0f; private var bgG = 0f; private var bgB = 0f
    private var p1R = 0f; private var p1G = 0f; private var p1B = 0f
    private var p2R = 0f; private var p2G = 0f; private var p2B = 0f
    private var acR = 0f; private var acG = 0f; private var acB = 0f

    // Video playback state
    private var oesTextureId = 0
    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null
    private var mediaPlayer: MediaPlayer? = null
    private var loadedMediaPath: String? = null
    private var loadedMediaKind: WallpaperKind? = null
    private var videoPrepared = false
    private var videoShows = false // the decoder has delivered a picture
    private var videoWidth = 1
    private var videoHeight = 1
    private val texMatrix = FloatArray(16)
    @Volatile
    private var frameAvailable = false
    private var currentSpeed = 1.0f

    // Image / animated GIF/WebP state
    private var imageTextureId = 0
    private var imageWidth = 1
    private var imageHeight = 1
    private var animatedDrawable: AnimatedImageDrawable? = null
    private var animatedBitmap: Bitmap? = null
    private var animatedCanvas: Canvas? = null
    @Volatile
    private var animDirty = false
    private var callbackHandler: Handler? = null
    private var onContentDirty: (() -> Unit)? = null

    private val animCallback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            animDirty = true
            onContentDirty?.invoke()
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            callbackHandler?.postAtTime(what, who, `when`)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            callbackHandler?.removeCallbacks(what, who)
        }
    }

    // Smooth parallax
    private var smoothParallaxX = 0f
    private var smoothParallaxY = 0f

    fun setCallbackHandler(handler: Handler, onDirty: () -> Unit) {
        callbackHandler = handler
        onContentDirty = onDirty
    }

    /**
     * Returns false when a video or animated image has no new frame, no active ripples,
     * and parallax has settled, allowing the Choreographer loop to sleep until the next frame.
     */
    fun needsAnotherFrame(
        config: WallpaperConfig,
        targetParallaxX: Float,
        targetParallaxY: Float,
        hasRipples: Boolean
    ): Boolean {
        if (hasRipples) return true
        val parallaxMoving = config.parallax > 0f && (abs(smoothParallaxX - targetParallaxX) > 0.002f ||
            abs(smoothParallaxY - targetParallaxY) > 0.002f)
        if (parallaxMoving) return true
        return when (config.kind) {
            WallpaperKind.SHADER, WallpaperKind.PHOTO -> config.speed > 0f
            // Failed or still decodes should also sleep rather than loop on a missing media file.
            WallpaperKind.VIDEO -> frameAvailable
            WallpaperKind.ANIMATED_IMAGE -> animDirty
        }
    }

    fun initGl() {
        // One triangle that covers the whole picture. Two would shade the pixels along their seam twice.
        val corners = floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)
        val buffer = ByteBuffer.allocateDirect(corners.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(corners)
        buffer.position(0)

        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        vertexArray = ids[0]
        GLES30.glGenBuffers(1, ids, 0)
        vertexBuffer = ids[0]
        GLES30.glBindVertexArray(vertexArray)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vertexBuffer)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, corners.size * 4, buffer, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)

        Matrix.setIdentityM(texMatrix, 0)
    }

    /**
     * Compiles shaders, draws maps and decodes media that [config] needs and that are not there yet. Only the
     * first time takes long. Call it before holding on to a window.
     */
    fun prepare(config: WallpaperConfig) {
        ensureMediaState(config)
        if (config.kind == WallpaperKind.SHADER) ensureScene(config.shaderKind)
    }

    /** True while a video is open but its first picture has not arrived yet. */
    val awaitsVideo: Boolean
        get() = loadedMediaKind == WallpaperKind.VIDEO && videoPrepared && !videoShows && !frameAvailable

    /** The scene itself, or Silk Aurora if this phone cannot draw it. */
    private fun ensureScene(kind: ShaderKind): Scene? {
        val index = kind.ordinal
        if (!sceneFailed[index]) {
            val scene = scenes[index] ?: createScene(kind)?.also { scenes[index] = it }
            if (scene != null && (scene.map == null || ensureMap(scene, scene.map))) return scene
            scene?.let(::releaseScene)
            scenes[index] = null
            sceneFailed[index] = true
            Log.e(TAG, "Scene ${kind.id} failed; falling back to ${ShaderKind.SILK_AURORA.id}")
        }
        return if (kind != ShaderKind.SILK_AURORA) ensureScene(ShaderKind.SILK_AURORA) else null
    }

    private fun createScene(kind: ShaderKind): Scene? {
        val source = sceneSource(kind)
        val main = createSceneProgram(source.vert, source.frag, kind.id) ?: return null
        val soft = source.soft?.let {
            createSceneProgram(source.vert, it.frag, "${kind.id}.soft") ?: run {
                GLES30.glDeleteProgram(main.id)
                return null
            }
        }
        return Scene(kind, main, soft, source.soft?.divisor ?: 1, source.map, source.sharp)
    }

    private fun createSceneProgram(vert: String, frag: String, tag: String): SceneProgram? {
        val id = programs.program(vert, frag, tag)
        if (id == 0) return null
        if (!bindSamplers(id)) {
            GLES30.glDeleteProgram(id)
            return null
        }
        return SceneProgram(id)
    }

    /** Every shared texture has a unit of its own, so nothing needs binding while frames are drawn. */
    private fun bindSamplers(program: Int): Boolean {
        GLES30.glUseProgram(program)
        fun reads(name: String, unit: Int): Boolean {
            val location = GLES30.glGetUniformLocation(program, name)
            if (location >= 0) GLES30.glUniform1i(location, unit)
            return location >= 0
        }
        reads("uBake", UNIT_MAP)
        reads("uSoft", UNIT_SOFT)
        return (!reads("uVoyageNoise", UNIT_VOLUME) || ensureVolume()) &&
            (!reads("uNoiseTile", UNIT_NOISE) || ensureNoiseTile())
    }

    private fun ensureVolume(): Boolean {
        if (volumeTexture != 0) return true
        val target = GLES30.GL_TEXTURE_3D
        volumeTexture = noiseTexture(target, UNIT_VOLUME) {
            GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_REPEAT)
            val n = VoyageNoise.SIZE
            GLES30.glTexImage3D(
                target, 0, GLES30.GL_R8, n, n, n, 0,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, VoyageNoise.pixels()
            )
        }
        return volumeTexture != 0
    }

    private fun ensureNoiseTile(): Boolean {
        if (noiseTexture != 0) return true
        noiseTexture = noiseTexture(GLES30.GL_TEXTURE_2D, UNIT_NOISE) {
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, NoiseTile.SIZE, NoiseTile.SIZE, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, NoiseTile.pixels()
            )
        }
        return noiseTexture != 0
    }

    private inline fun noiseTexture(target: Int, unit: Int, upload: () -> Unit): Int {
        GLES30.glGetError() // forget anything older
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(target, id[0])
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        upload()
        val error = GLES30.glGetError()
        if (error == GLES30.GL_NO_ERROR) return id[0]
        Log.e(TAG, "Noise upload failed: 0x${error.toString(16)}")
        GLES30.glDeleteTextures(1, id, 0)
        return 0
    }

    /**
     * A scene with a map draws it once, when first shown. A few are kept, about 6 MB each, so that switching
     * between the lock and the home screen costs nothing.
     */
    private fun ensureMap(scene: Scene, map: SceneMap): Boolean {
        if (boundMap === scene) return true
        boundMap = null
        if (scene.mapTexture == 0) scene.mapTexture = drawMap(map, scene.kind.id)
        if (scene.mapTexture == 0) return false
        mapped.remove(scene)
        mapped.add(scene)
        if (mapped.size > MAPS_KEPT) releaseMap(mapped.removeAt(0))
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT_MAP)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, scene.mapTexture)
        boundMap = scene
        return true
    }

    private fun drawMap(map: SceneMap, name: String): Int {
        val program = programs.program(AetherShaders.FULLSCREEN_VERT, map.frag, "$name.map")
        if (program == 0) return 0
        if (!bindSamplers(program)) {
            GLES30.glDeleteProgram(program)
            return 0
        }
        GLES30.glGetError() // forget anything older than the map
        val ids = IntArray(2)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glGenFramebuffers(1, ids, 1)
        val target = GLES30.GL_TEXTURE_2D
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + UNIT_MAP)
        GLES30.glBindTexture(target, ids[0])
        val levels = 32 - Integer.numberOfLeadingZeros(maxOf(map.width, map.height))
        GLES30.glTexStorage2D(target, levels, GLES30.GL_RGBA8, map.width, map.height)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T,
            if (map.clampV) GLES30.GL_CLAMP_TO_EDGE else GLES30.GL_REPEAT)
        if (GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().contains("GL_EXT_texture_filter_anisotropic")) {
            GLES30.glTexParameterf(target, GLES11Ext.GL_TEXTURE_MAX_ANISOTROPY_EXT, 4f)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[1])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, target, ids[0], 0)
        val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        if (complete) {
            GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uResolution"), map.width.toFloat(), map.height.toFloat())
            GLES30.glViewport(0, 0, map.width, map.height)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            // Short bands let the launcher's own drawing in between on slow GPUs.
            val band = (map.height / MAP_BANDS).coerceAtLeast(1)
            for (y in 0 until map.height step band) {
                GLES30.glScissor(0, y, map.width, band)
                drawEveryPixel()
                GLES30.glFlush()
            }
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (complete) GLES30.glGenerateMipmap(target)
        GLES30.glDeleteFramebuffers(1, ids, 1)
        GLES30.glDeleteProgram(program)
        val error = GLES30.glGetError()
        if (complete && error == GLES30.GL_NO_ERROR) return ids[0]
        Log.e(TAG, "Map for $name failed: 0x${error.toString(16)}")
        GLES30.glDeleteTextures(1, ids, 0)
        return 0
    }

    private fun releaseMap(scene: Scene) {
        if (scene.mapTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(scene.mapTexture), 0)
        scene.mapTexture = 0
    }

    private fun releaseScene(scene: Scene) {
        if (boundMap === scene) boundMap = null
        mapped.remove(scene)
        releaseMap(scene)
        GLES30.glDeleteProgram(scene.main.id)
        scene.soft?.let { GLES30.glDeleteProgram(it.id) }
    }

    private fun ensurePresentProgram(sharp: Boolean): PresentProgram? {
        val slot = if (sharp) 1 else 0
        presentPrograms[slot]?.let { return it }
        if (!presentFailed[slot]) {
            val frag = if (sharp) AetherShaders.PRESENT_SHARP_FRAG else AetherShaders.PRESENT_FRAG
            val id = programs.program(AetherShaders.FULLSCREEN_VERT, frag, "present")
            if (id != 0) {
                GLES30.glUseProgram(id)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(id, "uTex"), UNIT_PICTURE)
                return PresentProgram(id).also { presentPrograms[slot] = it }
            }
            presentFailed[slot] = true
        }
        return if (sharp) ensurePresentProgram(false) else null
    }

    fun setSize(w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        GLES30.glViewport(0, 0, width, height)
    }

    fun pauseMedia() {
        runCatching {
            if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
        }
        runCatching { animatedDrawable?.stop() }
    }

    fun resumeMedia() {
        runCatching {
            if (videoPrepared && mediaPlayer?.isPlaying == false) mediaPlayer?.start()
        }
        runCatching { animatedDrawable?.start() }
    }

    fun renderFrame(
        config: WallpaperConfig,
        timeSec: Float,
        targetParallaxX: Float,
        targetParallaxY: Float,
        rippleUniform: FloatArray,
        rippleCount: Int,
        dtSec: Float,
        shaderScale: Float = 1.0f
    ) {
        val lerp = 1f - exp(-6.5f * dtSec.coerceIn(0.003f, 0.05f))
        smoothParallaxX += (targetParallaxX - smoothParallaxX) * lerp
        smoothParallaxY += (targetParallaxY - smoothParallaxY) * lerp

        cachePaletteIfNeeded(config.paletteId)
        ensureMediaState(config)

        when (config.kind) {
            WallpaperKind.SHADER -> drawShaderScaled(config, timeSec, rippleUniform, rippleCount, shaderScale)
            WallpaperKind.VIDEO -> {
                if (videoPrepared && oesTextureId != 0) {
                    drawVideo(config, timeSec, rippleUniform, rippleCount)
                } else {
                    drawShaderScaled(config, timeSec, rippleUniform, rippleCount, shaderScale)
                }
            }
            WallpaperKind.ANIMATED_IMAGE, WallpaperKind.PHOTO -> {
                if (imageTextureId != 0) {
                    drawImage(config, timeSec, rippleUniform, rippleCount)
                } else {
                    drawShaderScaled(config, timeSec, rippleUniform, rippleCount, shaderScale)
                }
            }
        }
    }

    private fun cachePaletteIfNeeded(paletteId: String) {
        if (paletteId == cachedPaletteId) return
        cachedPaletteId = paletteId
        val p = PalettePreset.byId(paletteId)
        bgR = ((p.backgroundHex shr 16) and 0xFFL) / 255f
        bgG = ((p.backgroundHex shr 8) and 0xFFL) / 255f
        bgB = (p.backgroundHex and 0xFFL) / 255f
        p1R = ((p.primaryHex shr 16) and 0xFFL) / 255f
        p1G = ((p.primaryHex shr 8) and 0xFFL) / 255f
        p1B = (p.primaryHex and 0xFFL) / 255f
        p2R = ((p.secondaryHex shr 16) and 0xFFL) / 255f
        p2G = ((p.secondaryHex shr 8) and 0xFFL) / 255f
        p2B = (p.secondaryHex and 0xFFL) / 255f
        acR = ((p.accentHex shr 16) and 0xFFL) / 255f
        acG = ((p.accentHex shr 8) and 0xFFL) / 255f
        acB = (p.accentHex and 0xFFL) / 255f
    }

    private fun drawShaderScaled(
        config: WallpaperConfig,
        timeSec: Float,
        rippleUniform: FloatArray,
        rippleCount: Int,
        requestedScale: Float
    ) {
        val scene = ensureScene(config.shaderKind)
        if (scene == null) {
            GLES30.glClearColor(bgR, bgG, bgB, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            return
        }
        val scale = requestedScale.coerceIn(0.20f, 1.0f)
        var w = width
        var h = height
        var present: PresentProgram? = null
        if (scale < 0.98f && width >= 64 && height >= 64) {
            w = (width * scale).roundToInt().coerceAtLeast(16)
            h = (height * scale).roundToInt().coerceAtLeast(16)
            // Ten bits per colour keep dark gradients free of steps until the last pass.
            if (picture.resize(w, h, UNIT_PICTURE, GLES30.GL_RGB10_A2) || picture.resize(w, h, UNIT_PICTURE, GLES30.GL_RGBA8)) {
                present = ensurePresentProgram(scene.sharp)
            }
            if (present == null) {
                w = width
                h = height
            }
        }

        val soft = scene.soft
        if (soft != null) {
            val softW = (w + scene.softDivisor - 1) / scene.softDivisor
            val softH = (h + scene.softDivisor - 1) / scene.softDivisor
            if (softPicture.resize(softW, softH, UNIT_SOFT, GLES30.GL_RGBA16F) ||
                softPicture.resize(softW, softH, UNIT_SOFT, GLES30.GL_RGB10_A2)
            ) {
                softPicture.bind()
                drawShader(soft, config, timeSec, w, h, false, rippleUniform, rippleCount)
            }
        }

        if (present == null) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, width, height)
            drawShader(scene.main, config, timeSec, w, h, true, rippleUniform, rippleCount)
            return
        }
        picture.bind()
        drawShader(scene.main, config, timeSec, w, h, false, rippleUniform, rippleCount)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(present.id)
        frameCount = (frameCount + 1) and 63
        GLES30.glUniform1f(present.uPhase, 5.588238f * frameCount)
        drawEveryPixel()
    }

    private fun ensureMediaState(config: WallpaperConfig) {
        val desiredPath = if (config.kind == WallpaperKind.SHADER) null else config.mediaPath
        val desiredKind = config.kind
        if (desiredPath == loadedMediaPath && desiredKind == loadedMediaKind) {
            if (config.kind == WallpaperKind.VIDEO && videoPrepared &&
                kotlin.math.abs(config.speed - currentSpeed) > 0.02f
            ) {
                applyVideoSpeed(config.speed)
            }
            return
        }

        releaseMedia()
        loadedMediaPath = desiredPath
        loadedMediaKind = desiredKind

        if (desiredPath == null) return
        val file = File(desiredPath)
        if (!file.isFile) {
            Log.w(TAG, "Missing media file: $desiredPath")
            return
        }

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        when (desiredKind) {
            WallpaperKind.VIDEO -> setupVideo(file, config)
            WallpaperKind.ANIMATED_IMAGE, WallpaperKind.PHOTO ->
                setupImage(file, desiredKind == WallpaperKind.ANIMATED_IMAGE)
            WallpaperKind.SHADER -> Unit
        }
    }

    private fun setupVideo(file: File, config: WallpaperConfig) {
        if (videoProgram == null && !videoProgramFailed) {
            val id = programs.program(AetherShaders.FULLSCREEN_VERT, AetherShaders.VIDEO_FRAG, "video")
            if (id != 0) {
                videoProgram = MediaProgram(id, isVideo = true)
            } else {
                videoProgramFailed = true
                return
            }
        }
        if (videoProgram == null) return
        videoWidth = config.mediaWidth.coerceAtLeast(1)
        videoHeight = config.mediaHeight.coerceAtLeast(1)

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        oesTextureId = tex[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(oesTextureId)
        st.setOnFrameAvailableListener({
            frameAvailable = true
            onContentDirty?.invoke()
        }, callbackHandler)
        val surf = Surface(st)
        videoSurfaceTexture = st
        videoSurface = surf
        videoPrepared = false
        videoShows = false
        frameAvailable = false
        currentSpeed = config.speed

        runCatching {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setDataSource(file.absolutePath)
            mp.setSurface(surf)
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoWidth = w
                    videoHeight = h
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                videoPrepared = false
                true
            }
            mp.prepare()
            applyVideoSpeed(config.speed, mp)
            mp.start()
            videoPrepared = true
        }.onFailure { err ->
            Log.e(TAG, "Failed preparing video wallpaper", err)
            releaseMedia()
            // Remember the failure so a touch or parallax change cannot trigger a retry storm.
            loadedMediaKind = WallpaperKind.VIDEO
            loadedMediaPath = config.mediaPath
        }
    }

    private fun applyVideoSpeed(speed: Float, player: MediaPlayer? = mediaPlayer) {
        currentSpeed = speed
        if (player == null) return
        runCatching {
            val params: PlaybackParams = player.playbackParams
            params.speed = speed.coerceIn(0.25f, 2.0f)
            player.playbackParams = params
        }
    }

    private fun setupImage(file: File, tryAnimated: Boolean) {
        if (imageProgram == null && !imageProgramFailed) {
            val id = programs.program(AetherShaders.FULLSCREEN_VERT, AetherShaders.IMAGE_FRAG, "image")
            if (id != 0) {
                imageProgram = MediaProgram(id, isVideo = false)
            } else {
                imageProgramFailed = true
                return
            }
        }
        if (imageProgram == null) return

        // A photo is uploaded once and may be as sharp as the screen. An animation uploads every frame.
        val displayMax = maxOf(width, height).coerceIn(256, 1440)
        val source = ImageDecoder.createSource(file)
        val drawable: Drawable = runCatching {
            ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val scale = if (tryAnimated) {
                    displayMax.toFloat() / maxOf(info.size.width, info.size.height)
                } else {
                    photoScale(info.size.width, info.size.height)
                }
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            }
        }.onFailure { Log.e(TAG, "Failed decoding image wallpaper", it) }.getOrNull() ?: return

        val bmp: Bitmap
        if (tryAnimated && drawable is AnimatedImageDrawable) {
            val iw = drawable.intrinsicWidth.coerceAtLeast(1)
            val ih = drawable.intrinsicHeight.coerceAtLeast(1)
            val fitScale = minOf(
                1f,
                width.coerceAtLeast(1).toFloat() / iw,
                height.coerceAtLeast(1).toFloat() / ih
            )
            // Keep at least a readable resolution for tiny thumbnails while never exceeding display size.
            val w = (iw * fitScale).roundToInt().coerceIn(1, displayMax)
            val h = (ih * fitScale).roundToInt().coerceIn(1, displayMax)
            drawable.setBounds(0, 0, w, h)
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            drawable.callback = animCallback
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.BLACK)
            drawable.draw(canvas)
            animatedDrawable = drawable
            animatedBitmap = bmp
            animatedCanvas = canvas
            animDirty = false
            drawable.start()
        } else {
            bmp = (drawable as? BitmapDrawable)?.bitmap ?: return
        }

        imageWidth = bmp.width
        imageHeight = bmp.height

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        imageTextureId = tex[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, imageTextureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)

        if (animatedBitmap == null) {
            bmp.recycle()
        }
    }

    /** Enough pixels to fill the screen, with a little to spare for zoom, but no more than 8 million. */
    private fun photoScale(w: Int, h: Int): Float {
        val cover = 1.1f * maxOf(width.toFloat() / w, height.toFloat() / h)
        val limit = minOf(sqrt(8_000_000f / (w.toFloat() * h)), 4096f / maxOf(w, h))
        return minOf(cover, limit)
    }

    private fun drawShader(
        prog: SceneProgram,
        config: WallpaperConfig,
        timeSec: Float,
        w: Int,
        h: Int,
        onScreen: Boolean,
        rippleUniform: FloatArray,
        rippleCount: Int
    ) {
        GLES30.glUseProgram(prog.id)
        GLES30.glUniform1f(prog.uTime, timeSec * config.speed)
        GLES30.glUniform2f(
            prog.uParallax,
            smoothParallaxX * config.parallax,
            smoothParallaxY * config.parallax
        )
        if (prog.config !== config || prog.width != w || prog.height != h || prog.onScreen != onScreen) {
            prog.config = config
            prog.width = w
            prog.height = h
            prog.onScreen = onScreen
            GLES30.glUniform2f(prog.uResolution, w.toFloat(), h.toFloat())
            GLES30.glUniform2f(prog.uOffset, config.posX, config.posY)
            GLES30.glUniform1f(prog.uZoom, config.zoom)
            GLES30.glUniform1f(prog.uIntensity, config.intensity)
            GLES30.glUniform1f(prog.uDim, config.dim)
            GLES30.glUniform1f(prog.uVignette, config.vignette)
            GLES30.glUniform1f(prog.uDither, if (onScreen) 1.2f / 255f else 0f)
            GLES30.glUniform3f(prog.uBg, bgR, bgG, bgB)
            GLES30.glUniform3f(prog.uPrimary, p1R, p1G, p1B)
            GLES30.glUniform3f(prog.uSecondary, p2R, p2G, p2B)
            GLES30.glUniform3f(prog.uAccent, acR, acG, acB)
        }
        GLES30.glUniform1i(prog.uRippleCount, rippleCount)
        if (rippleCount > 0) {
            GLES30.glUniform4fv(prog.uRipples, 4, rippleUniform, 0)
        }
        drawEveryPixel()
    }

    private fun drawVideo(
        config: WallpaperConfig,
        timeSec: Float,
        rippleUniform: FloatArray,
        rippleCount: Int
    ) {
        val prog = videoProgram ?: return
        val st = videoSurfaceTexture ?: return
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        if (frameAvailable) {
            frameAvailable = false
            runCatching {
                st.updateTexImage()
                videoShows = true
                st.getTransformMatrix(texMatrix)
            }
        }
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(prog.id)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glUniform1i(prog.uTex, 0)
        GLES30.glUniformMatrix4fv(prog.uTexMatrix, 1, false, texMatrix, 0)
        GLES30.glUniform2f(prog.uResolution, width.toFloat(), height.toFloat())
        val mw = if (config.mediaWidth > 0) config.mediaWidth.toFloat() else videoWidth.toFloat()
        val mh = if (config.mediaHeight > 0) config.mediaHeight.toFloat() else videoHeight.toFloat()
        GLES30.glUniform2f(prog.uMediaSize, mw, mh)
        GLES30.glUniform1i(prog.uScaleMode, if (config.scaleMode == ScaleMode.FILL) 0 else 1)
        GLES30.glUniform2f(prog.uCropOffset, config.cropOffsetX, config.cropOffsetY)
        GLES30.glUniform1f(prog.uZoom, config.zoom)
        GLES30.glUniform2f(prog.uParallax, smoothParallaxX, smoothParallaxY)
        GLES30.glUniform1f(prog.uParallaxStrength, config.parallax)
        GLES30.glUniform1f(prog.uTime, timeSec)
        GLES30.glUniform1f(prog.uDim, config.dim)
        GLES30.glUniform1f(prog.uVignette, config.vignette)
        GLES30.glUniform3f(prog.uPrimary, p1R, p1G, p1B)
        GLES30.glUniform3f(prog.uSecondary, p2R, p2G, p2B)
        GLES30.glUniform3f(prog.uAccent, acR, acG, acB)
        GLES30.glUniform1i(prog.uRippleCount, rippleCount)
        if (rippleCount > 0) {
            GLES30.glUniform4fv(prog.uRipples, 4, rippleUniform, 0)
        }
        drawEveryPixel()
    }

    private fun drawImage(
        config: WallpaperConfig,
        timeSec: Float,
        rippleUniform: FloatArray,
        rippleCount: Int
    ) {
        val prog = imageProgram ?: return
        val anim = animatedDrawable
        val bmp = animatedBitmap
        val canvas = animatedCanvas
        if (anim != null && bmp != null && canvas != null && animDirty) {
            animDirty = false
            canvas.drawColor(Color.BLACK)
            anim.draw(canvas)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, imageTextureId)
            GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bmp)
        }
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(prog.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, imageTextureId)
        GLES30.glUniform1i(prog.uTex, 0)
        GLES30.glUniform2f(prog.uResolution, width.toFloat(), height.toFloat())
        GLES30.glUniform2f(prog.uMediaSize, imageWidth.toFloat(), imageHeight.toFloat())
        GLES30.glUniform1i(prog.uScaleMode, if (config.scaleMode == ScaleMode.FILL) 0 else 1)
        GLES30.glUniform1i(prog.uAnimatePhoto, if (config.kind == WallpaperKind.PHOTO) 1 else 0)
        GLES30.glUniform2f(prog.uCropOffset, config.cropOffsetX, config.cropOffsetY)
        GLES30.glUniform1f(prog.uZoom, config.zoom)
        GLES30.glUniform2f(prog.uParallax, smoothParallaxX, smoothParallaxY)
        GLES30.glUniform1f(prog.uParallaxStrength, config.parallax)
        GLES30.glUniform1f(prog.uTime, timeSec * config.speed)
        GLES30.glUniform1f(prog.uDim, config.dim)
        GLES30.glUniform1f(prog.uVignette, config.vignette)
        GLES30.glUniform1f(prog.uIntensity, config.intensity)
        GLES30.glUniform3f(prog.uPrimary, p1R, p1G, p1B)
        GLES30.glUniform3f(prog.uAccent, acR, acG, acB)
        GLES30.glUniform1i(prog.uRippleCount, rippleCount)
        if (rippleCount > 0) {
            GLES30.glUniform4fv(prog.uRipples, 4, rippleUniform, 0)
        }
        drawEveryPixel()
    }

    private fun drawEveryPixel() {
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    fun releaseMedia() {
        videoPrepared = false
        frameAvailable = false
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { videoSurface?.release() }
        videoSurface = null
        runCatching { videoSurfaceTexture?.release() }
        videoSurfaceTexture = null
        if (oesTextureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
        }
        animatedDrawable?.let { d ->
            runCatching { d.stop() }
            d.callback = null
            callbackHandler?.removeCallbacksAndMessages(d)
        }
        animatedDrawable = null
        animDirty = false
        animatedCanvas = null
        animatedBitmap?.recycle()
        animatedBitmap = null
        if (imageTextureId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(imageTextureId), 0)
            imageTextureId = 0
        }
        loadedMediaPath = null
        loadedMediaKind = null
    }

    fun release() {
        releaseMedia()
        picture.release()
        softPicture.release()
        for (i in scenes.indices) {
            scenes[i]?.let(::releaseScene)
            scenes[i] = null
            sceneFailed[i] = false
        }
        GLES30.glDeleteTextures(2, intArrayOf(volumeTexture, noiseTexture), 0)
        volumeTexture = 0
        noiseTexture = 0
        videoProgram?.let { GLES30.glDeleteProgram(it.id) }
        videoProgram = null
        videoProgramFailed = false
        imageProgram?.let { GLES30.glDeleteProgram(it.id) }
        imageProgram = null
        imageProgramFailed = false
        for (i in presentPrograms.indices) {
            presentPrograms[i]?.let { GLES30.glDeleteProgram(it.id) }
            presentPrograms[i] = null
            presentFailed[i] = false
        }
        GLES30.glDeleteBuffers(1, intArrayOf(vertexBuffer), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(vertexArray), 0)
        vertexBuffer = 0
        vertexArray = 0
    }

    /** Everything on the GPU that belongs to one scene. */
    private class Scene(
        val kind: ShaderKind,
        val main: SceneProgram,
        val soft: SceneProgram?,
        val softDivisor: Int,
        val map: SceneMap?,
        val sharp: Boolean
    ) {
        var mapTexture = 0
    }

    private class SceneProgram(val id: Int) {
        // What the uniforms were last set for
        var config: WallpaperConfig? = null
        var width = 0
        var height = 0
        var onScreen = false
        val uResolution = GLES30.glGetUniformLocation(id, "uResolution")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
        val uParallax = GLES30.glGetUniformLocation(id, "uParallax")
        val uOffset = GLES30.glGetUniformLocation(id, "uOffset")
        val uZoom = GLES30.glGetUniformLocation(id, "uZoom")
        val uIntensity = GLES30.glGetUniformLocation(id, "uIntensity")
        val uDim = GLES30.glGetUniformLocation(id, "uDim")
        val uVignette = GLES30.glGetUniformLocation(id, "uVignette")
        val uDither = GLES30.glGetUniformLocation(id, "uDither")
        val uBg = GLES30.glGetUniformLocation(id, "uBg")
        val uPrimary = GLES30.glGetUniformLocation(id, "uPrimary")
        val uSecondary = GLES30.glGetUniformLocation(id, "uSecondary")
        val uAccent = GLES30.glGetUniformLocation(id, "uAccent")
        val uRipples = GLES30.glGetUniformLocation(id, "uRipples")
        val uRippleCount = GLES30.glGetUniformLocation(id, "uRippleCount")
    }

    private class PresentProgram(val id: Int) {
        val uPhase = GLES30.glGetUniformLocation(id, "uPhase")
    }

    /** A picture to draw into and then read from. */
    private class Target {
        private val ids = IntArray(2) // framebuffer, texture
        private var width = 0
        private var height = 0
        private var format = 0
        private var refused = 0

        fun resize(w: Int, h: Int, unit: Int, wanted: Int): Boolean {
            if (wanted == refused) return false
            if (ids[0] != 0 && w == width && h == height && wanted == format) return true
            release()
            GLES30.glGetError()
            GLES30.glGenFramebuffers(1, ids, 0)
            GLES30.glGenTextures(1, ids, 1)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[1])
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, wanted, w, h)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0])
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, ids[1], 0
            )
            val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            if (!complete || GLES30.glGetError() != GLES30.GL_NO_ERROR) {
                release()
                refused = wanted
                return false
            }
            width = w
            height = h
            format = wanted
            return true
        }

        fun bind() {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, ids[0])
            // Tiled mobile GPUs need not reload the previous frame from memory.
            GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, COLOR_ATTACHMENT, 0)
            GLES30.glViewport(0, 0, width, height)
        }

        fun release() {
            if (ids[0] != 0) GLES30.glDeleteFramebuffers(1, ids, 0)
            if (ids[1] != 0) GLES30.glDeleteTextures(1, ids, 1)
            ids.fill(0)
        }
    }

    private class MediaProgram(val id: Int, isVideo: Boolean) {
        val uTex = GLES30.glGetUniformLocation(id, "uTex")
        val uTexMatrix = if (isVideo) GLES30.glGetUniformLocation(id, "uTexMatrix") else -1
        val uResolution = GLES30.glGetUniformLocation(id, "uResolution")
        val uMediaSize = GLES30.glGetUniformLocation(id, "uMediaSize")
        val uScaleMode = GLES30.glGetUniformLocation(id, "uScaleMode")
        val uAnimatePhoto = if (!isVideo) GLES30.glGetUniformLocation(id, "uAnimatePhoto") else -1
        val uCropOffset = GLES30.glGetUniformLocation(id, "uCropOffset")
        val uZoom = GLES30.glGetUniformLocation(id, "uZoom")
        val uParallax = GLES30.glGetUniformLocation(id, "uParallax")
        val uParallaxStrength = GLES30.glGetUniformLocation(id, "uParallaxStrength")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
        val uDim = GLES30.glGetUniformLocation(id, "uDim")
        val uVignette = GLES30.glGetUniformLocation(id, "uVignette")
        val uIntensity = if (!isVideo) GLES30.glGetUniformLocation(id, "uIntensity") else -1
        val uPrimary = GLES30.glGetUniformLocation(id, "uPrimary")
        val uSecondary = if (isVideo) GLES30.glGetUniformLocation(id, "uSecondary") else -1
        val uAccent = GLES30.glGetUniformLocation(id, "uAccent")
        val uRipples = GLES30.glGetUniformLocation(id, "uRipples")
        val uRippleCount = GLES30.glGetUniformLocation(id, "uRippleCount")
    }

    private companion object {
        const val TAG = "AetherSceneRenderer"
        const val MAPS_KEPT = 3
        const val MAP_BANDS = 16

        // Texture units. Video and photos also use unit 0, whose 2D binding the volume leaves free.
        const val UNIT_VOLUME = 0
        const val UNIT_MAP = 1
        const val UNIT_SOFT = 2
        const val UNIT_NOISE = 3
        const val UNIT_PICTURE = 4

        val COLOR_ATTACHMENT = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
    }
}
