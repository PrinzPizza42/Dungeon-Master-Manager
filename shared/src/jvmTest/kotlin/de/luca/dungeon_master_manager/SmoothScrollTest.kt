package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.ui.components.computeSmoothScrollStep
import de.luca.dungeon_master_manager.ui.components.shouldAnimateWheelDelta
import kotlin.math.abs
import kotlin.test.*

class SmoothScrollTest {

    @Test
    fun computeSmoothScrollStepConvergesMonotonicallyWithoutOvershoot() {
        var remaining = 144f
        var steps = 0
        while (remaining > 0f && steps < 200) {
            val step = computeSmoothScrollStep(remaining, dtSeconds = 1f / 60f)
            assertTrue(step > 0f, "Expected positive step for remaining=$remaining, got $step")
            assertTrue(step <= remaining, "Step $step must not overshoot remaining $remaining")
            remaining -= step
            steps++
        }
        assertEquals(0f, remaining, 1e-4f)
        assertTrue(steps in 5..120, "Expected smooth convergence in reasonable frames, took $steps")
    }

    @Test
    fun computeSmoothScrollStepHandlesNegativeRemainingAndSnapsNearZero() {
        var remaining = -100f
        var steps = 0
        while (remaining < 0f && steps < 200) {
            val step = computeSmoothScrollStep(remaining, dtSeconds = 1f / 60f)
            assertTrue(step < 0f, "Expected negative step for remaining=$remaining, got $step")
            assertTrue(abs(step) <= abs(remaining), "Step $step must not overshoot remaining $remaining")
            remaining -= step
            steps++
        }
        assertEquals(0f, remaining, 1e-4f)

        // Sub-pixel remainders snap directly to zero
        assertEquals(0.35f, computeSmoothScrollStep(0.35f, dtSeconds = 1f / 60f), 1e-6f)
        assertEquals(-0.25f, computeSmoothScrollStep(-0.25f, dtSeconds = 1f / 60f), 1e-6f)
    }

    @Test
    fun shouldAnimateWheelDeltaSeparatesWheelNotchesFromTrackpadDeltas() {
        assertTrue(shouldAnimateWheelDelta(1f))
        assertTrue(shouldAnimateWheelDelta(-1f))
        assertTrue(shouldAnimateWheelDelta(0.5f))
        assertTrue(shouldAnimateWheelDelta(-0.5f))

        assertFalse(shouldAnimateWheelDelta(0f))
        assertFalse(shouldAnimateWheelDelta(0.12f))
        assertFalse(shouldAnimateWheelDelta(-0.12f))
        assertFalse(shouldAnimateWheelDelta(0.49f))
    }
}
