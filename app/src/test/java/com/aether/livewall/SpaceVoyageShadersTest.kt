package com.aether.livewall

import com.aether.livewall.render.SpaceVoyageShaders
import com.aether.livewall.render.VoyageNoise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceVoyageShadersTest {

    private val frags = mapOf(
        "slipstream_warp" to SpaceVoyageShaders.SLIPSTREAM_WARP_FRAG,
        "kuiper_drift" to SpaceVoyageShaders.KUIPER_DRIFT_FRAG,
        "veil_transit" to SpaceVoyageShaders.VEIL_TRANSIT_FRAG
    )

    private fun code(src: String): String = src.lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun voyageNoiseUploadsHaveIndependentPositionsAndPreserveTheLattice() {
        val n = VoyageNoise.SIZE
        val a = VoyageNoise.pixels()
        assertTrue(a.isDirect)
        assertTrue(a.isReadOnly)
        assertEquals(n * n * n, a.remaining())
        a.position(a.limit())
        val b = VoyageNoise.pixels()
        assertEquals(0, b.position())

        // Reference R8 samples of the original hash31, including wrap into negative coordinates.
        fun value(x: Int, y: Int, z: Int) =
            b.get(x.mod(n) + n * (y.mod(n) + n * z.mod(n))).toInt() and 255
        assertEquals(46, value(1, 2, 3))
        assertEquals(172, value(1, 3, 2))
        assertEquals(2, value(-1, 4, -2))
    }

    @Test
    fun voyageShadersAreCompleteGlslEs300Programs() {
        frags.forEach { (name, src) ->
            val body = code(src)
            assertTrue("$name must start with the ES 3.00 version line", src.startsWith("#version 300 es"))
            assertEquals("$name has unbalanced braces", body.count { it == '{' }, body.count { it == '}' })
            assertEquals("$name has unbalanced parentheses", body.count { it == '(' }, body.count { it == ')' })
            assertEquals("$name must define main once", 1, Regex("""\bvoid\s+main\s*\(""").findAll(body).count())
            assertTrue("$name must finish through finalizeColor", body.contains("fragColor = vec4(finalizeColor("))
            assertTrue("$name must sample the uploaded 3D lattice", body.contains("textureLod(uVoyageNoise,"))
            assertFalse("$name uses the reserved word 'flat'", Regex("""\bflat\b""").containsMatchIn(body))
            assertFalse("$name contains a stray template marker", body.contains('$'))
        }
    }
}
