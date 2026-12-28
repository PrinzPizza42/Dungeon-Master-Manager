package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.compendium.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CompendiumExportTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sampleSpells = listOf(
        DefaultSpells.examples.first { it.name == "Feuerball" },
        DefaultSpells.examples.first { it.name == "Magie entdecken" }.copy(
            description = "Nimmt Magie mit Umlauten äöüß und Symbolen ✦ 🔥 wahr."
        ),
    )

    @Test
    fun formatsSpellsForDiscordPlainTextAndMarkdown() {
        val cards = sampleSpells.map { it.toExportableCard(useGerman = true) }

        val discord = formatCardsAsText(cards, TextExportFormat.DISCORD)
        assertTrue(discord.contains("**__Feuerball__**"))
        assertTrue(discord.contains("`[Konzentration]`"))
        assertTrue(discord.contains("`[Ritual]`"))
        assertTrue(discord.contains("8W6"))
        assertTrue(discord.contains("Auf höheren Graden"))

        val plain = formatCardsAsText(cards, TextExportFormat.PLAIN_TEXT)
        assertTrue(plain.contains("FEUERBALL"))
        assertTrue(plain.contains("MAGIE ENTDECKEN"))

        val md = formatCardsAsText(cards, TextExportFormat.MARKDOWN)
        assertTrue(md.contains("## Feuerball"))
        assertTrue(md.contains("### Auf höheren Graden"))
    }

    @Test
    fun exportsRealPdfsForAllLayoutsAndSanitizesEmojiAndUmlauts() = runBlocking {
        val cards = sampleSpells.map { it.toExportableCard(useGerman = true) }

        for (layout in PdfExportLayout.entries) {
            for (printerFriendly in listOf(true, false)) {
                val outFile = File(tempFolder.root, "spells_${layout.name}_$printerFriendly.pdf")
                CompendiumPdfExporter.writeCardsPdf(
                    cards = cards,
                    targetFile = outFile,
                    options = PdfExportOptions(layout = layout, printerFriendly = printerFriendly),
                )
                assertTrue(outFile.exists())
                assertTrue(outFile.length() > 500L)

                Loader.loadPDF(outFile).use { doc ->
                    assertTrue(doc.numberOfPages >= 1)
                    val text = PDFTextStripper().getText(doc)
                    assertTrue("Missing Feuerball in $layout", text.contains("Feuerball"))
                    assertTrue("Missing Magie entdecken in $layout", text.contains("Magie entdecken"))
                    assertTrue("Missing umlauts in $layout", text.contains("äöüß"))
                }
            }
        }
    }

    @Test
    fun exportsSpellsToJsonAndRoundTrips() {
        val jsonText = exportSpellsToJson(sampleSpells)
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<List<SpellRecord>>(jsonText)
        assertEquals(sampleSpells.size, decoded.size)
        assertEquals("Feuerball", decoded[0].name)
        assertEquals(listOf(DiceTerm(8, 6)), decoded[0].damageProfile.components[0].dice)
    }

    @Test
    fun itemExportHidesDmNotesByDefaultAndIncludesWhenOptedIn() = runBlocking {
        val flammenzunge = DefaultItems.examples.first { it.name.contains("Flammenzunge") }
        val kettenpanzer = DefaultItems.examples.first { it.name == "Kettenpanzer" }
        val heiltrank = DefaultItems.examples.first { it.name == "Heiltrank" }
        val secretWord = "Ignis"

        val hiddenCards = listOf(flammenzunge, kettenpanzer, heiltrank).map {
            it.toExportableCard(useGerman = true, includeDmNotes = false)
        }
        assertFalse(formatCardsAsText(hiddenCards, TextExportFormat.DISCORD).contains(secretWord))
        assertFalse(formatCardsAsText(hiddenCards, TextExportFormat.PLAIN_TEXT).contains(secretWord))
        assertFalse(formatCardsAsText(hiddenCards, TextExportFormat.MARKDOWN).contains(secretWord))

        val hiddenPdf = File(tempFolder.root, "items_hidden.pdf")
        CompendiumPdfExporter.writeCardsPdf(hiddenCards, hiddenPdf, PdfExportOptions(PdfExportLayout.CARDS_2X2, true))
        Loader.loadPDF(hiddenPdf).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("Flammenzunge"))
            assertTrue(text.contains("Kettenpanzer"))
            assertTrue(text.contains("Heiltrank"))
            assertFalse("Secret DM note leaked into PDF!", text.contains(secretWord))
        }

        val revealedCard = flammenzunge.toExportableCard(useGerman = true, includeDmNotes = true)
        assertTrue(formatCardsAsText(listOf(revealedCard), TextExportFormat.DISCORD).contains(secretWord))
        assertFalse(exportItemsToJson(listOf(flammenzunge), includeDmNotes = false).contains(secretWord))
        assertTrue(exportItemsToJson(listOf(flammenzunge), includeDmNotes = true).contains(secretWord))
    }

    @Test
    fun exportOmitsSourceByDefaultAndIncludesWhenOptedIn() = runBlocking {
        val spell = sampleSpells.first().copy(source = "PHB")
        val item = DefaultItems.examples.first { it.name == "Kettenpanzer" }.copy(source = "DMG")

        val defaultCards = listOf(
            spell.toExportableCard(useGerman = true),
            item.toExportableCard(useGerman = true),
        )
        for (format in TextExportFormat.entries) {
            val text = formatCardsAsText(defaultCards, format)
            assertFalse("Spell source PHB leaked in $format", text.contains("PHB"))
            assertFalse("Item source DMG leaked in $format", text.contains("DMG"))
        }
        val defaultPdf = File(tempFolder.root, "no_source.pdf")
        CompendiumPdfExporter.writeCardsPdf(defaultCards, defaultPdf, PdfExportOptions(PdfExportLayout.HANDOUT_A4, true))
        Loader.loadPDF(defaultPdf).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertFalse("Spell source PHB leaked in PDF", text.contains("PHB"))
            assertFalse("Item source DMG leaked in PDF", text.contains("DMG"))
        }

        val withSourceCards = listOf(
            spell.toExportableCard(useGerman = true, includeSource = true),
            item.toExportableCard(useGerman = true, includeSource = true),
        )
        val mdWithSource = formatCardsAsText(withSourceCards, TextExportFormat.MARKDOWN)
        assertTrue(mdWithSource.contains("PHB"))
        assertTrue(mdWithSource.contains("DMG"))
        val withSourcePdf = File(tempFolder.root, "with_source.pdf")
        CompendiumPdfExporter.writeCardsPdf(withSourceCards, withSourcePdf, PdfExportOptions(PdfExportLayout.HANDOUT_A4, true))
        Loader.loadPDF(withSourcePdf).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("PHB"))
            assertTrue(text.contains("DMG"))
        }
    }
}
