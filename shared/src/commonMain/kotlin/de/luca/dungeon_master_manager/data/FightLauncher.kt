package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.ExchangeFolder
import de.luca.dnd_exchange.Fight
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
