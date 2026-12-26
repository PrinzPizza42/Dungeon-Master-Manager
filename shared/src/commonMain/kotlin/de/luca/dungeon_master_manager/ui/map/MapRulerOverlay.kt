package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.MapScale
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import java.awt.Cursor
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val SCALE_UNITS = listOf("ft", "m", "km", "mi", "sq")
private const val DOUBLE_CLICK_MS = 350L

/** Session-only pinned ruler path stored in normalized map coordinates (never persisted to `.map`). */
data class RulerMeasurement(
    val id: String = UUID.randomUUID().toString(),
    val points: List<Offset>
)

internal fun normalizedWidthDistance(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    mapAspect: Float
): Float {
    val safeAspect = if (mapAspect.isFinite() && mapAspect > 0f) mapAspect else 1f
    val dx = x2 - x1
    val dy = (y2 - y1) / safeAspect
    return hypot(dx, dy)
}

internal fun segmentNormalizedDistances(
    points: List<Offset>,
    mapAspect: Float
): List<Float> {
    if (points.size < 2) return emptyList()
    return (0 until points.lastIndex).map { i ->
        val a = points[i]
        val b = points[i + 1]
        normalizedWidthDistance(a.x, a.y, b.x, b.y, mapAspect)
    }
}

internal fun polylineNormalizedDistance(
    points: List<Offset>,
    mapAspect: Float
): Float = segmentNormalizedDistances(points, mapAspect).sum()

