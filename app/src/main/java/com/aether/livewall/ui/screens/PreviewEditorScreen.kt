package com.aether.livewall.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ScaleMode
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlassSettingToggleRow
import com.aether.livewall.ui.components.GlowingPrimaryButton
import com.aether.livewall.ui.components.LocalOnScreen
import com.aether.livewall.ui.components.MoreHint
import com.aether.livewall.ui.components.Pill
import com.aether.livewall.ui.components.PrecisionGlassSlider
import com.aether.livewall.ui.components.SegmentedGlassBar
import com.aether.livewall.ui.components.TintedText
import com.aether.livewall.ui.components.glass
import com.aether.livewall.ui.components.scrollBar
import com.aether.livewall.ui.components.scrollFade
import com.aether.livewall.ui.components.tactilePress
import com.aether.livewall.ui.components.tintedGlass
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class PreviewOverlayMode(val label: String) {
    CLEAN("Clean"),
    LOCK("Lock"),
    HOME("Home")
}

enum class StudioDeckTab(val label: String) {
    FRAME("Frame"),
    STYLE("Style"),
    MOTION("Motion")
}

enum class MediaDeckTab(val label: String) {
    FRAME("Framing"),
    ATMOSPHERE("Atmosphere")
}

enum class EditorDialog { RENAME, SAVE_COPY, DELETE }

/** Which parts of the editor are open. Survives when the edited wallpaper is replaced by a saved copy of it. */
@Stable
class EditorLayout(overlay: PreviewOverlayMode) {
    var overlay by mutableStateOf(overlay)
    var panelExpanded by mutableStateOf(true)
    var studioTab by mutableStateOf(StudioDeckTab.FRAME)
    var mediaTab by mutableStateOf(MediaDeckTab.FRAME)
}

/**
 * One wallpaper being edited. The live picture follows [draft] by itself. Read it in lambdas, not while
 * composing: it changes with every movement of a slider.
 */
@Stable
class EditorSession(val initial: WallpaperConfig, val isNewRemix: Boolean, val layout: EditorLayout) {
    var draft by mutableStateOf(initial)
        private set
    var moveMode by mutableStateOf(false)
    var dialog by mutableStateOf<EditorDialog?>(null)

    val isShader get() = initial.kind == WallpaperKind.SHADER

    fun edit(change: WallpaperConfig.() -> WallpaperConfig) {
        draft = draft.change()
    }

    fun center() = edit { copy(posX = 0f, posY = 0f, zoom = 1f) }

    fun moveBy(dx: Float, dy: Float) = edit {
        if (isShader) copy(
            posX = (posX + dx).coerceIn(-0.45f, 0.45f),
            posY = (posY + dy).coerceIn(-0.55f, 0.45f)
        ) else copy(
            cropOffsetX = (cropOffsetX - dx * 0.45f).coerceIn(0f, 1f),
            cropOffsetY = (cropOffsetY + dy * 0.45f).coerceIn(0f, 1f)
        )
    }
}

