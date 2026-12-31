package de.luca.dungeon_master_manager.data.compendium

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-JDK helper to encode small aspect-preserved thumbnails as data URIs without retaining
 * original filenames (preventing spoiler leaks like `deadly_poison.png`).
 */
object ThumbnailCodec {
    private const val PNG_PREFIX = "data:image/png;base64,"
    private const val JPEG_PREFIX = "data:image/jpeg;base64,"

    fun encodeThumbnail(
        file: File,
        maxDimPx: Int = 192,
        maxBytes: Int = 64 * 1024,
    ): String? {
        if (!file.exists() || !file.isFile) return null
        return try {
            val source = ImageIO.read(file) ?: return null
            encodeBufferedThumbnail(source, maxDimPx, maxBytes)
        } catch (_: Exception) {
            null
        }
    }

    internal fun encodeBufferedThumbnail(
        source: BufferedImage,
        maxDimPx: Int = 192,
        maxBytes: Int = 64 * 1024,
    ): String? {
        val candidateDims = listOf(maxDimPx, 128, 96)
            .filter { it > 0 }
            .distinct()
        val hasAlpha = source.colorModel.hasAlpha()

        for (dim in candidateDims) {
            val scaled = scaleDown(source, dim, preserveAlpha = hasAlpha)
            if (hasAlpha) {
                val pngBytes = writePng(scaled)
                if (pngBytes != null && pngBytes.size <= maxBytes) {
                    return PNG_PREFIX + Base64.getEncoder().encodeToString(pngBytes)
                }
            }
            val rgb = if (scaled.type == BufferedImage.TYPE_INT_RGB) scaled else flattenToRgb(scaled)
            for (quality in floatArrayOf(0.82f, 0.68f, 0.52f)) {
                val jpgBytes = writeJpeg(rgb, quality)
                if (jpgBytes != null && jpgBytes.size <= maxBytes) {
                    return JPEG_PREFIX + Base64.getEncoder().encodeToString(jpgBytes)
                }
            }
        }
        return null
    }

    private fun scaleDown(source: BufferedImage, maxDimPx: Int, preserveAlpha: Boolean): BufferedImage {
        val maxSide = max(source.width, source.height)
        val (targetW, targetH) = if (maxSide <= maxDimPx) {
            source.width.coerceAtLeast(1) to source.height.coerceAtLeast(1)
        } else {
            val scale = maxDimPx.toDouble() / maxSide.toDouble()
            (source.width * scale).roundToInt().coerceAtLeast(1) to
                (source.height * scale).roundToInt().coerceAtLeast(1)
        }
        val imageType = if (preserveAlpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val out = BufferedImage(targetW, targetH, imageType)
        val g = out.createGraphics()
        try {
            if (!preserveAlpha) {
                g.color = Color.WHITE
                g.fillRect(0, 0, targetW, targetH)
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(source, 0, 0, targetW, targetH, null)
        } finally {
            g.dispose()
        }
        return out
    }

    private fun flattenToRgb(source: BufferedImage): BufferedImage {
        val rgb = BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_RGB)
        val g = rgb.createGraphics()
        try {
            g.color = Color.WHITE
            g.fillRect(0, 0, source.width, source.height)
            g.drawImage(source, 0, 0, null)
        } finally {
            g.dispose()
        }
        return rgb
    }

    private fun writePng(image: BufferedImage): ByteArray? = try {
        ByteArrayOutputStream().use { out ->
            if (ImageIO.write(image, "png", out)) out.toByteArray() else null
        }
    } catch (_: Exception) {
        null
    }

    private fun writeJpeg(image: BufferedImage, quality: Float): ByteArray? {
        val writers = ImageIO.getImageWritersByFormatName("jpeg")
        if (!writers.hasNext()) return null
        val writer = writers.next()
        return try {
            val out = ByteArrayOutputStream()
            ImageIO.createImageOutputStream(out).use { ios ->
                writer.output = ios
                val param = writer.defaultWriteParam
                if (param.canWriteCompressed()) {
                    param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                    param.compressionQuality = quality
                }
                writer.write(null, IIOImage(image, null, null), param)
            }
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            writer.dispose()
        }
    }
}
