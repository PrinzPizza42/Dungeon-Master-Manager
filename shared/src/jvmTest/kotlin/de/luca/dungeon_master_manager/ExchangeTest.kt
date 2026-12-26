package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.*
import java.io.File
import java.io.StringReader
import java.nio.file.Files
import java.util.Properties
import kotlin.test.*

/** Identical in both projects except for the package. The sample keeps the two copies compatible. */
class ExchangeTest {
    private val root: File = Files.createTempDirectory("exchange").toFile()
    private val folder = ExchangeFolder(root)

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private val fight = Fight(
        "Überfall; am = Fluss: #1",
        listOf(
            Participant(EntityRef("1", "/home/dm/Größe \\ Äpfel"), "Liufre", "PC", "#FF8000"),
            Participant(EntityRef("2", null), "Goblin;;x", "Monster", null, 6, CombatStats(15, 7, 3, 2))
        ),
        notes = "Runde 3:\nDecke = Einsturz",
        projectPath = "/home/dm/Größe \\ Äpfel"
    )

    private val sample = """
        formatVersion=1
        name=Ambush
        participants=1
        participant.0.entityId=7
        participant.0.name=Goblin
        participant.0.type=Monster
        participant.0.color=\#00FF00
        participant.0.count=6
        participant.0.initiativeBonus=2
        participant.0.initiative=ROLL_EACH,20,ADVANTAGE,5,false
        participant.0.maxHp=7
        somethingNew=ignored
    """.trimIndent()

    @Test
    fun aFightArrivesUnchanged() {
        assertNull(folder.newestFight())
        folder.send(fight)
        assertEquals(fight, folder.newestFight()!!.fight.getOrThrow())
    }

    @Test
    fun sampleFileStaysReadable() {
        val read = Properties().apply { load(StringReader(sample)) }.toFight()
        assertEquals(Fight("Ambush", listOf(Participant(EntityRef("7", null), "Goblin", "Monster", "#00FF00", 6, CombatStats(maxHp = 7)))), read)
    }

    @Test
    fun teamsArriveUnchangedAndInvalidIndicesBecomeNull() {
        assertNull(fight.toProperties().getProperty("teams"))
        val withTeams = fight.copy(
            participants = listOf(
                fight.participants[0].copy(team = 0),
                fight.participants[1].copy(team = 1),
                Participant(EntityRef("3", null), "Wolf", "Monster", null)
            ),
            teams = listOf(Team("Helden", "#3B82F6"), Team("Bande", null))
        )
        folder.send(withTeams)
        assertEquals(withTeams, folder.newestFight()!!.fight.getOrThrow())

        val outOfRange = Properties().apply {
            load(StringReader("$sample\nteams=2\nteam.0.name=A\nteam.1.name=B\nparticipant.0.team=7"))
        }.toFight()
        assertEquals(listOf(Team("A", null), Team("B", null)), outOfRange.teams)
        assertNull(outOfRange.participants.single().team)
    }

    @Test
    fun waitingTeamsRaiseFormatVersionOnlyWhenUsed() {
        val plain = fight.copy(teams = listOf(Team("Helden", "#3B82F6"), Team("Bande", null)))
        val plainProps = plain.toProperties()
        assertEquals("1", plainProps.getProperty("formatVersion"))
        assertNull(plainProps.getProperty("team.0.isWaiting"))
        assertNull(plainProps.getProperty("team.1.isWaiting"))

        val withWaiting = fight.copy(
            participants = listOf(
                fight.participants[0].copy(team = 0),
                fight.participants[1].copy(team = 1)
            ),
            teams = listOf(Team("Helden", "#3B82F6"), Team("Wachen", "#FF0000", isWaiting = true))
        )
        val waitingProps = withWaiting.toProperties()
        assertEquals("2", waitingProps.getProperty("formatVersion"))
        assertNull(waitingProps.getProperty("team.0.isWaiting"))
        assertEquals("true", waitingProps.getProperty("team.1.isWaiting"))
        folder.send(withWaiting)
        assertEquals(withWaiting, folder.newestFight()!!.fight.getOrThrow())

        assertEquals("1", result.toProperties().getProperty("formatVersion"))

        folder.send(FighterRequest(projectPath = "/p", groups = listOf(Team("Helden", "#3B82F6"))))
        val requestFile = File(root, "fighter-requests").listFiles()!!.single()
        val requestProps = Properties().apply { requestFile.reader(Charsets.UTF_8).use { load(it) } }
        assertEquals("1", requestProps.getProperty("formatVersion"))

        folder.send(EntityRequest(EntityRef("1", null), "Goblin"))
        val entityFile = File(root, "entities").listFiles()!!.single()
        val entityProps = Properties().apply { entityFile.reader(Charsets.UTF_8).use { load(it) } }
        assertEquals("1", entityProps.getProperty("formatVersion"))
    }

