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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private val SCALE_UNITS = listOf("ft", "m", "km", "mi", "sq")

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

@Composable
fun MapRulerOverlay(
    mapScale: MapScale?,
    isCalibrating: Boolean,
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

    var dragStartNorm by remember { mutableStateOf<Offset?>(null) }
    var dragCurrentNorm by remember { mutableStateOf<Offset?>(null) }
    var badgeSize by remember { mutableStateOf(IntSize.Zero) }

    val currentIsCalibrating by rememberUpdatedState(isCalibrating)
    val currentOnPanBy by rememberUpdatedState(onPanBy)
    val currentOnCalibrationDragged by rememberUpdatedState(onCalibrationDragged)
    val currentScaleProvider by rememberUpdatedState(scaleProvider)

    LaunchedEffect(isCalibrating) {
        dragStartNorm = null
        dragCurrentNorm = null
    }

    fun toNormalized(canvasPos: Offset): Offset = Offset(
        x = (canvasPos.x - canvasOffsetX) / mapWidthPx,
        y = (canvasPos.y - canvasOffsetY) / mapHeightPx
    )

    fun toCanvas(norm: Offset): Offset = Offset(
        x = canvasOffsetX + norm.x * mapWidthPx,
        y = canvasOffsetY + norm.y * mapHeightPx
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)))
            .pointerInput(mapWidthPx, mapHeightPx, canvasOffsetX, canvasOffsetY) {
                if (mapWidthPx <= 0f || mapHeightPx <= 0f) return@pointerInput
                awaitPointerEventScope {
                    var isDraggingRuler = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        val isPanningButton = event.buttons.isTertiaryPressed || event.buttons.isSecondaryPressed
                        when (event.type) {
                            PointerEventType.Press -> {
                                if (event.buttons.isPrimaryPressed && !event.keyboardModifiers.isAltPressed) {
                                    val norm = toNormalized(change.position)
                                    dragStartNorm = norm
                                    dragCurrentNorm = norm
                                    isDraggingRuler = true
                                    change.consume()
                                }
                            }
                            PointerEventType.Move -> {
                                if (isDraggingRuler && event.buttons.isPrimaryPressed) {
                                    dragCurrentNorm = toNormalized(change.position)
                                    change.consume()
                                } else if (isPanningButton && !event.buttons.isPrimaryPressed) {
                                    currentOnPanBy(change.positionChangeIgnoreConsumed() * currentScaleProvider())
                                    change.consume()
                                }
                            }
                            PointerEventType.Release -> {
                                if (isDraggingRuler && !event.buttons.isPrimaryPressed) {
                                    val start = dragStartNorm
                                    val end = toNormalized(change.position)
                                    isDraggingRuler = false
                                    if (start != null && currentIsCalibrating) {
                                        val startPx = toCanvas(start)
                                        val endPx = toCanvas(end)
                                        val screenDistPx = hypot(endPx.x - startPx.x, endPx.y - startPx.y) *
                                            currentScaleProvider().coerceAtLeast(0.1f)
                                        if (screenDistPx > minCalibrationDragPx) {
                                            val normDist = normalizedWidthDistance(
                                                start.x, start.y, end.x, end.y, mapAspect
                                            )
                                            if (normDist > 1e-5f) {
                                                currentOnCalibrationDragged(normDist)
                                            }
                                        }
                                    }
                                    dragStartNorm = null
                                    dragCurrentNorm = null
                                    change.consume()
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val start = dragStartNorm
        val end = dragCurrentNorm
        if (start != null && end != null && mapWidthPx > 0f && mapHeightPx > 0f) {
            val startPx = toCanvas(start)
            val endPx = toCanvas(end)
            val dx = endPx.x - startPx.x
            val dy = endPx.y - startPx.y
            val lenPx = hypot(dx, dy)
            val normDist = normalizedWidthDistance(start.x, start.y, end.x, end.y, mapAspect)
            val labelText = formatMeasuredDistance(
                normWidthDist = normDist,
                scale = if (isCalibrating) null else mapScale,
                squareLabel = strings.map.scaleSquaresShort,
                percentLabel = strings.map::scaleUncalibratedPercent
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val invScale = 1f / scaleProvider().coerceAtLeast(0.1f)
                val lineStroke = (2.5.dp.toPx() * invScale).coerceAtLeast(0.75f)
                val shadowStroke = (4.5.dp.toPx() * invScale).coerceAtLeast(1.25f)
                val dashLen = (8.dp.toPx() * invScale).coerceAtLeast(2f)
                val gapLen = (5.dp.toPx() * invScale).coerceAtLeast(1.5f)
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, gapLen))

                // Dark backdrop stroke keeps the dashed gold line legible on bright parchment
                drawLine(
                    color = Color.Black.copy(alpha = 0.55f),
                    start = startPx,
                    end = endPx,
                    strokeWidth = shadowStroke,
                    cap = StrokeCap.Round,
                    pathEffect = dashEffect
                )
                drawLine(
                    color = GrimoireColors.GoldBright,
                    start = startPx,
                    end = endPx,
                    strokeWidth = lineStroke,
                    cap = StrokeCap.Round,
                    pathEffect = dashEffect
                )

                // Perpendicular end-cap ticks
                val tickHalf = 7.dp.toPx() * invScale
                if (lenPx > 0.5f) {
                    val perpX = -dy / lenPx * tickHalf
                    val perpY = dx / lenPx * tickHalf
                    for (pt in listOf(startPx, endPx)) {
                        drawLine(
                            color = Color.Black.copy(alpha = 0.6f),
                            start = Offset(pt.x - perpX, pt.y - perpY),
                            end = Offset(pt.x + perpX, pt.y + perpY),
                            strokeWidth = shadowStroke * 0.85f,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = GrimoireColors.GoldBright,
                            start = Offset(pt.x - perpX, pt.y - perpY),
                            end = Offset(pt.x + perpX, pt.y + perpY),
                            strokeWidth = lineStroke,
                            cap = StrokeCap.Round
                        )
                    }
                }

                val dotRadius = 3.5.dp.toPx() * invScale
                for (pt in listOf(startPx, endPx)) {
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.65f),
                        radius = dotRadius * 1.35f,
                        center = pt
                    )
                    drawCircle(
                        color = GrimoireColors.GoldBright,
                        radius = dotRadius,
                        center = pt
                    )
                }
            }

            if (lenPx > 4f) {
                val midX = (startPx.x + endPx.x) * 0.5f
                val midY = (startPx.y + endPx.y) * 0.5f
                val invScale = 1f / scaleProvider().coerceAtLeast(0.1f)
                val badgeLiftPx = with(density) { 18.dp.toPx() } * invScale

                Surface(
                    modifier = Modifier
                        .onSizeChanged { badgeSize = it }
                        .offset {
                            IntOffset(
                                x = (midX - badgeSize.width * 0.5f).roundToInt(),
                                y = (midY - badgeSize.height * 0.5f - badgeLiftPx).roundToInt()
                            )
                        }
                        .graphicsLayer {
                            scaleX = invScale
                            scaleY = invScale
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = GrimoireColors.SurfaceCard.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, GrimoireColors.GoldPrimary),
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = labelText,
                        color = GrimoireColors.OnGoldContainer,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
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
