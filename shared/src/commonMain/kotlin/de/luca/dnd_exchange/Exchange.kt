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

/** Null where nothing is known. A missing [hp] counts as unhurt. */
data class CombatStats(val armorClass: Int? = null, val maxHp: Int? = null, val hp: Int? = null, val tempHp: Int = 0)

/** Fighters on the same side. [color] looks like "#RRGGBB". Waiting teams do not fight yet. */
data class Team(val name: String, val color: String?, val isWaiting: Boolean = false)

/** [type] is the entity type, such as "PC", "NPC" or "Monster". [color] looks like "#RRGGBB". */
data class Participant(
    val entity: EntityRef,
    val name: String,
    val type: String,
    val color: String?,
    val count: Int = 1,
    val stats: CombatStats = CombatStats(),
    val team: Int? = null
)

/** [projectPath] is the campaign the fight was started in. */
data class Fight(
    val name: String,
    val participants: List<Participant>,
    val notes: String = "",
    val projectPath: String? = null,
    val teams: List<Team> = emptyList()
)

/** How a fighter ended up. [entity] is null for those that were created in the Fight Manager. */
data class FighterResult(
    val name: String,
    val entity: EntityRef?,
    val isPlayer: Boolean,
    val hp: Int?,
    val maxHp: Int?,
    val team: String? = null
)

/** What the user wants to keep for an entity. [hp] is null if it is unhurt or dead. */
data class EntityOutcome(val entity: EntityRef, val name: String, val hp: Int?, val isDead: Boolean)

enum class FightEventKind {
    DAMAGE, HEALING, REVIVED, DEATH_SAVE, TEMP_HP, HP_SET, STAT_CHANGED, COUNTER_CHANGED,
    CONDITION_ADDED, CONDITION_REMOVED, JOINED, LEFT, NOTE
}

/**
 * Something that happened to [fighter], which is only null for a NOTE. [source] did it, null if nobody or [fighter] itself.
 * [amount] is the damage or healing, for CONDITION_ADDED the duration in turns or null without a limit.
 * [hp] is the value afterwards, null if unknown. [text] is the condition or the note.
 */
data class FightEvent(
    val round: Int, val kind: FightEventKind, val fighter: String?, val source: String? = null,
    val amount: Int? = null, val hp: Int? = null, val maxHp: Int? = null, val text: String? = null,
    val absorbed: Int? = null, val overkill: Int? = null
)

/** [projectPath] is the campaign that gets a log, null for none. [endedAt] looks like "2026-12-23T20:15". */
data class FightResult(
    val name: String,
    val endedAt: String,
    val rounds: Int,
    val projectPath: String?,
    val notes: String,
    val fighters: List<FighterResult>,
    val outcomes: List<EntityOutcome>,
    val events: List<FightEvent> = emptyList(),
    val isShortLog: Boolean = false
)

/** Which window the request opens. */
enum class WindowKind { REINFORCEMENTS, PREPARED_FIGHTS }

/** Asks the Dungeon Master Manager for more fighters. [groups] are those that exist, to choose from. */
data class FighterRequest(val projectPath: String?, val groups: List<Team> = emptyList(), val kind: WindowKind = WindowKind.REINFORCEMENTS)

/** START opens the following window, UPDATE only changes an open one. */
enum class FollowMode { START, UPDATE }

/** Asks the Dungeon Master Manager to show an entity. [name] is only for the message if the entity is gone. */
data class EntityRequest(val entity: EntityRef, val name: String, val follow: FollowMode? = null)

/** Both apps, with the names of their files in the folder, their command in a NixOS package and their main class. */
enum class ExchangeApp(val fileName: String, val commandName: String, val mainClass: String) {
    FIGHT_MANAGER("fight-manager", "dnd-fight-manager", "de.luca.dnd_fight_manager_kmp.MainKt"),
    DUNGEON_MASTER_MANAGER("dungeon-master-manager", "dungeon-master-manager", "de.luca.dungeon_master_manager.MainKt")
}

