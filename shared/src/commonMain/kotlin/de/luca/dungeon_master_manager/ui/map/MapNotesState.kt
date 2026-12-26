package de.luca.dungeon_master_manager.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import de.luca.dungeon_master_manager.data.ArrowNote
import de.luca.dungeon_master_manager.data.MapNoteElement
import de.luca.dungeon_master_manager.data.ShapeNote
import de.luca.dungeon_master_manager.data.StrokeNote
import de.luca.dungeon_master_manager.data.TextNote

enum class MapNoteTool {
    SELECT,
    PEN,
    HIGHLIGHTER,
    ARROW,
    SHAPE,
    TEXT,
    ERASER
}

enum class MapNoteThickness(val widthNorm: Float) {
    THIN(0.0022f),
    MEDIUM(0.0042f),
    THICK(0.0075f),
    BOLD(0.012f)
}

enum class MapNoteTextSize(val sizeSp: Float) {
    SMALL(12f),
    MEDIUM(16f),
    LARGE(22f)
}

val MAP_NOTE_PALETTE: List<Color> = listOf(
    Color(0xFFD94A4A), // Crimson
    Color(0xFFD4AF37), // Gold
    Color(0xFF4E9E68), // Emerald
    Color(0xFF4A8FE7), // Cobalt
    Color(0xFFA66CE8), // Violet
    Color(0xFF1A1817), // Ink Black
    Color(0xFFF3E5C8)  // Parchment White
)

/** Undo and redo history for one map's note elements, matching the [FogHistory] pattern. */
class MapNotesHistory(private val limit: Int = 50) {
    private val undoSteps = mutableStateListOf<List<MapNoteElement>>()
    private val redoSteps = mutableStateListOf<List<MapNoteElement>>()

    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    /** Call before a new change replaces [current]. */
    fun record(current: List<MapNoteElement>) {
        undoSteps.add(current)
        if (undoSteps.size > limit) undoSteps.removeAt(0)
        redoSteps.clear()
    }

    /** Returns the snapshot to restore. Requires [canUndo]. */
    fun undo(current: List<MapNoteElement>): List<MapNoteElement> {
        redoSteps.add(current)
        return undoSteps.removeAt(undoSteps.lastIndex)
    }

    /** Returns the snapshot to restore. Requires [canRedo]. */
    fun redo(current: List<MapNoteElement>): List<MapNoteElement> {
        undoSteps.add(current)
        return redoSteps.removeAt(redoSteps.lastIndex)
    }

    fun clear() {
        undoSteps.clear()
        redoSteps.clear()
    }
}

/**
 * Holds observable note elements, selection state, and bounded undo/redo history for a map overlay.
 */
