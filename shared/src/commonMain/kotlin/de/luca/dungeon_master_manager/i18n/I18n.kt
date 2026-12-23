package de.luca.dungeon_master_manager.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** To add a language, implement [Strings] and add it here. */
enum class AppLanguage(val code: String, val displayName: String, val strings: Strings) {
    ENGLISH("en", "English", EnglishStrings),
    GERMAN("de", "Deutsch", GermanStrings);

    companion object {
        fun fromCode(code: String?): AppLanguage? = entries.find { it.code == code }
    }
}

/**
 * The language of the app. Kept in Compose state, so the UI follows a change on its own.
 * Does not read the settings itself, because loading them may already need a text for an error message.
 */
object I18n {
    var language: AppLanguage by mutableStateOf(resolve(null))
        private set

    /** Uses the language with this code, or the one of the system if [code] is null or unknown. */
    fun use(code: String?) {
        language = resolve(code)
    }

    internal fun resolve(code: String?, system: Locale = Locale.getDefault()): AppLanguage =
        AppLanguage.fromCode(code) ?: AppLanguage.fromCode(system.language) ?: AppLanguage.ENGLISH
}

/**
 * The texts of the current language. Look them up when they are shown:
 * a text kept in a variable or in remember without I18n.language as key stays in the old language.
 */
val strings: Strings get() = I18n.language.strings

/** A shortcut as printed on the keyboard, for example "Strg+F". Settings always store "Ctrl+F". */
fun shortcutLabel(shortcut: String): String =
    shortcut.split("+").joinToString("+") { strings.shortcuts.keyName(it) }

fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(strings.locale, "%.1f KB", bytes / 1024.0)
    else -> String.format(strings.locale, "%.1f MB", bytes / (1024.0 * 1024.0))
}
