package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.ui.map.MarkerIconCache
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import de.luca.dungeon_master_manager.data.DefaultMarkerIcons
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.FinishedFight
import de.luca.dungeon_master_manager.data.FinishedFights
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.ui.MapViewer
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
    private var time = 0L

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
                PreparedEncounter(
                    name = "Ambush",
                    members = listOf(PreparedMember("g1", name = "Goblin", count = 2)),
                    notes = "Trap"
                )
            )!!
            boss = prepared.save(
                PreparedEncounter(
                    name = "Boss",
                    members = listOf(PreparedMember("b1", name = "Dragon", count = 1))
                )
            )!!
        }

        content = Json.encodeToString(
            MapData(
                "m.png",
                listOf(
                    MapMarker(
                        "ambush",
                        0.5f,
                        0.5f,
                        isEntityLinked = false,
                        title = "Old name",
                        iconFileName = DefaultMarkerIcons.FIGHT_ICON,
                        fightId = ambush.id
                    ),
                    MapMarker(
                        "missing",
                        0.25f,
                        0.5f,
                        isEntityLinked = false,
                        title = "Missing",
                        iconFileName = DefaultMarkerIcons.FIGHT_ICON,
                        fightId = "unknown-id"
                    )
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
        settle()
    }

    @AfterTest
    fun closeMap() {
        ui { scene.close() }
        project.deleteRecursively()
    }

    private fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)

    private fun settle(frames: Int = 5) = repeat(frames) {
        ui { time += 16_000_000L; scene.render(time) }
        Thread.sleep(10)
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
            settle()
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
        fun send(type: PointerEventType, isDown: Boolean) = ui {
            scene.sendPointerEvent(
                type, position,
                buttons = PointerButtons(
                    isPrimaryPressed = isDown && button == PointerButton.Primary,
                    isSecondaryPressed = isDown && button == PointerButton.Secondary
                ),
                button = button.takeIf { type != PointerEventType.Move }
            )
        }
        send(PointerEventType.Move, false)
        send(PointerEventType.Press, true)
        send(PointerEventType.Release, false)
        settle()
    }

    private fun click(text: String) = click(nodes().first { it.label() == text }.boundsInWindow.center)

    @Test
    fun clickingFightOpensEncounter() {
        val before = content
        click(ambushMarker)
        assertEquals(listOf(ambush.id), openedFights.map { it.encounterId })
        assertEquals(before, content)
    }

    @Test
    fun clickingUnknownFightOpensMarkerDialog() {
        val before = content
        click(unknownMarker)
        assertTrue(openedFights.isEmpty())
        waitFor("Save Marker")
        assertEquals(before, content)
    }

    @Test
    fun hoveringFightShowsCurrentNameMembersAndNotes() {
        val before = content
        move(ambushMarker)
        waitFor("Ambush")
        assertTrue(isShown("2 × Goblin"))
        assertTrue(isShown("Trap"))
        assertFalse(isShown("Old name"))
        assertEquals(before, content)
    }

    @Test
    fun plannedFightIsHiddenInPlayerPreview() {
        val before = content
        press(Key.P, isCtrl = true)
        waitFor("Exit preview (Esc)")
        click(ambushMarker)
        assertTrue(openedFights.isEmpty())
        assertFalse(isShown("Ambush"))
        assertFalse(isShown("Save Marker"))
        assertEquals(before, content)
    }

    @Test
    fun markerDialogCanAddPlannedFight() {
        click(Offset(800f, 500f), PointerButton.Secondary)
        waitFor("Add Pin here")
        click("Add Pin here")
        waitFor("Planned fight")
        click("Planned fight")
        waitFor("Search fight...")
        click("Search fight...")
        waitFor("Ambush")
        click("Ambush")
        click("Save Marker")

        val markers = Json.decodeFromString<MapData>(content).markers
        assertEquals(3, markers.size)
        val added = markers.last()
        assertEquals(ambush.id, added.fightId)
        assertEquals("Ambush", added.title)
        assertEquals(DefaultMarkerIcons.FIGHT_ICON, added.iconFileName)
        assertFalse(added.isEntityLinked)
        assertNull(added.entityId)
        assertNull(added.notes)
    }

    @Test
    fun markerDialogDoesNotSavePlannedFightWithoutSelection() {
        val before = content
        click(Offset(800f, 500f), PointerButton.Secondary)
        waitFor("Add Pin here")
        click("Add Pin here")
        waitFor("Planned fight")
        click("Planned fight")
        waitFor("Save Marker")
        click("Save Marker")

        assertEquals(before, content)
        assertTrue(isShown("Save Marker"))
    }

    @Test
    fun untickingPlannedFightOnExistingMarkerSavesNormalPinWithoutIcon() {
        click(ambushMarker, PointerButton.Secondary)
        waitFor("Edit")
        click("Edit")
        waitFor("Planned fight")
        click("Planned fight")
        click("Save Marker")

        val updated = Json.decodeFromString<MapData>(content).markers.first { it.id == "ambush" }
        assertNull(updated.fightId)
        assertNull(updated.iconFileName)
        assertFalse(updated.isEntityLinked)
    }

    private fun openSidebar() {
        click("Markers (2)")
        waitFor("Map Markers")
        // Wait for the slide-in animation so sidebar buttons are at their final positions
        settle(25)
    }

    @Test
    fun placingFightFromSidebarAddsMarkerWithoutDialog() {
        openSidebar()
        waitFor("Not on this map")
        assertTrue(isShown("Boss"))
        click("Place")
        waitFor("Click Map to Place")
        click(Offset(800f, 500f))
        waitFor("Add Pin")

        assertFalse(isShown("Save Marker"))
        val markers = Json.decodeFromString<MapData>(content).markers
        assertEquals(3, markers.size)
        val added = markers.last()
        assertEquals(boss.id, added.fightId)
        assertEquals("Boss", added.title)
        assertEquals(DefaultMarkerIcons.FIGHT_ICON, added.iconFileName)
        assertFalse(isShown("Place"))
    }

    @Test
    fun cancellingPlaceFightRestoresNormalAddPinHere() {
        openSidebar()
        waitFor("Place")
        click("Place")
        waitFor("Click Map to Place")
        click("Click Map to Place")
        waitFor("Add Pin")
        click(Offset(800f, 500f), PointerButton.Secondary)
        waitFor("Add Pin here")
        click("Add Pin here")
        waitFor("Save Marker")
        assertTrue(isShown("Marker Title"))
    }

    @Test
    fun pinsFilterShowsNoFights() {
        openSidebar()
        waitFor("Fights (2)")
        assertTrue(isShown("Ambush"))
        click("Pins (0)")
        assertFalse(isShown("Ambush"))
        assertFalse(isShown("Not on this map"))
        assertTrue(isShown("No markers match your search."))
    }

    @Test
    fun planFightHerePlacesNewMarkersWithoutLosingPreviousOnes() {
        click(Offset(800f, 500f), PointerButton.Secondary)
        waitFor("Plan fight here")
        click("Plan fight here")

        assertEquals(1, openedFights.size)
        val onSaved = assertNotNull(openedFights.single().onSaved)
        val first = PreparedEncounter("First", emptyList())
        val second = PreparedEncounter("Second", emptyList())
        ui { onSaved(first) }
        settle()
        ui { onSaved(second) }
        settle()

        val markers = Json.decodeFromString<MapData>(content).markers
        assertEquals(4, markers.size)
        assertTrue(markers.any { it.id == "ambush" })
        assertTrue(markers.any { it.id == "missing" })
        assertTrue(markers.any { it.fightId == first.id && it.title == "First" && it.iconFileName == DefaultMarkerIcons.FIGHT_ICON })
        assertTrue(markers.any { it.fightId == second.id && it.title == "Second" && it.iconFileName == DefaultMarkerIcons.FIGHT_ICON })
    }

    private fun finishAmbush(): File {
        val log = File(project, "Fights/2026-12-23 Ambush.md").apply {
            parentFile.mkdirs()
            writeText("The bridge is gone")
        }
        runBlocking {
            FinishedFights.of(project.path).record(
                FinishedFight(ambush.id, ambush.name, "2026-12-23", "Fights/${log.name}")
            )
        }
        settle()
        return log
    }

    @Test
    fun finishedFightShowsLogInHoverAndBehindShowNotesInPlayerPreview() {
        finishAmbush()

        move(ambushMarker)
        waitFor("Fought on 2026-12-23")
        waitFor("The bridge is gone")

        press(Key.P, isCtrl = true)
        waitFor("Exit preview (Esc)")
        click(ambushMarker)
        waitFor("Ambush")
        assertFalse(isShown("The bridge is gone"))
        click("Show notes")
        waitFor("The bridge is gone")
    }

    /** Colors within the icon of [marker]. */
    private fun colorsAt(marker: Offset): Set<Int> {
        var colors = emptySet<Int>()
        ui {
            time += 16_000_000L
            val pixels = scene.render(time).toComposeImageBitmap().toPixelMap()
            colors = (-12..12).flatMap { x -> (-12..12).map { y -> pixels[marker.x.toInt() + x, marker.y.toInt() + y].toArgb() } }.toSet()
        }
        return colors
    }

    @Test
    fun finishedFightHasAnotherBackgroundUntilItIsPlannedAgain() {
        val red = 0xFF991B1B.toInt()
        val gray = 0xFF475569.toInt()
        settle(20)
        assertEquals(true to false, colorsAt(ambushMarker).let { (red in it) to (gray in it) })

        finishAmbush()
        settle(20)
        System.getenv("SCREENSHOT")?.let { path -> ui { File(path).writeBytes(scene.render(time).encodeToData()!!.bytes) } }
        assertEquals(false to true, colorsAt(ambushMarker).let { (red in it) to (gray in it) })
        assertTrue(red in colorsAt(unknownMarker))

        click(ambushMarker, PointerButton.Secondary)
        waitFor("Mark as planned")
        click("Mark as planned")
        settle(20)
        assertTrue(red in colorsAt(ambushMarker))
        assertTrue(DefaultMarkerIcons.FINISHED_FIGHT_ICON !in content)
    }

    @Test
    fun markAsPlannedHidesFightFromPlayersAndKeepsLog() {
        val log = finishAmbush()

        click(ambushMarker, PointerButton.Secondary)
        waitFor("Mark as planned")
        click("Mark as planned")

        press(Key.P, isCtrl = true)
        waitFor("Exit preview (Esc)")
        click(ambushMarker)
        assertFalse(isShown("Ambush"))
        assertTrue(log.isFile)
    }

    @Test
    fun finishedFightWithDeletedEncounterStillOpensFight() {
        finishAmbush()
        PreparedEncounters.of(project.path).delete(ambush.name)
        settle()

        click(ambushMarker)
        assertEquals(listOf(ambush.id), openedFights.map { it.encounterId })
        assertFalse(isShown("Save Marker"))
    }

    private fun drag(from: Offset, to: Offset, steps: Int = 5) {
        ui {
            scene.sendPointerEvent(PointerEventType.Move, from, buttons = PointerButtons())
            scene.sendPointerEvent(
                PointerEventType.Press,
                from,
                buttons = PointerButtons(isPrimaryPressed = true),
                button = PointerButton.Primary
            )
            for (step in 1..steps) {
                val fraction = step.toFloat() / steps
                val pos = Offset(
                    from.x + (to.x - from.x) * fraction,
                    from.y + (to.y - from.y) * fraction
                )
                scene.sendPointerEvent(
                    PointerEventType.Move,
                    pos,
                    buttons = PointerButtons(isPrimaryPressed = true)
                )
            }
            scene.sendPointerEvent(
                PointerEventType.Release,
                to,
                buttons = PointerButtons(),
                button = PointerButton.Primary
            )
        }
        settle()
    }

    @Test
    fun draggingMarkerMovesItWithoutOpening() {
        val beforeMarkers = Json.decodeFromString<MapData>(content).markers
        val beforeAmbush = beforeMarkers.first { it.id == "ambush" }
        val beforeMissing = beforeMarkers.first { it.id == "missing" }

        val target = Offset(700f, 450f)
        drag(ambushMarker, target)

        val afterMarkers = Json.decodeFromString<MapData>(content).markers
        val afterAmbush = afterMarkers.first { it.id == "ambush" }
        val afterMissing = afterMarkers.first { it.id == "missing" }
        assertEquals(beforeMissing, afterMissing)
        assertTrue(afterAmbush.x > 0.5f, "Expected x > 0.5, got ${afterAmbush.x}")
        assertTrue(afterAmbush.y > 0.5f, "Expected y > 0.5, got ${afterAmbush.y}")
        assertEquals(beforeAmbush.copy(x = afterAmbush.x, y = afterAmbush.y), afterAmbush)
        assertTrue(openedFights.isEmpty())

        click(target)
        assertEquals(listOf(ambush.id), openedFights.map { it.encounterId })
    }

    @Test
    fun smallMoveOnMarkerCountsAsClick() {
        val before = content
        drag(ambushMarker, ambushMarker + Offset(2f, 0f), steps = 2)
        assertEquals(listOf(ambush.id), openedFights.map { it.encounterId })
        assertEquals(before, content)
    }
}
