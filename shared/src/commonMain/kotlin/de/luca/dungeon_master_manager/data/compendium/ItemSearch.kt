package de.luca.dungeon_master_manager.data.compendium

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

data class ItemFilterState(
    val query: String = "",
    val scope: CompendiumScopeFilter = CompendiumScopeFilter.ALL,
    val categories: Set<ItemCategory> = emptySet(),
    val rarity: ItemRarity? = null,
    val magicalOnly: Boolean = false,
    val attunementOnly: Boolean = false,
    val stealthOkOnly: Boolean = false,
    val weaponProperty: String? = null,
    val tag: String? = null,
    val favoritesOnly: Boolean = false,
    val sortOrder: ItemSortOrder = ItemSortOrder.NAME_ASC,
) {
    val hasActiveFilters: Boolean
        get() = query.isNotBlank() ||
            scope != CompendiumScopeFilter.ALL ||
            categories.isNotEmpty() ||
            rarity != null ||
            magicalOnly ||
            attunementOnly ||
            stealthOkOnly ||
            weaponProperty != null ||
            tag != null ||
            favoritesOnly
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
        if (effectiveRarity != null && item.rarity != effectiveRarity) return@mapNotNull null
        if (effectiveMagical != null && item.isMagical != effectiveMagical) return@mapNotNull null
        if (effectiveAttunement != null && item.requiresAttunement != effectiveAttunement) return@mapNotNull null
        if (filter.favoritesOnly && !item.isFavorite) return@mapNotNull null
        if (filter.stealthOkOnly && item.armorStats?.stealthDisadvantage == true) return@mapNotNull null

        if (filter.weaponProperty != null) {
            val wanted = normalizeForSearch(filter.weaponProperty)
            val props = item.weaponStats?.properties.orEmpty()
            if (props.none { normalizeForSearch(it) == wanted }) return@mapNotNull null
        }
        if (parsed.inlineProp != null) {
            val props = item.weaponStats?.properties.orEmpty()
            if (props.none { normalizeForSearch(it).contains(parsed.inlineProp) }) return@mapNotNull null
        }
        if (filter.tag != null) {
            val wanted = normalizeForSearch(filter.tag)
            if (item.tags.none { normalizeForSearch(it) == wanted }) return@mapNotNull null
        }
        if (parsed.inlineTag != null) {
            if (item.tags.none { normalizeForSearch(it).contains(parsed.inlineTag) }) return@mapNotNull null
        }

        val score = if (parsed.freeText.isNotEmpty()) {
            val secondary = item.tags +
                item.weaponStats?.properties.orEmpty() +
                listOfNotNull(item.subCategory, item.category.name, categoryLabel(item.category))
            val publicText = listOfNotNull(item.description, item.attunementRequirement, item.source).joinToString(" ")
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
