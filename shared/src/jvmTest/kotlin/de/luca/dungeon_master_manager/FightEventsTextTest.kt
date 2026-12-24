package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.FightEvent
import de.luca.dnd_exchange.FightEventKind
import de.luca.dnd_exchange.FightResult
import de.luca.dungeon_master_manager.data.eventsToMarkdown
import kotlin.test.Test
import kotlin.test.assertEquals

class FightEventsTextTest {
    private fun resultWith(vararg events: FightEvent, isShortLog: Boolean = false) = FightResult(
        name = "Ambush at the river",
        endedAt = "2026-12-23T20:15",
        rounds = 2,
        projectPath = null,
        notes = "",
        fighters = emptyList(),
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
            - Goblin 1: 7 damage, fell in round 1
            - Mira: 4 damage, 5 healed
            - Boss: 20 damage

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
            - Goblin 1: 7 damage, fell in round 1
            - Mira: 4 damage, 5 healed
            - Boss: 20 damage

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
            FightEvent(3, FightEventKind.DAMAGE, "Goblin 1", source = "Mira", amount = 5, hp = 0, maxHp = 7)
        )

        assertEquals(
            """
            ## Summary
            - Goblin 1: 15 damage, 4 healed, fell in round 1, 3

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
            - Goblin 1: 3 damage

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
}
