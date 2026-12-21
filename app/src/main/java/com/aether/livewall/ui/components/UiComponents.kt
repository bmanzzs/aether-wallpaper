package com.aether.livewall.ui.components

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.Build
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.render.EglRenderThread
import com.aether.livewall.render.ThumbnailRenderer
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tactile 2028 spring press-compression modifier with subtle haptic feedback.
 */
fun Modifier.tactilePress(
    enabled: Boolean = true,
    pressedScale: Float = 0.962f,
    haptic: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = AetherMotion.tactilePress(),
        label = "tactileScale"
    )
    val haptics = LocalHapticFeedback.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled
        ) {
            if (haptic) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}

@Composable
fun LiveWallpaperSurface(
    config: WallpaperConfig,
    modifier: Modifier = Modifier,
    targetFps: Int = 60,
    shaderScale: Float = 0.75f,
    interactiveRipples: Boolean = true,
    swipeOffset: Float = 0.5f,
    onDragSwipeDelta: ((Float) -> Unit)? = null,
    onDragMoveDelta: ((Float, Float) -> Unit)? = null
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var renderThread by remember { mutableStateOf<EglRenderThread?>(null) }

    LaunchedEffect(config) {
        renderThread?.updateConfig(config)
    }
    LaunchedEffect(targetFps) {
        renderThread?.updateTargetFps(targetFps)
    }
    LaunchedEffect(shaderScale) {
        renderThread?.updateShaderScale(shaderScale)
    }
    LaunchedEffect(swipeOffset) {
        renderThread?.setSwipeOffset(swipeOffset)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> renderThread?.setVisible(true)
                Lifecycle.Event.ON_PAUSE -> renderThread?.setVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            renderThread?.requestStop()
        }
    }

    var latestConfig by remember { mutableStateOf(config) }
    var latestFps by remember { mutableStateOf(targetFps) }
    var latestScale by remember { mutableStateOf(shaderScale) }
    var latestRipples by remember { mutableStateOf(interactiveRipples) }
    var latestSwipe by remember { mutableStateOf(swipeOffset) }
    var latestMoveDelta by remember { mutableStateOf(onDragMoveDelta) }
    var latestSwipeDelta by remember { mutableStateOf(onDragSwipeDelta) }
    latestConfig = config
    latestFps = targetFps
    latestScale = shaderScale
    latestRipples = interactiveRipples
    latestSwipe = swipeOffset
    latestMoveDelta = onDragMoveDelta
    latestSwipeDelta = onDragSwipeDelta

    AndroidView(
        modifier = modifier,
        factory = { context ->
            var lastMoveRipple = 0L
            var lastX = 0f
            var lastY = 0f
            TextureView(context).apply {
                isOpaque = true
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var activeThread: EglRenderThread? = null
                    private var stoppedFlag: AtomicBoolean? = null
                    private var releaseTextureInCallback: AtomicBoolean? = null

                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        val windowSurface = Surface(surface)
                        val stopped = AtomicBoolean(false)
                        val releaseTex = AtomicBoolean(false)
                        val displayHz = if (Build.VERSION.SDK_INT >= 30) {
                            runCatching { context.display?.refreshRate }.getOrNull()
                        } else null
                        val thread = EglRenderThread(
                            windowSurface = windowSurface,
                            initialWidth = width,
                            initialHeight = height,
                            initialConfig = latestConfig,
                            initialFps = latestFps,
                            initialShaderScale = latestScale,
                            displayRefreshHz = displayHz?.takeIf { it >= 24f } ?: 60f,
                            frameRateSurface = windowSurface,
                            nameTag = "AetherPreviewGL",
                            onStopped = {
                                runCatching { windowSurface.release() }
                                stopped.set(true)
                                if (releaseTex.get()) {
                                    runCatching { surface.release() }
                                }
                            }
                        )
                        activeThread = thread
                        stoppedFlag = stopped
                        releaseTextureInCallback = releaseTex
                        thread.setSwipeOffset(latestSwipe)
                        thread.start()
                        renderThread = thread
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture,
                        width: Int,
                        height: Int
                    ) {
                        activeThread?.updateSize(width, height)
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        val t = activeThread
                        val stopped = stoppedFlag
                        val releaseTex = releaseTextureInCallback
                        activeThread = null
                        stoppedFlag = null
                        releaseTextureInCallback = null
                        renderThread = null
                        if (t == null || stopped == null || releaseTex == null) return true
                        releaseTex.set(true)
                        t.requestStop()
                        return if (stopped.get()) {
                            releaseTex.set(false)
                            true
                        } else {
                            false
                        }
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }

                setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastX = event.x
                            lastY = event.y
                            if (latestMoveDelta == null && latestRipples && latestConfig.touchRipples) {
                                renderThread?.addRipple(event.x, event.y, 1.0f)
                                lastMoveRipple = event.eventTime
                            }
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val minDim = minOf(width, height).coerceAtLeast(1).toFloat()
                            val rawDx = event.x - lastX
                            val rawDy = event.y - lastY
                            lastX = event.x
                            lastY = event.y
                            val moveCb = latestMoveDelta
                            if (moveCb != null) {
                                moveCb(rawDx / minDim, -rawDy / minDim)
                            } else {
                                val swipeCb = latestSwipeDelta
                                if (swipeCb != null) {
                                    swipeCb(rawDx / width.coerceAtLeast(1))
                                }
                                if (latestRipples && latestConfig.touchRipples &&
                                    event.eventTime - lastMoveRipple > 170L
                                ) {
                                    renderThread?.addRipple(event.x, event.y, 0.55f)
                                    lastMoveRipple = event.eventTime
                                }
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
        }
    )
}

