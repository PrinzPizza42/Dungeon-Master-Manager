package de.luca.dungeon_master_manager

import androidx.compose.ui.graphics.luminance
import de.luca.dungeon_master_manager.data.DamageTypeDef
import de.luca.dungeon_master_manager.data.ProjectConfig
import de.luca.dungeon_master_manager.data.WorldPresets
import de.luca.dungeon_master_manager.data.WorldSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldSettingsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun legacyProjectConfigWithoutWorldSettingsDefaultsToDnd5e() {
        val legacy = """{"name":"Alte Kampagne","createdAt":12345,"description":"Ohne WorldSettings"}"""
        val config = json.decodeFromString<ProjectConfig>(legacy)
        assertEquals("Alte Kampagne", config.name)
        val effective = config.effectiveWorldSettings()
        assertEquals("dnd5e", effective.presetId)
        assertTrue(WorldPresets.PACK_DND5E in effective.enabledGlobalPacks)
        assertEquals("lb", effective.weightUnit)
        assertEquals("m", effective.distanceUnit)
    }

    @Test
    fun cyberpunkPresetProvidesSciFiDefaultsAndCurrencies() {
        val cp = WorldPresets.cyberpunk()
        assertEquals("cyberpunk", cp.presetId)
        assertEquals("€$", cp.currencyLabel("EDDIE"))
        assertEquals("kg", cp.weightUnit)
        assertEquals("m", cp.distanceUnit)
        assertEquals(1, cp.spellSystem.minLevel)
        assertEquals(5, cp.spellSystem.maxLevel)
        assertTrue(cp.damageTypes.any { it.name == "EMP" })
        assertTrue(cp.damageTypes.any { it.name == "Plasma" })
        assertEquals(setOf(WorldPresets.PACK_CYBERPUNK, WorldPresets.PACK_UNIVERSAL), cp.enabledGlobalPacks)
    }

    @Test
    fun customWorldSettingsRoundTripThroughJson() {
        val custom = WorldPresets.dnd5e().copy(
            presetId = "custom",
            accentColorHex = "#00D4FF",
            damageTypes = WorldPresets.defaultDndDamageTypes() + DamageTypeDef(
                id = "SOULBURN",
                name = "Seelenbrand",
                glyph = "✦",
                colorHex = "#9933FF",
            ),
        )
        val encoded = json.encodeToString(custom)
        val decoded = json.decodeFromString<WorldSettings>(encoded)
        assertEquals(custom.accentColorHex, decoded.accentColorHex)
        assertTrue(decoded.damageTypes.any { it.id == "SOULBURN" && it.name == "Seelenbrand" && it.colorHex == "#9933FF" })
    }

    @Test
    fun campaignAccentPaletteClampsPureBlackAndWhiteForReadability() {
        val fromBlack = de.luca.dungeon_master_manager.ui.theme.CampaignAccentPalette.fromColor(androidx.compose.ui.graphics.Color.Black)
        val fromWhite = de.luca.dungeon_master_manager.ui.theme.CampaignAccentPalette.fromColor(androidx.compose.ui.graphics.Color.White)

        // Primary must be noticeably lifted above black and toned down from blinding white
        assertTrue(fromBlack.primary.red >= 0.4f)
        assertTrue(fromWhite.primary.red <= 0.9f)
        assertTrue(fromBlack.bright.red > fromBlack.primary.red)
        assertTrue(fromBlack.container.red < fromBlack.primary.red)
    }

    @Test
    fun campaignAccentPaletteComputesContrastSafeOnPrimary() {
        val hexes = listOf("#00D4FF", "#1A1A40", "#C69B4C", "#FFFFFF", "#000000")
        for (hex in hexes) {
            val color = parseHexColor(hex)!!
            val palette = de.luca.dungeon_master_manager.ui.theme.CampaignAccentPalette.fromColor(color)
            val lPrimary = palette.primary.luminance()
            val lOnPrimary = palette.onPrimary.luminance()
            val contrast = (maxOf(lPrimary, lOnPrimary) + 0.05f) / (minOf(lPrimary, lOnPrimary) + 0.05f)
            assertTrue("Contrast for $hex ($contrast) must be >= 3.0", contrast >= 3.0f)
        }
        val cyan = de.luca.dungeon_master_manager.ui.theme.CampaignAccentPalette.fromColor(parseHexColor("#00D4FF")!!)
        assertEquals(de.luca.dungeon_master_manager.ui.theme.GrimoireColors.Background, cyan.onPrimary)
        val deepBlue = de.luca.dungeon_master_manager.ui.theme.CampaignAccentPalette.fromColor(parseHexColor("#1A1A40")!!)
        assertEquals(androidx.compose.ui.graphics.Color.White, deepBlue.onPrimary)
    }

    @Test
    fun currencyConversionChainAndNormalizationWork() {
        val dnd = WorldPresets.dnd5e()
        assertEquals("GP", dnd.resolvedDefaultCurrencyId())
        assertEquals(100.0, dnd.convertCurrency(1.0, "GP", "CP"), 0.0001)
        assertEquals(10.0, dnd.convertCurrency(1.0, "GP", "SP"), 0.0001)
        assertEquals(0.1, dnd.convertCurrency(1.0, "GP", "PP"), 0.0001)

        val chainDe = dnd.formatConversionChain(java.util.Locale.GERMAN)
        assertTrue("Expected 1 PM in chain: $chainDe", chainDe.startsWith("1 PM = 10 GM"))
        assertTrue("Expected 1.000 KM in chain: $chainDe", chainDe.endsWith("1.000 KM"))

        val cost150Cp = de.luca.dungeon_master_manager.data.compendium.ItemCost(
            listOf(de.luca.dungeon_master_manager.data.compendium.CurrencyAmount(150.0, "CP"))
        )
        val normalized = dnd.normalizeCost(cost150Cp)
        assertEquals(2, normalized.entries.size)
        assertEquals("GP", normalized.entries[0].currencyId)
        assertEquals(1.0, normalized.entries[0].amount, 0.0001)
        assertEquals("EP", normalized.entries[1].currencyId)
        assertEquals(1.0, normalized.entries[1].amount, 0.0001)

        // Backward-compatible JSON without defaultCurrencyId / normalizeCurrencyDisplay
        val oldJson = """{"presetId":"dnd5e","weightUnit":"lb","distanceUnit":"m"}"""
        val loaded = json.decodeFromString<WorldSettings>(oldJson)
        assertEquals(null, loaded.defaultCurrencyId)
        assertEquals(false, loaded.normalizeCurrencyDisplay)
        assertEquals("GP", loaded.resolvedDefaultCurrencyId())
    }
}
