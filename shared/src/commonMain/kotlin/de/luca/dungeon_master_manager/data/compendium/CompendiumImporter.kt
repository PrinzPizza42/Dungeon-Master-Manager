package de.luca.dungeon_master_manager.data.compendium

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.util.UUID

enum class ImportConflictStrategy {
    SKIP,
    OVERWRITE,
    KEEP_BOTH,
}

data class ImportError(
    val lineNumber: Int?,
    val rawInput: String,
    val reason: String,
)

data class ImportPreview<T>(
    val valid: List<T>,
    val duplicateNames: Set<String>,
    val errors: List<ImportError>,
)

/**
 * Parses Spells and Items from JSON arrays (export format) or the structured `{...}` text format
 * used in `Items_dnd.txt`. Never throws on malformed lines; collects them into [ImportPreview.errors].
 */
object CompendiumImporter {

    private val importJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Splits [raw] on commas that are outside nested parentheses. */
    fun splitRespectingParens(raw: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        for (ch in raw) {
            when (ch) {
                '(' -> {
                    depth++
                    current.append(ch)
                }
                ')' -> {
                    if (depth > 0) depth--
                    current.append(ch)
                }
                ',' -> {
                    if (depth == 0) {
                        parts.add(current.toString().trim())
                        current.clear()
                    } else {
                        current.append(ch)
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty() || parts.isNotEmpty()) {
            parts.add(current.toString().trim())
        }
        return parts
    }

    private fun isLikelyJson(trimmed: String): Boolean =
        trimmed.startsWith("[") || (trimmed.startsWith("{") && trimmed.contains('"'))

    private fun decodeShareCodeToJson(trimmed: String): Result<String> = when {
        EncryptedExchangeCodec.isEncryptedCode(trimmed) -> EncryptedExchangeCodec.decryptToJson(trimmed)
        trimmed.startsWith(EncryptedExchangeCodec.LEGACY_PREFIX) -> EncryptedExchangeCodec.decodeLegacyDnd1ToJson(trimmed)
        else -> Result.failure(IllegalArgumentException("Not a share code"))
    }

    fun parseItems(raw: String, existingNames: Set<String>): ImportPreview<ItemRecord> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ImportPreview(emptyList(), emptySet(), emptyList())

        val existingNorm = existingNames.map(::normalizeForSearch).toSet()
        val jsonCandidate = if (EncryptedExchangeCodec.isAnyShareCode(trimmed)) {
            decodeShareCodeToJson(trimmed).getOrElse { err ->
                return ImportPreview(
                    emptyList(),
                    emptySet(),
                    listOf(ImportError(null, trimmed.take(120), err.message ?: "Invalid encrypted code")),
                )
            }
        } else {
            trimmed
        }

        if (isLikelyJson(jsonCandidate)) {
            return try {
                val root = importJson.parseToJsonElement(jsonCandidate)
                val decoded = when {
                    root is JsonArray -> importJson.decodeFromJsonElement<List<ItemRecord>>(root)
                    root is JsonObject && root["items"] is JsonArray ->
                        importJson.decodeFromJsonElement<List<ItemRecord>>(root["items"] as JsonArray)
                    root is JsonObject -> listOf(importJson.decodeFromJsonElement<ItemRecord>(root))
                    else -> emptyList()
                }
                val valid = decoded.map { it.copy(id = it.id.ifBlank { UUID.randomUUID().toString() }) }
                val dupes = valid.map { it.name }.filter { normalizeForSearch(it) in existingNorm }.toSet()
                ImportPreview(valid, dupes, emptyList())
            } catch (e: SerializationException) {
                ImportPreview(emptyList(), emptySet(), listOf(ImportError(null, jsonCandidate.take(120), e.message ?: "Invalid JSON")))
            } catch (e: IllegalArgumentException) {
                ImportPreview(emptyList(), emptySet(), listOf(ImportError(null, jsonCandidate.take(120), e.message ?: "Invalid JSON")))
            }
        }

        val valid = mutableListOf<ItemRecord>()
        val errors = mutableListOf<ImportError>()
        var currentSection: String = "GEAR"
        var currentSubCategory: String? = null

        raw.lines().forEachIndexed { idx, line ->
            val lineNo = idx + 1
            val t = line.trim()
            if (t.isEmpty() || t.equals("Items", ignoreCase = true)) return@forEachIndexed
            if (t.startsWith("Schema", ignoreCase = true)) return@forEachIndexed

            if (t.startsWith("Rüstungen", ignoreCase = true) || t.startsWith("Armor", ignoreCase = true)) {
                currentSection = "ARMOR"
                currentSubCategory = null
                return@forEachIndexed
            }
            if (t.startsWith("Waffen", ignoreCase = true) || t.startsWith("Weapons", ignoreCase = true)) {
                currentSection = "WEAPON"
                currentSubCategory = null
                return@forEachIndexed
            }
            if (t.startsWith("Art ", ignoreCase = true) || t.startsWith("Art–") || t.startsWith("Art-")) {
                currentSubCategory = t
                    .removePrefix("Art")
                    .trim()
                    .trimStart('–', '-', ':')
                    .trim()
                    .trimEnd(':')
                    .trim()
                if (currentSubCategory.contains("Schild", ignoreCase = true)) {
                    currentSection = "SHIELD"
                } else if (currentSection == "SHIELD") {
                    currentSection = "ARMOR"
                }
                return@forEachIndexed
            }

            if (!t.startsWith("{")) return@forEachIndexed
            if (!t.endsWith("}")) {
                errors.add(ImportError(lineNo, t, "Missing closing '}'"))
                return@forEachIndexed
            }

            val inner = t.substring(1, t.length - 1)
            val cols = splitRespectingParens(inner)
            if (cols.size < 6) {
                errors.add(ImportError(lineNo, t, "Expected at least 6 comma-separated fields, found ${cols.size}"))
                return@forEachIndexed
            }

            val parsed = when (currentSection) {
                "ARMOR", "SHIELD" -> parseArmorRow(cols, currentSubCategory, isShieldSection = currentSection == "SHIELD")
                "WEAPON" -> parseWeaponRow(cols, currentSubCategory)
                else -> parseArmorRow(cols, currentSubCategory, isShieldSection = false)
            }
            parsed.fold(
                onSuccess = { valid.add(it) },
                onFailure = { err -> errors.add(ImportError(lineNo, t, err.message ?: "Parse error")) },
            )
        }

        val dupes = valid.map { it.name }.filter { normalizeForSearch(it) in existingNorm }.toSet()
        return ImportPreview(valid, dupes, errors)
    }

    private fun parseArmorRow(cols: List<String>, subCategory: String?, isShieldSection: Boolean): Result<ItemRecord> {
        val name = cols[0].trim()
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Item name is empty"))
        val cost = parseCost(cols[1])
        val acRaw = cols[2].trim()
        val armorStats = parseArmorAc(acRaw, cols[3], cols[4], isShieldSection)
            ?: return Result.failure(IllegalArgumentException("Could not parse AC '$acRaw'"))
        val weight = parseWeight(cols[5])

        val isShield = isShieldSection || armorStats.isAcBonus || name.equals("Schild", ignoreCase = true)
        return Result.success(
            ItemRecord(
                id = UUID.randomUUID().toString(),
                name = name,
                category = if (isShield) ItemCategory.SHIELD else ItemCategory.ARMOR,
                subCategory = subCategory,
                rarity = ItemRarity.COMMON,
                cost = cost,
                weightLb = weight,
                tags = listOfNotNull(subCategory),
                armorStats = armorStats,
                source = "Import",
            )
        )
    }

    private fun parseWeaponRow(cols: List<String>, subCategory: String?): Result<ItemRecord> {
        if (cols.size < 7) {
            return Result.failure(IllegalArgumentException("Expected 7 fields for weapon row, found ${cols.size}"))
        }
        val name = cols[0].trim()
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Weapon name is empty"))
        val cost = parseCost(cols[1])
        val dmgRaw = cols[2].trim()
        val dmgTypeRaw = cols[3].trim()
        val dmgType = DamageParser.parseType(dmgTypeRaw) ?: DamageType.SLASHING
        val damage = DamageParser.parse(dmgRaw, defaultType = dmgType).getOrElse {
            return Result.failure(IllegalArgumentException("Could not parse damage '$dmgRaw'"))
        }
        val weight = parseWeight(cols[4])
        val (normalRange, longRange) = parseRange(cols[5])
        val rawPropCol = cols[6].trim()
        val propsRaw = if (rawPropCol.startsWith("(") && rawPropCol.endsWith(")")) {
            rawPropCol.substring(1, rawPropCol.length - 1).trim()
        } else {
            rawPropCol
        }
        val props = if (propsRaw.isEmpty() || propsRaw == "/") {
            emptyList()
        } else {
            splitRespectingParens(propsRaw).filter { it.isNotBlank() && it != "/" }
        }

        // Extract versatile damage like "vielseitig (1W8)"
        val versatileMatch = Regex("""vielseitig\s*\(([^)]+)\)""", RegexOption.IGNORE_CASE).find(propsRaw)
        val versatileDamage = versatileMatch?.groupValues?.get(1)?.let { vExpr ->
            DamageParser.parse(vExpr, defaultType = dmgType).getOrNull()
        }

        return Result.success(
            ItemRecord(
                id = UUID.randomUUID().toString(),
                name = name,
                category = ItemCategory.WEAPON,
                subCategory = subCategory,
                rarity = ItemRarity.COMMON,
                cost = cost,
                weightLb = weight,
                tags = props,
                weaponStats = WeaponStats(
                    damage = damage,
                    versatileDamage = versatileDamage,
                    normalRangeMeters = normalRange,
                    longRangeMeters = longRange,
                    properties = props,
                ),
                source = "Import",
            )
        )
    }

    /** Parses decimal numbers safely across German ("1.500", "10,5") and English ("1,500", "10.5") formats. */
    private fun parseLocalizedAmount(raw: String): Double? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        val normalized = when {
            ',' in cleaned && '.' in cleaned -> {
                // Whichever separator appears last is the decimal separator
                if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                    cleaned.replace(".", "").replace(',', '.')
                } else {
                    cleaned.replace(",", "")
                }
            }
            ',' in cleaned -> {
                // "1,500" (exactly 3 digits after single comma) could be thousands, otherwise decimal comma
                val parts = cleaned.split(',')
                if (parts.size == 2 && parts[1].length == 3 && parts[0].length in 1..3 && parts[0] != "0") {
                    cleaned.replace(",", "")
                } else {
                    cleaned.replace(',', '.')
                }
            }
            '.' in cleaned -> {
                val parts = cleaned.split('.')
                // German thousands dot like "1.500" -> 1500
                if (parts.size == 2 && parts[1].length == 3 && parts[0].length in 1..3 && parts[0] != "0") {
                    cleaned.replace(".", "")
                } else if (parts.size > 2) {
                    cleaned.replace(".", "")
                } else {
                    cleaned
                }
            }
            else -> cleaned
        }
        return normalized.toDoubleOrNull()?.takeIf { it >= 0.0 }
    }

