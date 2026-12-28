package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.data.compendium.CompendiumCompareKind

data class ComparisonPopoutRequest(
    val kind: CompendiumCompareKind,
    val projectPath: String,
    val isGlobalOnly: Boolean = false,
    val windowId: String = "${kind.name}:$projectPath",
)
