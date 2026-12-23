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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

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

internal fun legacyEncounterId(name: String) = UUID.nameUUIDFromBytes(name.toByteArray()).toString()

/** Everything except the characters: whoever is there that evening is chosen when the fight starts. */
@Serializable
data class PreparedEncounter(
    val name: String,
    val members: List<PreparedMember>,
    val playerRule: PreparedRule = PreparedRule(),
    val ambush: AmbushSide? = null,
    val ambushBonus: Int = 5,
    val notes: String = "",
    val id: String = legacyEncounterId(name)
)

val PreparedEncounter.memberText: String
    get() = members.joinToString { if (it.count > 1) "${it.count} × ${it.name}" else it.name }

/** The prepared encounters of a project. */
class PreparedEncounters(projectPath: String) {
    companion object {
        // Outlives the dialog, and one at a time so an older list never overwrites a newer one
        private val fileAccess = Dispatchers.IO.limitedParallelism(1)
        private val writeScope = CoroutineScope(SupervisorJob() + fileAccess)
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; coerceInputValues = true }
        private val instances = ConcurrentHashMap<String, PreparedEncounters>()

        fun of(projectPath: String): PreparedEncounters {
            val key = File(projectPath).absoluteFile.normalize().path
            return instances.computeIfAbsent(key) { PreparedEncounters(key) }
        }
    }

    private val file = File(projectPath, ".encounters.json")
    private val backup = File(projectPath, ".encounters.json.bak")
    private var needsBackup = false
    private var changes = 0

    /** Null until loaded. */
    var all by mutableStateOf<List<PreparedEncounter>?>(null)
        private set

    suspend fun load() {
        val before = changes
        // Waits for earlier writes
        val loaded = withContext(fileAccess) {
            try {
                if (file.exists()) json.decodeFromString<List<PreparedEncounter>>(file.readText()) else emptyList()
            } catch (e: Exception) {
                needsBackup = true
                NotificationCenter.error(strings.fight.encountersNotRead(backup.name), e)
                emptyList()
            }
        }
        if (changes == before) all = loaded
    }

    /** Replaces an encounter with the same ID, or with the same name (keeping its ID). Returns null if not loaded. */
    fun save(encounter: PreparedEncounter): PreparedEncounter? {
        var saved: PreparedEncounter? = null
        change { list ->
            val resolved = if (list.any { it.id == encounter.id }) {
                encounter
            } else {
                list.find { it.name == encounter.name }?.let { encounter.copy(id = it.id) } ?: encounter
            }
            saved = resolved
            (list.filterNot { it.id == resolved.id || it.name == resolved.name } + resolved).sortedBy { it.name.lowercase() }
        }
        return saved
    }

    fun delete(name: String) = change { list -> list.filterNot { it.name == name } }

    private fun change(transform: (List<PreparedEncounter>) -> List<PreparedEncounter>) {
        val new = transform(all ?: return)
        changes++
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
