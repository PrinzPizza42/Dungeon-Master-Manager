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

    @Test
    fun multilineFieldDistinguishesPrefixOverlappingLinks() {
        val file = temp.newFile("prefix.pdf")
        TestPdf.writeSheet(file)

        val text = "Intro line\nBonus action Test2\nTestPC Test Test Place"
        fun linkFor(occurrence: String, id: String, startFrom: Int = 0): PdfFieldEntityLink {
            val idx = text.indexOf(occurrence, startFrom)
            return PdfFieldEntityLink(idx, idx + occurrence.length, id, occurrence)
        }

        val test2 = linkFor("Test2", "e-test2")
        val testPc = linkFor("TestPC", "e-testpc")
        val testExact = linkFor("Test ", "e-test", testPc.end).let { it.copy(end = it.end - 1, label = "Test") }
        val testPlace = linkFor("Test Place", "e-testplace")

        PdfForm.update(
            file,
            values = mapOf("Notes" to text),
            links = mapOf("Notes" to listOf(test2, testPc, testExact, testPlace))
        )

        PdfForm.open(file).use { form ->
            val hits = form.layout().pages[0].linkHits.associateBy { it.entityId }
            val rTest2 = hits.getValue("e-test2").rects.single()
            val rTestPc = hits.getValue("e-testpc").rects.single()
            val rTest = hits.getValue("e-test").rects.single()
            val rTestPlace = hits.getValue("e-testplace").rects.single()

            // Test must sit strictly to the right of TestPC on the same line, never on Test2
            assertTrue(rTest.left > rTestPc.right, "Expected Test (${rTest.left}) right of TestPC (${rTestPc.right})")
            assertTrue(rTest.right < rTestPlace.left, "Expected Test (${rTest.right}) left of Test Place (${rTestPlace.left})")
            assertTrue(!rTest.overlaps(rTest2), "Expected Test not to overlap Test2")
            assertTrue(!rTest.overlaps(rTestPc), "Expected Test not to overlap TestPC")
            assertTrue(!rTest.overlaps(rTestPlace), "Expected Test not to overlap Test Place")
        }
    }
}
