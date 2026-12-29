package com.aether.livewall.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlowingPrimaryButton
import com.aether.livewall.ui.components.MoreHint
import com.aether.livewall.ui.components.PaletteDots
import com.aether.livewall.ui.components.Pill
import com.aether.livewall.ui.components.TintedText
import com.aether.livewall.ui.components.WallpaperThumbImage
import com.aether.livewall.ui.components.blockTouches
import com.aether.livewall.ui.components.glass
import com.aether.livewall.ui.components.scrollBar
import com.aether.livewall.ui.components.tactilePress
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.LocalAetherAccent

@Composable
fun CreateScreen(
    isImporting: Boolean,
    importError: String?,
    onImportMediaClick: () -> Unit,
    onRemixShader: (WallpaperConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAetherAccent.current
    val list = rememberLazyListState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .blockTouches()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF070B19), AetherColors.Obsidian, Color(0xFF030408))
                )
            )
    ) {
        // Adaptive ambient chromatic mesh halo reacting to the active wallpaper palette
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .drawWithCache {
                    val halo = Brush.radialGradient(
                        listOf(
                            accent.secondary.copy(alpha = 0.24f),
                            accent.primary.copy(alpha = 0.11f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height * 0.22f),
                        radius = size.height * 0.78f
                    )
                    onDrawBehind { drawRect(halo) }
                }
        )

        LazyColumn(
            state = list,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(end = 5.dp)
                .scrollBar(list, top = 14.dp, bottom = 116.dp)
                .padding(start = 5.dp)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 15.dp, end = 15.dp, top = 18.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "intro") { Intro() }
            item(key = "import") { ImportCard(isImporting, importError, onImportMediaClick) }
            item(key = "tip") { FormatTip() }
            item(key = "remix") { RemixHeading() }
            items(BuiltInWallpapers.ALL, key = { it.id }, contentType = { "remix" }) { preset ->
                RemixCard(preset) { onRemixShader(preset) }
            }
        }
        MoreHint(
            list, Orientation.Vertical, Modifier.navigationBarsPadding().padding(bottom = 92.dp),
            label = "More to remix", onlyAtStart = true
        )
    }
}

@Composable
private fun Intro() {
    val accent = LocalAetherAccent.current
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TintedText(
            text = "CREATOR LAB",
            color = { accent.primary },
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp
        )
        Text(
            text = "Create Wallpaper",
            color = AetherColors.TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.8).sp
        )
        Text(
            text = "Import any looping video or photo, or remix a GPU shader world.",
            color = AetherColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 19.sp
        )
    }
}

/** Spatial Optical Media Dropzone Card */
@Composable
private fun ImportCard(isImporting: Boolean, importError: String?, onImportMediaClick: () -> Unit) {
    val accent = LocalAetherAccent.current
    GlassCard(
        cornerRadius = 28.dp,
        elevated = true,
        modifier = Modifier.padding(bottom = 8.dp),
        rim = {
            Brush.linearGradient(
                listOf(
                    accent.primary.copy(alpha = 0.45f),
                    Color.White.copy(alpha = 0.18f),
                    accent.secondary.copy(alpha = 0.36f)
                )
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .glass(17.dp, rim = { SolidColor(accent.primary.copy(alpha = 0.50f)) }) {
                            Brush.linearGradient(
                                listOf(accent.primary.copy(alpha = 0.28f), accent.secondary.copy(alpha = 0.30f))
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AetherIcon(kind = AetherIconKind.VIDEO, tint = { accent.primary }, size = 24.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Use your own media",
                        color = AetherColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                    Text(
                        text = "Zero storage permission needed. Saved privately inside Aether.",
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FormatChip("MP4 / WebM", "Hardware decode", { accent.primary }, Modifier.weight(1f))
                FormatChip("GIF / WebP", "Smooth loop", { accent.secondary }, Modifier.weight(1f))
                FormatChip("Photo", "Living motion", { accent.highlight }, Modifier.weight(1f))
            }

            if (importError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(14.dp, fill = AetherColors.Rose.copy(alpha = 0.14f), rim = AetherColors.Rose.copy(alpha = 0.42f))
                        .padding(12.dp)
                ) {
                    Text(importError, color = AetherColors.Rose, fontSize = 12.sp)
                }
            }

            if (isImporting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .glass(19.dp, fill = Color.White.copy(alpha = 0.08f)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(
                        color = accent.primary,
                        strokeWidth = 2.2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Preparing wallpaper...",
                        color = AetherColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                GlowingPrimaryButton(
                    text = "Pick Video, GIF, or Photo",
                    icon = AetherIconKind.PLUS,
                    onClick = onImportMediaClick,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Hardware efficiency tip card */
@Composable
private fun FormatTip() {
    GlassCard(cornerRadius = 22.dp, modifier = Modifier.padding(bottom = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .glass(Pill, fill = AetherColors.Champagne.copy(alpha = 0.16f), rim = AetherColors.Champagne.copy(alpha = 0.38f)),
                contentAlignment = Alignment.Center
            ) {
                AetherIcon(kind = AetherIconKind.BOLT, tint = AetherColors.Champagne, size = 18.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Best format for your phone",
                    color = AetherColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "A short looping MP4 (H.264 or HEVC, 1080p to 1440p) runs on your phone's dedicated video chip for minimal battery drain. Live shader canvases stay razor-sharp at any resolution with zero video files.",
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun RemixHeading() {
    Column {
        Text(
            text = "Remix a living canvas",
            color = AetherColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp
        )
        Text(
            text = "Customize palette, framing, speed, and glow into your own edition.",
            color = AetherColors.TextSecondary,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun RemixCard(preset: WallpaperConfig, onClick: () -> Unit) {
    val accent = LocalAetherAccent.current
    val pal = remember(preset.paletteId) { PalettePreset.byId(preset.paletteId) }
    val tint = Color(pal.primaryHex)
    val tierTag = when {
        preset.shaderKind == ShaderKind.AETHER_SANCTUARY -> "Flagship"
        preset.shaderKind.tierLabel == "DEEP FIELD" -> "Deep Field"
        preset.shaderKind.tierLabel == "CABINET OF WONDERS" -> "Wonder"
        preset.shaderKind.tierLabel == "VOYAGE EDITION" -> "Voyage"
        preset.shaderKind.tierLabel == "KINETIC ATELIER" -> "Atelier"
        preset.shaderKind.isComplexShowcase -> "Signature"
        else -> "Minimal"
    }
    GlassCard(
        cornerRadius = 22.dp,
        tint = { tint },
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            WallpaperThumbImage(
                config = preset,
                modifier = Modifier
                    .width(56.dp)
                    .height(82.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = preset.title,
                        color = AetherColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .glass(Pill, fill = tint.copy(alpha = 0.16f), rim = tint.copy(alpha = 0.36f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = tierTag,
                            color = tint,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Text(
                    text = preset.subtitle,
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                PaletteDots(pal, dot = 6.dp, gap = 4.dp)
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .glass(Pill, fill = Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                AetherIcon(
                    kind = AetherIconKind.ARROW_RIGHT,
                    tint = { accent.primary },
                    size = 15.dp
                )
            }
        }
    }
}

@Composable
private fun FormatChip(title: String, note: String, dot: ColorProducer, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .glass(15.dp, fill = Color.White.copy(alpha = 0.06f), rim = Color.White.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Canvas(Modifier.size(5.dp)) { drawCircle(dot()) }
            Text(
                text = title,
                color = AetherColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
        Text(
            text = note,
            color = AetherColors.TextTertiary,
            fontSize = 9.5.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