    @Test
    fun theNewestFightCountsAndDiscardingKeepsLaterOnes() {
        folder.send(fight.copy(name = "old"))
        Thread.sleep(5)
        folder.send(fight.copy(name = "new"))
        val received = folder.newestFight()!!
        assertEquals("new", received.fight.getOrThrow().name)
        Thread.sleep(5)
        folder.send(fight.copy(name = "later"))
        folder.discard(received)
        assertEquals("later", folder.newestFight()!!.fight.getOrThrow().name)
        folder.discard(folder.newestFight()!!)
        assertNull(folder.newestFight())
    }

    @Test
    fun damagedAndNewerFilesAreReported() {
        val file = File(root, "fights/1.properties").also { it.parentFile.mkdirs() }
        file.writeText("formatVersion=1\nname=x\nparticipants=1")
        assertTrue(folder.newestFight()!!.fight.isFailure)
        file.writeText("formatVersion=99")
        assertIs<NewerFormatException>(folder.newestFight()!!.fight.exceptionOrNull())
    }

    @Test
    fun runningIsKnownWhileTheMarkIsHeld() {
        assertFalse(folder.isRunning(ExchangeApp.FIGHT_MANAGER))
        val mark = assertNotNull(folder.markRunning(ExchangeApp.FIGHT_MANAGER))
        assertTrue(folder.isRunning(ExchangeApp.FIGHT_MANAGER))
        assertNull(folder.markRunning(ExchangeApp.FIGHT_MANAGER))
        assertFalse(folder.isRunning(ExchangeApp.DUNGEON_MASTER_MANAGER))
        mark.close()
        assertFalse(folder.isRunning(ExchangeApp.FIGHT_MANAGER))
    }

    @Test
    fun theSavedCommandIsStarted() {
        assertNull(folder.start(ExchangeApp.FIGHT_MANAGER))
        val java = File(System.getProperty("java.home"), "bin/java").path
        folder.saveStartCommand(ExchangeApp.FIGHT_MANAGER, listOf(java, "-version"), System.getenv("LD_LIBRARY_PATH"))
        assertEquals(0, folder.start(ExchangeApp.FIGHT_MANAGER)!!.waitFor())
    }

    @Test
    fun entityRequestsArriveOnceAndInOrder() {
        val requests = listOf(EntityRequest(EntityRef("1", "/home/dm/Größe \\ x"), "Goblin 1"), EntityRequest(EntityRef("2", null), ""))
        requests.forEach { folder.send(it); Thread.sleep(5) }
        assertEquals(requests, folder.takeEntityRequests())
        assertEquals(emptyList(), folder.takeEntityRequests())
        assertNull(folder.newestFight())
    }

    @Test
    fun oldAndDamagedEntityRequestsAreDropped() {
        folder.send(EntityRequest(EntityRef("1", null), "Goblin"))
        Thread.sleep(5)
        assertEquals(emptyList(), folder.takeEntityRequests(maxAgeMs = 1))
        val damaged = File(root, "entities/%015d-x.properties".format(System.currentTimeMillis()))
        damaged.writeText("name=x")
        assertEquals(emptyList(), folder.takeEntityRequests())
        assertFalse(damaged.exists())
    }

