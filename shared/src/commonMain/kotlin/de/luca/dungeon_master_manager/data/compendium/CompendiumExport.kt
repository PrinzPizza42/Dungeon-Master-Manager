package de.luca.dungeon_master_manager.data.compendium

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File

enum class TextExportFormat {
    DISCORD,
    PLAIN_TEXT,
    MARKDOWN,
}

enum class PdfExportLayout {
    HANDOUT_A4,
    CARDS_2X2,
    CARDS_3X3,
}

data class PdfExportOptions(
    val layout: PdfExportLayout = PdfExportLayout.HANDOUT_A4,
    val printerFriendly: Boolean = true,
    val includeImages: Boolean = true,
)

/**
 * Shared representation of a Spell or Item for text, Markdown, Discord, and PDF player exports.
 */
@Serializable
data class ExportableCard(
    val title: String,
    val subtitle: String = "",
    val badges: List<String> = emptyList(),
    val stats: List<Pair<String, String>> = emptyList(),
    val bodySections: List<Pair<String?, String>> = emptyList(),
    val footer: String? = null,
    val imageFilePath: String? = null,
)

private val exportJson = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/**
 * Converts a [SpellRecord] into an [ExportableCard].
 * Uses explicit labels so export works identically in tests and in both languages.
 */
fun SpellRecord.toExportableCard(
    useGerman: Boolean = true,
    includeSource: Boolean = false,
    dieLetter: String = if (useGerman) "W" else "d",
    damageTypeLabel: (DamageType, String?) -> String = { type, custom -> custom ?: type.name.lowercase().replaceFirstChar { it.uppercase() } },
    scalingLabel: (AbilityScaling) -> String = { it.name },
    schoolLabel: (SpellSchool) -> String = { it.name.lowercase().replaceFirstChar { it.uppercase() } },
): ExportableCard {
    val levelText = if (level == 0) {
        if (useGerman) "Zaubertrick" else "Cantrip"
    } else {
        if (useGerman) "Grad $level" else "Level $level"
    }
    val subtitle = "$levelText · ${schoolLabel(school)}"

    val badges = buildList {
        if (isConcentration) add(if (useGerman) "Konzentration" else "Concentration")
        if (isRitual) add("Ritual")
    }

    val compStr = buildString {
        val base = componentsSummary(useGermanGestures = useGerman)
        append(base.ifEmpty { "-" })
        if (componentM && !materialDetails.isNullOrBlank()) {
            append(" ($materialDetails)")
        }
    }

    val stats = buildList {
        if (castingTime.isNotBlank()) add((if (useGerman) "Zeitaufwand" else "Casting Time") to castingTime)
        if (range.isNotBlank()) add((if (useGerman) "Reichweite" else "Range") to range)
        add((if (useGerman) "Komponenten" else "Components") to compStr)
        if (duration.isNotBlank()) add((if (useGerman) "Wirkungsdauer" else "Duration") to duration)
        if (!attackOrSave.isNullOrBlank()) add((if (useGerman) "Angriff / RW" else "Attack / Save") to attackOrSave)
        if (!damageProfile.isEmpty()) {
            val formattedDmg = DamageParser.format(
                profile = damageProfile,
                dieLetter = dieLetter,
                typeLabel = damageTypeLabel,
                scalingLabel = scalingLabel,
            )
            if (formattedDmg.isNotBlank()) {
                add((if (useGerman) "Schaden / Effekt" else "Damage / Effect") to formattedDmg)
            }
        }
    }

    val sections = buildList {
        if (description.isNotBlank()) add(null to description)
        if (!higherLevels.isNullOrBlank()) {
            add((if (useGerman) "Auf höheren Graden" else "At Higher Levels") to higherLevels)
        }
    }

    val footer = buildList {
        if (classes.isNotEmpty()) add(classes.joinToString(", "))
        if (includeSource && !source.isNullOrBlank()) add(source)
    }.joinToString(" · ").ifBlank { null }

    return ExportableCard(
        title = name,
        subtitle = subtitle,
        badges = badges,
        stats = stats,
        bodySections = sections,
        footer = footer,
        imageFilePath = imageFilePath,
    )
}

