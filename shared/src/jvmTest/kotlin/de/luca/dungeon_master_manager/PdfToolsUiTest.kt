package de.luca.dungeon_master_manager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.FileSearchOverlay
import de.luca.dungeon_master_manager.ui.InitiativeScreen
import de.luca.dungeon_master_manager.ui.pdf.PdfViewer
import de.luca.dungeon_master_manager.ui.pdf.SheetBar
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class PdfToolsUiTest {
    private lateinit var dir: File
    private val sheet get() = File(dir, "sheet.pdf")

    @BeforeTest
    fun setUp() {
        I18n.use("de")
        dir = Files.createTempDirectory("dmm_pdf_tools").toFile()
    }

    @AfterTest
    fun tearDown() {
        I18n.use(null)
        dir.deleteRecursively()
    }

    private fun values(file: File = sheet) = PdfForm.open(file).use { it.currentValues() }

    private fun writeCharacter(file: File, hp: String = "", initiative: String = "+4") = TestPdf.writeScripted(
        file,
        mapOf(
            "Rüstungsklasse" to "18", "Initiative" to initiative, "TrefferpunkteMaximum" to "23",
            "AktTrefferpunkte" to hp, "TempTrefferpunkte" to "", "ZauberplätzeGesamt1" to "3", "ZauberplätzeVerbraucht1" to "1"
        ),
        scripts = emptyMap(), order = emptyList()
    )

    @Test
    fun hitPointsAndSpellSlotsAreChangedInTheSheet() {
        writeCharacter(sheet)
        UiDriver.run(700, 200, { SheetBar(sheet) }) {
            waitForText("TP 23/23")
            click("−")
            click("1") // the empty amount field shows what it stands for
            type("7")
            press(Key.Enter)
            waitForText("TP 15/23")
            click("Zauberplatz Grad 1 verbrauchen")
            assertEquals(1, labels.count { it == "Zauberplatz Grad 1 verbrauchen" })
            assertTrue(runBlocking { DocumentSaver.flush(sheet.path) })
            assertEquals("15" to "2", values().let { it["AktTrefferpunkte"] to it["ZauberplätzeVerbraucht1"] })

            // Edits made elsewhere show up on their own
            PdfForm.update(sheet, mapOf("AktTrefferpunkte" to "4"))
            waitForText("TP 4/23")
        }
    }

    @Test
    fun quickButtonsAreHiddenForOtherPdfs() {
        TestPdf.writeSheet(sheet)
        UiDriver.run(700, 200, { SheetBar(sheet) }) {
            frames(60)
            assertTrue(labels.isEmpty())
        }
    }

    @Test
    fun savedVersionCanBeRestored() {
        TestPdf.writeSheet(sheet)
        UiDriver.run(900, 700, { PdfViewer(sheet.path, "sheet.pdf") }) {
            waitForText("Ganze Seite")
            click("Mehr ▾")
            click("Versionen…")
            click("Name, z. B. Vor Stufe 4")
            type("Vorher")
            click("Stand sichern")
            waitForText("Vorher")
            PdfForm.update(sheet, mapOf("HP" to "3"))
            click("Vergleichen")
            waitForText("HP: 3 → 10")
            click("Wiederherstellen")
            waitFor("restoring") { values()["HP"] == "10" }
        }
        assertEquals(listOf("Vor Wiederherstellung", "Vorher"), PdfHistory.versionsOf(sheet).map { it.label })
        assertEquals("3", values(PdfHistory.versionsOf(sheet).first().file)["HP"])
    }

    @Test
    fun downloadedCopyIsComparedAndTakenOver() {
        TestPdf.writeSheet(sheet)
        val downloads = File(System.getProperty("user.home"), "Downloads").also { it.mkdirs() }
        val copy = sheet.copyTo(File(downloads, "sheet (1).pdf"), overwrite = true)
        try {
            PdfForm.update(copy, mapOf("Str" to "20"))
            copy.setLastModified(sheet.lastModified() + 60_000)
            UiDriver.run(900, 700, { PdfViewer(sheet.path, "sheet.pdf") }) {
                waitForText("Ganze Seite")
                click("Mehr ▾")
                click("Bearbeitete Kopie übernehmen…")
                waitForText("Str: 17 → 20")
                assertEquals("17", values()["Str"])
                click("Übernehmen")
                waitFor("taking over") { values()["Str"] == "20" }
            }
            assertEquals("Vor Übernahme einer Kopie", PdfHistory.versionsOf(sheet).single().label)
        } finally {
            copy.delete()
        }
    }

    @Test
    fun searchHitOpensThePdfAtItsPage() {
        TestPdf.writeSheet(sheet)
        var target by mutableStateOf<PdfTarget?>(null)
        UiDriver.run(900, 700, { PdfViewer(sheet.path, "sheet.pdf", target = target, onTargetShown = { target = null }) }) {
            waitForText("Ganze Seite")
            target = PdfTarget("/another.pdf", 1, null)
            frames(30)
            assertNotNull(target)
            target = PdfTarget(sheet.path, 1, "Rotated")
            waitFor("showing the target") { target == null }
        }
    }

    @Test
    fun searchFindsTextInsidePdfs() = runBlocking<Unit> {
        val project = ProjectRepository().createProject("pdf-search-${System.nanoTime()}")
        try {
            val file = File(project.path, "PDFs/held.pdf").also { it.parentFile.mkdirs() }
            TestPdf.writeSheet(file)
            PdfForm.update(file, mapOf("Notes" to "Amulett von Tante Gerda"))
            DatabaseHelper.getProjectDatabase(project.path).entityQueries.insertEntity("1", "Liufre", "PC", null, null, null, "PDFs/held.pdf")
            val service = UniversalSearchService(project.path)
            val before = PdfTextIndex.revision.value
            service.search("Amulett")
            val deadline = System.nanoTime() + 10_000_000_000
            while (PdfTextIndex.revision.value == before && System.nanoTime() < deadline) Thread.sleep(20)

            val hit = service.search("amulett").first { it.type == SearchItemType.PDF_TEXT }
            assertEquals(PdfTarget(file.absolutePath, 0, "Notes"), hit.pdfTarget)
            assertTrue("Liufre" in hit.subtitle)
            assertEquals(listOf(hit.id), service.search("pdf: Tante Gerda").map { it.id })
            assertTrue(service.search("e: Amulett").none { it.type == SearchItemType.PDF_TEXT })
        } finally {
            ProjectRepository().deleteProject(project)
        }
    }

    @Test
    fun enterOpensAPdfMatchThatArrivesAfterTheFirstResults() {
        val project = runBlocking { ProjectRepository().createProject("late-${System.nanoTime()}") }
        try {
            val file = File(project.path, "held.pdf").also(TestPdf::writeSheet)
            var opened: PdfTarget? = null
            var created: String? = null
            UiDriver.run(1100, 640, {
                FileSearchOverlay(
                    searchService = remember { UniversalSearchService(project.path) },
                    openTabPaths = emptyList(),
                    onClose = {}, onOpenFile = {}, onOpenHeading = { _, _ -> }, onOpenEntity = {},
                    onCreateNewNote = { created = it }, onPopOutFile = {}, onExecuteCommand = {},
                    onInsertLinkToActiveEditor = { _, _, _ -> }, onOpenPdf = { opened = it }
                )
            }) {
                type("Amulett")
                waitForText("Notiz 'Amulett.md' erstellen")
                frames(60)
                // The text gets into the index only now
                PdfForm.update(file, mapOf("Notes" to "Amulett von Tante Gerda"))
                PdfTextIndex.prepare(file)
                waitForText("Tante Gerda")
                press(Key.Enter)
            }
            assertNull(created)
            assertEquals("Notes", opened?.fieldName)
        } finally {
            runBlocking { ProjectRepository().deleteProject(project) }
        }
    }

    @Test
    fun fightUsesTheCharacterSheetAndSurvivesClosing() {
        val project = runBlocking { ProjectRepository().createProject("fight-${System.nanoTime()}") }
        try {
            val file = File(project.path, "PDFs/held.pdf").also { it.parentFile.mkdirs() }
            writeCharacter(file, hp = "20")
            DatabaseHelper.getProjectDatabase(project.path).entityQueries.insertEntity("1", "Liufre", "PC", null, null, null, "PDFs/held.pdf")
            var openedEntity = ""
            UiDriver.run(700, 640, { InitiativeScreen(project.path) { openedEntity = it } }) {
                click("+ Charakter")
                click("Liufre")
                waitForText("TP 20/23")
                assertTrue(isShown("RK 18"))
                click("Ini")
                type("25")
                press(Key.Enter)

                click("+ Gegner")
                click("Name")
                type("Goblin")
                click("Anzahl")
                type("2")
                click("TP")
                type("7")
                press(Key.Enter)
                waitForText("Goblin 2")
                click("Gegner würfeln")
                assertFalse(isShown("Würfeln"))

                click("Kampf starten")
                repeat(3) { click("Nächster Zug") }
                assertTrue(isShown("Runde 2"))

                click("Liufre")
                assertEquals("Liufre", openedEntity)
                click("−") // Liufre is first with 25
                waitForText("TP 19/23")
                assertTrue(runBlocking { DocumentSaver.flush(file.path) })
                assertEquals("19", values(file)["AktTrefferpunkte"])
            }
            UiDriver.run(700, 640, { InitiativeScreen(project.path) {} }) {
                waitForText("Goblin 2")
                assertTrue(isShown("Runde 2"))
                click("Kampf beenden")
                assertTrue(isShown("Goblin 2"))
                click("Gegner entfernen?")
                assertFalse(isShown("Goblin"))
                assertTrue(isShown("Liufre"))
            }
        } finally {
            runBlocking {
                DocumentSaver.flushAll()
                ProjectRepository().deleteProject(project)
            }
        }
    }
}
