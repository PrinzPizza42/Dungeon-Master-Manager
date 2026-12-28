package de.luca.dungeon_master_manager

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.compendium.CompendiumImageKind
import de.luca.dungeon_master_manager.data.compendium.CompendiumImageStorage
import de.luca.dungeon_master_manager.data.compendium.toExportableCard
import de.luca.dungeon_master_manager.data.compendium.toRecord
import de.luca.dungeon_master_manager.data.compendium.updateItemRecord
import de.luca.dungeon_master_manager.data.compendium.updateSpellRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File

class CompendiumImagesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun upgradesLegacyDbWithoutImageFilePathAndRoundTripsPath() {
        val projDir = tempFolder.newFolder("legacy-img-proj")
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
        rawDriver.execute(null, "INSERT INTO Spell(id, name) VALUES ('sp1', 'Feuerkugel');", 0)
        rawDriver.execute(null, "INSERT INTO Item(id, name) VALUES ('it1', 'Runenschwert');", 0)
        rawDriver.close()

        val upgraded = DatabaseHelper.getProjectDatabase(projDir.absolutePath)
        try {
            val sp = upgraded.spellQueries.selectById("sp1").executeAsOne().toRecord()
            val it = upgraded.itemQueries.selectById("it1").executeAsOne().toRecord()
            assertNull(sp.imageFilePath)
            assertNull(it.imageFilePath)

            upgraded.updateSpellRecord(sp.copy(imageFilePath = "Spells/fireball.png"))
            upgraded.updateItemRecord(it.copy(imageFilePath = "Items/sword.png"))

            assertEquals("Spells/fireball.png", upgraded.spellQueries.selectById("sp1").executeAsOne().toRecord().imageFilePath)
            assertEquals("Items/sword.png", upgraded.itemQueries.selectById("it1").executeAsOne().toRecord().imageFilePath)
        } finally {
            DatabaseHelper.closeProjectDatabase(projDir.absolutePath)
        }
    }

    @Test
    fun savesBufferedImageAtomicallyAndCopiesAcrossScopes() = runBlocking {
        val projDir = tempFolder.newFolder("img-scope-proj")
        val img = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB).apply {
            val g = createGraphics()
            g.color = Color(0xC6, 0x9B, 0x4C)
            g.fillRect(0, 0, 64, 64)
            g.dispose()
        }

        val projRel = CompendiumImageStorage.saveBufferedImage(
            image = img,
            kind = CompendiumImageKind.ITEM,
            isGlobal = false,
            projectPath = projDir.absolutePath,
            baseName = "Golden Shield",
        )
        val projFile = CompendiumImageStorage.resolveImageFile(projRel, isGlobal = false, projectPath = projDir.absolutePath)
        assertNotNull(projFile)
        assertTrue(projFile!!.exists())
        assertTrue(projFile.length() > 0L)

        val globalRel = CompendiumImageStorage.copyImageForScope(
            relPath = projRel,
            kind = CompendiumImageKind.ITEM,
            fromGlobal = false,
            toGlobal = true,
            projectPath = projDir.absolutePath,
        )
        assertNotNull(globalRel)
        val globalFile = CompendiumImageStorage.resolveImageFile(globalRel, isGlobal = true, projectPath = projDir.absolutePath)
        assertNotNull(globalFile)
        assertTrue(globalFile!!.exists())
    }

    @Test
    fun embedsImageInPdfAndSupportsUnidentifiedItemExport() = runBlocking {
        val imgFile = File(tempFolder.root, "fire_orb.png")
        val buffered = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB).apply {
            val g = createGraphics()
            g.color = Color(0xF2, 0x70, 0x38)
            g.fillOval(4, 4, 56, 56)
            g.dispose()
        }
        javax.imageio.ImageIO.write(buffered, "png", imgFile)

        val spell = de.luca.dungeon_master_manager.data.compendium.DefaultSpells.examples
            .first { it.name == "Feuerball" }
            .copy(imageFilePath = imgFile.absolutePath)
        val flammenzunge = de.luca.dungeon_master_manager.data.compendium.DefaultItems.examples
            .first { it.name.contains("Flammenzunge") }
            .copy(imageFilePath = imgFile.absolutePath)

        val cards = listOf(
            spell.toExportableCard(useGerman = true),
            flammenzunge.toExportableCard(useGerman = true, unidentifiedMode = false),
        )

        for (layout in listOf(
            de.luca.dungeon_master_manager.data.compendium.PdfExportLayout.HANDOUT_A4,
            de.luca.dungeon_master_manager.data.compendium.PdfExportLayout.CARDS_2X2,
        )) {
            val outPdf = File(tempFolder.root, "with_img_${layout.name}.pdf")
            de.luca.dungeon_master_manager.data.compendium.CompendiumPdfExporter.writeCardsPdf(
                cards = cards,
                targetFile = outPdf,
                options = de.luca.dungeon_master_manager.data.compendium.PdfExportOptions(
                    layout = layout,
                    printerFriendly = true,
                    includeImages = true,
                ),
            )
            org.apache.pdfbox.Loader.loadPDF(outPdf).use { doc ->
                val page = doc.getPage(0)
                assertTrue("Expected embedded XObject image in $layout", page.resources.xObjectNames.any())
                val text = org.apache.pdfbox.text.PDFTextStripper().getText(doc)
                assertTrue(text.contains("Feuerball"))
                assertTrue(text.contains("Flammenzunge"))
            }
        }

        // Unidentified mode hides magical properties, rarity, attunement, bonuses, source, and DM notes
        val unidCard = flammenzunge.toExportableCard(useGerman = true, unidentifiedMode = true)
        val unidText = de.luca.dungeon_master_manager.data.compendium.formatCardsAsText(
            listOf(unidCard),
            de.luca.dungeon_master_manager.data.compendium.TextExportFormat.MARKDOWN,
        )
        assertTrue(unidText.contains("Flammenzunge"))
        assertTrue(unidText.contains("Gewicht"))
        assertTrue(!unidText.contains("Selten"))
        assertTrue(!unidText.contains("Magisch"))
        assertTrue(!unidText.contains("Einstimmung"))
        assertTrue(!unidText.contains("Ignis"))
        assertTrue(!unidText.contains("2W6"))
    }
}
