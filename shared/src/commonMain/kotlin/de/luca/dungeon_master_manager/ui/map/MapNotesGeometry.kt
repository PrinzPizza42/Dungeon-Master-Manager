package de.luca.dungeon_master_manager.ui.map

import androidx.compose.ui.geometry.Rect
import de.luca.dungeon_master_manager.data.ArrowNote
import de.luca.dungeon_master_manager.data.MapNoteElement
import de.luca.dungeon_master_manager.data.MapNoteShapeKind
import de.luca.dungeon_master_manager.data.ShapeNote
import de.luca.dungeon_master_manager.data.StrokeNote
import de.luca.dungeon_master_manager.data.StrokePoint
import de.luca.dungeon_master_manager.data.TextNote
import de.luca.dungeon_master_manager.ui.ENTITY_MENTION_REGEX
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

sealed interface NoteTextSegment {
    data class Plain(val text: String) : NoteTextSegment
    data class EntityRef(val entityId: String) : NoteTextSegment
}

/**
 * Splits a text note into plain text and `@[entityId]` references, reusing [ENTITY_MENTION_REGEX]
 * so escaped `\@[literal]` mentions stay literal plain text.
 */
fun parseNoteTextSegments(text: String): List<NoteTextSegment> {
    if (text.isEmpty()) return emptyList()
    val segments = mutableListOf<NoteTextSegment>()
    var cursor = 0
    for (match in ENTITY_MENTION_REGEX.findAll(text)) {
        val start = match.range.first
        if (start > cursor) {
            segments.add(NoteTextSegment.Plain(unescapeEntityMentions(text.substring(cursor, start))))
        }
        segments.add(NoteTextSegment.EntityRef(match.groupValues[1]))
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        segments.add(NoteTextSegment.Plain(unescapeEntityMentions(text.substring(cursor))))
    }
    return segments
}

private fun unescapeEntityMentions(plain: String): String = plain.replace("\\@[", "@[")

/** Translates any [MapNoteElement] by normalized map deltas `(dxNorm, dyNorm)`. */
fun translateNoteElement(element: MapNoteElement, dxNorm: Float, dyNorm: Float): MapNoteElement =
    when (element) {
        is StrokeNote -> element.copy(
            points = element.points.map { StrokePoint(it.x + dxNorm, it.y + dyNorm, it.widthFactor) }
        )
        is ArrowNote -> element.copy(
            startX = element.startX + dxNorm,
            startY = element.startY + dyNorm,
            endX = element.endX + dxNorm,
            endY = element.endY + dyNorm
        )
        is ShapeNote -> element.copy(
            x1 = element.x1 + dxNorm,
            y1 = element.y1 + dyNorm,
            x2 = element.x2 + dxNorm,
            y2 = element.y2 + dyNorm
        )
        is TextNote -> element.copy(
            x = element.x + dxNorm,
            y = element.y + dyNorm
        )
    }

/**
 * Hit-tests [elements] in reverse draw order (topmost first) at normalized map point `(mapX, mapY)`.
 * [hitRadiusNorm] is a fraction of map width; distances are evaluated in isotropic `(x * mapAspect, y)` space.
 */
fun hitTestNoteElement(
    elements: List<MapNoteElement>,
    mapX: Float,
    mapY: Float,
    mapAspect: Float,
    hitRadiusNorm: Float,
    textBoundsProvider: (TextNote) -> Rect? = { null }
): MapNoteElement? {
    val aspect = safeAspect(mapAspect)
    for (i in elements.lastIndex downTo 0) {
        val element = elements[i]
        if (isPointHittingElement(element, mapX, mapY, aspect, hitRadiusNorm, textBoundsProvider)) {
            return element
        }
    }
    return null
}

/**
 * Returns the IDs of all elements touched by the eraser segment `(x0, y0) -> (x1, y1)` expanded by
 * [eraserRadiusNorm] (fraction of map width).
 */
fun elementsTouchedBySegment(
    elements: List<MapNoteElement>,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    mapAspect: Float,
    eraserRadiusNorm: Float,
    textBoundsProvider: (TextNote) -> Rect? = { null }
): Set<String> {
    val aspect = safeAspect(mapAspect)
    val touched = LinkedHashSet<String>()
    for (element in elements) {
        if (isSegmentTouchingElement(element, x0, y0, x1, y1, aspect, eraserRadiusNorm, textBoundsProvider)) {
            touched.add(element.id)
        }
    }
    return touched
}

