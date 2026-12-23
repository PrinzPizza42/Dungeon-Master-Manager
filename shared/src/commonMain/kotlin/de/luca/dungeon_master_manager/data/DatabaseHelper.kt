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
        
        return AppDatabase(driver)
    }
}
