package de.luca.dungeon_master_manager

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
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.ui.MapViewer
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.test.*

@OptIn(InternalComposeUiApi::class)
class PlayerMarkerCardTest {
    private lateinit var project: File
    private lateinit var scene: ImageComposeScene
    private var content by mutableStateOf("")
    private val openedPopouts = mutableListOf<String>()
    private var time = 0L

    private val entityMarker = Offset(600f, 400f)
    private val plainMarker = Offset(384f, 400f)

    @BeforeTest
    fun openMap() {
        project = Files.createTempDirectory("dmm_player_card_test").toFile()
        ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB), "png", File(project, "m.png"))
        File(project, "NPCs").mkdirs()
        File(project, "NPCs/mira.md").writeText("# Plan\nMira is **secretly** a spy")

        val entities = EntityViewModel(project.path, null)
        val entityId = runBlocking {
            entities.addEntity(false, "Mira", "NPC", null, "NPCs/mira.md")
            withTimeout(10_000) { entities.projectEntities.first { it.isNotEmpty() }.single().id }
        }
        entities.dispose()

        content = Json.encodeToString(
            MapData(
                "m.png",
                listOf(
                    MapMarker("entity", 0.5f, 0.5f, isEntityLinked = true, entityId = entityId),
                    MapMarker("plain", 0.25f, 0.5f, isEntityLinked = false, title = "Old well", notes = "Trap inside")
                )
            )
        )
        scene = ImageComposeScene(1200, 800, coroutineContext = Dispatchers.Unconfined) {
            MapViewer(project.path, content, { content = it }, { openedPopouts += it })
        }
        waitFor("Preview as player")
        press(Key.P, isCtrl = true)
        waitFor("Exit preview (Esc)")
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

    private fun click(text: String) = click(nodes().first { it.label() == text }.boundsInRoot.center)

    @Test
    fun entityIsShownWithoutItsNotesUntilTheyAreRequested() {
        click(entityMarker)
        waitFor("Mira")
        assertTrue(isShown("NPC"))
        assertFalse(isShown("spy"))

        click("Show notes")
        waitFor("Mira is secretly a spy")
        click("Hide notes")
        assertFalse(isShown("spy"))
        assertEquals(emptyList(), openedPopouts, "the entity window shows the notes of the DM")
    }

    @Test
    fun notesAreHiddenAgainForTheNextMarkerAndTheNextClick() {
        click(entityMarker)
        click("Show notes")
        click(plainMarker)
        waitFor("Old well")
        assertFalse(isShown("Mira"))
        assertFalse(isShown("Trap inside"))

        click("Show notes")
        waitFor("Trap inside")
        click(plainMarker)
        assertFalse(isShown("Old well"), "a second click closes the card")
        click(plainMarker)
        waitFor("Old well")
        assertFalse(isShown("Trap inside"))
    }

    @Test
    fun markersCanNotBeEditedInThePreview() {
        val before = content
        click(plainMarker)
        assertFalse(isShown("Save Marker"))
        click(plainMarker, PointerButton.Secondary)
        assertFalse(isShown("Delete"))
        click(Offset(700f, 480f), PointerButton.Secondary)
        assertFalse(isShown("Add Pin here"))
        assertEquals(before, content)
    }

    @Test
    fun escapeClosesTheCardBeforeThePreview() {
        click(entityMarker)
        waitFor("Mira")
        press(Key.Escape)
        assertFalse(isShown("Mira"))
        assertTrue(isShown("Exit preview (Esc)"))

        click(entityMarker)
        waitFor("Mira")
        click("Close")
        assertFalse(isShown("Mira"))
        press(Key.Escape)
        assertTrue(isShown("Preview as player"), "Esc must still work after the close button is gone")
    }
}
