package de.luca.dungeon_master_manager.data

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

object KeybindingAction {
    const val SEARCH_FILES = "search_files"
    const val TOGGLE_EXPLORER = "toggle_explorer"
    const val CLOSE_TAB = "close_tab"
    const val NEXT_TAB = "next_tab"
    const val PREV_TAB = "prev_tab"
    const val OPEN_SETTINGS = "open_settings"
    const val OPEN_ENTITIES = "open_entities"
    const val NEW_FILE = "new_file"
    const val SAVE_FILE = "save_file"
    const val FORMAT_BOLD = "format_bold"
    const val FORMAT_ITALIC = "format_italic"
    const val TOGGLE_FOG = "toggle_fog"
    const val FOG_REVEAL = "fog_reveal"
    const val FOG_HIDE = "fog_hide"
    const val FOG_SWITCH_SHAPE = "fog_switch_shape"
    const val FOG_UNDO = "fog_undo"
    const val FOG_REDO = "fog_redo"
    const val PLAYER_PREVIEW = "player_preview"
}

enum class KeybindingScope(val displayName: String, val description: String) {
    GLOBAL("Global", "Gilt anwendungsweit im Hauptfenster"),
    EDITOR("Editor", "Gilt beim Bearbeiten von Dokumenten"),
    EXPLORER("Explorer", "Gilt im Datei-Explorer"),
    MAP("Map", "Gilt in der Kartenansicht")
}

data class KeybindingDefinition(
    val id: String,
    val title: String,
    val description: String,
    val defaultShortcut: String,
    val scope: KeybindingScope = KeybindingScope.GLOBAL
)

object KeybindingRegistry {
    val ALL: List<KeybindingDefinition> = listOf(
        // Global
        KeybindingDefinition(
            id = KeybindingAction.SEARCH_FILES,
            title = "Open file search",
            description = "Opens the global file and quick search in the project",
            defaultShortcut = "Ctrl+F",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.TOGGLE_EXPLORER,
            title = "Toggle file explorer",
            description = "Shows or hides the file explorer sidebar",
            defaultShortcut = "Ctrl+B",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.CLOSE_TAB,
            title = "Close active tab",
            description = "Closes the current document or file tab",
            defaultShortcut = "Ctrl+W",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.NEXT_TAB,
            title = "Next tab",
            description = "Switches to the next open tab",
            defaultShortcut = "Ctrl+Tab",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.PREV_TAB,
            title = "Previous tab",
            description = "Switches to the previous open tab",
            defaultShortcut = "Ctrl+Shift+Tab",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.OPEN_SETTINGS,
            title = "Open settings",
            description = "Opens the application settings dialog",
            defaultShortcut = "Ctrl+,",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.OPEN_ENTITIES,
            title = "Manage entities",
            description = "Opens the entity management dialog",
            defaultShortcut = "Ctrl+E",
            scope = KeybindingScope.GLOBAL
        ),
        KeybindingDefinition(
            id = KeybindingAction.NEW_FILE,
            title = "New file",
            description = "Opens the dialog to create a new file",
            defaultShortcut = "Ctrl+N",
            scope = KeybindingScope.GLOBAL
        ),

        // Editor
        KeybindingDefinition(
            id = KeybindingAction.SAVE_FILE,
            title = "Save document",
            description = "Explicitly saves the active document immediately",
            defaultShortcut = "Ctrl+S",
            scope = KeybindingScope.EDITOR
        ),
        KeybindingDefinition(
            id = KeybindingAction.FORMAT_BOLD,
            title = "Format bold",
            description = "Applies or removes bold formatting on selection",
            defaultShortcut = "Ctrl+B",
            scope = KeybindingScope.EDITOR
        ),
        KeybindingDefinition(
            id = KeybindingAction.FORMAT_ITALIC,
            title = "Format italic",
            description = "Applies or removes italic formatting on selection",
            defaultShortcut = "Ctrl+I",
            scope = KeybindingScope.EDITOR
        ),

        // Map
        KeybindingDefinition(
            id = KeybindingAction.TOGGLE_FOG,
            title = "Toggle fog of war",
            description = "Turns the fog of the open map on or off",
            defaultShortcut = "Ctrl+Shift+F",
            scope = KeybindingScope.MAP
        ),
        KeybindingDefinition(
            id = KeybindingAction.FOG_REVEAL,
            title = "Reveal fog",
            description = "Picks up or puts away the tool that reveals the map",
            defaultShortcut = "Ctrl+R",
            scope = KeybindingScope.MAP
        ),
        KeybindingDefinition(
            id = KeybindingAction.FOG_HIDE,
            title = "Hide under fog",
            description = "Picks up or puts away the tool that covers the map",
            defaultShortcut = "Ctrl+H",
            scope = KeybindingScope.MAP
        ),
        KeybindingDefinition(
            id = KeybindingAction.FOG_SWITCH_SHAPE,
            title = "Switch brush and rectangle",
            description = "Changes the shape of the active fog tool",
            defaultShortcut = "Ctrl+Shift+R",
            scope = KeybindingScope.MAP
        ),
        KeybindingDefinition(
            id = KeybindingAction.FOG_UNDO,
            title = "Undo fog change",
            description = "Takes back the last change to the fog",
            defaultShortcut = "Ctrl+Z",
            scope = KeybindingScope.MAP
        ),
        KeybindingDefinition(
            id = KeybindingAction.FOG_REDO,
            title = "Redo fog change",
            description = "Restores the last fog change that was undone",
            defaultShortcut = "Ctrl+Y",
            scope = KeybindingScope.MAP
        ),
        KeybindingDefinition(
            id = KeybindingAction.PLAYER_PREVIEW,
            title = "Preview as player",
            description = "Shows the map as players see it, or returns to the DM view",
            defaultShortcut = "Ctrl+P",
            scope = KeybindingScope.MAP
        ),
    )

