package de.luca.dungeon_master_manager.data

import kotlinx.serialization.Serializable

@Serializable
data class MapMarker(
    val id: String, // UUID
    val x: Float, // Normalized 0.0 to 1.0
    val y: Float, // Normalized 0.0 to 1.0
    val isEntityLinked: Boolean,
    
    // For Entity-Linked
    val entityId: String? = null,
    
    // For Standalone
    val title: String? = null,
    val notes: String? = null,
    val colorULong: String? = null, // e.g. "4294901760" for Color.value
    
    // Shared
    val iconFileName: String? = null, // e.g. "skull.png". If null, render as dot.
    val isHidden: Boolean = false,
    val fightId: String? = null // ID of a PreparedEncounter, title is its name when it was placed
)

@Serializable
data class MapFog(
    val isEnabled: Boolean = false,
    val mask: String? = null // Base64 PNG, opaque = covered. If null, everything is covered.
)

@Serializable
data class MapScale(
    val normalizedLength: Float, // distance as fraction of map width
    val realDistance: Float,
    val unit: String = "ft" // "ft", "m", "km", "mi", "sq"
)

@Serializable
data class MapData(
    val imagePath: String, // Relative to project root
    val markers: List<MapMarker> = emptyList(),
    val fog: MapFog? = null, // null until fog is first enabled
    val notes: MapNotes? = null,
    val scale: MapScale? = null
)
