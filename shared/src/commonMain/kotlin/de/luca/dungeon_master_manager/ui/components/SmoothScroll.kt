package de.luca.dungeon_master_manager.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp

internal fun computeSmoothScrollStep(
    remainingPx: Float,
    dtSeconds: Float,
    decayRate: Float = 16f,
): Float {
    if (abs(remainingPx) < 0.5f) return remainingPx
    val clampedDt = dtSeconds.coerceIn(0f, 0.05f)
    if (clampedDt <= 0f) return 0f
    val fraction = (1.0 - exp((-decayRate * clampedDt).toDouble())).toFloat().coerceIn(0f, 1f)
    val step = remainingPx * fraction
    return if (abs(step) > abs(remainingPx)) remainingPx else step
}

/** Fine trackpad deltas (< 0.5) are already smooth and should pass through 1:1 without added latency. */
internal fun shouldAnimateWheelDelta(deltaY: Float): Boolean = abs(deltaY) >= 0.5f

private class SmoothScrollTracker {
    var remainingPx: Float = 0f
    var job: Job? = null
}

/**
 * Intercepts notched mouse-wheel events in [PointerEventPass.Initial] and animates [state]
 * via an exponential-decay frame loop. Leaves fine trackpad gestures and modifier-wheel gestures untouched.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.smoothMouseWheelScroll(
    state: ScrollableState,
    enabled: Boolean = true,
    stepPx: Float = 72f,
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val tracker = remember(state) { SmoothScrollTracker() }
    val latestEnabled by rememberUpdatedState(enabled)
    val latestStepPx by rememberUpdatedState(stepPx)

    DisposableEffect(state, enabled) {
        if (!enabled) {
            tracker.job?.cancel()
            tracker.job = null
            tracker.remainingPx = 0f
        }
        onDispose {
            tracker.job?.cancel()
            tracker.job = null
            tracker.remainingPx = 0f
        }
    }

    this.onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
        if (!latestEnabled) return@onPointerEvent
        val mods = event.keyboardModifiers
        if (mods.isCtrlPressed || mods.isMetaPressed || mods.isShiftPressed) return@onPointerEvent

        val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
        if (deltaY == 0f || !shouldAnimateWheelDelta(deltaY)) return@onPointerEvent

        event.changes.forEach { it.consume() }
        val addedPx = deltaY * latestStepPx
        if (tracker.remainingPx != 0f && (tracker.remainingPx > 0f) != (addedPx > 0f)) {
            tracker.remainingPx = 0f
        }
        tracker.remainingPx += addedPx

        if (tracker.job?.isActive != true) {
            tracker.job = scope.launch {
                var lastFrameNanos = withFrameNanos { it }
                while (abs(tracker.remainingPx) >= 0.5f) {
                    val frameNanos = withFrameNanos { it }
                    val dt = ((frameNanos - lastFrameNanos).coerceAtLeast(0L) / 1_000_000_000f).coerceAtMost(0.05f)
                    lastFrameNanos = frameNanos
                    val step = computeSmoothScrollStep(tracker.remainingPx, dt)
                    if (step == 0f) continue
                    val consumed = state.scrollBy(step)
                    tracker.remainingPx -= step
                    if (abs(consumed) < 0.01f) {
                        // Hit a scroll boundary; drop leftover momentum so reversing feels immediate.
                        tracker.remainingPx = 0f
                        break
                    }
                }
                if (abs(tracker.remainingPx) > 0f && abs(tracker.remainingPx) < 0.5f) {
                    state.scrollBy(tracker.remainingPx)
                    tracker.remainingPx = 0f
                }
            }
        }
    }
}
