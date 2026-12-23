package com.aether.livewall.model

enum class ShaderKind(
    val id: String,
    val defaultTitle: String,
    val shortLabel: String,
    val subtitle: String,
    val isComplexShowcase: Boolean,
    val tierLabel: String,
    val defaultPaletteId: String
) {
    AETHER_SANCTUARY(
        id = "aether_sanctuary",
        defaultTitle = "Aether Sanctuary",
        shortLabel = "Sanctuary",
        subtitle = "Volumetric nebula, eclipse prism core & orbital rings",
        isComplexShowcase = true,
        tierLabel = "FLAGSHIP SHOWCASE",
        defaultPaletteId = "celestial"
    ),
    GARGANTUA(
        id = "gargantua",
        defaultTitle = "Gargantua",
        shortLabel = "Black Hole",
        subtitle = "Relativistic black hole, lensed accretion disk & photon ring",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "event_horizon"
    ),
    ASTRAL_MEDUSA(
        id = "astral_medusa",
        defaultTitle = "Astral Medusa",
        shortLabel = "Medusa",
        subtitle = "Bioluminescent glass jellyfish with flowing silk tentacles",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "abyssal"
    ),
    SHATTERED_PRISM(
        id = "shattered_prism",
        defaultTitle = "Shattered Prism",
        shortLabel = "Prism 3D",
        subtitle = "Ray-traced 3D crystal monolith, shards & spectral dispersion",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "diamond"
    ),
    NEON_RAIN(
        id = "neon_rain",
        defaultTitle = "Neon Rain",
        shortLabel = "Neon Rain",
        subtitle = "Rainy night glass refracting soft city bokeh & sliding drops",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "neon_noir"
    ),
    GILDED_KINTSUGI(
        id = "gilded_kintsugi",
        defaultTitle = "Gilded Kintsugi",
        shortLabel = "Kintsugi",
        subtitle = "Sculpted volcanic obsidian marble veined with molten gold",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "kintsugi"
    ),
    SILK_AURORA(
        id = "silk_aurora",
        defaultTitle = "Silk Aurora",
        shortLabel = "Aurora",
        subtitle = "Minimal luminous ribbons drifting across velvet dark",
        isComplexShowcase = false,
        tierLabel = "MINIMAL MOTION",
        defaultPaletteId = "aurora"
    ),
    LIQUID_OBSIDIAN(
        id = "liquid_obsidian",
        defaultTitle = "Liquid Obsidian",
        shortLabel = "Obsidian",
        subtitle = "Dark mercury ripples with iridescent rim contours",
        isComplexShowcase = false,
        tierLabel = "MINIMAL MOTION",
        defaultPaletteId = "titanium"
    ),
    MIRROR_PINES(
        id = "mirror_pines",
        defaultTitle = "Mirror Pines",
        shortLabel = "Pines",
        subtitle = "Moonlit ridges mirrored in a rippling alpine lake",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "alpine"
    ),
    GLASSWING(
        id = "glasswing",
        defaultTitle = "Glasswing",
        shortLabel = "Glasswing",
        subtitle = "A butterfly with stained-glass wings in a shower of light",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "morpho"
    ),
    EMBER_LOTUS(
        id = "ember_lotus",
        defaultTitle = "Ember Lotus",
        shortLabel = "Lotus",
        subtitle = "Silk petals unfold in slow waves around a golden heart",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "peony"
    ),
    KOI_CURRENT(
        id = "koi_current",
        defaultTitle = "Koi Current",
        shortLabel = "Koi",
        subtitle = "Two koi circle beneath sunlit ripples and lily pads",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "lagoon"
    ),
    GLOWCAP_GROVE(
        id = "glowcap_grove",
        defaultTitle = "Glowcap Grove",
        shortLabel = "Glowcaps",
        subtitle = "Lantern mushrooms and drifting golden spores",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "foxfire"
    ),
    CARINA_CLIFFS(
        id = "carina_cliffs",
        defaultTitle = "Carina Cliffs",
        shortLabel = "Carina",
        subtitle = "Star-forming nebula spires, ionized rims & newborn supergiants",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "carina"
    ),
    SOVEREIGN_RIFT(
        id = "sovereign_rift",
        defaultTitle = "Sovereign Rift",
        shortLabel = "Citadel",
        subtitle = "3D megastructure canyon, reactor conduits & drifting shuttles",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "citadel"
    ),
    KEPLER_DAWN(
        id = "kepler_dawn",
        defaultTitle = "Kepler Dawn",
        shortLabel = "Kepler",
        subtitle = "Earth from orbit: city lights, hurricanes, aurora & sunrise",
        isComplexShowcase = true,
        tierLabel = "SIGNATURE EDITION",
        defaultPaletteId = "kepler"
    ),
    PAPER_BELLOWS(
        id = "paper_bellows",
        defaultTitle = "Paper Bellows",
        shortLabel = "Bellows",
        subtitle = "Miura-folded paper, raking lamplight & breathing pleats",
        isComplexShowcase = true,
        tierLabel = "KINETIC ATELIER",
        defaultPaletteId = "washi"
    ),
    SILK_SPINDLE(
        id = "silk_spindle",
        defaultTitle = "Silk Spindle",
        shortLabel = "Spindle",
        subtitle = "Straight silk threads, turning brass hoops & a woven hourglass",
        isComplexShowcase = true,
        tierLabel = "KINETIC ATELIER",
        defaultPaletteId = "loom"
    ),
    BRASS_CHOIR(
        id = "brass_choir",
        defaultTitle = "Brass Choir",
        shortLabel = "Choir",
        subtitle = "Suspended brass beads, hairline wires & slow choreographed waves",
        isComplexShowcase = true,
        tierLabel = "KINETIC ATELIER",
        defaultPaletteId = "brass"
    ),
    SLIPSTREAM_WARP(
        id = "slipstream_warp",
        defaultTitle = "Slipstream Warp",
        shortLabel = "Slipstream",
        subtitle = "Relativistic hyperdrive tunnel, Doppler star-streaks & bow shock",
        isComplexShowcase = true,
        tierLabel = "VOYAGE EDITION",
        defaultPaletteId = "slipstream"
    ),
    KUIPER_DRIFT(
        id = "kuiper_drift",
        defaultTitle = "Kuiper Drift",
        shortLabel = "Kuiper",
        subtitle = "3D flythrough across tumbling ice asteroids & a ringed giant",
        isComplexShowcase = true,
        tierLabel = "VOYAGE EDITION",
        defaultPaletteId = "kuiper"
    ),
    VEIL_TRANSIT(
        id = "veil_transit",
        defaultTitle = "Veil Transit",
        shortLabel = "Veil",
        subtitle = "Volumetric flight through glowing rose & emerald nebula clouds",
        isComplexShowcase = true,
        tierLabel = "VOYAGE EDITION",
        defaultPaletteId = "veil"
    ),
    BOTTLED_TIDE(
        id = "bottled_tide",
        defaultTitle = "Bottled Tide",
        shortLabel = "Tide",
        subtitle = "A working sea in glass, a tall ship & a circling whale",
        isComplexShowcase = true,
        tierLabel = "CABINET OF WONDERS",
        defaultPaletteId = "mariner"
    ),
    CAPTIVE_STORM(
        id = "captive_storm",
        defaultTitle = "Captive Storm",
        shortLabel = "Storm",
        subtitle = "Plasma globe lightning that reaches for your fingertip",
        isComplexShowcase = true,
        tierLabel = "CABINET OF WONDERS",
        defaultPaletteId = "plasma"
    ),
    MIDNIGHT_TOURBILLON(
        id = "midnight_tourbillon",
        defaultTitle = "Midnight Tourbillon",
        shortLabel = "Tourbillon",
        subtitle = "Meshing gold gears, a breathing hairspring & a one-minute cage",
        isComplexShowcase = true,
        tierLabel = "CABINET OF WONDERS",
        defaultPaletteId = "calibre"
    ),
    BISMUTH_BLOOM(
        id = "bismuth_bloom",
        defaultTitle = "Bismuth Bloom",
        shortLabel = "Bismuth",
        subtitle = "Levitating crystal staircases in molten rainbow oxides",
        isComplexShowcase = true,
        tierLabel = "CABINET OF WONDERS",
        defaultPaletteId = "bismuth"
    ),
    LODESTONE_SPIRE(
        id = "lodestone_spire",
        defaultTitle = "Lodestone Spire",
        shortLabel = "Spire",
        subtitle = "Ferrofluid spikes climbing a black mirror tower",
        isComplexShowcase = true,
        tierLabel = "CABINET OF WONDERS",
        defaultPaletteId = "lodestone"
    ),
    ROCHE_LIMIT(
        id = "roche_limit",
        defaultTitle = "Roche Limit",
        shortLabel = "Roche",
        subtitle = "A black hole unravelling a star into a river of fire",
        isComplexShowcase = true,
        tierLabel = "DEEP FIELD",
        defaultPaletteId = "roche"
    ),
    ROSEN_BRIDGE(
        id = "rosen_bridge",
        defaultTitle = "Rosen Bridge",
        shortLabel = "Wormhole",
        subtitle = "A wormhole with another galaxy burning inside",
        isComplexShowcase = true,
        tierLabel = "DEEP FIELD",
        defaultPaletteId = "rosen"
    ),
    JOVIAN_EYE(
        id = "jovian_eye",
        defaultTitle = "Jovian Eye",
        shortLabel = "Jovian",
        subtitle = "The great storm of a gas giant, turning in low sunlight",
        isComplexShowcase = true,
        tierLabel = "DEEP FIELD",
        defaultPaletteId = "jovian"
    ),
    CORONAL_RAIN(
        id = "coronal_rain",
        defaultTitle = "Coronal Rain",
        shortLabel = "Corona",
        subtitle = "Arches of plasma raining fire back onto a star",
        isComplexShowcase = true,
        tierLabel = "DEEP FIELD",
        defaultPaletteId = "corona"
    ),
    VELA_BEACON(
        id = "vela_beacon",
        defaultTitle = "Vela Beacon",
        shortLabel = "Pulsar",
        subtitle = "A pulsar lighthouse sweeping the ashes of its star",
        isComplexShowcase = true,
        tierLabel = "DEEP FIELD",
        defaultPaletteId = "vela"
    );

    companion object {
        fun fromId(id: String?): ShaderKind =
            entries.firstOrNull { it.id == id } ?: AETHER_SANCTUARY
    }
}

