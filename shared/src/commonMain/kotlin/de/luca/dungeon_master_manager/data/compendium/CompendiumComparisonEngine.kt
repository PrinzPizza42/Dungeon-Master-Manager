package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.data.WorldSettings
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

enum class CompendiumCompareKind { ITEM, SPELL }

enum class ComparisonEvalMode { BETTER_WORSE, NEUTRAL_DIFF }

enum class CellDiffStatus { BASELINE, SAME, BETTER, WORSE, NEUTRAL_DIFF }

enum class SetTokenState { COMMON, ADDED, REMOVED }

data class SetDiffToken(
    val label: String,
    val state: SetTokenState,
)

data class ComparisonColumnHeader(
    val key: String,
    val title: String,
    val subtitle: String,
    val badges: List<String>,
    val accentColorHex: String? = null,
    val imageFilePath: String? = null,
    val isGlobal: Boolean = false,
    val isBaseline: Boolean = false,
)

data class ComparisonCell(
    val displayText: String,
    val status: CellDiffStatus,
    val deltaText: String? = null,
    val damageProfile: DamageProfile? = null,
    val setDiff: List<SetDiffToken>? = null,
)

data class ComparisonRow(
    val id: String,
    val sectionId: String,
    val label: String,
    val cells: List<ComparisonCell>,
    val allIdentical: Boolean,
    val showDexStepper: Boolean = false,
)

data class ComparisonMatrix(
    val columns: List<ComparisonColumnHeader>,
    val sections: List<Pair<String, String>>,
    val rows: List<ComparisonRow>,
)

data class ItemComparisonLabels(
    val sectionBasic: String = "Basis",
    val sectionArmor: String = "Rüstung",
    val sectionWeapon: String = "Waffe & Schaden",
    val sectionProperties: String = "Eigenschaften",
    val sectionDescription: String = "Beschreibung",
    val category: String = "Kategorie",
    val subCategory: String = "Unterkategorie",
    val rarity: String = "Seltenheit",
    val cost: String = "Kosten",
    val weight: String = "Gewicht",
    val magical: String = "Magisch",
    val attunement: String = "Einstimmung",
    val source: String = "Quelle",
    val armorClass: String = "RK",
    val dexShort: String = "GES",
    val magicAcBonus: String = "Mag. RK-Bonus",
    val minStrength: String = "Min. Stärke",
    val stealthDisadvantage: String = "Heimlichkeit",
    val stealthDisadvText: String = "Nachteil",
    val stealthOkText: String = "OK",
    val damage: String = "Schaden",
    val versatileDamage: String = "Vielseitig",
    val attackBonus: String = "Angriffsbonus",
    val range: String = "Reichweite",
    val weaponProperties: String = "Waffen-Eigenschaften",
    val tags: String = "Tags",
    val description: String = "Beschreibung",
    val yes: String = "Ja",
    val no: String = "Nein",
    val avgSymbol: String = "Ø",
)

data class SpellComparisonLabels(
    val sectionSpellData: String = "Zauberdaten",
    val sectionDamage: String = "Schaden & Effekt",
    val sectionDescription: String = "Beschreibung",
    val level: String = "Grad",
    val school: String = "Schule",
    val castingTime: String = "Zeitaufwand",
    val range: String = "Reichweite",
    val components: String = "Komponenten",
    val duration: String = "Wirkungsdauer",
    val concentration: String = "Konzentration",
    val ritual: String = "Ritual",
    val attackOrSave: String = "Angriff / Rettungswurf",
    val classes: String = "Klassen",
    val tags: String = "Tags",
    val source: String = "Quelle",
    val damage: String = "Schaden / Heilung",
    val description: String = "Beschreibung",
    val higherLevels: String = "Auf höheren Graden",
    val yes: String = "Ja",
    val no: String = "Nein",
    val avgSymbol: String = "Ø",
)

/**
 * Computes effective AC for an armor/shield given a character's DEX modifier.
 * For AC bonuses (shields/rings), returns the bonus itself (`baseAc + magicAcBonus`).
 */
fun ArmorStats.effectiveAc(dexModifier: Int): Int {
    val totalBase = baseAc + magicAcBonus
    if (isAcBonus) return totalBase
    if (!addsDex) return totalBase
    val appliedDex = maxDexBonus?.let { dexModifier.coerceAtMost(it) } ?: dexModifier
    return totalBase + appliedDex
}

