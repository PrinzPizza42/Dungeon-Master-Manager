package de.luca.dungeon_master_manager.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import de.luca.dungeon_master_manager.data.FinishedFights
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.toLinkEntity
import de.luca.dungeonmastermanager.database.Entity

data class LinkableEntities(
    val all: List<Entity>,
    val fightIdByName: Map<String, String>,
    val fightIdByEntityId: Map<String, String>
)

@Composable
fun rememberLinkableEntities(
    projectPath: String,
    entities: List<Entity>
): LinkableEntities {
    val encounters = remember(projectPath) {
        if (projectPath.isNotBlank()) PreparedEncounters.of(projectPath) else null
    }
    val finished = remember(projectPath) {
        if (projectPath.isNotBlank()) FinishedFights.of(projectPath) else null
    }
    LaunchedEffect(encounters) { encounters?.load() }
    LaunchedEffect(finished) { finished?.load() }

    val encounterList = encounters?.all.orEmpty()
    val finishedMap = finished?.all.orEmpty()
    return remember(entities, encounterList, finishedMap) {
        val encounterIds = encounterList.mapTo(HashSet()) { it.id }
        val activeLinks = encounterList.map { it.toLinkEntity() to it.id }
        val deletedFinishedLinks = finishedMap.values
            .filter { it.encounterId !in encounterIds }
            .sortedBy { it.name.lowercase() }
            .map { it.toLinkEntity() to it.encounterId }
        val fightLinks = activeLinks + deletedFinishedLinks
        LinkableEntities(
            all = entities + fightLinks.map { it.first },
            fightIdByName = fightLinks.associate { (entity, fightId) -> entity.name to fightId },
            fightIdByEntityId = fightLinks.associate { (entity, fightId) -> entity.id to fightId }
        )
    }
}
