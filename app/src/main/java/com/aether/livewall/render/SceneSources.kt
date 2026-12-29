package com.aether.livewall.render

import com.aether.livewall.model.ShaderKind

/**
 * A scene's blurry parts, such as gas and glow. They are drawn first, [divisor] times smaller each way, in
 * 16-bit float, and the scene reads them back as uSoft under its sharp details.
 */
internal class SoftLayer(val divisor: Int, val frag: String)

/** Everything it takes to draw one scene. */
internal class SceneSource(
    val frag: String,
    val vert: String = AetherShaders.FULLSCREEN_VERT,
    val map: SceneMap? = null,
    val soft: SoftLayer? = null,
    /** False for scenes that are soft all over, where the plain final pass looks the same. */
    val sharp: Boolean = true
)

internal fun sceneSource(kind: ShaderKind): SceneSource = when (kind) {
    ShaderKind.AETHER_SANCTUARY -> SceneSource(
        AetherShaders.SANCTUARY_FRAG,
        vert = AetherShaders.SANCTUARY_VERT,
        map = AetherShaders.SANCTUARY_MAP
    )
    ShaderKind.GARGANTUA -> SceneSource(
        AetherMasterShaders.GARGANTUA_FRAG,
        vert = AetherMasterShaders.GARGANTUA_VERT,
        map = AetherMasterShaders.GARGANTUA_MAP
    )
    ShaderKind.ASTRAL_MEDUSA -> SceneSource(AetherMasterShaders.MEDUSA_FRAG, vert = AetherMasterShaders.MEDUSA_VERT)
    ShaderKind.SHATTERED_PRISM -> SceneSource(AetherMasterShaders.PRISM_FRAG, vert = AetherMasterShaders.PRISM_VERT)
    ShaderKind.NEON_RAIN -> SceneSource(AetherMasterShaders.NEON_RAIN_FRAG, soft = AetherMasterShaders.NEON_RAIN_SOFT)
    ShaderKind.GILDED_KINTSUGI -> SceneSource(
        AetherMasterShaders.KINTSUGI_FRAG,
        vert = AetherMasterShaders.KINTSUGI_VERT,
        map = AetherMasterShaders.KINTSUGI_MAP
    )
    ShaderKind.SILK_AURORA -> SceneSource(AetherShaders.AURORA_FRAG, sharp = false)
    ShaderKind.LIQUID_OBSIDIAN -> SceneSource(AetherShaders.OBSIDIAN_FRAG)
    ShaderKind.MIRROR_PINES -> SceneSource(NatureShaders.MIRROR_PINES_FRAG, map = NatureShaders.MIRROR_PINES_MAP)
    ShaderKind.GLASSWING -> SceneSource(NatureShaders.GLASSWING_FRAG)
    ShaderKind.EMBER_LOTUS -> SceneSource(NatureShaders.EMBER_LOTUS_FRAG)
    ShaderKind.KOI_CURRENT -> SceneSource(
        NatureShaders.KOI_CURRENT_FRAG,
        vert = NatureShaders.KOI_CURRENT_VERT,
        map = NatureShaders.KOI_CURRENT_MAP
    )
    ShaderKind.GLOWCAP_GROVE -> SceneSource(NatureShaders.GLOWCAP_GROVE_FRAG)
    ShaderKind.CARINA_CLIFFS -> SceneSource(
        SpaceMasterShaders.CARINA_CLIFFS_FRAG,
        vert = SpaceMasterShaders.CARINA_CLIFFS_VERT,
        map = SpaceMasterShaders.CARINA_CLIFFS_MAP,
        soft = SpaceMasterShaders.CARINA_CLIFFS_SOFT
    )
    ShaderKind.SOVEREIGN_RIFT -> SceneSource(
        SpaceMasterShaders.SOVEREIGN_RIFT_FRAG,
        vert = SpaceMasterShaders.SOVEREIGN_RIFT_VERT,
        map = SpaceMasterShaders.SOVEREIGN_RIFT_MAP
    )
    ShaderKind.KEPLER_DAWN -> SceneSource(
        DeepFieldShaders.KEPLER_DAWN_FRAG,
        vert = DeepFieldShaders.KEPLER_DAWN_VERT,
        map = SceneMaps.KEPLER_DAWN,
        soft = DeepFieldShaders.KEPLER_DAWN_SOFT
    )
    ShaderKind.PAPER_BELLOWS -> SceneSource(
        AtelierShaders.PAPER_BELLOWS_FRAG,
        vert = AtelierShaders.PAPER_BELLOWS_VERT,
        map = AtelierShaders.PAPER_BELLOWS_MAP
    )
    ShaderKind.SILK_SPINDLE -> SceneSource(AtelierShaders.SILK_SPINDLE_FRAG, vert = AtelierShaders.SILK_SPINDLE_VERT)
    ShaderKind.BRASS_CHOIR -> SceneSource(
        AtelierShaders.BRASS_CHOIR_FRAG,
        vert = AtelierShaders.BRASS_CHOIR_VERT,
        soft = AtelierShaders.BRASS_CHOIR_SOFT
    )
    ShaderKind.SLIPSTREAM_WARP -> SceneSource(
        SpaceVoyageShaders.SLIPSTREAM_WARP_FRAG,
        vert = SpaceVoyageShaders.SLIPSTREAM_WARP_VERT,
        soft = SpaceVoyageShaders.SLIPSTREAM_WARP_SOFT
    )
    ShaderKind.KUIPER_DRIFT -> SceneSource(
        SpaceVoyageShaders.KUIPER_DRIFT_FRAG,
        vert = SpaceVoyageShaders.KUIPER_DRIFT_VERT,
        map = SpaceVoyageShaders.KUIPER_DRIFT_MAP
    )
    ShaderKind.VEIL_TRANSIT -> SceneSource(
        SpaceVoyageShaders.VEIL_TRANSIT_FRAG,
        vert = SpaceVoyageShaders.VEIL_TRANSIT_VERT,
        map = SpaceVoyageShaders.VEIL_TRANSIT_MAP,
        soft = SpaceVoyageShaders.VEIL_TRANSIT_SOFT
    )
    ShaderKind.BOTTLED_TIDE -> SceneSource(
        CabinetShaders.BOTTLED_TIDE_FRAG,
        vert = CabinetShaders.BOTTLED_TIDE_VERT,
        map = CabinetShaders.BOTTLED_TIDE_MAP,
        soft = CabinetShaders.BOTTLED_TIDE_SOFT
    )
    ShaderKind.CAPTIVE_STORM -> SceneSource(
        CabinetShaders.CAPTIVE_STORM_FRAG,
        vert = CabinetShaders.CAPTIVE_STORM_VERT,
        soft = CabinetShaders.CAPTIVE_STORM_SOFT
    )
    ShaderKind.MIDNIGHT_TOURBILLON -> SceneSource(
        CabinetShaders.MIDNIGHT_TOURBILLON_FRAG,
        vert = CabinetShaders.MIDNIGHT_TOURBILLON_VERT,
        map = CabinetShaders.MIDNIGHT_TOURBILLON_MAP,
        soft = CabinetShaders.MIDNIGHT_TOURBILLON_SOFT
    )
    ShaderKind.BISMUTH_BLOOM -> SceneSource(
        CabinetShaders.BISMUTH_BLOOM_FRAG,
        vert = CabinetShaders.BISMUTH_BLOOM_VERT,
        map = CabinetShaders.BISMUTH_BLOOM_MAP,
        soft = CabinetShaders.BISMUTH_BLOOM_SOFT
    )
    ShaderKind.LODESTONE_SPIRE -> SceneSource(
        CabinetShaders.LODESTONE_SPIRE_FRAG,
        vert = CabinetShaders.LODESTONE_SPIRE_VERT,
        map = CabinetShaders.LODESTONE_SPIRE_MAP,
        soft = CabinetShaders.LODESTONE_SPIRE_SOFT
    )
    ShaderKind.ROCHE_LIMIT -> SceneSource(
        DeepFieldShaders.ROCHE_LIMIT_FRAG,
        vert = DeepFieldShaders.ROCHE_LIMIT_VERT,
        map = SceneMaps.ROCHE_LIMIT,
        soft = DeepFieldShaders.ROCHE_LIMIT_SOFT
    )
    ShaderKind.ROSEN_BRIDGE -> SceneSource(
        DeepFieldShaders.ROSEN_BRIDGE_FRAG,
        vert = DeepFieldShaders.ROSEN_BRIDGE_VERT,
        map = SceneMaps.ROSEN_BRIDGE
    )
    ShaderKind.JOVIAN_EYE -> SceneSource(
        DeepFieldShaders.JOVIAN_EYE_FRAG,
        vert = DeepFieldShaders.JOVIAN_EYE_VERT,
        map = SceneMaps.JOVIAN_EYE,
        soft = DeepFieldShaders.JOVIAN_EYE_SOFT
    )
    ShaderKind.CORONAL_RAIN -> SceneSource(
        DeepFieldShaders.CORONAL_RAIN_FRAG,
        vert = DeepFieldShaders.CORONAL_RAIN_VERT,
        map = SceneMaps.CORONAL_RAIN
    )
    ShaderKind.VELA_BEACON -> SceneSource(
        DeepFieldShaders.VELA_BEACON_FRAG,
        vert = DeepFieldShaders.VELA_BEACON_VERT,
        map = SceneMaps.VELA_BEACON,
        soft = DeepFieldShaders.VELA_BEACON_SOFT
    )
}
