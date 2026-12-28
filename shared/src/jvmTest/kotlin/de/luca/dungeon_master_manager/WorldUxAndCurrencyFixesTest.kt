package de.luca.dungeon_master_manager

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.WindowState
import de.luca.dungeon_master_manager.data.LocalWorldSettings
import de.luca.dungeon_master_manager.data.WorldPresets
import de.luca.dungeon_master_manager.data.WorldSettings
import de.luca.dungeon_master_manager.data.compendium.DefaultItems
import de.luca.dungeon_master_manager.data.compendium.TextExportFormat
import de.luca.dungeon_master_manager.data.compendium.formatCardsAsText
import de.luca.dungeon_master_manager.data.compendium.toExportableCard
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.CampaignWorldSettingsDialog
import de.luca.dungeon_master_manager.ui.compendium.CompendiumExportDialog
import de.luca.dungeon_master_manager.ui.compendium.ItemEditorDialog
import de.luca.dungeon_master_manager.ui.components.EditorUnifiedTopBar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WorldUxAndCurrencyFixesTest {

    private lateinit var previousLanguage: String

    @Before
    fun setUp() {
        previousLanguage = I18n.language.code
        I18n.use("de")
    }

    @After
    fun tearDown() {
        I18n.use(previousLanguage)
    }

    @Test
    fun currencyEditorAddsCustomCurrencyAndDrivesItemEditorDropdown() {
        var savedSettings: WorldSettings? = null

        UiDriver.run(
            width = 1280,
            height = 1400,
            content = {
                var settings by remember { mutableStateOf(WorldPresets.dnd5e()) }
                var showItemEditor by remember { mutableStateOf(false) }

                CompositionLocalProvider(LocalWorldSettings provides settings) {
                    if (!showItemEditor) {
                        CampaignWorldSettingsDialog(
                            initialSettings = settings,
                            onSave = { updated ->
                                settings = updated
                                savedSettings = updated
                                showItemEditor = true
                            },
                            onDismiss = {},
                        )
                    } else {
                        ItemEditorDialog(
                            initialItem = null,
                            initialIsGlobal = false,
                            allowScopeChange = false,
                            onSave = { _, _ -> },
                            onDismiss = {},
                        )
                    }
                }
            },
        ) {
            waitForText("Währungen & Einheiten")
            click("Währungen & Einheiten")
            waitForText("Live-Umrechnungskette")

            // Add custom currency "Taler" ("TL", factor 25)
            // The last "Währungsname", "Kürzel", "Faktor" inputs belong to the "+ Währung hinzufügen" form.
            val nameCount = labels.count { it == "Währungsname" }
            val shortCount = labels.count { it == "Kürzel" }
            click("Währungsname", index = nameCount - 1)
            type("Taler")
            click("Kürzel", index = shortCount - 1)
            type("TL")
            click("Faktor")
            // Replace default "10" with "25"
            type("25")
            click("+ Währung hinzufügen")

            waitFor("TL in conversion chain") {
                labels.any { it.contains("TL") && it.contains("=") }
            }

            click("Speichern")
            waitForText("Neues Item")

            // Open currency dropdown in ItemEditorDialog and verify "Taler (TL)" is present
            click("GM")
            waitForText("Taler (TL)")
        }

        assertNotNull(savedSettings)
        assertTrue(savedSettings!!.currencies.any { it.name == "Taler" && it.shortLabel == "TL" })
    }

    @Test
    fun exportDialogDefaultsToMarkdown() {
        val sample = DefaultItems.examples.first()
        val card = sample.toExportableCard(
            useGerman = true,
            includeDmNotes = false,
            dieLetter = "W",
            damageTypeLabel = { _, custom -> custom ?: "Hieb" },
            scalingLabel = { "" },
            categoryLabel = { "Waffe" },
            rarityLabel = { "Gewöhnlich" },
            currencyLabel = { "GM" },
        )
        val expectedMarkdown = formatCardsAsText(listOf(card), TextExportFormat.MARKDOWN)
        assertTrue(expectedMarkdown.startsWith("## ${sample.name}"))

        UiDriver.run(
            width = 1280,
            height = 820,
            content = {
                CompendiumExportDialog(
                    cards = listOf(card),
                    suggestedFileBaseName = "sample",
                    jsonProvider = { "{}" },
                    onDismiss = {},
                )
            },
        ) {
            waitForText("Spieler-Export")
            assertTrue(
                "CompendiumExportDialog must default to Markdown preview",
                labels.any { it.contains("## ${sample.name}") },
            )
        }
    }

    @Test
    fun liveAccentSwitchAndTopbarWorldButtonWork() {
        var savedAccentHex: String? = null
        var topbarWorldClicked = false
        UiDriver.run(
            width = 1280,
            height = 820,
            content = {
                val ws = remember { WindowState() }
                var showWorld by remember { mutableStateOf(false) }

                EditorUnifiedTopBar(
                    window = null,
                    windowState = ws,
                    projectName = "Testkampagne",
                    tabs = emptyList(),
                    activeTabPath = null,
                    onTabSelect = {},
                    onTabClose = {},
                    onTabPopOut = {},
                    onBack = {},
                    onCloseRequest = {},
                    onOpenWorldSettings = {
                        topbarWorldClicked = true
                        showWorld = true
                    },
                )

                if (showWorld) {
                    CampaignWorldSettingsDialog(
                        initialSettings = WorldPresets.dnd5e(),
                        onSave = { updated ->
                            savedAccentHex = updated.accentColorHex
                            showWorld = false
                        },
                        onDismiss = { showWorld = false },
                    )
                }
            },
        ) {
            waitForText("Testkampagne")
            click(strings.world.dialogTitle)
            waitForText("Kampagnen-Akzentfarbe")
            assertTrue(topbarWorldClicked)

            click("Cyan")
            click("Speichern")
            waitFor("accent saved") { savedAccentHex != null }
        }

        assertEquals("#00D4FF", savedAccentHex)
    }
}
