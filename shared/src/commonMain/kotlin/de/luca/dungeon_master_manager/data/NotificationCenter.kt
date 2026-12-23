package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.NoSuchFileException
import java.util.concurrent.atomic.AtomicLong

/** [displayMs] is how long a notification stays visible. Null means until the user closes it. */
enum class NotificationLevel(val displayMs: Long?) {
    /** Confirms something that has no other visible effect. */
    INFO(4_000),
    SUCCESS(4_000),
    /** Something was left out or happened without the user asking for it. Nothing is lost. */
    WARNING(8_000),
    /** Something the user wanted did not happen. */
    ERROR(null)
}

class NotificationAction(val label: String, val onClick: () -> Unit)

data class AppNotification(
    val id: Long,
    val level: NotificationLevel,
    val message: String,
    val key: String,
    val action: NotificationAction? = null
)

/**
 * All notifications of the app. Can be used from any thread and without access to the UI.
 * They are shown by NotificationHost in the window that was focused last.
 */
object NotificationCenter {
    const val MAX_VISIBLE = 4

    private val nextId = AtomicLong()

    private val _notifications = MutableStateFlow<List<AppNotification>>(emptyList())
    /** Oldest first. */
    val notifications: StateFlow<List<AppNotification>> = _notifications.asStateFlow()

    /** Replaces an earlier notification with the same [key], so repeated problems do not pile up. */
    fun show(level: NotificationLevel, message: String, key: String = message, action: NotificationAction? = null) {
        val notification = AppNotification(nextId.incrementAndGet(), level, message, key, action)
        _notifications.update { current ->
            var others = current.filterNot { it.key == key }
            if (others.size >= MAX_VISIBLE) {
                others = others - (others.firstOrNull { it.level != NotificationLevel.ERROR } ?: others.first())
            }
            others + notification
        }
    }

    fun info(message: String) = show(NotificationLevel.INFO, message)
    fun success(message: String) = show(NotificationLevel.SUCCESS, message)
    fun warning(message: String) = show(NotificationLevel.WARNING, message)
    fun error(message: String) = show(NotificationLevel.ERROR, message)

    /** Reports [cause] as "[problem]: reason". */
    fun error(problem: String, cause: Throwable) {
        cause.printStackTrace()
        error("$problem: ${cause.reason()}")
    }

    fun dismiss(id: Long) = _notifications.update { current -> current.filterNot { it.id == id } }

    /** For problems that were solved in the meantime. */
    fun dismissKey(key: String) = _notifications.update { current -> current.filterNot { it.key == key } }

    /** Runs [block]. If it fails, tells the user about [problem] and returns null. */
    inline fun <T : Any> reportingFailure(problem: String, block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        error(problem, e)
        null
    }

    /** Shows failed saves of all windows until they succeed. Runs until cancelled. */
    suspend fun followSaves() = coroutineScope {
        launch {
            DocumentSaver.failures.collect { failure ->
                show(
                    level = NotificationLevel.ERROR,
                    message = strings.errors.couldNotSave(File(failure.path).name, failure.message),
                    key = saveKey(failure.path),
                    action = NotificationAction(strings.common.retry) {
                        this@coroutineScope.launch { DocumentSaver.flush(failure.path) }
                    }
                )
            }
        }
        launch { DocumentSaver.saved.collect { dismissKey(saveKey(it)) } }
    }

    private fun saveKey(path: String) = "save:$path"
}

/** What went wrong. The message of file system errors is often only the path, which does not explain anything. */
fun Throwable.reason(): String = when (this) {
    is AccessDeniedException -> strings.errors.accessDenied
    is NoSuchFileException -> strings.errors.notFound
    is FileSystemException -> reason ?: toString()
    else -> message ?: toString()
}

/** "'a.md', 'b.md' and 3 more" */
fun quotedNames(names: List<String>, limit: Int = 3): String {
    val shown = names.take(limit).joinToString { "'$it'" }
    val hiddenCount = names.size - limit
    return if (hiddenCount > 0) "$shown ${strings.common.andMore(hiddenCount)}" else shown
}
