package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.data.FuzzyMatcher
import kotlinx.serialization.Serializable

@Serializable
enum class CompendiumScopeFilter {
    ALL,
    CAMPAIGN,
    GLOBAL,
}

@Serializable
enum class SpellSortOrder {
    LEVEL_ASC,
    LEVEL_DESC,
    NAME_ASC,
    NAME_DESC,
    SCHOOL_ASC,
    SCHOOL_DESC,
    RECENT,
}

@Serializable
enum class DamageFilterMetric {
    MIN,
    AVERAGE,
    MAX,
}

@Serializable
enum class ComponentFilterMode {
    ANY,
    REQUIRED,
    EXCLUDED,
}

@Serializable
data class SpellFilterState(
    val query: String = "",
    val scope: CompendiumScopeFilter = CompendiumScopeFilter.ALL,
    val levels: Set<Int> = emptySet(),
    val levelMin: Int? = null,
    val levelMax: Int? = null,
    val school: SpellSchool? = null,
    val schools: Set<String> = emptySet(),
    val className: String? = null,
    val classes: Set<String> = emptySet(),
    val tag: String? = null,
    val tags: Set<String> = emptySet(),
    val sources: Set<String> = emptySet(),
    val includeNoSource: Boolean = false,
    val damageTypes: Set<String> = emptySet(),
    val damageMetric: DamageFilterMetric = DamageFilterMetric.AVERAGE,
    val damageMin: Double? = null,
    val damageMax: Double? = null,
    val hasDamageOnly: Boolean = false,
    val castingTimeQuery: String? = null,
    val filterV: ComponentFilterMode = ComponentFilterMode.ANY,
    val filterS: ComponentFilterMode = ComponentFilterMode.ANY,
    val filterM: ComponentFilterMode = ComponentFilterMode.ANY,
    val concentrationOnly: Boolean = false,
    val ritualOnly: Boolean = false,
    val noVerbalOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    val hasImageOnly: Boolean = false,
    val sortOrder: SpellSortOrder = SpellSortOrder.LEVEL_ASC,
) {
    val activeFilterCount: Int
        get() = buildList {
            if (scope != CompendiumScopeFilter.ALL) add(1)
            if (levels.isNotEmpty() || levelMin != null || levelMax != null) add(1)
            if (school != null || schools.isNotEmpty()) add(1)
            if (className != null || classes.isNotEmpty()) add(1)
            if (tag != null || tags.isNotEmpty()) add(1)
            if (sources.isNotEmpty() || includeNoSource) add(1)
            if (damageTypes.isNotEmpty()) add(1)
            if (damageMin != null || damageMax != null) add(1)
            if (hasDamageOnly) add(1)
            if (!castingTimeQuery.isNullOrBlank()) add(1)
            if (filterV != ComponentFilterMode.ANY || filterS != ComponentFilterMode.ANY || filterM != ComponentFilterMode.ANY) add(1)
            if (concentrationOnly) add(1)
            if (ritualOnly) add(1)
            if (noVerbalOnly) add(1)
            if (favoritesOnly) add(1)
            if (hasImageOnly) add(1)
        }.size

    val hasActiveFilters: Boolean
        get() = query.isNotBlank() || activeFilterCount > 0
}

fun DamageProfile.metricValue(metric: DamageFilterMetric): Double {
    val stats = stats()
    return when (metric) {
        DamageFilterMetric.MIN -> stats.min.toDouble()
        DamageFilterMetric.AVERAGE -> stats.average
        DamageFilterMetric.MAX -> stats.max.toDouble()
    }
}

fun DamageProfile.matchesDamageTypeFilter(wantedTypes: Set<String>): Boolean {
    if (wantedTypes.isEmpty()) return true
    val wantedNorm = wantedTypes.map(::normalizeForSearch).toSet()
    val norm = normalize()
    return norm.components.any { comp ->
        val candidates = buildList {
            add(normalizeForSearch(comp.type.name))
            comp.customTypeName?.takeIf { it.isNotBlank() }?.let { add(normalizeForSearch(it)) }
        }
        candidates.any { it in wantedNorm }
    }
}

fun matchesComponentFilter(hasComponent: Boolean, mode: ComponentFilterMode): Boolean = when (mode) {
    ComponentFilterMode.ANY -> true
    ComponentFilterMode.REQUIRED -> hasComponent
    ComponentFilterMode.EXCLUDED -> !hasComponent
}

/** Lowercases and folds German umlauts and eszett so queries like "laehmung" match "Lähmung". */
fun normalizeForSearch(text: String): String =
    text.lowercase()
        .replace("ä", "ae")
        .replace("ö", "oe")
        .replace("ü", "ue")
        .replace("ß", "ss")
        .trim()

private fun normalizeCompact(text: String): String =
    text.lowercase()
        .replace("ä", "a")
        .replace("ö", "o")
        .replace("ü", "u")
        .replace("ß", "s")
        .trim()

