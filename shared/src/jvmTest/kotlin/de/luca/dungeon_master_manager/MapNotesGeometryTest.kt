package de.luca.dungeon_master_manager

import androidx.compose.ui.geometry.Rect
import de.luca.dungeon_master_manager.data.ArrowNote
import de.luca.dungeon_master_manager.data.MapNoteShapeKind
import de.luca.dungeon_master_manager.data.ShapeNote
import de.luca.dungeon_master_manager.data.StrokeNote
import de.luca.dungeon_master_manager.data.StrokePoint
import de.luca.dungeon_master_manager.data.TextNote
import de.luca.dungeon_master_manager.ui.map.NoteTextSegment
import de.luca.dungeon_master_manager.ui.map.RawStrokeSample
import de.luca.dungeon_master_manager.ui.map.buildStrokeOutline
import de.luca.dungeon_master_manager.ui.map.elementsTouchedBySegment
import de.luca.dungeon_master_manager.ui.map.hasExtendedCoordinates
import de.luca.dungeon_master_manager.ui.map.hitTestNoteElement
import de.luca.dungeon_master_manager.ui.map.parseNoteTextSegments
import de.luca.dungeon_master_manager.ui.map.smoothAndWeightStroke
import de.luca.dungeon_master_manager.ui.map.translateNoteElement
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapNotesGeometryTest {

    @Test
    fun fastVsSlowStrokesProduceSmallerVsLargerWidthFactorsAndTaperStart() {
        val slowSamples = (0..12).map { i ->
            RawStrokeSample(x = 0.1f + i * 0.03f, y = 0.5f, timeMs = i * 200L)
        }
        val fastSamples = (0..12).map { i ->
            RawStrokeSample(x = 0.1f + i * 0.03f, y = 0.5f, timeMs = i * 8L)
        }

        val slow = smoothAndWeightStroke(slowSamples, mapAspect = 1f)
        val fast = smoothAndWeightStroke(fastSamples, mapAspect = 1f)

        val slowMid = slow[slow.size / 2].widthFactor
        val fastMid = fast[fast.size / 2].widthFactor

        assertTrue(
            slowMid > fastMid,
            "Expected slow stroke mid width ($slowMid) > fast stroke mid width ($fastMid)"
        )
        assertTrue(
            slow.first().widthFactor < slowMid,
            "Expected stroke start (${slow.first().widthFactor}) to taper thinner than middle ($slowMid)"
        )
    }

    @Test
    fun nonSquareMapGivesEqualWidthForEqualScreenSpeedHorizontalAndVerticalSweeps() {
        val aspect = 2f
        // On a 2:1 map, dx = 0.025 in normalized width equals dy = 0.05 in normalized height on screen
        val horizontal = (0..10).map { i ->
            RawStrokeSample(x = 0.1f + i * 0.025f, y = 0.5f, timeMs = i * 25L)
        }
        val vertical = (0..10).map { i ->
            RawStrokeSample(x = 0.5f, y = 0.1f + i * 0.05f, timeMs = i * 25L)
        }

        val hPoints = smoothAndWeightStroke(horizontal, mapAspect = aspect)
        val vPoints = smoothAndWeightStroke(vertical, mapAspect = aspect)

        assertEquals(hPoints.size, vPoints.size)
        for (i in hPoints.indices) {
            assertTrue(
                abs(hPoints[i].widthFactor - vPoints[i].widthFactor) < 1e-4f,
                "Mismatch at index $i: horizontal=${hPoints[i].widthFactor} vs vertical=${vPoints[i].widthFactor}"
            )
        }
    }

    @Test
    fun singlePointClickProducesValidCircularOutline() {
        val points = smoothAndWeightStroke(listOf(RawStrokeSample(0.5f, 0.5f, 100L)))
        assertEquals(1, points.size)
        val outline = buildStrokeOutline(points, baseRadiusPx = 6f, mapWidthPx = 1000f, mapHeightPx = 500f)
        assertTrue(outline.size >= 8, "Expected >= 8 vertices for single-point tap, got ${outline.size}")
    }

    @Test
    fun translateNoteElementShiftsAllElementTypesAccurately() {
        val dx = 0.15f
        val dy = -0.05f

        val stroke = translateNoteElement(
            StrokeNote("s1", "0", 0.004f, listOf(StrokePoint(0.2f, 0.3f, 0.8f))),
            dx, dy
        ) as StrokeNote
        assertEquals(0.35f, stroke.points[0].x, 1e-5f)
        assertEquals(0.25f, stroke.points[0].y, 1e-5f)
        assertEquals(0.8f, stroke.points[0].widthFactor, 1e-5f)

        val arrow = translateNoteElement(
            ArrowNote("a1", "0", 0.004f, 0.1f, 0.2f, 0.4f, 0.6f, isDashed = true),
            dx, dy
        ) as ArrowNote
        assertEquals(0.25f, arrow.startX, 1e-5f)
        assertEquals(0.15f, arrow.startY, 1e-5f)
        assertEquals(0.55f, arrow.endX, 1e-5f)
        assertEquals(0.55f, arrow.endY, 1e-5f)

        val shape = translateNoteElement(
            ShapeNote("sh1", "0", MapNoteShapeKind.CIRCLE, 0.004f, 0.2f, 0.2f, 0.4f, 0.4f),
            dx, dy
        ) as ShapeNote
        assertEquals(0.35f, shape.x1, 1e-5f)
        assertEquals(0.15f, shape.y1, 1e-5f)
        assertEquals(0.55f, shape.x2, 1e-5f)
        assertEquals(0.35f, shape.y2, 1e-5f)

        val text = translateNoteElement(
            TextNote("t1", "0", 0.5f, 0.5f, "Hi", 16f),
            dx, dy
        ) as TextNote
        assertEquals(0.65f, text.x, 1e-5f)
        assertEquals(0.45f, text.y, 1e-5f)
    }

    @Test
    fun hitTestNoteElementHitsAllTypesWithTopmostPrecedence() {
        val stroke = StrokeNote("stroke", "0", 0.004f, listOf(StrokePoint(0.1f, 0.1f), StrokePoint(0.3f, 0.1f)))
        val arrow = ArrowNote("arrow", "0", 0.004f, 0.1f, 0.3f, 0.3f, 0.3f)
        val circle = ShapeNote("circle", "0", MapNoteShapeKind.CIRCLE, 0.004f, 0.4f, 0.4f, 0.6f, 0.6f, isFilled = true)
        val rect = ShapeNote("rect", "0", MapNoteShapeKind.RECTANGLE, 0.004f, 0.45f, 0.45f, 0.65f, 0.65f, isFilled = true)
        val text = TextNote("text", "0", 0.7f, 0.2f, "Camp")
        val elements = listOf(stroke, arrow, circle, rect, text)
        val boundsProvider: (TextNote) -> Rect? = { note ->
            if (note.id == "text") Rect(0.7f, 0.2f, 0.85f, 0.28f) else null
        }

        assertEquals("stroke", hitTestNoteElement(elements, 0.2f, 0.1f, 1f, 0.015f, boundsProvider)?.id)
        assertEquals("arrow", hitTestNoteElement(elements, 0.2f, 0.3f, 1f, 0.015f, boundsProvider)?.id)
        assertEquals("circle", hitTestNoteElement(elements, 0.43f, 0.46f, 1f, 0.01f, boundsProvider)?.id)
        // Overlap between circle and rect: rect is later in list so it wins
        assertEquals("rect", hitTestNoteElement(elements, 0.52f, 0.52f, 1f, 0.01f, boundsProvider)?.id)
        assertEquals("text", hitTestNoteElement(elements, 0.75f, 0.24f, 1f, 0.01f, boundsProvider)?.id)
        assertNull(hitTestNoteElement(elements, 0.95f, 0.95f, 1f, 0.01f, boundsProvider))
    }

    @Test
    fun elementsTouchedBySegmentDetectsMultipleCrossedElements() {
        val stroke = StrokeNote("s1", "0", 0.004f, listOf(StrokePoint(0.2f, 0.1f), StrokePoint(0.2f, 0.9f)))
        val arrow = ArrowNote("a1", "0", 0.004f, 0.5f, 0.1f, 0.5f, 0.9f)
        val circle = ShapeNote("c1", "0", MapNoteShapeKind.CIRCLE, 0.004f, 0.7f, 0.4f, 0.9f, 0.6f)
        val untouched = TextNote("t1", "0", 0.1f, 0.9f, "Far away")
        val elements = listOf(stroke, arrow, circle, untouched)

        val touched = elementsTouchedBySegment(
            elements = elements,
            x0 = 0.05f, y0 = 0.5f,
            x1 = 0.95f, y1 = 0.5f,
            mapAspect = 1f,
            eraserRadiusNorm = 0.015f,
            textBoundsProvider = { Rect(0.1f, 0.9f, 0.2f, 0.95f) }
        )

        assertEquals(setOf("s1", "a1", "c1"), touched)
    }

    @Test
    fun parseNoteTextSegmentsParsesEntityRefsAndPreservesEscapedLiteral() {
        val segments = parseNoteTextSegments("Meet @[npc-1] at \\@[literal] and @[loc-2]")
        assertEquals(
            listOf(
                NoteTextSegment.Plain("Meet "),
                NoteTextSegment.EntityRef("npc-1"),
                NoteTextSegment.Plain(" at @[literal] and "),
                NoteTextSegment.EntityRef("loc-2")
            ),
            segments
        )
    }

    @Test
    fun hasExtendedCoordinatesDetectsOutOfBoundsElements() {
        val inside = listOf(
            TextNote("t1", "0", 0.5f, 0.5f, "Inside"),
            ArrowNote("a1", "0", 0.004f, 0f, 0f, 1f, 1f)
        )
        assertFalse(hasExtendedCoordinates(inside))

        val outside = inside + StrokeNote("s1", "0", 0.004f, listOf(StrokePoint(-0.1f, 0.5f)))
        assertTrue(hasExtendedCoordinates(outside))
        assertNotNull(outside.firstOrNull())
    }
}
