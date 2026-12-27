package de.luca.dungeon_master_manager.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Text on a page of a PDF. [fieldName] is set if it was entered into a form field. */
data class PdfPassage(val pageIndex: Int, val fieldName: String?, val text: String)

/** A place in a PDF to open it at. */
data class PdfTarget(
    val path: String,
    val pageIndex: Int,
    val fieldName: String?,
    val pinId: String? = null,
    val y: Float? = null
)

data class PdfTextMatch(val pageIndex: Int, val fieldName: String?, val snippet: String, val matchedIndices: List<Int>)

/** Texts of the PDFs that were searched so far. Reading a rulebook takes seconds, so that happens in the background. */
object PdfTextIndex {
    const val MIN_QUERY_LENGTH = 3
    private const val SNIPPET_CONTEXT = 40

    private class Entry(val version: Pair<Long, Long>, val passages: List<PdfPassage>)

    private val entries = ConcurrentHashMap<String, Entry>()
    private val waiting = ConcurrentHashMap.newKeySet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _revision = MutableStateFlow(0)
    /** Changes whenever another PDF can be searched. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    /** Matches in [file] as far as it has been read, in page order. */
    fun find(file: File, query: String, limit: Int): List<PdfTextMatch> {
        prepare(file)
        val entry = entries[file.path]
        val words = query.trim().replace(WHITESPACE, " ")
        if (words.length < MIN_QUERY_LENGTH || entry == null) return emptyList()
        return entry.passages.asSequence().mapNotNull { matchIn(it, words) }.take(limit).toList()
    }

    /** Reads [file] in the background unless its current version is known already. */
    fun prepare(file: File) {
        if (entries[file.path]?.version == versionOf(file) || !waiting.add(file.path)) return
        scope.launch {
            val version = versionOf(file)
            // Protected or damaged files have no searchable text. Remembering that avoids reading them on every search.
            val passages = runCatching { PdfForm.open(file).use { it.passages() } }.getOrDefault(emptyList())
            entries[file.path] = Entry(version, passages.map { it.copy(text = it.text.replace(WHITESPACE, " ").trim()) })
            waiting.remove(file.path)
            _revision.update { it + 1 }
        }
    }

    private fun matchIn(passage: PdfPassage, query: String): PdfTextMatch? {
        val position = passage.text.indexOf(query, ignoreCase = true)
        if (position < 0) return null
        val start = (position - SNIPPET_CONTEXT).coerceAtLeast(0)
        val end = (position + query.length + SNIPPET_CONTEXT).coerceAtMost(passage.text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < passage.text.length) "…" else ""
        val firstMatched = prefix.length + position - start
        return PdfTextMatch(
            pageIndex = passage.pageIndex,
            fieldName = passage.fieldName,
            snippet = prefix + passage.text.substring(start, end) + suffix,
            matchedIndices = (firstMatched until firstMatched + query.length).toList()
        )
    }

    private fun versionOf(file: File) = file.lastModified() to file.length()

    private val WHITESPACE = Regex("""\s+""")
}
