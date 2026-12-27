package de.luca.dungeon_master_manager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.components.ExitDialog
import de.luca.dungeon_master_manager.ui.components.ExitGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** Closing the app must never lose an edit without asking. */
class ExitGuardTest {
    private lateinit var dir: File
    private lateinit var note: File
    private lateinit var guard: ExitGuard
    private lateinit var scene: ImageComposeScene
    private var exits = 0
    private var frameTime = System.nanoTime()

    @BeforeTest
    fun setUp() {
        I18n.use("de")
        forgetPendingEdits()
        dir = Files.createTempDirectory("dmm_exit_test").toFile()
        note = File(dir, "folder/note.md").apply { parentFile.mkdirs() }
    }

    @AfterTest
    fun tearDown() {
        I18n.use(null)
        forgetPendingEdits()
        dir.deleteRecursively()
    }

    private fun forgetPendingEdits() = runBlocking { DocumentSaver.replaceOnDisk(System.getProperty("java.io.tmpdir")) {} }

    private fun withDialog(test: suspend () -> Unit) = runBlocking<Unit>(Dispatchers.Main) {
        guard = ExitGuard(this) { exits++ }
        scene = ImageComposeScene(900, 600, coroutineContext = coroutineContext) {
            Box(Modifier.fillMaxSize()) { ExitDialog(guard) }
        }
        try {
            frames(4)
            test()
        } finally {
            scene.close()
        }
    }

    private suspend fun frames(count: Int = 4) = repeat(count) {
        frameTime += 16_000_000L
        scene.render(frameTime)
        delay(4)
    }

    private suspend fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition() && System.nanoTime() < deadline) {
            frames(2)
            delay(5)
        }
        assertTrue(condition())
    }

    private suspend fun click(position: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, position)
        scene.sendPointerEvent(PointerEventType.Press, position)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Release, position)
        frames(3)
    }

    private fun blockSaving() {
        note.parentFile.deleteRecursively()
        note.parentFile.writeText("")
    }

    private fun allowSaving() {
        note.parentFile.delete()
        note.parentFile.mkdirs()
    }

    @Test
    fun closesAtOnceWhenCleanAndHandlesCancelRetryAndCloseAnywayWhenBlocked() = withDialog {
        // Clean exit flushes and calls onExit once even on duplicate request
        DocumentSaver.schedule(note.path, "text")
        guard.requestExit()
        guard.requestExit()
        waitUntil { exits == 1 }
        assertEquals("text", note.readText())

        // Blocked save opens dialog: Cancel keeps edit, Retry succeeds once unblocked, Close anyway exits
        exits = 0
        blockSaving()
        DocumentSaver.schedule(note.path, "updated")
        guard.requestExit()
        waitUntil { guard.unsaved.size == 1 }
        assertEquals(0, exits)

        val ui = UiDriver(scene)
        ui.click("Abbrechen")
        waitUntil { guard.unsaved.isEmpty() }
        assertEquals(0, exits)
        assertEquals("updated", DocumentSaver.read(note.path))

        guard.requestExit()
        waitUntil { guard.unsaved.size == 1 }
        ui.click("Erneut versuchen")
        frames(4)
        assertEquals(0, exits)

        allowSaving()
        ui.click("Erneut versuchen")
        waitUntil { exits == 1 && note.exists() }
        assertEquals("updated", note.readText())

        exits = 0
        blockSaving()
        DocumentSaver.schedule(note.path, "discardable")
        guard.requestExit()
        waitUntil { guard.unsaved.size == 1 }
        ui.click("Trotzdem schließen")
        waitUntil { exits == 1 }
    }

    private companion object {
        val CANCEL = Offset(303f, 373f)
        val RETRY = Offset(440f, 373f)
        val CLOSE_ANYWAY = Offset(618f, 373f)
    }
}
