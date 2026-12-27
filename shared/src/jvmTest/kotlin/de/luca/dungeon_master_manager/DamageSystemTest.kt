package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.compendium.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class DamageSystemTest {

    @Test
    fun normalizeMergesSameDiceAndDropsEmptyComponents() {
        val profile = DamageProfile(
            listOf(
                DamageComponent(
                    dice = listOf(DiceTerm(1, 8), DiceTerm(2, 8), DiceTerm(0, 6)),
                    flatBonus = 1,
                    type = DamageType.SLASHING,
                ),
                DamageComponent(
                    dice = listOf(DiceTerm(0, 6)),
                    flatBonus = 0,
                    type = DamageType.FIRE,
                ),
            )
        )

        val norm = profile.normalize()
        assertEquals(1, norm.components.size)
        assertEquals(listOf(DiceTerm(3, 8)), norm.components[0].dice)
        assertEquals(1, norm.components[0].flatBonus)
        assertEquals(DamageType.SLASHING, norm.components[0].type)
    }

    @Test
    fun combineMergesMatchingKeysAndKeepsConditionalSeparate() {
        val base = DamageProfile(
            listOf(
                DamageComponent(
                    dice = listOf(DiceTerm(1, 8)),
                    type = DamageType.SLASHING,
                ),
            )
        )
        val bonus = DamageProfile(
            listOf(
                DamageComponent(
                    flatBonus = 2,
                    type = DamageType.SLASHING,
                ),
                DamageComponent(
                    dice = listOf(DiceTerm(2, 6)),
                    type = DamageType.FIRE,
                ),
                DamageComponent(
                    dice = listOf(DiceTerm(1, 6)),
                    type = DamageType.RADIANT,
                    condition = "gegen Untote",
                ),
            )
        )
        val extraRadiant = DamageProfile(
            listOf(
                DamageComponent(
                    dice = listOf(DiceTerm(1, 6)),
                    type = DamageType.RADIANT,
                ),
            )
        )

        val combined = base.combine(bonus).combine(extraRadiant)
        assertEquals(4, combined.components.size)

        val slashing = combined.components[0]
        assertEquals(DamageType.SLASHING, slashing.type)
        assertEquals(listOf(DiceTerm(1, 8)), slashing.dice)
        assertEquals(2, slashing.flatBonus)

        val fire = combined.components[1]
        assertEquals(DamageType.FIRE, fire.type)
        assertEquals(listOf(DiceTerm(2, 6)), fire.dice)

        val radiantCond = combined.components[2]
        assertEquals(DamageType.RADIANT, radiantCond.type)
        assertEquals("gegen Untote", radiantCond.condition)

        val radiantUncond = combined.components[3]
        assertEquals(DamageType.RADIANT, radiantUncond.type)
        assertNull(radiantUncond.condition)
    }

    @Test
    fun statsComputesExactMinAvgMaxAndByType() {
        val simple = DamageProfile(
            listOf(
                DamageComponent(dice = listOf(DiceTerm(1, 8)), flatBonus = 1, type = DamageType.SLASHING),
            )
        )
        val simpleStats = simple.stats()
        assertEquals(2, simpleStats.min)
        assertEquals(5.5, simpleStats.average, 0.0001)
        assertEquals(9, simpleStats.max)

        val multi = simple.combine(
            DamageProfile(
                listOf(
                    DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.FIRE),
                )
            )
        )
        val multiStats = multi.stats()
        assertEquals(4, multiStats.min)
        assertEquals(12.5, multiStats.average, 0.0001)
        assertEquals(21, multiStats.max)
        assertEquals(2, multiStats.byType.size)
        assertEquals(ComponentStats(2, 5.5, 9), multiStats.byType[DamageTypeKey(DamageType.SLASHING)])
        assertEquals(ComponentStats(2, 7.0, 12), multiStats.byType[DamageTypeKey(DamageType.FIRE)])
    }

    @Test
    fun rollIsDeterministicAndCriticalDoublesDiceOnly() {
        val profile = DamageProfile(
            listOf(
                DamageComponent(dice = listOf(DiceTerm(1, 8)), flatBonus = 3, type = DamageType.SLASHING),
                DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.FIRE),
            )
        )

        val normal1 = profile.roll(critical = false, random = Random(42))
        val normal2 = profile.roll(critical = false, random = Random(42))
        assertEquals(normal1, normal2)
        assertFalse(normal1.isCritical)
        assertEquals(1, normal1.components[0].diceRolls[0].rolls.size)
        assertEquals(2, normal1.components[1].diceRolls[0].rolls.size)
        assertEquals(3, normal1.components[0].flatBonus)

        val crit = profile.roll(critical = true, random = Random(42))
        assertTrue(crit.isCritical)
        assertEquals(2, crit.components[0].diceRolls[0].rolls.size)
        assertEquals(4, crit.components[1].diceRolls[0].rolls.size)
        assertEquals(3, crit.components[0].flatBonus)
        assertEquals(
            crit.components.sumOf { it.total },
            crit.total,
        )
        assertEquals(
            crit.components[0].diceRolls.sumOf { it.rolls.sum() } + 3,
            crit.components[0].total,
        )
    }

    @Test
    fun decodeOrEmptyHandlesMinimalAndCorruptJson() {
        val minimal = """{"components":[{"dice":[{"count":1,"sides":8}],"type":"SLASHING"}]}"""
        val decoded = DamageProfile.decodeOrEmpty(minimal)
        assertEquals(1, decoded.components.size)
        assertEquals(AbilityScaling.NONE, decoded.components[0].abilityScaling)
        assertNull(decoded.components[0].condition)
        assertEquals(0, decoded.components[0].flatBonus)

        assertTrue(DamageProfile.decodeOrEmpty(null).isEmpty())
        assertTrue(DamageProfile.decodeOrEmpty("   ").isEmpty())
        assertTrue(DamageProfile.decodeOrEmpty("{not valid json").isEmpty())

        val unknownKey = """{"components":[{"dice":[{"count":2,"sides":6}],"type":"FIRE","futureField":123}],"other":true}"""
        val decodedFuture = DamageProfile.decodeOrEmpty(unknownKey)
        assertEquals(1, decodedFuture.components.size)
        assertEquals(DamageType.FIRE, decodedFuture.components[0].type)
    }

    @Test
    fun encodeToJsonRoundTrips() {
        val original = DamageProfile(
            listOf(
                DamageComponent(
                    dice = listOf(DiceTerm(1, 8)),
                    flatBonus = 1,
                    type = DamageType.SLASHING,
                    abilityScaling = AbilityScaling.FINESSE,
                ),
                DamageComponent(
                    dice = listOf(DiceTerm(2, 6)),
                    type = DamageType.RADIANT,
                    condition = "gegen Untote",
                ),
            )
        )
        val encoded = original.encodeToJson()
        val decoded = DamageProfile.decodeOrEmpty(encoded)
        assertEquals(original, decoded)
    }
}