    internal fun parseCost(raw: String): ItemCost? {
        val t = raw.trim()
        if (t.isEmpty() || t == "/") return null
        val regex = Regex("""([\d.,]+)\s*([A-Za-zÄÖÜäöüß€$]+)""")
        val entries = regex.findAll(t).mapNotNull { match ->
            val amount = parseLocalizedAmount(match.groupValues[1]) ?: return@mapNotNull null
            val curToken = match.groupValues[2].lowercase()
            val currencyId = when {
                curToken.startsWith("kupfer") || curToken == "km" || curToken == "cp" -> ItemCurrency.CP.name
                curToken.startsWith("silber") || curToken == "sm" || curToken == "sp" -> ItemCurrency.SP.name
                curToken.startsWith("elektrum") || curToken == "em" || curToken == "ep" -> ItemCurrency.EP.name
                curToken.startsWith("gold") || curToken == "gm" || curToken == "gp" -> ItemCurrency.GP.name
                curToken.startsWith("platin") || curToken == "pm" || curToken == "pp" -> ItemCurrency.PP.name
                else -> match.groupValues[2].uppercase()
            }
            CurrencyAmount(amount, currencyId)
        }.toList()
        return if (entries.isEmpty()) null else ItemCost(entries)
    }

    private fun parseWeight(raw: String): Double? {
        val t = raw.trim()
        if (t.isEmpty() || t == "/") return null
        return t.replace(',', '.').toDoubleOrNull()
    }