/** A fight that waits in the folder. [fight] is a failure if the file cannot be used. */
class ReceivedFight(val fileName: String, val fight: Result<Fight>)

/** A result that waits in the folder. [result] is a failure if the file cannot be used. */
class ReceivedResult(val fileName: String, val result: Result<FightResult>)

class NewerFormatException(version: Int) : IOException("Format $version is newer than $FORMAT_VERSION")

const val FORMAT_VERSION = 2
private const val BASE_VERSION = 1

fun Fight.toProperties(): Properties {
    val properties = Properties()
    fun put(key: String, value: Any?) {
        if (value != null) properties.setProperty(key, value.toString())
    }
    put("formatVersion", if (teams.any { it.isWaiting }) FORMAT_VERSION else BASE_VERSION)
    put("name", name)
    put("notes", notes)
    put("projectPath", projectPath)
    put("participants", participants.size)
    participants.forEachIndexed { index, participant ->
        put("participant.$index.entityId", participant.entity.entityId)
        put("participant.$index.projectPath", participant.entity.projectPath)
        put("participant.$index.name", participant.name)
        put("participant.$index.type", participant.type)
        put("participant.$index.color", participant.color)
        put("participant.$index.count", participant.count)
        put("participant.$index.armorClass", participant.stats.armorClass)
        put("participant.$index.maxHp", participant.stats.maxHp)
        put("participant.$index.hp", participant.stats.hp)
        put("participant.$index.tempHp", participant.stats.tempHp)
        put("participant.$index.team", participant.team)
    }
    if (teams.isNotEmpty()) {
        put("teams", teams.size)
        teams.forEachIndexed { index, team ->
            put("team.$index.name", team.name)
            put("team.$index.color", team.color)
            if (team.isWaiting) put("team.$index.isWaiting", true)
        }
    }
    return properties
}

fun Properties.toFight(): Fight {
    checkVersion()
    val teams = if (getProperty("teams") != null) {
        List(number("teams")) { index ->
            Team(text("team.$index.name"), getProperty("team.$index.color"), getProperty("team.$index.isWaiting") == "true")
        }
    } else emptyList()
    return Fight(
        name = text("name"),
        participants = List(number("participants")) { index ->
            Participant(
                entity = EntityRef(text("participant.$index.entityId"), getProperty("participant.$index.projectPath")),
                name = text("participant.$index.name"),
                type = text("participant.$index.type"),
                color = getProperty("participant.$index.color"),
                count = number("participant.$index.count"),
                stats = CombatStats(
                    armorClass = getProperty("participant.$index.armorClass")?.toIntOrNull(),
                    maxHp = getProperty("participant.$index.maxHp")?.toIntOrNull(),
                    hp = getProperty("participant.$index.hp")?.toIntOrNull(),
                    tempHp = getProperty("participant.$index.tempHp")?.toIntOrNull() ?: 0
                ),
                team = getProperty("participant.$index.team")?.toIntOrNull()?.takeIf { it in teams.indices }
            )
        },
        notes = getProperty("notes").orEmpty(),
        projectPath = getProperty("projectPath"),
        teams = teams
    )
}

private fun Properties.text(key: String) = getProperty(key) ?: throw IOException("'$key' is missing")
private fun Properties.number(key: String) = text(key).toIntOrNull() ?: throw IOException("'$key' is not a number")

private fun Properties.checkVersion() {
    val version = number("formatVersion")
    if (version > FORMAT_VERSION) throw NewerFormatException(version)
}