fun buildItemComparisonMatrix(
    entries: List<ItemEntry>,
    baselineKey: String? = null,
    worldSettings: WorldSettings = de.luca.dungeon_master_manager.data.WorldPresets.dnd5e(),
    evalMode: ComparisonEvalMode = ComparisonEvalMode.BETTER_WORSE,
    dexModifier: Int = 2,
    locale: Locale = Locale.GERMAN,
    labels: ItemComparisonLabels = ItemComparisonLabels(),
    dieLetter: String = "W",
    categoryLabel: (ItemRecord) -> String = { rec ->
        worldSettings.itemCategories.firstOrNull {
            it.id.equals(rec.categoryId, ignoreCase = true) || it.builtIn == rec.category
        }?.name ?: rec.category.name
    },
    rarityLabel: (ItemRecord) -> String = { rec ->
        worldSettings.itemRarities.firstOrNull {
            it.id.equals(rec.rarityId, ignoreCase = true) || it.builtIn == rec.rarity
        }?.name ?: rec.rarity.name
    },
    damageTypeLabel: (DamageType, String?) -> String = { t, custom ->
        custom ?: worldSettings.damageTypes.firstOrNull { it.builtIn == t }?.name ?: t.name
    },
): ComparisonMatrix {
    if (entries.isEmpty()) return ComparisonMatrix(emptyList(), emptyList(), emptyList())

    val keys = entries.map { "${it.isGlobal}:${it.item.id}" }
    val baseIdx = keys.indexOf(baselineKey).let { if (it >= 0) it else 0 }

    val columns = entries.mapIndexed { idx, entry ->
        val item = entry.item
        val catName = categoryLabel(item)
        val rarName = rarityLabel(item)
        val rarHex = worldSettings.itemRarities.firstOrNull {
            it.id.equals(item.rarityId, ignoreCase = true) || it.builtIn == item.rarity
        }?.colorHex
        val badges = buildList {
            if (item.isMagical) add("✦ ${labels.magical}")
            if (item.requiresAttunement) add(labels.attunement)
            item.armorStats?.let { add("${labels.armorClass} ${it.effectiveAc(dexModifier)}") }
        }
        ComparisonColumnHeader(
            key = keys[idx],
            title = item.name,
            subtitle = "$catName · $rarName",
            badges = badges,
            accentColorHex = rarHex,
            imageFilePath = item.imageFilePath,
            isGlobal = entry.isGlobal,
            isBaseline = idx == baseIdx,
        )
    }

    val sections = mutableListOf<Pair<String, String>>()
    val rows = mutableListOf<ComparisonRow>()
    val nf = numberFormatter(locale)

    // --- Section: Basic ---
    sections.add("basic" to labels.sectionBasic)

    rows.add(
        buildNeutralRow(
            id = "category",
            sectionId = "basic",
            label = labels.category,
            values = entries.map { categoryLabel(it.item) },
            baseIdx = baseIdx,
        )
    )
    if (entries.any { !it.item.subCategory.isNullOrBlank() }) {
        rows.add(
            buildNeutralRow(
                id = "subCategory",
                sectionId = "basic",
                label = labels.subCategory,
                values = entries.map { it.item.subCategory?.takeIf { s -> s.isNotBlank() } ?: "—" },
                baseIdx = baseIdx,
            )
        )
    }
    rows.add(
        buildNeutralRow(
            id = "rarity",
            sectionId = "basic",
            label = labels.rarity,
            values = entries.map { rarityLabel(it.item) },
            baseIdx = baseIdx,
        )
    )

    // Cost (lower is better)
    val defaultCurId = worldSettings.resolvedDefaultCurrencyId()
    val defaultCurLabel = worldSettings.currencyLabel(defaultCurId)
    val defaultCurMult = worldSettings.currencyMultiplier(defaultCurId).coerceAtLeast(0.0001)
    val costBaseUnits = entries.map { entry ->
        entry.item.cost?.takeIf { !it.isEmpty }?.totalBaseUnits(worldSettings::currencyMultiplier)
    }
    rows.add(
        buildNumericRow(
            id = "cost",
            sectionId = "basic",
            label = labels.cost,
            displayValues = entries.map { entry ->
                entry.item.cost?.takeIf { !it.isEmpty }?.let { c ->
                    val shown = if (worldSettings.normalizeCurrencyDisplay) worldSettings.normalizeCost(c) else c
                    shown.formatEntries(locale, worldSettings::currencyLabel)
                } ?: "—"
            },
            numericValues = costBaseUnits,
            higherIsBetter = false,
            baseIdx = baseIdx,
            evalMode = evalMode,
            formatDelta = { diffBase ->
                val diffInDefault = diffBase / defaultCurMult
                val sign = if (diffInDefault > 0) "▲ +" else "▼ -"
                "$sign${formatCleanNumber(abs(diffInDefault), nf)} $defaultCurLabel"
            },
        )
    )

    // Weight (lower is better)
    rows.add(
        buildNumericRow(
            id = "weight",
            sectionId = "basic",
            label = "${labels.weight} (${worldSettings.weightUnit})",
            displayValues = entries.map { entry ->
                entry.item.weightLb?.let { "${formatCleanNumber(it, nf)} ${worldSettings.weightUnit}" } ?: "—"
            },
            numericValues = entries.map { it.item.weightLb },
            higherIsBetter = false,
            baseIdx = baseIdx,
            evalMode = evalMode,
            formatDelta = { diff ->
                val sign = if (diff > 0) "▲ +" else "▼ -"
                "$sign${formatCleanNumber(abs(diff), nf)} ${worldSettings.weightUnit}"
            },
        )
    )

    rows.add(
        buildNeutralRow(
            id = "magical",
            sectionId = "basic",
            label = labels.magical,
            values = entries.map { if (it.item.isMagical) labels.yes else labels.no },
            baseIdx = baseIdx,
        )
    )

    rows.add(
        buildBooleanRow(
            id = "attunement",
            sectionId = "basic",
            label = labels.attunement,
            values = entries.map { it.item.requiresAttunement },
            trueIsBetter = false,
            trueText = labels.yes,
            falseText = labels.no,
            displayOverride = { idx, v ->
                val req = entries[idx].item.attunementRequirement?.takeIf { it.isNotBlank() }
                if (v && req != null) "${labels.yes} ($req)" else if (v) labels.yes else labels.no
            },
            baseIdx = baseIdx,
            evalMode = evalMode,
        )
    )

    if (entries.any { !it.item.source.isNullOrBlank() }) {
        rows.add(
            buildNeutralRow(
                id = "source",
                sectionId = "basic",
                label = labels.source,
                values = entries.map { it.item.source?.takeIf { s -> s.isNotBlank() } ?: "—" },
                baseIdx = baseIdx,
            )
        )
    }

    // --- Section: Armor (only if at least one item has armorStats) ---
    if (entries.any { it.item.armorStats != null }) {
        sections.add("armor" to labels.sectionArmor)
        val anyAddsDex = entries.any { it.item.armorStats?.addsDex == true }
        val acValues = entries.map { it.item.armorStats?.effectiveAc(dexModifier)?.toDouble() }
        rows.add(
            buildNumericRow(
                id = "armor_ac",
                sectionId = "armor",
                label = labels.armorClass,
                displayValues = entries.map { entry ->
                    val armor = entry.item.armorStats ?: return@map "—"
                    val eff = armor.effectiveAc(dexModifier)
                    if (armor.isAcBonus) {
                        armor.formatAc(labels.dexShort, "max.")
                    } else if (armor.addsDex) {
                        "${armor.formatAc(labels.dexShort, "max.")} → ${labels.armorClass} $eff"
                    } else {
                        "${labels.armorClass} $eff"
                    }
                },
                numericValues = acValues,
                higherIsBetter = true,
                baseIdx = baseIdx,
                evalMode = evalMode,
                showDexStepper = anyAddsDex,
                formatDelta = { diff ->
                    val sign = if (diff > 0) "▲ +" else "▼ -"
                    "$sign${formatCleanNumber(abs(diff), nf)}"
                },
            )
        )

        if (entries.any { (it.item.armorStats?.magicAcBonus ?: 0) != 0 }) {
            rows.add(
                buildNumericRow(
                    id = "armor_magic_bonus",
                    sectionId = "armor",
                    label = labels.magicAcBonus,
                    displayValues = entries.map { entry ->
                        val b = entry.item.armorStats?.magicAcBonus ?: 0
                        if (b == 0) "—" else if (b > 0) "+$b" else "$b"
                    },
                    numericValues = entries.map { (it.item.armorStats?.magicAcBonus ?: 0).toDouble() },
                    higherIsBetter = true,
                    baseIdx = baseIdx,
                    evalMode = evalMode,
                    formatDelta = { diff ->
                        val sign = if (diff > 0) "▲ +" else "▼ -"
                        "$sign${formatCleanNumber(abs(diff), nf)}"
                    },
                )
            )
        }

        if (entries.any { it.item.armorStats?.minStrength != null }) {
            rows.add(
                buildNumericRow(
                    id = "armor_min_str",
                    sectionId = "armor",
                    label = labels.minStrength,
                    displayValues = entries.map { entry ->
                        entry.item.armorStats?.minStrength?.toString() ?: "—"
                    },
                    numericValues = entries.map { (it.item.armorStats?.minStrength ?: 0).toDouble() },
                    higherIsBetter = false,
                    baseIdx = baseIdx,
                    evalMode = evalMode,
                    formatDelta = { diff ->
                        val sign = if (diff > 0) "▲ +" else "▼ -"
                        "$sign${formatCleanNumber(abs(diff), nf)}"
                    },
                )
            )
        }

        rows.add(
            buildBooleanRow(
                id = "armor_stealth",
                sectionId = "armor",
                label = labels.stealthDisadvantage,
                values = entries.map { it.item.armorStats?.stealthDisadvantage ?: false },
                trueIsBetter = false,
                trueText = labels.stealthDisadvText,
                falseText = labels.stealthOkText,
                baseIdx = baseIdx,
                evalMode = evalMode,
            )
        )
    }

    // --- Section: Weapon (only if at least one item has weaponStats) ---
    if (entries.any { it.item.weaponStats != null }) {
        sections.add("weapon" to labels.sectionWeapon)

        rows.add(
            buildDamageRow(
                id = "weapon_damage",
                sectionId = "weapon",
                label = labels.damage,
                profiles = entries.map { it.item.weaponStats?.damage?.takeIf { d -> !d.isEmpty() } },
                baseIdx = baseIdx,
                evalMode = evalMode,
                dieLetter = dieLetter,
                damageTypeLabel = damageTypeLabel,
                avgSymbol = labels.avgSymbol,
                nf = nf,
            )
        )

        if (entries.any { it.item.weaponStats?.versatileDamage?.isEmpty() == false }) {
            rows.add(
                buildDamageRow(
                    id = "weapon_versatile",
                    sectionId = "weapon",
                    label = labels.versatileDamage,
                    profiles = entries.map { it.item.weaponStats?.versatileDamage?.takeIf { d -> !d.isEmpty() } },
                    baseIdx = baseIdx,
                    evalMode = evalMode,
                    dieLetter = dieLetter,
                    damageTypeLabel = damageTypeLabel,
                    avgSymbol = labels.avgSymbol,
                    nf = nf,
                )
            )
        }

        if (entries.any { (it.item.weaponStats?.attackBonus ?: 0) != 0 }) {
            rows.add(
                buildNumericRow(
                    id = "weapon_attack_bonus",
                    sectionId = "weapon",
                    label = labels.attackBonus,
                    displayValues = entries.map { entry ->
                        val b = entry.item.weaponStats?.attackBonus ?: 0
                        if (b == 0) "—" else if (b > 0) "+$b" else "$b"
                    },
                    numericValues = entries.map { (it.item.weaponStats?.attackBonus ?: 0).toDouble() },
                    higherIsBetter = true,
                    baseIdx = baseIdx,
                    evalMode = evalMode,
                    formatDelta = { diff ->
                        val sign = if (diff > 0) "▲ +" else "▼ -"
                        "$sign${formatCleanNumber(abs(diff), nf)}"
                    },
                )
            )
        }

        if (entries.any { it.item.weaponStats?.normalRangeMeters != null }) {
            rows.add(
                buildNumericRow(
                    id = "weapon_range",
                    sectionId = "weapon",
                    label = labels.range,
                    displayValues = entries.map { entry ->
                        val ws = entry.item.weaponStats
                        when {
                            ws?.normalRangeMeters != null && ws.longRangeMeters != null ->
                                "${ws.normalRangeMeters}/${ws.longRangeMeters} ${worldSettings.distanceUnit}"
                            ws?.normalRangeMeters != null ->
                                "${ws.normalRangeMeters} ${worldSettings.distanceUnit}"
                            else -> "—"
                        }
                    },
                    numericValues = entries.map { it.item.weaponStats?.normalRangeMeters?.toDouble() },
                    higherIsBetter = true,
                    baseIdx = baseIdx,
                    evalMode = evalMode,
                    formatDelta = { diff ->
                        val sign = if (diff > 0) "▲ +" else "▼ -"
                        "$sign${formatCleanNumber(abs(diff), nf)} ${worldSettings.distanceUnit}"
                    },
                )
            )
        }
    }

    // --- Section: Properties & Tags ---
    val hasWeaponProps = entries.any { it.item.weaponStats?.properties?.isNotEmpty() == true }
    val hasTags = entries.any { it.item.tags.isNotEmpty() }
    if (hasWeaponProps || hasTags) {
        sections.add("properties" to labels.sectionProperties)
        if (hasWeaponProps) {
            rows.add(
                buildSetDiffRow(
                    id = "weapon_properties",
                    sectionId = "properties",
                    label = labels.weaponProperties,
                    sets = entries.map { it.item.weaponStats?.properties.orEmpty() },
                    baseIdx = baseIdx,
                )
            )
        }
        if (hasTags) {
            rows.add(
                buildSetDiffRow(
                    id = "item_tags",
                    sectionId = "properties",
                    label = labels.tags,
                    sets = entries.map { it.item.tags },
                    baseIdx = baseIdx,
                )
            )
        }
    }

    // --- Section: Description ---
    sections.add("description" to labels.sectionDescription)
    rows.add(
        buildNeutralRow(
            id = "description",
            sectionId = "description",
            label = labels.description,
            values = entries.map { it.item.description.ifBlank { "—" } },
            baseIdx = baseIdx,
        )
    )

    return ComparisonMatrix(columns = columns, sections = sections, rows = rows)
}

