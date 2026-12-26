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
    var damageDealt = 0
    var hitsDealt = 0
    var maxHitDealt = 0
    var defeated = 0
    var damageTaken = 0
    var healingGiven = 0
    var healingReceived = 0
    var tempHpReceived = 0
    var deathSaveSuccesses = 0
    var deathSaveFailures = 0
    var stabilized = false
    var diedBySaves = false
    var wasAtZero = false
    val fellInRounds = mutableListOf<Int>()
    val revivedInRounds = mutableListOf<Int>()
    val conditionsReceived = LinkedHashSet<String>()

    fun format(name: String): String? {
        val parts = listOfNotNull(
            damageDealt.takeIf { it > 0 }?.let { strings.fight.damageDealt(it, hitsDealt, maxHitDealt) },
            defeated.takeIf { it > 0 }?.let(strings.fight::defeatedCount),
            damageTaken.takeIf { it > 0 }?.let(strings.fight::damageTaken),
            healingGiven.takeIf { it > 0 }?.let(strings.fight::healingGiven),
            healingReceived.takeIf { it > 0 }?.let(strings.fight::healed),
            tempHpReceived.takeIf { it > 0 }?.let(strings.fight::tempHp),
            if (deathSaveSuccesses > 0 || deathSaveFailures > 0) {
                strings.fight.deathSavesSummary(deathSaveSuccesses, deathSaveFailures, stabilized, diedBySaves)
            } else null,
            fellInRounds.takeIf { it.isNotEmpty() }?.let { strings.fight.fellInRound(it.joinToString(", ")) },
            revivedInRounds.takeIf { it.isNotEmpty() }?.let { strings.fight.revivedInRound(it.joinToString(", ")) },
            conditionsReceived.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionsSummary(it.joinToString(", ")) }
        )
        return if (parts.isEmpty()) null else "- $name: ${parts.joinToString(", ")}"
    }
}

