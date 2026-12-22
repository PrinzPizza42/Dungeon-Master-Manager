package de.luca.dungeon_master_manager.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The settings on disk. A file that could not be read is never replaced without keeping a backup. */
internal class AppSettingsFile(private val file: File) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val backup = File(file.path + ".bak")
    private var needsBackup = false

    /** Returns the default settings if there is no file or it cannot be read. */
    fun read(): AppSettings {
        if (!file.exists()) return AppSettings()
        return try {
            json.decodeFromString<AppSettings>(file.readText())
        } catch (e: Exception) {
            e.printStackTrace()
            needsBackup = true
            NotificationCenter.error(
                "Einstellungen konnten nicht gelesen werden, es gelten die Standardwerte. " +
                    "Die alte Datei wird vor dem Überschreiben als '${backup.name}' gesichert."
            )
            AppSettings()
        }
    }

    /** Fails without changing the file if a needed backup cannot be made. */
    fun write(settings: AppSettings) {
        file.parentFile.mkdirs()
        if (needsBackup && file.exists()) {
            Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        needsBackup = false
        file.writeTextAtomically(json.encodeToString(settings))
    }
}
