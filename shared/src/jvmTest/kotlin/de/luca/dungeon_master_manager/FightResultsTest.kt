package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.*
import de.luca.dungeon_master_manager.data.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class FightResultsTest {
    private val root: File = Files.createTempDirectory("results").toFile()
    private val project = File(root, "Mine").also { it.mkdirs() }
    private val exchange = ExchangeFolder(File(root, "exchange"))
    private val queries = DatabaseHelper.getProjectDatabase(project.path).entityQueries

    private fun clearMessages() = NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }

    @BeforeTest
    fun setUp() {
        clearMessages() // Other tests may leave some
        listOf(Triple("1", "Mira", "PC"), Triple("2", "Boss", "Monster"), Triple("3", "Goblin", "Monster")).forEach { (id, name, type) ->
            queries.insertEntity(id, name, type, null, null, null, null, 40, null)
        }
    }

    @AfterTest
    fun tearDown() {
        clearMessages()
        DatabaseHelper.closeProjectDatabase(project.path)
        root.deleteRecursively()
    }

    private fun ref(id: String, path: String = project.path) = EntityRef(id, path)
    private fun wounds(id: String) = queries.selectById(id).executeAsOne().let { it.hp to it.isDead }
    private val messages get() = NotificationCenter.notifications.value.map { it.message }
    private val logs get() = File(project, "Fights").listFiles().orEmpty().sortedBy { it.name }

    private val result = FightResult(
        "Am Fluss: Teil 1", "2026-12-23T20:15", 5, project.path, "Die Brücke\nist weg",
        listOf(
            FighterResult("Mira", ref("1"), true, 9, 23),
            FighterResult("Boss", ref("2"), false, 12, 40),
            FighterResult("Goblin 1", ref("3"), false, 0, 7),
            FighterResult("Von Hand", null, false, null, null)
        ),
        listOf(EntityOutcome(ref("2"), "Boss", 12, false))
    )

    private fun receive(vararg results: FightResult) = runBlocking {
        results.forEach { exchange.send(it); Thread.sleep(3) }
        FightResults(exchange).takeOver()
    }

    @Test
    fun aResultBecomesALogAndWounds() {
        receive(result)
        assertEquals("2026-12-23 Am Fluss_ Teil 1.md", logs.single().name)
        assertEquals(
            """
            # Am Fluss: Teil 1
            2026-12-23 20:15 · 5 rounds

            ## Participants
            - @[1]
            - @[2]: HP 12/40
            - Goblin 1 (@[3]): fallen
            - Von Hand

            ## Notes
            Die Brücke
            ist weg
            """.trimIndent(),
            logs.single().readText().trim()
        )
        assertEquals(12L to null, wounds("2"))
        assertEquals(null to null, wounds("3"))
        assertTrue(exchange.waitingResults().isEmpty())
        assertTrue("Mine/Fights/" in messages.single())
    }

    @Test
    fun logsNeverReplaceEachOther() {
        receive(result, result.copy(notes = "zwei"))
        assertEquals(2, logs.size)
        assertTrue(logs.any { "zwei" in it.readText() } && logs.any { "Brücke" in it.readText() })
    }

    @Test
    fun theDeadCanComeBackAndCharactersAreLeftAlone() {
        val noLog = result.copy(projectPath = null)
        receive(noLog.copy(outcomes = listOf(EntityOutcome(ref("2"), "Boss", 0, true), EntityOutcome(ref("1"), "Mira", 3, true))))
        assertEquals(null to 1L, wounds("2"))
        assertEquals(null to null, wounds("1"))
        receive(noLog.copy(outcomes = listOf(EntityOutcome(ref("2"), "Boss", null, false))))
        assertEquals(null to null, wounds("2"))
        assertTrue(logs.isEmpty())
    }

    @Test
    fun whatIsGoneIsReportedAndNotCreatedAgain() {
        val gone = File(root, "gone")
        receive(result.copy(projectPath = gone.path, outcomes = listOf(EntityOutcome(ref("9"), "Ork", 1, false), EntityOutcome(ref("2", gone.path), "Troll", 1, false))))
        assertFalse(gone.exists())
        assertEquals(2, messages.size)
        assertTrue(messages.any { "'Ork', 'Troll'" in it } && messages.any { "'gone'" in it })
        assertTrue(exchange.waitingResults().isEmpty())
    }

    @Test
    fun aFailedResultWaitsForTheNextStartAndDoesNotBlockOthers() {
        File(project, "Fights").writeText("in the way")
        val results = FightResults(exchange)
        exchange.send(result)
        Thread.sleep(3)
        exchange.send(result.copy(projectPath = null, outcomes = listOf(EntityOutcome(ref("3"), "Goblin", 2, false))))
        runBlocking { repeat(3) { results.takeOver() } }
        assertEquals(1, NotificationCenter.notifications.value.count { it.level == NotificationLevel.ERROR })
        assertEquals(2L to null, wounds("3"))
        assertEquals(1, exchange.waitingResults().size)
        File(project, "Fights").delete()
        runBlocking { FightResults(exchange).takeOver() }
        assertEquals(1, logs.size)
        assertTrue(exchange.waitingResults().isEmpty())
    }

    @Test
    fun preparedEncounterIsRecordedAsFinishedAndReplacedOnSecondFight() {
        val prepared = PreparedEncounters.of(project.path)
        val encounter = runBlocking {
            prepared.load()
            prepared.save(PreparedEncounter("Am Fluss: Teil 1", emptyList()))!!
        }

        receive(result)
        val finished = FinishedFights.of(project.path)
        val first = assertNotNull(finished.all?.get(encounter.id))
        assertEquals(encounter.id, first.encounterId)
        assertEquals("2026-12-23", first.date)
        assertEquals("Fights/2026-12-23 Am Fluss_ Teil 1.md", first.log)
        assertEquals(File(project, "Fights/2026-12-23 Am Fluss_ Teil 1.md"), finished.logFile(encounter.id))

        receive(result.copy(notes = "second"))
        val second = assertNotNull(finished.all?.get(encounter.id))
        assertEquals("Fights/2026-12-23 Am Fluss_ Teil 1_2.md", second.log)
    }

    @Test
    fun unpreparedFightDoesNotCreateFinishedFightsFile() {
        receive(result)
        assertEquals(1, logs.size)
        assertFalse(File(project, ".finished-fights.json").exists())
    }

    @Test
    fun failingToSaveFinishedFightReportsErrorWithoutRepeatingLog() {
        val prepared = PreparedEncounters.of(project.path)
        runBlocking {
            prepared.load()
            prepared.save(PreparedEncounter("Am Fluss: Teil 1", emptyList()))
        }
        File(project, ".finished-fights.json").mkdirs()

        val results = FightResults(exchange)
        exchange.send(result)
        runBlocking {
            results.takeOver()
            results.takeOver()
        }

        assertEquals(1, logs.size)
        assertTrue(NotificationCenter.notifications.value.any { it.level == NotificationLevel.ERROR })
        assertTrue(exchange.waitingResults().isEmpty())
    }

    @Test
    fun logGroupsParticipantsByTeamWhenThereAreMultiple() {
        val withTeams = result.copy(
            fighters = listOf(
                FighterResult("Mira", ref("1"), true, 9, 23, team = "Helden"),
                FighterResult("Boss", ref("2"), false, 12, 40, team = "Bande"),
                FighterResult("Goblin 1", ref("3"), false, 0, 7, team = "Bande"),
                FighterResult("Von Hand", null, false, null, null, team = null)
            )
        )
        receive(withTeams)
        assertEquals(
            """
            # Am Fluss: Teil 1
            2026-12-23 20:15 · 5 rounds

            ## Participants
            - Von Hand

            ### Helden
            - @[1]

            ### Bande
            - @[2]: HP 12/40
            - Goblin 1 (@[3]): fallen

            ## Notes
            Die Brücke
            ist weg
            """.trimIndent(),
            logs.single().readText().trim()
        )
    }

    @Test
    fun logOmitsTeamHeadingsWhenEveryoneIsInTheSameTeam() {
        val singleTeam = result.copy(fighters = result.fighters.map { it.copy(team = "Helden") })
        receive(singleTeam)
        assertEquals(
            """
            # Am Fluss: Teil 1
            2026-12-23 20:15 · 5 rounds

            ## Participants
            - @[1]
            - @[2]: HP 12/40
            - Goblin 1 (@[3]): fallen
            - Von Hand

            ## Notes
            Die Brücke
            ist weg
            """.trimIndent(),
            logs.single().readText().trim()
        )
    }

    @Test
    fun logEndsWithEventsWhenThereAreNoNotes() {
        val withEvents = result.copy(
            notes = "",
            events = listOf(
                FightEvent(1, FightEventKind.DAMAGE, "Goblin 1", source = "Mira", amount = 7, hp = 0, maxHp = 7)
            )
        )
        receive(withEvents)
        assertEquals(
            """
            # Am Fluss: Teil 1
            2026-12-23 20:15 · 5 rounds

            ## Participants
            - @[1]
            - @[2]: HP 12/40
            - Goblin 1 (@[3]): fallen
            - Von Hand

            ## Summary
            *5 rounds (30 sec) · 7 total damage · biggest hit: 7 (Mira)*
            - Mira: 7 damage dealt, 1 defeated
            - Goblin 1: 7 damage, fell in round 1

            ## What happened
            ### Round 1
            - Mira → Goblin 1: 7 damage, fallen
            """.trimIndent(),
            logs.single().readText().trim()
        )
    }
}
