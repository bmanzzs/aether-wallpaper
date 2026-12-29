package com.aether.livewall.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.ui.theme.AetherAccent
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent
import kotlin.math.abs

/**
 * Spatial Optical Glass card with vertical refractive depth, a specular catch-light along the top
 * and a subtle glow in the colours of the selected wallpaper.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    elevated: Boolean = false,
    tint: ColorProducer? = null,
    rim: (CacheDrawScope.() -> Brush)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val accent = LocalAetherAccent.current
    Box(
        modifier = modifier.drawWithCache {
            val glow = tint?.invoke() ?: accent.primary
            val corner = CornerRadius(cornerRadius.toPx())
            val base = Brush.verticalGradient(
                if (elevated) listOf(Color(0xF013192D), Color(0xF20A0D19))
                else listOf(Color(0xD40D1222), Color(0xD9070A14))
            )
            val cornerGlow = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = if (elevated) 0.12f else 0.07f), Color.Transparent),
                center = Offset(size.width * 0.18f, 0f),
                radius = (size.width * 0.85f).coerceAtLeast(120f)
            )
            val sheen = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.22f to Color.White.copy(alpha = if (elevated) 0.32f else 0.20f),
                0.50f to Color.White.copy(alpha = if (elevated) 0.44f else 0.26f),
                0.78f to Color.White.copy(alpha = if (elevated) 0.24f else 0.14f),
                1f to Color.Transparent
            )
            val rimBrush = rim?.invoke(this) ?: Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (elevated) 0.30f else 0.20f),
                    glow.copy(alpha = if (elevated) 0.22f else 0.12f),
                    Color.White.copy(alpha = 0.05f),
                    accent.secondary.copy(alpha = if (elevated) 0.20f else 0.10f)
                )
            )
            val line = 1.dp.toPx()
            val stroke = Stroke(line)
            onDrawWithContent {
                drawRoundRect(base, cornerRadius = corner)
                drawRoundRect(cornerGlow, cornerRadius = corner)
                // The rounded corners end where the highlight has faded out.
                drawRect(sheen, topLeft = Offset(corner.x * 0.5f, 0f), size = Size(size.width - corner.x, 1.35.dp.toPx()))
                drawContent()
                drawRoundRect(
                    rimBrush,
                    topLeft = Offset(line / 2f, line / 2f),
                    size = Size(size.width - line, size.height - line),
                    cornerRadius = CornerRadius(corner.x - line / 2f),
                    style = stroke
                )
            }
        },
        content = content
    )
}

/**
 * Static edge highlights keep the glass treatment without driving idle UI frames.
 */
@Composable
fun GlowingPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: AetherIconKind? = null
) {
    val accent = LocalAetherAccent.current
    Box(
        modifier = modifier
            .height(52.dp)
            .tactilePress(onClick = onClick)
            .glass(
                radius = 19.dp,
                rim = { Brush.linearGradient(listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.18f))) }
            ) {
                Brush.linearGradient(
                    listOf(
                        lerp(accent.primary, Color.White, 0.14f),
                        lerp(accent.primary, accent.secondary, 0.52f),
                        lerp(accent.secondary, accent.highlight, 0.22f)
                    )
                )
            }
            .glass(radius = 19.dp) {
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.36f), 0.38f to Color.Transparent)
            },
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
 * The capsule behind the selected one of [count] equally wide items. [position] is the index it is at,
 * fractions included.
 */
private fun Modifier.selectionCapsule(
    count: Int,
    position: () -> Float,
    radius: Dp,
    accent: AetherAccent,
    beacon: Boolean = false
): Modifier = drawWithCache {
    val item = Size(size.width / count.coerceAtLeast(1), size.height)
    val end = Offset(item.width, item.height)
    val line = 1.dp.toPx()
    val corner = minOf(radius.toPx(), item.minDimension / 2f)
    val fill = Brush.linearGradient(
        listOf(accent.primary.copy(alpha = 0.27f), accent.secondary.copy(alpha = 0.25f)), Offset.Zero, end
    )
    val rim = Brush.linearGradient(
        if (beacon) listOf(
            Color.White.copy(alpha = 0.36f), accent.primary.copy(alpha = 0.38f), Color.White.copy(alpha = 0.10f)
        ) else listOf(Color.White.copy(alpha = 0.40f), accent.primary.copy(alpha = 0.55f)),
        Offset.Zero, end
    )
    val stroke = Stroke(line)
    val light = Size(20.dp.toPx(), 2.5.dp.toPx())
    onDrawBehind {
        val at = position().coerceIn(0f, count - 1f)
        translate(left = item.width * (if (layoutDirection == LayoutDirection.Rtl) count - 1f - at else at)) {
            drawRoundRect(fill, size = item, cornerRadius = CornerRadius(corner))
            drawRoundRect(
                rim,
                topLeft = Offset(line / 2f, line / 2f),
                size = Size(item.width - line, item.height - line),
                cornerRadius = CornerRadius(corner - line / 2f),
                style = stroke
            )
            if (beacon) drawRoundRect(
                accent.primary,
                topLeft = Offset((item.width - light.width) / 2f, item.height - 3.dp.toPx() - light.height),
                size = light,
                cornerRadius = CornerRadius(light.height / 2f)
            )
        }
    }
}