/** Returns the topmost pinned ruler within [hitRadiusNorm] (width-normalized) of ([mapX], [mapY]). */
internal fun hitTestRulerMeasurement(
    measurements: List<RulerMeasurement>,
    mapX: Float,
    mapY: Float,
    mapAspect: Float,
    hitRadiusNorm: Float
): RulerMeasurement? {
    val safeAspect = if (mapAspect.isFinite() && mapAspect > 0f) mapAspect else 1f
    val px = mapX
    val py = mapY / safeAspect
    for (m in measurements.asReversed()) {
        for (i in 0 until m.points.lastIndex) {
            val a = m.points[i]
            val b = m.points[i + 1]
            val ax = a.x
            val ay = a.y / safeAspect
            val bx = b.x
            val by = b.y / safeAspect
            val abx = bx - ax
            val aby = by - ay
            val lenSq = abx * abx + aby * aby
            val t = if (lenSq <= 1e-10f) 0f else (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
            val cx = ax + abx * t
            val cy = ay + aby * t
            if (hypot(px - cx, py - cy) <= hitRadiusNorm) {
                return m
            }
        }
    }
    return null
}

internal fun computeCalibrationScale(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    mapAspect: Float,
    realDistance: Float,
    unit: String
): MapScale? {
    if (!realDistance.isFinite() || realDistance <= 0f) return null
    val normLen = normalizedWidthDistance(x1, y1, x2, y2, mapAspect)
    if (!normLen.isFinite() || normLen <= 1e-5f) return null
    val normalizedUnit = unit.trim().ifBlank { "ft" }
    return MapScale(
        normalizedLength = normLen,
        realDistance = realDistance,
        unit = normalizedUnit
    )
}

internal fun formatMeasuredDistance(
    normWidthDist: Float,
    scale: MapScale?,
    squareLabel: String,
    percentLabel: (Int) -> String
): String {
    val safeDist = if (normWidthDist.isFinite()) normWidthDist.coerceAtLeast(0f) else 0f
    if (scale == null || !scale.normalizedLength.isFinite() || scale.normalizedLength <= 0f ||
        !scale.realDistance.isFinite() || scale.realDistance <= 0f
    ) {
        return percentLabel((safeDist * 100f).roundToInt())
    }
    val real = (safeDist / scale.normalizedLength) * scale.realDistance
    val isWhole = abs(real - real.roundToInt()) < 0.05f
    val formatted = when (scale.unit) {
        "km", "mi" -> String.format(Locale.US, "%.1f", real)
        else -> if (isWhole) "${real.roundToInt()}" else String.format(Locale.US, "%.1f", real)
    }
    return if (scale.unit == "ft") {
        val squares = (real / 5f).roundToInt()
        "$formatted ft ($squares $squareLabel)"
    } else {
        "$formatted ${scale.unit}"
    }
}

/** Short label for intermediate polyline segments (omits square count to avoid visual clutter). */
internal fun formatShortSegmentDistance(
    normWidthDist: Float,
    scale: MapScale?
): String {
    val safeDist = if (normWidthDist.isFinite()) normWidthDist.coerceAtLeast(0f) else 0f
    if (scale == null || !scale.normalizedLength.isFinite() || scale.normalizedLength <= 0f ||
        !scale.realDistance.isFinite() || scale.realDistance <= 0f
    ) {
        return "${(safeDist * 100f).roundToInt()}%"
    }
    val real = (safeDist / scale.normalizedLength) * scale.realDistance
    val isWhole = abs(real - real.roundToInt()) < 0.05f
    val formatted = when (scale.unit) {
        "km", "mi" -> String.format(Locale.US, "%.1f", real)
        else -> if (isWhole) "${real.roundToInt()}" else String.format(Locale.US, "%.1f", real)
    }
    return "$formatted ${scale.unit}"
}

private fun DrawScope.drawRulerPolyline(
    canvasPoints: List<Offset>,
    lineColor: Color,
    invScale: Float
) {
    if (canvasPoints.size < 2) return
    val lineStroke = (2.5.dp.toPx() * invScale).coerceAtLeast(0.75f)
    val shadowStroke = (4.5.dp.toPx() * invScale).coerceAtLeast(1.25f)
    val dashLen = (8.dp.toPx() * invScale).coerceAtLeast(2f)
    val gapLen = (5.dp.toPx() * invScale).coerceAtLeast(1.5f)
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, gapLen))
    val tickHalf = 7.dp.toPx() * invScale
    val dotRadius = 3.5.dp.toPx() * invScale

    for (i in 0 until canvasPoints.lastIndex) {
        val startPx = canvasPoints[i]
        val endPx = canvasPoints[i + 1]
        drawLine(
            color = Color.Black.copy(alpha = 0.55f),
            start = startPx,
            end = endPx,
            strokeWidth = shadowStroke,
            cap = StrokeCap.Round,
            pathEffect = dashEffect
        )
        drawLine(
            color = lineColor,
            start = startPx,
            end = endPx,
            strokeWidth = lineStroke,
            cap = StrokeCap.Round,
            pathEffect = dashEffect
        )
    }

    // Perpendicular end-cap ticks on the first and last endpoints
    fun drawEndTick(at: Offset, toward: Offset) {
        val dx = toward.x - at.x
        val dy = toward.y - at.y
        val len = hypot(dx, dy)
        if (len <= 0.5f) return
        val perpX = -dy / len * tickHalf
        val perpY = dx / len * tickHalf
        drawLine(
            color = Color.Black.copy(alpha = 0.6f),
            start = Offset(at.x - perpX, at.y - perpY),
            end = Offset(at.x + perpX, at.y + perpY),
            strokeWidth = shadowStroke * 0.85f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = lineColor,
            start = Offset(at.x - perpX, at.y - perpY),
            end = Offset(at.x + perpX, at.y + perpY),
            strokeWidth = lineStroke,
            cap = StrokeCap.Round
        )
    }
    drawEndTick(canvasPoints.first(), canvasPoints[1])
    drawEndTick(canvasPoints.last(), canvasPoints[canvasPoints.lastIndex - 1])

    // Waypoint dots
    for (pt in canvasPoints) {
        drawCircle(
            color = Color.Black.copy(alpha = 0.65f),
            radius = dotRadius * 1.35f,
            center = pt
        )
        drawCircle(
            color = lineColor,
            radius = dotRadius,
            center = pt
        )
    }
}

@Composable
private fun RulerDistanceBadge(
    text: String,
    anchorCanvasPos: Offset,
    invScale: Float,
    liftDp: Float,
    isPrimary: Boolean
) {
    val density = LocalDensity.current
    var badgeSize by remember { mutableStateOf(IntSize.Zero) }
    val liftPx = with(density) { liftDp.dp.toPx() } * invScale

    Surface(
        modifier = Modifier
            .onSizeChanged { badgeSize = it }
            .offset {
                IntOffset(
                    x = (anchorCanvasPos.x - badgeSize.width * 0.5f).roundToInt(),
                    y = (anchorCanvasPos.y - badgeSize.height * 0.5f - liftPx).roundToInt()
                )
            }
            .graphicsLayer {
                scaleX = invScale
                scaleY = invScale
            },
        shape = RoundedCornerShape(if (isPrimary) 14.dp else 10.dp),
        color = GrimoireColors.SurfaceCard.copy(alpha = if (isPrimary) 0.94f else 0.86f),
        border = BorderStroke(1.dp, if (isPrimary) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze),
        shadowElevation = if (isPrimary) 6.dp else 3.dp
    ) {
        Text(
            text = text,
            color = if (isPrimary) GrimoireColors.OnGoldContainer else GrimoireColors.ParchmentLight,
            fontSize = if (isPrimary) 13.sp else 11.sp,
            fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(
                horizontal = if (isPrimary) 10.dp else 6.dp,
                vertical = if (isPrimary) 4.dp else 2.dp
            )
        )
    }
}

