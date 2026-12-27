package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.AppSettings
import de.luca.dungeon_master_manager.data.AppSettingsFile
import de.luca.dungeon_master_manager.data.NotificationCenter
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class AppSettingsFileTest {
    private lateinit var dir: File
    private lateinit var file: File
    private lateinit var backup: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("dmm_settings_test").toFile()
        file = File(dir, "settings.json")
        backup = File(dir, "settings.json.bak")
        clearNotifications()
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
        clearNotifications()
    }

    private fun clearNotifications() =
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }

    @Test
    fun readableSettingsNeedNoBackup() {
        AppSettingsFile(file).write(AppSettings(editorFontSize = 20))
        val settings = AppSettingsFile(file)
        assertEquals(20, settings.read().editorFontSize)
        settings.write(AppSettings(editorFontSize = 21))
        assertEquals(21, AppSettingsFile(file).read().editorFontSize)
        assertFalse(backup.exists())
        assertTrue(NotificationCenter.notifications.value.isEmpty())
    }

    @Test
    fun damagedFileIsReportedAndBackedUpBeforeTheFirstChangeOnly() {
        val damaged = """{ "editorFontSize": 20, "shortcuts": """
        file.writeText(damaged)
        val settings = AppSettingsFile(file)
        assertEquals(AppSettings(), settings.read())
        assertEquals(damaged, file.readText(), "reading must not change the file")
        assertTrue("settings.json.bak" in NotificationCenter.notifications.value.single().message)

        settings.write(AppSettings(editorFontSize = 22))
        settings.write(AppSettings(editorFontSize = 23))
        assertEquals(damaged, backup.readText())
        assertEquals(23, AppSettingsFile(file).read().editorFontSize)
    }

    @Test
    fun damagedFileIsKeptIfTheBackupFails() {
        file.writeText("damaged")
        // A folder with content in place of the backup cannot be replaced, for any user
        File(backup, "content").mkdirs()
        val settings = AppSettingsFile(file)
        settings.read()
        repeat(2) { assertFails { settings.write(AppSettings()) } }
        assertEquals("damaged", file.readText())
    }

    @Test
    fun oldSettingsWithAmbushBonusStillLoad() {
        file.writeText("""{ "editorFontSize": 20, "ambushBonus": 7, "isBatterySaverMode": true }""")
        val settings = AppSettingsFile(file).read()
        assertEquals(20, settings.editorFontSize)
        assertTrue(settings.isBatterySaverMode)
        assertTrue(NotificationCenter.notifications.value.isEmpty())
    }

    @Test
    fun oldSettingsDefaultSmoothScrollingToTrueAndPersistFalse() {
        file.writeText("""{ "editorFontSize": 18 }""")
        val loaded = AppSettingsFile(file).read()
        assertTrue(loaded.isSmoothScrollingEnabled)
        assertTrue(NotificationCenter.notifications.value.isEmpty())

        AppSettingsFile(file).write(loaded.copy(isSmoothScrollingEnabled = false))
        val reloaded = AppSettingsFile(file).read()
        assertFalse(reloaded.isSmoothScrollingEnabled)
    }
}