fun FightResult.toProperties(): Properties {
    val properties = Properties()
    fun put(key: String, value: Any?) {
        if (value != null) properties.setProperty(key, value.toString())
    }
    put("formatVersion", BASE_VERSION)
    put("name", name)
    put("endedAt", endedAt)
    put("rounds", rounds)
    put("projectPath", projectPath)
    put("notes", notes)
    put("fighters", fighters.size)
    fighters.forEachIndexed { index, fighter ->
        put("fighter.$index.name", fighter.name)
        put("fighter.$index.entityId", fighter.entity?.entityId)
        put("fighter.$index.projectPath", fighter.entity?.projectPath)
        put("fighter.$index.isPlayer", fighter.isPlayer)
        put("fighter.$index.hp", fighter.hp)
        put("fighter.$index.maxHp", fighter.maxHp)
        put("fighter.$index.team", fighter.team)
    }
    put("outcomes", outcomes.size)
    outcomes.forEachIndexed { index, outcome ->
        put("outcome.$index.entityId", outcome.entity.entityId)
        put("outcome.$index.projectPath", outcome.entity.projectPath)
        put("outcome.$index.name", outcome.name)
        put("outcome.$index.hp", outcome.hp)
        put("outcome.$index.isDead", outcome.isDead)
    }
    if (events.isNotEmpty()) {
        put("events", events.size)
        events.forEachIndexed { index, event ->
            put("event.$index.round", event.round)
            put("event.$index.kind", event.kind)
            put("event.$index.fighter", event.fighter)
            put("event.$index.source", event.source)
            put("event.$index.amount", event.amount)
            put("event.$index.hp", event.hp)
            put("event.$index.maxHp", event.maxHp)
            put("event.$index.text", event.text)
            put("event.$index.absorbed", event.absorbed)
            put("event.$index.overkill", event.overkill)
        }
    }
    if (isShortLog) put("isShortLog", true)
    return properties
}

fun Properties.toFightResult(): FightResult {
    checkVersion()
    return FightResult(
        name = text("name"),
        endedAt = text("endedAt"),
        rounds = number("rounds"),
        projectPath = getProperty("projectPath"),
        notes = getProperty("notes").orEmpty(),
        fighters = List(number("fighters")) { index ->
            FighterResult(
                name = text("fighter.$index.name"),
                entity = getProperty("fighter.$index.entityId")?.let { EntityRef(it, getProperty("fighter.$index.projectPath")) },
                isPlayer = getProperty("fighter.$index.isPlayer") == "true",
                hp = getProperty("fighter.$index.hp")?.toIntOrNull(),
                maxHp = getProperty("fighter.$index.maxHp")?.toIntOrNull(),
                team = getProperty("fighter.$index.team")
            )
        },
        outcomes = List(number("outcomes")) { index ->
            EntityOutcome(
                entity = EntityRef(text("outcome.$index.entityId"), getProperty("outcome.$index.projectPath")),
                name = text("outcome.$index.name"),
                hp = getProperty("outcome.$index.hp")?.toIntOrNull(),
                isDead = getProperty("outcome.$index.isDead") == "true"
            )
        },
        events = if (getProperty("events") != null) {
            (0 until number("events")).mapNotNull { index ->
                val round = getProperty("event.$index.round")?.toIntOrNull() ?: return@mapNotNull null
                val kind = getProperty("event.$index.kind")?.let { name -> FightEventKind.entries.find { it.name == name } } ?: return@mapNotNull null
                val fighter = getProperty("event.$index.fighter")
                if (fighter == null && kind != FightEventKind.NOTE) return@mapNotNull null
                FightEvent(
                    round = round,
                    kind = kind,
                    fighter = fighter,
                    source = getProperty("event.$index.source"),
                    amount = getProperty("event.$index.amount")?.toIntOrNull(),
                    hp = getProperty("event.$index.hp")?.toIntOrNull(),
                    maxHp = getProperty("event.$index.maxHp")?.toIntOrNull(),
                    text = getProperty("event.$index.text"),
                    absorbed = getProperty("event.$index.absorbed")?.toIntOrNull(),
                    overkill = getProperty("event.$index.overkill")?.toIntOrNull()
                )
            }
        } else emptyList(),
        isShortLog = getProperty("isShortLog") == "true"
    )
}

/** The folder both apps use. */
class ExchangeFolder(private val root: File = File(System.getProperty("user.home"), ".dnd-exchange")) {
    private val fights = File(root, "fights")
    private val entityRequests = File(root, "entities")
    private val results = File(root, "results")
    private val fighterRequests = File(root, "fighter-requests")
    private val reinforcements = File(root, "reinforcements")

