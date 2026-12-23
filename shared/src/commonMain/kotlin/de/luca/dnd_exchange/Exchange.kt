package de.luca.dnd_exchange

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.UUID

/*
 * Exchange between the Dungeon Master Manager and the DnD Fight Manager on the same computer.
 *
 * This file is identical in both projects. Change it in both, and raise FORMAT_VERSION if an older app
 * would misunderstand the new files. It only uses the JDK, so neither project needs a new dependency.
 */

/** Points to an entity of the Dungeon Master Manager. [projectPath] is null for global entities. */
data class EntityRef(val entityId: String, val projectPath: String?)

enum class InitiativeMode { MANUAL, ROLL_EACH, ROLL_ONCE, FIXED }

enum class RollKind { NORMAL, ADVANTAGE, DISADVANTAGE }

/**
 * How a group gets its initiative. [modifier] and [alwaysFirst] count for every [mode], also for values typed by hand.
 * Nothing is rolled before the user asks for it.
 */
data class InitiativeRule(
    val mode: InitiativeMode = InitiativeMode.MANUAL,
    val fixedValue: Int = 20,
    val roll: RollKind = RollKind.NORMAL,
    val modifier: Int = 0,
    val alwaysFirst: Boolean = false
) {
    fun toText() = listOf(mode, fixedValue, roll, modifier, alwaysFirst).joinToString(",")

    companion object {
        /** Anything unreadable gets its default. */
        fun fromText(text: String?): InitiativeRule {
            val parts = text.orEmpty().split(",")
            val default = InitiativeRule()
            return InitiativeRule(
                mode = InitiativeMode.entries.find { it.name == parts[0] } ?: default.mode,
                fixedValue = parts.getOrNull(1)?.toIntOrNull() ?: default.fixedValue,
                roll = RollKind.entries.find { it.name == parts.getOrNull(2) } ?: default.roll,
                modifier = parts.getOrNull(3)?.toIntOrNull() ?: default.modifier,
                alwaysFirst = parts.getOrNull(4) == "true"
            )
        }
    }
}

/** Null where nothing is known. A missing [hp] counts as unhurt. */
data class CombatStats(val armorClass: Int? = null, val maxHp: Int? = null, val hp: Int? = null, val tempHp: Int = 0)

/**
 * [type] is the entity type, such as "PC", "NPC" or "Monster". [color] looks like "#RRGGBB".
 * [initiativeBonus] belongs to the creature and is added to its rolls. All players have the same [rule].
 */
data class Participant(
    val entity: EntityRef,
    val name: String,
    val type: String,
    val color: String?,
    val count: Int = 1,
    val initiativeBonus: Int = 0,
    val rule: InitiativeRule = InitiativeRule(),
    val stats: CombatStats = CombatStats()
)

data class Fight(val name: String, val participants: List<Participant>, val notes: String = "")

/** A fight that waits in the folder. [fight] is a failure if the file cannot be used. */
class ReceivedFight(val fileName: String, val fight: Result<Fight>)

class NewerFormatException(version: Int) : IOException("Format $version is newer than $FORMAT_VERSION")

const val FORMAT_VERSION = 1

fun Fight.toProperties(): Properties {
    val properties = Properties()
    fun put(key: String, value: Any?) {
        if (value != null) properties.setProperty(key, value.toString())
    }
    put("formatVersion", FORMAT_VERSION)
    put("name", name)
    put("notes", notes)
    put("participants", participants.size)
    participants.forEachIndexed { index, participant ->
        put("participant.$index.entityId", participant.entity.entityId)
        put("participant.$index.projectPath", participant.entity.projectPath)
        put("participant.$index.name", participant.name)
        put("participant.$index.type", participant.type)
        put("participant.$index.color", participant.color)
        put("participant.$index.count", participant.count)
        put("participant.$index.initiativeBonus", participant.initiativeBonus)
        put("participant.$index.initiative", participant.rule.toText())
        put("participant.$index.armorClass", participant.stats.armorClass)
        put("participant.$index.maxHp", participant.stats.maxHp)
        put("participant.$index.hp", participant.stats.hp)
        put("participant.$index.tempHp", participant.stats.tempHp)
    }
    return properties
}

