package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.NotificationLevel
import de.luca.dungeon_master_manager.ui.components.openWithSystem
import de.luca.dungeon_master_manager.ui.components.startOpener
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class OpenWithSystemTest {
    private lateinit var dir: File

    private val problems get() = NotificationCenter.notifications.value.filter { "sheet.pdf" in it.message }

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_open_test").toFile()
        clear()
    }

    @AfterTest
    fun tearDown() {
        clear()
        dir.deleteRecursively()
    }

    private fun clear() = NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }

    /** A stand-in for xdg-open. Null where shell scripts cannot be run. */
    private fun opener(script: String): String? {
        if (!File("/bin/sh").exists()) return null
        return File(dir, "opener").apply { writeText("#!/bin/sh\n$script\n"); setExecutable(true) }.path
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(20)
    }

    @Test
    fun otherProgramsDoNotInheritTheLibraryPath() {
        val result = File(dir, "result")
        val opener = opener("echo \"\$1|\$LD_LIBRARY_PATH\" > '${result.path}.tmp'; mv '${result.path}.tmp' '${result.path}'") ?: return
        val file = File(dir, "sheet.pdf")
        assertTrue(startOpener(opener, file))
        waitUntil { result.exists() }
        assertEquals("${file.absolutePath}|", result.readText().trim())
        assertTrue(problems.isEmpty())
    }

    @Test
    fun failureOfTheOtherProgramIsReported() {
        val opener = opener("exit 4") ?: return
        assertTrue(startOpener(opener, File(dir, "sheet.pdf")))
        waitUntil { problems.isNotEmpty() }
        assertEquals(NotificationLevel.ERROR, problems.single().level)
    }

    @Test
    fun missingOpenerAndMissingFileAreNoticed() {
        assertFalse(startOpener(File(dir, "not-installed").path, File(dir, "sheet.pdf")))
        assertFalse(openWithSystem(File(dir, "sheet.pdf")))
        assertEquals(1, problems.size)
    }
}
