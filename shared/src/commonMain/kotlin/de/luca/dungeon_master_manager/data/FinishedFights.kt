package de.luca.dungeon_master_manager.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class FinishedFight(
    val encounterId: String,
    val name: String,
    val date: String,
    val log: String
)

/** Finished fights of a project, kept separate from map files so unsaved maps cannot overwrite results. */
class FinishedFights(projectPath: String) {
    companion object {
        // Outlives the UI, and one at a time so an older map never overwrites a newer one
        private val fileAccess = Dispatchers.IO.limitedParallelism(1)
        private val writeScope = CoroutineScope(SupervisorJob() + fileAccess)
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; coerceInputValues = true }
        private val instances = ConcurrentHashMap<String, FinishedFights>()

        fun of(projectPath: String): FinishedFights {
            val key = File(projectPath).absoluteFile.normalize().path
            return instances.computeIfAbsent(key) { FinishedFights(key) }
        }
    }

    private val projectDir = File(projectPath)
    private val file = File(projectPath, ".finished-fights.json")
    private val backup = File(projectPath, ".finished-fights.json.bak")
    private var needsBackup = false
    private var changes = 0

    /** Null until loaded. */
    var all by mutableStateOf<Map<String, FinishedFight>?>(null)
        private set

    suspend fun load() {
        val before = changes
        // Waits for earlier writes
        val loaded = withContext(fileAccess) {
            try {
                if (file.exists()) {
                    json.decodeFromString<List<FinishedFight>>(file.readText()).associateBy { it.encounterId }
                } else {
                    emptyMap()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                needsBackup = true
                emptyMap()
            }
        }
        if (changes == before) all = loaded
    }

    /** Records a finished fight and writes immediately; throws if writing fails. */
    suspend fun record(fight: FinishedFight) {
        if (all == null) load()
        val updated = (all ?: emptyMap()) + (fight.encounterId to fight)
        withContext(fileAccess) {
            writeFile(updated.values.toList())
        }
        changes++
        all = updated
    }

    fun remove(encounterId: String) {
        val current = all ?: return
        if (encounterId !in current) return
        val updated = current - encounterId
        changes++
        all = updated
        writeScope.launch {
            NotificationCenter.reportingFailure(strings.fight.finishedNotSaved) {
                writeFile(updated.values.toList())
            }
        }
    }

    fun logFile(encounterId: String): File? {
        val entry = all?.get(encounterId) ?: return null
        return File(projectDir, entry.log).takeIf { it.isFile }
    }

    private fun writeFile(list: List<FinishedFight>) {
        if (needsBackup && file.isFile) {
            Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        needsBackup = false
        file.writeTextAtomically(json.encodeToString(list))
    }
}
