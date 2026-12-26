package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.FightEvent
import de.luca.dnd_exchange.FightEventKind
import de.luca.dnd_exchange.FightResult
import de.luca.dnd_exchange.FighterResult
import de.luca.dungeon_master_manager.data.eventsToMarkdown
import kotlin.test.Test
import kotlin.test.assertEquals

class FightEventsTextTest {
    private fun resultWith(
        vararg events: FightEvent,
        isShortLog: Boolean = false,
        rounds: Int = 2,
        fighters: List<FighterResult> = emptyList()
    ) = FightResult(
        name = "Ambush at the river",
        endedAt = "2026-12-23T20:15",
        rounds = rounds,
        projectPath = null,
        notes = "",
        fighters = fighters,
        outcomes = emptyList(),
        events = events.toList(),
        isShortLog = isShortLog
    )

    private val exampleEvents = arrayOf(
        FightEvent(2, FightEventKind.NOTE, null, text = "The bridge collapses"),
        FightEvent(2, FightEventKind.JOINED, "Ork"),
        FightEvent(2, FightEventKind.DAMAGE, "Boss", source = "Liufre", amount = 12, hp = 28, maxHp = 40),
        FightEvent(2, FightEventKind.DAMAGE, "Boss", source = "Mira", amount = 8, hp = 20, maxHp = 40),
        FightEvent(2, FightEventKind.CONDITION_ADDED, "Boss", source = "Liufre", amount = 3, text = "Vergiftet"),
        FightEvent(1, FightEventKind.DAMAGE, "Goblin 1", source = "Mira", amount = 7, hp = 0, maxHp = 7),
        FightEvent(1, FightEventKind.DAMAGE, "Mira", source = "Goblin 2", amount = 4),
        FightEvent(1, FightEventKind.HEALING, "Mira", amount = 5)
    )

    @Test
    fun roundsAreSortedAndFormattedAsSummaryAndWhatHappened() {
        val result = resultWith(*exampleEvents)

        assertEquals(
            """
            ## Summary
            *2 rounds (12 sec) · 31 total damage · 5 healing · biggest hit: 12 (Liufre)*
            - Goblin 1: 7 damage, fell in round 1
            - Mira: 15 damage dealt (2 hits, max 8), 1 defeated, 4 damage, 5 healed
            - Goblin 2: 4 damage dealt
            - Boss: 20 damage, conditions: Vergiftet
            - Liufre: 12 damage dealt

            ## What happened
            ### Round 1
            - Mira → Goblin 1: 7 damage, fallen
            - Goblin 2 → Mira: 4 damage
            - Mira: 5 healed
            ### Round 2
            - *The bridge collapses*
            - Ork joins the fight
            - Liufre → Boss: 12 damage, HP 28/40
            - Mira → Boss: 8 damage, HP 20/40
            - Liufre → Boss: Vergiftet (3 turns)
            """.trimIndent(),
            result.eventsToMarkdown()
        )
    }

    @Test
    fun shortLogCombinesEventsPerFighterInEachRound() {
        val result = resultWith(*exampleEvents, isShortLog = true)

        assertEquals(
            """
            ## Summary
            *2 rounds (12 sec) · 31 total damage · 5 healing · biggest hit: 12 (Liufre)*
            - Goblin 1: 7 damage, fell in round 1
            - Mira: 15 damage dealt (2 hits, max 8), 1 defeated, 4 damage, 5 healed
            - Goblin 2: 4 damage dealt
            - Boss: 20 damage, conditions: Vergiftet
            - Liufre: 12 damage dealt

            ## What happened
            ### Round 1
            - Goblin 1: 7 damage, fallen
            - Mira: 4 damage, 5 healed
            ### Round 2
            - *The bridge collapses*
            - Ork joins the fight
            - Boss: 20 damage (2 hits), HP 20/40, Vergiftet (3 turns)
            """.trimIndent(),
            result.eventsToMarkdown()
        )
    }