    fun defaultShortcuts(): Map<String, String> =
        ALL.associate { it.id to it.defaultShortcut }

    private val KEY_MAP: Map<Key, String> = mapOf(
        Key.A to "A", Key.B to "B", Key.C to "C", Key.D to "D", Key.E to "E",
        Key.F to "F", Key.G to "G", Key.H to "H", Key.I to "I", Key.J to "J",
        Key.K to "K", Key.L to "L", Key.M to "M", Key.N to "N", Key.O to "O",
        Key.P to "P", Key.Q to "Q", Key.R to "R", Key.S to "S", Key.T to "T",
        Key.U to "U", Key.V to "V", Key.W to "W", Key.X to "X", Key.Y to "Y",
        Key.Z to "Z",
        Key.Zero to "0", Key.One to "1", Key.Two to "2", Key.Three to "3",
        Key.Four to "4", Key.Five to "5", Key.Six to "6", Key.Seven to "7",
        Key.Eight to "8", Key.Nine to "9",
        Key.F1 to "F1", Key.F2 to "F2", Key.F3 to "F3", Key.F4 to "F4",
        Key.F5 to "F5", Key.F6 to "F6", Key.F7 to "F7", Key.F8 to "F8",
        Key.F9 to "F9", Key.F10 to "F10", Key.F11 to "F11", Key.F12 to "F12",
        Key.Spacebar to "Space", Key.Enter to "Enter", Key.Tab to "Tab",
        Key.Escape to "Esc", Key.Slash to "/", Key.Backslash to "\\",
        Key.Comma to ",", Key.Period to ".", Key.Minus to "-", Key.Equals to "=",
        Key.Semicolon to ";"
    )

    private val NAME_TO_KEY: Map<String, Key> =
        KEY_MAP.entries.associate { (k, v) -> v.uppercase() to k }

    val MODIFIER_KEYS: Set<Key> = setOf(
        Key.CtrlLeft, Key.CtrlRight,
        Key.AltLeft, Key.AltRight,
        Key.ShiftLeft, Key.ShiftRight,
        Key.MetaLeft, Key.MetaRight
    )

    fun keyToName(key: Key): String? = KEY_MAP[key]

    fun nameToKey(name: String): Key? = NAME_TO_KEY[name.uppercase()]

