package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.AppLanguage
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.formatFileSize
import de.luca.dungeon_master_manager.i18n.shortcutLabel
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.ProjectEditorScreen
import de.luca.dungeon_master_manager.ui.SettingsDialog
import de.luca.dungeon_master_manager.viewmodel.ProjectEditorViewModel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlin.test.*

class LanguageTest {
    @AfterTest
    fun tearDown() = runBlocking<Unit> { AppSettingsRepository.setLanguage(null) }

    @Test
    fun systemLanguageIsUsedUnlessTheUserChoseOne() {
        assertEquals(AppLanguage.GERMAN, I18n.resolve(null, Locale.GERMANY))
        assertEquals(AppLanguage.GERMAN, I18n.resolve(null, Locale.forLanguageTag("de-AT")))
        assertEquals(AppLanguage.ENGLISH, I18n.resolve(null, Locale.UK))
        assertEquals(AppLanguage.ENGLISH, I18n.resolve(null, Locale.FRANCE))
        assertEquals(AppLanguage.ENGLISH, I18n.resolve("en", Locale.GERMANY))
        assertEquals(AppLanguage.GERMAN, I18n.resolve("xx", Locale.GERMANY))
    }

    @Test
    fun settingsWithoutOrWithUnknownLanguageStayReadable() {
        val file = Files.createTempFile("dmm_language", ".json").toFile()
        try {
            file.writeText("""{"editorFontSize": 20}""")
            assertEquals(AppSettings(editorFontSize = 20), AppSettingsFile(file).read())
            file.writeText("""{"editorFontSize": 20, "language": "xx"}""")
            assertEquals(20, AppSettingsFile(file).read().editorFontSize)
        } finally {
            file.delete()
        }
    }

    @Test
    fun textsOutsideTheUiFollowTheLanguage() {
        val definition = KeybindingRegistry.ALL.first { it.id == KeybindingAction.OPEN_SETTINGS }
        val fileType = FileExtensions.CREATABLE_FILE_TYPES.first { it.extension == "map" }
        I18n.use("en")
        assertEquals("Open settings", definition.title)
        assertEquals("Interactive Map (.map)", fileType.name)
        assertEquals("1.5 KB", formatFileSize(1536))
        assertEquals("Ctrl+Shift+F", shortcutLabel("Ctrl+Shift+F"))
        I18n.use("de")
        assertEquals("Einstellungen öffnen", definition.title)
        assertEquals("Interaktive Karte (.map)", fileType.name)
        assertEquals("1,5 KB", formatFileSize(1536))
        assertEquals("Strg+Umschalt+F", shortcutLabel("Ctrl+Shift+F"))
    }

    @Test
    fun filesOnDiskKeepTheirEnglishFolders() = runBlocking<Unit> {
        I18n.use("de")
        assertEquals("NSC", strings.entities.typeName("NPC"))
        assertEquals("Drache", strings.entities.typeName("Drache"))
        val project = ProjectRepository().createProject("language-${System.nanoTime()}")
        try {
            assertTrue(File(project.path, "NPCs").isDirectory)
            assertEquals("# Kapitel 1\n\nDein Abenteuer beginnt...\n", File(project.path, "Story/main.md").readText())
        } finally {
            ProjectRepository().deleteProject(project)
        }
    }

    @Test
    fun commandsAreFoundInTheChosenLanguage() = runBlocking<Unit> {
        val dir = Files.createTempDirectory("dmm_language").toFile()
        try {
            I18n.use("de")
            val hits = UniversalSearchService(dir.path).search("> einstellungen")
            assertEquals("cmd_open_settings", hits.first { it.type == SearchItemType.COMMAND }.commandActionId)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun choiceIsAppliedAtOnceAndSaved() {
        UiDriver.run(900, 900, { SettingsDialog {} }) {
            waitForText("Keyboard Shortcuts")
            click("Deutsch")
            waitForText("Tastenkürzel")
            assertFalse(isShown("Keyboard Shortcuts"))
            waitFor("saving") { AppSettingsRepository.settings.value.language == "de" }
            click("English")
            waitForText("Keyboard Shortcuts")
            click("System")
            waitFor("saving") { AppSettingsRepository.settings.value.language == null }
        }
    }

    @Test
    fun switchingKeepsOpenTabsAndUnsavedText() {
        val project = runBlocking { ProjectRepository().createProject("language-${System.nanoTime()}") }
        try {
            val note = File(project.path, "Story/main.md")
            assertEquals("# Chapter 1\n\nYour adventure begins...\n", note.readText())
            val viewModel = ProjectEditorViewModel(project)
            UiDriver.run(1200, 800, {
                ProjectEditorScreen(viewModel, applicationScope = null, onBackToLauncher = {}, onOpenEntityPopout = {})
            }) {
                viewModel.openFile(FileNode(name = note.name, path = note.path, isDirectory = false))
                waitForText("+ Heading")
                viewModel.updateFileContent(note.path, "unsaved words")
                frames()
                AppSettingsRepository.setLanguage("de")
                waitForText("+ Überschrift")
                assertEquals(listOf(note.path), viewModel.openTabs.value.map { it.filePath })
                DocumentSaver.flush(note.path)
                assertEquals("unsaved words", note.readText())
            }
        } finally {
            runBlocking {
                DocumentSaver.flushAll()
                ProjectRepository().deleteProject(project)
            }
        }
    }
}
