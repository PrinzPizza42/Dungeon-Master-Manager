package de.luca.dungeon_master_manager.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.luca.dungeon_master_manager.database.AppDatabase
import java.io.File

object DatabaseHelper {
    
    // Global database located in ~/.dungeon-master-manager/.global/entities.db
    val globalDatabase: AppDatabase by lazy {
        ProjectRepository.ensureGlobalDirs()
        val dbFile = File(ProjectRepository.globalDir, "entities.db")
        createDatabase(dbFile)
    }

    private class ProjectDatabase(val driver: SqlDriver, val database: AppDatabase)

    // A map to cache project databases
    private val projectDatabases = java.util.concurrent.ConcurrentHashMap<String, ProjectDatabase>()

    fun getProjectDatabase(projectPath: String): AppDatabase {
        val dbFile = File(projectPath, ".entities.db")
        return projectDatabases.compute(projectPath) { _, cached ->
            if (cached != null && dbFile.exists()) {
                cached
            } else {
                // The project folder was deleted behind our back: start with a fresh database
                cached?.driver?.close()
                val driver = createDriver(dbFile)
                ProjectDatabase(driver, createDatabase(dbFile, driver))
            }
        }!!.database
    }

    /** Must be called before a project folder is deleted. */
    fun closeProjectDatabase(projectPath: String) {
        projectDatabases.remove(projectPath)?.driver?.close()
    }

    private fun createDriver(dbFile: File): SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")

    private fun createDatabase(dbFile: File, driver: SqlDriver = createDriver(dbFile)): AppDatabase {
        // Execute schema if new database
        if (!dbFile.exists() || dbFile.length() == 0L) {
            AppDatabase.Schema.create(driver)
        } else {
            // Check if tables exist
            try {
                driver.executeQuery(null, "SELECT 1 FROM Entity LIMIT 1;", { QueryResult.Unit }, 0)
                // Add columns that databases of earlier app versions do not have yet
                for ((column, type) in listOf("imageFilePath" to "TEXT", "pdfFilePath" to "TEXT", "initiativeBonus" to "INTEGER", "maxHp" to "INTEGER", "armorClass" to "INTEGER", "hp" to "INTEGER", "isDead" to "INTEGER")) {
                    try {
                        driver.executeQuery(null, "SELECT $column FROM Entity LIMIT 1;", { QueryResult.Unit }, 0)
                    } catch (_: Exception) {
                        try {
                            driver.execute(null, "ALTER TABLE Entity ADD COLUMN $column $type;", 0)
                        } catch (_: Exception) {}
                    }
                }
            } catch (e: Exception) {
                // Table doesn't exist, create schema
                AppDatabase.Schema.create(driver)
            }
        }

        // Ensure Spell table exists even for databases created before Spell was added
        driver.execute(
            null,
            """
            CREATE TABLE IF NOT EXISTS Spell (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                level INTEGER NOT NULL DEFAULT 0,
                school TEXT NOT NULL DEFAULT 'EVOCATION',
                castingTime TEXT NOT NULL DEFAULT '',
                spellRange TEXT NOT NULL DEFAULT '',
                componentV INTEGER NOT NULL DEFAULT 0,
                componentS INTEGER NOT NULL DEFAULT 0,
                componentM INTEGER NOT NULL DEFAULT 0,
                materialDetails TEXT,
                duration TEXT NOT NULL DEFAULT '',
                isConcentration INTEGER NOT NULL DEFAULT 0,
                isRitual INTEGER NOT NULL DEFAULT 0,
                classesJson TEXT NOT NULL DEFAULT '[]',
                tagsJson TEXT NOT NULL DEFAULT '[]',
                attackOrSave TEXT,
                damageProfileJson TEXT NOT NULL DEFAULT '{}',
                description TEXT NOT NULL DEFAULT '',
                higherLevels TEXT,
                source TEXT,
                isFavorite INTEGER NOT NULL DEFAULT 0,
                lastViewedAt INTEGER NOT NULL DEFAULT 0,
                systemPack TEXT NOT NULL DEFAULT 'dnd5e',
                imageFilePath TEXT,
                consumableEffectJson TEXT,
                hiddenEffectDescription TEXT
            );
            """.trimIndent(),
            0,
        )

        // Upgrade existing Spell tables lacking newer columns
        for ((column, type) in listOf(
            "systemPack" to "TEXT NOT NULL DEFAULT 'dnd5e'",
            "imageFilePath" to "TEXT",
        )) {
            try {
                driver.executeQuery(null, "SELECT $column FROM Spell LIMIT 1;", { QueryResult.Unit }, 0)
            } catch (_: Exception) {
                try {
                    driver.execute(null, "ALTER TABLE Spell ADD COLUMN $column $type;", 0)
                } catch (_: Exception) {}
            }
        }

        // Ensure Item table exists even for databases created before Item was added
        driver.execute(
            null,
            """
            CREATE TABLE IF NOT EXISTS Item (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT 'GEAR',
                subCategory TEXT,
                rarity TEXT NOT NULL DEFAULT 'COMMON',
                isMagical INTEGER NOT NULL DEFAULT 0,
                requiresAttunement INTEGER NOT NULL DEFAULT 0,
                attunementRequirement TEXT,
                costAmount INTEGER,
                costCurrency TEXT,
                weightLb REAL,
                tagsJson TEXT NOT NULL DEFAULT '[]',
                weaponStatsJson TEXT,
                armorStatsJson TEXT,
                description TEXT NOT NULL DEFAULT '',
                dmNotes TEXT,
                source TEXT,
                isFavorite INTEGER NOT NULL DEFAULT 0,
                lastViewedAt INTEGER NOT NULL DEFAULT 0,
                costJson TEXT,
                systemPack TEXT NOT NULL DEFAULT 'dnd5e',
                imageFilePath TEXT,
                consumableEffectJson TEXT,
                hiddenEffectDescription TEXT
            );
            """.trimIndent(),
            0,
        )

        // Upgrade existing Item tables lacking newer columns
        for ((column, type) in listOf(
            "costJson" to "TEXT",
            "systemPack" to "TEXT NOT NULL DEFAULT 'dnd5e'",
            "imageFilePath" to "TEXT",
            "consumableEffectJson" to "TEXT",
            "hiddenEffectDescription" to "TEXT",
        )) {
            try {
                driver.executeQuery(null, "SELECT $column FROM Item LIMIT 1;", { QueryResult.Unit }, 0)
            } catch (_: Exception) {
                try {
                    driver.execute(null, "ALTER TABLE Item ADD COLUMN $column $type;", 0)
                } catch (_: Exception) {}
            }
        }

        return AppDatabase(driver)
    }
}
