package de.luca.dungeon_master_manager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.components.NotificationHost
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import de.luca.dungeon_master_manager.viewmodel.ProjectEditorViewModel
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class NotificationTest {
    private lateinit var dir: File
    private var frameTime = System.nanoTime()

    private val messages get() = NotificationCenter.notifications.value.map { it.message }

    @BeforeTest
    fun setUp() {
        I18n.use("de")
        dir = Files.createTempDirectory("dmm_notification_test").toFile()
        clear()
    }

    @AfterTest
    fun tearDown() {
        I18n.use(null)
        dir.deleteRecursively()
        clear()
    }

    private fun clear() = NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
    private fun node(file: File) = FileNode(name = file.name, path = file.absolutePath, isDirectory = file.isDirectory)
    private fun editor() = ProjectEditorViewModel(ProjectInfo(ProjectConfig(name = "test"), dir.absolutePath))

    private suspend fun waitUntil(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (!condition() && System.nanoTime() < deadline) delay(15)
        assertTrue(condition())
    }

    @Test
    fun deduplicationPriorityAndFileErrorFormatting() {
        NotificationCenter.show(NotificationLevel.ERROR, "first try", key = "save")
        NotificationCenter.info("other")
        NotificationCenter.show(NotificationLevel.ERROR, "second try", key = "save")
        assertEquals(listOf("other", "second try"), messages)

        clear()
        NotificationCenter.error("error")
        repeat(10) { NotificationCenter.info("info $it") }
        assertEquals(NotificationCenter.MAX_VISIBLE, messages.size)
        assertEquals("error", messages.first())
        assertEquals("info 9", messages.last())

        clear()
        NotificationCenter.error("Fehler", java.nio.file.AccessDeniedException("/some/note.md"))
        NotificationCenter.error("Fehler", java.nio.file.FileSystemException("/some/note.md", null, "Disk full"))
        assertEquals(listOf("Fehler: Zugriff verweigert", "Fehler: Disk full"), messages)
    }

    @Test
    fun failedSaveIsShownUntilRetrySucceeds() = runBlocking<Unit> {
        val follower = launch(Dispatchers.Default) { NotificationCenter.followSaves() }
        delay(50)
        val folder = File(dir, "folder").apply { writeText("") }
        val note = File(folder, "note.md")
        DocumentSaver.schedule(note.path, "text")
        assertFalse(DocumentSaver.flush(note.path))
        assertFalse(DocumentSaver.flush(note.path))
        waitUntil { NotificationCenter.notifications.value.size == 1 }
        val shown = NotificationCenter.notifications.value.single()
        assertEquals(NotificationLevel.ERROR, shown.level)
        assertTrue("note.md" in shown.message)

        folder.delete()
        folder.mkdirs()
        shown.action!!.onClick()
        waitUntil { messages.isEmpty() && note.exists() }
        assertEquals("text", note.readText())
        follower.cancel()
    }

    @Test
    fun externalRemovalReportedWhileInAppRenameMoveDeleteAreSilent() = runBlocking<Unit>(Dispatchers.Main) {
        val note = File(dir, "note.md").apply { writeText("") }
        val viewModel = editor()
        viewModel.openFile(node(note))
        waitUntil { viewModel.activeDocument.value.path == note.path }

        // External removal is reported
        note.delete()
        viewModel.loadFileTree()
        waitUntil { viewModel.openTabs.value.isEmpty() && messages.isNotEmpty() }
        assertTrue("note.md" in messages.single())
        clear()

        // In-app rename & delete are silent
        val folder = File(dir, "folder").apply { mkdirs() }
        val inTab = File(folder, "tab.md").apply { writeText("") }
        viewModel.openFile(node(inTab))
        viewModel.renameFile(node(folder), "renamed")
        waitUntil { File(dir, "renamed/tab.md").exists() && viewModel.openTabs.value.isEmpty() }
        val renamed = File(dir, "renamed")
        viewModel.deleteFile(node(renamed))
        waitUntil { !renamed.exists() }
        assertEquals(emptyList(), messages)

        // Failed import is reported
        val outside = Files.createTempDirectory("dmm_import").toFile()
        try {
            val sources = listOf("a.md", "b.md").map { File(outside, it).apply { writeText("x") } }
            val target = File(dir, "target").apply { writeText("a file, not a folder") }
            viewModel.importExternalFiles(sources, target.path)
            waitUntil { messages.isNotEmpty() }
            assertEquals(listOf("Import fehlgeschlagen: 'a.md', 'b.md'"), messages)
        } finally {
            outside.deleteRecursively()
        }
    }

    private fun withScene(isDialogOpen: Boolean, displayMs: Long = 120L, test: suspend (ImageComposeScene) -> Unit) =
        runBlocking<Unit>(Dispatchers.Main) {
            val scene = ImageComposeScene(900, 600, coroutineContext = coroutineContext) {
                GrimoireTheme {
                    Box(Modifier.fillMaxSize()) {
                        NotificationHost(displayMsOf = { if (it.displayMs != null) displayMs else null })
                        if (isDialogOpen) {
                            AlertDialog(
                                onDismissRequest = { fail("A click on a notification must not reach the dialog") },
                                confirmButton = {},
                                title = { Text("Dialog") }
                            )
                        }
                    }
                }
            }
            try {
                frames(scene, 4)
                test(scene)
            } finally {
                scene.close()
            }
        }

    private suspend fun frames(scene: ImageComposeScene, count: Int) = repeat(count) {
        frameTime += 16_000_000L
        scene.render(frameTime)
        yield()
    }

    @Test
    fun autoDismissHoverKeepOpenAndDialogOverlay() {
        withScene(isDialogOpen = false, displayMs = 120L) { scene ->
            NotificationCenter.error("error")
            NotificationCenter.success("success")
            frames(scene, 5)
            // Hover keeps success open past its timeout
            scene.sendPointerEvent(PointerEventType.Move, Offset(700f, 560f))
            frames(scene, 3)
            delay(200)
            frames(scene, 3)
            assertEquals(listOf("error", "success"), messages)

            // Leaving hover lets success auto-dismiss while error stays
            scene.sendPointerEvent(PointerEventType.Move, Offset(10f, 10f))
            frames(scene, 3)
            delay(200)
            frames(scene, 3)
            assertEquals(listOf("error"), messages)
        }

        clear()
        withScene(isDialogOpen = true, displayMs = 60_000L) { scene ->
            NotificationCenter.info("Link kopiert")
            var retries = 0
            NotificationCenter.show(
                NotificationLevel.ERROR,
                "'main.md' konnte nicht gespeichert werden",
                action = NotificationAction("Erneut versuchen") { retries++ }
            )
            frames(scene, 6)
            val pos = Offset(600f, 557f)
            scene.sendPointerEvent(PointerEventType.Move, pos)
            scene.sendPointerEvent(PointerEventType.Press, pos)
            frames(scene, 2)
            scene.sendPointerEvent(PointerEventType.Release, pos)
            frames(scene, 3)
            assertEquals(1, retries)
            assertEquals(1, messages.size)
        }
    }
}
