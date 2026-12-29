package com.aether.livewall.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.aether.livewall.ui.theme.AetherMotion
import kotlinx.coroutines.launch

/**
 * Takes the element off the screen while [shown] is false. It is then neither drawn nor touchable, but stays
 * composed and measured and can come back within one frame. [look] styles it while it is on screen.
 */
fun Modifier.present(shown: State<Boolean>, look: GraphicsLayerScope.() -> Unit): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (shown.value) placeable.placeWithLayer(0, 0, layerBlock = look)
        }
    }

/** Whether the kept screen around this element is open. Hints that move wait for it. */
val LocalOnScreen = compositionLocalOf { true }

/** A screen on its way out must not react any more. */
private fun Modifier.ignoreTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/** Keeps touches from reaching what lies below an opaque screen. */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {}

/**
 * A screen that opens and closes often. It is composed when first [visible], or earlier with [prepare], and then
 * kept. [look] gets how far it is open, from 0 to 1.
 * With [startOpen] it does not fade in when the app starts.
 */
@Composable
fun KeptLayer(
    visible: Boolean,
    prepare: Boolean,
    modifier: Modifier = Modifier,
    startOpen: Boolean = false,
    look: GraphicsLayerScope.(Float) -> Unit,
    content: @Composable () -> Unit
) {
    var needed by remember { mutableStateOf(visible) }
    if (!needed && !visible && !prepare) return
    LaunchedEffect(Unit) { needed = true }

    val wanted by rememberUpdatedState(visible)
    val open = remember { Animatable(if (startOpen && visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible) open.animateTo(1f, AetherMotion.spatialGlide())
        else open.animateTo(0f, AetherMotion.spatialSnap())
    }
    val shown = remember { derivedStateOf { wanted || open.value > HIDDEN } }
    CompositionLocalProvider(LocalOnScreen provides visible) {
        Box(
            modifier
                .present(shown) { look(open.value.coerceIn(0f, 1f)) }
                .then(if (visible) Modifier else Modifier.ignoreTouches())
        ) { content() }
    }
}

private class KeptTab(open: Boolean) {
    var needed by mutableStateOf(open)
    val fade = Animatable(if (open) 1f else 0f)

    /** How far it is off to the side, in parts of the width. */
    val slide = Animatable(0f)
}

/**
 * The main tabs. Each is composed when first opened, or as soon as it is in [prepared], and then kept. Changing
 * between them only moves finished pictures.
 *
 * The gallery looks through to the live picture, the other tabs are opaque.
 */
@Composable
fun KeptTabs(
    active: MainTab,
    prepared: Set<MainTab>,
    modifier: Modifier = Modifier,
    content: @Composable (MainTab) -> Unit
) {
    val tabs = remember { MainTab.entries.associateWith { KeptTab(it == active) } }
    val front by rememberUpdatedState(active)
    var last by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        val from = last
        last = active
        if (from == active) return@LaunchedEffect
        val entering = tabs.getValue(active)
        entering.needed = true
        if (entering.fade.value <= HIDDEN) entering.slide.snapTo((if (active > from) 1f else -1f) / 7f)
        launch { entering.slide.animateTo(0f, AetherMotion.spatialGlide()) }
        val arrival = launch { entering.fade.animateTo(1f, AetherMotion.spatialGlide()) }
        tabs.forEach { (tab, state) ->
            if (tab == active || state.fade.value <= 0f) return@forEach
            launch { state.slide.animateTo((if (active > tab) -1f else 1f) / 10f, AetherMotion.spatialGlide()) }
            launch {
                if (tab != MainTab.GALLERY && active != MainTab.GALLERY) {
                    // Between two opaque tabs the live picture must not shine through.
                    arrival.join()
                    state.fade.snapTo(0f)
                } else {
                    state.fade.animateTo(0f, AetherMotion.spatialSnap())
                }
            }
        }
    }
    Box(modifier) {
        MainTab.entries.forEach { tab ->
            val state = tabs.getValue(tab)
            if (!state.needed && tab != active && tab !in prepared) return@forEach
            key(tab) {
                LaunchedEffect(Unit) { state.needed = true }
                val shown = remember { derivedStateOf { front == tab || state.fade.value > HIDDEN } }
                CompositionLocalProvider(LocalOnScreen provides (tab == active)) {
                    Box(
                        Modifier
                            .zIndex(if (tab == active) 1f else 0f)
                            .present(shown) {
                                val fade = state.fade.value.coerceIn(0f, 1f)
                                alpha = fade
                                translationX = state.slide.value * size.width
                                if (front == tab) {
                                    scaleX = lerp(0.968f, 1f, fade)
                                    scaleY = scaleX
                                }
                            }
                    ) { content(tab) }
                }
            }
        }
    }
}

private const val HIDDEN = 0.004f
