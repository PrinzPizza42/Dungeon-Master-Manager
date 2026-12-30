package de.luca.dungeon_master_manager.data.compendium

import kotlinx.serialization.Serializable

@Serializable
enum class ItemSortOrder {
    NAME_ASC,
    NAME_DESC,
    CATEGORY_ASC,
    CATEGORY_DESC,
    COST_ASC,
    COST_DESC,
    WEIGHT_ASC,
    WEIGHT_DESC,
    RARITY_ASC,
    RARITY_DESC,
    RECENT,
}

@Serializable
data class ItemFilterState(
    val query: String = "",
    val scope: CompendiumScopeFilter = CompendiumScopeFilter.ALL,
    val categories: Set<ItemCategory> = emptySet(),
    val categoryIds: Set<String> = emptySet(),
    val subCategories: Set<String> = emptySet(),
    val rarity: ItemRarity? = null,
    val rarities: Set<String> = emptySet(),
    val magicalOnly: Boolean = false,
    val attunementOnly: Boolean = false,
    val stealthOkOnly: Boolean = false,
    val weaponProperty: String? = null,
    val weaponProperties: Set<String> = emptySet(),
    val armorAcMin: Int? = null,
    val armorAcMax: Int? = null,
    val maxStrengthAllowed: Int? = null,
    val priceMinBase: Double? = null,
    val priceMaxBase: Double? = null,
    val damageTypes: Set<String> = emptySet(),
    val damageMetric: DamageFilterMetric = DamageFilterMetric.AVERAGE,
    val damageMin: Double? = null,
    val damageMax: Double? = null,
    val tag: String? = null,
    val tags: Set<String> = emptySet(),
    val sources: Set<String> = emptySet(),
    val includeNoSource: Boolean = false,
    val favoritesOnly: Boolean = false,
    val hasImageOnly: Boolean = false,
    val sortOrder: ItemSortOrder = ItemSortOrder.NAME_ASC,
) {
    val activeFilterCount: Int
        get() = buildList {
            if (scope != CompendiumScopeFilter.ALL) add(1)
            if (categories.isNotEmpty() || categoryIds.isNotEmpty()) add(1)
            if (subCategories.isNotEmpty()) add(1)
            if (rarity != null || rarities.isNotEmpty()) add(1)
            if (magicalOnly) add(1)
            if (attunementOnly) add(1)
            if (stealthOkOnly) add(1)
            if (weaponProperty != null || weaponProperties.isNotEmpty()) add(1)
            if (armorAcMin != null || armorAcMax != null || maxStrengthAllowed != null) add(1)
            if (priceMinBase != null || priceMaxBase != null) add(1)
            if (damageTypes.isNotEmpty() || damageMin != null || damageMax != null) add(1)
            if (tag != null || tags.isNotEmpty()) add(1)
            if (sources.isNotEmpty() || includeNoSource) add(1)
            if (favoritesOnly) add(1)
            if (hasImageOnly) add(1)
        }.size

    val hasActiveFilters: Boolean
        get() = query.isNotBlank() || activeFilterCount > 0
}

private val INLINE_ITEM_TOKEN_REGEX = Regex("""(\w+):(\S+)""")

private val CATEGORY_ALIASES: Map<String, ItemCategory> = buildMap {
    fun add(cat: ItemCategory, vararg names: String) {
        for (n in names) put(normalizeForSearch(n), cat)
    }
    add(ItemCategory.WEAPON, "weapon", "waffe", "waffen")
    add(ItemCategory.ARMOR, "armor", "ruestung", "rüstung")
    add(ItemCategory.SHIELD, "shield", "schild", "schilde")
    add(ItemCategory.CONSUMABLE, "consumable", "trank", "verbrauch", "potion")
    add(ItemCategory.GEAR, "gear", "ausruestung", "ausrüstung")
    add(ItemCategory.MAGIC_ITEM, "magic_item", "magisch", "magic", "artefakt")
    add(ItemCategory.TREASURE, "treasure", "schatz", "edelstein")
    add(ItemCategory.OTHER, "other", "sonstig", "sonstiges")
}

