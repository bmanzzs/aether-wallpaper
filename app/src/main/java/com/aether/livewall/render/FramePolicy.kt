package com.aether.livewall.render

import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperKind
import kotlin.math.min
import kotlin.math.sqrt

/** All times here use the Choreographer/System.nanoTime clock, which excludes deep sleep. */
internal class FramePacer {
    private var period = 0L
    private var last = 0L
    var next = 0L
        private set

    fun reset() {
        last = 0L
        next = 0L
        period = 0L
    }

    fun due(time: Long, fps: Int): Boolean {
        val interval = 1_000_000_000L / fps
        if (interval != period) {
            period = interval
            next = if (last == 0L) time else last + interval
        }
        // Allow fractional refresh rates (59.94 / 119.88 Hz) and small VSYNC jitter.
        return time + 750_000L >= next
    }

    fun submitted(time: Long) {
        last = time
        // Retain phase on 90/120/variable Hz screens, but never catch up missed frames in a burst.
        next = if (time - next >= period) time + period else next + period
    }

    // Avoid waking on every refresh for a 15/20/30 fps animation. Leave one 60 Hz tick
    // for Android to request the next VSYNC. The timestamp gate still handles faster displays.
    fun delayMs(now: Long): Long = ((next - now) / 1_000_000L - 17L).coerceAtLeast(0L)
}

/** Scene budgets apply to the shader pass only. System UI, photos and video retain full resolution. */
internal object FramePolicy {
    const val ACTIVE_NS = 2_500_000_000L

    // Only the lightest scenes, drawn with this many pixels, may run at 120 fps.
    private const val LIGHT_SCENE = 1_620_000

    fun thermalLimit(status: Int): Int = when {
        status >= 3 -> 20 // severe
        status >= 2 -> 30 // moderate
        status >= 1 -> 60 // light
        else -> 120
    }

    private fun pixelBudget(scene: ShaderKind): Int = when (scene) {
        ShaderKind.VEIL_TRANSIT -> 540_000
        ShaderKind.KUIPER_DRIFT, ShaderKind.SOVEREIGN_RIFT -> 690_000
        ShaderKind.CARINA_CLIFFS, ShaderKind.AETHER_SANCTUARY,
        ShaderKind.SILK_SPINDLE, ShaderKind.BRASS_CHOIR, ShaderKind.MIRROR_PINES,
        ShaderKind.BISMUTH_BLOOM, ShaderKind.LODESTONE_SPIRE -> 1_000_000
        ShaderKind.CORONAL_RAIN -> 1_100_000
        ShaderKind.KEPLER_DAWN -> 1_150_000
        ShaderKind.ROCHE_LIMIT, ShaderKind.ROSEN_BRIDGE,
        ShaderKind.JOVIAN_EYE, ShaderKind.VELA_BEACON -> 1_450_000
        else -> LIGHT_SCENE
    }

    fun fps(
        kind: WallpaperKind, scene: ShaderKind, requested: Int, thermal: Int,
        load: Int, idle: Boolean
    ): Int {
        val limit = min(requested, thermal)
        return when (kind) {
            WallpaperKind.PHOTO -> min(limit, if (idle) 15 else 60)
            // Decoders notify us only when a new frame exists. Do not poll or slow down playback.
            WallpaperKind.VIDEO, WallpaperKind.ANIMATED_IMAGE -> min(limit, 60)
            WallpaperKind.SHADER -> {
                val maximum = when {
                    load >= 3 -> 20
                    idle && requested <= 30 -> 20
                    idle || load >= 2 -> 30
                    load > 0 || pixelBudget(scene) < LIGHT_SCENE -> 60
                    else -> 120
                }
                min(limit, maximum)
            }
        }
    }

    fun scale(scene: ShaderKind, width: Int, height: Int, quality: Float, load: Int, thermal: Int): Float {
        val pixels = width.toFloat() * height
        val budget = pixelBudget(scene) * (if (quality <= 0.55f) 0.66f else 1f)
        // Native is the user's explicit full-resolution preference. Still back off on missed
        // deadlines and under heat. Eco/Smart also bound work on dense QHD and wide surfaces.
        val start = if (quality >= 1f) 1f else min(quality, sqrt(budget / pixels))
        val penalty = when (load) {
            0 -> 1f
            1 -> 0.83f
            2 -> 0.72f
            else -> 0.62f
        }
        val heat = if (thermal <= 30) 0.85f else 1f
        return (start * penalty * heat).coerceIn(0.20f, quality)
    }
}

/** Small hysteresis window. A cold compile or a single delayed VSYNC must not cause a resize. */
internal class GpuPressure {
    var level = 0
        private set
    private var strikes = 0
    private var stableSince = 0L

    fun reset() {
        level = 0
        strikes = 0
        stableSince = 0L
    }

    fun sample(now: Long, overloaded: Boolean) {
        if (overloaded) {
            stableSince = 0L
            strikes += 3
            if (strikes >= 9) {
                level = min(3, level + 1)
                strikes = 0
            }
        } else {
            strikes = (strikes - 1).coerceAtLeast(0)
            if (stableSince == 0L) stableSince = now
            if (level > 0 && now - stableSince >= 12_000_000_000L) {
                level--
                stableSince = now
            }
        }
    }
}
