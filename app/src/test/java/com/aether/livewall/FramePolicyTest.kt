package com.aether.livewall

import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.render.FramePacer
import com.aether.livewall.render.FramePolicy
import com.aether.livewall.render.GpuPressure
import com.aether.livewall.render.PresentClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePolicyTest {
    private val veil = ShaderKind.VEIL_TRANSIT

    @Test
    fun cadenceIsBoundedOnFixedAndVariableRefreshDisplays() {
        for (hz in listOf(60, 90, 120, 144)) for (fps in listOf(15, 20, 30, 60)) {
            val clock = FramePacer()
            var count = 0
            repeat(hz * 10) { tick ->
                val now = 1_000_000_000L + tick * 1_000_000_000L / hz
                if (clock.due(now, fps)) {
                    count++
                    clock.submitted(now)
                }
            }
            assertEquals("display $hz fps $fps", fps * 10, count)
        }
        val clock = FramePacer()
        var count = 0
        var now = 1_000_000_000L
        for (hz in listOf(60, 120, 90, 60, 120)) {
            repeat(hz) {
                if (clock.due(now, 30)) {
                    clock.submitted(now)
                    count++
                }
                now += 1_000_000_000L / hz
            }
        }
        assertEquals(150, count)
    }

    @Test
    fun noBurstAfterMissedFramesAndNoLagWhenResuming() {
        val clock = FramePacer()
        val start = 1_000_000_000L
        assertTrue(clock.due(start, 30))
        clock.submitted(start)
        assertTrue(clock.delayMs(start) > 0L)
        assertFalse(clock.due(start + 8_333_333L, 30))
        assertTrue(clock.due(start + 16_666_666L, 60))
        val late = start + 700_000_000L
        assertTrue(clock.due(late, 60))
        clock.submitted(late)
        assertFalse(clock.due(late + 8_333_333L, 60))
        clock.reset()
        assertTrue(clock.due(late + 8_333_333L, 60))
    }

    @Test
    fun sceneBudgetsRespectUserAndThermalLimitsAndPreserveNativeOption() {
        for (kind in ShaderKind.entries) {
            val eco = FramePolicy.scale(kind, 1440, 3120, 0.55f, 0, 120)
            val smart = FramePolicy.scale(kind, 1440, 3120, 0.75f, 0, 120)
            assertTrue(eco in 0.20f..0.55f && eco < smart && smart <= 0.75f)
            assertEquals(1f, FramePolicy.scale(kind, 1440, 3120, 1f, 0, 120), 0f)
            assertTrue(FramePolicy.scale(kind, 1440, 3120, 0.75f, 2, 30) < smart)
            for (limit in listOf(30, 60, 120)) {
                for (thermal in listOf(20, 30, 60, 120)) {
                    val active = FramePolicy.fps(WallpaperKind.SHADER, kind, limit, thermal, 0, false)
                    val idle = FramePolicy.fps(WallpaperKind.SHADER, kind, limit, thermal, 0, true)
                    assertTrue(active in 1..minOf(thermal, limit))
                    assertTrue(idle in 1..minOf(active, 30))
                }
            }
        }
        for (heavy in listOf(veil, ShaderKind.KEPLER_DAWN, ShaderKind.VELA_BEACON, ShaderKind.CORONAL_RAIN)) {
            assertEquals(60, FramePolicy.fps(WallpaperKind.SHADER, heavy, 120, 120, 0, false))
        }
        assertEquals(120, FramePolicy.fps(WallpaperKind.SHADER, ShaderKind.SILK_AURORA, 120, 120, 0, false))
        assertEquals(15, FramePolicy.fps(WallpaperKind.PHOTO, veil, 120, 120, 0, true))
        assertEquals(20, FramePolicy.thermalLimit(3))
        assertEquals(30, FramePolicy.thermalLimit(2))
        assertEquals(120, FramePolicy.thermalLimit(0))
    }

    /** Feeds [seconds] of 60 fps frames, of which every [lateEvery]th is late, and returns the time after them. */
    private fun GpuPressure.run(from: Long, seconds: Int, lateEvery: Int = 0): Long {
        var now = from
        repeat(seconds * 60) { frame ->
            now += 16_666_667L
            sample(now, lateEvery > 0 && frame % lateEvery == 0)
        }
        return now
    }

    @Test
    fun onlyLastingTroubleShrinksThePicture() {
        val gpu = GpuPressure()
        var now = gpu.run(1L, 5)
        // An app opens: half a second in which nothing is on time.
        repeat(30) { now += 16_666_667L; gpu.sample(now, true) }
        now = gpu.run(now, 10)
        assertEquals("a short hiccup must not be answered", 0, gpu.level)
        // A frame now and then says nothing either.
        now = gpu.run(now, 20, lateEvery = 40)
        assertEquals(0, gpu.level)
        gpu.settle(now)
        repeat(60) { now += 16_666_667L; gpu.sample(now, true) }
        assertEquals("the first moment after appearing does not count", 0, gpu.level)
    }

    @Test
    fun recoveryIsGradualAndTriesLessOftenAfterAFailure() {
        val gpu = GpuPressure()
        var now = gpu.run(1L, 3, lateEvery = 2)
        assertEquals(1, gpu.level)
        now = gpu.run(now, 15)
        assertEquals("one step stays for a while", 1, gpu.level)
        now = gpu.run(now, 8)
        assertEquals(0, gpu.level)
        // Full size did not work out after all. The next try takes twice as long.
        now = gpu.run(now, 3, lateEvery = 2)
        assertEquals(1, gpu.level)
        now = gpu.run(now, 30)
        assertEquals(1, gpu.level)
        now = gpu.run(now, 15)
        assertEquals(0, gpu.level)
        gpu.run(now, 60, lateEvery = 2)
        assertEquals(3, gpu.level)
        gpu.reset()
        assertEquals(0, gpu.level)
    }

    @Test
    fun everyFrameAppearsEquallyLongAfterItsRefresh() {
        val refresh = 8_333_333L
        val clock = PresentClock()
        var last = 0L
        repeat(120) { frame ->
            val time = 1_000_000_000L + frame * 2L * refresh
            // Deadlines wander a little around the time the picture needs.
            val jitter = (frame % 5 - 2) * 200_000L
            val presents = LongArray(6) { time + (it + 2) * refresh }
            val deadlines = LongArray(6) { time + (it + 1) * refresh + jitter }
            val at = clock.pick(time, presents, deadlines, 6, 2 * refresh)
            assertTrue(at > time)
            // It may settle once while it gets to know the display.
            if (frame > 5) assertEquals("frame $frame", 2 * refresh, at - last)
            last = at
        }
        assertEquals("unknown timeline", 0L, clock.pick(1L, LongArray(6), LongArray(6), 0, refresh))
    }
}
