package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfFieldKind
import de.luca.dungeon_master_manager.data.PdfForm
import de.luca.dungeon_master_manager.data.PdfLayout
import de.luca.dungeon_master_manager.data.PdfOption
import de.luca.dungeon_master_manager.ui.pdf.accept
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSDictionary
import org.apache.pdfbox.cos.COSName
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.*

class PdfFormTest {
    private lateinit var dir: File
    private lateinit var sheet: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_pdf_test").toFile()
        sheet = File(dir, "sheet.pdf").also(TestPdf::writeSheet)
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun layoutOf(file: File): PdfLayout = PdfForm.open(file).use { it.layout() }
    private fun valuesOf(file: File) = layoutOf(file).fields.mapValues { it.value.value }
    private fun field(name: String): PdfField = layoutOf(sheet).fields.getValue(name)

    @Test
    fun fieldsAreDescribedForEditing() {
        val layout = layoutOf(sheet)
        assertNull(layout.viewOnlyReason)
        assertEquals(PdfFieldKind.TEXT, layout.fields.getValue("HP").kind)
        assertEquals(10f, layout.fields.getValue("HP").fontSize)
        assertTrue(layout.fields.getValue("HP").isEditable)
        assertTrue(layout.fields.getValue("Notes").isMultiline)
        assertEquals(PdfFieldKind.TOGGLE, layout.fields.getValue("Proficient").kind)
        assertEquals(listOf(PdfOption("1", "Mittel"), PdfOption("2", "Groß")), layout.fields.getValue("Size").options)
    }

    @Test
    fun calculatedFieldsAreMarkedAndLocked() {
        val modifier = field("StrMod")
        assertTrue(modifier.isCalculated)
        assertFalse(modifier.isEditable)
        assertFalse(field("Str").isCalculated)
    }

    @Test
    fun widgetsAreFoundWhereTheyAreDisplayed() {
        val (first, rotated) = layoutOf(sheet).pages
        val hp = first.widgets.first { it.fieldName == "HP" }
        assertEquals(50f / 595f, hp.left, 0.001f)
        assertEquals((842f - 720f) / 842f, hp.top, 0.001f)
        assertEquals((842f - 700f) / 842f, hp.bottom, 0.001f)

        // Turned clockwise, the bottom left corner of the sheet is shown at the top left
        assertTrue(rotated.widthPt > rotated.heightPt)
        val corner = rotated.widgets.single()
        assertEquals(listOf(0f, 0f, 0.1f, 0.1f), listOf(corner.left, corner.top, corner.right, corner.bottom).map { Math.round(it * 100) / 100f })
    }

    @Test
    fun updateChangesOnlyTheGivenFields() {
        val before = valuesOf(sheet)
        PdfForm.update(sheet, mapOf("HP" to "7", "Notes" to "Größe\nZeile zwei", "Proficient" to "Yes", "Size" to "2"))
        assertEquals(before + mapOf("HP" to "7", "Notes" to "Größe\nZeile zwei", "Proficient" to "Yes", "Size" to "2"), valuesOf(sheet))
    }

    @Test
    fun scriptsForOtherPdfProgramsSurviveSaving() {
        PdfForm.update(sheet, mapOf("Str" to "20"))
        Loader.loadPDF(sheet).use { document ->
            val scripts = document.documentCatalog.acroForm.getField("StrMod").cosObject.getDictionaryObject(COSName.AA) as COSDictionary
            assertEquals(TestPdf.STRENGTH_SCRIPT, (scripts.getDictionaryObject(COSName.C) as COSDictionary).getString(COSName.JS))
        }
    }

    @Test
    fun savingManyTimesDoesNotGrowTheFile() {
        PdfForm.update(sheet, mapOf("HP" to "1"))
        val size = sheet.length()
        repeat(20) { PdfForm.update(sheet, mapOf("HP" to "${it % 10}")) }
        assertTrue(sheet.length() < size + 500, "grew from $size to ${sheet.length()}")
    }

