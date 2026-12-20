package com.aether.livewall.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.aether.livewall.ui.theme.AetherColors

@Composable
fun GalleryScreen(
    wallpapers: List<WallpaperConfig>,
    selectedId: String,
    activeHomeId: String,
    activeLockId: String,
    isLiveWallpaperActive: Boolean,
    setupStepsDone: Int,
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
    val selected = wallpapers.firstOrNull { it.id == selectedId } ?: wallpapers.first()
    val builtIns = wallpapers.filter { it.builtIn }
    val customs = wallpapers.filterNot { it.builtIn }
    val allItems = builtIns + customs

    Box(modifier = modifier.fillMaxSize()) {
        // Pause/remove the gallery surface while the full-screen editor is open so two shaders never run at once.
        if (previewActive && !showGrid) {
            LiveWallpaperSurface(
                config = selected,
                targetFps = targetFps,
                shaderScale = shaderScale,
                interactiveRipples = ripplesEnabled,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle scrims keep top header and bottom card deck crisp and readable
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xA605060C), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(520.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color(0x9605060C),
                            Color(0xE605060C),
                            Color(0xF705060C)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = 98.dp)
        ) {
            // Minimal flagship header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(AetherColors.Cyan, AetherColors.Violet, AetherColors.Champagne)
                                )
                            )
                    )
                    Text(
                        text = "Aether",
                        color = AetherColors.TextPrimary,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.4).sp
                    )
                }

                Box(modifier = Modifier.clickable(onClick = onOpenSetup)) {
                    if (isLiveWallpaperActive && setupStepsDone >= 2) {
                        StatusBadge(text = "Live on Home", toneColor = AetherColors.Mint)
                    } else {
                        StatusBadge(
                            text = if (isLiveWallpaperActive) "Finish setup" else "Set up · $setupStepsDone/2",
                            toneColor = AetherColors.Amber
                        )
                    }
                }
            }

            // Quiet hint over open canvas so user discovers tap-to-ripple immediately
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.BottomStart
            ) {
                AnimatedContent(
                    targetState = selected,
                    transitionSpec = {
                        (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                            slideInVertically { it / 6 })
                            .togetherWith(
                                fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                                    slideOutVertically { -it / 8 }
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
                            item.shaderKind.isComplexShowcase -> AetherColors.Champagne
                            else -> AetherColors.Violet
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusBadge(text = badgeText, toneColor = badgeColor)
                            if (isLiveWallpaperActive) {
                                val onHome = item.id == activeHomeId
                                val onLock = item.id == activeLockId
                                when {
                                    onHome && onLock -> StatusBadge(text = "Home & Lock", toneColor = AetherColors.Mint)
                                    onHome -> StatusBadge(text = "Home", toneColor = AetherColors.Cyan)
                                    onLock -> StatusBadge(text = "Lock", toneColor = AetherColors.Violet)
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Text(
                            text = item.title,
                            color = AetherColors.TextPrimary,
                            fontSize = 31.sp,
                            lineHeight = 35.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.6).sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.subtitle.ifEmpty { "Tap anywhere on the canvas to ripple" },
                            color = AetherColors.TextSecondary,
                            fontSize = 14.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(16.dp))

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
                            val btnShape = RoundedCornerShape(18.dp)
                            Box(
                                modifier = Modifier
                                    .height(52.dp)
                                    .clip(btnShape)
                                    .background(
                                        if (isCurrentLive) applyTone.copy(alpha = 0.16f)
                                        else Color.White.copy(alpha = 0.12f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isCurrentLive) applyTone.copy(alpha = 0.55f)
                                        else Color.White.copy(alpha = 0.24f),
                                        btnShape
                                    )
                                    .clickable { onQuickApply(item) }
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

            Spacer(Modifier.height(14.dp))

            // Showcase & custom wallpaper strip
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (customs.isEmpty()) "Collection · ${allItems.size}" else "Collection & Yours · ${allItems.size}",
                        color = AetherColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        text = "Browse all",
                        color = AetherColors.Cyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(AetherColors.Cyan.copy(alpha = 0.14f))
                            .border(1.dp, AetherColors.Cyan.copy(alpha = 0.35f), RoundedCornerShape(99.dp))
                            .clickable { onShowGridChange(true) }
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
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
                    contentPadding = PaddingValues(horizontal = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                    // Quick "+ Create" tile right inside the carousel
                    item(key = "add_new_tile") {
                        AddWallpaperCard(onClick = onOpenCreate)
                    }
                }
            }
        }

        // Scrollable 2-column full collection sheet so browsing 8+ designs is effortless
        AnimatedVisibility(
            visible = showGrid,
            enter = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it / 5 },
            exit = fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                slideOutVertically { it / 6 },
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFA05060C))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "All Wallpapers",
                                color = AetherColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.4).sp
                            )
                            Text(
                                text = "${allItems.size} live designs ready for your screen",
                                color = AetherColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(99.dp))
                                .clickable { onShowGridChange(false) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Done",
                                color = AetherColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 108.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        gridItems(allItems, key = { "grid_${it.id}" }) { item ->
                            WallpaperGridCard(
                                item = item,
                                selected = item.id == selected.id,
                                isHome = isLiveWallpaperActive && item.id == activeHomeId,
                                isLock = isLiveWallpaperActive && item.id == activeLockId,
                                onClick = {
                                    onSelect(item)
                                    onShowGridChange(false)
                                }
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
    onClick: () -> Unit
) {
    val palette = PalettePreset.byId(item.paletteId)
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .clip(shape)
            .border(
                BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) {
                        Brush.linearGradient(
                            listOf(AetherColors.Cyan, AetherColors.Violet, AetherColors.Champagne)
                        )
                    } else {
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.08f)))
                    }
                ),
                shape
            )
            .clickable(onClick = onClick)
    ) {
        WallpaperThumbImage(config = item, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Transparent, Color(0xE005060C))
                    )
                )
        )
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
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color(0xA605060C))
                    .border(1.dp, AetherColors.Champagne.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (item.shaderKind == ShaderKind.AETHER_SANCTUARY) "Flagship" else "Signature",
                    color = AetherColors.Champagne,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
        ) {
            Text(
                text = item.title,
                color = AetherColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.subtitle,
                color = AetherColors.TextSecondary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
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
        targetValue = if (selected) 1.0f else 0.94f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "cardScale"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        label = "cardBorder"
    )
    val palette = PalettePreset.byId(item.paletteId)
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = Modifier
            .width(114.dp)
            .aspectRatio(0.68f)
            .scale(scale)
            .clip(shape)
            .border(
                BorderStroke(
                    borderWidth,
                    if (selected) {
                        Brush.linearGradient(
                            listOf(AetherColors.Cyan, AetherColors.Violet, AetherColors.Champagne)
                        )
                    } else {
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.08f)))
                    }
                ),
                shape
            )
            .clickable(onClick = onClick)
    ) {
        WallpaperThumbImage(config = item, modifier = Modifier.fillMaxSize())

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Transparent, Color(0xD905060C))
                    )
                )
        )

        // Subtle assignment indicator top-right (Mint = Both, Cyan = Home, Violet = Lock)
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
                    .background(Color(0xC005060C))
                    .border(1.dp, tagColor.copy(alpha = 0.65f), RoundedCornerShape(99.dp))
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
                    .background(Color(0x9905060C))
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
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(palette.primaryHex))
                )
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(palette.secondaryHex))
                )
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(palette.accentHex))
                )
            }
        }
    }
}

@Composable
private fun AddWallpaperCard(onClick: () -> Unit) {
    GlassCard(
        cornerRadius = 22.dp,
        modifier = Modifier
            .width(96.dp)
            .aspectRatio(0.57f)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AetherColors.Cyan.copy(alpha = 0.16f))
                    .border(1.dp, AetherColors.Cyan.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                AetherIcon(kind = AetherIconKind.PLUS, tint = AetherColors.Cyan, size = 18.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Create\nnew",
                color = AetherColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 14.sp
            )
        }
    }
}
