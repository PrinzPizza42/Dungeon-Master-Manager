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

    @Test
    fun parserHandlesGermanAndEnglishSingleWeapons() {
        val hieb = DamageParser.parse("1W6 Hieb").getOrThrow()
        assertEquals(1, hieb.components.size)
        assertEquals(listOf(DiceTerm(1, 6)), hieb.components[0].dice)
        assertEquals(DamageType.SLASHING, hieb.components[0].type)

        val stich = DamageParser.parse("1W4 Stich").getOrThrow()
        assertEquals(DamageType.PIERCING, stich.components[0].type)
        assertEquals(listOf(DiceTerm(1, 4)), stich.components[0].dice)

        val wucht = DamageParser.parse("1W8 Wucht").getOrThrow()
        assertEquals(DamageType.BLUDGEONING, wucht.components[0].type)
        assertEquals(listOf(DiceTerm(1, 8)), wucht.components[0].dice)
    }

    @Test
    fun parserHandlesCombinedExpressionsAndConditions() {
        val combined = DamageParser.parse("1W8 + 1 Hieb + 2W6 Feuer").getOrThrow()
        assertEquals(2, combined.components.size)
        assertEquals(DamageType.SLASHING, combined.components[0].type)
        assertEquals(listOf(DiceTerm(1, 8)), combined.components[0].dice)
        assertEquals(1, combined.components[0].flatBonus)
        assertEquals(DamageType.FIRE, combined.components[1].type)
        assertEquals(listOf(DiceTerm(2, 6)), combined.components[1].dice)

        val eng = DamageParser.parse("2d6 fire + 1d4 cold (against fiends)").getOrThrow()
        assertEquals(2, eng.components.size)
        assertEquals(DamageType.FIRE, eng.components[0].type)
        assertEquals(DamageType.COLD, eng.components[1].type)
        assertEquals("against fiends", eng.components[1].condition)

        val lower = DamageParser.parse("8w6 feuer").getOrThrow()
        assertEquals(listOf(DiceTerm(8, 6)), lower.components[0].dice)
        assertEquals(DamageType.FIRE, lower.components[0].type)

        val heal = DamageParser.parse("1W4+1 Heilung").getOrThrow()
        assertEquals(DamageType.HEALING, heal.components[0].type)
        assertEquals(listOf(DiceTerm(1, 4)), heal.components[0].dice)
        assertEquals(1, heal.components[0].flatBonus)
    }

    @Test
    fun parserHandlesFlatOnlyMixedDiceAndNegativeBonus() {
        val flat = DamageParser.parse("+3 Gift").getOrThrow()
        assertEquals(1, flat.components.size)
        assertTrue(flat.components[0].dice.isEmpty())
        assertEquals(3, flat.components[0].flatBonus)
        assertEquals(DamageType.POISON, flat.components[0].type)

        val mixed = DamageParser.parse("1W6 + 1W4 Stich").getOrThrow()
        assertEquals(1, mixed.components.size)
        assertEquals(listOf(DiceTerm(1, 6), DiceTerm(1, 4)), mixed.components[0].dice)
        assertEquals(DamageType.PIERCING, mixed.components[0].type)

        val negative = DamageParser.parse("1W4 - 1 Stich").getOrThrow()
        assertEquals(listOf(DiceTerm(1, 4)), negative.components[0].dice)
        assertEquals(-1, negative.components[0].flatBonus)
        val formattedNeg = DamageParser.formatComponent(
            negative.components[0],
            dieLetter = "W",
            typeLabel = { _, _ -> "Stich" },
        )
        assertEquals("1W4 - 1 Stich", formattedNeg)
    }

    @Test
    fun parserRejectsGarbageInput() {
        assertTrue(DamageParser.parse("abc xyz").isFailure)
        assertTrue(DamageParser.parse("1W8 unknown").isFailure)
        assertTrue(DamageParser.parse("1W8 +").isFailure)
    }

    @Test
    fun formatAndParseRoundTrip() {
        val original = DamageProfile(
            listOf(
                DamageComponent(dice = listOf(DiceTerm(1, 8)), flatBonus = 2, type = DamageType.SLASHING),
                DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.FIRE),
                DamageComponent(dice = listOf(DiceTerm(1, 4)), flatBonus = -1, type = DamageType.COLD, condition = "against fiends"),
            )
        )
        val formatted = DamageParser.format(
            original,
            dieLetter = "d",
            typeLabel = { type, _ -> type.name.lowercase() },
        )
        val reparsed = DamageParser.parse(formatted).getOrThrow()
        assertEquals(original.normalize(), reparsed)
    }
}