/** Returns true when two strings are within Levenshtein edit distance 1. */
fun levenshteinAtMostOne(a: String, b: String): Boolean {
    if (a == b) return true
    val lenDiff = a.length - b.length
    if (lenDiff > 1 || lenDiff < -1) return false

    var i = 0
    var j = 0
    var edits = 0
    while (i < a.length && j < b.length) {
        if (a[i] == b[j]) {
            i++
            j++
        } else {
            if (++edits > 1) return false
            when {
                a.length > b.length -> i++
                b.length > a.length -> j++
                else -> {
                    i++
                    j++
                }
            }
        }
    }
    if (i < a.length || j < b.length) edits++
    return edits <= 1
}

private val INLINE_TOKEN_REGEX = Regex("""(\w+):(\S+)""")

private val SCHOOL_ALIASES: Map<String, SpellSchool> = buildMap {
    fun add(school: SpellSchool, vararg names: String) {
        for (n in names) put(normalizeForSearch(n), school)
    }
    add(SpellSchool.ABJURATION, "abjuration", "bannmagie", "bann")
    add(SpellSchool.CONJURATION, "conjuration", "beschwoerung", "beschwörung")
    add(SpellSchool.DIVINATION, "divination", "erkenntnismagie", "weissagung")
    add(SpellSchool.ENCHANTMENT, "enchantment", "verzauberung")
    add(SpellSchool.EVOCATION, "evocation", "hervorrufung")
    add(SpellSchool.ILLUSION, "illusion")
    add(SpellSchool.NECROMANCY, "necromancy", "nekromantie")
    add(SpellSchool.TRANSMUTATION, "transmutation", "verwandlung")
    add(SpellSchool.CUSTOM, "custom", "sonstig")
}

private fun parseBoolToken(value: String): Boolean? = when (value.lowercase()) {
    "ja", "yes", "true", "1", "y", "j" -> true
    "nein", "no", "false", "0", "n" -> false
    else -> null
}

private fun parseLevelToken(value: String): Set<Int> {
    val rangeMatch = Regex("""^(\d)-(\d)$""").matchEntire(value.trim())
    if (rangeMatch != null) {
        val start = rangeMatch.groupValues[1].toInt()
        val end = rangeMatch.groupValues[2].toInt()
        return (minOf(start, end)..maxOf(start, end)).filter { it in 0..9 }.toSet()
    }
    val single = value.trim().toIntOrNull()
    return if (single != null && single in 0..9) setOf(single) else emptySet()
}

private data class ParsedSpellQuery(
    val freeText: String,
    val inlineLevels: Set<Int> = emptySet(),
    val inlineSchool: SpellSchool? = null,
    val inlineClass: String? = null,
    val inlineTag: String? = null,
    val inlineConc: Boolean? = null,
    val inlineRitual: Boolean? = null,
)

private fun parseSpellQuery(raw: String): ParsedSpellQuery {
    var inlineLevels = emptySet<Int>()
    var inlineSchool: SpellSchool? = null
    var inlineClass: String? = null
    var inlineTag: String? = null
    var inlineConc: Boolean? = null
    var inlineRitual: Boolean? = null

    val remaining = INLINE_TOKEN_REGEX.replace(raw) { match ->
        val key = match.groupValues[1].lowercase()
        val value = match.groupValues[2]
        when (key) {
            "lv", "lvl", "level", "grad" -> {
                val parsed = parseLevelToken(value)
                if (parsed.isNotEmpty()) {
                    inlineLevels = inlineLevels + parsed
                    ""
                } else match.value
            }
            "conc", "konz", "k" -> {
                val parsed = parseBoolToken(value)
                if (parsed != null) {
                    inlineConc = parsed
                    ""
                } else match.value
            }
            "ritual", "rit", "r" -> {
                val parsed = parseBoolToken(value)
                if (parsed != null) {
                    inlineRitual = parsed
                    ""
                } else match.value
            }
            "class", "klasse", "kl" -> {
                inlineClass = normalizeForSearch(value)
                ""
            }
            "school", "schule", "sch" -> {
                inlineSchool = SCHOOL_ALIASES[normalizeForSearch(value)]
                    ?: SCHOOL_ALIASES.entries.firstOrNull { it.key.startsWith(normalizeForSearch(value)) }?.value
                if (inlineSchool != null) "" else match.value
            }
            "tag" -> {
                inlineTag = normalizeForSearch(value)
                ""
            }
            else -> match.value
        }
    }.trim()

    return ParsedSpellQuery(
        freeText = remaining,
        inlineLevels = inlineLevels,
        inlineSchool = inlineSchool,
        inlineClass = inlineClass,
        inlineTag = inlineTag,
        inlineConc = inlineConc,
        inlineRitual = inlineRitual,
    )
}