    fun parseShortcutTokens(shortcut: String): List<String> {
        if (shortcut.isBlank()) return emptyList()
        return shortcut.split("+")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun normalizeShortcut(shortcut: String): String {
        val tokens = parseShortcutTokens(shortcut)
        if (tokens.isEmpty()) return ""

        val wantsCtrl = tokens.any { it.equals("Ctrl", true) || it.equals("Cmd", true) || it.equals("Meta", true) || it.equals("Strg", true) }
        val wantsAlt = tokens.any { it.equals("Alt", true) }
        val wantsShift = tokens.any { it.equals("Shift", true) }

        val keyToken = tokens.lastOrNull { token ->
            !token.equals("Ctrl", true) &&
            !token.equals("Cmd", true) &&
            !token.equals("Meta", true) &&
            !token.equals("Strg", true) &&
            !token.equals("Alt", true) &&
            !token.equals("Shift", true)
        } ?: return ""

        val parts = mutableListOf<String>()
        if (wantsCtrl) parts.add("Ctrl")
        if (wantsAlt) parts.add("Alt")
        if (wantsShift) parts.add("Shift")
        parts.add(keyToken.uppercase())
        return parts.joinToString("+")
    }

    fun findConflict(
        actionId: String,
        newShortcut: String,
        currentShortcuts: Map<String, String>
    ): KeybindingDefinition? {
        val targetDef = ALL.find { it.id == actionId } ?: return null
        val normNew = normalizeShortcut(newShortcut)
        if (normNew.isEmpty()) return null

        return ALL.firstOrNull { other ->
            other.id != actionId &&
            other.scope == targetDef.scope &&
            normalizeShortcut(currentShortcuts[other.id] ?: other.defaultShortcut) == normNew
        }
    }

    /**
     * Converts a KeyEvent to a shortcut string (e.g. "Ctrl+F", "Ctrl+Shift+P").
     * Returns null if only a modifier is pressed or key is unsupported.
     */
    fun keyEventToShortcut(event: KeyEvent): String? {
        if (event.type != KeyEventType.KeyDown) return null
        if (event.key in MODIFIER_KEYS) return null

        val keyName = keyToName(event.key) ?: return null

        val parts = mutableListOf<String>()
        if (event.isCtrlPressed || event.isMetaPressed) parts.add("Ctrl")
        if (event.isAltPressed) parts.add("Alt")
        if (event.isShiftPressed) parts.add("Shift")

        // Disallow bare single-character letters/keys without modifier, unless it's a function key
        if (parts.isEmpty() && !keyName.startsWith("F")) {
            return null
        }

        parts.add(keyName)
        return parts.joinToString("+")
    }

    fun matchesShortcut(event: KeyEvent, shortcut: String): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val tokens = parseShortcutTokens(shortcut)
        if (tokens.isEmpty()) return false

        val wantsCtrl = tokens.any { it.equals("Ctrl", true) || it.equals("Cmd", true) || it.equals("Meta", true) || it.equals("Strg", true) }
        val wantsAlt = tokens.any { it.equals("Alt", true) }
        val wantsShift = tokens.any { it.equals("Shift", true) }

        val hasCtrl = event.isCtrlPressed || event.isMetaPressed
        val hasAlt = event.isAltPressed
        val hasShift = event.isShiftPressed

        if (wantsCtrl != hasCtrl || wantsAlt != hasAlt || wantsShift != hasShift) return false

        val keyToken = tokens.lastOrNull { token ->
            !token.equals("Ctrl", true) &&
            !token.equals("Cmd", true) &&
            !token.equals("Meta", true) &&
            !token.equals("Strg", true) &&
            !token.equals("Alt", true) &&
            !token.equals("Shift", true)
        } ?: return false

        val expectedKey = nameToKey(keyToken) ?: return false
        return event.key == expectedKey
    }

    fun getAwtKeyCode(token: String): Int? {
        val upper = token.uppercase()
        if (upper.length == 1 && upper[0] in 'A'..'Z') {
            return java.awt.event.KeyEvent.VK_A + (upper[0] - 'A')
        }
        if (upper.length == 1 && upper[0] in '0'..'9') {
            return java.awt.event.KeyEvent.VK_0 + (upper[0] - '0')
        }
        return when (upper) {
            "F1" -> java.awt.event.KeyEvent.VK_F1
            "F2" -> java.awt.event.KeyEvent.VK_F2
            "F3" -> java.awt.event.KeyEvent.VK_F3
            "F4" -> java.awt.event.KeyEvent.VK_F4
            "F5" -> java.awt.event.KeyEvent.VK_F5
            "F6" -> java.awt.event.KeyEvent.VK_F6
            "F7" -> java.awt.event.KeyEvent.VK_F7
            "F8" -> java.awt.event.KeyEvent.VK_F8
            "F9" -> java.awt.event.KeyEvent.VK_F9
            "F10" -> java.awt.event.KeyEvent.VK_F10
            "F11" -> java.awt.event.KeyEvent.VK_F11
            "F12" -> java.awt.event.KeyEvent.VK_F12
            "SPACE" -> java.awt.event.KeyEvent.VK_SPACE
            "ENTER" -> java.awt.event.KeyEvent.VK_ENTER
            "TAB" -> java.awt.event.KeyEvent.VK_TAB
            "ESC", "ESCAPE" -> java.awt.event.KeyEvent.VK_ESCAPE
            "," -> java.awt.event.KeyEvent.VK_COMMA
            "." -> java.awt.event.KeyEvent.VK_PERIOD
            "-" -> java.awt.event.KeyEvent.VK_MINUS
            "=" -> java.awt.event.KeyEvent.VK_EQUALS
            ";" -> java.awt.event.KeyEvent.VK_SEMICOLON
            "/" -> java.awt.event.KeyEvent.VK_SLASH
            "\\" -> java.awt.event.KeyEvent.VK_BACK_SLASH
            else -> null
        }
    }

