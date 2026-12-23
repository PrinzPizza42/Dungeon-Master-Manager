package de.luca.dungeon_master_manager.data

/** [entityId] is only needed if [entityName] does not lead to the right entity, because several have that name. */
data class EntityPopoutRequest(
    val entityName: String,
    val projectPath: String,
    val entityId: String? = null
)
