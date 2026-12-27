package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.PdfForm
import de.luca.dungeon_master_manager.data.PdfLayout
import de.luca.dungeon_master_manager.data.PdfPageEntityHit
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface PdfViewState {
    data object Loading : PdfViewState
    data class Failed(val message: String) : PdfViewState

    /** [revision] changes whenever the pages have to be drawn again. */
    data class Open(val layout: PdfLayout, val revision: Int) : PdfViewState
}

class RenderedPage(val bitmap: ImageBitmap, val widthPx: Int, val revision: Int)

/**
 * One open view of a PDF file. All functions are called from the UI thread, the work happens in the background.
 * Edits are handed to [DocumentSaver] right away, the document held here is only for display.
 */
class PdfSession(private val file: File) {
    // A PDFBox document must not be used by two threads at once
    private val lock = Mutex()
    private var form: PdfForm? = null
    private var isClosed = false
    private var revision = 0
    private val editsToShow = LinkedHashMap<String, String>()
    private val linksToShow = LinkedHashMap<String, List<PdfFieldEntityLink>>()
    private val staticHitsCache = object : LinkedHashMap<Triple<Int, Int, Int>, List<PdfPageEntityHit>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Triple<Int, Int, Int>, List<PdfPageEntityHit>>) = size > MAX_STATIC_CACHE_PAGES
    }

    private val renderedPages = object : LinkedHashMap<Int, RenderedPage>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, RenderedPage>) = size > MAX_KEPT_PAGES
    }

    var state by mutableStateOf<PdfViewState>(PdfViewState.Loading)
        private set

    /** Loads the file, and again whenever it changes on disk, for example in another PDF program. */
    suspend fun followFile() {
        var loadedVersion: Pair<Long, Long>? = null
        while (true) {
            val version = withContext(Dispatchers.IO) {
                if (file.isFile) file.lastModified() to file.length() else null
            }
            if (version == null) {
                state = PdfViewState.Failed(strings.pdf.fileNotFound(file.path))
            } else if (version != loadedVersion) {
                load()
            }
            loadedVersion = version
            delay(FILE_CHECK_INTERVAL_MS)
        }
    }

    private suspend fun load() {
        try {
            lock.withLock {
                val opened = DocumentSaver.openPdf(file.path)
                form?.close()
                form = opened
                show(opened)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Another program may still be writing the file, so keep showing the last good version
            if (state !is PdfViewState.Open) {
                state = PdfViewState.Failed(strings.pdf.notRead(e.message ?: e.toString()))
            }
        }
    }

    private suspend fun show(form: PdfForm) {
        val layout = withContext(Dispatchers.Default) { form.layout() }
        state = PdfViewState.Open(layout, ++revision)
    }

    /** Saves the new value and shows it on the page. */
    fun setValue(fieldName: String, value: String, scope: CoroutineScope) {
        DocumentSaver.schedulePdfFields(file.path, mapOf(fieldName to value))
        editsToShow[fieldName] = value
        flushDisplayEdits(scope)
    }

    /** Saves both the new field value and its entity links in one atomic PDF write. */
    fun setFieldWithLinks(fieldName: String, value: String, links: List<PdfFieldEntityLink>, scope: CoroutineScope) {
        DocumentSaver.schedulePdfFieldUpdate(file.path, mapOf(fieldName to value), mapOf(fieldName to links))
        editsToShow[fieldName] = value
        linksToShow[fieldName] = links
        flushDisplayEdits(scope)
    }

    /** Saves updated entity links without changing visible field text. */
    fun setLinksOnly(linksByField: Map<String, List<PdfFieldEntityLink>>, scope: CoroutineScope) {
        if (linksByField.isEmpty()) return
        DocumentSaver.schedulePdfFieldUpdate(file.path, emptyMap(), linksByField)
        linksToShow.putAll(linksByField)
        flushDisplayEdits(scope)
    }

    private fun flushDisplayEdits(scope: CoroutineScope) {
        scope.launch {
            lock.withLock {
                // While typing quickly, one pass shows several edits at once
                val edits = editsToShow.toMap()
                val linkEdits = linksToShow.toMap()
                editsToShow.clear()
                linksToShow.clear()
                val form = form
                if ((edits.isNotEmpty() || linkEdits.isNotEmpty()) && form != null) {
                    withContext(Dispatchers.Default) {
                        // If the PDF rejects a value, DocumentSaver reports it
                        if (edits.isNotEmpty()) runCatching { form.setValues(edits) }
                        if (linkEdits.isNotEmpty()) runCatching { form.setEntityLinks(linkEdits) }
                    }
                    show(form)
                }
            }
        }
    }

    /** Lazily detects known entity names in static text of [pageIndex], cached by page, revision, and name set. */
    suspend fun staticEntityHits(pageIndex: Int, entityNamesToId: Map<String, String>): List<PdfPageEntityHit> {
        if (entityNamesToId.isEmpty()) return emptyList()
        val key = Triple(pageIndex, revision, entityNamesToId.hashCode())
        lock.withLock {
            staticHitsCache[key]?.let { return it }
            val form = form ?: return emptyList()
            val hits = withContext(Dispatchers.Default) {
                runCatching { form.findStaticEntityHits(pageIndex, entityNamesToId) }.getOrDefault(emptyList())
            }
            staticHitsCache[key] = hits
            return hits
        }
    }

    fun lastRendered(pageIndex: Int): RenderedPage? = renderedPages[pageIndex]

    suspend fun render(pageIndex: Int, widthPx: Int, revision: Int): RenderedPage? {
        val bitmap = lock.withLock {
            val form = form ?: return null
            val page = (state as? PdfViewState.Open)?.layout?.pages?.getOrNull(pageIndex) ?: return null
            withContext(Dispatchers.Default) {
                runCatching { form.render(pageIndex, widthPx / page.widthPt).toComposeImageBitmap() }.getOrNull()
            }
        } ?: return null
        return RenderedPage(bitmap, widthPx, revision).also { renderedPages[pageIndex] = it }
    }

    fun close() {
        if (isClosed) return
        isClosed = true
        // Outlives the view, which may still be drawing a page
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                form?.close()
                form = null
            }
        }
    }

    private companion object {
        const val FILE_CHECK_INTERVAL_MS = 1000L
        const val MAX_KEPT_PAGES = 4
        const val MAX_STATIC_CACHE_PAGES = 16
    }
}
