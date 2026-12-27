package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.FileNode
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.NotificationLevel
import de.luca.dungeon_master_manager.data.ProjectConfig
import de.luca.dungeon_master_manager.data.ProjectInfo
import de.luca.dungeon_master_manager.viewmodel.ProjectEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** Autosave must never lose an edit or write it into the wrong file. */
class ProjectEditorViewModelTest {
    private lateinit var dir: File
    private lateinit var viewModel: ProjectEditorViewModel

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_editor_test").toFile()
        viewModel = ProjectEditorViewModel(ProjectInfo(ProjectConfig(name = "test"), dir.absolutePath))
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun file(name: String, content: String) =
        File(dir, name).apply { parentFile.mkdirs(); writeText(content) }

    private fun node(file: File, isDirectory: Boolean = false) =
        FileNode(name = file.name, path = file.absolutePath, isDirectory = isDirectory)

    private suspend fun onUi(block: suspend () -> Unit) = withContext(Dispatchers.Main) { block() }

    private suspend fun open(file: File) {
        onUi { viewModel.openFile(node(file)) }
        withTimeout(5000) { viewModel.activeDocument.first { it.path == file.absolutePath && !it.isLoading } }
    }

    private suspend fun waitUntil(timeoutMs: Long = 4_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (!condition() && System.nanoTime() < deadline) delay(20)
        assertTrue(condition())
    }

    private suspend fun waitForAutosave(file: File, expected: String) = waitUntil { file.exists() && file.readText() == expected }

    @Test
    fun editSurvivesSwitchingToAndEditingAnotherTab() = runBlocking<Unit> {
        val a = file("a.md", "A0")
        val b = file("b.md", "B0")
        open(a)
        onUi { viewModel.updateFileContent(a.absolutePath, "A1") }
        open(b)
        onUi { viewModel.updateFileContent(b.absolutePath, "B1") }
        waitForAutosave(a, "A1")
        waitForAutosave(b, "B1")
        assertEquals("A1", a.readText())
        assertEquals("B1", b.readText())
    }

    @Test
    fun slowLoadOfAnotherTabDoesNotReplaceTheActiveContent() = runBlocking<Unit> {
        val big = file("big.md", "A".repeat(12_000_000))
        val small = file("small.md", "B0")
        onUi {
            viewModel.openFile(node(big))
            viewModel.openFile(node(small))
        }
        waitUntil { viewModel.activeDocument.value.path == small.absolutePath && !viewModel.activeDocument.value.isLoading }
        delay(200)
        val document = viewModel.activeDocument.value
        assertEquals(small.absolutePath, document.path)
        assertEquals("B0", document.content)
    }

    @Test
    fun lateEditFromPreviousTabGoesToItsOwnFile() = runBlocking<Unit> {
        val a = file("a.md", "A0")
        val b = file("b.md", "B0")
        open(a)
        open(b)
        onUi { viewModel.updateFileContent(a.absolutePath, "A1") }
        waitForAutosave(a, "A1")
        assertEquals("A1", a.readText())
        assertEquals("B0", b.readText())
        assertEquals("B0", viewModel.activeDocument.value.content)
    }

    @Test
    fun deletedFileStaysDeletedWithAnEditPending() = runBlocking<Unit> {
        val a = file("folder/a.md", "A0")
        open(a)
        onUi {
            viewModel.updateFileContent(a.absolutePath, "A1")
            viewModel.deleteFile(node(a.parentFile, isDirectory = true))
        }
        waitUntil { !a.parentFile.exists() && viewModel.openTabs.value.isEmpty() }
        assertFalse(a.parentFile.exists())
        assertTrue(viewModel.openTabs.value.isEmpty())
    }

    @Test
    fun renamedFileKeepsThePendingEdit() = runBlocking<Unit> {
        val a = file("a.md", "A0")
        open(a)
        onUi {
            viewModel.updateFileContent(a.absolutePath, "A1")
            viewModel.renameFile(node(a), "renamed.md")
        }
        val renamed = File(dir, "renamed.md")
        waitForAutosave(renamed, "A1")
        assertFalse(a.exists())
        assertEquals("A1", renamed.readText())
    }

    @Test
    fun renameDoesNotReplaceAnExistingFile() = runBlocking<Unit> {
        val a = file("a.md", "A0")
        val b = file("b.md", "B0")
        onUi { viewModel.renameFile(node(a), "b.md") }
        waitUntil { NotificationCenter.notifications.value.any { it.level == NotificationLevel.ERROR && "b.md" in it.message } }
        assertEquals("A0", a.readText())
        assertEquals("B0", b.readText())
    }

    @Test
    fun movedFileKeepsThePendingEditAndStaysOpen() = runBlocking<Unit> {
        val a = file("a.md", "A0")
        val target = File(dir, "sub").apply { mkdirs() }
        val moved = File(target, "a.md")
        open(a)
        onUi {
            viewModel.updateFileContent(a.absolutePath, "A1")
            viewModel.moveInternalFile(a.absolutePath, target.absolutePath)
        }
        waitForAutosave(moved, "A1")
        assertFalse(a.exists())
        assertEquals("A1", moved.readText())
        assertEquals(moved.absolutePath, viewModel.activeDocument.value.path)

        onUi { viewModel.updateFileContent(moved.absolutePath, "A2") }
        waitForAutosave(moved, "A2")
        assertEquals("A2", moved.readText())
        assertFalse(a.exists())
    }

    @Test
    fun unreadableFileIsNotEditable() = runBlocking<Unit> {
        // A folder named like a note cannot be read as text, on any OS and for any user
        val broken = File(dir, "broken.md").apply { mkdirs() }
        open(broken)
        val document = viewModel.activeDocument.value
        assertNotNull(document.loadError)
        assertNull(document.content)

        onUi { viewModel.updateFileContent(broken.absolutePath, "overwritten") }
        assertNull(viewModel.activeDocument.value.content)
        assertTrue(DocumentSaver.flush(broken.absolutePath), "nothing may be scheduled")
    }

    @Test
    fun explicitSaveWritesWithoutDelay() = runBlocking<Unit> {
        val a = file("a.md", "A0")
        open(a)
        onUi {
            viewModel.updateFileContent(a.absolutePath, "A1")
            viewModel.saveActiveFileImmediately()
        }
        waitForAutosave(a, "A1")
        assertEquals("A1", a.readText())
    }
}
