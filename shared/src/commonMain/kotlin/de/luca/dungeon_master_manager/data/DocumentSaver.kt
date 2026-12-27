package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class SaveFailure(val path: String, val message: String)

/**
 * Single owner of all autosaves, shared by every editor window.
 *
 * Each file has at most one pending edit. Writes run one at a time and always write the newest edit,
 * and moving or deleting files goes through the same lock, so a late autosave can neither
 * overwrite newer text nor bring back a file that is gone.
 */
object DocumentSaver {
    private const val AUTOSAVE_DELAY_MS = 500L

    private sealed interface Change {
        /** Adds this change to one of the same file that is still waiting to be saved. */
        fun after(earlier: Change?): Change = this
        fun writeTo(file: File)
    }

    private class TextChange(val content: String) : Change {
        override fun writeTo(file: File) = file.writeTextAtomically(content)
    }

    /** Only the edited fields, so that changes made by another program meanwhile are kept. */
    private class PdfFieldsChange(
        val values: Map<String, String>,
        val links: Map<String, List<PdfFieldEntityLink>> = emptyMap()
    ) : Change {
        override fun after(earlier: Change?): Change {
            val prev = earlier as? PdfFieldsChange
            return PdfFieldsChange(
                values = prev?.values.orEmpty() + values,
                links = prev?.links.orEmpty() + links
            )
        }
        override fun writeTo(file: File) {
            // A missing old version is no reason to lose the new values
            runCatching { PdfHistory.keepBeforeFirstEditOfDay(file) }
            PdfForm.update(file, values, links)
        }
    }

    private class PendingEdit(val change: Change) {
        var autosave: Job? = null
    }

    // Independent of any window, so closing an editor does not cancel its last save
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Held during disk access. Only taken on Dispatchers.IO, so flushOnExit can block safely.
    private val diskLock = Mutex()

    // Guarded by itself
    private val pending = HashMap<String, PendingEdit>()

    private val _saved = MutableSharedFlow<String>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    /** Paths that were just written. */
    val saved: SharedFlow<String> = _saved.asSharedFlow()

    private val _failures = MutableSharedFlow<SaveFailure>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val failures: SharedFlow<SaveFailure> = _failures.asSharedFlow()

    /** Remembers [content] as the newest text of [path] and saves it after a short pause in typing. */
    fun schedule(path: String, content: String) = schedule(path, TextChange(content))

    /** Like [schedule], for form fields of a PDF given as field name to value. */
    fun schedulePdfFields(path: String, values: Map<String, String>) = schedule(path, PdfFieldsChange(values))

    /** Like [schedulePdfFields], also saving entity link metadata in the same atomic PDF write. */
    fun schedulePdfFieldUpdate(
        path: String,
        values: Map<String, String>,
        links: Map<String, List<PdfFieldEntityLink>>
    ) = schedule(path, PdfFieldsChange(values, links))

    private fun schedule(path: String, change: Change) {
        val key = keyOf(path)
        synchronized(pending) {
            val earlier = pending[key]
            val edit = PendingEdit(change.after(earlier?.change))
            pending[key] = edit
            earlier?.autosave?.cancel()
            edit.autosave = scope.launch {
                delay(AUTOSAVE_DELAY_MS)
                diskLock.withLock { writePending(key) }
            }
        }
    }

    /** Current text of [path], including an edit that has not reached the disk yet. */
    suspend fun read(path: String): String = withContext(Dispatchers.IO) {
        val unsaved = synchronized(pending) { pending[keyOf(path)]?.change as? TextChange }
        unsaved?.content ?: File(path).readText()
    }

    /** Opens the PDF at [path], including field edits that have not reached the disk yet. */
    suspend fun openPdf(path: String): PdfForm = withContext(Dispatchers.IO) {
        diskLock.withLock {
            val unsaved = synchronized(pending) { pending[keyOf(path)]?.change as? PdfFieldsChange }
            PdfForm.open(File(path)).also { form ->
                // An edit that no longer fits the file is reported when saving, it must not prevent viewing
                unsaved?.let {
                    if (it.values.isNotEmpty()) runCatching { form.setValues(it.values) }
                    if (it.links.isNotEmpty()) runCatching { form.setEntityLinks(it.links) }
                }
            }
        }
    }

