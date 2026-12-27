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

class SpellDataTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun upgradesOldDatabaseContainingOnlyEntityTable() {
        val projectDir = tempFolder.newFolder("old-project")
        val dbFile = File(projectDir, ".entities.db")

        // Create an old database with only an Entity table and one entity row
        val rawDriver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
        rawDriver.execute(
            null,
            """
            CREATE TABLE Entity (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                type TEXT NOT NULL,
                color TEXT,
                notesFilePath TEXT
            );
            """.trimIndent(),
            0,
        )
        rawDriver.execute(
            null,
            "INSERT INTO Entity(id, name, type) VALUES ('e1', 'Old Goblin', 'Monster');",
            0,
        )
        rawDriver.close()

        val upgradedDb = DatabaseHelper.getProjectDatabase(projectDir.absolutePath)
        try {
            val entities = upgradedDb.entityQueries.selectAll().executeAsList()
            assertEquals(1, entities.size)
            assertEquals("Old Goblin", entities[0].name)

            val spell = DefaultSpells.examples.first { it.name == "Feuerball" }
            upgradedDb.insertSpellRecord(spell)
            val loaded = upgradedDb.spellQueries.selectById(spell.id).executeAsOne().toRecord()
            assertEquals("Feuerball", loaded.name)
            assertEquals(3, loaded.level)
            assertEquals(SpellSchool.EVOCATION, loaded.school)
            assertEquals(listOf(DiceTerm(8, 6)), loaded.damageProfile.components[0].dice)
        } finally {
            DatabaseHelper.closeProjectDatabase(projectDir.absolutePath)
        }
    }

    @Test
    fun roundTripsFullSpellRecordThroughSqlDelight() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        AppDatabase.Schema.create(driver)
        val db = AppDatabase(driver)

        val record = SpellRecord(
            id = "custom-1",
            name = "Eismesser",
            level = 1,
            school = SpellSchool.CONJURATION,
            castingTime = "1 Aktion",
            range = "18 m",
            componentV = false,
            componentS = true,
            componentM = true,
            materialDetails = "Ein Tropfen Wasser",
            duration = "Unmittelbar",
            isConcentration = true,
            isRitual = true,
            classes = listOf("Druide", "Magier"),
            tags = listOf("Kälte", "Fläche"),
            attackOrSave = "GES-RW",
            damageProfile = DamageProfile(
                listOf(
                    DamageComponent(dice = listOf(DiceTerm(1, 10)), type = DamageType.PIERCING),
                    DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.COLD, condition = "Explosion"),
                )
            ),
            description = "Ein scharfer Eissplitter.",
            higherLevels = "+1W6 Kälte pro Grad.",
            source = "Homebrew",
            isFavorite = true,
            lastViewedAt = 123456L,
        )

        db.insertSpellRecord(record)
        val loaded = db.spellQueries.selectById("custom-1").executeAsOne().toRecord()
        assertEquals(record, loaded)

        db.spellQueries.updateFavorite(0L, "custom-1")
        assertFalse(db.spellQueries.selectById("custom-1").executeAsOne().toRecord().isFavorite)

        db.spellQueries.updateLastViewed(999999L, "custom-1")
        assertEquals(999999L, db.spellQueries.selectById("custom-1").executeAsOne().toRecord().lastViewedAt)
        driver.close()
    }

    @Test
    fun seedsTwelveSpellsOnceAndDoesNotReseedAfterDeletion() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        AppDatabase.Schema.create(driver)
        val db = AppDatabase(driver)
        val marker = File(tempFolder.root, ".spells-seeded")

        DefaultSpells.seedDefaultSpellsIfNeeded(db, marker)
        assertTrue(marker.exists())
        val firstRun = db.spellQueries.selectAll().executeAsList()
        assertEquals(12, firstRun.size)

        // User deletes all spells; second run must NOT re-seed them
        firstRun.forEach { db.spellQueries.deleteSpell(it.id) }
        assertEquals(0, db.spellQueries.selectAll().executeAsList().size)

        DefaultSpells.seedDefaultSpellsIfNeeded(db, marker)
        assertEquals(0, db.spellQueries.selectAll().executeAsList().size)
        driver.close()
    }
}
