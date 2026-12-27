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
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.PdfForm
import de.luca.dungeon_master_manager.data.PdfWidget
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.pdf.PdfViewer
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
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
            waitForPage()
            test()
        } finally {
            scene.close()
        }
    }

    private suspend fun frames(count: Int) = repeat(count) {
        scene.render(System.nanoTime())
        delay(10)
    }

    private suspend fun waitForPage() {
        val deadline = System.nanoTime() + 10_000_000_000
        while (System.nanoTime() < deadline) {
            frames(2)
            if (findPageArea() != null) return
            delay(10)
        }
        fail("PDF page did not render in time")
    }

    private fun value(name: String) = PdfForm.open(sheet).use { it.layout().fields.getValue(name).value }

    /** Where the first page is drawn: the only large white area. */
    private fun findPageArea(): Pair<Offset, Float>? {
        val bitmap = Bitmap.makeFromImage(scene.render(System.nanoTime()))
        val white = 0xFFFFFFFF.toInt()
        val top = (0 until 700).firstOrNull { y -> (400..500 step 10).all { bitmap.getColor(it, y) == white } } ?: return null
        val row = (0 until 900).filter { bitmap.getColor(it, top + 2) == white }
        if (row.isEmpty()) return null
        return Offset(row.first().toFloat(), top.toFloat()) to (row.last() - row.first() + 1).toFloat()
    }

    private fun pageArea(): Pair<Offset, Float> = assertNotNull(findPageArea())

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
        frames(2)
        scene.sendPointerEvent(PointerEventType.Release, position, buttons = PointerButtons(), button = button)
        frames(8)
    }

    /** The page is white, the large editor covers its middle with a dark surface. */
    private fun isLargeEditorOpen(): Boolean =
        Bitmap.makeFromImage(scene.render(System.nanoTime())).getColor(600, 350) and 0xFF < 60

    private suspend fun press(key: Key, isCtrlPressed: Boolean = false) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = isCtrlPressed))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isCtrlPressed = isCtrlPressed))
        frames(6)
    }

    private suspend fun type(text: String) {
        val source = object : java.awt.Component() {}
        for (char in text) {
            val typed = AwtKeyEvent(source, AwtKeyEvent.KEY_TYPED, 0L, 0, AwtKeyEvent.VK_UNDEFINED, char)
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = typed))
        }
        frames(3)
    }

    private suspend fun flushSave() {
        frames(3)
        DocumentSaver.flush(sheet.path)
    }

    @Test
    fun typingTabEnterEscapeCheckBoxAndCalculatedField() = withViewer {
        // Tab moves on, Enter commits, and autosave persists on its own
        click("HP")
        type("8")
        press(Key.Tab)
        type("12")
        press(Key.Enter)
        val deadline = System.nanoTime() + 5_000_000_000
        while (value("HP") != "8" && System.nanoTime() < deadline) delay(25)
        assertEquals("8" to "12", value("HP") to value("Str"))

        // Escape restores previous value
        click("HP")
        type("99")
        press(Key.Escape)
        flushSave()
        assertEquals("8", value("HP"))

        // Clicking another field while typing edits that one
        click("HP")
        type("27")
        click("Str")
        type("19")
        flushSave()
        assertEquals("27" to "19", value("HP") to value("Str"))

        // CheckBox toggles Yes / Off
        click("Proficient")
        flushSave()
        assertEquals("Yes", value("Proficient"))
        click("Proficient")
        flushSave()
        assertEquals("Off", value("Proficient"))

        // Calculated fields cannot be edited (Str=19 -> StrMod=4)
        click("StrMod")
        type("9")
        flushSave()
        assertEquals("4", value("StrMod"))
    }

    @Test
    fun largeEditorOpensByShortcutButtonAndRightClickAndSavesOnEscape() = withViewer {
        // Ctrl+Enter takes over typed text; Escape closes without discarding
        click("Notes")
        type("Erste Zeile")
        assertFalse(isLargeEditorOpen())
        press(Key.Enter, isCtrlPressed = true)
        assertTrue(isLargeEditorOpen())
        type(" geht weiter!")
        press(Key.Escape)
        assertFalse(isLargeEditorOpen())
        flushSave()
        assertEquals("Erste Zeile geht weiter!", value("Notes"))

        // Right-click opens large editor only for multiline fields
        click("HP", PointerButton.Secondary)
        assertFalse(isLargeEditorOpen())
        click("Notes", PointerButton.Secondary)
        assertTrue(isLargeEditorOpen())
        press(Key.Enter, isCtrlPressed = true)
        assertFalse(isLargeEditorOpen())

        // Button next to the field opens large editor
        click("HP")
        click("Notes")
        val (origin, width) = pageArea()
        val scale = width / 595f
        clickAt(origin + Offset(250f * scale - 40f, (842f - 660f) * scale - 12f))
        assertTrue(isLargeEditorOpen())
        press(Key.Escape)
    }

    @Test
    fun fitButtonZoomAndExternalReloadWork() = withViewer {
        suspend fun clickFitButton() {
            val ui = UiDriver(scene)
            ui.click(if (ui.isShown("Seitenbreite")) "Seitenbreite" else "Ganze Seite")
            frames(5)
        }
        val (_, fullWidth) = pageArea()
        clickFitButton()
        val (origin, width) = pageArea()
        val bottom = origin.y + width * 842 / 595
        assertTrue(width < fullWidth && bottom in 650f..700f, "page ends at $bottom")
        clickFitButton()
        assertEquals(fullWidth, pageArea().second)

        scene.sendPointerEvent(
            PointerEventType.Scroll, Offset(450f, 400f), scrollDelta = Offset(0f, 1f),
            keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = true)
        )
        frames(5)
        assertTrue(pageArea().second < fullWidth)
        clickFitButton()
        assertEquals(fullWidth, pageArea().second)

        // External update appears on screen
        fun darkPixels(): Int {
            val bitmap = Bitmap.makeFromImage(scene.render(System.nanoTime()))
            val (orig, w) = pageArea()
            val scale = w / 595f
            val area = TestPdf.HP_AREA
            var count = 0
            for (x in 0 until (area.width * scale).toInt()) for (y in 0 until (area.height * scale).toInt()) {
                val color = bitmap.getColor((orig.x + area.lowerLeftX * scale).toInt() + x, (orig.y + (842 - area.upperRightY) * scale).toInt() + y)
                if (color and 0xFF < 100) count++
            }
            return count
        }
        val before = darkPixels()
        PdfForm.update(sheet, mapOf("HP" to "8888888888"))
        val deadline = System.nanoTime() + 5_000_000_000
        while (darkPixels() <= before * 2 && System.nanoTime() < deadline) {
            delay(50)
            frames(3)
        }
        assertTrue(darkPixels() > before * 2, "$before -> ${darkPixels()}")
    }
}
