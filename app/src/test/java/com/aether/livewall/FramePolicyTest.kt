package com.aether.livewall

import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.render.FramePacer
import com.aether.livewall.render.FramePolicy
import com.aether.livewall.render.GpuPressure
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

    @Test
    fun sustainedMissesReduceWorkAndRecoveryIsGradual() {
        val gpu = GpuPressure()
        gpu.sample(1L, true)
        repeat(5) { gpu.sample(2L + it, false) }
        assertEquals(0, gpu.level)
        repeat(12) { gpu.sample(10L + it, true) }
        assertEquals(3, gpu.level)
        gpu.sample(100L, false)
        gpu.sample(11_000_000_100L, false)
        assertEquals(3, gpu.level)
        gpu.sample(12_000_000_100L, false)
        assertEquals(2, gpu.level)
        gpu.reset()
        assertEquals(0, gpu.level)
    }
}
