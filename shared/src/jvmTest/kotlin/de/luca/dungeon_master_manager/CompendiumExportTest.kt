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

    @Test
    fun itemExportSupportsHidingPricesPotionEffectsAndUnidentifiedCoverName() {
        val potion = DefaultItems.examples.first { it.name == "Heiltrank" }.copy(
            cost = ItemCost(50, ItemCurrency.GP),
            description = "Heilt 2W4+2 Trefferpunkte.",
            hiddenEffectDescription = null,
            dmNotes = "Secret DM note",
        )
        val sword = DefaultItems.examples.first { it.name.contains("Flammenzunge") }.copy(
            cost = ItemCost(2500, ItemCurrency.GP),
        )

        // Card hides price and potion effect without affecting weapon description
        val potionCard = potion.toExportableCard(useGerman = true, hidePrice = true, hidePotionEffects = true)
        assertFalse(potionCard.stats.any { it.first == "Kosten" })
        assertFalse(potionCard.bodySections.any { it.second.contains("2W4+2") })
        assertTrue(potionCard.bodySections.any { it.second.contains("Unbekannter Effekt") })

        val swordCard = sword.toExportableCard(useGerman = true, hidePrice = true, hidePotionEffects = true)
        assertFalse(swordCard.stats.any { it.first == "Kosten" })
        assertTrue(swordCard.bodySections.any { it.second.isNotBlank() && !it.second.contains("Unbekannter Effekt") })

        // Single-item JSON export with cover name emits Player-Manager-compatible flags
        val singleJson = exportItemsToJson(
            listOf(potion),
            ItemJsonExportOptions(
                includeDmNotes = false,
                hidePrices = true,
                hidePotionEffects = true,
                unidentifiedMode = true,
                unidentifiedNameOverride = "Rote Phiole",
            ),
        )
        val singleArr = Json.parseToJsonElement(singleJson) as kotlinx.serialization.json.JsonArray
        val obj = singleArr[0] as kotlinx.serialization.json.JsonObject
        assertEquals("false", obj["priceRevealed"].toString())
        assertEquals("true", obj["effectHidden"].toString())
        assertEquals("\"Heilt 2W4+2 Trefferpunkte.\"", obj["hiddenEffectDescription"].toString())
        assertEquals("\"\"", obj["description"].toString())
        assertEquals("true", obj["isUnidentified"].toString())
        assertEquals("\"Rote Phiole\"", obj["unidentifiedName"].toString())
        assertFalse(singleJson.contains("Secret DM note"))

        // Multi-item mixed export only sets effectHidden=true on CONSUMABLE items and skips single-item cover override
        val mixedJson = exportItemsToJson(
            listOf(sword, potion),
            ItemJsonExportOptions(
                includeDmNotes = false,
                hidePrices = true,
                hidePotionEffects = true,
                unidentifiedMode = true,
                unidentifiedNameOverride = "ShouldNotApplyToMultiple",
            ),
        )
        val mixedArr = Json.parseToJsonElement(mixedJson) as kotlinx.serialization.json.JsonArray
        val swordObj = mixedArr[0] as kotlinx.serialization.json.JsonObject
        val potionObj = mixedArr[1] as kotlinx.serialization.json.JsonObject
        assertEquals("false", swordObj["effectHidden"].toString())
        assertEquals("true", potionObj["effectHidden"].toString())
        assertFalse(mixedJson.contains("ShouldNotApplyToMultiple"))
    }

    @Test
    fun preservesObservableDescriptionAndPromotesLegacyHealingWeaponStats() {
        val separatedPotion = ItemRecord(
            id = "pot-sep",
            name = "Heiltrank",
            category = ItemCategory.CONSUMABLE,
            cost = ItemCost(50, ItemCurrency.GP),
            consumableEffect = DamageProfile(listOf(DamageComponent(listOf(DiceTerm(2, 4)), 2, DamageType.HEALING))),
            description = "Rote Phiole",
            hiddenEffectDescription = "Heilt 2W4+2 TP",
        )
        val sepCard = separatedPotion.toExportableCard(useGerman = true, hidePotionEffects = true)
        assertTrue(sepCard.bodySections.any { it.second.contains("Rote Phiole") })
        assertFalse(sepCard.bodySections.any { it.second.contains("Heilt 2W4+2 TP") })
        assertFalse(sepCard.stats.any { it.second.contains("2W4") })
        assertTrue(sepCard.bodySections.any { it.second.contains("Unbekannter Effekt") })

        val sepJson = exportItemsToJson(listOf(separatedPotion), ItemJsonExportOptions(hidePrices = true, hidePotionEffects = true))
        val sepObj = (Json.parseToJsonElement(sepJson) as kotlinx.serialization.json.JsonArray)[0] as kotlinx.serialization.json.JsonObject
        assertEquals("\"Rote Phiole\"", sepObj["description"].toString())
        assertEquals("\"Heilt 2W4+2 TP\"", sepObj["hiddenEffectDescription"].toString())
        assertTrue(sepObj.containsKey("consumableEffect"))
        assertFalse(sepObj.containsKey("weaponStats"))
        assertEquals("true", sepObj["effectHidden"].toString())

        val legacyPotion = ItemRecord(
            id = "pot-leg",
            name = "Alter Heiltrank",
            category = ItemCategory.CONSUMABLE,
            weaponStats = WeaponStats(
                damage = DamageProfile(listOf(DamageComponent(listOf(DiceTerm(2, 4)), 2, DamageType.HEALING))),
            ),
            description = "Heilt 2W4+2 TP",
        )
        val legJson = exportItemsToJson(listOf(legacyPotion), ItemJsonExportOptions(hidePotionEffects = true))
        val legObj = (Json.parseToJsonElement(legJson) as kotlinx.serialization.json.JsonArray)[0] as kotlinx.serialization.json.JsonObject
        assertTrue(legObj.containsKey("consumableEffect"))
        assertFalse(legObj.containsKey("weaponStats"))

        val alchemistFire = ItemRecord(
            id = "alch-fire",
            name = "Alchemistenfeuer",
            category = ItemCategory.CONSUMABLE,
            weaponStats = WeaponStats(
                damage = DamageProfile(listOf(DamageComponent(listOf(DiceTerm(1, 4)), 0, DamageType.FIRE))),
                normalRangeMeters = 6,
            ),
            description = "Brennt weiter.",
        )
        val fireJson = exportItemsToJson(listOf(alchemistFire), ItemJsonExportOptions(hidePotionEffects = false))
        val fireObj = (Json.parseToJsonElement(fireJson) as kotlinx.serialization.json.JsonArray)[0] as kotlinx.serialization.json.JsonObject
        assertTrue(fireObj.containsKey("weaponStats"))
        assertFalse(fireObj.containsKey("consumableEffect"))
    }

    @Test
    fun exportsItemsAndSpellsAsSpoilerFreeDnd2EncryptedCodesWithThumbnails() {
        val secretImg = File(tempFolder.root, "toedliches_gift_vial.png")
        val img = java.awt.image.BufferedImage(80, 80, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = java.awt.Color(180, 40, 40, 255)
        g.fillRect(0, 0, 80, 80)
        g.dispose()
        javax.imageio.ImageIO.write(img, "png", secretImg)

        val potion = ItemRecord(
            id = "enc-pot-1",
            name = "Gift des Assassinen",
            category = ItemCategory.CONSUMABLE,
            cost = ItemCost(500, ItemCurrency.GP),
            consumableEffect = DamageProfile(listOf(DamageComponent(listOf(DiceTerm(4, 6)), 0, DamageType.POISON))),
            description = "Grüne Phiole",
            hiddenEffectDescription = "4W6 Giftschaden",
            dmNotes = "Secret DM note",
            imageFilePath = secretImg.name,
        )

        val code = exportItemsToEncryptedCode(
            items = listOf(potion),
            options = ItemJsonExportOptions(
                includeDmNotes = false,
                hidePrices = true,
                hidePotionEffects = true,
                unidentifiedMode = true,
                unidentifiedNameOverride = "Grüne Phiole",
            ),
            imageFileResolver = { secretImg },
            includeThumbnails = true,
            useGerman = true,
        )
        assertTrue(code.startsWith("DND2[Grüne Phiole]:"))
        assertFalse(code.contains("Gift des Assassinen"))
        assertFalse(code.contains("500"))
        assertFalse(code.contains("Giftschaden"))
        assertFalse(code.contains("Secret DM note"))
        assertFalse(code.contains("toedliches_gift"))

        val decryptedJson = EncryptedExchangeCodec.decryptToJson(code).getOrThrow()
        val bundle = Json.parseToJsonElement(decryptedJson) as kotlinx.serialization.json.JsonObject
        assertEquals("1", bundle["formatVersion"].toString())
        val itemsArr = bundle["items"] as kotlinx.serialization.json.JsonArray
        val itemObj = itemsArr[0] as kotlinx.serialization.json.JsonObject
        assertEquals("false", itemObj["priceRevealed"].toString())
        assertEquals("true", itemObj["effectHidden"].toString())
        assertEquals("true", itemObj["isUnidentified"].toString())
        assertEquals("\"Grüne Phiole\"", itemObj["unidentifiedName"].toString())
        assertEquals("\"Grüne Phiole\"", itemObj["description"].toString())
        assertEquals("\"4W6 Giftschaden\"", itemObj["hiddenEffectDescription"].toString())
        val thumbs = bundle["inlineThumbnails"] as kotlinx.serialization.json.JsonObject
        assertTrue(thumbs["enc-pot-1"].toString().contains("data:image/"))
        assertFalse(thumbs.toString().contains("toedliches_gift"))

        val spellCode = exportSpellsToEncryptedCode(sampleSpells, includeThumbnails = false, useGerman = true)
        assertTrue(spellCode.startsWith("DND2[2 Zauber]:"))
        assertFalse(spellCode.contains("Feuerball"))
    }
}
