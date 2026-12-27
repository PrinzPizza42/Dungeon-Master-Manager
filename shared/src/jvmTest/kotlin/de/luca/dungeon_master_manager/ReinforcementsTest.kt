package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.FighterRequest
import de.luca.dnd_exchange.Team
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.fight.ReinforcementsScreen
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.test.*

class ReinforcementsTest {
    private val createdCampaigns = mutableListOf<File>()
    private val createdGlobalIds = mutableListOf<String>()

    @AfterTest
    fun tearDown() {
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
        createdGlobalIds.forEach { DatabaseHelper.globalDatabase.entityQueries.deleteEntity(it) }
        createdGlobalIds.clear()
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
    fun clickingMonstersAndCharactersWithGroupSendsExpectedReinforcements() {
        val campaign = createCampaign(
            "Shadowwood",
            1_000L,
            listOf(Triple("g1", "Goblin", "Monster"), Triple("p1", "Mira", "PC"))
        )
        val wachen = Team("Wachen", TEAM_COLORS[2])
        var sent: Fight? = null

        UiDriver.run(620, 640, {
            ReinforcementsScreen(
                request = FighterRequest(campaign.path, groups = listOf(wachen)),
                onClose = {},
                onAdd = { fight, _ -> sent = fight }
            )
        }) {
            waitForText("Shadowwood")
            click("Monster")
            waitForText("Goblin")
            click("Goblin")
            click("Goblin")
            waitForText("2 fighters")
            click("All")
            click("Search entities...")
            type("Mir")
            waitForText("Mira")
            // Character stays capped at 1 after two clicks
            click("Mira")
            click("Mira")
            waitForText("3 fighters")
            click("Automatic")
            waitForText("Wachen")
            click("Wachen")
            waitFor("group selected") { !isShown("Automatic") }
            click("Add")
        }

        val fight = assertNotNull(sent)
        assertEquals(campaign.path, fight.projectPath)
        assertEquals(listOf(wachen), fight.teams)
        assertEquals(mapOf("Goblin" to 2, "Mira" to 1), fight.participants.associate { it.name to it.count })
        assertTrue(fight.participants.all { it.team == 0 })
    }

    @Test
    fun savedTeamAddsMembersWarnsOnMissingAndSetsGroupOnlyWhenEmpty() {
        val campaign = createCampaign(
            "Shadowwood",
            1_000L,
            listOf(Triple("g1", "Goblin", "Monster"), Triple("o1", "Orc", "Monster"))
        )
        runBlocking {
            SavedTeams.of(campaign.path).apply {
                load()
                save(SavedTeam("Patrol", TEAM_COLORS[3], listOf(PreparedMember("g1", false, "Goblin", 2), PreparedMember("missing-9", false, "Dragon", 1))))
            }
        }

        var firstSent: Fight? = null
        UiDriver.run(620, 640, {
            ReinforcementsScreen(FighterRequest(campaign.path), onClose = {}, onAdd = { fight, _ -> firstSent = fight })
        }) {
            waitForText("Shadowwood")
            click("Teams")
            waitForText("Patrol")
            click("Add", 0)
            waitForText("2 fighters")
            click("Add", 1)
        }
        assertEquals(listOf(Team("Patrol", TEAM_COLORS[3])), assertNotNull(firstSent).teams)
        assertTrue(NotificationCenter.notifications.value.any { "Dragon" in it.message })

        var secondSent: Fight? = null
        UiDriver.run(620, 640, {
            ReinforcementsScreen(FighterRequest(campaign.path), onClose = {}, onAdd = { fight, _ -> secondSent = fight })
        }) {
            waitForText("Shadowwood")
            click("Monster")
            click("Orc")
            click("Teams")
            click("Add", 0)
            waitForText("3 fighters")
            assertTrue(isShown("Automatic"))
            click("Add", 1)
        }
        assertTrue(assertNotNull(secondSent).teams.isEmpty())
    }

    @Test
    fun campaignSwitchingKeepsGlobalMissingFallsBackAndNarrowLayoutFits() {
        val first = createCampaign("FirstCamp", 2_000L, listOf(Triple("g1", "Goblin", "Monster")))
        val second = createCampaign("SecondCamp", 1_000L, listOf(Triple("o1", "Orc", "Monster")))
        val globalId = "global-guard-${UUID.randomUUID().toString().take(8)}"
        DatabaseHelper.globalDatabase.entityQueries.insertEntity(globalId, "Guard", "NPC", null, null, null, null, null, null)
        createdGlobalIds.add(globalId)

        var sent: Fight? = null
        UiDriver.run(620, 640, {
            ReinforcementsScreen(FighterRequest(first.path), onClose = {}, onAdd = { fight, _ -> sent = fight })
        }) {
            waitForText("FirstCamp")
            click("Monster")
            waitForText("Goblin")
            click("Goblin")
            waitForText("1 fighter")
            click("NPC")
            waitForText("Guard")
            click("Guard")
            waitForText("2 fighters")
            click("FirstCamp")
            waitForText("SecondCamp")
            click("SecondCamp")
            waitFor("campaign switched") { !isShown("FirstCamp") && isShown("1 fighter") }
            click("Add")
            waitFor("sent") { sent != null }
        }
        assertEquals(second.path, assertNotNull(sent).projectPath)
        assertEquals(listOf(EntityRef(globalId, null)), sent!!.participants.map { it.entity })

        // Missing requested campaign falls back to newest without creating folder, and narrow German layout fits
        val missingDir = File(ProjectRepository.baseDir, "does-not-exist-${UUID.randomUUID().toString().take(8)}")
        I18n.use("de")
        try {
            UiDriver.run(420, 400, {
                ReinforcementsScreen(FighterRequest(missingDir.path), onClose = {}, onAdd = { _, _ -> })
            }) {
                waitForText("FirstCamp")
                val add = boundsOf(strings.fight.addFighters)
                assertTrue(add.width > 0f && add.right <= 420f && add.bottom <= 400f)
            }
        } finally {
            I18n.use("en")
        }
        assertFalse(missingDir.exists())
    }
}
