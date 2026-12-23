package com.aether.livewall.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.aether.livewall.ui.components.WallpaperThumbImage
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
    val scroll = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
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
                .height(300.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            accent.secondary.copy(alpha = 0.24f),
                            accent.primary.copy(alpha = 0.11f),
                            Color.Transparent
                        ),
                        radius = 780f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(scroll)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 18.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "CREATOR LAB",
                    color = accent.primary,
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

            // Spatial Optical Media Dropzone Card
            GlassCard(
                cornerRadius = 28.dp,
                elevated = true,
                borderBrush = Brush.linearGradient(
                    listOf(
                        accent.primary.copy(alpha = 0.45f),
                        Color.White.copy(alpha = 0.18f),
                        accent.secondary.copy(alpha = 0.36f)
                    )
                )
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
                                .clip(RoundedCornerShape(17.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            accent.primary.copy(alpha = 0.28f),
                                            accent.secondary.copy(alpha = 0.30f)
                                        )
                                    )
                                )
                                .border(1.dp, accent.primary.copy(alpha = 0.50f), RoundedCornerShape(17.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            AetherIcon(kind = AetherIconKind.VIDEO, tint = accent.primary, size = 24.dp)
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
                        FormatChip("MP4 / WebM", "Hardware decode", accent.primary, Modifier.weight(1f))
                        FormatChip("GIF / WebP", "Smooth loop", accent.secondary, Modifier.weight(1f))
                        FormatChip("Photo", "Living motion", accent.highlight, Modifier.weight(1f))
                    }

                    if (importError != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AetherColors.Rose.copy(alpha = 0.14f))
                                .border(1.dp, AetherColors.Rose.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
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
                                .clip(RoundedCornerShape(19.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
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

            // Hardware efficiency tip card
            GlassCard(cornerRadius = 22.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(AetherColors.Champagne.copy(alpha = 0.16f))
                            .border(1.dp, AetherColors.Champagne.copy(alpha = 0.38f), CircleShape),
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

            // Remix Built-in Shaders Deck
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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

                BuiltInWallpapers.ALL.forEach { preset ->
                    val pal = PalettePreset.byId(preset.paletteId)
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
                        accentTint = Color(pal.primaryHex),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tactilePress { onRemixShader(preset) }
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
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(Color(pal.primaryHex).copy(alpha = 0.16f))
                                            .border(1.dp, Color(pal.primaryHex).copy(alpha = 0.36f), RoundedCornerShape(99.dp))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = tierTag,
                                            color = Color(pal.primaryHex),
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
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(pal.primaryHex)))
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(pal.secondaryHex)))
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(pal.accentHex)))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                AetherIcon(
                                    kind = AetherIconKind.ARROW_RIGHT,
                                    tint = accent.primary,
                                    size = 15.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatChip(title: String, note: String, dot: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(15.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(dot))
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
