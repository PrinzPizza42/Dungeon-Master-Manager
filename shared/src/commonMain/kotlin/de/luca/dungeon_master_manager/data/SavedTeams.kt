package de.luca.dungeon_master_manager.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.luca.dungeon_master_manager.i18n.strings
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

/** A reusable team of non-character fighters. [PreparedMember.team] is not used here. */
@Serializable
data class SavedTeam(
    val name: String,
    val color: String,
    val members: List<PreparedMember>
)

val SavedTeam.memberText: String
    get() = memberText(members)

/** The saved teams of a project. */
class SavedTeams(projectPath: String) {
    companion object {
        // Outlives the dialog, and one at a time so an older list never overwrites a newer one
        private val fileAccess = Dispatchers.IO.limitedParallelism(1)
        private val writeScope = CoroutineScope(SupervisorJob() + fileAccess)
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; coerceInputValues = true }
        private val instances = ConcurrentHashMap<String, SavedTeams>()

        fun of(projectPath: String): SavedTeams {
            val key = File(projectPath).absoluteFile.normalize().path
            return instances.computeIfAbsent(key) { SavedTeams(key) }
        }
    }

    private val file = File(projectPath, ".saved-teams.json")
    private val backup = File(projectPath, ".saved-teams.json.bak")
    private var needsBackup = false
    private var changes = 0

    /** Null until loaded. */
    var all by mutableStateOf<List<SavedTeam>?>(null)
        private set

    suspend fun load() {
        val before = changes
        // Waits for earlier writes
        val loaded = withContext(fileAccess) {
            try {
                if (file.exists()) json.decodeFromString<List<SavedTeam>>(file.readText()) else emptyList()
            } catch (e: Exception) {
                needsBackup = true
                NotificationCenter.error(strings.fight.teamsNotRead(backup.name), e)
                emptyList()
            }
        }
        if (changes == before) all = loaded
    }

    /** Replaces a team with the same name. Returns null if not loaded. */
    fun save(team: SavedTeam): SavedTeam? {
        var saved: SavedTeam? = null
        change { list ->
            saved = team
            (list.filterNot { it.name == team.name } + team).sortedBy { it.name.lowercase() }
        }
        return saved
    }

    fun delete(name: String) = change { list -> list.filterNot { it.name == name } }

    private fun change(transform: (List<SavedTeam>) -> List<SavedTeam>) {
        val new = transform(all ?: return)
        changes++
        all = new
        writeScope.launch {
            NotificationCenter.reportingFailure(strings.fight.teamsNotSaved) {
                if (needsBackup && file.exists()) {
                    Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                needsBackup = false
                file.writeTextAtomically(json.encodeToString(new))
            }
        }
    }
}
