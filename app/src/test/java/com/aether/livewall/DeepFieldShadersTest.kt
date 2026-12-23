package com.aether.livewall

import com.aether.livewall.model.ShaderKind
import com.aether.livewall.render.DeepFieldShaders
import com.aether.livewall.render.SceneMaps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepFieldShadersTest {

    private val scenes = mapOf(
        ShaderKind.ROCHE_LIMIT to DeepFieldShaders.ROCHE_LIMIT_FRAG,
        ShaderKind.ROSEN_BRIDGE to DeepFieldShaders.ROSEN_BRIDGE_FRAG,
        ShaderKind.JOVIAN_EYE to DeepFieldShaders.JOVIAN_EYE_FRAG,
        ShaderKind.CORONAL_RAIN to DeepFieldShaders.CORONAL_RAIN_FRAG,
        ShaderKind.VELA_BEACON to DeepFieldShaders.VELA_BEACON_FRAG,
        ShaderKind.KEPLER_DAWN to DeepFieldShaders.KEPLER_DAWN_FRAG
    )
    private val maps = ShaderKind.entries.mapNotNull { kind -> SceneMaps.forScene(kind)?.let { kind to it } }.toMap()
    private val everything = scenes.mapKeys { it.key.id } + maps.map { "${it.key.id} map" to it.value.frag }

    // Words GLSL ES 3.00 and 3.10 reserve that read like natural variable names.
    private val reserved = setOf(
        "flat", "smooth", "active", "common", "filter", "input", "output", "sample", "resource",
        "partition", "half", "fixed", "cast", "shared", "patch", "buffer"
    )

    private fun code(src: String): String = src.lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun everyShaderIsACompleteGlslEs300Program() {
        everything.forEach { (name, src) ->
            val body = code(src)
            assertTrue("$name must start with the ES 3.00 version line", src.startsWith("#version 300 es"))
            assertEquals("$name has unbalanced braces", body.count { it == '{' }, body.count { it == '}' })
            assertEquals("$name has unbalanced parentheses", body.count { it == '(' }, body.count { it == ')' })
            assertEquals("$name must define main once", 1, Regex("""\bvoid\s+main\s*\(""").findAll(body).count())
            assertFalse("$name contains a stray template marker", body.contains('$'))
            assertTrue("$name must be plain ASCII", src.all { it.code < 128 })
        }
        scenes.forEach { (kind, src) ->
            assertTrue("${kind.id} must finish through finalizeColor", code(src).contains("fragColor = vec4(finalizeColor("))
            assertTrue("${kind.id} must answer touches", code(src).contains("applyTouchRipples("))
        }
    }

    @Test
    fun scenesThatReadAMapHaveOneAndItIsCheapToKeep() {
        scenes.forEach { (kind, src) ->
            assertEquals("${kind.id} reads uBake", maps.containsKey(kind), code(src).contains("uniform highp sampler2D uBake;"))
        }
        assertTrue("only Deep Field scenes own maps", scenes.keys.containsAll(maps.keys))
        maps.forEach { (kind, map) ->
            assertNotNull(map)
            listOf(map.width, map.height).forEach { side ->
                assertTrue("${kind.id} map must tile and mip: $side", side >= 16 && side and (side - 1) == 0)
            }
            assertTrue("${kind.id} map is too large", map.width * map.height <= 1024 * 1024)
        }
    }

    @Test
    fun shadersAvoidWhatPhonesDisagreeOn() {
        val declaration = Regex("""\b(?:float|int|bool|uint|[iu]?vec[234]|mat[234])\s+([A-Za-z_]\w*)""")
        everything.forEach { (name, src) ->
            val body = code(src)
            // pow() of a negative base is undefined: some drivers square it, others return NaN (black).
            assertFalse("$name squares with pow()", Regex("""pow\([^;]*, 2\.0\)""").containsMatchIn(body))
            // Older SwiftShader builds drop every pixel that hits a continue inside a marching loop.
            val scene = body.substringAfter("vec3 finalizeColor(")
            listOf("continue", "discard", "fwidth").forEach { word ->
                assertFalse("$name uses $word", Regex("""\b$word\b""").containsMatchIn(scene))
            }
            val names = declaration.findAll(body).map { it.groupValues[1] }.toSet()
            assertEquals("$name declares reserved words", emptySet<String>(), names intersect reserved)
        }
    }
}
