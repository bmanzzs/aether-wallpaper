package com.aether.livewall.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent
import com.aether.livewall.update.Updater
import java.util.Locale

@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state = Updater.state.value
    val accent = LocalAetherAccent.current

    AnimatedVisibility(
        visible = state !is Updater.State.None,
        enter = fadeIn(AetherMotion.spatialGlide()) + slideInVertically(AetherMotion.spatialGlide()) { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        GlassCard(
            cornerRadius = 24.dp,
            elevated = true,
            borderBrush = Brush.linearGradient(
                listOf(
                    accent.primary.copy(alpha = 0.65f),
                    accent.secondary.copy(alpha = 0.45f)
                )
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state) {
                    is Updater.State.Available -> {
                        val mb = formatBytes(state.offer.size)
                        BannerHeader(
                            title = "Update available · ${state.offer.version}",
                            subtitle = "$mb from your server. Verified before installing.",
                            accent = accent.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuietChip("Later", { Updater.later(context) }, Modifier.weight(1f))
                            AccentChip("Update", { Updater.download(context, state.offer) }, Modifier.weight(1.4f))
                        }
                    }

                    is Updater.State.Downloading -> {
                        val frac = if (state.offer.size > 0) {
                            (state.got.toFloat() / state.offer.size).coerceIn(0f, 1f)
                        } else 0f
                        BannerHeader(
                            title = "Downloading Aether ${state.offer.version}",
                            subtitle = "${formatBytes(state.got)} of ${formatBytes(state.offer.size)}",
                            accent = accent.primary
                        )
                        LinearProgressIndicator(
                            progress = { frac },
                            color = accent.primary,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            QuietChip("Cancel", { Updater.later(context) })
                        }
                    }

                    is Updater.State.Checking -> {
                        BannerHeader(
                            title = "Verifying update...",
                            subtitle = "Checking SHA-256 and signing key.",
                            accent = accent.primary
                        )
                    }

                    is Updater.State.NeedsPermission -> {
                        BannerHeader(
                            title = "One quick permission",
                            subtitle = "Allow \"Install unknown apps\" for Aether, then return to finish installing ${state.offer.version}.",
                            accent = AetherColors.Amber
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuietChip("Later", { Updater.later(context) }, Modifier.weight(1f))
                            AccentChip("Open setting", { Updater.openInstallSetting(context) }, Modifier.weight(1.5f))
                        }
                    }

                    is Updater.State.Installing -> {
                        BannerHeader(
                            title = "Installing Aether ${state.offer.version}...",
                            subtitle = "Android will reopen Aether when done.",
                            accent = AetherColors.Mint
                        )
                    }

                    is Updater.State.Failed -> {
                        BannerHeader(
                            title = "Update paused",
                            subtitle = state.why,
                            accent = AetherColors.Rose
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuietChip("Close", { Updater.dismiss() }, Modifier.weight(1f))
                            AccentChip("Try again", { Updater.download(context, state.offer) }, Modifier.weight(1.3f))
                        }
                    }

                    Updater.State.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun BannerHeader(
    title: String,
    subtitle: String,
    accent: Color = AetherColors.Cyan
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.18f))
                .border(1.dp, accent.copy(alpha = 0.48f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AetherIcon(AetherIconKind.DOWNLOAD, accent, 17.dp)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = AetherColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = AetherColors.TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun AccentChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAetherAccent.current
    Box(
        modifier = modifier
            .height(40.dp)
            .tactilePress(onClick = onClick)
            .clip(RoundedCornerShape(13.dp))
            .background(
                Brush.linearGradient(listOf(accent.primary, accent.secondary))
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color(0xFF040710), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun QuietChip(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(40.dp)
            .tactilePress(onClick = onClick)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(13.dp))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = AetherColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
