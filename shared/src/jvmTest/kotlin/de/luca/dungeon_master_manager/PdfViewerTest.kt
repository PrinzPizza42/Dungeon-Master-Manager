package de.luca.dungeon_master_manager

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import de.luca.dungeon_master_manager.data.PdfForm
import de.luca.dungeon_master_manager.data.PdfWidget
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.pdf.PdfViewer
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import java.io.File
import java.nio.file.Files
import java.awt.event.KeyEvent as AwtKeyEvent
import kotlin.test.*

/** Uses the viewer like a person would: clicks on the page, types, and checks the file. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class PdfViewerTest {
    private lateinit var dir: File
    private lateinit var sheet: File
    private lateinit var scene: ImageComposeScene

    @BeforeTest
    fun setUp() {
        I18n.use("de")
        dir = Files.createTempDirectory("dmm_pdf_viewer_test").toFile()
        sheet = File(dir, "sheet.pdf").also(TestPdf::writeSheet)
    }

    @AfterTest
    fun tearDown() {
        I18n.use(null)
        dir.deleteRecursively()
    }

    private fun withViewer(test: suspend () -> Unit) = runBlocking<Unit>(Dispatchers.Main) {
        scene = ImageComposeScene(900, 700, coroutineContext = coroutineContext) {
            GrimoireTheme { PdfViewer(sheet.path, sheet.name) }
        }
        try {
            frames(60)
            test()
        } finally {
            scene.close()
        }
    }

    private suspend fun frames(count: Int) = repeat(count) {
        scene.render(System.nanoTime())
        delay(16)
    }

    private fun value(name: String) = PdfForm.open(sheet).use { it.layout().fields.getValue(name).value }

    /** Where the first page is drawn: the only large white area. */
    private fun pageArea(): Pair<Offset, Float> {
        val bitmap = Bitmap.makeFromImage(scene.render(System.nanoTime()))
        val white = 0xFFFFFFFF.toInt()
        val top = (0 until 700).first { y -> (400..500 step 10).all { bitmap.getColor(it, y) == white } }
        val row = (0 until 900).filter { bitmap.getColor(it, top + 2) == white }
        return Offset(row.first().toFloat(), top.toFloat()) to (row.last() - row.first() + 1).toFloat()
    }

    private suspend fun click(name: String, button: PointerButton = PointerButton.Primary) {
        val page = PdfForm.open(sheet).use { it.layout().pages.first() }
        val widget: PdfWidget = page.widgets.first { it.fieldName == name }
        val (origin, width) = pageArea()
        val height = width * page.heightPt / page.widthPt
        val position = origin + Offset((widget.left + widget.right) / 2 * width, (widget.top + widget.bottom) / 2 * height)
        clickAt(position, button)
    }

    private suspend fun clickAt(position: Offset, button: PointerButton = PointerButton.Primary) {
        val pressed = PointerButtons(
            isPrimaryPressed = button == PointerButton.Primary,
            isSecondaryPressed = button == PointerButton.Secondary
        )
        scene.sendPointerEvent(PointerEventType.Move, position)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Press, position, buttons = pressed, button = button)
        delay(30)
        scene.sendPointerEvent(PointerEventType.Release, position, buttons = PointerButtons(), button = button)
        frames(20)
    }

    /** The page is white, the large editor covers its middle with a dark surface. */
    private fun isLargeEditorOpen(): Boolean =
        Bitmap.makeFromImage(scene.render(System.nanoTime())).getColor(600, 350) and 0xFF < 60

    private suspend fun press(key: Key, isCtrlPressed: Boolean = false) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = isCtrlPressed))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isCtrlPressed = isCtrlPressed))
        frames(10)
    }

    private suspend fun type(text: String) {
        val source = object : java.awt.Component() {}
        for (char in text) {
            val typed = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0L, 0, AwtKeyEvent.VK_UNDEFINED, char)
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = typed))
        }
        frames(5)
    }

    private suspend fun waitForAutosave() {
        delay(1200)
        frames(5)
    }

    @Test
    fun typingReplacesAValueAndSavesWithoutConfirming() = withViewer {
        click("HP")
        type("27")
        waitForAutosave()
        assertEquals("27", value("HP"))
    }

    @Test
    fun tabMovesOnAndEscapeRestores() = withViewer {
        click("HP")
        type("8")
        press(Key.Tab)
        type("12")
        press(Key.Enter)
        waitForAutosave()
        assertEquals("8" to "12", value("HP") to value("Str"))

        click("HP")
        type("99")
        press(Key.Escape)
        waitForAutosave()
        assertEquals("8", value("HP"))
    }

    @Test
    fun clickingAnotherFieldWhileTypingEditsThatOne() = withViewer {
        click("HP")
        type("8")
        click("Str")
        type("12")
        waitForAutosave()
        assertEquals("8" to "12", value("HP") to value("Str"))
    }

    @Test
    fun largeEditorTakesOverTheTypedTextAndSavesWhileTyping() = withViewer {
        click("Notes")
        type("Erste Zeile")
        assertFalse(isLargeEditorOpen())
        press(Key.Enter, isCtrlPressed = true)
        assertTrue(isLargeEditorOpen())
        type(" geht weiter")
        waitForAutosave()
        assertEquals("Erste Zeile geht weiter", value("Notes"))

        // Closing never throws away text, not even with Escape
        type("!")
        press(Key.Escape)
        assertFalse(isLargeEditorOpen())
        waitForAutosave()
        assertEquals("Erste Zeile geht weiter!", value("Notes"))
    }

    @Test
    fun largeEditorOpensWithTheButtonNextToTheField() = withViewer {
        click("Notes")
        val (origin, width) = pageArea()
        val scale = width / 595f
        // The button ends at the right edge of the field, just above it
        clickAt(origin + Offset(250f * scale - 40f, (842f - 660f) * scale - 12f))
        assertTrue(isLargeEditorOpen())
        type("abc")
        press(Key.Enter, isCtrlPressed = true)
        assertFalse(isLargeEditorOpen())
        waitForAutosave()
        assertEquals("abc", value("Notes"))
    }

    @Test
    fun rightClickOpensTheLargeEditorOnlyForLongTexts() = withViewer {
        click("HP", PointerButton.Secondary)
        assertFalse(isLargeEditorOpen())
        click("Notes", PointerButton.Secondary)
        assertTrue(isLargeEditorOpen())
        type("xyz")
        waitForAutosave()
        assertEquals("xyz", value("Notes"))
    }

    @Test
    fun typingGoesWhereTheFieldWasClicked() = withViewer {
        PdfForm.update(sheet, mapOf("Notes" to (1..40).joinToString("\n") { "Zeile $it" }))
        delay(1500)
        frames(30)
        click("Notes")
        type("#")
        waitForAutosave()
        // The field shows the first lines of a text that is much longer than the field
        val changedLine = value("Notes").lines().indexOfFirst { '#' in it } + 1
        assertTrue(changedLine in 2..8, "changed line $changedLine")
    }

    @Test
    fun fitButtonSwitchesBetweenWholePageAndPageWidth() = withViewer {
        suspend fun clickFitButton() {
            val ui = UiDriver(scene)
            ui.click(if (ui.isShown("Seitenbreite")) "Seitenbreite" else "Ganze Seite")
            frames(20)
        }
        suspend fun zoomOut() {
            scene.sendPointerEvent(
                PointerEventType.Scroll, Offset(450f, 400f), scrollDelta = Offset(0f, 1f),
                keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = true)
            )
            frames(20)
        }
        val (_, fullWidth) = pageArea()

        clickFitButton()
        val (origin, width) = pageArea()
        val bottom = origin.y + width * 842 / 595
        assertTrue(width < fullWidth && bottom in 650f..700f, "page ends at $bottom")

        clickFitButton()
        assertEquals(fullWidth, pageArea().second)

        zoomOut()
        assertTrue(pageArea().second < fullWidth)
        clickFitButton()
        assertEquals(fullWidth, pageArea().second)
    }

    @Test
    fun clickingACheckBoxTogglesIt() = withViewer {
        click("Proficient")
        waitForAutosave()
        assertEquals("Yes", value("Proficient"))
        click("Proficient")
        waitForAutosave()
        assertEquals("Off", value("Proficient"))
    }

    @Test
    fun calculatedFieldsCannotBeEdited() = withViewer {
        click("StrMod")
        type("9")
        waitForAutosave()
        assertEquals("3", value("StrMod"))
    }

    @Test
    fun changesFromAnotherProgramAppear() = withViewer {
        fun darkPixels(): Int {
            val bitmap = Bitmap.makeFromImage(scene.render(System.nanoTime()))
            val (origin, width) = pageArea()
            val scale = width / 595f
            val area = TestPdf.HP_AREA
            var count = 0
            for (x in 0 until (area.width * scale).toInt()) for (y in 0 until (area.height * scale).toInt()) {
                val color = bitmap.getColor((origin.x + area.lowerLeftX * scale).toInt() + x, (origin.y + (842 - area.upperRightY) * scale).toInt() + y)
                if (color and 0xFF < 100) count++
            }
            return count
        }
        val before = darkPixels()
        PdfForm.update(sheet, mapOf("HP" to "8888888888"))
        delay(1500)
        frames(30)
        assertTrue(darkPixels() > before * 2, "$before -> ${darkPixels()}")
    }
}
