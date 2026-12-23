package de.luca.dungeon_master_manager

import androidx.compose.ui.ImageComposeScene
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.*

class ProjectDatabaseTest {
    private fun insert(projectPath: String, name: String) = DatabaseHelper.getProjectDatabase(projectPath)
        .entityQueries.insertEntity(UUID.randomUUID().toString(), name, "NPC", null, null, null, null, null, null, null)

    private fun names(projectPath: String) = DatabaseHelper.getProjectDatabase(projectPath)
        .entityQueries.selectAll().executeAsList().map { it.name }

    @Test
    fun recreatedProjectStartsWithAnEmptyWorkingDatabase() = runBlocking<Unit> {
        val repository = ProjectRepository()
        val name = "db-test-${UUID.randomUUID()}"
        val first = repository.createProject(name)
        insert(first.path, "Bob")
        repository.deleteProject(first)

        val second = repository.createProject(name)
        try {
            assertEquals(emptyList(), names(second.path))
            insert(second.path, "Alice")
            assertEquals(listOf("Alice"), names(second.path))
        } finally {
            repository.deleteProject(second)
        }
    }

    @Test
    fun projectFolderDeletedOutsideTheAppIsHandled() {
        val dir = Files.createTempDirectory("dmm_db_test").toFile()
        try {
            insert(dir.path, "Bob")
            assertTrue(File(dir, ".entities.db").delete())
            assertEquals(emptyList(), names(dir.path))
        } finally {
            DatabaseHelper.closeProjectDatabase(dir.path)
            dir.deleteRecursively()
        }
    }

    @Test
    fun entityViewModelStopsListeningWhenItsViewCloses() = runBlocking<Unit>(Dispatchers.Main) {
        val dir = Files.createTempDirectory("dmm_vm_test").toFile()
        try {
            lateinit var viewModel: EntityViewModel
            val scene = ImageComposeScene(10, 10, coroutineContext = coroutineContext) {
                viewModel = rememberEntityViewModel(dir.path)
            }
            scene.render()
            insert(dir.path, "Bob")
            withTimeout(5000) { viewModel.projectEntities.first { it.size == 1 } }

            scene.close()
            delay(200)
            insert(dir.path, "Alice")
            delay(500)
            assertEquals(1, viewModel.projectEntities.value.size)

            // Changes made from the closed window still reach the database
            viewModel.addEntity(isGlobal = false, name = "Carol", type = "NPC", color = null, notesFilePath = null)
            delay(500)
            assertEquals(setOf("Bob", "Alice", "Carol"), names(dir.path).toSet())
        } finally {
            DatabaseHelper.closeProjectDatabase(dir.path)
            dir.deleteRecursively()
        }
    }
}
