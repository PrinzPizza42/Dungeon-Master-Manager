package de.luca.dungeon_master_manager.data

import de.luca.dnd_exchange.EntityRequest
import de.luca.dnd_exchange.ExchangeApp
import de.luca.dnd_exchange.ExchangeFolder
import de.luca.dnd_exchange.FighterRequest
import de.luca.dnd_exchange.WindowKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException

/** Opens the entities that are clicked in the Fight Manager and takes over the results of its fights. */
class EntityInbox(
    private val exchange: ExchangeFolder = ExchangeFolder(),
    private val onRequestFighters: (FighterRequest) -> Unit = {},
    private val onOpen: (EntityPopoutRequest) -> Unit
) {
    private val results = FightResults(exchange)

    /** Runs until cancelled. If this app is open twice, only one of them reacts. */
    suspend fun run() {
        var mark: Closeable? = null
        try {
            withContext(Dispatchers.IO) { orNull { exchange.saveOwnStartCommand(ExchangeApp.DUNGEON_MASTER_MANAGER) } }
            while (true) {
                if (mark == null) mark = withContext(Dispatchers.IO) { orNull { exchange.markRunning(ExchangeApp.DUNGEON_MASTER_MANAGER) } }
                if (mark != null) {
                    withContext(Dispatchers.IO) { orNull { exchange.takeEntityRequests().map(::popoutFor) } }?.forEach(onOpen)
                    withContext(Dispatchers.IO) {
                        orNull { exchange.takeFighterRequests().filter { it.kind == WindowKind.REINFORCEMENTS }.lastOrNull() }
                    }?.let(onRequestFighters)
                    results.takeOver()
                }
                delay(250)
            }
        } finally {
            mark?.close()
        }
    }

    private fun <T> orNull(block: () -> T): T? = try {
        block()
    } catch (e: IOException) {
        println("Exchange with the Fight Manager failed: $e")
        null
    }
}

/** The window for an entity from the Fight Manager. If the entity is gone, the window says so. */
internal fun popoutFor(request: EntityRequest): EntityPopoutRequest {
    val (id, path) = request.entity
    val missing = EntityPopoutRequest(request.name, path.orEmpty(), id)
    val database = when {
        path == null -> DatabaseHelper.globalDatabase
        File(path, ".entities.db").isFile -> DatabaseHelper.getProjectDatabase(path)
        // Opening the window with this path would create a database in a folder that was deleted
        else -> return missing.copy(projectPath = "")
    }
    val entities = try {
        database.entityQueries.selectAll().executeAsList()
    } catch (e: Exception) {
        e.printStackTrace()
        return missing
    }
    val entity = entities.find { it.id == id } ?: return missing
    // Without the ID it is the same request as from inside the app, so an open window is reused
    val isFoundByName = entities.first { it.name == entity.name }.id == id
    return EntityPopoutRequest(entity.name, path.orEmpty(), id.takeUnless { isFoundByName })
}
