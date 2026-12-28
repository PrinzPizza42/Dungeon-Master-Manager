package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.ItemCompareDialog
import de.luca.dungeon_master_manager.ui.compendium.ItemEditorDialog
import de.luca.dungeon_master_manager.ui.compendium.SpellManagerDialog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CompendiumFiltersAndCostsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var previousLanguage: String

    @Before
    fun setUp() {
        previousLanguage = I18n.language.code
        I18n.use("de")
        runBlocking {
            AppSettingsRepository.setSpellViewMode(AppSettingsRepository.COMPENDIUM_VIEW_SPLIT)
        }
    }

    @After
    fun tearDown() {
        I18n.use(previousLanguage)
    }

    @Test
    fun advancedFilterDrawerShowsActiveChipsAndRemovesSingleFilter() {
        val projectDir = tempFolder.newFolder("filters-ui-project")
        try {
            UiDriver.run(
                width = 1280,
                height = 820,
                content = {
                    SpellManagerDialog(
                        projectPath = projectDir.absolutePath,
                        isGlobalOnly = false,
                        onDismiss = {},
                    )
                },
            ) {
                waitForText("⚙ Filter ▾")
                click("⚙ Filter ▾")
                waitForText("Grad-Spanne")
                frames()
                click("1–3")
                waitForText("Grad 1–3")
                click("Grad 1–3")
                waitFor("active chip removed") {
                    labels.none { it == "Grad 1–3" }
                }
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }

    @Test
    fun multiCurrencyDecimalCostEditorSavesMixedPrice() {
        var saved: ItemRecord? = null
        UiDriver.run(
            width = 1280,
            height = 860,
            content = {
                ItemEditorDialog(
                    initialItem = null,
                    initialIsGlobal = false,
                    allowScopeChange = false,
                    onSave = { rec, _ -> saved = rec },
                    onDismiss = {},
                )
            },
        ) {
            waitForText("+ Währung")
            click("Name")
            type("Alchemistenglas")
            click("+ Währung")
            waitFor("two cost fields") {
                labels.count { it == "Kosten" } >= 2
            }
            // Type decimal 10,5 into first cost row and 5 into second row (CP default)
            click("Kosten", index = 0)
            type("10,5")
            click("Kosten", index = 1)
            type("5")
            waitForText("10,5 Gold, 5 Kupfer")
            click("Speichern")
            waitFor("item saved") { saved != null }
        }
        assertNotNull(saved)
        assertEquals(1055L, saved?.cost?.totalCopper)
    }

    @Test
    fun compareDialogShowsTwoItemsSideBySide() {
        val left = ItemEntry(DefaultItems.examples.first { it.name == "Lederrüstung" }, isGlobal = true)
        val right = ItemEntry(DefaultItems.examples.first { it.name == "Kettenpanzer" }, isGlobal = true)
        UiDriver.run(
            width = 1280,
            height = 820,
            content = {
                ItemCompareDialog(left = left, right = right, onDismiss = {})
            },
        ) {
            waitForText("Vergleich")
            waitForText("Lederrüstung")
            waitForText("Kettenpanzer")
            waitForText("11 + GES")
        }
    }
}
