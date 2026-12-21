package com.aether.livewall.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.BuildConfig
import com.aether.livewall.model.AppPreferences
import com.aether.livewall.model.FrameRateMode
import com.aether.livewall.model.ShaderQuality
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlassSettingToggleRow
import com.aether.livewall.ui.components.SegmentedGlassBar
import com.aether.livewall.ui.components.StatusBadge
import com.aether.livewall.ui.components.WallpaperThumbImage
import com.aether.livewall.ui.components.tactilePress
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent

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
    val accent = LocalAetherAccent.current
    val scroll = rememberScrollState()
    val completed = (if (isWallpaperActive) 1 else 0) + (if (isBatteryUnrestricted) 1 else 0)
    val readinessFrac by animateFloatAsState(
        targetValue = (completed / 2f).coerceIn(0.08f, 1f),
        animationSpec = AetherMotion.spatialGlide(),
        label = "setupProgress"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF060E1A), AetherColors.Obsidian, Color(0xFF030408))
                )
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            accent.primary.copy(alpha = 0.20f),
                            AetherColors.Mint.copy(alpha = 0.09f),
                            Color.Transparent
                        ),
                        radius = 740f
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 2028 Control Center Header + Readiness Progress Bar
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "CONTROL CENTER",
                            color = accent.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp
                        )
                        Text(
                            text = "Quick Setup",
                            color = AetherColors.TextPrimary,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.8).sp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Every button opens the exact Android setting for you.",
                            color = AetherColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    StatusBadge(
                        text = if (completed == 2) "Ready" else "$completed / 2",
                        toneColor = if (completed == 2) AetherColors.Mint else AetherColors.Amber,
                        pulsing = completed == 2
                    )
                }

                // Sleek animated liquid readiness progress strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(readinessFrac)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    if (completed == 2) listOf(accent.primary, AetherColors.Mint)
                                    else listOf(AetherColors.Amber, accent.primary)
                                )
                            )
                    )
                }
            }

            if (isPowerSaveMode && preferences.pauseOnPowerSaver) {
                GlassCard(
                    cornerRadius = 20.dp,
                    borderBrush = Brush.linearGradient(
                        listOf(AetherColors.Amber.copy(alpha = 0.55f), AetherColors.Amber.copy(alpha = 0.15f))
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

            // 2028 Dual-Screen Twin Device Stage
            GlassCard(cornerRadius = 26.dp, elevated = true) {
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
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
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

            // Display & Motion Engine Card with Sliding Liquid Controls
            GlassCard(cornerRadius = 26.dp, elevated = true) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Text(
                        text = "Display & Motion",
                        color = AetherColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp
                    )
                    Text(
                        text = "Frame rate target",
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    SegmentedGlassBar(
                        items = FrameRateMode.entries,
                        selectedItem = preferences.frameRateMode,
                        onSelect = { mode ->
                            onUpdatePreferences(preferences.copy(frameRateMode = mode))
                        },
                        label = { it.label },
                        sublabel = { it.note },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Shader resolution",
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    SegmentedGlassBar(
                        items = ShaderQuality.entries,
                        selectedItem = preferences.shaderQuality,
                        onSelect = { quality ->
                            onUpdatePreferences(preferences.copy(shaderQuality = quality))
                        },
                        label = { it.label },
                        sublabel = { it.note },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(2.dp))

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

            // Direct Android Shortcuts
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShortcutPill("All Wallpapers", onOpenWallpaperChooser, Modifier.weight(1f))
                ShortcutPill("Display", onOpenDisplaySettings, Modifier.weight(1f))
                ShortcutPill("Power Saver", onOpenBatterySaverSettings, Modifier.weight(1f))
            }

            // server Auto-Updates Card
            GlassCard(cornerRadius = 26.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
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
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(accent.primary.copy(alpha = 0.16f))
                                    .border(1.dp, accent.primary.copy(alpha = 0.45f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                AetherIcon(AetherIconKind.DOWNLOAD, accent.primary, 16.dp)
                            }
                            Text(
                                text = "Updates from your server",
                                color = AetherColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        StatusBadge(text = "v${BuildConfig.VERSION_NAME}", toneColor = accent.primary)
                    }
                    Text(
                        text = updateNote.ifEmpty {
                            "Aether checks your server automatically in the background and when opened (local network or VPN), verifies every download, and notifies you when a new version is ready."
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
                    .padding(top = 4.dp)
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
        neutralBadge -> LocalAetherAccent.current.primary
        done -> AetherColors.Mint
        else -> AetherColors.Amber
    }
    GlassCard(cornerRadius = 26.dp, elevated = !done && !neutralBadge, accentTint = accent) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.48f), CircleShape),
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
                        fontWeight = FontWeight.Bold,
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
                    .height(46.dp)
                    .tactilePress(onClick = onClick)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        if (!done && !neutralBadge) {
                            Brush.horizontalGradient(listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.14f)))
                        } else {
                            Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.06f)))
                        }
                    )
                    .border(
                        1.dp,
                        if (!done && !neutralBadge) accent.copy(alpha = 0.58f)
                        else Color.White.copy(alpha = 0.15f),
                        RoundedCornerShape(15.dp)
                    )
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
            .tactilePress(onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.04f)))
            )
            .border(1.dp, accent.copy(alpha = 0.42f), RoundedCornerShape(18.dp))
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Mini glass phone bezel frame
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(62.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
        ) {
            WallpaperThumbImage(
                config = config,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle top punch-hole camera dot
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 3.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(Color(0xD904050B))
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = config.title,
                color = AetherColors.TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Tap to switch",
                color = AetherColors.TextTertiary,
                fontSize = 9.5.sp
            )
        }
    }
}

@Composable
private fun ShortcutPill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(42.dp)
            .tactilePress(onClick = onClick)
            .clip(RoundedCornerShape(15.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = AetherColors.TextPrimary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
