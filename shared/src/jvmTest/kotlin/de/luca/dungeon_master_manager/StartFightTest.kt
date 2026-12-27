package de.luca.dungeon_master_manager

import androidx.compose.ui.input.key.Key
import de.luca.dnd_exchange.*
import de.luca.dungeon_master_manager.data.*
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
    private val project = File(root, "project").also { it.mkdirs() }

    private val red = androidx.compose.ui.graphics.Color.Red.value.toString()
    private val mira = entity("1", "Mira", "PC")
    private val goblin = entity("2", "Goblin", "Monster").copy(maxHp = 7, armorClass = 15)
    private val boss = entity("3", "Boss", "Monster")

    @AfterTest
    fun tearDown() {
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
        root.deleteRecursively()
    }

    private fun entity(id: String, name: String, type: String, color: String? = null) =
        Entity(id, name, type, color, null, null, null, null, null, null, null, null)

    private fun dialog(
        entities: List<Entity>,
        onStart: (Fight) -> Unit = {},
        globalEntities: List<Entity> = emptyList(),
        request: FightRequest = FightRequest(),
        onShowMarker: ((FightMarker) -> Unit)? = null,
        onDismiss: () -> Unit = {},
        width: Int = 1000,
        height: Int = 800,
        test: suspend UiDriver.() -> Unit
    ) = UiDriver.run(width, height, {
        StartFightDialog("Test", project.path, entities, globalEntities, onDismiss, onStart, request, onShowMarker)
    }) { test() }

    private fun saved() = runBlocking { PreparedEncounters(project.path).apply { load() }.all!! }
    private fun savedTeamsList() = runBlocking { SavedTeams(project.path).apply { load() }.all!! }

    // --- Fast unit, persistence, DB upgrade & exchange tests ---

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
        assertTrue(result.drop(2).all { it.stats == entered })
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
    fun reinforcementsAssignGroupAndWoundsAndSendToReinforcementsFolder() {
        val wachen = Team("Wachen", TEAM_COLORS[2])
        val withGroup = reinforcements(
            chosen = listOf(Candidate(goblin, project.path) to 2, Candidate(mira, project.path) to 1),
            projectPath = project.path,
            group = wachen
        )
        assertEquals(listOf("Goblin" to 0, "Mira" to 0), withGroup.participants.map { it.name to it.team })
        val withoutGroup = reinforcements(listOf(Candidate(goblin, project.path) to 2), project.path, null)
        assertTrue(withoutGroup.teams.isEmpty() && withoutGroup.participants.all { it.team == null })

        val woundedNpc = entity("5", "Guard", "NPC").copy(maxHp = 20, hp = 8)
        assertEquals(8, reinforcements(listOf(Candidate(woundedNpc, project.path) to 1), project.path, null).participants.single().stats.hp)
        assertNull(reinforcements(listOf(Candidate(woundedNpc, project.path) to 2), project.path, null).participants.single().stats.hp)

        val mark = exchange.markRunning(ExchangeApp.FIGHT_MANAGER)!!
        try {
            runBlocking { sendReinforcements(withGroup, exchange, timeoutMs = 150) }
        } finally {
            mark.close()
        }
        assertEquals(strings.fight.reinforcementsSent, NotificationCenter.notifications.value.single().message)
        assertNull(exchange.newestFight())
        assertEquals(withGroup, exchange.waitingReinforcements().single().fight.getOrThrow())
    }

    @Test
    fun fightLauncherSendsToRunningAppAndWaitsWhenClosed() {
        val mark = exchange.markRunning(ExchangeApp.FIGHT_MANAGER)!!
        runBlocking { startFight(Fight("x", emptyList()), exchange, timeoutMs = 100) }
        assertEquals(strings.fight.sent, NotificationCenter.notifications.value.single().message)
        mark.close()
        NotificationCenter.dismiss(NotificationCenter.notifications.value.single().id)

        runBlocking { startFight(Fight("x", emptyList()), exchange, timeoutMs = 100) }
        assertEquals(strings.fight.waiting, NotificationCenter.notifications.value.single().message)
    }

    // --- Consolidated high-signal UI tests ---

    @Test
    fun selectionSearchTeamsRightClickDeleteTeamEscAndEmptyGuard() {
        var started: Fight? = null
        var dismissed = 0
        val liufre = entity("1", "Liufre", "PC", red)
        val tavern = entity("3", "Tavern", "Place")
        val guard = entity("4", "Guard", "NPC", red)

        dialog(listOf(liufre, goblin, tavern), onStart = { started = it }, globalEntities = listOf(guard), onDismiss = { dismissed++ }) {
            waitForText("Liufre")
            assertFalse(isShown("Tavern"))
            assertTrue(isShown("1 fighter"))

            // Esc closes when clean
            click("Search entities...")
            press(Key.Escape)
            waitFor("dismiss when clean") { dismissed == 1 }

            // Search + Enter adds first match and keeps selection
            type("gob")
            waitFor("filtering") { !isShown("Guard") }
            press(Key.Enter)
            press(Key.Enter)
            waitForText("in teams: 2")

            // Esc does NOT close when dirty
            press(Key.Escape)
            frames()
            assertEquals(1, dismissed)

            // Right-click moves one goblin to Characters
            rightClick("Goblin", 1)
            waitForText("Move one to Characters")
            click("Move one to Characters")
            waitFor("menu closed") { !isShown("Move one to Characters") }

            // Deleting a non-empty team asks confirmation; adding a team works
            click("Delete team", 1)
            waitForText("Really delete?")
            click("Really delete?")
            waitForText("2 fighters")
            click("+ Team")
            waitForText("Team 2")

            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertTrue(fight.name.startsWith("Test "))
        assertEquals(listOf("Liufre" to 1, "Goblin" to 1), fight.participants.map { it.name to it.count })

        // Empty fight cannot start
        var startedEmpty = false
        dialog(listOf(liufre), onStart = { startedEmpty = true }) {
            rightClick("Liufre", 1)
            click("Remove")
            waitForText("0 fighters")
            click("Start fight")
            assertFalse(startedEmpty)
        }
    }

    @Test
    fun preparedEncountersSaveOverwriteLoadDiscardRenameCopyAndMapRequest() {
        val encounters = PreparedEncounters.of(project.path)
        runBlocking { encounters.load() }
        val existing = assertNotNull(
            encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Goblin", count = 3), PreparedMember("9", name = "Dragon"))))
        )
        val mapFile = File(project, "cave.map")
        mapFile.writeText(
            Json.encodeToString(MapData("cave.png", markers = listOf(MapMarker("marker-42", 0.5f, 0.5f, false, title = "Ambush", fightId = existing.id))))
        )

        var shown: FightMarker? = null
        var started: Fight? = null
        dialog(listOf(mira, goblin, boss), onStart = { started = it }, onShowMarker = { shown = it }) {
            // Dirty board asks before loading; loading warns about deleted entity and keeps character removal
            rightClick("Mira", 1)
            click("Remove")
            click("Boss", 0)
            waitForText("1 fighter")
            click("Prepared")
            waitForText("📍 cave")
            click("📍 cave")
            click("Load")
            waitForText("Discard changes?")
            click("Discard changes?")
            waitForText("3 fighters")

            // Rename keeps id; saving with a new name creates a copy
            click("Name of the fight")
            type("2")
            click("Rename")
            waitFor("renamed") { saved().singleOrNull()?.let { it.id == existing.id && "2" in it.name } == true }
            click("Name of the fight")
            type("3")
            click("Save for later")
            waitFor("copy saved") { saved().size == 2 }

            // Delete asks confirmation
            click("Prepared")
            click("Delete", 0)
            click("Really delete?")
            waitFor("deleted") { saved().size == 1 }

            click("Start fight")
        }
        assertEquals(FightMarker(existing.id, mapFile.path, "marker-42"), shown)
        assertEquals(listOf("Goblin" to 3), assertNotNull(started).participants.map { it.name to it.count })
        assertTrue(NotificationCenter.notifications.value.any { "Dragon" in it.message })

        // Save-and-place callback + unknown request warning
        var placed: PreparedEncounter? = null
        var dismissed = false
        dialog(listOf(mira, goblin), request = FightRequest(onSaved = { placed = it }), onDismiss = { dismissed = true }) {
            click("Goblin", 0)
            click("Save and place")
            waitFor("saved and dismissed") { dismissed && placed != null }
        }
        assertEquals(listOf("Goblin" to 1), assertNotNull(placed).members.map { it.name to it.count })

        dialog(listOf(mira, goblin), request = FightRequest("unknown-id")) {
            waitFor("warning") { NotificationCenter.notifications.value.any { it.message == strings.fight.encounterGone } }
        }
    }

    @Test
    fun entityCombatValuesEditAndWoundsOrDeadApplyToFight() {
        val database = DatabaseHelper.getProjectDatabase(project.path)
        try {
            database.entityQueries.insertEntity("2", "Goblin", "Monster", red, null, null, null, null, null)
            UiDriver.run(1000, 900, {
                EntityManagerDialog(rememberEntityViewModel(project.path), onDismiss = {}, projectPath = project.path)
            }) {
                click("Edit")
                click("Max HP")
                type("7")
                click("HP now")
                type("3")
                click("Save")
                waitFor("saving") { database.entityQueries.selectById("2").executeAsOne().let { it.maxHp == 7L && it.hp == 3L && it.isDead == null } }
                waitFor("dialog closed") { !isShown("Max HP") }
                click("Edit")
                waitForText("Dead")
                click("Dead")
                click("Save")
                waitFor("dead saved") { database.entityQueries.selectById("2").executeAsOne().let { it.hp == null && it.isDead == 1L } }
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(project.path)
        }

        val hurt = boss.copy(maxHp = 40, hp = 12)
        var singleFight: Fight? = null
        dialog(listOf(hurt), onStart = { singleFight = it }) {
            waitForText("HP 12/40")
            click("Boss", 0)
            click("Start fight")
        }
        assertEquals(CombatStats(maxHp = 40, hp = 12), assertNotNull(singleFight).participants.single().stats)

        var deadFight: Fight? = null
        dialog(listOf(hurt.copy(isDead = 1)), onStart = { deadFight = it }) {
            waitForText("Dead")
            click("Boss", 0)
            click("Start fight")
        }
        assertEquals(CombatStats(maxHp = 40), assertNotNull(deadFight).participants.single().stats)
        assertTrue("'Boss'" in NotificationCenter.notifications.value.single().message)
    }

    @Test
    fun draggingFromPoolBetweenTeamsAndBackToPool() {
        var started: Fight? = null
        dialog(listOf(mira, goblin), onStart = { started = it }) {
            waitForText("Goblin")
            drag(centerOf("Goblin", 0), centerOf("Characters"))
            waitForText("2 fighters")
            click("Goblin", 0)
            waitForText("3 fighters")
            // Dragging onto header is a no-op
            drag(centerOf("Goblin", 1), centerOf(strings.fight.dialogTitle))
            waitForText("3 fighters")
            // Dragging back to left pool removes the whole stack from Characters
            drag(centerOf("Goblin", 1), centerOf("Search entities..."))
            waitForText("1 fighter")
            click("Start fight")
        }
        assertEquals(listOf("Mira" to 0), assertNotNull(started).participants.map { it.name to it.team })
    }

    @Test
    fun savedTeamsAndWaitingTeamsRoundTrip() {
        var started: Fight? = null
        dialog(listOf(mira, goblin, boss), onStart = { started = it }) {
            click("Goblin", 0)
            click("Goblin", 0)
            click("Save team", 1)
            waitFor("saved team") { savedTeamsList().singleOrNull()?.name == strings.fight.enemyTeam }

            // Saving same name asks before overwriting
            click("Boss", 0)
            click("Save team", 1)
            waitForText("Overwrite?")
            click("Overwrite?")
            waitFor("overwritten") { savedTeamsList().single().members.map { it.name } == listOf("Goblin", "Boss") }

            // Mark Enemies team as waiting
            click(strings.fight.joinsLater, 1)
            waitForText(strings.fight.selectedAndWaiting(1, 3))
            click("Start fight")
        }
        val fight = assertNotNull(started)
        assertEquals(listOf(false, true), fight.teams.map { it.isWaiting })

        // Only waiting fighters disables Start but allows Save
        var startedWaitingOnly: Fight? = null
        dialog(listOf(goblin), onStart = { startedWaitingOnly = it }) {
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
    }

    @Test
    fun startButtonIsVisibleAndClickableAtSmallSize() {
        var started: Fight? = null
        dialog(listOf(mira, goblin, boss), onStart = { started = it }, width = 500, height = 600) {
            click("Monster")
            click("Goblin", 0)
            waitForText("in teams: 1")
            waitFor("Goblin card in Enemies is visible") {
                val card = boundsOf("Goblin", 1)
                card.left >= boundsOf("Search entities...").right && card.right <= 500f
            }
            click("Start fight")
        }
        assertNotNull(started)
    }
}