    /** Saves a pending edit of [path] now. Returns false if it could not be written. */
    suspend fun flush(path: String): Boolean = withContext(Dispatchers.IO) {
        diskLock.withLock { writePending(keyOf(path)) == null }
    }

    /** Saves all pending edits now. Returns those that could not be written. */
    suspend fun flushAll(): List<SaveFailure> = withContext(Dispatchers.IO) {
        diskLock.withLock { pendingKeys().mapNotNull { writePending(it) } }
    }

    /**
     * Runs [change], which deletes or replaces [path] (a file or folder) on disk,
     * then drops pending edits of the old content.
     */
    suspend fun <T> replaceOnDisk(path: String, change: suspend () -> T): T = withContext(Dispatchers.IO) {
        diskLock.withLock {
            change().also {
                dropPending(path)
                if (!File(path).exists()) {
                    PdfHistory.onDeleted(File(path))
                    PdfPins.onDeleted(File(path))
                }
            }
        }
    }

    /**
     * Saves pending edits of [path], then runs [block] while nothing else can write the file.
     * For replacing a file with a different version of it.
     */
    suspend fun <T> withSavedFile(path: String, block: (File) -> T): T = withContext(Dispatchers.IO) {
        diskLock.withLock {
            writePending(keyOf(path))?.let { throw IOException(strings.errors.lastChangesNotSaved(it.message)) }
            block(File(path))
        }
    }

    /** Current field values of the PDF at [path], including edits that have not reached the disk yet. */
    suspend fun readPdfValues(path: String): Map<String, String> = openPdf(path).use { form ->
        withContext(Dispatchers.Default) { form.currentValues() }
    }

    /** Saves pending edits below [from], runs [move], and lets later edits follow the file to [to]. */
    suspend fun <T> relocate(from: String, to: String, move: suspend () -> T): T = withContext(Dispatchers.IO) {
        diskLock.withLock {
            val failures = pendingKeys().filter { isSameOrInside(it, from) }.mapNotNull { writePending(it) }
            if (failures.isNotEmpty()) throw IOException(strings.errors.unsavedChangesNotWritten)
            move().also {
                PdfHistory.onMoved(File(from), File(to))
                PdfPins.onMoved(File(from), File(to))
                dropPending(to)
                retarget(from, to)
            }
        }
    }

    /** Re-addresses pending edits after a file moved from [from] to [to]. */
    fun retarget(from: String, to: String) {
        val edits = synchronized(pending) {
            pendingKeys().filter { isSameOrInside(it, from) }.map { key ->
                val edit = pending.remove(key)!!
                edit.autosave?.cancel()
                keyOf(to) + key.removePrefix(keyOf(from)) to edit.change
            }
        }
        edits.forEach { (path, change) -> schedule(path, change) }
    }

    /** Writes pending edits when the JVM shuts down, however the app was closed. Call once at startup. */
    fun flushOnExit() {
        Runtime.getRuntime().addShutdownHook(Thread { runBlocking { flushAll() } })
    }

    fun isSameOrInside(path: String, root: String): Boolean {
        val key = keyOf(path)
        val rootKey = keyOf(root)
        return key == rootKey || key.startsWith(rootKey + File.separator)
    }

    private fun keyOf(path: String): String = File(path).absoluteFile.normalize().path

    private fun pendingKeys(): List<String> = synchronized(pending) { pending.keys.toList() }

    private fun dropPending(path: String) = synchronized(pending) {
        pendingKeys().filter { isSameOrInside(it, path) }.forEach { pending.remove(it)?.autosave?.cancel() }
    }

    /** Requires [diskLock]. Returns null on success. A failed edit stays pending so the next save or exit retries it. */
    private fun writePending(key: String): SaveFailure? {
        val edit = synchronized(pending) { pending[key] } ?: return null
        try {
            edit.change.writeTo(File(key))
        } catch (e: Exception) {
            System.err.println("Failed to save $key: $e")
            return SaveFailure(key, e.reason()).also { _failures.tryEmit(it) }
        }
        synchronized(pending) {
            if (pending[key] === edit) pending.remove(key)
        }
        _saved.tryEmit(key)
        return null
    }
}
