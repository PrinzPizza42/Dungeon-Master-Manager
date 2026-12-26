package de.luca.dungeon_master_manager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapNotes
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.TextNote
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.MapViewer
import de.luca.dungeon_master_manager.ui.map.MapNoteTool
import de.luca.dungeon_master_manager.ui.map.PlayerTempMapNotesStore
import de.luca.dungeon_master_manager.ui.mapNoteToolHotkey
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.*

class MapNotesUiTest {
    private val json = Json { ignoreUnknownKeys = true }

    @AfterTest
    fun tearDown() {
        PlayerTempMapNotesStore.clearAll()
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
    }

    @Test
    fun mapNoteToolHotkeyMapsExpectedKeysAndIgnoresPanAndModifiers() {
        assertEquals(MapNoteTool.SELECT, mapNoteToolHotkey(Key.V, false, false, false))
        assertEquals(MapNoteTool.PEN, mapNoteToolHotkey(Key.P, false, false, false))
        assertEquals(MapNoteTool.PEN, mapNoteToolHotkey(Key.B, false, false, false))
        assertEquals(MapNoteTool.HIGHLIGHTER, mapNoteToolHotkey(Key.H, false, false, false))
        assertEquals(MapNoteTool.ARROW, mapNoteToolHotkey(Key.L, false, false, false))
        assertEquals(MapNoteTool.SHAPE, mapNoteToolHotkey(Key.O, false, false, false))
        assertEquals(MapNoteTool.TEXT, mapNoteToolHotkey(Key.T, false, false, false))
        assertEquals(MapNoteTool.ERASER, mapNoteToolHotkey(Key.E, false, false, false))

        // Panning keys W/A/S/D must never conflict
        assertNull(mapNoteToolHotkey(Key.W, false, false, false))
        assertNull(mapNoteToolHotkey(Key.A, false, false, false))
        assertNull(mapNoteToolHotkey(Key.S, false, false, false))
        assertNull(mapNoteToolHotkey(Key.D, false, false, false))

        // Modified shortcuts (e.g. Ctrl+P for Player Preview) must return null
        assertNull(mapNoteToolHotkey(Key.P, isCtrl = true, isAlt = false, isMeta = false))
        assertNull(mapNoteToolHotkey(Key.V, isCtrl = false, isAlt = true, isMeta = false))
        assertNull(mapNoteToolHotkey(Key.T, isCtrl = false, isAlt = false, isMeta = true))
    }

    @Test
    fun dmNotesToolbarHotkeysClearConfirmAndPlayerPreviewIsolationAndPromote() {
        val project = Files.createTempDirectory("dmm_notes_ui_test").toFile()
        try {
            ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB), "png", File(project, "m.png"))
            val mapPath = File(project, "dungeon.map").absolutePath
            val initialDmNote = TextNote(
                id = "dm-secret-1",
                colorULong = Color(0xFFD4AF37).value.toString(),
                x = 0.4f,
                y = 0.4f,
                text = "Secret DM Trap"
            )
            var content by mutableStateOf(
                json.encodeToString(MapData("m.png", notes = MapNotes(elements = listOf(initialDmNote))))
            )

            UiDriver.run(1280, 840, {
                MapViewer(
                    projectPath = project.path,
                    content = content,
                    onContentChange = { content = it },
                    onOpenEntityPopout = {},
                    mapFilePath = mapPath
                )
            }) {
                waitForText(strings.map.notesButton)
                waitForText("Secret DM Trap")

                // Open Notes toolbar and switch tools via buttons and single-key hotkeys
                click(strings.map.notesButton)
                waitForText(strings.map.notesToolShape)
                click(strings.map.notesToolArrow)
                waitForText(strings.map.notesDashed)

                press(Key.O)
                waitForText(strings.map.notesShapeCircle)
                assertTrue(isShown(strings.map.notesShapeRectangle))

                // Verify Clear All confirmation dialog (cancel preserves note)
                click(strings.map.notesClearAll)
                waitForText(strings.map.notesClearQuestion)
                click(strings.common.cancel)
                frames()
                assertTrue(isShown("Secret DM Trap"))

                // Enter Player Preview: DM notes must disappear completely
                click(strings.map.previewAsPlayer)
                waitForText(strings.map.exitPreview)
                frames()
                assertFalse(isShown("Secret DM Trap"))

                // Open Player Notes strip and add a session-only temporary player note
                click(strings.map.playerNotesButton)
                waitForText(strings.map.notesPromoteToDm)
                click(strings.map.notesToolText)
                clickAt(androidx.compose.ui.geometry.Offset(640f, 420f))
                waitForText(strings.common.save)
                type("Flank Left")
                click(strings.common.save)
                waitForText("Flank Left")
                assertFalse(isShown("Secret DM Trap"))

                // Temporary player note must NOT yet be persisted in DM mapData
                val beforePromote = json.decodeFromString<MapData>(content).notes?.elements.orEmpty()
                assertEquals(1, beforePromote.size)
                assertEquals("dm-secret-1", beforePromote.single().id)

                // First promote merges temporary player note into DM notes
                click(strings.map.notesPromoteToDm)
                frames()
                val afterFirstPromote = json.decodeFromString<MapData>(content).notes?.elements.orEmpty()
                assertEquals(2, afterFirstPromote.size)
                assertTrue(afterFirstPromote.filterIsInstance<TextNote>().any { it.text == "Secret DM Trap" })
                assertTrue(afterFirstPromote.filterIsInstance<TextNote>().any { it.text == "Flank Left" })

                // Second promote must not duplicate already-promoted elements
                click(strings.map.notesPromoteToDm)
                frames()
                val afterSecondPromote = json.decodeFromString<MapData>(content).notes?.elements.orEmpty()
                assertEquals(2, afterSecondPromote.size)
                assertTrue(
                    NotificationCenter.notifications.value.any { it.message == strings.map.notesAlreadyPromoted }
                )

                // Exit Player Preview: both DM note and promoted note are visible
                click(strings.map.exitPreview)
                waitForText("Secret DM Trap")
                assertTrue(isShown("Flank Left"))

                // Confirm Clear All removes DM notes
                click(strings.map.notesButton)
                click(strings.map.notesClearAll)
                waitForText(strings.map.notesClearQuestion)
                click(strings.map.notesClearAll, index = 1)
                frames()
                assertNull(json.decodeFromString<MapData>(content).notes)
            }
        } finally {
            project.deleteRecursively()
        }
    }
}
