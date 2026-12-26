package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import java.awt.Cursor
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val EXTENDED_CANVAS_MARGIN_FRAC = 0.50f
private const val HIGHLIGHTER_ALPHA = 0.38f
private const val HIGHLIGHTER_RADIUS_MULTIPLIER = 2.6f
private const val SHAPE_FILL_ALPHA = 0.16f
private const val ERASER_RADIUS_DP = 16f

internal fun parseNoteColor(colorULong: String): Color = try {
    Color(colorULong.toULong())
} catch (_: Exception) {
    GrimoireColors.GoldBright
}

private fun outlineToPath(outline: List<Offset>): Path = Path().apply {
    if (outline.isEmpty()) return@apply
    moveTo(outline.first().x, outline.first().y)
    for (i in 1 until outline.size) {
        lineTo(outline[i].x, outline[i].y)
    }
    close()
}

private data class NoteContextMenuState(
    val element: MapNoteElement,
    val canvasPosition: Offset
)

/**
 * Vector notes overlay for both DM persistent notes and Player Preview temporary notes.
 * Sized to the outer War Table / canvas box; map coordinates are anchored at ([canvasOffsetX], [canvasOffsetY]).
 * When [activeTool] is null, no empty-space pointer events are consumed so markers and map pan/zoom work untouched.
 */
