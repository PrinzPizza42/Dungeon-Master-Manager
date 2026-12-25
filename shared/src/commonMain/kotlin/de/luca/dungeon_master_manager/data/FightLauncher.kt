package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.CombatStats
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.ExchangeApp
import de.luca.dnd_exchange.ExchangeFolder
import de.luca.dnd_exchange.Fight
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Sends [fight] to the Fight Manager, opens that app if necessary and tells the user how it went. */
suspend fun startFight(fight: Fight, exchange: ExchangeFolder = ExchangeFolder(), timeoutMs: Long = 30_000) {
    NotificationCenter.reportingFailure(strings.fight.notSent) {
        withContext(Dispatchers.IO) { exchange.send(fight) }
        if (withContext(Dispatchers.IO) { exchange.ensureRunning(ExchangeApp.FIGHT_MANAGER, timeoutMs) }) {
            NotificationCenter.success(strings.fight.sent)
        } else {
            NotificationCenter.warning(strings.fight.waiting)
        }
    }
}

/** Sends [fight] as reinforcements to the Fight Manager, opens that app if necessary and tells the user how it went. */
suspend fun sendReinforcements(fight: Fight, exchange: ExchangeFolder = ExchangeFolder(), timeoutMs: Long = 30_000) {
    NotificationCenter.reportingFailure(strings.fight.reinforcementsNotSent) {
        withContext(Dispatchers.IO) { exchange.sendReinforcements(fight) }
        if (withContext(Dispatchers.IO) { exchange.ensureRunning(ExchangeApp.FIGHT_MANAGER, timeoutMs) }) {
            NotificationCenter.success(strings.fight.reinforcementsSent)
        } else {
            NotificationCenter.warning(strings.fight.reinforcementsWaiting)
        }
    }
}

/**
 * Takes the values of linked character sheets, which are newer than those of the entity.
 * Only wounds that were kept after a fight stay, because those are never written into a sheet.
 * [sheetOf] returns the linked PDF. PDFs that are missing or no known character sheet change nothing.
 */
suspend fun Fight.withSheetValues(sheetOf: (EntityRef) -> File?): Fight {
    val totalCount = participants.groupBy { it.entity }.mapValues { (_, list) -> list.sumOf { it.count } }
    return copy(participants = participants.map { participant ->
        val file = sheetOf(participant.entity)?.takeIf { it.isFile } ?: return@map participant
        val fields = try {
            DocumentSaver.readPdfValues(file.path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            return@map participant
        }
        val sheet = SheetTemplate.of(fields.keys)?.read(fields) ?: return@map participant
        val stats = participant.stats
        participant.copy(
            // Several creatures cannot share the wounds of one sheet
            stats = if ((totalCount[participant.entity] ?: participant.count) == 1) {
                CombatStats(sheet.armorClass ?: stats.armorClass, sheet.maxHp ?: stats.maxHp, stats.hp ?: sheet.hp, if (stats.hp == null) sheet.tempHp else 0)
            } else {
                CombatStats(sheet.armorClass ?: stats.armorClass, sheet.maxHp ?: stats.maxHp)
            }
        )
    })
}
