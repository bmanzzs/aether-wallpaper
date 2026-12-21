package com.aether.livewall

import com.aether.livewall.render.SpaceVoyageShaders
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
    fun voyageShadersAreCompleteGlslEs300Programs() {
        frags.forEach { (name, src) ->
            val body = code(src)
            assertTrue("$name must start with the ES 3.00 version line", src.startsWith("#version 300 es"))
            assertEquals("$name has unbalanced braces", body.count { it == '{' }, body.count { it == '}' })
            assertEquals("$name has unbalanced parentheses", body.count { it == '(' }, body.count { it == ')' })
            assertEquals("$name must define main once", 1, Regex("""\bvoid\s+main\s*\(""").findAll(body).count())
            assertTrue("$name must finish through finalizeColor", body.contains("fragColor = vec4(finalizeColor("))
            assertFalse("$name uses the reserved word 'flat'", Regex("""\bflat\b""").containsMatchIn(body))
            assertFalse("$name contains a stray template marker", body.contains('$'))
        }
    }
}
