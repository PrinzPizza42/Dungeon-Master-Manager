package de.luca.dungeon_master_manager.data

import androidx.compose.runtime.staticCompositionLocalOf
import de.luca.dungeon_master_manager.data.compendium.CurrencyAmount
import de.luca.dungeon_master_manager.data.compendium.DamageType
import de.luca.dungeon_master_manager.data.compendium.ItemCategory
import de.luca.dungeon_master_manager.data.compendium.ItemCost
import de.luca.dungeon_master_manager.data.compendium.ItemRarity
import de.luca.dungeon_master_manager.data.compendium.SpellSchool
import kotlinx.serialization.Serializable
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor
import kotlin.math.round

@Serializable
data class DamageTypeDef(
    val id: String,
    val name: String,
    val glyph: String = "◆",
    val colorHex: String = "#C69B4C",
    val enabled: Boolean = true,
    val builtIn: DamageType? = null,
)

@Serializable
data class SpellSchoolDef(
    val id: String,
    val name: String,
    val colorHex: String = "#C69B4C",
    val enabled: Boolean = true,
    val builtIn: SpellSchool? = null,
)

@Serializable
data class SpellSystemConfig(
    val menuLabel: String? = null,
    val minLevel: Int = 0,
    val maxLevel: Int = 9,
    val zeroLevelLabel: String? = null,
    val schools: List<SpellSchoolDef> = WorldPresets.defaultDndSchools(),
    val defaultClasses: List<String> = WorldPresets.defaultDndClasses(),
)

@Serializable
data class ItemCategoryDef(
    val id: String,
    val name: String,
    val icon: String = "◆",
    val colorHex: String = "#C69B4C",
    val defaultHasWeaponStats: Boolean = false,
    val defaultHasArmorStats: Boolean = false,
    val enabled: Boolean = true,
    val builtIn: ItemCategory? = null,
)

@Serializable
data class ItemRarityDef(
    val id: String,
    val name: String,
    val colorHex: String = "#A89E8C",
    val order: Int = 0,
    val enabled: Boolean = true,
    val builtIn: ItemRarity? = null,
)

@Serializable
data class CurrencyDef(
    val id: String,
    val name: String,
    val shortLabel: String,
    val baseUnitMultiplier: Double = 1.0,
    val allowDecimals: Boolean = true,
)

@Serializable
data class EntityTypeDef(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
)

@Serializable
data class SavedWorldPreset(
    val id: String,
    val name: String,
    val settings: WorldSettings,
)