/** Controls over the live picture. The picture itself lies behind the whole app. */
@Composable
fun PreviewEditorScreen(
    session: EditorSession,
    onBack: () -> Unit,
    onSaveAndApply: (WallpaperConfig) -> Unit,
    onSaveCopy: (WallpaperConfig, String) -> Unit,
    onResetBuiltIn: (WallpaperConfig) -> Unit,
    onDeleteCustom: (WallpaperConfig) -> Unit,
    onToggleClockOverlay: (Boolean) -> Unit
) {
    val layout = session.layout
    Box(Modifier.fillMaxSize()) {
        // Realistic Lock Screen / Home Screen positioning overlay with fluid spatial crossfade
        AnimatedContent(
            targetState = layout.overlay,
            transitionSpec = {
                (fadeIn(AetherMotion.spatialGlide()) + scaleIn(initialScale = 0.975f, animationSpec = AetherMotion.spatialGlide()))
                    .togetherWith(fadeOut(AetherMotion.spatialSnap()) + scaleOut(targetScale = 1.01f))
            },
            label = "previewOverlay",
            modifier = Modifier.fillMaxSize()
        ) { mode ->
            when (mode) {
                PreviewOverlayMode.LOCK -> MockLockScreenOverlay(showBottomShortcuts = !layout.panelExpanded)
                PreviewOverlayMode.HOME -> MockHomeScreenOverlay(showDock = !layout.panelExpanded)
                PreviewOverlayMode.CLEAN -> Box(Modifier.fillMaxSize())
            }
        }

        // Precision optical alignment reticle while Drag Move is active
        AnimatedVisibility(
            visible = session.moveMode,
            enter = fadeIn(AetherMotion.spatialSnap()) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(AetherMotion.spatialSnap()) + scaleOut(targetScale = 0.85f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Reticle(session)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            TitleBar(session, onBack, onResetBuiltIn)
            OverlayBar(session, onToggleClockOverlay)
        }

        // Collapsible Bottom Optical Studio Deck
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (session.isShader) CoordinatePill(session, Modifier.align(Alignment.CenterHorizontally))
            GlassCard(cornerRadius = 30.dp, elevated = true) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                    DeckHeader(session)
                    AnimatedVisibility(
                        visible = layout.panelExpanded,
                        enter = expandVertically(AetherMotion.sheetSpring()) + fadeIn(AetherMotion.spatialSnap()),
                        exit = shrinkVertically(AetherMotion.sheetSpring()) + fadeOut(AetherMotion.spatialSnap())
                    ) {
                        if (session.isShader) StudioDeck(session) else MediaDeck(session)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (session.isShader) SaveCopyButton { session.dialog = EditorDialog.SAVE_COPY }
                        GlowingPrimaryButton(
                            text = "Set as Wallpaper",
                            icon = AetherIconKind.CHECK,
                            onClick = { onSaveAndApply(session.draft) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    when (session.dialog) {
        EditorDialog.RENAME -> NameDialog(
            title = "Rename wallpaper",
            initial = session.draft.title,
            onDismiss = { session.dialog = null }
        ) { name ->
            if (name.isNotEmpty()) session.edit { copy(title = name) }
            session.dialog = null
        }
        EditorDialog.SAVE_COPY -> NameDialog(
            title = "Save custom copy",
            initial = "${session.draft.title} Remix",
            label = "Wallpaper name",
            onDismiss = { session.dialog = null }
        ) { name ->
            session.dialog = null
            onSaveCopy(session.draft, name)
        }
        EditorDialog.DELETE -> AlertDialog(
            onDismissRequest = { session.dialog = null },
            containerColor = Color(0xFF101528),
            title = { Text("Delete wallpaper?", color = AetherColors.TextPrimary) },
            text = {
                Text(
                    "\"${session.draft.title}\" will be removed from Aether. Your original media file outside the app stays untouched.",
                    color = AetherColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    session.dialog = null
                    onDeleteCustom(session.draft)
                }) { Text("Delete", color = AetherColors.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { session.dialog = null }) {
                    Text("Cancel", color = AetherColors.TextSecondary)
                }
            }
        )
        null -> Unit
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    label: String? = null,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val accent = LocalAetherAccent.current
    var text by remember { mutableStateOf(initial.take(40)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101528),
        title = { Text(title, color = AetherColors.TextPrimary) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(40) },
                singleLine = true,
                label = label?.let { { Text(it) } },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent.primary,
                    unfocusedBorderColor = AetherColors.GlassBorder,
                    focusedTextColor = AetherColors.TextPrimary,
                    unfocusedTextColor = AetherColors.TextPrimary
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim()) }) { Text("Save", color = accent.primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AetherColors.TextSecondary) }
        }
    )
}

@Composable
private fun Reticle(session: EditorSession) {
    val accent = LocalAetherAccent.current
    Canvas(modifier = Modifier.size(48.dp)) {
        val draft = session.draft
        val isCentered = session.isShader && abs(draft.posX) < 0.015f && abs(draft.posY) < 0.015f
        val color = if (isCentered) AetherColors.Mint else accent.primary
        val near = 6.dp.toPx()
        val far = near + 12.dp.toPx()
        listOf(Offset(-1f, 0f), Offset(1f, 0f), Offset(0f, -1f), Offset(0f, 1f)).forEach { way ->
            drawLine(
                color.copy(alpha = 0.8f), center + way * near, center + way * far, 1.4.dp.toPx(), StrokeCap.Round
            )
        }
        drawCircle(color.copy(alpha = 0.25f), radius = 5.5.dp.toPx())
        drawCircle(color, radius = 2.5.dp.toPx())
    }
}

@Composable
private fun TitleBar(session: EditorSession, onBack: () -> Unit, onResetBuiltIn: (WallpaperConfig) -> Unit) {
    val accent = LocalAetherAccent.current
    val title by remember(session) { derivedStateOf { session.draft.title } }
    val builtIn = session.initial.builtIn
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CircleIconButton(AetherIconKind.BACK, "Back", onBack)
        Row(
            modifier = Modifier
                .weight(1f)
                .tactilePress(enabled = !builtIn) { session.dialog = EditorDialog.RENAME }
                .glass(Pill, rim = {
                    Brush.horizontalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), accent.primary.copy(alpha = 0.24f))
                    )
                }) { SolidColor(Color(0xC2090D1A)) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = AetherColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!builtIn) AetherIcon(AetherIconKind.EDIT, AetherColors.TextSecondary, 13.dp)
        }
        if (builtIn) {
            CircleIconButton(AetherIconKind.RESET, "Reset to default look", { onResetBuiltIn(session.draft) })
        } else if (!session.isNewRemix) {
            CircleIconButton(
                AetherIconKind.TRASH, "Delete wallpaper", { session.dialog = EditorDialog.DELETE }, AetherColors.Rose
            )
        }
    }
}

