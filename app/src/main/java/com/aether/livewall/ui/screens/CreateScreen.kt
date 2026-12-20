package com.aether.livewall.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlowingPrimaryButton
import com.aether.livewall.ui.components.WallpaperThumbImage
import com.aether.livewall.ui.theme.AetherColors

@Composable
fun CreateScreen(
    isImporting: Boolean,
    importError: String?,
    onImportMediaClick: () -> Unit,
    onRemixShader: (WallpaperConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF090D1E), AetherColors.Obsidian, Color(0xFF05040A))
                )
            )
    ) {
        // Soft ambient top glow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            AetherColors.Violet.copy(alpha = 0.22f),
                            AetherColors.Cyan.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        radius = 700f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(scroll)
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(top = 18.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column {
                Text(
                    text = "Create Wallpaper",
                    color = AetherColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.5).sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Import any looping video or photo, or craft a custom GPU canvas.",
                    color = AetherColors.TextSecondary,
                    fontSize = 14.sp
                )
            }

            // Primary Import Card
            GlassCard(cornerRadius = 26.dp, elevated = true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            AetherColors.Cyan.copy(alpha = 0.28f),
                                            AetherColors.Violet.copy(alpha = 0.30f)
                                        )
                                    )
                                )
                                .border(1.dp, AetherColors.Cyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            AetherIcon(kind = AetherIconKind.VIDEO, tint = AetherColors.Cyan, size = 24.dp)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use your own media",
                                color = AetherColors.TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Zero storage permission needed. Saved privately inside Aether.",
                                color = AetherColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FormatChip("MP4 / WebM", "Best battery", Modifier.weight(1f))
                        FormatChip("GIF / WebP", "Smooth loop", Modifier.weight(1f))
                        FormatChip("Photo", "Living zoom", Modifier.weight(1f))
                    }

                    if (importError != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AetherColors.Rose.copy(alpha = 0.14f))
                                .border(1.dp, AetherColors.Rose.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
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
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                color = AetherColors.Cyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Preparing wallpaper...",
                                color = AetherColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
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

            // Friendly format recommendation
            GlassCard(cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AetherColors.Champagne.copy(alpha = 0.15f)),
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
                            text = "A short looping MP4 (H.264 or HEVC, 1080p to 1440p) runs through your phone's dedicated video chip for minimal battery drain. Live shader canvases stay razor-sharp at any resolution with zero video files.",
                            color = AetherColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            // Remix Built-in Shaders
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Or remix a living canvas",
                    color = AetherColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Start from any shader engine, customize colors, speed, and glow, and save your own version.",
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp
                )

                BuiltInWallpapers.ALL.forEach { preset ->
                    GlassCard(
                        cornerRadius = 22.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onRemixShader(preset) }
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
                                    .height(84.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                val tierTag = when {
                                    preset.shaderKind == ShaderKind.AETHER_SANCTUARY -> "Flagship"
                                    preset.shaderKind.isComplexShowcase -> "Signature"
                                    else -> "Simple"
                                }
                                Text(
                                    text = "${preset.title} · $tierTag",
                                    color = AetherColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = preset.subtitle,
                                    color = AetherColors.TextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                            AetherIcon(
                                kind = AetherIconKind.ARROW_RIGHT,
                                tint = AetherColors.Cyan,
                                size = 18.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatChip(title: String, note: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Text(
            text = title,
            color = AetherColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = note,
            color = AetherColors.TextTertiary,
            fontSize = 10.sp
        )
    }
}