class MapNotesController(
    initial: List<MapNoteElement>,
    private val onElementsChanged: (List<MapNoteElement>) -> Unit,
    maxHistory: Int = 50
) {
    private val history = MapNotesHistory(limit = maxHistory)

    var elements: List<MapNoteElement> by mutableStateOf(initial)
        private set

    var selectedElementId: String? by mutableStateOf(null)

    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun addElement(element: MapNoteElement) {
        commit(elements + element)
    }

    fun updateElement(element: MapNoteElement) {
        val idx = elements.indexOfFirst { it.id == element.id }
        if (idx < 0 || elements[idx] == element) return
        val next = elements.toMutableList().apply { this[idx] = element }
        commit(next)
    }

    fun moveElement(id: String, dxNorm: Float, dyNorm: Float) {
        if (dxNorm == 0f && dyNorm == 0f) return
        val idx = elements.indexOfFirst { it.id == id }
        if (idx < 0) return
        val moved = translateNoteElement(elements[idx], dxNorm, dyNorm)
        val next = elements.toMutableList().apply { this[idx] = moved }
        commit(next)
    }

    fun toggleDashed(id: String) {
        val idx = elements.indexOfFirst { it.id == id }
        if (idx < 0) return
        val updated = when (val target = elements[idx]) {
            is ArrowNote -> target.copy(isDashed = !target.isDashed)
            is ShapeNote -> target.copy(isDashed = !target.isDashed)
            else -> return
        }
        val next = elements.toMutableList().apply { this[idx] = updated }
        commit(next)
    }

    fun recolorElement(id: String, colorULong: String) {
        val idx = elements.indexOfFirst { it.id == id }
        if (idx < 0) return
        val target = elements[idx]
        if (target.colorULong == colorULong) return
        val updated = when (target) {
            is StrokeNote -> target.copy(colorULong = colorULong)
            is ArrowNote -> target.copy(colorULong = colorULong)
            is ShapeNote -> target.copy(colorULong = colorULong)
            is TextNote -> target.copy(colorULong = colorULong)
        }
        val next = elements.toMutableList().apply { this[idx] = updated }
        commit(next)
    }

    fun deleteElement(id: String) {
        deleteElements(setOf(id))
    }

    /** Deletes all matching [ids] as a single undoable step. */
    fun deleteElements(ids: Set<String>) {
        if (ids.isEmpty()) return
        val next = elements.filterNot { it.id in ids }
        if (next.size == elements.size) return
        if (selectedElementId in ids) selectedElementId = null
        commit(next)
    }

    fun clearAll() {
        if (elements.isEmpty()) return
        selectedElementId = null
        commit(emptyList())
    }

    fun undo() {
        if (!history.canUndo) return
        elements = history.undo(elements)
        pruneSelection()
        onElementsChanged(elements)
    }

    fun redo() {
        if (!history.canRedo) return
        elements = history.redo(elements)
        pruneSelection()
        onElementsChanged(elements)
    }

    /**
     * Synchronizes with an external update (e.g. map reload) without recording an undo step or
     * re-triggering [onElementsChanged]. No-op when [elements] already matches to preserve history.
     */
    fun syncExternal(elements: List<MapNoteElement>) {
        if (this.elements == elements) return
        this.elements = elements
        pruneSelection()
    }

    private fun commit(next: List<MapNoteElement>) {
        history.record(elements)
        elements = next
        pruneSelection()
        onElementsChanged(elements)
    }

    private fun pruneSelection() {
        val selected = selectedElementId ?: return
        if (elements.none { it.id == selected }) {
            selectedElementId = null
        }
    }
}

/**
 * Session-only in-memory store for temporary Player Preview notes, keyed by map file path.
 * Never written to disk; tracks promoted element IDs so promoting twice does not duplicate notes.
 */
object PlayerTempMapNotesStore {
    private val notesByMap = mutableMapOf<String, List<MapNoteElement>>()
    private val promotedIdsByMap = mutableMapOf<String, MutableSet<String>>()

    fun get(mapKey: String): List<MapNoteElement> = notesByMap[mapKey].orEmpty()

    fun set(mapKey: String, elements: List<MapNoteElement>) {
        if (elements.isEmpty()) {
            notesByMap.remove(mapKey)
            promotedIdsByMap.remove(mapKey)
        } else {
            notesByMap[mapKey] = elements
            val liveIds = elements.mapTo(HashSet(elements.size)) { it.id }
            promotedIdsByMap[mapKey]?.retainAll(liveIds)
        }
    }

    fun clear(mapKey: String) {
        notesByMap.remove(mapKey)
        promotedIdsByMap.remove(mapKey)
    }

    fun clearAll() {
        notesByMap.clear()
        promotedIdsByMap.clear()
    }

    fun unpromotedElements(mapKey: String): List<MapNoteElement> {
        val promoted = promotedIdsByMap[mapKey].orEmpty()
        return get(mapKey).filterNot { it.id in promoted }
    }

    fun markPromoted(mapKey: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        promotedIdsByMap.getOrPut(mapKey) { mutableSetOf() }.addAll(ids)
    }
}
