package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.compendium.*
import org.junit.Assert.*
import org.junit.Test

class CompendiumImporterTest {

    private val itemsDndFixture = """
        Items

        Rüstungen:
        Schema {Name, Kosten, Rüstungsklasse, Stärke, Heimlichkeit, Gewicht in Pfund}
        Art – leichte Rüstung:
        	{Gefütterte Rüstung, 5 Gold, 11+ges., / , Nachteil, 8}
        	{Lederrüstung, 10 Gold, 11+ges., /, /, 10}
        	{beschlagene Lederrüstung, 45 Gold, 12+ges., /, /, 13}
        Art – mittelschwere Rüstung:
        	{Fellrüstung, 10 Gold, 12+ges.(max. +2), /, /, 12}
        	{Kettenhemd, 50 Gold, 13+ges.(max. +2), /, /, 20}
        	{Schuppenpanzer, 50 Gold, 14+ges.(max. +2), /, Nachteil, 45}
        	{Brustplatte, 400 Gold, 14+ges.(max. +2), /, /, 20}
        	{Plattenpanzer, 750 Gold, 15+ges.(max. +2), /, Nachteil, 40}
        Art – schwere Rüstung:
        	{Ringpanzer, 30 Gold, 14, /, Nachteil, 40}
        	{Kettenpanzer, 75 Gold, 16, str. 13, Nachteil, 55}
        	{Schienenpanzer, 200 Gold, 17, str. 15, Nachteil, 60}
        	{Ritterrüstung, 1.500 Gold, 18, str. 15, Nachteil, 65}
        Art – Schilde:
        	{Schild, 10 Gold, +2, /, /, 6}

        Waffen:
        Schema {Name, Kosten, Schaden, Schadensart, Gewicht in Pfund, Reichweite, Eigenschaften}
        Art – Einfache Nahkampfwaffen:
        	{Beil, 5 Gold, 1W6, Hieb, 2, 6/18, (Leicht, Wurfwaffe)}
        	{Dolch, 2 Gold, 1W4, Stich, 1, 6/18, (Finesse, leicht, Wurfwaffe)}
        	{leichter Hammer, 2 Gold, 1W4, Wucht, 2, 6/18, (Leicht, Wurfwaffe)}
        	{Kampfstab, 2 Silber, 1W6, Wucht, 4, /, vielseitig (1W8)}
        	{Knüppel, 1 Silber, 1W4, Wucht, 2, /, leicht}
        	{Sichel, 1 Gold, 1W4, Hieb, 2, /, leicht}
        	{Speer, 1 Gold, 1W6, Stich, 3, 9/36, Wurfwaffe}
        	{Streitkolben, 5 Gold, 1W6, Wucht, 4, /, /}
        	{Wurfspeer, 5 Silber, 1W6, Wucht, 4, /, /}
        	{Zweihandknüppel, 2 Silber, 1W8, Wucht, 10, /, Zweihändig}
    """.trimIndent()

    @Test
    fun parsesAllThirteenArmorsAndTenWeaponsFromItemsDndFormat() {
        val preview = CompendiumImporter.parseItems(itemsDndFixture, existingNames = setOf("dolch"))
        assertTrue("Expected 0 errors, got: ${preview.errors}", preview.errors.isEmpty())
        assertEquals(23, preview.valid.size)
        assertEquals(setOf("Dolch"), preview.duplicateNames)

        val hide = preview.valid.first { it.name == "Fellrüstung" }
        assertEquals(12, hide.armorStats?.baseAc)
        assertTrue(hide.armorStats?.addsDex == true)
        assertEquals(2, hide.armorStats?.maxDexBonus)
        assertEquals("12 + GES (max. +2)", hide.armorStats?.formatAc("GES", "max."))

        val plate = preview.valid.first { it.name == "Ritterrüstung" }
        assertEquals(1500, plate.cost?.amount)
        assertEquals(ItemCurrency.GP, plate.cost?.currency)
        assertEquals(15, plate.armorStats?.minStrength)
        assertTrue(plate.armorStats?.stealthDisadvantage == true)

        val shield = preview.valid.first { it.name == "Schild" }
        assertEquals(ItemCategory.SHIELD, shield.category)
        assertTrue(shield.armorStats?.isAcBonus == true)
        assertEquals("+2", shield.armorStats?.formatAc("GES", "max."))

        val dagger = preview.valid.first { it.name == "Dolch" }
        assertEquals(listOf("Finesse", "leicht", "Wurfwaffe"), dagger.weaponStats?.properties)
        assertEquals(6, dagger.weaponStats?.normalRangeMeters)
        assertEquals(18, dagger.weaponStats?.longRangeMeters)

        val staff = preview.valid.first { it.name == "Kampfstab" }
        assertEquals(2, staff.cost?.amount)
        assertEquals(ItemCurrency.SP, staff.cost?.currency)
        assertNotNull(staff.weaponStats?.versatileDamage)
        assertEquals(listOf(DiceTerm(1, 8)), staff.weaponStats?.versatileDamage?.components?.get(0)?.dice)
    }