@Serializable
data class WorldSettings(
    val presetId: String = "dnd5e",
    val accentColorHex: String? = null,
    val enabledGlobalPacks: Set<String> = setOf("dnd5e", "universal"),
    val weightUnit: String = "lb",
    val distanceUnit: String = "m",
    val damageTypes: List<DamageTypeDef> = WorldPresets.defaultDndDamageTypes(),
    val spellSystem: SpellSystemConfig = SpellSystemConfig(),
    val itemCategories: List<ItemCategoryDef> = WorldPresets.defaultDndItemCategories(),
    val itemRarities: List<ItemRarityDef> = WorldPresets.defaultDndItemRarities(),
    val currencies: List<CurrencyDef> = WorldPresets.defaultDndCurrencies(),
    val defaultCurrencyId: String? = null,
    val normalizeCurrencyDisplay: Boolean = false,
    val weaponProperties: List<String> = WorldPresets.defaultDndWeaponProperties(),
    val entityTypes: List<EntityTypeDef> = WorldPresets.defaultDndEntityTypes(),
) {
    fun currencyMultiplier(currencyId: String): Double =
        currencies.firstOrNull { it.id.equals(currencyId, ignoreCase = true) }?.baseUnitMultiplier ?: 1.0

    fun currencyLabel(currencyId: String): String =
        currencies.firstOrNull { it.id.equals(currencyId, ignoreCase = true) }?.shortLabel ?: currencyId

    fun resolvedDefaultCurrencyId(): String {
        defaultCurrencyId?.let { id ->
            currencies.firstOrNull { it.id.equals(id, ignoreCase = true) }?.let { return it.id }
        }
        currencies.firstOrNull { it.id.equals("GP", ignoreCase = true) }?.let { return it.id }
        return currencies.firstOrNull()?.id ?: "GP"
    }

    fun convertCurrency(amount: Double, fromId: String, toId: String): Double {
        val fromMult = currencyMultiplier(fromId).coerceAtLeast(0.0001)
        val toMult = currencyMultiplier(toId).coerceAtLeast(0.0001)
        return amount * fromMult / toMult
    }

    fun formatConversionChain(locale: Locale = Locale.GERMAN): String {
        val sorted = currencies
            .filter { it.baseUnitMultiplier > 0.0 }
            .sortedByDescending { it.baseUnitMultiplier }
        if (sorted.isEmpty()) return ""
        val nf = NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = true
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
        val topMult = sorted.first().baseUnitMultiplier
        return sorted.joinToString(" = ") { cur ->
            val ratio = topMult / cur.baseUnitMultiplier.coerceAtLeast(0.0001)
            val rounded = round(ratio * 100.0) / 100.0
            val numStr = if (rounded % 1.0 == 0.0) nf.format(rounded.toLong()) else nf.format(rounded)
            "$numStr ${cur.shortLabel}"
        }
    }

    fun normalizeCost(cost: ItemCost): ItemCost {
        if (cost.isEmpty || currencies.isEmpty()) return cost
        val sorted = currencies
            .filter { it.baseUnitMultiplier > 0.0 }
            .sortedByDescending { it.baseUnitMultiplier }
        if (sorted.isEmpty()) return cost

        var remaining = cost.totalBaseUnits(::currencyMultiplier)
        if (remaining <= 0.0) return cost

        val result = mutableListOf<CurrencyAmount>()
        for (i in sorted.indices) {
            val cur = sorted[i]
            val mult = cur.baseUnitMultiplier.coerceAtLeast(0.0001)
            val isSmallest = i == sorted.lastIndex
            if (!isSmallest) {
                val whole = floor((remaining / mult) + 1e-9).toLong()
                if (whole > 0L) {
                    result.add(CurrencyAmount(whole.toDouble(), cur.id))
                    remaining -= whole * mult
                }
            } else {
                val units = remaining / mult
                if (units > 1e-6) {
                    val value = if (cur.allowDecimals) {
                        round(units * 100.0) / 100.0
                    } else {
                        round(units)
                    }
                    if (value > 0.0) {
                        result.add(CurrencyAmount(value, cur.id))
                    }
                }
            }
        }
        return if (result.isEmpty()) cost else ItemCost(result)
    }

    fun activeDamageTypes(): List<DamageTypeDef> = damageTypes.filter { it.enabled }
    fun activeSchools(): List<SpellSchoolDef> = spellSystem.schools.filter { it.enabled }
    fun activeItemCategories(): List<ItemCategoryDef> = itemCategories.filter { it.enabled }
    fun activeItemRarities(): List<ItemRarityDef> = itemRarities.filter { it.enabled }.sortedBy { it.order }
    fun activeEntityTypes(): List<EntityTypeDef> = entityTypes.filter { it.enabled }
}

val LocalWorldSettings = staticCompositionLocalOf { WorldPresets.dnd5e() }

object WorldPresets {
    const val PACK_DND5E = "dnd5e"
    const val PACK_CYBERPUNK = "cyberpunk"
    const val PACK_UNIVERSAL = "universal"

    fun defaultDndDamageTypes(): List<DamageTypeDef> = listOf(
        DamageTypeDef("ACID", "Säure", "⚗", "#76C945", builtIn = DamageType.ACID),
        DamageTypeDef("BLUDGEONING", "Wucht", "🔨", "#A8A095", builtIn = DamageType.BLUDGEONING),
        DamageTypeDef("COLD", "Kälte", "❄", "#5EC8F2", builtIn = DamageType.COLD),
        DamageTypeDef("FIRE", "Feuer", "🔥", "#F27038", builtIn = DamageType.FIRE),
        DamageTypeDef("FORCE", "Energie", "✨", "#A970FF", builtIn = DamageType.FORCE),
        DamageTypeDef("LIGHTNING", "Blitz", "⚡", "#4AA8FF", builtIn = DamageType.LIGHTNING),
        DamageTypeDef("NECROTIC", "Nekrotisch", "💀", "#6E9E6E", builtIn = DamageType.NECROTIC),
        DamageTypeDef("PIERCING", "Stich", "🗡", "#B0A89E", builtIn = DamageType.PIERCING),
        DamageTypeDef("POISON", "Gift", "☠", "#6BBF47", builtIn = DamageType.POISON),
        DamageTypeDef("PSYCHIC", "Psychisch", "🧠", "#E870B8", builtIn = DamageType.PSYCHIC),
        DamageTypeDef("RADIANT", "Strahlend", "☀", "#F5D05B", builtIn = DamageType.RADIANT),
        DamageTypeDef("SLASHING", "Hieb", "⚔", "#C2B9AD", builtIn = DamageType.SLASHING),
        DamageTypeDef("THUNDER", "Donner", "💥", "#7D9BFF", builtIn = DamageType.THUNDER),
        DamageTypeDef("HEALING", "Heilung", "❤", "#4EB878", builtIn = DamageType.HEALING),
        DamageTypeDef("TEMP_HP", "Temp. TP", "🛡", "#5BA8C9", builtIn = DamageType.TEMP_HP),
    )

