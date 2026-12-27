package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.*
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.cos.COSName
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfEntityLinksTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun saveAndReloadLinksRoundTripsWithCleanFieldText() {
        val file = temp.newFile("sheet.pdf")
        TestPdf.writeSheet(file)

        val link = PdfFieldEntityLink(start = 5, end = 12, entityId = "ent-1", label = "Gundren")
        PdfForm.update(
            file,
            values = mapOf("Notes" to "Meet Gundren in Phandalin"),
            links = mapOf("Notes" to listOf(link))
        )

        PdfForm.open(file).use { form ->
            val layout = form.layout()
            assertEquals("Meet Gundren in Phandalin", layout.fields["Notes"]?.value)
            assertEquals(listOf(link), layout.entityLinks["Notes"])
        }
    }

    @Test
    fun oldPdfWithoutMetadataLoadsWithEmptyLinks() {
        val file = temp.newFile("legacy.pdf")
        TestPdf.writeSheet(file)

        PdfForm.open(file).use { form ->
            assertTrue(form.layout().entityLinks.isEmpty())
        }
    }

    @Test
    fun unknownJsonFieldsInMetadataStillLoad() {
        val file = temp.newFile("future.pdf")
        TestPdf.writeSheet(file)
        PdfForm.update(file, values = mapOf("Notes" to "Gundren"))

        val bytes = file.readBytes()
        Loader.loadPDF(bytes).use { doc ->
            doc.documentCatalog.cosObject.setString(
                COSName.getPDFName(PDF_ENTITY_LINKS_KEY),
                """{"version":2,"futureFlag":true,"fields":{"Notes":[{"start":0,"end":7,"entityId":"e1","label":"Gundren","extra":42}]}}"""
            )
            doc.save(file)
        }

        PdfForm.open(file).use { form ->
            val links = form.layout().entityLinks["Notes"]
            assertEquals(listOf(PdfFieldEntityLink(0, 7, "e1", "Gundren")), links)
        }
    }

    @Test
    fun adjustLinksOnEditShiftsAndDropsBrokenSpans() {
        val link = PdfFieldEntityLink(start = 5, end = 12, entityId = "e1", label = "Gundren")
        // Prefix insert shifts offsets right
        assertEquals(
            listOf(link.copy(start = 8, end = 15)),
            adjustPdfLinksOnEdit("Meet Gundren!", "Oh Meet Gundren!", listOf(link))
        )
        // Prefix delete shifts offsets left
        assertEquals(
            listOf(link.copy(start = 2, end = 9)),
            adjustPdfLinksOnEdit("Meet Gundren!", "t Gundren!", listOf(link))
        )
        // Editing inside the span drops it
        assertTrue(adjustPdfLinksOnEdit("Meet Gundren!", "Meet Guxdren!", listOf(link)).isEmpty())
    }

    @Test
    fun reconcileReanchorsShiftedLinksAndDropsDeletedNames() {
        val links = listOf(
            PdfFieldEntityLink(start = 0, end = 7, entityId = "e1", label = "Gundren"),
            PdfFieldEntityLink(start = 12, end = 19, entityId = "e2", label = "Sildar!")
        )
        val reconciled = reconcilePdfFieldLinks("Met Gundren in town", links)
        assertEquals(listOf(PdfFieldEntityLink(start = 4, end = 11, entityId = "e1", label = "Gundren")), reconciled)
    }

    @Test
    fun convertMarkdownMentionsForPdfReplacesKnownIdsOnly() {
        val (text, links) = convertMarkdownMentionsForPdf(
            "Ask @[id-1] about @[unknown]",
            mapOf("id-1" to "Gundren")
        )
        assertEquals("Ask Gundren about @[unknown]", text)
        assertEquals(listOf(PdfFieldEntityLink(start = 4, end = 11, entityId = "id-1", label = "Gundren")), links)
    }

    @Test
    fun documentSaverOpenPdfIncludesUnsavedLinksBeforeFlush() = runBlocking {
        val file = temp.newFile("unsaved.pdf")
        TestPdf.writeSheet(file)

        val link = PdfFieldEntityLink(start = 0, end = 7, entityId = "e1", label = "Gundren")
        DocumentSaver.schedulePdfFieldUpdate(
            file.path,
            values = mapOf("Notes" to "Gundren"),
            links = mapOf("Notes" to listOf(link))
        )

        DocumentSaver.openPdf(file.path).use { form ->
            val layout = form.layout()
            assertEquals("Gundren", layout.fields["Notes"]?.value)
            assertEquals(listOf(link), layout.entityLinks["Notes"])
        }
        assertTrue(DocumentSaver.flush(file.path))
        PdfForm.open(file).use { form ->
            assertEquals(listOf(link), form.layout().entityLinks["Notes"])
        }
    }
}