fun Properties.toFight(): Fight {
    fun text(key: String) = getProperty(key) ?: throw IOException("'$key' is missing")
    fun number(key: String) = text(key).toIntOrNull() ?: throw IOException("'$key' is not a number")
    val version = number("formatVersion")
    if (version > FORMAT_VERSION) throw NewerFormatException(version)
    return Fight(
        name = text("name"),
        participants = List(number("participants")) { index ->
            Participant(
                entity = EntityRef(text("participant.$index.entityId"), getProperty("participant.$index.projectPath")),
                name = text("participant.$index.name"),
                type = text("participant.$index.type"),
                color = getProperty("participant.$index.color"),
                count = number("participant.$index.count"),
                initiativeBonus = getProperty("participant.$index.initiativeBonus")?.toIntOrNull() ?: 0,
                rule = InitiativeRule.fromText(getProperty("participant.$index.initiative")),
                stats = CombatStats(
                    armorClass = getProperty("participant.$index.armorClass")?.toIntOrNull(),
                    maxHp = getProperty("participant.$index.maxHp")?.toIntOrNull(),
                    hp = getProperty("participant.$index.hp")?.toIntOrNull(),
                    tempHp = getProperty("participant.$index.tempHp")?.toIntOrNull() ?: 0
                )
            )
        },
        notes = getProperty("notes").orEmpty()
    )
}

/** The folder both apps use. */
class ExchangeFolder(private val root: File = File(System.getProperty("user.home"), ".dnd-exchange")) {
    private val fights = File(root, "fights")
    private val launcher = File(root, "fight-manager.properties")
    private val runningMark = File(root, "fight-manager.lock")

    fun send(fight: Fight) {
        // The name sorts by time
        write(File(fights, "%015d-%s.properties".format(System.currentTimeMillis(), UUID.randomUUID())), fight.toProperties())
    }

    /** The fight that was sent last, or null if none is waiting. */
    fun newestFight(): ReceivedFight? {
        val file = waitingFiles().maxByOrNull { it.name } ?: return null
        return ReceivedFight(file.name, runCatching { read(file).toFight() })
    }

    /** Removes [received] and everything that was sent before it. */
    fun discard(received: ReceivedFight) {
        waitingFiles().filter { it.name <= received.fileName }.forEach { Files.deleteIfExists(it.toPath()) }
    }

    private fun waitingFiles(): List<File> =
        fights.listFiles { file -> file.isFile && file.extension == "properties" }?.toList().orEmpty()

    /**
     * Marks the Fight Manager as running until the result is closed or the app ends, even by a crash.
     * Null if another window of it already holds the mark.
     */
    fun markRunning(): Closeable? {
        Files.createDirectories(root.toPath())
        val file = RandomAccessFile(runningMark, "rw")
        val lock = try {
            file.channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        } catch (e: IOException) {
            file.close()
            throw e
        }
        if (lock == null) file.close()
        return if (lock == null) null else file
    }

    fun isFightManagerRunning(): Boolean {
        if (!runningMark.exists()) return false
        val mark = markRunning() ?: return true
        mark.close()
        return false
    }

    /** Remembers how the Fight Manager was started, so the Dungeon Master Manager can start it too. */
    fun saveStartCommand(command: List<String>, libraryPath: String?) {
        val properties = Properties()
        command.forEachIndexed { index, part -> properties.setProperty("command.$index", part) }
        if (libraryPath != null) properties.setProperty("libraryPath", libraryPath)
        write(launcher, properties)
    }

    /** Null if the Fight Manager was never opened on this computer. */
    fun startFightManager(): Process? {
        if (!launcher.exists()) return null
        val properties = read(launcher)
        val command = generateSequence(0) { it + 1 }.map { properties.getProperty("command.$it") }.takeWhile { it != null }.map { it!! }.toList()
        if (command.isEmpty()) return null
        val builder = ProcessBuilder(command)
            .directory(root)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
        val environment = builder.environment()
        // Both would make the other app use the libraries of this one
        environment.remove("_JPACKAGE_LAUNCHER")
        val libraryPath = properties.getProperty("libraryPath")
        if (libraryPath == null) environment.remove("LD_LIBRARY_PATH") else environment["LD_LIBRARY_PATH"] = libraryPath
        return builder.start()
    }

    private fun read(file: File) = Properties().apply { file.reader(Charsets.UTF_8).use { load(it) } }

    /** Readers never see a half-written file. */
    private fun write(target: File, properties: Properties) {
        Files.createDirectories(target.parentFile.toPath())
        val temp = File(target.parentFile, ".${UUID.randomUUID()}.tmp")
        try {
            temp.writer(Charsets.UTF_8).use { properties.store(it, null) }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }
}