    private fun parseRange(raw: String): Pair<Int?, Int?> {
        val t = raw.trim()
        if (t.isEmpty() || t == "/") return null to null
        val parts = t.split('/')
        val normal = parts.getOrNull(0)?.trim()?.toIntOrNull()
        val long = parts.getOrNull(1)?.trim()?.toIntOrNull()
        return normal to long
    }

    private fun parseArmorAc(
        acRaw: String,
        strRaw: String,
        stealthRaw: String,
        forceBonus: Boolean,
    ): ArmorStats? {
        val cleanAc = acRaw.trim()
        val minStr = Regex("""\d+""").find(strRaw)?.value?.toIntOrNull()
        val stealthDisadv = stealthRaw.contains("nachteil", ignoreCase = true) ||
            stealthRaw.contains("disadv", ignoreCase = true)

        if (forceBonus || cleanAc.startsWith("+")) {
            val bonus = cleanAc.removePrefix("+").trim().toIntOrNull() ?: return null
            return ArmorStats(
                baseAc = bonus,
                addsDex = false,
                isAcBonus = true,
                minStrength = minStr,
                stealthDisadvantage = stealthDisadv,
            )
        }

        val baseMatch = Regex("""^(\d+)""").find(cleanAc) ?: return null
        val baseAc = baseMatch.groupValues[1].toIntOrNull() ?: return null
        val addsDex = cleanAc.contains("ges", ignoreCase = true) || cleanAc.contains("dex", ignoreCase = true)
        val maxDex = Regex("""max\.?\s*\+?\s*(\d+)""", RegexOption.IGNORE_CASE).find(cleanAc)?.groupValues?.get(1)?.toIntOrNull()
        return ArmorStats(
            baseAc = baseAc,
            addsDex = addsDex,
            maxDexBonus = maxDex,
            isAcBonus = false,
            minStrength = minStr,
            stealthDisadvantage = stealthDisadv,
        )
    }