@Composable
fun MapRulerOverlay(
    mapScale: MapScale?,
    isInteractive: Boolean,
    isCalibrating: Boolean,
    pinnedMeasurements: List<RulerMeasurement>,
    activeWaypoints: List<Offset>,
    onActiveWaypointsChange: (List<Offset>) -> Unit,
    onAddPinnedMeasurement: (RulerMeasurement) -> Unit,
    onDeletePinnedMeasurement: (String) -> Unit,
    mapWidthPx: Float,
    mapHeightPx: Float,
    canvasOffsetX: Float,
    canvasOffsetY: Float,
    scaleProvider: () -> Float,
    onPanBy: (Offset) -> Unit,
    onCalibrationDragged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val mapAspect = if (mapHeightPx > 0f) mapWidthPx / mapHeightPx else 1f
    val minCalibrationDragPx = with(density) { 4.dp.toPx() }
    val quickDragThresholdPx = with(density) { 12.dp.toPx() }
    val doubleClickRadiusPx = with(density) { 14.dp.toPx() }

    // Calibration single-drag state
    var calibStartNorm by remember { mutableStateOf<Offset?>(null) }
    var calibCurrentNorm by remember { mutableStateOf<Offset?>(null) }

    // Live cursor position while placing a multi-segment path or quick-dragging
    var hoverNorm by remember { mutableStateOf<Offset?>(null) }

    val currentIsCalibrating by rememberUpdatedState(isCalibrating)
    val currentActiveWaypoints by rememberUpdatedState(activeWaypoints)
    val currentPinned by rememberUpdatedState(pinnedMeasurements)
    val currentOnActiveChange by rememberUpdatedState(onActiveWaypointsChange)
    val currentOnAddPinned by rememberUpdatedState(onAddPinnedMeasurement)
    val currentOnDeletePinned by rememberUpdatedState(onDeletePinnedMeasurement)
    val currentOnPanBy by rememberUpdatedState(onPanBy)
    val currentOnCalibrationDragged by rememberUpdatedState(onCalibrationDragged)
    val currentScaleProvider by rememberUpdatedState(scaleProvider)

    LaunchedEffect(isCalibrating, isInteractive) {
        calibStartNorm = null
        calibCurrentNorm = null
        if (!isInteractive) {
            hoverNorm = null
        }
    }

    fun toNormalized(canvasPos: Offset): Offset = Offset(
        x = (canvasPos.x - canvasOffsetX) / mapWidthPx,
        y = (canvasPos.y - canvasOffsetY) / mapHeightPx
    )

    fun toCanvas(norm: Offset): Offset = Offset(
        x = canvasOffsetX + norm.x * mapWidthPx,
        y = canvasOffsetY + norm.y * mapHeightPx
    )

    val pointerMod = if (isInteractive) {
        Modifier
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)))
            .pointerInput(mapWidthPx, mapHeightPx, canvasOffsetX, canvasOffsetY) {
                if (mapWidthPx <= 0f || mapHeightPx <= 0f) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitPointerEventScope {
                    var isDraggingCalib = false
                    var primaryDown = false
                    var primaryPressCanvasPos = Offset.Zero
                    var primaryPressNorm = Offset.Zero
                    var isQuickDrag = false
                    var lastClickTimeMs = 0L
                    var lastClickCanvasPos = Offset.Zero

                    var rightDown = false
                    var rightPressCanvasPos = Offset.Zero
                    var rightDragging = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        val pos = change.position
                        val scale = currentScaleProvider().coerceAtLeast(0.1f)

                        if (event.type == PointerEventType.Scroll) {
                            continue
                        }

                        // Middle-drag pan
                        if (event.buttons.isTertiaryPressed && !event.buttons.isPrimaryPressed && !event.buttons.isSecondaryPressed) {
                            if (event.type == PointerEventType.Move) {
                                currentOnPanBy(change.positionChangeIgnoreConsumed() * scale)
                            }
                            change.consume()
                            continue
                        }

                        // Right-button: drag (> touchSlop) pans; stationary release undoes last waypoint or deletes pinned ruler
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && !primaryDown) {
                            rightDown = true
                            rightPressCanvasPos = pos
                            rightDragging = false
                            change.consume()
                            continue
                        }
                        if (rightDown) {
                            if (event.type == PointerEventType.Move && event.buttons.isSecondaryPressed) {
                                if (!rightDragging && (pos - rightPressCanvasPos).getDistance() * scale > touchSlop) {
                                    rightDragging = true
                                }
                                if (rightDragging) {
                                    currentOnPanBy(change.positionChangeIgnoreConsumed() * scale)
                                }
                                change.consume()
                                continue
                            }
                            if (event.type == PointerEventType.Release || !event.buttons.isSecondaryPressed) {
                                if (!rightDragging && !currentIsCalibrating) {
                                    val active = currentActiveWaypoints
                                    if (active.isNotEmpty()) {
                                        currentOnActiveChange(active.dropLast(1))
                                    } else {
                                        val norm = toNormalized(pos)
                                        val hitRadiusNorm = (14.dp.toPx() / scale) / mapWidthPx
                                        val hit = hitTestRulerMeasurement(
                                            measurements = currentPinned,
                                            mapX = norm.x,
                                            mapY = norm.y,
                                            mapAspect = mapAspect,
                                            hitRadiusNorm = hitRadiusNorm
                                        )
                                        if (hit != null) {
                                            currentOnDeletePinned(hit.id)
                                        }
                                    }
                                }
                                rightDown = false
                                rightDragging = false
                                change.consume()
                                continue
                            }
                        }

                        when (event.type) {
                            PointerEventType.Exit -> {
                                hoverNorm = null
                            }
                            PointerEventType.Press -> {
                                if (event.buttons.isPrimaryPressed && !event.keyboardModifiers.isAltPressed) {
                                    val norm = toNormalized(pos)
                                    if (currentIsCalibrating) {
                                        calibStartNorm = norm
                                        calibCurrentNorm = norm
                                        isDraggingCalib = true
                                    } else {
                                        primaryDown = true
                                        primaryPressCanvasPos = pos
                                        primaryPressNorm = norm
                                        isQuickDrag = false
                                        hoverNorm = norm
                                    }
                                    change.consume()
                                }
                            }
                            PointerEventType.Move -> {
                                val norm = toNormalized(pos)
                                if (isDraggingCalib && event.buttons.isPrimaryPressed) {
                                    calibCurrentNorm = norm
                                    change.consume()
                                } else if (primaryDown && event.buttons.isPrimaryPressed) {
                                    hoverNorm = norm
                                    if (!isQuickDrag && currentActiveWaypoints.isEmpty() &&
                                        (pos - primaryPressCanvasPos).getDistance() * scale > quickDragThresholdPx
                                    ) {
                                        isQuickDrag = true
                                        currentOnActiveChange(listOf(primaryPressNorm))
                                    }
                                    change.consume()
                                } else {
                                    hoverNorm = norm
                                }
                            }
                            PointerEventType.Release -> {
                                if (isDraggingCalib && !event.buttons.isPrimaryPressed) {
                                    val start = calibStartNorm
                                    val end = toNormalized(pos)
                                    isDraggingCalib = false
                                    if (start != null) {
                                        val startPx = toCanvas(start)
                                        val endPx = toCanvas(end)
                                        val screenDistPx = hypot(endPx.x - startPx.x, endPx.y - startPx.y) * scale
                                        if (screenDistPx > minCalibrationDragPx) {
                                            val normDist = normalizedWidthDistance(
                                                start.x, start.y, end.x, end.y, mapAspect
                                            )
                                            if (normDist > 1e-5f) {
                                                currentOnCalibrationDragged(normDist)
                                            }
                                        }
                                    }
                                    calibStartNorm = null
                                    calibCurrentNorm = null
                                    change.consume()
                                } else if (primaryDown && !event.buttons.isPrimaryPressed) {
                                    val releaseNorm = toNormalized(pos)
                                    primaryDown = false
                                    if (isQuickDrag) {
                                        // Quick straight drag -> finish and pin a 2-point ruler immediately
                                        isQuickDrag = false
                                        val active = currentActiveWaypoints
                                        if (active.isNotEmpty()) {
                                            val pts = active + releaseNorm
                                            if (polylineNormalizedDistance(pts, mapAspect) > 1e-5f) {
                                                currentOnAddPinned(RulerMeasurement(points = pts))
                                            }
                                            currentOnActiveChange(emptyList())
                                        }
                                    } else {
                                        // Click -> add waypoint, or double-click to finish & pin current path
                                        val now = System.currentTimeMillis()
                                        val isDoubleClick = (now - lastClickTimeMs) <= DOUBLE_CLICK_MS &&
                                            (pos - lastClickCanvasPos).getDistance() * scale <= doubleClickRadiusPx
                                        lastClickTimeMs = now
                                        lastClickCanvasPos = pos

                                        val active = currentActiveWaypoints
                                        if (isDoubleClick && active.size >= 2) {
                                            currentOnAddPinned(RulerMeasurement(points = active))
                                            currentOnActiveChange(emptyList())
                                            lastClickTimeMs = 0L
                                        } else {
                                            currentOnActiveChange(active + releaseNorm)
                                        }
                                    }
                                    change.consume()
                                }
                            }
                        }
                    }
                }
            }
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize().then(pointerMod)) {
        if (mapWidthPx <= 0f || mapHeightPx <= 0f) return@Box
        val invScale = 1f / scaleProvider().coerceAtLeast(0.1f)

        // Build active preview polyline (calibration drag OR interactive multi-segment path)
        val previewPoints: List<Offset> = when {
            isCalibrating && calibStartNorm != null && calibCurrentNorm != null ->
                listOf(calibStartNorm!!, calibCurrentNorm!!)
            isInteractive && !isCalibrating && activeWaypoints.isNotEmpty() -> {
                val cursor = hoverNorm
                if (cursor != null) activeWaypoints + cursor else activeWaypoints
            }
            else -> emptyList()
        }

        // 1. Vector layer for all pinned rulers + live preview
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasInvScale = 1f / scaleProvider().coerceAtLeast(0.1f)
            for (measurement in pinnedMeasurements) {
                drawRulerPolyline(
                    canvasPoints = measurement.points.map(::toCanvas),
                    lineColor = GrimoireColors.GoldPrimary,
                    invScale = canvasInvScale
                )
            }
            if (previewPoints.size >= 2) {
                drawRulerPolyline(
                    canvasPoints = previewPoints.map(::toCanvas),
                    lineColor = GrimoireColors.GoldBright,
                    invScale = canvasInvScale
                )
            } else if (previewPoints.size == 1) {
                val pt = toCanvas(previewPoints.first())
                val dotRadius = 3.5.dp.toPx() * canvasInvScale
                drawCircle(Color.Black.copy(alpha = 0.65f), radius = dotRadius * 1.35f, center = pt)
                drawCircle(GrimoireColors.GoldBright, radius = dotRadius, center = pt)
            }
        }

        // 2. Distance badges for pinned measurements
        for (measurement in pinnedMeasurements) {
            val pts = measurement.points
            if (pts.size < 2) continue
            val canvasPts = pts.map(::toCanvas)
            val segDists = segmentNormalizedDistances(pts, mapAspect)
            val totalDist = segDists.sum()
            if (totalDist <= 1e-5f) continue

            // Per-segment mini badges for multi-segment paths
            if (pts.size > 2) {
                for (i in segDists.indices) {
                    val a = canvasPts[i]
                    val b = canvasPts[i + 1]
                    if (hypot(b.x - a.x, b.y - a.y) * scaleProvider() < 48f) continue
                    RulerDistanceBadge(
                        text = formatShortSegmentDistance(segDists[i], mapScale),
                        anchorCanvasPos = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f),
                        invScale = invScale,
                        liftDp = 12f,
                        isPrimary = false
                    )
                }
            }

            // Total distance badge at the midpoint (single segment) or final endpoint (multi-segment)
            val totalAnchor = if (pts.size == 2) {
                Offset((canvasPts[0].x + canvasPts[1].x) * 0.5f, (canvasPts[0].y + canvasPts[1].y) * 0.5f)
            } else {
                canvasPts.last()
            }
            RulerDistanceBadge(
                text = formatMeasuredDistance(
                    normWidthDist = totalDist,
                    scale = mapScale,
                    squareLabel = strings.map.scaleSquaresShort,
                    percentLabel = strings.map::scaleUncalibratedPercent
                ),
                anchorCanvasPos = totalAnchor,
                invScale = invScale,
                liftDp = 18f,
                isPrimary = true
            )
        }

        // 3. Distance badges for the active preview path
        if (previewPoints.size >= 2) {
            val canvasPts = previewPoints.map(::toCanvas)
            val segDists = segmentNormalizedDistances(previewPoints, mapAspect)
            val totalDist = segDists.sum()
            val lastLenPx = hypot(
                canvasPts.last().x - canvasPts[canvasPts.lastIndex - 1].x,
                canvasPts.last().y - canvasPts[canvasPts.lastIndex - 1].y
            )
            if (totalDist > 1e-5f && (previewPoints.size > 2 || lastLenPx > 4f)) {
                if (previewPoints.size > 2 && !isCalibrating) {
                    for (i in segDists.indices) {
                        val a = canvasPts[i]
                        val b = canvasPts[i + 1]
                        if (hypot(b.x - a.x, b.y - a.y) * scaleProvider() < 48f) continue
                        RulerDistanceBadge(
                            text = formatShortSegmentDistance(segDists[i], mapScale),
                            anchorCanvasPos = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f),
                            invScale = invScale,
                            liftDp = 12f,
                            isPrimary = false
                        )
                    }
                }
                val totalAnchor = if (previewPoints.size == 2) {
                    Offset((canvasPts[0].x + canvasPts[1].x) * 0.5f, (canvasPts[0].y + canvasPts[1].y) * 0.5f)
                } else {
                    canvasPts.last()
                }
                RulerDistanceBadge(
                    text = formatMeasuredDistance(
                        normWidthDist = totalDist,
                        scale = if (isCalibrating) null else mapScale,
                        squareLabel = strings.map.scaleSquaresShort,
                        percentLabel = strings.map::scaleUncalibratedPercent
                    ),
                    anchorCanvasPos = totalAnchor,
                    invScale = invScale,
                    liftDp = 18f,
                    isPrimary = true
                )
            }
        }
    }
}

