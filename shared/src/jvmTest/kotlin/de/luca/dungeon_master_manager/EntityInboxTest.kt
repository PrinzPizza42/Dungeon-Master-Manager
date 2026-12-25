package de.luca.dungeon_master_manager

import de.luca.dnd_exchange.*
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.ui.EntityPopoutScreen
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class EntityInboxTest {
    private val root: File = Files.createTempDirectory("inbox").toFile()
    private val project = File(root, "project").also { it.mkdirs() }

    @BeforeTest
    fun setUp() {
        DatabaseHelper.getProjectDatabase(project.path).entityQueries.run {
            insertEntity("1", "Goblin", "Monster", null, "one.md", null, null, null, null)
            insertEntity("2", "Goblin", "Monster", null, "two.md", null, null, null, null)
        }
        File(project, "one.md").writeText("# first text") // Headings are listed beside the editor
        File(project, "two.md").writeText("# second text")
    }

    @AfterTest
    fun tearDown() {
        DatabaseHelper.closeProjectDatabase(project.path)
        root.deleteRecursively()
    }

    private fun popout(id: String, path: String? = project.path) = popoutFor(EntityRequest(EntityRef(id, path), "Goblin 3"))

    @Test
    fun theIdIsOnlyUsedWhereTheNameIsAmbiguous() {
        assertEquals(EntityPopoutRequest("Goblin", project.path), popout("1"))
        assertEquals(EntityPopoutRequest("Goblin", project.path, "2"), popout("2"))
        assertEquals(EntityPopoutRequest("Goblin 3", project.path, "9"), popout("9"))
    }

    @Test
    fun aDeletedCampaignIsNotCreatedAgain() {
        val gone = File(root, "gone")
        assertEquals(EntityPopoutRequest("Goblin 3", "", "1"), popout("1", gone.path))
        assertFalse(gone.exists())
    }

    private fun shows(request: EntityPopoutRequest, text: String) =
        UiDriver.run(750, 580, { EntityPopoutScreen(request, onClose = {}, onOpenEntityPopout = {}) }) { waitForText(text) }

    @Test
    fun theWindowShowsTheRightEntityOrSaysThatItIsGone() {
        shows(popout("1"), "first text")
        shows(popout("2"), "second text")
        shows(popout("9"), "Goblin 3' not found")
    }

    @Test
    fun requestsAreOpenedWhileTheAppRuns() = runBlocking {
        val exchange = ExchangeFolder(File(root, "exchange"))
        val opened = mutableListOf<EntityPopoutRequest>()
        val inbox = launch { EntityInbox(exchange) { opened += it }.run() }
        withTimeout(10_000) { while (!exchange.isRunning(ExchangeApp.DUNGEON_MASTER_MANAGER)) delay(50) }
        exchange.send(EntityRequest(EntityRef("2", project.path), "x"))
        withTimeout(10_000) { while (opened.isEmpty()) delay(50) }
        inbox.cancelAndJoin()
        assertEquals(listOf(EntityPopoutRequest("Goblin", project.path, "2")), opened)
        assertFalse(exchange.isRunning(ExchangeApp.DUNGEON_MASTER_MANAGER))
    }

    @Test
    fun fighterRequestsDeliverOnlyTheLastOne() = runBlocking {
        val exchange = ExchangeFolder(File(root, "exchange-fighters"))
        val received = mutableListOf<FighterRequest>()
        val first = FighterRequest(project.path, groups = listOf(Team("First", null)))
        val second = FighterRequest(project.path, groups = listOf(Team("Second", "#112233")))
        exchange.send(first)
        delay(2)
        exchange.send(second)
        val inbox = launch {
            EntityInbox(
                exchange = exchange,
                onRequestFighters = { received += it },
                onOpen = {}
            ).run()
        }
        withTimeout(10_000) { while (received.isEmpty()) delay(50) }
        inbox.cancelAndJoin()
        assertEquals(listOf(second), received)
    }

    @Test
    fun followRequestsGoOnlyToOnFollowAndCollapseToTheLastOne() = runBlocking {
        val exchange = ExchangeFolder(File(root, "exchange-follow"))
        val opened = mutableListOf<EntityPopoutRequest>()
        val followed = mutableListOf<Pair<EntityPopoutRequest, FollowMode>>()

        // Normal request reaches onOpen only; two UPDATEs at once deliver only the last one to onFollow
        exchange.send(EntityRequest(EntityRef("1", project.path), "x"))
        delay(2)
        exchange.send(EntityRequest(EntityRef("1", project.path), "x", FollowMode.UPDATE))
        delay(2)
        exchange.send(EntityRequest(EntityRef("2", project.path), "x", FollowMode.UPDATE))

        val inbox = launch {
            EntityInbox(
                exchange = exchange,
                onFollow = { req, mode -> followed += req to mode },
                onOpen = { opened += it }
            ).run()
        }
        withTimeout(10_000) { while (opened.isEmpty() || followed.isEmpty()) delay(50) }
        assertEquals(listOf(EntityPopoutRequest("Goblin", project.path)), opened)
        assertEquals(listOf(EntityPopoutRequest("Goblin", project.path, "2") to FollowMode.UPDATE), followed)
        inbox.cancelAndJoin()

        // START followed by UPDATE in one batch delivers the last entity with START
        followed.clear()
        exchange.send(EntityRequest(EntityRef("1", project.path), "x", FollowMode.START))
        delay(2)
        exchange.send(EntityRequest(EntityRef("2", project.path), "x", FollowMode.UPDATE))
        val inbox2 = launch {
            EntityInbox(
                exchange = exchange,
                onFollow = { req, mode -> followed += req to mode },
                onOpen = { opened += it }
            ).run()
        }
        withTimeout(10_000) { while (followed.isEmpty()) delay(50) }
        inbox2.cancelAndJoin()
        assertEquals(listOf(EntityPopoutRequest("Goblin", project.path, "2") to FollowMode.START), followed)
    }
}
