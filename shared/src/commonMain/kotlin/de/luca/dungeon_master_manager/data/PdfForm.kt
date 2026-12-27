package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.i18n.PdfStrings
import de.luca.dungeon_master_manager.i18n.strings
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSDictionary
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDSimpleFont
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm
import org.apache.pdfbox.pdmodel.interactive.form.PDButton
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox
import org.apache.pdfbox.pdmodel.interactive.form.PDChoice
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox
import org.apache.pdfbox.pdmodel.interactive.form.PDPushButton
import org.apache.pdfbox.pdmodel.interactive.form.PDTerminalField
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField
import org.apache.pdfbox.pdmodel.interactive.form.ScriptingHandler
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.text.PDFTextStripper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.IdentityHashMap
import java.util.logging.Level
import java.util.logging.Logger

/** Why a PDF cannot be filled in here. */
enum class ViewOnlyReason(private val textIn: (PdfStrings) -> String) {
    NO_FIELDS({ it.noFields }),
    ENCRYPTED({ it.encrypted }),
    SIGNED({ it.signed }),
    XFA_FORM({ it.xfaForm }),
    TOO_LARGE({ it.tooLarge }),
    WRITE_PROTECTED({ it.writeProtected });

    val text: String get() = textIn(strings.pdf)
}

enum class PdfFieldKind { TEXT, TOGGLE, CHOICE }

data class PdfOption(val value: String, val label: String)

data class PdfField(
    val name: String,
    val kind: PdfFieldKind,
    val value: String,
    val isEditable: Boolean,
    /** Filled in by a script inside the PDF. */
    val isCalculated: Boolean,
    /** The script does not work in this app, so the value may no longer fit the other fields. */
    val isPossiblyOutdated: Boolean = false,
    val isMultiline: Boolean = false,
    val maxLength: Int? = null,
    /** In points, 0 if the size depends on the field's height. */
    val fontSize: Float = 0f,
    /** Characters the field's font can show. */
    val supportedChars: Set<Char> = emptySet(),
    val options: List<PdfOption> = emptyList()
)

/** The area of a field on its page, from 0 to 1 starting at the top left of the page as displayed. */
data class PdfWidget(
    val fieldName: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** For toggles: the field value after a click, or null if a click changes nothing. */
    val clickValue: String? = null
) {
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
}

data class PdfPage(
    val widthPt: Float,
    val heightPt: Float,
    val widgets: List<PdfWidget>,
    val linkHits: List<PdfPageEntityHit> = emptyList()
)

data class PdfLayout(
    val pages: List<PdfPage>,
    val fields: Map<String, PdfField>,
    /** Why no field can be edited, or null if the form can be filled in. */
    val viewOnlyReason: ViewOnlyReason?,
    val entityLinks: Map<String, List<PdfFieldEntityLink>> = emptyMap()
)

