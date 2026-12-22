package de.luca.dungeon_master_manager

import org.apache.pdfbox.cos.COSArray
import org.apache.pdfbox.cos.COSDictionary
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary
import org.apache.pdfbox.pdmodel.PDJavascriptNameTreeNode
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.PDResources
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceCharacteristicsDictionary
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceEntry
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox
import org.apache.pdfbox.pdmodel.interactive.form.PDTerminalField
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File

/** Builds small character sheets with the kinds of fields that real ones use. */
object TestPdf {
    val HP_AREA = PDRectangle(50f, 700f, 100f, 20f)
    val PROFICIENT_AREA = PDRectangle(300f, 700f, 20f, 20f)
    private val HELPER_SCRIPT = """
        function withBonus(name) { return this.getField(name).value + this.getField('Bonus').value; }
    """
    const val STRENGTH_SCRIPT = "event.value = Math.floor((this.getField('Str').value - 10) / 2);"

    fun writeSheet(file: File) = PDDocument().use { document ->
        val form = document.addForm()
        val page = PDPage(PDRectangle.A4).also(document::addPage)

        form.addText("HP", page, HP_AREA, "10")
        form.addText("Str", page, PDRectangle(200f, 700f, 40f, 20f), "17")
        form.addText("Name", page, PDRectangle(50f, 500f, 100f, 20f), "Liufre") { maxLen = 8 }
        form.addText("Notes", page, PDRectangle(50f, 600f, 200f, 60f), "") { isMultiline = true }
        form.addText("StrMod", page, PDRectangle(250f, 700f, 40f, 20f), "3") {
            isReadOnly = true
            cosObject.setItem(COSName.AA, COSDictionary().apply { setItem(COSName.C, scriptAction(STRENGTH_SCRIPT)) })
        }
        form.addCheckBox(document, page)
        PDComboBox(form).apply {
            partialName = "Size"
            defaultAppearance = "/Helv 10 Tf 0 g"
            place(page, PDRectangle(350f, 700f, 80f, 20f))
            form.fields.add(this)
            setOptions(listOf("1", "2"), listOf("Mittel", "Groß"))
            setValue("1")
        }

        val rotatedPage = PDPage(PDRectangle.A4).apply { rotation = 90 }.also(document::addPage)
        form.addText("Rotated", rotatedPage, PDRectangle(0f, 0f, 59.5f, 84.2f), "")
        document.save(file)
    }

    /** A form whose fields have these scripts, given as "name.event" (C, F, K or V) to script. */
    fun writeScripted(file: File, values: Map<String, String>, scripts: Map<String, String>, order: List<String>) =
        PDDocument().use { document ->
            val form = document.addForm()
            val page = PDPage(PDRectangle.A4).also(document::addPage)
            values.entries.forEachIndexed { index, (name, value) ->
                form.addText(name, page, PDRectangle(50f, 750f - index * 30, 200f, 20f), value) {
                    val actions = COSDictionary()
                    scripts.filterKeys { it.substringBefore('.') == name }.forEach { (key, script) ->
                        actions.setItem(COSName.getPDFName(key.substringAfter('.')), scriptAction(script))
                    }
                    if (actions.size() > 0) cosObject.setItem(COSName.AA, actions)
                }
            }
            val calculated = COSArray().apply { order.forEach { add(form.getField(it).cosObject) } }
            form.cosObject.setItem(COSName.getPDFName("CO"), calculated)
            val shared = PDJavascriptNameTreeNode().apply { names = mapOf("helper" to PDActionJavaScript(HELPER_SCRIPT)) }
            document.documentCatalog.names = PDDocumentNameDictionary(document.documentCatalog).apply { setJavascript(shared) }
            document.save(file)
        }

    /** Pages with printed text only. */
    fun writePages(file: File, vararg texts: String) = PDDocument().use { document ->
        for (text in texts) {
            val page = PDPage(PDRectangle.A4).also(document::addPage)
            PDPageContentStream(document, page).use {
                it.beginText()
                it.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                it.newLineAtOffset(50f, 700f)
                it.showText(text)
                it.endText()
            }
        }
        document.save(file)
    }

    private fun scriptAction(script: String) = COSDictionary().apply {
        setItem(COSName.S, COSName.JAVA_SCRIPT)
        setString(COSName.JS, script)
    }

    fun writeWithoutForm(file: File) = PDDocument().use { document ->
        document.addPage(PDPage(PDRectangle.A4))
        document.save(file)
    }

    fun protect(file: File, userPassword: String) {
        val bytes = file.readBytes()
        org.apache.pdfbox.Loader.loadPDF(bytes).use { document ->
            document.protect(StandardProtectionPolicy("owner", userPassword, AccessPermission()))
            document.save(file)
        }
    }

    private fun PDDocument.addForm(): PDAcroForm {
        val form = PDAcroForm(this)
        documentCatalog.acroForm = form
        form.defaultResources = PDResources().apply {
            put(COSName.getPDFName("Helv"), PDType1Font(Standard14Fonts.FontName.HELVETICA))
            put(COSName.getPDFName("ZaDb"), PDType1Font(Standard14Fonts.FontName.ZAPF_DINGBATS))
        }
        return form
    }

    private fun PDTerminalField.place(page: PDPage, area: PDRectangle) {
        val widget = widgets.first()
        widget.rectangle = area
        widget.page = page
        widget.isPrinted = true
        page.annotations = page.annotations + widget
    }

    private fun PDAcroForm.addText(
        name: String, page: PDPage, area: PDRectangle, text: String, configure: PDTextField.() -> Unit = {}
    ) {
        val field = PDTextField(this)
        field.partialName = name
        field.defaultAppearance = "/Helv 10 Tf 0 g"
        field.configure()
        field.place(page, area)
        fields.add(field)
        field.value = text
    }

    private fun PDAcroForm.addCheckBox(document: PDDocument, page: PDPage) {
        val field = PDCheckBox(this)
        field.partialName = "Proficient"
        field.place(page, PROFICIENT_AREA)
        val widget = field.widgets.first()
        widget.appearanceCharacteristics = PDAppearanceCharacteristicsDictionary(COSDictionary())

        fun appearance(content: String) = PDAppearanceStream(document).apply {
            bBox = PDRectangle(PROFICIENT_AREA.width, PROFICIENT_AREA.height)
            resources = defaultResources
            stream.createOutputStream().use { it.write(content.toByteArray()) }
        }
        val states = COSDictionary().apply {
            setItem(COSName.getPDFName("Yes"), appearance("q 0 g BT /ZaDb 20 Tf 2 3 Td (4) Tj ET Q"))
            setItem(COSName.Off, appearance(""))
        }
        widget.appearance = PDAppearanceDictionary().apply { setNormalAppearance(PDAppearanceEntry(states)) }
        widget.cosObject.setItem(COSName.AS, COSName.Off)
        fields.add(field)
        field.unCheck()
    }
}