    @Test
    fun summaryCountsEveryTimeFighterFallsFromAboveZero() {
        val result = resultWith(
            FightEvent(1, FightEventKind.DAMAGE, "Goblin 1", source = "Mira", amount = 7, hp = 0, maxHp = 7),
            FightEvent(1, FightEventKind.DAMAGE, "Goblin 1", source = "Liufre", amount = 3, hp = 0, maxHp = 7),
            FightEvent(2, FightEventKind.HEALING, "Goblin 1", amount = 4, hp = 4, maxHp = 7),
            FightEvent(3, FightEventKind.DAMAGE, "Goblin 1", source = "Mira", amount = 5, hp = 0, maxHp = 7),
            rounds = 3
        )

        assertEquals(
            """
            ## Summary
            *3 rounds (18 sec) · 15 total damage · 4 healing · biggest hit: 7 (Mira)*
            - Goblin 1: 15 damage, 4 healed, fell in round 1, 3
            - Mira: 12 damage dealt (2 hits, max 7), 2 defeated
            - Liufre: 3 damage dealt

            ## What happened
            ### Round 1
            - Mira → Goblin 1: 7 damage, fallen
            - Liufre → Goblin 1: 3 damage, fallen
            ### Round 2
            - Goblin 1: 4 healed, HP 4/7
            ### Round 3
            - Mira → Goblin 1: 5 damage, fallen
            """.trimIndent(),
            result.eventsToMarkdown()
        )
    }

    @Test
    fun onlyNotesOmitSummary() {
        val result = resultWith(
            FightEvent(1, FightEventKind.NOTE, null, text = "The bridge collapses")
        )

        assertEquals(
            """
            ## What happened
            ### Round 1
            - *The bridge collapses*
            """.trimIndent(),
            result.eventsToMarkdown()
        )
    }

    @Test
    fun namesWithLineBreaksStayInOneLineAndEmptyEventsAreOmitted() {
        val multiline = resultWith(
            FightEvent(1, FightEventKind.DAMAGE, "Goblin\n1", source = "Mira\n  die  Heldin", amount = 3, hp = 4, maxHp = 7),
            FightEvent(1, FightEventKind.LEFT, "Ork\n2"),
            FightEvent(1, FightEventKind.CONDITION_ADDED, "Boss", amount = 1, text = "Betäubt\nkurz"),
            FightEvent(1, FightEventKind.CONDITION_REMOVED, "Boss", text = "Vergiftet\n"),
            FightEvent(2, FightEventKind.HP_SET, "Boss", hp = null)
        )

        assertEquals(
            """
            ## Summary
            *2 rounds (12 sec) · 3 total damage · biggest hit: 3 (Mira die Heldin)*
            - Goblin 1: 3 damage
            - Mira die Heldin: 3 damage dealt
            - Boss: conditions: Betäubt kurz

            ## What happened
            ### Round 1
            - Mira die Heldin → Goblin 1: 3 damage, HP 4/7
            - Ork 2 leaves the fight
            - Boss: Betäubt kurz (1 turn)
            - Boss: no longer Vergiftet
            """.trimIndent(),
            multiline.eventsToMarkdown()
        )

        assertEquals("", resultWith(FightEvent(1, FightEventKind.HP_SET, "Boss", hp = null)).eventsToMarkdown())
    }

