package de.luca.dungeon_master_manager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.ui.MapViewer
import de.luca.dungeon_master_manager.ui.map.MarkerIconCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(InternalComposeUiApi::class)
class MapFightTest {
    private lateinit var project: File
    private lateinit var scene: ImageComposeScene
    private lateinit var ambush: PreparedEncounter
    private lateinit var boss: PreparedEncounter
    private var content by mutableStateOf("")
    private val openedFights = mutableListOf<FightRequest>()

    private val ambushMarker = Offset(600f, 400f)
    private val unknownMarker = Offset(384f, 400f)

    @BeforeTest
    fun openMap() {
        project = Files.createTempDirectory("dmm_map_fight_test").toFile()
        ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB), "png", File(project, "m.png"))

        val prepared = PreparedEncounters.of(project.path)
        runBlocking {
            prepared.load()
            ambush = prepared.save(
                PreparedEncounter("Ambush", listOf(PreparedMember("g1", name = "Goblin", count = 2)), notes = "Trap")
            )!!
            boss = prepared.save(
                PreparedEncounter("Boss", listOf(PreparedMember("b1", name = "Dragon", count = 1)))
            )!!
        }

        content = Json.encodeToString(
            MapData(
                "m.png",
                listOf(
                    MapMarker("ambush", 0.5f, 0.5f, isEntityLinked = false, title = "Old name", iconFileName = DefaultMarkerIcons.FIGHT_ICON, fightId = ambush.id),
                    MapMarker("missing", 0.25f, 0.5f, isEntityLinked = false, title = "Missing", iconFileName = DefaultMarkerIcons.FIGHT_ICON, fightId = "unknown-id")
                )
            )
        )
        DefaultMarkerIcons.ensureDefaultIcons(MarkerIconCache.iconsDir)
        scene = ImageComposeScene(1200, 800, coroutineContext = Dispatchers.Unconfined) {
            MapViewer(
                projectPath = project.path,
                content = content,
                onContentChange = { content = it },
                onOpenEntityPopout = {},
                onOpenFight = { openedFights += it }
            )
        }
        waitFor("Preview as player")
        settle(5)
    }

    @AfterTest
    fun closeMap() {
        ui { scene.close() }
        project.deleteRecursively()
    }

    private fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)

    private fun settle(frames: Int = 3) {
        repeat(frames) {
            ui { scene.render(System.nanoTime()) }
            Thread.sleep(5)
        }
    }

    private fun nodes(): List<SemanticsNode> {
        fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
        var found = emptyList<SemanticsNode>()
        ui { found = scene.semanticsOwners.flatMap { flatten(it.unmergedRootSemanticsNode) } }
        return found
    }

    private fun SemanticsNode.label() =
        config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")

    private fun isShown(text: String) = nodes().any { it.label()?.contains(text) == true }

    private fun waitFor(text: String) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!isShown(text)) {
            assertTrue(System.currentTimeMillis() < deadline, "'$text' did not appear, only: ${nodes().mapNotNull { it.label() }}")
            settle(2)
            Thread.sleep(5)
        }
    }

    private fun press(key: Key, isCtrl: Boolean = false) {
        ui { scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isCtrlPressed = isCtrl)) }
        settle()
    }

    private fun move(position: Offset) {
        ui {
            scene.sendPointerEvent(PointerEventType.Move, position - Offset(1f, 0f), buttons = PointerButtons())
            scene.sendPointerEvent(PointerEventType.Move, position, buttons = PointerButtons())
        }
        settle()
    }

    private fun click(position: Offset, button: PointerButton = PointerButton.Primary) {
        val pressed = PointerButtons(isPrimaryPressed = button == PointerButton.Primary, isSecondaryPressed = button == PointerButton.Secondary)
        ui { scene.sendPointerEvent(PointerEventType.Move, position, buttons = PointerButtons()) }
        settle(2)
        ui { scene.sendPointerEvent(PointerEventType.Press, position, buttons = pressed, button = button) }
        settle(2)
        ui { scene.sendPointerEvent(PointerEventType.Release, position, buttons = PointerButtons(), button = button) }
        settle(4)
    }

    private fun click(text: String) = click(nodes().first { it.label() == text }.boundsInWindow.center)

    private fun drag(from: Offset, to: Offset, steps: Int = 4) {
        ui {
            scene.sendPointerEvent(PointerEventType.Move, from, buttons = PointerButtons())
            scene.sendPointerEvent(PointerEventType.Press, from, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            for (step in 1..steps) {
                val f = step.toFloat() / steps
                scene.sendPointerEvent(PointerEventType.Move, Offset(from.x + (to.x - from.x) * f, from.y + (to.y - from.y) * f), buttons = PointerButtons(isPrimaryPressed = true))
            }
            scene.sendPointerEvent(PointerEventType.Release, to, buttons = PointerButtons(), button = PointerButton.Primary)
        }
        settle()
    }

    private fun finishAmbush(): File {
        val log = File(project, "Fights/2026-12-23 Ambush.md").apply {
            parentFile.mkdirs()
            writeText("The bridge is gone")
        }
        runBlocking {
            FinishedFights.of(project.path).record(FinishedFight(ambush.id, ambush.name, "2026-12-23", "Fights/${log.name}"))
        }
        settle()
        return log
    }

    private fun colorsAt(marker: Offset): Set<Int> {
        var colors = emptySet<Int>()
        ui {
            val pixels = scene.render(System.nanoTime()).toComposeImageBitmap().toPixelMap()
            colors = (-12..12).flatMap { x -> (-12..12).map { y -> pixels[marker.x.toInt() + x, marker.y.toInt() + y].toArgb() } }.toSet()
        }
        return colors
    }

    @Test
    fun hoverClickDragAndUnknownFightMarkerBehavior() {
        move(ambushMarker)
        waitFor("Ambush")
        assertTrue(isShown("2 × Goblin") && isShown("Trap") && !isShown("Old name"))

        // Small jitter counts as click
        drag(ambushMarker, ambushMarker + Offset(2f, 0f), steps = 2)
        assertEquals(listOf(ambush.id), openedFights.map { it.encounterId })

        // Dragging moves marker without opening, then clicking at new spot opens it
        val target = Offset(700f, 450f)
        drag(ambushMarker, target)
        val moved = Json.decodeFromString<MapData>(content).markers.first { it.id == "ambush" }
        assertTrue(moved.x > 0.5f && moved.y > 0.5f)
        assertEquals(1, openedFights.size)
        click(target)
        assertEquals(2, openedFights.size)

        // Unknown fight opens marker dialog instead of fight
        click(unknownMarker)
        waitFor("Save Marker")
        assertEquals(2, openedFights.size)
    }

    @Test
    fun playerPreviewAndFinishedFightIconAndLogFlow() {
        val red = 0xFF991B1B.toInt()
        val gray = 0xFF475569.toInt()
        // Wait for async SVG icon load
        val deadline = System.currentTimeMillis() + 5_000
        while (red !in colorsAt(ambushMarker) && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(true to false, colorsAt(ambushMarker).let { (red in it) to (gray in it) })

        // Planned fight is hidden in Player Preview
        press(Key.P, isCtrl = true)
        waitFor("Exit preview (Esc)")
        click(ambushMarker)
        assertTrue(openedFights.isEmpty() && !isShown("Ambush"))
        press(Key.P, isCtrl = true)
        waitFor("Preview as player")

        // Finished fight changes icon to gray and shows log behind Show notes in Player Preview
        val log = finishAmbush()
        val deadline2 = System.currentTimeMillis() + 5_000
        while (gray !in colorsAt(ambushMarker) && System.currentTimeMillis() < deadline2) Thread.sleep(10)
        assertEquals(false to true, colorsAt(ambushMarker).let { (red in it) to (gray in it) })

        press(Key.P, isCtrl = true)
        waitFor("Exit preview (Esc)")
        click(ambushMarker)
        waitFor("Ambush")
        assertFalse(isShown("The bridge is gone"))
        click("Show notes")
        waitFor("The bridge is gone")
        press(Key.P, isCtrl = true)
        waitFor("Preview as player")

        // Mark as planned restores red icon and keeps log
        click(ambushMarker, PointerButton.Secondary)
        waitFor("Mark as planned")
        click("Mark as planned")
        settle(5)
        assertTrue(red in colorsAt(ambushMarker))
        assertTrue(log.isFile)
    }

    @Test
    fun markerDialogAddEditUntickAndPlanFightHere() {
        // Add planned fight via right-click -> Add Pin here
        click(Offset(800f, 500f), PointerButton.Secondary)
        waitFor("Add Pin here")
        click("Add Pin here")
        waitFor("Planned fight")
        click("Planned fight")
        click("Save Marker") // cannot save without choosing an encounter
        assertTrue(isShown("Save Marker"))
        click("Search fight...")
        waitFor("Ambush")
        click("Ambush")
        click("Save Marker")
        assertEquals(3, Json.decodeFromString<MapData>(content).markers.size)

        // Unticking Planned fight on existing marker turns it into a normal pin
        click(ambushMarker, PointerButton.Secondary)
        waitFor("Edit")
        click("Edit")
        waitFor("Planned fight")
        click("Planned fight")
        click("Save Marker")
        val updated = Json.decodeFromString<MapData>(content).markers.first { it.id == "ambush" }
        assertNull(updated.fightId)
        assertNull(updated.iconFileName)

        // Plan fight here places multiple saved fights without losing previous markers
        click(Offset(900f, 500f), PointerButton.Secondary)
        waitFor("Plan fight here")
        click("Plan fight here")
        val onSaved = assertNotNull(openedFights.single().onSaved)
        ui { onSaved(PreparedEncounter("First", emptyList())) }
        settle()
        ui { onSaved(PreparedEncounter("Second", emptyList())) }
        settle()
        assertEquals(5, Json.decodeFromString<MapData>(content).markers.size)
    }

    @Test
    fun sidebarFilterAndPlaceFightWorks() {
        click("Markers (2)")
        waitFor("Map Markers")
        settle(20)
        waitFor("Not on this map")
        assertTrue(isShown("Boss"))

        // Pins filter hides fights
        click("Pins (0)")
        assertFalse(isShown("Ambush"))
        assertFalse(isShown("Not on this map"))
        click("All (2)")
        waitFor("Place")

        // Place fight from sidebar without opening dialog
        click("Place")
        waitFor("Click Map to Place")
        click(Offset(800f, 500f))
        waitFor("Add Pin")
        assertFalse(isShown("Save Marker"))
        assertEquals(3, Json.decodeFromString<MapData>(content).markers.size)
        assertEquals(boss.id, Json.decodeFromString<MapData>(content).markers.last().fightId)
    }
}
