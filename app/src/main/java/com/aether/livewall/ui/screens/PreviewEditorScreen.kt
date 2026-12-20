package com.aether.livewall.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.aether.livewall.ui.theme.AetherColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class PreviewOverlayMode(val label: String) {
    CLEAN("Clean"),
    LOCK("Lock Screen"),
    HOME("Home Screen")
}

@Composable
fun PreviewEditorScreen(
    initialConfig: WallpaperConfig,
    isNewRemix: Boolean,
    showClockOverlayInitially: Boolean,
    targetFps: Int,
    shaderScale: Float,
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
    var moveMode by remember { mutableStateOf(false) }
    var swipeOffset by remember { mutableFloatStateOf(0.5f) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showSaveCopyDialog by remember { mutableStateOf(false) }
    var textInput by remember { mutableStateOf(initialConfig.title) }

    Box(modifier = Modifier.fillMaxSize().background(AetherColors.Obsidian)) {
        // Full interactive live wallpaper surface.
        // Normal mode: tap to ripple, drag horizontally for swipe parallax.
        // Move mode: drag anywhere to slide X/Y coordinates directly behind Lock/Home previews!
        LiveWallpaperSurface(
            config = draft,
            targetFps = targetFps,
            shaderScale = shaderScale,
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

        // Realistic Lock Screen / Home Screen positioning overlay
        AnimatedContent(
            targetState = overlayMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "previewOverlay",
            modifier = Modifier.fillMaxSize()
        ) { mode ->
            when (mode) {
                PreviewOverlayMode.LOCK -> MockLockScreenOverlay(showBottomShortcuts = !panelExpanded)
                PreviewOverlayMode.HOME -> MockHomeScreenOverlay(showDock = !panelExpanded)
                PreviewOverlayMode.CLEAN -> Box(Modifier.fillMaxSize())
            }
        }

        // Subtle center guide crosshair while actively moving elements on canvas
        AnimatedVisibility(
            visible = moveMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(0x445CE1E6))
                    .border(1.dp, AetherColors.Cyan.copy(alpha = 0.7f), CircleShape)
            )
        }

        // Top floating toolbar + Overlay switcher pills
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xAD0B0E1A))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(99.dp))
                        .clickable(enabled = !draft.builtIn) {
                            textInput = draft.title
                            showRenameDialog = true
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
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

            // Sleek preview mode & drag-to-move bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xBA0A0D18))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    PreviewOverlayMode.entries.forEach { mode ->
                        val active = overlayMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(
                                    if (active) AetherColors.Cyan.copy(alpha = 0.24f) else Color.Transparent
                                )
                                .clickable {
                                    overlayMode = mode
                                    onToggleClockOverlay(mode != PreviewOverlayMode.CLEAN)
                                }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = mode.label,
                                color = if (active) AetherColors.Cyan else AetherColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (moveMode) AetherColors.Champagne.copy(alpha = 0.24f) else Color(0xBA0A0D18)
                        )
                        .border(
                            1.dp,
                            if (moveMode) AetherColors.Champagne.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f),
                            RoundedCornerShape(99.dp)
                        )
                        .clickable { moveMode = !moveMode }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (moveMode) "Dragging On" else "Drag Move",
                        color = if (moveMode) AetherColors.Champagne else AetherColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Collapsible Bottom Frosted Studio Sheet
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Live coordinate badge while dragging or after moving off center
            val showCoordPill = moveMode ||
                (draft.kind == WallpaperKind.SHADER && (abs(draft.posX) > 0.004f || abs(draft.posY) > 0.004f || abs(draft.zoom - 1f) > 0.01f))
            AnimatedVisibility(
                visible = showCoordPill && draft.kind == WallpaperKind.SHADER,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0xD90A0D1A))
                        .border(1.dp, AetherColors.Cyan.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val text = String.format(
                        Locale.US,
                        "X %+.2f   Y %+.2f   %.0f%%",
                        draft.posX,
                        draft.posY,
                        draft.zoom * 100f
                    )
                    Text(text, color = AetherColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Center",
                        color = AetherColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            draft = draft.copy(posX = 0f, posY = 0f, zoom = 1f)
                        }
                    )
                }
            }

            GlassCard(cornerRadius = 28.dp, elevated = true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { panelExpanded = !panelExpanded }
                            .padding(bottom = if (panelExpanded) 12.dp else 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (draft.kind == WallpaperKind.SHADER) "Studio Controls" else "Video & Framing",
                                color = AetherColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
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
                                    text = "Drag wallpaper above to line up with your clock",
                                    color = AetherColors.Champagne,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (panelExpanded) "Hide" else "Tune",
                                color = AetherColors.Cyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    AnimatedVisibility(visible = panelExpanded) {
                        Box(modifier = Modifier.fillMaxWidth().height(256.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (draft.kind == WallpaperKind.SHADER) {
                                    // Position & Scale right up front for easy alignment with Lock clock/cards!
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
                                            "Reset position",
                                            color = AetherColors.Cyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable {
                                                draft = draft.copy(posX = 0f, posY = 0f, zoom = 1f)
                                            }
                                        )
                                    }

                                    LabeledSlider(
                                        label = "Horizontal (X)",
                                        valueText = formatSignedAxis(draft.posX),
                                        value = draft.posX,
                                        range = -0.45f..0.45f,
                                        onChange = { draft = draft.copy(posX = it) }
                                    )
                                    LabeledSlider(
                                        label = "Vertical (Y)",
                                        valueText = formatSignedAxis(draft.posY),
                                        value = draft.posY,
                                        range = -0.55f..0.45f,
                                        onChange = { draft = draft.copy(posY = it) }
                                    )
                                    LabeledSlider(
                                        label = "Scale",
                                        valueText = "${(draft.zoom * 100).toInt()}%",
                                        value = draft.zoom,
                                        range = 0.60f..1.65f,
                                        onChange = { draft = draft.copy(zoom = it) }
                                    )

                                    Spacer(Modifier.height(2.dp))

                                    // Shader engine switcher (scrollable across all 8 engines)
                                    Text("Canvas engine", color = AetherColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp)
                                    ) {
                                        items(ShaderKind.entries, key = { it.id }) { sk ->
                                            val selected = draft.shaderKind == sk
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (selected) AetherColors.Cyan.copy(alpha = 0.22f)
                                                        else Color.White.copy(alpha = 0.07f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (selected) AetherColors.Cyan.copy(alpha = 0.6f)
                                                        else Color.White.copy(alpha = 0.1f),
                                                        RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable {
                                                        draft = draft.copy(
                                                            shaderKind = sk,
                                                            paletteId = if (draft.builtIn) draft.paletteId else sk.defaultPaletteId
                                                        )
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = sk.shortLabel,
                                                    color = if (selected) AetherColors.Cyan else AetherColors.TextPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }

                                    // Palette swatches
                                    Text("Color palette", color = AetherColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp)
                                    ) {
                                        items(PalettePreset.ALL, key = { it.id }) { palette ->
                                            val selected = draft.paletteId == palette.id
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.clickable {
                                                    draft = draft.copy(paletteId = palette.id)
                                                }
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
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
                                                Spacer(Modifier.height(3.dp))
                                                Text(
                                                    text = palette.name.substringBefore(' '),
                                                    color = if (selected) AetherColors.TextPrimary else AetherColors.TextTertiary,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                    }

                                    LabeledSlider(
                                        label = "Motion speed",
                                        valueText = String.format(Locale.US, "%.1fx", draft.speed),
                                        value = draft.speed,
                                        range = 0.2f..2.2f,
                                        onChange = { draft = draft.copy(speed = it) }
                                    )
                                    LabeledSlider(
                                        label = "Glow intensity",
                                        valueText = "${(draft.intensity * 100).toInt()}%",
                                        value = draft.intensity,
                                        range = 0.55f..1.55f,
                                        onChange = { draft = draft.copy(intensity = it) }
                                    )
                                } else {
                                    Text("Framing", color = AetherColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ScaleMode.entries.forEach { mode ->
                                            val selected = draft.scaleMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        if (selected) AetherColors.Cyan.copy(alpha = 0.22f)
                                                        else Color.White.copy(alpha = 0.07f)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (selected) AetherColors.Cyan.copy(alpha = 0.6f)
                                                        else Color.White.copy(alpha = 0.1f),
                                                        RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable { draft = draft.copy(scaleMode = mode) }
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = mode.label,
                                                    color = if (selected) AetherColors.Cyan else AetherColors.TextPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }

                                    if (draft.kind == WallpaperKind.VIDEO || draft.kind == WallpaperKind.ANIMATED_IMAGE) {
                                        LabeledSlider(
                                            label = "Playback speed",
                                            valueText = String.format(Locale.US, "%.2fx", draft.speed),
                                            value = draft.speed,
                                            range = 0.25f..2.0f,
                                            onChange = { draft = draft.copy(speed = it) }
                                        )
                                    }

                                    if (draft.scaleMode == ScaleMode.FILL) {
                                        LabeledSlider(
                                            label = "Horizontal position (X)",
                                            valueText = "${(draft.cropOffsetX * 100).toInt()}%",
                                            value = draft.cropOffsetX,
                                            range = 0f..1f,
                                            onChange = { draft = draft.copy(cropOffsetX = it) }
                                        )
                                        LabeledSlider(
                                            label = "Vertical position (Y)",
                                            valueText = "${(draft.cropOffsetY * 100).toInt()}%",
                                            value = draft.cropOffsetY,
                                            range = 0f..1f,
                                            onChange = { draft = draft.copy(cropOffsetY = it) }
                                        )
                                        LabeledSlider(
                                            label = "Zoom",
                                            valueText = "${(draft.zoom * 100).toInt()}%",
                                            value = draft.zoom,
                                            range = 1.0f..1.8f,
                                            onChange = { draft = draft.copy(zoom = it) }
                                        )
                                    }
                                }

                                LabeledSlider(
                                    label = "Dim for icon readability",
                                    valueText = "${(draft.dim * 100).toInt()}%",
                                    value = draft.dim,
                                    range = 0f..0.60f,
                                    onChange = { draft = draft.copy(dim = it) }
                                )
                                LabeledSlider(
                                    label = "Edge vignette",
                                    valueText = "${(draft.vignette * 100).toInt()}%",
                                    value = draft.vignette,
                                    range = 0f..0.75f,
                                    onChange = { draft = draft.copy(vignette = it) }
                                )
                                LabeledSlider(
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
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(22.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Color(0xD9101424))
                                        )
                                    )
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (draft.kind == WallpaperKind.SHADER) {
                            Box(
                                modifier = Modifier
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(18.dp))
                                    .clickable {
                                        textInput = "${draft.title} Remix"
                                        showSaveCopyDialog = true
                                    }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AetherIcon(AetherIconKind.COPY, AetherColors.TextPrimary, 16.dp)
                                    Text("Save Copy", color = AetherColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
            containerColor = Color(0xFF13182B),
            title = { Text("Rename wallpaper", color = AetherColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it.take(40) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AetherColors.Cyan,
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
                }) { Text("Save", color = AetherColors.Cyan) }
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
            containerColor = Color(0xFF13182B),
            title = { Text("Save custom copy", color = AetherColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it.take(40) },
                    singleLine = true,
                    label = { Text("Wallpaper name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AetherColors.Cyan,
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
                }) { Text("Save", color = AetherColors.Cyan) }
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
            containerColor = Color(0xFF13182B),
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

private fun formatSignedAxis(value: Float): String {
    if (abs(value) < 0.008f) return "Center"
    return String.format(Locale.US, "%+.2f", value)
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = AetherColors.TextSecondary, fontSize = 12.sp)
            Text(valueText, color = AetherColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = AetherColors.Cyan,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun CircleIconButton(
    icon: AetherIconKind,
    onClick: () -> Unit,
    active: Boolean = false,
    tint: Color = if (active) AetherColors.Cyan else AetherColors.TextPrimary
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                if (active) AetherColors.Cyan.copy(alpha = 0.22f)
                else Color(0xAD0B0E1A)
            )
            .border(
                1.dp,
                if (active) AetherColors.Cyan.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f),
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AetherIcon(kind = icon, tint = tint, size = 18.dp)
    }
}

/**
 * Realistic One UI Lock Screen preview: clock, date, status chip, notification cards,
 * optional fingerprint sensor ring, and bottom corner shortcut circles.
 */
@Composable
private fun MockLockScreenOverlay(showBottomShortcuts: Boolean) {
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
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 68.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-2.2).sp
            )
            Text(
                text = "$dateText  ·  72°",
                color = Color.White.copy(alpha = 0.80f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )

            Spacer(Modifier.height(22.dp))

            MockNotificationCard(
                app = "Messages",
                time = "2m",
                title = "Mom",
                body = "Dinner is around 6, see you then!",
                dotColor = AetherColors.Cyan
            )
            Spacer(Modifier.height(8.dp))
            MockNotificationCard(
                app = "Calendar",
                time = "18m",
                title = "Evening Run",
                body = "Today · 7:00 PM · Waterfront Trail",
                dotColor = AetherColors.Violet
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0x6E101424))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "+ 2 more notifications",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (showBottomShortcuts) {
            // Ultrasonic fingerprint zone + corner shortcuts positioned cleanly above collapsed bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 228.dp)
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF))
                    .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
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
                        .background(Color(0x660B0E1A))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AetherIcon(AetherIconKind.BOLT, Color.White.copy(alpha = 0.85f), 18.dp)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x660B0E1A))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    AetherIcon(AetherIconKind.PHOTO, Color.White.copy(alpha = 0.85f), 18.dp)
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
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x88101424))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(dotColor.copy(alpha = 0.28f))
                .border(1.dp, dotColor.copy(alpha = 0.6f), CircleShape)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$title · $app",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(time, color = Color.White.copy(alpha = 0.52f), fontSize = 10.sp)
            }
            Text(
                text = body,
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Minimal Home Screen grid preview so users can verify app icon spacing and readability.
 */
@Composable
private fun MockHomeScreenOverlay(showDock: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 114.dp, start = 24.dp, end = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Subtle search widget bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(Color(0x55101424))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(99.dp))
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text("Search", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
        }

        // Two rows of frosted icon mocks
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
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x4DFFFFFF))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                        )
                        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp)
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
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0x44101424))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color(0x55FFFFFF))
                    )
                }
            }
        }
    }
}
