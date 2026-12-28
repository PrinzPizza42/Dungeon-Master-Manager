package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.compendium.*
import org.junit.Assert.*
import org.junit.Test

class SpellSearchTest {

    private val entries = listOf(
        SpellEntry(
            SpellRecord(
                id = "1",
                name = "Feuerball",
                level = 3,
                school = SpellSchool.EVOCATION,
                classes = listOf("Magier", "Zauberer"),
                tags = listOf("Feuer", "Fläche"),
                description = "Explodiert in einer Kugel.",
                componentV = true,
                isFavorite = true,
                lastViewedAt = 100L,
            ),
            isGlobal = true,
        ),
        SpellEntry(
            SpellRecord(
                id = "2",
                name = "Feuerblitz",
                level = 0,
                school = SpellSchool.EVOCATION,
                classes = listOf("Magier"),
                tags = listOf("Feuer"),
                description = "Ein Feuerfunke.",
                componentV = true,
                lastViewedAt = 300L,
            ),
            isGlobal = true,
        ),
        SpellEntry(
            SpellRecord(
                id = "3",
                name = "Lähmung",
                level = 2,
                school = SpellSchool.ENCHANTMENT,
                classes = listOf("Kleriker", "Magier"),
                isConcentration = true,
                componentV = true,
                description = "Ziel wird gelähmt.",
                lastViewedAt = 200L,
            ),
            isGlobal = false,
        ),
        SpellEntry(
            SpellRecord(
                id = "4",
                name = "Magie entdecken",
                level = 1,
                school = SpellSchool.DIVINATION,
                classes = listOf("Magier", "Kleriker"),
                isConcentration = true,
                isRitual = true,
                componentV = true,
                description = "Nimmt Magie wahr.",
                lastViewedAt = 50L,
            ),
            isGlobal = true,
        ),
        SpellEntry(
            SpellRecord(
                id = "5",
                name = "Gegenzauber",
                level = 3,
                school = SpellSchool.ABJURATION,
                classes = listOf("Magier", "Hexenmeister"),
                componentV = false,
                componentS = true,
                description = "Unterbricht Feuerball und andere Zauber.",
                lastViewedAt = 400L,
            ),
            isGlobal = false,
        ),
    )

    @Test
    fun ranksExactAbovePrefixAboveDescription() {
        val results = filterAndRankSpells(entries, SpellFilterState(query = "feuerball"))
        assertEquals(listOf("Feuerball", "Gegenzauber"), results.map { it.spell.name })

        val prefix = filterAndRankSpells(entries, SpellFilterState(query = "feuer"))
        assertTrue(prefix.take(2).map { it.spell.name }.containsAll(listOf("Feuerball", "Feuerblitz")))
        assertEquals("Gegenzauber", prefix.last().spell.name)
    }

    @Test
    fun toleratesGermanUmlautsAndTypos() {
        val umlaut = filterAndRankSpells(entries, SpellFilterState(query = "laehmung"))
        assertEquals(listOf("Lähmung"), umlaut.map { it.spell.name })

        val typo = filterAndRankSpells(entries, SpellFilterState(query = "feuerbal"))
        assertEquals("Feuerball", typo.first().spell.name)
    }

    @Test
    fun parsesInlineTokensForLevelConcentrationRitualAndClass() {
        val concLv = filterAndRankSpells(entries, SpellFilterState(query = "lv:2 conc:ja"))
        assertEquals(listOf("Lähmung"), concLv.map { it.spell.name })

        val rangeClass = filterAndRankSpells(entries, SpellFilterState(query = "grad:1-3 klasse:magier"))
        assertEquals(setOf("Feuerball", "Lähmung", "Magie entdecken", "Gegenzauber"), rangeClass.map { it.spell.name }.toSet())

        val ritual = filterAndRankSpells(entries, SpellFilterState(query = "r:ja"))
        assertEquals(listOf("Magie entdecken"), ritual.map { it.spell.name })
    }

    @Test
    fun supportsMultiFacetFiltersAndAllSortModes() {
        val noVerbal = filterAndRankSpells(entries, SpellFilterState(noVerbalOnly = true))
        assertEquals(listOf("Gegenzauber"), noVerbal.map { it.spell.name })

        val favorites = filterAndRankSpells(entries, SpellFilterState(favoritesOnly = true))
        assertEquals(listOf("Feuerball"), favorites.map { it.spell.name })

        val campaignOnly = filterAndRankSpells(entries, SpellFilterState(scope = CompendiumScopeFilter.CAMPAIGN))
        assertEquals(setOf("Lähmung", "Gegenzauber"), campaignOnly.map { it.spell.name }.toSet())

        val byLevel = filterAndRankSpells(entries, SpellFilterState(sortOrder = SpellSortOrder.LEVEL_ASC))
        assertEquals("Feuerblitz", byLevel.first().spell.name)

        val byName = filterAndRankSpells(entries, SpellFilterState(sortOrder = SpellSortOrder.NAME_ASC))
        assertEquals("Feuerball", byName.first().spell.name)

        val byRecent = filterAndRankSpells(entries, SpellFilterState(sortOrder = SpellSortOrder.RECENT))
        assertEquals("Gegenzauber", byRecent.first().spell.name)

        val bySchool = filterAndRankSpells(entries, SpellFilterState(sortOrder = SpellSortOrder.SCHOOL_ASC))
        assertEquals("Gegenzauber", bySchool.first().spell.name) // ABJURATION first

        val byLevelDesc = filterAndRankSpells(entries, SpellFilterState(sortOrder = SpellSortOrder.LEVEL_DESC))
        assertTrue(byLevelDesc.first().spell.level >= byLevelDesc.last().spell.level)

        val byNameDesc = filterAndRankSpells(entries, SpellFilterState(sortOrder = SpellSortOrder.NAME_DESC))
        assertEquals(byName.reversed().map { it.spell.name }, byNameDesc.map { it.spell.name })
    }
}
