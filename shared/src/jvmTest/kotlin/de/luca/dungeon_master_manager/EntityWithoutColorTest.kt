package de.luca.dungeon_master_manager

import androidx.compose.ui.geometry.Offset
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeonmastermanager.database.Entity
import de.luca.dungeon_master_manager.ui.EntityManagerDialog
import de.luca.dungeon_master_manager.ui.MarkdownEditor
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** The color is optional in the database. */
class EntityWithoutColorTest {
    private fun showsInDialog(viewMode: String) {
        val project = runBlocking { ProjectRepository().createProject("color-${System.nanoTime()}") }
        try {
            runBlocking { AppSettingsRepository.setEntityViewMode(viewMode) }
            DatabaseHelper.getProjectDatabase(project.path).entityQueries.insertEntity("1", "Liufre", "PC", null, null, null, null, null, null, null)
            UiDriver.run(1000, 700, {
                val viewModel = rememberEntityViewModel(project.path)
                EntityManagerDialog(viewModel, onDismiss = {}, projectPath = project.path)
            }) { waitForText("Liufre") }
        } finally {
            runBlocking {
                AppSettingsRepository.setEntityViewMode(AppSettingsRepository.ENTITY_VIEW_MODE_GRID)
                ProjectRepository().deleteProject(project)
            }
        }
    }

    @Test
    fun galleryShowsIt() = showsInDialog(AppSettingsRepository.ENTITY_VIEW_MODE_GRID)

    @Test
    fun listShowsIt() = showsInDialog(AppSettingsRepository.ENTITY_VIEW_MODE_LIST)

    @Test
    fun editorSuggestsIt() {
        val entity = Entity("1", "Liufre", "PC", null, null, null, null, null, null, null, null, null)
        UiDriver.run(900, 600, { MarkdownEditor(content = "", onContentChange = {}, entities = listOf(entity)) }) {
            clickAt(Offset(200f, 200f))
            type("@Liu")
            waitForText("Liufre")
        }
    }
}
