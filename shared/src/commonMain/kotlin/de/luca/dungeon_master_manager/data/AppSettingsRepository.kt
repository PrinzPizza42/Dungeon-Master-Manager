package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object AppSettingsRepository {
    private val mutex = Mutex()
    private val settingsFile = AppSettingsFile(File(ProjectRepository.baseDir, "settings.json"))

    private val _settings = MutableStateFlow(settingsFile.read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    const val DEFAULT_EXPLORER_SIDEBAR_WIDTH = 260
    const val MIN_EXPLORER_SIDEBAR_WIDTH = 180
    const val MAX_EXPLORER_SIDEBAR_WIDTH = 650

    const val DEFAULT_EDITOR_FONT_SIZE = 16
    const val MIN_EDITOR_FONT_SIZE = 10
    const val MAX_EDITOR_FONT_SIZE = 32

    const val ENTITY_VIEW_MODE_GRID = "GRID"
    const val ENTITY_VIEW_MODE_LIST = "LIST"

    const val COMPENDIUM_VIEW_SPLIT = "SPLIT"
    const val COMPENDIUM_VIEW_LIST = "LIST"
    const val COMPENDIUM_VIEW_GRID = "GRID"

    /** [code] is the code of an AppLanguage, or null to follow the system. */
    suspend fun setLanguage(code: String?) {
        I18n.use(code)
        updateSettings { it.copy(language = code) }
    }

    suspend fun setBatterySaverMode(enabled: Boolean) {
        updateSettings { it.copy(isBatterySaverMode = enabled) }
    }

    suspend fun setSmoothScrollingEnabled(enabled: Boolean) {
        updateSettings { it.copy(isSmoothScrollingEnabled = enabled) }
    }

    suspend fun setEditorFontSize(fontSize: Int) {
        val clamped = fontSize.coerceIn(MIN_EDITOR_FONT_SIZE, MAX_EDITOR_FONT_SIZE)
        updateSettings { it.copy(editorFontSize = clamped) }
    }

    suspend fun setEntityViewMode(mode: String) {
        val validMode = if (mode == ENTITY_VIEW_MODE_LIST) ENTITY_VIEW_MODE_LIST else ENTITY_VIEW_MODE_GRID
        updateSettings { it.copy(entityViewMode = validMode) }
    }

    suspend fun setSpellViewMode(mode: String) {
        val valid = when (mode) {
            COMPENDIUM_VIEW_LIST, COMPENDIUM_VIEW_GRID, COMPENDIUM_VIEW_SPLIT -> mode
            else -> COMPENDIUM_VIEW_SPLIT
        }
        updateSettings { it.copy(spellViewMode = valid) }
    }

    suspend fun setItemViewMode(mode: String) {
        val valid = when (mode) {
            COMPENDIUM_VIEW_LIST, COMPENDIUM_VIEW_GRID, COMPENDIUM_VIEW_SPLIT -> mode
            else -> COMPENDIUM_VIEW_SPLIT
        }
        updateSettings { it.copy(itemViewMode = valid) }
    }

    suspend fun setEditorTimelineVisible(visible: Boolean) {
        updateSettings { it.copy(isEditorTimelineVisible = visible) }
    }

    suspend fun setExplorerSidebarVisible(visible: Boolean) {
        updateSettings { it.copy(isExplorerSidebarVisible = visible) }
    }

    suspend fun setExplorerSidebarWidth(width: Int) {
        val clamped = width.coerceIn(MIN_EXPLORER_SIDEBAR_WIDTH, MAX_EXPLORER_SIDEBAR_WIDTH)
        updateSettings { it.copy(explorerSidebarWidth = clamped) }
    }

    suspend fun setPdfProgramPath(path: String?) {
        updateSettings { it.copy(pdfProgramPath = path) }
    }

    fun getShortcut(actionId: String): String {
        return _settings.value.shortcuts[actionId]
            ?: KeybindingRegistry.ALL.find { it.id == actionId }?.defaultShortcut
            ?: ""
    }

    suspend fun setShortcut(actionId: String, shortcut: String) {
        updateSettings { current ->
            val updated = current.shortcuts.toMutableMap()
            updated[actionId] = shortcut
            current.copy(shortcuts = updated)
        }
    }

    suspend fun reassignShortcut(targetActionId: String, conflictingActionId: String, shortcut: String) {
        updateSettings { current ->
            val updated = current.shortcuts.toMutableMap()
            updated[targetActionId] = shortcut
            updated[conflictingActionId] = ""
            current.copy(shortcuts = updated)
        }
    }

    suspend fun clearShortcut(actionId: String) {
        setShortcut(actionId, "")
    }

    suspend fun resetShortcut(actionId: String) {
        val default = KeybindingRegistry.ALL.find { it.id == actionId }?.defaultShortcut ?: return
        setShortcut(actionId, default)
    }

    suspend fun saveSpellPreset(name: String, filter: de.luca.dungeon_master_manager.data.compendium.SpellFilterState) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val preset = SavedSpellPreset(
            id = java.util.UUID.randomUUID().toString(),
            name = trimmed,
            filter = filter,
        )
        updateSettings { it.copy(savedSpellPresets = it.savedSpellPresets + preset) }
    }

    suspend fun deleteSpellPreset(id: String) {
        updateSettings { it.copy(savedSpellPresets = it.savedSpellPresets.filterNot { p -> p.id == id }) }
    }

    suspend fun saveItemPreset(name: String, filter: de.luca.dungeon_master_manager.data.compendium.ItemFilterState) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val preset = SavedItemPreset(
            id = java.util.UUID.randomUUID().toString(),
            name = trimmed,
            filter = filter,
        )
        updateSettings { it.copy(savedItemPresets = it.savedItemPresets + preset) }
    }

    suspend fun deleteItemPreset(id: String) {
        updateSettings { it.copy(savedItemPresets = it.savedItemPresets.filterNot { p -> p.id == id }) }
    }

    suspend fun setDefaultWorldSettings(worldSettings: WorldSettings) {
        updateSettings { it.copy(defaultWorldSettings = worldSettings) }
    }

    suspend fun saveWorldPreset(name: String, worldSettings: WorldSettings) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val preset = SavedWorldPreset(
            id = java.util.UUID.randomUUID().toString(),
            name = trimmed,
            settings = worldSettings,
        )
        updateSettings { it.copy(savedWorldPresets = it.savedWorldPresets + preset) }
    }

    suspend fun deleteWorldPreset(id: String) {
        updateSettings { it.copy(savedWorldPresets = it.savedWorldPresets.filterNot { p -> p.id == id }) }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = _settings.value
            val updated = transform(current)
            _settings.value = updated
            try {
                settingsFile.write(updated)
            } catch (e: Exception) {
                NotificationCenter.error(strings.errors.settingsNotSaved, e)
            }
        }
    }
}
