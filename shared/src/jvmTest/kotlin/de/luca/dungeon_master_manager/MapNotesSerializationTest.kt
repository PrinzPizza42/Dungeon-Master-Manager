package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.ArrowNote
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapNoteShapeKind
import de.luca.dungeon_master_manager.data.MapNotes
import de.luca.dungeon_master_manager.data.ShapeNote
import de.luca.dungeon_master_manager.data.StrokeNote
import de.luca.dungeon_master_manager.data.StrokePoint
import de.luca.dungeon_master_manager.data.TextNote
import de.luca.dungeon_master_manager.ui.parseMapData
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MapNotesSerializationTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun legacyMapJsonLoadsWithNullNotesAndEncodesIdentically() {
        val legacy = """{"imagePath":"a.png"}"""
        val loaded = assertNotNull(parseMapData(json, legacy))
        assertNull(loaded.notes)
        assertEquals(legacy, json.encodeToString(loaded))
    }

    @Test
    fun roundTripsAllMapNoteElementsAndExtendedCoordinates() {
        val original = MapData(
            imagePath = "maps/dungeon.png",
            notes = MapNotes(
                elements = listOf(
                    StrokeNote(
                        id = "s-pen",
                        colorULong = "4292430410",
                        baseWidthNorm = 0.0042f,
                        points = listOf(
                            StrokePoint(-0.35f, 0.2f, 0.4f),
                            StrokePoint(0.5f, 0.5f, 1.1f),
                            StrokePoint(1.25f, 0.8f, 0.35f)
                        ),
                        isHighlighter = false
                    ),
                    StrokeNote(
                        id = "s-hi",
                        colorULong = "4292128567",
                        baseWidthNorm = 0.0075f,
                        points = listOf(
                            StrokePoint(0.1f, 0.1f, 0.95f),
                            StrokePoint(0.4f, 0.3f, 1.0f)
                        ),
                        isHighlighter = true
                    ),
                    ArrowNote(
                        id = "a-1",
                        colorULong = "4283342440",
                        strokeWidthNorm = 0.0042f,
                        startX = 0.2f,
                        startY = 0.3f,
                        endX = 0.7f,
                        endY = 0.6f,
                        isDashed = true
                    ),
                    ShapeNote(
                        id = "sh-circle",
                        colorULong = "4283076583",
                        kind = MapNoteShapeKind.CIRCLE,
                        strokeWidthNorm = 0.0042f,
                        x1 = 0.3f,
                        y1 = 0.3f,
                        x2 = 0.5f,
                        y2 = 0.5f,
                        isFilled = true,
                        isDashed = true
                    ),
                    ShapeNote(
                        id = "sh-rect",
                        colorULong = "4289096936",
                        kind = MapNoteShapeKind.RECTANGLE,
                        strokeWidthNorm = 0.0075f,
                        x1 = 0.6f,
                        y1 = 0.1f,
                        x2 = 0.9f,
                        y2 = 0.4f,
                        isFilled = false,
                        isDashed = false
                    ),
                    TextNote(
                        id = "t-1",
                        colorULong = "4294174152",
                        x = 0.45f,
                        y = 0.75f,
                        text = "Ambush by @[entity-1]!",
                        fontSizeSp = 22f
                    )
                ),
                extendedCanvas = true
            )
        )

        val encoded = json.encodeToString(original)
        val decoded = assertNotNull(parseMapData(json, encoded))
        assertEquals(original, decoded)
    }

    @Test
    fun defaultFieldValuesArePreservedOnDecode() {
        val point = StrokePoint(0.25f, 0.75f)
        assertEquals(1f, point.widthFactor)
        val note = TextNote(id = "t-def", colorULong = "0", x = 0.1f, y = 0.2f, text = "Note")
        assertEquals(16f, note.fontSizeSp)
        val emptyNotes = MapNotes()
        assertEquals(emptyList(), emptyNotes.elements)
        assertEquals(false, emptyNotes.extendedCanvas)
    }
}