fun buildSpellComparisonMatrix(
    entries: List<SpellEntry>,
    baselineKey: String? = null,
    worldSettings: WorldSettings = de.luca.dungeon_master_manager.data.WorldPresets.dnd5e(),
    evalMode: ComparisonEvalMode = ComparisonEvalMode.BETTER_WORSE,
    locale: Locale = Locale.GERMAN,
    labels: SpellComparisonLabels = SpellComparisonLabels(),
    dieLetter: String = "W",
    levelLabel: (Int) -> String = { lvl ->
        if (lvl == 0) worldSettings.spellSystem.zeroLevelLabel ?: "Zaubertrick" else "Grad $lvl"
    },
    schoolLabel: (SpellRecord) -> String = { rec ->
        worldSettings.spellSystem.schools.firstOrNull {
            it.id.equals(rec.schoolId, ignoreCase = true) || it.builtIn == rec.school
        }?.name ?: rec.school.name
    },
    damageTypeLabel: (DamageType, String?) -> String = { t, custom ->
        custom ?: worldSettings.damageTypes.firstOrNull { it.builtIn == t }?.name ?: t.name
    },
): ComparisonMatrix {
    if (entries.isEmpty()) return ComparisonMatrix(emptyList(), emptyList(), emptyList())

    val keys = entries.map { "${it.isGlobal}:${it.spell.id}" }
    val baseIdx = keys.indexOf(baselineKey).let { if (it >= 0) it else 0 }
    val useGermanGestures = locale.language == "de"
    val nf = numberFormatter(locale)

    val columns = entries.mapIndexed { idx, entry ->
        val sp = entry.spell
        val scName = schoolLabel(sp)
        val scHex = worldSettings.spellSystem.schools.firstOrNull {
            it.id.equals(sp.schoolId, ignoreCase = true) || it.builtIn == sp.school
        }?.colorHex
        val badges = buildList {
            if (sp.isConcentration) add(labels.concentration)
            if (sp.isRitual) add(labels.ritual)
        }
        ComparisonColumnHeader(
            key = keys[idx],
            title = sp.name,
            subtitle = "${levelLabel(sp.level)} · $scName",
            badges = badges,
            accentColorHex = scHex,
            imageFilePath = sp.imageFilePath,
            isGlobal = entry.isGlobal,
            isBaseline = idx == baseIdx,
        )
    }

    val sections = mutableListOf<Pair<String, String>>()
    val rows = mutableListOf<ComparisonRow>()

    // --- Section: Spell Data ---
    sections.add("spell_data" to labels.sectionSpellData)

    // Level: always neutral-gold diff with numeric delta (+2 / -1)
    val baseLevel = entries[baseIdx].spell.level
    val levelDisplays = entries.map { levelLabel(it.spell.level) }
    val allSameLevel = entries.all { it.spell.level == baseLevel }
    rows.add(
        ComparisonRow(
            id = "spell_level",
            sectionId = "spell_data",
            label = labels.level,
            cells = entries.mapIndexed { idx, entry ->
                val diff = entry.spell.level - baseLevel
                val status = when {
                    idx == baseIdx -> CellDiffStatus.BASELINE
                    diff == 0 -> CellDiffStatus.SAME
                    else -> CellDiffStatus.NEUTRAL_DIFF
                }
                val delta = if (idx == baseIdx || diff == 0) null else if (diff > 0) "+$diff" else "$diff"
                ComparisonCell(displayText = levelDisplays[idx], status = status, deltaText = delta)
            },
            allIdentical = allSameLevel,
        )
    )

    rows.add(
        buildNeutralRow(
            id = "spell_school",
            sectionId = "spell_data",
            label = labels.school,
            values = entries.map { schoolLabel(it.spell) },
            baseIdx = baseIdx,
        )
    )
    rows.add(
        buildNeutralRow(
            id = "spell_casting_time",
            sectionId = "spell_data",
            label = labels.castingTime,
            values = entries.map { it.spell.castingTime.ifBlank { "—" } },
            baseIdx = baseIdx,
        )
    )
    rows.add(
        buildNeutralRow(
            id = "spell_range",
            sectionId = "spell_data",
            label = labels.range,
            values = entries.map { it.spell.range.ifBlank { "—" } },
            baseIdx = baseIdx,
        )
    )
    rows.add(
        buildNeutralRow(
            id = "spell_components",
            sectionId = "spell_data",
            label = labels.components,
            values = entries.map { sp ->
                val baseComp = sp.spell.componentsSummary(useGermanGestures).ifBlank { "—" }
                val mat = sp.spell.materialDetails?.takeIf { it.isNotBlank() }
                if (sp.spell.componentM && mat != null) "$baseComp ($mat)" else baseComp
            },
            baseIdx = baseIdx,
        )
    )
    rows.add(
        buildNeutralRow(
            id = "spell_duration",
            sectionId = "spell_data",
            label = labels.duration,
            values = entries.map { it.spell.duration.ifBlank { "—" } },
            baseIdx = baseIdx,
        )
    )

    // Concentration: false = BETTER, true = WORSE
    rows.add(
        buildBooleanRow(
            id = "spell_concentration",
            sectionId = "spell_data",
            label = labels.concentration,
            values = entries.map { it.spell.isConcentration },
            trueIsBetter = false,
            trueText = labels.yes,
            falseText = labels.no,
            baseIdx = baseIdx,
            evalMode = evalMode,
        )
    )

    // Ritual: true = BETTER, false = WORSE
    rows.add(
        buildBooleanRow(
            id = "spell_ritual",
            sectionId = "spell_data",
            label = labels.ritual,
            values = entries.map { it.spell.isRitual },
            trueIsBetter = true,
            trueText = labels.yes,
            falseText = labels.no,
            baseIdx = baseIdx,
            evalMode = evalMode,
        )
    )

    if (entries.any { !it.spell.attackOrSave.isNullOrBlank() }) {
        rows.add(
            buildNeutralRow(
                id = "spell_attack_save",
                sectionId = "spell_data",
                label = labels.attackOrSave,
                values = entries.map { it.spell.attackOrSave?.takeIf { s -> s.isNotBlank() } ?: "—" },
                baseIdx = baseIdx,
            )
        )
    }

    if (entries.any { it.spell.classes.isNotEmpty() }) {
        rows.add(
            buildSetDiffRow(
                id = "spell_classes",
                sectionId = "spell_data",
                label = labels.classes,
                sets = entries.map { it.spell.classes },
                baseIdx = baseIdx,
            )
        )
    }

    if (entries.any { it.spell.tags.isNotEmpty() }) {
        rows.add(
            buildSetDiffRow(
                id = "spell_tags",
                sectionId = "spell_data",
                label = labels.tags,
                sets = entries.map { it.spell.tags },
                baseIdx = baseIdx,
            )
        )
    }

    if (entries.any { !it.spell.source.isNullOrBlank() }) {
        rows.add(
            buildNeutralRow(
                id = "spell_source",
                sectionId = "spell_data",
                label = labels.source,
                values = entries.map { it.spell.source?.takeIf { s -> s.isNotBlank() } ?: "—" },
                baseIdx = baseIdx,
            )
        )
    }

    // --- Section: Damage / Effect ---
    if (entries.any { !it.spell.damageProfile.isEmpty() }) {
        sections.add("damage" to labels.sectionDamage)
        rows.add(
            buildDamageRow(
                id = "spell_damage",
                sectionId = "damage",
                label = labels.damage,
                profiles = entries.map { it.spell.damageProfile.takeIf { d -> !d.isEmpty() } },
                baseIdx = baseIdx,
                evalMode = evalMode,
                dieLetter = dieLetter,
                damageTypeLabel = damageTypeLabel,
                avgSymbol = labels.avgSymbol,
                nf = nf,
            )
        )
    }

    // --- Section: Description ---
    sections.add("description" to labels.sectionDescription)
    rows.add(
        buildNeutralRow(
            id = "spell_description",
            sectionId = "description",
            label = labels.description,
            values = entries.map { it.spell.description.ifBlank { "—" } },
            baseIdx = baseIdx,
        )
    )
    if (entries.any { !it.spell.higherLevels.isNullOrBlank() }) {
        rows.add(
            buildNeutralRow(
                id = "spell_higher_levels",
                sectionId = "description",
                label = labels.higherLevels,
                values = entries.map { it.spell.higherLevels?.takeIf { s -> s.isNotBlank() } ?: "—" },
                baseIdx = baseIdx,
            )
        )
    }

    return ComparisonMatrix(columns = columns, sections = sections, rows = rows)
}

