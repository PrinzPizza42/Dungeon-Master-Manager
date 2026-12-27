package de.luca.dungeon_master_manager.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val PDF_ENTITY_LINKS_KEY = "DMMEntityLinks"

@Serializable
data class PdfFieldEntityLink(
    val start: Int,
    val end: Int,
    val entityId: String,
    val label: String
)

@Serializable
data class PdfEntityLinkMetadata(
    val version: Int = 1,
    val fields: Map<String, List<PdfFieldEntityLink>> = emptyMap()
)

private val pdfLinksJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val MARKDOWN_MENTION_IN_PDF_REGEX = Regex("""@\[([^\]]+)]""")

fun decodePdfEntityLinkMetadata(raw: String?): PdfEntityLinkMetadata {
    if (raw.isNullOrBlank()) return PdfEntityLinkMetadata()
    return runCatching { pdfLinksJson.decodeFromString<PdfEntityLinkMetadata>(raw) }
        .getOrElse { PdfEntityLinkMetadata() }
}

fun encodePdfEntityLinkMetadata(metadata: PdfEntityLinkMetadata): String =
    pdfLinksJson.encodeToString(PdfEntityLinkMetadata.serializer(), metadata)

/**
 * Adjusts existing link spans after an edit from [oldText] to [newText].
 * Spans strictly before the edit stay untouched, spans strictly after shift by the length delta,
 * and spans whose characters were modified are dropped.
 */
fun adjustPdfLinksOnEdit(
    oldText: String,
    newText: String,
    links: List<PdfFieldEntityLink>
): List<PdfFieldEntityLink> {
    if (links.isEmpty() || oldText == newText) return links.filter { it.start >= 0 && it.end > it.start && it.end <= newText.length }

    val maxPrefix = minOf(oldText.length, newText.length)
    var prefix = 0
    while (prefix < maxPrefix && oldText[prefix] == newText[prefix]) {
        prefix++
    }

    val maxSuffix = minOf(oldText.length - prefix, newText.length - prefix)
    var suffix = 0
    while (suffix < maxSuffix && oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]) {
        suffix++
    }

    val oldEditEnd = oldText.length - suffix
    val delta = newText.length - oldText.length

    return links.mapNotNull { link ->
        when {
            link.start < 0 || link.end <= link.start -> null
            // Edit happened strictly after this link (or insertion right at end doesn't corrupt it)
            link.end <= prefix -> link.takeIf { it.end <= newText.length }
            // Edit happened strictly before this link (or insertion right at start shifts it)
            link.start >= oldEditEnd -> {
                val newStart = link.start + delta
                val newEnd = link.end + delta
                if (newStart >= 0 && newEnd > newStart && newEnd <= newText.length) {
                    link.copy(start = newStart, end = newEnd)
                } else null
            }
            // Edit touched the interior of this link
            else -> null
        }
    }.sortedBy { it.start }
}

/**
 * Reconciles stored links against the current [fieldValue].
 * If offsets no longer match [link.label] (or the current entity name), searches for the nearest
 * non-overlapping occurrence of the label/name and drops links that can no longer be found.
 */