@Composable
fun WallpaperThumbImage(
    config: WallpaperConfig,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = PalettePreset.byId(config.paletteId)
    val key = ThumbnailRenderer.cacheKey(config)
    var bitmap by remember(key) { mutableStateOf<Bitmap?>(ThumbnailRenderer.getCached(config)) }

    LaunchedEffect(key) {
        if (bitmap == null) {
            val rendered = withContext(Dispatchers.IO) {
                ThumbnailRenderer.loadOrRender(context, config)
            }
            bitmap = rendered
        }
    }

    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(
                    Color(palette.backgroundHex),
                    Color(palette.secondaryHex).copy(alpha = 0.45f),
                    Color(palette.primaryHex).copy(alpha = 0.25f)
                )
            )
        )
    ) {
        val current = bitmap
        if (current != null && !current.isRecycled) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = config.title,
                alignment = if (config.kind == WallpaperKind.SHADER) BiasAlignment(0f, -0.32f) else Alignment.Center,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 2028 Spatial Optical Glass card with vertical refractive depth, top specular catch-light
 * rim, and subtle adaptive ambient edge glow harmonized to the selected wallpaper.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    elevated: Boolean = false,
    accentTint: Color? = null,
    borderBrush: Brush? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val accent = LocalAetherAccent.current
    val effectiveTint = accentTint ?: accent.primary
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = borderBrush ?: Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (elevated) 0.30f else 0.20f),
            effectiveTint.copy(alpha = if (elevated) 0.22f else 0.12f),
            Color.White.copy(alpha = 0.05f),
            accent.secondary.copy(alpha = if (elevated) 0.20f else 0.10f)
        )
    )
    val surfaceTop = if (elevated) Color(0xF013192D) else Color(0xD40D1222)
    val surfaceBot = if (elevated) Color(0xF20A0D19) else Color(0xD9070A14)

    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val baseGrad = Brush.verticalGradient(listOf(surfaceTop, surfaceBot))
                val cornerGlow = Brush.radialGradient(
                    colors = listOf(
                        effectiveTint.copy(alpha = if (elevated) 0.12f else 0.07f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.18f, 0f),
                    radius = (size.width * 0.85f).coerceAtLeast(120f)
                )
                val topSheen = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.22f to Color.White.copy(alpha = if (elevated) 0.32f else 0.20f),
                    0.50f to Color.White.copy(alpha = if (elevated) 0.44f else 0.26f),
                    0.78f to Color.White.copy(alpha = if (elevated) 0.24f else 0.14f),
                    1f to Color.Transparent
                )
                onDrawBehind {
                    drawRect(baseGrad)
                    drawRect(cornerGlow)
                    drawRect(topSheen, topLeft = Offset.Zero, size = Size(size.width, 1.35.dp.toPx()))
                }
            }
            .border(BorderStroke(1.dp, rimBrush), shape),
        content = content
    )
}

