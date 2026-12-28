package de.luca.dungeon_master_manager.data

import kotlinx.serialization.Serializable
import java.io.File

const val CUSTOM_IMAGE_ICON_PREFIX = "icon:"

val DEFAULT_DND_FOLDER_ICONS: Map<String, String> = mapOf(
    "Story" to "📖",
    "Maps" to "🗺️",
    "NPCs" to "🧙",
    "Monsters" to "🐉",
    "Places" to "🏰",
    "Items" to "💎",
    "Players" to "🛡️",
    "Notes" to "📜",
    "Images" to "🖼️",
)

/**
 * Stored as `.project` JSON dotfile in each project folder.
 */
@Serializable
data class ProjectConfig(
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val description: String = "",
    val folderIcons: Map<String, String> = emptyMap(),
    val worldSettings: WorldSettings? = null,
) {
    fun effectiveWorldSettings(fallback: WorldSettings = WorldPresets.dnd5e()): WorldSettings =
        worldSettings ?: fallback
}

/**
 * Returns the normalized `/`-separated relative path for [folderPath] inside [projectPath],
 * or null for the project root or any path outside the project.
 */
internal fun relativeFolderKey(projectPath: String, folderPath: String): String? {
    val root = File(projectPath).absoluteFile.normalize()
    val folder = File(folderPath).absoluteFile.normalize()
    if (root == folder) return null
    val rel = try {
        folder.relativeTo(root).path.replace('\\', '/').trim('/')
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (rel.isEmpty() || rel == "." || rel == ".." || rel.startsWith("../")) return null
    return rel
}

/**
 * Rewrites [oldRelPath] and any descendant keys (`oldRelPath/...`) to [newRelPath],
 * or removes them when [newRelPath] is null. Sibling prefixes like "Storyboards" stay untouched.
 */
internal fun remapFolderIcons(
    icons: Map<String, String>,
    oldRelPath: String,
    newRelPath: String?,
): Map<String, String> {
    val oldKey = oldRelPath.replace('\\', '/').trim('/')
    if (oldKey.isEmpty() || icons.isEmpty()) return icons
    val newKey = newRelPath?.replace('\\', '/')?.trim('/')?.takeIf { it.isNotEmpty() }
    val prefix = "$oldKey/"

    val result = LinkedHashMap<String, String>(icons.size)
    for ((key, value) in icons) {
        when {
            key == oldKey -> {
                if (newKey != null) result[newKey] = value
            }
            key.startsWith(prefix) -> {
                if (newKey != null) result["$newKey/${key.removePrefix(prefix)}"] = value
            }
            else -> result[key] = value
        }
    }
    return result
}