fun suggestSimilarItems(
    current: List<ItemEntry>,
    all: List<ItemEntry>,
    limit: Int = 8,
): List<ItemEntry> {
    val existingKeys = current.map { "${it.isGlobal}:${it.item.id}" }.toSet()
    val categories = current.map { it.item.category }.toSet()
    val subCategories = current.mapNotNull { it.item.subCategory?.lowercase()?.takeIf { s -> s.isNotBlank() } }.toSet()
    val hasArmor = current.any { it.item.armorStats != null }
    val hasWeapon = current.any { it.item.weaponStats != null }

    return all
        .filter { "${it.isGlobal}:${it.item.id}" !in existingKeys }
        .map { candidate ->
            var score = 0
            if (candidate.item.category in categories) score += 50
            if (candidate.item.subCategory?.lowercase() in subCategories) score += 30
            if (hasArmor && candidate.item.armorStats != null) score += 25
            if (hasWeapon && candidate.item.weaponStats != null) score += 25
            candidate to score
        }
        .sortedWith(compareByDescending<Pair<ItemEntry, Int>> { it.second }.thenBy { it.first.item.name.lowercase() })
        .take(limit)
        .map { it.first }
}

fun suggestSimilarSpells(
    current: List<SpellEntry>,
    all: List<SpellEntry>,
    limit: Int = 8,
): List<SpellEntry> {
    val existingKeys = current.map { "${it.isGlobal}:${it.spell.id}" }.toSet()
    val levels = current.map { it.spell.level }.toSet()
    val schools = current.map { it.spell.school }.toSet()
    val hasDamage = current.any { !it.spell.damageProfile.isEmpty() }

    return all
        .filter { "${it.isGlobal}:${it.spell.id}" !in existingKeys }
        .map { candidate ->
            var score = 0
            if (candidate.spell.level in levels) score += 50
            else if (levels.any { abs(it - candidate.spell.level) == 1 }) score += 20
            if (candidate.spell.school in schools) score += 35
            if (hasDamage && !candidate.spell.damageProfile.isEmpty()) score += 15
            candidate to score
        }
        .sortedWith(compareByDescending<Pair<SpellEntry, Int>> { it.second }.thenBy { it.first.spell.name.lowercase() })
        .take(limit)
        .map { it.first }
}