/** An open PDF and its form fields. Not thread safe. */
class PdfForm private constructor(
    private val document: PDDocument,
    private val fileRestriction: ViewOnlyReason?
) : Closeable {
    private val acroForm: PDAcroForm? = document.documentCatalog.acroForm
    private val renderer = PdfPageRenderer(document)
    private val charsByFont = HashMap<COSName, Set<Char>>()
    private val viewOnlyReason: ViewOnlyReason? = findViewOnlyReason()
    private val scripts: PdfScripts? = acroForm?.let { PdfScripts(document, it) }
    /** Calculated fields whose script fails, or null if that is not known yet. */
    private var failedCalculations: Set<String>? = null
    private var fieldBeingSet = ""

    init {
        acroForm?.scriptingHandler = object : ScriptingHandler {
            override fun format(action: PDActionJavaScript?, value: String): String = scripts!!.format(fieldBeingSet, value)
            // PDFBox does not call these when setting a value, see setValues
            override fun keyboard(action: PDActionJavaScript?, value: String): String = value
            override fun validate(action: PDActionJavaScript?, value: String): Boolean = true
            override fun calculate(action: PDActionJavaScript?, value: String): String = value
        }
    }

    fun layout(): PdfLayout {
        val failed = failedCalculations
            ?: scripts?.recalculate(currentValues(), emptySet())?.failed.orEmpty().also { failedCalculations = it }
        val fields = LinkedHashMap<String, PdfField>()
        val owners = IdentityHashMap<COSDictionary, Pair<PDTerminalField, Int>>()
        for (field in terminalFields()) {
            fields[field.fullyQualifiedName] = describe(field, field.fullyQualifiedName in failed) ?: continue
            field.widgets.forEachIndexed { index, widget -> owners[widget.cosObject] = field to index }
        }
        val storedLinks = readRawEntityLinks()
        val reconciledLinks = LinkedHashMap<String, List<PdfFieldEntityLink>>()
        for ((fieldName, links) in storedLinks.fields) {
            val value = fields[fieldName]?.value ?: continue
            val reconciled = reconcilePdfFieldLinks(value, links)
            if (reconciled.isNotEmpty()) reconciledLinks[fieldName] = reconciled
        }
        val pages = document.pages.mapIndexed { pageIndex, page ->
            describe(pageIndex, page, owners, fields, reconciledLinks)
        }
        return PdfLayout(pages, fields, viewOnlyReason, reconciledLinks)
    }

    /** Finds whole-word matches of [entityNamesToId] in static text on [pageIndex], excluding explicit link rects. */
    fun findStaticEntityHits(pageIndex: Int, entityNamesToId: Map<String, String>): List<PdfPageEntityHit> {
        if (entityNamesToId.isEmpty() || pageIndex !in 0 until document.numberOfPages) return emptyList()
        val pageLayout = layout().pages.getOrNull(pageIndex)
        val excluded = pageLayout?.linkHits?.flatMap { it.rects }.orEmpty()
        return extractStaticPageEntityHits(document, pageIndex, entityNamesToId, excluded)
    }

    /** Reads raw `/DMMEntityLinks` metadata from the PDF catalog without reconciliation. */
    fun readRawEntityLinks(): PdfEntityLinkMetadata {
        val raw = document.documentCatalog.cosObject.getString(COSName.getPDFName(PDF_ENTITY_LINKS_KEY))
        return decodePdfEntityLinkMetadata(raw)
    }

    /** Merges [linksByField] into the catalog `/DMMEntityLinks` metadata, pruning empty entries. */
    fun setEntityLinks(linksByField: Map<String, List<PdfFieldEntityLink>>) {
        if (linksByField.isEmpty()) return
        val current = readRawEntityLinks().fields.toMutableMap()
        for ((fieldName, links) in linksByField) {
            if (links.isEmpty()) {
                current.remove(fieldName)
            } else {
                current[fieldName] = links
            }
        }
        val key = COSName.getPDFName(PDF_ENTITY_LINKS_KEY)
        if (current.isEmpty()) {
            document.documentCatalog.cosObject.removeItem(key)
        } else {
            document.documentCatalog.cosObject.setString(key, encodePdfEntityLinkMetadata(PdfEntityLinkMetadata(fields = current)))
        }
    }

    fun render(pageIndex: Int, scale: Float): BufferedImage = renderer.renderImage(pageIndex, scale, ImageType.RGB)

    /** Sets the [edits] made by the user and updates everything that is calculated from them. */
    fun setValues(edits: Map<String, String>) {
        var problem: Exception? = null
        for ((name, value) in edits) {
            try {
                setValue(name, value)
            } catch (e: Exception) {
                problem = problem ?: e
            }
        }
        if (scripts != null) {
            val before = currentValues()
            val result = scripts.recalculate(before, edits.keys)
            val failed = result.failed.toMutableSet()
            for ((name, value) in result.values) {
                if (value == before[name]) continue
                try {
                    setValue(name, value)
                } catch (_: Exception) {
                    failed += name // for example if the font lacks a character
                }
            }
            failedCalculations = failed
        }
        problem?.let { throw it }
    }

    fun currentValues(): Map<String, String> =
        terminalFields().filter { it !is PDPushButton }.associate { it.fullyQualifiedName to valueOf(it) }

    private fun valueOf(field: PDTerminalField): String = when (field) {
        is PDTextField -> field.value.orEmpty().replace("\r\n", "\n").replace('\r', '\n')
        is PDButton -> field.value.orEmpty()
        is PDChoice -> field.value.firstOrNull().orEmpty()
        else -> field.valueAsString.orEmpty()
    }

    private fun setValue(fieldName: String, value: String) {
        fieldBeingSet = fieldName
        val field = acroForm?.getField(fieldName)
            ?: throw IOException(strings.pdf.fieldMissing(fieldName))
        if (field is PDComboBox) {
            // PDFBox would draw the stored value, but the form is meant to show its label
            val label = optionsOf(field).firstOrNull { it.value == value }?.label ?: value
            field.setValue(label)
            field.cosObject.setString(COSName.V, value)
        } else {
            field.setValue(value)
        }
    }

    /** The searchable text: what was entered into a form, or the pages of other documents. */
    fun passages(): List<PdfPassage> {
        val fields = terminalFields().filter { it is PDTextField || it is PDChoice }
        val pageOf = IdentityHashMap<COSDictionary, Int>()
        document.pages.forEachIndexed { index, page -> page.annotations.forEach { pageOf[it.cosObject] = index } }
        val entered = fields.mapNotNull { field ->
            val page = field.widgets.firstNotNullOfOrNull { pageOf[it.cosObject] } ?: return@mapNotNull null
            valueOf(field).takeIf { it.isNotBlank() }?.let { PdfPassage(page, field.fullyQualifiedName, it) }
        }
        // The printed labels of a form are the same on every sheet and would only hide the interesting matches
        if (fields.size >= MIN_FORM_FIELDS_PER_PAGE * document.numberOfPages) return entered
        val stripper = PDFTextStripper().apply { sortByPosition = true }
        val printed = (0 until document.numberOfPages).map { index ->
            stripper.startPage = index + 1
            stripper.endPage = index + 1
            PdfPassage(index, null, stripper.getText(document))
        }
        return entered + printed
    }

    fun toByteArray(): ByteArray = ByteArrayOutputStream().also { document.save(it) }.toByteArray()

    override fun close() = document.close()

    private fun terminalFields(): List<PDTerminalField> =
        acroForm?.fieldTree?.filterIsInstance<PDTerminalField>().orEmpty()

    private fun findViewOnlyReason(): ViewOnlyReason? = when {
        terminalFields().isEmpty() -> ViewOnlyReason.NO_FIELDS
        document.isEncrypted -> ViewOnlyReason.ENCRYPTED
        document.signatureDictionaries.isNotEmpty() -> ViewOnlyReason.SIGNED
        acroForm!!.hasXFA() -> ViewOnlyReason.XFA_FORM
        else -> fileRestriction
    }

    private fun describe(field: PDTerminalField, isPossiblyOutdated: Boolean): PdfField? {
        val name = field.fullyQualifiedName
        val isCalculated = scripts?.isCalculated(name) == true
        val canEdit = viewOnlyReason == null && !field.isReadOnly && !isCalculated
        return when (field) {
            is PDTextField -> {
                val style = textStyleOf(field)
                PdfField(
                    name = name,
                    kind = PdfFieldKind.TEXT,
                    value = valueOf(field),
                    isEditable = canEdit && style != null && !field.isPassword && !field.isFileSelect && !field.isRichText,
                    isCalculated = isCalculated,
                    isPossiblyOutdated = isPossiblyOutdated,
                    isMultiline = field.isMultiline,
                    maxLength = field.maxLen.takeIf { it > 0 },
                    fontSize = style?.second ?: 0f,
                    supportedChars = style?.first.orEmpty()
                )
            }
            is PDPushButton -> null
            is PDButton -> PdfField(name, PdfFieldKind.TOGGLE, valueOf(field), canEdit, isCalculated, isPossiblyOutdated)
            is PDChoice -> PdfField(
                name = name,
                kind = PdfFieldKind.CHOICE,
                value = valueOf(field),
                isEditable = canEdit && !field.isMultiSelect,
                isCalculated = isCalculated,
                isPossiblyOutdated = isPossiblyOutdated,
                options = optionsOf(field)
            )
            else -> null
        }
    }

    private fun optionsOf(field: PDChoice): List<PdfOption> {
        val labels = field.optionsDisplayValues
        return field.optionsExportValues.mapIndexed { index, value -> PdfOption(value, labels.getOrNull(index) ?: value) }
    }

    /** Characters and size of the font a text field is written in, or null if the PDF lacks that font. */
    private fun textStyleOf(field: PDTextField): Pair<Set<Char>, Float>? {
        val appearance = field.widgets.firstOrNull()?.cosObject?.getString(COSName.DA) ?: field.defaultAppearance
        val (fontName, size) = FONT_OPERATOR.find(appearance.orEmpty())?.destructured ?: return null
        val key = COSName.getPDFName(fontName)
        val font = acroForm?.defaultResources?.getFont(key) ?: return null
        return charsByFont.getOrPut(key) { charactersOf(font) } to size.toFloat()
    }

    private fun charactersOf(font: PDFont): Set<Char> {
        val encoding = (font as? PDSimpleFont)?.encoding
        val candidates = if (encoding != null) {
            encoding.codeToNameMap.values.mapNotNull { font.glyphList.toUnicode(it)?.singleOrNull() }
        } else {
            (' '..'\u052F') + ('\u2000'..'\u22FF')
        }
        return candidates.filterTo(HashSet()) { char ->
            // PDFBox reports characters without a glyph only by failing
            runCatching { font.encode(char.toString()) }.isSuccess
        }
    }

    private fun describe(
        pageIndex: Int,
        page: PDPage,
        owners: Map<COSDictionary, Pair<PDTerminalField, Int>>,
        fields: Map<String, PdfField>,
        reconciledLinks: Map<String, List<PdfFieldEntityLink>>
    ): PdfPage {
        val box = page.cropBox
        val isSideways = page.rotation % 180 != 0
        val widgets = page.annotations.filterIsInstance<PDAnnotationWidget>().mapNotNull { widget ->
            val (field, index) = owners[widget.cosObject] ?: return@mapNotNull null
            val area = widget.rectangle ?: return@mapNotNull null
            if (widget.isHidden || widget.isNoView) return@mapNotNull null

            val x1 = (area.lowerLeftX - box.lowerLeftX) / box.width
            val x2 = (area.upperRightX - box.lowerLeftX) / box.width
            val y1 = 1 - (area.upperRightY - box.lowerLeftY) / box.height
            val y2 = 1 - (area.lowerLeftY - box.lowerLeftY) / box.height
            val clickValue = (field as? PDButton)?.let { clickValueOf(it, widget, index) }
            val name = field.fullyQualifiedName
            when (page.rotation) {
                90 -> PdfWidget(name, 1 - y2, x1, 1 - y1, x2, clickValue)
                180 -> PdfWidget(name, 1 - x2, 1 - y2, 1 - x1, 1 - y1, clickValue)
                270 -> PdfWidget(name, y1, 1 - x2, y2, 1 - x1, clickValue)
                else -> PdfWidget(name, x1, y1, x2, y2, clickValue)
            }
        }
        val linkHits = if (reconciledLinks.isNotEmpty()) {
            extractWidgetLinkHits(page, pageIndex, widgets, fields, reconciledLinks)
        } else {
            emptyList()
        }
        return if (isSideways) PdfPage(box.height, box.width, widgets, linkHits) else PdfPage(box.width, box.height, widgets, linkHits)
    }

    private fun clickValueOf(field: PDButton, widget: PDAnnotationWidget, index: Int): String? {
        val states = widget.appearance?.normalAppearance?.takeIf { it.isSubDictionary }?.subDictionary?.keys.orEmpty()
        val onState = states.firstOrNull { it != COSName.Off } ?: return null
        val isOn = widget.appearanceState == onState
        return when {
            !isOn -> field.exportValues.getOrNull(index) ?: onState.name
            field is PDCheckBox -> COSName.Off.name
            else -> null
        }
    }

    companion object {
        private const val MAX_EDITABLE_BYTES = 64L * 1024 * 1024
        private const val MIN_FORM_FIELDS_PER_PAGE = 5
        private val FONT_OPERATOR = Regex("""/(\S+)\s+([\d.]+)\s+Tf""")

        // PDFBox warns about every font that is not embedded, on every page.
        // Held here because the JVM forgets the level of loggers that nobody references.
        private val quietLoggers = listOf("org.apache.pdfbox", "org.apache.fontbox")
            .map { name -> Logger.getLogger(name).apply { level = Level.SEVERE } }

        init {
            // PDFBox would otherwise put its font index directly into the user's home folder
            if (System.getProperty("pdfbox.fontcache") == null) {
                System.setProperty("pdfbox.fontcache", ProjectRepository.baseDir.path)
            }
        }

        fun open(file: File): PdfForm = try {
            if (file.length() > MAX_EDITABLE_BYTES) {
                // Rulebooks can be larger than the memory available for loading them completely
                PdfForm(Loader.loadPDF(file), ViewOnlyReason.TOO_LARGE)
            } else {
                // Read completely, so that the open viewer does not lock the file on Windows
                PdfForm(Loader.loadPDF(file.readBytes()), if (file.canWrite()) null else ViewOnlyReason.WRITE_PROTECTED)
            }
        } catch (_: InvalidPasswordException) {
            throw IOException(strings.pdf.passwordProtected)
        }

        /** Sets [values] and optional [links] in the current version of [file]. Apart from calculated fields, everything else stays as it is. */
        fun update(
            file: File,
            values: Map<String, String>,
            links: Map<String, List<PdfFieldEntityLink>> = emptyMap()
        ) {
            val updated = open(file).use { form ->
                form.viewOnlyReason?.let { throw IOException(it.text) }
                if (values.isNotEmpty()) form.setValues(values)
                if (links.isNotEmpty()) form.setEntityLinks(links)
                form.toByteArray()
            }
            file.writeBytesAtomically(updated)
        }
    }
}
