package com.aether.livewall.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.ui.theme.LocalAetherAccent
import kotlinx.coroutines.launch

/** How far there is still to scroll, in pixels. */
private fun ScrollableState.hiddenBefore(): Float =
    if (!canScrollBackward) 0f else scrollIndicatorState?.scrollOffset?.toFloat() ?: Float.MAX_VALUE

private fun ScrollableState.hiddenAfter(): Float {
    if (!canScrollForward) return 0f
    val bar = scrollIndicatorState ?: return Float.MAX_VALUE
    return (bar.contentSize - bar.viewportSize - bar.scrollOffset).toFloat().coerceAtLeast(1f)
}

/** Lets a scrolling area fade out at every edge that has more behind it. Belongs before the scroll modifier. */
fun Modifier.scrollFade(state: ScrollableState, orientation: Orientation, length: Dp = 26.dp): Modifier =
    graphicsLayer {
        // Only a layer of its own can be made transparent. Not needed when everything fits.
        compositingStrategy = if (state.canScrollForward || state.canScrollBackward) {
            CompositingStrategy.Offscreen
        } else CompositingStrategy.Auto
    }.drawWithContent {
        drawContent()
        val fade = length.toPx()
        val vertical = orientation == Orientation.Vertical
        val extent = if (vertical) size.height else size.width
        fun edge(from: Float, to: Float, hidden: Float) {
            if (hidden <= 0f) return
            val colors = listOf(Color.Black.copy(alpha = 1f - (hidden / fade).coerceAtMost(1f)), Color.Black)
            val start = minOf(from, to)
            if (vertical) drawRect(
                Brush.verticalGradient(colors, from, to), Offset(0f, start), Size(size.width, fade),
                blendMode = BlendMode.DstIn
            ) else drawRect(
                Brush.horizontalGradient(colors, from, to), Offset(start, 0f), Size(fade, size.height),
                blendMode = BlendMode.DstIn
            )
        }
        edge(0f, fade, state.hiddenBefore())
        edge(extent, extent - fade, state.hiddenAfter())
    }

/** A slim bar at the right edge that shows how much there is and where in it one is. It never hides. */
fun Modifier.scrollBar(state: ScrollableState, top: Dp = 0.dp, bottom: Dp = 0.dp): Modifier = drawWithContent {
    drawContent()
    val bar = state.scrollIndicatorState ?: return@drawWithContent
    if (bar.contentSize <= bar.viewportSize || bar.viewportSize <= 0) return@drawWithContent
    val width = 3.dp.toPx()
    val track = size.height - top.toPx() - bottom.toPx()
    val thumb = (track * bar.viewportSize / bar.contentSize).coerceIn(minOf(28.dp.toPx(), track), track)
    val part = (bar.scrollOffset.toFloat() / (bar.contentSize - bar.viewportSize)).coerceIn(0f, 1f)
    val x = size.width - width
    val corner = CornerRadius(width / 2f)
    drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(x, top.toPx()), Size(width, track), corner)
    drawRoundRect(
        Color.White.copy(alpha = 0.46f), Offset(x, top.toPx() + (track - thumb) * part), Size(width, thumb), corner
    )
}

/**
 * Says in words and with a nodding arrow that there is more to see, and scrolls on when tapped. It leaves at the
 * end of the list, or with [onlyAtStart] as soon as somebody has found out how to scroll.
 */
@Composable
fun BoxScope.MoreHint(
    state: ScrollableState,
    orientation: Orientation,
    modifier: Modifier = Modifier,
    label: String? = null,
    onlyAtStart: Boolean = false
) {
    val accent = LocalAetherAccent.current
    val scope = rememberCoroutineScope()
    val vertical = orientation == Orientation.Vertical
    var found by remember { mutableStateOf(false) }
    if (onlyAtStart && !found) {
        LaunchedEffect(state) {
            snapshotFlow { state.isScrollInProgress && state.canScrollBackward }
                .collect { if (it) found = true }
        }
    }
    val wanted by remember(state) {
        derivedStateOf { state.canScrollForward && !(onlyAtStart && found) }
    }
    val shown = animateFloatAsState(if (wanted) 1f else 0f, tween(220), label = "moreHint")
    val present by remember { derivedStateOf { shown.value > 0f } }
    if (!present && !wanted) return

    // Three nods are enough to be noticed. After that nothing moves.
    val nod = remember { Animatable(0f) }
    val onScreen = LocalOnScreen.current
    LaunchedEffect(onScreen) {
        if (onScreen) repeat(3) {
            nod.animateTo(1f, tween(420, delayMillis = 260, easing = FastOutSlowInEasing))
            nod.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
        }
    }
    val padding = if (label != null) Modifier.padding(start = 12.dp, end = 10.dp, top = 5.dp, bottom = 5.dp)
    else Modifier.padding(6.dp)
    Box(
        modifier = modifier
            .align(if (vertical) Alignment.BottomCenter else Alignment.CenterEnd)
            .graphicsLayer { alpha = shown.value }
            .semantics { if (label == null) contentDescription = "Show more" }
            .tactilePress(pressedScale = 0.93f) {
                scope.launch {
                    val page = state.scrollIndicatorState?.viewportSize ?: 600
                    state.animateScrollBy(page * 0.75f, tween(420, easing = FastOutSlowInEasing))
                }
            }
            .glass(Pill, rim = {
                SolidColor(accent.primary.copy(alpha = 0.55f))
            }) { SolidColor(Color(0xF2101730)) }
            .then(padding)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (label != null) TintedText(
                text = label,
                color = { accent.primary },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.sp
            )
            AetherIcon(
                kind = AetherIconKind.CHEVRON,
                tint = { accent.primary },
                size = 12.dp,
                modifier = Modifier.graphicsLayer {
                    if (!vertical) rotationZ = -90f
                    val way = (nod.value * 3f - 1f) * density
                    if (vertical) translationY = way else translationX = way
                }
            )
        }
    }
}