/** Returns true if any element has a coordinate outside the standard `0.0..1.0` map bounds. */
fun hasExtendedCoordinates(elements: List<MapNoteElement>): Boolean = elements.any { element ->
    when (element) {
        is StrokeNote -> element.points.any { isOutsideUnit(it.x, it.y) }
        is ArrowNote -> isOutsideUnit(element.startX, element.startY) || isOutsideUnit(element.endX, element.endY)
        is ShapeNote -> isOutsideUnit(element.x1, element.y1) || isOutsideUnit(element.x2, element.y2)
        is TextNote -> isOutsideUnit(element.x, element.y)
    }
}

private fun isOutsideUnit(x: Float, y: Float): Boolean = x < 0f || x > 1f || y < 0f || y > 1f

private fun safeAspect(mapAspect: Float): Float =
    if (mapAspect.isFinite() && mapAspect > 0f) mapAspect else 1f

private fun isPointHittingElement(
    element: MapNoteElement,
    mapX: Float,
    mapY: Float,
    aspect: Float,
    hitRadiusNorm: Float,
    textBoundsProvider: (TextNote) -> Rect?
): Boolean = when (element) {
    is StrokeNote -> hitStrokePoint(element, mapX, mapY, aspect, hitRadiusNorm)
    is ArrowNote -> {
        val thresholdIso = (hitRadiusNorm + element.strokeWidthNorm * 0.5f) * aspect
        pointToSegmentDistIso(
            mapX, mapY,
            element.startX, element.startY,
            element.endX, element.endY,
            aspect
        ) <= thresholdIso
    }
    is ShapeNote -> hitShapePoint(element, mapX, mapY, aspect, hitRadiusNorm)
    is TextNote -> hitTextPoint(element, mapX, mapY, aspect, hitRadiusNorm, textBoundsProvider)
}

private fun isSegmentTouchingElement(
    element: MapNoteElement,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    aspect: Float,
    radiusNorm: Float,
    textBoundsProvider: (TextNote) -> Rect?
): Boolean = when (element) {
    is StrokeNote -> touchStrokeSegment(element, x0, y0, x1, y1, aspect, radiusNorm)
    is ArrowNote -> {
        val thresholdIso = (radiusNorm + element.strokeWidthNorm * 0.5f) * aspect
        segmentToSegmentDistIso(
            x0, y0, x1, y1,
            element.startX, element.startY, element.endX, element.endY,
            aspect
        ) <= thresholdIso
    }
    is ShapeNote -> touchShapeSegment(element, x0, y0, x1, y1, aspect, radiusNorm)
    is TextNote -> touchTextSegment(element, x0, y0, x1, y1, aspect, radiusNorm, textBoundsProvider)
}

private fun strokeHalfWidthNorm(note: StrokeNote): Float {
    val multiplier = if (note.isHighlighter) 2.6f else 1f
    return note.baseWidthNorm * multiplier * 0.5f
}

private fun hitStrokePoint(
    note: StrokeNote,
    mapX: Float,
    mapY: Float,
    aspect: Float,
    hitRadiusNorm: Float
): Boolean {
    val pts = note.points
    if (pts.isEmpty()) return false
    val halfBase = strokeHalfWidthNorm(note)
    if (pts.size == 1) {
        val p = pts[0]
        val thresholdIso = (hitRadiusNorm + halfBase * p.widthFactor) * aspect
        return distIso(mapX, mapY, p.x, p.y, aspect) <= thresholdIso
    }
    for (i in 0 until pts.lastIndex) {
        val a = pts[i]
        val b = pts[i + 1]
        val segFactor = max(a.widthFactor, b.widthFactor)
        val thresholdIso = (hitRadiusNorm + halfBase * segFactor) * aspect
        if (pointToSegmentDistIso(mapX, mapY, a.x, a.y, b.x, b.y, aspect) <= thresholdIso) {
            return true
        }
    }
    return false
}

private fun touchStrokeSegment(
    note: StrokeNote,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    aspect: Float,
    radiusNorm: Float
): Boolean {
    val pts = note.points
    if (pts.isEmpty()) return false
    val halfBase = strokeHalfWidthNorm(note)
    if (pts.size == 1) {
        val p = pts[0]
        val thresholdIso = (radiusNorm + halfBase * p.widthFactor) * aspect
        return pointToSegmentDistIso(p.x, p.y, x0, y0, x1, y1, aspect) <= thresholdIso
    }
    for (i in 0 until pts.lastIndex) {
        val a = pts[i]
        val b = pts[i + 1]
        val segFactor = max(a.widthFactor, b.widthFactor)
        val thresholdIso = (radiusNorm + halfBase * segFactor) * aspect
        if (segmentToSegmentDistIso(x0, y0, x1, y1, a.x, a.y, b.x, b.y, aspect) <= thresholdIso) {
            return true
        }
    }
    return false
}