fun formatCardsAsText(cards: List<ExportableCard>, format: TextExportFormat): String {
    if (cards.isEmpty()) return ""
    return when (format) {
        TextExportFormat.DISCORD -> cards.joinToString("\n\n") { formatSingleDiscord(it) }
        TextExportFormat.PLAIN_TEXT -> cards.joinToString("\n\n---\n\n") { formatSinglePlain(it) }
        TextExportFormat.MARKDOWN -> cards.joinToString("\n\n---\n\n") { formatSingleMarkdown(it) }
    }
}

private fun formatSingleDiscord(card: ExportableCard): String = buildString {
    append("**__").append(card.title).append("__**")
    if (card.badges.isNotEmpty()) {
        append("  ").append(card.badges.joinToString(" ") { "`[$it]`" })
    }
    if (card.subtitle.isNotBlank()) {
        append('\n').append('*').append(card.subtitle).append('*')
    }
    for ((k, v) in card.stats) {
        append('\n').append("**").append(k).append(":** ").append(v)
    }
    for ((heading, body) in card.bodySections) {
        append("\n\n")
        if (!heading.isNullOrBlank()) {
            append("**").append(heading).append(":** ")
        }
        append(body)
    }
    if (!card.footer.isNullOrBlank()) {
        append("\n-# ").append(card.footer)
    }
}

private fun formatSinglePlain(card: ExportableCard): String = buildString {
    append(card.title.uppercase())
    if (card.badges.isNotEmpty()) {
        append(" [").append(card.badges.joinToString(", ")).append(']')
    }
    if (card.subtitle.isNotBlank()) {
        append('\n').append(card.subtitle)
    }
    for ((k, v) in card.stats) {
        append('\n').append(k).append(": ").append(v)
    }
    for ((heading, body) in card.bodySections) {
        append("\n\n")
        if (!heading.isNullOrBlank()) {
            append(heading).append(": ")
        }
        append(body)
    }
    if (!card.footer.isNullOrBlank()) {
        append("\n\n").append(card.footer)
    }
}

private fun formatSingleMarkdown(card: ExportableCard): String = buildString {
    append("## ").append(card.title)
    if (card.subtitle.isNotBlank()) {
        append("\n*").append(card.subtitle)
        if (card.badges.isNotEmpty()) {
            append(" · ").append(card.badges.joinToString(" · "))
        }
        append('*')
    }
    if (card.stats.isNotEmpty()) {
        append('\n')
        for ((k, v) in card.stats) {
            append("\n- **").append(k).append(":** ").append(v)
        }
    }
    for ((heading, body) in card.bodySections) {
        append("\n\n")
        if (!heading.isNullOrBlank()) {
            append("### ").append(heading).append('\n')
        }
        append(body)
    }
    if (!card.footer.isNullOrBlank()) {
        append("\n\n*").append(card.footer).append('*')
    }
}

fun exportSpellsToJson(spells: List<SpellRecord>): String = exportJson.encodeToString(spells)

data class ItemJsonExportOptions(
    val includeDmNotes: Boolean = false,
    val hidePrices: Boolean = true,
    val hidePotionEffects: Boolean = true,
    val unidentifiedMode: Boolean = false,
    val unidentifiedNameOverride: String? = null,
)

fun isPotionOrConsumable(item: ItemRecord): Boolean =
    item.category == ItemCategory.CONSUMABLE ||
        item.categoryId.equals("CONSUMABLE", ignoreCase = true) ||
        (item.consumableEffect != null && !item.consumableEffect.isEmpty())

fun isLegacyConsumableWeaponWorkaround(item: ItemRecord): Boolean {
    if (!isPotionOrConsumable(item)) return false
    if (item.consumableEffect != null && !item.consumableEffect.isEmpty()) return false
    val ws = item.weaponStats ?: return false
    if (ws.damage.isEmpty()) return false
    if (ws.attackBonus != 0 || ws.versatileDamage != null || ws.properties.isNotEmpty()) return false
    return ws.damage.components.all { it.type == DamageType.HEALING || it.type == DamageType.TEMP_HP }
}

/**
 * Converts an [ItemRecord] into an [ExportableCard].
 * DM-only secret notes ([ItemRecord.dmNotes]) are excluded by default so curses and secrets
 * are never accidentally leaked to players.
 */