    fun defaultDndSchools(): List<SpellSchoolDef> = listOf(
        SpellSchoolDef("ABJURATION", "Bannmagie", "#5EC8F2", builtIn = SpellSchool.ABJURATION),
        SpellSchoolDef("CONJURATION", "Beschwörung", "#E0B84C", builtIn = SpellSchool.CONJURATION),
        SpellSchoolDef("DIVINATION", "Erkenntnismagie", "#9BB8D9", builtIn = SpellSchool.DIVINATION),
        SpellSchoolDef("ENCHANTMENT", "Verzauberung", "#E870B8", builtIn = SpellSchool.ENCHANTMENT),
        SpellSchoolDef("EVOCATION", "Hervorrufung", "#F27038", builtIn = SpellSchool.EVOCATION),
        SpellSchoolDef("ILLUSION", "Illusion", "#A970FF", builtIn = SpellSchool.ILLUSION),
        SpellSchoolDef("NECROMANCY", "Nekromantie", "#6E9E6E", builtIn = SpellSchool.NECROMANCY),
        SpellSchoolDef("TRANSMUTATION", "Verwandlung", "#4EB878", builtIn = SpellSchool.TRANSMUTATION),
    )

    fun defaultDndClasses(): List<String> = listOf(
        "Barde", "Druide", "Hexenmeister", "Kleriker", "Magier", "Paladin", "Waldläufer", "Zauberer",
    )

    fun defaultDndItemCategories(): List<ItemCategoryDef> = listOf(
        ItemCategoryDef("WEAPON", "Waffen", "⚔", "#D96A4A", defaultHasWeaponStats = true, builtIn = ItemCategory.WEAPON),
        ItemCategoryDef("ARMOR", "Rüstungen", "🛡", "#7A9EC2", defaultHasArmorStats = true, builtIn = ItemCategory.ARMOR),
        ItemCategoryDef("SHIELD", "Schilde", "🔰", "#8BA8C4", defaultHasArmorStats = true, builtIn = ItemCategory.SHIELD),
        ItemCategoryDef("CONSUMABLE", "Tränke & Verbrauch", "🧪", "#4EB878", builtIn = ItemCategory.CONSUMABLE),
        ItemCategoryDef("GEAR", "Ausrüstung", "🎒", "#A89E8C", builtIn = ItemCategory.GEAR),
        ItemCategoryDef("MAGIC_ITEM", "Magisch", "✨", "#A970FF", builtIn = ItemCategory.MAGIC_ITEM),
        ItemCategoryDef("TREASURE", "Schätze", "💎", "#E0B84C", builtIn = ItemCategory.TREASURE),
        ItemCategoryDef("OTHER", "Sonstiges", "◆", "#8A8275", builtIn = ItemCategory.OTHER),
    )

    fun defaultDndItemRarities(): List<ItemRarityDef> = listOf(
        ItemRarityDef("COMMON", "Gewöhnlich", "#A89E8C", order = 0, builtIn = ItemRarity.COMMON),
        ItemRarityDef("UNCOMMON", "Ungewöhnlich", "#4EB878", order = 1, builtIn = ItemRarity.UNCOMMON),
        ItemRarityDef("RARE", "Selten", "#4AA8FF", order = 2, builtIn = ItemRarity.RARE),
        ItemRarityDef("VERY_RARE", "Sehr selten", "#A970FF", order = 3, builtIn = ItemRarity.VERY_RARE),
        ItemRarityDef("LEGENDARY", "Legendär", "#F29D38", order = 4, builtIn = ItemRarity.LEGENDARY),
        ItemRarityDef("ARTIFACT", "Artefakt", "#D94A4A", order = 5, builtIn = ItemRarity.ARTIFACT),
    )