private fun hitShapePoint(
    shape: ShapeNote,
    mapX: Float,
    mapY: Float,
    aspect: Float,
    hitRadiusNorm: Float
): Boolean {
    val minX = min(shape.x1, shape.x2)
    val maxX = max(shape.x1, shape.x2)
    val minY = min(shape.y1, shape.y2)
    val maxY = max(shape.y1, shape.y2)
    val padX = hitRadiusNorm + shape.strokeWidthNorm * 0.5f
    val padY = padX * aspect

    return when (shape.kind) {
        MapNoteShapeKind.RECTANGLE -> {
            val insideOuter = mapX in (minX - padX)..(maxX + padX) && mapY in (minY - padY)..(maxY + padY)
            if (!insideOuter) return false
            if (shape.isFilled) return true
            val insideInner = (maxX - minX) > padX * 2f &&
                (maxY - minY) > padY * 2f &&
                mapX > (minX + padX) && mapX < (maxX - padX) &&
                mapY > (minY + padY) && mapY < (maxY - padY)
            !insideInner
        }
        MapNoteShapeKind.CIRCLE -> {
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val rxIso = (maxX - minX) * 0.5f * aspect
            val ryIso = (maxY - minY) * 0.5f
            val padIso = padX * aspect
            val dxIso = (mapX - cx) * aspect
            val dyIso = mapY - cy
            val outerRx = rxIso + padIso
            val outerRy = ryIso + padIso
            if (outerRx <= 1e-6f || outerRy <= 1e-6f) {
                return hypot(dxIso, dyIso) <= padIso
            }
            val outerNorm = (dxIso * dxIso) / (outerRx * outerRx) + (dyIso * dyIso) / (outerRy * outerRy)
            if (outerNorm > 1f) return false
            if (shape.isFilled) return true
            val innerRx = rxIso - padIso
            val innerRy = ryIso - padIso
            if (innerRx <= 0f || innerRy <= 0f) return true
            val innerNorm = (dxIso * dxIso) / (innerRx * innerRx) + (dyIso * dyIso) / (innerRy * innerRy)
            innerNorm >= 1f
        }
    }
}

private fun touchShapeSegment(
    shape: ShapeNote,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    aspect: Float,
    radiusNorm: Float
): Boolean {
    if (hitShapePoint(shape, x0, y0, aspect, radiusNorm) || hitShapePoint(shape, x1, y1, aspect, radiusNorm)) {
        return true
    }
    val minX = min(shape.x1, shape.x2)
    val maxX = max(shape.x1, shape.x2)
    val minY = min(shape.y1, shape.y2)
    val maxY = max(shape.y1, shape.y2)
    val padIso = (radiusNorm + shape.strokeWidthNorm * 0.5f) * aspect

    return when (shape.kind) {
        MapNoteShapeKind.RECTANGLE -> {
            segmentToSegmentDistIso(x0, y0, x1, y1, minX, minY, maxX, minY, aspect) <= padIso ||
                segmentToSegmentDistIso(x0, y0, x1, y1, maxX, minY, maxX, maxY, aspect) <= padIso ||
                segmentToSegmentDistIso(x0, y0, x1, y1, maxX, maxY, minX, maxY, aspect) <= padIso ||
                segmentToSegmentDistIso(x0, y0, x1, y1, minX, maxY, minX, minY, aspect) <= padIso
        }
        MapNoteShapeKind.CIRCLE -> {
            // Check closest point on segment to ellipse center; also sample along segment for long sweeps
            val cx = (minX + maxX) * 0.5f
            val cy = (minY + maxY) * 0.5f
            val tClosest = closestParamOnSegmentIso(cx, cy, x0, y0, x1, y1, aspect)
            val px = x0 + tClosest * (x1 - x0)
            val py = y0 + tClosest * (y1 - y0)
            if (hitShapePoint(shape, px, py, aspect, radiusNorm)) return true
            // For unfilled circles where segment crosses perimeter without hitting center
            val steps = 8
            for (s in 1 until steps) {
                val t = s.toFloat() / steps
                if (hitShapePoint(shape, x0 + t * (x1 - x0), y0 + t * (y1 - y0), aspect, radiusNorm)) {
                    return true
                }
            }
            false
        }
    }
}

