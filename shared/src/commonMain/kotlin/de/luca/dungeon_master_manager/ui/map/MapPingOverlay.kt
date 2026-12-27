package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.delay

internal const val PING_DURATION_MS = 1400L
internal const val PING_ECO_DURATION_MS = 900L
private const val SECONDARY_RING_START_FRACTION = 0.20f

data class MapPing(
    val id: String,
    val x: Float, // normalized map coord
    val y: Float,
    val createdAtMs: Long
)

internal data class PingRingVisual(
    val primaryFraction: Float,
    val primaryAlpha: Float,
    val secondaryFraction: Float,
    val secondaryAlpha: Float,
    val isAlive: Boolean
)

internal fun pingRingVisual(elapsedMs: Long, durationMs: Long = PING_DURATION_MS): PingRingVisual {
    if (durationMs <= 0L || elapsedMs >= durationMs) {
        return PingRingVisual(
            primaryFraction = 1f,
            primaryAlpha = 0f,
            secondaryFraction = 1f,
            secondaryAlpha = 0f,
            isAlive = false
        )
    }
    val clampedElapsed = elapsedMs.coerceAtLeast(0L)
    val t = (clampedElapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val primaryFraction = 1f - (1f - t) * (1f - t)
    val primaryAlpha = (1f - t * t).coerceIn(0f, 1f)

    val secondaryFraction: Float
    val secondaryAlpha: Float
    if (t <= SECONDARY_RING_START_FRACTION) {
        secondaryFraction = 0f
        secondaryAlpha = 0f
    } else {
        val t2 = ((t - SECONDARY_RING_START_FRACTION) / (1f - SECONDARY_RING_START_FRACTION)).coerceIn(0f, 1f)
        secondaryFraction = 1f - (1f - t2) * (1f - t2)
        secondaryAlpha = (0.85f * (1f - t2 * t2)).coerceIn(0f, 1f)
    }

    return PingRingVisual(
        primaryFraction = primaryFraction,
        primaryAlpha = primaryAlpha,
        secondaryFraction = secondaryFraction,
        secondaryAlpha = secondaryAlpha,
        isAlive = true
    )
}

@Composable
fun MapPingOverlay(
    pings: List<MapPing>,
    mapWidthPx: Float,
    mapHeightPx: Float,
    canvasOffsetX: Float,
    canvasOffsetY: Float,
    scaleProvider: () -> Float,
    isEcoMode: Boolean,
    onExpire: (Set<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentPings by rememberUpdatedState(pings)
    val currentOnExpire by rememberUpdatedState(onExpire)
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    val hasPings = pings.isNotEmpty()
    LaunchedEffect(hasPings, isEcoMode) {
        if (!hasPings) return@LaunchedEffect
        val lifetimeMs = if (isEcoMode) PING_ECO_DURATION_MS else PING_DURATION_MS
        while (currentPings.isNotEmpty()) {
            if (!isEcoMode) {
                withFrameNanos { }
            }
            val current = System.currentTimeMillis()
            nowMs = current
            val expired = currentPings
                .filter { current - it.createdAtMs >= lifetimeMs }
                .mapTo(HashSet()) { it.id }
            if (expired.isNotEmpty()) {
                currentOnExpire(expired)
            }
            if (isEcoMode) {
                val nextWakeDelay = currentPings
                    .asSequence()
                    .filter { it.id !in expired }
                    .map { (lifetimeMs - (current - it.createdAtMs)).coerceAtLeast(16L) }
                    .minOrNull() ?: break
                delay(nextWakeDelay)
            }
        }
    }

    if (pings.isEmpty()) return

    Canvas(modifier = modifier.fillMaxSize()) {
        if (mapWidthPx <= 0f || mapHeightPx <= 0f) return@Canvas
        val invScale = 1f / scaleProvider().coerceAtLeast(0.1f)

        for (ping in pings) {
            val elapsed = nowMs - ping.createdAtMs
            val center = Offset(
                x = canvasOffsetX + ping.x * mapWidthPx,
                y = canvasOffsetY + ping.y * mapHeightPx
            )

            if (isEcoMode) {
                if (elapsed >= PING_ECO_DURATION_MS) continue
                val outerRadius = 26.dp.toPx() * invScale
                val innerRadius = 14.dp.toPx() * invScale
                drawCircle(
                    color = GrimoireColors.GoldContainer.copy(alpha = 0.25f),
                    radius = outerRadius,
                    center = center
                )
                drawCircle(
                    color = GrimoireColors.GoldBright.copy(alpha = 0.92f),
                    radius = outerRadius,
                    center = center,
                    style = Stroke(width = (2.5.dp.toPx() * invScale).coerceAtLeast(0.75f))
                )
                drawCircle(
                    color = GrimoireColors.GoldPrimary.copy(alpha = 0.75f),
                    radius = innerRadius,
                    center = center,
                    style = Stroke(width = (1.5.dp.toPx() * invScale).coerceAtLeast(0.5f))
                )
                drawCircle(
                    color = GrimoireColors.GoldBright.copy(alpha = 0.95f),
                    radius = 4.dp.toPx() * invScale,
                    center = center
                )
            } else {
                val visual = pingRingVisual(elapsed, PING_DURATION_MS)
                if (!visual.isAlive) continue

                val minRadius = 6.dp.toPx() * invScale
                val maxRadius = 54.dp.toPx() * invScale
                val primaryRadius = minRadius + (maxRadius - minRadius) * visual.primaryFraction
                val primaryStroke = (3.dp.toPx() * invScale * (1f - 0.35f * visual.primaryFraction)).coerceAtLeast(0.75f)

                drawCircle(
                    color = GrimoireColors.GoldContainer.copy(alpha = visual.primaryAlpha * 0.22f),
                    radius = primaryRadius * 0.94f,
                    center = center
                )
                drawCircle(
                    color = GrimoireColors.GoldBright.copy(alpha = visual.primaryAlpha * 0.95f),
                    radius = primaryRadius,
                    center = center,
                    style = Stroke(width = primaryStroke)
                )

                if (visual.secondaryAlpha > 0.01f) {
                    val secondaryRadius = minRadius + (maxRadius * 0.85f - minRadius) * visual.secondaryFraction
                    val secondaryStroke = (2.dp.toPx() * invScale * (1f - 0.35f * visual.secondaryFraction)).coerceAtLeast(0.5f)
                    drawCircle(
                        color = GrimoireColors.GoldPrimary.copy(alpha = visual.secondaryAlpha),
                        radius = secondaryRadius,
                        center = center,
                        style = Stroke(width = secondaryStroke)
                    )
                }

                val glintAlpha = (visual.primaryAlpha * 1.15f).coerceIn(0f, 1f)
                drawCircle(
                    color = GrimoireColors.GoldPrimary.copy(alpha = glintAlpha * 0.35f),
                    radius = 8.dp.toPx() * invScale,
                    center = center
                )
                drawCircle(
                    color = GrimoireColors.GoldBright.copy(alpha = glintAlpha),
                    radius = 3.5.dp.toPx() * invScale,
                    center = center
                )
            }
        }
    }
}