    fun defaultDndCurrencies(): List<CurrencyDef> = listOf(
        CurrencyDef("CP", "Kupfer", "KM", baseUnitMultiplier = 1.0),
        CurrencyDef("SP", "Silber", "SM", baseUnitMultiplier = 10.0),
        CurrencyDef("EP", "Elektrum", "EM", baseUnitMultiplier = 50.0),
        CurrencyDef("GP", "Gold", "GM", baseUnitMultiplier = 100.0),
        CurrencyDef("PP", "Platin", "PM", baseUnitMultiplier = 1000.0),
    )

    fun defaultDndWeaponProperties(): List<String> = listOf(
        "Finesse", "Leicht", "Schwer", "Zweihändig", "Vielseitig", "Wurfwaffe", "Reichweite", "Munition", "Nachladen",
    )

    fun defaultDndEntityTypes(): List<EntityTypeDef> = listOf(
        EntityTypeDef("NPC", "NPC", builtIn = true),
        EntityTypeDef("PC", "PC", builtIn = true),
        EntityTypeDef("Place", "Place", builtIn = true),
        EntityTypeDef("Item", "Item", builtIn = true),
        EntityTypeDef("Monster", "Monster", builtIn = true),
    )

    fun dnd5e(): WorldSettings = WorldSettings(
        presetId = "dnd5e",
        accentColorHex = null,
        enabledGlobalPacks = setOf(PACK_DND5E, PACK_UNIVERSAL),
        weightUnit = "lb",
        distanceUnit = "m",
    )

    fun cyberpunk(): WorldSettings = WorldSettings(
        presetId = "cyberpunk",
        accentColorHex = "#00D4FF",
        enabledGlobalPacks = setOf(PACK_CYBERPUNK, PACK_UNIVERSAL),
        weightUnit = "kg",
        distanceUnit = "m",
        damageTypes = listOf(
            DamageTypeDef("KINETIC", "Kinetisch", "🔫", "#B0A89E", builtIn = DamageType.PIERCING),
            DamageTypeDef("EMP", "EMP", "⚡", "#00D4FF", builtIn = DamageType.LIGHTNING),
            DamageTypeDef("THERMAL", "Plasma", "🔥", "#FF6B35", builtIn = DamageType.FIRE),
            DamageTypeDef("CHEMICAL", "Chemisch", "☣", "#7CFF4A", builtIn = DamageType.POISON),
            DamageTypeDef("NET_ICE", "Neural", "🧠", "#D966FF", builtIn = DamageType.PSYCHIC),
            DamageTypeDef("BLEED", "Blutung", "🩸", "#D94A4A", builtIn = DamageType.SLASHING),
            DamageTypeDef("HEALING", "Med-Gel", "✚", "#4EB878", builtIn = DamageType.HEALING),
        ),
        spellSystem = SpellSystemConfig(
            menuLabel = "Quickhacks",
            minLevel = 1,
            maxLevel = 5,
            zeroLevelLabel = "Basis",
            schools = listOf(
                SpellSchoolDef("COMBAT", "Kampf", "#FF4E6B", builtIn = SpellSchool.EVOCATION),
                SpellSchoolDef("CONTROL", "Kontrolle", "#00D4FF", builtIn = SpellSchool.ENCHANTMENT),
                SpellSchoolDef("COVERT", "Verdeckt", "#A970FF", builtIn = SpellSchool.ILLUSION),
                SpellSchoolDef("ULTIMATE", "Ultimativ", "#FFB703", builtIn = SpellSchool.NECROMANCY),
            ),
            defaultClasses = listOf("Netrunner", "Solo", "Techie", "Fixer", "Rockerboy", "Medtech"),
        ),
        itemCategories = listOf(
            ItemCategoryDef("WEAPON", "Waffen", "🔫", "#FF4E6B", defaultHasWeaponStats = true, builtIn = ItemCategory.WEAPON),
            ItemCategoryDef("CYBERWARE", "Cyberware", "🦾", "#00D4FF", defaultHasArmorStats = true, builtIn = ItemCategory.MAGIC_ITEM),
            ItemCategoryDef("ARMOR", "Panzerung", "🛡", "#6C8EAD", defaultHasArmorStats = true, builtIn = ItemCategory.ARMOR),
            ItemCategoryDef("CONSUMABLE", "Stims & Mods", "💉", "#4EB878", builtIn = ItemCategory.CONSUMABLE),
            ItemCategoryDef("GEAR", "Ausrüstung", "🎒", "#A89E8C", builtIn = ItemCategory.GEAR),
            ItemCategoryDef("OTHER", "Sonstiges", "◆", "#8A8275", builtIn = ItemCategory.OTHER),
        ),
        itemRarities = listOf(
            ItemRarityDef("COMMON", "Tier 1 (Standard)", "#A89E8C", order = 0, builtIn = ItemRarity.COMMON),
            ItemRarityDef("UNCOMMON", "Tier 2 (Uncommon)", "#4EB878", order = 1, builtIn = ItemRarity.UNCOMMON),
            ItemRarityDef("RARE", "Tier 3 (Rare)", "#00D4FF", order = 2, builtIn = ItemRarity.RARE),
            ItemRarityDef("VERY_RARE", "Tier 4 (Epic)", "#A970FF", order = 3, builtIn = ItemRarity.VERY_RARE),
            ItemRarityDef("LEGENDARY", "Tier 5 (Iconic)", "#FFB703", order = 4, builtIn = ItemRarity.LEGENDARY),
        ),
        currencies = listOf(
            CurrencyDef("EDDIE", "Eurodollar", "€$", baseUnitMultiplier = 1.0, allowDecimals = true),
            CurrencyDef("CRED", "Corporate Cred", "CR", baseUnitMultiplier = 100.0, allowDecimals = true),
        ),
        weaponProperties = listOf(
            "Smart", "Tech", "Power", "Schallgedämpft", "Vollauto", "Burst", "Thermisch", "EMP",
        ),
        entityTypes = defaultDndEntityTypes() + listOf(
            EntityTypeDef("Konzern", "Konzern"),
            EntityTypeDef("Fraktion", "Fraktion"),
            EntityTypeDef("Fahrzeug", "Fahrzeug"),
        ),
    )

