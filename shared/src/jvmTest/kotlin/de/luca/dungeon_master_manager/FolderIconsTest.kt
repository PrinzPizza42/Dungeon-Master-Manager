package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.CUSTOM_IMAGE_ICON_PREFIX
import de.luca.dungeon_master_manager.data.DEFAULT_DND_FOLDER_ICONS
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.FileNode
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.NotificationLevel
import de.luca.dungeon_master_manager.data.ProjectConfig
import de.luca.dungeon_master_manager.data.ProjectInfo
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.data.relativeFolderKey
import de.luca.dungeon_master_manager.data.remapFolderIcons
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.ProjectEditorScreen
import de.luca.dungeon_master_manager.viewmodel.ProjectEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class FolderIconsTest {
    private lateinit var dir: File
    private lateinit var viewModel: ProjectEditorViewModel

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_folder_icons_test").toFile()
        File(dir, ".project").writeText("""{"name":"TestCampaign","createdAt":1000,"description":""}""")
        clearNotifications()
        viewModel = ProjectEditorViewModel(ProjectInfo(ProjectConfig(name = "TestCampaign", createdAt = 1000L), dir.absolutePath))
    }

    @AfterTest
    fun tearDown() {
        DatabaseHelper.closeProjectDatabase(dir.absolutePath)
        dir.deleteRecursively()
        clearNotifications()
    }

    private fun clearNotifications() =
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }

    private fun file(relPath: String, content: String = "") =
        File(dir, relPath).apply { parentFile.mkdirs(); writeText(content) }

    private fun folder(relPath: String) =
        File(dir, relPath).apply { mkdirs() }

    private fun node(file: File, isDirectory: Boolean = file.isDirectory) =
        FileNode(name = file.name, path = file.absolutePath, isDirectory = isDirectory)

    private suspend fun onUi(block: suspend () -> Unit) = withContext(Dispatchers.Main) { block() }

    private suspend fun waitUntil(timeoutMs: Long = 4_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (!condition() && System.nanoTime() < deadline) delay(20)
        assertTrue(condition())
    }

    @Test
    fun legacyProjectJsonWithoutFolderIconsLoadsEmptyMap() {
        val json = Json { ignoreUnknownKeys = true }
        val config = json.decodeFromString<ProjectConfig>("""{"name":"OldCampaign","createdAt":42,"description":"legacy"}""")
        assertEquals("OldCampaign", config.name)
        assertEquals(emptyMap(), config.folderIcons)
    }

    @Test
    fun emojiAndImageIconRoundTripSaveAndLoad() = runBlocking {
        val repo = ProjectRepository()
        val expectedIcons = mapOf(
            "Story" to "🏰",
            "Maps/Dungeons" to "${CUSTOM_IMAGE_ICON_PREFIX}castle.svg",
        )
        repo.saveProjectConfig(dir.absolutePath, ProjectConfig(name = "TestCampaign", createdAt = 1000L, folderIcons = expectedIcons))
        val loaded = repo.loadProjectConfig(dir.absolutePath)
        assertNotNull(loaded)
        assertEquals(expectedIcons, loaded.folderIcons)
    }

    @Test
    fun remapFolderIconsRewritesExactAndChildrenWithoutTouchingSiblings() {
        val initial = mapOf(
            "Story" to "📖",
            "Story/Act1" to "⚔️",
            "Storyboards" to "🎭",
            "Maps" to "🗺️",
        )
        val renamed = remapFolderIcons(initial, "Story", "Campaign/Story")
        assertEquals(
            mapOf(
                "Campaign/Story" to "📖",
                "Campaign/Story/Act1" to "⚔️",
                "Storyboards" to "🎭",
                "Maps" to "🗺️",
            ),
            renamed
        )

        val deleted = remapFolderIcons(initial, "Story", null)
        assertEquals(
            mapOf(
                "Storyboards" to "🎭",
                "Maps" to "🗺️",
            ),
            deleted
        )

        assertNull(relativeFolderKey(dir.absolutePath, dir.absolutePath))
        assertEquals("Story/Act1", relativeFolderKey(dir.absolutePath, File(dir, "Story/Act1").absolutePath))
    }

    @Test
    fun setFolderIconAndApplyDefaultDndIconsPreserveCustomIcons() = runBlocking {
        val storyDir = folder("Story")
        folder("Maps")
        folder("NPCs")
        folder("CustomFolder")

        onUi { viewModel.setFolderIcon(storyDir.absolutePath, "🐉") }
        waitUntil { viewModel.folderIcons.value["Story"] == "🐉" }

        onUi { viewModel.applyDefaultDndFolderIcons() }
        waitUntil { viewModel.folderIcons.value["Maps"] == DEFAULT_DND_FOLDER_ICONS["Maps"] }

        // Custom icon on Story must not be overwritten; Maps and NPCs get defaults; CustomFolder stays unset
        assertEquals("🐉", viewModel.folderIcons.value["Story"])
        assertEquals(DEFAULT_DND_FOLDER_ICONS["Maps"], viewModel.folderIcons.value["Maps"])
        assertEquals(DEFAULT_DND_FOLDER_ICONS["NPCs"], viewModel.folderIcons.value["NPCs"])
        assertNull(viewModel.folderIcons.value["CustomFolder"])

        val persisted = ProjectRepository().loadProjectConfig(dir.absolutePath)
        assertEquals(viewModel.folderIcons.value, persisted?.folderIcons)
    }

    @Test
    fun renameAndDeleteDirectoryRemapAndRemoveIcons() = runBlocking {
        val parent = folder("Quests")
        val child = folder("Quests/Side")

        onUi {
            viewModel.setFolderIcon(parent.absolutePath, "📜")
            viewModel.setFolderIcon(child.absolutePath, "${CUSTOM_IMAGE_ICON_PREFIX}sword.svg")
        }
        waitUntil { viewModel.folderIcons.value.size == 2 }

        onUi { viewModel.renameFile(node(parent, isDirectory = true), "Adventures") }
        waitUntil { viewModel.folderIcons.value["Adventures"] == "📜" }
        assertEquals("${CUSTOM_IMAGE_ICON_PREFIX}sword.svg", viewModel.folderIcons.value["Adventures/Side"])
        assertNull(viewModel.folderIcons.value["Quests"])

        val renamedDir = File(dir, "Adventures")
        onUi { viewModel.deleteFile(node(renamedDir, isDirectory = true)) }
        waitUntil { viewModel.folderIcons.value.isEmpty() }
    }

    @Test
    fun moveDirectoryKeepsOpenTabWorkingRemapsIconsAndBlocksMovingIntoDescendant() = runBlocking {
        val archive = folder("Archive")
        val quests = folder("Quests")
        val nested = folder("Quests/Dungeon")
        val note = file("Quests/Dungeon/notes.md", "Initial")

        onUi {
            viewModel.setFolderIcon(quests.absolutePath, "⚔️")
            viewModel.setFolderIcon(nested.absolutePath, "💀")
        }
        waitUntil { viewModel.folderIcons.value.size == 2 }

        // Open the nested file and schedule a pending edit
        onUi { viewModel.openFile(node(note, isDirectory = false)) }
        withTimeout(5000) { viewModel.activeDocument.first { it.path == note.absolutePath && !it.isLoading } }
        onUi { viewModel.updateFileContent(note.absolutePath, "Edited before move") }

        // Moving Quests into its own descendant must be blocked with a warning
        onUi { viewModel.moveFile(node(quests, isDirectory = true), "Quests/Dungeon") }
        waitUntil { NotificationCenter.notifications.value.any { it.level == NotificationLevel.WARNING } }
        assertTrue(quests.exists())

        // Moving Quests into Archive succeeds, remaps open tab & icons, and preserves the edited file
        clearNotifications()
        onUi { viewModel.moveFile(node(quests, isDirectory = true), "Archive") }
        val movedNote = File(dir, "Archive/Quests/Dungeon/notes.md")
        waitUntil { movedNote.exists() && viewModel.activeTabPath.value == movedNote.absolutePath }

        assertFalse(quests.exists())
        assertEquals("Edited before move", movedNote.readText())
        assertEquals("⚔️", viewModel.folderIcons.value["Archive/Quests"])
        assertEquals("💀", viewModel.folderIcons.value["Archive/Quests/Dungeon"])
        assertNull(viewModel.folderIcons.value["Quests"])

        // Further edits on the relocated tab still autosave to the new path
        onUi { viewModel.updateFileContent(movedNote.absolutePath, "Edited after move") }
        waitUntil { movedNote.readText() == "Edited after move" }
    }

    @Test
    fun folderIconPickerDialogSetsAndResetsIconViaUi() {
        folder("Story")
        val uiViewModel = ProjectEditorViewModel(ProjectInfo(ProjectConfig(name = "TestCampaign", createdAt = 1000L), dir.absolutePath))

        UiDriver.run(
            width = 1280,
            height = 800,
            content = {
                ProjectEditorScreen(
                    viewModel = uiViewModel,
                    applicationScope = null,
                    onBackToLauncher = {},
                    onOpenEntityPopout = {},
                )
            }
        ) {
            waitForText("Story")
            rightClick("Story")
            click(strings.files.changeFolderIcon)
            waitForText("🐉")
            click("🐉")
            click(strings.common.save)
            waitFor("dragon icon rendered in tree") { isShown("🐉") }

            // Open again and reset to default
            rightClick("Story")
            click(strings.files.changeFolderIcon)
            click(strings.files.resetDefaultIcon)
            waitFor("dragon icon removed after reset") { !isShown("🐉") }
        }
    }

    @Test
    fun folderIconsPersistWhenReopeningCampaignWithStaleProjectInfo() = runBlocking {
        val story = folder("Story")
        onUi { viewModel.setFolderIcon(story.absolutePath, "🏰") }
        waitUntil { viewModel.folderIcons.value["Story"] == "🏰" }

        // Simulate leaving the campaign and re-opening it from a stale in-memory ProjectInfo
        val reopened = ProjectEditorViewModel(ProjectInfo(ProjectConfig(name = "TestCampaign", createdAt = 1000L), dir.absolutePath))
        waitUntil { reopened.folderIcons.value["Story"] == "🏰" }
        assertEquals("🏰", reopened.folderIcons.value["Story"])
    }
}
