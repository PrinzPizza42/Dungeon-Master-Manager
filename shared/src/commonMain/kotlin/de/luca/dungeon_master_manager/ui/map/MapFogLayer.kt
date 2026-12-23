package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import dungeon_master_manager.shared.generated.resources.Res
import dungeon_master_manager.shared.generated.resources.fog_of_war
import org.jetbrains.compose.resources.imageResource
import java.awt.Cursor
import kotlin.math.abs

enum class FogTool { REVEAL, HIDE }

enum class FogShape { BRUSH, RECTANGLE }

private val FogBaseColor = Color(0xFF324050)
private const val DM_FOG_ALPHA = 0.5f

/** Draws the fog above the map tiles: see-through for the DM, fully opaque in the player preview. */
@Composable
fun MapFogCanvas(
    mask: FogMask?,
    liveEditProvider: () -> FogEdit?,
    isPlayerPreview: Boolean,
    modifier: Modifier = Modifier
) {
    val appSettings by AppSettingsRepository.settings.collectAsState()
    val textureBrush = if (appSettings.isBatterySaverMode) null else {
        val texture = imageResource(Res.drawable.fog_of_war)
        remember(texture) { ShaderBrush(ImageShader(texture, TileMode.Repeated, TileMode.Repeated)) }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawIntoCanvas { canvas ->
            val layerPaint = Paint().apply { alpha = if (isPlayerPreview) 1f else DM_FOG_ALPHA }
            canvas.saveLayer(Rect(Offset.Zero, size), layerPaint)
            drawFogMask(canvas.skiaCanvas, mask, size.width, size.height)
            liveEditProvider()?.let { drawFogEdit(canvas.skiaCanvas, it, size.width, size.height) }
            // SrcAtop keeps the shape of the mask, so the texture can not make covered areas see-through
            drawRect(FogBaseColor, blendMode = BlendMode.SrcAtop)
            textureBrush?.let { drawRect(it, blendMode = BlendMode.SrcAtop) }
            canvas.restore()
        }
    }
}

/**
 * Takes the primary button for painting while a fog tool is active.
 * Other buttons and the wheel are left to the map, so it can still be panned and zoomed.
 */
@Composable
fun MapFogPaintOverlay(
    tool: FogTool,
    shape: FogShape,
    brushRadiusPx: Float,
    mapWidthPx: Float,
    mapHeightPx: Float,
    scaleProvider: () -> Float,
    onLiveEdit: (FogEdit?) -> Unit,
    onEditFinished: (FogEdit) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentRadius by rememberUpdatedState(brushRadiusPx)
    val currentOnLiveEdit by rememberUpdatedState(onLiveEdit)
    val currentOnEditFinished by rememberUpdatedState(onEditFinished)
    var cursor by remember { mutableStateOf<Offset?>(null) }
    var liveRectangle by remember { mutableStateOf<FogRectangle?>(null) }

    val pointerIcon = if (shape == FogShape.RECTANGLE) {
        PointerIcon(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR))
    } else PointerIcon.Default

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerHoverIcon(pointerIcon)
            .pointerInput(tool, shape, mapWidthPx, mapHeightPx) {
                if (mapWidthPx <= 0f || mapHeightPx <= 0f) return@pointerInput
                val isReveal = tool == FogTool.REVEAL
                val minRectangleSize = 4.dp.toPx()
                fun normalize(p: Offset) = Offset(p.x / mapWidthPx, p.y / mapHeightPx)
                // A drag may leave the map, which is how a rectangle reaches its edges
                fun corner(p: Offset) = normalize(p).let { Offset(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }

                // A click without a real drag must not add an invisible sliver and an undo step
                fun isTooSmall(rectangle: FogRectangle): Boolean {
                    val dragged = rectangle.end - rectangle.start
                    return abs(dragged.x) * mapWidthPx * scaleProvider() < minRectangleSize ||
                        abs(dragged.y) * mapHeightPx * scaleProvider() < minRectangleSize
                }

                fun showLive(edit: FogEdit?) {
                    liveRectangle = edit as? FogRectangle
                    currentOnLiveEdit(edit)
                }

                try {
                    awaitPointerEventScope {
                        var edit: FogEdit? = null
                        var strokePoints: MutableList<Offset>? = null
                        var lastPosition = Offset.Zero
                        while (true) {
                            val event = awaitPointerEvent()
                            val position = event.changes.first().position
                            cursor = if (event.type == PointerEventType.Exit) null else position

                            if (event.type == PointerEventType.Press && edit == null && event.buttons.isPrimaryPressed) {
                                edit = when (shape) {
                                    FogShape.BRUSH -> {
                                        val started = mutableStateListOf(normalize(position))
                                        strokePoints = started
                                        FogStroke(started, currentRadius / scaleProvider() / mapWidthPx, isReveal)
                                    }
                                    FogShape.RECTANGLE -> FogRectangle(corner(position), corner(position), isReveal)
                                }
                                lastPosition = position
                                showLive(edit)
                            }

                            when (val active = edit) {
                                null -> continue
                                is FogStroke -> if ((position - lastPosition).getDistance() >= active.radius * mapWidthPx * 0.1f) {
                                    strokePoints?.add(normalize(position))
                                    lastPosition = position
                                }
                                is FogRectangle -> if (corner(position) != active.end) {
                                    edit = active.copy(end = corner(position))
                                    showLive(edit)
                                }
                            }
                            if (event.type != PointerEventType.Scroll) event.changes.forEach { it.consume() }
                            if (!event.buttons.isPrimaryPressed) {
                                val finished = edit
                                edit = null
                                strokePoints = null
                                if (finished !is FogRectangle || !isTooSmall(finished)) currentOnEditFinished(finished)
                                showLive(null)
                            }
                        }
                    }
                } finally {
                    showLive(null)
                }
            }
    ) {
        val scale = scaleProvider()
        val lineWidth = 1.5.dp.toPx() / scale
        val shadow = Color.Black.copy(alpha = 0.6f)
        if (shape == FogShape.BRUSH) {
            val center = cursor ?: return@Canvas
            drawCircle(shadow, brushRadiusPx / scale + lineWidth, center, style = Stroke(lineWidth))
            drawCircle(GrimoireColors.GoldBright, brushRadiusPx / scale, center, style = Stroke(lineWidth))
        } else {
            val rectangle = liveRectangle ?: return@Canvas
            val topLeft = Offset(
                minOf(rectangle.start.x, rectangle.end.x) * size.width,
                minOf(rectangle.start.y, rectangle.end.y) * size.height
            )
            val outline = Size(
                abs(rectangle.end.x - rectangle.start.x) * size.width,
                abs(rectangle.end.y - rectangle.start.y) * size.height
            )
            drawRect(shadow, topLeft, outline, style = Stroke(lineWidth * 3f))
            drawRect(GrimoireColors.GoldBright, topLeft, outline, style = Stroke(lineWidth))
        }
    }
}

