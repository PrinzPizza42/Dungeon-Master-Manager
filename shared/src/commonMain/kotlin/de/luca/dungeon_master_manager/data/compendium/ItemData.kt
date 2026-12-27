package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.database.AppDatabase
import de.luca.dungeonmastermanager.database.Item
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class ItemCategory {
    WEAPON,
    ARMOR,
    SHIELD,
    CONSUMABLE,
    GEAR,
    MAGIC_ITEM,
    TREASURE,
    OTHER;

    companion object {
        fun fromStored(raw: String?): ItemCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

@Serializable
enum class ItemRarity {
    COMMON,
    UNCOMMON,
    RARE,
    VERY_RARE,
    LEGENDARY,
    ARTIFACT;

    companion object {
        fun fromStored(raw: String?): ItemRarity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: COMMON
    }
}

@Serializable
enum class ItemCurrency(val copperValue: Int) {
    CP(1),
    SP(10),
    EP(50),
    GP(100),
    PP(1000);

    companion object {
        fun fromStored(raw: String?): ItemCurrency =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GP
    }
}

@Serializable
data class ItemCost(
    val amount: Int,
    val currency: ItemCurrency = ItemCurrency.GP,
) {
    val totalCopper: Long get() = amount.toLong() * currency.copperValue.toLong()

    fun format(currencyLabel: (ItemCurrency) -> String = { it.name }): String =
        "$amount ${currencyLabel(currency)}"
}

@Serializable
data class ArmorStats(
    val baseAc: Int,
    val addsDex: Boolean = false,
    val maxDexBonus: Int? = null,
    val isAcBonus: Boolean = false,
    val magicAcBonus: Int = 0,
    val minStrength: Int? = null,
    val stealthDisadvantage: Boolean = false,
) {
    fun formatAc(dexLabel: String = "GES", maxLabel: String = "max."): String {
        val totalBase = baseAc + magicAcBonus
        return if (isAcBonus) {
            if (totalBase >= 0) "+$totalBase" else "$totalBase"
        } else {
            buildString {
                append(totalBase)
                if (addsDex) {
                    append(" + ").append(dexLabel)
                    if (maxDexBonus != null) {
                        append(" (").append(maxLabel).append(" +").append(maxDexBonus).append(')')
                    }
                }
            }
        }
    }
}

@Serializable
data class WeaponStats(
    val damage: DamageProfile = DamageProfile.Empty,
    val versatileDamage: DamageProfile? = null,
    val attackBonus: Int = 0,
    val normalRangeMeters: Int? = null,
    val longRangeMeters: Int? = null,
    val properties: List<String> = emptyList(),
) {
    fun formatRange(): String? = when {
        normalRangeMeters != null && longRangeMeters != null -> "$normalRangeMeters/$longRangeMeters m"
        normalRangeMeters != null -> "$normalRangeMeters m"
        else -> null
    }
}

@Serializable
data class ItemRecord(
    val id: String,
    val name: String,
    val category: ItemCategory = ItemCategory.GEAR,
    val subCategory: String? = null,
    val rarity: ItemRarity = ItemRarity.COMMON,
    val isMagical: Boolean = false,
    val requiresAttunement: Boolean = false,
    val attunementRequirement: String? = null,
    val cost: ItemCost? = null,
    val weightLb: Double? = null,
    val tags: List<String> = emptyList(),
    val weaponStats: WeaponStats? = null,
    val armorStats: ArmorStats? = null,
    val description: String = "",
    val dmNotes: String? = null,
    val source: String? = null,
    val isFavorite: Boolean = false,
    val lastViewedAt: Long = 0L,
)

data class ItemEntry(
    val item: ItemRecord,
    val isGlobal: Boolean,
)

private val itemJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

internal fun encodeWeaponStats(stats: WeaponStats?): String? =
    stats?.let { itemJson.encodeToString(it) }

internal fun decodeWeaponStats(raw: String?): WeaponStats? {
    if (raw.isNullOrBlank()) return null
    return try {
        itemJson.decodeFromString<WeaponStats>(raw)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun encodeArmorStats(stats: ArmorStats?): String? =
    stats?.let { itemJson.encodeToString(it) }

internal fun decodeArmorStats(raw: String?): ArmorStats? {
    if (raw.isNullOrBlank()) return null
    return try {
        itemJson.decodeFromString<ArmorStats>(raw)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

fun Item.toRecord(): ItemRecord = ItemRecord(
    id = id,
    name = name,
    category = ItemCategory.fromStored(category),
    subCategory = subCategory,
    rarity = ItemRarity.fromStored(rarity),
    isMagical = isMagical != 0L,
    requiresAttunement = requiresAttunement != 0L,
    attunementRequirement = attunementRequirement,
    cost = if (costAmount != null && costCurrency != null) {
        ItemCost(costAmount.toInt(), ItemCurrency.fromStored(costCurrency))
    } else null,
    weightLb = weightLb,
    tags = decodeStringList(tagsJson),
    weaponStats = decodeWeaponStats(weaponStatsJson),
    armorStats = decodeArmorStats(armorStatsJson),
    description = description,
    dmNotes = dmNotes,
    source = source,
    isFavorite = isFavorite != 0L,
    lastViewedAt = lastViewedAt,
)

fun AppDatabase.insertItemRecord(record: ItemRecord) {
    itemQueries.insertItem(
        id = record.id,
        name = record.name,
        category = record.category.name,
        subCategory = record.subCategory,
        rarity = record.rarity.name,
        isMagical = if (record.isMagical) 1L else 0L,
        requiresAttunement = if (record.requiresAttunement) 1L else 0L,
        attunementRequirement = record.attunementRequirement,
        costAmount = record.cost?.amount?.toLong(),
        costCurrency = record.cost?.currency?.name,
        weightLb = record.weightLb,
        tagsJson = encodeStringList(record.tags),
        weaponStatsJson = encodeWeaponStats(record.weaponStats),
        armorStatsJson = encodeArmorStats(record.armorStats),
        description = record.description,
        dmNotes = record.dmNotes,
        source = record.source,
        isFavorite = if (record.isFavorite) 1L else 0L,
        lastViewedAt = record.lastViewedAt,
    )
}

fun AppDatabase.updateItemRecord(record: ItemRecord) {
    itemQueries.updateItem(
        name = record.name,
        category = record.category.name,
        subCategory = record.subCategory,
        rarity = record.rarity.name,
        isMagical = if (record.isMagical) 1L else 0L,
        requiresAttunement = if (record.requiresAttunement) 1L else 0L,
        attunementRequirement = record.attunementRequirement,
        costAmount = record.cost?.amount?.toLong(),
        costCurrency = record.cost?.currency?.name,
        weightLb = record.weightLb,
        tagsJson = encodeStringList(record.tags),
        weaponStatsJson = encodeWeaponStats(record.weaponStats),
        armorStatsJson = encodeArmorStats(record.armorStats),
        description = record.description,
        dmNotes = record.dmNotes,
        source = record.source,
        id = record.id,
    )
}
