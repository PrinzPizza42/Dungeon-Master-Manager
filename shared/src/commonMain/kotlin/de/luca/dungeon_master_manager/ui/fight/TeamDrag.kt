package de.luca.dungeon_master_manager.ui.fight

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import kotlin.math.roundToInt

internal data class Dragged(
    val candidate: Candidate,
    val count: Int,
    val fromTeam: Int?,
    val position: Offset
)

internal class TeamDrag {
    var dragged by mutableStateOf<Dragged?>(null)
    val targets = mutableStateMapOf<Int, Rect>()
    var boardBounds: Rect? = null

    fun targetAt(position: Offset): Int? {
        val poolBounds = targets[POOL]
        if (poolBounds != null && poolBounds.contains(position)) {
            return POOL
        }
        val visibleBoard = boardBounds
        for ((id, rect) in targets) {
            if (id == POOL) continue
            val effective = if (visibleBoard != null) rect.intersect(visibleBoard) else rect
            if (!effective.isEmpty && effective.contains(position)) {
                return id
            }
        }
        return null
    }

    companion object {
        const val POOL = -1
    }
}

internal fun Modifier.fighterDragSource(
    drag: TeamDrag,
    candidate: Candidate,
    count: Int,
    fromTeam: Int?,
    onDrop: (Dragged, Int?) -> Unit
): Modifier = composed {
    val currentCandidate by rememberUpdatedState(candidate)
    val currentCount by rememberUpdatedState(count)
    val currentFromTeam by rememberUpdatedState(fromTeam)
    val currentOnDrop by rememberUpdatedState(onDrop)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    DisposableEffect(drag, candidate.ref, fromTeam) {
        onDispose {
            val active = drag.dragged
            if (active != null && active.candidate.ref == candidate.ref && active.fromTeam == fromTeam) {
                drag.dragged = null
            }
        }
    }

    this
        .onGloballyPositioned { coordinates = it }
        .pointerInput(candidate.ref, fromTeam) {
            detectDragGestures(
                onDragStart = { startOffset ->
                    val coords = coordinates ?: return@detectDragGestures
                    if (!coords.isAttached) return@detectDragGestures
                    drag.dragged = Dragged(
                        candidate = currentCandidate,
                        count = currentCount,
                        fromTeam = currentFromTeam,
                        position = coords.localToWindow(startOffset)
                    )
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val active = drag.dragged ?: return@detectDragGestures
                    val coords = coordinates
                    val windowPos = if (coords != null && coords.isAttached) {
                        coords.localToWindow(change.position)
                    } else {
                        active.position + dragAmount
                    }
                    drag.dragged = active.copy(position = windowPos)
                },
                onDragEnd = {
                    val active = drag.dragged
                    drag.dragged = null
                    if (active != null) {
                        currentOnDrop(active, drag.targetAt(active.position))
                    }
                },
                onDragCancel = {
                    drag.dragged = null
                }
            )
        }
}

@Composable
internal fun DragGhost(dragged: Dragged, overlayCoordinates: LayoutCoordinates?) {
    val localPos = if (overlayCoordinates != null && overlayCoordinates.isAttached) {
        overlayCoordinates.windowToLocal(dragged.position)
    } else {
        dragged.position
    }
    Surface(
        modifier = Modifier
            .offset { IntOffset(localPos.x.roundToInt() + 12, localPos.y.roundToInt() + 12) }
            .widthIn(max = 220.dp),
        shape = RoundedCornerShape(6.dp),
        color = GrimoireColors.SurfaceHover.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, GrimoireColors.GoldPrimary),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier
                    .size(12.dp)
                    .background(parseEntityColor(dragged.candidate.entity.color), RoundedCornerShape(3.dp))
                    .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(3.dp))
            )
            Text(
                text = dragged.candidate.entity.name,
                style = MaterialTheme.typography.bodyMedium,
                color = GrimoireColors.ParchmentLight,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (dragged.count > 1) {
                Text(
                    text = "×${dragged.count}",
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.GoldPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
