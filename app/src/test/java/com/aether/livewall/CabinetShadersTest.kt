package com.aether.livewall

import com.aether.livewall.render.AtelierShaders
import com.aether.livewall.render.CabinetShaders
import com.aether.livewall.render.SpaceMasterShaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CabinetShadersTest {

    private val frags = mapOf(
        "bottled_tide" to CabinetShaders.BOTTLED_TIDE_FRAG,
        "captive_storm" to CabinetShaders.CAPTIVE_STORM_FRAG,
        "midnight_tourbillon" to CabinetShaders.MIDNIGHT_TOURBILLON_FRAG,
        "bismuth_bloom" to CabinetShaders.BISMUTH_BLOOM_FRAG,
        "lodestone_spire" to CabinetShaders.LODESTONE_SPIRE_FRAG
    )

    // Words GLSL ES 3.00 and 3.10 reserve that read like natural variable names.
    private val reserved = listOf(
        "flat", "smooth", "active", "common", "filter", "input", "output", "sample", "resource",
        "partition", "half", "fixed", "cast", "shared", "patch", "buffer"
    )

    private fun code(src: String): String = src.lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun cabinetShadersAreCompleteGlslEs300Programs() {
        frags.forEach { (name, src) ->
            val body = code(src)
            assertTrue("$name must start with the ES 3.00 version line", src.startsWith("#version 300 es"))
            assertEquals("$name has unbalanced braces", body.count { it == '{' }, body.count { it == '}' })
            assertEquals("$name has unbalanced parentheses", body.count { it == '(' }, body.count { it == ')' })
            assertEquals("$name must define main once", 1, Regex("""\bvoid\s+main\s*\(""").findAll(body).count())
            assertTrue("$name must finish through finalizeColor", body.contains("fragColor = vec4(finalizeColor("))
            assertTrue("$name must answer touches", body.contains("applyTouchRipples("))
            assertFalse("$name contains a stray template marker", body.contains('$'))
        }
    }

    @Test
    fun shadersNeverSquareWithPow() {
        // pow() of a negative base is undefined: some drivers square it, others return NaN (black).
        val all = frags + mapOf(
            "carina_cliffs" to SpaceMasterShaders.CARINA_CLIFFS_FRAG,
            "kepler_dawn" to SpaceMasterShaders.KEPLER_DAWN_FRAG
        )
        all.forEach { (name, src) ->
            assertFalse("$name squares with pow()", Regex("""pow\([^;]*, 2\.0\)""").containsMatchIn(code(src)))
        }
    }

    @Test
    fun marchingLoopsNeverContinue() {
        // Older SwiftShader builds drop every pixel that hits a continue inside a marching loop.
        (frags + ("brass_choir" to AtelierShaders.BRASS_CHOIR_FRAG)).forEach { (name, src) ->
            val scene = code(src).substringAfter("vec3 finalizeColor(")
            assertFalse("$name uses continue", Regex("""\bcontinue\b""").containsMatchIn(scene))
        }
    }

    @Test
    fun cabinetShadersAvoidReservedIdentifiers() {
        val declaration = Regex("""\b(?:float|int|bool|vec[234]|mat[234])\s+([A-Za-z_]\w*)""")
        frags.forEach { (name, src) ->
            val names = declaration.findAll(code(src)).map { it.groupValues[1] }.toSet()
            assertEquals("$name declares reserved words", emptySet<String>(), names intersect reserved.toSet())
        }
    }
}