fun exportComparisonAsMarkdownTable(
    matrix: ComparisonMatrix,
    onlyDifferences: Boolean = false,
): String {
    if (matrix.columns.isEmpty()) return ""
    fun escapeCell(raw: String): String =
        raw.replace("|", "\\|").replace("\r\n", " ").replace("\n", " ").trim()

    val sb = StringBuilder()
    sb.append("| ")
    sb.append("Attribut")
    matrix.columns.forEach { col ->
        val title = if (col.isBaseline) "${col.title} ★" else col.title
        sb.append(" | ").append(escapeCell(title))
    }
    sb.append(" |\n")

    sb.append("|---")
    repeat(matrix.columns.size) { sb.append("|---") }
    sb.append("|\n")

    val visibleRows = if (onlyDifferences) matrix.rows.filterNot { it.allIdentical } else matrix.rows
    visibleRows.forEach { row ->
        sb.append("| **").append(escapeCell(row.label)).append("**")
        row.cells.forEach { cell ->
            val value = buildString {
                append(cell.displayText)
                if (!cell.deltaText.isNullOrBlank()) {
                    append(" (").append(cell.deltaText).append(")")
                }
            }
            sb.append(" | ").append(escapeCell(value))
        }
        sb.append(" |\n")
    }
    return sb.toString().trimEnd()
}

