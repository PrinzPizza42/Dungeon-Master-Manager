package de.luca.dungeon_master_manager.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One smoothed point along a freehand stroke in normalized map coordinates (0..1 inside map). */
@Serializable
data class StrokePoint(
    val x: Float,
    val y: Float,
    val widthFactor: Float = 1f
)

@Serializable
enum class MapNoteShapeKind {
    CIRCLE,
    RECTANGLE
}

@Serializable
sealed class MapNoteElement {
    abstract val id: String
    abstract val colorULong: String
}

@Serializable
@SerialName("stroke")
data class StrokeNote(
    override val id: String,
    override val colorULong: String,
    val baseWidthNorm: Float,
    val points: List<StrokePoint>,
    val isHighlighter: Boolean = false
) : MapNoteElement()

@Serializable
@SerialName("arrow")
data class ArrowNote(
    override val id: String,
    override val colorULong: String,
    val strokeWidthNorm: Float,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val isDashed: Boolean = false
) : MapNoteElement()

@Serializable
@SerialName("shape")
data class ShapeNote(
    override val id: String,
    override val colorULong: String,
    val kind: MapNoteShapeKind,
    val strokeWidthNorm: Float,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val isFilled: Boolean = true,
    val isDashed: Boolean = false
) : MapNoteElement()

@Serializable
@SerialName("text")
data class TextNote(
    override val id: String,
    override val colorULong: String,
    val x: Float,
    val y: Float,
    val text: String,
    val fontSizeSp: Float = 16f
) : MapNoteElement()

/** Persistent DM vector annotations for a map; stored as null on MapData when empty and not extended. */
@Serializable
data class MapNotes(
    val elements: List<MapNoteElement> = emptyList(),
    val extendedCanvas: Boolean = false
)
