package de.luca.dungeon_master_manager

import androidx.compose.runtime.CompositionLocalProvider
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.LocalWorldSettings
import de.luca.dungeon_master_manager.data.WorldPresets
import de.luca.dungeon_master_manager.data.WorldSettings
import de.luca.dungeon_master_manager.data.compendium.toRecord
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.CampaignWorldSettingsDialog
import de.luca.dungeon_master_manager.ui.compendium.ItemManagerDialog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WorldCustomizationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
    fun upgradesLegacyDbWithoutSystemPackColumn() {
        val projDir = tempFolder.newFolder("legacy-pack-proj")
        val dbFile = File(projDir, ".entities.db")
        val rawDriver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
        rawDriver.execute(
            null,
            """
            CREATE TABLE Spell (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, level INTEGER NOT NULL DEFAULT 0,
                school TEXT NOT NULL DEFAULT 'EVOCATION', castingTime TEXT NOT NULL DEFAULT '',
                spellRange TEXT NOT NULL DEFAULT '', componentV INTEGER NOT NULL DEFAULT 0,
                componentS INTEGER NOT NULL DEFAULT 0, componentM INTEGER NOT NULL DEFAULT 0,
                materialDetails TEXT, duration TEXT NOT NULL DEFAULT '',
                isConcentration INTEGER NOT NULL DEFAULT 0, isRitual INTEGER NOT NULL DEFAULT 0,
                classesJson TEXT NOT NULL DEFAULT '[]', tagsJson TEXT NOT NULL DEFAULT '[]',
                attackOrSave TEXT, damageProfileJson TEXT NOT NULL DEFAULT '{}',
                description TEXT NOT NULL DEFAULT '', higherLevels TEXT, source TEXT,
                isFavorite INTEGER NOT NULL DEFAULT 0, lastViewedAt INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent(),
            0,
        )
        rawDriver.execute(
            null,
            """
            CREATE TABLE Item (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, category TEXT NOT NULL DEFAULT 'GEAR',
                subCategory TEXT, rarity TEXT NOT NULL DEFAULT 'COMMON',
                isMagical INTEGER NOT NULL DEFAULT 0, requiresAttunement INTEGER NOT NULL DEFAULT 0,
                attunementRequirement TEXT, costAmount INTEGER, costCurrency TEXT,
                weightLb REAL, tagsJson TEXT NOT NULL DEFAULT '[]',
                weaponStatsJson TEXT, armorStatsJson TEXT, description TEXT NOT NULL DEFAULT '',
                dmNotes TEXT, source TEXT, isFavorite INTEGER NOT NULL DEFAULT 0, lastViewedAt INTEGER NOT NULL DEFAULT 0
            );
            """.trimIndent(),
            0,
        )
        rawDriver.execute(null, "INSERT INTO Spell(id, name) VALUES ('old-sp', 'Alte Flamme');", 0)
        rawDriver.execute(null, "INSERT INTO Item(id, name) VALUES ('old-it', 'Altes Schwert');", 0)
        rawDriver.close()

        val upgraded = DatabaseHelper.getProjectDatabase(projDir.absolutePath)
        try {
            val spell = upgraded.spellQueries.selectById("old-sp").executeAsOne().toRecord()
            val item = upgraded.itemQueries.selectById("old-it").executeAsOne().toRecord()
            assertEquals("dnd5e", spell.systemPack)
            assertEquals("dnd5e", item.systemPack)
        } finally {
            DatabaseHelper.closeProjectDatabase(projDir.absolutePath)
        }
    }

    @Test
    fun cyberpunkPresetFiltersGlobalItemsToCyberpunkPack() {
        val projDir = tempFolder.newFolder("cp-pack-proj")
        try {
            UiDriver.run(
                width = 1280,
                height = 820,
                content = {
                    CompositionLocalProvider(LocalWorldSettings provides WorldPresets.cyberpunk()) {
                        ItemManagerDialog(
                            projectPath = projDir.absolutePath,
                            isGlobalOnly = true,
                            onDismiss = {},
                        )
                    }
                },
            ) {
                waitForText("NetWatch Netdriver Mk.5")
                assertFalse("D&D item Kettenpanzer should be hidden in Cyberpunk preset", isShown("Kettenpanzer"))
            }
        } finally {
            DatabaseHelper.closeProjectDatabase(projDir.absolutePath)
        }
    }

    @Test
    fun worldSettingsDialogAddsCustomDamageTypeAndSaves() {
        var saved: WorldSettings? = null
        UiDriver.run(
            width = 1280,
            height = 860,
            content = {
                CampaignWorldSettingsDialog(
                    initialSettings = WorldPresets.dnd5e(),
                    onSave = { saved = it },
                    onDismiss = {},
                )
            },
        ) {
            waitForText("Schadensarten")
            click("Schadensarten")
            waitForText("Neuer Eintrag")
            click("Neuer Eintrag")
            type("Seelenbrand")
            click("+")
            waitForText("Seelenbrand")
            click("Speichern")
            waitFor("world settings saved") { saved != null }
        }
        assertNotNull(saved)
        assertTrue(saved!!.damageTypes.any { it.name == "Seelenbrand" })
    }
}
