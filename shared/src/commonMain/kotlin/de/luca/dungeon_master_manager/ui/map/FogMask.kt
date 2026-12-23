package de.luca.dungeon_master_manager.ui.map

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.geometry.Offset
import de.luca.dungeon_master_manager.data.MapMarker
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PaintStrokeCap
import org.jetbrains.skia.PaintStrokeJoin
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.math.roundToInt

const val FOG_MASK_MAX_DIMENSION = 2048

/** One painted change. Positions are normalized 0.0 to 1.0 like marker positions. */
sealed interface FogEdit {
    val isReveal: Boolean
}

/** A brush stroke. [radius] is a fraction of the map width. */
class FogStroke(val points: List<Offset>, val radius: Float, override val isReveal: Boolean) : FogEdit

/** A rectangle between two opposite corners, in any order. */
data class FogRectangle(val start: Offset, val end: Offset, override val isReveal: Boolean) : FogEdit

/** Immutable picture of the fog on a map: opaque pixels are covered, transparent ones revealed. */
class FogMask private constructor(val image: Image) {

    fun withEdit(edit: FogEdit): FogMask = render(image.width, image.height) { canvas ->
        canvas.drawImage(image, 0f, 0f)
        drawFogEdit(canvas, edit, image.width.toFloat(), image.height.toFloat())
    }

    fun isCovered(x: Float, y: Float): Boolean {
        val px = (x * image.width).toInt().coerceIn(0, image.width - 1)
        val py = (y * image.height).toInt().coerceIn(0, image.height - 1)
        val pixels = image.peekPixels() ?: return true
        return Color.getA(pixels.getColor(px, py)) >= 128
    }

    /** Gray PNG, because it encodes several times faster than Skia's color PNG and runs after every stroke. */
    fun encode(): String {
        val alpha = Bitmap().use { bitmap ->
            bitmap.allocPixels(ImageInfo(image.width, image.height, ColorType.ALPHA_8, ColorAlphaType.PREMUL))
            check(image.readPixels(bitmap, 0, 0)) { "Fog mask could not be read" }
            checkNotNull(bitmap.readPixels())
        }
        val gray = BufferedImage(image.width, image.height, BufferedImage.TYPE_BYTE_GRAY)
        gray.raster.setDataElements(0, 0, image.width, image.height, alpha)
        val png = ByteArrayOutputStream()
        check(ImageIO.write(gray, "png", png)) { "Fog mask could not be encoded" }
        return Base64.getEncoder().encodeToString(png.toByteArray())
    }

    companion object {
        /** A uniform mask with the aspect ratio of the map image. */
        fun filled(mapWidth: Float, mapHeight: Float, isCovered: Boolean): FogMask {
            val scale = FOG_MASK_MAX_DIMENSION / maxOf(mapWidth, mapHeight)
            return render(
                (mapWidth * scale).roundToInt().coerceAtLeast(1),
                (mapHeight * scale).roundToInt().coerceAtLeast(1)
            ) { canvas ->
                canvas.clear(if (isCovered) Color.BLACK else Color.TRANSPARENT)
            }
        }

        /** Returns null if [encoded] is damaged. Callers must then treat the whole map as covered. */
        fun decode(encoded: String): FogMask? = try {
            val gray = requireNotNull(ImageIO.read(ByteArrayInputStream(Base64.getDecoder().decode(encoded)))) { "Not an image" }
            require(gray.type == BufferedImage.TYPE_BYTE_GRAY) { "Not a gray image" }
            val alpha = gray.raster.getDataElements(0, 0, gray.width, gray.height, null) as ByteArray
            val info = ImageInfo(gray.width, gray.height, ColorType.ALPHA_8, ColorAlphaType.PREMUL)
            Image.makeRaster(info, alpha, gray.width).use { source ->
                render(gray.width, gray.height) { it.drawImage(source, 0f, 0f) }
            }
        } catch (e: Exception) {
            System.err.println("Fog mask could not be read: $e")
            null
        }

        private fun render(width: Int, height: Int, draw: (Canvas) -> Unit): FogMask =
            Surface.makeRasterN32Premul(width, height).use { surface ->
                draw(surface.canvas)
                FogMask(surface.makeImageSnapshot())
            }
    }
}

