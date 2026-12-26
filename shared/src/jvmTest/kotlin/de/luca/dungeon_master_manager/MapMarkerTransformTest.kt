package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.ui.map.markerImageTransform
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapMarkerTransformTest {
    @Test
    fun markersStayCenteredAcrossZoomScales() {
        val cx = 123.7f
        val cy = 456.3f
        val scales = listOf(0.25f, 1f, 8f, 50f)
        val imageSizes = listOf(64 to 64, 200 to 100, 100 to 250)

        for (zoom in scales) {
            val adaptiveScale = zoom.pow(-0.85f).coerceIn(0.02f, 2.0f)
            val targetSize = 24f * adaptiveScale
            for ((w, h) in imageSizes) {
                for (cropToFill in listOf(false, true)) {
                    val t = markerImageTransform(cx, cy, targetSize, w, h, cropToFill)
                    val centerX = t.translateX + w * t.scaleX / 2f
                    val centerY = t.translateY + h * t.scaleY / 2f
                    assertTrue(
                        abs(centerX - cx) < 1e-4f,
                        "X drifted at zoom=$zoom size=${w}x$h crop=$cropToFill: $centerX vs $cx"
                    )
                    assertTrue(
                        abs(centerY - cy) < 1e-4f,
                        "Y drifted at zoom=$zoom size=${w}x$h crop=$cropToFill: $centerY vs $cy"
                    )
                    assertEquals(t.scaleX, t.scaleY, "Aspect ratio must stay uniform")
                }
            }
        }
    }

    @Test
    fun nonSquareImageFitsAndCropsPreservingAspectRatio() {
        val cx = 50f
        val cy = 80f
        val targetSize = 24f

        val fit = markerImageTransform(cx, cy, targetSize, 200, 100, cropToFill = false)
        assertEquals(targetSize, 200 * fit.scaleX, 1e-4f)
        assertEquals(targetSize / 2f, 100 * fit.scaleY, 1e-4f)
        assertEquals(fit.scaleX, fit.scaleY, 1e-6f)

        val crop = markerImageTransform(cx, cy, targetSize, 200, 100, cropToFill = true)
        assertEquals(targetSize * 2f, 200 * crop.scaleX, 1e-4f)
        assertEquals(targetSize, 100 * crop.scaleY, 1e-4f)
        assertEquals(crop.scaleX, crop.scaleY, 1e-6f)
    }

    @Test
    fun invalidDimensionsReturnZeroTransform() {
        val zero = markerImageTransform(10f, 20f, 24f, 0, 100, cropToFill = false)
        assertEquals(0f, zero.scaleX)
        assertEquals(0f, zero.scaleY)
        assertEquals(0f, zero.translateX)
        assertEquals(0f, zero.translateY)

        val negative = markerImageTransform(10f, 20f, 24f, 100, -5, cropToFill = true)
        assertEquals(0f, negative.scaleX)
        assertEquals(0f, negative.scaleY)
    }
}
