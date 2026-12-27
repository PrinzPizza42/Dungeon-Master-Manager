package de.luca.dungeon_master_manager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.MapViewer
import de.luca.dungeon_master_manager.ui.components.CanvasNavEvent
import de.luca.dungeon_master_manager.ui.components.PanDirection
import de.luca.dungeon_master_manager.ui.components.panDirectionVector
import de.luca.dungeon_master_manager.ui.components.parseCanvasNavKey
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Bitmap
import java.awt.Color as AwtColor
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CanvasKeyboardNavTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseCanvasNavKeyMapsWasdArrowsZoomAndReset() {
        assertEquals(CanvasNavEvent.PanDir(PanDirection.UP), parseCanvasNavKey(Key.W, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.UP), parseCanvasNavKey(Key.DirectionUp, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.DOWN), parseCanvasNavKey(Key.S, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.DOWN), parseCanvasNavKey(Key.DirectionDown, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.LEFT), parseCanvasNavKey(Key.A, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.LEFT), parseCanvasNavKey(Key.DirectionLeft, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.RIGHT), parseCanvasNavKey(Key.D, 0, false, false, false))
        assertEquals(CanvasNavEvent.PanDir(PanDirection.RIGHT), parseCanvasNavKey(Key.DirectionRight, 0, false, false, false))

        assertEquals(CanvasNavEvent.Zoom(1.25f), parseCanvasNavKey(Key.Plus, 0, false, false, false))
        assertEquals(CanvasNavEvent.Zoom(1.25f), parseCanvasNavKey(Key.Equals, 0, false, false, false))
        assertEquals(CanvasNavEvent.Zoom(1.25f), parseCanvasNavKey(Key.NumPadAdd, 0, false, false, false))
        assertEquals(CanvasNavEvent.Zoom(1.25f), parseCanvasNavKey(Key.Unknown, '+'.code, false, false, false))

        assertEquals(CanvasNavEvent.Zoom(0.80f), parseCanvasNavKey(Key.Minus, 0, false, false, false))
        assertEquals(CanvasNavEvent.Zoom(0.80f), parseCanvasNavKey(Key.NumPadSubtract, 0, false, false, false))
        assertEquals(CanvasNavEvent.Zoom(0.80f), parseCanvasNavKey(Key.Unknown, '-'.code, false, false, false))

        assertEquals(CanvasNavEvent.ResetView, parseCanvasNavKey(Key.Zero, 0, false, false, false))
        assertEquals(CanvasNavEvent.ResetView, parseCanvasNavKey(Key.NumPad0, 0, false, false, false))
        assertEquals(CanvasNavEvent.ResetView, parseCanvasNavKey(Key.MoveHome, 0, false, false, false))

        assertNull(parseCanvasNavKey(Key.X, 'x'.code, false, false, false))
    }

    @Test
    fun parseCanvasNavKeyIgnoresModifiedShortcuts() {
        val keys = listOf(Key.W, Key.S, Key.A, Key.D, Key.Plus, Key.Minus, Key.Zero, Key.MoveHome)
        for (key in keys) {
            assertNull(parseCanvasNavKey(key, 0, isCtrl = true, isAlt = false, isMeta = false))
            assertNull(parseCanvasNavKey(key, 0, isCtrl = false, isAlt = true, isMeta = false))
            assertNull(parseCanvasNavKey(key, 0, isCtrl = false, isAlt = false, isMeta = true))
        }
        assertNull(parseCanvasNavKey(Key.Unknown, '+'.code, isCtrl = true, isAlt = false, isMeta = false))
        assertNull(parseCanvasNavKey(Key.Unknown, '-'.code, isCtrl = false, isAlt = false, isMeta = true))
    }

    @Test
    fun panDirectionVectorNormalizesDiagonalsAndCancelsOpposites() {
        assertEquals(Offset.Zero, panDirectionVector(emptySet()))

        assertEquals(Offset(0f, 1f), panDirectionVector(setOf(PanDirection.UP)))
        assertEquals(Offset(0f, -1f), panDirectionVector(setOf(PanDirection.DOWN)))
        assertEquals(Offset(1f, 0f), panDirectionVector(setOf(PanDirection.LEFT)))
        assertEquals(Offset(-1f, 0f), panDirectionVector(setOf(PanDirection.RIGHT)))

        val diag = panDirectionVector(setOf(PanDirection.UP, PanDirection.RIGHT))
        val expected = 1f / sqrt(2f)
        assertEquals(-expected, diag.x, 1e-4f)
        assertEquals(expected, diag.y, 1e-4f)
        assertEquals(1f, sqrt(diag.x * diag.x + diag.y * diag.y), 1e-4f)

        assertEquals(Offset.Zero, panDirectionVector(setOf(PanDirection.LEFT, PanDirection.RIGHT)))
        assertEquals(Offset.Zero, panDirectionVector(setOf(PanDirection.UP, PanDirection.DOWN)))
        assertEquals(Offset(0f, 1f), panDirectionVector(setOf(PanDirection.UP, PanDirection.LEFT, PanDirection.RIGHT)))
    }

    private data class GreenStats(val count: Int, val avgX: Float, val avgY: Float)

    private fun measureGreen(bitmap: Bitmap): GreenStats {
        var count = 0
        var sumX = 0.0
        var sumY = 0.0
        for (y in 0 until bitmap.height step 4) {
            for (x in 0 until bitmap.width step 4) {
                val c = bitmap.getColor(x, y)
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                if (g > 200 && r < 60 && b < 60) {
                    count++
                    sumX += x
                    sumY += y
                }
            }
        }
        return if (count == 0) {
            GreenStats(0, 0f, 0f)
        } else {
            GreenStats(count, (sumX / count).toFloat(), (sumY / count).toFloat())
        }
    }

    @OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
    @Test
    fun mapViewerPansZoomsResetsAndIgnoresSidebarSearchTyping() {
        val project = Files.createTempDirectory("dmm_nav_test").toFile()
        val img = BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics()
            g.color = AwtColor(0, 255, 0)
            g.fillRect(0, 0, width, height)
            g.dispose()
        }
        ImageIO.write(img, "png", File(project, "m.png"))

        var content by mutableStateOf(json.encodeToString(MapData("m.png")))
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)

        val scene = ImageComposeScene(1200, 800, coroutineContext = Dispatchers.Unconfined) {
            MapViewer(project.path, content, { content = it }, {})
        }
        var time = 0L
        fun advanceFrames(count: Int = 4): Bitmap {
            var bmp: Bitmap? = null
            ui {
                repeat(count) {
                    time += 16_000_000L
                    bmp = Bitmap.makeFromImage(scene.render(time))
                }
            }
            return assertNotNull(bmp)
        }
        fun sendKey(
            key: Key,
            type: KeyEventType,
            isCtrl: Boolean = false,
            codePoint: Int = 0
        ) {
            ui {
                scene.sendKeyEvent(
                    KeyEvent(key, type, codePoint = codePoint, isCtrlPressed = isCtrl)
                )
            }
        }
        fun findNodeCenter(label: String): Offset? {
            var result: Offset? = null
            ui {
                fun flatten(node: SemanticsNode): List<SemanticsNode> =
                    listOf(node) + node.children.flatMap(::flatten)
                val all = scene.semanticsOwners.flatMap { flatten(it.unmergedRootSemanticsNode) }
                val match = all.firstOrNull { node ->
                    val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")
                    text == label || desc == label
                }
                result = match?.boundsInWindow?.center
            }
            return result
        }
        fun clickAt(pos: Offset) {
            ui {
                scene.sendPointerEvent(PointerEventType.Move, pos)
                scene.sendPointerEvent(
                    PointerEventType.Press,
                    pos,
                    buttons = PointerButtons(isPrimaryPressed = true),
                    button = PointerButton.Primary
                )
                scene.sendPointerEvent(
                    PointerEventType.Release,
                    pos,
                    buttons = PointerButtons(),
                    button = PointerButton.Primary
                )
            }
            advanceFrames(6)
        }

        try {
            // Wait until background map tile loading finishes
            val deadline = System.currentTimeMillis() + 15_000
            var base = measureGreen(advanceFrames(3))
            while (base.count < 1000 && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
                base = measureGreen(advanceFrames(2))
            }
            assertTrue(base.count >= 1000, "Map image should render green area, got ${base.count}")

            // 1. DM view: diagonal pan (W + D)
            sendKey(Key.W, KeyEventType.KeyDown)
            sendKey(Key.D, KeyEventType.KeyDown)
            val afterPan = measureGreen(advanceFrames(8))
            sendKey(Key.W, KeyEventType.KeyUp)
            sendKey(Key.D, KeyEventType.KeyUp)
            advanceFrames(2)
            assertTrue(afterPan.avgX < base.avgX - 20f, "Holding D should pan map left: ${afterPan.avgX} vs ${base.avgX}")
            assertTrue(afterPan.avgY > base.avgY + 20f, "Holding W should pan map down: ${afterPan.avgY} vs ${base.avgY}")

            // 2. DM view: zoom in (+) and reset (0)
            sendKey(Key.Plus, KeyEventType.KeyDown, codePoint = '+'.code)
            sendKey(Key.Plus, KeyEventType.KeyUp, codePoint = '+'.code)
            val afterZoom = measureGreen(advanceFrames(16))
            assertTrue(
                afterZoom.count > (base.count * 1.30f).toInt(),
                "Pressing + should zoom in: ${afterZoom.count} vs ${base.count}"
            )

            sendKey(Key.Zero, KeyEventType.KeyDown)
            sendKey(Key.Zero, KeyEventType.KeyUp)
            val afterReset = measureGreen(advanceFrames(16))
            assertTrue(abs(afterReset.avgX - base.avgX) < 5f, "Reset X: ${afterReset.avgX} vs ${base.avgX}")
            assertTrue(abs(afterReset.avgY - base.avgY) < 5f, "Reset Y: ${afterReset.avgY} vs ${base.avgY}")
            assertTrue(
                abs(afterReset.count - base.count) < (base.count * 0.08f).toInt(),
                "Reset zoom area: ${afterReset.count} vs ${base.count}"
            )

            // 3. Player Preview: pan, zoom, and Home reset
            sendKey(Key.P, KeyEventType.KeyDown, isCtrl = true)
            sendKey(Key.P, KeyEventType.KeyUp, isCtrl = true)
            advanceFrames(4)

            sendKey(Key.A, KeyEventType.KeyDown)
            val afterPreviewPan = measureGreen(advanceFrames(6))
            sendKey(Key.A, KeyEventType.KeyUp)
            assertTrue(
                afterPreviewPan.avgX > base.avgX + 15f,
                "Player Preview should pan on A: ${afterPreviewPan.avgX} vs ${base.avgX}"
            )

            sendKey(Key.Equals, KeyEventType.KeyDown)
            sendKey(Key.Equals, KeyEventType.KeyUp)
            val afterPreviewZoom = measureGreen(advanceFrames(16))
            assertTrue(
                afterPreviewZoom.count > (base.count * 1.30f).toInt(),
                "Player Preview should zoom on =: ${afterPreviewZoom.count} vs ${base.count}"
            )

            sendKey(Key.MoveHome, KeyEventType.KeyDown)
            sendKey(Key.MoveHome, KeyEventType.KeyUp)
            val afterPreviewReset = measureGreen(advanceFrames(16))
            assertTrue(abs(afterPreviewReset.avgX - base.avgX) < 5f, "Preview Home reset X")
            assertTrue(abs(afterPreviewReset.avgY - base.avgY) < 5f, "Preview Home reset Y")

            // Exit Player Preview
            sendKey(Key.Escape, KeyEventType.KeyDown)
            sendKey(Key.Escape, KeyEventType.KeyUp)
            advanceFrames(6)

            // 4. Open MapMarkerSidebar and focus search field: typing WASD must not pan the map
            val markersBtn = assertNotNull(findNodeCenter(strings.map.markers(0)), "Markers button should be visible")
            clickAt(markersBtn)
            advanceFrames(16)

            val searchField = assertNotNull(findNodeCenter(strings.map.searchMarkers), "Sidebar search field should be visible")
            clickAt(searchField)
            val beforeTyping = measureGreen(advanceFrames(4))

            for (key in listOf(Key.W, Key.A, Key.S, Key.D)) {
                sendKey(key, KeyEventType.KeyDown)
                advanceFrames(3)
                sendKey(key, KeyEventType.KeyUp)
            }
            val afterTyping = measureGreen(advanceFrames(4))
            assertTrue(
                abs(afterTyping.avgX - beforeTyping.avgX) < 1f && abs(afterTyping.avgY - beforeTyping.avgY) < 1f,
                "Typing WASD in sidebar search must not pan map: $beforeTyping -> $afterTyping"
            )

            // Escape from sidebar search returns focus to the map so arrow keys pan again
            sendKey(Key.Escape, KeyEventType.KeyDown)
            sendKey(Key.Escape, KeyEventType.KeyUp)
            advanceFrames(4)
            val beforeArrowPan = measureGreen(advanceFrames(2))
            sendKey(Key.DirectionRight, KeyEventType.KeyDown)
            val afterArrowPan = measureGreen(advanceFrames(8))
            sendKey(Key.DirectionRight, KeyEventType.KeyUp)
            advanceFrames(2)
            assertTrue(
                afterArrowPan.avgX < beforeArrowPan.avgX - 15f,
                "Arrow key should pan after leaving sidebar search: ${afterArrowPan.avgX} vs ${beforeArrowPan.avgX}"
            )
        } finally {
            ui { scene.close() }
            project.deleteRecursively()
        }
    }

    @OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
    @Test
    fun mapViewerZoomsOutWhilePanningAndKeepsNavAfterToolbarClick() {
        val project = Files.createTempDirectory("dmm_nav_zoom_test").toFile()
        val img = BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB).apply {
            val g = createGraphics()
            g.color = AwtColor(0, 255, 0)
            g.fillRect(0, 0, width, height)
            g.dispose()
        }
        ImageIO.write(img, "png", File(project, "m.png"))

        var content by mutableStateOf(json.encodeToString(MapData("m.png")))
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)

        val scene = ImageComposeScene(1200, 800, coroutineContext = Dispatchers.Unconfined) {
            MapViewer(project.path, content, { content = it }, {})
        }
        var time = 0L
        fun advanceFrames(count: Int = 4): Bitmap {
            var bmp: Bitmap? = null
            ui {
                repeat(count) {
                    time += 16_000_000L
                    bmp = Bitmap.makeFromImage(scene.render(time))
                }
            }
            return assertNotNull(bmp)
        }
        fun sendKey(key: Key, type: KeyEventType, codePoint: Int = 0) {
            ui {
                scene.sendKeyEvent(KeyEvent(key, type, codePoint = codePoint))
            }
        }
        fun findNodeCenter(label: String): Offset? {
            var result: Offset? = null
            ui {
                fun flatten(node: SemanticsNode): List<SemanticsNode> =
                    listOf(node) + node.children.flatMap(::flatten)
                val all = scene.semanticsOwners.flatMap { flatten(it.unmergedRootSemanticsNode) }
                val match = all.firstOrNull { node ->
                    val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    val desc = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")
                    text == label || desc == label
                }
                result = match?.boundsInWindow?.center
            }
            return result
        }
        fun clickAt(pos: Offset) {
            ui {
                scene.sendPointerEvent(PointerEventType.Move, pos)
                scene.sendPointerEvent(
                    PointerEventType.Press,
                    pos,
                    buttons = PointerButtons(isPrimaryPressed = true),
                    button = PointerButton.Primary
                )
                scene.sendPointerEvent(
                    PointerEventType.Release,
                    pos,
                    buttons = PointerButtons(),
                    button = PointerButton.Primary
                )
            }
            advanceFrames(6)
        }

        try {
            val deadline = System.currentTimeMillis() + 15_000
            var base = measureGreen(advanceFrames(3))
            while (base.count < 1000 && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
                base = measureGreen(advanceFrames(2))
            }
            assertTrue(base.count >= 1000, "Map image should render green area, got ${base.count}")

            // 1. Clicking toolbar zoom button must not break WASD / arrow-key navigation
            val zoomInBtn = assertNotNull(findNodeCenter("+"), "Toolbar + button should be visible")
            clickAt(zoomInBtn)
            val afterBtnZoom = measureGreen(advanceFrames(16))
            assertTrue(
                afterBtnZoom.count > (base.count * 1.25f).toInt(),
                "Toolbar + button should zoom in: ${afterBtnZoom.count} vs ${base.count}"
            )

            sendKey(Key.D, KeyEventType.KeyDown)
            val afterPanAfterToolbarClick = measureGreen(advanceFrames(8))
            sendKey(Key.D, KeyEventType.KeyUp)
            advanceFrames(4)
            assertTrue(
                afterPanAfterToolbarClick.avgX < afterBtnZoom.avgX - 15f,
                "WASD should still pan after clicking toolbar button: ${afterPanAfterToolbarClick.avgX} vs ${afterBtnZoom.avgX}"
            )

            // Reset to 1x center before simultaneous pan + zoom-out tests
            sendKey(Key.Zero, KeyEventType.KeyDown)
            sendKey(Key.Zero, KeyEventType.KeyUp)
            val resetStats = measureGreen(advanceFrames(16))

            // 2. Mouse-wheel zoom-out while holding D (panning) must zoom out AND keep panning
            sendKey(Key.D, KeyEventType.KeyDown)
            advanceFrames(3)
            ui {
                scene.sendPointerEvent(
                    eventType = PointerEventType.Scroll,
                    position = Offset(600f, 400f),
                    scrollDelta = Offset(0f, 2f)
                )
            }
            val afterWheelZoomOut = measureGreen(advanceFrames(14))
            sendKey(Key.D, KeyEventType.KeyUp)
            advanceFrames(2)
            assertTrue(
                afterWheelZoomOut.count < (resetStats.count * 0.78f).toInt(),
                "Mouse wheel zoom-out while holding D should shrink green area: ${afterWheelZoomOut.count} vs ${resetStats.count}"
            )
            assertTrue(
                afterWheelZoomOut.avgX < resetStats.avgX - 20f,
                "Holding D while zooming out with wheel should still pan left: ${afterWheelZoomOut.avgX} vs ${resetStats.avgX}"
            )

            // 3. Keyboard '-' zoom-out while holding A (including key-repeat) must zoom out AND keep panning
            sendKey(Key.Zero, KeyEventType.KeyDown)
            sendKey(Key.Zero, KeyEventType.KeyUp)
            val resetStats2 = measureGreen(advanceFrames(16))

            sendKey(Key.A, KeyEventType.KeyDown)
            advanceFrames(2)
            sendKey(Key.Minus, KeyEventType.KeyDown, codePoint = '-'.code)
            sendKey(Key.Minus, KeyEventType.KeyUp, codePoint = '-'.code)
            // Simulate OS key-repeat for held A right after pressing '-'
            advanceFrames(2)
            sendKey(Key.A, KeyEventType.KeyDown)
            val afterKeyZoomOut = measureGreen(advanceFrames(14))
            sendKey(Key.A, KeyEventType.KeyUp)
            advanceFrames(2)
            assertTrue(
                afterKeyZoomOut.count < (resetStats2.count * 0.80f).toInt(),
                "Pressing '-' while holding A should zoom out: ${afterKeyZoomOut.count} vs ${resetStats2.count}"
            )
            assertTrue(
                afterKeyZoomOut.avgX > resetStats2.avgX + 20f,
                "Holding A while pressing '-' should still pan right: ${afterKeyZoomOut.avgX} vs ${resetStats2.avgX}"
            )

            // 4. Shift+wheel horizontal scrollDelta.x while holding W must also zoom out (not zoom in)
            sendKey(Key.Zero, KeyEventType.KeyDown)
            sendKey(Key.Zero, KeyEventType.KeyUp)
            val resetStats3 = measureGreen(advanceFrames(16))

            sendKey(Key.W, KeyEventType.KeyDown)
            advanceFrames(2)
            ui {
                scene.sendPointerEvent(
                    eventType = PointerEventType.Scroll,
                    position = Offset(600f, 400f),
                    scrollDelta = Offset(2f, 0f)
                )
            }
            val afterShiftWheelZoomOut = measureGreen(advanceFrames(14))
            sendKey(Key.W, KeyEventType.KeyUp)
            advanceFrames(2)
            assertTrue(
                afterShiftWheelZoomOut.count < (resetStats3.count * 0.78f).toInt(),
                "Horizontal scrollDelta.x (Shift+wheel) while holding W should zoom out: ${afterShiftWheelZoomOut.count} vs ${resetStats3.count}"
            )
        } finally {
            ui { scene.close() }
            project.deleteRecursively()
        }
    }
}
