package com.aether.livewall.ui.components

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.Build
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.render.EglRenderThread
import com.aether.livewall.render.ThumbnailRenderer
import com.aether.livewall.ui.theme.AetherColors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
            // Stop asynchronously without blocking the main thread.
            // Keep renderThread referenced until onSurfaceTextureDestroyed hands off SurfaceTexture release.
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
                        // If the GL thread already finished before this callback ran, let Android release it now.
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
                                // Invert Y so dragging up moves shader elements up cleanly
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
                // Built-in scenes frame their subjects high. Keep them in view in short cards.
                alignment = if (config.kind == WallpaperKind.SHADER) BiasAlignment(0f, -0.32f) else Alignment.Center,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    elevated: Boolean = false,
    borderBrush: Brush = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.20f),
            Color.White.copy(alpha = 0.06f),
            AetherColors.Cyan.copy(alpha = 0.14f)
        )
    ),
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (elevated) AetherColors.GlassElevated else AetherColors.Glass
            )
            .border(BorderStroke(1.dp, borderBrush), shape),
        content = content
    )
}

@Composable
fun GlowingPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: AetherIconKind? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        AetherColors.Cyan,
                        Color(0xFF7B9CFF),
                        AetherColors.Violet
                    )
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0.15f))
                ),
                shape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 20.dp)
        ) {
            if (icon != null) {
                AetherIcon(kind = icon, tint = Color(0xFF060914), size = 18.dp)
            }
            Text(
                text = text,
                color = Color(0xFF060914),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = 0.1.sp
            )
        }
    }
}

enum class MainTab(val label: String, val icon: AetherIconKind) {
    GALLERY("Wallpapers", AetherIconKind.SPARKLES),
    CREATE("Create", AetherIconKind.PLUS),
    SETUP("Setup", AetherIconKind.SHIELD)
}

@Composable
fun FloatingBottomBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    setupNeedsAttention: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xBD05060C), Color(0xF005060C))
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val barShape = RoundedCornerShape(28.dp)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(barShape)
                .background(Color(0xEB0C101E))
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.06f),
                            AetherColors.Cyan.copy(alpha = 0.20f)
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
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "navIndicator"
            )

            // Sliding glowing pill indicator
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(23.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                AetherColors.Cyan.copy(alpha = 0.24f),
                                AetherColors.Violet.copy(alpha = 0.26f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.16f),
                        RoundedCornerShape(23.dp)
                    )
            )

            Row(modifier = Modifier.fillMaxSize()) {
                MainTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    val tint by animateColorAsState(
                        targetValue = if (active) AetherColors.Cyan else AetherColors.TextSecondary,
                        label = "navTint"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(tab) },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box {
                                AetherIcon(kind = tab.icon, tint = tint, size = 20.dp)
                                if (tab == MainTab.SETUP && setupNeedsAttention) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .align(Alignment.TopEnd)
                                            .offset(x = 3.dp, y = (-2).dp)
                                            .clip(CircleShape)
                                            .background(AetherColors.Amber)
                                    )
                                }
                            }
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) AetherColors.TextPrimary else AetherColors.TextSecondary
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = AetherColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = AetherColors.TextSecondary, fontSize = 12.sp)
            }
        }
        val trackColor by animateColorAsState(
            targetValue = if (checked) AetherColors.Cyan.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
            label = "toggleTrack"
        )
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 20.dp else 2.dp,
            animationSpec = spring(stiffness = Spring.StiffnessMedium),
            label = "toggleThumb"
        )
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(26.dp)
                .clip(CircleShape)
                .background(trackColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (checked) Color(0xFF041016) else Color(0xFFE7ECF5))
            )
        }
    }
}

@Composable
fun StatusBadge(
    text: String,
    toneColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color(0x99060914),
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, toneColor.copy(alpha = 0.50f))
    ) {
        Row(
            modifier = Modifier
                .background(toneColor.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(toneColor)
            )
            Text(
                text = text,
                color = toneColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

enum class AetherIconKind {
    SPARKLES, PLUS, SHIELD, CHECK, BACK, SLIDERS, VIDEO, PHOTO,
    BATTERY, GEAR, PHONE, EYE, TRASH, COPY, RESET, ARROW_RIGHT, BOLT, EDIT, DOWNLOAD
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
        }
    }
}
