package com.aether.livewall.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.aether.livewall.ui.theme.AetherMotion
import kotlinx.coroutines.launch

/** Corner radius of a pill, whatever its height. */
internal val Pill = 99.dp

/**
 * Fill and rim of a rounded surface, drawn in one go. Both are asked for while drawing: when an accent colour
 * they use changes, only this surface is drawn again.
 */
internal fun Modifier.glass(
    radius: Dp,
    rimWidth: Dp = 1.dp,
    rim: (CacheDrawScope.() -> Brush)? = null,
    fill: CacheDrawScope.() -> Brush
): Modifier = drawWithCache {
    val corner = minOf(radius.toPx(), size.minDimension / 2f)
    val line = rimWidth.toPx()
    val fillBrush = fill()
    val rimBrush = rim?.invoke(this)
    val stroke = Stroke(line)
    onDrawWithContent {
        drawRoundRect(fillBrush, cornerRadius = CornerRadius(corner))
        drawContent()
        if (rimBrush != null) {
            drawRoundRect(
                rimBrush,
                topLeft = Offset(line / 2f, line / 2f),
                size = Size(size.width - line, size.height - line),
                cornerRadius = CornerRadius((corner - line / 2f).coerceAtLeast(0f)),
                style = stroke
            )
        }
    }
}

/** [glass] in plain colours. */
internal fun Modifier.glass(radius: Dp, fill: Color, rim: Color? = null, rimWidth: Dp = 1.dp): Modifier =
    glass(radius, rimWidth, if (rim == null) null else ({ SolidColor(rim) })) { SolidColor(fill) }

/** [glass] whose fill and rim follow one colour that may change. */
internal fun Modifier.tintedGlass(
    radius: Dp,
    fillAlpha: Float,
    rimAlpha: Float,
    tint: ColorProducer
): Modifier = glass(radius, rim = { SolidColor(tint().copy(alpha = rimAlpha)) }) {
    SolidColor(tint().copy(alpha = fillAlpha))
}

/** Text whose colour may change without composing or measuring it again. */
@Composable
internal fun TintedText(
    text: String,
    color: ColorProducer,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    tabular: Boolean = false,
    maxLines: Int = 1
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = LocalTextStyle.current.merge(
            TextStyle(
                fontSize = fontSize,
                fontWeight = fontWeight,
                letterSpacing = letterSpacing,
                fontFeatureSettings = if (tabular) "tnum" else null
            )
        ),
        overflow = TextOverflow.Ellipsis,
        softWrap = maxLines > 1,
        maxLines = maxLines,
        color = color
    )
}

/**
 * Tactile press: the element gives way a little under the finger, springs back and ticks softly.
 */
fun Modifier.tactilePress(
    enabled: Boolean = true,
    pressedScale: Float = 0.962f,
    haptic: Boolean = true,
    onClick: () -> Unit
): Modifier = clickable(
    interactionSource = null,
    indication = TactilePress(pressedScale, haptic),
    enabled = enabled,
    onClick = onClick
)

private data class TactilePress(val pressedScale: Float, val haptic: Boolean) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        TactilePressNode(interactionSource, pressedScale, haptic)
}

private class TactilePressNode(
    private val source: InteractionSource,
    private val pressedScale: Float,
    private val haptic: Boolean
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val scale = Animatable(1f)

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> moveTo(pressedScale)
                    is PressInteraction.Cancel -> moveTo(1f)
                    is PressInteraction.Release -> {
                        if (haptic) currentValueOf(LocalHapticFeedback)
                            .performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        moveTo(1f)
                    }
                }
            }
        }
    }

    private fun moveTo(target: Float) {
        coroutineScope.launch { scale.animateTo(target, AetherMotion.tactilePress()) }
    }

    override fun ContentDrawScope.draw() {
        val now = scale.value
        if (now == 1f) drawContent() else scale(now) { this@draw.drawContent() }
    }
}