    fun matchesAwtEvent(event: java.awt.event.KeyEvent, shortcut: String): Boolean {
        if (event.id != java.awt.event.KeyEvent.KEY_PRESSED) return false
        val tokens = parseShortcutTokens(shortcut)
        if (tokens.isEmpty()) return false

        val wantsCtrl = tokens.any { it.equals("Ctrl", true) || it.equals("Cmd", true) || it.equals("Meta", true) || it.equals("Strg", true) }
        val wantsAlt = tokens.any { it.equals("Alt", true) }
        val wantsShift = tokens.any { it.equals("Shift", true) }

        val hasCtrl = event.isControlDown || event.isMetaDown
        val hasAlt = event.isAltDown
        val hasShift = event.isShiftDown

        if (wantsCtrl != hasCtrl || wantsAlt != hasAlt || wantsShift != hasShift) return false

        val keyToken = tokens.lastOrNull { token ->
            !token.equals("Ctrl", true) &&
            !token.equals("Cmd", true) &&
            !token.equals("Meta", true) &&
            !token.equals("Strg", true) &&
            !token.equals("Alt", true) &&
            !token.equals("Shift", true)
        } ?: return false

        val expectedCode = getAwtKeyCode(keyToken) ?: return false
        return event.keyCode == expectedCode
    }

    fun awtEventToShortcut(event: java.awt.event.KeyEvent): String? {
        if (event.id != java.awt.event.KeyEvent.KEY_PRESSED) return null
        if (event.keyCode in setOf(
            java.awt.event.KeyEvent.VK_CONTROL,
            java.awt.event.KeyEvent.VK_ALT,
            java.awt.event.KeyEvent.VK_SHIFT,
            java.awt.event.KeyEvent.VK_META
        )) return null

        val parts = mutableListOf<String>()
        if (event.isControlDown || event.isMetaDown) parts.add("Ctrl")
        if (event.isAltDown) parts.add("Alt")
        if (event.isShiftDown) parts.add("Shift")

        val keyName = when {
            event.keyCode in java.awt.event.KeyEvent.VK_A..java.awt.event.KeyEvent.VK_Z ->
                ('A' + (event.keyCode - java.awt.event.KeyEvent.VK_A)).toString()
            event.keyCode in java.awt.event.KeyEvent.VK_0..java.awt.event.KeyEvent.VK_9 ->
                ('0' + (event.keyCode - java.awt.event.KeyEvent.VK_0)).toString()
            event.keyCode in java.awt.event.KeyEvent.VK_F1..java.awt.event.KeyEvent.VK_F12 ->
                "F${event.keyCode - java.awt.event.KeyEvent.VK_F1 + 1}"
            event.keyCode == java.awt.event.KeyEvent.VK_SPACE -> "Space"
            event.keyCode == java.awt.event.KeyEvent.VK_ENTER -> "Enter"
            event.keyCode == java.awt.event.KeyEvent.VK_TAB -> "Tab"
            event.keyCode == java.awt.event.KeyEvent.VK_COMMA -> ","
            event.keyCode == java.awt.event.KeyEvent.VK_PERIOD -> "."
            event.keyCode == java.awt.event.KeyEvent.VK_MINUS -> "-"
            event.keyCode == java.awt.event.KeyEvent.VK_EQUALS -> "="
            event.keyCode == java.awt.event.KeyEvent.VK_SEMICOLON -> ";"
            event.keyCode == java.awt.event.KeyEvent.VK_SLASH -> "/"
            event.keyCode == java.awt.event.KeyEvent.VK_BACK_SLASH -> "\\"
            else -> null
        } ?: return null

        if (parts.isEmpty() && !keyName.startsWith("F")) return null
        parts.add(keyName)
        return parts.joinToString("+")
    }
}
