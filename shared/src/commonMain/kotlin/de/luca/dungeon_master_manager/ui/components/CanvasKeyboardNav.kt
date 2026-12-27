package de.luca.dungeon_master_manager.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import kotlin.math.sqrt

internal enum class PanDirection { UP, DOWN, LEFT, RIGHT }

internal sealed interface CanvasNavEvent {
    data class PanDir(val direction: PanDirection) : CanvasNavEvent
    data class Zoom(val factor: Float) : CanvasNavEvent
    data object ResetView : CanvasNavEvent
}

internal fun parseCanvasNavKey(
    key: Key,
    codePoint: Int,
    isCtrl: Boolean,
    isAlt: Boolean,
    isMeta: Boolean
): CanvasNavEvent? {
    // Ignore modified shortcuts so Ctrl+W, Ctrl+S, Ctrl+P, etc. keep working normally
    if (isCtrl || isAlt || isMeta) return null
    return when {
        key == Key.W || key == Key.DirectionUp -> CanvasNavEvent.PanDir(PanDirection.UP)
        key == Key.S || key == Key.DirectionDown -> CanvasNavEvent.PanDir(PanDirection.DOWN)
        key == Key.A || key == Key.DirectionLeft -> CanvasNavEvent.PanDir(PanDirection.LEFT)
        key == Key.D || key == Key.DirectionRight -> CanvasNavEvent.PanDir(PanDirection.RIGHT)
        key == Key.Plus || key == Key.Equals || key == Key.NumPadAdd || codePoint == '+'.code ->
            CanvasNavEvent.Zoom(1.25f)
        key == Key.Minus || key == Key.NumPadSubtract || codePoint == '-'.code ->
            CanvasNavEvent.Zoom(0.80f)
        key == Key.Zero || key == Key.NumPad0 || key == Key.MoveHome ->
            CanvasNavEvent.ResetView
        else -> null
    }
}

internal fun panDirectionVector(active: Set<PanDirection>): Offset {
    var x = 0f
    var y = 0f
    if (PanDirection.UP in active) y += 1f
    if (PanDirection.DOWN in active) y -= 1f
    if (PanDirection.LEFT in active) x += 1f
    if (PanDirection.RIGHT in active) x -= 1f
    val length = sqrt(x * x + y * y)
    return if (length > 0f) Offset(x / length, y / length) else Offset.Zero
}
