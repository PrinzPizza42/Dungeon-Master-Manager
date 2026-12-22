package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.test.*

class PdfVersionsTest {
    private lateinit var dir: File
    private lateinit var sheet: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_pdf_versions").toFile()
        sheet = File(dir, "sheet.pdf").also(TestPdf::writeSheet)
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun hpOf(file: File) = PdfForm.open(file).use { it.currentValues()["HP"] }
    private fun edit(hp: String) = runBlocking {
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("HP" to hp))
        assertTrue(DocumentSaver.flush(sheet.path))
    }

    @Test
    fun stateBeforeTheFirstEditOfTheDayIsKeptOnce() {
        edit("9")
        edit("8")
        val version = PdfHistory.versionsOf(sheet).single()
        assertTrue(version.isAutomatic)
        assertEquals("10", hpOf(version.file))
    }

    @Test
    fun onlyTheNewestAutomaticVersionsAreKept() {
        val own = PdfHistory.keep(sheet, "Vor Stufe 4/5")
        assertEquals("Vor Stufe 4_5", own.label)
        val old = (1..7L).map { day ->
            val time = LocalDateTime.now().minusDays(day).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))
            own.file.copyTo(File(own.file.parentFile, "$time (automatisch).pdf"))
        }
        // Moves the named version to another day, so that today has none yet
        assertTrue(own.file.renameTo(File(own.file.parentFile, "2020-01-01 10.00.00 Vor Stufe 4_5.pdf")))
        edit("9")
        val versions = PdfHistory.versionsOf(sheet)
        assertEquals(5, versions.count { it.isAutomatic })
        assertEquals(listOf("Vor Stufe 4_5"), versions.filterNot { it.isAutomatic }.map { it.label })
        assertTrue(old.first().exists() && !old.last().exists())
    }

    @Test
    fun versionsFollowTheFileAndGoWithIt() = runBlocking<Unit> {
        PdfHistory.keep(sheet, "eins")
        PdfHistory.keep(sheet, "zwei")
        val moved = File(dir, "sub/renamed.pdf").also { it.parentFile.mkdirs() }
        DocumentSaver.relocate(sheet.path, moved.path) { assertTrue(sheet.renameTo(moved)) }
        assertEquals(listOf("zwei", "eins"), PdfHistory.versionsOf(moved).map { it.label })
        assertTrue(PdfHistory.versionsOf(sheet).isEmpty())

        DocumentSaver.replaceOnDisk(moved.path) { moved.delete() }
        assertTrue(PdfHistory.versionsOf(moved).isEmpty())
    }

    @Test
    fun replacingAFileSavesPendingEditsFirst() = runBlocking<Unit> {
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("HP" to "7"))
        val kept = DocumentSaver.withSavedFile(sheet.path) { PdfHistory.keep(it, "vorher") }
        assertEquals("7", hpOf(kept.file))
    }

    @Test
    fun comparisonListsWhatACopyChanges() {
        val copy = sheet.copyTo(File(dir, "copy.pdf"))
        PdfForm.update(copy, mapOf("HP" to "3", "Str" to "20"))
        val comparison = comparePdfs(sheet, copy)
        assertEquals(listOf(PdfDifference("HP", "10", "3"), PdfDifference("Str", "17", "20")), comparison.differences)
        assertEquals(1, comparison.calculatedDifferences)
        assertEquals(0, comparison.missingFields)

        val printout = File(dir, "print.pdf").also(TestPdf::writeWithoutForm)
        assertEquals(comparison.totalFields, comparePdfs(sheet, printout).missingFields)
    }

    @Test
    fun newestDownloadedCopyIsFound() {
        val downloads = File(dir, "Downloads").also { it.mkdirs() }
        fun download(name: String, age: Long) = File(downloads, name).apply {
            writeText("x")
            setLastModified(sheet.lastModified() - age)
        }
        download("sheet.pdf", age = 60_000)
        download("other (1).pdf", age = -90_000)
        assertNull(findEditedCopy(sheet, downloads))
        download("sheet (1).pdf", age = -30_000)
        val newest = download("Sheet(2).pdf", age = -60_000)
        assertEquals(newest, findEditedCopy(sheet, downloads))
    }
}
