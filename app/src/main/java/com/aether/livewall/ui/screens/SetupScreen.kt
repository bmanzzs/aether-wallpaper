package com.aether.livewall.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.ui.components.WallpaperThumbImage
import com.aether.livewall.BuildConfig
import com.aether.livewall.model.AppPreferences
import com.aether.livewall.model.FrameRateMode
import com.aether.livewall.model.ShaderQuality
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlassSettingToggleRow
import com.aether.livewall.ui.components.StatusBadge
import com.aether.livewall.ui.theme.AetherColors

@Composable
fun SetupScreen(
    isWallpaperActive: Boolean,
    isLockWallpaperActive: Boolean,
    homeWallpaper: WallpaperConfig,
    lockWallpaper: WallpaperConfig,
    hasSeparateLock: Boolean,
    isBatteryUnrestricted: Boolean,
    isPowerSaveMode: Boolean,
    updateNote: String,
    needsLocalNetPermission: Boolean,
    needsNotificationPermission: Boolean,
    preferences: AppPreferences,
    onChangeHomeWallpaper: () -> Unit,
    onChangeLockWallpaper: () -> Unit,
    onOpenWallpaperPreview: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onRequestLocalNet: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenWallpaperChooser: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenBatterySaverSettings: () -> Unit,
    onUpdatePreferences: (AppPreferences) -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    val completed = (if (isWallpaperActive) 1 else 0) + (if (isBatteryUnrestricted) 1 else 0)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF07101C), AetherColors.Obsidian, Color(0xFF05060C))
                )
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            AetherColors.Cyan.copy(alpha = 0.16f),
                            AetherColors.Mint.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        radius = 650f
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Quick Setup",
                        color = AetherColors.TextPrimary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.5).sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Every button opens the exact Android setting for you.",
                        color = AetherColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
                StatusBadge(
                    text = if (completed == 2) "Ready" else "$completed / 2",
                    toneColor = if (completed == 2) AetherColors.Mint else AetherColors.Amber
                )
            }

            if (isPowerSaveMode && preferences.pauseOnPowerSaver) {
                GlassCard(
                    cornerRadius = 18.dp,
                    borderBrush = Brush.linearGradient(
                        listOf(AetherColors.Amber.copy(alpha = 0.5f), AetherColors.Amber.copy(alpha = 0.15f))
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AetherIcon(AetherIconKind.BOLT, AetherColors.Amber, 18.dp)
                        Text(
                            text = "Power Saving mode is currently on, so Aether holds a still frame to protect battery.",
                            color = AetherColors.TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Active Home & Lock Screens side-by-side summary card
            GlassCard(cornerRadius = 24.dp, elevated = true) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Your Screens",
                            color = AetherColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        StatusBadge(
                            text = if (hasSeparateLock) "Separate" else "Matched",
                            toneColor = if (hasSeparateLock) AetherColors.Violet else AetherColors.Mint
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ScreenPreviewMiniCard(
                            label = "Home screen",
                            config = homeWallpaper,
                            accent = AetherColors.Cyan,
                            onClick = onChangeHomeWallpaper,
                            modifier = Modifier.weight(1f)
                        )
                        ScreenPreviewMiniCard(
                            label = "Lock screen",
                            config = lockWallpaper,
                            accent = AetherColors.Violet,
                            onClick = onChangeLockWallpaper,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (!isLockWallpaperActive) {
                        Text(
                            text = "Tip: In Step 1 below, choose \"Home screen and lock screen\" once so Aether can show separate wallpapers on each.",
                            color = AetherColors.Amber,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Step 1
            SetupStepCard(
                stepNumber = "1",
                title = "Enable Live Wallpaper",
                description = "Opens your phone's live wallpaper preview. Tap Set wallpaper, then pick \"Home screen and lock screen\" to unlock separate wallpapers for both.",
                statusText = if (isWallpaperActive) "Active" else "Tap to set",
                done = isWallpaperActive,
                icon = AetherIconKind.PHONE,
                buttonLabel = if (isWallpaperActive) "Change or Re-apply" else "Open Wallpaper Picker",
                onClick = onOpenWallpaperPreview
            )

            // Step 2
            SetupStepCard(
                stepNumber = "2",
                title = "Keep Running Smoothly",
                description = "On Galaxy phones, allow unrestricted background battery so One UI never pauses or stutters your wallpaper.",
                statusText = if (isBatteryUnrestricted) "Unrestricted" else "Recommended",
                done = isBatteryUnrestricted,
                icon = AetherIconKind.BATTERY,
                buttonLabel = if (isBatteryUnrestricted) "Review Battery Setting" else "Set Battery to Unrestricted",
                onClick = onOpenBatterySettings
            )

            // Step 3 (Optional)
            SetupStepCard(
                stepNumber = "3",
                title = "App Info & Permissions",
                description = "Aether needs zero permanent storage permission. Network access is only used to check your own server for updates.",
                statusText = "Optional",
                done = true,
                neutralBadge = true,
                icon = AetherIconKind.GEAR,
                buttonLabel = "Open App Info",
                onClick = onOpenAppInfo
            )

            // Motion & Refresh Card
            GlassCard(cornerRadius = 24.dp, elevated = true) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Display & Motion",
                        color = AetherColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Frame rate target",
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FrameRateMode.entries.forEach { mode ->
                            val selected = preferences.frameRateMode == mode
                            val bg by animateColorAsState(
                                targetValue = if (selected) AetherColors.Cyan.copy(alpha = 0.24f) else Color.Transparent,
                                label = "fpsBg"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .border(
                                        1.dp,
                                        if (selected) AetherColors.Cyan.copy(alpha = 0.55f) else Color.Transparent,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onUpdatePreferences(preferences.copy(frameRateMode = mode))
                                    }
                                    .padding(horizontal = 6.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) AetherColors.Cyan else AetherColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = mode.note,
                                    color = if (selected) AetherColors.TextSecondary else AetherColors.TextTertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.15.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    Text(
                        text = "Shader resolution",
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ShaderQuality.entries.forEach { quality ->
                            val selected = preferences.shaderQuality == quality
                            val bg by animateColorAsState(
                                targetValue = if (selected) AetherColors.Cyan.copy(alpha = 0.24f) else Color.Transparent,
                                label = "qualityBg"
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(60.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .border(
                                        1.dp,
                                        if (selected) AetherColors.Cyan.copy(alpha = 0.55f) else Color.Transparent,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onUpdatePreferences(preferences.copy(shaderQuality = quality))
                                    }
                                    .padding(horizontal = 6.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = quality.label,
                                    color = if (selected) AetherColors.Cyan else AetherColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = quality.note,
                                    color = if (selected) AetherColors.TextSecondary else AetherColors.TextTertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 0.1.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    GlassSettingToggleRow(
                        title = "Auto-cool under heat",
                        subtitle = "Briefly eases 120 Hz if your phone warms up, then restores it",
                        checked = preferences.adaptiveThermal,
                        onCheckedChange = {
                            onUpdatePreferences(preferences.copy(adaptiveThermal = it))
                        }
                    )
                    GlassSettingToggleRow(
                        title = "Pause on Power Saver",
                        subtitle = "Freezes on a crisp still frame when battery saver turns on",
                        checked = preferences.pauseOnPowerSaver,
                        onCheckedChange = {
                            onUpdatePreferences(preferences.copy(pauseOnPowerSaver = it))
                        }
                    )
                    GlassSettingToggleRow(
                        title = "Touch ripples",
                        subtitle = "Soft luminous rings follow taps on your home screen",
                        checked = preferences.globalTouchRipples,
                        onCheckedChange = {
                            onUpdatePreferences(preferences.copy(globalTouchRipples = it))
                        }
                    )
                    GlassSettingToggleRow(
                        title = "Tilt parallax",
                        subtitle = "Subtle 3D depth shift as you tilt your phone",
                        checked = preferences.tiltParallaxEnabled,
                        onCheckedChange = {
                            onUpdatePreferences(preferences.copy(tiltParallaxEnabled = it))
                        }
                    )
                    GlassSettingToggleRow(
                        title = "Home swipe parallax",
                        subtitle = "Drifts gracefully as you swipe between app pages",
                        checked = preferences.swipeParallaxEnabled,
                        onCheckedChange = {
                            onUpdatePreferences(preferences.copy(swipeParallaxEnabled = it))
                        }
                    )
                }
            }

            // Direct Android shortcuts
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShortcutPill("All Wallpapers", onOpenWallpaperChooser, Modifier.weight(1f))
                ShortcutPill("Display", onOpenDisplaySettings, Modifier.weight(1f))
                ShortcutPill("Power Saver", onOpenBatterySaverSettings, Modifier.weight(1f))
            }

            // server Auto-Updates Card
            GlassCard(cornerRadius = 24.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(AetherColors.Cyan.copy(alpha = 0.16f))
                                    .border(1.dp, AetherColors.Cyan.copy(alpha = 0.45f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                AetherIcon(AetherIconKind.DOWNLOAD, AetherColors.Cyan, 16.dp)
                            }
                            Text(
                                text = "Updates from your server",
                                color = AetherColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        StatusBadge(text = "v${BuildConfig.VERSION_NAME}", toneColor = AetherColors.Cyan)
                    }
                    Text(
                        text = updateNote.ifEmpty {
                            "Aether checks your server automatically when opened (local network or VPN), verifies every download, and notifies you when a new version is ready."
                        },
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShortcutPill("Check for updates", onCheckForUpdates, Modifier.weight(1f))
                        if (needsLocalNetPermission) {
                            ShortcutPill("Allow LAN", onRequestLocalNet, Modifier.weight(0.85f))
                        }
                    }
                    if (needsNotificationPermission) {
                        ShortcutPill(
                            "Allow update notifications",
                            onRequestNotifications,
                            Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Text(
                text = "Aether ${BuildConfig.VERSION_NAME} · Private · server updates only · Zero ads",
                color = AetherColors.TextTertiary,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun SetupStepCard(
    stepNumber: String,
    title: String,
    description: String,
    statusText: String,
    done: Boolean,
    neutralBadge: Boolean = false,
    icon: AetherIconKind,
    buttonLabel: String,
    onClick: () -> Unit
) {
    val accent = when {
        neutralBadge -> AetherColors.Cyan
        done -> AetherColors.Mint
        else -> AetherColors.Amber
    }
    GlassCard(cornerRadius = 24.dp, elevated = !done && !neutralBadge) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (done && !neutralBadge) {
                            AetherIcon(AetherIconKind.CHECK, accent, 16.dp)
                        } else {
                            Text(stepNumber, color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                    Text(
                        text = title,
                        color = AetherColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2
                    )
                }
                StatusBadge(text = statusText, toneColor = accent)
            }

            Text(
                text = description,
                color = AetherColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (!done && !neutralBadge) accent.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.09f)
                    )
                    .border(
                        1.dp,
                        if (!done && !neutralBadge) accent.copy(alpha = 0.55f)
                        else Color.White.copy(alpha = 0.14f),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable(onClick = onClick)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AetherIcon(icon, if (!done && !neutralBadge) accent else AetherColors.TextPrimary, 16.dp)
                    Text(
                        text = buttonLabel,
                        color = if (!done && !neutralBadge) accent else AetherColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenPreviewMiniCard(
    label: String,
    config: WallpaperConfig,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        WallpaperThumbImage(
            config = config,
            modifier = Modifier
                .width(38.dp)
                .height(58.dp)
                .clip(RoundedCornerShape(9.dp))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = config.title,
                color = AetherColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Tap to change",
                color = AetherColors.TextTertiary,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun ShortcutPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = AetherColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
