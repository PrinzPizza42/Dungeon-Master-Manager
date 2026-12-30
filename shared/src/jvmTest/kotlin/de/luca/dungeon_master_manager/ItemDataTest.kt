package de.luca.dungeon_master_manager

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.database.AppDatabase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ItemDataTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun upgradesOldDatabaseWithOnlyEntityTable() {
        val projectDir = tempFolder.newFolder("old-item-project")
        val dbFile = File(projectDir, ".entities.db")

        val rawDriver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
        rawDriver.execute(
            null,
            "CREATE TABLE Entity (id TEXT PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, color TEXT, notesFilePath TEXT);",
            0,
        )
        rawDriver.execute(null, "INSERT INTO Entity(id, name, type) VALUES ('e1', 'Tavern Keeper', 'NPC');", 0)
        rawDriver.close()

        val db = DatabaseHelper.getProjectDatabase(projectDir.absolutePath)
        try {
            assertEquals("Tavern Keeper", db.entityQueries.selectAll().executeAsOne().name)
            val flammenzunge = DefaultItems.examples.first { it.name.contains("Flammenzunge") }
            db.insertItemRecord(flammenzunge)
            val loaded = db.itemQueries.selectById(flammenzunge.id).executeAsOne().toRecord()
            assertEquals(flammenzunge, loaded)
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }

    @Test
    fun formatsArmorClassFormulasCorrectly() {
        assertEquals("11 + GES", ArmorStats(11, addsDex = true).formatAc("GES", "max."))
        assertEquals("12 + GES (max. +2)", ArmorStats(12, addsDex = true, maxDexBonus = 2).formatAc("GES", "max."))
        assertEquals("18", ArmorStats(18, addsDex = false).formatAc("GES", "max."))
        assertEquals("+2", ArmorStats(2, isAcBonus = true).formatAc("GES", "max."))
        assertEquals("19", ArmorStats(18, addsDex = false, magicAcBonus = 1).formatAc("GES", "max."))
    }

    @Test
    fun ordersCurrencyByTotalCopper() {
        val club = ItemCost(1, ItemCurrency.SP)
        val dagger = ItemCost(2, ItemCurrency.GP)
        val plate = ItemCost(1500, ItemCurrency.GP)
        val plat = ItemCost(200, ItemCurrency.PP)

        assertTrue(club.totalCopper < dagger.totalCopper)
        assertTrue(dagger.totalCopper < plate.totalCopper)
        assertTrue(plate.totalCopper < plat.totalCopper)
    }

    @Test
    fun supportsDecimalAndMultiCurrencyCostsAndLegacyMigration() {
        val tenAndHalf = ItemCost(10.5, ItemCurrency.GP)
        assertEquals(1050L, tenAndHalf.totalCopper)
        assertTrue(ItemCost(10, ItemCurrency.GP).totalCopper < tenAndHalf.totalCopper)
        assertTrue(tenAndHalf.totalCopper < ItemCost(11, ItemCurrency.GP).totalCopper)
        assertEquals("10,5 Gold", tenAndHalf.formatEntries(java.util.Locale.GERMAN) { if (it == "GP") "Gold" else it })

        val mixed = ItemCost(listOf(CurrencyAmount(10.0, "GP"), CurrencyAmount(5.0, "CP")))
        assertEquals(1005L, mixed.totalCopper)
        assertEquals(
            "10 Gold, 5 Kupfer",
            mixed.formatEntries(java.util.Locale.GERMAN) {
                when (it) {
                    "GP" -> "Gold"
                    "CP" -> "Kupfer"
                    else -> it
                }
            },
        )
        assertEquals("10 GP, 5 CP", mixed.formatEntries(java.util.Locale.ENGLISH) { it })

        // Verify old DB without costJson upgrades cleanly and reads legacy (50, "GP")
        val oldDbFile = File(tempFolder.root, "legacy_items.db")
        val rawDriver = JdbcSqliteDriver("jdbc:sqlite:${oldDbFile.absolutePath}")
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
        rawDriver.execute(
            null,
            "INSERT INTO Item(id, name, costAmount, costCurrency) VALUES ('legacy-1', 'Old Sword', 50, 'GP');",
            0,
        )
        rawDriver.close()

        val projDir = tempFolder.newFolder("legacy-cost-proj")
        oldDbFile.copyTo(File(projDir, ".entities.db"), overwrite = true)
        val projDb = de.luca.dungeon_master_manager.data.DatabaseHelper.getProjectDatabase(projDir.absolutePath)
        try {
            val loaded = projDb.itemQueries.selectById("legacy-1").executeAsOne().toRecord()
            assertEquals(5000L, loaded.cost?.totalCopper)
            assertEquals(listOf(CurrencyAmount(50.0, "GP")), loaded.cost?.entries)

            // Updating with mixed cost round-trips cleanly via costJson
            projDb.updateItemRecord(loaded.copy(cost = mixed))
            val reloaded = projDb.itemQueries.selectById("legacy-1").executeAsOne().toRecord()
            assertEquals(1005L, reloaded.cost?.totalCopper)
            assertEquals(mixed.entries, reloaded.cost?.entries)
        } finally {
            de.luca.dungeon_master_manager.data.DatabaseHelper.closeProjectDatabase(projDir.absolutePath)
        }
    }

    @Test
    fun seedsTwentySixItemsOnceAndRespectsMarker() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        AppDatabase.Schema.create(driver)
        val db = AppDatabase(driver)
        val marker = File(tempFolder.root, ".items-seeded")

        DefaultItems.seedDefaultItemsIfNeeded(db, marker)
        assertTrue(marker.exists())
        val firstRun = db.itemQueries.selectAll().executeAsList()
        assertEquals(26, firstRun.size)

        firstRun.forEach { db.itemQueries.deleteItem(it.id) }
        DefaultItems.seedDefaultItemsIfNeeded(db, marker)
        assertEquals(0, db.itemQueries.selectAll().executeAsList().size)
        driver.close()
    }

    @Test
    fun persistsConsumableEffectAndHiddenEffectDescriptionAndMigratesOldDb() {
        val oldDbFile = File(tempFolder.root, "legacy_no_consumable.db")
        val rawDriver = JdbcSqliteDriver("jdbc:sqlite:${oldDbFile.absolutePath}")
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
                dmNotes TEXT, source TEXT, isFavorite INTEGER NOT NULL DEFAULT 0, lastViewedAt INTEGER NOT NULL DEFAULT 0,
                costJson TEXT, systemPack TEXT NOT NULL DEFAULT 'dnd5e', imageFilePath TEXT
            );
            """.trimIndent(),
            0,
        )
        rawDriver.execute(null, "INSERT INTO Item(id, name, category) VALUES ('old-pot', 'Alter Trank', 'CONSUMABLE');", 0)
        rawDriver.close()

        val projDir = tempFolder.newFolder("consumable-proj")
        oldDbFile.copyTo(File(projDir, ".entities.db"), overwrite = true)
        val db = DatabaseHelper.getProjectDatabase(projDir.absolutePath)
        try {
            val oldLoaded = db.itemQueries.selectById("old-pot").executeAsOne().toRecord()
            assertNull(oldLoaded.consumableEffect)
            assertNull(oldLoaded.hiddenEffectDescription)

            val potion = DefaultItems.examples.first { it.id == "seed-item-healing-potion" }
            db.insertItemRecord(potion)
            val loaded = db.itemQueries.selectById(potion.id).executeAsOne().toRecord()
            assertEquals(potion, loaded)
            assertNull(loaded.weaponStats)
            assertNotNull(loaded.consumableEffect)
            assertEquals("Trinkt man sie als Aktion, heilt man 2W4 + 2 Trefferpunkte.", loaded.hiddenEffectDescription)

            val updated = loaded.copy(hiddenEffectDescription = "Heilt 4W4 + 4 TP.")
            db.updateItemRecord(updated)
            assertEquals("Heilt 4W4 + 4 TP.", db.itemQueries.selectById(potion.id).executeAsOne().toRecord().hiddenEffectDescription)
        } finally {
            DatabaseHelper.closeProjectDatabase(projDir.absolutePath)
        }
    }
}
