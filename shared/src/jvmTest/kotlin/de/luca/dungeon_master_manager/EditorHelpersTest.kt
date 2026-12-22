package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.ui.findEntityQuery
import de.luca.dungeon_master_manager.ui.parseMapData
import de.luca.dungeon_master_manager.ui.theme.candleAlphaAt
import kotlinx.serialization.json.Json
import kotlin.test.*

class EditorHelpersTest {
    private fun queryAtEnd(text: String) = findEntityQuery(text, text.length)

    @Test
    fun entityQueryIsTheTextAfterTheLastAtOnTheLine() {
        assertEquals("", queryAtEnd("Hello @"))
        assertEquals("gob", queryAtEnd("Hello @gob"))
        assertEquals("old goblin", queryAtEnd("first line\nHello @old goblin"))
        assertEquals("b", queryAtEnd("@a @b"))
        assertEquals("go", findEntityQuery("@goblin", 3))
    }

    @Test
    fun noEntityQueryAcrossLinesOrBrackets() {
        assertNull(queryAtEnd(""))
        assertNull(queryAtEnd("no mention"))
        assertNull(queryAtEnd("@goblin\n"))
        assertNull(queryAtEnd("@goblin\nnext line"))
        assertNull(queryAtEnd("@[id-123] walks"))
        assertNull(findEntityQuery("@goblin", 0))
    }

    @Test
    fun damagedMapIsNotTreatedAsEmpty() {
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(MapData(""), parseMapData(json, " "))
        assertEquals("a.png", parseMapData(json, """{"imagePath":"a.png"}""")?.imagePath)
        assertNull(parseMapData(json, """{"imagePath":"a.png","markers":[{"id":"1","""))
        assertNull(parseMapData(json, """{"markers":[]}"""))
    }

    @Test
    fun candleSwingsSmoothlyBetweenItsLimits() {
        assertEquals(0.84f, candleAlphaAt(0), 0.001f)
        assertEquals(1.06f, candleAlphaAt(2200), 0.001f)
        assertEquals(0.84f, candleAlphaAt(4400), 0.001f)
        for (time in 0L..8800L step 100) {
            assertTrue(kotlin.math.abs(candleAlphaAt(time + 100) - candleAlphaAt(time)) < 0.03f)
        }
    }
}
