package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.writeTextAtomically
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlin.test.*

class DocumentSaverTest {
    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_saver_test").toFile()
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun file(name: String, content: String = "original") = File(dir, name).apply { writeText(content) }

    @Test
    fun scheduledEditsToDifferentFilesAreAllSaved() = runBlocking<Unit> {
        val a = file("a.md")
        val b = file("b.md")
        DocumentSaver.schedule(a.path, "A")
        DocumentSaver.schedule(b.path, "B")
        val deadline = System.nanoTime() + 3_000_000_000
        while ((a.readText() != "A" || b.readText() != "B") && System.nanoTime() < deadline) delay(20)
        assertEquals("A", a.readText())
        assertEquals("B", b.readText())
    }

    @Test
    fun rapidEditsAlwaysEndWithTheLatestContent() = runBlocking<Unit> {
        val base = "x".repeat(4_000)
        repeat(20) { run ->
            val f = file("n$run.md")
            for (i in 1..12) {
                DocumentSaver.schedule(f.path, base + "y".repeat(i))
                if (i % 4 == 0) DocumentSaver.flush(f.path)
            }
            DocumentSaver.flushAll()
            assertEquals(base.length + 12, f.readText().length)
        }
    }

    @Test
    fun readReturnsTheUnsavedEdit() = runBlocking<Unit> {
        val f = file("a.md")
        DocumentSaver.schedule(f.path, "unsaved")
        assertEquals("unsaved", DocumentSaver.read(f.path))
    }

    @Test
    fun replaceOnDiskDropsPendingEdits() = runBlocking<Unit> {
        val folder = File(dir, "folder").apply { mkdirs() }
        val f = File(folder, "a.md").apply { writeText("original") }
        DocumentSaver.schedule(f.path, "edit")
        DocumentSaver.replaceOnDisk(folder.path) { folder.deleteRecursively() }
        folder.mkdirs()
        delay(1000)
        assertFalse(f.exists())
    }

    @Test
    fun relocateCarriesPendingEditsToTheNewPath() = runBlocking<Unit> {
        val old = file("old.md")
        val new = File(dir, "new.md")
        DocumentSaver.schedule(old.path, "before move")
        DocumentSaver.relocate(old.path, new.path) {
            assertTrue(old.renameTo(new))
            // The user keeps typing while the move is running
            DocumentSaver.schedule(old.path, "during move")
        }
        DocumentSaver.flushAll()
        assertFalse(old.exists())
        assertEquals("during move", new.readText())
    }

    @Test
    fun failedSaveKeepsTheEditAndTheOriginalFile() = runBlocking<Unit> {
        val f = file("a.md")
        assertTrue(f.setWritable(false))
        DocumentSaver.schedule(f.path, "edit")
        assertFalse(DocumentSaver.flush(f.path))
        assertEquals("original", f.readText())
        assertEquals("edit", DocumentSaver.read(f.path))

        f.setWritable(true)
        assertTrue(DocumentSaver.flush(f.path))
        assertEquals("edit", f.readText())
    }

    @Test
    fun atomicWriteKeepsSymlinksAndPermissionsAndLeavesNoTempFiles() {
        if (!Files.getFileStore(dir.toPath()).supportsFileAttributeView("posix")) return
        val target = file("target.md")
        val permissions = PosixFilePermissions.fromString("rw-rw----")
        Files.setPosixFilePermissions(target.toPath(), permissions)
        val link = File(dir, "link.md")
        Files.createSymbolicLink(link.toPath(), target.toPath())

        link.writeTextAtomically("new")

        assertTrue(Files.isSymbolicLink(link.toPath()))
        assertEquals("new", target.readText())
        assertEquals(permissions, Files.getPosixFilePermissions(target.toPath()))
        assertEquals(setOf("target.md", "link.md"), dir.list()!!.toSet())
    }

    @Test
    fun pendingEditIsWrittenWhenTheAppExits() {
        val f = file("a.md")
        val process = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path,
            "-cp", System.getProperty("java.class.path"),
            "de.luca.dungeon_master_manager.ExitWithPendingEditKt", f.path
        ).inheritIO().start()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS))
        assertEquals("typed right before closing", f.readText())
    }
}
