package de.luca.dungeon_master_manager.data.compendium

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
        if (!source.isNullOrBlank()) add(source)
    }.joinToString(" · ").ifBlank { null }

    return ExportableCard(
        title = name,
        subtitle = subtitle,
        badges = badges,
        stats = stats,
        bodySections = sections,
        footer = footer,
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
