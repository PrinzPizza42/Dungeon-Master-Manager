package de.luca.dungeon_master_manager

import androidx.compose.runtime.key
import de.luca.dnd_exchange.FollowMode
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.EntityPopoutRequest
import de.luca.dungeon_master_manager.data.FollowWindowState
import de.luca.dungeon_master_manager.ui.EntityPopoutScreen
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FollowWindowTest {
    private val project = createTempDirectory("follow").toFile()
    private val goblin = EntityPopoutRequest("Goblin", project.path)
    private val ork = EntityPopoutRequest("Ork", project.path)
    private val mira = EntityPopoutRequest("Mira", project.path)

    @AfterTest
    fun tearDown() {
        DatabaseHelper.closeProjectDatabase(project.path)
        project.deleteRecursively()
    }

    @Test
    fun updatesOnlyChangeAnOpenWindowAndNeverBringItToTheFront() {
        val follow = FollowWindowState()
        follow.receive(goblin, FollowMode.UPDATE)
        assertNull(follow.request)

        follow.receive(goblin, FollowMode.START)
        val trigger = follow.focusTrigger
        follow.receive(ork, FollowMode.UPDATE)
        assertEquals(ork, follow.request)
        assertEquals(trigger, follow.focusTrigger)

        follow.close()
        follow.receive(goblin, FollowMode.UPDATE)
        assertNull(follow.request)
    }

    @Test
    fun anOpenDialogDelaysTheNewestTurn() {
        val follow = FollowWindowState()
        follow.receive(goblin, FollowMode.START)
        follow.onDialogChange(true)
        follow.receive(ork, FollowMode.UPDATE)
        follow.receive(mira, FollowMode.UPDATE)
        assertEquals(goblin, follow.request)
        follow.onDialogChange(false)
        assertEquals(mira, follow.request)

        // A window that was closed with its dialog must open normally again
        follow.onDialogChange(true)
        follow.receive(ork, FollowMode.UPDATE)
        follow.close()
        follow.onDialogChange(false)
        assertNull(follow.request)
        follow.receive(goblin, FollowMode.START)
        assertEquals(goblin, follow.request)
    }

    @Test
    fun theScreenKeepsItsDialogAndTabWhenTheTurnChanges() {
        val db = DatabaseHelper.getProjectDatabase(project.path)
        listOf("Goblin", "Ork").forEach { name ->
            File(project, "$name.md").writeText("text of $name")
            db.entityQueries.insertEntity(name, name, "Monster", null, "$name.md", null, null, null, null)
        }
        val follow = FollowWindowState()
        follow.receive(goblin, FollowMode.START)
        UiDriver.run(750, 580, {
            follow.request?.let { request ->
                key(request) {
                    EntityPopoutScreen(
                        request,
                        onClose = {},
                        onOpenEntityPopout = {},
                        initialTab = follow.tab,
                        onTabChange = { follow.tab = it },
                        onDialogChange = follow::onDialogChange
                    )
                }
            }
        }) {
            waitForText("text of Goblin")
            click("PDF")
            waitFor { !isShown("text of Goblin") }
            click("Edit")
            waitForText("Edit Entity")
            follow.receive(ork, FollowMode.UPDATE)
            frames(30)
            assertTrue(isShown("Edit Entity"))
            click("Cancel")
            waitForText("Ork")
            frames(30)
            assertFalse(isShown("Edit Entity"))
            assertFalse(isShown("text of Ork"))
            click("Notes")
            waitForText("text of Ork")
        }
    }
}