private fun hitTextPoint(
    note: TextNote,
    mapX: Float,
    mapY: Float,
    aspect: Float,
    hitRadiusNorm: Float,
    textBoundsProvider: (TextNote) -> Rect?
): Boolean {
    val bounds = textBoundsProvider(note)
    if (bounds != null) {
        val padY = hitRadiusNorm * aspect
        return mapX in (bounds.left - hitRadiusNorm)..(bounds.right + hitRadiusNorm) &&
            mapY in (bounds.top - padY)..(bounds.bottom + padY)
    }
    return distIso(mapX, mapY, note.x, note.y, aspect) <= hitRadiusNorm * aspect
}

private fun touchTextSegment(
    note: TextNote,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    aspect: Float,
    radiusNorm: Float,
    textBoundsProvider: (TextNote) -> Rect?
): Boolean {
    val bounds = textBoundsProvider(note)
    if (bounds == null) {
        return pointToSegmentDistIso(note.x, note.y, x0, y0, x1, y1, aspect) <= radiusNorm * aspect
    }
    if (hitTextPoint(note, x0, y0, aspect, radiusNorm, textBoundsProvider) ||
        hitTextPoint(note, x1, y1, aspect, radiusNorm, textBoundsProvider)
    ) {
        return true
    }
    val padIso = radiusNorm * aspect
    return segmentToSegmentDistIso(x0, y0, x1, y1, bounds.left, bounds.top, bounds.right, bounds.top, aspect) <= padIso ||
        segmentToSegmentDistIso(x0, y0, x1, y1, bounds.right, bounds.top, bounds.right, bounds.bottom, aspect) <= padIso ||
        segmentToSegmentDistIso(x0, y0, x1, y1, bounds.right, bounds.bottom, bounds.left, bounds.bottom, aspect) <= padIso ||
        segmentToSegmentDistIso(x0, y0, x1, y1, bounds.left, bounds.bottom, bounds.left, bounds.top, aspect) <= padIso
}

private fun distIso(x0: Float, y0: Float, x1: Float, y1: Float, aspect: Float): Float =
    hypot((x1 - x0) * aspect, y1 - y0)

private fun closestParamOnSegmentIso(
    px: Float, py: Float,
    ax: Float, ay: Float,
    bx: Float, by: Float,
    aspect: Float
): Float {
    val dx = (bx - ax) * aspect
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 1e-12f) return 0f
    val pxIso = (px - ax) * aspect
    val pyIso = py - ay
    return ((pxIso * dx + pyIso * dy) / lenSq).coerceIn(0f, 1f)
}

private fun pointToSegmentDistIso(
    px: Float, py: Float,
    ax: Float, ay: Float,
    bx: Float, by: Float,
    aspect: Float
): Float {
    val t = closestParamOnSegmentIso(px, py, ax, ay, bx, by, aspect)
    val cx = ax + t * (bx - ax)
    val cy = ay + t * (by - ay)
    return distIso(px, py, cx, cy, aspect)
}

private fun segmentToSegmentDistIso(
    ax: Float, ay: Float, bx: Float, by: Float,
    cx: Float, cy: Float, dx: Float, dy: Float,
    aspect: Float
): Float {
    if (segmentsIntersect(ax * aspect, ay, bx * aspect, by, cx * aspect, cy, dx * aspect, dy)) {
        return 0f
    }
    return minOf(
        pointToSegmentDistIso(ax, ay, cx, cy, dx, dy, aspect),
        pointToSegmentDistIso(bx, by, cx, cy, dx, dy, aspect),
        pointToSegmentDistIso(cx, cy, ax, ay, bx, by, aspect),
        pointToSegmentDistIso(dx, dy, ax, ay, bx, by, aspect)
    )
}

private fun segmentsIntersect(
    ax: Float, ay: Float, bx: Float, by: Float,
    cx: Float, cy: Float, dx: Float, dy: Float
): Boolean {
    val d1 = cross(cx, cy, dx, dy, ax, ay)
    val d2 = cross(cx, cy, dx, dy, bx, by)
    val d3 = cross(ax, ay, bx, by, cx, cy)
    val d4 = cross(ax, ay, bx, by, dx, dy)
    if (((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
        ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
    ) {
        return true
    }
    return (d1 == 0f && onSegment(cx, cy, dx, dy, ax, ay)) ||
        (d2 == 0f && onSegment(cx, cy, dx, dy, bx, by)) ||
        (d3 == 0f && onSegment(ax, ay, bx, by, cx, cy)) ||
        (d4 == 0f && onSegment(ax, ay, bx, by, dx, dy))
}

private fun cross(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float): Float =
    (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)

private fun onSegment(ax: Float, ay: Float, bx: Float, by: Float, px: Float, py: Float): Boolean =
    px in min(ax, bx)..max(ax, bx) && py in min(ay, by)..max(ay, by)
