package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.PdfForm
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class PdfScriptsTest {
    private lateinit var dir: File
    private val sheet get() = File(dir, "sheet.pdf")

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_pdf_scripts").toFile()
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun write(values: Map<String, String>, scripts: Map<String, String>, order: List<String> = values.keys.toList()) =
        TestPdf.writeScripted(sheet, values, scripts, order)

    private fun values() = PdfForm.open(sheet).use { it.currentValues() }

    private fun shownText(name: String): String = Loader.loadPDF(sheet).use { document ->
        val field = document.documentCatalog.acroForm.getField(name) as PDTextField
        val content = field.widgets.first().normalAppearanceStream.cosObject.toTextString()
        Regex("""\((.*)\) Tj""").find(content)!!.groupValues[1]
    }

    /** Runs [script] as the calculation of a field and returns the result. */
    private fun calculate(script: String, input: String = "1"): String {
        write(mapOf("In" to "", "Out" to "old"), mapOf("Out.C" to script))
        PdfForm.update(sheet, mapOf("In" to input))
        return values().getValue("Out")
    }

    @Test
    fun calculationsRunInTheOrderOfTheFormAndUseSharedFunctions() {
        write(
            values = mapOf("Skill" to "", "Mod" to "", "Dex" to "10", "Bonus" to "2"),
            scripts = mapOf(
                "Skill.C" to "event.value = withBonus('Mod');",
                "Mod.C" to "event.value = Math.floor((this.getField(event.target.name.replace('Mod', 'Dex')).value - 10) / 2);"
            ),
            order = listOf("Mod", "Skill")
        )
        PdfForm.update(sheet, mapOf("Dex" to "18"))
        assertEquals(mapOf("Skill" to "6", "Mod" to "4", "Dex" to "18", "Bonus" to "2"), values())
    }

    @Test
    fun formattingChangesOnlyWhatIsShown() {
        write(
            values = mapOf("Mod" to "0", "Weight" to ""),
            scripts = mapOf(
                "Mod.F" to "if (event.value > 0) event.value = '+' + event.value;",
                "Weight.F" to "AFNumber_Format(2, 2, 0, 0, ' lb', false)",
                "Weight.K" to "AFNumber_Keystroke(2, 2, 0, 0, '', true)"
            )
        )
        PdfForm.update(sheet, mapOf("Mod" to "3", "Weight" to "1234,5"))
        assertEquals(mapOf("Mod" to "3", "Weight" to "1234.5"), values())
        assertEquals("+3" to "1.234,50 lb", shownText("Mod") to shownText("Weight"))
    }

    @Test
    fun choosingAValueCanFillInOtherFields() {
        write(mapOf("Style" to "", "Cost" to ""), mapOf("Style.V" to "if (event.value == 'einfach') this.getField('Cost').value = '1 GM';"))
        PdfForm.update(sheet, mapOf("Style" to "einfach"))
        assertEquals("1 GM", values()["Cost"])
    }

    @Test
    fun rejectedInputIsKept() {
        write(mapOf("Weight" to ""), mapOf("Weight.K" to "AFNumber_Keystroke(2, 2, 0, 0, '', true)"))
        PdfForm.update(sheet, mapOf("Weight" to "viel"))
        assertEquals("viel", values()["Weight"])
    }

    @Test
    fun resultsAreTextLikeInOtherPrograms() {
        assertEquals("2.5", calculate("event.value = this.getField('In').value + 1.5;"))
        assertEquals("", calculate("event.value = this.getField('In').value * 2;", input = "viel"))
        assertEquals("6", calculate("AFSimple_Calculate('SUM', ['In', 'In', 'In']);", input = "2"))
        assertEquals("old", calculate("var unused = 1;"))
    }

    @Test
    fun scriptsCannotReachTheComputer() {
        for (attempt in listOf(
            "java.lang.System.getProperty('user.home')",
            "Packages.java.io.File('/')",
            "getField.constructor('return java')()",
            "getField('In').getClass()",
            "(function() { try { null.x } catch (e) { return e.rhinoException.getClass() } })()",
            "(function() { try { null.x } catch (e) { return e.javaException.getClass() } })()"
        )) assertEquals("old", calculate("event.value = 'reached ' + $attempt;"), attempt)
    }

    @Test
    fun brokenAndEndlessScriptsDoNotPreventSaving() {
        write(
            values = mapOf("In" to "", "Broken" to "1", "Works" to ""),
            scripts = mapOf("Broken.C" to "event.value = unknownFunction();", "Works.C" to "event.value = this.getField('In').value * 2;")
        )
        PdfForm.update(sheet, mapOf("In" to "4"))
        assertEquals(mapOf("In" to "4", "Broken" to "1", "Works" to "8"), values())
        val fields = PdfForm.open(sheet).use { it.layout().fields }
        assertEquals(listOf("Broken"), fields.values.filter { it.isPossiblyOutdated }.map { it.name })

        val start = System.nanoTime()
        assertEquals("old", calculate("while (true) { try { while (true) {} } finally { continue; } }"))
        assertEquals("old", calculate("(function f() { return f() + 1; })()"))
        assertTrue(System.nanoTime() - start < 15_000_000_000, "took too long")
    }
}