internal fun scoreTextMatch(
    rawQuery: String,
    primaryName: String,
    secondaryTokens: List<String>,
    fullText: String,
): Int {
    val qFold = normalizeForSearch(rawQuery)
    val qCompact = normalizeCompact(rawQuery)
    if (qFold.isEmpty()) return 0

    val nameFold = normalizeForSearch(primaryName)
    val nameCompact = normalizeCompact(primaryName)

    if (nameFold == qFold || nameCompact == qCompact) return 1000
    if (nameFold.startsWith(qFold) || nameCompact.startsWith(qCompact)) return 800

    val nameWords = nameFold.split(Regex("""[\s\-/]+""")).filter { it.isNotEmpty() }
    val nameWordsCompact = nameCompact.split(Regex("""[\s\-/]+""")).filter { it.isNotEmpty() }
    if (nameWords.any { it.startsWith(qFold) } || nameWordsCompact.any { it.startsWith(qCompact) }) return 600
    if (nameFold.contains(qFold) || nameCompact.contains(qCompact)) return 400

    // Typo tolerance for single words of length >= 4
    if (qFold.length >= 4) {
        if (nameWords.any { levenshteinAtMostOne(qFold, it) } ||
            nameWordsCompact.any { levenshteinAtMostOne(qCompact, it) } ||
            levenshteinAtMostOne(qFold, nameFold) ||
            levenshteinAtMostOne(qCompact, nameCompact)
        ) {
            return 250
        }
    }

    if (FuzzyMatcher.match(qFold, nameFold) != null) return 250

    val secondaryNorm = secondaryTokens.map(::normalizeForSearch)
    if (secondaryNorm.any { it.contains(qFold) }) return 200

    if (normalizeForSearch(fullText).contains(qFold)) return 100
    return 0
}

