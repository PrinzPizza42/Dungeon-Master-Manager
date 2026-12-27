package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.PdfForm
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfTextLocatorTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun explicitLinkInNotesFieldProducesRectInsideWidgetBounds() {
        val file = temp.newFile("notes.pdf")
        TestPdf.writeSheet(file)

        val text = "Meet Gundren in Phandalin soon"
        val start = text.indexOf("Gundren")
        val end = start + "Gundren".length
        PdfForm.update(
            file,
            values = mapOf("Notes" to text),
            links = mapOf("Notes" to listOf(PdfFieldEntityLink(start, end, "e1", "Gundren")))
        )

        PdfForm.open(file).use { form ->
            val page = form.layout().pages[0]
            val widget = page.widgets.first { it.fieldName == "Notes" }
            val hit = page.linkHits.single()
            assertEquals("Notes", hit.fieldName)
            assertEquals("e1", hit.entityId)
            assertTrue(hit.rects.isNotEmpty())
            for (r in hit.rects) {
                assertTrue(r.left >= widget.left - 0.01f && r.right <= widget.right + 0.01f)
                assertTrue(r.top >= widget.top - 0.01f && r.bottom <= widget.bottom + 0.01f)
            }
            // Should be narrower than the entire widget width for a short word
            val width = hit.rects.first().right - hit.rects.first().left
            val widgetWidth = widget.right - widget.left
            assertTrue(width < widgetWidth * 0.8f, "Expected hit width $width < 80% of $widgetWidth")
        }
    }

    @Test
    fun explicitLinkOnRotatedPageStaysInsideRotatedWidgetBounds() {
        val file = temp.newFile("rotated.pdf")
        TestPdf.writeSheet(file)

        PdfForm.update(
            file,
            values = mapOf("Rotated" to "Gundren"),
            links = mapOf("Rotated" to listOf(PdfFieldEntityLink(0, 7, "e1", "Gundren")))
        )

        PdfForm.open(file).use { form ->
            val page = form.layout().pages[1]
            val widget = page.widgets.first { it.fieldName == "Rotated" }
            val hit = page.linkHits.single()
            assertTrue(hit.rects.isNotEmpty())
            for (r in hit.rects) {
                assertTrue(r.left >= widget.left - 0.02f && r.right <= widget.right + 0.02f)
                assertTrue(r.top >= widget.top - 0.02f && r.bottom <= widget.bottom + 0.02f)
            }
        }
    }

    @Test
    fun staticEntityHitsRespectWholeWordAndMinLength() {
        val file = temp.newFile("static.pdf")
        TestPdf.writePages(file, "Gundren meets Rotbart in Phandalin. A")

        PdfForm.open(file).use { form ->
            val hits = form.findStaticEntityHits(
                pageIndex = 0,
                entityNamesToId = mapOf(
                    "Gundren" to "e1",
                    "Phandalin" to "e2",
                    "Rot" to "e3",
                    "A" to "e4"
                )
            )
            assertEquals(listOf("Gundren", "Phandalin"), hits.map { it.label })
            assertTrue(hits.all { it.isAutomatic && it.rects.isNotEmpty() })
        }
    }
}
