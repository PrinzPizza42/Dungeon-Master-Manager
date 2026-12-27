package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.ui.map.pingRingVisual
import kotlin.test.*

class MapPingTest {

    @Test
    fun pingRingVisualProgressesMonotonicallyStaggersSecondaryAndFadesOut() {
        val v0 = pingRingVisual(0L)
        val v350 = pingRingVisual(350L)
        val v700 = pingRingVisual(700L)
        val v1400 = pingRingVisual(1400L)
        val v2000 = pingRingVisual(2000L)

        // Alive before duration, dead at and past duration
        assertTrue(v0.isAlive)
        assertTrue(v350.isAlive)
        assertTrue(v700.isAlive)
        assertFalse(v1400.isAlive)
        assertFalse(v2000.isAlive)

        // Primary ring expands monotonically and fades out
        assertEquals(0f, v0.primaryFraction, 0.0001f)
        assertTrue(v350.primaryFraction > v0.primaryFraction)
        assertTrue(v700.primaryFraction > v350.primaryFraction)
        assertTrue(v700.primaryFraction < 1f)
        assertEquals(1f, v0.primaryAlpha, 0.0001f)
        assertTrue(v350.primaryAlpha < v0.primaryAlpha)
        assertTrue(v700.primaryAlpha < v350.primaryAlpha)
        assertTrue(v700.primaryAlpha > 0f)
        assertEquals(0f, v1400.primaryAlpha, 0.0001f)
        assertEquals(0f, v2000.primaryAlpha, 0.0001f)

        // Secondary ring starts staggered after 0ms, trails primary, and fades out at duration
        assertEquals(0f, v0.secondaryFraction, 0.0001f)
        assertEquals(0f, v0.secondaryAlpha, 0.0001f)
        assertTrue(v350.secondaryFraction > 0f)
        assertTrue(v350.secondaryFraction < v350.primaryFraction)
        assertTrue(v350.secondaryAlpha > 0f)
        assertTrue(v700.secondaryFraction > v350.secondaryFraction)
        assertTrue(v700.secondaryFraction < v700.primaryFraction)
        assertEquals(0f, v1400.secondaryAlpha, 0.0001f)
        assertEquals(0f, v2000.secondaryAlpha, 0.0001f)
    }
}