    @Test
    fun checkBoxShowsItsTickWithoutTheSymbolFont() {
        // A point inside the stroke of the tick. The placeholder box of a font without the symbol is empty there.
        fun isTickDrawn(): Boolean = PdfForm.open(sheet).use { form ->
            val area = TestPdf.PROFICIENT_AREA
            val color = form.render(0, 4f).getRGB(((area.lowerLeftX + 8) * 4).toInt(), ((842 - area.lowerLeftY - 5) * 4).toInt())
            color and 0xFF < 100
        }
        assertFalse(isTickDrawn())
        PdfForm.update(sheet, mapOf("Proficient" to "Yes"))
        assertTrue(isTickDrawn())
        assertEquals("Off", layoutOf(sheet).pages[0].widgets.first { it.fieldName == "Proficient" }.clickValue)
    }

    @Test
    fun inputIsLimitedToWhatTheFieldCanHold() {
        val notes = field("Notes")
        assertEquals("Größe – 5 €\nneu", notes.accept("Größe – 5 €\r\nneu").text)
        assertNull(notes.accept("Größe – 5 €").problem)

        val withArrow = notes.accept("a → b 🐉")
        assertEquals("a  b ", withArrow.text)
        assertNotNull(withArrow.problem)

        assertEquals("ab", field("HP").accept("a\nb").text)
        assertEquals("Liufre d", field("Name").accept("Liufre der Mönch").text)
    }

    @Test
    fun everythingInputAcceptsCanBeSaved() {
        for (name in listOf("HP", "Notes")) {
            val text = field(name).supportedChars.joinToString("")
            PdfForm.update(sheet, mapOf(name to text))
            assertEquals(text, valuesOf(sheet)[name])
        }
    }

    @Test
    fun unsuitableFilesAreViewOnly() {
        val plain = File(dir, "plain.pdf").also(TestPdf::writeWithoutForm)
        assertNotNull(layoutOf(plain).viewOnlyReason)

        TestPdf.protect(sheet, userPassword = "")
        val before = sheet.readBytes()
        assertNotNull(layoutOf(sheet).viewOnlyReason)
        assertTrue(layoutOf(sheet).fields.values.none { it.isEditable })
        assertFailsWith<IOException> { PdfForm.update(sheet, mapOf("HP" to "1")) }
        assertContentEquals(before, sheet.readBytes())

        TestPdf.writeSheet(sheet)
        TestPdf.protect(sheet, userPassword = "secret")
        assertTrue("password" in assertFailsWith<IOException> { PdfForm.open(sheet) }.message!!)
    }

    // --- Autosave ---

    @Test
    fun quickEditsOfSeveralFieldsAreAllSaved() = runBlocking<Unit> {
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("HP" to "9"))
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("Str" to "18"))
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("HP" to "8"))
        val shown = DocumentSaver.openPdf(sheet.path).use { it.layout().fields }
        assertEquals("8" to "18", shown.getValue("HP").value to shown.getValue("Str").value)
        delay(1500)
        assertEquals("8" to "18", valuesOf(sheet).let { it["HP"] to it["Str"] })
    }

    @Test
    fun changesFromAnotherProgramAreKept() = runBlocking<Unit> {
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("HP" to "8"))
        PdfForm.update(sheet, mapOf("Str" to "20", "StrMod" to "5"))
        assertTrue(DocumentSaver.flush(sheet.path))
        val values = valuesOf(sheet)
        assertEquals(listOf("8", "20", "5"), listOf(values["HP"], values["Str"], values["StrMod"]))
    }

    @Test
    fun movedPdfKeepsPendingEditAndDeletedPdfStaysDeleted() = runBlocking<Unit> {
        val moved = File(dir, "moved.pdf")
        DocumentSaver.schedulePdfFields(sheet.path, mapOf("HP" to "8"))
        DocumentSaver.relocate(sheet.path, moved.path) { assertTrue(sheet.renameTo(moved)) }
        assertEquals("8", valuesOf(moved)["HP"])

        DocumentSaver.schedulePdfFields(moved.path, mapOf("HP" to "7"))
        DocumentSaver.replaceOnDisk(moved.path) { moved.delete() }
        delay(1000)
        assertFalse(moved.exists())
        assertFalse(sheet.exists())
    }
}