@Composable
fun MapNotesCanvas(
    elements: List<MapNoteElement>,
    activeTool: MapNoteTool?,
    activeColor: Color,
    activeThickness: MapNoteThickness,
    activeShapeKind: MapNoteShapeKind,
    isDashed: Boolean,
    selectedElementId: String?,
    extendedCanvas: Boolean,
    isPlayerPreview: Boolean,
    mapWidthPx: Float,
    mapHeightPx: Float,
    canvasOffsetX: Float,
    canvasOffsetY: Float,
    scaleProvider: () -> Float,
    entitiesById: Map<String, Entity>,
    fightIdByEntityId: Map<String, String>,
    onSelectElement: (String?) -> Unit,
    onAddElement: (MapNoteElement) -> Unit,
    onMoveElement: (id: String, dxNorm: Float, dyNorm: Float) -> Unit,
    onEditTextNote: (TextNote) -> Unit,
    onDeleteElements: (Set<String>) -> Unit,
    onRecolorElement: (id: String, colorULong: String) -> Unit,
    onToggleDashed: (id: String) -> Unit,
    onRequestNewTextAt: (mapX: Float, mapY: Float) -> Unit,
    onOpenEntityPopout: (String) -> Unit,
    onOpenFight: (FightRequest) -> Unit,
    onPanBy: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val mapAspect = if (mapHeightPx > 0f) mapWidthPx / mapHeightPx else 1f

    // Keep measured text note bounds in normalized map coordinates for hit-testing, erasing, and selection frames
    val textBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    LaunchedEffect(elements) {
        val validIds = elements.filterIsInstance<TextNote>().mapTo(HashSet()) { it.id }
        textBoundsMap.keys.retainAll(validIds)
    }

    // Cache tessellated stroke paths so panning/zooming does not rebuild polygons on every frame
    val cachedStrokePaths = remember(elements, mapWidthPx, mapHeightPx) {
        if (mapWidthPx <= 0f || mapHeightPx <= 0f) {
            emptyMap()
        } else {
            elements.filterIsInstance<StrokeNote>().associate { note ->
                val radiusPx = (note.baseWidthNorm * mapWidthPx * 0.5f) *
                    if (note.isHighlighter) HIGHLIGHTER_RADIUS_MULTIPLIER else 1f
                val outline = buildStrokeOutline(note.points, radiusPx, mapWidthPx, mapHeightPx)
                note.id to outlineToPath(outline)
            }
        }
    }

    // Live interactive state
    var hoverCanvasPos by remember { mutableStateOf<Offset?>(null) }
    val liveStrokeSamples = remember { mutableStateListOf<RawStrokeSample>() }
    var liveDragStartNorm by remember { mutableStateOf<Offset?>(null) }
    var liveDragCurrentNorm by remember { mutableStateOf<Offset?>(null) }
    var draggingElementId by remember { mutableStateOf<String?>(null) }
    var dragDeltaNorm by remember { mutableStateOf(Offset.Zero) }
    val erasingIds = remember { mutableStateListOf<String>() }
    var contextMenuState by remember { mutableStateOf<NoteContextMenuState?>(null) }

    // Clear transient tool state when switching tools
    LaunchedEffect(activeTool) {
        liveStrokeSamples.clear()
        liveDragStartNorm = null
        liveDragCurrentNorm = null
        draggingElementId = null
        dragDeltaNorm = Offset.Zero
        erasingIds.clear()
        if (activeTool == null) {
            contextMenuState = null
            hoverCanvasPos = null
        }
    }

    val currentElements by rememberUpdatedState(elements)
    val currentColor by rememberUpdatedState(activeColor)
    val currentThickness by rememberUpdatedState(activeThickness)
    val currentShapeKind by rememberUpdatedState(activeShapeKind)
    val currentDashed by rememberUpdatedState(isDashed)
    val currentOnSelect by rememberUpdatedState(onSelectElement)
    val currentOnAdd by rememberUpdatedState(onAddElement)
    val currentOnMove by rememberUpdatedState(onMoveElement)
    val currentOnEditText by rememberUpdatedState(onEditTextNote)
    val currentOnDelete by rememberUpdatedState(onDeleteElements)
    val currentOnRequestNewText by rememberUpdatedState(onRequestNewTextAt)
    val currentOnPanBy by rememberUpdatedState(onPanBy)

    val pointerIcon = when (activeTool) {
        null -> PointerIcon.Default
        MapNoteTool.SELECT -> PointerIcon.Default
        MapNoteTool.TEXT -> PointerIcon(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR))
        else -> PointerIcon(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR))
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Vector layer: strokes, arrows, shapes, live previews, selection outline, extended canvas frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (mapWidthPx <= 0f || mapHeightPx <= 0f) return@Canvas
            val scale = scaleProvider().coerceAtLeast(0.1f)
            val eraserSet = erasingIds.toHashSet()

            // Subtle dashed extended canvas boundary while editing
            if (extendedCanvas && activeTool != null) {
                val frameStroke = (1.5.dp.toPx() / scale).coerceAtLeast(0.5f)
                val dashLen = (8.dp.toPx() / scale).coerceAtLeast(2f)
                val gapLen = (6.dp.toPx() / scale).coerceAtLeast(2f)
                val extTopLeft = Offset(
                    canvasOffsetX - EXTENDED_CANVAS_MARGIN_FRAC * mapWidthPx,
                    canvasOffsetY - EXTENDED_CANVAS_MARGIN_FRAC * mapHeightPx
                )
                val extSize = Size(
                    mapWidthPx * (1f + EXTENDED_CANVAS_MARGIN_FRAC * 2f),
                    mapHeightPx * (1f + EXTENDED_CANVAS_MARGIN_FRAC * 2f)
                )
                drawRect(
                    color = GrimoireColors.GoldPrimary.copy(alpha = 0.35f),
                    topLeft = extTopLeft,
                    size = extSize,
                    style = Stroke(
                        width = frameStroke,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLen, gapLen))
                    )
                )
            }

            // Committed vector elements
            for (element in elements) {
                val dimFactor = if (element.id in eraserSet) 0.25f else 1f
                val moveDxPx = if (element.id == draggingElementId) dragDeltaNorm.x * mapWidthPx else 0f
                val moveDyPx = if (element.id == draggingElementId) dragDeltaNorm.y * mapHeightPx else 0f
                val baseColor = parseNoteColor(element.colorULong)

                when (element) {
                    is StrokeNote -> {
                        val path = cachedStrokePaths[element.id] ?: continue
                        val alpha = (if (element.isHighlighter) HIGHLIGHTER_ALPHA else 1f) * dimFactor
                        translate(left = canvasOffsetX + moveDxPx, top = canvasOffsetY + moveDyPx) {
                            drawPath(path = path, color = baseColor.copy(alpha = alpha), style = Fill)
                        }
                    }
                    is ArrowNote -> {
                        drawArrowElement(
                            start = Offset(
                                canvasOffsetX + element.startX * mapWidthPx + moveDxPx,
                                canvasOffsetY + element.startY * mapHeightPx + moveDyPx
                            ),
                            end = Offset(
                                canvasOffsetX + element.endX * mapWidthPx + moveDxPx,
                                canvasOffsetY + element.endY * mapHeightPx + moveDyPx
                            ),
                            strokeWidthPx = (element.strokeWidthNorm * mapWidthPx).coerceAtLeast(1.5f),
                            color = baseColor.copy(alpha = dimFactor),
                            isDashed = element.isDashed
                        )
                    }
                    is ShapeNote -> {
                        drawShapeElement(
                            kind = element.kind,
                            x1Px = canvasOffsetX + element.x1 * mapWidthPx + moveDxPx,
                            y1Px = canvasOffsetY + element.y1 * mapHeightPx + moveDyPx,
                            x2Px = canvasOffsetX + element.x2 * mapWidthPx + moveDxPx,
                            y2Px = canvasOffsetY + element.y2 * mapHeightPx + moveDyPx,
                            strokeWidthPx = (element.strokeWidthNorm * mapWidthPx).coerceAtLeast(1.5f),
                            color = baseColor,
                            isFilled = element.isFilled,
                            isDashed = element.isDashed,
                            dimFactor = dimFactor
                        )
                    }
                    is TextNote -> Unit // Rendered in composable layer below
                }
            }

            // Live Pen / Highlighter stroke preview
            if ((activeTool == MapNoteTool.PEN || activeTool == MapNoteTool.HIGHLIGHTER) && liveStrokeSamples.isNotEmpty()) {
                val isHl = activeTool == MapNoteTool.HIGHLIGHTER
                val smoothed = smoothAndWeightStroke(
                    samples = liveStrokeSamples,
                    mapAspect = mapAspect,
                    isHighlighter = isHl
                )
                val radiusPx = (activeThickness.widthNorm * mapWidthPx * 0.5f) *
                    if (isHl) HIGHLIGHTER_RADIUS_MULTIPLIER else 1f
                val outline = buildStrokeOutline(smoothed, radiusPx, mapWidthPx, mapHeightPx)
                val livePath = outlineToPath(outline)
                val alpha = if (isHl) HIGHLIGHTER_ALPHA else 1f
                translate(left = canvasOffsetX, top = canvasOffsetY) {
                    drawPath(path = livePath, color = activeColor.copy(alpha = alpha), style = Fill)
                }
            }

            // Live Arrow / Shape drag preview
            val startNorm = liveDragStartNorm
            val endNorm = liveDragCurrentNorm
            if (startNorm != null && endNorm != null) {
                val strokeWidthPx = (activeThickness.widthNorm * mapWidthPx).coerceAtLeast(1.5f)
                when (activeTool) {
                    MapNoteTool.ARROW -> drawArrowElement(
                        start = Offset(canvasOffsetX + startNorm.x * mapWidthPx, canvasOffsetY + startNorm.y * mapHeightPx),
                        end = Offset(canvasOffsetX + endNorm.x * mapWidthPx, canvasOffsetY + endNorm.y * mapHeightPx),
                        strokeWidthPx = strokeWidthPx,
                        color = activeColor,
                        isDashed = isDashed
                    )
                    MapNoteTool.SHAPE -> drawShapeElement(
                        kind = activeShapeKind,
                        x1Px = canvasOffsetX + startNorm.x * mapWidthPx,
                        y1Px = canvasOffsetY + startNorm.y * mapHeightPx,
                        x2Px = canvasOffsetX + endNorm.x * mapWidthPx,
                        y2Px = canvasOffsetY + endNorm.y * mapHeightPx,
                        strokeWidthPx = strokeWidthPx,
                        color = activeColor,
                        isFilled = true,
                        isDashed = isDashed,
                        dimFactor = 1f
                    )
                    else -> Unit
                }
            }

            // Dashed gold selection outline
            if (selectedElementId != null) {
                val selected = elements.find { it.id == selectedElementId }
                if (selected != null) {
                    val moveDxPx = if (selected.id == draggingElementId) dragDeltaNorm.x * mapWidthPx else 0f
                    val moveDyPx = if (selected.id == draggingElementId) dragDeltaNorm.y * mapHeightPx else 0f
                    val bounds = elementCanvasBounds(
                        element = selected,
                        mapWidthPx = mapWidthPx,
                        mapHeightPx = mapHeightPx,
                        canvasOffsetX = canvasOffsetX + moveDxPx,
                        canvasOffsetY = canvasOffsetY + moveDyPx,
                        textBounds = textBoundsMap[selected.id]
                    )
                    if (bounds != null) {
                        val pad = (6.dp.toPx() / scale).coerceAtLeast(2f)
                        val lineW = (1.5.dp.toPx() / scale).coerceAtLeast(0.6f)
                        val dash = (6.dp.toPx() / scale).coerceAtLeast(2f)
                        drawRect(
                            color = GrimoireColors.GoldBright,
                            topLeft = Offset(bounds.left - pad, bounds.top - pad),
                            size = Size(bounds.width + pad * 2f, bounds.height + pad * 2f),
                            style = Stroke(
                                width = lineW,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.7f))
                            )
                        )
                    }
                }
            }

            // Translucent circular eraser cursor
            if (activeTool == MapNoteTool.ERASER) {
                val cursor = hoverCanvasPos
                if (cursor != null) {
                    val radius = ERASER_RADIUS_DP.dp.toPx() / scale
                    val strokeW = (1.5.dp.toPx() / scale).coerceAtLeast(0.6f)
                    drawCircle(
                        color = GrimoireColors.CrimsonError.copy(alpha = 0.18f),
                        radius = radius,
                        center = cursor
                    )
                    drawCircle(
                        color = GrimoireColors.ParchmentLight.copy(alpha = 0.85f),
                        radius = radius,
                        center = cursor,
                        style = Stroke(width = strokeW)
                    )
                }
            }
        }

        // 2. Text notes layer
        if (mapWidthPx > 0f && mapHeightPx > 0f) {
            val eraserSet = erasingIds.toHashSet()
            elements.filterIsInstance<TextNote>().forEach { note ->
                val dimFactor = if (note.id in eraserSet) 0.25f else 1f
                val isSelected = note.id == selectedElementId
                val moveDxNorm = if (note.id == draggingElementId) dragDeltaNorm.x else 0f
                val moveDyNorm = if (note.id == draggingElementId) dragDeltaNorm.y else 0f
                val noteColor = parseNoteColor(note.colorULong)

                val anchorX = (canvasOffsetX + (note.x + moveDxNorm) * mapWidthPx).roundToInt()
                val anchorY = (canvasOffsetY + (note.y + moveDyNorm) * mapHeightPx).roundToInt()

                Box(
                    modifier = Modifier
                        .offset { IntOffset(anchorX, anchorY) }
                        .onSizeChanged { size ->
                            if (size.width > 0 && size.height > 0) {
                                textBoundsMap[note.id] = Rect(
                                    left = note.x,
                                    top = note.y,
                                    right = note.x + size.width / mapWidthPx,
                                    bottom = note.y + size.height / mapHeightPx
                                )
                            }
                        }
                        .background(
                            color = GrimoireColors.Surface.copy(alpha = 0.84f * dimFactor),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) GrimoireColors.GoldBright else noteColor.copy(alpha = 0.45f * dimFactor),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    if (isPlayerPreview) {
                        // Player Preview: strictly plain text, no entity links or popouts
                        Text(
                            text = note.text,
                            color = noteColor.copy(alpha = dimFactor),
                            fontSize = note.fontSizeSp.sp,
                            fontWeight = FontWeight.Medium
                        )
                    } else {
                        val linksClickable = activeTool == null
                        val unknownLabel = strings.entities.unknownEntity
                        val annotated = remember(note.text, entitiesById, fightIdByEntityId, linksClickable, noteColor, dimFactor, unknownLabel) {
                            buildAnnotatedString {
                                for (segment in parseNoteTextSegments(note.text)) {
                                    when (segment) {
                                        is NoteTextSegment.Plain -> {
                                            withStyle(SpanStyle(color = noteColor.copy(alpha = dimFactor))) {
                                                append(segment.text)
                                            }
                                        }
                                        is NoteTextSegment.EntityRef -> {
                                            val entity = entitiesById[segment.entityId]
                                            if (entity == null) {
                                                withStyle(
                                                    SpanStyle(
                                                        color = GrimoireColors.ParchmentDim.copy(alpha = dimFactor),
                                                        fontWeight = FontWeight.Medium
                                                    )
                                                ) {
                                                    append(unknownLabel)
                                                }
                                            } else {
                                                val linkColor = parseEntityColor(entity.color).copy(alpha = dimFactor)
                                                val style = SpanStyle(
                                                    color = linkColor,
                                                    fontWeight = FontWeight.SemiBold,
                                                    textDecoration = TextDecoration.Underline
                                                )
                                                if (linksClickable) {
                                                    withLink(
                                                        LinkAnnotation.Clickable(
                                                            tag = segment.entityId,
                                                            styles = TextLinkStyles(style = style),
                                                            linkInteractionListener = {
                                                                val fightId = fightIdByEntityId[segment.entityId]
                                                                if (fightId != null) {
                                                                    onOpenFight(FightRequest(fightId))
                                                                } else {
                                                                    onOpenEntityPopout(entity.name)
                                                                }
                                                            }
                                                        )
                                                    ) {
                                                        append(entity.name)
                                                    }
                                                } else {
                                                    withStyle(style) {
                                                        append(entity.name)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = annotated,
                            fontSize = note.fontSizeSp.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 3. Interactive pointer layer (only mounted when a note tool is active so empty-space events stay untouched otherwise)
        if (activeTool != null && mapWidthPx > 0f && mapHeightPx > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerHoverIcon(pointerIcon)
                    .pointerInput(activeTool, extendedCanvas, mapWidthPx, mapHeightPx, canvasOffsetX, canvasOffsetY) {
                        val minDragPx = 4.dp.toPx()
                        val touchSlop = viewConfiguration.touchSlop

                        fun toMapNorm(canvasPos: Offset) = Offset(
                            (canvasPos.x - canvasOffsetX) / mapWidthPx,
                            (canvasPos.y - canvasOffsetY) / mapHeightPx
                        )

                        fun clampToBounds(mapPos: Offset): Offset {
                            val minCoord = if (extendedCanvas) -EXTENDED_CANVAS_MARGIN_FRAC else 0f
                            val maxCoord = if (extendedCanvas) 1f + EXTENDED_CANVAS_MARGIN_FRAC else 1f
                            return Offset(
                                mapPos.x.coerceIn(minCoord, maxCoord),
                                mapPos.y.coerceIn(minCoord, maxCoord)
                            )
                        }

                        var rightDown = false
                        var rightPressCanvasPos = Offset.Zero
                        var rightDragging = false

                        var primaryDown = false
                        var dragCandidateId: String? = null
                        var dragStartCanvas = Offset.Zero
                        var dragStartMap = Offset.Zero
                        var isDraggingMove = false
                        var lastClickTimeMs = 0L
                        var lastClickElementId: String? = null
                        var lastClickCanvasPos = Offset.Zero
                        var lastEraserMap = Offset.Zero

                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val firstChange = event.changes.firstOrNull() ?: continue
                                val pos = firstChange.position
                                hoverCanvasPos = if (event.type == PointerEventType.Exit) null else pos

                                if (event.type == PointerEventType.Scroll) {
                                    // Leave wheel zoom to MapViewer
                                    continue
                                }

                                val scale = scaleProvider().coerceAtLeast(0.1f)

                                // Middle-drag pan
                                if (event.buttons.isTertiaryPressed && !event.buttons.isPrimaryPressed && !event.buttons.isSecondaryPressed) {
                                    if (event.type == PointerEventType.Move) {
                                        currentOnPanBy(firstChange.positionChangeIgnoreConsumed() * scale)
                                    }
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                // Right-button: drag (> touchSlop) pans; stationary release (<= touchSlop) opens context menu
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && !primaryDown) {
                                    rightDown = true
                                    rightPressCanvasPos = pos
                                    rightDragging = false
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                if (rightDown) {
                                    if (event.type == PointerEventType.Move && event.buttons.isSecondaryPressed) {
                                        if (!rightDragging && (pos - rightPressCanvasPos).getDistance() * scale > touchSlop) {
                                            rightDragging = true
                                        }
                                        if (rightDragging) {
                                            currentOnPanBy(firstChange.positionChangeIgnoreConsumed() * scale)
                                        }
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }
                                    if (!event.buttons.isSecondaryPressed || event.type == PointerEventType.Release) {
                                        val wasStationary = !rightDragging
                                        rightDown = false
                                        rightDragging = false
                                        if (wasStationary) {
                                            val mapPos = toMapNorm(pos)
                                            val hitRadiusNorm = (12.dp.toPx() / scale) / mapWidthPx
                                            val hit = hitTestNoteElement(
                                                elements = currentElements,
                                                mapX = mapPos.x,
                                                mapY = mapPos.y,
                                                mapAspect = mapAspect,
                                                hitRadiusNorm = hitRadiusNorm,
                                                textBoundsProvider = { textBoundsMap[it.id] }
                                            )
                                            if (hit != null) {
                                                currentOnSelect(hit.id)
                                                contextMenuState = NoteContextMenuState(hit, pos)
                                            } else {
                                                contextMenuState = null
                                            }
                                        }
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }
                                }

                                // Primary button tool handling
                                if (event.type == PointerEventType.Press && event.buttons.isPrimaryPressed && !primaryDown) {
                                    primaryDown = true
                                    contextMenuState = null
                                    val mapPos = toMapNorm(pos)
                                    val clamped = clampToBounds(mapPos)

                                    when (activeTool) {
                                        MapNoteTool.SELECT -> {
                                            val hitRadiusNorm = (12.dp.toPx() / scale) / mapWidthPx
                                            val hit = hitTestNoteElement(
                                                elements = currentElements,
                                                mapX = mapPos.x,
                                                mapY = mapPos.y,
                                                mapAspect = mapAspect,
                                                hitRadiusNorm = hitRadiusNorm,
                                                textBoundsProvider = { textBoundsMap[it.id] }
                                            )
                                            val now = System.currentTimeMillis()
                                            if (hit is TextNote &&
                                                hit.id == lastClickElementId &&
                                                now - lastClickTimeMs <= 400L &&
                                                (pos - lastClickCanvasPos).getDistance() * scale <= 12f
                                            ) {
                                                lastClickTimeMs = 0L
                                                lastClickElementId = null
                                                primaryDown = false
                                                currentOnSelect(hit.id)
                                                currentOnEditText(hit)
                                            } else if (hit != null) {
                                                lastClickTimeMs = now
                                                lastClickElementId = hit.id
                                                lastClickCanvasPos = pos
                                                currentOnSelect(hit.id)
                                                dragCandidateId = hit.id
                                                dragStartCanvas = pos
                                                dragStartMap = mapPos
                                                isDraggingMove = false
                                            } else {
                                                lastClickTimeMs = 0L
                                                lastClickElementId = null
                                                currentOnSelect(null)
                                                dragCandidateId = null
                                            }
                                        }
                                        MapNoteTool.PEN, MapNoteTool.HIGHLIGHTER -> {
                                            liveStrokeSamples.clear()
                                            liveStrokeSamples.add(
                                                RawStrokeSample(clamped.x, clamped.y, System.currentTimeMillis())
                                            )
                                        }
                                        MapNoteTool.ARROW, MapNoteTool.SHAPE -> {
                                            liveDragStartNorm = clamped
                                            liveDragCurrentNorm = clamped
                                        }
                                        MapNoteTool.TEXT -> {
                                            primaryDown = false
                                            currentOnRequestNewText(clamped.x, clamped.y)
                                        }
                                        MapNoteTool.ERASER -> {
                                            erasingIds.clear()
                                            lastEraserMap = mapPos
                                            val eraserRadiusNorm = (ERASER_RADIUS_DP.dp.toPx() / scale) / mapWidthPx
                                            val touched = elementsTouchedBySegment(
                                                elements = currentElements,
                                                x0 = mapPos.x,
                                                y0 = mapPos.y,
                                                x1 = mapPos.x,
                                                y1 = mapPos.y,
                                                mapAspect = mapAspect,
                                                eraserRadiusNorm = eraserRadiusNorm,
                                                textBoundsProvider = { textBoundsMap[it.id] }
                                            )
                                            touched.forEach { if (it !in erasingIds) erasingIds.add(it) }
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                if (primaryDown) {
                                    val mapPos = toMapNorm(pos)
                                    val clamped = clampToBounds(mapPos)

                                    if (event.type == PointerEventType.Move && event.buttons.isPrimaryPressed) {
                                        when (activeTool) {
                                            MapNoteTool.SELECT -> {
                                                val candidate = dragCandidateId
                                                if (candidate != null) {
                                                    if (!isDraggingMove && (pos - dragStartCanvas).getDistance() * scale > touchSlop) {
                                                        isDraggingMove = true
                                                    }
                                                    if (isDraggingMove) {
                                                        draggingElementId = candidate
                                                        dragDeltaNorm = mapPos - dragStartMap
                                                    }
                                                }
                                            }
                                            MapNoteTool.PEN, MapNoteTool.HIGHLIGHTER -> {
                                                liveStrokeSamples.add(
                                                    RawStrokeSample(clamped.x, clamped.y, System.currentTimeMillis())
                                                )
                                            }
                                            MapNoteTool.ARROW, MapNoteTool.SHAPE -> {
                                                liveDragCurrentNorm = clamped
                                            }
                                            MapNoteTool.ERASER -> {
                                                val eraserRadiusNorm = (ERASER_RADIUS_DP.dp.toPx() / scale) / mapWidthPx
                                                val touched = elementsTouchedBySegment(
                                                    elements = currentElements,
                                                    x0 = lastEraserMap.x,
                                                    y0 = lastEraserMap.y,
                                                    x1 = mapPos.x,
                                                    y1 = mapPos.y,
                                                    mapAspect = mapAspect,
                                                    eraserRadiusNorm = eraserRadiusNorm,
                                                    textBoundsProvider = { textBoundsMap[it.id] }
                                                )
                                                touched.forEach { if (it !in erasingIds) erasingIds.add(it) }
                                                lastEraserMap = mapPos
                                            }
                                            MapNoteTool.TEXT -> Unit
                                        }
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }

                                    if (!event.buttons.isPrimaryPressed || event.type == PointerEventType.Release) {
                                        primaryDown = false
                                        when (activeTool) {
                                            MapNoteTool.SELECT -> {
                                                val movedId = draggingElementId
                                                val delta = dragDeltaNorm
                                                if (isDraggingMove && movedId != null && (delta.x != 0f || delta.y != 0f)) {
                                                    currentOnMove(movedId, delta.x, delta.y)
                                                }
                                                dragCandidateId = null
                                                draggingElementId = null
                                                dragDeltaNorm = Offset.Zero
                                                isDraggingMove = false
                                            }
                                            MapNoteTool.PEN, MapNoteTool.HIGHLIGHTER -> {
                                                if (liveStrokeSamples.isNotEmpty()) {
                                                    val isHl = activeTool == MapNoteTool.HIGHLIGHTER
                                                    val smoothed = smoothAndWeightStroke(
                                                        samples = liveStrokeSamples.toList(),
                                                        mapAspect = mapAspect,
                                                        isHighlighter = isHl
                                                    )
                                                    if (smoothed.isNotEmpty()) {
                                                        currentOnAdd(
                                                            StrokeNote(
                                                                id = UUID.randomUUID().toString(),
                                                                colorULong = currentColor.value.toString(),
                                                                baseWidthNorm = currentThickness.widthNorm,
                                                                points = smoothed,
                                                                isHighlighter = isHl
                                                            )
                                                        )
                                                    }
                                                }
                                                liveStrokeSamples.clear()
                                            }
                                            MapNoteTool.ARROW -> {
                                                val start = liveDragStartNorm
                                                val end = liveDragCurrentNorm
                                                if (start != null && end != null) {
                                                    val dxPx = (end.x - start.x) * mapWidthPx * scale
                                                    val dyPx = (end.y - start.y) * mapHeightPx * scale
                                                    if (hypot(dxPx, dyPx) >= minDragPx) {
                                                        currentOnAdd(
                                                            ArrowNote(
                                                                id = UUID.randomUUID().toString(),
                                                                colorULong = currentColor.value.toString(),
                                                                strokeWidthNorm = currentThickness.widthNorm,
                                                                startX = start.x,
                                                                startY = start.y,
                                                                endX = end.x,
                                                                endY = end.y,
                                                                isDashed = currentDashed
                                                            )
                                                        )
                                                    }
                                                }
                                                liveDragStartNorm = null
                                                liveDragCurrentNorm = null
                                            }
                                            MapNoteTool.SHAPE -> {
                                                val start = liveDragStartNorm
                                                val end = liveDragCurrentNorm
                                                if (start != null && end != null) {
                                                    val dxPx = abs(end.x - start.x) * mapWidthPx * scale
                                                    val dyPx = abs(end.y - start.y) * mapHeightPx * scale
                                                    if (hypot(dxPx, dyPx) >= minDragPx) {
                                                        currentOnAdd(
                                                            ShapeNote(
                                                                id = UUID.randomUUID().toString(),
                                                                colorULong = currentColor.value.toString(),
                                                                kind = currentShapeKind,
                                                                strokeWidthNorm = currentThickness.widthNorm,
                                                                x1 = start.x,
                                                                y1 = start.y,
                                                                x2 = end.x,
                                                                y2 = end.y,
                                                                isFilled = true,
                                                                isDashed = currentDashed
                                                            )
                                                        )
                                                    }
                                                }
                                                liveDragStartNorm = null
                                                liveDragCurrentNorm = null
                                            }
                                            MapNoteTool.ERASER -> {
                                                if (erasingIds.isNotEmpty()) {
                                                    currentOnDelete(erasingIds.toSet())
                                                }
                                                erasingIds.clear()
                                            }
                                            MapNoteTool.TEXT -> Unit
                                        }
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }
                                }
                            }
                        }
                    }
            )
        }

        // 4. Right-click element context menu
        val menuState = contextMenuState
        if (menuState != null) {
            val menuX = with(density) { menuState.canvasPosition.x.toDp() }
            val menuY = with(density) { menuState.canvasPosition.y.toDp() }
            val target = elements.find { it.id == menuState.element.id } ?: menuState.element

            Box(modifier = Modifier.offset(x = menuX, y = menuY)) {
                DropdownMenu(
                    expanded = true,
                    onDismissRequest = { contextMenuState = null }
                ) {
                    // Inline color swatches row
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(
                            text = strings.map.notesChangeColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = GrimoireColors.ParchmentMuted
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MAP_NOTE_PALETTE.forEach { swatch ->
                                val isCurrent = target.colorULong == swatch.value.toString()
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .border(
                                            width = if (isCurrent) 2.dp else 1.dp,
                                            color = if (isCurrent) GrimoireColors.GoldBright else GrimoireColors.BorderBronze,
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            contextMenuState = null
                                            onRecolorElement(target.id, swatch.value.toString())
                                        }
                                )
                            }
                        }
                    }

                    if (target is ArrowNote || target is ShapeNote) {
                        val dashedNow = (target as? ArrowNote)?.isDashed ?: (target as ShapeNote).isDashed
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (dashedNow) "✓ ${strings.map.notesDashed}" else strings.map.notesDashed,
                                    color = GrimoireColors.ParchmentLight
                                )
                            },
                            onClick = {
                                contextMenuState = null
                                onToggleDashed(target.id)
                            }
                        )
                    }

                    if (target is TextNote) {
                        DropdownMenuItem(
                            text = { Text(strings.common.edit, color = GrimoireColors.ParchmentLight) },
                            onClick = {
                                contextMenuState = null
                                onEditTextNote(target)
                            }
                        )
                    }

                    DropdownMenuItem(
                        text = { Text(strings.common.delete, color = GrimoireColors.CrimsonError) },
                        onClick = {
                            contextMenuState = null
                            onDeleteElements(setOf(target.id))
                        }
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawArrowElement(
    start: Offset,
    end: Offset,
    strokeWidthPx: Float,
    color: Color,
    isDashed: Boolean
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = hypot(dx, dy)
    if (len < 1f) return

    val headLen = (strokeWidthPx * 4.2f).coerceIn(10f, 36f).coerceAtMost(len * 0.65f)
    val headHalfW = headLen * 0.48f
    val angle = atan2(dy, dx)
    val cosA = cos(angle)
    val sinA = sin(angle)

    val shaftEnd = Offset(
        end.x - cosA * headLen * 0.72f,
        end.y - sinA * headLen * 0.72f
    )
    val dashEffect = if (isDashed) {
        PathEffect.dashPathEffect(floatArrayOf(strokeWidthPx * 3.5f, strokeWidthPx * 2.5f))
    } else null

    drawLine(
        color = color,
        start = start,
        end = shaftEnd,
        strokeWidth = strokeWidthPx,
        cap = StrokeCap.Round,
        pathEffect = dashEffect
    )

    val baseCenter = Offset(end.x - cosA * headLen, end.y - sinA * headLen)
    val perpX = -sinA * headHalfW
    val perpY = cosA * headHalfW
    val headPath = Path().apply {
        moveTo(end.x, end.y)
        lineTo(baseCenter.x + perpX, baseCenter.y + perpY)
        lineTo(baseCenter.x - perpX, baseCenter.y - perpY)
        close()
    }
    drawPath(path = headPath, color = color, style = Fill)
}

private fun DrawScope.drawShapeElement(
    kind: MapNoteShapeKind,
    x1Px: Float,
    y1Px: Float,
    x2Px: Float,
    y2Px: Float,
    strokeWidthPx: Float,
    color: Color,
    isFilled: Boolean,
    isDashed: Boolean,
    dimFactor: Float
) {
    val topLeft = Offset(minOf(x1Px, x2Px), minOf(y1Px, y2Px))
    val shapeSize = Size(abs(x2Px - x1Px), abs(y2Px - y1Px))
    if (shapeSize.width < 1f && shapeSize.height < 1f) return

    val dashEffect = if (isDashed) {
        PathEffect.dashPathEffect(floatArrayOf(strokeWidthPx * 3.5f, strokeWidthPx * 2.5f))
    } else null
    val strokeStyle = Stroke(width = strokeWidthPx, pathEffect = dashEffect)
    val fillColor = color.copy(alpha = SHAPE_FILL_ALPHA * dimFactor)
    val strokeColor = color.copy(alpha = dimFactor)

    when (kind) {
        MapNoteShapeKind.CIRCLE -> {
            if (isFilled) drawOval(color = fillColor, topLeft = topLeft, size = shapeSize)
            drawOval(color = strokeColor, topLeft = topLeft, size = shapeSize, style = strokeStyle)
        }
        MapNoteShapeKind.RECTANGLE -> {
            if (isFilled) drawRect(color = fillColor, topLeft = topLeft, size = shapeSize)
            drawRect(color = strokeColor, topLeft = topLeft, size = shapeSize, style = strokeStyle)
        }
    }
}

private fun elementCanvasBounds(
    element: MapNoteElement,
    mapWidthPx: Float,
    mapHeightPx: Float,
    canvasOffsetX: Float,
    canvasOffsetY: Float,
    textBounds: Rect?
): Rect? = when (element) {
    is StrokeNote -> {
        if (element.points.isEmpty()) null else {
            val pad = element.baseWidthNorm * mapWidthPx *
                (if (element.isHighlighter) HIGHLIGHTER_RADIUS_MULTIPLIER else 1f) * 0.6f
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (pt in element.points) {
                val px = canvasOffsetX + pt.x * mapWidthPx
                val py = canvasOffsetY + pt.y * mapHeightPx
                if (px < minX) minX = px
                if (py < minY) minY = py
                if (px > maxX) maxX = px
                if (py > maxY) maxY = py
            }
            Rect(minX - pad, minY - pad, maxX + pad, maxY + pad)
        }
    }
    is ArrowNote -> {
        val sx = canvasOffsetX + element.startX * mapWidthPx
        val sy = canvasOffsetY + element.startY * mapHeightPx
        val ex = canvasOffsetX + element.endX * mapWidthPx
        val ey = canvasOffsetY + element.endY * mapHeightPx
        val pad = (element.strokeWidthNorm * mapWidthPx * 2f).coerceAtLeast(8f)
        Rect(minOf(sx, ex) - pad, minOf(sy, ey) - pad, maxOf(sx, ex) + pad, maxOf(sy, ey) + pad)
    }
    is ShapeNote -> {
        val x1 = canvasOffsetX + element.x1 * mapWidthPx
        val y1 = canvasOffsetY + element.y1 * mapHeightPx
        val x2 = canvasOffsetX + element.x2 * mapWidthPx
        val y2 = canvasOffsetY + element.y2 * mapHeightPx
        Rect(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))
    }
    is TextNote -> {
        textBounds?.let { b ->
            Rect(
                left = canvasOffsetX + b.left * mapWidthPx,
                top = canvasOffsetY + b.top * mapHeightPx,
                right = canvasOffsetX + b.right * mapWidthPx,
                bottom = canvasOffsetY + b.bottom * mapHeightPx
            )
        }
    }
}

/**
 * Toolbar for DM Map Notes and the compact Player Preview Temporary Notes strip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapNotesToolBar(
    activeTool: MapNoteTool?,
    onSelectTool: (MapNoteTool) -> Unit,
    activeColor: Color,
    onSelectColor: (Color) -> Unit,
    activeThickness: MapNoteThickness,
    onSelectThickness: (MapNoteThickness) -> Unit,
    activeShapeKind: MapNoteShapeKind,
    onSelectShapeKind: (MapNoteShapeKind) -> Unit,
    isDashed: Boolean,
    onToggleDashed: () -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    hasElements: Boolean,
    onClearAll: () -> Unit,
    isPlayerMode: Boolean,
    areDmNotesVisible: Boolean,
    onToggleVisibility: () -> Unit,
    isExtendedCanvas: Boolean,
    onToggleExtendedCanvas: () -> Unit,
    onPromoteToDm: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Row 1: Visibility (DM), Tool selector, Undo/Redo, Clear
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (!isPlayerMode) {
                IconButton(
                    onClick = onToggleVisibility,
                    modifier = Modifier.size(32.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = if (areDmNotesVisible) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentDim
                    )
                ) {
                    Icon(
                        imageVector = if (areDmNotesVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                        contentDescription = if (areDmNotesVisible) strings.map.notesHide else strings.map.notesShow,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            val tools = listOf(
                MapNoteTool.SELECT to strings.map.notesToolSelect,
                MapNoteTool.PEN to strings.map.notesToolPen,
                MapNoteTool.HIGHLIGHTER to strings.map.notesToolHighlighter,
                MapNoteTool.ARROW to strings.map.notesToolArrow,
                MapNoteTool.SHAPE to strings.map.notesToolShape,
                MapNoteTool.TEXT to strings.map.notesToolText,
                MapNoteTool.ERASER to strings.map.notesToolEraser
            )
            tools.forEach { (tool, label) ->
                NoteChipButton(
                    text = label,
                    isActive = activeTool == tool,
                    onClick = { onSelectTool(tool) }
                )
            }

            val iconTint = GrimoireColors.ParchmentLight
            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(32.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = iconTint,
                    disabledContentColor = iconTint.copy(alpha = 0.35f)
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = strings.map.notesUndo,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.size(32.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = iconTint,
                    disabledContentColor = iconTint.copy(alpha = 0.35f)
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = strings.map.notesRedo,
                    modifier = Modifier.size(18.dp)
                )
            }
            TextButton(
                onClick = onClearAll,
                enabled = hasElements,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = GrimoireColors.CrimsonError,
                    disabledContentColor = GrimoireColors.ParchmentDim
                )
            ) {
                Text(strings.map.notesClearAll, fontSize = 12.sp)
            }
        }

        // Row 2: Color swatches, thickness, shape/dashed options, Extended canvas (DM) or Promote (Player)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MAP_NOTE_PALETTE.forEach { swatch ->
                    val isSelected = activeColor == swatch
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) GrimoireColors.GoldBright else GrimoireColors.BorderBronze,
                                shape = CircleShape
                            )
                            .clickable { onSelectColor(swatch) }
                    )
                }
            }

            if (activeTool in setOf(MapNoteTool.PEN, MapNoteTool.HIGHLIGHTER, MapNoteTool.ARROW, MapNoteTool.SHAPE)) {
                val thicknesses = listOf(
                    MapNoteThickness.THIN to strings.map.notesThicknessThin,
                    MapNoteThickness.MEDIUM to strings.map.notesThicknessMedium,
                    MapNoteThickness.THICK to strings.map.notesThicknessThick,
                    MapNoteThickness.BOLD to strings.map.notesThicknessBold
                )
                thicknesses.forEach { (preset, label) ->
                    NoteChipButton(
                        text = label,
                        isActive = activeThickness == preset,
                        onClick = { onSelectThickness(preset) }
                    )
                }
            }

            if (activeTool == MapNoteTool.SHAPE) {
                NoteChipButton(
                    text = strings.map.notesShapeCircle,
                    isActive = activeShapeKind == MapNoteShapeKind.CIRCLE,
                    onClick = { onSelectShapeKind(MapNoteShapeKind.CIRCLE) }
                )
                NoteChipButton(
                    text = strings.map.notesShapeRectangle,
                    isActive = activeShapeKind == MapNoteShapeKind.RECTANGLE,
                    onClick = { onSelectShapeKind(MapNoteShapeKind.RECTANGLE) }
                )
            }

            if (activeTool == MapNoteTool.ARROW || activeTool == MapNoteTool.SHAPE) {
                NoteChipButton(
                    text = strings.map.notesDashed,
                    isActive = isDashed,
                    onClick = onToggleDashed
                )
            }

            if (!isPlayerMode) {
                NoteChipButton(
                    text = strings.map.notesExtendedCanvas,
                    isActive = isExtendedCanvas,
                    onClick = onToggleExtendedCanvas
                )
            } else {
                Button(
                    onClick = onPromoteToDm,
                    enabled = hasElements,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.GoldPrimary,
                        contentColor = GrimoireColors.Background,
                        disabledContainerColor = GrimoireColors.SurfaceHover,
                        disabledContentColor = GrimoireColors.ParchmentDim
                    )
                ) {
                    Text(strings.map.notesPromoteToDm, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun NoteChipButton(
    text: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        color = if (isActive) GrimoireColors.GoldPrimary else GrimoireColors.SurfaceLow,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) GrimoireColors.GoldBright else GrimoireColors.BorderBronze
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            fontSize = 12.sp,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isActive) GrimoireColors.Background else GrimoireColors.ParchmentLight
        )
    }
}