/**
 * Living iridescent 2028 primary CTA button with adaptive palette morphing,
 * subtle animated optical sheen sweep, and spring press physics.
 */
@Composable
fun GlowingPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: AetherIconKind? = null
) {
    val accent = LocalAetherAccent.current
    val shape = RoundedCornerShape(19.dp)
    val shimmerAnim = rememberInfiniteTransition(label = "btnSheen")
    val sheenProgress by shimmerAnim.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sheenPos"
    )

    val startCol = lerp(accent.primary, Color.White, 0.14f)
    val midCol = lerp(accent.primary, accent.secondary, 0.52f)
    val endCol = lerp(accent.secondary, accent.highlight, 0.22f)

    Box(
        modifier = modifier
            .height(52.dp)
            .tactilePress(onClick = onClick)
            .clip(shape)
            .drawWithCache {
                val baseBrush = Brush.linearGradient(
                    colors = listOf(startCol, midCol, endCol),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
                val topHighlight = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.36f),
                    0.38f to Color.Transparent
                )
                onDrawBehind {
                    drawRect(baseBrush)
                    drawRect(topHighlight)
                    val sx = size.width * sheenProgress
                    val sheen = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.30f),
                            Color.Transparent
                        ),
                        start = Offset(sx - size.width * 0.28f, 0f),
                        end = Offset(sx + size.width * 0.28f, size.height)
                    )
                    drawRect(sheen)
                }
            }
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.18f))
                ),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 20.dp)
        ) {
            if (icon != null) {
                AetherIcon(kind = icon, tint = Color(0xFF040710), size = 18.dp)
            }
            Text(
                text = text,
                color = Color(0xFF040710),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = (-0.1).sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * Reusable 2028 liquid-sliding segmented glass pill control.
 */
@Composable
fun <T> SegmentedGlassBar(
    items: List<T>,
    selectedItem: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    sublabel: ((T) -> String)? = null,
    height: Dp = if (sublabel != null) 58.dp else 38.dp,
    cornerRadius: Dp = if (sublabel != null) 18.dp else 99.dp
) {
    val accent = LocalAetherAccent.current
    val haptics = LocalHapticFeedback.current
    val selectedIndex = items.indexOf(selectedItem).coerceAtLeast(0)
    val outerShape = RoundedCornerShape(cornerRadius)
    val innerRadius = (cornerRadius - 4.dp).coerceAtLeast(12.dp)
    val innerShape = RoundedCornerShape(innerRadius)

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(outerShape)
            .background(Color(0xB8090D1A))
            .border(1.dp, Color.White.copy(alpha = 0.13f), outerShape)
            .padding(3.dp)
    ) {
        val segWidth = maxWidth / items.size.coerceAtLeast(1)
        val indicatorOffset by animateDpAsState(
            targetValue = segWidth * selectedIndex,
            animationSpec = AetherMotion.spatialSnap(),
            label = "segOffset"
        )

        // Liquid glowing glass selection capsule
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segWidth)
                .fillMaxHeight()
                .clip(innerShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent.primary.copy(alpha = 0.28f),
                            accent.secondary.copy(alpha = 0.24f)
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.40f),
                            accent.primary.copy(alpha = 0.55f)
                        )
                    ),
                    innerShape
                )
        )

        Row(modifier = Modifier.fillMaxSize()) {
            items.forEach { item ->
                val selected = item == selectedItem
                val titleColor by animateColorAsState(
                    targetValue = if (selected) Color.White else AetherColors.TextSecondary,
                    label = "segTitle"
                )
                val noteColor by animateColorAsState(
                    targetValue = if (selected) accent.primary else AetherColors.TextTertiary,
                    label = "segNote"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!selected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(item)
                            }
                        }
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label(item),
                        color = titleColor,
                        fontSize = if (sublabel != null) 13.sp else 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (sublabel != null) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = sublabel(item),
                            color = noteColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2028 Precision Glass Telemetry Slider with glowing filled rail, center detent marker,
 * luminous expanding orb thumb, and tabular numeric readout.
 */
@Composable
fun PrecisionGlassSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    centerDetent: Float? = null
) {
    val accent = LocalAetherAccent.current
    var trackWidthPx by remember { mutableStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    val clamped = value.coerceIn(range.start, range.endInclusive)
    val span = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
    val frac = ((clamped - range.start) / span).coerceIn(0f, 1f)
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.24f else 1f,
        animationSpec = AetherMotion.tactilePress(),
        label = "sliderThumbScale"
    )

    fun updateFromX(x: Float) {
        val rawFrac = (x / trackWidthPx).coerceIn(0f, 1f)
        var mapped = range.start + rawFrac * span
        if (centerDetent != null && kotlin.math.abs(mapped - centerDetent) < span * 0.028f) {
            mapped = centerDetent
        }
        onChange(mapped)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = AetherColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.primary.copy(alpha = 0.12f))
                    .border(1.dp, accent.primary.copy(alpha = 0.30f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = valueText,
                    color = accent.primary,
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1).toFloat() }
                .pointerInput(range, centerDetent) {
                    detectTapGestures { offset ->
                        updateFromX(offset.x)
                    }
                }
                .pointerInput(range, centerDetent) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            updateFromX(offset.x)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            updateFromX(change.position.x)
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                val pad = 10.dp.toPx()
                val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                val trackH = 5.dp.toPx()
                val thumbX = pad + usableW * frac

                // Frosted dark groove
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.13f),
                    topLeft = Offset(pad, cy - trackH / 2f),
                    size = Size(usableW, trackH),
                    cornerRadius = CornerRadius(trackH, trackH)
                )

                // Optional precision center detent notch
                if (centerDetent != null) {
                    val detentFrac = ((centerDetent - range.start) / span).coerceIn(0f, 1f)
                    val dx = pad + usableW * detentFrac
                    drawLine(
                        color = Color.White.copy(alpha = 0.42f),
                        start = Offset(dx, cy - 6.dp.toPx()),
                        end = Offset(dx, cy + 6.dp.toPx()),
                        strokeWidth = 1.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Luminous active gradient bar
                val fillW = (thumbX - pad).coerceAtLeast(0f)
                if (fillW > 1f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accent.secondary, accent.primary),
                            startX = pad,
                            endX = thumbX.coerceAtLeast(pad + 2f)
                        ),
                        topLeft = Offset(pad, cy - trackH / 2f),
                        size = Size(fillW, trackH),
                        cornerRadius = CornerRadius(trackH, trackH)
                    )
                }

                // Soft glowing outer aura around orb
                val orbR = 7.5.dp.toPx() * thumbScale
                drawCircle(
                    color = accent.primary.copy(alpha = if (dragging) 0.42f else 0.24f),
                    radius = orbR * 1.75f,
                    center = Offset(thumbX, cy)
                )
                // Crisp luminous crystal orb thumb
                drawCircle(
                    color = Color.White,
                    radius = orbR,
                    center = Offset(thumbX, cy)
                )
                drawCircle(
                    color = accent.primary,
                    radius = orbR * 0.42f,
                    center = Offset(thumbX, cy)
                )
            }
        }
    }
}

