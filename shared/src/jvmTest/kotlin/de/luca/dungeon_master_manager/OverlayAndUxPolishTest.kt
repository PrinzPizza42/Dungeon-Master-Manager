package de.luca.dungeon_master_manager

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.compendium.SpellRecord
import de.luca.dungeon_master_manager.data.compendium.SpellSchool
import de.luca.dungeon_master_manager.data.compendium.insertSpellRecord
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

class OverlayAndUxPolishTest {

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
    fun topbarRemainsClickableWhileSpellOverlayIsOpenAndHeaderSortAndSourceToggleWork() {
        val projectDir = tempFolder.newFolder("overlay-polish-project")
        val db = DatabaseHelper.getProjectDatabase(projectDir.absolutePath)
        db.insertSpellRecord(
            SpellRecord(
                id = "phb-test-spell",
                name = "Arkane Quelle",
                level = 2,
                school = SpellSchool.DIVINATION,
                castingTime = "1 Aktion",
                range = "18 m",
                componentV = true,
                componentS = true,
                duration = "1 Minute",
                description = "Testzauber mit Quellenangabe.",
                source = "PHB",
            )
        )

        try {
            var topbarClicked = false
            UiDriver.run(
                width = 1280,
                height = 820,
                content = {
                    var status by remember { mutableStateOf("Idle") }
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.fillMaxWidth().height(38.dp)) {
                            Button(
                                onClick = {
                                    topbarClicked = true
                                    status = "TopbarClicked"
                                }
                            ) {
                                Text("TopbarAction")
                            }
                            Text(status)
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            SpellManagerDialog(
                                projectPath = projectDir.absolutePath,
                                isGlobalOnly = false,
                                onDismiss = {},
                            )
                        }
                    }
                },
            ) {
                waitForText("Arkane Quelle")

                // 1. Topbar button strictly above GrimoireModalOverlay must still be clickable
                click("TopbarAction")
                waitForText("TopbarClicked")
                assertTrue(topbarClicked)

                // 2. Switch to LIST view and click Name header twice to flip ascending <-> descending
                click("Liste")
                waitForText("Merkmale")
                click("Name")
                waitForText("Name ▲")
                click("Name ▲")
                waitForText("Name ▼")

                // 3. Export hides source by default and includes it after opting in
                click("Split")
                click("Alle ▾")
                click("Kampagne")
                waitForText("Arkane Quelle")
                click("Arkane Quelle")
                waitForText("Testzauber mit Quellenangabe.")
                click("Exportieren")
                waitForText("Spieler-Export")
                waitForText("Verschlüsselten Code kopieren")
                click("Zwischenablage")
                waitFor("Markdown export preview") {
                    labels.any { it.contains("## Arkane Quelle") }
                }
                assertFalse(
                    "Source PHB must be omitted from export preview by default!",
                    labels.any { it.contains("## Arkane Quelle") && it.contains("PHB") },
                )

                click("Quelle einbeziehen")
                waitFor("source PHB in export preview") {
                    labels.any { it.contains("## Arkane Quelle") && it.contains("PHB") }
                }
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }
}
