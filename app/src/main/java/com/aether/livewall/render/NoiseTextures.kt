package com.aether.livewall.render

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

/**
 * The Voyage shaders' original value-noise lattice, cached once per process. Keep
 * coordinates -16..47 around the flight path and tile the lattice farther out.
 * Filtering an R8 texel costs much less than eight floating-point hashes per sample.
 */
internal object VoyageNoise {
    const val SIZE = 64

    private val lattice: ByteBuffer by lazy {
        val axis = FloatArray(SIZE) { i ->
            val p = (if (i < 48) i else i - SIZE) * 0.1031f
            p - floor(p)
        }
        val data = ByteBuffer.allocateDirect(SIZE * SIZE * SIZE)
        // Same hash31 as SpaceVoyageShaders, in GL's X-fastest upload order.
        for (z in axis) for (y in axis) for (x in axis) {
            val d = x * (z + 31.32f) + y * (y + 31.32f) + z * (x + 31.32f)
            val h = ((x + d) + (y + d)) * (z + d)
            data.put(((h - floor(h)) * 255f + 0.5f).toInt().toByte())
        }
        data.flip()
        data.asReadOnlyBuffer()
    }

    // Wallpaper, gallery and thumbnail renderers may upload concurrently.
    fun pixels(): ByteBuffer = lattice.duplicate().order(ByteOrder.nativeOrder())
}

/**
 * Four random bytes for every cell of a 256 x 256 tile, read as uNoiseTile. The first is the hash21 of the
 * shared shader header, so scenes drawn from it keep their familiar patterns.
 */
internal object NoiseTile {
    const val SIZE = 256

    private val tile: ByteBuffer by lazy {
        val data = ByteBuffer.allocateDirect(SIZE * SIZE * 4)
        for (y in 0 until SIZE) {
            val fy = fract(y * 456.21f)
            for (x in 0 until SIZE) {
                val fx = fract(x * 123.34f)
                val d = fx * (fx + 45.32f) + fy * (fy + 45.32f)
                data.put((fract((fx + d) * (fy + d)) * 255f + 0.5f).toInt().coerceAtMost(255).toByte())
                val index = (y * SIZE + x) * 4
                for (channel in 1..3) data.put((mix(index + channel) ushr 8).toByte())
            }
        }
        data.flip()
        data.asReadOnlyBuffer()
    }

    private fun fract(v: Float) = v - floor(v)

    private fun mix(seed: Int): Int {
        var h = (seed xor (seed ushr 16)) * 0x45d9f3b
        h = (h xor (h ushr 16)) * 0x45d9f3b
        return h xor (h ushr 16)
    }

    fun pixels(): ByteBuffer = tile.duplicate().order(ByteOrder.nativeOrder())
}