/**
 * Reusable liquid-sliding segmented glass pill control.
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
    val position = animateFloatAsState(
        targetValue = items.indexOf(selectedItem).coerceAtLeast(0).toFloat(),
        animationSpec = AetherMotion.spatialSnap(),
        label = "segment"
    )
    Row(
        modifier = modifier
            .height(height)
            .glass(cornerRadius, fill = Color(0xB8090D1A), rim = Color.White.copy(alpha = 0.13f))
            .padding(3.dp)
            .selectionCapsule(items.size, { position.value }, (cornerRadius - 4.dp).coerceAtLeast(12.dp), accent)
    ) {
        items.forEach { item ->
            Segment(
                title = label(item),
                note = sublabel?.invoke(item),
                selected = item == selectedItem,
                onSelect = { onSelect(item) }
            )
        }
    }
}

@Composable
private fun RowScope.Segment(title: String, note: String?, selected: Boolean, onSelect: () -> Unit) {
    val accent = LocalAetherAccent.current
    val haptics = LocalHapticFeedback.current
    val on = animateFloatAsState(if (selected) 1f else 0f, label = "segmentText")
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(selected = selected, interactionSource = null, indication = null, role = Role.RadioButton) {
                if (!selected) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect()
                }
            }
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TintedText(
            text = title,
            color = { lerp(AetherColors.TextSecondary, Color.White, on.value) },
            fontSize = if (note != null) 13.sp else 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        if (note != null) {
            Spacer(Modifier.height(1.dp))
            TintedText(
                text = note,
                color = { lerp(AetherColors.TextTertiary, accent.primary, on.value) },
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Precision Glass Telemetry Slider with glowing filled rail, center detent marker,
 * luminous expanding orb thumb, and tabular numeric readout.
 *
 * Asks for its [value] itself, so dragging it redraws this slider and nothing around it.
 */
@Composable
fun PrecisionGlassSlider(
    label: String,
    value: () -> Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    centerDetent: Float? = null
) {
    val accent = LocalAetherAccent.current
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    val span = (range.endInclusive - range.start).coerceAtLeast(0.0001f)
    var dragging by remember { mutableStateOf(false) }
    val thumbScale = animateFloatAsState(
        targetValue = if (dragging) 1.24f else 1f,
        animationSpec = AetherMotion.tactilePress(),
        label = "sliderThumbScale"
    )

    fun moveTo(fraction: Float) {
        val raw = range.start + fraction.coerceIn(0f, 1f) * span
        currentOnChange(if (centerDetent != null && abs(raw - centerDetent) < span * 0.028f) centerDetent else raw)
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
            SliderReadout(value, format)
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(currentValue().coerceIn(range.start, range.endInclusive), range)
                    setProgress {
                        currentOnChange(it.coerceIn(range.start, range.endInclusive))
                        true
                    }
                }
                .pointerInput(range, centerDetent) {
                    detectTapGestures { moveTo(it.x / size.width) }
                }
                .pointerInput(range, centerDetent) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            moveTo(it.x / size.width)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            moveTo(change.position.x / size.width)
                        }
                    )
                }
        ) {
            val cy = size.height / 2f
            val pad = 10.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val trackH = 5.dp.toPx()
            val thumbX = pad + usableW * ((currentValue() - range.start) / span).coerceIn(0f, 1f)
            val primary = accent.primary

            // Frosted dark groove
            drawRoundRect(
                color = Color.White.copy(alpha = 0.13f),
                topLeft = Offset(pad, cy - trackH / 2f),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH, trackH)
            )

            // Optional precision center detent notch
            if (centerDetent != null) {
                val dx = pad + usableW * ((centerDetent - range.start) / span).coerceIn(0f, 1f)
                drawLine(
                    color = Color.White.copy(alpha = 0.42f),
                    start = Offset(dx, cy - 6.dp.toPx()),
                    end = Offset(dx, cy + 6.dp.toPx()),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Luminous active gradient bar
            if (thumbX - pad > 1f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(accent.secondary, primary),
                        startX = pad,
                        endX = thumbX.coerceAtLeast(pad + 2f)
                    ),
                    topLeft = Offset(pad, cy - trackH / 2f),
                    size = Size(thumbX - pad, trackH),
                    cornerRadius = CornerRadius(trackH, trackH)
                )
            }

            // Soft aura, then the crisp crystal orb
            val orbR = 7.5.dp.toPx() * thumbScale.value
            val center = Offset(thumbX, cy)
            drawCircle(primary.copy(alpha = if (dragging) 0.42f else 0.24f), orbR * 1.75f, center)
            drawCircle(Color.White, orbR, center)
            drawCircle(primary, orbR * 0.42f, center)
        }
    }
}

