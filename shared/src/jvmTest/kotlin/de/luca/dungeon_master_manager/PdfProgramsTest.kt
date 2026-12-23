package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.PdfProgram
import de.luca.dungeon_master_manager.data.PdfPrograms
import de.luca.dungeon_master_manager.i18n.I18n
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.*

class PdfProgramsTest {
    private val dir: File = Files.createTempDirectory("dmm_programs").toFile()

    @BeforeTest
    fun useGerman() = I18n.use("de")

    @AfterTest
    fun tearDown() {
        I18n.use(null)
        dir.deleteRecursively()
    }

    private fun entry(name: String, vararg lines: String) =
        File(dir, "$name.desktop").apply { writeText("[Desktop Entry]\n${lines.joinToString("\n")}\n\n[Desktop Action x]\nExec=wrong\n") }

    @Test
    fun onlyProgramsForPdfsAreListed() {
        val viewer = entry("viewer", "Name=Viewer", "Name[de]=Betrachter", "Exec=viewer %U", "MimeType=image/png;application/pdf;")
        entry("images", "Name=Images", "Exec=images %f", "MimeType=image/png;")
        entry("hidden", "Name=Hidden", "Exec=x %f", "MimeType=application/pdf;", "Hidden=true")
        entry("terminal", "Name=Terminal", "Exec=x %f", "MimeType=application/pdf;", "Terminal=true")
        assertEquals(listOf(PdfProgram("Betrachter", viewer.path)), PdfPrograms.desktopEntries(listOf(dir, File(dir, "missing"))))
    }

    @Test
    fun fileIsPutWhereTheProgramExpectsIt() {
        val file = File(dir, "Größe 1.pdf")
        val path = entry("path", "Name=A", "Exec=\"/opt/my viewer/run\" --open %f --icon %i").path
        assertEquals(listOf("/opt/my viewer/run", "--open", file.path, "--icon"), PdfPrograms.commandFor(path, file))
        val url = entry("url", "Name=B", "Exec=viewer %U").path
        assertEquals(listOf("viewer", "file://${dir.path}/Gr%C3%B6%C3%9Fe%201.pdf"), PdfPrograms.commandFor(url, file))
        val none = entry("none", "Name=C", "Exec=viewer").path
        assertEquals(listOf("viewer", file.path), PdfPrograms.commandFor(none, file))
    }

    @Test
    fun removedProgramIsReported() {
        assertFailsWith<IOException> { PdfPrograms.commandFor(File(dir, "gone.desktop").path, File(dir, "a.pdf")) }
    }
}
