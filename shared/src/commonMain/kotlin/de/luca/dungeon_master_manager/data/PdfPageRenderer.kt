package de.luca.dungeon_master_manager.data

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.font.PDFont
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.rendering.PageDrawer
import org.apache.pdfbox.rendering.PageDrawerParameters
import org.apache.pdfbox.util.Matrix
import org.apache.pdfbox.util.Vector
import java.awt.geom.Path2D
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the usual check box symbols itself where the system has no font for them.
 * PDFs rely on the viewer to bring the "ZapfDingbats" font, and without it a ticked box looks empty.
 */
internal class PdfPageRenderer(document: PDDocument) : PDFRenderer(document) {

    override fun createPageDrawer(parameters: PageDrawerParameters): PageDrawer = object : PageDrawer(parameters) {
        override fun showFontGlyph(textRenderingMatrix: Matrix, font: PDFont, code: Int, displacement: Vector) {
            val symbol = if (isMissing(font, code)) SYMBOLS[code.toChar()] else null
            if (symbol == null) {
                super.showFontGlyph(textRenderingMatrix, font, code, displacement)
                return
            }
            val transform = textRenderingMatrix.createAffineTransform().apply { scale(0.001, 0.001) }
            graphics.composite = graphicsState.nonStrokingJavaComposite
            graphics.paint = getPaint(graphicsState.nonStrokingColor)
            setClip()
            graphics.fill(symbol.createTransformedShape(transform))
        }
    }

    /** Fallback fonts draw a placeholder box for unknown symbols, so ask the font instead of looking at the shape. */
    private fun isMissing(font: PDFont, code: Int): Boolean {
        if (font !is PDType1Font || font.isEmbedded || font.name?.contains("Dingbats") != true) return false
        val name = font.encoding.getName(code)
        val unicodeName = font.glyphList.toUnicode(name)?.singleOrNull()?.let { "uni%04X".format(it.code) }
        return !font.fontBoxFont.hasGlyph(name) && (unicodeName == null || !font.fontBoxFont.hasGlyph(unicodeName))
    }

    private companion object {
        val CHECK = polygon(35 to 330, 145 to 425, 285 to 225, 640 to 700, 725 to 640, 300 to 0)
        val CROSS = polygon(
            100 to 0, 360 to 260, 620 to 0, 715 to 95, 455 to 350, 715 to 605,
            620 to 700, 360 to 440, 100 to 700, 5 to 605, 265 to 350, 5 to 95
        )
        val DIAMOND = polygon(35 to 346, 394 to 705, 753 to 346, 394 to -13)
        val STAR = polygon(*Array(10) { i ->
            val radius = if (i % 2 == 0) 390 else 155
            val angle = PI / 2 + i * PI / 5
            (408 + radius * cos(angle)).toInt() to (330 + radius * sin(angle)).toInt()
        })

        /** By character code. The round and square symbols are part of the fallback font. */
        val SYMBOLS = mapOf(
            '3' to CHECK, '4' to CHECK,
            '5' to CROSS, '6' to CROSS, '7' to CROSS, '8' to CROSS,
            'u' to DIAMOND, 'H' to STAR
        )

        /** Points are in thousandths of the font size, starting at the baseline. */
        fun polygon(vararg points: Pair<Int, Int>) = Path2D.Double().apply {
            points.forEachIndexed { i, (x, y) ->
                if (i == 0) moveTo(x.toDouble(), y.toDouble()) else lineTo(x.toDouble(), y.toDouble())
            }
            closePath()
        }
    }
}
