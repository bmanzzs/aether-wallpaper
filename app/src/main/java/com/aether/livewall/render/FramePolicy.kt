package com.aether.livewall.render

import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperKind
import kotlin.math.abs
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

/**
 * Picks the moment a frame should appear on screen: always equally long after the VSYNC it was started on.
 * Without it a frame that takes the GPU a little longer than the one before appears a refresh later, and even
 * motion looks like stutter.
 */
internal class PresentClock {
    private var offset = 0L

    fun reset() {
        offset = 0L
    }

    /**
     * [presents] and [deadlines] are the next [count] refreshes Android offers: when they light up, and when
     * the picture must be finished for them. [work] is the time the GPU should get. Returns 0 if unknown.
     */
    fun pick(frameTime: Long, presents: LongArray, deadlines: LongArray, count: Int, work: Long): Long {
        val refresh = if (count < 2) 0L else presents[1] - presents[0]
        if (refresh <= 0L) return 0L
        var choice = 0
        while (choice < count && deadlines[choice] - frameTime < work) choice++
        if (choice == count) return 0L
        // Stay on the same step when the refreshes drift past the limit.
        if (offset != 0L && choice > 0 &&
            abs(presents[choice - 1] - frameTime - offset) < refresh / 2
        ) choice--
        offset = presents[choice] - frameTime
        // Half a refresh early is safe on both sides: the refresh before is too soon, this one is not too late.
        return presents[choice] - refresh / 2
    }
}

/** Scene budgets apply to the shader pass only. System UI, photos and video retain full resolution. */
internal object FramePolicy {
    /** How long a wallpaper nobody touches keeps its full frame rate. Most looks at the home screen are shorter. */
    const val ACTIVE_NS = 60_000_000_000L

    // Only the lightest scenes, drawn with this many pixels, may run at 120 fps.
    private const val LIGHT_SCENE = 1_620_000

    fun thermalLimit(status: Int): Int = when {
        status >= 3 -> 20 // severe
        status >= 2 -> 30 // moderate
        status >= 1 -> 60 // light
        else -> 120
    }

    // The heaviest scenes get fewer pixels, so that no scene asks more of the GPU than the others by much.
    private fun pixelBudget(scene: ShaderKind): Int = when (scene) {
        ShaderKind.SOVEREIGN_RIFT, ShaderKind.BRASS_CHOIR -> 1_100_000
        ShaderKind.VEIL_TRANSIT, ShaderKind.KUIPER_DRIFT -> 1_250_000
        ShaderKind.KEPLER_DAWN, ShaderKind.CORONAL_RAIN, ShaderKind.BISMUTH_BLOOM, ShaderKind.LODESTONE_SPIRE,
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
                    idle && requested <= 30 -> 20
                    // Fewer pixels go unnoticed for much longer than fewer frames.
                    idle || load >= 3 -> 30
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
            2 -> 0.70f
            else -> 0.60f
        }
        val heat = if (thermal <= 30) 0.85f else 1f
        return (start * penalty * heat).coerceIn(0.20f, quality)
    }
}

/**
 * Notices when the GPU cannot keep up. Changing the resolution is itself visible, so only a phone that falls
 * behind for seconds on end gets a smaller picture. An app that is just opening, a shader compiling for the
 * first time or a busy launcher are over long before that.
 */
internal class GpuPressure {
    var level = 0
        private set
    private var windowStart = 0L
    private var ignoreUntil = 0L
    private var frames = 0
    private var late = 0
    private var strain = 0
    private var calmSince = 0L
    private var patience = CALM_NS
    private var retried = false

    /** For another scene or picture size, about which nothing is known yet. */
    fun reset() {
        level = 0
        patience = CALM_NS
        retried = false
        calmSince = 0L
        strain = 0
        windowStart = 0L
        ignoreUntil = 0L
    }

    /** The wallpaper has just appeared. What happens in the next moment says nothing about the scene. */
    fun settle(now: Long) {
        ignoreUntil = now + SETTLE_NS
        windowStart = 0L
        strain = 0
        calmSince = 0L
    }

    fun sample(now: Long, overloaded: Boolean) {
        if (now < ignoreUntil) return
        if (windowStart == 0L) {
            windowStart = now
            frames = 0
            late = 0
        }
        frames++
        if (overloaded) late++
        if (now - windowStart < WINDOW_NS) return

        val struggling = late >= 2 && late * 12 >= frames
        // A phone that misses every other frame need not be watched for long.
        strain = if (!struggling) 0 else strain + if (late * 2 >= frames) 2 else 1
        if (struggling) calmSince = 0L else if (calmSince == 0L) calmSince = now
        if (strain >= 3 && level < 3) {
            level++
            strain = 0
            // More pixels were tried again and it did not work out, so wait longer before the next try.
            if (retried && patience < CALM_LIMIT_NS) patience *= 2
            retried = false
        } else if (level > 0 && calmSince != 0L && now - calmSince >= patience) {
            level--
            retried = true
            calmSince = now
        }
        windowStart = now
        frames = 0
        late = 0
    }

    private companion object {
        const val WINDOW_NS = 1_000_000_000L
        const val SETTLE_NS = 1_500_000_000L
        const val CALM_NS = 20_000_000_000L
        const val CALM_LIMIT_NS = 300_000_000_000L
    }
}
