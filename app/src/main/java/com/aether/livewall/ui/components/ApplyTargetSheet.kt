package com.aether.livewall.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.model.ApplyTarget
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.ui.theme.AetherColors

/**
 * Clean glass target picker shown whenever applying any wallpaper (built-in, remix, video, or photo)
 * so choosing Home & Lock, Home only, or Lock only is effortless and unmistakable.
 */
@Composable
fun ApplyTargetSheet(
    wallpaper: WallpaperConfig,
    currentHome: WallpaperConfig,
    currentLock: WallpaperConfig,
    onSelect: (ApplyTarget) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA603040A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        GlassCard(
            cornerRadius = 28.dp,
            elevated = true,
            borderBrush = Brush.linearGradient(
                listOf(
                    AetherColors.Cyan.copy(alpha = 0.45f),
                    Color.White.copy(alpha = 0.14f),
                    AetherColors.Violet.copy(alpha = 0.35f)
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    WallpaperThumbImage(
                        config = wallpaper,
                        modifier = Modifier
                            .width(42.dp)
                            .height(62.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Set \"${wallpaper.title}\"",
                            color = AetherColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Choose where you want this wallpaper to appear.",
                            color = AetherColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))

                ApplyOptionRow(
                    title = ApplyTarget.BOTH.label,
                    subtitle = "Shows on both Home and Lock screen",
                    accent = AetherColors.Mint,
                    icon = AetherIconKind.SPARKLES,
                    selected = currentHome.id == wallpaper.id && currentLock.id == wallpaper.id,
                    onClick = { onSelect(ApplyTarget.BOTH) }
                )

                ApplyOptionRow(
                    title = ApplyTarget.HOME.label,
                    subtitle = if (currentLock.id == wallpaper.id) "Changes Home screen"
                    else "Keeps \"${currentLock.title}\" on Lock",
                    accent = AetherColors.Cyan,
                    icon = AetherIconKind.PHONE,
                    selected = currentHome.id == wallpaper.id && currentLock.id != wallpaper.id,
                    onClick = { onSelect(ApplyTarget.HOME) }
                )

                ApplyOptionRow(
                    title = ApplyTarget.LOCK.label,
                    subtitle = if (currentHome.id == wallpaper.id) "Changes Lock screen"
                    else "Keeps \"${currentHome.title}\" on Home",
                    accent = AetherColors.Violet,
                    icon = AetherIconKind.EYE,
                    selected = currentLock.id == wallpaper.id && currentHome.id != wallpaper.id,
                    onClick = { onSelect(ApplyTarget.LOCK) }
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        color = AetherColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun ApplyOptionRow(
    title: String,
    subtitle: String,
    accent: Color,
    icon: AetherIconKind,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (selected) accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f)
            )
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.18f))
                .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AetherIcon(kind = icon, tint = accent, size = 17.dp)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = AetherColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = AetherColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            AetherIcon(kind = AetherIconKind.CHECK, tint = accent, size = 18.dp)
        } else {
            AetherIcon(kind = AetherIconKind.ARROW_RIGHT, tint = AetherColors.TextTertiary, size = 16.dp)
        }
    }
}
