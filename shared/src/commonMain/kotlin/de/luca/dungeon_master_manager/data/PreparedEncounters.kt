package de.luca.dungeon_master_manager.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.luca.dnd_exchange.InitiativeMode
import de.luca.dnd_exchange.InitiativeRule
import de.luca.dnd_exchange.RollKind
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

enum class AmbushSide { PLAYERS, ENEMIES }

@Serializable
data class PreparedRule(
    val mode: InitiativeMode = InitiativeMode.MANUAL,
    val fixedValue: Int = 20,
    val roll: RollKind = RollKind.NORMAL,
    val modifier: Int = 0,
    val alwaysFirst: Boolean = false
) {
    constructor(rule: InitiativeRule) : this(rule.mode, rule.fixedValue, rule.roll, rule.modifier, rule.alwaysFirst)

    fun toRule() = InitiativeRule(mode, fixedValue, roll, modifier, alwaysFirst)
}

/** The path of the project is not saved, so renaming the project breaks nothing. [name] is only for the overview. */
@Serializable
data class PreparedMember(
    val entityId: String,
    val isGlobal: Boolean = false,
    val name: String,
    val count: Int = 1,
    val rule: PreparedRule = PreparedRule()
)

/** Everything except the characters: whoever is there that evening is chosen when the fight starts. */
@Serializable
data class PreparedEncounter(
    val name: String,
    val members: List<PreparedMember>,
    val playerRule: PreparedRule = PreparedRule(),
    val ambush: AmbushSide? = null,
    val ambushBonus: Int = 5,
    val notes: String = ""
)

/** The prepared encounters of a project. */
class PreparedEncounters(projectPath: String) {
    private companion object {
        // Outlives the dialog, and one at a time so an older list never overwrites a newer one
        val fileAccess = Dispatchers.IO.limitedParallelism(1)
        val writeScope = CoroutineScope(SupervisorJob() + fileAccess)
        val json = Json { prettyPrint = true; ignoreUnknownKeys = true; coerceInputValues = true }
    }

    private val file = File(projectPath, ".encounters.json")
    private val backup = File(projectPath, ".encounters.json.bak")
    private var needsBackup = false

    /** Null until loaded. */
    var all by mutableStateOf<List<PreparedEncounter>?>(null)
        private set

    suspend fun load() {
        // Waits for earlier writes
        all = withContext(fileAccess) {
            try {
                if (file.exists()) json.decodeFromString<List<PreparedEncounter>>(file.readText()) else emptyList()
            } catch (e: Exception) {
                needsBackup = true
                NotificationCenter.error(strings.fight.encountersNotRead(backup.name), e)
                emptyList()
            }
        }
    }

    /** Replaces an encounter with the same name. */
    fun save(encounter: PreparedEncounter) = change { list ->
        (list.filterNot { it.name == encounter.name } + encounter).sortedBy { it.name.lowercase() }
    }

    fun delete(name: String) = change { list -> list.filterNot { it.name == name } }

    private fun change(transform: (List<PreparedEncounter>) -> List<PreparedEncounter>) {
        val new = transform(all ?: return)
        all = new
        writeScope.launch {
            NotificationCenter.reportingFailure(strings.fight.encountersNotSaved) {
                if (needsBackup && file.exists()) {
                    Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
                needsBackup = false
                file.writeTextAtomically(json.encodeToString(new))
            }
        }
    }
}