fun ItemRecord.toExportableCard(
    useGerman: Boolean = true,
    includeDmNotes: Boolean = false,
    includeSource: Boolean = false,
    unidentifiedMode: Boolean = false,
    hidePrice: Boolean = false,
    hidePotionEffects: Boolean = false,
    unidentifiedNameOverride: String? = null,
    dieLetter: String = if (useGerman) "W" else "d",
    damageTypeLabel: (DamageType, String?) -> String = { type, custom -> custom ?: type.name.lowercase().replaceFirstChar { it.uppercase() } },
    scalingLabel: (AbilityScaling) -> String = { it.name },
    categoryLabel: (ItemCategory) -> String = { it.name.lowercase().replaceFirstChar { it.uppercase() } },
    rarityLabel: (ItemRarity) -> String = { it.name.lowercase().replaceFirstChar { it.uppercase() } },
    currencyLabel: (ItemCurrency) -> String = { it.name },
): ExportableCard {
    val maskPotion = hidePotionEffects && isPotionOrConsumable(this)
    val unknownEffectText = if (useGerman) {
        "Unbekannter Effekt (nicht identifiziert)"
    } else {
        "Unknown effect (not identified)"
    }

    if (unidentifiedMode) {
        val displayTitle = unidentifiedNameOverride?.trim()?.takeIf { it.isNotBlank() } ?: name
        val baseSubtitle = subCategory?.takeIf { it.isNotBlank() } ?: categoryLabel(category)
        val basicStats = buildList {
            weightLb?.let {
                val formatted = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                add((if (useGerman) "Gewicht" else "Weight") to "$formatted lb")
            }
        }
        val basicSections = buildList {
            if (maskPotion) {
                if (!hiddenEffectDescription.isNullOrBlank() && description.isNotBlank()) {
                    add(null to description)
                }
                add(null to unknownEffectText)
            } else {
                if (description.isNotBlank()) add(null to description)
                if (!hiddenEffectDescription.isNullOrBlank()) add(null to hiddenEffectDescription)
            }
        }
        return ExportableCard(
            title = displayTitle,
            subtitle = baseSubtitle,
            badges = emptyList(),
            stats = basicStats,
            bodySections = basicSections,
            footer = null,
            imageFilePath = imageFilePath,
        )
    }

    val subtitle = buildList {
        add(subCategory?.takeIf { it.isNotBlank() } ?: categoryLabel(category))
        add(rarityLabel(rarity))
    }.joinToString(" · ")

    val badges = buildList {
        if (isMagical) add(if (useGerman) "Magisch" else "Magical")
        if (requiresAttunement) {
            val base = if (useGerman) "Einstimmung" else "Attunement"
            add(if (!attunementRequirement.isNullOrBlank()) "$base ($attunementRequirement)" else base)
        }
    }

    val stats = buildList {
        if (!hidePrice) {
            cost?.let { add((if (useGerman) "Kosten" else "Cost") to it.format(currencyLabel)) }
        }
        weightLb?.let {
            val formatted = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
            add((if (useGerman) "Gewicht" else "Weight") to "$formatted lb")
        }
        armorStats?.let { armor ->
            val acStr = armor.formatAc(dexLabel = if (useGerman) "GES" else "DEX", maxLabel = "max.")
            add((if (useGerman) "Rüstungsklasse" else "Armor Class") to acStr)
            armor.minStrength?.let {
                add((if (useGerman) "Min. Stärke" else "Min. Strength") to it.toString())
            }
            if (armor.stealthDisadvantage) {
                add((if (useGerman) "Heimlichkeit" else "Stealth") to (if (useGerman) "Nachteil" else "Disadvantage"))
            }
        }
        if (!maskPotion) {
            consumableEffect?.takeIf { !it.isEmpty() }?.let { eff ->
                val effStr = DamageParser.format(eff, dieLetter, damageTypeLabel, scalingLabel)
                add((if (useGerman) "Verbrauchseffekt" else "Consumable Effect") to effStr)
            }
            weaponStats?.let { weapon ->
                if (!weapon.damage.isEmpty()) {
                    val dmgStr = DamageParser.format(weapon.damage, dieLetter, damageTypeLabel, scalingLabel)
                    val atkSuffix = if (weapon.attackBonus != 0) {
                        val sign = if (weapon.attackBonus > 0) "+" else ""
                        " ($sign${weapon.attackBonus})"
                    } else ""
                    add((if (useGerman) "Schaden / Effekt" else "Damage / Effect") to "$dmgStr$atkSuffix")
                }
                weapon.versatileDamage?.takeIf { !it.isEmpty() }?.let { vd ->
                    add((if (useGerman) "Vielseitig" else "Versatile") to DamageParser.format(vd, dieLetter, damageTypeLabel, scalingLabel))
                }
                weapon.formatRange()?.let { rng ->
                    add((if (useGerman) "Reichweite" else "Range") to rng)
                }
                if (weapon.properties.isNotEmpty()) {
                    add((if (useGerman) "Eigenschaften" else "Properties") to weapon.properties.joinToString(", "))
                }
            }
        }
    }

    val sections = buildList {
        if (maskPotion) {
            if (!hiddenEffectDescription.isNullOrBlank() && description.isNotBlank()) {
                add(null to description)
            }
            add(null to unknownEffectText)
        } else {
            if (description.isNotBlank()) add(null to description)
            if (!hiddenEffectDescription.isNullOrBlank()) add(null to hiddenEffectDescription)
        }
        if (includeDmNotes && !dmNotes.isNullOrBlank()) {
            add((if (useGerman) "SL-Notizen (geheim)" else "DM Notes (secret)") to dmNotes)
        }
    }

    val footer = buildList {
        if (tags.isNotEmpty()) add(tags.joinToString(", "))
        if (includeSource && !source.isNullOrBlank()) add(source)
    }.joinToString(" · ").ifBlank { null }

    return ExportableCard(
        title = name,
        subtitle = subtitle,
        badges = badges,
        stats = stats,
        bodySections = sections,
        footer = footer,
        imageFilePath = imageFilePath,
    )
}

