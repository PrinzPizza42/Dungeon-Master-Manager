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

fun defaultCurrencyMultiplier(currencyId: String): Double =
    ItemCurrency.fromStored(currencyId).copperValue.toDouble()

@Serializable
data class CurrencyAmount(
    val amount: Double,
    val currencyId: String = ItemCurrency.GP.name,
)

@Serializable
data class ItemCost(
    val entries: List<CurrencyAmount> = emptyList(),
) {
    constructor(amount: Int, currency: ItemCurrency = ItemCurrency.GP) :
        this(listOf(CurrencyAmount(amount.toDouble(), currency.name)))

    constructor(amount: Double, currency: ItemCurrency = ItemCurrency.GP) :
        this(listOf(CurrencyAmount(amount, currency.name)))

    /** First entry amount rounded to Int, kept for legacy single-currency compatibility. */
    val amount: Int get() = entries.firstOrNull()?.amount?.toInt() ?: 0

    /** First entry currency, kept for legacy single-currency compatibility. */
    val currency: ItemCurrency get() = ItemCurrency.fromStored(entries.firstOrNull()?.currencyId)

    val isEmpty: Boolean get() = entries.isEmpty()

    fun totalBaseUnits(multiplierOf: (String) -> Double = ::defaultCurrencyMultiplier): Double =
        entries.sumOf { it.amount * multiplierOf(it.currencyId) }

    val totalCopper: Long get() = kotlin.math.round(totalBaseUnits()).toLong()

    fun format(currencyLabel: (ItemCurrency) -> String = { it.name }): String =
        formatEntries(
            locale = java.util.Locale.GERMAN,
            labelOf = { id ->
                ItemCurrency.entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
                    ?.let(currencyLabel) ?: id
            },
        )

    fun formatEntries(
        locale: java.util.Locale = java.util.Locale.GERMAN,
        labelOf: (String) -> String = { it },
    ): String {
        if (entries.isEmpty()) return ""
        val nf = java.text.NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            minimumFractionDigits = 0
            maximumFractionDigits = 4
        }
        return entries.joinToString(", ") { entry ->
            val numStr = if (entry.amount % 1.0 == 0.0) {
                entry.amount.toLong().toString()
            } else {
                nf.format(entry.amount)
            }
            "$numStr ${labelOf(entry.currencyId)}"
        }
    }

    /** Returns legacy (costAmount, costCurrency) when representable as a single whole standard D&D currency. */
    fun toLegacyColumns(): Pair<Long?, String?> {
        if (entries.size != 1) return null to null
        val single = entries.first()
        if (single.amount % 1.0 != 0.0) return null to null
        val std = ItemCurrency.entries.firstOrNull { it.name.equals(single.currencyId, ignoreCase = true) }
            ?: return null to null
        return single.amount.toLong() to std.name
    }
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
    val categoryId: String = category.name,
    val rarityId: String = rarity.name,
    val systemPack: String = "dnd5e",
    val imageFilePath: String? = null,
    val consumableEffect: DamageProfile? = null,
    val hiddenEffectDescription: String? = null,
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

internal fun encodeItemCost(cost: ItemCost?): String? =
    cost?.takeIf { it.entries.isNotEmpty() }?.let { itemJson.encodeToString(it) }

internal fun decodeItemCost(raw: String?): ItemCost? {
    if (raw.isNullOrBlank()) return null
    return try {
        itemJson.decodeFromString<ItemCost>(raw).takeIf { it.entries.isNotEmpty() }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun encodeConsumableEffect(profile: DamageProfile?): String? =
    profile?.takeIf { !it.isEmpty() }?.let { itemJson.encodeToString(it) }

internal fun decodeConsumableEffect(raw: String?): DamageProfile? {
    if (raw.isNullOrBlank()) return null
    return try {
        itemJson.decodeFromString<DamageProfile>(raw).takeIf { !it.isEmpty() }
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
    cost = decodeItemCost(costJson) ?: if (costAmount != null && costCurrency != null) {
        ItemCost(costAmount.toDouble(), ItemCurrency.fromStored(costCurrency))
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
    categoryId = category,
    rarityId = rarity,
    systemPack = systemPack,
    imageFilePath = imageFilePath,
    consumableEffect = decodeConsumableEffect(consumableEffectJson),
    hiddenEffectDescription = hiddenEffectDescription,
)

fun AppDatabase.insertItemRecord(record: ItemRecord) {
    val (legacyAmount, legacyCurrency) = record.cost?.toLegacyColumns() ?: (null to null)
    itemQueries.insertItem(
        id = record.id,
        name = record.name,
        category = record.categoryId.ifBlank { record.category.name },
        subCategory = record.subCategory,
        rarity = record.rarityId.ifBlank { record.rarity.name },
        isMagical = if (record.isMagical) 1L else 0L,
        requiresAttunement = if (record.requiresAttunement) 1L else 0L,
        attunementRequirement = record.attunementRequirement,
        costAmount = legacyAmount,
        costCurrency = legacyCurrency,
        weightLb = record.weightLb,
        tagsJson = encodeStringList(record.tags),
        weaponStatsJson = encodeWeaponStats(record.weaponStats),
        armorStatsJson = encodeArmorStats(record.armorStats),
        description = record.description,
        dmNotes = record.dmNotes,
        source = record.source,
        isFavorite = if (record.isFavorite) 1L else 0L,
        lastViewedAt = record.lastViewedAt,
        costJson = encodeItemCost(record.cost),
        systemPack = record.systemPack.ifBlank { "dnd5e" },
        imageFilePath = record.imageFilePath,
        consumableEffectJson = encodeConsumableEffect(record.consumableEffect),
        hiddenEffectDescription = record.hiddenEffectDescription?.trim()?.ifBlank { null },
    )
}

fun AppDatabase.updateItemRecord(record: ItemRecord) {
    val (legacyAmount, legacyCurrency) = record.cost?.toLegacyColumns() ?: (null to null)
    itemQueries.updateItem(
        name = record.name,
        category = record.categoryId.ifBlank { record.category.name },
        subCategory = record.subCategory,
        rarity = record.rarityId.ifBlank { record.rarity.name },
        isMagical = if (record.isMagical) 1L else 0L,
        requiresAttunement = if (record.requiresAttunement) 1L else 0L,
        attunementRequirement = record.attunementRequirement,
        costAmount = legacyAmount,
        costCurrency = legacyCurrency,
        weightLb = record.weightLb,
        tagsJson = encodeStringList(record.tags),
        weaponStatsJson = encodeWeaponStats(record.weaponStats),
        armorStatsJson = encodeArmorStats(record.armorStats),
        description = record.description,
        dmNotes = record.dmNotes,
        source = record.source,
        costJson = encodeItemCost(record.cost),
        systemPack = record.systemPack.ifBlank { "dnd5e" },
        imageFilePath = record.imageFilePath,
        consumableEffectJson = encodeConsumableEffect(record.consumableEffect),
        hiddenEffectDescription = record.hiddenEffectDescription?.trim()?.ifBlank { null },
        id = record.id,
    )
}