private val RARITY_ALIASES: Map<String, ItemRarity> = buildMap {
    fun add(rar: ItemRarity, vararg names: String) {
        for (n in names) put(normalizeForSearch(n), rar)
    }
    add(ItemRarity.COMMON, "common", "gewoehnlich", "gewöhnlich", "haeufig")
    add(ItemRarity.UNCOMMON, "uncommon", "ungewoehnlich", "ungewöhnlich")
    add(ItemRarity.RARE, "rare", "selten")
    add(ItemRarity.VERY_RARE, "very_rare", "sehrselten", "sehr_selten")
    add(ItemRarity.LEGENDARY, "legendary", "legendaer", "legendär")
    add(ItemRarity.ARTIFACT, "artifact", "artefakt")
}

private fun parseItemBoolToken(value: String): Boolean? = when (value.lowercase()) {
    "ja", "yes", "true", "1", "y", "j" -> true
    "nein", "no", "false", "0", "n" -> false
    else -> null
}

private data class ParsedItemQuery(
    val freeText: String,
    val inlineCategory: ItemCategory? = null,
    val inlineRarity: ItemRarity? = null,
    val inlineProp: String? = null,
    val inlineMagical: Boolean? = null,
    val inlineAttunement: Boolean? = null,
    val inlineTag: String? = null,
)

private fun parseItemQuery(raw: String): ParsedItemQuery {
    var inlineCategory: ItemCategory? = null
    var inlineRarity: ItemRarity? = null
    var inlineProp: String? = null
    var inlineMagical: Boolean? = null
    var inlineAttunement: Boolean? = null
    var inlineTag: String? = null

    val remaining = INLINE_ITEM_TOKEN_REGEX.replace(raw) { match ->
        val key = match.groupValues[1].lowercase()
        val value = match.groupValues[2]
        val normVal = normalizeForSearch(value)
        when (key) {
            "cat", "kat", "category", "kategorie" -> {
                inlineCategory = CATEGORY_ALIASES[normVal]
                    ?: CATEGORY_ALIASES.entries.firstOrNull { it.key.startsWith(normVal) }?.value
                if (inlineCategory != null) "" else match.value
            }
            "rar", "rarity", "selten", "seltenheit" -> {
                inlineRarity = RARITY_ALIASES[normVal]
                    ?: RARITY_ALIASES.entries.firstOrNull { it.key.startsWith(normVal) }?.value
                if (inlineRarity != null) "" else match.value
            }
            "prop", "eigenschaft" -> {
                inlineProp = normVal
                ""
            }
            "magisch", "magic" -> {
                val parsed = parseItemBoolToken(value)
                if (parsed != null) {
                    inlineMagical = parsed
                    ""
                } else match.value
            }
            "attune", "einstimmung" -> {
                val parsed = parseItemBoolToken(value)
                if (parsed != null) {
                    inlineAttunement = parsed
                    ""
                } else match.value
            }
            "tag" -> {
                inlineTag = normVal
                ""
            }
            else -> match.value
        }
    }.trim()

    return ParsedItemQuery(
        freeText = remaining,
        inlineCategory = inlineCategory,
        inlineRarity = inlineRarity,
        inlineProp = inlineProp,
        inlineMagical = inlineMagical,
        inlineAttunement = inlineAttunement,
        inlineTag = inlineTag,
    )
}

