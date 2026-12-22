package de.luca.dungeon_master_manager.data

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.random.Random

@Serializable
data class Combatant(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** The result of the roll including [bonus], or null before rolling. */
    val initiative: Int? = null,
    val bonus: Int = 0,
    val armorClass: Int? = null,
    val hp: Int? = null,
    val maxHp: Int? = null,
    val notes: String = "",
    /** Set for characters. Their hit points are kept in the linked character sheet. */
    val entityId: String? = null
) {
    val isDefeated: Boolean get() = entityId == null && hp == 0
}

/** A fight in turn order. */
@Serializable
data class Encounter(
    private val combatants: List<Combatant> = emptyList(),
    val activeId: String? = null,
    val round: Int = 1
) {
    /** Highest initiative first, ties by bonus. Whoever has not rolled yet comes last. */
    val order: List<Combatant>
        get() = combatants.sortedWith(
            compareByDescending<Combatant> { it.initiative ?: Int.MIN_VALUE }.thenByDescending { it.bonus }
        )

    private val Combatant.takesTurns get() = initiative != null && !isDefeated

    fun update(id: String, change: (Combatant) -> Combatant): Encounter =
        copy(combatants = combatants.map { if (it.id == id) change(it) else it })

    fun add(new: List<Combatant>): Encounter = copy(combatants = combatants + new)

    /** Adds [count] enemies. They are numbered if there are several with that name. */
    fun addEnemies(name: String, count: Int, bonus: Int, armorClass: Int?, hp: Int?): Encounter {
        val numbered = Regex(Regex.escape(name) + """ (\d+)""")
        val highest = combatants.maxOfOrNull { numbered.matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull() ?: 0 } ?: 0
        val isNumbered = count > 1 || highest > 0 || combatants.any { it.name == name }
        return add(List(count) { index ->
            val fullName = if (isNumbered) "$name ${highest + index + 1}" else name
            Combatant(name = fullName, bonus = bonus, armorClass = armorClass, hp = hp, maxHp = hp)
        })
    }

    fun remove(id: String): Encounter {
        val withoutTurn = if (id == activeId) nextTurn().let { if (it.activeId == id) it.copy(activeId = null) else it } else this
        return withoutTurn.copy(combatants = combatants.filterNot { it.id == id })
    }

    /** Rolls for all enemies without a result. Players roll for themselves. */
    fun rollForEnemies(random: Random = Random): Encounter = copy(combatants = combatants.map {
        if (it.entityId == null && it.initiative == null) it.copy(initiative = random.nextInt(1, 21) + it.bonus) else it
    })

    fun nextTurn(): Encounter {
        val order = order
        val start = order.indexOfFirst { it.id == activeId }
        val next = order.drop(start + 1).firstOrNull { it.takesTurns }
        if (next != null) return copy(activeId = next.id)
        val first = order.firstOrNull { it.takesTurns } ?: return copy(activeId = null)
        return copy(activeId = first.id, round = if (start >= 0) round + 1 else round)
    }

    fun previousTurn(): Encounter {
        val order = order
        val start = order.indexOfFirst { it.id == activeId }
        if (start < 0) return this
        val previous = order.take(start).lastOrNull { it.takesTurns }
        if (previous != null) return copy(activeId = previous.id)
        if (round == 1) return this
        return copy(activeId = order.last { it.takesTurns || it.id == activeId }.id, round = round - 1)
    }

    /** Keeps the characters for the next fight. */
    fun end(): Encounter = Encounter(combatants.filter { it.entityId != null }.map { it.copy(initiative = null, notes = "") })
}
