package com.aether.livewall.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aether.livewall.R
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlowingPrimaryButton
import com.aether.livewall.ui.components.LiveWallpaperSurface
import com.aether.livewall.ui.components.StatusBadge
import com.aether.livewall.ui.components.WallpaperThumbImage
import com.aether.livewall.ui.components.tactilePress
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.LocalAetherAccent

private val DeckColor = Color(0xEC060912)
private val CaptionColor = Color(0xFFCED6E8)

private enum class VaultFilter(val label: String) {
    ALL("All"),
    DEEP_FIELD("Deep Field"),
    WONDERS("Wonders"),
    VOYAGE("Voyage"),
    SPACE("Space"),
    NATURE("Nature"),
    ATELIER("Atelier"),
    ABSTRACT("Abstract"),
    CUSTOM("Custom")
}

private fun matchesVaultFilter(item: WallpaperConfig, filter: VaultFilter): Boolean {
    if (filter == VaultFilter.ALL) return true
    if (filter == VaultFilter.CUSTOM) return !item.builtIn
    if (!item.builtIn || item.kind != WallpaperKind.SHADER) return false
    return when (filter) {
        VaultFilter.DEEP_FIELD -> item.shaderKind in setOf(
            ShaderKind.ROCHE_LIMIT,
            ShaderKind.ROSEN_BRIDGE,
            ShaderKind.JOVIAN_EYE,
            ShaderKind.CORONAL_RAIN,
            ShaderKind.VELA_BEACON
        )
        VaultFilter.WONDERS -> item.shaderKind in setOf(
            ShaderKind.BOTTLED_TIDE,
            ShaderKind.CAPTIVE_STORM,
            ShaderKind.MIDNIGHT_TOURBILLON,
            ShaderKind.BISMUTH_BLOOM,
            ShaderKind.LODESTONE_SPIRE
        )
        VaultFilter.VOYAGE -> item.shaderKind in setOf(
            ShaderKind.SLIPSTREAM_WARP,
            ShaderKind.KUIPER_DRIFT,
            ShaderKind.VEIL_TRANSIT
        )
        VaultFilter.SPACE -> item.shaderKind in setOf(
            ShaderKind.AETHER_SANCTUARY,
            ShaderKind.GARGANTUA,
            ShaderKind.CARINA_CLIFFS,
            ShaderKind.SOVEREIGN_RIFT,
            ShaderKind.KEPLER_DAWN,
            ShaderKind.SLIPSTREAM_WARP,
            ShaderKind.KUIPER_DRIFT,
            ShaderKind.VEIL_TRANSIT,
            ShaderKind.ROCHE_LIMIT,
            ShaderKind.ROSEN_BRIDGE,
            ShaderKind.JOVIAN_EYE,
            ShaderKind.CORONAL_RAIN,
            ShaderKind.VELA_BEACON
        )
        VaultFilter.NATURE -> item.shaderKind in setOf(
            ShaderKind.ASTRAL_MEDUSA,
            ShaderKind.MIRROR_PINES,
            ShaderKind.GLASSWING,
            ShaderKind.EMBER_LOTUS,
            ShaderKind.KOI_CURRENT,
            ShaderKind.GLOWCAP_GROVE
        )
        VaultFilter.ATELIER -> item.shaderKind in setOf(
            ShaderKind.PAPER_BELLOWS,
            ShaderKind.SILK_SPINDLE,
            ShaderKind.BRASS_CHOIR
        )
        VaultFilter.ABSTRACT -> item.shaderKind in setOf(
            ShaderKind.SHATTERED_PRISM,
            ShaderKind.NEON_RAIN,
            ShaderKind.GILDED_KINTSUGI,
            ShaderKind.SILK_AURORA,
            ShaderKind.LIQUID_OBSIDIAN
        )
        else -> true
    }
}

private fun Modifier.captionShade(fade: Dp) = drawWithCache {
    val rise = fade.toPx()
    val height = size.height + rise
    val start = rise / height
    val shade = Brush.verticalGradient(
        0f to Color.Transparent,
        start * 0.42f to Color(0x2A04060E),
        start to Color(0xC4040710),
        1f to DeckColor,
        startY = -rise,
        endY = size.height
    )
    onDrawBehind {
        drawRect(shade, topLeft = Offset(0f, -rise), size = Size(size.width, height))
    }
}

