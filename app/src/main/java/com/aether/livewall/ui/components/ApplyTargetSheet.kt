package com.aether.livewall.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.aether.livewall.model.ApplyTarget
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent

/**
 * Spatial 2028 optical glass target picker shown whenever applying any wallpaper
 * (built-in, remix, video, or photo) with fluid spring slide-up and tactile option cards.
 */
@Composable
fun ApplyTargetSheet(
    wallpaper: WallpaperConfig,
    currentHome: WallpaperConfig,
    currentLock: WallpaperConfig,
    onSelect: (ApplyTarget) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAetherAccent.current
    var sheetShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { sheetShown = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB803040A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = sheetShown,
            enter = slideInVertically(AetherMotion.sheetSpring()) { it / 2 } +
                scaleIn(initialScale = 0.94f, animationSpec = AetherMotion.sheetSpring()) +
                fadeIn(AetherMotion.sheetSpring()),
            exit = slideOutVertically { it / 2 } + scaleOut(targetScale = 0.96f) + fadeOut()
        ) {
            GlassCard(
                cornerRadius = 32.dp,
                elevated = true,
                borderBrush = Brush.linearGradient(
                    listOf(
                        accent.primary.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.22f),
                        accent.secondary.copy(alpha = 0.42f)
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Sleek optical handle pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f))
                    )

                    Spacer(Modifier.height(2.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        WallpaperThumbImage(
                            config = wallpaper,
                            modifier = Modifier
                                .width(46.dp)
                                .height(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "APPLY DESIGN",
                                color = accent.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.3.sp
                            )
                            Text(
                                text = wallpaper.title,
                                color = AetherColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Choose which screens show this live canvas.",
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

                    Spacer(Modifier.height(2.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .tactilePress(onClick = onDismiss)
                            .clip(RoundedCornerShape(15.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            color = AetherColors.TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePress(onClick = onClick)
            .clip(shape)
            .background(
                if (selected) {
                    Brush.horizontalGradient(listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.09f)))
                } else {
                    Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.04f)))
                }
            )
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.11f),
                shape
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.18f))
                .border(1.dp, accent.copy(alpha = 0.48f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AetherIcon(kind = icon, tint = accent, size = 18.dp)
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
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center
            ) {
                AetherIcon(kind = AetherIconKind.CHECK, tint = accent, size = 15.dp)
            }
        } else {
            AetherIcon(kind = AetherIconKind.ARROW_RIGHT, tint = AetherColors.TextTertiary, size = 16.dp)
        }
    }
}
