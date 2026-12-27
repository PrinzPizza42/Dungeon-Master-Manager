package de.luca.dungeon_master_manager

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.PdfFieldKind
import de.luca.dungeon_master_manager.ui.pdf.PdfEditing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfViewerLinksTest {
    private val asciiChars = (' '..'~').toSet()

    private fun textField(value: String = "", maxLength: Int? = null, isMultiline: Boolean = true) = PdfField(
        name = "Notes",
        kind = PdfFieldKind.TEXT,
        value = value,
        isEditable = true,
        isCalculated = false,
        isMultiline = isMultiline,
        maxLength = maxLength,
        supportedChars = asciiChars
    )

    @Test
    fun insertEntityLinkReplacesQueryWithCleanNameAndLinkSpan() {
        val editing = PdfEditing(0, 0, textField())
        editing.type(TextFieldValue("Meet @Gund", TextRange(10)))
        val changed = editing.insertEntityLink("Gund", "ent-1", "Gundren")

        assertTrue(changed)
        assertEquals("Meet Gundren", editing.input.text)
        assertEquals(listOf(PdfFieldEntityLink(5, 12, "ent-1", "Gundren")), editing.links)
    }

    @Test
    fun restoreBringsBackOriginalTextAndLinks() {
        val initial = listOf(PdfFieldEntityLink(0, 7, "ent-1", "Gundren"))
        val editing = PdfEditing(0, 0, textField("Gundren"), initialLinks = initial)

        editing.type(TextFieldValue("Changed", TextRange(7)))
        assertTrue(editing.isChanged)
        assertTrue(editing.links.isEmpty())

        editing.restore()
        assertEquals("Gundren", editing.input.text)
        assertEquals(initial, editing.links)
    }

    @Test
    fun pastingMarkdownMentionConvertsToCleanNameAndLink() {
        val editing = PdfEditing(0, 0, textField())
        editing.type(
            TextFieldValue("Talk to @[e1]", TextRange(13)),
            entityNamesById = mapOf("e1" to "Sildar")
        )
        assertEquals("Talk to Sildar", editing.input.text)
        assertEquals(listOf(PdfFieldEntityLink(8, 14, "e1", "Sildar")), editing.links)
    }

    @Test
    fun maxLengthTruncationNeverProducesOutOfBoundsLinks() {
        val editing = PdfEditing(0, 0, textField(maxLength = 6))
        editing.type(TextFieldValue("@G", TextRange(2)))
        editing.insertEntityLink("G", "e1", "Gundren")

        assertEquals("Gundre", editing.input.text)
        assertTrue(editing.links.all { it.start >= 0 && it.end <= editing.input.text.length })
        assertTrue(editing.links.isEmpty())
    }
}
