package com.aether.livewall.ui.components

import android.content.Context
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ScaleMode
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.render.EglRenderThread
import com.aether.livewall.render.LivePreview
import com.aether.livewall.render.ThumbnailRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible

/** What a finger that moves over the live picture does. */
enum class LiveDrag { NONE, PARALLAX, MOVE }

private class Still(val config: WallpaperConfig, val picture: ImageBitmap)

private class LiveStage(first: WallpaperConfig) {
    var thread: EglRenderThread? = null
    var attached = false
    var drawn = first

    /** Goes up whenever the surface was lost. */
    var losses by mutableIntStateOf(0)

    /** The wallpaper whose frames are on screen, or null while there is nothing to see yet. */
    var shown by mutableStateOf<WallpaperConfig?>(null)
    var still by mutableStateOf<Still?>(null)
    val stillAlpha = Animatable(1f)
}

private data class LiveSettings(
    val running: Boolean,
    val paused: Boolean,
    val targetFps: Int,
    val thermalLimit: Int,
    val shaderScale: Float
) {
    fun applyTo(thread: EglRenderThread) {
        thread.setPausedForPowerSave(paused)
        thread.updateThermalCapFps(thermalLimit)
        thread.updateTargetFps(targetFps)
        thread.updateShaderScale(shaderScale)
        thread.setVisible(running)
    }
}

private fun sameScene(a: WallpaperConfig?, b: WallpaperConfig): Boolean =
    a != null && a.kind == b.kind && a.shaderKind == b.shaderKind && a.mediaPath == b.mediaPath

/**
 * The live wallpaper behind the app. There is only one: gallery and editor both look through to it, so moving
 * between them never interrupts the picture.
 *
 * It has a layer of its own below the app's window. Its frames redraw no controls, and controls that move on
 * top of it cost it nothing. Another wallpaper fades in as a still at once and comes alive when its first
 * frame is ready.
 *
 * [config], [ripples] and [drag] are asked when needed, so the caller need not recompose when they change.
 */