    @Test
    fun summaryCollectsHighlightsDamageDealtKillsHealingTempHpDeathSavesRevivesAndConditions() {
        val result = resultWith(
            FightEvent(1, FightEventKind.TEMP_HP, "Alrik", source = "Mira", amount = 10),
            FightEvent(1, FightEventKind.DAMAGE, "Alrik", source = "Goblin", amount = 22, hp = 0, maxHp = 20, absorbed = 10, overkill = 0),
            FightEvent(1, FightEventKind.CONDITION_ADDED, "Alrik", text = "Vergiftet"),
            FightEvent(1, FightEventKind.CONDITION_ADDED, "Alrik", text = "Liegend"),
            FightEvent(1, FightEventKind.CONDITION_ADDED, "Alrik", text = "Vergiftet"),
            FightEvent(2, FightEventKind.DEATH_SAVE, "Alrik", amount = 1, text = "success"),
            FightEvent(2, FightEventKind.DEATH_SAVE, "Alrik", amount = 1, text = "failure"),
            FightEvent(2, FightEventKind.REVIVED, "Alrik", source = "Mira", amount = 6, hp = 6, maxHp = 20),
            FightEvent(3, FightEventKind.HEALING, "Alrik", source = "Mira", amount = 8, hp = 14, maxHp = 20),
            FightEvent(3, FightEventKind.DAMAGE, "Goblin", source = "Alrik", amount = 14, hp = 0, maxHp = 12, overkill = 2),
            rounds = 12,
            fighters = listOf(
                FighterResult("Mira", null, true, 20, 20),
                FighterResult("Alrik", null, true, 14, 20),
                FighterResult("Idle", null, false, 10, 10),
                FighterResult("Goblin", null, false, 0, 12)
            )
        )

        val summary = result.eventsToMarkdown().substringBefore("\n\n## What happened")
        assertEquals(
            """
            ## Summary
            *12 rounds (1 min 12 sec) · 36 total damage · 14 healing · biggest hit: 22 (Goblin)*
            - Mira: 14 healing given
            - Alrik: 14 damage dealt, 1 defeated, 22 damage, 14 healed, 10 temp HP, death saves: 1✓ 1✗, fell in round 1, revived in round 2, conditions: Vergiftet, Liegend
            - Goblin: 22 damage dealt, 1 defeated, 14 damage, fell in round 3
            """.trimIndent(),
            summary
        )
    }

    @Test
    fun extendedEventKindsAbsorbedOverkillAndCausesAreFormatted() {
        val events = arrayOf(
            FightEvent(1, FightEventKind.DAMAGE, "Alrik", source = "Mira", amount = 10, hp = 16, maxHp = 20, absorbed = 6),
            FightEvent(1, FightEventKind.DAMAGE, "Goblin", source = "Mira", amount = 18, hp = 0, maxHp = 12, text = "Brennend", overkill = 6),
            FightEvent(1, FightEventKind.HEALING, "Alrik", source = "Mira", amount = 4, hp = 20, maxHp = 20, text = "Regeneration"),
            FightEvent(1, FightEventKind.TEMP_HP, "Alrik", source = "Mira", amount = 8),
            FightEvent(1, FightEventKind.TEMP_HP, "Alrik", amount = 0),
            FightEvent(1, FightEventKind.STAT_CHANGED, "Alrik", amount = 18, hp = 15, text = "ac"),
            FightEvent(1, FightEventKind.STAT_CHANGED, "Alrik", amount = 25, hp = 20, text = "max_hp"),
            FightEvent(1, FightEventKind.COUNTER_CHANGED, "Alrik", amount = 2, maxHp = 3, text = "Zauberplatz"),
            FightEvent(1, FightEventKind.COUNTER_CHANGED, "Alrik", amount = 4, text = "Ki"),
            FightEvent(1, FightEventKind.CONDITION_REMOVED, "Goblin", amount = 1, text = "Vergiftet"),
            FightEvent(2, FightEventKind.DEATH_SAVE, "Alrik", amount = 1, text = "success"),
            FightEvent(2, FightEventKind.DEATH_SAVE, "Alrik", amount = 3, text = "success"),
            FightEvent(2, FightEventKind.DEATH_SAVE, "Goblin", amount = 3, text = "failure"),
            FightEvent(2, FightEventKind.REVIVED, "Alrik", source = "Mira", amount = 5, hp = 5, maxHp = 20),
            FightEvent(2, FightEventKind.REVIVED, "Mira", amount = 3, text = "Regeneration")
        )

        val full = resultWith(*events).eventsToMarkdown()
        val whatHappened = full.substringAfter("## What happened\n")
        assertEquals(
            """
            ### Round 1
            - Mira → Alrik: 10 damage (6 absorbed by temp HP), HP 16/20
            - Mira → Goblin: 18 damage (Brennend), fallen (6 overkill)
            - Mira → Alrik: 4 healed (Regeneration), HP 20/20
            - Mira → Alrik: 8 temp HP
            - Alrik: no temp HP left
            - Alrik: AC 15 → 18
            - Alrik: Max HP 20 → 25
            - Alrik: Zauberplatz 2/3
            - Alrik: Ki 4
            - Goblin: Vergiftet expired
            ### Round 2
            - Alrik: death save succeeded (1/3)
            - Alrik: death save succeeded (3/3, stable)
            - Goblin: death save failed (3/3, dead)
            - Mira → Alrik: revived (+5 HP), HP 5/20
            - Mira: revived (+3 HP, Regeneration)
            """.trimIndent(),
            whatHappened
        )

        val short = resultWith(*events, isShortLog = true).eventsToMarkdown()
        val shortWhatHappened = short.substringAfter("## What happened\n")
        assertEquals(
            """
            ### Round 1
            - Alrik: 10 damage, 4 healed, HP 20/20, 8 temp HP, no temp HP left, AC 15 → 18, Max HP 20 → 25, Zauberplatz 2/3, Ki 4
            - Goblin: 18 damage, fallen (6 overkill), Vergiftet expired
            ### Round 2
            - Alrik: 5 healed, HP 5/20, death save succeeded (1/3), death save succeeded (3/3, stable), revived (+5 HP)
            - Goblin: death save failed (3/3, dead)
            - Mira: 3 healed, revived (+3 HP, Regeneration)
            """.trimIndent(),
            shortWhatHappened
        )
    }