fun exportItemsToJson(items: List<ItemRecord>, includeDmNotes: Boolean = true): String {
    val sanitized = if (includeDmNotes) items else items.map { it.copy(dmNotes = null) }
    return exportJson.encodeToString(sanitized)
}

/**
 * Player-Manager-compatible JSON export appending optional anti-spoiler visibility flags
 * (`priceRevealed`, `effectHidden`, `hiddenEffectDescription`, `isUnidentified`, `unidentifiedName`).
 */
fun exportItemsToJson(items: List<ItemRecord>, options: ItemJsonExportOptions): String {
    val array = JsonArray(
        items.map { item ->
            val sanitized = if (options.includeDmNotes) item else item.copy(dmNotes = null)
            val baseObj = exportJson.encodeToJsonElement(sanitized).jsonObject.toMutableMap()
            if (isLegacyConsumableWeaponWorkaround(item)) {
                val promoted = item.weaponStats!!.damage
                baseObj["consumableEffect"] = exportJson.encodeToJsonElement(promoted)
                baseObj.remove("weaponStats")
            }
            val priceRevealed = !(options.hidePrices && item.cost != null)
            val effectHidden = options.hidePotionEffects && isPotionOrConsumable(item)
            baseObj["priceRevealed"] = JsonPrimitive(priceRevealed)
            baseObj["effectHidden"] = JsonPrimitive(effectHidden)
            if (effectHidden) {
                if (!item.hiddenEffectDescription.isNullOrBlank()) {
                    // Preserve observable appearance in description when effect text is already separated
                    baseObj["hiddenEffectDescription"] = JsonPrimitive(item.hiddenEffectDescription)
                } else if (item.description.isNotBlank()) {
                    baseObj["hiddenEffectDescription"] = JsonPrimitive(item.description)
                    baseObj["description"] = JsonPrimitive("")
                }
            }
            baseObj["isUnidentified"] = JsonPrimitive(options.unidentifiedMode)
            val coverName = if (options.unidentifiedMode && items.size == 1) {
                options.unidentifiedNameOverride?.trim().orEmpty()
            } else {
                ""
            }
            if (coverName.isNotBlank()) {
                baseObj["unidentifiedName"] = JsonPrimitive(coverName)
            }
            JsonObject(baseObj)
        },
    )
    return exportJson.encodeToString(array)
}

/**
 * Builds a spoiler-free header label for `DND2[label]:...` exports.
 * Never includes true names of hidden or unidentified items.
 */
