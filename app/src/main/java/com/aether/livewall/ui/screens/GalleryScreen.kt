package com.aether.livewall.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as mix
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.aether.livewall.R
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.ui.components.AetherIcon
import com.aether.livewall.ui.components.AetherIconKind
import com.aether.livewall.ui.components.GlassCard
import com.aether.livewall.ui.components.GlowingPrimaryButton
import com.aether.livewall.ui.components.KeptLayer
import com.aether.livewall.ui.components.MoreHint
import com.aether.livewall.ui.components.PaletteDots
import com.aether.livewall.ui.components.Pill
import com.aether.livewall.ui.components.StatusBadge
import com.aether.livewall.ui.components.TintedText
import com.aether.livewall.ui.components.WallpaperThumbImage
import com.aether.livewall.ui.components.blockTouches
import com.aether.livewall.ui.components.glass
import com.aether.livewall.ui.components.scrollBar
import com.aether.livewall.ui.components.scrollFade
import com.aether.livewall.ui.components.tactilePress
import com.aether.livewall.ui.components.tintedGlass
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

private val TopVeil = Brush.verticalGradient(
    0f to Color(0xDF04050B),
    0.45f to Color(0x9904050B),
    1f to Color.Transparent
)

/** Where a wallpaper is in use, if anywhere. */
private enum class InUse(val label: String, val shortLabel: String, val tone: Color) {
    BOTH("Home & Lock", "Both", AetherColors.Mint),
    HOME("Home", "Home", AetherColors.Cyan),
    LOCK("Lock", "Lock", AetherColors.Violet)
}

/** Controls over the live picture. The picture itself lies behind the whole app. */
@Composable
fun GalleryScreen(
    wallpapers: List<WallpaperConfig>,
    selected: WallpaperConfig,
    activeHomeId: String,
    activeLockId: String,
    isLiveWallpaperActive: Boolean,
    paused: Boolean,
    showGrid: Boolean,
    prepareGrid: Boolean,
    onShowGridChange: (Boolean) -> Unit,
    onSelect: (WallpaperConfig) -> Unit,
    onOpenEditor: (WallpaperConfig) -> Unit,
    onQuickApply: (WallpaperConfig) -> Unit,
    onOpenSetup: () -> Unit,
    onOpenCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val compact = LocalConfiguration.current.screenHeightDp < 760
    fun inUse(item: WallpaperConfig): InUse? = when {
        !isLiveWallpaperActive -> null
        item.id == activeHomeId && item.id == activeLockId -> InUse.BOTH
        item.id == activeHomeId -> InUse.HOME
        item.id == activeLockId -> InUse.LOCK
        else -> null
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Keeps status icons and brand crisp over bright scenes
        Box(Modifier.fillMaxWidth().height(150.dp).background(TopVeil))

        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Header(isLiveWallpaperActive, paused, onOpenSetup)

            // Open interactive canvas above, caption anchored at the bottom
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomStart) {
                AnimatedContent(
                    targetState = selected,
                    contentKey = { it.id },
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
                    HeroCaption(item, inUse(item), compact, { onOpenEditor(item) }, { onQuickApply(item) })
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
                DeckHeader(wallpapers.size, onBrowseAll = { onShowGridChange(true) })

                val selectedIndex = wallpapers.indexOfFirst { it.id == selected.id }
                val listState = rememberLazyListState(selectedIndex.coerceAtLeast(0))
                LaunchedEffect(selectedIndex) {
                    if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
                }
                Box {
                    LazyRow(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (compact) 112.dp else 172.dp)
                            .scrollFade(listState, Orientation.Horizontal, 30.dp),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        items(wallpapers, key = { it.id }, contentType = { "card" }) { item ->
                            WallpaperCarouselCard(
                                item = item,
                                selected = item.id == selected.id,
                                inUse = inUse(item),
                                onClick = { onSelect(item) }
                            )
                        }
                        item(key = "add_new_tile") {
                            AddWallpaperCard(onClick = onOpenCreate)
                        }
                    }
                    MoreHint(listState, Orientation.Horizontal, Modifier.padding(end = 10.dp), onlyAtStart = true)
                }
            }
        }

        // Spatial Vault: all wallpapers with filters
        KeptLayer(
            visible = showGrid,
            prepare = prepareGrid,
            modifier = Modifier.fillMaxSize(),
            look = { open ->
                alpha = open
                scaleX = lerp(0.95f, 1f, open)
                scaleY = scaleX
                translationY = size.height / 10f * (1f - open)
            }
        ) {
            Vault(
                wallpapers = wallpapers,
                selectedId = selected.id,
                inUse = ::inUse,
                onPick = {
                    onSelect(it)
                    onShowGridChange(false)
                },
                onClose = { onShowGridChange(false) }
            )
        }
    }
}