    @Test
    fun anAppThatEndsAtOnceIsNotRunning() {
        assertFalse(folder.ensureRunning(ExchangeApp.DUNGEON_MASTER_MANAGER))
        folder.saveStartCommand(ExchangeApp.DUNGEON_MASTER_MANAGER, listOf("/does/not/exist"), null)
        assertFalse(folder.ensureRunning(ExchangeApp.DUNGEON_MASTER_MANAGER))
        folder.markRunning(ExchangeApp.DUNGEON_MASTER_MANAGER)!!.use { assertTrue(folder.ensureRunning(ExchangeApp.DUNGEON_MASTER_MANAGER)) }
    }

    private val result = FightResult(
        "Überfall; am = Fluss", "2026-12-23T20:15", 5, "/home/dm/Größe \\ x", "Zeile 1\nZeile = 2",
        listOf(FighterResult("Mira", EntityRef("1", "/p"), true, null, null, "Helden"), FighterResult("Ork;;x", null, false, 0, 15)),
        listOf(EntityOutcome(EntityRef("2", null), "Boss", 12, false), EntityOutcome(EntityRef("3", "/p"), "Goblin", null, true))
    )

    @Test
    fun resultsArriveUnchangedAndWaitUntilTheyAreDiscarded() {
        folder.send(result)
        Thread.sleep(5)
        folder.send(result.copy(name = "second", projectPath = null, fighters = emptyList(), outcomes = emptyList()))
        val received = folder.waitingResults()
        assertEquals(result, received[0].result.getOrThrow())
        folder.discard(received[0])
        assertEquals(listOf("second"), folder.waitingResults().map { it.result.getOrThrow().name })
        assertNull(folder.newestFight())
    }

    @Test
    fun damagedAndNewerResultsAreReported() {
        val file = File(root, "results/1.properties").also { it.parentFile.mkdirs() }
        file.writeText("formatVersion=1\nname=x")
        assertTrue(folder.waitingResults().single().result.isFailure)
        file.writeText("formatVersion=99")
        assertIs<NewerFormatException>(folder.waitingResults().single().result.exceptionOrNull())
    }

    @Test
    fun eventsArriveUnchangedAndUnknownOnesAreSkipped() {
        assertNull(result.toProperties().getProperty("events"))
        assertNull(result.toProperties().getProperty("isShortLog"))
        val withEvents = result.copy(
            events = listOf(
                FightEvent(1, FightEventKind.DAMAGE, "Boss", "Liufre", 12, 28, 40, text = "Brennend", absorbed = 4, overkill = 0),
                FightEvent(1, FightEventKind.DAMAGE, "Goblin", "Mira", 15, 0, 7, overkill = 8),
                FightEvent(1, FightEventKind.HEALING, "Mira", null, 5, 17, 20, text = "Heiltrank"),
                FightEvent(1, FightEventKind.REVIVED, "Alrik", "Mira", 5, 5, 20, text = "Heilendes Wort"),
                FightEvent(1, FightEventKind.DEATH_SAVE, "Alrik", amount = 2, text = "success"),
                FightEvent(1, FightEventKind.TEMP_HP, "Alrik", "Mira", amount = 8),
                FightEvent(2, FightEventKind.HP_SET, "Boss", hp = 10, maxHp = 40),
                FightEvent(2, FightEventKind.STAT_CHANGED, "Alrik", amount = 15, hp = 18, text = "ac"),
                FightEvent(2, FightEventKind.COUNTER_CHANGED, "Alrik", amount = 2, maxHp = 3, text = "Zauberplatz"),
                FightEvent(2, FightEventKind.CONDITION_ADDED, "Boss", "Liufre", amount = 3, text = "Vergiftet"),
                FightEvent(2, FightEventKind.CONDITION_REMOVED, "Boss", amount = 1, text = "Vergiftet"),
                FightEvent(3, FightEventKind.JOINED, "Ork"),
                FightEvent(3, FightEventKind.LEFT, "Ork"),
                FightEvent(3, FightEventKind.NOTE, null, text = "Die Brücke = stürzt ein")
            ),
            isShortLog = true
        )
        folder.send(withEvents)
        assertEquals(withEvents, folder.waitingResults().single().result.getOrThrow())

        val withoutEvents = Properties().apply {
            load(StringReader("formatVersion=1\nname=Test\nendedAt=2026-12-23T20:15\nrounds=1\nfighters=0\noutcomes=0"))
        }.toFightResult()
        assertEquals(emptyList(), withoutEvents.events)
        assertFalse(withoutEvents.isShortLog)

        val withUnknown = Properties().apply {
            load(StringReader(
                "formatVersion=1\nname=Test\nendedAt=2026-12-23T20:15\nrounds=2\nfighters=0\noutcomes=0\n" +
                    "events=2\n" +
                    "event.0.round=1\nevent.0.kind=TELEPORT\nevent.0.fighter=Boss\n" +
                    "event.1.round=2\nevent.1.kind=NOTE\nevent.1.text=Weiter"
            ))
        }.toFightResult()
        assertEquals(listOf(FightEvent(2, FightEventKind.NOTE, null, text = "Weiter")), withUnknown.events)
    }