    private fun launcher(app: ExchangeApp) = File(root, "${app.fileName}.properties")
    private fun runningMark(app: ExchangeApp) = File(root, "${app.fileName}.lock")

    fun send(fight: Fight) = write(newFile(fights), fight.toProperties())

    fun send(result: FightResult) = write(newFile(results), result.toProperties())

    /** In the order they were sent. They wait until they are discarded, however long that takes. */
    fun waitingResults(): List<ReceivedResult> = waitingFiles(results).sortedBy { it.name }.map { file ->
        ReceivedResult(file.name, runCatching { read(file).toFightResult() })
    }

    fun discard(received: ReceivedResult) {
        Files.deleteIfExists(File(results, received.fileName).toPath())
    }

    fun send(request: EntityRequest) {
        val properties = Properties()
        properties.setProperty("formatVersion", BASE_VERSION.toString())
        properties.setProperty("entityId", request.entity.entityId)
        request.entity.projectPath?.let { properties.setProperty("projectPath", it) }
        properties.setProperty("name", request.name)
        request.follow?.let { properties.setProperty("follow", it.name) }
        write(newFile(entityRequests), properties)
    }

    /**
     * Removes all requests from the folder and returns them in the order they were sent.
     * Those older than [maxAgeMs] are dropped: nobody wants windows from last week when the app is opened again.
     */
    fun takeEntityRequests(maxAgeMs: Long = 60_000): List<EntityRequest> = takeRequests(entityRequests, maxAgeMs) { properties ->
        val follow = properties.getProperty("follow")?.let { name -> FollowMode.entries.find { it.name == name } }
        EntityRequest(EntityRef(properties.getProperty("entityId")!!, properties.getProperty("projectPath")), properties.getProperty("name").orEmpty(), follow)
    }

    fun send(request: FighterRequest) {
        val properties = Properties()
        properties.setProperty("formatVersion", BASE_VERSION.toString())
        request.projectPath?.let { properties.setProperty("projectPath", it) }
        if (request.groups.isNotEmpty()) {
            properties.setProperty("groups", request.groups.size.toString())
            request.groups.forEachIndexed { index, group ->
                properties.setProperty("group.$index.name", group.name)
                group.color?.let { properties.setProperty("group.$index.color", it) }
            }
        }
        if (request.kind == WindowKind.PREPARED_FIGHTS) {
            properties.setProperty("kind", request.kind.name)
        }
        write(newFile(fighterRequests), properties)
    }

    fun takeFighterRequests(maxAgeMs: Long = 60_000): List<FighterRequest> = takeRequests(fighterRequests, maxAgeMs) { properties ->
        properties.checkVersion()
        val kind = properties.getProperty("kind")?.let { name ->
            WindowKind.entries.find { it.name == name } ?: return@takeRequests null
        } ?: WindowKind.REINFORCEMENTS
        val groups = if (properties.getProperty("groups") != null) {
            List(properties.number("groups")) { index ->
                Team(properties.text("group.$index.name"), properties.getProperty("group.$index.color"))
            }
        } else emptyList()
        FighterRequest(properties.getProperty("projectPath"), groups, kind)
    }

    fun sendReinforcements(fight: Fight) = write(newFile(reinforcements), fight.toProperties())

    /** Oldest first. Files older than [maxAgeMs] are deleted and skipped. */
    fun waitingReinforcements(maxAgeMs: Long = 600_000): List<ReceivedFight> {
        val oldest = System.currentTimeMillis() - maxAgeMs
        return waitingFiles(reinforcements).sortedBy { it.name }.mapNotNull { file ->
            if ((file.name.substringBefore("-").toLongOrNull() ?: 0) < oldest) {
                Files.deleteIfExists(file.toPath())
                null
            } else {
                ReceivedFight(file.name, runCatching { read(file).toFight() })
            }
        }
    }

    fun discardReinforcements(received: ReceivedFight) {
        Files.deleteIfExists(File(reinforcements, received.fileName).toPath())
    }

