package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.ItemManagerDialog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ItemMenuTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var previousLanguage: String

    @Before
    fun setUp() {
        previousLanguage = I18n.language.code
        I18n.use("de")
        runBlocking {
            AppSettingsRepository.setItemViewMode(AppSettingsRepository.COMPENDIUM_VIEW_SPLIT)
        }
    }

    @After
    fun tearDown() {
        I18n.use(previousLanguage)
    }

    @Test
    fun itemMenuSearchViewsAndSafePlayerExport() {
        val projectDir = tempFolder.newFolder("item-ui-project")
        try {
            UiDriver.run(
                width = 1280,
                height = 820,
                content = {
                    ItemManagerDialog(
                        projectPath = projectDir.absolutePath,
                        isGlobalOnly = false,
                        onDismiss = {},
                    )
                },
            ) {
                waitForText("Beil")

                // Search Flammenzunge and check DM note is shown in DM detail view
                click("Items suchen... (z. B. kat:waffe prop:finesse rar:selten)")
                type("flammenzunge")
                waitForText("Flammenzunge (Langschwert)")
                click("Flammenzunge (Langschwert)")
                waitForText("Ignis")

                // Open Export dialog: secret DM note MUST be hidden in export preview by default
                click("Exportieren")
                waitForText("Spieler-Export")
                assertTrue(labels.any { it.contains("**__Flammenzunge") })
                assertFalse(
                    "DM note must be hidden in export preview by default!",
                    labels.any { it.contains("**__Flammenzunge") && it.contains("Ignis") },
                )

                // Toggle opt-in checkbox -> secret DM note appears in export preview
                click("Geheime SL-Notizen einbeziehen")
                waitFor("DM note in export preview") {
                    labels.any { it.contains("**__Flammenzunge") && it.contains("Ignis") }
                }
                click("Schließen")

                // Clear search & verify seeded items count + views
                click("Leeren")
                waitForText("(26)")
                click("Liste")
                waitForText("Kategorie")
                click("Karten")
                waitForText("Beil")
                click("Split")
                waitForText("Beil")
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }
}
