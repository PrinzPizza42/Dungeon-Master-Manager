package de.luca.dungeon_master_manager

import androidx.compose.ui.graphics.Color
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.map.MapNoteTextEditor
import de.luca.dungeon_master_manager.ui.map.MapNoteTextSize
import de.luca.dungeonmastermanager.database.Entity
import kotlin.test.*

class MapNoteTextEditorTest {
    private fun entity(id: String, name: String, type: String) =
        Entity(id, name, type, null, null, null, null, null, null, null, null, null)

    @Test
    fun dmModeAutocompletesEntityAndSavesSelectedFontSize() {
        val goblin = entity("npc-goblin-1", "Goblin", "Monster")
        val dragon = entity("npc-dragon-2", "Dragon", "Monster")
        var savedText: String? = null
        var savedSize: Float? = null

        UiDriver.run(600, 420, {
            MapNoteTextEditor(
                initialText = "",
                initialFontSizeSp = MapNoteTextSize.MEDIUM.sizeSp,
                color = Color(0xFFD4AF37),
                allowEntityLinks = true,
                linkableEntities = listOf(goblin, dragon),
                onSave = { text, sizeSp ->
                    savedText = text
                    savedSize = sizeSp
                },
                onDismiss = {}
            )
        }) {
            type("Check @Gob")
            waitForText("Goblin")
            assertFalse(isShown("Dragon"))

            click("Goblin")
            click(strings.map.notesSizeLarge)
            click(strings.common.save)

            assertEquals("Check @[npc-goblin-1]", savedText)
            assertEquals(22f, savedSize)
        }
    }

    @Test
    fun playerModeDisablesEntityAutocomplete() {
        val goblin = entity("npc-goblin-1", "Goblin", "Monster")
        var savedText: String? = null
        var savedSize: Float? = null

        UiDriver.run(600, 420, {
            MapNoteTextEditor(
                initialText = "",
                initialFontSizeSp = MapNoteTextSize.MEDIUM.sizeSp,
                color = Color(0xFFD4AF37),
                allowEntityLinks = false,
                linkableEntities = listOf(goblin),
                onSave = { text, sizeSp ->
                    savedText = text
                    savedSize = sizeSp
                },
                onDismiss = {}
            )
        }) {
            type("Check @Gob")
            frames()
            assertFalse(isShown("Goblin"))

            click(strings.common.save)
            assertEquals("Check @Gob", savedText)
            assertEquals(16f, savedSize)
        }
    }
}
