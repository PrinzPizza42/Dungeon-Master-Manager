package de.luca.dungeon_master_manager.data.compendium

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

@Serializable
enum class DamageType {
    SLASHING,
    PIERCING,
    BLUDGEONING,
    FIRE,
    COLD,
    LIGHTNING,
    THUNDER,
    ACID,
    POISON,
    NECROTIC,
    RADIANT,
    PSYCHIC,
    FORCE,
    HEALING,
    TEMP_HP,
    CUSTOM,
}

@Serializable
enum class AbilityScaling {
    NONE,
    STR,
    DEX,
    FINESSE,
    CON,
    INT,
    WIS,
    CHA,
    SPELLCASTING,
}

@Serializable
data class DiceTerm(
    val count: Int,
    val sides: Int,
)

@Serializable
data class DamageComponent(
    val dice: List<DiceTerm> = emptyList(),
    val flatBonus: Int = 0,
    val type: DamageType = DamageType.SLASHING,
    val customTypeName: String? = null,
    val condition: String? = null,
    val abilityScaling: AbilityScaling = AbilityScaling.NONE,
)

@Serializable
data class DamageTypeKey(
    val type: DamageType,
    val customTypeName: String? = null,
)

data class ComponentStats(
    val min: Int,
    val average: Double,
    val max: Int,
)

data class DamageStats(
    val min: Int,
    val average: Double,
    val max: Int,
    val byType: Map<DamageTypeKey, ComponentStats>,
)

data class DiceRollDetail(
    val sides: Int,
    val rolls: List<Int>,
)

data class ComponentRollResult(
    val component: DamageComponent,
    val diceRolls: List<DiceRollDetail>,
    val flatBonus: Int,
    val total: Int,
)

data class DamageRollResult(
    val total: Int,
    val isCritical: Boolean,
    val components: List<ComponentRollResult>,
)

private data class ComponentMergeKey(
    val type: DamageType,
    val customTypeNameLower: String?,
    val conditionLower: String?,
    val abilityScaling: AbilityScaling,
)