    fun parseSpells(raw: String, existingNames: Set<String>): ImportPreview<SpellRecord> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ImportPreview(emptyList(), emptySet(), emptyList())

        val existingNorm = existingNames.map(::normalizeForSearch).toSet()
        val jsonCandidate = if (EncryptedExchangeCodec.isAnyShareCode(trimmed)) {
            decodeShareCodeToJson(trimmed).getOrElse { err ->
                return ImportPreview(
                    emptyList(),
                    emptySet(),
                    listOf(ImportError(null, trimmed.take(120), err.message ?: "Invalid encrypted code")),
                )
            }
        } else {
            trimmed
        }

        if (isLikelyJson(jsonCandidate)) {
            return try {
                val root = importJson.parseToJsonElement(jsonCandidate)
                val decoded = when {
                    root is JsonArray -> importJson.decodeFromJsonElement<List<SpellRecord>>(root)
                    root is JsonObject && root["spells"] is JsonArray ->
                        importJson.decodeFromJsonElement<List<SpellRecord>>(root["spells"] as JsonArray)
                    root is JsonObject -> listOf(importJson.decodeFromJsonElement<SpellRecord>(root))
                    else -> emptyList()
                }
                val valid = decoded.map { it.copy(id = it.id.ifBlank { UUID.randomUUID().toString() }) }
                val dupes = valid.map { it.name }.filter { normalizeForSearch(it) in existingNorm }.toSet()
                ImportPreview(valid, dupes, emptyList())
            } catch (e: SerializationException) {
                ImportPreview(emptyList(), emptySet(), listOf(ImportError(null, jsonCandidate.take(120), e.message ?: "Invalid JSON")))
            } catch (e: IllegalArgumentException) {
                ImportPreview(emptyList(), emptySet(), listOf(ImportError(null, jsonCandidate.take(120), e.message ?: "Invalid JSON")))
            }
        }

