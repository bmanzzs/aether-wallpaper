package com.aether.livewall

import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.render.ThumbnailRenderer
import com.aether.livewall.render.VoyageNoise
import com.aether.livewall.render.sceneSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks the programs of all scenes for what has gone wrong on some phone or emulator before. */
class SceneShadersTest {

    private val sources = ShaderKind.entries.associateWith(::sceneSource)

    /** Every program by name: the scenes themselves and what they bring along. */
    private val programs = buildMap {
        sources.forEach { (kind, source) ->
            put(kind.id, source.frag)
            put("${kind.id} vertex", source.vert)
            source.map?.let { put("${kind.id} map", it.frag) }
            source.soft?.let { put("${kind.id} soft layer", it.frag) }
        }
    }

    // Words GLSL ES 3.00 and 3.10 reserve that read like natural variable names.
    private val reserved = setOf(
        "flat", "smooth", "active", "common", "filter", "input", "output", "sample", "resource",
        "partition", "half", "fixed", "cast", "shared", "patch", "buffer"
    )

    private fun code(src: String): String = src.lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun everyProgramIsCompleteGlslEs300() {
        programs.forEach { (name, src) ->
            val body = code(src)
            assertTrue("$name must start with the ES 3.00 version line", src.startsWith("#version 300 es"))
            assertEquals("$name has unbalanced braces", body.count { it == '{' }, body.count { it == '}' })
            assertEquals("$name has unbalanced parentheses", body.count { it == '(' }, body.count { it == ')' })
            assertEquals("$name must define main once", 1, Regex("""\bvoid\s+main\s*\(""").findAll(body).count())
            assertFalse("$name contains a stray template marker", body.contains('$'))
            assertTrue("$name must be plain ASCII", src.all { it.code < 128 })
        }
        sources.forEach { (kind, source) ->
            val body = code(source.frag)
            assertTrue("${kind.id} must finish through finalizeColor", body.contains("finalizeColor("))
            assertTrue("${kind.id} must answer touches", body.contains("applyTouchRipples(") || body.contains("touchRipple"))
        }
    }

    @Test
    fun programsAvoidWhatPhonesDisagreeOn() {
        val declaration = Regex("""\b(?:float|int|bool|uint|[iu]?vec[234]|mat[234])\s+([A-Za-z_]\w*)""")
        val edges = Regex("""smoothstep\(\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*,""")
        val wholeOutput = Regex("""\bout\s+(?:vec[234]|mat[234])\s+(v\w+)\s*;""")
        val problems = mutableListOf<String>()
        programs.forEach { (name, src) ->
            val body = code(src)
            // pow() of a negative base is undefined: some drivers square it, others return NaN (black).
            if (Regex("""pow\([^;]*, 2\.0\)""").containsMatchIn(body)) problems += "$name squares with pow()"
            // Older SwiftShader builds drop every pixel that hits a continue inside a marching loop.
            listOf("continue", "discard", "fwidth").forEach { word ->
                if (Regex("""\b$word\b""").containsMatchIn(body)) problems += "$name uses $word"
            }
            // With the edges the wrong way round every GPU may answer something else.
            edges.findAll(body).filter { it.groupValues[1].toFloat() >= it.groupValues[2].toFloat() }
                .forEach { problems += "$name has reversed edges: ${it.value}" }
            // NVIDIA cannot link a loop over the columns of an output that one of the passes does not read.
            wholeOutput.findAll(body).map { it.groupValues[1] }
                .filter { Regex("""\b$it\[[a-z]\w*]\s*=[^=]""").containsMatchIn(body) }
                .forEach { problems += "$name writes $it one column at a time" }
            (declaration.findAll(body).map { it.groupValues[1] }.toSet() intersect reserved)
                .forEach { problems += "$name declares the reserved word $it" }
        }
        assertTrue(problems.joinToString("\n", prefix = "\n"), problems.isEmpty())
    }

    @Test
    fun scenesReadExactlyWhatTheyAreGiven() {
        sources.forEach { (kind, source) ->
            val all = listOfNotNull(source.frag, source.soft?.frag, source.vert).joinToString("\n") { code(it) }
            assertEquals("${kind.id} and uBake", source.map != null, Regex("""uniform[\w ]* uBake;""").containsMatchIn(all))
            assertEquals("${kind.id} and uSoft", source.soft != null, Regex("""uniform[\w ]* uSoft;""").containsMatchIn(code(source.frag)))
        }
    }

    @Test
    fun mapsAreCheapToKeep() {
        sources.forEach { (kind, source) ->
            val map = source.map ?: return@forEach
            listOf(map.width, map.height).forEach { side ->
                assertTrue("${kind.id} map must tile and mip: $side", side >= 16 && side and (side - 1) == 0)
            }
            assertTrue("${kind.id} map is too large", map.width * map.height <= 1024 * 1024)
        }
    }

    @Test
    fun everyBuiltInComesWithItsStill() {
        BuiltInWallpapers.ALL.forEach { preset ->
            val asset = ThumbnailRenderer.shippedAsset(preset)
            val file = File("src/main/assets/$asset")
            assertTrue("${preset.id} has no still at $file", asset != null && file.length() > 0L)
        }
        assertEquals(null, ThumbnailRenderer.shippedAsset(BuiltInWallpapers.ALL.first().copy(dim = 0.31f)))
    }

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
}