fun buildSpoilerFreeExportLabel(
    itemCount: Int,
    spellCount: Int,
    useGerman: Boolean,
    customTitle: String? = null,
    singleUnidentifiedCover: String? = null,
): String {
    EncryptedExchangeCodec.sanitizeLabel(customTitle)?.let { return it }
    EncryptedExchangeCodec.sanitizeLabel(singleUnidentifiedCover)?.let { return it }
    val parts = buildList {
        if (itemCount > 0) {
            add(if (itemCount == 1) "1 Item" else "$itemCount Items")
        }
        if (spellCount > 0) {
            add(
                when {
                    spellCount == 1 && useGerman -> "1 Zauber"
                    spellCount > 1 && useGerman -> "$spellCount Zauber"
                    spellCount == 1 -> "1 Spell"
                    else -> "$spellCount Spells"
                },
            )
        }
    }
    return parts.joinToString(" · ").ifBlank { if (useGerman) "Paket" else "Bundle" }
}

private val compactExportJson = Json {
    prettyPrint = false
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/**
 * Exports items as a `PlayerExchangeBundle`-compatible JSON payload encrypted with `DND2[...]:...`
 * (AES-256-GCM + GZIP). Reuses [exportItemsToJson] anti-spoiler flags and optionally embeds
 * resized thumbnails keyed by item ID (never retaining original filenames).
 */
fun exportItemsToEncryptedCode(
    items: List<ItemRecord>,
    options: ItemJsonExportOptions = ItemJsonExportOptions(),
    imageFileResolver: ((ItemRecord) -> File?)? = null,
    includeThumbnails: Boolean = true,
    useGerman: Boolean = true,
    bundleTitle: String? = null,
): String {
    val itemsJsonText = exportItemsToJson(items, options)
    val itemsArray = compactExportJson.parseToJsonElement(itemsJsonText)

    val thumbnails = if (includeThumbnails && imageFileResolver != null) {
        buildMap {
            for (item in items) {
                val file = imageFileResolver(item) ?: continue
                ThumbnailCodec.encodeThumbnail(file)?.let { put(item.id, it) }
            }
        }
    } else {
        emptyMap()
    }

    val bundleObj = buildJsonObject {
        put("formatVersion", 1)
        bundleTitle?.takeIf { it.isNotBlank() }?.let { put("title", it) }
        put("items", itemsArray)
        if (thumbnails.isNotEmpty()) {
            put(
                "inlineThumbnails",
                buildJsonObject {
                    for ((id, uri) in thumbnails) put(id, uri)
                },
            )
        }
    }

    val singleCover = if (options.unidentifiedMode && items.size == 1) {
        options.unidentifiedNameOverride?.trim()?.takeIf { it.isNotBlank() }
    } else {
        null
    }
    val label = buildSpoilerFreeExportLabel(
        itemCount = items.size,
        spellCount = 0,
        useGerman = useGerman,
        customTitle = bundleTitle,
        singleUnidentifiedCover = singleCover,
    )
    return EncryptedExchangeCodec.encryptJson(compactExportJson.encodeToString(bundleObj), label)
}

/**
 * Exports spells as a `PlayerExchangeBundle`-compatible JSON payload encrypted with `DND2[...]:...`
 * (AES-256-GCM + GZIP). Optionally embeds resized thumbnails keyed by spell ID.
 */
fun exportSpellsToEncryptedCode(
    spells: List<SpellRecord>,
    imageFileResolver: ((SpellRecord) -> File?)? = null,
    includeThumbnails: Boolean = true,
    useGerman: Boolean = true,
    bundleTitle: String? = null,
): String {
    val spellsArray = compactExportJson.encodeToJsonElement(spells)

    val thumbnails = if (includeThumbnails && imageFileResolver != null) {
        buildMap {
            for (spell in spells) {
                val file = imageFileResolver(spell) ?: continue
                ThumbnailCodec.encodeThumbnail(file)?.let { put(spell.id, it) }
            }
        }
    } else {
        emptyMap()
    }

    val bundleObj = buildJsonObject {
        put("formatVersion", 1)
        bundleTitle?.takeIf { it.isNotBlank() }?.let { put("title", it) }
        put("spells", spellsArray)
        if (thumbnails.isNotEmpty()) {
            put(
                "inlineThumbnails",
                buildJsonObject {
                    for ((id, uri) in thumbnails) put(id, uri)
                },
            )
        }
    }

    val label = buildSpoilerFreeExportLabel(
        itemCount = 0,
        spellCount = spells.size,
        useGerman = useGerman,
        customTitle = bundleTitle,
    )
    return EncryptedExchangeCodec.encryptJson(compactExportJson.encodeToString(bundleObj), label)
}