        val valid = mutableListOf<SpellRecord>()
        val errors = mutableListOf<ImportError>()

        raw.lines().forEachIndexed { idx, line ->
            val lineNo = idx + 1
            val t = line.trim()
            if (t.isEmpty() || !t.startsWith("{")) return@forEachIndexed
            if (!t.endsWith("}")) {
                errors.add(ImportError(lineNo, t, "Missing closing '}'"))
                return@forEachIndexed
            }
            val cols = splitRespectingParens(t.substring(1, t.length - 1))
            if (cols.size < 4) {
                errors.add(ImportError(lineNo, t, "Expected at least 4 comma-separated fields for spell, found ${cols.size}"))
                return@forEachIndexed
            }
            val name = cols[0].trim()
            if (name.isEmpty()) {
                errors.add(ImportError(lineNo, t, "Spell name is empty"))
                return@forEachIndexed
            }
            val level = Regex("""\d+""").find(cols[1])?.value?.toIntOrNull()?.coerceIn(0, 9) ?: 0
            val schoolToken = normalizeForSearch(cols[2])
            val school = when {
                schoolToken.startsWith("bann") || schoolToken.startsWith("abjur") -> SpellSchool.ABJURATION
                schoolToken.startsWith("beschw") || schoolToken.startsWith("conjur") -> SpellSchool.CONJURATION
                schoolToken.startsWith("erkennt") || schoolToken.startsWith("weissag") || schoolToken.startsWith("divin") -> SpellSchool.DIVINATION
                schoolToken.startsWith("verzaub") || schoolToken.startsWith("enchant") -> SpellSchool.ENCHANTMENT
                schoolToken.startsWith("hervor") || schoolToken.startsWith("evoc") -> SpellSchool.EVOCATION
                schoolToken.startsWith("illus") -> SpellSchool.ILLUSION
                schoolToken.startsWith("nekro") || schoolToken.startsWith("necro") -> SpellSchool.NECROMANCY
                schoolToken.startsWith("verwand") || schoolToken.startsWith("transmut") -> SpellSchool.TRANSMUTATION
                else -> SpellSchool.CUSTOM
            }
            val castingTime = cols.getOrNull(3).orEmpty()
            val range = cols.getOrNull(4).orEmpty()
            val compRaw = cols.getOrNull(5).orEmpty().uppercase()
            val duration = cols.getOrNull(6).orEmpty()
            val classes = cols.getOrNull(7)
                ?.removePrefix("(")?.removeSuffix(")")
                ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() && it != "/" }.orEmpty()
            val tags = cols.getOrNull(8)
                ?.removePrefix("(")?.removeSuffix(")")
                ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() && it != "/" }.orEmpty()
            val description = cols.getOrNull(9).orEmpty()

            valid.add(
                SpellRecord(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    level = level,
                    school = school,
                    castingTime = castingTime,
                    range = range,
                    componentV = 'V' in compRaw,
                    componentS = 'G' in compRaw || 'S' in compRaw,
                    componentM = 'M' in compRaw,
                    duration = duration,
                    isConcentration = duration.contains("konzentr", ignoreCase = true) || duration.contains("concentr", ignoreCase = true),
                    isRitual = tags.any { it.equals("ritual", ignoreCase = true) },
                    classes = classes,
                    tags = tags,
                    description = description,
                    source = "Import",
                )
            )
        }

        val dupes = valid.map { it.name }.filter { normalizeForSearch(it) in existingNorm }.toSet()
        return ImportPreview(valid, dupes, errors)
    }
}