@Composable
private fun SliderReadout(value: () -> Float, format: (Float) -> String) {
    val accent = LocalAetherAccent.current
    val currentValue by rememberUpdatedState(value)
    val currentFormat by rememberUpdatedState(format)
    val text by remember { derivedStateOf { currentFormat(currentValue()) } }
    TintedText(
        text = text,
        color = { accent.primary },
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        tabular = true,
        modifier = Modifier
            .tintedGlass(8.dp, fillAlpha = 0.12f, rimAlpha = 0.30f) { accent.primary }
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

enum class MainTab(val label: String, val icon: AetherIconKind) {
    GALLERY("Wallpapers", AetherIconKind.SPARKLES),
    CREATE("Create", AetherIconKind.PLUS),
    SETUP("Setup", AetherIconKind.SHIELD)
}

/**
 * Spatial Floating Glass Dock with adaptive-accent liquid spring indicator,
 * specular crystal catch-light, icon lift physics, and setup indicator.
 */
@Composable
fun FloatingBottomBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    setupNeedsAttention: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = LocalAetherAccent.current
    val position = animateFloatAsState(
        targetValue = selectedTab.ordinal.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "navIndicator"
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(DockShade)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .glass(
                    radius = 32.dp,
                    rim = {
                        Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.28f),
                                accent.primary.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.08f),
                                accent.secondary.copy(alpha = 0.28f)
                            )
                        )
                    }
                ) { Brush.verticalGradient(listOf(Color(0xEE101628), Color(0xF4080B15))) }
                .topSheen(inset = 16.dp)
                .padding(5.dp)
                .selectionCapsule(MainTab.entries.size, { position.value }, 27.dp, accent, beacon = true)
        ) {
            MainTab.entries.forEach { tab ->
                DockItem(
                    tab = tab,
                    active = tab == selectedTab,
                    attention = tab == MainTab.SETUP && setupNeedsAttention,
                    onSelect = { onSelect(tab) }
                )
            }
        }
    }
}

private val DockShade = Brush.verticalGradient(listOf(Color.Transparent, Color(0xBA04050B), Color(0xF504050B)))

private fun Modifier.topSheen(inset: Dp): Modifier = drawWithCache {
    val sheen = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.2f to Color.White.copy(alpha = 0.34f),
        0.5f to Color.White.copy(alpha = 0.52f),
        0.8f to Color.White.copy(alpha = 0.28f),
        1f to Color.Transparent
    )
    onDrawBehind {
        drawRect(sheen, Offset(inset.toPx(), 0f), Size(size.width - 2f * inset.toPx(), 1.3.dp.toPx()))
    }
}

@Composable
private fun RowScope.DockItem(tab: MainTab, active: Boolean, attention: Boolean, onSelect: () -> Unit) {
    val accent = LocalAetherAccent.current
    val haptics = LocalHapticFeedback.current
    val on = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = AetherMotion.spatialSnap(),
        label = "dockItem"
    )
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(selected = active, interactionSource = null, indication = null, role = Role.Tab) {
                if (!active) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect()
                }
            }
            .graphicsLayer { translationY = -1.5.dp.toPx() * on.value },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                val scale = lerp(0.96f, 1.09f, on.value)
                scaleX = scale
                scaleY = scale
            }
        ) {
            AetherIcon(
                kind = tab.icon,
                tint = { lerp(AetherColors.TextSecondary, accent.primary, on.value.coerceIn(0f, 1f)) },
                size = 20.dp
            )
            if (attention) {
                Canvas(Modifier.size(8.dp).align(Alignment.TopEnd).graphicsLayer {
                    translationX = 4.dp.toPx()
                    translationY = -2.dp.toPx()
                }) {
                    drawCircle(Color(0xFF0A0E1B))
                    drawCircle(AetherColors.Amber, radius = size.minDimension / 2f - 1.dp.toPx())
                }
            }
        }
        TintedText(
            text = tab.label,
            color = { lerp(AetherColors.TextSecondary, Color.White, on.value.coerceIn(0f, 1f)) },
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            letterSpacing = if (active) 0.1.sp else 0.sp
        )
    }
}

