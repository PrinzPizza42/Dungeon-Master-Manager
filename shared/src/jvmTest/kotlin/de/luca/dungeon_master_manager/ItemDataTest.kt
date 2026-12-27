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
}
