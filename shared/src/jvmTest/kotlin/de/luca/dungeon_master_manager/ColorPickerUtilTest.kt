package de.luca.dungeon_master_manager

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorPickerUtilTest {

    @Test
    fun parsesAndFormatsHexColorsCorrectly() {
        assertEquals(Color(0xFFC69B4C), parseHexColor("#C69B4C"))
        assertEquals(Color(0xFF00D4FF), parseHexColor("00d4ff"))
        assertEquals(Color(0xFFFF00AA), parseHexColor("#f0a"))
        assertEquals(Color(0x80112233), parseHexColor("#80112233"))
        assertNull(parseHexColor("#zzzzzz"))
        assertNull(parseHexColor("#12"))
        assertNull(parseHexColor(""))

        val sample = Color(0xFF00D4FF)
        assertEquals("#00D4FF", sample.toHexString())
        assertEquals(sample, parseHexColor(sample.toHexString()))
    }

    @Test
    fun hexColorInputUpdatesSavedColorInPopup() {
        var picked: Color? = null
        val showPopup = mutableStateOf(true)
        UiDriver.run(
            width = 800,
            height = 600,
            content = {
                colorElement(
                    currentColor = Color(0xFFC69B4C),
                    showPopup = showPopup,
                    onClick = { picked = it },
                )
            },
        ) {
            waitForText("#C69B4C")
            click("#C69B4C")
            press(androidx.compose.ui.input.key.Key.MoveEnd)
            repeat(10) { press(androidx.compose.ui.input.key.Key.Backspace) }
            type("#00D4FF")
            click("Save")
            waitFor("color picked") { picked != null }
        }
        assertEquals("#00D4FF", picked?.toHexString())
    }
}