    @Test
    fun entityRequestFollowModeAndCompatibility() {
        folder.send(EntityRequest(EntityRef("1", null), "Goblin"))
        val plainFile = File(root, "entities").listFiles()!!.single()
        val plainProps = Properties().apply { plainFile.reader(Charsets.UTF_8).use { load(it) } }
        assertNull(plainProps.getProperty("follow"))
        assertEquals(listOf(EntityRequest(EntityRef("1", null), "Goblin", null)), folder.takeEntityRequests())

        folder.send(EntityRequest(EntityRef("1", "/p"), "Mira", FollowMode.START))
        Thread.sleep(5)
        folder.send(EntityRequest(EntityRef("2", "/p"), "Ork", FollowMode.UPDATE))
        assertEquals(
            listOf(
                EntityRequest(EntityRef("1", "/p"), "Mira", FollowMode.START),
                EntityRequest(EntityRef("2", "/p"), "Ork", FollowMode.UPDATE)
            ),
            folder.takeEntityRequests()
        )

        val unknownFollow = File(root, "entities/%015d-u.properties".format(System.currentTimeMillis()))
        unknownFollow.writeText("formatVersion=1\nentityId=3\nname=X\nfollow=OTHER")
        assertEquals(listOf(EntityRequest(EntityRef("3", null), "X", null)), folder.takeEntityRequests())
    }

    @Test
    fun fighterRequestsArriveOnceAndOldOrDamagedOnesAreDropped() {
        val request = FighterRequest(
            projectPath = "/home/dm/Größe \\ x",
            groups = listOf(Team("Helden", "#3B82F6"), Team("Bande", null)),
            kind = WindowKind.REINFORCEMENTS
        )
        folder.send(request)
        Thread.sleep(5)
        val prepared = FighterRequest(projectPath = "/p", kind = WindowKind.PREPARED_FIGHTS)
        folder.send(prepared)

        assertEquals(listOf(request, prepared), folder.takeFighterRequests())
        assertEquals(emptyList(), folder.takeFighterRequests())

        folder.send(request)
        Thread.sleep(5)
        assertEquals(emptyList(), folder.takeFighterRequests(maxAgeMs = 1))

        val damaged = File(root, "fighter-requests/%015d-d.properties".format(System.currentTimeMillis()))
        damaged.writeText("projectPath=/p")
        val unknownKind = File(root, "fighter-requests/%015d-k.properties".format(System.currentTimeMillis()))
        unknownKind.writeText("formatVersion=1\nkind=UNKNOWN")
        assertEquals(emptyList(), folder.takeFighterRequests())
        assertFalse(damaged.exists())
        assertFalse(unknownKind.exists())
    }

    @Test
    fun reinforcementsArriveInOrderAndExpireOrDiscardIndividually() {
        val first = fight.copy(name = "first")
        val second = fight.copy(name = "second")
        folder.sendReinforcements(first)
        Thread.sleep(5)
        folder.sendReinforcements(second)

        assertNull(folder.newestFight())
        val waiting = folder.waitingReinforcements()
        assertEquals(listOf(first, second), waiting.map { it.fight.getOrThrow() })

        folder.discardReinforcements(waiting[0])
        assertEquals(listOf(second), folder.waitingReinforcements().map { it.fight.getOrThrow() })

        Thread.sleep(5)
        assertEquals(emptyList(), folder.waitingReinforcements(maxAgeMs = 1))
        assertEquals(emptyList(), folder.waitingReinforcements())
    }
}
