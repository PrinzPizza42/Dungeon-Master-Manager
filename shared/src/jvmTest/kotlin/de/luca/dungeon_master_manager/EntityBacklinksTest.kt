package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EntityBacklinksTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun findsAllFiveBacklinkKindsAndSkipsCorruptFiles() = runBlocking {
        val project = temp.newFolder("campaign")
        val targetId = "ent-gundren"

        // 1. Markdown note
        File(project, "session1.md").writeText("# Tavern\nTalked with @[$targetId] today.\nAlso @[other].\n")

        // 2. Map with marker + text note
        File(project, "phandalin.map").writeText(
            """
            {
              "imagePath": "phandalin.png",
              "markers": [
                {"id": "m1", "isEntityLinked": true, "entityId": "$targetId", "x": 0.4, "y": 0.5, "title": "Inn"},
                {"id": "m2", "isEntityLinked": true, "entityId": "other", "x": 0.1, "y": 0.2}
              ],
              "notes": {
                "elements": [
                  {"type": "text", "id": "n1", "colorULong": "0", "x": 0.6, "y": 0.7, "text": "Saw @[$targetId] here"}
                ]
              }
            }
            """.trimIndent()
        )

        // 3. PDF with form-field link + page pin
        val pdf = File(project, "sheet.pdf")
        TestPdf.writeSheet(pdf)
        PdfForm.update(
            pdf,
            values = mapOf("Notes" to "Gundren"),
            links = mapOf("Notes" to listOf(PdfFieldEntityLink(0, 7, targetId, "Gundren")))
        )
        PdfPins.write(
            pdf,
            listOf(PdfPin(id = "pin-1", pageIndex = 0, x = 0.2f, y = 0.3f, entityId = targetId, title = "Secret", note = "Check desk"))
        )

        // 4. Corrupt files that must be skipped gracefully
        File(project, "broken.map").writeText("{ not valid json")
        File(project, "broken.pdf").writeText("not a pdf")

        val backlinks = EntityBacklinkScanner.findBacklinks(
            entityId = targetId,
            projectPath = project.path,
            isGlobal = false,
            entityNamesById = mapOf(targetId to "Gundren")
        )

        assertEquals(
            setOf(
                BacklinkSourceKind.MARKDOWN,
                BacklinkSourceKind.MAP_MARKER,
                BacklinkSourceKind.MAP_NOTE,
                BacklinkSourceKind.PDF_FIELD,
                BacklinkSourceKind.PDF_PIN
            ),
            backlinks.map { it.kind }.toSet()
        )
        assertEquals(5, backlinks.size)

        val md = backlinks.first { it.kind == BacklinkSourceKind.MARKDOWN }
        assertEquals("Tavern", md.locationLabel)
        assertTrue(md.snippet!!.contains("Gundren"))

        val marker = backlinks.first { it.kind == BacklinkSourceKind.MAP_MARKER }
        assertEquals("m1", marker.markerId)

        val note = backlinks.first { it.kind == BacklinkSourceKind.MAP_NOTE }
        assertEquals("n1", note.noteId)
        assertTrue(note.snippet!!.contains("Gundren"))

        val pdfField = backlinks.first { it.kind == BacklinkSourceKind.PDF_FIELD }
        assertEquals("Notes", pdfField.pdfTarget?.fieldName)
        assertEquals(0, pdfField.pdfTarget?.pageIndex)

        val pdfPin = backlinks.first { it.kind == BacklinkSourceKind.PDF_PIN }
        assertEquals("pin-1", pdfPin.pdfTarget?.pinId)
        assertEquals(0.3f, pdfPin.pdfTarget?.y)
    }

    @Test
    fun globalEntityWithoutProjectPathFindsBacklinksAcrossCampaigns() = runBlocking {
        val campaign = File(ProjectRepository.baseDir, "global-backlink-test-campaign").apply { mkdirs() }
        try {
            val targetId = "ent-global-123"
            File(campaign, "note.md").writeText("# Global\nMentioned @[$targetId] here.\n")

            val backlinks = EntityBacklinkScanner.findBacklinks(
                entityId = targetId,
                projectPath = "",
                isGlobal = true,
                entityNamesById = mapOf(targetId to "GlobalNPC")
            )
            assertEquals(1, backlinks.size)
            assertEquals(BacklinkSourceKind.MARKDOWN, backlinks[0].kind)
            assertTrue(backlinks[0].snippet!!.contains("GlobalNPC"))
        } finally {
            campaign.deleteRecursively()
        }
    }
}
