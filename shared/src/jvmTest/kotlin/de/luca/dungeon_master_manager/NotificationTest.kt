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
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class NotificationTest {
    private lateinit var dir: File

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

    @Test
    fun repeatedProblemsReplaceEachOther() {
        NotificationCenter.show(NotificationLevel.ERROR, "first try", key = "save")
        NotificationCenter.info("other")
        NotificationCenter.show(NotificationLevel.ERROR, "second try", key = "save")
        assertEquals(listOf("other", "second try"), messages)
    }

    @Test
    fun errorsAreKeptWhenThereAreTooMany() {
        NotificationCenter.error("error")
        repeat(10) { NotificationCenter.info("info $it") }
        assertEquals(NotificationCenter.MAX_VISIBLE, messages.size)
        assertEquals("error", messages.first())
        assertEquals("info 9", messages.last())
    }

    @Test
    fun fileErrorsAreExplainedInsteadOfShowingOnlyThePath() {
        NotificationCenter.error("Fehler", java.nio.file.AccessDeniedException("/some/note.md"))
        NotificationCenter.error("Fehler", java.nio.file.FileSystemException("/some/note.md", null, "Disk full"))
        assertEquals(listOf("Fehler: Zugriff verweigert", "Fehler: Disk full"), messages)
    }

    @Test
    fun failedSaveIsShownUntilRetrySucceeds() = runBlocking<Unit> {
        val follower = launch(Dispatchers.Default) { NotificationCenter.followSaves() }
        delay(200)
        // A file where the folder should be makes writing impossible, for any user
        val folder = File(dir, "folder").apply { writeText("") }
        val note = File(folder, "note.md")
        DocumentSaver.schedule(note.path, "text")
        assertFalse(DocumentSaver.flush(note.path))
        assertFalse(DocumentSaver.flush(note.path))
        delay(200)
        val shown = NotificationCenter.notifications.value.single()
        assertEquals(NotificationLevel.ERROR, shown.level)
        assertTrue("note.md" in shown.message)

        folder.delete()
        folder.mkdirs()
        shown.action!!.onClick()
        delay(500)
        assertEquals("text", note.readText())
        assertEquals(emptyList(), messages)
        follower.cancel()
    }

    @Test
    fun fileRemovedByAnotherProgramIsReported() = runBlocking<Unit>(Dispatchers.Main) {
        val note = File(dir, "note.md").apply { writeText("") }
        val viewModel = editor()
        viewModel.openFile(node(note))
        delay(300)
        note.delete()
        viewModel.loadFileTree()
        delay(300)
        assertTrue(viewModel.openTabs.value.isEmpty())
        assertTrue("note.md" in messages.single())
    }

    @Test
    fun renamingOrDeletingInTheAppIsNotReportedAsMissing() = runBlocking<Unit>(Dispatchers.Main) {
        val folder = File(dir, "folder").apply { mkdirs() }
        val inTab = File(folder, "tab.md").apply { writeText("") }
        val inWindow = File(folder, "window.md").apply { writeText("") }
        val viewModel = editor()
        viewModel.openFile(node(inTab))
        viewModel.openAsWindow(node(inWindow))
        viewModel.renameFile(node(folder), "renamed")
        delay(500)
        assertTrue(File(dir, "renamed/tab.md").exists())
        assertTrue(viewModel.openTabs.value.isEmpty() && viewModel.poppedOutTabs.value.isEmpty())

        val renamed = File(dir, "renamed")
        viewModel.openFile(node(File(renamed, "tab.md")))
        viewModel.deleteFile(node(renamed))
        delay(500)
        assertFalse(renamed.exists())
        assertEquals(emptyList(), messages)
    }

    /** Runs [change] on disk while a refresh of the file tree is about to check which open files still exist. */
    private suspend fun duringRefresh(viewModel: ProjectEditorViewModel, changedFile: File, change: () -> Unit) {
        // Blocking the UI thread is intended: it keeps the refresh, and then the change, from continuing too early
        viewModel.loadFileTree()
        Thread.sleep(300)
        change()
        val deadline = System.nanoTime() + 5_000_000_000
        while (!changedFile.exists() && System.nanoTime() < deadline) Thread.sleep(10)
        assertTrue(changedFile.exists())
        delay(500)
    }

    @Test
    fun refreshDuringARenameDoesNotReportMissingFiles() = runBlocking<Unit>(Dispatchers.Main) {
        val note = File(dir, "note.md").apply { writeText("") }
        val viewModel = editor()
        viewModel.openFile(node(note))
        delay(300)
        duringRefresh(viewModel, File(dir, "renamed.md")) { viewModel.renameFile(node(note), "renamed.md") }
        assertEquals(emptyList(), messages)
    }

    @Test
    fun refreshDuringAMoveKeepsTheFileOpen() = runBlocking<Unit>(Dispatchers.Main) {
        val note = File(dir, "note.md").apply { writeText("") }
        val folder = File(dir, "folder").apply { mkdirs() }
        val moved = File(folder, "note.md")
        val viewModel = editor()
        viewModel.openFile(node(note))
        delay(300)
        duringRefresh(viewModel, moved) { viewModel.moveInternalFile(note.path, folder.path) }
        assertEquals(listOf(moved.path), viewModel.openTabs.value.map { it.filePath })
        assertEquals(emptyList(), messages)
    }

    @Test
    fun failedImportIsReported() = runBlocking<Unit>(Dispatchers.Main) {
        val outside = Files.createTempDirectory("dmm_import").toFile()
        val sources = listOf("a.md", "b.md").map { File(outside, it).apply { writeText("x") } }
        val target = File(dir, "target").apply { writeText("a file, not a folder") }
        editor().importExternalFiles(sources, target.path)
        delay(500)
        assertEquals(listOf("Import fehlgeschlagen: 'a.md', 'b.md'"), messages)
        outside.deleteRecursively()
    }

    private fun withScene(isDialogOpen: Boolean, test: suspend (ImageComposeScene) -> Unit) =
        runBlocking<Unit>(Dispatchers.Main) {
            val scene = ImageComposeScene(900, 600, coroutineContext = coroutineContext) {
                GrimoireTheme {
                    Box(Modifier.fillMaxSize()) {
                        NotificationHost()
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
                frames(scene, 20)
                test(scene)
            } finally {
                scene.close()
            }
        }

    private suspend fun frames(scene: ImageComposeScene, count: Int) = repeat(count) {
        scene.render(System.nanoTime())
        delay(16)
    }

    private fun saveScreenshot(scene: ImageComposeScene, name: String) {
        val folder = System.getenv("DMM_SCREENSHOTS") ?: return
        File(folder, name).writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private suspend fun click(scene: ImageComposeScene, position: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, position)
        scene.sendPointerEvent(PointerEventType.Press, position)
        delay(30)
        scene.sendPointerEvent(PointerEventType.Release, position)
        frames(scene, 5)
    }

    @Test
    fun successDisappearsAndErrorStays() = withScene(isDialogOpen = false) { scene ->
        NotificationCenter.error("error")
        NotificationCenter.success("success")
        frames(scene, 20)
        assertEquals(listOf("error", "success"), messages)
        delay(NotificationLevel.SUCCESS.displayMs!!)
        frames(scene, 5)
        assertEquals(listOf("error"), messages)
    }

    @Test
    fun hoveringKeepsANotificationOpen() = withScene(isDialogOpen = false) { scene ->
        NotificationCenter.success("success")
        frames(scene, 20)
        scene.sendPointerEvent(PointerEventType.Move, Offset(700f, 560f))
        frames(scene, 5)
        delay(NotificationLevel.SUCCESS.displayMs!! + 500)
        frames(scene, 5)
        assertEquals(listOf("success"), messages)
        scene.sendPointerEvent(PointerEventType.Move, Offset(10f, 10f))
        frames(scene, 5)
        delay(NotificationLevel.SUCCESS.displayMs + 200)
        frames(scene, 5)
        assertEquals(emptyList(), messages)
    }

    @Test
    fun notificationIsUsableAboveADialog() = withScene(isDialogOpen = true) { scene ->
        NotificationCenter.info("Link kopiert: [Goblin](Monsters/goblin.md)")
        NotificationCenter.success("'Goblin' in die globalen Entities kopiert.")
        NotificationCenter.warning("Geschlossen, weil nicht mehr vorhanden: 'kapitel_3.md'")
        var retries = 0
        NotificationCenter.show(
            NotificationLevel.ERROR,
            "'main.md' konnte nicht gespeichert werden: Kein Speicherplatz verfügbar",
            action = NotificationAction("Erneut versuchen") { retries++ }
        )
        frames(scene, 20)
        saveScreenshot(scene, "notifications.png")
        // The button is in the bottom left corner of the last card
        click(scene, Offset(600f, 557f))
        assertEquals(1, retries)
        assertEquals(3, messages.size)
    }
}
