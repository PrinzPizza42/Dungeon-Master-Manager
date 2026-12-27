package de.luca.dungeon_master_manager.data

data class SpellPopoutRequest(
    val spellId: String,
    val spellName: String,
    val isGlobal: Boolean,
    val projectPath: String,
)