    @Test
    fun reportsMalformedLinesWithLineNumbers() {
        val broken = """
            Rüstungen:
            {Incomplete line
            {Too, Few}
            {Lederrüstung, 10 Gold, 11+ges., /, /, 10}
        """.trimIndent()
        val preview = CompendiumImporter.parseItems(broken, emptySet())
        assertEquals(1, preview.valid.size)
        assertEquals(2, preview.errors.size)
        assertEquals(2, preview.errors[0].lineNumber)
        assertEquals(3, preview.errors[1].lineNumber)
    }

    @Test
    fun parsesSpellsFromTextAndJson() {
        val text = "{Feuerball, 3, Hervorrufung, 1 Aktion, 45 m, V G M, Unmittelbar, (Magier, Zauberer), (Feuer, Fläche), Explosiver Feuerball.}"
        val textPreview = CompendiumImporter.parseSpells(text, existingNames = setOf("feuerball"))
        assertTrue(textPreview.errors.isEmpty())
        assertEquals(1, textPreview.valid.size)
        assertEquals(setOf("Feuerball"), textPreview.duplicateNames)
        assertEquals(SpellSchool.EVOCATION, textPreview.valid[0].school)
        assertEquals(3, textPreview.valid[0].level)

        val json = exportSpellsToJson(listOf(DefaultSpells.examples.first()))
        val jsonPreview = CompendiumImporter.parseSpells(json, emptySet())
        assertTrue(jsonPreview.errors.isEmpty())
        assertEquals(1, jsonPreview.valid.size)
    }

    @Test
    fun parsesDecimalThousandsAndMultiCurrencyCosts() {
        assertEquals(1050L, CompendiumImporter.parseCost("10,5 Gold")?.totalCopper)
        assertEquals(150000L, CompendiumImporter.parseCost("1.500 Gold")?.totalCopper)
        assertEquals(1005L, CompendiumImporter.parseCost("10 Gold 5 Kupfer")?.totalCopper)
        assertEquals(250L, CompendiumImporter.parseCost("2,50 GP")?.totalCopper)
        assertEquals(1050L, CompendiumImporter.parseCost("10.5 GP")?.totalCopper)
    }

    @Test
    fun importsDnd2EncryptedBundlesAndReportsCorruptCodes() {
        val sword = ItemRecord(
            id = "imp-sword-1",
            name = "Drachenklinge",
            category = ItemCategory.WEAPON,
            cost = ItemCost(1000, ItemCurrency.GP),
        )
        val bundleCode = exportItemsToEncryptedCode(
            items = listOf(sword),
            options = ItemJsonExportOptions(hidePrices = false, hidePotionEffects = false),
            includeThumbnails = false,
            useGerman = true,
        )
        val itemPreview = CompendiumImporter.parseItems(bundleCode, emptySet())
        assertTrue("Unexpected errors: ${itemPreview.errors}", itemPreview.errors.isEmpty())
        assertEquals(1, itemPreview.valid.size)
        assertEquals("Drachenklinge", itemPreview.valid.single().name)

        // Bare JSON array encrypted with DND2
        val bareItemCode = EncryptedExchangeCodec.encryptJson(exportItemsToJson(listOf(sword), includeDmNotes = false), "1 Item")
        val barePreview = CompendiumImporter.parseItems(bareItemCode, emptySet())
        assertTrue(barePreview.errors.isEmpty())
        assertEquals("Drachenklinge", barePreview.valid.single().name)

        // Encrypted Spell bundle
        val spell = DefaultSpells.examples.first { it.name == "Feuerball" }
        val spellCode = exportSpellsToEncryptedCode(listOf(spell), includeThumbnails = false, useGerman = true)
        val spellPreview = CompendiumImporter.parseSpells(spellCode, emptySet())
        assertTrue(spellPreview.errors.isEmpty())
        assertEquals("Feuerball", spellPreview.valid.single().name)

        // Corrupted DND2 returns clean ImportError
        val corruptItems = CompendiumImporter.parseItems(bundleCode.dropLast(5), emptySet())
        assertTrue(corruptItems.valid.isEmpty())
        assertEquals(1, corruptItems.errors.size)

        val corruptSpells = CompendiumImporter.parseSpells("DND2[Test]:!!!corrupt!!!", emptySet())
        assertTrue(corruptSpells.valid.isEmpty())
        assertEquals(1, corruptSpells.errors.size)
    }
}
