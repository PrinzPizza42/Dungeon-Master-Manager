package de.luca.dungeon_master_manager

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.ui.compendium.DamagePills
import de.luca.dungeon_master_manager.ui.compendium.DamageProfileEditor
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.random.Random

class DamageUiTest {

    private lateinit var previousLanguage: String

    @Before
    fun setUp() {
        previousLanguage = I18n.language.code
        I18n.use("en")
    }

    @After
    fun tearDown() {
        I18n.use(previousLanguage)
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

    @Test
    fun damageProfileEditorQuickParseAddRemoveAndInvalidInput() {
        var latestProfile = DamageProfile.Empty

        UiDriver.run(
            width = 960,
            height = 760,
            content = {
                var profile by remember { mutableStateOf(DamageProfile.Empty) }
                DamageProfileEditor(
                    profile = profile,
                    onProfileChange = {
                        profile = it
                        latestProfile = it
                    },
                    modifier = Modifier.padding(20.dp),
                )
            },
        ) {
            waitForText("+ Add damage / effect")
            click("Quick input, e.g. 1d8+1 Slashing + 2d6 Fire")
            type("1d8+1 Slashing + 2d6 Fire")
            click("Apply")
            waitFor("two parsed components") { latestProfile.components.size == 2 }
            assertEquals(DamageType.SLASHING, latestProfile.components[0].type)
            assertEquals(DamageType.FIRE, latestProfile.components[1].type)

            click("+ Add damage / effect")
            waitFor("three components after add") { latestProfile.components.size == 3 }

            click("Remove component", index = 2)
            waitFor("two components after remove") { latestProfile.components.size == 2 }

            click("1d8+1 Slashing + 2d6 Fire")
            repeat(30) { press(androidx.compose.ui.input.key.Key.Backspace) }
            type("invalid garbage")
            click("Apply")
            waitForText("Invalid damage expression")
        }
    }
}
