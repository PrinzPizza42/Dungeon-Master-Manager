package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.data.compendium.ItemFilterState
import de.luca.dungeon_master_manager.data.compendium.SpellFilterState
import kotlinx.serialization.Serializable

@Serializable
data class SavedSpellPreset(
    val id: String,
    val name: String,
    val filter: SpellFilterState,
)

@Serializable
data class SavedItemPreset(
    val id: String,
    val name: String,
    val filter: ItemFilterState,
)

@Serializable
data class AppSettings(
    /** Code of an AppLanguage, or null to follow the system. Not an enum: an unknown value would make the whole file unreadable. */
    val language: String? = null,
    val isBatterySaverMode: Boolean = false,
    val editorFontSize: Int = 16,
    val entityViewMode: String = "GRID",
    val spellViewMode: String = "SPLIT",
    val itemViewMode: String = "SPLIT",
    val isEditorTimelineVisible: Boolean = true,
    val isExplorerSidebarVisible: Boolean = true,
    val explorerSidebarWidth: Int = 260,
    /** Program for opening PDFs outside the app, or null for the default of the system. */
    val pdfProgramPath: String? = null,
    val shortcuts: Map<String, String> = KeybindingRegistry.defaultShortcuts(),
    val isSmoothScrollingEnabled: Boolean = true,
    val savedSpellPresets: List<SavedSpellPreset> = emptyList(),
    val savedItemPresets: List<SavedItemPreset> = emptyList(),
    val defaultWorldSettings: WorldSettings? = null,
    val savedWorldPresets: List<SavedWorldPreset> = emptyList(),
)
