package de.luca.dungeon_master_manager

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.*
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapFog
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.ui.MapViewer
import de.luca.dungeon_master_manager.ui.map.*
import de.luca.dungeon_master_manager.ui.parseMapData
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Bitmap
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.test.*

class MapFogTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun covered() = FogMask.filled(4000f, 2000f, isCovered = true)
    private fun dot(x: Float, y: Float, reveal: Boolean = true) = FogStroke(listOf(Offset(x, y)), 0.05f, reveal)

    @Test
    fun oldMapsHaveNoFogAndStayUnchanged() {
        val old = """{"imagePath":"a.png"}"""
        val map = assertNotNull(parseMapData(json, old))
        assertNull(map.fog)
        assertEquals(old, json.encodeToString(map))
    }

    @Test
    fun maskKeepsMapAspectRatio() {
        assertEquals(2048 to 1024, covered().image.let { it.width to it.height })
    }

    @Test
    fun clickRevealsOnlyAroundThePointAndCanBeHiddenAgain() {
        val revealed = covered().withEdit(dot(0.5f, 0.5f))
        assertFalse(revealed.isCovered(0.5f, 0.5f))
        assertTrue(revealed.isCovered(0.57f, 0.5f))
        // The radius is relative to the width, so it spans twice the fraction of this map's height
        assertFalse(revealed.isCovered(0.5f, 0.57f))
        assertTrue(revealed.isCovered(0.5f, 0.63f))
        assertTrue(revealed.withEdit(dot(0.5f, 0.5f, reveal = false)).isCovered(0.5f, 0.5f))
    }

    @Test
    fun maskSurvivesSavingWithTheMap() {
        val mask = covered().withEdit(FogStroke(listOf(Offset(0.1f, 0.2f), Offset(0.8f, 0.2f)), 0.03f, true))
        val text = json.encodeToString(MapData("a.png", fog = MapFog(true, mask.encode())))
        val fog = assertNotNull(parseMapData(json, text)?.fog)
        assertTrue(fog.isEnabled)
        val loaded = assertNotNull(FogMask.decode(assertNotNull(fog.mask)))
        assertFalse(loaded.isCovered(0.45f, 0.2f))
        assertTrue(loaded.isCovered(0.45f, 0.8f))
    }

    @Test
    fun damagedMaskIsReportedAsNull() {
        assertNull(FogMask.decode("%%%"))
        assertNull(FogMask.decode("AAAA"))
    }

    @Test
    fun playersOnlySeeRevealedAndVisibleMarkers() {
        val markers = listOf(
            MapMarker("open", 0.5f, 0.5f, false),
            MapMarker("hidden", 0.5f, 0.5f, false, isHidden = true),
            MapMarker("fogged", 0.9f, 0.9f, false),
            MapMarker("fight", 0.5f, 0.5f, false, fightId = "1"),
            MapMarker("hiddenFight", 0.5f, 0.5f, false, isHidden = true, fightId = "1"),
            MapMarker("foggedFight", 0.9f, 0.9f, false, fightId = "1")
        )
        val mask = covered().withEdit(dot(0.5f, 0.5f))
        assertEquals(listOf("open"), playerVisibleMarkers(markers, true, mask).map { it.id })
        assertEquals(emptyList(), playerVisibleMarkers(markers, true, null))
        assertEquals(listOf("open", "fogged"), playerVisibleMarkers(markers, false, null).map { it.id })
        assertEquals(listOf("open", "fight"), playerVisibleMarkers(markers, true, mask, finishedFights = setOf("1")).map { it.id })
        assertEquals(emptyList(), playerVisibleMarkers(markers, true, null, finishedFights = setOf("1")))
        assertEquals(
            listOf("open", "fogged", "fight", "foggedFight"),
            playerVisibleMarkers(markers, false, null, finishedFights = setOf("1")).map { it.id }
        )
    }

    private fun renderFog(isPlayerPreview: Boolean): Bitmap {
        val mask = covered().withEdit(dot(0.5f, 0.5f))
        val scene = ImageComposeScene(400, 200) {
            Box(Modifier.fillMaxSize().background(Color.Red)) {
                MapFogCanvas(mask, { null }, isPlayerPreview)
            }
        }
        try {
            // Resources load asynchronously
            repeat(20) { scene.render(it * 16_000_000L); Thread.sleep(20) }
            return Bitmap.makeFromImage(scene.render(400_000_000L))
        } finally {
            scene.close()
        }
    }

    private fun red(color: Int) = (color shr 16) and 0xFF

    @Test
    fun previewHidesTheMapCompletelyWhereCovered() {
        val player = renderFog(isPlayerPreview = true)
        assertEquals(255, red(player.getColor(200, 100)))
        for (x in 0 until 400 step 7) for (y in 0 until 60 step 7) {
            assertTrue(red(player.getColor(x, y)) < 200, "map visible at $x,$y")
        }
        val dm = renderFog(isPlayerPreview = false)
        assertTrue(red(dm.getColor(20, 20)) > red(player.getColor(20, 20)) + 30)
    }

    /** Runs [drags] with one button each on a 400 x 200 map at zoom 2 and returns what was painted. */
    private fun paint(shape: FogShape, vararg drags: Pair<PointerButton, List<Offset>>): List<FogEdit> {
        val finished = mutableListOf<FogEdit>()
        val scene = ImageComposeScene(400, 200) {
            var live by remember { mutableStateOf<FogEdit?>(null) }
            MapFogCanvas(null, { live }, false)
            MapFogPaintOverlay(FogTool.REVEAL, shape, 20f, 400f, 200f, { 2f }, { live = it }, { finished += it })
        }
        try {
            scene.render(0)
            fun send(type: PointerEventType, position: Offset, button: PointerButton, down: Boolean) {
                scene.sendPointerEvent(
                    type, position,
                    buttons = PointerButtons(
                        isPrimaryPressed = down && button == PointerButton.Primary,
                        isTertiaryPressed = down && button == PointerButton.Tertiary
                    ),
                    button = button.takeIf { type != PointerEventType.Move }
                )
                scene.render()
            }
            for ((button, path) in drags) {
                send(PointerEventType.Move, path.first(), button, false)
                send(PointerEventType.Press, path.first(), button, true)
                path.drop(1).forEach { send(PointerEventType.Move, it, button, true) }
                send(PointerEventType.Release, path.last(), button, false)
            }
        } finally {
            scene.close()
        }
        return finished
    }

    @Test
    fun draggingThePrimaryButtonPaintsOneStroke() {
        val path = listOf(Offset(100f, 100f), Offset(200f, 100f), Offset(300f, 100f))
        val stroke = paint(FogShape.BRUSH, PointerButton.Tertiary to path, PointerButton.Primary to path).single()
        assertIs<FogStroke>(stroke)
        assertEquals(Offset(0.25f, 0.5f), stroke.points.first())
        assertEquals(Offset(0.75f, 0.5f), stroke.points.last())
        assertEquals(0.025f, stroke.radius)
    }

    @Test
    fun draggingARectangleKeepsItsCornersAndStopsAtTheMapEdge() {
        val edits = paint(
            FogShape.RECTANGLE,
            PointerButton.Primary to listOf(Offset(300f, 150f), Offset(200f, 100f), Offset(100f, 50f)),
            PointerButton.Primary to listOf(Offset(200f, 100f), Offset(500f, 300f))
        )
        assertEquals(
            listOf<FogEdit>(
                FogRectangle(Offset(0.75f, 0.75f), Offset(0.25f, 0.25f), true),
                FogRectangle(Offset(0.5f, 0.5f), Offset(1f, 1f), true)
            ),
            edits
        )
    }

    @Test
    fun clickingWithTheRectangleToolPaintsNothing() {
        assertEquals(emptyList(), paint(FogShape.RECTANGLE, PointerButton.Primary to listOf(Offset(200f, 100f))))
    }

    @Test
    fun rectangleChangesExactlyItsAreaInAnyDragDirection() {
        val forward = FogRectangle(Offset(0.2f, 0.3f), Offset(0.6f, 0.7f), true)
        for (rectangle in listOf(forward, forward.copy(start = forward.end, end = forward.start))) {
            val mask = covered().withEdit(rectangle)
            for ((x, y) in listOf(0.21f to 0.31f, 0.59f to 0.69f, 0.21f to 0.69f)) assertFalse(mask.isCovered(x, y))
            for ((x, y) in listOf(0.19f to 0.5f, 0.61f to 0.5f, 0.4f to 0.29f, 0.4f to 0.71f)) assertTrue(mask.isCovered(x, y))
            assertTrue(mask.withEdit(rectangle.copy(isReveal = false)).isCovered(0.4f, 0.5f))
        }
    }

    @Test
    fun historyUndoesAndRedoesInOrder() {
        val history = FogHistory()
        assertFalse(history.canUndo)
        history.record(null)
        history.record("a")
        // Current mask is "b"
        assertEquals("a", history.undo("b"))
        assertNull(history.undo("a"))
        assertFalse(history.canUndo)
        assertEquals("a", history.redo(null))
        assertEquals("b", history.redo("a"))
        assertFalse(history.canRedo)
    }

    @Test
    fun paintingAfterUndoDropsTheRedoSteps() {
        val history = FogHistory()
        history.record(null)
        history.undo("a")
        history.record(null)
        assertFalse(history.canRedo)
        assertTrue(history.canUndo)
    }

    @Test
    fun historyForgetsTheOldestStepsFirst() {
        val history = FogHistory(limit = 2)
        listOf("a", "b", "c").forEach { history.record(it) }
        assertEquals("c", history.undo("d"))
        assertEquals("b", history.undo("c"))
        assertFalse(history.canUndo)
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun shortcutsWorkOnAnOpenMapWithoutClickingItFirst() {
        val project = Files.createTempDirectory("dmm_fog_test").toFile()
        ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB), "png", File(project, "m.png"))
        var content by mutableStateOf(json.encodeToString(MapData("m.png")))
        fun fog() = json.decodeFromString<MapData>(content).fog
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)

        val scene = ImageComposeScene(1200, 800, coroutineContext = Dispatchers.Unconfined) {
            MapViewer(project.path, content, { content = it }, {})
        }
        var time = 0L
        fun settle() = repeat(5) {
            ui { time += 16_000_000L; scene.render(time) }
            Thread.sleep(10)
        }
        fun press(key: Key, isShift: Boolean = false) {
            ui { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = true, isShiftPressed = isShift)) }
            settle()
        }
        fun drag() {
            fun send(type: PointerEventType, position: Offset, isDown: Boolean) = ui {
                scene.sendPointerEvent(
                    type, position,
                    buttons = PointerButtons(isPrimaryPressed = isDown),
                    button = PointerButton.Primary.takeIf { type != PointerEventType.Move }
                )
            }
            send(PointerEventType.Move, Offset(550f, 380f), false)
            send(PointerEventType.Press, Offset(550f, 380f), true)
            send(PointerEventType.Move, Offset(650f, 420f), true)
            send(PointerEventType.Release, Offset(650f, 420f), false)
            settle()
        }

        try {
            settle()
            press(Key.F, isShift = true)
            assertEquals(MapFog(isEnabled = true), fog())

            press(Key.R)
            press(Key.R, isShift = true)
            // The map image loads in the background, and nothing can be painted before
            val deadline = System.currentTimeMillis() + 15_000
            while (fog()?.mask == null && System.currentTimeMillis() < deadline) drag()
            val painted = assertNotNull(fog()?.mask)
            assertFalse(assertNotNull(FogMask.decode(painted)).isCovered(0.5f, 0.5f))

            press(Key.Z)
            assertNull(fog()?.mask)
            press(Key.Y)
            assertEquals(painted, fog()?.mask)

            press(Key.P)
            press(Key.Z)
            assertEquals(painted, fog()?.mask, "the preview must not change the fog")
            press(Key.P)
            press(Key.Z)
            assertNull(fog()?.mask)
        } finally {
            ui { scene.close() }
            project.deleteRecursively()
        }
    }

    @Test
    fun paintedMaskStaysSmall() {
        var mask = FogMask.filled(2048f, 2048f, isCovered = true)
        val random = kotlin.random.Random(1)
        repeat(60) {
            val points = List(12) { Offset(random.nextFloat(), random.nextFloat()) }
            mask = mask.withEdit(FogStroke(points, 0.01f + random.nextFloat() * 0.04f, it % 3 != 0))
        }
        assertTrue(mask.encode().length < 2_000_000)
    }
}
