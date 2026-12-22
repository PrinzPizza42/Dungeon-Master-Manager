package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.PdfForm
import de.luca.dungeon_master_manager.data.PdfTextIndex
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class PdfTextIndexTest {
    private val dir: File = Files.createTempDirectory("dmm_pdf_text").toFile()

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun find(file: File, query: String) = run {
        val deadline = System.nanoTime() + 10_000_000_000
        val before = PdfTextIndex.revision.value
        PdfTextIndex.find(file, query, limit = 5)
        while (PdfTextIndex.revision.value == before && System.nanoTime() < deadline) Thread.sleep(20)
        PdfTextIndex.find(file, query, limit = 5)
    }

    @Test
    fun enteredTextIsFoundWithItsField() {
        val sheet = File(dir, "sheet.pdf").also(TestPdf::writeSheet)
        PdfForm.update(sheet, mapOf("Notes" to "Kurzschwert\nAmulett von Tante Gerda"))
        val match = find(sheet, "amulett").single()
        assertEquals("Notes" to 0, match.fieldName to match.pageIndex)
        assertEquals("Kurzschwert Amulett von Tante Gerda", match.snippet)
        assertEquals("Amulett", match.matchedIndices.map { match.snippet[it] }.joinToString(""))
    }

    @Test
    fun printedTextIsFoundWithItsPage() {
        val book = File(dir, "book.pdf")
        TestPdf.writePages(book, "Einleitung", "${"Wort ".repeat(30)}Der Drache schläft im Turm ${"Wort ".repeat(30)}")
        val match = find(book, "drache schläft").single()
        assertEquals(1, match.pageIndex)
        assertNull(match.fieldName)
        assertTrue(match.snippet.startsWith("…") && match.snippet.endsWith("…") && match.snippet.length < 110)
        assertEquals("Drache schläft", match.matchedIndices.map { match.snippet[it] }.joinToString(""))
    }

    @Test
    fun changedFilesAreReadAgainAndDamagedOnesIgnored() {
        val book = File(dir, "book.pdf")
        TestPdf.writePages(book, "Alter Text")
        assertEquals(1, find(book, "alter").size)
        TestPdf.writePages(book, "Neuer Text und mehr davon")
        assertEquals(1, find(book, "neuer").size)

        val broken = File(dir, "broken.pdf").apply { writeText("kein PDF") }
        assertTrue(find(broken, "kein").isEmpty())
    }
}
