package de.luca.dungeon_master_manager.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

data class FightMarker(val encounterId: String, val mapPath: String, val markerId: String)

/** What the fight dialog opens with. */
class FightRequest(
    val encounterId: String? = null,
    /** Opens the dialog even if the fight is finished. */
    val isAgain: Boolean = false,
    /** If set, saving calls this and closes the dialog. */
    val onSaved: ((PreparedEncounter) -> Unit)? = null
)

private val mapJson = Json { ignoreUnknownKeys = true }

suspend fun findFightMarkers(projectPath: String): List<FightMarker> = withContext(Dispatchers.IO) {
    val dir = File(projectPath)
    if (!dir.exists()) return@withContext emptyList()
    val mapFiles = dir.walkTopDown()
        .onEnter { it == dir || !it.name.startsWith(".") }
        .filter { it.isFile && it.extension == "map" && !it.name.startsWith(".") }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        .toList()
    buildList {
        for (mapFile in mapFiles) {
            try {
                val text = DocumentSaver.read(mapFile.path)
                if (text.isBlank()) continue
                val mapData = mapJson.decodeFromString<MapData>(text)
                for (marker in mapData.markers) {
                    val encounterId = marker.fightId ?: continue
                    add(FightMarker(encounterId, mapFile.path, marker.id))
                }
            } catch (_: IOException) {
                // The map itself reports read errors when it is opened
            } catch (_: IllegalArgumentException) {
                // SerializationException extends IllegalArgumentException; the map reports it when opened
            }
        }
    }
}
