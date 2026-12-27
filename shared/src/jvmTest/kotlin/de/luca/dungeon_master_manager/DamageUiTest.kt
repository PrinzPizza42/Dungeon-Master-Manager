package de.luca.dungeon_master_manager

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.DamagePills
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

class DamageUiTest {

    @Before
    fun setUp() {
        I18n.use("en")
    }

    @Test
    fun damagePillsOpenRollerAndToggleCritical() {
        val profile = DamageProfile(
            listOf(
                DamageComponent(dice = listOf(DiceTerm(1, 8)), flatBonus = 1, type = DamageType.SLASHING),
                DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.FIRE),
            )
        )

        UiDriver.run(
            width = 900,
            height = 700,
            content = {
                DamagePills(
                    profile = profile,
                    modifier = Modifier.padding(24.dp),
                    enableRoller = true,
                    random = Random(42),
                )
            },
        ) {
            waitForText("1d8 + 1 Slashing")
            assertTrue(isShown("2d6 Fire"))

            click("1d8 + 1 Slashing")
            waitForText("Roll Damage")
            assertTrue(isShown("Min 4 · Avg 12.5 · Max 21"))

            click("Critical Hit (2× dice)")
            frames()
            // Critical roll doubles die counts (2d8 and 4d6)
            assertTrue(isShown("2d8["))
            assertTrue(isShown("4d6["))
        }
    }
}
