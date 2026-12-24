package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.*
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.EntityManagerDialog
import de.luca.dungeon_master_manager.ui.StartFightDialog
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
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
        UiDriver.run(900, 800, {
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
            click("More", 2) // Order: character, NPC, monster
            click("More", 2)
            click("More", 1)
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
        UiDriver.run(900, 800, {
            StartFightDialog("Test", "/p", listOf(entity("1", "Liufre", "PC"), entity("2", "Goblin", "Monster")), emptyList(), {}, {})
        }) {
            click("Search entities...")
            type("gob")
            waitFor("filtering") { !isShown("Liufre") }
            click("More")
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
        test: suspend UiDriver.() -> Unit
    ) = UiDriver.run(900, 900, {
        StartFightDialog("Test", project.path, entities, emptyList(), onDismiss, onStart, request, onShowMarker)
    }) { test() }

    private fun saved() = runBlocking { PreparedEncounters(project.path).apply { load() }.all!! }

    private val mira = entity("1", "Mira", "PC")
    private val goblin = entity("2", "Goblin", "Monster").copy(maxHp = 7, armorClass = 15)
    private val boss = entity("3", "Boss", "Monster")

    @Test
    fun aPreparedEncounterStartsWithItsSettingsAndTodaysCharacters() {
        dialog(listOf(mira, goblin, boss)) {
            click("More", 2) // Order: Mira, Boss, Goblin
            click("More", 2)
            click("Notes for the Fight Manager")
            type("Trap")
            System.getenv("SHOTS")?.let { screenshot(File(it, "rules.png")) }
            click("Save for later")
            waitForText("2 × Goblin")
        }
        val encounter = saved().single()
        assertEquals(listOf("Goblin" to 2), encounter.members.map { it.name to it.count })

        var started: Fight? = null
        val liufre = entity("4", "Liufre", "PC")
        dialog(listOf(mira, liufre, goblin, boss), { started = it }) {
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
            waitForText("Ambush")
            click("Fewer", 0)
            click("More", 1)
            waitForText("1 fighter")
            click("Load")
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
            waitForText("Prepared encounters".uppercase())
            click("More", 1)
            click("Save for later")
            assertEquals("Boss", saved().single().members.single().name)
            click("Overwrite?")
            waitFor("saving") { saved().single().members.single().name == "Goblin" }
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
                repeat(count) { click("More") }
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
        UiDriver.run(900, 800, {
            StartFightDialog("Test", "/p", listOf(entity("1", "Liufre", "PC")), emptyList(), {}, { isStarted = true })
        }) {
            click("Fewer")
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
            waitForText("📍 cave")
            click("📍 cave")
        }
        assertEquals(FightMarker(encounter.id, mapFile.path, "marker-42"), shown)
    }

    @Test
    fun renamingKeepsIdAndSavingForLaterCreatesCopy() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        val original = assertNotNull(encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 1)))))
        dialog(listOf(mira, goblin)) {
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
            click("More", 1)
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
            waitForText("Two Teams")
            click("⚔ Start fight")
        }
        assertNotNull(started)
        val warning = NotificationCenter.notifications.value.single().message
        assertEquals(1, Regex("Goblin").findAll(warning).count())
    }
}
