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