    fun customBlank(): WorldSettings = dnd5e().copy(
        presetId = "custom",
        enabledGlobalPacks = setOf(PACK_UNIVERSAL),
    )

    val ALL_BUILT_IN: List<Pair<String, () -> WorldSettings>> = listOf(
        "D&D 5e" to ::dnd5e,
        "Cyberpunk / Sci-Fi" to ::cyberpunk,
        "Eigenes / Custom" to ::customBlank,
    )
}

object CurrencyPresets {
    val DND_5E: List<CurrencyDef> = WorldPresets.defaultDndCurrencies()

    val DECIMAL_FANTASY: List<CurrencyDef> = listOf(
        CurrencyDef("CP", "Kupfer", "KM", baseUnitMultiplier = 1.0),
        CurrencyDef("SP", "Silber", "SM", baseUnitMultiplier = 100.0),
        CurrencyDef("GP", "Gold", "GM", baseUnitMultiplier = 10000.0),
        CurrencyDef("PP", "Platin", "PM", baseUnitMultiplier = 1000000.0),
    )

    val DSA: List<CurrencyDef> = listOf(
        CurrencyDef("KR", "Kreuzer", "K", baseUnitMultiplier = 1.0),
        CurrencyDef("HL", "Heller", "H", baseUnitMultiplier = 10.0),
        CurrencyDef("ST", "Silbertaler", "S", baseUnitMultiplier = 100.0),
        CurrencyDef("DU", "Dukaten", "D", baseUnitMultiplier = 1000.0),
    )

    val SINGLE_EURODOLLAR: List<CurrencyDef> = listOf(
        CurrencyDef("EDDIE", "Eurodollar", "€$", baseUnitMultiplier = 1.0, allowDecimals = true),
    )

    val ALL: List<Pair<String, List<CurrencyDef>>> = listOf(
        "D&D 5e (KM/SM/EM/GM/PM)" to DND_5E,
        "Dezimal-Fantasy (100:1)" to DECIMAL_FANTASY,
        "DSA (Dukaten/Silber/Heller/Kreuzer)" to DSA,
        "Einzelwährung (€$ / Credits)" to SINGLE_EURODOLLAR,
    )
}
