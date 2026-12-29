package com.aether.livewall.render

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.aether.livewall.model.WallpaperConfig
import java.io.File

/** Where compiled shaders are kept. Android empties the folder whenever the app or the system is updated. */
internal fun shaderCacheDir(context: Context) = File(context.codeCacheDir, "shaders")

/**
 * The live picture inside the app. Gallery and editor take turns with a single render thread, so whatever one
 * of them has shown before appears on the other at once. Main thread only.
 */
internal object LivePreview {
    private const val KEEP_WARM_MS = 20_000L

    private val main = Handler(Looper.getMainLooper())
    private var thread: EglRenderThread? = null
    private var owner: Any? = null
    private val retire = Runnable {
        if (owner == null) {
            thread?.release()
            thread = null
        }
    }

    /** Hands the render thread to [newOwner], still without a window. */
    fun acquire(newOwner: Any, context: Context, config: WallpaperConfig, fps: Int, shaderScale: Float): EglRenderThread {
        main.removeCallbacks(retire)
        owner = newOwner
        thread?.takeIf { it.usable }?.let { warm ->
            warm.detach()
            return warm
        }
        return EglRenderThread("AetherPreviewGL", shaderCacheDir(context), config, fps, shaderScale).also {
            thread = it
            it.start()
        }
    }

    /** Does nothing if somebody else has taken over meanwhile. */
    fun release(oldOwner: Any) {
        if (owner !== oldOwner) return
        owner = null
        thread?.onNewScene = null
        thread?.detach()
        main.postDelayed(retire, KEEP_WARM_MS)
    }
}
