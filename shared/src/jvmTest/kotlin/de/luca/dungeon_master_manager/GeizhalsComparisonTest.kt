package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.ComparisonPopoutRequest
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.ComparisonPopoutScreen
import de.luca.dungeon_master_manager.ui.compendium.ItemManagerDialog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeizhalsComparisonTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var previousLanguage: String

    @Before
    fun setUp() {
        previousLanguage = I18n.language.code
        I18n.use("de")
        CompendiumComparisonStore.clearForTests()
        runBlocking {
            AppSettingsRepository.setItemViewMode(AppSettingsRepository.COMPENDIUM_VIEW_SPLIT)
        }
    }

    @After
    fun tearDown() {
        CompendiumComparisonStore.clearForTests()
        I18n.use(previousLanguage)
    }

    @Test
    fun collectThreeItemsAcrossSearchesOpenMatrixSwitchBaselineAndStepDex() {
        val projectDir = tempFolder.newFolder("geizhals-compare-project")
        try {
            UiDriver.run(
                width = 1360,
                height = 900,
                content = {
                    ItemManagerDialog(
                        projectPath = projectDir.absolutePath,
                        isGlobalOnly = false,
                        onDismiss = {},
                    )
                },
            ) {
                val searchHint = "Items suchen... (z. B. kat:waffe prop:finesse rar:selten)"
                waitForText(searchHint)

                // 1. Search "lederrüstung" and add Lederrüstung via ⇄ toggle
                click(searchHint)
                type("lederrüstung")
                waitForText("Vergleichen: Lederrüstung")
                click("Vergleichen: Lederrüstung")
                waitForText("1 Eintrag im Vergleich")

                // 2. Second search term "panzer": add Kettenpanzer and Schuppenpanzer
                click("Leeren")
                frames()
                click(searchHint)
                type("panzer")
                waitForText("Vergleichen: Kettenpanzer")
                click("Vergleichen: Kettenpanzer")
                waitForText("2 Einträge im Vergleich")

                waitForText("Vergleichen: Schuppenpanzer")
                click("Vergleichen: Schuppenpanzer")
                waitForText("3 Einträge im Vergleich")

                // 3. Expand floating dock & click "Jetzt vergleichen"
                click("3 Einträge im Vergleich")
                waitForText("Jetzt vergleichen")
                frames()
                click("Jetzt vergleichen")

                // 4. Verify all 3 columns appear in the matrix
                waitForText("Vergleich")
                waitForText("Lederrüstung")
                waitForText("Kettenpanzer")
                waitForText("Schuppenpanzer")
                waitForText("GES: +2")

                // 5. Switch Vergleichsbasis to column 2 (Kettenpanzer)
                click("Vergleichsbasis", index = 1)
                frames()

                // 6. Toggle "Nur Unterschiede"
                click("Nur Unterschiede")
                frames()

                // 7. Step GES modifier + (from +2 to +3) and verify effective AC updates
                click("+")
                waitForText("GES: +3")
                // Lederrüstung (11 + GES) -> RK 14 at GES +3
                waitFor("Lederrüstung AC updated to RK 14") {
                    labels.any { it.contains("RK 14") }
                }
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }

    @Test
    fun comparisonPopoutScreenLiveSyncsAndDetachesWhenSyncDisabled() {
        val projectDir = tempFolder.newFolder("geizhals-popout-project")
        val leather = DefaultItems.examples.first { it.name == "Lederrüstung" }
        val chain = DefaultItems.examples.first { it.name == "Kettenpanzer" }
        val scale = DefaultItems.examples.first { it.name == "Schuppenpanzer" }
        val dagger = DefaultItems.examples.first { it.name == "Dolch" }

        // Pre-populate 2 items in the store
        CompendiumComparisonStore.add(projectDir.absolutePath, CompendiumCompareKind.ITEM, CompendiumEntryKey(true, leather.id))
        CompendiumComparisonStore.add(projectDir.absolutePath, CompendiumCompareKind.ITEM, CompendiumEntryKey(true, chain.id))

        try {
            UiDriver.run(
                width = 1280,
                height = 820,
                content = {
                    ComparisonPopoutScreen(
                        request = ComparisonPopoutRequest(
                            kind = CompendiumCompareKind.ITEM,
                            projectPath = projectDir.absolutePath,
                            isGlobalOnly = false,
                        ),
                        onClose = {},
                    )
                },
            ) {
                waitForText("Lederrüstung")
                waitForText("Kettenpanzer")
                assertFalse(isShown("Schuppenpanzer"))

                // While popout is live-synced, toggling a 3rd item in store updates popout live!
                CompendiumComparisonStore.toggle(projectDir.absolutePath, CompendiumCompareKind.ITEM, CompendiumEntryKey(true, scale.id))
                waitForText("Schuppenpanzer")

                // Turn off "Mit Vergleichsliste synchronisieren" -> freezes popout as independent snapshot
                click("Mit Vergleichsliste synchronisieren")
                frames()

                // Adding a 4th item to the store MUST NOT appear in the detached popout!
                CompendiumComparisonStore.toggle(projectDir.absolutePath, CompendiumCompareKind.ITEM, CompendiumEntryKey(true, dagger.id))
                frames(12)
                assertTrue(isShown("Schuppenpanzer"))
                assertFalse("Detached popout must not pick up new store items", isShown("Dolch"))
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }
}
