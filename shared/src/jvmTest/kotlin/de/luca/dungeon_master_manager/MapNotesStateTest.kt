package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.ArrowNote
import de.luca.dungeon_master_manager.data.MapNoteElement
import de.luca.dungeon_master_manager.data.MapNoteShapeKind
import de.luca.dungeon_master_manager.data.ShapeNote
import de.luca.dungeon_master_manager.data.TextNote
import de.luca.dungeon_master_manager.ui.map.MapNotesController
import de.luca.dungeon_master_manager.ui.map.PlayerTempMapNotesStore
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapNotesStateTest {

    @AfterTest
    fun cleanupStore() {
        PlayerTempMapNotesStore.clearAll()
    }

    @Test
    fun editsMoveRecolorToggleDashedBatchEraseAndClearUndoRedoInExactOrder() {
        var latest: List<MapNoteElement> = emptyList()
        val controller = MapNotesController(
            initial = emptyList(),
            onElementsChanged = { latest = it }
        )

        val arrow = ArrowNote("a1", "111", 0.004f, 0.1f, 0.1f, 0.4f, 0.4f, isDashed = false)
        val shape = ShapeNote("sh1", "222", MapNoteShapeKind.RECTANGLE, 0.004f, 0.2f, 0.2f, 0.5f, 0.5f)
        val text = TextNote("t1", "333", 0.6f, 0.6f, "Old")

        controller.addElement(arrow)
        controller.addElement(shape)
        controller.addElement(text)
        controller.updateElement(text.copy(text = "Updated"))
        controller.moveElement("t1", 0.1f, -0.1f)
        controller.toggleDashed("a1")
        controller.recolorElement("sh1", "999")
        controller.selectedElementId = "a1"
        // Batch delete removes both arrow and shape in a single undo step
        controller.deleteElements(setOf("a1", "sh1"))
        assertNull(controller.selectedElementId)
        assertEquals(listOf("t1"), controller.elements.map { it.id })

        controller.clearAll()
        assertTrue(controller.elements.isEmpty())
        assertEquals(emptyList(), latest)

        // Undo clearAll -> t1 restored
        controller.undo()
        assertEquals(listOf("t1"), controller.elements.map { it.id })
        val restoredText = controller.elements.single() as TextNote
        assertEquals("Updated", restoredText.text)
        assertEquals(0.7f, restoredText.x, 1e-5f)
        assertEquals(0.5f, restoredText.y, 1e-5f)

        // Undo batch delete -> all 3 restored in one step with prior edits intact
        controller.undo()
        assertEquals(listOf("a1", "sh1", "t1"), controller.elements.map { it.id })
        assertTrue((controller.elements[0] as ArrowNote).isDashed)
        assertEquals("999", controller.elements[1].colorULong)

        // Undo recolor -> original shape color
        controller.undo()
        assertEquals("222", controller.elements[1].colorULong)

        // Undo toggleDashed -> solid arrow
        controller.undo()
        assertFalse((controller.elements[0] as ArrowNote).isDashed)

        // Undo move -> text back at (0.6, 0.6)
        controller.undo()
        assertEquals(0.6f, (controller.elements[2] as TextNote).x, 1e-5f)
        assertEquals(0.6f, (controller.elements[2] as TextNote).y, 1e-5f)

        // Undo update -> text back to "Old"
        controller.undo()
        assertEquals("Old", (controller.elements[2] as TextNote).text)

        // Redo update -> text is "Updated" again
        assertTrue(controller.canRedo)
        controller.redo()
        assertEquals("Updated", (controller.elements[2] as TextNote).text)

        // New edit clears redo stack
        controller.addElement(TextNote("t2", "444", 0.1f, 0.9f, "Fresh"))
        assertFalse(controller.canRedo)
    }

    @Test
    fun historyCapsAtFiftySteps() {
        val controller = MapNotesController(initial = emptyList(), onElementsChanged = {})
        for (i in 1..60) {
            controller.addElement(TextNote("t-$i", "0", 0.1f, 0.1f, "Note $i"))
        }
        assertEquals(60, controller.elements.size)

        var undoCount = 0
        while (controller.canUndo) {
            controller.undo()
            undoCount++
        }
        assertEquals(50, undoCount)
        assertEquals(10, controller.elements.size)
    }

    @Test
    fun playerTempStoreIsolatesMapKeysAndPreventsDuplicatePromotion() {
        val noteA1 = TextNote("p-a1", "0", 0.2f, 0.2f, "A1")
        val noteA2 = TextNote("p-a2", "0", 0.3f, 0.3f, "A2")
        val noteB1 = TextNote("p-b1", "0", 0.4f, 0.4f, "B1")

        PlayerTempMapNotesStore.set("mapA.map", listOf(noteA1))
        PlayerTempMapNotesStore.set("mapB.map", listOf(noteB1))

        assertEquals(listOf(noteA1), PlayerTempMapNotesStore.get("mapA.map"))
        assertEquals(listOf(noteB1), PlayerTempMapNotesStore.get("mapB.map"))
        assertEquals(listOf(noteA1), PlayerTempMapNotesStore.unpromotedElements("mapA.map"))

        PlayerTempMapNotesStore.markPromoted("mapA.map", listOf(noteA1.id))
        assertTrue(PlayerTempMapNotesStore.unpromotedElements("mapA.map").isEmpty())
        // Map B is unaffected
        assertEquals(listOf(noteB1), PlayerTempMapNotesStore.unpromotedElements("mapB.map"))

        // Adding a new note to Map A only exposes the new note as unpromoted
        PlayerTempMapNotesStore.set("mapA.map", listOf(noteA1, noteA2))
        assertEquals(listOf(noteA2), PlayerTempMapNotesStore.unpromotedElements("mapA.map"))

        PlayerTempMapNotesStore.clear("mapA.map")
        assertTrue(PlayerTempMapNotesStore.get("mapA.map").isEmpty())
        assertEquals(listOf(noteB1), PlayerTempMapNotesStore.get("mapB.map"))
    }
}