@Composable
fun GalleryScreen(
    wallpapers: List<WallpaperConfig>,
    selectedId: String,
    activeHomeId: String,
    activeLockId: String,
    isLiveWallpaperActive: Boolean,
    paused: Boolean,
    thermalLimit: Int,
    targetFps: Int,
    shaderScale: Float,
    ripplesEnabled: Boolean,
    previewActive: Boolean = true,
    showGrid: Boolean,
    onShowGridChange: (Boolean) -> Unit,
    onSelect: (WallpaperConfig) -> Unit,
    onOpenEditor: (WallpaperConfig) -> Unit,
    onQuickApply: (WallpaperConfig) -> Unit,
    onOpenSetup: () -> Unit,
    onOpenCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAetherAccent.current
    val selected = wallpapers.firstOrNull { it.id == selectedId } ?: wallpapers.first()
    val builtIns = wallpapers.filter { it.builtIn }
    val customs = wallpapers.filterNot { it.builtIn }
    val allItems = builtIns + customs
    val compact = LocalConfiguration.current.screenHeightDp < 760
    var activeFilter by remember { mutableStateOf(VaultFilter.ALL) }

    Box(modifier = modifier.fillMaxSize()) {
        // Pause/remove the gallery surface while the editor or Spatial Vault grid is open so two shaders never run at once.
        if (previewActive && !showGrid) {
            LiveWallpaperSurface(
                config = selected,
                targetFps = targetFps,
                shaderScale = shaderScale,
                paused = paused,
                thermalLimit = thermalLimit,
                interactiveRipples = ripplesEnabled,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top ambient contrast veil keeps status icons and brand crisp over bright scenes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xDF04050B),
                        0.45f to Color(0x9904050B),
                        1f to Color.Transparent
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Spatial Floating Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color(0x9C0A0E1B))
                        .border(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(Color.White.copy(alpha = 0.24f), accent.primary.copy(alpha = 0.28f))
                            ),
                            RoundedCornerShape(99.dp)
                        )
                        .padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF070B16))
                            .border(1.dp, accent.primary.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(26.dp).scale(1.55f)
                        )
                    }
                    Text(
                        text = "Aether",
                        color = AetherColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    )
                }

                Box(modifier = Modifier.tactilePress(onClick = onOpenSetup)) {
                    if (isLiveWallpaperActive) {
                        StatusBadge(
                            text = if (paused) "Paused" else "Live · Auto",
                            toneColor = AetherColors.Mint,
                            glow = true
                        )
                    } else {
                        StatusBadge(
                            text = "Set up",
                            toneColor = AetherColors.Amber,
                            glow = true
                        )
                    }
                }
            }

            // Open interactive canvas above; choreographed adaptive hero caption anchored cleanly at bottom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.BottomStart
            ) {
                AnimatedContent(
                    targetState = selected,
                    modifier = Modifier.fillMaxWidth().captionShade(if (compact) 54.dp else 88.dp),
                    transitionSpec = {
                        (fadeIn(AetherMotion.spatialGlide()) +
                            slideInVertically(AetherMotion.spatialGlide()) { it / 6 } +
                            scaleIn(initialScale = 0.985f, animationSpec = AetherMotion.spatialGlide()))
                            .togetherWith(
                                fadeOut(AetherMotion.spatialSnap()) +
                                    slideOutVertically(AetherMotion.spatialSnap()) { -it / 9 }
                            )
                    },
                    label = "heroInfo"
                ) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 8.dp)
                    ) {
                        val badgeText = when {
                            item.kind == WallpaperKind.VIDEO -> "LOOPING VIDEO"
                            item.kind == WallpaperKind.ANIMATED_IMAGE -> "ANIMATED IMAGE"
                            item.kind == WallpaperKind.PHOTO -> "LIVING PHOTO"
                            !item.builtIn -> "CUSTOM REMIX"
                            else -> item.shaderKind.tierLabel
                        }
                        val badgeColor = when {
                            item.kind == WallpaperKind.VIDEO -> AetherColors.Cyan
                            item.kind != WallpaperKind.SHADER -> AetherColors.Violet
                            item.shaderKind.tierLabel == "DEEP FIELD" -> accent.primary
                            item.shaderKind.tierLabel == "VOYAGE EDITION" -> accent.primary
                            item.shaderKind.tierLabel == "CABINET OF WONDERS" -> AetherColors.Violet
                            item.shaderKind.isComplexShowcase -> AetherColors.Champagne
                            else -> AetherColors.Violet
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(badgeColor.copy(alpha = 0.14f))
                                    .border(1.dp, badgeColor.copy(alpha = 0.42f), RoundedCornerShape(99.dp))
                                    .padding(horizontal = 9.dp, vertical = 3.5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(width = 12.dp, height = 2.5.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor)
                                )
                                Text(
                                    text = badgeText,
                                    color = badgeColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.25.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            if (isLiveWallpaperActive) {
                                val onHome = item.id == activeHomeId
                                val onLock = item.id == activeLockId
                                when {
                                    onHome && onLock -> StatusBadge(text = "Home & Lock", toneColor = AetherColors.Mint, glow = true)
                                    onHome -> StatusBadge(text = "Home", toneColor = AetherColors.Cyan, glow = true)
                                    onLock -> StatusBadge(text = "Lock", toneColor = AetherColors.Violet, glow = true)
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = if (compact) 28.sp else 34.sp,
                            lineHeight = if (compact) 31.sp else 38.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1.0).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.subtitle.ifEmpty { "Tap anywhere on the canvas to ripple" },
                            color = CaptionColor,
                            fontSize = if (compact) 13.sp else 14.sp,
                            lineHeight = if (compact) 17.sp else 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(if (compact) 10.dp else 16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlowingPrimaryButton(
                                text = "Preview & Tune",
                                icon = AetherIconKind.SLIDERS,
                                onClick = { onOpenEditor(item) },
                                modifier = Modifier.weight(1f)
                            )
                            val onHome = item.id == activeHomeId
                            val onLock = item.id == activeLockId
                            val isCurrentLive = isLiveWallpaperActive && (onHome || onLock)
                            val applyLabel = when {
                                !isCurrentLive -> "Apply"
                                onHome && onLock -> "Both"
                                onHome -> "Home"
                                else -> "Lock"
                            }
                            val applyTone = when {
                                !isCurrentLive -> AetherColors.TextPrimary
                                onHome && onLock -> AetherColors.Mint
                                onHome -> AetherColors.Cyan
                                else -> AetherColors.Violet
                            }
                            val btnShape = RoundedCornerShape(19.dp)
                            Box(
                                modifier = Modifier
                                    .height(52.dp)
                                    .tactilePress { onQuickApply(item) }
                                    .clip(btnShape)
                                    .background(
                                        if (isCurrentLive) {
                                            Brush.linearGradient(
                                                listOf(applyTone.copy(alpha = 0.24f), applyTone.copy(alpha = 0.12f))
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.08f))
                                            )
                                        }
                                    )
                                    .border(
                                        1.dp,
                                        if (isCurrentLive) applyTone.copy(alpha = 0.62f)
                                        else Color.White.copy(alpha = 0.26f),
                                        btnShape
                                    )
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isCurrentLive) {
                                        AetherIcon(
                                            kind = AetherIconKind.CHECK,
                                            tint = applyTone,
                                            size = 16.dp
                                        )
                                    }
                                    Text(
                                        text = applyLabel,
                                        color = applyTone,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Spatial Carousel Deck
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(DeckColor, AetherColors.Obsidian)))
                    .navigationBarsPadding()
                    .padding(top = if (compact) 2.dp else 6.dp, bottom = if (compact) 90.dp else 102.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Collection",
                            color = AetherColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(accent.primary.copy(alpha = 0.14f))
                                .border(1.dp, accent.primary.copy(alpha = 0.32f), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = allItems.size.toString(),
                                color = accent.primary,
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .tactilePress { onShowGridChange(true) }
                            .clip(RoundedCornerShape(99.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, accent.primary.copy(alpha = 0.34f), RoundedCornerShape(99.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AetherIcon(AetherIconKind.GRID, accent.primary, 13.dp)
                        Text(
                            text = "Browse all",
                            color = accent.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val listState = rememberLazyListState()
                val selectedIdx = allItems.indexOfFirst { it.id == selected.id }
                LaunchedEffect(selectedIdx) {
                    if (selectedIdx >= 0) {
                        listState.animateScrollToItem(selectedIdx)
                    }
                }

                LazyRow(
                    state = listState,
                    modifier = Modifier.height(if (compact) 112.dp else 172.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    items(allItems, key = { it.id }) { item ->
                        WallpaperCarouselCard(
                            item = item,
                            selected = item.id == selected.id,
                            isHome = isLiveWallpaperActive && item.id == activeHomeId,
                            isLock = isLiveWallpaperActive && item.id == activeLockId,
                            onClick = { onSelect(item) }
                        )
                    }
                    item(key = "add_new_tile") {
                        AddWallpaperCard(onClick = onOpenCreate)
                    }
                }
            }
        }

        // Spatial Vault: Full Filterable All-Wallpapers Overlay
        AnimatedVisibility(
            visible = showGrid,
            enter = fadeIn(AetherMotion.spatialGlide()) +
                scaleIn(initialScale = 0.94f, animationSpec = AetherMotion.spatialGlide()) +
                slideInVertically(AetherMotion.spatialGlide()) { it / 8 },
            exit = fadeOut(AetherMotion.spatialSnap()) +
                scaleOut(targetScale = 0.96f, animationSpec = AetherMotion.spatialSnap()) +
                slideOutVertically(AetherMotion.spatialSnap()) { it / 10 },
            modifier = Modifier.fillMaxSize()
        ) {
            val visibleFilters = remember(customs.size) {
                if (customs.isNotEmpty()) VaultFilter.entries else VaultFilter.entries.filterNot { it == VaultFilter.CUSTOM }
            }
            val filteredItems = remember(allItems, activeFilter) {
                allItems.filter { matchesVaultFilter(it, activeFilter) }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AetherColors.Obsidian)
            ) {
                // Soft ambient top glow harmonizing with active wallpaper palette
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    accent.primary.copy(alpha = 0.16f),
                                    accent.secondary.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                radius = 720f
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "All Wallpapers",
                                color = AetherColors.TextPrimary,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.6).sp
                            )
                            Text(
                                text = "${filteredItems.size} live designs ready for your screen",
                                color = AetherColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .tactilePress { onShowGridChange(false) }
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color.White.copy(alpha = 0.11f))
                                .border(
                                    1.dp,
                                    Brush.horizontalGradient(
                                        listOf(Color.White.copy(alpha = 0.28f), accent.primary.copy(alpha = 0.35f))
                                    ),
                                    RoundedCornerShape(99.dp)
                                )
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "Done",
                                color = AetherColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Instant Category Filter Pills
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 12.dp)
                    ) {
                        items(visibleFilters, key = { it.name }) { filter ->
                            val isSelected = activeFilter == filter
                            val bg by animateColorAsState(
                                targetValue = if (isSelected) accent.primary.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f),
                                label = "vaultChipBg"
                            )
                            val borderCol by animateColorAsState(
                                targetValue = if (isSelected) accent.primary.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                                label = "vaultChipBorder"
                            )
                            val textCol by animateColorAsState(
                                targetValue = if (isSelected) Color.White else AetherColors.TextSecondary,
                                label = "vaultChipText"
                            )
                            Box(
                                modifier = Modifier
                                    .tactilePress(pressedScale = 0.94f) { activeFilter = filter }
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(bg)
                                    .border(1.dp, borderCol, RoundedCornerShape(99.dp))
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = filter.label,
                                    color = textCol,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    // Without this the grid stays on the card it showed last, wherever the new list puts it.
                    val gridState = rememberLazyGridState()
                    LaunchedEffect(activeFilter) { gridState.scrollToItem(0) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(filteredItems, key = { "grid_${it.id}" }) { item ->
                            WallpaperGridCard(
                                item = item,
                                selected = item.id == selected.id,
                                isHome = isLiveWallpaperActive && item.id == activeHomeId,
                                isLock = isLiveWallpaperActive && item.id == activeLockId,
                                onClick = {
                                    onSelect(item)
                                    onShowGridChange(false)
                                },
                                modifier = Modifier.animateItem(
                                    placementSpec = AetherMotion.spatialGlide()
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperGridCard(
    item: WallpaperConfig,
    selected: Boolean,
    isHome: Boolean,
    isLock: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = PalettePreset.byId(item.paletteId)
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .semantics { this.selected = selected }
            .tactilePress(pressedScale = 0.965f, onClick = onClick)
            .clip(shape)
            .border(
                BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) {
                        Brush.linearGradient(
                            listOf(
                                Color(palette.primaryHex),
                                Color(palette.secondaryHex),
                                Color(palette.accentHex)
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.06f))
                        )
                    }
                ),
                shape
            )
    ) {
        WallpaperThumbImage(config = item, modifier = Modifier.fillMaxSize())

        if (isHome || isLock) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            ) {
                when {
                    isHome && isLock -> StatusBadge(text = "Both", toneColor = AetherColors.Mint)
                    isHome -> StatusBadge(text = "Home", toneColor = AetherColors.Cyan)
                    else -> StatusBadge(text = "Lock", toneColor = AetherColors.Violet)
                }
            }
        } else if (item.kind == WallpaperKind.SHADER && item.shaderKind.isComplexShowcase) {
            val pillLabel = when {
                item.shaderKind == ShaderKind.AETHER_SANCTUARY -> "Flagship"
                item.shaderKind.tierLabel == "DEEP FIELD" -> "Deep Field"
                item.shaderKind.tierLabel == "CABINET OF WONDERS" -> "Wonder"
                item.shaderKind.tierLabel == "VOYAGE EDITION" -> "Voyage"
                item.shaderKind.tierLabel == "KINETIC ATELIER" -> "Atelier"
                else -> "Signature"
            }
            val pillTint = when (pillLabel) {
                "Wonder" -> AetherColors.Violet
                "Deep Field", "Voyage" -> AetherColors.Cyan
                "Atelier" -> Color(0xFFFFD59E)
                else -> AetherColors.Champagne
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xB5050710))
                    .border(1.dp, pillTint.copy(alpha = 0.48f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = pillLabel,
                    color = pillTint,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .captionShade(46.dp)
                .padding(12.dp)
        ) {
            Text(
                text = item.title,
                color = AetherColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.subtitle,
                color = CaptionColor,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(Color(palette.primaryHex)))
                Box(Modifier.size(7.dp).clip(CircleShape).background(Color(palette.secondaryHex)))
                Box(Modifier.size(7.dp).clip(CircleShape).background(Color(palette.accentHex)))
            }
        }
    }
}

@Composable
private fun WallpaperCarouselCard(
    item: WallpaperConfig,
    selected: Boolean,
    isHome: Boolean,
    isLock: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.0f else 0.93f,
        animationSpec = AetherMotion.spatialSnap(),
        label = "cardScale"
    )
    val liftY by animateDpAsState(
        targetValue = if (selected) (-3).dp else 2.dp,
        animationSpec = AetherMotion.spatialSnap(),
        label = "cardLift"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        label = "cardBorder"
    )
    val palette = PalettePreset.byId(item.paletteId)
    val shape = RoundedCornerShape(23.dp)

    Box(
        modifier = Modifier
            .width(114.dp)
            .fillMaxHeight()
            .offset(y = liftY)
            .semantics { this.selected = selected }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (selected) 1f else 0.88f
            }
            .tactilePress(pressedScale = 0.95f, onClick = onClick)
            .clip(shape)
            .border(
                BorderStroke(
                    borderWidth,
                    if (selected) {
                        Brush.linearGradient(
                            listOf(
                                Color(palette.primaryHex),
                                Color.White.copy(alpha = 0.72f),
                                Color(palette.secondaryHex)
                            )
                        )
                    } else {
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.07f))
                        )
                    }
                ),
                shape
            )
    ) {
        WallpaperThumbImage(config = item, modifier = Modifier.fillMaxSize())

        if (isHome || isLock) {
            val tagText = when {
                isHome && isLock -> "Both"
                isHome -> "Home"
                else -> "Lock"
            }
            val tagColor = when {
                isHome && isLock -> AetherColors.Mint
                isHome -> AetherColors.Cyan
                else -> AetherColors.Violet
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xC805060C))
                    .border(1.dp, tagColor.copy(alpha = 0.68f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = tagText,
                    color = tagColor,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else if (item.kind != WallpaperKind.SHADER) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .clip(CircleShape)
                    .background(Color(0xA605060C))
                    .padding(5.dp)
            ) {
                AetherIcon(
                    kind = if (item.kind == WallpaperKind.VIDEO) AetherIconKind.VIDEO else AetherIconKind.PHOTO,
                    tint = Color.White,
                    size = 11.dp
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .captionShade(28.dp)
                .padding(10.dp)
        ) {
            Text(
                text = item.title,
                color = AetherColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(palette.primaryHex)))
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(palette.secondaryHex)))
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(palette.accentHex)))
            }
        }
    }
}

@Composable
private fun AddWallpaperCard(onClick: () -> Unit) {
    val accent = LocalAetherAccent.current
    GlassCard(
        cornerRadius = 23.dp,
        modifier = Modifier
            .width(98.dp)
            .fillMaxHeight()
            .tactilePress(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.primary.copy(alpha = 0.16f))
                    .border(1.dp, accent.primary.copy(alpha = 0.48f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                AetherIcon(kind = AetherIconKind.PLUS, tint = accent.primary, size = 18.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Create\nnew",
                color = AetherColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 14.sp
            )
        }
    }
}