/** Fog tools, undo and whole-map actions, shown while fog is enabled. */
@Composable
fun MapFogToolRow(
    activeTool: FogTool?,
    onToolChange: (FogTool?) -> Unit,
    shape: FogShape,
    onShapeChange: (FogShape) -> Unit,
    brushRadiusDp: Float,
    onBrushRadiusChange: (Float) -> Unit,
    canUndo: Boolean,
    onUndo: () -> Unit,
    canRedo: Boolean,
    onRedo: () -> Unit,
    onFillAll: (isCovered: Boolean) -> Unit
) {
    var pendingFill by remember { mutableStateOf<Boolean?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FogTool.entries.forEach { tool ->
            FogChoiceButton(
                text = if (tool == FogTool.REVEAL) strings.map.reveal else strings.map.hide,
                isActive = activeTool == tool,
                onClick = { onToolChange(if (activeTool == tool) null else tool) }
            )
        }
        FogIconButton(Icons.AutoMirrored.Filled.Undo, strings.map.undoFog, canUndo, onUndo)
        FogIconButton(Icons.AutoMirrored.Filled.Redo, strings.map.redoFog, canRedo, onRedo)
        TextButton(onClick = { pendingFill = false }) { Text(strings.map.revealAll) }
        TextButton(onClick = { pendingFill = true }) { Text(strings.map.coverAll) }
    }
    if (activeTool != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (shape == FogShape.BRUSH) {
                Text(strings.map.brushSize, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(
                    value = brushRadiusDp,
                    onValueChange = onBrushRadiusChange,
                    valueRange = 8f..150f,
                    modifier = Modifier.width(180.dp)
                )
            }
            FogShape.entries.forEach { option ->
                FogChoiceButton(
                    text = if (option == FogShape.BRUSH) strings.map.brush else strings.map.rectangle,
                    isActive = shape == option,
                    onClick = { onShapeChange(option) }
                )
            }
        }
    }

    pendingFill?.let { isCovered ->
        AlertDialog(
            onDismissRequest = { pendingFill = null },
            title = { Text(if (isCovered) strings.map.coverQuestion else strings.map.revealQuestion) },
            text = { Text(strings.map.fillWarning) },
            confirmButton = {
                Button(onClick = {
                    pendingFill = null
                    onFillAll(isCovered)
                }) { Text(if (isCovered) strings.map.coverAll else strings.map.revealAll) }
            },
            dismissButton = { TextButton(onClick = { pendingFill = null }) { Text(strings.common.cancel) } }
        )
    }
}

@Composable
private fun FogChoiceButton(text: String, isActive: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
        )
    ) { Text(text) }
}

@Composable
private fun FogIconButton(icon: ImageVector, description: String, isEnabled: Boolean, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    IconButton(
        onClick = onClick,
        enabled = isEnabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = tint, disabledContentColor = tint.copy(alpha = 0.35f))
    ) { Icon(icon, contentDescription = description) }
}