// --- Internal row builders ---

private fun numberFormatter(locale: Locale): NumberFormat =
    NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        minimumFractionDigits = 0
        maximumFractionDigits = 1
    }

private fun formatCleanNumber(value: Double, nf: NumberFormat): String {
    val rounded = round(value * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else nf.format(rounded)
}

private fun buildNeutralRow(
    id: String,
    sectionId: String,
    label: String,
    values: List<String>,
    baseIdx: Int,
): ComparisonRow {
    val baseVal = values[baseIdx]
    val allSame = values.all { it == baseVal }
    val cells = values.mapIndexed { idx, v ->
        val status = when {
            idx == baseIdx -> CellDiffStatus.BASELINE
            v == baseVal -> CellDiffStatus.SAME
            else -> CellDiffStatus.NEUTRAL_DIFF
        }
        ComparisonCell(displayText = v, status = status)
    }
    return ComparisonRow(id = id, sectionId = sectionId, label = label, cells = cells, allIdentical = allSame)
}

private fun buildNumericRow(
    id: String,
    sectionId: String,
    label: String,
    displayValues: List<String>,
    numericValues: List<Double?>,
    higherIsBetter: Boolean,
    baseIdx: Int,
    evalMode: ComparisonEvalMode,
    showDexStepper: Boolean = false,
    formatDelta: (Double) -> String,
): ComparisonRow {
    val baseNum = numericValues[baseIdx]
    val baseDisp = displayValues[baseIdx]
    val allSame = displayValues.all { it == baseDisp } &&
        numericValues.all { (it == null && baseNum == null) || (it != null && baseNum != null && abs(it - baseNum) < 1e-6) }

    val cells = displayValues.mapIndexed { idx, disp ->
        val curNum = numericValues[idx]
        if (idx == baseIdx) {
            ComparisonCell(displayText = disp, status = CellDiffStatus.BASELINE)
        } else if (curNum == null && baseNum == null) {
            ComparisonCell(displayText = disp, status = CellDiffStatus.SAME)
        } else if (curNum != null && baseNum != null) {
            val diff = curNum - baseNum
            if (abs(diff) < 1e-6) {
                ComparisonCell(displayText = disp, status = CellDiffStatus.SAME)
            } else {
                val isBetter = if (higherIsBetter) diff > 0 else diff < 0
                val status = if (evalMode == ComparisonEvalMode.NEUTRAL_DIFF) {
                    CellDiffStatus.NEUTRAL_DIFF
                } else if (isBetter) {
                    CellDiffStatus.BETTER
                } else {
                    CellDiffStatus.WORSE
                }
                ComparisonCell(displayText = disp, status = status, deltaText = formatDelta(diff))
            }
        } else {
            val status = if (evalMode == ComparisonEvalMode.NEUTRAL_DIFF) {
                CellDiffStatus.NEUTRAL_DIFF
            } else if (higherIsBetter) {
                if (curNum != null) CellDiffStatus.BETTER else CellDiffStatus.WORSE
            } else {
                if (curNum == null) CellDiffStatus.BETTER else CellDiffStatus.WORSE
            }
            ComparisonCell(displayText = disp, status = status)
        }
    }
    return ComparisonRow(
        id = id,
        sectionId = sectionId,
        label = label,
        cells = cells,
        allIdentical = allSame,
        showDexStepper = showDexStepper,
    )
}

private fun buildBooleanRow(
    id: String,
    sectionId: String,
    label: String,
    values: List<Boolean>,
    trueIsBetter: Boolean,
    trueText: String,
    falseText: String,
    displayOverride: ((Int, Boolean) -> String)? = null,
    baseIdx: Int,
    evalMode: ComparisonEvalMode,
): ComparisonRow {
    val baseVal = values[baseIdx]
    val allSame = values.all { it == baseVal }
    val cells = values.mapIndexed { idx, v ->
        val disp = displayOverride?.invoke(idx, v) ?: if (v) trueText else falseText
        val status = when {
            idx == baseIdx -> CellDiffStatus.BASELINE
            v == baseVal -> CellDiffStatus.SAME
            evalMode == ComparisonEvalMode.NEUTRAL_DIFF -> CellDiffStatus.NEUTRAL_DIFF
            (v && trueIsBetter) || (!v && !trueIsBetter) -> CellDiffStatus.BETTER
            else -> CellDiffStatus.WORSE
        }
        ComparisonCell(displayText = disp, status = status)
    }
    return ComparisonRow(id = id, sectionId = sectionId, label = label, cells = cells, allIdentical = allSame)
}

private fun buildDamageRow(
    id: String,
    sectionId: String,
    label: String,
    profiles: List<DamageProfile?>,
    baseIdx: Int,
    evalMode: ComparisonEvalMode,
    dieLetter: String,
    damageTypeLabel: (DamageType, String?) -> String,
    avgSymbol: String,
    nf: NumberFormat,
): ComparisonRow {
    val avgValues = profiles.map { it?.stats()?.average }
    val displayValues = profiles.map { prof ->
        if (prof == null || prof.isEmpty()) "—" else {
            val st = prof.stats()
            val expr = DamageParser.format(prof, dieLetter, damageTypeLabel)
            "$expr (${st.min}/${formatCleanNumber(st.average, nf)}/${st.max})"
        }
    }
    val baseRow = buildNumericRow(
        id = id,
        sectionId = sectionId,
        label = label,
        displayValues = displayValues,
        numericValues = avgValues,
        higherIsBetter = true,
        baseIdx = baseIdx,
        evalMode = evalMode,
        formatDelta = { diff ->
            val sign = if (diff > 0) "▲ +" else "▼ -"
            "$sign${formatCleanNumber(abs(diff), nf)} $avgSymbol"
        },
    )
    return baseRow.copy(
        cells = baseRow.cells.mapIndexed { idx, cell ->
            cell.copy(damageProfile = profiles[idx])
        }
    )
}

private fun buildSetDiffRow(
    id: String,
    sectionId: String,
    label: String,
    sets: List<List<String>>,
    baseIdx: Int,
): ComparisonRow {
    val normalizedSets = sets.map { list -> list.map { it.trim() }.filter { it.isNotEmpty() }.distinct() }
    val baseSet = normalizedSets[baseIdx]
    val baseLower = baseSet.map { it.lowercase() }.toSet()
    val allSame = normalizedSets.all { cur -> cur.map { it.lowercase() }.toSet() == baseLower }

    val cells = normalizedSets.mapIndexed { idx, curList ->
        val curLower = curList.map { it.lowercase() }.toSet()
        val disp = curList.joinToString(", ").ifBlank { "—" }
        if (idx == baseIdx) {
            val tokens = curList.map { SetDiffToken(it, SetTokenState.COMMON) }
            ComparisonCell(displayText = disp, status = CellDiffStatus.BASELINE, setDiff = tokens)
        } else {
            val tokens = buildList {
                curList.forEach { item ->
                    val state = if (item.lowercase() in baseLower) SetTokenState.COMMON else SetTokenState.ADDED
                    add(SetDiffToken(item, state))
                }
                baseSet.forEach { baseItem ->
                    if (baseItem.lowercase() !in curLower) {
                        add(SetDiffToken(baseItem, SetTokenState.REMOVED))
                    }
                }
            }
            val status = if (curLower == baseLower) CellDiffStatus.SAME else CellDiffStatus.NEUTRAL_DIFF
            ComparisonCell(displayText = disp, status = status, setDiff = tokens)
        }
    }
    return ComparisonRow(id = id, sectionId = sectionId, label = label, cells = cells, allIdentical = allSame)
}