    @Test
    fun summaryGroupsByTeamsWithTotalsAndKeepsSingleTeamFlat() {
        val events = arrayOf(
            FightEvent(1, FightEventKind.DAMAGE, "Goblin 1", source = "Mira", amount = 14, hp = 0, maxHp = 12, overkill = 2),
            FightEvent(1, FightEventKind.DAMAGE, "Alrik", source = "Goblin 1", amount = 10, hp = 10, maxHp = 20),
            FightEvent(2, FightEventKind.HEALING, "Alrik", source = "Mira", amount = 6, hp = 16, maxHp = 20),
            FightEvent(2, FightEventKind.DAMAGE, "Goblin 2", source = "Alrik", amount = 12, hp = 3, maxHp = 15),
            FightEvent(2, FightEventKind.DAMAGE, "Bystander", source = "Goblin 2", amount = 4, hp = 6, maxHp = 10)
        )
        val multiTeam = resultWith(
            *events,
            rounds = 4,
            fighters = listOf(
                FighterResult("Mira", null, true, 20, 20, team = "Heroes"),
                FighterResult("Alrik", null, true, 16, 20, team = "Heroes"),
                FighterResult("Goblin 1", null, false, 0, 12, team = "Goblins"),
                FighterResult("Goblin 2", null, false, 3, 15, team = "Goblins"),
                FighterResult("Bystander", null, false, 6, 10, team = null)
            )
        )

        assertEquals(
            """
            ## Summary
            *4 rounds (24 sec) · 40 total damage · 6 healing · biggest hit: 14 (Mira)*
            - Bystander: 4 damage

            ### Heroes (26 damage dealt, 10 taken)
            - Mira: 14 damage dealt, 1 defeated, 6 healing given
            - Alrik: 12 damage dealt, 10 damage, 6 healed

            ### Goblins (14 damage dealt, 26 taken)
            - Goblin 1: 10 damage dealt, 14 damage, fell in round 1
            - Goblin 2: 4 damage dealt, 12 damage
            """.trimIndent(),
            multiTeam.eventsToMarkdown().substringBefore("\n\n## What happened")
        )

        val singleTeam = resultWith(
            FightEvent(1, FightEventKind.DAMAGE, "Alrik", source = "Mira", amount = 5, hp = 15, maxHp = 20),
            rounds = 1,
            fighters = listOf(
                FighterResult("Mira", null, true, 20, 20, team = "Heroes"),
                FighterResult("Alrik", null, true, 15, 20, team = "Heroes")
            )
        )
        assertEquals(
            """
            ## Summary
            *1 round (6 sec) · 5 total damage · biggest hit: 5 (Mira)*
            - Mira: 5 damage dealt
            - Alrik: 5 damage
            """.trimIndent(),
            singleTeam.eventsToMarkdown().substringBefore("\n\n## What happened")
        )
    }
}
