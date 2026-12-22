package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.Combatant
import de.luca.dungeon_master_manager.data.Encounter
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.test.*

class EncounterTest {
    private val fight = Encounter().add(
        listOf(
            Combatant(id = "a", name = "Mira", initiative = 12, bonus = 2, entityId = "e1"),
            Combatant(id = "b", name = "Ork", initiative = 17, hp = 15, maxHp = 15),
            Combatant(id = "c", name = "Liufre", initiative = 12, bonus = 4, entityId = "e2"),
            Combatant(id = "d", name = "Später")
        )
    )

    private fun Encounter.ids() = order.joinToString("") { it.id }

    @Test
    fun turnsFollowInitiativeAndCountRounds() {
        assertEquals("bcad", fight.ids())
        val turns = generateSequence(fight.nextTurn()) { it.nextTurn() }.take(4).toList()
        assertEquals(listOf("b" to 1, "c" to 1, "a" to 1, "b" to 2), turns.map { it.activeId to it.round })
        assertEquals("a" to 1, turns.last().previousTurn().let { it.activeId to it.round })
        assertEquals(turns.first(), turns.first().previousTurn())
    }

    @Test
    fun defeatedEnemiesAreSkippedButCharactersAreNot() {
        val later = fight.update("b") { it.copy(hp = 0) }.update("c") { it.copy(hp = 0) }
        assertEquals("c", later.nextTurn().activeId)
    }

    @Test
    fun removingTheActiveCombatantPassesTheTurnOn() {
        val started = fight.nextTurn()
        assertEquals("c" to "cad", started.remove("b").let { it.activeId to it.ids() })
        assertEquals("b", started.remove("a").activeId)
        assertNull(Encounter().add(listOf(Combatant(id = "x", name = "X", initiative = 1))).nextTurn().remove("x").activeId)
    }

    @Test
    fun enemiesWithTheSameNameAreNumbered() {
        fun Encounter.names() = order.map { it.name }
        val one = Encounter().addEnemies("Goblin", 1, 2, 15, 7)
        assertEquals(listOf("Goblin"), one.names())
        assertEquals(listOf("Goblin", "Goblin 1", "Goblin 2"), one.addEnemies("Goblin", 2, 2, 15, 7).names())
        assertEquals(listOf("Goblin 1", "Goblin 2", "Goblin 3"), Encounter().addEnemies("Goblin", 2, 2, 15, 7).addEnemies("Goblin", 1, 2, 15, 7).names())
    }

    @Test
    fun onlyEnemiesWithoutAResultAreRolled() {
        val rolled = fight.add(listOf(Combatant(id = "p", name = "Neu", entityId = "e3"))).rollForEnemies(Random(1)).order.associateBy { it.id }
        assertEquals(17, rolled.getValue("b").initiative)
        assertTrue(rolled.getValue("d").initiative in 1..20)
        assertNull(rolled.getValue("p").initiative)
    }

    @Test
    fun endingKeepsTheCharactersAndSavingKeepsEverything() {
        val ended = fight.nextTurn().end()
        assertEquals(listOf("Liufre", "Mira"), ended.order.map { it.name })
        assertTrue(ended.order.all { it.initiative == null } && ended.activeId == null)
        val started = fight.nextTurn()
        assertEquals(started, Json.decodeFromString<Encounter>(Json.encodeToString(Encounter.serializer(), started)))
    }
}
