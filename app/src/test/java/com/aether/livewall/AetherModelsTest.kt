package com.aether.livewall

import com.aether.livewall.model.AppPreferences
import com.aether.livewall.model.ApplyTarget
import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.FrameRateMode
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.ScaleMode
import com.aether.livewall.model.ShaderKind
import com.aether.livewall.model.ShaderQuality
import com.aether.livewall.model.WallpaperKind
import com.aether.livewall.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherModelsTest {

    @Test
    fun builtInCollectionCoversAllEnginesAndResolvesSavedIds() {
        assertEquals(32, BuiltInWallpapers.ALL.size)
        val complex = BuiltInWallpapers.ALL.count { it.shaderKind.isComplexShowcase }
        val simple = BuiltInWallpapers.ALL.count { !it.shaderKind.isComplexShowcase }
        assertEquals(30, complex)
        assertEquals(2, simple)
        assertEquals(
            BuiltInWallpapers.ALL.size,
            BuiltInWallpapers.ALL.map { it.id }.toSet().size
        )
        assertEquals(ShaderKind.entries.toSet(), BuiltInWallpapers.ALL.map { it.shaderKind }.toSet())
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.CARINA_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.SOVEREIGN_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.KEPLER_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.PAPER_BELLOWS_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.SILK_SPINDLE_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.BRASS_CHOIR_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.SLIPSTREAM_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.KUIPER_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.VEIL_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.BOTTLED_TIDE_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.CAPTIVE_STORM_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.MIDNIGHT_TOURBILLON_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.BISMUTH_BLOOM_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.LODESTONE_SPIRE_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.ROCHE_LIMIT_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.ROSEN_BRIDGE_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.JOVIAN_EYE_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.CORONAL_RAIN_ID })
        assertTrue(BuiltInWallpapers.ALL.any { it.id == BuiltInWallpapers.VELA_BEACON_ID })
        for (preset in BuiltInWallpapers.ALL) {
            assertTrue(preset.builtIn)
            assertEquals(WallpaperKind.SHADER, preset.kind)
            assertEquals("builtin_${preset.shaderKind.id}", preset.id)
            assertEquals(preset.shaderKind, ShaderKind.fromId(preset.shaderKind.id))
            assertEquals(preset.shaderKind.defaultPaletteId, preset.paletteId)
            assertEquals(preset.paletteId, PalettePreset.byId(preset.paletteId).id)
        }
    }

    @Test
    fun savedChangesSurviveAnUpdateButCaptionsFollowIt() {
        val now = BuiltInWallpapers.ALL.first { it.id == BuiltInWallpapers.KEPLER_ID }
        val saved = now.copy(title = "My Earth", subtitle = "An older caption", paletteId = "aurora", speed = 0.6f, zoom = 1.3f)
        val all = BuiltInWallpapers.withSaved(mapOf(saved.id to saved, "builtin_retired" to saved))
        assertEquals(BuiltInWallpapers.ALL.map { it.id }, all.map { it.id })
        assertEquals(saved.copy(subtitle = now.subtitle), all.first { it.id == saved.id })
        assertEquals(BuiltInWallpapers.ALL - now, all.filter { it.id != saved.id })
    }

    @Test
    fun savedSceneAndPaletteIdsStayStableAsCollectionsGrow() {
        // Saved wallpapers, overrides and thumbnails refer to these ids: new scenes append only.
        val sceneIds = listOf(
            "aether_sanctuary", "gargantua", "astral_medusa", "shattered_prism", "neon_rain",
            "gilded_kintsugi", "silk_aurora", "liquid_obsidian", "mirror_pines", "glasswing",
            "ember_lotus", "koi_current", "glowcap_grove", "carina_cliffs", "sovereign_rift",
            "kepler_dawn", "paper_bellows", "silk_spindle", "brass_choir",
            "slipstream_warp", "kuiper_drift", "veil_transit",
            "bottled_tide", "captive_storm", "midnight_tourbillon", "bismuth_bloom", "lodestone_spire",
            "roche_limit", "rosen_bridge", "jovian_eye", "coronal_rain", "vela_beacon"
        )
        assertEquals(sceneIds, ShaderKind.entries.map { it.id })
        assertEquals(sceneIds.map { "builtin_$it" }, BuiltInWallpapers.ALL.map { it.id })
        val paletteIds = listOf(
            "celestial", "event_horizon", "abyssal", "diamond", "neon_noir", "kintsugi", "aurora",
            "titanium", "eclipse", "velvet", "alpine", "morpho", "peony", "lagoon", "foxfire",
            "carina", "citadel", "kepler", "washi", "loom", "brass",
            "slipstream", "kuiper", "veil",
            "mariner", "plasma", "calibre", "bismuth", "lodestone",
            "roche", "rosen", "jovian", "corona", "vela"
        )
        assertEquals(paletteIds, PalettePreset.ALL.map { it.id })
        val atelier = listOf(ShaderKind.PAPER_BELLOWS, ShaderKind.SILK_SPINDLE, ShaderKind.BRASS_CHOIR)
        atelier.forEach { kind ->
            assertTrue(kind.isComplexShowcase)
            assertEquals("KINETIC ATELIER", kind.tierLabel)
            assertEquals(kind, ShaderKind.fromId(kind.id))
        }
        assertEquals(3, atelier.map { it.defaultPaletteId }.toSet().size)
        val voyage = listOf(ShaderKind.SLIPSTREAM_WARP, ShaderKind.KUIPER_DRIFT, ShaderKind.VEIL_TRANSIT)
        voyage.forEach { kind ->
            assertTrue(kind.isComplexShowcase)
            assertEquals("VOYAGE EDITION", kind.tierLabel)
            assertEquals(kind, ShaderKind.fromId(kind.id))
        }
        assertEquals(3, voyage.map { it.defaultPaletteId }.toSet().size)
        val cabinet = listOf(
            ShaderKind.BOTTLED_TIDE, ShaderKind.CAPTIVE_STORM, ShaderKind.MIDNIGHT_TOURBILLON,
            ShaderKind.BISMUTH_BLOOM, ShaderKind.LODESTONE_SPIRE
        )
        cabinet.forEach { kind ->
            assertTrue(kind.isComplexShowcase)
            assertEquals("CABINET OF WONDERS", kind.tierLabel)
            assertEquals(kind, ShaderKind.fromId(kind.id))
        }
        assertEquals(5, cabinet.map { it.defaultPaletteId }.toSet().size)
        val deepField = listOf(
            ShaderKind.ROCHE_LIMIT, ShaderKind.ROSEN_BRIDGE, ShaderKind.JOVIAN_EYE,
            ShaderKind.CORONAL_RAIN, ShaderKind.VELA_BEACON
        )
        deepField.forEach { kind ->
            assertTrue(kind.isComplexShowcase)
            assertEquals("DEEP FIELD", kind.tierLabel)
            assertEquals(kind, ShaderKind.fromId(kind.id))
        }
        assertEquals(5, deepField.map { it.defaultPaletteId }.toSet().size)
    }

    @Test
    fun allPalettesHaveNormalizedRgbAndUniqueIds() {
        assertEquals(34, PalettePreset.ALL.size)
        assertEquals(PalettePreset.ALL.size, PalettePreset.ALL.map { it.id }.toSet().size)
        PalettePreset.ALL.forEach { palette ->
            listOf(
                palette.bgRgb(),
                palette.primaryRgb(),
                palette.secondaryRgb(),
                palette.accentRgb()
            ).forEach { rgb ->
                assertEquals(3, rgb.size)
                rgb.forEach { channel ->
                    assertTrue("channel out of 0..1: $channel", channel in 0f..1f)
                }
            }
        }
    }

    @Test
    fun enumFallbacksHandleUnknownIds() {
        assertEquals(ShaderKind.AETHER_SANCTUARY, ShaderKind.fromId("missing"))
        assertEquals(WallpaperKind.SHADER, WallpaperKind.fromId("unknown"))
        assertEquals(ScaleMode.FILL, ScaleMode.fromId("bad"))
        assertEquals(FrameRateMode.BALANCED, FrameRateMode.fromId("999"))
        assertEquals(PalettePreset.ALL.first(), PalettePreset.byId("nope"))
    }

    @Test
    fun updaterVersionComparisonWorks() {
        assertTrue(Updater.newer("1.0.1", "1.0.0"))
        assertTrue(Updater.newer("1.1.0", "1.0.9"))
        assertTrue(Updater.newer("1.10", "1.9"))
        assertTrue(Updater.newer("2.0", "1.9.9"))
        assertFalse(Updater.newer("1.0.0", "1.0.0"))
        assertFalse(Updater.newer("1.0.0", "1.0.1"))
        assertFalse(Updater.newer("0.99", "1.0"))
    }

    @Test
    fun lockWallpaperDefaultsToHomeWhenUnset() {
        val matched = AppPreferences(activeWallpaperId = BuiltInWallpapers.SANCTUARY_ID, lockWallpaperId = null)
        assertEquals(BuiltInWallpapers.SANCTUARY_ID, matched.effectiveLockWallpaperId)
        val split = AppPreferences(
            activeWallpaperId = BuiltInWallpapers.SANCTUARY_ID,
            lockWallpaperId = BuiltInWallpapers.GARGANTUA_ID
        )
        assertEquals(BuiltInWallpapers.GARGANTUA_ID, split.effectiveLockWallpaperId)
        assertEquals(3, ApplyTarget.entries.size)
        assertEquals(ShaderQuality.SMART, ShaderQuality.fromId("unknown"))
        assertTrue(ShaderQuality.ECO.scale < ShaderQuality.SMART.scale)
        assertTrue(ShaderQuality.SMART.scale < ShaderQuality.NATIVE.scale)
        val base = BuiltInWallpapers.ALL.first()
        assertEquals(0f, base.posX, 1e-5f)
        assertEquals(0f, base.posY, 1e-5f)
        assertEquals(1f, base.zoom, 1e-5f)
    }
}
