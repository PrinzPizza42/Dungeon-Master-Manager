package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.PdfPin
import de.luca.dungeon_master_manager.data.PdfPins
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfPinsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun writeAndReadRoundTripsAndEmptyRemovesFile() {
        val pdf = temp.newFile("module.pdf")
        TestPdf.writePages(pdf, "Room 1")

        val pins = listOf(
            PdfPin(id = "p1", pageIndex = 0, x = 0.25f, y = 0.4f, entityId = "e1", title = "Boss", note = "Ambush!")
        )
        PdfPins.write(pdf, pins)
        assertTrue(PdfPins.fileFor(pdf).isFile)
        assertEquals(pins, PdfPins.read(pdf))

        PdfPins.write(pdf, emptyList())
        assertFalse(PdfPins.fileFor(pdf).exists())
        assertTrue(PdfPins.read(pdf).isEmpty())
    }

    @Test
    fun legacyMinimalJsonWithUnknownFieldsLoadsCleanly() {
        val pdf = temp.newFile("legacy.pdf")
        val sidecar = PdfPins.fileFor(pdf)
        sidecar.parentFile.mkdirs()
        sidecar.writeText("""{"futureFlag":true,"pins":[{"id":"p1","pageIndex":1,"x":0.5,"y":0.6,"extra":123}]}""")

        val loaded = PdfPins.read(pdf)
        assertEquals(1, loaded.size)
        assertEquals("p1", loaded[0].id)
        assertEquals(1, loaded[0].pageIndex)
        assertEquals("", loaded[0].title)
    }

    @Test
    fun onMovedAndOnDeletedFollowPdfLifecycle() {
        val pdf = temp.newFile("old.pdf")
        val renamed = File(temp.root, "new.pdf")
        val pin = PdfPin(id = "p1", pageIndex = 0, x = 0.3f, y = 0.3f, note = "Trap")
        PdfPins.write(pdf, listOf(pin))

        PdfPins.onMoved(pdf, renamed)
        assertFalse(PdfPins.fileFor(pdf).exists())
        assertEquals(listOf(pin), PdfPins.read(renamed))

        PdfPins.onDeleted(renamed)
        assertFalse(PdfPins.fileFor(renamed).exists())
    }

    @Test
    fun worksForReadOnlyPdf() {
        val pdf = temp.newFile("readonly.pdf")
        TestPdf.writePages(pdf, "Static rules")
        pdf.setReadOnly()

        val pin = PdfPin(id = "p-ro", pageIndex = 0, x = 0.5f, y = 0.2f, entityId = "e1")
        PdfPins.write(pdf, listOf(pin))
        assertEquals(listOf(pin), PdfPins.read(pdf))
    }
}
