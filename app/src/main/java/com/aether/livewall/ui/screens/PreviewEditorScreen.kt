package com.aether.livewall.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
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
import com.aether.livewall.ui.components.LiveWallpaperSurface
import com.aether.livewall.ui.components.PrecisionGlassSlider
import com.aether.livewall.ui.components.SegmentedGlassBar
import com.aether.livewall.ui.components.tactilePress
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent
import com.aether.livewall.ui.theme.ProvideAetherAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class PreviewOverlayMode(val label: String) {
    CLEAN("Clean"),
    LOCK("Lock"),
    HOME("Home")
}

private enum class StudioDeckTab(val label: String) {
    FRAME("Frame"),
    STYLE("Style"),
    MOTION("Motion")
}

private enum class MediaDeckTab(val label: String) {
    FRAME("Framing"),
    ATMOSPHERE("Atmosphere")
}

@Composable
fun PreviewEditorScreen(
    initialConfig: WallpaperConfig,
    isNewRemix: Boolean,
    showClockOverlayInitially: Boolean,
    targetFps: Int,
    shaderScale: Float,
    paused: Boolean,
    thermalLimit: Int,
    onBack: () -> Unit,
    onSaveAndApply: (WallpaperConfig) -> Unit,
    onSaveCopy: (WallpaperConfig, String) -> Unit,
    onResetBuiltIn: (WallpaperConfig) -> Unit,
    onDeleteCustom: (WallpaperConfig) -> Unit,
    onToggleClockOverlay: (Boolean) -> Unit
) {
    var draft by remember(initialConfig.id, isNewRemix) { mutableStateOf(initialConfig) }
    var overlayMode by remember {
        mutableStateOf(if (showClockOverlayInitially) PreviewOverlayMode.LOCK else PreviewOverlayMode.CLEAN)
    }
    var panelExpanded by remember { mutableStateOf(true) }
    var studioTab by remember { mutableStateOf(StudioDeckTab.FRAME) }
    var mediaTab by remember { mutableStateOf(MediaDeckTab.FRAME) }
    var moveMode by remember { mutableStateOf(false) }
    var swipeOffset by remember { mutableFloatStateOf(0.5f) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSaveCopyDialog by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf(initialConfig.title) }

    ProvideAetherAccent(palette = PalettePreset.byId(draft.paletteId)) {
    val accent = LocalAetherAccent.current
    Box(modifier = Modifier.fillMaxSize().background(AetherColors.Obsidian)) {
        // Full interactive live wallpaper surface.
        LiveWallpaperSurface(
            config = draft,
            targetFps = targetFps,
            shaderScale = shaderScale,
            paused = paused || showRenameDialog || showSaveCopyDialog || showDeleteDialog,
            thermalLimit = thermalLimit,
            interactiveRipples = draft.touchRipples && !moveMode,
            swipeOffset = swipeOffset,
            onDragSwipeDelta = if (moveMode) null else { dx ->
                swipeOffset = (swipeOffset - dx * 0.9f).coerceIn(0f, 1f)
            },
            onDragMoveDelta = if (moveMode) { dx, dy ->
                if (draft.kind == WallpaperKind.SHADER) {
                    draft = draft.copy(
                        posX = (draft.posX + dx).coerceIn(-0.45f, 0.45f),
                        posY = (draft.posY + dy).coerceIn(-0.55f, 0.45f)
                    )
                } else {
                    draft = draft.copy(
                        cropOffsetX = (draft.cropOffsetX - dx * 0.45f).coerceIn(0f, 1f),
                        cropOffsetY = (draft.cropOffsetY + dy * 0.45f).coerceIn(0f, 1f)
                    )
                }
            } else null,
            modifier = Modifier.fillMaxSize()
        )

        // Realistic Lock Screen / Home Screen positioning overlay with fluid spatial crossfade
        AnimatedContent(
            targetState = overlayMode,
            transitionSpec = {
                (fadeIn(AetherMotion.spatialGlide()) + scaleIn(initialScale = 0.975f, animationSpec = AetherMotion.spatialGlide()))
                    .togetherWith(fadeOut(AetherMotion.spatialSnap()) + scaleOut(targetScale = 1.01f))
            },
            label = "previewOverlay",
            modifier = Modifier.fillMaxSize()
        ) { mode ->
            when (mode) {
                PreviewOverlayMode.LOCK -> MockLockScreenOverlay(showBottomShortcuts = !panelExpanded)
                PreviewOverlayMode.HOME -> MockHomeScreenOverlay(showDock = !panelExpanded)
                PreviewOverlayMode.CLEAN -> Box(Modifier.fillMaxSize())
            }
        }

        // Precision optical alignment reticle while Drag Move is active
        AnimatedVisibility(
            visible = moveMode,
            enter = fadeIn(AetherMotion.spatialSnap()) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(AetherMotion.spatialSnap()) + scaleOut(targetScale = 0.85f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val isCentered = draft.kind == WallpaperKind.SHADER &&
                abs(draft.posX) < 0.015f && abs(draft.posY) < 0.015f
            val reticleColor = if (isCentered) AetherColors.Mint else accent.primary
            Canvas(modifier = Modifier.size(48.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val arm = 12.dp.toPx()
                val gap = 6.dp.toPx()
                drawLine(reticleColor.copy(alpha = 0.8f), Offset(cx - gap - arm, cy), Offset(cx - gap, cy), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(reticleColor.copy(alpha = 0.8f), Offset(cx + gap, cy), Offset(cx + gap + arm, cy), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(reticleColor.copy(alpha = 0.8f), Offset(cx, cy - gap - arm), Offset(cx, cy - gap), 1.4.dp.toPx(), StrokeCap.Round)
                drawLine(reticleColor.copy(alpha = 0.8f), Offset(cx, cy + gap), Offset(cx, cy + gap + arm), 1.4.dp.toPx(), StrokeCap.Round)
                drawCircle(reticleColor.copy(alpha = 0.25f), radius = 5.5.dp.toPx(), center = Offset(cx, cy))
                drawCircle(reticleColor, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
            }
        }

        // Top Floating Spatial Studio HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircleIconButton(icon = AetherIconKind.BACK, onClick = onBack)

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .tactilePress(enabled = !draft.builtIn) {
                            textInput = draft.title
                            showRenameDialog = true
                        }
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xC2090D1A))
                        .border(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), accent.primary.copy(alpha = 0.24f))
                            ),
                            RoundedCornerShape(99.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = draft.title,
                        color = AetherColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!draft.builtIn) {
                        AetherIcon(AetherIconKind.EDIT, AetherColors.TextSecondary, 13.dp)
                    }
                }

                if (draft.builtIn) {
                    CircleIconButton(
                        icon = AetherIconKind.RESET,
                        onClick = { onResetBuiltIn(draft) }
                    )
                } else if (!isNewRemix) {
                    CircleIconButton(
                        icon = AetherIconKind.TRASH,
                        tint = AetherColors.Rose,
                        onClick = { showDeleteDialog = true }
                    )
                }
            }

            // Liquid Segmented Overlay Switcher + Magnetic Drag Move Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SegmentedGlassBar(
                    items = PreviewOverlayMode.entries,
                    selectedItem = overlayMode,
                    onSelect = { mode ->
                        overlayMode = mode
                        onToggleClockOverlay(mode != PreviewOverlayMode.CLEAN)
                    },
                    label = { it.label },
                    height = 36.dp,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .tactilePress { moveMode = !moveMode }
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (moveMode) AetherColors.Champagne.copy(alpha = 0.24f) else Color(0xBD090D1A)
                        )
                        .border(
                            1.dp,
                            if (moveMode) AetherColors.Champagne.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(99.dp)
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AetherIcon(
                        kind = AetherIconKind.MOVE,
                        tint = if (moveMode) AetherColors.Champagne else AetherColors.TextSecondary,
                        size = 14.dp
                    )
                    Text(
                        text = if (moveMode) "Moving" else "Drag Move",
                        color = if (moveMode) AetherColors.Champagne else AetherColors.TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Collapsible Bottom 2028 Optical Studio Deck
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Live coordinate telemetry pill while moving or offset from center
            val showCoordPill = moveMode ||
                (draft.kind == WallpaperKind.SHADER && (abs(draft.posX) > 0.004f || abs(draft.posY) > 0.004f || abs(draft.zoom - 1f) > 0.01f))
            AnimatedVisibility(
                visible = showCoordPill && draft.kind == WallpaperKind.SHADER,
                enter = fadeIn(AetherMotion.spatialSnap()) + scaleIn(initialScale = 0.92f),
                exit = fadeOut(AetherMotion.spatialSnap()) + scaleOut(targetScale = 0.92f),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xDE090D1A))
                        .border(1.dp, accent.primary.copy(alpha = 0.52f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val coordText = String.format(
                        Locale.US,
                        "X %+.2f  ·  Y %+.2f  ·  %.0f%%",
                        draft.posX,
                        draft.posY,
                        draft.zoom * 100f
                    )
                    Text(
                        text = coordText,
                        color = accent.primary,
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Text(
                        text = "Center",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { draft = draft.copy(posX = 0f, posY = 0f, zoom = 1f) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            GlassCard(
                cornerRadius = 30.dp,
                elevated = true,
                modifier = Modifier.animateContentSize(animationSpec = AetherMotion.sheetSpring())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // Header row + Hide/Tune pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { panelExpanded = !panelExpanded }
                            .padding(bottom = if (panelExpanded) 10.dp else 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = if (draft.kind == WallpaperKind.SHADER) "Studio Controls" else "Video & Framing",
                                color = AetherColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp
                            )
                            if (draft.kind != WallpaperKind.SHADER && draft.mediaWidth > 0) {
                                val mb = String.format(Locale.US, "%.1f MB", draft.mediaSizeBytes / (1024f * 1024f))
                                val extra = if (draft.kind == WallpaperKind.VIDEO) " · Muted on home" else ""
                                Text(
                                    text = "${draft.mediaWidth}×${draft.mediaHeight} · $mb$extra",
                                    color = AetherColors.TextTertiary,
                                    fontSize = 11.sp
                                )
                            } else if (moveMode) {
                                Text(
                                    text = "Drag wallpaper directly to align behind your clock",
                                    color = AetherColors.Champagne,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .tactilePress { panelExpanded = !panelExpanded }
                                .clip(RoundedCornerShape(99.dp))
                                .background(accent.primary.copy(alpha = 0.14f))
                                .border(1.dp, accent.primary.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                                .padding(horizontal = 13.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (panelExpanded) "Hide" else "Tune",
                                color = accent.primary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Expanded Segmented Studio Deck (Zero endless vertical hunting!)
                    AnimatedVisibility(visible = panelExpanded) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (draft.kind == WallpaperKind.SHADER) {
                                SegmentedGlassBar(
                                    items = StudioDeckTab.entries,
                                    selectedItem = studioTab,
                                    onSelect = { studioTab = it },
                                    label = { it.label },
                                    height = 36.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                AnimatedContent(
                                    targetState = studioTab,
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
                                        StudioDeckTab.FRAME -> Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "Position & scale",
                                                    color = AetherColors.TextSecondary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    "Reset center",
                                                    color = accent.primary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable { draft = draft.copy(posX = 0f, posY = 0f, zoom = 1f) }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            PrecisionGlassSlider(
                                                label = "Horizontal (X)",
                                                valueText = formatSignedAxis(draft.posX),
                                                value = draft.posX,
                                                range = -0.45f..0.45f,
                                                centerDetent = 0f,
                                                onChange = { draft = draft.copy(posX = it) }
                                            )
                                            PrecisionGlassSlider(
                                                label = "Vertical (Y)",
                                                valueText = formatSignedAxis(draft.posY),
                                                value = draft.posY,
                                                range = -0.55f..0.45f,
                                                centerDetent = 0f,
                                                onChange = { draft = draft.copy(posY = it) }
                                            )
                                            PrecisionGlassSlider(
                                                label = "Scale",
                                                valueText = "${(draft.zoom * 100).toInt()}%",
                                                value = draft.zoom,
                                                range = 0.60f..1.65f,
                                                centerDetent = 1.0f,
                                                onChange = { draft = draft.copy(zoom = it) }
                                            )
                                        }

                                        StudioDeckTab.STYLE -> Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                "Canvas engine",
                                                color = AetherColors.TextSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                contentPadding = PaddingValues(vertical = 2.dp)
                                            ) {
                                                items(ShaderKind.entries, key = { it.id }) { sk ->
                                                    val selected = draft.shaderKind == sk
                                                    Box(
                                                        modifier = Modifier
                                                            .tactilePress(pressedScale = 0.94f) {
                                                                draft = draft.copy(
                                                                    shaderKind = sk,
                                                                    paletteId = if (draft.builtIn) draft.paletteId else sk.defaultPaletteId
                                                                )
                                                            }
                                                            .clip(RoundedCornerShape(13.dp))
                                                            .background(
                                                                if (selected) accent.primary.copy(alpha = 0.24f)
                                                                else Color.White.copy(alpha = 0.07f)
                                                            )
                                                            .border(
                                                                1.dp,
                                                                if (selected) accent.primary.copy(alpha = 0.65f)
                                                                else Color.White.copy(alpha = 0.11f),
                                                                RoundedCornerShape(13.dp)
                                                            )
                                                            .padding(horizontal = 13.dp, vertical = 8.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = sk.shortLabel,
                                                            color = if (selected) Color.White else AetherColors.TextSecondary,
                                                            fontSize = 12.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    }
                                                }
                                            }

                                            Text(
                                                "Color palette",
                                                color = AetherColors.TextSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                                                contentPadding = PaddingValues(vertical = 2.dp)
                                            ) {
                                                items(PalettePreset.ALL, key = { it.id }) { palette ->
                                                    val selected = draft.paletteId == palette.id
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        modifier = Modifier.tactilePress(pressedScale = 0.92f) {
                                                            draft = draft.copy(paletteId = palette.id)
                                                        }
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(40.dp)
                                                                .clip(CircleShape)
                                                                .background(
                                                                    Brush.linearGradient(
                                                                        listOf(
                                                                            Color(palette.primaryHex),
                                                                            Color(palette.secondaryHex),
                                                                            Color(palette.accentHex)
                                                                        )
                                                                    )
                                                                )
                                                                .border(
                                                                    if (selected) 2.5.dp else 1.dp,
                                                                    if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                                                    CircleShape
                                                                )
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
                                            }
                                        }

                                        StudioDeckTab.MOTION -> Box(
                                            modifier = Modifier.fillMaxWidth().height(198.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .verticalScroll(rememberScrollState())
                                                    .padding(bottom = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                PrecisionGlassSlider(
                                                    label = "Motion speed",
                                                    valueText = String.format(Locale.US, "%.1fx", draft.speed),
                                                    value = draft.speed,
                                                    range = 0.2f..2.2f,
                                                    centerDetent = 1.0f,
                                                    onChange = { draft = draft.copy(speed = it) }
                                                )
                                                PrecisionGlassSlider(
                                                    label = "Glow intensity",
                                                    valueText = "${(draft.intensity * 100).toInt()}%",
                                                    value = draft.intensity,
                                                    range = 0.55f..1.55f,
                                                    centerDetent = 1.0f,
                                                    onChange = { draft = draft.copy(intensity = it) }
                                                )
                                                PrecisionGlassSlider(
                                                    label = "Dim for icon readability",
                                                    valueText = "${(draft.dim * 100).toInt()}%",
                                                    value = draft.dim,
                                                    range = 0f..0.60f,
                                                    onChange = { draft = draft.copy(dim = it) }
                                                )
                                                PrecisionGlassSlider(
                                                    label = "Edge vignette",
                                                    valueText = "${(draft.vignette * 100).toInt()}%",
                                                    value = draft.vignette,
                                                    range = 0f..0.75f,
                                                    onChange = { draft = draft.copy(vignette = it) }
                                                )
                                                PrecisionGlassSlider(
                                                    label = "Parallax depth",
                                                    valueText = "${(draft.parallax * 100).toInt()}%",
                                                    value = draft.parallax,
                                                    range = 0f..1f,
                                                    onChange = { draft = draft.copy(parallax = it) }
                                                )
                                                GlassSettingToggleRow(
                                                    title = "Touch ripples",
                                                    checked = draft.touchRipples,
                                                    onCheckedChange = { draft = draft.copy(touchRipples = it) }
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Video / GIF / Photo Studio Deck
                                SegmentedGlassBar(
                                    items = MediaDeckTab.entries,
                                    selectedItem = mediaTab,
                                    onSelect = { mediaTab = it },
                                    label = { it.label },
                                    height = 36.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Box(modifier = Modifier.fillMaxWidth().height(198.dp)) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(bottom = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (mediaTab == MediaDeckTab.FRAME) {
                                            SegmentedGlassBar(
                                                items = ScaleMode.entries,
                                                selectedItem = draft.scaleMode,
                                                onSelect = { draft = draft.copy(scaleMode = it) },
                                                label = { it.label },
                                                height = 38.dp,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            if (draft.kind == WallpaperKind.VIDEO || draft.kind == WallpaperKind.ANIMATED_IMAGE) {
                                                PrecisionGlassSlider(
                                                    label = "Playback speed",
                                                    valueText = String.format(Locale.US, "%.2fx", draft.speed),
                                                    value = draft.speed,
                                                    range = 0.25f..2.0f,
                                                    centerDetent = 1.0f,
                                                    onChange = { draft = draft.copy(speed = it) }
                                                )
                                            }
                                            if (draft.scaleMode == ScaleMode.FILL) {
                                                PrecisionGlassSlider(
                                                    label = "Horizontal position (X)",
                                                    valueText = "${(draft.cropOffsetX * 100).toInt()}%",
                                                    value = draft.cropOffsetX,
                                                    range = 0f..1f,
                                                    centerDetent = 0.5f,
                                                    onChange = { draft = draft.copy(cropOffsetX = it) }
                                                )
                                                PrecisionGlassSlider(
                                                    label = "Vertical position (Y)",
                                                    valueText = "${(draft.cropOffsetY * 100).toInt()}%",
                                                    value = draft.cropOffsetY,
                                                    range = 0f..1f,
                                                    centerDetent = 0.5f,
                                                    onChange = { draft = draft.copy(cropOffsetY = it) }
                                                )
                                                PrecisionGlassSlider(
                                                    label = "Zoom",
                                                    valueText = "${(draft.zoom * 100).toInt()}%",
                                                    value = draft.zoom,
                                                    range = 1.0f..1.8f,
                                                    onChange = { draft = draft.copy(zoom = it) }
                                                )
                                            }
                                        } else {
                                            PrecisionGlassSlider(
                                                label = "Dim for icon readability",
                                                valueText = "${(draft.dim * 100).toInt()}%",
                                                value = draft.dim,
                                                range = 0f..0.60f,
                                                onChange = { draft = draft.copy(dim = it) }
                                            )
                                            PrecisionGlassSlider(
                                                label = "Edge vignette",
                                                valueText = "${(draft.vignette * 100).toInt()}%",
                                                value = draft.vignette,
                                                range = 0f..0.75f,
                                                onChange = { draft = draft.copy(vignette = it) }
                                            )
                                            PrecisionGlassSlider(
                                                label = "Parallax depth",
                                                valueText = "${(draft.parallax * 100).toInt()}%",
                                                value = draft.parallax,
                                                range = 0f..1f,
                                                onChange = { draft = draft.copy(parallax = it) }
                                            )
                                            GlassSettingToggleRow(
                                                title = "Touch ripples",
                                                checked = draft.touchRipples,
                                                onCheckedChange = { draft = draft.copy(touchRipples = it) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (draft.kind == WallpaperKind.SHADER) {
                            Box(
                                modifier = Modifier
                                    .height(52.dp)
                                    .tactilePress {
                                        textInput = "${draft.title} Remix"
                                        showSaveCopyDialog = true
                                    }
                                    .clip(RoundedCornerShape(19.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(19.dp))
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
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
                        }

                        GlowingPrimaryButton(
                            text = "Set as Wallpaper",
                            icon = AetherIconKind.CHECK,
                            onClick = { onSaveAndApply(draft) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = Color(0xFF101528),
            title = { Text("Rename wallpaper", color = AetherColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it.take(40) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent.primary,
                        unfocusedBorderColor = AetherColors.GlassBorder,
                        focusedTextColor = AetherColors.TextPrimary,
                        unfocusedTextColor = AetherColors.TextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = textInput.trim()
                    if (clean.isNotEmpty()) draft = draft.copy(title = clean)
                    showRenameDialog = false
                }) { Text("Save", color = accent.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = AetherColors.TextSecondary)
                }
            }
        )
    }

    if (showSaveCopyDialog) {
        AlertDialog(
            onDismissRequest = { showSaveCopyDialog = false },
            containerColor = Color(0xFF101528),
            title = { Text("Save custom copy", color = AetherColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it.take(40) },
                    singleLine = true,
                    label = { Text("Wallpaper name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent.primary,
                        unfocusedBorderColor = AetherColors.GlassBorder,
                        focusedTextColor = AetherColors.TextPrimary,
                        unfocusedTextColor = AetherColors.TextPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveCopy(draft, textInput.trim())
                    showSaveCopyDialog = false
                }) { Text("Save", color = accent.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveCopyDialog = false }) {
                    Text("Cancel", color = AetherColors.TextSecondary)
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = Color(0xFF101528),
            title = { Text("Delete wallpaper?", color = AetherColors.TextPrimary) },
            text = {
                Text(
                    "\"${draft.title}\" will be removed from Aether. Your original media file outside the app stays untouched.",
                    color = AetherColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDeleteCustom(draft)
                }) { Text("Delete", color = AetherColors.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = AetherColors.TextSecondary)
                }
            }
        )
    }
    }
}

private fun formatSignedAxis(value: Float): String {
    if (abs(value) < 0.008f) return "Center"
    return String.format(Locale.US, "%+.2f", value)
}

@Composable
private fun CircleIconButton(
    icon: AetherIconKind,
    onClick: () -> Unit,
    active: Boolean = false,
    tint: Color = AetherColors.TextPrimary
) {
    val accent = LocalAetherAccent.current
    val effectiveTint = if (active) accent.primary else tint
    Box(
        modifier = Modifier
            .size(42.dp)
            .tactilePress(pressedScale = 0.92f, onClick = onClick)
            .clip(CircleShape)
            .background(
                if (active) accent.primary.copy(alpha = 0.22f)
                else Color(0xC2090D1A)
            )
            .border(
                1.dp,
                if (active) accent.primary.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.22f),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        AetherIcon(kind = icon, tint = effectiveTint, size = 18.dp)
    }
}

@Composable
private fun MockLockScreenOverlay(showBottomShortcuts: Boolean) {
    val accent = LocalAetherAccent.current
    val timeText = remember { SimpleDateFormat("h:mm", Locale.getDefault()).format(Date()) }
    val dateText = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()) }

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
                dotColor = accent.primary
            )
            Spacer(Modifier.height(8.dp))
            MockNotificationCard(
                app = "Calendar",
                time = "18m",
                title = "Evening Run",
                body = "Today · 7:00 PM · Waterfront Trail",
                dotColor = accent.secondary
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x780C1020))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(99.dp))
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
                    .clip(CircleShape)
                    .background(Color(0x2EFFFFFF))
                    .border(1.5.dp, Color.White.copy(alpha = 0.48f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.52f), CircleShape)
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
                        .clip(CircleShape)
                        .background(Color(0x72090D1A))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AetherIcon(AetherIconKind.BOLT, Color.White.copy(alpha = 0.88f), 18.dp)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x72090D1A))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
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
    dotColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x8E0D1222))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(dotColor.copy(alpha = 0.28f))
                .border(1.dp, dotColor.copy(alpha = 0.65f), CircleShape)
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
                .clip(RoundedCornerShape(99.dp))
                .background(Color(0x660D1222))
                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(99.dp))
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
                                .clip(RoundedCornerShape(17.dp))
                                .background(Color(0x46FFFFFF))
                                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(17.dp))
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
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0x520D1222))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(26.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0x55FFFFFF))
                    )
                }
            }
        }
    }
}