fun filterAndRankItems(
    entries: List<ItemEntry>,
    filter: ItemFilterState,
    categoryLabel: (ItemCategory) -> String = { it.name },
): List<ItemEntry> {
    val parsed = parseItemQuery(filter.query)

    val effectiveCategories = if (parsed.inlineCategory != null) {
        if (filter.categories.isEmpty()) setOf(parsed.inlineCategory)
        else filter.categories.intersect(setOf(parsed.inlineCategory))
    } else {
        filter.categories
    }
    val effectiveRarity = parsed.inlineRarity ?: filter.rarity
    val effectiveMagical = parsed.inlineMagical ?: (if (filter.magicalOnly) true else null)
    val effectiveAttunement = parsed.inlineAttunement ?: (if (filter.attunementOnly) true else null)

    val filtered = entries.mapNotNull { entry ->
        val item = entry.item
        when (filter.scope) {
            CompendiumScopeFilter.ALL -> Unit
            CompendiumScopeFilter.CAMPAIGN -> if (entry.isGlobal) return@mapNotNull null
            CompendiumScopeFilter.GLOBAL -> if (!entry.isGlobal) return@mapNotNull null
        }

        if (parsed.inlineCategory != null && effectiveCategories.isEmpty()) return@mapNotNull null
        if (effectiveCategories.isNotEmpty() && item.category !in effectiveCategories) return@mapNotNull null
        if (filter.categoryIds.isNotEmpty()) {
            val wantedCats = filter.categoryIds.map(::normalizeForSearch).toSet()
            if (normalizeForSearch(item.category.name) !in wantedCats) return@mapNotNull null
        }
        if (filter.subCategories.isNotEmpty()) {
            val wantedSubs = filter.subCategories.map(::normalizeForSearch).toSet()
            if (item.subCategory.isNullOrBlank() || normalizeForSearch(item.subCategory) !in wantedSubs) return@mapNotNull null
        }
        if (effectiveRarity != null && item.rarity != effectiveRarity) return@mapNotNull null
        if (filter.rarities.isNotEmpty()) {
            val wantedRar = filter.rarities.map(::normalizeForSearch).toSet()
            if (normalizeForSearch(item.rarity.name) !in wantedRar) return@mapNotNull null
        }
        if (effectiveMagical != null && item.isMagical != effectiveMagical) return@mapNotNull null
        if (effectiveAttunement != null && item.requiresAttunement != effectiveAttunement) return@mapNotNull null
        if (filter.favoritesOnly && !item.isFavorite) return@mapNotNull null
        if (filter.hasImageOnly && item.imageFilePath.isNullOrBlank()) return@mapNotNull null
        if (filter.stealthOkOnly && item.armorStats?.stealthDisadvantage == true) return@mapNotNull null

        if (filter.armorAcMin != null || filter.armorAcMax != null || filter.maxStrengthAllowed != null) {
            val armor = item.armorStats ?: return@mapNotNull null
            val totalAc = armor.baseAc + armor.magicAcBonus
            if (filter.armorAcMin != null && totalAc < filter.armorAcMin) return@mapNotNull null
            if (filter.armorAcMax != null && totalAc > filter.armorAcMax) return@mapNotNull null
            if (filter.maxStrengthAllowed != null && (armor.minStrength ?: 0) > filter.maxStrengthAllowed) return@mapNotNull null
        }

        if (filter.priceMinBase != null || filter.priceMaxBase != null) {
            val baseUnits = item.cost?.totalBaseUnits() ?: return@mapNotNull null
            if (filter.priceMinBase != null && baseUnits < filter.priceMinBase) return@mapNotNull null
            if (filter.priceMaxBase != null && baseUnits > filter.priceMaxBase) return@mapNotNull null
        }

        if (filter.damageTypes.isNotEmpty() || filter.damageMin != null || filter.damageMax != null) {
            val dmg = item.weaponStats?.damage?.takeIf { !it.isEmpty() }
                ?: item.consumableEffect?.takeIf { !it.isEmpty() }
                ?: return@mapNotNull null
            if (filter.damageTypes.isNotEmpty() && !dmg.matchesDamageTypeFilter(filter.damageTypes)) return@mapNotNull null
            val metricVal = dmg.metricValue(filter.damageMetric)
            if (filter.damageMin != null && metricVal < filter.damageMin) return@mapNotNull null
            if (filter.damageMax != null && metricVal > filter.damageMax) return@mapNotNull null
        }

        if (filter.sources.isNotEmpty() || filter.includeNoSource) {
            val srcBlank = item.source.isNullOrBlank()
            val matchesNoSource = filter.includeNoSource && srcBlank
            val matchesNamedSource = !srcBlank && filter.sources.any { normalizeForSearch(it) == normalizeForSearch(item.source!!) }
            if (!matchesNoSource && !matchesNamedSource) return@mapNotNull null
        }

        if (filter.weaponProperty != null) {
            val wanted = normalizeForSearch(filter.weaponProperty)
            val props = item.weaponStats?.properties.orEmpty()
            if (props.none { normalizeForSearch(it) == wanted }) return@mapNotNull null
        }
        if (filter.weaponProperties.isNotEmpty()) {
            val wantedSet = filter.weaponProperties.map(::normalizeForSearch).toSet()
            val props = item.weaponStats?.properties.orEmpty()
            if (props.none { normalizeForSearch(it) in wantedSet }) return@mapNotNull null
        }
        if (parsed.inlineProp != null) {
            val props = item.weaponStats?.properties.orEmpty()
            if (props.none { normalizeForSearch(it).contains(parsed.inlineProp) }) return@mapNotNull null
        }
        if (filter.tag != null) {
            val wanted = normalizeForSearch(filter.tag)
            if (item.tags.none { normalizeForSearch(it) == wanted }) return@mapNotNull null
        }
        if (filter.tags.isNotEmpty()) {
            val wantedSet = filter.tags.map(::normalizeForSearch).toSet()
            if (item.tags.none { normalizeForSearch(it) in wantedSet }) return@mapNotNull null
        }
        if (parsed.inlineTag != null) {
            if (item.tags.none { normalizeForSearch(it).contains(parsed.inlineTag) }) return@mapNotNull null
        }

        val score = if (parsed.freeText.isNotEmpty()) {
            val secondary = item.tags +
                item.weaponStats?.properties.orEmpty() +
                listOfNotNull(item.subCategory, item.category.name, categoryLabel(item.category))
            val publicText = listOfNotNull(item.description, item.hiddenEffectDescription, item.attunementRequirement, item.source).joinToString(" ")
            val mainScore = scoreTextMatch(parsed.freeText, item.name, secondary, publicText)
            if (mainScore > 0) {
                mainScore
            } else {
                // DM search can find cursed items by secret keyword at lower rank
                val dmText = item.dmNotes.orEmpty()
                if (dmText.isNotBlank() && normalizeForSearch(dmText).contains(normalizeForSearch(parsed.freeText))) {
                    50
                } else {
                    return@mapNotNull null
                }
            }
        } else {
            0
        }

        entry to score
    }

    val comparator = when (filter.sortOrder) {
        ItemSortOrder.NAME_ASC -> compareBy<Pair<ItemEntry, Int>> { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.NAME_DESC -> compareByDescending<Pair<ItemEntry, Int>> { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.CATEGORY_ASC -> compareBy<Pair<ItemEntry, Int>> { normalizeForSearch(categoryLabel(it.first.item.category)) }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.CATEGORY_DESC -> compareByDescending<Pair<ItemEntry, Int>> { normalizeForSearch(categoryLabel(it.first.item.category)) }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.COST_ASC -> compareBy<Pair<ItemEntry, Int>> { it.first.item.cost?.totalCopper ?: Long.MAX_VALUE }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.COST_DESC -> compareByDescending<Pair<ItemEntry, Int>> { it.first.item.cost?.totalCopper ?: -1L }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.WEIGHT_ASC -> compareBy<Pair<ItemEntry, Int>> { it.first.item.weightLb ?: Double.MAX_VALUE }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.WEIGHT_DESC -> compareByDescending<Pair<ItemEntry, Int>> { it.first.item.weightLb ?: -1.0 }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.RARITY_ASC -> compareBy<Pair<ItemEntry, Int>> { it.first.item.rarity.ordinal }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.RARITY_DESC -> compareByDescending<Pair<ItemEntry, Int>> { it.first.item.rarity.ordinal }
            .thenBy { normalizeForSearch(it.first.item.name) }
        ItemSortOrder.RECENT -> compareByDescending<Pair<ItemEntry, Int>> { it.first.item.lastViewedAt }
            .thenBy { normalizeForSearch(it.first.item.name) }
    }

    return if (parsed.freeText.isNotEmpty()) {
        filtered.sortedWith(
            compareByDescending<Pair<ItemEntry, Int>> { it.second }.then(comparator)
        ).map { it.first }
    } else {
        filtered.sortedWith(comparator).map { it.first }
    }
}
