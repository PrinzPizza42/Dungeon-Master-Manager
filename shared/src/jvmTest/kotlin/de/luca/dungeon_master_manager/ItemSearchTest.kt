package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.compendium.*
import org.junit.Assert.*
import org.junit.Test

class ItemSearchTest {

    private val entries = DefaultItems.examples.map { ItemEntry(it, isGlobal = true) }

    @Test
    fun toleratesGermanUmlautsAndTypos() {
        val typo = filterAndRankItems(entries, ItemFilterState(query = "kettenhem"))
        assertEquals("Kettenhemd", typo.first().item.name)

        val umlaut = filterAndRankItems(entries, ItemFilterState(query = "ruestung"))
        assertTrue(umlaut.any { it.item.name == "Ritterrüstung" })
    }

    @Test
    fun sortsByNormalizedCopperCost() {
        val asc = filterAndRankItems(entries, ItemFilterState(sortOrder = ItemSortOrder.COST_ASC))
        val namesAsc = asc.map { it.item.name }
        assertTrue(namesAsc.indexOf("Knüppel") < namesAsc.indexOf("Dolch"))
        assertTrue(namesAsc.indexOf("Dolch") < namesAsc.indexOf("Ritterrüstung"))

        val desc = filterAndRankItems(entries, ItemFilterState(sortOrder = ItemSortOrder.COST_DESC))
        assertEquals("Ritterrüstung", desc.first().item.name)
    }

    @Test
    fun filtersByCategoryRarityMagicalAttunementAndWeaponProperties() {
        val weapons = filterAndRankItems(entries, ItemFilterState(query = "cat:waffe prop:finesse"))
        assertEquals(listOf("Dolch"), weapons.map { it.item.name })

        val rareAttune = filterAndRankItems(entries, ItemFilterState(query = "rar:selten einstimmung:ja"))
        assertEquals(listOf("Flammenzunge (Langschwert)"), rareAttune.map { it.item.name })

        val stealthOkArmor = filterAndRankItems(
            entries,
            ItemFilterState(categories = setOf(ItemCategory.ARMOR), stealthOkOnly = true),
        )
        assertTrue(stealthOkArmor.any { it.item.name == "Lederrüstung" })
        assertTrue(stealthOkArmor.none { it.item.name == "Kettenpanzer" })
    }

    @Test
    fun dmSearchMatchesSecretDmNotesAtLowerRank() {
        val matches = filterAndRankItems(entries, ItemFilterState(query = "Ignis"))
        assertEquals(listOf("Flammenzunge (Langschwert)"), matches.map { it.item.name })
    }

    @Test
    fun supportsAscendingAndDescendingSortOrders() {
        val nameAsc = filterAndRankItems(entries, ItemFilterState(sortOrder = ItemSortOrder.NAME_ASC))
        val nameDesc = filterAndRankItems(entries, ItemFilterState(sortOrder = ItemSortOrder.NAME_DESC))
        assertEquals(nameAsc.reversed().map { it.item.name }, nameDesc.map { it.item.name })

        val weightAsc = filterAndRankItems(entries, ItemFilterState(sortOrder = ItemSortOrder.WEIGHT_ASC))
        val weightDesc = filterAndRankItems(entries, ItemFilterState(sortOrder = ItemSortOrder.WEIGHT_DESC))
        val firstWeightAsc = weightAsc.firstNotNullOf { it.item.weightLb }
        val firstWeightDesc = weightDesc.firstNotNullOf { it.item.weightLb }
        assertTrue(firstWeightDesc >= firstWeightAsc)
    }

    @Test
    fun supportsPriceRangeArmorAcWeaponPropertyAndDamageFilters() {
        val price5to100 = filterAndRankItems(entries, ItemFilterState(priceMinBase = 500.0, priceMaxBase = 10000.0))
        assertTrue(price5to100.isNotEmpty())
        assertTrue(price5to100.all { (it.item.cost?.totalBaseUnits() ?: -1.0) in 500.0..10000.0 })

        val finesse = filterAndRankItems(entries, ItemFilterState(weaponProperties = setOf("Finesse")))
        assertTrue(finesse.isNotEmpty())
        assertTrue(finesse.all { e -> e.item.weaponStats?.properties?.any { it.equals("Finesse", ignoreCase = true) } == true })

        val ac14Plus = filterAndRankItems(entries, ItemFilterState(armorAcMin = 14))
        assertTrue(ac14Plus.isNotEmpty())
        assertTrue(ac14Plus.all { (it.item.armorStats?.let { a -> a.baseAc + a.magicAcBonus } ?: 0) >= 14 })

        val fireHighAvg = filterAndRankItems(
            entries,
            ItemFilterState(damageTypes = setOf("FIRE"), damageMetric = DamageFilterMetric.AVERAGE, damageMin = 10.0),
        )
        assertTrue(fireHighAvg.any { it.item.name.contains("Flammenzunge") })

        // Old settings.json without preset fields loads cleanly
        val legacyJson = """{"language":"de","isBatterySaverMode":false,"editorFontSize":16}"""
        val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString<de.luca.dungeon_master_manager.data.AppSettings>(legacyJson)
        assertTrue(decoded.savedSpellPresets.isEmpty())
        assertTrue(decoded.savedItemPresets.isEmpty())
    }

    @Test
    fun findsConsumableByConsumableEffectDamageTypeAndHiddenEffectDescription() {
        val healing = filterAndRankItems(entries, ItemFilterState(damageTypes = setOf("HEALING")))
        assertTrue(healing.any { it.item.id == "seed-item-healing-potion" })

        val byHidden = filterAndRankItems(entries, ItemFilterState(query = "Trefferpunkte"))
        assertTrue(byHidden.any { it.item.id == "seed-item-healing-potion" })
    }
}