@Composable
fun MapScaleCalibrationDialog(
    initialUnit: String = "ft",
    onDismiss: () -> Unit,
    onConfirm: (realDistance: Float, unit: String) -> Unit
) {
    var distanceText by remember { mutableStateOf("30") }
    var selectedUnit by remember {
        mutableStateOf(if (initialUnit in SCALE_UNITS) initialUnit else "ft")
    }
    val parsedDistance = distanceText.trim().replace(',', '.').toFloatOrNull()
    val isValid = parsedDistance != null && parsedDistance.isFinite() && parsedDistance > 0f

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GrimoireColors.SurfaceCard,
        titleContentColor = GrimoireColors.ParchmentLight,
        textContentColor = GrimoireColors.ParchmentLight,
        title = {
            Text(
                text = strings.map.scaleDialogTitle,
                color = GrimoireColors.ParchmentLight,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = distanceText,
                    onValueChange = { distanceText = it },
                    label = { Text(strings.map.scaleDistanceLabel, color = GrimoireColors.ParchmentMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = GrimoireColors.GoldPrimary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze,
                        cursorColor = GrimoireColors.GoldBright
                    )
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.map.scaleUnitLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = GrimoireColors.ParchmentMuted
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (unit in SCALE_UNITS) {
                            val selected = unit == selectedUnit
                            Button(
                                onClick = { selectedUnit = unit },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selected) GrimoireColors.GoldPrimary else GrimoireColors.Surface,
                                    contentColor = if (selected) GrimoireColors.Background else GrimoireColors.ParchmentLight
                                ),
                                border = if (selected) null else BorderStroke(1.dp, GrimoireColors.BorderBronze)
                            ) {
                                Text(unit, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = parsedDistance ?: return@Button
                    onConfirm(value, selectedUnit)
                },
                enabled = isValid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = GrimoireColors.GoldPrimary,
                    contentColor = GrimoireColors.Background,
                    disabledContainerColor = GrimoireColors.SurfaceHover,
                    disabledContentColor = GrimoireColors.ParchmentDim
                )
            ) {
                Text(strings.common.save)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.ParchmentLight)
            ) {
                Text(strings.common.cancel)
            }
        }
    )
}
