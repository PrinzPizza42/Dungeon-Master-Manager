package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.GermanStrings
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.CompendiumImportDialog
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CompendiumIntegrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createEntityFromItemWritesNonConflictingNoteAndCreatesDbEntity() = runBlocking {
        val projectDir = tempFolder.newFolder("item-entity-bridge")
        val entityVm = EntityViewModel(projectDir.absolutePath, viewModel = null)
        try {
            val flammenzunge = DefaultItems.examples.first { it.name.contains("Flammenzunge") }
            val firstId = createEntityFromItem(flammenzunge, projectDir.absolutePath, entityVm, GermanStrings)
            val secondId = createEntityFromItem(flammenzunge, projectDir.absolutePath, entityVm, GermanStrings)
            assertNotEquals(firstId, secondId)

            val itemsDir = File(projectDir, "Items")
            assertTrue(itemsDir.exists())
            val mdFiles = itemsDir.listFiles { f -> f.extension == "md" }.orEmpty()
            assertEquals(2, mdFiles.size)
            assertTrue(mdFiles.any { it.readText().contains("Flammenzunge") })

            delay(400)
            val dbEntities = DatabaseHelper.getProjectDatabase(projectDir.absolutePath)
                .entityQueries.selectAll().executeAsList()
            assertEquals(2, dbEntities.size)
            assertTrue(dbEntities.all { it.type == "Item" && !it.notesFilePath.isNullOrBlank() })
        } finally {
            entityVm.dispose()
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }

    @Test
    fun importDialogPreviewsItemsAndRespectsConflictStrategy() {
        val prevLang = I18n.language.code
        I18n.use("de")
        var importedRecords: List<ItemRecord> = emptyList()
        var chosenStrategy: ImportConflictStrategy? = null
        try {
            UiDriver.run(
                width = 920,
                height = 760,
                content = {
                    CompendiumImportDialog(
                        title = "Importieren: Items",
                        initialIsGlobal = false,
                        allowScopeChange = true,
                        existingNamesForScope = { setOf("Dolch") },
                        parser = { raw, existing -> CompendiumImporter.parseItems(raw, existing) },
                        itemLabel = { it.name },
                        onImport = { records, _, strategy ->
                            importedRecords = records
                            chosenStrategy = strategy
                        },
                        onDismiss = {},
                    )
                },
            ) {
                click("DND2:/DND1:-Code, JSON oder {...}-Textzeilen hier einfügen...")
                type("Waffen:")
                press(androidx.compose.ui.input.key.Key.Enter)
                type("{Dolch, 2 Gold, 1W4, Stich, 1, 6/18, (Finesse, leicht, Wurfwaffe)}")
                press(androidx.compose.ui.input.key.Key.Enter)
                type("{Speer, 1 Gold, 1W6, Stich, 3, 9/36, Wurfwaffe}")
                waitForText("Gültig: 2 · Duplikate: 1 · Fehler: 0")

                click("Importieren (2)")
                waitFor("import callback fired") { importedRecords.size == 2 }
                assertEquals(ImportConflictStrategy.SKIP, chosenStrategy)
            }
        } finally {
            I18n.use(prevLang)
        }
    }
}