    private fun <T> takeRequests(folder: File, maxAgeMs: Long, parse: (Properties) -> T?): List<T> {
        val oldest = System.currentTimeMillis() - maxAgeMs
        return waitingFiles(folder).sortedBy { it.name }.mapNotNull { file ->
            val request = runCatching { parse(read(file)) }.getOrNull()
            // First, so a file that cannot be deleted does not open its window again and again
            Files.deleteIfExists(file.toPath())
            request?.takeIf { (file.name.substringBefore("-").toLongOrNull() ?: 0) >= oldest }
        }
    }

    /** The name sorts by time. */
    private fun newFile(folder: File) = File(folder, "%015d-%s.properties".format(System.currentTimeMillis(), UUID.randomUUID()))

    /** The fight that was sent last, or null if none is waiting. */
    fun newestFight(): ReceivedFight? {
        val file = waitingFiles(fights).maxByOrNull { it.name } ?: return null
        return ReceivedFight(file.name, runCatching { read(file).toFight() })
    }

    /** Removes [received] and everything that was sent before it. */
    fun discard(received: ReceivedFight) {
        waitingFiles(fights).filter { it.name <= received.fileName }.forEach { Files.deleteIfExists(it.toPath()) }
    }

    private fun waitingFiles(folder: File): List<File> =
        folder.listFiles { file -> file.isFile && file.extension == "properties" }?.toList().orEmpty()

    /**
     * Marks [app] as running until the result is closed or the app ends, even by a crash.
     * Null if another window of it already holds the mark.
     */
    fun markRunning(app: ExchangeApp): Closeable? {
        Files.createDirectories(root.toPath())
        val file = RandomAccessFile(runningMark(app), "rw")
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

    fun isRunning(app: ExchangeApp): Boolean {
        if (!runningMark(app).exists()) return false
        val mark = markRunning(app) ?: return true
        mark.close()
        return false
    }

    /**
     * Opens [app] if necessary and waits until it is running. Blocks for up to [timeoutMs].
     * False if it was never opened on this computer, or does not start.
     */
    fun ensureRunning(app: ExchangeApp, timeoutMs: Long = 30_000): Boolean {
        if (isRunning(app)) return true
        val process = try {
            start(app)
        } catch (e: IOException) {
            e.printStackTrace() // For example uninstalled or moved
            null
        } ?: return false

        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (process.isAlive && System.nanoTime() < deadline) {
            if (isRunning(app)) return true
            Thread.sleep(250)
        }
        return isRunning(app)
    }

    /** Remembers how [app], which is this one, was started, so the other app can start it too. */
    fun saveOwnStartCommand(app: ExchangeApp) = saveStartCommand(app, ownStartCommand(app), System.getenv("LD_LIBRARY_PATH"))

    fun saveStartCommand(app: ExchangeApp, command: List<String>, libraryPath: String?) {
        val properties = Properties()
        command.forEachIndexed { index, part -> properties.setProperty("command.$index", part) }
        if (libraryPath != null) properties.setProperty("libraryPath", libraryPath)
        write(launcher(app), properties)
    }

    /** Without anything that changes with the next update if possible. */
    private fun ownStartCommand(app: ExchangeApp): List<String> {
        System.getProperty("jpackage.app-path")?.let { return listOf(it) }
        val classPath = System.getProperty("java.class.path")
        if (classPath.startsWith("/nix/store/")) {
            // The path in the store belongs to one version. The command on the PATH always starts the current one.
            System.getenv("PATH").orEmpty().split(File.pathSeparator)
                .map { File(it, app.commandName) }
                .firstOrNull { it.canExecute() }
                ?.let { return listOf(it.path) }
        }
        val java = File(System.getProperty("java.home"), "bin/java").path
        return listOf(java, "-cp", classPath, app.mainClass)
    }

    /** Null if [app] was never opened on this computer. */
    fun start(app: ExchangeApp): Process? {
        if (!launcher(app).exists()) return null
        val properties = read(launcher(app))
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
