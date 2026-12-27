package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.EntityManagerDialog
import de.luca.dungeon_master_manager.ui.filterEntities
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import de.luca.dungeonmastermanager.database.Entity
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class EntityDialogFilterTest {
    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_entity_filter_test").toFile()
    }

    @AfterTest
    fun tearDown() {
        DatabaseHelper.closeProjectDatabase(dir.absolutePath)
        dir.deleteRecursively()
    }

    private fun entity(id: String, name: String, type: String, notes: String? = null) = Entity(
        id = id,
        name = name,
        type = type,
        color = null,
        notesFilePath = notes,
        imageFilePath = null,
        pdfFilePath = null,
        initiativeBonus = null,
        maxHp = null,
        armorClass = null,
        hp = null,
        isDead = null,
    )

    @Test
    fun filterEntitiesMatchesNameNotesTypeAndCombined() {
        val all = listOf(
            entity("1", "Eldrin", "NPC", "NPCs/wizard_tower.md"),
            entity("2", "Goblin King", "Monster", "Monsters/cave.md"),
            entity("3", "Goblin Scout", "Monster", null),
            entity("4", "Silver Dagger", "Item", "Items/eldrin_gift.md"),
        )

        // Empty query + null type returns all
        assertEquals(all, filterEntities(all, "", null))

        // Name match (case-insensitive)
        assertEquals(listOf("2", "3"), filterEntities(all, "goblin", null).map { it.id })

        // Notes path match
        assertEquals(listOf("1"), filterEntities(all, "wizard_tower", null).map { it.id })

        // Type filter only
        assertEquals(listOf("2", "3"), filterEntities(all, "", "Monster").map { it.id })

        // Combined query + type
        assertEquals(listOf("1"), filterEntities(all, "eldrin", "NPC").map { it.id })
        assertEquals(listOf("4"), filterEntities(all, "eldrin", "Item").map { it.id })
    }

    @Test
    fun entityDialogFiltersByTypeChipAndSearchText() {
        val vm = EntityViewModel(dir.absolutePath, null)
        vm.addEntity(isGlobal = false, name = "Eldrin", type = "NPC", color = null, notesFilePath = "NPCs/wizard.md")
        vm.addEntity(isGlobal = false, name = "Goblin King", type = "Monster", color = null, notesFilePath = "Monsters/goblin.md")
        vm.addEntity(isGlobal = false, name = "Silver Dagger", type = "Item", color = null, notesFilePath = null)

        try {
            UiDriver.run(
                width = 1200,
                height = 1200,
                content = {
                    EntityManagerDialog(
                        viewModel = vm,
                        onDismiss = {},
                        projectPath = dir.absolutePath,
                    )
                }
            ) {
                // Switch to compact list view so all three entity type groups fit in the viewport at once.
                click(strings.entities.listView)
                waitForText("Eldrin")
                waitForText("Goblin King")
                waitForText("Silver Dagger")

                // Filter by Monster type chip
                click(strings.entities.typeName("Monster"))
                waitFor("only Monster visible") {
                    isShown("Goblin King") && !isShown("Eldrin") && !isShown("Silver Dagger")
                }

                // Reset to All
                click(strings.finder.all)
                waitFor("all entities visible again") {
                    isShown("Eldrin") && isShown("Goblin King") && isShown("Silver Dagger")
                }

                // Search by notes path substring
                click(strings.entities.searchHint)
                type("wizard")
                waitFor("only Eldrin matches search") {
                    isShown("Eldrin") && !isShown("Goblin King") && !isShown("Silver Dagger")
                }
            }
        } finally {
            vm.dispose()
        }
    }
}
