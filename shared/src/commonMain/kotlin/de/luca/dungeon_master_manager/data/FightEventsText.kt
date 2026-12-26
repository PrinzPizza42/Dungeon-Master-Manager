package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.FightEvent
import de.luca.dnd_exchange.FightEventKind
import de.luca.dnd_exchange.FightResult
import de.luca.dungeon_master_manager.i18n.strings

internal fun FightResult.eventsToMarkdown(): String {
    val eventsByRound = events.groupBy { it.round }.toSortedMap()
    val summaryLines = summaryLines(eventsByRound)
    val rounds = eventsByRound.mapNotNull { (round, roundEvents) ->
        val lines = if (isShortLog) shortRoundLines(roundEvents) else roundEvents.mapNotNull { it.toLine() }
        if (lines.isEmpty()) null else round to lines
    }
    val sections = listOfNotNull(
        summaryLines.takeIf { it.isNotEmpty() }?.let { lines ->
            buildString {
                appendLine("## ${strings.fight.summary}")
                lines.forEach(::appendLine)
            }.trimEnd()
        },
        rounds.takeIf { it.isNotEmpty() }?.let {
            buildString {
                appendLine("## ${strings.fight.whatHappened}")
                for ((round, lines) in it) {
                    appendLine("### ${strings.fight.roundNumber(round)}")
                    lines.forEach(::appendLine)
                }
            }.trimEnd()
        }
    )
    return sections.joinToString("\n\n")
}

private class FighterSummary {
    var damage = 0
    var healing = 0
    var wasAtZero = false
    val fellInRounds = mutableListOf<Int>()
}

private fun summaryLines(eventsByRound: Map<Int, List<FightEvent>>): List<String> {
    val byFighter = LinkedHashMap<String, FighterSummary>()
    for ((round, roundEvents) in eventsByRound) {
        for (event in roundEvents) {
            val name = event.fighter?.oneLine()?.takeIf { it.isNotEmpty() } ?: continue
            val summary = byFighter.getOrPut(name) { FighterSummary() }
            when (event.kind) {
                FightEventKind.DAMAGE -> event.amount?.takeIf { it > 0 }?.let { summary.damage += it }
                FightEventKind.HEALING -> event.amount?.takeIf { it > 0 }?.let { summary.healing += it }
                else -> {}
            }
            val hp = event.hp
            if (hp != null) {
                if (hp <= 0 && !summary.wasAtZero) summary.fellInRounds += round
                summary.wasAtZero = hp <= 0
            }
        }
    }
    return byFighter.entries.mapNotNull { (name, summary) ->
        if (summary.damage == 0 && summary.healing == 0) return@mapNotNull null
        val parts = listOfNotNull(
            summary.damage.takeIf { it > 0 }?.let(strings.fight::damageTaken),
            summary.healing.takeIf { it > 0 }?.let(strings.fight::healed),
            summary.fellInRounds.takeIf { it.isNotEmpty() }?.let { strings.fight.fellInRound(it.joinToString(", ")) }
        )
        "- $name: ${parts.joinToString(", ")}"
    }
}

private class ShortRoundFighter {
    var damage = 0
    var hits = 0
    var healing = 0
    var lastHp: Int? = null
    var lastMaxHp: Int? = null
    val conditions = mutableListOf<String>()
}

private fun shortRoundLines(roundEvents: List<FightEvent>): List<String> {
    val general = mutableListOf<String>()
    val byFighter = LinkedHashMap<String, ShortRoundFighter>()
    for (event in roundEvents) {
        when (event.kind) {
            FightEventKind.NOTE, FightEventKind.JOINED, FightEventKind.LEFT -> event.toLine()?.let(general::add)
            else -> {
                val name = event.fighter?.oneLine()?.takeIf { it.isNotEmpty() } ?: continue
                val condition = when (event.kind) {
                    FightEventKind.CONDITION_ADDED -> event.text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionAdded(it, event.amount) }
                    FightEventKind.CONDITION_REMOVED -> event.text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionRemoved(it) }
                    else -> null
                }
                val damage = if (event.kind == FightEventKind.DAMAGE) event.amount?.takeIf { it > 0 } else null
                val healing = if (event.kind == FightEventKind.HEALING) event.amount?.takeIf { it > 0 } else null
                if (damage == null && healing == null && event.hp == null && condition == null) continue

                val state = byFighter.getOrPut(name) { ShortRoundFighter() }
                if (damage != null) {
                    state.damage += damage
                    state.hits += 1
                }
                if (healing != null) state.healing += healing
                if (event.hp != null) {
                    state.lastHp = event.hp
                    state.lastMaxHp = event.maxHp
                }
                if (condition != null) state.conditions += condition
            }
        }
    }
    val fighterLines = byFighter.entries.mapNotNull { (name, state) ->
        val damagePart = state.damage.takeIf { it > 0 }?.let { total ->
            val text = strings.fight.damageTaken(total)
            if (state.hits >= 2) "$text (${strings.fight.hits(state.hits)})" else text
        }
        val parts = buildList {
            damagePart?.let(::add)
            state.healing.takeIf { it > 0 }?.let { add(strings.fight.healed(it)) }
            hpState(state.lastHp, state.lastMaxHp)?.let(::add)
            addAll(state.conditions)
        }
        if (parts.isEmpty()) null else "- $name: ${parts.joinToString(", ")}"
    }
    return general + fighterLines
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
    else -> null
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
