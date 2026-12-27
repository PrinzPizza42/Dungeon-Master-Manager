package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.FighterRequest
import de.luca.dnd_exchange.WindowKind
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.data.ProjectConfig
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.StartFightDialog
import de.luca.dungeon_master_manager.ui.fight.PreparedFightsScreen
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.test.*

class PreparedFightsTest {
    private val createdCampaigns = mutableListOf<File>()

    @AfterTest
    fun tearDown() {
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
        createdCampaigns.forEach { dir ->
            DatabaseHelper.closeProjectDatabase(dir.path)
            dir.deleteRecursively()
        }
        createdCampaigns.clear()
    }

    private fun createCampaign(name: String, createdAt: Long, entities: List<Triple<String, String, String>> = emptyList()): File {
        val dir = File(ProjectRepository.baseDir, "$name-${UUID.randomUUID().toString().take(8)}")
        dir.mkdirs()
        File(dir, ".project").writeText(Json.encodeToString(ProjectConfig(name = name, createdAt = createdAt)))
        val db = DatabaseHelper.getProjectDatabase(dir.path)
        for ((id, entityName, type) in entities) {
            db.entityQueries.insertEntity(id, entityName, type, null, null, null, null, null, null)
        }
        createdCampaigns.add(dir)
        return dir
    }

    @Test
    fun startingPreparedFightWithUntickedCharacterMatchesStartFightDialog() {
        val campaign = createCampaign(
            "Shadowwood",
            2_000L,
            listOf(
                Triple("p1", "Liufre", "PC"),
                Triple("p2", "Mira", "PC"),
                Triple("g1", "Goblin", "Monster")
            )
        )
        val encounters = PreparedEncounters.of(campaign.path)
        runBlocking { encounters.load() }
        encounters.save(
            PreparedEncounter(
                name = "Bridge Ambush",
                members = listOf(PreparedMember("g1", false, "Goblin", 3)),
                notes = "Watch the river"
            )
        )

        val entities = DatabaseHelper.getProjectDatabase(campaign.path).entityQueries.selectAll().executeAsList()
        var fromDialog: Fight? = null
        UiDriver.run(1000, 800, {
            StartFightDialog(
                projectName = "Shadowwood",
                projectPath = campaign.path,
                projectEntities = entities,
                globalEntities = emptyList(),
                onDismiss = {},
                onStart = { fromDialog = it }
            )
        }) {
            waitForText("Mira")
            rightClick("Mira", 1)
            click("Remove")
            click("Prepared")
            waitForText("Bridge Ambush")
            click("⚔ Start fight")
        }

        var fromScreen: Fight? = null
        UiDriver.run(620, 640, {
            PreparedFightsScreen(
                request = FighterRequest(campaign.path, kind = WindowKind.PREPARED_FIGHTS),
                onClose = {},
                onStart = { fight, _ -> fromScreen = fight }
            )
        }) {
            waitForText("Bridge Ambush")
            waitForText("Mira")
            click("Mira")
            click("⚔ Start fight")
        }

        assertEquals(assertNotNull(fromDialog), assertNotNull(fromScreen))
    }

    @Test
    fun switchingCampaignShowsItsOwnFightsAndEmptyShowsMessage() {
        val first = createCampaign("CampOne", 3_000L, listOf(Triple("g1", "Goblin", "Monster")))
        val second = createCampaign("CampTwo", 2_000L, listOf(Triple("o1", "Orc", "Monster")))
        val empty = createCampaign("EmptyCamp", 1_000L)

        runBlocking {
            PreparedEncounters.of(first.path).apply {
                load()
                save(PreparedEncounter("Forest Fight", listOf(PreparedMember("g1", false, "Goblin", 2))))
            }
            PreparedEncounters.of(second.path).apply {
                load()
                save(PreparedEncounter("Cave Fight", listOf(PreparedMember("o1", false, "Orc", 1))))
            }
        }

        UiDriver.run(620, 640, {
            PreparedFightsScreen(
                request = FighterRequest(first.path, kind = WindowKind.PREPARED_FIGHTS),
                onClose = {},
                onStart = { _, _ -> }
            )
        }) {
            waitForText("Forest Fight")
            click("CampOne")
            waitForText("CampTwo")
            click("CampTwo")
            waitForText("Cave Fight")
            assertFalse(isShown("Forest Fight"))

            frames(12)
            click("CampTwo")
            waitForText("EmptyCamp")
            click("EmptyCamp")
            waitForText(strings.fight.noPrepared)
        }
    }
}