fun filterAndRankSpells(
    entries: List<SpellEntry>,
    filter: SpellFilterState,
    schoolLabel: (SpellSchool) -> String = { it.name },
): List<SpellEntry> {
    val parsed = parseSpellQuery(filter.query)

    val effectiveLevels = if (parsed.inlineLevels.isNotEmpty()) {
        if (filter.levels.isEmpty()) parsed.inlineLevels else filter.levels.intersect(parsed.inlineLevels)
    } else {
        filter.levels
    }
    val effectiveSchool = parsed.inlineSchool ?: filter.school
    val effectiveConc = parsed.inlineConc ?: (if (filter.concentrationOnly) true else null)
    val effectiveRitual = parsed.inlineRitual ?: (if (filter.ritualOnly) true else null)

    val filtered = entries.mapNotNull { entry ->
        val s = entry.spell
        when (filter.scope) {
            CompendiumScopeFilter.ALL -> Unit
            CompendiumScopeFilter.CAMPAIGN -> if (entry.isGlobal) return@mapNotNull null
            CompendiumScopeFilter.GLOBAL -> if (!entry.isGlobal) return@mapNotNull null
        }

        if (effectiveLevels.isNotEmpty() && s.level !in effectiveLevels) return@mapNotNull null
        if (filter.levelMin != null && s.level < filter.levelMin) return@mapNotNull null
        if (filter.levelMax != null && s.level > filter.levelMax) return@mapNotNull null
        if (effectiveSchool != null && s.school != effectiveSchool) return@mapNotNull null
        if (filter.schools.isNotEmpty()) {
            val wantedSchools = filter.schools.map(::normalizeForSearch).toSet()
            if (normalizeForSearch(s.school.name) !in wantedSchools) return@mapNotNull null
        }
        if (effectiveConc != null && s.isConcentration != effectiveConc) return@mapNotNull null
        if (effectiveRitual != null && s.isRitual != effectiveRitual) return@mapNotNull null
        if (filter.noVerbalOnly && s.componentV) return@mapNotNull null
        if (!matchesComponentFilter(s.componentV, filter.filterV)) return@mapNotNull null
        if (!matchesComponentFilter(s.componentS, filter.filterS)) return@mapNotNull null
        if (!matchesComponentFilter(s.componentM, filter.filterM)) return@mapNotNull null
        if (filter.favoritesOnly && !s.isFavorite) return@mapNotNull null
        if (filter.hasImageOnly && s.imageFilePath.isNullOrBlank()) return@mapNotNull null

        if (!filter.castingTimeQuery.isNullOrBlank()) {
            val ctNorm = normalizeForSearch(s.castingTime)
            val wantedCt = normalizeForSearch(filter.castingTimeQuery)
            if (wantedCt == "longer") {
                if (ctNorm.contains("aktion") || ctNorm.contains("action") || ctNorm.contains("reaktion") || ctNorm.contains("reaction")) {
                    if (!ctNorm.contains("min") && !ctNorm.contains("stund") && !ctNorm.contains("hour") && !ctNorm.contains("tag") && !ctNorm.contains("day")) {
                        return@mapNotNull null
                    }
                }
            } else if (!ctNorm.contains(wantedCt)) {
                return@mapNotNull null
            }
        }

        if (filter.hasDamageOnly && s.damageProfile.isEmpty()) return@mapNotNull null
        if (filter.damageTypes.isNotEmpty() && !s.damageProfile.matchesDamageTypeFilter(filter.damageTypes)) return@mapNotNull null
        if (filter.damageMin != null || filter.damageMax != null) {
            if (s.damageProfile.isEmpty()) return@mapNotNull null
            val metricVal = s.damageProfile.metricValue(filter.damageMetric)
            if (filter.damageMin != null && metricVal < filter.damageMin) return@mapNotNull null
            if (filter.damageMax != null && metricVal > filter.damageMax) return@mapNotNull null
        }

        if (filter.sources.isNotEmpty() || filter.includeNoSource) {
            val srcBlank = s.source.isNullOrBlank()
            val matchesNoSource = filter.includeNoSource && srcBlank
            val matchesNamedSource = !srcBlank && filter.sources.any { normalizeForSearch(it) == normalizeForSearch(s.source!!) }
            if (!matchesNoSource && !matchesNamedSource) return@mapNotNull null
        }

        if (filter.className != null) {
            val wanted = normalizeForSearch(filter.className)
            if (s.classes.none { normalizeForSearch(it) == wanted }) return@mapNotNull null
        }
        if (filter.classes.isNotEmpty()) {
            val wantedSet = filter.classes.map(::normalizeForSearch).toSet()
            if (s.classes.none { normalizeForSearch(it) in wantedSet }) return@mapNotNull null
        }
        if (parsed.inlineClass != null) {
            if (s.classes.none { normalizeForSearch(it).contains(parsed.inlineClass) }) return@mapNotNull null
        }
        if (filter.tag != null) {
            val wanted = normalizeForSearch(filter.tag)
            if (s.tags.none { normalizeForSearch(it) == wanted }) return@mapNotNull null
        }
        if (filter.tags.isNotEmpty()) {
            val wantedSet = filter.tags.map(::normalizeForSearch).toSet()
            if (s.tags.none { normalizeForSearch(it) in wantedSet }) return@mapNotNull null
        }
        if (parsed.inlineTag != null) {
            if (s.tags.none { normalizeForSearch(it).contains(parsed.inlineTag) }) return@mapNotNull null
        }

        val score = if (parsed.freeText.isNotEmpty()) {
            val secondary = s.tags + s.classes + listOf(s.school.name, schoolLabel(s.school))
            val fullText = listOfNotNull(s.description, s.higherLevels, s.materialDetails, s.attackOrSave).joinToString(" ")
            val matchScore = scoreTextMatch(parsed.freeText, s.name, secondary, fullText)
            if (matchScore == 0) return@mapNotNull null
            matchScore
        } else {
            0
        }

        entry to score
    }

    val comparator = when (filter.sortOrder) {
        SpellSortOrder.LEVEL_ASC -> compareBy<Pair<SpellEntry, Int>> { it.first.spell.level }
            .thenBy { normalizeForSearch(it.first.spell.name) }
        SpellSortOrder.LEVEL_DESC -> compareByDescending<Pair<SpellEntry, Int>> { it.first.spell.level }
            .thenBy { normalizeForSearch(it.first.spell.name) }
        SpellSortOrder.NAME_ASC -> compareBy<Pair<SpellEntry, Int>> { normalizeForSearch(it.first.spell.name) }
        SpellSortOrder.NAME_DESC -> compareByDescending<Pair<SpellEntry, Int>> { normalizeForSearch(it.first.spell.name) }
        SpellSortOrder.SCHOOL_ASC -> compareBy<Pair<SpellEntry, Int>> { normalizeForSearch(schoolLabel(it.first.spell.school)) }
            .thenBy { it.first.spell.level }
            .thenBy { normalizeForSearch(it.first.spell.name) }
        SpellSortOrder.SCHOOL_DESC -> compareByDescending<Pair<SpellEntry, Int>> { normalizeForSearch(schoolLabel(it.first.spell.school)) }
            .thenBy { it.first.spell.level }
            .thenBy { normalizeForSearch(it.first.spell.name) }
        SpellSortOrder.RECENT -> compareByDescending<Pair<SpellEntry, Int>> { it.first.spell.lastViewedAt }
            .thenBy { normalizeForSearch(it.first.spell.name) }
    }

    return if (parsed.freeText.isNotEmpty()) {
        filtered.sortedWith(
            compareByDescending<Pair<SpellEntry, Int>> { it.second }.then(comparator)
        ).map { it.first }
    } else {
        filtered.sortedWith(comparator).map { it.first }
    }
}
