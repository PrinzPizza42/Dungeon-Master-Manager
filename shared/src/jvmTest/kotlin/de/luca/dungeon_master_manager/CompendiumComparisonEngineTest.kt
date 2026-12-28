package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.WorldPresets
import de.luca.dungeon_master_manager.data.compendium.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompendiumComparisonEngineTest {

    private fun armorItem(id: String, name: String, costGp: Int, weight: Double, armor: ArmorStats) = ItemEntry(
        item = ItemRecord(
            id = id,
            name = name,
            category = ItemCategory.ARMOR,
            cost = ItemCost(costGp, ItemCurrency.GP),
            weightLb = weight,
            armorStats = armor,
        ),
        isGlobal = true,
    )

    private fun weaponItem(
        id: String,
        name: String,
        costGp: Int,
        weight: Double,
        diceCount: Int,
        diceSides: Int,
        dmgType: DamageType,
        props: List<String>,
    ) = ItemEntry(
        item = ItemRecord(
            id = id,
            name = name,
            category = ItemCategory.WEAPON,
            cost = ItemCost(costGp, ItemCurrency.GP),
            weightLb = weight,
            weaponStats = WeaponStats(
                damage = DamageProfile(listOf(DamageComponent(dice = listOf(DiceTerm(diceCount, diceSides)), type = dmgType))),
                properties = props,
            ),
        ),
        isGlobal = true,
    )

    @Test
    fun armorComparisonUpdatesEffectiveAcAndStatusesWithDexModifier() {
        val leather = armorItem("leather", "Lederrüstung", 10, 10.0, ArmorStats(baseAc = 11, addsDex = true))
        val scale = armorItem("scale", "Schuppenpanzer", 50, 45.0, ArmorStats(baseAc = 14, addsDex = true, maxDexBonus = 2, stealthDisadvantage = true))
        val chain = armorItem("chain", "Kettenpanzer", 75, 55.0, ArmorStats(baseAc = 16, addsDex = false, minStrength = 13, stealthDisadvantage = true))

        // At DEX +0: Leather=11, Scale=14, Chain=16
        val matrixDex0 = buildItemComparisonMatrix(
            entries = listOf(leather, scale, chain),
            baselineKey = "true:leather",
            dexModifier = 0,
        )
        val acRow0 = matrixDex0.rows.first { it.id == "armor_ac" }
        assertTrue(acRow0.showDexStepper)
        assertEquals(CellDiffStatus.BASELINE, acRow0.cells[0].status)
        assertEquals(CellDiffStatus.BETTER, acRow0.cells[1].status)
        assertEquals("▲ +3", acRow0.cells[1].deltaText)
        assertEquals(CellDiffStatus.BETTER, acRow0.cells[2].status)
        assertEquals("▲ +5", acRow0.cells[2].deltaText)

        // At DEX +4: Leather=15, Scale=16 (capped +2), Chain=16
        assertEquals(15, leather.item.armorStats!!.effectiveAc(4))
        assertEquals(16, scale.item.armorStats!!.effectiveAc(4))
        assertEquals(16, chain.item.armorStats!!.effectiveAc(4))
        val matrixDex4 = buildItemComparisonMatrix(
            entries = listOf(leather, scale, chain),
            baselineKey = "true:leather",
            dexModifier = 4,
        )
        val acRow4 = matrixDex4.rows.first { it.id == "armor_ac" }
        assertEquals("▲ +1", acRow4.cells[1].deltaText)
        assertEquals("▲ +1", acRow4.cells[2].deltaText)

        // Weapon section must be omitted when comparing only armors
        assertFalse(matrixDex0.sections.any { it.first == "weapon" })
    }

    @Test
    fun weaponComparisonEvaluatesCostDamageWeightAndSetDiffAndBaselineFlip() {
        val longsword = weaponItem("ls", "Langschwert", 15, 3.0, 1, 8, DamageType.SLASHING, listOf("Vielseitig"))
        val rapier = weaponItem("rp", "Rapier", 25, 2.0, 1, 8, DamageType.PIERCING, listOf("Finesse"))
        val greatsword = weaponItem("gs", "Zweihänder", 50, 6.0, 2, 6, DamageType.SLASHING, listOf("Schwer", "Zweihändig"))

        val matrix = buildItemComparisonMatrix(
            entries = listOf(longsword, rapier, greatsword),
            baselineKey = "true:ls",
        )

        // Armor section must be omitted when comparing only weapons
        assertFalse(matrix.sections.any { it.first == "armor" })

        val costRow = matrix.rows.first { it.id == "cost" }
        assertEquals(CellDiffStatus.WORSE, costRow.cells[1].status) // 25 > 15
        assertEquals(CellDiffStatus.WORSE, costRow.cells[2].status) // 50 > 15

        val weightRow = matrix.rows.first { it.id == "weight" }
        assertEquals(CellDiffStatus.BETTER, weightRow.cells[1].status) // 2 < 3
        assertEquals(CellDiffStatus.WORSE, weightRow.cells[2].status) // 6 > 3

        val dmgRow = matrix.rows.first { it.id == "weapon_damage" }
        assertEquals(CellDiffStatus.SAME, dmgRow.cells[1].status) // 4.5 == 4.5
        assertEquals(CellDiffStatus.BETTER, dmgRow.cells[2].status) // 7.0 > 4.5
        assertNotNull(dmgRow.cells[2].deltaText)
        assertTrue(dmgRow.cells[2].deltaText!!.startsWith("▲ +"))

        // Set-Diff on weapon properties: Rapier adds Finesse, removes Vielseitig
        val propsRow = matrix.rows.first { it.id == "weapon_properties" }
        val rapierTokens = propsRow.cells[1].setDiff!!
        assertTrue(rapierTokens.any { it.label == "Finesse" && it.state == SetTokenState.ADDED })
        assertTrue(rapierTokens.any { it.label == "Vielseitig" && it.state == SetTokenState.REMOVED })

        // Switching baseline to col 1 (Rapier) flips Longsword cost to BETTER and weight to WORSE
        val flipped = buildItemComparisonMatrix(
            entries = listOf(longsword, rapier, greatsword),
            baselineKey = "true:rp",
        )
        assertEquals(CellDiffStatus.BETTER, flipped.rows.first { it.id == "cost" }.cells[0].status)
        assertEquals(CellDiffStatus.WORSE, flipped.rows.first { it.id == "weight" }.cells[0].status)

        // Neutral evaluation mode maps all non-identical cells to NEUTRAL_DIFF
        val neutral = buildItemComparisonMatrix(
            entries = listOf(longsword, rapier, greatsword),
            baselineKey = "true:ls",
            evalMode = ComparisonEvalMode.NEUTRAL_DIFF,
        )
        assertEquals(CellDiffStatus.NEUTRAL_DIFF, neutral.rows.first { it.id == "cost" }.cells[1].status)
        assertEquals(CellDiffStatus.NEUTRAL_DIFF, neutral.rows.first { it.id == "weapon_damage" }.cells[2].status)

        // Identical rows (category, rarity, magical) are marked allIdentical
        assertTrue(matrix.rows.first { it.id == "category" }.allIdentical)
        assertFalse(matrix.rows.first { it.id == "cost" }.allIdentical)
    }

    @Test
    fun spellComparisonEvaluatesConcentrationRitualLevelAndDamage() {
        val fireball = SpellEntry(
            spell = SpellRecord(
                id = "fb",
                name = "Feuerball",
                level = 3,
                school = SpellSchool.EVOCATION,
                isConcentration = false,
                isRitual = false,
                damageProfile = DamageProfile(listOf(DamageComponent(dice = listOf(DiceTerm(8, 6)), type = DamageType.FIRE))),
                classes = listOf("Magier", "Zauberer"),
            ),
            isGlobal = true,
        )
        val detectMagic = SpellEntry(
            spell = SpellRecord(
                id = "dm",
                name = "Magie entdecken",
                level = 1,
                school = SpellSchool.DIVINATION,
                isConcentration = true,
                isRitual = true,
                classes = listOf("Magier", "Kleriker"),
            ),
            isGlobal = true,
        )

        val matrix = buildSpellComparisonMatrix(
            entries = listOf(fireball, detectMagic),
            baselineKey = "true:fb",
        )
        val lvlRow = matrix.rows.first { it.id == "spell_level" }
        assertEquals(CellDiffStatus.NEUTRAL_DIFF, lvlRow.cells[1].status)
        assertEquals("-2", lvlRow.cells[1].deltaText)

        val concRow = matrix.rows.first { it.id == "spell_concentration" }
        assertEquals(CellDiffStatus.WORSE, concRow.cells[1].status) // true worse than false

        val ritualRow = matrix.rows.first { it.id == "spell_ritual" }
        assertEquals(CellDiffStatus.BETTER, ritualRow.cells[1].status) // true better than false

        val dmgRow = matrix.rows.first { it.id == "spell_damage" }
        assertEquals(CellDiffStatus.WORSE, dmgRow.cells[1].status) // no damage vs 8d6
    }

    @Test
    fun similarSuggestionsAndMarkdownExportWork() {
        val allItems = DefaultItems.examples.map { ItemEntry(it, isGlobal = true) }
        val firstArmor = allItems.first { it.item.category == ItemCategory.ARMOR }
        val suggestions = suggestSimilarItems(listOf(firstArmor), allItems, limit = 5)
        assertTrue(suggestions.isNotEmpty())
        assertFalse(suggestions.any { it.item.id == firstArmor.item.id })
        assertEquals(ItemCategory.ARMOR, suggestions.first().item.category)

        val allSpells = DefaultSpells.examples.map { SpellEntry(it, isGlobal = true) }
        val firstSpell = allSpells.first()
        val spellSuggestions = suggestSimilarSpells(listOf(firstSpell), allSpells, limit = 5)
        assertTrue(spellSuggestions.isNotEmpty())
        assertFalse(spellSuggestions.any { it.spell.id == firstSpell.spell.id })

        val matrix = buildItemComparisonMatrix(
            entries = listOf(firstArmor, suggestions.first()),
            worldSettings = WorldPresets.dnd5e(),
        )
        val mdAll = exportComparisonAsMarkdownTable(matrix, onlyDifferences = false)
        assertTrue(mdAll.startsWith("| Attribut | ${firstArmor.item.name} ★ | ${suggestions.first().item.name} |"))
        assertTrue(mdAll.contains("|---|---|---|"))
        val mdDiffOnly = exportComparisonAsMarkdownTable(matrix, onlyDifferences = true)
        assertTrue(mdDiffOnly.lines().size <= mdAll.lines().size)
    }

    @Test
    fun comparisonStoreTogglesReordersAndFallsBackBaselineOnRemoval() {
        CompendiumComparisonStore.clearForTests()
        try {
            val proj = "/tmp/test-campaign"
            val k1 = CompendiumEntryKey(true, "a")
            val k2 = CompendiumEntryKey(true, "b")
            val k3 = CompendiumEntryKey(false, "c")

            CompendiumComparisonStore.toggle(proj, CompendiumCompareKind.ITEM, k1)
            CompendiumComparisonStore.toggle(proj, CompendiumCompareKind.ITEM, k2)
            CompendiumComparisonStore.toggle(proj, CompendiumCompareKind.ITEM, k3)

            var state = CompendiumComparisonStore.stateFor(proj, CompendiumCompareKind.ITEM).value
            assertEquals(listOf(k1, k2, k3), state.keys)
            assertEquals(k1, state.resolvedBaseline())

            // Reorder k3 to index 0
            CompendiumComparisonStore.move(proj, CompendiumCompareKind.ITEM, 2, 0)
            state = CompendiumComparisonStore.stateFor(proj, CompendiumCompareKind.ITEM).value
            assertEquals(listOf(k3, k1, k2), state.keys)

            // Switch baseline to k2, then remove k2 -> falls back to first remaining key (k3)
            CompendiumComparisonStore.setBaseline(proj, CompendiumCompareKind.ITEM, k2)
            assertEquals(k2, CompendiumComparisonStore.stateFor(proj, CompendiumCompareKind.ITEM).value.resolvedBaseline())
            CompendiumComparisonStore.toggle(proj, CompendiumCompareKind.ITEM, k2)
            state = CompendiumComparisonStore.stateFor(proj, CompendiumCompareKind.ITEM).value
            assertEquals(listOf(k3, k1), state.keys)
            assertEquals(k3, state.resolvedBaseline())

            // Clear empties list
            CompendiumComparisonStore.clear(proj, CompendiumCompareKind.ITEM)
            state = CompendiumComparisonStore.stateFor(proj, CompendiumCompareKind.ITEM).value
            assertTrue(state.keys.isEmpty())
            assertEquals(null, state.resolvedBaseline())
        } finally {
            CompendiumComparisonStore.clearForTests()
        }
    }
}
