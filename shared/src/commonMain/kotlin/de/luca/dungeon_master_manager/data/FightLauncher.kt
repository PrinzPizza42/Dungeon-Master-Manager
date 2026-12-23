package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.CombatStats
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.ExchangeFolder
import de.luca.dnd_exchange.Fight
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Sends [fight] to the Fight Manager, opens that app if necessary and tells the user how it went. */
suspend fun startFight(fight: Fight, exchange: ExchangeFolder = ExchangeFolder(), timeoutMs: Long = 30_000) {
    NotificationCenter.reportingFailure(strings.fight.notSent) {
        withContext(Dispatchers.IO) { exchange.send(fight) }
        if (isOpenOrOpens(exchange, timeoutMs)) {
            NotificationCenter.success(strings.fight.sent)
        } else {
            NotificationCenter.warning(strings.fight.waiting)
        }
    }
}

/**
 * Takes the values of linked character sheets, which are newer than those of the entity.
 * [sheetOf] returns the linked PDF. PDFs that are missing or no known character sheet change nothing.
 */
suspend fun Fight.withSheetValues(sheetOf: (EntityRef) -> File?): Fight = copy(participants = participants.map { participant ->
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
        stats = if (participant.count == 1) {
            CombatStats(sheet.armorClass ?: stats.armorClass, sheet.maxHp ?: stats.maxHp, sheet.hp, sheet.tempHp)
        } else {
            CombatStats(sheet.armorClass ?: stats.armorClass, sheet.maxHp ?: stats.maxHp)
        },
        initiativeBonus = sheet.initiative ?: participant.initiativeBonus
    )
})

private suspend fun isOpenOrOpens(exchange: ExchangeFolder, timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
    if (exchange.isFightManagerRunning()) return@withContext true
    val process = try {
        exchange.startFightManager()
    } catch (e: IOException) {
        e.printStackTrace() // For example uninstalled or moved
        null
    } ?: return@withContext false

    val deadline = System.nanoTime() + timeoutMs * 1_000_000
    while (process.isAlive && System.nanoTime() < deadline) {
        if (exchange.isFightManagerRunning()) return@withContext true
        delay(250)
    }
    exchange.isFightManagerRunning()
}