enum class WallpaperKind(val id: String) {
    SHADER("shader"),
    VIDEO("video"),
    ANIMATED_IMAGE("animated_image"),
    PHOTO("photo");

    companion object {
        fun fromId(id: String?): WallpaperKind =
            entries.firstOrNull { it.id == id } ?: SHADER
    }
}

enum class ScaleMode(val id: String, val label: String) {
    FILL("fill", "Fill screen"),
    FIT("fit", "Fit whole frame");

    companion object {
        fun fromId(id: String?): ScaleMode =
            entries.firstOrNull { it.id == id } ?: FILL
    }
}

enum class FrameRateMode(val id: String, val label: String, val targetFps: Int, val note: String) {
    SAVER("saver", "30 fps", 30, "Battery saver"),
    BALANCED("balanced", "60 fps", 60, "Balanced"),
    ULTRA("ultra", "120 fps", 120, "High motion");

    companion object {
        fun fromId(id: String?): FrameRateMode =
            entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class ShaderQuality(val id: String, val label: String, val scale: Float, val note: String) {
    ECO("eco", "Eco", 0.55f, "Up to 55%"),
    SMART("smart", "Smart", 0.75f, "Up to 75%"),
    NATIVE("native", "Native", 1.0f, "Up to 100%");

    companion object {
        fun fromId(id: String?): ShaderQuality =
            entries.firstOrNull { it.id == id } ?: SMART
    }
}

data class PalettePreset(
    val id: String,
    val name: String,
    val backgroundHex: Long,
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentHex: Long
) {
    fun bgRgb(): FloatArray = hexToRgb(backgroundHex)
    fun primaryRgb(): FloatArray = hexToRgb(primaryHex)
    fun secondaryRgb(): FloatArray = hexToRgb(secondaryHex)
    fun accentRgb(): FloatArray = hexToRgb(accentHex)

    companion object {
        val ALL: List<PalettePreset> = listOf(
            PalettePreset(
                id = "celestial",
                name = "Celestial",
                backgroundHex = 0xFF02030AL,
                primaryHex = 0xFF5CE1E6L,
                secondaryHex = 0xFF8B6BFFL,
                accentHex = 0xFFF6D28BL
            ),
            PalettePreset(
                id = "event_horizon",
                name = "Horizon",
                backgroundHex = 0xFF010104L,
                primaryHex = 0xFFFFB85CL,
                secondaryHex = 0xFFE85A2CL,
                accentHex = 0xFFFFF1D0L
            ),
            PalettePreset(
                id = "abyssal",
                name = "Abyssal",
                backgroundHex = 0xFF01060FL,
                primaryHex = 0xFF42F5E6L,
                secondaryHex = 0xFF3E63FFL,
                accentHex = 0xFFFF7BD5L
            ),
            PalettePreset(
                id = "diamond",
                name = "Diamond",
                backgroundHex = 0xFF03040BL,
                primaryHex = 0xFF72F0FFL,
                secondaryHex = 0xFFB888FFL,
                accentHex = 0xFFFFD0B0L
            ),
            PalettePreset(
                id = "neon_noir",
                name = "Noir",
                backgroundHex = 0xFF03040BL,
                primaryHex = 0xFF33E2FFL,
                secondaryHex = 0xFF9F4BFFL,
                accentHex = 0xFFFF7A9EL
            ),
            PalettePreset(
                id = "kintsugi",
                name = "Kintsugi",
                backgroundHex = 0xFF060608L,
                primaryHex = 0xFFE5B350L,
                secondaryHex = 0xFFA66B28L,
                accentHex = 0xFFFFEAB5L
            ),
            PalettePreset(
                id = "aurora",
                name = "Borealis",
                backgroundHex = 0xFF02080BL,
                primaryHex = 0xFF38E8B0L,
                secondaryHex = 0xFF4FB8FFL,
                accentHex = 0xFFC084FCL
            ),
            PalettePreset(
                id = "titanium",
                name = "Titanium",
                backgroundHex = 0xFF040508L,
                primaryHex = 0xFFDCE7F7L,
                secondaryHex = 0xFF6B8FBFL,
                accentHex = 0xFFE8C88CL
            ),
            PalettePreset(
                id = "eclipse",
                name = "Eclipse",
                backgroundHex = 0xFF060304L,
                primaryHex = 0xFFFF9E44L,
                secondaryHex = 0xFFE85275L,
                accentHex = 0xFFFFE4A8L
            ),
            PalettePreset(
                id = "velvet",
                name = "Velvet",
                backgroundHex = 0xFF06020AL,
                primaryHex = 0xFFF472B6L,
                secondaryHex = 0xFF7B85FCL,
                accentHex = 0xFFFCD3B5L
            ),
            PalettePreset(
                id = "alpine",
                name = "Alpine",
                backgroundHex = 0xFF01050EL,
                primaryHex = 0xFF4DE4CBL,
                secondaryHex = 0xFF3659CDL,
                accentHex = 0xFFFFC579L
            ),
            PalettePreset(
                id = "morpho",
                name = "Morpho",
                backgroundHex = 0xFF020315L,
                primaryHex = 0xFF26DDFBL,
                secondaryHex = 0xFF5F38FFL,
                accentHex = 0xFFFFD698L
            ),
            PalettePreset(
                id = "peony",
                name = "Peony",
                backgroundHex = 0xFF0D020DL,
                primaryHex = 0xFFFF426FL,
                secondaryHex = 0xFF9031DCL,
                accentHex = 0xFFFFB63CL
            ),
            PalettePreset(
                id = "lagoon",
                name = "Lagoon",
                backgroundHex = 0xFF010A0CL,
                primaryHex = 0xFFFF501DL,
                secondaryHex = 0xFF17C5BCL,
                accentHex = 0xFFFFE4B1L
            ),
            PalettePreset(
                id = "foxfire",
                name = "Foxfire",
                backgroundHex = 0xFF030909L,
                primaryHex = 0xFFFFA442L,
                secondaryHex = 0xFF14C38AL,
                accentHex = 0xFFFFF286L
            ),
            PalettePreset(
                id = "carina",
                name = "Carina",
                backgroundHex = 0xFF02030AL,
                primaryHex = 0xFF3AE2E8L,
                secondaryHex = 0xFFE85A6BL,
                accentHex = 0xFFFFECC4L
            ),
            PalettePreset(
                id = "citadel",
                name = "Citadel",
                backgroundHex = 0xFF030408L,
                primaryHex = 0xFF7AA9DFL,
                secondaryHex = 0xFFFF3D5AL,
                accentHex = 0xFFEBF4FFL
            ),
            PalettePreset(
                id = "kepler",
                name = "Kepler",
                backgroundHex = 0xFF010308L,
                primaryHex = 0xFF2E9EFFL,
                secondaryHex = 0xFF36F0B4L,
                accentHex = 0xFFFFC466L
            ),
            PalettePreset(
                id = "washi",
                name = "Washi",
                backgroundHex = 0xFF0C0A0AL,
                primaryHex = 0xFFFFB86BL,
                secondaryHex = 0xFF5B7CFFL,
                accentHex = 0xFFFFF4E4L
            ),
            PalettePreset(
                id = "loom",
                name = "Loom",
                backgroundHex = 0xFF05050BL,
                primaryHex = 0xFFFF5A4AL,
                secondaryHex = 0xFF4A63FFL,
                accentHex = 0xFFFFD98CL
            ),
            PalettePreset(
                id = "brass",
                name = "Brass",
                backgroundHex = 0xFF06090AL,
                primaryHex = 0xFFD9A24AL,
                secondaryHex = 0xFF1C6B63L,
                accentHex = 0xFFFFE6B8L
            ),
            PalettePreset(
                id = "slipstream",
                name = "Slipstream",
                backgroundHex = 0xFF01030AL,
                primaryHex = 0xFF38E8FFL,
                secondaryHex = 0xFF7E5BFFL,
                accentHex = 0xFFFFF2D8L
            ),
            PalettePreset(
                id = "kuiper",
                name = "Kuiper",
                backgroundHex = 0xFF020308L,
                primaryHex = 0xFF6CE5FFL,
                secondaryHex = 0xFFFF8F4CL,
                accentHex = 0xFFF4FAFFL
            ),
            PalettePreset(
                id = "veil",
                name = "Veil",
                backgroundHex = 0xFF020209L,
                primaryHex = 0xFFFF6B9DL,
                secondaryHex = 0xFF36E5C8L,
                accentHex = 0xFFFFE8A8L
            ),
            PalettePreset(
                id = "mariner",
                name = "Mariner",
                backgroundHex = 0xFF020709L,
                primaryHex = 0xFF2FD6C8L,
                secondaryHex = 0xFF14477EL,
                accentHex = 0xFFFFC27AL
            ),
            PalettePreset(
                id = "plasma",
                name = "Plasma",
                backgroundHex = 0xFF05020CL,
                primaryHex = 0xFFFF6FB5L,
                secondaryHex = 0xFF6B4BFFL,
                accentHex = 0xFFFFE6F4L
            ),
            PalettePreset(
                id = "calibre",
                name = "Calibre",
                backgroundHex = 0xFF03060FL,
                primaryHex = 0xFFE8A866L,
                secondaryHex = 0xFF2B55C4L,
                accentHex = 0xFFFFE9CCL
            ),
            PalettePreset(
                id = "bismuth",
                name = "Bismuth",
                backgroundHex = 0xFF08050EL,
                primaryHex = 0xFFFF5FA8L,
                secondaryHex = 0xFF19C3C9L,
                accentHex = 0xFFFFD36AL
            ),
            PalettePreset(
                id = "lodestone",
                name = "Lodestone",
                backgroundHex = 0xFF04060AL,
                primaryHex = 0xFF33D2FFL,
                secondaryHex = 0xFFFF4F7DL,
                accentHex = 0xFFF3F8FFL
            ),
            PalettePreset(
                id = "roche",
                name = "Roche",
                backgroundHex = 0xFF020207L,
                primaryHex = 0xFF4FA8FFL,
                secondaryHex = 0xFFFF7A3CL,
                accentHex = 0xFFFFF0D8L
            ),
            PalettePreset(
                id = "rosen",
                name = "Rosen",
                backgroundHex = 0xFF02030AL,
                primaryHex = 0xFF6E9BFFL,
                secondaryHex = 0xFFFF5A84L,
                accentHex = 0xFFFFD09AL
            ),
            PalettePreset(
                id = "jovian",
                name = "Jovian",
                backgroundHex = 0xFF030406L,
                primaryHex = 0xFFE7AE80L,
                secondaryHex = 0xFFB4432CL,
                accentHex = 0xFFFFEACAL
            ),
            PalettePreset(
                id = "corona",
                name = "Corona",
                backgroundHex = 0xFF060203L,
                primaryHex = 0xFFFF8A26L,
                secondaryHex = 0xFFC8300FL,
                accentHex = 0xFFFFE6A6L
            ),
            PalettePreset(
                id = "vela",
                name = "Vela",
                backgroundHex = 0xFF02030AL,
                primaryHex = 0xFF48C2FFL,
                secondaryHex = 0xFFFF6430L,
                accentHex = 0xFFFFF1DCL
            )
        )

        fun byId(id: String?): PalettePreset =
            ALL.firstOrNull { it.id == id } ?: ALL.first()

        private fun hexToRgb(argb: Long): FloatArray = floatArrayOf(
            ((argb shr 16) and 0xFFL) / 255f,
            ((argb shr 8) and 0xFFL) / 255f,
            (argb and 0xFFL) / 255f
        )
    }
}

data class WallpaperConfig(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val kind: WallpaperKind = WallpaperKind.SHADER,
    val builtIn: Boolean = false,
    val shaderKind: ShaderKind = ShaderKind.AETHER_SANCTUARY,
    val paletteId: String = "celestial",
    val mediaPath: String? = null,
    val mediaThumbPath: String? = null,
    val mediaWidth: Int = 0,
    val mediaHeight: Int = 0,
    val mediaDurationMs: Long = 0L,
    val mediaSizeBytes: Long = 0L,
    val speed: Float = 1.0f,
    val intensity: Float = 1.0f,
    val dim: Float = 0.08f,
    val vignette: Float = 0.25f,
    val parallax: Float = 0.7f,
    val scaleMode: ScaleMode = ScaleMode.FILL,
    val cropOffsetX: Float = 0.5f,
    val cropOffsetY: Float = 0.5f,
    val posX: Float = 0.0f,
    val posY: Float = 0.0f,
    val zoom: Float = 1.0f,
    val touchRipples: Boolean = true,
    val createdAtMs: Long = 0L
)

enum class ApplyTarget(val label: String, val description: String) {
    BOTH("Home & Lock screen", "Show this wallpaper everywhere"),
    HOME("Home screen only", "Keep your separate lock screen"),
    LOCK("Lock screen only", "Keep your current home screen")
}

data class AppPreferences(
    val activeWallpaperId: String = BuiltInWallpapers.SANCTUARY_ID,
    val lockWallpaperId: String? = null, // null = match Home screen
    val frameRateMode: FrameRateMode = FrameRateMode.BALANCED,
    val shaderQuality: ShaderQuality = ShaderQuality.SMART,
    val pauseOnPowerSaver: Boolean = true,
    val adaptiveThermal: Boolean = true,
    val tiltParallaxEnabled: Boolean = true,
    val swipeParallaxEnabled: Boolean = true,
    val globalTouchRipples: Boolean = true,
    val showClockOverlayInPreview: Boolean = true
) {
    val effectiveLockWallpaperId: String
        get() = lockWallpaperId ?: activeWallpaperId
}

object BuiltInWallpapers {
    const val SANCTUARY_ID = "builtin_aether_sanctuary"
    const val GARGANTUA_ID = "builtin_gargantua"
    const val MEDUSA_ID = "builtin_astral_medusa"
    const val PRISM_ID = "builtin_shattered_prism"
    const val NEON_RAIN_ID = "builtin_neon_rain"
    const val KINTSUGI_ID = "builtin_gilded_kintsugi"
    const val AURORA_ID = "builtin_silk_aurora"
    const val OBSIDIAN_ID = "builtin_liquid_obsidian"
    const val CARINA_ID = "builtin_carina_cliffs"
    const val SOVEREIGN_ID = "builtin_sovereign_rift"
    const val KEPLER_ID = "builtin_kepler_dawn"
    const val PAPER_BELLOWS_ID = "builtin_paper_bellows"
    const val SILK_SPINDLE_ID = "builtin_silk_spindle"
    const val BRASS_CHOIR_ID = "builtin_brass_choir"
    const val SLIPSTREAM_ID = "builtin_slipstream_warp"
    const val KUIPER_ID = "builtin_kuiper_drift"
    const val VEIL_ID = "builtin_veil_transit"
    const val BOTTLED_TIDE_ID = "builtin_bottled_tide"
    const val CAPTIVE_STORM_ID = "builtin_captive_storm"
    const val MIDNIGHT_TOURBILLON_ID = "builtin_midnight_tourbillon"
    const val BISMUTH_BLOOM_ID = "builtin_bismuth_bloom"
    const val LODESTONE_SPIRE_ID = "builtin_lodestone_spire"
    const val ROCHE_LIMIT_ID = "builtin_roche_limit"
    const val ROSEN_BRIDGE_ID = "builtin_rosen_bridge"
    const val JOVIAN_EYE_ID = "builtin_jovian_eye"
    const val CORONAL_RAIN_ID = "builtin_coronal_rain"
    const val VELA_BEACON_ID = "builtin_vela_beacon"

    private fun naturePreset(shader: ShaderKind) = WallpaperConfig(
        id = "builtin_${shader.id}",
        title = shader.defaultTitle,
        subtitle = shader.subtitle,
        builtIn = true,
        shaderKind = shader,
        paletteId = shader.defaultPaletteId,
        dim = 0.04f,
        parallax = 0.8f
    )

    val ALL: List<WallpaperConfig> = listOf(
        WallpaperConfig(
            id = SANCTUARY_ID,
            title = "Aether Sanctuary",
            subtitle = "Celestial nebula, eclipse prism core & orbital rings",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.AETHER_SANCTUARY,
            paletteId = "celestial",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.05f,
            vignette = 0.24f,
            parallax = 0.8f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = GARGANTUA_ID,
            title = "Gargantua",
            subtitle = "Relativistic black hole, lensed accretion disk & photon ring",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.GARGANTUA,
            paletteId = "event_horizon",
            speed = 0.95f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.26f,
            parallax = 0.82f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = MEDUSA_ID,
            title = "Astral Medusa",
            subtitle = "Bioluminescent glass jellyfish with flowing silk tentacles",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.ASTRAL_MEDUSA,
            paletteId = "abyssal",
            speed = 1.0f,
            intensity = 1.06f,
            dim = 0.04f,
            vignette = 0.22f,
            parallax = 0.8f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = PRISM_ID,
            title = "Shattered Prism",
            subtitle = "Ray-traced 3D crystal monolith, shards & dispersion",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.SHATTERED_PRISM,
            paletteId = "diamond",
            speed = 1.0f,
            intensity = 1.04f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.9f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = NEON_RAIN_ID,
            title = "Neon Rain",
            subtitle = "Rainy night glass refracting soft city bokeh & drops",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.NEON_RAIN,
            paletteId = "neon_noir",
            speed = 1.0f,
            intensity = 1.08f,
            dim = 0.05f,
            vignette = 0.28f,
            parallax = 0.72f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = KINTSUGI_ID,
            title = "Gilded Kintsugi",
            subtitle = "Volcanic obsidian marble veined with molten gold",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.GILDED_KINTSUGI,
            paletteId = "kintsugi",
            speed = 0.95f,
            intensity = 1.08f,
            dim = 0.04f,
            vignette = 0.22f,
            parallax = 0.78f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = AURORA_ID,
            title = "Silk Aurora",
            subtitle = "Flowing iridescent light ribbons on deep obsidian",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.SILK_AURORA,
            paletteId = "aurora",
            speed = 1.0f,
            intensity = 1.0f,
            dim = 0.05f,
            vignette = 0.2f,
            parallax = 0.65f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = OBSIDIAN_ID,
            title = "Liquid Obsidian",
            subtitle = "Dark mercury waves with crisp luminous contours",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.LIQUID_OBSIDIAN,
            paletteId = "titanium",
            speed = 0.9f,
            intensity = 1.0f,
            dim = 0.04f,
            vignette = 0.28f,
            parallax = 0.7f,
            touchRipples = true
        ),
        naturePreset(ShaderKind.MIRROR_PINES),
        naturePreset(ShaderKind.GLASSWING),
        naturePreset(ShaderKind.EMBER_LOTUS),
        naturePreset(ShaderKind.KOI_CURRENT),
        naturePreset(ShaderKind.GLOWCAP_GROVE),
        WallpaperConfig(
            id = CARINA_ID,
            title = "Carina Cliffs",
            subtitle = "Star-forming nebula spires, ionized rims & newborn supergiants",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.CARINA_CLIFFS,
            paletteId = "carina",
            speed = 1.0f,
            intensity = 1.06f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = SOVEREIGN_ID,
            title = "Sovereign Rift",
            subtitle = "3D megastructure canyon, reactor conduits & drifting shuttles",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.SOVEREIGN_RIFT,
            paletteId = "citadel",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.26f,
            parallax = 0.90f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = KEPLER_ID,
            title = "Kepler Dawn",
            subtitle = "Earth from orbit: city lights, hurricanes, aurora & sunrise",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.KEPLER_DAWN,
            paletteId = "kepler",
            speed = 1.0f,
            intensity = 1.06f,
            dim = 0.04f,
            vignette = 0.22f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = PAPER_BELLOWS_ID,
            title = "Paper Bellows",
            subtitle = "Miura-folded paper, raking lamplight & breathing pleats",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.PAPER_BELLOWS,
            paletteId = "washi",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = SILK_SPINDLE_ID,
            title = "Silk Spindle",
            subtitle = "Straight silk threads, turning brass hoops & a woven hourglass",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.SILK_SPINDLE,
            paletteId = "loom",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.22f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = BRASS_CHOIR_ID,
            title = "Brass Choir",
            subtitle = "Suspended brass beads, hairline wires & slow choreographed waves",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.BRASS_CHOIR,
            paletteId = "brass",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = SLIPSTREAM_ID,
            title = "Slipstream Warp",
            subtitle = "Relativistic hyperdrive tunnel, Doppler star-streaks & bow shock",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.SLIPSTREAM_WARP,
            paletteId = "slipstream",
            speed = 1.0f,
            intensity = 1.06f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.88f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = KUIPER_ID,
            title = "Kuiper Drift",
            subtitle = "3D flythrough across tumbling ice asteroids & a ringed giant",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.KUIPER_DRIFT,
            paletteId = "kuiper",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.90f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = VEIL_ID,
            title = "Veil Transit",
            subtitle = "Volumetric flight through glowing rose & emerald nebula clouds",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.VEIL_TRANSIT,
            paletteId = "veil",
            speed = 1.0f,
            intensity = 1.06f,
            dim = 0.04f,
            vignette = 0.22f,
            parallax = 0.88f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = BOTTLED_TIDE_ID,
            title = "Bottled Tide",
            subtitle = "A working sea in glass, a tall ship & a circling whale",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.BOTTLED_TIDE,
            paletteId = "mariner",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = CAPTIVE_STORM_ID,
            title = "Captive Storm",
            subtitle = "Plasma globe lightning that reaches for your fingertip",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.CAPTIVE_STORM,
            paletteId = "plasma",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = MIDNIGHT_TOURBILLON_ID,
            title = "Midnight Tourbillon",
            subtitle = "Meshing gold gears, a breathing hairspring & a one-minute cage",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.MIDNIGHT_TOURBILLON,
            paletteId = "calibre",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = BISMUTH_BLOOM_ID,
            title = "Bismuth Bloom",
            subtitle = "Levitating crystal staircases in molten rainbow oxides",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.BISMUTH_BLOOM,
            paletteId = "bismuth",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = LODESTONE_SPIRE_ID,
            title = "Lodestone Spire",
            subtitle = "Ferrofluid spikes climbing a black mirror tower",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.LODESTONE_SPIRE,
            paletteId = "lodestone",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = ROCHE_LIMIT_ID,
            title = "Roche Limit",
            subtitle = "A black hole unravelling a star into a river of fire",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.ROCHE_LIMIT,
            paletteId = "roche",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = ROSEN_BRIDGE_ID,
            title = "Rosen Bridge",
            subtitle = "A wormhole with another galaxy burning inside",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.ROSEN_BRIDGE,
            paletteId = "rosen",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = JOVIAN_EYE_ID,
            title = "Jovian Eye",
            subtitle = "The great storm of a gas giant, turning in low sunlight",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.JOVIAN_EYE,
            paletteId = "jovian",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = CORONAL_RAIN_ID,
            title = "Coronal Rain",
            subtitle = "Arches of plasma raining fire back onto a star",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.CORONAL_RAIN,
            paletteId = "corona",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        ),
        WallpaperConfig(
            id = VELA_BEACON_ID,
            title = "Vela Beacon",
            subtitle = "A pulsar lighthouse sweeping the ashes of its star",
            kind = WallpaperKind.SHADER,
            builtIn = true,
            shaderKind = ShaderKind.VELA_BEACON,
            paletteId = "vela",
            speed = 1.0f,
            intensity = 1.05f,
            dim = 0.04f,
            vignette = 0.24f,
            parallax = 0.85f,
            touchRipples = true
        )
    )

    /** Every design with the user's saved changes. Captions cannot be edited, so they follow the installed version. */
    fun withSaved(saved: Map<String, WallpaperConfig>): List<WallpaperConfig> =
        ALL.map { saved[it.id]?.copy(builtIn = true, subtitle = it.subtitle) ?: it }
}
