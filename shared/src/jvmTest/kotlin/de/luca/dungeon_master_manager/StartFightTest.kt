package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.*
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.StartFightDialog
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.runBlocking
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

    private fun entity(id: String, name: String, type: String, color: String? = null) = Entity(id, name, type, color, null, null, null)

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
                Participant(EntityRef("1", "/p"), "Liufre", "PC", "#FF0000", 1),
                Participant(EntityRef("4", null), "Guard", "NPC", "#FF0000", 1),
                Participant(EntityRef("2", "/p"), "Goblin", "Monster", null, 2)
            ),
            started!!.participants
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
        val mark = exchange.markRunning()!!
        assertEquals(strings.fight.sent, send())
        mark.close()
    }

    @Test
    fun theFightWaitsIfTheFightManagerDoesNotOpen() {
        assertEquals(strings.fight.waiting, send())
        NotificationCenter.dismiss(NotificationCenter.notifications.value.single().id)
        exchange.saveStartCommand(listOf("/does/not/exist"), null)
        assertEquals(strings.fight.waiting, send())
    }
}
