package de.luca.dungeon_master_manager.data.compendium

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Generates printer-friendly or parchment-tinted A4 handouts and cut-out card sheets (2x2 / 3x3)
 * using Apache PDFBox 3.0.8. Standard14 fonts only support WinAnsi encoding, so non-WinAnsi glyphs
 * (emojis, special symbols) are sanitized centrally before measuring or drawing text.
 */
object CompendiumPdfExporter {

    private val FONT_REGULAR = PDType1Font(Standard14Fonts.FontName.HELVETICA)
    private val FONT_BOLD = PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)
    private val FONT_ITALIC = PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE)

    private val REPLACEMENTS: Map<String, String> = mapOf(
        "✦" to "*",
        "✧" to "*",
        "◆" to "-",
        "◈" to "-",
        "⚔" to "[W]",
        "🛡" to "[S]",
        "⚒" to "[B]",
        "➹" to "[P]",
        "🔥" to "[Fire]",
        "❄" to "[Cold]",
        "⚡" to "[Ltng]",
        "☠" to "[Psn]",
        "☣" to "[Acid]",
        "☾" to "[Necr]",
        "♥" to "[Heal]",
        "✚" to "[Temp]",
        "·" to " - ",
        "•" to "-",
        "–" to "-",
        "—" to "-",
        "„" to "\"",
        "“" to "\"",
        "”" to "\"",
        "‚" to "'",
        "‘" to "'",
        "’" to "'",
        "…" to "...",
        "×" to "x",
        "→" to "->",
        "←" to "<-",
        "Ø" to "Avg",
        "≤" to "<=",
        "≥" to ">=",
    )

    fun sanitizeForWinAnsi(raw: String): String {
        var pre = raw
        for ((from, to) in REPLACEMENTS) {
            if (pre.contains(from)) {
                pre = pre.replace(from, to)
            }
        }
        val sb = StringBuilder(pre.length)
        var i = 0
        while (i < pre.length) {
            val ch = pre[i]
            if (ch == '\r') {
                // ignore CR
            } else if (ch == '\n' || ch == '\t') {
                sb.append(ch)
            } else if (isWinAnsiEncodable(ch)) {
                sb.append(ch)
            } else {
                // Skip surrogate pairs cleanly
                if (Character.isHighSurrogate(ch) && i + 1 < pre.length && Character.isLowSurrogate(pre[i + 1])) {
                    i++
                }
            }
            i++
        }
        return sb.toString()
    }

    private fun isWinAnsiEncodable(ch: Char): Boolean {
        return try {
            FONT_REGULAR.encode(ch.toString())
            true
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    suspend fun writeCardsPdf(
        cards: List<ExportableCard>,
        targetFile: File,
        options: PdfExportOptions = PdfExportOptions(),
    ) = withContext(Dispatchers.IO) {
        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile ?: File("."), "${targetFile.name}.tmp")
        try {
            PDDocument().use { doc ->
                when (options.layout) {
                    PdfExportLayout.HANDOUT_A4 -> renderHandout(doc, cards, options)
                    PdfExportLayout.CARDS_2X2 -> renderCardGrid(doc, cards, cols = 2, rows = 2, options = options)
                    PdfExportLayout.CARDS_3X3 -> renderCardGrid(doc, cards, cols = 3, rows = 3, options = options)
                }
                doc.save(tempFile)
            }
            try {
                Files.move(
                    tempFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                Files.move(tempFile.toPath(), targetFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            throw e
        }
    }

    private data class Palette(
        val pageBg: Color,
        val cardBg: Color,
        val accent: Color,
        val border: Color,
        val text: Color,
        val muted: Color,
    )

    private fun paletteFor(printerFriendly: Boolean): Palette = if (printerFriendly) {
        Palette(
            pageBg = Color.WHITE,
            cardBg = Color.WHITE,
            accent = Color(130, 96, 30),
            border = Color(120, 110, 95),
            text = Color(20, 20, 20),
            muted = Color(90, 90, 90),
        )
    } else {
        Palette(
            pageBg = Color(245, 238, 222),
            cardBg = Color(252, 247, 236),
            accent = Color(142, 102, 34),
            border = Color(160, 134, 88),
            text = Color(42, 33, 24),
            muted = Color(102, 88, 68),
        )
    }

    private fun loadPdfImage(doc: PDDocument, path: String?): PDImageXObject? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return try {
            val raw = ImageIO.read(file) ?: return null
            val maxDim = 600
            val scale = minOf(1.0, maxDim.toDouble() / maxOf(raw.width, raw.height).coerceAtLeast(1))
            val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
            val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1.0) {
                BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB).apply {
                    val g = createGraphics()
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                    g.drawImage(raw, 0, 0, targetW, targetH, null)
                    g.dispose()
                }
            } else {
                raw
            }
            val out = ByteArrayOutputStream()
            if (!ImageIO.write(scaled, "png", out)) return null
            PDImageXObject.createFromByteArray(doc, out.toByteArray(), file.name)
        } catch (_: Exception) {
            null
        }
    }

    private fun drawScaledImage(
        cs: PDPageContentStream,
        img: PDImageXObject,
        boxX: Float,
        boxTopY: Float,
        maxW: Float,
        maxH: Float,
    ) {
        val ratio = minOf(maxW / img.width.coerceAtLeast(1), maxH / img.height.coerceAtLeast(1))
        val drawW = img.width * ratio
        val drawH = img.height * ratio
        val drawX = boxX + (maxW - drawW) / 2f
        val drawY = boxTopY - drawH
        cs.drawImage(img, drawX, drawY, drawW, drawH)
    }

    private fun renderHandout(doc: PDDocument, cards: List<ExportableCard>, options: PdfExportOptions) {
        val pal = paletteFor(options.printerFriendly)
        val pageSize = PDRectangle.A4
        val margin = 42f
        val contentWidth = pageSize.width - margin * 2f

        var page = PDPage(pageSize)
        doc.addPage(page)
        var cs = PDPageContentStream(doc, page)
        fillPageBackground(cs, pageSize, pal)
        var y = pageSize.height - margin

        fun newPage() {
            cs.close()
            page = PDPage(pageSize)
            doc.addPage(page)
            cs = PDPageContentStream(doc, page)
            fillPageBackground(cs, pageSize, pal)
            y = pageSize.height - margin
        }

        try {
            if (cards.isEmpty()) {
                drawTextLine(cs, FONT_ITALIC, 11f, margin, y - 12f, pal.muted, "No entries selected.")
                return
            }

            cards.forEachIndexed { idx, card ->
                val estimatedHeader = 56f
                if (idx > 0 && y - estimatedHeader < margin + 80f) {
                    newPage()
                }

                // Accent rule + Title
                cs.setStrokingColor(pal.accent)
                cs.setLineWidth(1.5f)
                cs.moveTo(margin, y)
                cs.lineTo(margin + contentWidth, y)
                cs.stroke()
                y -= 18f

                val imgObj = if (options.includeImages) loadPdfImage(doc, card.imageFilePath) else null
                val headerTextWidth = if (imgObj != null) contentWidth - 76f else contentWidth
                if (imgObj != null) {
                    drawScaledImage(cs, imgObj, margin + contentWidth - 68f, y - 4f, 68f, 68f)
                }

                val titleText = sanitizeForWinAnsi(card.title)
                val badgeSuffix = if (card.badges.isNotEmpty()) {
                    "  [${sanitizeForWinAnsi(card.badges.joinToString(" | "))}]"
                } else ""
                drawTextLine(cs, FONT_BOLD, 14f, margin, y, pal.text, titleText + badgeSuffix)
                y -= 14f

                if (card.subtitle.isNotBlank()) {
                    drawTextLine(cs, FONT_ITALIC, 10f, margin, y, pal.accent, sanitizeForWinAnsi(card.subtitle))
                    y -= 14f
                }

                // Stats
                for ((k, v) in card.stats) {
                    val line = "${sanitizeForWinAnsi(k)}: ${sanitizeForWinAnsi(v)}"
                    val wrapped = wrapText(line, FONT_REGULAR, 9.5f, headerTextWidth)
                    for (wLine in wrapped) {
                        if (y < margin + 18f) newPage()
                        drawTextLine(cs, FONT_REGULAR, 9.5f, margin, y, pal.text, wLine)
                        y -= 12f
                    }
                }
                y -= 4f

                // Body sections
                for ((heading, body) in card.bodySections) {
                    val prefix = if (!heading.isNullOrBlank()) "${sanitizeForWinAnsi(heading)}: " else ""
                    val full = prefix + sanitizeForWinAnsi(body)
                    val wrapped = wrapText(full, FONT_REGULAR, 9.5f, contentWidth)
                    for (wLine in wrapped) {
                        if (y < margin + 18f) newPage()
                        drawTextLine(cs, FONT_REGULAR, 9.5f, margin, y, pal.text, wLine)
                        y -= 12.5f
                    }
                    y -= 4f
                }

                if (!card.footer.isNullOrBlank()) {
                    if (y < margin + 16f) newPage()
                    drawTextLine(cs, FONT_ITALIC, 8.5f, margin, y, pal.muted, sanitizeForWinAnsi(card.footer))
                    y -= 14f
                }

                y -= 10f
            }
        } finally {
            cs.close()
        }
    }

    private fun renderCardGrid(
        doc: PDDocument,
        cards: List<ExportableCard>,
        cols: Int,
        rows: Int,
        options: PdfExportOptions,
    ) {
        val pal = paletteFor(options.printerFriendly)
        val pageSize = PDRectangle.A4
        val outerMargin = 24f
        val gap = 10f
        val cellWidth = (pageSize.width - outerMargin * 2f - gap * (cols - 1)) / cols
        val cellHeight = (pageSize.height - outerMargin * 2f - gap * (rows - 1)) / rows
        val perPage = cols * rows

        val toRender = if (cards.isEmpty()) {
            listOf(ExportableCard(title = "Empty", bodySections = listOf(null to "No entries selected.")))
        } else {
            cards
        }

        val chunks = toRender.chunked(perPage)
        for (chunk in chunks) {
            val page = PDPage(pageSize)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                fillPageBackground(cs, pageSize, pal)

                chunk.forEachIndexed { idx, card ->
                    val col = idx % cols
                    val row = idx / cols
                    val x = outerMargin + col * (cellWidth + gap)
                    val y = pageSize.height - outerMargin - (row + 1) * cellHeight - row * gap
                    drawSingleCard(cs, card, x, y, cellWidth, cellHeight, pal, isSmall = cols >= 3)
                    if (options.includeImages) {
                        val imgObj = loadPdfImage(doc, card.imageFilePath)
                        if (imgObj != null) {
                            val thumbSize = if (cols >= 3) 34f else 48f
                            val pad = if (cols >= 3) 8f else 11f
                            drawScaledImage(cs, imgObj, x + cellWidth - pad - thumbSize, y + cellHeight - pad, thumbSize, thumbSize)
                        }
                    }
                }
            }
        }
    }

    private fun drawSingleCard(
        cs: PDPageContentStream,
        card: ExportableCard,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        pal: Palette,
        isSmall: Boolean,
    ) {
        val pad = if (isSmall) 8f else 11f
        val innerW = w - pad * 2f

        // Card background
        cs.setNonStrokingColor(pal.cardBg)
        cs.addRect(x, y, w, h)
        cs.fill()

        // Dashed cut guideline
        cs.setStrokingColor(pal.border)
        cs.setLineWidth(0.75f)
        cs.setLineDashPattern(floatArrayOf(3f, 3f), 0f)
        cs.addRect(x, y, w, h)
        cs.stroke()
        cs.setLineDashPattern(floatArrayOf(), 0f)

        // Inner header bar
        val headerH = if (isSmall) 28f else 34f
        cs.setStrokingColor(pal.accent)
        cs.setLineWidth(1.2f)
        cs.moveTo(x + pad, y + h - headerH)
        cs.lineTo(x + w - pad, y + h - headerH)
        cs.stroke()

        val titleSize = if (isSmall) 9.5f else 11.5f
        val subtitleSize = if (isSmall) 6.5f else 8f
        val bodyBaseSize = if (isSmall) 6.8f else 8.2f
        val footerSize = if (isSmall) 6f else 7f

        val titleLine = fitSingleLine(sanitizeForWinAnsi(card.title), FONT_BOLD, titleSize, innerW)
        drawTextLine(cs, FONT_BOLD, titleSize, x + pad, y + h - pad - titleSize, pal.text, titleLine)

        val subtitleRaw = buildString {
            append(card.subtitle)
            if (card.badges.isNotEmpty()) {
                if (isNotEmpty()) append(" | ")
                append(card.badges.joinToString(" | "))
            }
        }
        val subtitleLine = fitSingleLine(sanitizeForWinAnsi(subtitleRaw), FONT_ITALIC, subtitleSize, innerW)
        drawTextLine(cs, FONT_ITALIC, subtitleSize, x + pad, y + h - headerH + 4f, pal.accent, subtitleLine)

        val minY = y + pad + (if (!card.footer.isNullOrBlank()) footerSize + 6f else 0f)
        val availH = (y + h - headerH - 6f) - minY

        // Shrink body font gracefully if needed so card content stays inside bounds
        var fontSize = bodyBaseSize
        var lines = buildCardLines(card, FONT_REGULAR, fontSize, innerW)
        var lineH = fontSize * 1.25f
        while (lines.size * lineH > availH && fontSize > 4.8f) {
            fontSize -= 0.4f
            lineH = fontSize * 1.22f
            lines = buildCardLines(card, FONT_REGULAR, fontSize, innerW)
        }

        var cursorY = y + h - headerH - 6f - fontSize
        val maxLines = ((availH) / lineH).toInt().coerceAtLeast(1)
        lines.take(maxLines).forEachIndexed { idx, line ->
            val textToDraw = if (idx == maxLines - 1 && lines.size > maxLines) {
                fitSingleLine("$line...", FONT_REGULAR, fontSize, innerW)
            } else {
                line
            }
            drawTextLine(cs, FONT_REGULAR, fontSize, x + pad, cursorY, pal.text, textToDraw)
            cursorY -= lineH
        }

        if (!card.footer.isNullOrBlank()) {
            val footerLine = fitSingleLine(sanitizeForWinAnsi(card.footer), FONT_ITALIC, footerSize, innerW)
            drawTextLine(cs, FONT_ITALIC, footerSize, x + pad, y + pad, pal.muted, footerLine)
        }
    }

    private fun buildCardLines(
        card: ExportableCard,
        font: PDType1Font,
        fontSize: Float,
        maxWidth: Float,
    ): List<String> {
        val result = mutableListOf<String>()
        for ((k, v) in card.stats) {
            result.addAll(wrapText("${sanitizeForWinAnsi(k)}: ${sanitizeForWinAnsi(v)}", font, fontSize, maxWidth))
        }
        if (card.stats.isNotEmpty() && card.bodySections.isNotEmpty()) {
            result.add("")
        }
        for ((heading, body) in card.bodySections) {
            val text = if (!heading.isNullOrBlank()) {
                "${sanitizeForWinAnsi(heading)}: ${sanitizeForWinAnsi(body)}"
            } else {
                sanitizeForWinAnsi(body)
            }
            result.addAll(wrapText(text, font, fontSize, maxWidth))
        }
        return result
    }

    private fun fillPageBackground(cs: PDPageContentStream, pageSize: PDRectangle, pal: Palette) {
        if (pal.pageBg != Color.WHITE) {
            cs.setNonStrokingColor(pal.pageBg)
            cs.addRect(0f, 0f, pageSize.width, pageSize.height)
            cs.fill()
        }
    }

    private fun drawTextLine(
        cs: PDPageContentStream,
        font: PDType1Font,
        size: Float,
        x: Float,
        y: Float,
        color: Color,
        text: String,
    ) {
        if (text.isEmpty()) return
        cs.beginText()
        cs.setFont(font, size)
        cs.setNonStrokingColor(color)
        cs.newLineAtOffset(x, y)
        cs.showText(text)
        cs.endText()
    }

    private fun textWidth(text: String, font: PDType1Font, size: Float): Float =
        font.getStringWidth(text) / 1000f * size

    private fun fitSingleLine(text: String, font: PDType1Font, size: Float, maxWidth: Float): String {
        if (text.isEmpty() || textWidth(text, font, size) <= maxWidth) return text
        var end = text.length
        while (end > 3 && textWidth(text.substring(0, end) + "...", font, size) > maxWidth) {
            end--
        }
        return text.substring(0, end) + "..."
    }

    internal fun wrapText(text: String, font: PDType1Font, size: Float, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) {
                out.add("")
                continue
            }
            val words = trimmed.split(Regex("""\s+"""))
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (textWidth(candidate, font, size) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) out.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) out.add(current)
        }
        return out
    }
}
