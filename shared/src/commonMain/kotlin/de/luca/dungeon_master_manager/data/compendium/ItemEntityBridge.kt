package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.writeTextAtomically
import de.luca.dungeon_master_manager.i18n.Strings
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Creates a campaign Entity of type "Item" backed by a non-conflicting Markdown note
 * in `<project>/Items/<sanitized_name>.md` so special loot/artifacts can be placed on maps.
 */
suspend fun createEntityFromItem(
    item: ItemRecord,
    projectPath: String,
    entityViewModel: EntityViewModel,
    strings: Strings,
): String {
    val relativePath = withContext(Dispatchers.IO) {
        val itemsDir = File(projectPath, "Items").apply { mkdirs() }
        val baseName = item.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifBlank { "item" }
        var target = File(itemsDir, "$baseName.md")
        var counter = 1
        while (target.exists()) {
            target = File(itemsDir, "${baseName}_$counter.md")
            counter++
        }

        val isGerman = strings.locale.language == "de"
        val card = item.toExportableCard(
            useGerman = isGerman,
            includeDmNotes = true,
            dieLetter = strings.damage.dieLetter,
            damageTypeLabel = { type, custom -> custom ?: strings.damage.typeName(type) },
            scalingLabel = { scaling -> strings.damage.scalingName(scaling) },
            categoryLabel = { cat -> strings.items.categoryName(cat) },
            rarityLabel = { r -> strings.items.rarityName(r) },
            currencyLabel = { c -> strings.items.currencyName(c) },
        )
        val markdown = formatCardsAsText(listOf(card), TextExportFormat.MARKDOWN) + "\n"
        target.writeTextAtomically(markdown)
        "Items${File.separator}${target.name}"
    }

    val entityId = entityViewModel.addEntityReturningId(
        isGlobal = false,
        name = item.name,
        type = "Item",
        color = null,
        notesFilePath = relativePath,
        imageFilePath = item.imageFilePath?.let { "Images/$it" },
    )
    NotificationCenter.success(strings.compendium.entityCreatedFromItem(item.name))
    return entityId
}
