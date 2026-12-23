package de.luca.dungeon_master_manager

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.PdfForm
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.*

class EntityPdfTest {
    private lateinit var project: File
    private lateinit var outside: File
    private lateinit var viewModel: EntityViewModel

    @BeforeTest
    fun setUp() {
        project = Files.createTempDirectory("dmm_entity_pdf_test").toFile()
        outside = Files.createTempDirectory("dmm_entity_pdf_source").toFile()
        viewModel = EntityViewModel(project.path, null)
    }

    @AfterTest
    fun tearDown() {
        viewModel.dispose()
        DatabaseHelper.closeProjectDatabase(project.path)
        project.deleteRecursively()
        outside.deleteRecursively()
    }

    private fun insert(id: String, name: String = "Liufre") = DatabaseHelper.getProjectDatabase(project.path)
        .entityQueries.insertEntity(id, name, "PC", null, null, null, null, null, null, null)

    private fun entity(id: String): Entity =
        DatabaseHelper.getProjectDatabase(project.path).entityQueries.selectById(id).executeAsOne()

    @Test
    fun pdfFromElsewhereIsCopiedIntoTheProject() = runBlocking<Unit> {
        insert("1")
        insert("2")
        val source = File(outside, "Charakterbogen Mönch.pdf").also(TestPdf::writeSheet)
        viewModel.linkPdf(isGlobal = false, entityId = "1", source = source)
        viewModel.linkPdf(isGlobal = false, entityId = "2", source = source)

        assertEquals("PDFs/Charakterbogen Mönch.pdf", entity("1").pdfFilePath)
        assertEquals("PDFs/Charakterbogen Mönch_1.pdf", entity("2").pdfFilePath)
        val copy = assertNotNull(viewModel.entityPdfFile(entity("1").pdfFilePath, isGlobal = false))
        assertContentEquals(source.readBytes(), copy.readBytes())
    }

    @Test
    fun pdfInsideTheProjectIsLinkedInPlace() = runBlocking<Unit> {
        insert("1")
        val source = File(project, "Players/sheet.pdf").apply { parentFile.mkdirs() }.also(TestPdf::writeSheet)
        viewModel.linkPdf(isGlobal = false, entityId = "1", source = source)
        assertEquals("Players/sheet.pdf", entity("1").pdfFilePath)
        assertFalse(File(project, "PDFs").exists())
    }

    @Test
    fun editingTheEntityKeepsTheLinkAndUnlinkingKeepsTheFile() = runBlocking<Unit> {
        insert("1")
        viewModel.linkPdf(false, "1", File(outside, "sheet.pdf").also(TestPdf::writeSheet))
        viewModel.updateEntity(false, "1", "New name", "PC", null, null)
        delay(500)
        assertEquals("New name" to "PDFs/sheet.pdf", entity("1").let { it.name to it.pdfFilePath })

        viewModel.unlinkPdf(false, "1")
        delay(500)
        assertNull(entity("1").pdfFilePath)
        assertTrue(File(project, "PDFs/sheet.pdf").exists())
    }

    @Test
    fun copyingAnEntityCopiesItsPdfWithUnsavedEdits() = runBlocking<Unit> {
        val name = "copy-${UUID.randomUUID()}"
        insert("1", name)
        viewModel.linkPdf(false, "1", File(outside, "$name.pdf").also(TestPdf::writeSheet))
        DocumentSaver.schedulePdfFields(File(project, "PDFs/$name.pdf").path, mapOf("HP" to "3"))
        viewModel.copyEntity(entity("1"), toGlobal = true)

        val copy = withTimeout(5000) { viewModel.globalEntities.first { list -> list.any { it.name == name } } }.first { it.name == name }
        val file = assertNotNull(viewModel.entityPdfFile(copy.pdfFilePath, isGlobal = true))
        assertEquals(File(ProjectRepository.globalPdfsDir, "$name.pdf").path, file.path)
        assertEquals("3", PdfForm.open(file).use { it.layout().fields.getValue("HP").value })
    }

    @Test
    fun databasesOfEarlierVersionsAreUpgraded() {
        val old = Files.createTempDirectory("dmm_old_db").toFile()
        try {
            JdbcSqliteDriver("jdbc:sqlite:${File(old, ".entities.db").path}").use { driver ->
                driver.execute(null, "CREATE TABLE Entity (id TEXT PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, color TEXT, notesFilePath TEXT, imageFilePath TEXT)", 0)
                driver.execute(null, "INSERT INTO Entity VALUES ('1', 'Bob', 'NPC', NULL, 'NPCs/Bob.md', 'bob.png')", 0)
            }
            val queries = DatabaseHelper.getProjectDatabase(old.path).entityQueries
            assertEquals(Entity("1", "Bob", "NPC", null, "NPCs/Bob.md", "bob.png", null, null, null, null, null, null), queries.selectAll().executeAsOne())
            queries.updateEntityPdf("PDFs/bob.pdf", "1")
            assertEquals("PDFs/bob.pdf", queries.selectById("1").executeAsOne().pdfFilePath)
        } finally {
            DatabaseHelper.closeProjectDatabase(old.path)
            old.deleteRecursively()
        }
    }
}
