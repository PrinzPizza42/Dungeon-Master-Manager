package de.luca.dungeon_master_manager

import androidx.compose.ui.geometry.Offset
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapScale
import de.luca.dungeon_master_manager.ui.map.RulerMeasurement
import de.luca.dungeon_master_manager.ui.map.computeCalibrationScale
import de.luca.dungeon_master_manager.ui.map.formatMeasuredDistance
import de.luca.dungeon_master_manager.ui.map.formatShortSegmentDistance
import de.luca.dungeon_master_manager.ui.map.hitTestRulerMeasurement
import de.luca.dungeon_master_manager.ui.map.normalizedWidthDistance
import de.luca.dungeon_master_manager.ui.map.polylineNormalizedDistance
import de.luca.dungeon_master_manager.ui.map.segmentNormalizedDistances
import de.luca.dungeon_master_manager.ui.parseMapData
import kotlinx.serialization.json.Json
import kotlin.test.*

class MapRulerTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun legacyMapJsonLoadsWithoutScaleAndReencodesIdentically() {
        val legacy = """{"imagePath":"a.png"}"""
        val map = assertNotNull(parseMapData(json, legacy))
        assertNull(map.scale)
        assertEquals(legacy, json.encodeToString(map))
    }

    @Test
    fun mapDataWithScaleRoundTrips() {
        val original = MapData(
            imagePath = "dungeon.png",
            scale = MapScale(normalizedLength = 0.25f, realDistance = 50f, unit = "ft")
        )
        val encoded = json.encodeToString(original)
        val decoded = assertNotNull(parseMapData(json, encoded))
        assertEquals(original, decoded)
    }

    @Test
    fun normalizedWidthDistanceMatchesHorizontallyAndVerticallyOnNonSquareMap() {
        val aspect = 2f
        val horizontal = normalizedWidthDistance(0.1f, 0.2f, 0.6f, 0.2f, mapAspect = aspect)
        val vertical = normalizedWidthDistance(0.3f, 0.0f, 0.3f, 1.0f, mapAspect = aspect)
        assertEquals(0.5f, horizontal, 0.0001f)
        assertEquals(0.5f, vertical, 0.0001f)
    }

    @Test
    fun computeCalibrationScaleRejectsInvalidInputsAndAcceptsValidDrag() {
        assertNull(computeCalibrationScale(0.2f, 0.2f, 0.2f, 0.2f, 1.5f, 30f, "ft"))
        assertNull(computeCalibrationScale(0.1f, 0.2f, 0.4f, 0.2f, 1.5f, 0f, "ft"))
        assertNull(computeCalibrationScale(0.1f, 0.2f, 0.4f, 0.2f, 1.5f, -10f, "ft"))

        val scale = assertNotNull(computeCalibrationScale(0.1f, 0.2f, 0.6f, 0.2f, 2f, 100f, "ft"))
        assertEquals(0.5f, scale.normalizedLength, 0.0001f)
        assertEquals(100f, scale.realDistance, 0.0001f)
        assertEquals("ft", scale.unit)
    }

    @Test
    fun formatMeasuredDistanceFormatsCalibratedUnitsAndUncalibratedPercent() {
        val ftScale = MapScale(normalizedLength = 0.5f, realDistance = 50f, unit = "ft")
        assertEquals(
            "35 ft (7 sq)",
            formatMeasuredDistance(0.35f, ftScale, "sq") { "$it% of map width" }
        )
        assertEquals(
            "35 ft (7 Felder)",
            formatMeasuredDistance(0.35f, ftScale, "Felder") { "$it % der Kartenbreite" }
        )

        val meterScale = MapScale(normalizedLength = 0.5f, realDistance = 25f, unit = "m")
        assertEquals(
            "12.5 m",
            formatMeasuredDistance(0.25f, meterScale, "sq") { "$it% of map width" }
        )

        val kmScale = MapScale(normalizedLength = 0.5f, realDistance = 10f, unit = "km")
        assertEquals(
            "4.2 km",
            formatMeasuredDistance(0.21f, kmScale, "sq") { "$it% of map width" }
        )

        assertEquals(
            "24% of map width",
            formatMeasuredDistance(0.24f, null, "sq") { "$it% of map width" }
        )
    }

    @Test
    fun polylineDistanceSumsSegmentsAndShortFormatOmitsSquares() {
        val pts = listOf(
            Offset(0.1f, 0.2f),
            Offset(0.4f, 0.2f), // dx = 0.3
            Offset(0.4f, 0.6f)  // dy = 0.4 on aspect 2.0 -> 0.2
        )
        val segs = segmentNormalizedDistances(pts, mapAspect = 2f)
        assertEquals(2, segs.size)
        assertEquals(0.3f, segs[0], 0.0001f)
        assertEquals(0.2f, segs[1], 0.0001f)
        assertEquals(0.5f, polylineNormalizedDistance(pts, mapAspect = 2f), 0.0001f)

        val ftScale = MapScale(normalizedLength = 0.5f, realDistance = 50f, unit = "ft")
        assertEquals("30 ft", formatShortSegmentDistance(segs[0], ftScale))
        assertEquals("20 ft", formatShortSegmentDistance(segs[1], ftScale))
        assertEquals("30%", formatShortSegmentDistance(segs[0], null))
    }

    @Test
    fun hitTestRulerMeasurementFindsTopmostPinnedPath() {
        val first = RulerMeasurement("r1", listOf(Offset(0.1f, 0.5f), Offset(0.6f, 0.5f)))
        val second = RulerMeasurement("r2", listOf(Offset(0.35f, 0.2f), Offset(0.35f, 0.8f)))
        val list = listOf(first, second)

        // Intersection point returns topmost (second)
        assertEquals("r2", hitTestRulerMeasurement(list, 0.35f, 0.5f, mapAspect = 1f, hitRadiusNorm = 0.02f)?.id)
        // Point along first segment only
        assertEquals("r1", hitTestRulerMeasurement(list, 0.15f, 0.51f, mapAspect = 1f, hitRadiusNorm = 0.02f)?.id)
        // Far away point misses
        assertNull(hitTestRulerMeasurement(list, 0.9f, 0.9f, mapAspect = 1f, hitRadiusNorm = 0.02f))
    }
}
