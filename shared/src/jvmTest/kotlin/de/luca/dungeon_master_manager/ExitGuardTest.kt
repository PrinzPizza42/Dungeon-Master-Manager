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
import org.jetbrains.skia.EncodedImageFormat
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

    /** The saver is shared by all tests, and some leave edits of deleted folders behind. */
    private fun forgetPendingEdits() = runBlocking { DocumentSaver.replaceOnDisk(System.getProperty("java.io.tmpdir")) {} }

    private fun withDialog(test: suspend () -> Unit) = runBlocking<Unit>(Dispatchers.Main) {
        guard = ExitGuard(this) { exits++ }
        scene = ImageComposeScene(900, 600, coroutineContext = coroutineContext) {
            Box(Modifier.fillMaxSize()) { ExitDialog(guard) }
        }
        try {
            frames()
            test()
        } finally {
            scene.close()
        }
    }

    private suspend fun frames() = repeat(25) {
        scene.render(System.nanoTime())
        delay(16)
    }

    private suspend fun click(position: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, position)
        scene.sendPointerEvent(PointerEventType.Press, position)
        frames()
        scene.sendPointerEvent(PointerEventType.Release, position)
        frames()
    }

    /** A file where the folder should be makes saving impossible, for any user. */
    private fun blockSaving() {
        note.parentFile.deleteRecursively()
        note.parentFile.writeText("")
    }

    private fun allowSaving() {
        note.parentFile.delete()
        note.parentFile.mkdirs()
    }

    @Test
    fun closesAtOnceWhenEverythingCanBeSaved() = withDialog {
        DocumentSaver.schedule(note.path, "text")
        guard.requestExit()
        guard.requestExit()
        frames()
        assertEquals(1, exits)
        assertEquals("text", note.readText())
    }

    @Test
    fun staysOpenUntilRetrySucceeds() = withDialog {
        blockSaving()
        DocumentSaver.schedule(note.path, "text")
        guard.requestExit()
        frames()
        System.getenv("DMM_SCREENSHOTS")?.let {
            File(it, "exit.png").writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        assertEquals(0, exits)
        assertEquals(note.path, guard.unsaved.single().path)

        click(RETRY)
        assertEquals(0, exits)
        assertEquals(1, guard.unsaved.size)

        allowSaving()
        click(RETRY)
        assertEquals(1, exits)
        assertEquals("text", note.readText())
    }

    @Test
    fun cancelKeepsTheAppAndTheEdit() = withDialog {
        blockSaving()
        DocumentSaver.schedule(note.path, "text")
        guard.requestExit()
        frames()
        click(CANCEL)
        assertEquals(0, exits)
        assertTrue(guard.unsaved.isEmpty())
        assertEquals("text", DocumentSaver.read(note.path))
    }

    @Test
    fun userCanCloseAnyway() = withDialog {
        blockSaving()
        DocumentSaver.schedule(note.path, "text")
        guard.requestExit()
        frames()
        click(CLOSE_ANYWAY)
        assertEquals(1, exits)
    }

    private companion object {
        // Centers of the buttons in a 900 x 600 window
        val CANCEL = Offset(303f, 373f)
        val RETRY = Offset(440f, 373f)
        val CLOSE_ANYWAY = Offset(618f, 373f)
    }
}
