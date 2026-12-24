package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.FightEvent
import de.luca.dnd_exchange.FightEventKind
import de.luca.dnd_exchange.FightResult
import de.luca.dungeon_master_manager.i18n.strings

internal fun FightResult.eventsToMarkdown(): String {
    val rounds = events
        .groupBy { it.round }
        .toSortedMap()
        .mapNotNull { (round, roundEvents) ->
            val lines = roundEvents.mapNotNull { it.toLine() }
            if (lines.isEmpty()) null else round to lines
        }
    if (rounds.isEmpty()) return ""

    return buildString {
        appendLine("## ${strings.fight.whatHappened}")
        for ((round, lines) in rounds) {
            appendLine("### ${strings.fight.roundNumber(round)}")
            lines.forEach(::appendLine)
        }
    }.trimEnd()
}

private fun FightEvent.toLine(): String? = when (kind) {
    FightEventKind.NOTE -> text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { "- *$it*" }
    FightEventKind.JOINED -> fighter?.oneLine()?.takeIf { it.isNotEmpty() }?.let { "- ${strings.fight.joined(it)}" }
    FightEventKind.LEFT -> fighter?.oneLine()?.takeIf { it.isNotEmpty() }?.let { "- ${strings.fight.left(it)}" }
    FightEventKind.DAMAGE -> fighterLine {
        listOfNotNull(amount?.let(strings.fight::damageTaken), hpState(hp, maxHp))
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ")
    }
    FightEventKind.HEALING -> fighterLine {
        listOfNotNull(amount?.let(strings.fight::healed), hpState(hp, maxHp))
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ")
    }
    FightEventKind.HP_SET -> fighterLine { hpState(hp, maxHp) }
    FightEventKind.CONDITION_ADDED -> fighterLine {
        text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionAdded(it, amount) }
    }
    FightEventKind.CONDITION_REMOVED -> fighterLine {
        text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionRemoved(it) }
    }
}

private fun FightEvent.fighterLine(detail: () -> String?): String? {
    val target = fighter?.oneLine()?.takeIf { it.isNotEmpty() } ?: return null
    val text = detail() ?: return null
    val actor = source?.oneLine()?.takeIf { it.isNotEmpty() && it != target }
    val subject = if (actor != null) "$actor → $target" else target
    return "- $subject: $text"
}

private fun hpState(hp: Int?, maxHp: Int?): String? = when {
    hp == null -> null
    hp <= 0 -> strings.fight.fallen
    else -> strings.fight.hpNow(hp.toLong(), maxHp?.toLong())
}
