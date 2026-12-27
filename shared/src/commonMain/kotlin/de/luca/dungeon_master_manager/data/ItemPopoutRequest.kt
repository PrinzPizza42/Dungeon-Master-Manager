package de.luca.dungeon_master_manager.data

data class ItemPopoutRequest(
    val itemId: String,
    val itemName: String,
    val isGlobal: Boolean,
    val projectPath: String,
)
