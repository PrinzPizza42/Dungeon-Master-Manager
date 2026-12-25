package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.FighterRequest
import de.luca.dnd_exchange.Team
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.data.ProjectConfig
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.data.SavedTeam
import de.luca.dungeon_master_manager.data.SavedTeams
import de.luca.dungeon_master_manager.data.TEAM_COLORS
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
        createdGlobalIds.forEach { id ->
            DatabaseHelper.globalDatabase.entityQueries.deleteEntity(id)
        }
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

    private fun addGlobalEntity(id: String, name: String, type: String) {
        DatabaseHelper.globalDatabase.entityQueries.insertEntity(id, name, type, null, null, null, null, null, null)
        createdGlobalIds.add(id)
    }

    @Test
    fun twoClicksWithGroupSendReinforcementsWithCampaignPath() {
        val campaign = createCampaign(
            "Shadowwood",
            1_000L,
            listOf(Triple("g1", "Goblin", "Monster"))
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
            click("Automatic")
            waitForText("Wachen")
            click("Wachen")
            click("Add")
        }

        val fight = assertNotNull(sent)
        assertEquals(campaign.path, fight.projectPath)
        assertEquals(listOf(wachen), fight.teams)
        val goblin = fight.participants.single()
        assertEquals("Goblin", goblin.name)
        assertEquals(2, goblin.count)
        assertEquals(0, goblin.team)
    }

    @Test
    fun savedTeamAddsMembersWarnsOnMissingAndSetsGroupOnlyWhenEmpty() {
        val campaign = createCampaign(
            "Shadowwood",
            1_000L,
            listOf(
                Triple("g1", "Goblin", "Monster"),
                Triple("o1", "Orc", "Monster")
            )
        )
        val savedTeams = SavedTeams.of(campaign.path)
        runBlocking { savedTeams.load() }
        savedTeams.save(
            SavedTeam(
                name = "Patrol",
                color = TEAM_COLORS[3],
                members = listOf(
                    PreparedMember("g1", false, "Goblin", 2),
                    PreparedMember("missing-9", false, "Dragon", 1)
                )
            )
        )

        var firstSent: Fight? = null
        UiDriver.run(620, 640, {
            ReinforcementsScreen(
                request = FighterRequest(campaign.path),
                onClose = {},
                onAdd = { fight, _ -> firstSent = fight }
            )
        }) {
            waitForText("Shadowwood")
            click("Teams")
            waitForText("Patrol")
            click("Add", 0)
            waitForText("2 fighters")
            click("Add", 1)
        }

        val firstFight = assertNotNull(firstSent)
        assertEquals(listOf(Team("Patrol", TEAM_COLORS[3])), firstFight.teams)
        assertEquals(listOf("Goblin" to 2), firstFight.participants.map { it.name to it.count })
        assertEquals(0, firstFight.participants.single().team)
        assertTrue(NotificationCenter.notifications.value.any { "Dragon" in it.message })

        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }

        var secondSent: Fight? = null
        UiDriver.run(620, 640, {
            ReinforcementsScreen(
                request = FighterRequest(campaign.path),
                onClose = {},
                onAdd = { fight, _ -> secondSent = fight }
            )
        }) {
            waitForText("Shadowwood")
            click("Monster")
            waitForText("Orc")
            click("Orc")
            waitForText("1 fighter")
            click("Teams")
            waitForText("Patrol")
            click("Add", 0)
            waitForText("3 fighters")
            assertTrue(isShown("Automatic"))
            click("Add", 1)
        }

        val secondFight = assertNotNull(secondSent)
        assertTrue(secondFight.teams.isEmpty())
        assertTrue(secondFight.participants.all { it.team == null })
        assertEquals(mapOf("Goblin" to 2, "Orc" to 1), secondFight.participants.associate { it.name to it.count })
    }

    @Test
    fun characterStaysAtOneAfterTwoClicks() {
        val campaign = createCampaign(
            "Shadowwood",
            1_000L,
            listOf(Triple("p1", "Mira", "PC"))
        )
        var sent: Fight? = null

        UiDriver.run(620, 640, {
            ReinforcementsScreen(
                request = FighterRequest(campaign.path),
                onClose = {},
                onAdd = { fight, _ -> sent = fight }
            )
        }) {
            waitForText("Shadowwood")
            click("Search entities...")
            type("Mir")
            waitForText("Mira")
            click("Mira")
            click("Mira")
            waitForText("1 fighter")
            click("Add")
        }

        val fight = assertNotNull(sent)
        assertEquals(1, fight.participants.single().count)
    }

    @Test
    fun switchingCampaignRemovesOldCampaignEntitiesAndKeepsGlobal() {
        val first = createCampaign(
            "FirstCamp",
            2_000L,
            listOf(Triple("g1", "Goblin", "Monster"))
        )
        val second = createCampaign(
            "SecondCamp",
            1_000L,
            listOf(Triple("o1", "Orc", "Monster"))
        )
        val globalId = "global-guard-${UUID.randomUUID().toString().take(8)}"
        addGlobalEntity(globalId, "Guard", "NPC")

        var sent: Fight? = null
        UiDriver.run(620, 640, {
            ReinforcementsScreen(
                request = FighterRequest(first.path),
                onClose = {},
                onAdd = { fight, _ -> sent = fight }
            )
        }) {
            waitForText("FirstCamp")
            click("Monster")
            waitForText("Goblin")
            click("Goblin")
            click("NPC")
            waitForText("Guard")
            click("Guard")
            waitForText("2 fighters")

            click("FirstCamp")
            waitForText("SecondCamp")
            click("SecondCamp")
            click("Monster")
            waitForText("Orc")
            waitForText("1 fighter")
            click("Add")
        }

        val fight = assertNotNull(sent)
        assertEquals(second.path, fight.projectPath)
        assertEquals(listOf(EntityRef(globalId, null)), fight.participants.map { it.entity })
    }

    @Test
    fun missingRequestedCampaignFallsBackToNewestWithoutCreatingFolder() {
        createCampaign("OlderCamp", 1_000L, listOf(Triple("g1", "OldGoblin", "Monster")))
        val newest = createCampaign("NewestCamp", 5_000L, listOf(Triple("g2", "NewGoblin", "Monster")))
        val missingDir = File(ProjectRepository.baseDir, "does-not-exist-${UUID.randomUUID().toString().take(8)}")
        assertFalse(missingDir.exists())

        UiDriver.run(620, 640, {
            ReinforcementsScreen(
                request = FighterRequest(missingDir.path),
                onClose = {},
                onAdd = { _, _ -> }
            )
        }) {
            waitForText("NewestCamp")
            click("Monster")
            waitForText("NewGoblin")
        }

        assertFalse(missingDir.exists())
    }

    @Test
    fun narrowGermanWindowWithThirtyMonstersShowsSearchAndButtons() {
        val monsters = (1..30).map { i -> Triple("m$i", "Monster $i", "Monster") }
        val campaign = createCampaign("Schattenwald", 3_000L, monsters)
        val wachen = Team("Wachen", TEAM_COLORS[2])

        I18n.use("de")
        try {
            UiDriver.run(420, 400, {
                ReinforcementsScreen(
                    request = FighterRequest(campaign.path, groups = listOf(wachen)),
                    onClose = {},
                    onAdd = { _, _ -> }
                )
            }) {
                waitForText("Schattenwald")
                click("Monster")
                waitForText("Monster 1")
                val search = boundsOf(strings.fight.search)
                val cancel = boundsOf(strings.common.cancel)
                val add = boundsOf(strings.fight.addFighters)

                assertTrue(search.width > 0f && search.left >= 0f && search.right <= 420f && search.top >= 0f && search.bottom <= 400f)
                assertTrue(cancel.width > 0f && cancel.left >= 0f && cancel.right <= 420f && cancel.top >= 0f && cancel.bottom <= 400f)
                assertTrue(add.width > 0f && add.left >= 0f && add.right <= 420f && add.top >= 0f && add.bottom <= 400f)

                System.getenv("SHOTS")?.let { screenshot(File(it, "reinforcements_420x400_de.png")) }
            }
        } finally {
            I18n.use("en")
        }
    }
}
