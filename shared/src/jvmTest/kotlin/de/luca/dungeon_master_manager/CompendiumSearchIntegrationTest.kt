package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.data.SearchItemType
import de.luca.dungeon_master_manager.data.UniversalSearchService
import de.luca.dungeon_master_manager.data.compendium.DefaultItems
import de.luca.dungeon_master_manager.data.compendium.DefaultSpells
import de.luca.dungeon_master_manager.i18n.I18n
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CompendiumSearchIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun universalSearchFindsSpellsItemsAndCommands() = runBlocking {
        val prevLang = I18n.language.code
        I18n.use("de")
        val projectDir = tempFolder.newFolder("search-compendium-proj")
        try {
            val globalDb = DatabaseHelper.globalDatabase
            DefaultSpells.seedDefaultSpellsIfNeeded(globalDb, File(ProjectRepository.globalDir, DefaultSpells.SEED_MARKER_NAME))
            DefaultItems.seedDefaultItemsIfNeeded(globalDb, File(ProjectRepository.globalDir, DefaultItems.SEED_MARKER_NAME))

            val service = UniversalSearchService(projectDir.absolutePath)
            service.invalidateCache()

            val spellResults = service.search("s:feuerball")
            assertTrue(spellResults.any { it.type == SearchItemType.SPELL && it.title == "Feuerball" && it.spellId != null })

            val itemResults = service.search("i:dolch")
            assertTrue(itemResults.any { it.type == SearchItemType.ITEM && it.title == "Dolch" && it.itemId != null })

            val unqualified = service.search("Kettenpanzer")
            assertTrue(unqualified.any { it.type == SearchItemType.ITEM && it.title == "Kettenpanzer" })

            val cmdResults = service.search("> Zauber")
            assertTrue(cmdResults.any { it.type == SearchItemType.COMMAND && it.commandActionId == "cmd_open_spells" })
        } finally {
            I18n.use(prevLang)
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }
}