enum class MainTab(val label: String, val icon: AetherIconKind) {
    GALLERY("Wallpapers", AetherIconKind.SPARKLES),
    CREATE("Create", AetherIconKind.PLUS),
    SETUP("Setup", AetherIconKind.SHIELD)
}

/**
 * 2028 Spatial Floating Glass Dock with adaptive-accent liquid spring indicator,
 * specular crystal catch-light, icon lift physics, and subtle breathing setup beacon.
 */
@Composable
fun FloatingBottomBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    setupNeedsAttention: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = LocalAetherAccent.current
    val haptics = LocalHapticFeedback.current
    val pulseAnim = rememberInfiniteTransition(label = "setupBeacon")
    val beaconAlpha by pulseAnim.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "beaconPulse"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xBA04050B), Color(0xF504050B))
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val barShape = RoundedCornerShape(32.dp)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(barShape)
                .drawWithCache {
                    val dockFill = Brush.verticalGradient(
                        listOf(Color(0xEE101628), Color(0xF4080B15))
                    )
                    val topSpecular = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.2f to Color.White.copy(alpha = 0.34f),
                        0.5f to Color.White.copy(alpha = 0.52f),
                        0.8f to Color.White.copy(alpha = 0.28f),
                        1f to Color.Transparent
                    )
                    onDrawBehind {
                        drawRect(dockFill)
                        drawRect(topSpecular, Offset.Zero, Size(size.width, 1.3.dp.toPx()))
                    }
                }
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.28f),
                            accent.primary.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.08f),
                            accent.secondary.copy(alpha = 0.28f)
                        )
                    ),
                    barShape
                )
                .padding(5.dp)
        ) {
            val tabWidth = maxWidth / MainTab.entries.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedTab.ordinal,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = 380f
                ),
                label = "navIndicator"
            )

            // Liquid optical selection capsule with adaptive palette sheen
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(27.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                accent.primary.copy(alpha = 0.26f),
                                accent.secondary.copy(alpha = 0.26f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.36f),
                                accent.primary.copy(alpha = 0.38f),
                                Color.White.copy(alpha = 0.10f)
                            )
                        ),
                        RoundedCornerShape(27.dp)
                    )
            ) {
                // Luminous bottom micro-beacon bar centered inside active pill
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp)
                        .width(20.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(accent.primary)
                )
            }

            Row(modifier = Modifier.fillMaxSize()) {
                MainTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    val tint by animateColorAsState(
                        targetValue = if (active) accent.primary else AetherColors.TextSecondary,
                        label = "navTint"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (active) 1.09f else 0.96f,
                        animationSpec = AetherMotion.spatialSnap(),
                        label = "navScale"
                    )
                    val iconLift by animateDpAsState(
                        targetValue = if (active) (-1.5).dp else 0.dp,
                        animationSpec = AetherMotion.spatialSnap(),
                        label = "navLift"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!active) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(tab)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.offset(y = iconLift)
                        ) {
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                            ) {
                                AetherIcon(kind = tab.icon, tint = tint, size = 20.dp)
                                if (tab == MainTab.SETUP && setupNeedsAttention) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-2).dp)
                                            .clip(CircleShape)
                                            .background(AetherColors.Amber.copy(alpha = beaconAlpha))
                                            .border(1.dp, Color(0xFF0A0E1B), CircleShape)
                                    )
                                }
                            }
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                letterSpacing = if (active) 0.1.sp else 0.sp,
                                color = if (active) Color.White else AetherColors.TextSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassSettingToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAetherAccent.current
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
            .padding(vertical = 10.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = AetherColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = AetherColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        val trackColor by animateColorAsState(
            targetValue = if (checked) accent.primary.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.13f),
            label = "toggleTrack"
        )
        val borderColor by animateColorAsState(
            targetValue = if (checked) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.18f),
            label = "toggleBorder"
        )
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 21.dp else 3.dp,
            animationSpec = spring(dampingRatio = 0.70f, stiffness = 500f),
            label = "toggleThumb"
        )
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(27.dp)
                .clip(CircleShape)
                .background(trackColor)
                .border(1.dp, borderColor, CircleShape),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(21.dp)
                    .clip(CircleShape)
                    .background(if (checked) Color(0xFF040914) else Color(0xFFEAF0FB))
            )
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    toneColor: Color,
    modifier: Modifier = Modifier,
    pulsing: Boolean = false
) {
    val pulseAlpha = if (pulsing) {
        val anim = rememberInfiniteTransition(label = "badgePulse")
        anim.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotGlow"
        ).value
    } else 0f

    Surface(
        modifier = modifier,
        color = Color(0xB2060914),
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, toneColor.copy(alpha = 0.52f))
    ) {
        Row(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        listOf(toneColor.copy(alpha = 0.18f), toneColor.copy(alpha = 0.08f))
                    )
                )
                .padding(horizontal = 10.dp, vertical = 4.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (pulsing) {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(toneColor.copy(alpha = pulseAlpha * 0.45f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(toneColor)
                )
            }
            Text(
                text = text,
                color = toneColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.25.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

enum class AetherIconKind {
    SPARKLES, PLUS, SHIELD, CHECK, BACK, SLIDERS, VIDEO, PHOTO,
    BATTERY, GEAR, PHONE, EYE, TRASH, COPY, RESET, ARROW_RIGHT, BOLT, EDIT, DOWNLOAD,
    GRID, MOVE
}

@Composable
fun AetherIcon(
    kind: AetherIconKind,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.088f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val thin = Stroke(width = w * 0.072f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (kind) {
            AetherIconKind.SPARKLES -> {
                val star = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.59f, h * 0.41f)
                    lineTo(w * 0.88f, h * 0.50f)
                    lineTo(w * 0.59f, h * 0.59f)
                    lineTo(w * 0.50f, h * 0.88f)
                    lineTo(w * 0.41f, h * 0.59f)
                    lineTo(w * 0.12f, h * 0.50f)
                    lineTo(w * 0.41f, h * 0.41f)
                    close()
                }
                drawPath(star, color = tint, style = thin)
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.80f, h * 0.20f))
            }

            AetherIconKind.PLUS -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.5f, h * 0.8f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.8f, h * 0.5f), stroke.width, StrokeCap.Round)
            }

            AetherIconKind.SHIELD -> {
                val path = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.82f, h * 0.25f)
                    lineTo(w * 0.80f, h * 0.54f)
                    cubicTo(w * 0.77f, h * 0.72f, w * 0.65f, h * 0.83f, w * 0.50f, h * 0.90f)
                    cubicTo(w * 0.35f, h * 0.83f, w * 0.23f, h * 0.72f, w * 0.20f, h * 0.54f)
                    lineTo(w * 0.18f, h * 0.25f)
                    close()
                }
                drawPath(path, color = tint, style = thin)
                val check = Path().apply {
                    moveTo(w * 0.37f, h * 0.52f)
                    lineTo(w * 0.47f, h * 0.62f)
                    lineTo(w * 0.65f, h * 0.41f)
                }
                drawPath(check, color = tint, style = thin)
            }

            AetherIconKind.CHECK -> {
                val path = Path().apply {
                    moveTo(w * 0.18f, h * 0.52f)
                    lineTo(w * 0.40f, h * 0.74f)
                    lineTo(w * 0.82f, h * 0.28f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            AetherIconKind.BACK -> {
                val path = Path().apply {
                    moveTo(w * 0.60f, h * 0.22f)
                    lineTo(w * 0.32f, h * 0.50f)
                    lineTo(w * 0.60f, h * 0.78f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            AetherIconKind.ARROW_RIGHT -> {
                val path = Path().apply {
                    moveTo(w * 0.38f, h * 0.24f)
                    lineTo(w * 0.66f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.76f)
                }
                drawPath(path, color = tint, style = stroke)
            }

            AetherIconKind.SLIDERS -> {
                drawLine(tint, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.55f), Offset(w * 0.84f, h * 0.55f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.80f), Offset(w * 0.84f, h * 0.80f), thin.width, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.09f, center = Offset(w * 0.34f, h * 0.30f))
                drawCircle(tint, radius = w * 0.09f, center = Offset(w * 0.68f, h * 0.55f))
                drawCircle(tint, radius = w * 0.09f, center = Offset(w * 0.44f, h * 0.80f))
            }

            AetherIconKind.VIDEO -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.24f),
                    size = Size(w * 0.56f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = thin
                )
                val tri = Path().apply {
                    moveTo(w * 0.68f, h * 0.41f)
                    lineTo(w * 0.90f, h * 0.29f)
                    lineTo(w * 0.90f, h * 0.71f)
                    lineTo(w * 0.68f, h * 0.59f)
                    close()
                }
                drawPath(tri, color = tint, style = thin)
            }

            AetherIconKind.PHOTO -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.18f),
                    size = Size(w * 0.72f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = thin
                )
                drawCircle(tint, radius = w * 0.07f, center = Offset(w * 0.35f, h * 0.38f))
                val mtn = Path().apply {
                    moveTo(w * 0.20f, h * 0.74f)
                    lineTo(w * 0.44f, h * 0.50f)
                    lineTo(w * 0.60f, h * 0.65f)
                    lineTo(w * 0.70f, h * 0.56f)
                    lineTo(w * 0.82f, h * 0.74f)
                }
                drawPath(mtn, color = tint, style = thin)
            }

            AetherIconKind.BATTERY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.10f, h * 0.28f),
                    size = Size(w * 0.70f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.09f),
                    style = thin
                )
                drawLine(tint, Offset(w * 0.86f, h * 0.41f), Offset(w * 0.86f, h * 0.59f), stroke.width, StrokeCap.Round)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.21f, h * 0.39f),
                    size = Size(w * 0.38f, h * 0.22f),
                    cornerRadius = CornerRadius(w * 0.04f)
                )
            }

            AetherIconKind.GEAR -> {
                drawCircle(tint, radius = w * 0.24f, center = Offset(w * 0.5f, h * 0.5f), style = thin)
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.5f, h * 0.5f))
                for (i in 0 until 6) {
                    val ang = i * (Math.PI / 3.0)
                    val sx = (w * 0.5f + kotlin.math.cos(ang) * w * 0.29f).toFloat()
                    val sy = (h * 0.5f + kotlin.math.sin(ang) * h * 0.29f).toFloat()
                    val ex = (w * 0.5f + kotlin.math.cos(ang) * w * 0.40f).toFloat()
                    val ey = (h * 0.5f + kotlin.math.sin(ang) * h * 0.40f).toFloat()
                    drawLine(tint, Offset(sx, sy), Offset(ex, ey), stroke.width, StrokeCap.Round)
                }
            }

            AetherIconKind.PHONE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.26f, h * 0.10f),
                    size = Size(w * 0.48f, h * 0.80f),
                    cornerRadius = CornerRadius(w * 0.09f),
                    style = thin
                )
                drawLine(tint, Offset(w * 0.42f, h * 0.78f), Offset(w * 0.58f, h * 0.78f), thin.width, StrokeCap.Round)
            }

            AetherIconKind.EYE -> {
                val eye = Path().apply {
                    moveTo(w * 0.10f, h * 0.50f)
                    cubicTo(w * 0.28f, h * 0.22f, w * 0.72f, h * 0.22f, w * 0.90f, h * 0.50f)
                    cubicTo(w * 0.72f, h * 0.78f, w * 0.28f, h * 0.78f, w * 0.10f, h * 0.50f)
                    close()
                }
                drawPath(eye, color = tint, style = thin)
                drawCircle(tint, radius = w * 0.11f, center = Offset(w * 0.5f, h * 0.5f))
            }

            AetherIconKind.TRASH -> {
                drawLine(tint, Offset(w * 0.20f, h * 0.26f), Offset(w * 0.80f, h * 0.26f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), thin.width, StrokeCap.Round)
                val body = Path().apply {
                    moveTo(w * 0.27f, h * 0.28f)
                    lineTo(w * 0.32f, h * 0.84f)
                    lineTo(w * 0.68f, h * 0.84f)
                    lineTo(w * 0.73f, h * 0.28f)
                }
                drawPath(body, color = tint, style = thin)
            }

            AetherIconKind.COPY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.30f, h * 0.30f),
                    size = Size(w * 0.52f, h * 0.54f),
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = thin
                )
                val back = Path().apply {
                    moveTo(w * 0.68f, h * 0.20f)
                    lineTo(w * 0.22f, h * 0.20f)
                    lineTo(w * 0.22f, h * 0.68f)
                }
                drawPath(back, color = tint, style = thin)
            }

            AetherIconKind.RESET -> {
                val arc = Path().apply {
                    moveTo(w * 0.26f, h * 0.34f)
                    cubicTo(w * 0.38f, h * 0.14f, w * 0.74f, h * 0.16f, w * 0.80f, h * 0.46f)
                    cubicTo(w * 0.84f, h * 0.72f, w * 0.56f, h * 0.90f, w * 0.32f, h * 0.76f)
                }
                drawPath(arc, color = tint, style = thin)
                drawLine(tint, Offset(w * 0.22f, h * 0.18f), Offset(w * 0.25f, h * 0.38f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.42f, h * 0.36f), Offset(w * 0.25f, h * 0.38f), thin.width, StrokeCap.Round)
            }

            AetherIconKind.BOLT -> {
                val bolt = Path().apply {
                    moveTo(w * 0.56f, h * 0.12f)
                    lineTo(w * 0.24f, h * 0.54f)
                    lineTo(w * 0.49f, h * 0.54f)
                    lineTo(w * 0.42f, h * 0.88f)
                    lineTo(w * 0.76f, h * 0.44f)
                    lineTo(w * 0.51f, h * 0.44f)
                    close()
                }
                drawPath(bolt, color = tint, style = thin)
            }

            AetherIconKind.EDIT -> {
                val pen = Path().apply {
                    moveTo(w * 0.20f, h * 0.80f)
                    lineTo(w * 0.28f, h * 0.58f)
                    lineTo(w * 0.68f, h * 0.18f)
                    lineTo(w * 0.82f, h * 0.32f)
                    lineTo(w * 0.42f, h * 0.72f)
                    close()
                }
                drawPath(pen, color = tint, style = thin)
            }

            AetherIconKind.DOWNLOAD -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.64f), stroke.width, StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(w * 0.30f, h * 0.46f)
                    lineTo(w * 0.50f, h * 0.66f)
                    lineTo(w * 0.70f, h * 0.46f)
                }
                drawPath(arrow, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.20f, h * 0.82f), Offset(w * 0.80f, h * 0.82f), stroke.width, StrokeCap.Round)
            }

            AetherIconKind.GRID -> {
                val r = CornerRadius(w * 0.08f)
                val sq = Size(w * 0.31f, h * 0.31f)
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.14f), sq, r, style = thin)
                drawRoundRect(tint, Offset(w * 0.55f, h * 0.14f), sq, r, style = thin)
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.55f), sq, r, style = thin)
                drawRoundRect(tint, Offset(w * 0.55f, h * 0.55f), sq, r, style = thin)
            }

            AetherIconKind.MOVE -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.14f), Offset(w * 0.50f, h * 0.86f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.14f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.26f), Offset(w * 0.50f, h * 0.14f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.26f), Offset(w * 0.50f, h * 0.14f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.38f, h * 0.74f), Offset(w * 0.50f, h * 0.86f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.74f), Offset(w * 0.50f, h * 0.86f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.26f, h * 0.38f), Offset(w * 0.14f, h * 0.50f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.26f, h * 0.62f), Offset(w * 0.14f, h * 0.50f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.38f), Offset(w * 0.86f, h * 0.50f), thin.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.62f), Offset(w * 0.86f, h * 0.50f), thin.width, StrokeCap.Round)
            }
        }
    }
}