@Serializable
data class DamageProfile(
    val components: List<DamageComponent> = emptyList(),
) {
    fun isEmpty(): Boolean = normalize().components.isEmpty()

    /**
     * Merges components that share the same type, custom type name, condition, and ability scaling,
     * combines matching die sizes within each component, and drops empty zero-value terms.
     */
    fun normalize(): DamageProfile {
        if (components.isEmpty()) return this

        val mergedOrder = LinkedHashMap<ComponentMergeKey, MutableList<DamageComponent>>()
        for (raw in components) {
            val cleanCustom = if (raw.type == DamageType.CUSTOM) raw.customTypeName?.trim()?.takeIf { it.isNotEmpty() } else null
            val cleanCondition = raw.condition?.trim()?.takeIf { it.isNotEmpty() }
            val cleanDice = mergeDiceTerms(raw.dice)

            if (cleanDice.isEmpty() && raw.flatBonus == 0 && raw.abilityScaling == AbilityScaling.NONE) {
                continue
            }

            val normalized = raw.copy(
                dice = cleanDice,
                customTypeName = cleanCustom,
                condition = cleanCondition,
            )
            val key = ComponentMergeKey(
                type = normalized.type,
                customTypeNameLower = normalized.customTypeName?.lowercase(),
                conditionLower = normalized.condition?.lowercase(),
                abilityScaling = normalized.abilityScaling,
            )
            mergedOrder.getOrPut(key) { mutableListOf() }.add(normalized)
        }

        val result = mergedOrder.values.mapNotNull { group ->
            val first = group.first()
            val combinedDice = mergeDiceTerms(group.flatMap { it.dice })
            val combinedBonus = group.sumOf { it.flatBonus }
            if (combinedDice.isEmpty() && combinedBonus == 0 && first.abilityScaling == AbilityScaling.NONE) {
                null
            } else {
                DamageComponent(
                    dice = combinedDice,
                    flatBonus = combinedBonus,
                    type = first.type,
                    customTypeName = first.customTypeName,
                    condition = first.condition,
                    abilityScaling = first.abilityScaling,
                )
            }
        }
        return DamageProfile(result)
    }

    fun combine(other: DamageProfile): DamageProfile =
        DamageProfile(components + other.components).normalize()

    fun stats(): DamageStats {
        val norm = normalize()
        if (norm.components.isEmpty()) {
            return DamageStats(min = 0, average = 0.0, max = 0, byType = emptyMap())
        }

        var totalMin = 0
        var totalAvg = 0.0
        var totalMax = 0
        val byType = LinkedHashMap<DamageTypeKey, ComponentStats>()

        for (component in norm.components) {
            val compMin = component.dice.sumOf { it.count } + component.flatBonus
            val compAvg = component.dice.sumOf { it.count * (it.sides + 1) / 2.0 } + component.flatBonus
            val compMax = component.dice.sumOf { it.count * it.sides } + component.flatBonus

            totalMin += compMin
            totalAvg += compAvg
            totalMax += compMax

            val key = DamageTypeKey(
                type = component.type,
                customTypeName = if (component.type == DamageType.CUSTOM) component.customTypeName else null,
            )
            val prev = byType[key]
            byType[key] = if (prev == null) {
                ComponentStats(compMin, compAvg, compMax)
            } else {
                ComponentStats(
                    min = prev.min + compMin,
                    average = prev.average + compAvg,
                    max = prev.max + compMax,
                )
            }
        }

        return DamageStats(
            min = totalMin,
            average = totalAvg,
            max = totalMax,
            byType = byType,
        )
    }

    /**
     * Rolls every normalized component. When [critical] is true, die counts are doubled
     * while flat bonuses are applied only once (standard D&D 5e rule).
     */
    fun roll(critical: Boolean = false, random: Random = Random.Default): DamageRollResult {
        val norm = normalize()
        val componentResults = norm.components.map { component ->
            val details = component.dice.map { term ->
                val rollCount = if (critical) term.count * 2 else term.count
                val rolls = List(rollCount) { random.nextInt(1, term.sides + 1) }
                DiceRollDetail(sides = term.sides, rolls = rolls)
            }
            val diceSum = details.sumOf { detail -> detail.rolls.sum() }
            ComponentRollResult(
                component = component,
                diceRolls = details,
                flatBonus = component.flatBonus,
                total = diceSum + component.flatBonus,
            )
        }
        return DamageRollResult(
            total = componentResults.sumOf { it.total },
            isCritical = critical,
            components = componentResults,
        )
    }

    fun encodeToJson(): String = DamageProfileJson.encode(this)

    companion object {
        val Empty = DamageProfile()

        fun decodeOrEmpty(raw: String?): DamageProfile = DamageProfileJson.decodeOrEmpty(raw)
    }
}

private fun mergeDiceTerms(terms: List<DiceTerm>): List<DiceTerm> {
    if (terms.isEmpty()) return emptyList()
    val countsBySides = LinkedHashMap<Int, Int>()
    for (term in terms) {
        if (term.count <= 0 || term.sides < 2) continue
        countsBySides[term.sides] = (countsBySides[term.sides] ?: 0) + term.count
    }
    return countsBySides.map { (sides, count) -> DiceTerm(count = count, sides = sides) }
}

object DamageProfileJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(profile: DamageProfile): String = json.encodeToString(profile)

    fun decodeOrEmpty(raw: String?): DamageProfile {
        if (raw.isNullOrBlank()) return DamageProfile.Empty
        return try {
            json.decodeFromString<DamageProfile>(raw)
        } catch (_: SerializationException) {
            DamageProfile.Empty
        } catch (_: IllegalArgumentException) {
            DamageProfile.Empty
        }
    }
}
