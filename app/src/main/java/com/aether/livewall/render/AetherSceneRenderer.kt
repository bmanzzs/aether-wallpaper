package com.aether.livewall.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.SurfaceTexture
import android.graphics.drawable.AnimatedImageDrawable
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
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared OpenGL ES 3.0 scene renderer used identically by both the live home-screen
 * WallpaperService and the in-app SurfaceView preview (plus offscreen thumbnail renders).
 * Designed for zero heap allocations per frame at 120 Hz and optional FBO downscaling
 * for shaders (Smart 75% / Eco 55%) while keeping video & photos at full native sharpness.
 * Must only be accessed from a single thread owning the active EGL context.
 */
class AetherSceneRenderer {

    private var quadVbo = 0
    private var quadVao = 0

    private val shaderPrograms = arrayOfNulls<ShaderProgram>(ShaderKind.entries.size)
    private val shaderFailed = BooleanArray(ShaderKind.entries.size)
    private var voyageTexture = 0
    private var mapTexture = 0
    private var mapOwner: ShaderKind? = null
    private var videoProgram: MediaProgram? = null
    private var videoProgramFailed = false
    private var imageProgram: MediaProgram? = null
    private var imageProgramFailed = false
    // [0] plain, [1] sharp
    private val blitPrograms = arrayOfNulls<BlitProgram>(2)
    private val blitFailed = BooleanArray(2)

    private var width = 1
    private var height = 1