fun reconcilePdfFieldLinks(
    fieldValue: String,
    stored: List<PdfFieldEntityLink>,
    entityNamesById: Map<String, String> = emptyMap()
): List<PdfFieldEntityLink> {
    if (stored.isEmpty() || fieldValue.isEmpty()) return emptyList()

    val used = BooleanArray(fieldValue.length)
    fun isFree(start: Int, end: Int): Boolean {
        if (start < 0 || end <= start || end > fieldValue.length) return false
        for (i in start until end) if (used[i]) return false
        return true
    }
    fun claim(start: Int, end: Int) {
        for (i in start until end) used[i] = true
    }

    val result = mutableListOf<PdfFieldEntityLink>()
    val pending = mutableListOf<PdfFieldEntityLink>()

    // Pass 1: keep links that still match at their exact offsets
    for (link in stored.sortedBy { it.start }) {
        val candidates = listOfNotNull(
            link.label.takeIf { it.isNotEmpty() },
            entityNamesById[link.entityId]?.takeIf { it.isNotEmpty() }
        ).distinct()

        val exactMatch = candidates.firstOrNull { candidate ->
            link.start >= 0 &&
                link.end == link.start + candidate.length &&
                link.end <= fieldValue.length &&
                fieldValue.substring(link.start, link.end) == candidate &&
                isFree(link.start, link.end)
        }
        if (exactMatch != null) {
            claim(link.start, link.end)
            result.add(link.copy(label = exactMatch))
        } else {
            pending.add(link)
        }
    }

    // Pass 2: re-anchor shifted links to the nearest non-overlapping match
    for (link in pending) {
        val candidates = listOfNotNull(
            link.label.takeIf { it.isNotEmpty() },
            entityNamesById[link.entityId]?.takeIf { it.isNotEmpty() }
        ).distinct()

        var bestStart = -1
        var bestText = ""
        var bestDist = Int.MAX_VALUE
        for (candidate in candidates) {
            var searchFrom = 0
            while (searchFrom <= fieldValue.length - candidate.length) {
                val idx = fieldValue.indexOf(candidate, searchFrom)
                if (idx < 0) break
                val end = idx + candidate.length
                if (isFree(idx, end)) {
                    val dist = kotlin.math.abs(idx - link.start)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestStart = idx
                        bestText = candidate
                    }
                }
                searchFrom = idx + 1
            }
        }
        if (bestStart >= 0) {
            val end = bestStart + bestText.length
            claim(bestStart, end)
            result.add(link.copy(start = bestStart, end = end, label = bestText))
        }
    }

    return result.sortedBy { it.start }
}

/**
 * Converts Markdown `@[entityId]` mentions in pasted text into clean entity names
 * plus corresponding [PdfFieldEntityLink] spans. Unknown IDs are left unchanged.
 */
fun convertMarkdownMentionsForPdf(
    text: String,
    entitiesById: Map<String, String>
): Pair<String, List<PdfFieldEntityLink>> {
    if (!text.contains("@[")) return text to emptyList()
    val builder = StringBuilder()
    val links = mutableListOf<PdfFieldEntityLink>()
    var cursor = 0

    for (match in MARKDOWN_MENTION_IN_PDF_REGEX.findAll(text)) {
        builder.append(text, cursor, match.range.first)
        val id = match.groupValues[1]
        val name = entitiesById[id]
        if (name != null) {
            val start = builder.length
            builder.append(name)
            val end = builder.length
            if (end > start) {
                links.add(PdfFieldEntityLink(start = start, end = end, entityId = id, label = name))
            }
        } else {
            builder.append(match.value)
        }
        cursor = match.range.last + 1
    }
    builder.append(text, cursor, text.length)
    return builder.toString() to links
}

/**
 * Replaces the `@query` immediately before [cursor] in [text] with [entityName],
 * shifts [existingLinks], and inserts a sorted non-overlapping [PdfFieldEntityLink].
 */
fun applyEntityLinkInsert(
    text: String,
    cursor: Int,
    query: String,
    entityId: String,
    entityName: String,
    existingLinks: List<PdfFieldEntityLink>
): Triple<String, Int, List<PdfFieldEntityLink>> {
    val safeCursor = cursor.coerceIn(0, text.length)
    val token = "@$query"
    val replaceStart = (safeCursor - token.length).coerceAtLeast(0)
    val actualStart = if (text.substring(replaceStart, safeCursor) == token) {
        replaceStart
    } else {
        text.lastIndexOf('@', (safeCursor - 1).coerceAtLeast(0)).takeIf { it >= 0 } ?: safeCursor
    }

    val newText = text.substring(0, actualStart) + entityName + text.substring(safeCursor)
    val newCursor = actualStart + entityName.length
    val adjusted = adjustPdfLinksOnEdit(text, newText, existingLinks)
        .filter { it.end <= actualStart || it.start >= newCursor }

    val newLink = PdfFieldEntityLink(
        start = actualStart,
        end = newCursor,
        entityId = entityId,
        label = entityName
    )
    val merged = (adjusted + newLink)
        .filter { it.start >= 0 && it.end > it.start && it.end <= newText.length }
        .sortedBy { it.start }
    return Triple(newText, newCursor, merged)
}