private fun FightResult.summaryLines(eventsByRound: Map<Int, List<FightEvent>>): List<String> {
    val byFighter = LinkedHashMap<String, FighterSummary>()
    for (fighter in fighters) {
        val name = fighter.name.oneLine()
        if (name.isNotEmpty()) byFighter.getOrPut(name) { FighterSummary() }
    }
    var totalDamage = 0
    var totalHealing = 0
    var biggestHit: Pair<String, Int>? = null

    for ((round, roundEvents) in eventsByRound) {
        for (event in roundEvents) {
            val targetName = event.fighter?.oneLine()?.takeIf { it.isNotEmpty() }
            val sourceName = event.source?.oneLine()?.takeIf { it.isNotEmpty() && it != targetName }
            when (event.kind) {
                FightEventKind.DAMAGE -> {
                    val target = targetName?.let { byFighter.getOrPut(it) { FighterSummary() } }
                    val amt = event.amount?.takeIf { it > 0 }
                    if (amt != null) {
                        totalDamage += amt
                        val hitActor = sourceName ?: targetName
                        if (hitActor != null && (biggestHit == null || amt > biggestHit.second)) {
                            biggestHit = hitActor to amt
                        }
                        if (target != null) target.damageTaken += amt
                        if (sourceName != null) {
                            val src = byFighter.getOrPut(sourceName) { FighterSummary() }
                            src.damageDealt += amt
                            src.hitsDealt += 1
                            if (amt > src.maxHitDealt) src.maxHitDealt = amt
                        }
                    }
                    val hp = event.hp
                    if (target != null && hp != null) {
                        if (hp <= 0 && !target.wasAtZero) {
                            target.fellInRounds += round
                            if (sourceName != null) {
                                byFighter.getOrPut(sourceName) { FighterSummary() }.defeated += 1
                            }
                        }
                        target.wasAtZero = hp <= 0
                    }
                }
                FightEventKind.HEALING -> {
                    val target = targetName?.let { byFighter.getOrPut(it) { FighterSummary() } }
                    val amt = event.amount?.takeIf { it > 0 }
                    if (amt != null) {
                        totalHealing += amt
                        if (target != null) target.healingReceived += amt
                        if (sourceName != null) {
                            byFighter.getOrPut(sourceName) { FighterSummary() }.healingGiven += amt
                        }
                    }
                    val hp = event.hp
                    if (target != null && hp != null) {
                        if (hp <= 0 && !target.wasAtZero) target.fellInRounds += round
                        target.wasAtZero = hp <= 0
                    }
                }
                FightEventKind.REVIVED -> {
                    val target = targetName?.let { byFighter.getOrPut(it) { FighterSummary() } }
                    val amt = event.amount?.takeIf { it > 0 }
                    if (amt != null) {
                        totalHealing += amt
                        if (target != null) target.healingReceived += amt
                        if (sourceName != null) {
                            byFighter.getOrPut(sourceName) { FighterSummary() }.healingGiven += amt
                        }
                    }
                    if (target != null) {
                        target.revivedInRounds += round
                        target.wasAtZero = false
                    }
                }
                FightEventKind.TEMP_HP -> {
                    val amt = event.amount?.takeIf { it > 0 }
                    if (targetName != null && amt != null) {
                        byFighter.getOrPut(targetName) { FighterSummary() }.tempHpReceived += amt
                    }
                }
                FightEventKind.DEATH_SAVE -> {
                    if (targetName != null) {
                        val target = byFighter.getOrPut(targetName) { FighterSummary() }
                        if (event.text == "success") {
                            target.deathSaveSuccesses += 1
                            if ((event.amount ?: 0) >= 3) target.stabilized = true
                        } else {
                            target.deathSaveFailures += 1
                            if ((event.amount ?: 0) >= 3) target.diedBySaves = true
                        }
                    }
                }
                FightEventKind.HP_SET -> {
                    val hp = event.hp
                    if (targetName != null && hp != null) {
                        val target = byFighter.getOrPut(targetName) { FighterSummary() }
                        if (hp <= 0 && !target.wasAtZero) target.fellInRounds += round
                        target.wasAtZero = hp <= 0
                    }
                }
                FightEventKind.CONDITION_ADDED -> {
                    val cond = event.text?.oneLine()?.takeIf { it.isNotEmpty() }
                    if (targetName != null && cond != null) {
                        byFighter.getOrPut(targetName) { FighterSummary() }.conditionsReceived += cond
                    }
                }
                else -> {}
            }
        }
    }

    val activeEntries = byFighter.entries.mapNotNull { (name, summary) ->
        summary.format(name)?.let { line -> Triple(name, summary, line) }
    }
    if (activeEntries.isEmpty()) return emptyList()

    val highlightParts = listOfNotNull(
        rounds.takeIf { it > 0 }?.let(strings.fight::inGameDuration),
        totalDamage.takeIf { it > 0 }?.let(strings.fight::totalDamage),
        totalHealing.takeIf { it > 0 }?.let(strings.fight::totalHealing),
        biggestHit?.let { (actor, amount) -> strings.fight.biggestHit(amount, actor) }
    )
    val highlightLine = highlightParts.takeIf { it.isNotEmpty() }?.let { "*${it.joinToString(" · ")}*" }

    val teamByFighterName = LinkedHashMap<String, String?>()
    for (fighter in fighters) {
        val name = fighter.name.oneLine()
        if (name.isNotEmpty() && name !in teamByFighterName) {
            teamByFighterName[name] = fighter.team?.oneLine()?.takeIf { it.isNotEmpty() }
        }
    }
    val grouped = activeEntries.groupBy { (name, _, _) -> teamByFighterName[name] }
    if (grouped.size < 2) {
        return listOfNotNull(highlightLine) + activeEntries.map { it.third }
    }

    return buildList {
        highlightLine?.let(::add)
        grouped[null].orEmpty().forEach { add(it.third) }
        for ((team, members) in grouped) {
            if (team == null) continue
            add("")
            val dealt = members.sumOf { it.second.damageDealt }
            val taken = members.sumOf { it.second.damageTaken }
            val totals = strings.fight.teamTotals(dealt, taken)
            add(if (totals.isEmpty()) "### $team" else "### $team ($totals)")
            members.forEach { add(it.third) }
        }
    }
}

private class ShortRoundFighter {
    var damage = 0
    var hits = 0
    var healing = 0
    var lastHp: Int? = null
    var lastMaxHp: Int? = null
    var lastOverkill: Int? = null
    val details = mutableListOf<String>()
}