    // Offscreen FBO for Smart/Eco shader resolution scaling
    private var fboId = 0
    private var fboTexId = 0
    private var fboWidth = 0
    private var fboHeight = 0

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
        val verts = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f
        )
        val buf: FloatBuffer = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(verts)
        buf.position(0)

        val vaoArr = IntArray(1)
        val vboArr = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        GLES30.glGenBuffers(1, vboArr, 0)
        quadVao = vaoArr[0]
        quadVbo = vboArr[0]

        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindVertexArray(0)

        Matrix.setIdentityM(texMatrix, 0)
    }

    // One 256 KiB volume per EGL context, shared by the Voyage, Cabinet and Deep Field scenes. It stays
    // on unit 0, where its 3D binding is independent of the 2D blit and video.
    private fun ensureVoyageTexture(): Boolean {
        if (voyageTexture != 0) return true
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        if (id[0] == 0) return false
        val target = GLES30.GL_TEXTURE_3D
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(target, id[0])
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_REPEAT)
        val n = VoyageNoise.SIZE
        GLES30.glTexImage3D(target, 0, GLES30.GL_R8, n, n, n, 0, GLES30.GL_RED,
            GLES30.GL_UNSIGNED_BYTE, VoyageNoise.pixels())
        val error = GLES30.glGetError()
        if (error != GLES30.GL_NO_ERROR) {
            Log.e(TAG, "Voyage volume upload failed: 0x${error.toString(16)}")
            GLES30.glDeleteTextures(1, id, 0)
            return false
        }
        voyageTexture = id[0]
        return true
    }

    // A scene with a map draws it once, when first shown. One map is kept: about 6 MB with its mip levels.
    private fun ensureMap(kind: ShaderKind, map: SceneMap): Boolean {
        if (mapOwner == kind) return true
        releaseMap()
        val program = tryCompileProgram(AetherShaders.FULLSCREEN_VERT, map.frag, "${kind.id}.map")
        if (program == 0) return false
        if (GLES30.glGetUniformLocation(program, "uVoyageNoise") >= 0 && !ensureVoyageTexture()) {
            GLES30.glDeleteProgram(program)
            return false
        }
        GLES30.glGetError() // forget anything older than the map
        val ids = IntArray(2)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glGenFramebuffers(1, ids, 1)
        val target = GLES30.GL_TEXTURE_2D
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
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
            GLES30.glUseProgram(program)
            GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uResolution"), map.width.toFloat(), map.height.toFloat())
            GLES30.glViewport(0, 0, map.width, map.height)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            // Short bands let the launcher's own drawing in between on slow GPUs.
            val band = (map.height / MAP_BANDS).coerceAtLeast(1)
            for (y in 0 until map.height step band) {
                GLES30.glScissor(0, y, map.width, band)
                drawQuad()
                GLES30.glFlush()
            }
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (complete) GLES30.glGenerateMipmap(target)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glDeleteFramebuffers(1, ids, 1)
        GLES30.glDeleteProgram(program)
        mapTexture = ids[0]
        val error = GLES30.glGetError()
        if (!complete || error != GLES30.GL_NO_ERROR) {
            Log.e(TAG, "Map for ${kind.id} failed: 0x${error.toString(16)}")
            releaseMap()
            return false
        }
        mapOwner = kind
        return true
    }

    private fun releaseMap() {
        if (mapTexture != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(mapTexture), 0)
            mapTexture = 0
        }
        mapOwner = null
    }

    /** Must run before the target framebuffer is bound: making a map binds its own. */
    private fun ensureShaderProgram(kind: ShaderKind): ShaderProgram? {
        val idx = kind.ordinal
        if (!shaderFailed[idx]) {
            val program = shaderPrograms[idx] ?: createShaderProgram(kind)?.also { shaderPrograms[idx] = it }
            if (program != null) {
                val map = SceneMaps.forScene(kind)
                if (map == null || ensureMap(kind, map)) return program
                GLES30.glDeleteProgram(program.id)
                shaderPrograms[idx] = null
            }
            shaderFailed[idx] = true
            Log.e(TAG, "Shader ${kind.id} failed; falling back to ${ShaderKind.SILK_AURORA.id}")
        }
        return if (kind != ShaderKind.SILK_AURORA) {
            ensureShaderProgram(ShaderKind.SILK_AURORA)
        } else {
            null
        }
    }

    private fun createShaderProgram(kind: ShaderKind): ShaderProgram? {
        val frag = when (kind) {
            ShaderKind.AETHER_SANCTUARY -> AetherShaders.SANCTUARY_FRAG
            ShaderKind.GARGANTUA -> AetherMasterShaders.GARGANTUA_FRAG
            ShaderKind.ASTRAL_MEDUSA -> AetherMasterShaders.MEDUSA_FRAG
            ShaderKind.SHATTERED_PRISM -> AetherMasterShaders.PRISM_FRAG
            ShaderKind.NEON_RAIN -> AetherMasterShaders.NEON_RAIN_FRAG
            ShaderKind.GILDED_KINTSUGI -> AetherMasterShaders.KINTSUGI_FRAG
            ShaderKind.SILK_AURORA -> AetherShaders.AURORA_FRAG
            ShaderKind.LIQUID_OBSIDIAN -> AetherShaders.OBSIDIAN_FRAG
            ShaderKind.MIRROR_PINES -> NatureShaders.MIRROR_PINES_FRAG
            ShaderKind.GLASSWING -> NatureShaders.GLASSWING_FRAG
            ShaderKind.EMBER_LOTUS -> NatureShaders.EMBER_LOTUS_FRAG
            ShaderKind.KOI_CURRENT -> NatureShaders.KOI_CURRENT_FRAG
            ShaderKind.GLOWCAP_GROVE -> NatureShaders.GLOWCAP_GROVE_FRAG
            ShaderKind.CARINA_CLIFFS -> SpaceMasterShaders.CARINA_CLIFFS_FRAG
            ShaderKind.SOVEREIGN_RIFT -> SpaceMasterShaders.SOVEREIGN_RIFT_FRAG
            ShaderKind.KEPLER_DAWN -> DeepFieldShaders.KEPLER_DAWN_FRAG
            ShaderKind.PAPER_BELLOWS -> AtelierShaders.PAPER_BELLOWS_FRAG
            ShaderKind.SILK_SPINDLE -> AtelierShaders.SILK_SPINDLE_FRAG
            ShaderKind.BRASS_CHOIR -> AtelierShaders.BRASS_CHOIR_FRAG
            ShaderKind.SLIPSTREAM_WARP -> SpaceVoyageShaders.SLIPSTREAM_WARP_FRAG
            ShaderKind.KUIPER_DRIFT -> SpaceVoyageShaders.KUIPER_DRIFT_FRAG
            ShaderKind.VEIL_TRANSIT -> SpaceVoyageShaders.VEIL_TRANSIT_FRAG
            ShaderKind.BOTTLED_TIDE -> CabinetShaders.BOTTLED_TIDE_FRAG
            ShaderKind.CAPTIVE_STORM -> CabinetShaders.CAPTIVE_STORM_FRAG
            ShaderKind.MIDNIGHT_TOURBILLON -> CabinetShaders.MIDNIGHT_TOURBILLON_FRAG
            ShaderKind.BISMUTH_BLOOM -> CabinetShaders.BISMUTH_BLOOM_FRAG
            ShaderKind.LODESTONE_SPIRE -> CabinetShaders.LODESTONE_SPIRE_FRAG
            ShaderKind.ROCHE_LIMIT -> DeepFieldShaders.ROCHE_LIMIT_FRAG
            ShaderKind.ROSEN_BRIDGE -> DeepFieldShaders.ROSEN_BRIDGE_FRAG
            ShaderKind.JOVIAN_EYE -> DeepFieldShaders.JOVIAN_EYE_FRAG
            ShaderKind.CORONAL_RAIN -> DeepFieldShaders.CORONAL_RAIN_FRAG
            ShaderKind.VELA_BEACON -> DeepFieldShaders.VELA_BEACON_FRAG
        }
        val id = tryCompileProgram(AetherShaders.FULLSCREEN_VERT, frag, kind.id)
        if (id == 0) return null
        if (GLES30.glGetUniformLocation(id, "uVoyageNoise") < 0 || ensureVoyageTexture()) return ShaderProgram(id)
        GLES30.glDeleteProgram(id)
        return null
    }

    private fun ensureBlitProgram(sharp: Boolean): BlitProgram? {
        val slot = if (sharp) 1 else 0
        blitPrograms[slot]?.let { return it }
        if (!blitFailed[slot]) {
            val frag = if (sharp) AetherShaders.SHARP_BLIT_FRAG else AetherShaders.BLIT_FRAG
            val id = tryCompileProgram(AetherShaders.FULLSCREEN_VERT, frag, "blit")
            if (id != 0) return BlitProgram(id).also { blitPrograms[slot] = it }
            blitFailed[slot] = true
        }
        return if (sharp) ensureBlitProgram(false) else null
    }

    private fun ensureFbo(targetW: Int, targetH: Int): Boolean {
        if (fboId != 0 && fboWidth == targetW && fboHeight == targetH) return true
        releaseFbo()
        val fbos = IntArray(1)
        val texs = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        GLES30.glGenTextures(1, texs, 0)
        fboId = fbos[0]
        fboTexId = texs[0]
        fboWidth = targetW
        fboHeight = targetH

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTexId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8,
            fboWidth, fboHeight, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, fboTexId, 0
        )
        val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (!complete) {
            releaseFbo()
            return false
        }
        return true
    }

    private fun releaseFbo() {
        if (fboTexId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(fboTexId), 0)
            fboTexId = 0
        }
        if (fboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
            fboId = 0
        }
        fboWidth = 0
        fboHeight = 0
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
        val lerp = (dtSec * 6.5f).coerceIn(0.02f, 0.35f)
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
        val prog = ensureShaderProgram(config.shaderKind)
        if (prog == null) {
            GLES30.glClearColor(bgR, bgG, bgB, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            return
        }
        val clamped = requestedScale.coerceIn(0.20f, 1.0f)
        val useFbo = clamped < 0.98f && width >= 64 && height >= 64
        if (useFbo) {
            val rw = (width * clamped).roundToInt().coerceAtLeast(16)
            val rh = (height * clamped).roundToInt().coerceAtLeast(16)
            if (ensureFbo(rw, rh)) {
                // Scenes with a map are full of detail finer than the reduced picture.
                val blit = ensureBlitProgram(sharp = SceneMaps.forScene(config.shaderKind) != null)
                if (blit != null) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
                    // Hint tiled mobile GPUs to discard the previous frame instead of reloading it from RAM.
                    GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, FBO_COLOR_ATTACHMENTS, 0)
                    GLES30.glViewport(0, 0, rw, rh)
                    drawShader(prog, config, timeSec, rw.toFloat(), rh.toFloat(), rippleUniform, rippleCount)

                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                    GLES30.glViewport(0, 0, width, height)
                    GLES30.glUseProgram(blit.id)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTexId)
                    drawQuad()
                    return
                }
            }
        }
        GLES30.glViewport(0, 0, width, height)
        drawShader(prog, config, timeSec, width.toFloat(), height.toFloat(), rippleUniform, rippleCount)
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

        when (desiredKind) {
            WallpaperKind.VIDEO -> setupVideo(file, config)
            WallpaperKind.ANIMATED_IMAGE, WallpaperKind.PHOTO ->
                setupImage(file, desiredKind == WallpaperKind.ANIMATED_IMAGE)
            WallpaperKind.SHADER -> Unit
        }
    }

    private fun setupVideo(file: File, config: WallpaperConfig) {
        if (videoProgram == null && !videoProgramFailed) {
            val id = tryCompileProgram(AetherShaders.FULLSCREEN_VERT, AetherShaders.VIDEO_FRAG, "video")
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
            val id = tryCompileProgram(AetherShaders.FULLSCREEN_VERT, AetherShaders.IMAGE_FRAG, "image")
            if (id != 0) {
                imageProgram = MediaProgram(id, isVideo = false)
            } else {
                imageProgramFailed = true
                return
            }
        }
        if (imageProgram == null) return

        val displayMax = maxOf(width, height).coerceIn(256, 1440)
        val source = ImageDecoder.createSource(file)
        val drawable: Drawable = runCatching {
            ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > displayMax) {
                    val scale = displayMax.toFloat() / longest
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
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
            val w = drawable.intrinsicWidth.coerceIn(1, displayMax)
            val h = drawable.intrinsicHeight.coerceIn(1, displayMax)
            drawable.setBounds(0, 0, w, h)
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.BLACK)
            drawable.draw(canvas)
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

    private fun drawShader(
        prog: ShaderProgram,
        config: WallpaperConfig,
        timeSec: Float,
        resW: Float,
        resH: Float,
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
        if (prog.config !== config || prog.width != resW || prog.height != resH) {
            prog.config = config
            prog.width = resW
            prog.height = resH
            if (prog.uBake >= 0) GLES30.glUniform1i(prog.uBake, 1)
            GLES30.glUniform2f(prog.uResolution, resW, resH)
            GLES30.glUniform2f(prog.uOffset, config.posX, config.posY)
            GLES30.glUniform1f(prog.uZoom, config.zoom)
            GLES30.glUniform1f(prog.uIntensity, config.intensity)
            GLES30.glUniform1f(prog.uDim, config.dim)
            GLES30.glUniform1f(prog.uVignette, config.vignette)
            GLES30.glUniform3f(prog.uBg, bgR, bgG, bgB)
            GLES30.glUniform3f(prog.uPrimary, p1R, p1G, p1B)
            GLES30.glUniform3f(prog.uSecondary, p2R, p2G, p2B)
            GLES30.glUniform3f(prog.uAccent, acR, acG, acB)
        }
        GLES30.glUniform1i(prog.uRippleCount, rippleCount)
        if (rippleCount > 0) {
            GLES30.glUniform4fv(prog.uRipples, 4, rippleUniform, 0)
        }
        drawQuad()
    }

    private fun drawVideo(
        config: WallpaperConfig,
        timeSec: Float,
        rippleUniform: FloatArray,
        rippleCount: Int
    ) {
        val prog = videoProgram ?: return
        val st = videoSurfaceTexture ?: return
        if (frameAvailable) {
            frameAvailable = false
            runCatching {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
            }
        }
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(prog.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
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
        drawQuad()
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
        drawQuad()
    }

    private fun drawQuad() {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun releaseMedia() {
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
        releaseFbo()
        releaseMap()
        if (voyageTexture != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(voyageTexture), 0)
            voyageTexture = 0
        }
        for (i in shaderPrograms.indices) {
            shaderPrograms[i]?.let { GLES30.glDeleteProgram(it.id) }
            shaderPrograms[i] = null
            shaderFailed[i] = false
        }
        videoProgram?.let { GLES30.glDeleteProgram(it.id) }
        videoProgram = null
        videoProgramFailed = false
        imageProgram?.let { GLES30.glDeleteProgram(it.id) }
        imageProgram = null
        imageProgramFailed = false
        for (i in blitPrograms.indices) {
            blitPrograms[i]?.let { GLES30.glDeleteProgram(it.id) }
            blitPrograms[i] = null
            blitFailed[i] = false
        }
        if (quadVbo != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
            quadVbo = 0
        }
        if (quadVao != 0) {
            GLES30.glDeleteVertexArrays(1, intArrayOf(quadVao), 0)
            quadVao = 0
        }
    }

    private fun tryCompileProgram(vertSrc: String, fragSrc: String, tag: String): Int {
        val vs = tryCompileShader(GLES30.GL_VERTEX_SHADER, vertSrc, "$tag.vert")
        if (vs == 0) return 0
        val fs = tryCompileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc, "$tag.frag")
        if (fs == 0) {
            GLES30.glDeleteShader(vs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (status[0] == 0) {
            val info = GLES30.glGetProgramInfoLog(prog)
            GLES30.glDeleteProgram(prog)
            Log.e(TAG, "GL link failed ($tag): $info")
            return 0
        }
        return prog
    }

    private fun tryCompileShader(type: Int, src: String, name: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val info = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            Log.e(TAG, "GL compile failed ($name): $info")
            return 0
        }
        return shader
    }

    private class ShaderProgram(val id: Int) {
        var config: WallpaperConfig? = null
        var width = 0f
        var height = 0f
        val uResolution = GLES30.glGetUniformLocation(id, "uResolution")
        val uTime = GLES30.glGetUniformLocation(id, "uTime")
        val uParallax = GLES30.glGetUniformLocation(id, "uParallax")
        val uOffset = GLES30.glGetUniformLocation(id, "uOffset")
        val uZoom = GLES30.glGetUniformLocation(id, "uZoom")
        val uIntensity = GLES30.glGetUniformLocation(id, "uIntensity")
        val uDim = GLES30.glGetUniformLocation(id, "uDim")
        val uVignette = GLES30.glGetUniformLocation(id, "uVignette")
        val uBg = GLES30.glGetUniformLocation(id, "uBg")
        val uPrimary = GLES30.glGetUniformLocation(id, "uPrimary")
        val uSecondary = GLES30.glGetUniformLocation(id, "uSecondary")
        val uAccent = GLES30.glGetUniformLocation(id, "uAccent")
        val uRipples = GLES30.glGetUniformLocation(id, "uRipples")
        val uRippleCount = GLES30.glGetUniformLocation(id, "uRippleCount")
        val uBake = GLES30.glGetUniformLocation(id, "uBake")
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

    private class BlitProgram(val id: Int)

    companion object {
        private const val TAG = "AetherSceneRenderer"
        private const val MAP_BANDS = 16
        private val FBO_COLOR_ATTACHMENTS = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
    }
}
