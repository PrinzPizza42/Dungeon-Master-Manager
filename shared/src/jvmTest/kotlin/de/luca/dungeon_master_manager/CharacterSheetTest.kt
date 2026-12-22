package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.SheetTemplate
import de.luca.dungeon_master_manager.data.SpellSlots
import kotlin.test.*

class CharacterSheetTest {
    private val fields = mapOf(
        "Rüstungsklasse" to "18", "Initiative" to "+4", "TrefferpunkteMaximum" to "23",
        "AktTrefferpunkte" to "", "TempTrefferpunkte" to "",
        "ZauberplätzeGesamt1" to "4", "ZauberplätzeVerbraucht1" to "", "ZauberplätzeGesamt2" to "3", "ZauberplätzeVerbraucht2" to "1"
    )
    private val sheet = SheetTemplate.of(fields.keys)!!

    @Test
    fun valuesAreRead() {
        val values = sheet.read(fields)
        assertEquals(listOf(18, 4, 23, 23, 0), listOf(values.armorClass, values.initiative, values.maxHp, values.hp, values.tempHp))
        assertEquals(listOf(SpellSlots(1, 4, 0), SpellSlots(2, 3, 1)), values.slots)
        assertEquals(-1, sheet.read(fields + ("Initiative" to "– 1")).initiative)
    }

    @Test
    fun officialSheetIsKnownAndOthersAreNot() {
        val official = mapOf("AC" to "15", "Initiative" to "2", "HPMax" to "30", "HPCurrent" to "12", "HPTemp" to "", "SlotsTotal 19" to "2", "SlotsRemaining 19" to "1")
        val values = SheetTemplate.of(official.keys)!!.read(official)
        assertEquals(12, values.hp)
        assertEquals(listOf(SpellSlots(1, 2, 1)), values.slots)
        assertNull(SheetTemplate.of(setOf("AC", "Name")))
    }

    @Test
    fun damageUsesTemporaryHitPointsFirst() {
        assertEquals(mapOf("AktTrefferpunkte" to "18"), sheet.damage(fields, 5))
        val protected = fields + mapOf("AktTrefferpunkte" to "10", "TempTrefferpunkte" to "3")
        assertEquals(mapOf("AktTrefferpunkte" to "8", "TempTrefferpunkte" to "0"), sheet.damage(protected, 5))
        assertEquals(mapOf("AktTrefferpunkte" to "10", "TempTrefferpunkte" to "1"), sheet.damage(protected, 2))
        assertEquals("0", sheet.damage(protected, 99)["AktTrefferpunkte"])
    }

    @Test
    fun healingStopsAtTheMaximum() {
        val hurt = fields + ("AktTrefferpunkte" to "20")
        assertEquals("22", sheet.heal(hurt, 2)["AktTrefferpunkte"])
        assertEquals("23", sheet.heal(hurt, 9)["AktTrefferpunkte"])
        assertEquals("30", sheet.heal(fields + ("AktTrefferpunkte" to "30"), 1)["AktTrefferpunkte"])
    }

    @Test
    fun notesInTheFieldAreNotOverwritten() {
        assertTrue(sheet.canChangeHp(fields))
        assertFalse(sheet.canChangeHp(fields + ("AktTrefferpunkte" to "20 (Bär: 34)")))
        assertFalse(sheet.canChangeHp(fields + ("TrefferpunkteMaximum" to "")))
    }
}
