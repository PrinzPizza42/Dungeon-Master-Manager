package de.luca.dungeon_master_manager.data

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.pdfbox.text.TextPosition
import java.io.StringWriter
import kotlin.math.abs

data class PdfTextRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    fun overlaps(other: PdfTextRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

data class PdfPageEntityHit(
    val pageIndex: Int,
    val fieldName: String?,
    val entityId: String,
    val label: String,
    val start: Int,
    val end: Int,
    val rects: List<PdfTextRect>,
    val isAutomatic: Boolean = false
)

/**
 * Computes exact page-normalized bounding rects for explicit form-field entity links.
 * Extracts glyph boxes from each widget's normal appearance stream when available,
 * and falls back to the widget's bounding rect if glyph extraction yields nothing.
 */
fun extractWidgetLinkHits(
    page: PDPage,
    pageIndex: Int,
    widgets: List<PdfWidget>,
    fields: Map<String, PdfField>,
    linksByField: Map<String, List<PdfFieldEntityLink>>
): List<PdfPageEntityHit> {
    if (linksByField.isEmpty() || widgets.isEmpty()) return emptyList()

    val cropBox = page.cropBox
    val rotation = page.rotation
    val annotations = page.annotations.filterIsInstance<PDAnnotationWidget>()
        .filter { !it.isHidden && !it.isNoView && it.rectangle != null }

    // Match PdfWidget entries to their corresponding PDAnnotationWidget by normalized rect
    fun findAnnotation(widget: PdfWidget): PDAnnotationWidget? = annotations.firstOrNull { ann ->
        val r = ann.rectangle ?: return@firstOrNull false
        val norm = normalizeRect(r, cropBox, rotation)
        abs(norm.left - widget.left) < 0.002f &&
            abs(norm.top - widget.top) < 0.002f &&
            abs(norm.right - widget.right) < 0.002f &&
            abs(norm.bottom - widget.bottom) < 0.002f
    }

    val hits = mutableListOf<PdfPageEntityHit>()
    for (widget in widgets) {
        val links = linksByField[widget.fieldName].orEmpty()
        if (links.isEmpty()) continue
        val fieldValue = fields[widget.fieldName]?.value.orEmpty()
        val annotation = findAnnotation(widget)
        val widgetRect = PdfTextRect(widget.left, widget.top, widget.right, widget.bottom)
        val appearanceStream = annotation?.appearance?.normalAppearance
            ?.takeIf { it.isStream }?.appearanceStream
        val extracted = if (appearanceStream != null && annotation.rectangle != null) {
            extractAppearanceGlyphs(appearanceStream, annotation.rectangle, cropBox, rotation)
        } else {
            null
        }

        for (link in links) {
            val rects = if (extracted != null && extracted.text.isNotEmpty()) {
                val matchedRects = findSpanRects(extracted.text, extracted.glyphRects, fieldValue, link)
                matchedRects.ifEmpty { listOf(widgetRect) }
            } else {
                listOf(widgetRect)
            }
            hits.add(
                PdfPageEntityHit(
                    pageIndex = pageIndex,
                    fieldName = widget.fieldName,
                    entityId = link.entityId,
                    label = link.label,
                    start = link.start,
                    end = link.end,
                    rects = rects,
                    isAutomatic = false
                )
            )
        }
    }
    return hits
}

/**
 * Extracts normalized character boxes from static PDF page text and finds whole-word,
 * case-insensitive, longest-first, non-overlapping matches of known entity names.
 */
fun extractStaticPageEntityHits(
    document: PDDocument,
    pageIndex: Int,
    entityNamesToId: Map<String, String>,
    excludedAreas: List<PdfTextRect> = emptyList()
): List<PdfPageEntityHit> {
    if (pageIndex !in 0 until document.numberOfPages || entityNamesToId.isEmpty()) return emptyList()

    val candidates = entityNamesToId.entries
        .filter { it.key.length >= 2 }
        .sortedByDescending { it.key.length }
    if (candidates.isEmpty()) return emptyList()

    val page = document.getPage(pageIndex)
    val box = page.cropBox
    val isSideways = page.rotation % 180 != 0
    val displayWidth = if (isSideways) box.height else box.width
    val displayHeight = if (isSideways) box.width else box.height
    if (displayWidth <= 0f || displayHeight <= 0f) return emptyList()

    val textBuilder = StringBuilder()
    val glyphRects = mutableListOf<PdfTextRect?>()

    val stripper = object : PDFTextStripper() {
        init {
            sortByPosition = true
            startPage = pageIndex + 1
            endPage = pageIndex + 1
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            for (tp in textPositions) {
                val unicode = tp.unicode.orEmpty()
                if (unicode.isEmpty()) continue
                val left = (tp.xDirAdj / displayWidth).coerceIn(0f, 1f)
                val right = ((tp.xDirAdj + tp.widthDirAdj) / displayWidth).coerceIn(left, 1f)
                val height = tp.heightDir.coerceAtLeast(1f)
                val top = ((tp.yDirAdj - height) / displayHeight).coerceIn(0f, 1f)
                val bottom = ((tp.yDirAdj + height * 0.25f) / displayHeight).coerceIn(top, 1f)
                val rect = PdfTextRect(left, top, right, bottom)
                for (ch in unicode) {
                    textBuilder.append(ch)
                    glyphRects.add(rect)
                }
            }
        }

        override fun writeWordSeparator() {
            textBuilder.append(' ')
            glyphRects.add(null)
        }

        override fun writeLineSeparator() {
            textBuilder.append('\n')
            glyphRects.add(null)
        }
    }

    stripper.writeText(document, StringWriter())
    val pageText = textBuilder.toString()
    if (pageText.isEmpty()) return emptyList()

    val used = BooleanArray(pageText.length)
    val hits = mutableListOf<PdfPageEntityHit>()

    for ((name, entityId) in candidates) {
        var searchFrom = 0
        while (searchFrom <= pageText.length - name.length) {
            val idx = pageText.indexOf(name, searchFrom, ignoreCase = true)
            if (idx < 0) break
            val end = idx + name.length
            val leftOk = idx == 0 || !pageText[idx - 1].isLetterOrDigit()
            val rightOk = end == pageText.length || !pageText[end].isLetterOrDigit()
            val free = leftOk && rightOk && (idx until end).none { used[it] }
            if (free) {
                val rects = groupRectsByLine(glyphRects.subList(idx, end).filterNotNull())
                val overlapsExplicit = rects.isNotEmpty() && excludedAreas.any { excl ->
                    rects.any { r -> r.overlaps(excl) }
                }
                if (rects.isNotEmpty() && !overlapsExplicit) {
                    for (i in idx until end) used[i] = true
                    hits.add(
                        PdfPageEntityHit(
                            pageIndex = pageIndex,
                            fieldName = null,
                            entityId = entityId,
                            label = pageText.substring(idx, end),
                            start = idx,
                            end = end,
                            rects = rects,
                            isAutomatic = true
                        )
                    )
                }
            }
            searchFrom = idx + 1
        }
    }

    return hits.sortedBy { it.start }
}

private data class ExtractedText(
    val text: String,
    val glyphRects: List<PdfTextRect?>
)

private fun extractAppearanceGlyphs(
    appearanceStream: PDAppearanceStream,
    widgetArea: PDRectangle,
    cropBox: PDRectangle,
    rotation: Int
): ExtractedText? {
    val bBox = appearanceStream.bBox ?: return null
    if (bBox.width <= 0f || bBox.height <= 0f) return null

    val textBuilder = StringBuilder()
    val glyphRects = mutableListOf<PdfTextRect?>()

    val ok = runCatching {
        val engine = object : org.apache.pdfbox.contentstream.PDFStreamEngine() {
            init {
                addOperator(org.apache.pdfbox.contentstream.operator.text.BeginText(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.EndText(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.MoveText(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.MoveTextSetLeading(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.NextLine(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetCharSpacing(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetFontAndSize(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetTextHorizontalScaling(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetTextLeading(this))
                addOperator(org.apache.pdfbox.contentstream.operator.state.SetMatrix(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetTextRenderingMode(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetTextRise(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.SetWordSpacing(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.ShowText(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.ShowTextAdjusted(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.ShowTextLine(this))
                addOperator(org.apache.pdfbox.contentstream.operator.text.ShowTextLineAndSpace(this))
                addOperator(org.apache.pdfbox.contentstream.operator.state.Save(this))
                addOperator(org.apache.pdfbox.contentstream.operator.state.Restore(this))
                addOperator(org.apache.pdfbox.contentstream.operator.state.Concatenate(this))
            }

            override fun showGlyph(
                textRenderingMatrix: org.apache.pdfbox.util.Matrix,
                font: org.apache.pdfbox.pdmodel.font.PDFont,
                code: Int,
                displacement: org.apache.pdfbox.util.Vector
            ) {
                val unicode = font.toUnicode(code) ?: return
                if (unicode.isEmpty()) return
                val apX = textRenderingMatrix.translateX
                val apY = textRenderingMatrix.translateY
                val apH = abs(textRenderingMatrix.scalingFactorY).coerceAtLeast(1f)
                val apW = (displacement.x * abs(textRenderingMatrix.scalingFactorX)).coerceAtLeast(0.5f)

                val pageX1 = widgetArea.lowerLeftX + ((apX - bBox.lowerLeftX) / bBox.width) * widgetArea.width
                val pageX2 = widgetArea.lowerLeftX + ((apX + apW - bBox.lowerLeftX) / bBox.width) * widgetArea.width
                val pageY1 = widgetArea.lowerLeftY + ((apY - apH * 0.2f - bBox.lowerLeftY) / bBox.height) * widgetArea.height
                val pageY2 = widgetArea.lowerLeftY + ((apY + apH - bBox.lowerLeftY) / bBox.height) * widgetArea.height

                val norm = normalizeRect(
                    PDRectangle(
                        minOf(pageX1, pageX2),
                        minOf(pageY1, pageY2),
                        abs(pageX2 - pageX1),
                        abs(pageY2 - pageY1)
                    ),
                    cropBox,
                    rotation
                )
                for (ch in unicode) {
                    textBuilder.append(ch)
                    glyphRects.add(norm)
                }
            }

            fun run(stream: PDAppearanceStream, page: PDPage) {
                processChildStream(stream, page)
            }
        }
        engine.run(appearanceStream, PDPage(bBox))
    }.isSuccess

    return if (ok && textBuilder.isNotEmpty()) {
        ExtractedText(textBuilder.toString(), glyphRects)
    } else {
        null
    }
}

private fun findSpanRects(
    extractedText: String,
    glyphRects: List<PdfTextRect?>,
    fieldValue: String,
    link: PdfFieldEntityLink
): List<PdfTextRect> {
    if (link.start < 0 || link.end <= link.start || link.end > fieldValue.length) return emptyList()
    val targetText = fieldValue.substring(link.start, link.end)
    if (targetText.isEmpty()) return emptyList()

    // Map exact character offsets via non-whitespace glyph indices so newlines and
    // wrapped-line space stripping in PDF appearance streams never shift links onto
    // earlier prefix matches like "Test" inside "Test2" or "TestPC".
    val targetNonWsCount = targetText.count { !it.isWhitespace() }
    if (targetNonWsCount > 0) {
        val nonWsBefore = (0 until link.start).count { !fieldValue[it].isWhitespace() }
        val nonWsIndices = mutableListOf<Int>()
        for (i in extractedText.indices) {
            if (!extractedText[i].isWhitespace()) nonWsIndices.add(i)
        }
        if (nonWsBefore + targetNonWsCount <= nonWsIndices.size) {
            val firstIdx = nonWsIndices[nonWsBefore]
            val lastIdx = nonWsIndices[nonWsBefore + targetNonWsCount - 1]
            val extractedNonWs = nonWsIndices.subList(nonWsBefore, nonWsBefore + targetNonWsCount)
                .joinToString("") { extractedText[it].toString() }
            val expectedNonWs = targetText.filterNot { it.isWhitespace() }
            if (extractedNonWs == expectedNonWs) {
                val rawRects = glyphRects.subList(firstIdx, (lastIdx + 1).coerceAtMost(glyphRects.size)).filterNotNull()
                return groupRectsByLine(rawRects)
            }
        }
    }

    // Fallback when appearance stream text differs from fieldValue: match exact offset first,
    // otherwise require whole-word boundaries so "Test" never matches inside "Test2" or "TestPC".
    val exactIndex = when {
        link.start in 0 until extractedText.length && extractedText.startsWith(targetText, link.start) -> link.start
        else -> findWholeWordIndex(extractedText, targetText)
    }
    if (exactIndex < 0) return emptyList()
    val end = (exactIndex + targetText.length).coerceAtMost(glyphRects.size)
    val rawRects = glyphRects.subList(exactIndex, end).filterNotNull()
    return groupRectsByLine(rawRects)
}

private fun findWholeWordIndex(text: String, target: String): Int {
    var searchFrom = 0
    while (searchFrom <= text.length - target.length) {
        val idx = text.indexOf(target, searchFrom)
        if (idx < 0) return -1
        val end = idx + target.length
        val leftOk = idx == 0 || !text[idx - 1].isLetterOrDigit()
        val rightOk = end == text.length || !text[end].isLetterOrDigit()
        if (leftOk && rightOk) return idx
        searchFrom = idx + 1
    }
    return -1
}

private fun groupRectsByLine(rects: List<PdfTextRect>): List<PdfTextRect> {
    if (rects.isEmpty()) return emptyList()
    val result = mutableListOf<PdfTextRect>()
    var cur = rects.first()
    for (i in 1 until rects.size) {
        val next = rects[i]
        val curCenterY = (cur.top + cur.bottom) / 2f
        val nextCenterY = (next.top + next.bottom) / 2f
        val curHeight = (cur.bottom - cur.top).coerceAtLeast(0.002f)
        if (abs(curCenterY - nextCenterY) <= curHeight * 0.65f) {
            cur = PdfTextRect(
                left = minOf(cur.left, next.left),
                top = minOf(cur.top, next.top),
                right = maxOf(cur.right, next.right),
                bottom = maxOf(cur.bottom, next.bottom)
            )
        } else {
            result.add(cur)
            cur = next
        }
    }
    result.add(cur)
    return result
}

private fun normalizeRect(area: PDRectangle, box: PDRectangle, rotation: Int): PdfTextRect {
    val x1 = (area.lowerLeftX - box.lowerLeftX) / box.width
    val x2 = (area.upperRightX - box.lowerLeftX) / box.width
    val y1 = 1f - (area.upperRightY - box.lowerLeftY) / box.height
    val y2 = 1f - (area.lowerLeftY - box.lowerLeftY) / box.height
    return when (rotation) {
        90 -> PdfTextRect(1f - y2, x1, 1f - y1, x2)
        180 -> PdfTextRect(1f - x2, 1f - y2, 1f - x1, 1f - y1)
        270 -> PdfTextRect(y1, 1f - x2, y2, 1f - x1)
        else -> PdfTextRect(x1, y1, x2, y2)
    }
}