@Composable
fun LiveWallpaperSurface(
    config: () -> WallpaperConfig,
    visible: Boolean,
    paused: Boolean,
    targetFps: Int,
    shaderScale: Float,
    thermalLimit: Int,
    ripples: () -> Boolean,
    drag: () -> LiveDrag,
    onMove: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val stage = remember { LiveStage(config()) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = visible && lifecycle.isAtLeast(Lifecycle.State.RESUMED)

    val currentConfig by rememberUpdatedState(config)
    val currentVisible by rememberUpdatedState(visible)
    val currentRipples by rememberUpdatedState(ripples)
    val currentDrag by rememberUpdatedState(drag)
    val currentOnMove by rememberUpdatedState(onMove)

    val settings = LiveSettings(running, paused, targetFps, thermalLimit, shaderScale)
    val currentSettings by rememberUpdatedState(settings)
    SideEffect { stage.thread?.let(settings::applyTo) }

    LaunchedEffect(stage) {
        snapshotFlow { currentConfig() to stage.losses }.collectLatest { (next, _) ->
            if (stage.shown != null && !sameScene(stage.drawn, next)) {
                // Without a picture at hand the old scene simply stays until the new one is ready.
                loadStill(context, next)?.let {
                    stage.still = it
                    stage.stillAlpha.animateTo(1f, tween(140, easing = LinearEasing))
                }
            }
            stage.drawn = next
            stage.thread?.updateConfig(next)
            if (stage.shown == null) {
                loadStill(context, next)?.let {
                    stage.still = it
                    stage.stillAlpha.snapTo(1f)
                }
            }
            if (stage.still != null) {
                snapshotFlow { stage.shown }.first { sameScene(it, next) }
                delay(34) // the frame still has to get from the queue to the screen
                stage.stillAlpha.animateTo(0f, tween(420))
                stage.still = null
            }
        }
    }

    DisposableEffect(stage) {
        onDispose { LivePreview.release(stage) }
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                SurfaceView(viewContext).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = Unit

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                            val warm = stage.thread
                            if (stage.attached && warm != null && warm.usable) {
                                warm.updateSize(w, h)
                                return
                            }
                            val thread = LivePreview.acquire(
                                stage, viewContext, stage.drawn, currentSettings.targetFps, currentSettings.shaderScale
                            )
                            stage.thread = thread
                            stage.attached = true
                            thread.onNewScene = { drawn -> post { if (stage.attached) stage.shown = drawn } }
                            thread.updateConfig(stage.drawn)
                            currentSettings.applyTo(thread)
                            thread.attach(holder.surface, w, h)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            stage.attached = false
                            stage.shown = null
                            stage.thread = null
                            LivePreview.release(stage)
                            stage.losses++
                        }
                    })
                    var lastX = 0f
                    var lastY = 0f
                    var lastRipple = 0L
                    var parallax = 0.5f
                    fun ripple(event: MotionEvent, strength: Float) {
                        if (!currentRipples()) return
                        stage.thread?.addRipple(event.x, event.y, strength)
                        lastRipple = event.eventTime
                    }
                    setOnTouchListener { _, event ->
                        if (!currentVisible) return@setOnTouchListener false
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> ripple(event, 1f)
                            MotionEvent.ACTION_MOVE -> {
                                val dx = event.x - lastX
                                val dy = event.y - lastY
                                when (currentDrag()) {
                                    LiveDrag.MOVE -> {
                                        val unit = minOf(width, height).coerceAtLeast(1)
                                        currentOnMove(dx / unit, -dy / unit)
                                    }
                                    LiveDrag.PARALLAX -> {
                                        parallax = (parallax - dx / width.coerceAtLeast(1) * 0.9f).coerceIn(0f, 1f)
                                        stage.thread?.setSwipeOffset(parallax)
                                    }
                                    LiveDrag.NONE -> Unit
                                }
                                if (event.eventTime - lastRipple > 170L) ripple(event, 0.55f)
                            }
                            else -> return@setOnTouchListener false
                        }
                        lastX = event.x
                        lastY = event.y
                        true
                    }
                }
            }
        )
        stage.still?.let { still ->
            Image(
                bitmap = still.picture,
                contentDescription = null,
                contentScale = if (still.config.kind == WallpaperKind.SHADER ||
                    still.config.scaleMode == ScaleMode.FILL
                ) ContentScale.Crop else ContentScale.Fit,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = stage.stillAlpha.value }
            )
        }
    }
}

private suspend fun loadStill(context: Context, config: WallpaperConfig): Still? {
    val picture = ThumbnailRenderer.getCached(config)
        ?: runInterruptible(thumbnailLoads) { ThumbnailRenderer.loadStored(context, config) }
        ?: return null
    return Still(config, picture.asImageBitmap())
}

// Enough to keep up with a fast fling without taking the processor away from it.
private val thumbnailLoads = Dispatchers.IO.limitedParallelism(3)

// Cards are less tall than the picture. This shows a little more of what is above the middle.
private val cardCrop = BiasAlignment(0f, -0.13f)

/** The still of a wallpaper, cropped for a card. */
@Composable
fun WallpaperThumbImage(config: WallpaperConfig, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = remember(config) { ThumbnailRenderer.cacheKey(config) }
    var picture by remember(key) { mutableStateOf(ThumbnailRenderer.getCached(config)?.asImageBitmap()) }

    val loaded = picture
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = config.title,
            alignment = if (config.kind == WallpaperKind.SHADER) cardCrop else Alignment.Center,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        LaunchedEffect(key) {
            picture = runInterruptible(thumbnailLoads) { ThumbnailRenderer.load(context, config) }?.asImageBitmap()
        }
        val palette = remember(config.paletteId) { PalettePreset.byId(config.paletteId) }
        Box(
            modifier.background(
                Brush.linearGradient(
                    listOf(
                        Color(palette.backgroundHex),
                        Color(palette.secondaryHex).copy(alpha = 0.45f),
                        Color(palette.primaryHex).copy(alpha = 0.25f)
                    )
                )
            )
        )
    }
}