private fun shortRoundLines(roundEvents: List<FightEvent>): List<String> {
    val general = mutableListOf<String>()
    val byFighter = LinkedHashMap<String, ShortRoundFighter>()
    for (event in roundEvents) {
        when (event.kind) {
            FightEventKind.NOTE, FightEventKind.JOINED, FightEventKind.LEFT -> event.toLine()?.let(general::add)
            else -> {
                val name = event.fighter?.oneLine()?.takeIf { it.isNotEmpty() } ?: continue
                val detail = when (event.kind) {
                    FightEventKind.CONDITION_ADDED -> event.text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionAdded(it, event.amount) }
                    FightEventKind.CONDITION_REMOVED -> event.text?.oneLine()?.takeIf { it.isNotEmpty() }?.let {
                        if (event.amount == 1) strings.fight.conditionExpired(it) else strings.fight.conditionRemoved(it)
                    }
                    FightEventKind.REVIVED -> strings.fight.revived(event.amount, event.text?.oneLine()?.takeIf { it.isNotEmpty() })
                    FightEventKind.DEATH_SAVE -> strings.fight.deathSave(event.text == "success", event.amount ?: 0)
                    FightEventKind.TEMP_HP -> event.amount?.takeIf { it > 0 }?.let(strings.fight::tempHp) ?: strings.fight.tempHpCleared
                    FightEventKind.STAT_CHANGED -> event.text?.oneLine()?.takeIf { it.isNotEmpty() }?.let {
                        strings.fight.statChanged(it, event.hp, event.amount)
                    }
                    FightEventKind.COUNTER_CHANGED -> event.text?.oneLine()?.takeIf { it.isNotEmpty() }?.let {
                        val value = event.maxHp?.let { max -> "${event.amount ?: 0}/$max" } ?: "${event.amount ?: 0}"
                        "$it $value"
                    }
                    else -> null
                }
                val damage = if (event.kind == FightEventKind.DAMAGE) event.amount?.takeIf { it > 0 } else null
                val healing = if (event.kind == FightEventKind.HEALING || event.kind == FightEventKind.REVIVED) {
                    event.amount?.takeIf { it > 0 }
                } else null
                val updatesHp = event.kind == FightEventKind.DAMAGE || event.kind == FightEventKind.HEALING ||
                    event.kind == FightEventKind.REVIVED || event.kind == FightEventKind.HP_SET
                val hp = if (updatesHp) event.hp else null
                if (damage == null && healing == null && hp == null && detail == null) continue

                val state = byFighter.getOrPut(name) { ShortRoundFighter() }
                if (damage != null) {
                    state.damage += damage
                    state.hits += 1
                }
                if (healing != null) state.healing += healing
                if (hp != null) {
                    state.lastHp = hp
                    state.lastMaxHp = event.maxHp
                    state.lastOverkill = if (event.kind == FightEventKind.DAMAGE) event.overkill else null
                }
                if (detail != null) state.details += detail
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
            hpState(state.lastHp, state.lastMaxHp, state.lastOverkill)?.let(::add)
            addAll(state.details)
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
        val damagePart = amount?.let { amt ->
            val base = strings.fight.damageTaken(amt)
            val extras = listOfNotNull(
                text?.oneLine()?.takeIf { it.isNotEmpty() },
                absorbed?.takeIf { it > 0 }?.let(strings.fight::absorbedByTempHp)
            )
            if (extras.isEmpty()) base else "$base (${extras.joinToString(", ")})"
        }
        listOfNotNull(damagePart, hpState(hp, maxHp, overkill))
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ")
    }
    FightEventKind.HEALING -> fighterLine {
        val healingPart = amount?.let { amt ->
            val base = strings.fight.healed(amt)
            val cause = text?.oneLine()?.takeIf { it.isNotEmpty() }
            if (cause != null) "$base ($cause)" else base
        }
        listOfNotNull(healingPart, hpState(hp, maxHp))
            .takeIf { it.isNotEmpty() }
            ?.joinToString(", ")
    }
    FightEventKind.REVIVED -> fighterLine {
        listOfNotNull(
            strings.fight.revived(amount, text?.oneLine()?.takeIf { it.isNotEmpty() }),
            hpState(hp, maxHp)
        ).joinToString(", ")
    }
    FightEventKind.DEATH_SAVE -> fighterLine {
        strings.fight.deathSave(text == "success", amount ?: 0)
    }
    FightEventKind.TEMP_HP -> fighterLine {
        amount?.takeIf { it > 0 }?.let(strings.fight::tempHp) ?: strings.fight.tempHpCleared
    }
    FightEventKind.HP_SET -> fighterLine { hpState(hp, maxHp) }
    FightEventKind.STAT_CHANGED -> fighterLine {
        text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.statChanged(it, hp, amount) }
    }
    FightEventKind.COUNTER_CHANGED -> fighterLine {
        text?.oneLine()?.takeIf { it.isNotEmpty() }?.let {
            val value = maxHp?.let { max -> "${amount ?: 0}/$max" } ?: "${amount ?: 0}"
            "$it $value"
        }
    }
    FightEventKind.CONDITION_ADDED -> fighterLine {
        text?.oneLine()?.takeIf { it.isNotEmpty() }?.let { strings.fight.conditionAdded(it, amount) }
    }
    FightEventKind.CONDITION_REMOVED -> fighterLine {
        text?.oneLine()?.takeIf { it.isNotEmpty() }?.let {
            if (amount == 1) strings.fight.conditionExpired(it) else strings.fight.conditionRemoved(it)
        }
    }
}

private fun FightEvent.fighterLine(detail: () -> String?): String? {
    val target = fighter?.oneLine()?.takeIf { it.isNotEmpty() } ?: return null
    val text = detail() ?: return null
    val actor = source?.oneLine()?.takeIf { it.isNotEmpty() && it != target }
    val subject = if (actor != null) "$actor → $target" else target
    return "- $subject: $text"
}

private fun hpState(hp: Int?, maxHp: Int?, overkill: Int? = null): String? = when {
    hp == null -> null
    hp <= 0 -> if (overkill != null && overkill > 0) "${strings.fight.fallen} (${strings.fight.overkill(overkill)})" else strings.fight.fallen
    else -> strings.fight.hpNow(hp.toLong(), maxHp?.toLong())
}