@Composable
private fun Header(isLive: Boolean, paused: Boolean, onOpenSetup: () -> Unit) {
    val accent = LocalAetherAccent.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .glass(Pill, rim = {
                    Brush.horizontalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), accent.primary.copy(alpha = 0.28f))
                    )
                }) { SolidColor(Color(0x9C0A0E1B)) }
                .padding(start = 8.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(Pill))
                    .glass(Pill, rim = {
                        SolidColor(accent.primary.copy(alpha = 0.45f))
                    }) { SolidColor(Color(0xFF070B16)) },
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
            StatusBadge(
                text = if (!isLive) "Set up" else if (paused) "Paused" else "Live · Auto",
                toneColor = if (isLive) AetherColors.Mint else AetherColors.Amber,
                glow = true
            )
        }
    }
}

@Composable
private fun HeroCaption(
    item: WallpaperConfig,
    inUse: InUse?,
    compact: Boolean,
    onOpenEditor: () -> Unit,
    onApply: () -> Unit
) {
    val accent = LocalAetherAccent.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)) {
        val badgeText = when {
            item.kind == WallpaperKind.VIDEO -> "LOOPING VIDEO"
            item.kind == WallpaperKind.ANIMATED_IMAGE -> "ANIMATED IMAGE"
            item.kind == WallpaperKind.PHOTO -> "LIVING PHOTO"
            !item.builtIn -> "CUSTOM REMIX"
            else -> item.shaderKind.tierLabel
        }
        val badgeTone: ColorProducer = when {
            item.kind == WallpaperKind.VIDEO -> ColorProducer { AetherColors.Cyan }
            item.kind != WallpaperKind.SHADER -> ColorProducer { AetherColors.Violet }
            item.shaderKind.tierLabel == "DEEP FIELD" ||
                item.shaderKind.tierLabel == "VOYAGE EDITION" -> ColorProducer { accent.primary }
            item.shaderKind.tierLabel == "CABINET OF WONDERS" -> ColorProducer { AetherColors.Violet }
            item.shaderKind.isComplexShowcase -> ColorProducer { AetherColors.Champagne }
            else -> ColorProducer { AetherColors.Violet }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .tintedGlass(Pill, fillAlpha = 0.14f, rimAlpha = 0.42f, tint = badgeTone)
                    .padding(horizontal = 9.dp, vertical = 3.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Canvas(Modifier.size(width = 12.dp, height = 2.5.dp)) {
                    drawRoundRect(badgeTone(), cornerRadius = CornerRadius(size.height / 2f))
                }
                TintedText(
                    text = badgeText,
                    color = badgeTone,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.25.sp
                )
            }
            if (inUse != null) StatusBadge(text = inUse.label, toneColor = inUse.tone, glow = true)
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
                onClick = onOpenEditor,
                modifier = Modifier.weight(1f)
            )
            val tone = inUse?.tone ?: AetherColors.TextPrimary
            Row(
                modifier = Modifier
                    .height(52.dp)
                    .tactilePress(onClick = onApply)
                    .glass(
                        radius = 19.dp,
                        rim = {
                            val rim = if (inUse != null) tone.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.26f)
                            SolidColor(rim)
                        }
                    ) {
                        if (inUse != null) Brush.linearGradient(
                            listOf(tone.copy(alpha = 0.24f), tone.copy(alpha = 0.12f))
                        ) else Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.08f))
                        )
                    }
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (inUse != null) AetherIcon(kind = AetherIconKind.CHECK, tint = tone, size = 16.dp)
                Text(
                    text = inUse?.shortLabel ?: "Apply",
                    color = tone,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun DeckHeader(count: Int, onBrowseAll: () -> Unit) {
    val accent = LocalAetherAccent.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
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
            TintedText(
                text = count.toString(),
                color = { accent.primary },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                tabular = true,
                modifier = Modifier
                    .tintedGlass(Pill, fillAlpha = 0.14f, rimAlpha = 0.32f) { accent.primary }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }

        Row(
            modifier = Modifier
                .tactilePress(onClick = onBrowseAll)
                .glass(Pill, rim = {
                    val rim = accent.primary.copy(alpha = 0.34f)
                    SolidColor(rim)
                }) { SolidColor(Color.White.copy(alpha = 0.08f)) }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AetherIcon(AetherIconKind.GRID, { accent.primary }, 13.dp)
            TintedText(
                text = "Browse all",
                color = { accent.primary },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun Vault(
    wallpapers: List<WallpaperConfig>,
    selectedId: String,
    inUse: (WallpaperConfig) -> InUse?,
    onPick: (WallpaperConfig) -> Unit,
    onClose: () -> Unit
) {
    val accent = LocalAetherAccent.current
    var activeFilter by remember { mutableStateOf(VaultFilter.ALL) }
    val filters = remember(wallpapers) {
        if (wallpapers.any { !it.builtIn }) VaultFilter.entries else VaultFilter.entries - VaultFilter.CUSTOM
    }
    val items = remember(wallpapers, activeFilter) {
        wallpapers.filter { matchesVaultFilter(it, activeFilter) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouches()
            .background(AetherColors.Obsidian)
            .drawBehind {
                // Soft ambient top glow in the colours of the active wallpaper
                val middle = Offset(size.width / 2f, 110.dp.toPx())
                val reach = 280.dp.toPx()
                drawRect(
                    Brush.radialGradient(
                        listOf(
                            accent.primary.copy(alpha = 0.16f),
                            accent.secondary.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = middle,
                        radius = reach
                    ),
                    size = Size(size.width, middle.y + reach)
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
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
                    text = "${items.size} live designs ready for your screen",
                    color = AetherColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Text(
                text = "Done",
                color = AetherColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .tactilePress(onClick = onClose)
                    .glass(Pill, rim = {
                        Brush.horizontalGradient(
                            listOf(Color.White.copy(alpha = 0.28f), accent.primary.copy(alpha = 0.35f))
                        )
                    }) { SolidColor(Color.White.copy(alpha = 0.11f)) }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            )
        }

        // Instant Category Filter Pills
        val filterState = rememberLazyListState()
        Box(Modifier.padding(bottom = 12.dp)) {
            LazyRow(
                state = filterState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().scrollFade(filterState, Orientation.Horizontal, 40.dp)
            ) {
                items(filters, key = { it.name }) { filter ->
                    FilterPill(filter.label, filter == activeFilter) { activeFilter = filter }
                }
            }
            MoreHint(filterState, Orientation.Horizontal, Modifier.padding(end = 10.dp))
        }

        // Without this the grid stays on the card it showed last, wherever the new list puts it.
        val gridState = rememberLazyGridState()
        LaunchedEffect(activeFilter) { gridState.scrollToItem(0) }
        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 5.dp)
                    .scrollBar(gridState, top = 6.dp, bottom = 12.dp)
                    .padding(start = 5.dp)
            ) {
                gridItems(items, key = { it.id }, contentType = { "card" }) { item ->
                    WallpaperGridCard(
                        item = item,
                        selected = item.id == selectedId,
                        inUse = inUse(item),
                        onClick = { onPick(item) },
                        modifier = Modifier.animateItem(placementSpec = AetherMotion.spatialGlide())
                    )
                }
            }
            MoreHint(
                gridState, Orientation.Vertical, Modifier.padding(bottom = 14.dp),
                label = "More wallpapers", onlyAtStart = true
            )
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalAetherAccent.current
    val on = animateFloatAsState(if (selected) 1f else 0f, label = "filterPill")
    TintedText(
        text = label,
        color = { mix(AetherColors.TextSecondary, Color.White, on.value) },
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .semantics { this.selected = selected }
            .tactilePress(pressedScale = 0.94f, onClick = onClick)
            .glass(Pill, rim = {
                val rim = mix(
                    Color.White.copy(alpha = 0.12f), accent.primary.copy(alpha = 0.65f), on.value
                )
                SolidColor(rim)
            }) {
                val fill = mix(
                    Color.White.copy(alpha = 0.07f), accent.primary.copy(alpha = 0.22f), on.value
                )
                SolidColor(fill)
            }
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

/** Rim of a card that crosses over to the colours of its palette as it becomes the selected one. */
private fun Modifier.cardRim(radius: Dp, colors: List<Color>, quietTop: Float, on: () -> Float) = drawWithCache {
    val chosen = Brush.linearGradient(colors)
    val quiet = Brush.linearGradient(listOf(Color.White.copy(alpha = quietTop), Color.White.copy(alpha = 0.065f)))
    onDrawWithContent {
        drawContent()
        val part = on().coerceIn(0f, 1f)
        val line = lerp(1f, 2f, part).dp.toPx()
        val at = Offset(line / 2f, line / 2f)
        val inner = Size(size.width - line, size.height - line)
        val corner = CornerRadius(radius.toPx() - line / 2f)
        val stroke = Stroke(line)
        if (part < 1f) drawRoundRect(quiet, at, inner, corner, alpha = 1f - part, style = stroke)
        if (part > 0f) drawRoundRect(chosen, at, inner, corner, alpha = part, style = stroke)
    }
}

@Composable
private fun WallpaperGridCard(
    item: WallpaperConfig,
    selected: Boolean,
    inUse: InUse?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = remember(item.paletteId) { PalettePreset.byId(item.paletteId) }
    val rim = remember(palette) {
        listOf(Color(palette.primaryHex), Color(palette.secondaryHex), Color(palette.accentHex))
    }
    val on = animateFloatAsState(if (selected) 1f else 0f, label = "gridCard")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .semantics { this.selected = selected }
            .tactilePress(pressedScale = 0.965f, onClick = onClick)
            .cardRim(24.dp, rim, quietTop = 0.20f) { on.value }
            .clip(RoundedCornerShape(24.dp))
    ) {
        WallpaperThumbImage(config = item, modifier = Modifier.fillMaxSize())

        if (inUse != null) {
            StatusBadge(
                text = inUse.shortLabel,
                toneColor = inUse.tone,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
            )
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
            Text(
                text = pillLabel,
                color = pillTint,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .glass(Pill, fill = Color(0xB5050710), rim = pillTint.copy(alpha = 0.48f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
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
            PaletteDots(palette, dot = 7.dp, gap = 4.dp)
        }
    }
}

@Composable
private fun WallpaperCarouselCard(
    item: WallpaperConfig,
    selected: Boolean,
    inUse: InUse?,
    onClick: () -> Unit
) {
    val palette = remember(item.paletteId) { PalettePreset.byId(item.paletteId) }
    val rim = remember(palette) {
        listOf(Color(palette.primaryHex), Color.White.copy(alpha = 0.72f), Color(palette.secondaryHex))
    }
    val on = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = AetherMotion.spatialSnap(),
        label = "carouselCard"
    )

    Box(
        modifier = Modifier
            .width(114.dp)
            .fillMaxHeight()
            .semantics { this.selected = selected }
            .graphicsLayer {
                val size = lerp(0.93f, 1f, on.value)
                scaleX = size
                scaleY = size
                translationY = lerp(2f, -3f, on.value).dp.toPx()
            }
            .tactilePress(pressedScale = 0.95f, onClick = onClick)
            .cardRim(23.dp, rim, quietTop = 0.18f) { on.value }
            .clip(RoundedCornerShape(23.dp))
            .drawWithCache {
                onDrawWithContent {
                    drawContent()
                    // A thin veil in the colour of the deck looks like transparency and needs no extra layer.
                    drawRect(DeckColor.copy(alpha = 0.12f * (1f - on.value.coerceIn(0f, 1f))))
                }
            }
    ) {
        WallpaperThumbImage(config = item, modifier = Modifier.fillMaxSize())

        if (inUse != null) {
            Text(
                text = inUse.shortLabel,
                color = inUse.tone,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .glass(Pill, fill = Color(0xC805060C), rim = inUse.tone.copy(alpha = 0.68f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        } else if (item.kind != WallpaperKind.SHADER) {
            AetherIcon(
                kind = if (item.kind == WallpaperKind.VIDEO) AetherIconKind.VIDEO else AetherIconKind.PHOTO,
                tint = Color.White,
                size = 11.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .glass(Pill, fill = Color(0xA605060C))
                    .padding(5.dp)
            )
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
            PaletteDots(palette, dot = 6.dp, gap = 3.dp)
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
                    .tintedGlass(Pill, fillAlpha = 0.16f, rimAlpha = 0.48f) { accent.primary },
                contentAlignment = Alignment.Center
            ) {
                AetherIcon(kind = AetherIconKind.PLUS, tint = { accent.primary }, size = 18.dp)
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
