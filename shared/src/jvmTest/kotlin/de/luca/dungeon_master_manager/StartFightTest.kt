package de.luca.dungeon_master_manager

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import de.luca.dnd_exchange.*
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.EntityManagerDialog
import de.luca.dungeon_master_manager.ui.StartFightDialog
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.ui.fight.Candidate
import de.luca.dungeon_master_manager.ui.fight.reinforcements
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class StartFightTest {
    private val root: File = Files.createTempDirectory("fight").toFile()
    private val exchange = ExchangeFolder(root)

    @AfterTest
    fun tearDown() {
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
        root.deleteRecursively()
    }

    private fun entity(id: String, name: String, type: String, color: String? = null) = Entity(id, name, type, color, null, null, null, null, null, null, null, null)

    private val red = androidx.compose.ui.graphics.Color.Red.value.toString()

    @Test
    fun charactersArePreselectedAndMonstersAreCounted() {
        var started: Fight? = null
        UiDriver.run(1000, 800, {
            StartFightDialog(
                projectName = "Test", projectPath = "/p",
                projectEntities = listOf(entity("1", "Liufre", "PC", red), entity("2", "Goblin", "Monster"), entity("3", "Tavern", "Place")),
                globalEntities = listOf(entity("4", "Guard", "NPC", red)),
                onDismiss = {}, onStart = { started = it }
            )
        }) {
            waitForText("Liufre")
            assertFalse(isShown("Tavern"))
            assertTrue(isShown("1 fighter"))
            click("Goblin", 0)
            click("Goblin", 0)
            click("Guard", 0)
            waitForText("4 fighters")
            System.getenv("SHOTS")?.let { screenshot(File(it, "dialog.png")) }
            click("Start fight")
        }
        assertEquals(
            listOf(
                Participant(EntityRef("1", "/p"), "Liufre", "PC", "#FF0000", 1, team = 0),
                Participant(EntityRef("2", "/p"), "Goblin", "Monster", null, 2, team = 1),
                Participant(EntityRef("4", null), "Guard", "NPC", "#FF0000", 1, team = 1)
            ),
            started!!.participants
        )
        assertEquals(
            listOf(Team(strings.fight.characterTeam, TEAM_COLORS[0]), Team(strings.fight.enemyTeam, TEAM_COLORS[1])),
            started!!.teams
        )
        assertTrue(started!!.name.startsWith("Test "))
    }

    @Test
    fun searchingKeepsTheSelection() {
        UiDriver.run(1000, 800, {
            StartFightDialog(
                "Test", "/p",
                listOf(entity("1", "Liufre", "PC"), entity("2", "Goblin", "Monster"), entity("3", "Orc", "Monster")),
                emptyList(), {}, {}
            )
        }) {
            click("Search entities...")
            type("gob")
            waitFor("filtering") { !isShown("Orc") }
            click("Goblin", 0)
            waitForText("2 fighters")
        }
    }

    private val project = File(root, "project").also { it.mkdirs() }

    private fun dialog(
        entities: List<Entity>,
        onStart: (Fight) -> Unit = {},
        request: FightRequest = FightRequest(),
        onShowMarker: ((FightMarker) -> Unit)? = null,
        onDismiss: () -> Unit = {},
        width: Int = 1000,
        height: Int = 800,
        test: suspend UiDriver.() -> Unit
    ) = UiDriver.run(width, height, {
        StartFightDialog("Test", project.path, entities, emptyList(), onDismiss, onStart, request, onShowMarker)
    }) { test() }

    private fun saved() = runBlocking { PreparedEncounters(project.path).apply { load() }.all!! }

    private val mira = entity("1", "Mira", "PC")
    private val goblin = entity("2", "Goblin", "Monster").copy(maxHp = 7, armorClass = 15)
    private val boss = entity("3", "Boss", "Monster")

    @Test
    fun aPreparedEncounterStartsWithItsSettingsAndTodaysCharacters() {
        dialog(listOf(mira, goblin, boss)) {
            click("Goblin", 0)
            click("Goblin", 0)
            click("Notes for the Fight Manager")
            type("Trap")
            click("Save for later")
            click("Prepared")
            waitForText("2 × Goblin")
        }
        val encounter = saved().single()
        assertEquals(listOf("Goblin" to 2), encounter.members.map { it.name to it.count })

        var started: Fight? = null
        val liufre = entity("4", "Liufre", "PC")
        dialog(listOf(mira, liufre, goblin, boss), { started = it }) {
            click("Prepared")
            waitForText("2 × Goblin")
            System.getenv("SHOTS")?.let { screenshot(File(it, "prepared.png")) }
            click("⚔ Start fight")
        }
        val fight = started!!
        assertEquals("Trap", fight.notes)
        assertEquals(encounter.name, fight.name)
        assertEquals(listOf("Liufre", "Mira", "Goblin"), fight.participants.map { it.name })
        assertEquals(CombatStats(armorClass = 15, maxHp = 7), fight.participants[2].stats)
    }

    @Test
    fun loadingKeepsTheCharactersAndReportsDeletedEntities() {
        val encounters = PreparedEncounters(project.path)
        runBlocking { encounters.load() }
        encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 3), PreparedMember("9", name = "Dragon"))))
        var started: Fight? = null
        dialog(listOf(mira, goblin, boss), { started = it }) {
            rightClick("Mira", 1)
            click("Remove")
            click("Boss", 0)
            waitForText("1 fighter")
            click("Prepared")
            waitForText("Ambush")
            click("Load")
            waitForText("Discard changes?")
            assertTrue(isShown("1 fighter"))
            System.getenv("SHOTS")?.let { screenshot(File(it, "discard.png")) }
            click("Discard changes?")
            waitForText("3 fighters")
            click("Start fight")
        }
        assertEquals(listOf("Goblin" to 3), started!!.participants.map { it.name to it.count })
        assertTrue(NotificationCenter.notifications.value.any { "Dragon" in it.message })
    }

    @Test
    fun savingOverAnotherEncounterAsksFirstAndDeletingToo() {
        val encounters = PreparedEncounters(project.path)
        runBlocking { encounters.load() }
        encounters.save(PreparedEncounter("Test ${java.time.LocalDate.now()}", listOf(PreparedMember("3", name = "Boss"))))
        dialog(listOf(goblin, boss)) {
            click("Goblin", 0)
            click("Save for later")
            assertEquals("Boss", saved().single().members.single().name)
            click("Overwrite?")
            waitFor("saving") { saved().single().members.single().name == "Goblin" }
            click("Prepared")
            waitForText("Goblin")
            click("Delete")
            assertEquals(1, saved().size)
            click("Really delete?")
            waitFor("deleting") { saved().isEmpty() }
        }
    }

    @Test
    fun aDamagedFileIsKeptAsBackup() {
        val file = File(project, ".encounters.json").also { it.writeText("damaged") }
        val encounters = PreparedEncounters(project.path)
        runBlocking { encounters.load() }
        assertEquals(1, NotificationCenter.notifications.value.size)
        encounters.save(PreparedEncounter("New", emptyList()))
        assertEquals("New", saved().single().name)
        assertEquals("damaged", File(project, ".encounters.json.bak").readText())
        assertTrue("New" in file.readText())
    }

    @Test
    fun oldEncountersWithInitiativeSettingsStillLoad() {
        File(project, ".encounters.json").writeText(
            """
            [
              {
                "name": "River Ambush",
                "members": [
                  {
                    "entityId": "2",
                    "isGlobal": false,
                    "name": "Goblin",
                    "count": 3,
                    "rule": { "mode": "ROLL_EACH", "fixedValue": 20, "roll": "ADVANTAGE", "modifier": 2, "alwaysFirst": false }
                  }
                ],
                "playerRule": { "mode": "MANUAL", "fixedValue": 20, "roll": "NORMAL", "modifier": 0, "alwaysFirst": false },
                "ambush": "ENEMIES",
                "ambushBonus": 5,
                "notes": "Bridge",
                "id": "enc-1"
              }
            ]
            """.trimIndent()
        )
        val loaded = saved().single()
        assertEquals("River Ambush", loaded.name)
        assertEquals("Bridge", loaded.notes)
        assertEquals("enc-1", loaded.id)
        assertEquals(listOf(PreparedMember("2", false, "Goblin", 3)), loaded.members)
        assertTrue(NotificationCenter.notifications.value.isEmpty())
    }

    @Test
    fun olderDatabasesGetTheBonusAndOtherEditsKeepIt() {
        java.sql.DriverManager.getConnection("jdbc:sqlite:${File(project, ".entities.db").path}").use {
            it.createStatement().execute("CREATE TABLE Entity (id TEXT PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, color TEXT, notesFilePath TEXT, imageFilePath TEXT, pdfFilePath TEXT)")
            it.createStatement().execute("INSERT INTO Entity(id, name, type) VALUES ('1', 'Goblin', 'Monster')")
        }
        try {
            val queries = DatabaseHelper.getProjectDatabase(project.path).entityQueries
            queries.updateEntity("Goblin", "Monster", null, null, null, "1")
            queries.updateCombatValues(7, null, "1")
            queries.updateEntity("Grom", "Monster", null, null, null, "1")
            queries.updateWounds(4, 1, "1")
            assertEquals(4L to 1L, queries.selectById("1").executeAsOne().let { it.hp to it.isDead })
            assertEquals(listOf("Grom", 7L, null), queries.selectById("1").executeAsOne().let { listOf(it.name, it.maxHp, it.armorClass) })
        } finally {
            DatabaseHelper.closeProjectDatabase(project.path)
        }
    }

    @Test
    fun theValuesAreEditedWithTheEntity() {
        val database = DatabaseHelper.getProjectDatabase(project.path)
        try {
            database.entityQueries.insertEntity("2", "Goblin", "Monster", red, null, null, null, null, null)
            UiDriver.run(1000, 900, {
                EntityManagerDialog(rememberEntityViewModel(project.path), onDismiss = {}, projectPath = project.path)
            }) {
                click("Edit")
                waitForText("Max HP")
                click("Max HP")
                type("7")
                click("HP now")
                type("3")
                click("Save")
                waitFor("saving") { database.entityQueries.selectById("2").executeAsOne().let { it.maxHp == 7L && it.armorClass == null && it.hp == 3L && it.isDead == null } }
                waitForText("HP 3/7")
                click("Edit")
                click("Dead")
                System.getenv("SHOTS")?.let { screenshot(File(it, "editor.png")) }
                click("Save")
                waitFor("saving") { database.entityQueries.selectById("2").executeAsOne().let { it.hp == null && it.isDead == 1L } }
                waitForText("Dead")
                System.getenv("SHOTS")?.let { screenshot(File(it, "list.png")) }
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(project.path)
        }
    }

    @Test
    fun linkedCharacterSheetsAreNewerThanTheEntity() {
        val sheet = File(root, "sheet.pdf")
        TestPdf.writeScripted(
            sheet,
            mapOf("AC" to "18", "Initiative" to "+4", "HPMax" to "23", "HPCurrent" to "9", "HPTemp" to "5"),
            scripts = emptyMap(), order = emptyList()
        )
        val other = File(root, "other.pdf").also(TestPdf::writeWithoutForm)
        val damaged = File(root, "damaged.pdf").also { it.writeText("no pdf") }
        val files = mapOf("1" to sheet, "2" to sheet, "3" to other, "4" to damaged, "5" to File(root, "missing.pdf"))
        val entered = CombatStats(armorClass = 10, maxHp = 11)
        val fight = Fight("x", files.keys.map { Participant(EntityRef(it, null), it, "PC", null, if (it == "2") 3 else 1, stats = entered) })
        val result = runBlocking { fight.withSheetValues { files[it.entityId] } }.participants
        assertEquals(CombatStats(18, 23, 9, 5), result[0].stats)
        assertEquals(CombatStats(18, 23), result[1].stats)
        val hurt = Fight("x", listOf(fight.participants[0].copy(stats = entered.copy(hp = 2))))
        assertEquals(CombatStats(18, 23, 2, 0), runBlocking { hurt.withSheetValues { sheet } }.participants.single().stats)
        val split = Fight(
            "x",
            listOf(
                Participant(EntityRef("1", null), "1", "NPC", null, 1, stats = entered, team = 0),
                Participant(EntityRef("1", null), "1", "NPC", null, 1, stats = entered, team = 1)
            )
        )
        assertEquals(listOf(CombatStats(18, 23), CombatStats(18, 23)), runBlocking { split.withSheetValues { sheet } }.participants.map { it.stats })
        assertTrue(result.drop(2).all { it.stats == entered })
    }

    @Test
    fun onlyASingleLivingCreatureStartsWounded() {
        fun start(count: Int, boss: Entity): CombatStats {
            var started: Fight? = null
            dialog(listOf(boss), { started = it }) {
                waitForText(if (boss.isDead == 1L) "Dead" else "HP 12/40")
                repeat(count) { click("Boss", 0) }
                click("Start fight")
            }
            assertEquals(project.path, started!!.projectPath)
            return started!!.participants.single().stats
        }
        val hurt = boss.copy(maxHp = 40, hp = 12)
        assertEquals(CombatStats(maxHp = 40, hp = 12), start(1, hurt))
        assertEquals(CombatStats(maxHp = 40), start(2, hurt))
        assertTrue(NotificationCenter.notifications.value.isEmpty())
        assertEquals(CombatStats(maxHp = 40), start(1, hurt.copy(isDead = 1)))
        assertTrue("'Boss'" in NotificationCenter.notifications.value.single().message)
    }

    @Test
    fun aFightNeedsSomeoneInIt() {
        var isStarted = false
        UiDriver.run(1000, 800, {
            StartFightDialog("Test", "/p", listOf(entity("1", "Liufre", "PC")), emptyList(), {}, { isStarted = true })
        }) {
            rightClick("Liufre", 1)
            click("Remove")
            waitForText("0 fighters")
            click("Start fight")
            assertFalse(isStarted)
        }
    }

    private fun send(): String = runBlocking {
        startFight(Fight("x", emptyList()), exchange, timeoutMs = 2_000)
        assertNotNull(exchange.newestFight())
        NotificationCenter.notifications.value.single().message
    }

    @Test
    fun runningFightManagerGetsTheFight() {
        val mark = exchange.markRunning(ExchangeApp.FIGHT_MANAGER)!!
        assertEquals(strings.fight.sent, send())
        mark.close()
    }

    @Test
    fun theFightWaitsIfTheFightManagerDoesNotOpen() {
        assertEquals(strings.fight.waiting, send())
        NotificationCenter.dismiss(NotificationCenter.notifications.value.single().id)
        exchange.saveStartCommand(ExchangeApp.FIGHT_MANAGER, listOf("/does/not/exist"), null)
        assertEquals(strings.fight.waiting, send())
    }

    @Test
    fun openingWithRequestLoadsTheEncounter() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        val encounter = assertNotNull(encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 3)))))
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }, request = FightRequest(encounter.id)) {
            waitForText("4 fighters")
            click("Start fight")
        }
        assertEquals("Ambush", started!!.name)
        assertEquals(listOf("Mira" to 1, "Goblin" to 3), started!!.participants.map { it.name to it.count })
    }

    @Test
    fun openingWithUnknownRequestWarnsAndStaysUsable() {
        dialog(listOf(mira, goblin), request = FightRequest("unknown-id")) {
            waitFor("warning") { NotificationCenter.notifications.value.any { it.message == strings.fight.encounterGone } }
            waitForText("1 fighter")
        }
    }

    @Test
    fun clickingMapButtonOnPreparedEncounterCallsOnShowMarker() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        val encounter = assertNotNull(encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 1)))))
        val mapFile = File(project, "cave.map")
        mapFile.writeText(
            Json.encodeToString(
                MapData("cave.png", markers = listOf(MapMarker("marker-42", 0.5f, 0.5f, false, title = "Ambush", fightId = encounter.id)))
            )
        )
        var shown: FightMarker? = null
        dialog(listOf(mira, goblin), onShowMarker = { shown = it }) {
            click("Prepared")
            waitForText("📍 cave")
            click("📍 cave")
        }
        assertEquals(FightMarker(encounter.id, mapFile.path, "marker-42"), shown)
    }

    @Test
    fun loadingAsksOnlyIfChangesWouldBeLost() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 3))))
        dialog(listOf(mira, goblin, boss)) {
            // Who is there stays the same when loading
            rightClick("Mira", 1)
            click("Remove")
            waitForText("0 fighters")
            click("Prepared")
            click("Load")
            waitForText("3 fighters")

            click("Boss", 0)
            waitForText("4 fighters")
            click("Prepared")
            click("Load")
            waitForText("Discard changes?")
            assertTrue(isShown("4 fighters"))

            // Saved changes are not lost
            click("Save for later")
            waitFor("no question") { !isShown("Discard changes?") }
            click("Load")
            waitForText("in teams: 3")
            assertTrue(isShown("4 fighters"))
        }
    }

    @Test
    fun renamingKeepsIdAndSavingForLaterCreatesCopy() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        val original = assertNotNull(encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 1)))))
        dialog(listOf(mira, goblin)) {
            click("Prepared")
            waitForText("Ambush")
            click("Load")
            waitForText("2 fighters")
            click("Name of the fight")
            type("2")
            waitForText("Rename")
            click("Rename")
            waitFor("renamed") { saved().singleOrNull()?.let { it.name != "Ambush" && "2" in it.name } == true }
            val renamed = saved().single()
            assertEquals(original.id, renamed.id)

            click("Name of the fight")
            type("3")
            click("Save for later")
            waitFor("copy saved") { saved().size == 2 }
            val all = saved()
            assertEquals(2, all.map { it.id }.toSet().size)
            assertTrue(all.any { it.id == original.id && it.name == renamed.name })
        }
    }

    @Test
    fun saveAndPlaceCallsOnSavedWithSavedIdAndDismisses() {
        var placed: PreparedEncounter? = null
        var isDismissed = false
        dialog(
            listOf(mira, goblin),
            request = FightRequest(onSaved = { placed = it }),
            onDismiss = { isDismissed = true }
        ) {
            waitForText("Goblin")
            click("Goblin", 0)
            waitForText("Save and place")
            click("Save and place")
            waitFor("saved and dismissed") { isDismissed && saved().isNotEmpty() }
        }
        val encounter = assertNotNull(placed)
        assertEquals(listOf(encounter), saved())
        assertEquals(listOf("Goblin" to 1), encounter.members.map { it.name to it.count })
    }

    @Test
    fun deadFighterInTwoTeamsIsNamedOnceInWarning() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        encounters.save(
            PreparedEncounter(
                name = "Two Teams",
                members = listOf(
                    PreparedMember("2", name = "Goblin", count = 1, team = 1),
                    PreparedMember("2", name = "Goblin", count = 2, team = 2)
                ),
                teams = listOf(
                    PreparedTeam(strings.fight.characterTeam, TEAM_COLORS[0]),
                    PreparedTeam(strings.fight.enemyTeam, TEAM_COLORS[1]),
                    PreparedTeam("Guards", TEAM_COLORS[2])
                )
            )
        )
        var started: Fight? = null
        dialog(listOf(goblin.copy(isDead = 1)), { started = it }) {
            click("Prepared")
            waitForText("Two Teams")
            click("⚔ Start fight")
        }
        assertNotNull(started)
        val warning = NotificationCenter.notifications.value.single().message
        assertEquals(1, Regex("Goblin").findAll(warning).count())
    }

    @Test
    fun clickingFighterCountsInTeamsAndStartsInActiveTeam() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }) {
            repeat(3) { click("Goblin", 0) }
            waitForText("in teams: 3")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        val enemyTeamIndex = fight.teams.indexOfFirst { it.name == strings.fight.enemyTeam }
        assertTrue(enemyTeamIndex >= 0)
        val goblinParticipant = fight.participants.single { it.name == "Goblin" }
        assertEquals(3, goblinParticipant.count)
        assertEquals(enemyTeamIndex, goblinParticipant.team)
    }

    @Test
    fun addingTeamAndClickingFighterPutsItInNewTeam() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }) {
            click("+ Team")
            click("Goblin", 0)
            waitForText("2 fighters")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertEquals(listOf(strings.fight.characterTeam, strings.fight.teamName(3)), fight.teams.map { it.name })
        assertEquals(listOf("Mira" to 0, "Goblin" to 1), fight.participants.map { it.name to it.team })
    }

    @Test
    fun pressingEnterInSearchAddsFirstMatch() {
        var started: Fight? = null
        dialog(listOf(mira, goblin, boss), { started = it }) {
            click("Search entities...")
            type("gob")
            press(Key.Enter)
            press(Key.Enter)
            waitForText("in teams: 2")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertEquals(2, fight.participants.single { it.name == "Goblin" }.count)
    }

    @Test
    fun rightClickMenuMovesOneFighterToOtherTeam() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }) {
            click("Goblin", 0)
            click("Goblin", 0)
            waitForText("in teams: 2")
            rightClick("Goblin", 1)
            click("Move one to Characters")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        val goblins = fight.participants.filter { it.name == "Goblin" }
        assertEquals(listOf(0 to 1, 1 to 1), goblins.map { it.team to it.count }.sortedBy { it.first })
    }

    @Test
    fun deletingTeamWithFightersAsksFirst() {
        dialog(listOf(mira, goblin)) {
            click("Goblin", 0)
            click("Goblin", 0)
            waitForText("3 fighters")
            waitForText("in teams: 2")
            click("Delete team", 1)
            waitForText("Really delete?")
            assertTrue(isShown("3 fighters"))
            click("Really delete?")
            waitForText("1 fighter")
            assertFalse(isShown("in teams: 2"))
        }
    }

    @Test
    fun escClosesOnlyWhenUnchanged() {
        var dismissed = 0
        dialog(listOf(mira, goblin), onDismiss = { dismissed++ }) {
            waitForText("Goblin")
            click("Search entities...")
            press(Key.Escape)
            waitFor("dismiss when clean") { dismissed == 1 }
            click("Goblin", 0)
            waitForText("2 fighters")
            press(Key.Escape)
            frames()
            assertEquals(1, dismissed)
            click("Cancel")
            waitFor("cancel always closes") { dismissed == 2 }
        }
    }

    @Test
    fun startButtonIsVisibleAndClickableAtLargeAndSmallSizes() {
        val entities = listOf(
            mira.copy(maxHp = 23, armorClass = 18),
            entity("4", "Liufre", "PC").copy(maxHp = 28, armorClass = 15),
            goblin,
            boss.copy(maxHp = 40, armorClass = 17),
            entity("5", "Guard", "NPC").copy(maxHp = 11, armorClass = 16)
        )
        for ((w, h, tag) in listOf(Triple(1000, 800, "1000x800"), Triple(500, 600, "500x600"))) {
            var started: Fight? = null
            dialog(entities, { started = it }, width = w, height = h) {
                if (w < 700) click("Monster")
                click("Goblin", 0)
                click("Goblin", 0)
                click("Boss", 0)
                System.getenv("SHOTS")?.let { screenshot(File(it, "board_${tag}_en_2teams.png")) }
                click("Start fight")
            }
            assertNotNull(started, "Fight should start at ${w}x${h}")
        }
        System.getenv("SHOTS")?.let { dir ->
            dialog(entities, width = 1000, height = 800) {
                click("Goblin", 0)
                repeat(4) { click("+ Team") }
                click("Guard", 0)
                screenshot(File(dir, "board_1000x800_en_6teams.png"))
            }
            try {
                I18n.use("de")
                for ((w, h, tag) in listOf(Triple(1000, 800, "1000x800"), Triple(500, 600, "500x600"))) {
                    dialog(entities, width = w, height = h) {
                        if (w < 700) click("Monster")
                        click("Goblin", 0)
                        click("Boss", 0)
                        screenshot(File(dir, "board_${tag}_de_2teams.png"))
                    }
                }
            } finally {
                I18n.use("en")
            }
        }
    }

    @Test
    fun draggingFromPoolAddsFighterToTargetTeam() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }) {
            waitForText("Goblin")
            drag(centerOf("Goblin", 0), centerOf("Characters"))
            waitForText("2 fighters")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertEquals(listOf(strings.fight.characterTeam), fight.teams.map { it.name })
        assertEquals(listOf("Mira" to 0, "Goblin" to 0), fight.participants.map { it.name to it.team })
    }

    @Test
    fun draggingCardBetweenTeamsMovesWholeCountAndDraggingToPoolRemovesIt() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }) {
            repeat(3) { click("Goblin", 0) }
            waitForText("in teams: 3")
            // Dragging onto the header does nothing
            drag(centerOf("Goblin", 1), centerOf(strings.fight.dialogTitle))
            waitForText("in teams: 3")

            // Dragging card with 3 goblins from Enemies to Characters moves all 3
            drag(centerOf("Goblin", 1), centerOf("Characters"))
            waitForText("4 fighters")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertEquals(listOf(strings.fight.characterTeam), fight.teams.map { it.name })
        val goblinParticipant = fight.participants.single { it.name == "Goblin" }
        assertEquals(3, goblinParticipant.count)
        assertEquals(0, goblinParticipant.team)

        var afterRemove: Fight? = null
        dialog(listOf(mira, goblin), { afterRemove = it }) {
            repeat(3) { click("Goblin", 0) }
            waitForText("in teams: 3")
            // Dragging back to the left side removes the card
            drag(centerOf("Goblin", 1), centerOf("Search entities..."))
            waitForText("1 fighter")
            assertFalse(isShown("in teams: 3"))
            click("Start fight")
        }
        assertEquals(listOf("Mira"), assertNotNull(afterRemove).participants.map { it.name })
    }

    private fun savedTeamsList() = runBlocking { SavedTeams(project.path).apply { load() }.all!! }

    @Test
    fun savingATeamAllowsAddingItInAnotherFightAndAsksBeforeOverwriting() {
        dialog(listOf(mira, goblin, boss)) {
            click("Goblin", 0)
            click("Goblin", 0)
            waitForText("in teams: 2")
            click("Save team", 1)
            waitFor("saved team") { savedTeamsList().singleOrNull()?.name == strings.fight.enemyTeam }

            // Saving the same name again asks before overwriting
            click("Boss", 0)
            waitForText("in teams: 1")
            click("Save team", 1)
            waitForText("Overwrite?")
            assertEquals(listOf("Goblin"), savedTeamsList().single().members.map { it.name })
            click("Overwrite?")
            waitFor("overwritten") { savedTeamsList().single().members.map { it.name } == listOf("Goblin", "Boss") }
        }

        // Reset saved team to just 2 goblins and verify adding it in a fresh dialog starts with them
        val teams = SavedTeams.of(project.path)
        runBlocking { teams.load() }
        teams.save(SavedTeam(strings.fight.enemyTeam, TEAM_COLORS[1], listOf(PreparedMember("2", false, "Goblin", 2))))

        var started: Fight? = null
        dialog(listOf(mira, goblin, boss), { started = it }) {
            click("Teams")
            waitForText("2 × Goblin")
            click("Add")
            waitForText("3 fighters")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        val goblinParticipant = fight.participants.single { it.name == "Goblin" }
        assertEquals(2, goblinParticipant.count)
        assertEquals("${strings.fight.enemyTeam} 2", fight.teams[goblinParticipant.team!!].name)
    }

    @Test
    fun aDamagedSavedTeamsFileIsKeptAsBackup() {
        val file = File(project, ".saved-teams.json").also { it.writeText("damaged") }
        val teams = SavedTeams(project.path)
        runBlocking { teams.load() }
        assertEquals(1, NotificationCenter.notifications.value.size)
        teams.save(SavedTeam("Patrol", TEAM_COLORS[2], listOf(PreparedMember("2", false, "Goblin", 2))))
        assertEquals("Patrol", savedTeamsList().single().name)
        assertEquals("damaged", File(project, ".saved-teams.json.bak").readText())
        assertTrue("Patrol" in file.readText())
    }

    @Test
    fun smallWindowScrollsActiveTeamIntoViewWhenAddingFighter() {
        dialog(listOf(mira, goblin), width = 500, height = 600) {
            waitForText("Goblin")
            click("Goblin", 0)
            waitForText("in teams: 1")
            waitFor("Goblin card in Enemies is visible within window") {
                val card = boundsOf("Goblin", 1)
                val poolRight = boundsOf("Search entities...").right
                card.left >= poolRight && card.right <= 500f && card.top >= 0f && card.bottom <= 600f
            }
        }
    }

    @Test
    fun clickingFirstTeamAfterScrollingBackShowsEntireColumn() {
        dialog(listOf(mira, goblin), width = 1000, height = 800) {
            repeat(4) { click("+ Team") }
            val boardLeft = boundsOf("Search entities...").right
            waitFor("first team is scrolled off to the left") {
                boundsOf(strings.fight.teamColor, 0).left < boardLeft
            }
            // Drag the horizontal scrollbar thumb back so the first team is partially visible
            val scrollbarY = 703f
            drag(Offset(900f, scrollbarY), Offset(570f, scrollbarY))
            waitFor("first team is partially visible") {
                val deleteBtn = boundsOf(strings.fight.deleteTeam, 0)
                deleteBtn.left > boardLeft && boundsOf(strings.fight.teamColor, 0).left < boardLeft
            }
            // Click the visible part of the first team's header
            val charBounds = boundsOf(strings.fight.characterTeam)
            clickAt(Offset(maxOf(charBounds.center.x, boardLeft + 20f), charBounds.center.y))
            waitFor("first team column is completely visible") {
                boundsOf(strings.fight.teamColor, 0).left >= boardLeft &&
                    boundsOf(strings.fight.deleteTeam, 0).right <= 975f
            }
        }
    }

    @Test
    fun draggingToRightEdgeScrollsBoardAndDropsOnLastTeam() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }, width = 1000, height = 800) {
            repeat(4) { click("+ Team") }
            val boardLeft = boundsOf("Search entities...").right
            val lastTeamName = strings.fight.teamName(6)
            // Scroll all the way back to the left via the horizontal scrollbar
            val scrollbarY = 703f
            drag(Offset(900f, scrollbarY), Offset(boardLeft + 20f, scrollbarY))
            waitFor("last team is off-screen to the right") {
                val b = boundsOf(lastTeamName)
                b.width == 0f || b.right > 975f
            }

            val rightEdge = Offset(955f, boundsOf(strings.fight.characterTeam).center.y)
            drag(
                from = centerOf("Goblin", 0),
                to = rightEdge,
                whileHeld = {
                    waitFor("last team scrolls into view") {
                        val b = boundsOf(strings.fight.deleteTeam, 5)
                        b.width > 0f && b.left >= boardLeft && b.right <= 975f
                    }
                },
                dropAt = { centerOf(lastTeamName) }
            )
            waitForText("2 fighters")
            click("Start fight")
        }
        val fight = assertNotNull(started)
        val goblinParticipant = fight.participants.single { it.name == "Goblin" }
        assertEquals(strings.fight.teamName(6), fight.teams[goblinParticipant.team!!].name)
    }

    @Test
    fun reinforcementsAssignGroupAndWoundsLikeANewFight() {
        val wachen = Team("Wachen", TEAM_COLORS[2])
        val withGroup = reinforcements(
            chosen = listOf(Candidate(goblin, project.path) to 2, Candidate(mira, project.path) to 1),
            projectPath = project.path,
            group = wachen
        )
        assertEquals("", withGroup.name)
        assertEquals(project.path, withGroup.projectPath)
        assertEquals(listOf(wachen), withGroup.teams)
        assertEquals(listOf("Goblin" to 0, "Mira" to 0), withGroup.participants.map { it.name to it.team })
        assertEquals(listOf(2, 1), withGroup.participants.map { it.count })

        val withoutGroup = reinforcements(
            chosen = listOf(Candidate(goblin, project.path) to 2, Candidate(mira, project.path) to 1),
            projectPath = project.path,
            group = null
        )
        assertTrue(withoutGroup.teams.isEmpty())
        assertTrue(withoutGroup.participants.all { it.team == null })

        val woundedNpc = entity("5", "Guard", "NPC").copy(maxHp = 20, hp = 8)
        val woundedChar = mira.copy(maxHp = 25, hp = 10)
        val singleNpc = reinforcements(listOf(Candidate(woundedNpc, project.path) to 1), project.path, null)
        assertEquals(8, singleNpc.participants.single().stats.hp)
        val twoNpcs = reinforcements(listOf(Candidate(woundedNpc, project.path) to 2), project.path, null)
        assertNull(twoNpcs.participants.single().stats.hp)
        val charFight = reinforcements(listOf(Candidate(woundedChar, project.path) to 1), project.path, null)
        assertNull(charFight.participants.single().stats.hp)
    }

    @Test
    fun sendReinforcementsWritesOnlyToReinforcementsFolder() {
        val fight = reinforcements(listOf(Candidate(goblin, project.path) to 2), project.path, Team("Wachen", TEAM_COLORS[2]))
        val mark = exchange.markRunning(ExchangeApp.FIGHT_MANAGER)!!
        try {
            runBlocking { sendReinforcements(fight, exchange, timeoutMs = 2_000) }
        } finally {
            mark.close()
        }
        assertEquals(strings.fight.reinforcementsSent, NotificationCenter.notifications.value.single().message)
        assertNull(exchange.newestFight())
        val received = exchange.waitingReinforcements().single().fight.getOrThrow()
        assertEquals(fight, received)
    }

    @Test
    fun markingTeamAsWaitingSendsWaitingTeamDisablesStartWhenOnlyWaitingAndPersists() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), { started = it }) {
            click("+ Team")
            click("Goblin", 0)
            click(strings.fight.joinsLater, 2)
            waitForText(strings.fight.selectedAndWaiting(1, 1))
            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertEquals(
            listOf(strings.fight.characterTeam to false, strings.fight.teamName(3) to true),
            fight.teams.map { it.name to it.isWaiting }
        )

        // Only waiting fighters: Start fight does nothing, but saving works and loading keeps the mark
        var startedWaitingOnly: Fight? = null
        dialog(listOf(goblin), { startedWaitingOnly = it }) {
            click("Goblin", 0)
            click(strings.fight.joinsLater, 1)
            waitForText(strings.fight.selectedAndWaiting(0, 1))
            click("Start fight")
            frames()
            assertNull(startedWaitingOnly)
            click("Save for later")
            waitFor("saved") { saved().isNotEmpty() }
        }
        assertEquals(listOf(false, true), saved().single().teams.map { it.isWaiting })

        var reloadedFight: Fight? = null
        dialog(listOf(mira, goblin), { reloadedFight = it }) {
            click("Prepared")
            waitForText("Goblin")
            click("Load")
            waitForText(strings.fight.selectedAndWaiting(1, 1))
            click("Start fight")
        }
        assertEquals(
            listOf(strings.fight.characterTeam to false, strings.fight.enemyTeam to true),
            assertNotNull(reloadedFight).teams.map { it.name to it.isWaiting }
        )
    }
}
