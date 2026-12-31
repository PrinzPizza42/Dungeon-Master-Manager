package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.SpellManagerDialog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpellMenuTest {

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
    fun spellMenuSearchFilterViewsCreateExportAndDelete() {
        val projectDir = tempFolder.newFolder("spell-ui-project")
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
                waitForText("Feuerball")

                // Typo search
                click("Zauber suchen... (z. B. grad:3 conc:ja klasse:magier)")
                type("feuerbal")
                waitForText("Feuerball")
                assertFalse(isShown("Magierhand"))

                // Clear search
                click("Leeren")
                waitForText("(12)")

                // Switch views: LIST -> GRID -> SPLIT
                click("Liste")
                waitForText("Zeitaufwand")
                click("Karten")
                waitForText("Feuerball")
                click("Split")
                waitForText("Feuerball")

                // Create a new campaign spell
                click("+ Neuer Zauber")
                waitForText("Speichern in")
                click("Name")
                type("Arkane Welle")
                click("Speichern")
                waitForText("Arkane Welle")

                // Open Export dialog: defaults to Encrypted (Player) tab, then switch to Clipboard Markdown preview
                click("Arkane Welle")
                frames()
                click("Exportieren")
                waitForText("Spieler-Export")
                waitForText("Verschlüsselten Code kopieren")
                click("Zwischenablage")
                waitForText("## Arkane Welle")
                click("Schließen")

                // Delete the newly created spell
                click("Löschen")
                waitForText("Zauber löschen")
                click("Löschen", index = 1)
                waitFor("Arkane Welle removed") { !isShown("Arkane Welle") }
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }
}
