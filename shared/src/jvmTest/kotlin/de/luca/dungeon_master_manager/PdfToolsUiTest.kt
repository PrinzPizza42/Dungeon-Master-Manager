package de.luca.dungeon_master_manager

import androidx.compose.ui.input.key.Key
import de.luca.dungeon_master_manager.data.*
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
        dir = Files.createTempDirectory("dmm_pdf_tools").toFile()
    }

    @AfterTest
    fun tearDown() {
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
}
