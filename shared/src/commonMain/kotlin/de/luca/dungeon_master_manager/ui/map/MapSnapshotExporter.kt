package de.luca.dungeon_master_manager.ui.map

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import de.luca.dungeon_master_manager.data.ArrowNote
import de.luca.dungeon_master_manager.data.DefaultMarkerIcons
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.MapNoteElement
import de.luca.dungeon_master_manager.data.MapNoteShapeKind
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.ShapeNote
import de.luca.dungeon_master_manager.data.StrokeNote
import de.luca.dungeon_master_manager.data.TextNote
import de.luca.dungeon_master_manager.data.resolveMapNoteDisplayText
import de.luca.dungeon_master_manager.data.writeBytesAtomically
import de.luca.dungeon_master_manager.ui.components.EntityImageLoader
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Font
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.PathEffect
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object MapSnapshotExporter {
    const val MAX_EXPORT_DIMENSION = 4096

    private const val FOG_BASE_COLOR_ARGB = 0xFF324050.toInt()
    private const val DM_FOG_ALPHA = 0.5f
    private const val HIGHLIGHTER_ALPHA = 0.38f
    private const val HIGHLIGHTER_RADIUS_MULTIPLIER = 2.6f
    private const val SHAPE_FILL_ALPHA = 0.16f

    suspend fun exportToPng(
        imageFile: File,
        mapData: MapData,
        fogMask: FogMask?,
        projectEntities: List<Entity>,
        globalEntities: List<Entity>,
        projectPath: String,
        finishedFights: Set<String>,
        isPlayerView: Boolean,
        playerTempNotes: List<MapNoteElement> = emptyList(),
        outputFile: File
    ) = withContext(Dispatchers.IO) {
        try {
            val imageBytes = imageFile.readBytes()
            Image.makeFromEncoded(imageBytes).use { baseImage ->
                val rawW = baseImage.width.toFloat()
                val rawH = baseImage.height.toFloat()
                require(rawW > 0f && rawH > 0f) { "Map image has invalid dimensions" }

                // Player View strictly draws only temporary player notes, never persistent DM notes
                val notesToDraw = if (isPlayerView) playerTempNotes else mapData.notes?.elements.orEmpty()
                val useExtendedMargins = !isPlayerView &&
                    mapData.notes?.extendedCanvas == true &&
                    hasExtendedCoordinates(notesToDraw)

                val bounds = if (useExtendedMargins) {
                    computeNormalizedBounds(notesToDraw)
                } else {
                    NormalizedBounds(0f, 0f, 1f, 1f)
                }

                val logicalW = rawW * (bounds.maxX - bounds.minX)
                val logicalH = rawH * (bounds.maxY - bounds.minY)
                val maxSide = maxOf(logicalW, logicalH)
                val scale = if (maxSide > MAX_EXPORT_DIMENSION) MAX_EXPORT_DIMENSION.toFloat() / maxSide else 1f

                val surfaceW = (logicalW * scale).roundToInt().coerceIn(1, MAX_EXPORT_DIMENSION)
                val surfaceH = (logicalH * scale).roundToInt().coerceIn(1, MAX_EXPORT_DIMENSION)
                val mapWidthPx = rawW * scale
                val mapHeightPx = rawH * scale
                val mapOffsetX = -bounds.minX * mapWidthPx
                val mapOffsetY = -bounds.minY * mapHeightPx

                val entityById = HashMap<String, Entity>(globalEntities.size + projectEntities.size)
                for (e in globalEntities) entityById[e.id] = e
                for (e in projectEntities) entityById[e.id] = e

                val markersToDraw = if (isPlayerView) {
                    playerVisibleMarkers(
                        markers = mapData.markers,
                        isFogEnabled = mapData.fog?.isEnabled == true,
                        mask = fogMask,
                        finishedFights = finishedFights
                    )
                } else {
                    mapData.markers
                }

                val fightNamesById = if (!isPlayerView && projectPath.isNotBlank()) {
                    PreparedEncounters.of(projectPath).all.orEmpty().associate { it.id to it.name }
                } else {
                    emptyMap()
                }
                val entityNamesById = entityById.mapValues { it.value.name }

                val pngBytes = Surface.makeRasterN32Premul(surfaceW, surfaceH).use { surface ->
                    val canvas = surface.canvas
                    canvas.clear(GrimoireColors.Background.toArgb())

                    // 1. Base map image
                    val mapDest = Rect.makeXYWH(mapOffsetX, mapOffsetY, mapWidthPx, mapHeightPx)
                    canvas.drawImageRect(
                        baseImage,
                        Rect.makeWH(rawW, rawH),
                        mapDest,
                        FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                        null,
                        true
                    )

                    // 2. Fog of War (opaque for Player View, translucent for DM View)
                    if (mapData.fog?.isEnabled == true) {
                        drawFogLayer(
                            canvas = canvas,
                            fogMask = fogMask,
                            mapOffsetX = mapOffsetX,
                            mapOffsetY = mapOffsetY,
                            mapWidthPx = mapWidthPx,
                            mapHeightPx = mapHeightPx,
                            alpha = if (isPlayerView) 1f else DM_FOG_ALPHA
                        )
                    }

                    // 3. Markers
                    drawMarkers(
                        canvas = canvas,
                        markers = markersToDraw,
                        entityById = entityById,
                        projectPath = projectPath,
                        finishedFights = finishedFights,
                        isPlayerView = isPlayerView,
                        mapOffsetX = mapOffsetX,
                        mapOffsetY = mapOffsetY,
                        mapWidthPx = mapWidthPx,
                        mapHeightPx = mapHeightPx
                    )

                    // 4. Notes (Player temp notes in Player View, DM notes in DM View)
                    drawNotes(
                        canvas = canvas,
                        elements = notesToDraw,
                        isPlayerView = isPlayerView,
                        entityNamesById = entityNamesById,
                        fightNamesById = fightNamesById,
                        mapOffsetX = mapOffsetX,
                        mapOffsetY = mapOffsetY,
                        mapWidthPx = mapWidthPx,
                        mapHeightPx = mapHeightPx
                    )

                    surface.makeImageSnapshot().use { snapshot ->
                        snapshot.encodeToData(EncodedImageFormat.PNG)?.bytes
                            ?: error("Failed to encode map snapshot as PNG")
                    }
                }

                outputFile.parentFile?.mkdirs()
                outputFile.writeBytesAtomically(pngBytes)
            }
        } catch (e: CancellationException) {
            throw e
        }
    }

    private data class NormalizedBounds(
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    )

    private fun computeNormalizedBounds(elements: List<MapNoteElement>): NormalizedBounds {
        var minX = 0f
        var minY = 0f
        var maxX = 1f
        var maxY = 1f

        fun include(x: Float, y: Float, pad: Float = 0.04f) {
            minX = min(minX, x - pad)
            minY = min(minY, y - pad)
            maxX = max(maxX, x + pad)
            maxY = max(maxY, y + pad)
        }

        for (element in elements) {
            when (element) {
                is StrokeNote -> element.points.forEach { include(it.x, it.y) }
                is ArrowNote -> {
                    include(element.startX, element.startY)
                    include(element.endX, element.endY)
                }
                is ShapeNote -> {
                    include(element.x1, element.y1)
                    include(element.x2, element.y2)
                }
                is TextNote -> {
                    include(element.x, element.y)
                    include(element.x + 0.15f, element.y + 0.06f, pad = 0.02f)
                }
            }
        }

        val minLimit = -EXTENDED_CANVAS_MARGIN_FRAC
        val maxLimit = 1f + EXTENDED_CANVAS_MARGIN_FRAC
        return NormalizedBounds(
            minX = minX.coerceIn(minLimit, 0f),
            minY = minY.coerceIn(minLimit, 0f),
            maxX = maxX.coerceIn(1f, maxLimit),
            maxY = maxY.coerceIn(1f, maxLimit)
        )
    }

    private fun drawFogLayer(
        canvas: Canvas,
        fogMask: FogMask?,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float,
        alpha: Float
    ) {
        canvas.save()
        canvas.translate(mapOffsetX, mapOffsetY)
        Paint().use { layerPaint ->
            layerPaint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
            val bounds = Rect.makeWH(mapWidthPx, mapHeightPx)
            canvas.saveLayer(bounds, layerPaint)
            drawFogMask(canvas, fogMask, mapWidthPx, mapHeightPx)
            Paint().use { tintPaint ->
                tintPaint.color = FOG_BASE_COLOR_ARGB
                tintPaint.blendMode = BlendMode.SRC_ATOP
                canvas.drawRect(bounds, tintPaint)
            }
            canvas.restore()
        }
        canvas.restore()
    }

    private suspend fun drawMarkers(
        canvas: Canvas,
        markers: List<MapMarker>,
        entityById: Map<String, Entity>,
        projectPath: String,
        finishedFights: Set<String>,
        isPlayerView: Boolean,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float
    ) {
        if (markers.isEmpty()) return
        val baseScale = (minOf(mapWidthPx, mapHeightPx) / 800f).coerceIn(0.6f, 2.5f)
        val markerSizePx = 24f * baseScale
        val tokenSizePx = 29f * baseScale
        val dotRadiusPx = markerSizePx * 0.5f

        for (marker in markers) {
            val cx = mapOffsetX + marker.x * mapWidthPx
            val cy = mapOffsetY + marker.y * mapHeightPx
            val alpha = if (!isPlayerView && marker.isHidden) 0.55f else 1f

            val linkedEntity = if (marker.isEntityLinked && marker.entityId != null) entityById[marker.entityId] else null
            val markerColor = resolveMarkerColor(marker, linkedEntity)

            val iconName = DefaultMarkerIcons.shownFor(marker, isFinished = marker.fightId in finishedFights)
            val iconBmp = iconName?.let {
                try {
                    MarkerIconCache.getIcon(it)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }

            val tokenBmp = if (iconBmp == null && marker.iconFileName.isNullOrBlank() && linkedEntity != null) {
                try {
                    val imgFile = EntityImageLoader.resolveEntityImageFile(linkedEntity, projectPath)
                    EntityImageLoader.loadImage(imgFile, maxDimension = 128)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            if (iconBmp != null) {
                val t = markerImageTransform(cx, cy, markerSizePx, iconBmp.width, iconBmp.height, cropToFill = false)
                if (t.scaleX > 0f && t.scaleY > 0f) {
                    Image.makeFromBitmap(iconBmp.asSkiaBitmap()).use { skiaImg ->
                        Paint().use { p ->
                            p.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                            val dst = Rect.makeXYWH(t.translateX, t.translateY, iconBmp.width * t.scaleX, iconBmp.height * t.scaleY)
                            canvas.drawImageRect(
                                skiaImg,
                                Rect.makeWH(iconBmp.width.toFloat(), iconBmp.height.toFloat()),
                                dst,
                                FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                                p,
                                true
                            )
                        }
                    }
                }
            } else if (tokenBmp != null) {
                val r = tokenSizePx * 0.5f
                val t = markerImageTransform(cx, cy, tokenSizePx, tokenBmp.width, tokenBmp.height, cropToFill = true)
                if (t.scaleX > 0f && t.scaleY > 0f) {
                    canvas.save()
                    canvas.clipRRect(RRect.makeXYWH(cx - r, cy - r, tokenSizePx, tokenSizePx, r), true)
                    Image.makeFromBitmap(tokenBmp.asSkiaBitmap()).use { skiaImg ->
                        Paint().use { p ->
                            p.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                            val dst = Rect.makeXYWH(t.translateX, t.translateY, tokenBmp.width * t.scaleX, tokenBmp.height * t.scaleY)
                            canvas.drawImageRect(
                                skiaImg,
                                Rect.makeWH(tokenBmp.width.toFloat(), tokenBmp.height.toFloat()),
                                dst,
                                FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                                p,
                                true
                            )
                        }
                    }
                    canvas.restore()
                }
                Paint().use { borderPaint ->
                    borderPaint.isAntiAlias = true
                    borderPaint.mode = PaintMode.STROKE
                    borderPaint.strokeWidth = 2.5f * baseScale
                    borderPaint.color = markerColor.copy(alpha = alpha).toArgb()
                    canvas.drawCircle(cx, cy, r, borderPaint)
                }
            } else {
                Paint().use { fillPaint ->
                    fillPaint.isAntiAlias = true
                    fillPaint.mode = PaintMode.FILL
                    fillPaint.color = markerColor.copy(alpha = alpha).toArgb()
                    canvas.drawCircle(cx, cy, dotRadiusPx, fillPaint)
                }
                Paint().use { rimPaint ->
                    rimPaint.isAntiAlias = true
                    rimPaint.mode = PaintMode.STROKE
                    rimPaint.strokeWidth = 1.5f * baseScale
                    rimPaint.color = Color.Black.copy(alpha = 0.75f * alpha).toArgb()
                    canvas.drawCircle(cx, cy, dotRadiusPx, rimPaint)
                }
            }
        }
    }

    private fun resolveMarkerColor(marker: MapMarker, linkedEntity: Entity?): Color {
        if (linkedEntity?.color != null) {
            try {
                return Color(linkedEntity.color.toULong())
            } catch (_: Exception) {
            }
        }
        if (marker.colorULong != null) {
            try {
                return Color(marker.colorULong.toULong())
            } catch (_: Exception) {
            }
        }
        return Color.Red
    }

    private fun drawNotes(
        canvas: Canvas,
        elements: List<MapNoteElement>,
        isPlayerView: Boolean,
        entityNamesById: Map<String, String>,
        fightNamesById: Map<String, String>,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float
    ) {
        if (elements.isEmpty()) return

        for (element in elements) {
            val baseColor = parseNoteColor(element.colorULong)
            when (element) {
                is StrokeNote -> drawStrokeNote(canvas, element, baseColor, mapOffsetX, mapOffsetY, mapWidthPx, mapHeightPx)
                is ArrowNote -> drawArrowNote(canvas, element, baseColor, mapOffsetX, mapOffsetY, mapWidthPx, mapHeightPx)
                is ShapeNote -> drawShapeNote(canvas, element, baseColor, mapOffsetX, mapOffsetY, mapWidthPx, mapHeightPx)
                is TextNote -> drawTextNote(
                    canvas = canvas,
                    note = element,
                    baseColor = baseColor,
                    isPlayerView = isPlayerView,
                    entityNamesById = entityNamesById,
                    fightNamesById = fightNamesById,
                    mapOffsetX = mapOffsetX,
                    mapOffsetY = mapOffsetY,
                    mapWidthPx = mapWidthPx,
                    mapHeightPx = mapHeightPx
                )
            }
        }
    }

    private fun drawStrokeNote(
        canvas: Canvas,
        note: StrokeNote,
        baseColor: Color,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float
    ) {
        val radiusPx = (note.baseWidthNorm * mapWidthPx * 0.5f) *
            if (note.isHighlighter) HIGHLIGHTER_RADIUS_MULTIPLIER else 1f
        val outline = buildStrokeOutline(note.points, radiusPx, mapWidthPx, mapHeightPx)
        if (outline.isEmpty()) return

        val path = PathBuilder().use { builder ->
            builder.moveTo(mapOffsetX + outline[0].x, mapOffsetY + outline[0].y)
            for (i in 1 until outline.size) {
                builder.lineTo(mapOffsetX + outline[i].x, mapOffsetY + outline[i].y)
            }
            builder.closePath()
            builder.detach()
        }
        path.use { p ->
            Paint().use { paint ->
                paint.isAntiAlias = true
                paint.mode = PaintMode.FILL
                val alpha = if (note.isHighlighter) HIGHLIGHTER_ALPHA else 1f
                paint.color = baseColor.copy(alpha = alpha).toArgb()
                canvas.drawPath(p, paint)
            }
        }
    }

    private fun drawArrowNote(
        canvas: Canvas,
        note: ArrowNote,
        baseColor: Color,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float
    ) {
        val sx = mapOffsetX + note.startX * mapWidthPx
        val sy = mapOffsetY + note.startY * mapHeightPx
        val ex = mapOffsetX + note.endX * mapWidthPx
        val ey = mapOffsetY + note.endY * mapHeightPx
        val dx = ex - sx
        val dy = ey - sy
        val len = hypot(dx, dy)
        if (len < 1f) return

        val strokeW = (note.strokeWidthNorm * mapWidthPx).coerceAtLeast(1.5f)
        val headLen = (strokeW * 4.2f).coerceIn(10f, 36f).coerceAtMost(len * 0.65f)
        val headHalfW = headLen * 0.48f
        val angle = atan2(dy, dx)
        val cosA = cos(angle)
        val sinA = sin(angle)

        val shaftEndX = ex - cosA * headLen * 0.72f
        val shaftEndY = ey - sinA * headLen * 0.72f

        Paint().use { linePaint ->
            linePaint.isAntiAlias = true
            linePaint.mode = PaintMode.STROKE
            linePaint.strokeWidth = strokeW
            linePaint.strokeCap = PaintStrokeCap.ROUND
            linePaint.color = baseColor.toArgb()
            if (note.isDashed) {
                linePaint.pathEffect = PathEffect.makeDash(floatArrayOf(strokeW * 3.5f, strokeW * 2.5f), 0f)
            }
            canvas.drawLine(sx, sy, shaftEndX, shaftEndY, linePaint)
        }

        val baseCenterX = ex - cosA * headLen
        val baseCenterY = ey - sinA * headLen
        val perpX = -sinA * headHalfW
        val perpY = cosA * headHalfW
        val headPath = PathBuilder().use { builder ->
            builder.moveTo(ex, ey)
            builder.lineTo(baseCenterX + perpX, baseCenterY + perpY)
            builder.lineTo(baseCenterX - perpX, baseCenterY - perpY)
            builder.closePath()
            builder.detach()
        }
        headPath.use { p ->
            Paint().use { fillPaint ->
                fillPaint.isAntiAlias = true
                fillPaint.mode = PaintMode.FILL
                fillPaint.color = baseColor.toArgb()
                canvas.drawPath(p, fillPaint)
            }
        }
    }

    private fun drawShapeNote(
        canvas: Canvas,
        note: ShapeNote,
        baseColor: Color,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float
    ) {
        val x1 = mapOffsetX + note.x1 * mapWidthPx
        val y1 = mapOffsetY + note.y1 * mapHeightPx
        val x2 = mapOffsetX + note.x2 * mapWidthPx
        val y2 = mapOffsetY + note.y2 * mapHeightPx
        val w = abs(x2 - x1)
        val h = abs(y2 - y1)
        if (w < 1f && h < 1f) return

        val rect = Rect.makeLTRB(min(x1, x2), min(y1, y2), max(x1, x2), max(y1, y2))
        val strokeW = (note.strokeWidthNorm * mapWidthPx).coerceAtLeast(1.5f)

        if (note.isFilled) {
            Paint().use { fillPaint ->
                fillPaint.isAntiAlias = true
                fillPaint.mode = PaintMode.FILL
                fillPaint.color = baseColor.copy(alpha = SHAPE_FILL_ALPHA).toArgb()
                when (note.kind) {
                    MapNoteShapeKind.CIRCLE -> canvas.drawOval(rect, fillPaint)
                    MapNoteShapeKind.RECTANGLE -> canvas.drawRect(rect, fillPaint)
                }
            }
        }

        Paint().use { strokePaint ->
            strokePaint.isAntiAlias = true
            strokePaint.mode = PaintMode.STROKE
            strokePaint.strokeWidth = strokeW
            strokePaint.strokeJoin = PaintStrokeJoin.ROUND
            strokePaint.color = baseColor.toArgb()
            if (note.isDashed) {
                strokePaint.pathEffect = PathEffect.makeDash(floatArrayOf(strokeW * 3.5f, strokeW * 2.5f), 0f)
            }
            when (note.kind) {
                MapNoteShapeKind.CIRCLE -> canvas.drawOval(rect, strokePaint)
                MapNoteShapeKind.RECTANGLE -> canvas.drawRect(rect, strokePaint)
            }
        }
    }

    private fun drawTextNote(
        canvas: Canvas,
        note: TextNote,
        baseColor: Color,
        isPlayerView: Boolean,
        entityNamesById: Map<String, String>,
        fightNamesById: Map<String, String>,
        mapOffsetX: Float,
        mapOffsetY: Float,
        mapWidthPx: Float,
        mapHeightPx: Float
    ) {
        val displayText = if (isPlayerView) {
            note.text
        } else {
            resolveMapNoteDisplayText(note.text, entityNamesById, fightNamesById)
        }
        if (displayText.isBlank()) return

        val lines = displayText.split('\n')
        val fontSizePx = note.fontSizeSp.coerceIn(8f, 96f)
        val anchorX = mapOffsetX + note.x * mapWidthPx
        val anchorY = mapOffsetY + note.y * mapHeightPx

        Font(null, fontSizePx).use { font ->
            val metrics = font.metrics
            val lineHeight = (metrics.descent - metrics.ascent + metrics.leading).coerceAtLeast(fontSizePx * 1.2f)
            val maxLineW = lines.maxOf { font.measureTextWidth(it) }.coerceAtLeast(16f)
            val padH = 8f
            val padV = 4f
            val boxW = maxLineW + padH * 2f
            val boxH = lineHeight * lines.size + padV * 2f
            val rrect = RRect.makeXYWH(anchorX, anchorY, boxW, boxH, 6f)

            Paint().use { bgPaint ->
                bgPaint.isAntiAlias = true
                bgPaint.mode = PaintMode.FILL
                bgPaint.color = GrimoireColors.Surface.copy(alpha = 0.84f).toArgb()
                canvas.drawRRect(rrect, bgPaint)
            }
            Paint().use { borderPaint ->
                borderPaint.isAntiAlias = true
                borderPaint.mode = PaintMode.STROKE
                borderPaint.strokeWidth = 1f
                borderPaint.color = baseColor.copy(alpha = 0.45f).toArgb()
                canvas.drawRRect(rrect, borderPaint)
            }
            Paint().use { textPaint ->
                textPaint.isAntiAlias = true
                textPaint.color = baseColor.toArgb()
                lines.forEachIndexed { idx, line ->
                    val baselineY = anchorY + padV - metrics.ascent + idx * lineHeight
                    canvas.drawString(line, anchorX + padH, baselineY, font, textPaint)
                }
            }
        }
    }
}