@Composable
fun GlassSettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    val accent = LocalAetherAccent.current
    val haptics = LocalHapticFeedback.current
    val on = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 500f),
        label = "toggle"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .toggleable(value = checked, role = Role.Switch) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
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
        Canvas(Modifier.width(46.dp).height(27.dp)) {
            val mix = on.value.coerceIn(0f, 1f)
            val line = 1.dp.toPx()
            drawRoundRect(
                lerp(Color.White.copy(alpha = 0.13f), accent.primary.copy(alpha = 0.88f), mix),
                cornerRadius = CornerRadius(size.height / 2f)
            )
            drawRoundRect(
                Color.White.copy(alpha = lerp(0.18f, 0.45f, mix)),
                topLeft = Offset(line / 2f, line / 2f),
                size = Size(size.width - line, size.height - line),
                cornerRadius = CornerRadius((size.height - line) / 2f),
                style = Stroke(line)
            )
            drawCircle(
                lerp(Color(0xFFEAF0FB), Color(0xFF040914), mix),
                radius = 10.5.dp.toPx(),
                center = Offset(lerp(13.5.dp.toPx(), 31.5.dp.toPx(), on.value), size.height / 2f)
            )
        }
    }
}

@Composable
fun StatusBadge(text: String, toneColor: Color, modifier: Modifier = Modifier, glow: Boolean = false) =
    StatusBadge(text, ColorProducer { toneColor }, modifier, glow)

@Composable
fun StatusBadge(text: String, tone: ColorProducer, modifier: Modifier = Modifier, glow: Boolean = false) {
    Row(
        modifier = modifier
            .glass(Pill, rim = { SolidColor(tone().copy(alpha = 0.52f)) }) {
                val base = Color(0xB2060914)
                Brush.horizontalGradient(
                    listOf(
                        tone().copy(alpha = 0.18f).compositeOver(base),
                        tone().copy(alpha = 0.08f).compositeOver(base)
                    )
                )
            }
            .padding(horizontal = 10.dp, vertical = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(Modifier.size(if (glow) 11.dp else 6.dp)) {
            if (glow) drawCircle(tone().copy(alpha = 0.26f))
            drawCircle(tone(), radius = 3.dp.toPx())
        }
        TintedText(
            text = text,
            color = tone,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.25.sp
        )
    }
}

/** The three colours of a palette as small dots. */
@Composable
internal fun PaletteDots(palette: PalettePreset, dot: Dp, gap: Dp) {
    Canvas(Modifier.width(dot * 3 + gap * 2).height(dot)) {
        val r = size.height / 2f
        val step = size.height + gap.toPx()
        drawCircle(Color(palette.primaryHex), r, Offset(r, r))
        drawCircle(Color(palette.secondaryHex), r, Offset(r + step, r))
        drawCircle(Color(palette.accentHex), r, Offset(r + 2f * step, r))
    }
}

enum class AetherIconKind {
    SPARKLES, PLUS, SHIELD, CHECK, BACK, SLIDERS, VIDEO, PHOTO,
    BATTERY, GEAR, PHONE, EYE, TRASH, COPY, RESET, ARROW_RIGHT, BOLT, EDIT, DOWNLOAD,
    GRID, MOVE, CHEVRON
}

@Composable
fun AetherIcon(
    kind: AetherIconKind,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) = AetherIcon(kind, ColorProducer { tint }, size, modifier)

@Composable
fun AetherIcon(
    kind: AetherIconKind,
    tint: ColorProducer,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val tint = tint()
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

            // Points down
            AetherIconKind.CHEVRON -> {
                val path = Path().apply {
                    moveTo(w * 0.20f, h * 0.36f)
                    lineTo(w * 0.50f, h * 0.66f)
                    lineTo(w * 0.80f, h * 0.36f)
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