/**
 * Undo and redo steps of one open map. Keeps saved masks in their encoded form, because an image
 * takes up to 16 MB. A null mask is the fully covered map before anything was painted.
 */
class FogHistory(private val limit: Int = 50) {
    private val undoSteps = mutableStateListOf<String?>()
    private val redoSteps = mutableStateListOf<String?>()

    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    /** Call before a new change replaces [current]. */
    fun record(current: String?) {
        undoSteps.add(current)
        if (undoSteps.size > limit) undoSteps.removeAt(0)
        redoSteps.clear()
    }

    /** Returns the mask to restore. Requires [canUndo]. */
    fun undo(current: String?): String? {
        redoSteps.add(current)
        return undoSteps.removeAt(undoSteps.lastIndex)
    }

    /** Returns the mask to restore. Requires [canRedo]. */
    fun redo(current: String?): String? {
        undoSteps.add(current)
        return redoSteps.removeAt(redoSteps.lastIndex)
    }
}

/** Draws [edit] into a fog layer of [width] x [height]. Used for the saved mask and the live preview. */
internal fun drawFogEdit(canvas: Canvas, edit: FogEdit, width: Float, height: Float) {
    val paint = Paint().apply {
        isAntiAlias = true
        color = Color.BLACK
        blendMode = if (edit.isReveal) BlendMode.DST_OUT else BlendMode.SRC_OVER
    }
    when (edit) {
        is FogStroke -> drawFogStroke(canvas, edit, paint, width, height)
        is FogRectangle -> canvas.drawRect(
            Rect.makeLTRB(
                minOf(edit.start.x, edit.end.x) * width,
                minOf(edit.start.y, edit.end.y) * height,
                maxOf(edit.start.x, edit.end.x) * width,
                maxOf(edit.start.y, edit.end.y) * height
            ),
            paint
        )
    }
}

private fun drawFogStroke(canvas: Canvas, stroke: FogStroke, paint: Paint, width: Float, height: Float) {
    val first = stroke.points.firstOrNull() ?: return
    val radius = stroke.radius * width
    val path = PathBuilder().apply {
        moveTo(first.x * width, first.y * height)
        // The repeated first point makes a single click paint a dot
        stroke.points.forEach { lineTo(it.x * width, it.y * height) }
    }.detach()
    paint.apply {
        mode = PaintMode.STROKE
        strokeCap = PaintStrokeCap.ROUND
        strokeJoin = PaintStrokeJoin.ROUND
        strokeWidth = radius * 2f * 0.85f
        maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, radius * 0.12f)
    }
    canvas.drawPath(path, paint)
}

/** Draws the mask, or full cover if there is none, into the current layer. */
internal fun drawFogMask(canvas: Canvas, mask: FogMask?, width: Float, height: Float) {
    val target = Rect.makeWH(width, height)
    if (mask == null) {
        canvas.drawRect(target, Paint().apply { color = Color.BLACK })
    } else {
        canvas.drawImageRect(
            mask.image,
            Rect.makeWH(mask.image.width.toFloat(), mask.image.height.toFloat()),
            target,
            SamplingMode.LINEAR,
            null,
            true
        )
    }
}

/** Markers players may see: not planned fights, not hidden, and not under fog. A missing [mask] means fully covered. */
fun playerVisibleMarkers(
    markers: List<MapMarker>,
    isFogEnabled: Boolean,
    mask: FogMask?,
    finishedFights: Set<String> = emptySet()
): List<MapMarker> =
    markers.filter { marker ->
        (marker.fightId == null || marker.fightId in finishedFights) &&
            !marker.isHidden &&
            (!isFogEnabled || (mask != null && !mask.isCovered(marker.x, marker.y)))
    }
