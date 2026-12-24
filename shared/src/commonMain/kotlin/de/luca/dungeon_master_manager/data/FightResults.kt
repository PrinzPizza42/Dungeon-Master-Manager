package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.EntityOutcome
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.ExchangeFolder
import de.luca.dnd_exchange.FightResult
import de.luca.dnd_exchange.FighterResult
import de.luca.dnd_exchange.NewerFormatException
import de.luca.dungeon_master_manager.database.AppDatabase
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val PLAYER = "PC"
private const val LOG_FOLDER = "Fights"

/** Takes over the results that the user sent from the Fight Manager. */
class FightResults(private val exchange: ExchangeFolder) {
    // Those that failed stay in the folder and are tried again after the next start, not all the time
    private val handled = mutableSetOf<String>()

    suspend fun takeOver() {
        val waiting = withContext(Dispatchers.IO) { exchange.waitingResults() }
        for (received in waiting.filter { handled.add(it.fileName) }) {
            var applied: Pair<FightResult, File>? = null
            NotificationCenter.reportingFailure(strings.fight.resultNotSaved) {
                val result = received.result.getOrElse { problem ->
                    if (problem is NewerFormatException) throw IOException(strings.fight.updateNeeded)
                    throw problem
                }
                withContext(Dispatchers.IO) {
                    val log = apply(result)
                    exchange.discard(received)
                    if (log != null) applied = result to log
                }
            }
            // Separate from the result itself so a failure here never repeats the log
            applied?.let { (result, log) ->
                val campaignPath = result.projectPath ?: return@let
                NotificationCenter.reportingFailure(strings.fight.finishedNotSaved) {
                    recordFinished(campaignPath, result, log)
                }
            }
        }
    }

    private suspend fun recordFinished(campaignPath: String, result: FightResult, log: File) {
        val prepared = PreparedEncounters.of(campaignPath)
        prepared.load()
        val encounter = prepared.all.orEmpty().find { it.name == result.name.trim() } ?: return
        val date = result.endedAt.substringBefore("T")
        FinishedFights.of(campaignPath).record(
            FinishedFight(encounter.id, encounter.name, date, "$LOG_FOLDER/${log.name}")
        )
    }

    private fun apply(result: FightResult): File? {
        // First, because doing this twice changes nothing if the log fails and everything is tried again
        val missing = result.outcomes.filterNot(::keepWounds)
        val campaign = result.projectPath?.let(::File)
        val log = campaign?.takeIf { it.isDirectory }?.let { writeLog(it, result) }

        // Stay until they are closed, because the user is probably still looking at the Fight Manager
        if (missing.isNotEmpty()) NotificationCenter.error(strings.fight.outcomesMissing(quotedNames(missing.map { it.name })))
        if (campaign != null && log == null) NotificationCenter.error(strings.fight.campaignMissing(campaign.name))
        when {
            log != null -> NotificationCenter.success(strings.fight.logWritten(result.name, "${campaign.name}/$LOG_FOLDER/${log.name}"))
            missing.size < result.outcomes.size -> NotificationCenter.success(strings.fight.resultSaved(result.name))
        }
        return log
    }

    /** False if the entity is gone. Characters are left alone, their players keep track of them. */
    private fun keepWounds(outcome: EntityOutcome): Boolean {
        val database = databaseOf(outcome.entity) ?: return false
        val entity = database.entityQueries.selectById(outcome.entity.entityId).executeAsOneOrNull() ?: return false
        if (entity.type != PLAYER) {
            database.entityQueries.updateWounds(outcome.hp?.toLong().takeUnless { outcome.isDead }, if (outcome.isDead) 1 else null, entity.id)
        }
        return true
    }

    private fun writeLog(campaign: File, result: FightResult): File {
        val folder = File(campaign, LOG_FOLDER).also { it.mkdirs() }
        val date = result.endedAt.substringBefore("T")
        val title = result.name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().take(80)
        val baseName = if (date in title) title else "$date $title".trim()
        val file = generateSequence(1) { it + 1 }
            .map { File(folder, if (it == 1) "$baseName.md" else "${baseName}_$it.md") }
            .first { !it.exists() }
        file.writeTextAtomically(result.toMarkdown { ref -> databaseOf(ref)?.entityQueries?.selectById(ref.entityId)?.executeAsOneOrNull() })
        return file
    }

    /** Null if the campaign was deleted. Asking for its database would create the file again. */
    private fun databaseOf(ref: EntityRef): AppDatabase? {
        val path = ref.projectPath ?: return DatabaseHelper.globalDatabase
        return if (File(path, ".entities.db").isFile) DatabaseHelper.getProjectDatabase(path) else null
    }
}

internal fun FightResult.toMarkdown(entityOf: (EntityRef) -> Entity?): String = buildString {
    fun appendFighter(fighter: FighterResult) {
        appendLine("- ${fighter.linkedName(entityOf)}${fighter.state()?.let { ": $it" }.orEmpty()}")
    }

    appendLine("# ${name.oneLine()}")
    appendLine("${endedAt.replace("T", " ")} · ${strings.fight.rounds(rounds)}")
    appendLine()
    appendLine("## ${strings.fight.participants}")
    val byTeam = fighters.groupBy { it.team?.oneLine()?.takeIf { name -> name.isNotEmpty() } }
    if (byTeam.size >= 2) {
        byTeam[null].orEmpty().forEach(::appendFighter)
        for ((team, members) in byTeam) {
            if (team == null) continue
            appendLine()
            appendLine("### $team")
            members.forEach(::appendFighter)
        }
    } else {
        fighters.forEach(::appendFighter)
    }
    val eventLog = eventsToMarkdown()
    if (eventLog.isNotEmpty()) {
        appendLine()
        appendLine(eventLog)
    }
    if (notes.isNotBlank()) {
        appendLine()
        appendLine("## ${strings.fight.logNotes}")
        appendLine(notes.trim())
    }
}

/** With a link the editor understands. The name is only needed if the link shows a different one. */
private fun FighterResult.linkedName(entityOf: (EntityRef) -> Entity?): String {
    val entity = entity?.let(entityOf) ?: return name.oneLine()
    return if (entity.name == name) "@[${entity.id}]" else "${name.oneLine()} (@[${entity.id}])"
}

/** The hit points of characters are left out, because only their players know them for sure. */
private fun FighterResult.state(): String? = when {
    hp == 0 -> strings.fight.fallen
    isPlayer -> null
    else -> hp?.let { strings.fight.hpNow(it.toLong(), maxHp?.toLong()) }
}

internal fun String.oneLine() = replace(Regex("\\s+"), " ").trim()

/** "Dead" or the remaining hit points. Null for the unhurt and for characters. */
fun Entity.woundText(): String? = when {
    type == PLAYER -> null
    isDead == 1L -> strings.fight.dead
    else -> hp?.let { strings.fight.hpNow(it, maxHp) }
}