/** Liquid Segmented Overlay Switcher + Magnetic Drag Move Toggle */
@Composable
private fun OverlayBar(session: EditorSession, onToggleClockOverlay: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SegmentedGlassBar(
            items = PreviewOverlayMode.entries,
            selectedItem = session.layout.overlay,
            onSelect = { mode ->
                session.layout.overlay = mode
                onToggleClockOverlay(mode != PreviewOverlayMode.CLEAN)
            },
            label = { it.label },
            height = 36.dp,
            modifier = Modifier.weight(1f)
        )

        val moving = session.moveMode
        Row(
            modifier = Modifier
                .height(36.dp)
                .semantics { selected = moving }
                .tactilePress { session.moveMode = !session.moveMode }
                .glass(
                    Pill,
                    fill = if (moving) AetherColors.Champagne.copy(alpha = 0.24f) else Color(0xBD090D1A),
                    rim = if (moving) AetherColors.Champagne.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f)
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            AetherIcon(
                kind = AetherIconKind.MOVE,
                tint = if (moving) AetherColors.Champagne else AetherColors.TextSecondary,
                size = 14.dp
            )
            Text(
                text = if (moving) "Moving" else "Drag Move",
                color = if (moving) AetherColors.Champagne else AetherColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Live coordinate telemetry pill while moving or offset from center */
@Composable
private fun CoordinatePill(session: EditorSession, modifier: Modifier) {
    val accent = LocalAetherAccent.current
    val offCenter by remember(session) {
        derivedStateOf {
            with(session.draft) { abs(posX) > 0.004f || abs(posY) > 0.004f || abs(zoom - 1f) > 0.01f }
        }
    }
    AnimatedVisibility(
        visible = session.moveMode || offCenter,
        enter = fadeIn(AetherMotion.spatialSnap()) + scaleIn(initialScale = 0.92f),
        exit = fadeOut(AetherMotion.spatialSnap()) + scaleOut(targetScale = 0.92f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .glass(Pill, rim = { SolidColor(accent.primary.copy(alpha = 0.52f)) }) { SolidColor(Color(0xDE090D1A)) }
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val coordinates by remember(session) {
                derivedStateOf {
                    with(session.draft) {
                        String.format(Locale.US, "X %+.2f  ·  Y %+.2f  ·  %.0f%%", posX, posY, zoom * 100f)
                    }
                }
            }
            TintedText(
                text = coordinates,
                color = { accent.primary },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                tabular = true
            )
            Text(
                text = "Center",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .tactilePress(onClick = session::center)
                    .glass(Pill, fill = Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun DeckHeader(session: EditorSession) {
    val accent = LocalAetherAccent.current
    val layout = session.layout
    val media = session.initial
    fun toggle() {
        layout.panelExpanded = !layout.panelExpanded
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = null, indication = null, onClick = ::toggle)
            .padding(bottom = if (layout.panelExpanded) 10.dp else 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp).animateContentSize(AetherMotion.sheetSpring())) {
            Text(
                text = if (session.isShader) "Studio Controls" else "Video & Framing",
                color = AetherColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp
            )
            if (!session.isShader && media.mediaWidth > 0) {
                val mb = String.format(Locale.US, "%.1f MB", media.mediaSizeBytes / (1024f * 1024f))
                val extra = if (media.kind == WallpaperKind.VIDEO) " · Muted on home" else ""
                Text(
                    text = "${media.mediaWidth}×${media.mediaHeight} · $mb$extra",
                    color = AetherColors.TextTertiary,
                    fontSize = 11.sp
                )
            } else if (session.moveMode) {
                Text(
                    text = "Drag wallpaper directly to align behind your clock",
                    color = AetherColors.Champagne,
                    fontSize = 11.sp
                )
            }
        }
        TintedText(
            text = if (layout.panelExpanded) "Hide" else "Tune",
            color = { accent.primary },
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .tactilePress(onClick = ::toggle)
                .tintedGlass(Pill, fillAlpha = 0.14f, rimAlpha = 0.35f) { accent.primary }
                .padding(horizontal = 13.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun StudioDeck(session: EditorSession) {
    val layout = session.layout
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SegmentedGlassBar(
            items = StudioDeckTab.entries,
            selectedItem = layout.studioTab,
            onSelect = { layout.studioTab = it },
            label = { it.label },
            height = 36.dp,
            modifier = Modifier.fillMaxWidth()
        )
        AnimatedContent(
            targetState = layout.studioTab,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                (fadeIn(AetherMotion.spatialSnap()) +
                    slideInHorizontally(AetherMotion.spatialSnap()) { if (forward) it / 6 else -it / 6 })
                    .togetherWith(
                        fadeOut(AetherMotion.spatialSnap()) +
                            slideOutHorizontally(AetherMotion.spatialSnap()) { if (forward) -it / 8 else it / 8 }
                    )
            },
            label = "studioTabContent"
        ) { tab ->
            when (tab) {
                StudioDeckTab.FRAME -> FramingControls(session)
                StudioDeckTab.STYLE -> StyleControls(session)
                StudioDeckTab.MOTION -> ScrollingControls {
                    PrecisionGlassSlider(
                        label = "Motion speed",
                        value = { session.draft.speed },
                        range = SPEED_RANGE,
                        format = { String.format(Locale.US, "%.1fx", it) },
                        centerDetent = 1.0f,
                        onChange = { session.edit { copy(speed = it) } }
                    )
                    PrecisionGlassSlider(
                        label = "Glow intensity",
                        value = { session.draft.intensity },
                        range = GLOW_RANGE,
                        format = ::percent,
                        centerDetent = 1.0f,
                        onChange = { session.edit { copy(intensity = it) } }
                    )
                    AtmosphereControls(session)
                }
            }
        }
    }
}

/** Video / GIF / Photo Studio Deck */
@Composable
private fun MediaDeck(session: EditorSession) {
    val layout = session.layout
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SegmentedGlassBar(
            items = MediaDeckTab.entries,
            selectedItem = layout.mediaTab,
            onSelect = { layout.mediaTab = it },
            label = { it.label },
            height = 36.dp,
            modifier = Modifier.fillMaxWidth()
        )
        ScrollingControls(remember(layout.mediaTab) { ScrollState(0) }) {
            if (layout.mediaTab == MediaDeckTab.FRAME) MediaFramingControls(session) else AtmosphereControls(session)
        }
    }
}

/** A part of the deck that holds more than fits. Fade, bar and hint make that plain. */
@Composable
private fun ScrollingControls(
    state: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxWidth().height(198.dp).scrollBar(state, top = 4.dp, bottom = 4.dp)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 11.dp)
                .scrollFade(state, Orientation.Vertical, 34.dp)
                .verticalScroll(state)
                .padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
        MoreHint(state, Orientation.Vertical, label = "More options", onlyAtStart = true)
    }
}

@Composable
private fun FramingControls(session: EditorSession) {
    val accent = LocalAetherAccent.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DeckLabel("Position & scale")
            TintedText(
                text = "Reset center",
                color = { accent.primary },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .tactilePress(onClick = session::center)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        PrecisionGlassSlider(
            label = "Horizontal (X)",
            value = { session.draft.posX },
            range = SHADER_X_RANGE,
            format = ::formatSignedAxis,
            centerDetent = 0f,
            onChange = { session.edit { copy(posX = it) } }
        )
        PrecisionGlassSlider(
            label = "Vertical (Y)",
            value = { session.draft.posY },
            range = SHADER_Y_RANGE,
            format = ::formatSignedAxis,
            centerDetent = 0f,
            onChange = { session.edit { copy(posY = it) } }
        )
        PrecisionGlassSlider(
            label = "Scale",
            value = { session.draft.zoom },
            range = SHADER_ZOOM_RANGE,
            format = ::percent,
            centerDetent = 1.0f,
            onChange = { session.edit { copy(zoom = it) } }
        )
    }
}

@Composable
private fun StyleControls(session: EditorSession) {
    val engine by remember(session) { derivedStateOf { session.draft.shaderKind } }
    val paletteId by remember(session) { derivedStateOf { session.draft.paletteId } }
    // Both rows open where the current choice is, not at the first of many.
    val engines = rememberLazyListState((engine.ordinal - 1).coerceAtLeast(0))
    val palettes = rememberLazyListState((PalettePreset.ALL.indexOfFirst { it.id == paletteId } - 2).coerceAtLeast(0))
    LaunchedEffect(session) {
        engines.scrollToItem((engine.ordinal - 1).coerceAtLeast(0))
        palettes.scrollToItem((PalettePreset.ALL.indexOfFirst { it.id == paletteId } - 2).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DeckLabel("Canvas engine")
        ChoiceRow(engines, spacing = 8) {
            items(ShaderKind.entries, key = { it.id }, contentType = { "engine" }) { kind ->
                EngineChip(kind, selected = kind == engine) {
                    session.edit {
                        copy(shaderKind = kind, paletteId = if (builtIn) paletteId else kind.defaultPaletteId)
                    }
                }
            }
        }
        DeckLabel("Color palette")
        ChoiceRow(palettes, spacing = 11) {
            items(PalettePreset.ALL, key = { it.id }, contentType = { "palette" }) { palette ->
                PaletteOrb(palette, selected = palette.id == paletteId) {
                    session.edit { copy(paletteId = palette.id) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    state: LazyListState,
    spacing: Int,
    content: LazyListScope.() -> Unit
) {
    Box {
        LazyRow(
            state = state,
            horizontalArrangement = Arrangement.spacedBy(spacing.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier.fillMaxWidth().scrollFade(state, Orientation.Horizontal, 48.dp),
            content = content
        )
        MoreHint(state, Orientation.Horizontal)
    }
}

@Composable
private fun EngineChip(kind: ShaderKind, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAetherAccent.current
    val look = if (selected) {
        Modifier.tintedGlass(13.dp, fillAlpha = 0.24f, rimAlpha = 0.65f) { accent.primary }
    } else {
        Modifier.glass(13.dp, fill = Color.White.copy(alpha = 0.07f), rim = Color.White.copy(alpha = 0.11f))
    }
    Text(
        text = kind.shortLabel,
        color = if (selected) Color.White else AetherColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .semantics { this.selected = selected }
            .tactilePress(pressedScale = 0.94f, onClick = onClick)
            .then(look)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    )
}

@Composable
private fun PaletteOrb(palette: PalettePreset, selected: Boolean, onClick: () -> Unit) {
    val colors = remember(palette) {
        listOf(Color(palette.primaryHex), Color(palette.secondaryHex), Color(palette.accentHex))
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .semantics { this.selected = selected }
            .tactilePress(pressedScale = 0.92f, onClick = onClick)
    ) {
        Spacer(
            Modifier
                .size(40.dp)
                .glass(
                    radius = Pill,
                    rimWidth = if (selected) 2.5.dp else 1.dp,
                    rim = { SolidColor(if (selected) Color.White else Color.White.copy(alpha = 0.25f)) }
                ) { Brush.linearGradient(colors) }
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = palette.name.substringBefore(' '),
            color = if (selected) Color.White else AetherColors.TextTertiary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun MediaFramingControls(session: EditorSession) {
    val scaleMode by remember(session) { derivedStateOf { session.draft.scaleMode } }
    SegmentedGlassBar(
        items = ScaleMode.entries,
        selectedItem = scaleMode,
        onSelect = { session.edit { copy(scaleMode = it) } },
        label = { it.label },
        height = 38.dp,
        modifier = Modifier.fillMaxWidth()
    )
    if (session.initial.kind != WallpaperKind.PHOTO) {
        PrecisionGlassSlider(
            label = "Playback speed",
            value = { session.draft.speed },
            range = PLAYBACK_RANGE,
            format = { String.format(Locale.US, "%.2fx", it) },
            centerDetent = 1.0f,
            onChange = { session.edit { copy(speed = it) } }
        )
    }
    if (scaleMode == ScaleMode.FILL) {
        PrecisionGlassSlider(
            label = "Horizontal position (X)",
            value = { session.draft.cropOffsetX },
            range = UNIT_RANGE,
            format = ::percent,
            centerDetent = 0.5f,
            onChange = { session.edit { copy(cropOffsetX = it) } }
        )
        PrecisionGlassSlider(
            label = "Vertical position (Y)",
            value = { session.draft.cropOffsetY },
            range = UNIT_RANGE,
            format = ::percent,
            centerDetent = 0.5f,
            onChange = { session.edit { copy(cropOffsetY = it) } }
        )
        PrecisionGlassSlider(
            label = "Zoom",
            value = { session.draft.zoom },
            range = MEDIA_ZOOM_RANGE,
            format = ::percent,
            onChange = { session.edit { copy(zoom = it) } }
        )
    }
}

@Composable
private fun AtmosphereControls(session: EditorSession) {
    PrecisionGlassSlider(
        label = "Dim for icon readability",
        value = { session.draft.dim },
        range = DIM_RANGE,
        format = ::percent,
        onChange = { session.edit { copy(dim = it) } }
    )
    PrecisionGlassSlider(
        label = "Edge vignette",
        value = { session.draft.vignette },
        range = VIGNETTE_RANGE,
        format = ::percent,
        onChange = { session.edit { copy(vignette = it) } }
    )
    PrecisionGlassSlider(
        label = "Parallax depth",
        value = { session.draft.parallax },
        range = UNIT_RANGE,
        format = ::percent,
        onChange = { session.edit { copy(parallax = it) } }
    )
    val ripples by remember(session) { derivedStateOf { session.draft.touchRipples } }
    GlassSettingToggleRow(
        title = "Touch ripples",
        checked = ripples,
        onCheckedChange = { session.edit { copy(touchRipples = it) } }
    )
}

@Composable
private fun DeckLabel(text: String) = Text(
    text,
    color = AetherColors.TextSecondary,
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold
)

@Composable
private fun SaveCopyButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(52.dp)
            .tactilePress(onClick = onClick)
            .glass(19.dp, fill = Color.White.copy(alpha = 0.10f), rim = Color.White.copy(alpha = 0.22f))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AetherIcon(AetherIconKind.COPY, AetherColors.TextPrimary, 16.dp)
        Text(
            text = "Save Copy",
            color = AetherColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

private val UNIT_RANGE = 0f..1f
private val SPEED_RANGE = 0.2f..2.2f
private val PLAYBACK_RANGE = 0.25f..2.0f
private val GLOW_RANGE = 0.55f..1.55f
private val DIM_RANGE = 0f..0.60f
private val VIGNETTE_RANGE = 0f..0.75f
private val SHADER_X_RANGE = -0.45f..0.45f
private val SHADER_Y_RANGE = -0.55f..0.45f
private val SHADER_ZOOM_RANGE = 0.60f..1.65f
private val MEDIA_ZOOM_RANGE = 1.0f..1.8f

private fun percent(value: Float): String = "${(value * 100).toInt()}%"

private fun formatSignedAxis(value: Float): String {
    if (abs(value) < 0.008f) return "Center"
    return String.format(Locale.US, "%+.2f", value)
}

@Composable
private fun CircleIconButton(
    icon: AetherIconKind,
    description: String,
    onClick: () -> Unit,
    tint: Color = AetherColors.TextPrimary
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .semantics { contentDescription = description }
            .tactilePress(pressedScale = 0.92f, onClick = onClick)
            .glass(Pill, fill = Color(0xC2090D1A), rim = Color.White.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        AetherIcon(kind = icon, tint = tint, size = 18.dp)
    }
}

@Composable
private fun MockLockScreenOverlay(showBottomShortcuts: Boolean) {
    val accent = LocalAetherAccent.current
    val onScreen = LocalOnScreen.current
    val timeText = remember(onScreen) { SimpleDateFormat("h:mm", Locale.getDefault()).format(Date()) }
    val dateText = remember(onScreen) { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 104.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeText,
                color = Color.White.copy(alpha = 0.95f),
                fontSize = 70.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-2.4).sp
            )
            Text(
                text = "$dateText  ·  72°",
                color = Color.White.copy(alpha = 0.82f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(Modifier.height(22.dp))

            MockNotificationCard(
                app = "Messages",
                time = "2m",
                title = "Mom",
                body = "Dinner is around 6, see you then!",
                dotColor = { accent.primary }
            )
            Spacer(Modifier.height(8.dp))
            MockNotificationCard(
                app = "Calendar",
                time = "18m",
                title = "Evening Run",
                body = "Today · 7:00 PM · Waterfront Trail",
                dotColor = { accent.secondary }
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .glass(Pill, fill = Color(0x780C1020), rim = Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "+ 2 more notifications",
                    color = Color.White.copy(alpha = 0.74f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (showBottomShortcuts) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 228.dp)
                    .size(54.dp)
                    .glass(Pill, fill = Color(0x2EFFFFFF), rim = Color.White.copy(alpha = 0.48f), rimWidth = 1.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .glass(Pill, fill = Color.Transparent, rim = Color.White.copy(alpha = 0.52f))
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 28.dp, end = 28.dp, bottom = 186.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .glass(Pill, fill = Color(0x72090D1A), rim = Color.White.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    AetherIcon(AetherIconKind.BOLT, Color.White.copy(alpha = 0.88f), 18.dp)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .glass(Pill, fill = Color(0x72090D1A), rim = Color.White.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    AetherIcon(AetherIconKind.PHOTO, Color.White.copy(alpha = 0.88f), 18.dp)
                }
            }
        }
    }
}

@Composable
private fun MockNotificationCard(
    app: String,
    time: String,
    title: String,
    body: String,
    dotColor: ColorProducer
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(20.dp, fill = Color(0x8E0D1222), rim = Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .tintedGlass(Pill, fillAlpha = 0.28f, rimAlpha = 0.65f, tint = dotColor)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$title · $app",
                    color = Color.White.copy(alpha = 0.93f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(time, color = Color.White.copy(alpha = 0.54f), fontSize = 10.sp)
            }
            Text(
                text = body,
                color = Color.White.copy(alpha = 0.74f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MockHomeScreenOverlay(showDock: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 114.dp, start = 24.dp, end = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .glass(Pill, fill = Color(0x660D1222), rim = Color.White.copy(alpha = 0.20f))
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text("Search", color = Color.White.copy(alpha = 0.58f), fontSize = 13.sp)
        }

        listOf(
            listOf("Phone", "Messages", "Camera", "Gallery"),
            listOf("Maps", "Music", "Weather", "Notes")
        ).forEach { rowLabels ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                rowLabels.forEach { label ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .glass(17.dp, fill = Color(0x46FFFFFF), rim = Color.White.copy(alpha = 0.28f))
                        )
                        Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 10.sp)
                    }
                }
            }
        }

        if (showDock) {
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 186.dp)
                    .glass(26.dp, fill = Color(0x520D1222), rim = Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .glass(16.dp, fill = Color(0x55FFFFFF))
                    )
                }
            }
        }
    }
}
