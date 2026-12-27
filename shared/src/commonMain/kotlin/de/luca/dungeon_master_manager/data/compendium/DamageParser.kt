package de.luca.dungeon_master_manager.data.compendium

/**
 * Pure-Kotlin parser and formatter for D&D damage/healing expressions in German ('W') and English ('d').
 * Has zero Compose, SQLDelight, or app-i18n dependencies so it can be shared with Character Manager.
 */
object DamageParser {

    private val DICE_REGEX = Regex("""^([+-])?\s*(\d*)\s*[wWdD]\s*(\d+)$""")
    private val FLAT_REGEX = Regex("""^([+-])?\s*(\d+)$""")
    private val TOKEN_REGEX = Regex("""\([^)]*\)|[+-]|[^\s+()-]+""")

    private val TYPE_ALIASES: Map<String, DamageType> = buildMap {
        fun add(type: DamageType, vararg names: String) {
            for (name in names) {
                put(normalizeToken(name), type)
            }
        }
        add(DamageType.SLASHING, "hieb", "hiebschaden", "slashing", "slash")
        add(DamageType.PIERCING, "stich", "stichschaden", "piercing", "pierce")
        add(DamageType.BLUDGEONING, "wucht", "wuchtschaden", "bludgeoning", "bludgeon")
        add(DamageType.FIRE, "feuer", "feuerschaden", "fire")
        add(DamageType.COLD, "kälte", "kaelte", "kälteschaden", "kaelteschaden", "cold", "eis", "frost")
        add(DamageType.LIGHTNING, "blitz", "blitzschaden", "lightning", "elektro")
        add(DamageType.THUNDER, "donner", "donnerschaden", "thunder", "schall")
        add(DamageType.ACID, "säure", "saeure", "säureschaden", "saeureschaden", "acid")
        add(DamageType.POISON, "gift", "giftschaden", "poison")
        add(DamageType.NECROTIC, "nekrotisch", "nekrose", "necrotic")
        add(DamageType.RADIANT, "gleißend", "gleissend", "strahlend", "radiant", "licht")
        add(DamageType.PSYCHIC, "psychisch", "psychic", "psyche")
        add(DamageType.FORCE, "energie", "kraft", "kraftschaden", "energieschaden", "force")
        add(DamageType.HEALING, "heilung", "heilen", "healing", "heal", "tp", "hp")
        add(DamageType.TEMP_HP, "temp. tp", "temp tp", "temporäre tp", "temporaere tp", "temp hp", "temp. hp", "temporary hp", "temp")
    }

    private fun normalizeToken(raw: String): String =
        raw.trim()
            .lowercase()
            .replace(Regex("""\s+"""), " ")

    fun parseType(token: String): DamageType? {
        val norm = normalizeToken(token).trimEnd('.', ',', ';')
        if (norm.isEmpty()) return null
        return TYPE_ALIASES[norm]
    }

    /**
     * Parses expressions such as:
     * - `"1W8 + 1 Hieb + 2W6 Feuer"`
     * - `"2d6 fire + 1d4 cold (against fiends)"`
     * - `"1W4 - 1 Stich"`
     * - `"+3 Gift"`
     * - `"1W6 + 1W4 Stich"`
     */
    fun parse(input: String, defaultType: DamageType = DamageType.SLASHING): Result<DamageProfile> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return Result.success(DamageProfile.Empty)
        }

        val rawTokens = TOKEN_REGEX.findAll(trimmed).map { it.value }.toList()
        if (rawTokens.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid damage expression found in '$input'"))
        }

        val components = mutableListOf<DamageComponent>()
        var pendingDice = mutableListOf<DiceTerm>()
        var pendingFlat = 0
        var pendingSign = 1
        var hasPendingNumeric = false
        var expectSign = false
        var pendingWords = mutableListOf<String>()
        var pendingCondition: String? = null

        fun flushComponent(type: DamageType, explicitType: Boolean): Boolean {
            if (!hasPendingNumeric) {
                return if (explicitType && components.isNotEmpty() && components.last().type == defaultType) {
                    false
                } else {
                    false
                }
            }
            val component = DamageComponent(
                dice = pendingDice.toList(),
                flatBonus = pendingFlat,
                type = type,
                condition = pendingCondition,
            )
            components.add(component)
            pendingDice = mutableListOf()
            pendingFlat = 0
            pendingSign = 1
            hasPendingNumeric = false
            pendingWords = mutableListOf()
            pendingCondition = null
            expectSign = false
            return true
        }

        fun resolvePendingWords(): Result<DamageType?> {
            if (pendingWords.isEmpty()) return Result.success(null)
            val joined = pendingWords.joinToString(" ")
            val parsed = parseType(joined)
            return if (parsed != null) {
                Result.success(parsed)
            } else {
                Result.failure(IllegalArgumentException("Unknown damage type '$joined' in '$input'"))
            }
        }

        var i = 0
        while (i < rawTokens.size) {
            val token = rawTokens[i]
            when {
                token == "+" || token == "-" -> {
                    if (pendingWords.isNotEmpty()) {
                        val type = resolvePendingWords().getOrElse { return Result.failure(it) }
                            ?: return Result.failure(IllegalArgumentException("Unexpected '$token' in '$input'"))
                        if (!flushComponent(type, explicitType = true)) {
                            return Result.failure(IllegalArgumentException("Damage type '$type' has no dice or bonus in '$input'"))
                        }
                    }
                    pendingSign = if (token == "-") -1 else 1
                    expectSign = true
                    i++
                }

                token.startsWith("(") && token.endsWith(")") -> {
                    val inner = token.substring(1, token.length - 1).trim()
                    if (inner.isNotEmpty()) {
                        // Support formatted conditional components like "(+1W6 Gleißend gegen Untote)"
                        val innerTrimmed = inner.removePrefix("+").trim()
                        val subStartsWithNumber = innerTrimmed.firstOrNull()?.isDigit() == true
                        if (subStartsWithNumber && pendingWords.isEmpty() && !hasPendingNumeric) {
                            val subParsed = parse(innerTrimmed, defaultType)
                            if (subParsed.isSuccess) {
                                components.addAll(subParsed.getOrThrow().components)
                                i++
                                continue
                            }
                        }
                        if (hasPendingNumeric) {
                            val type = if (pendingWords.isNotEmpty()) {
                                resolvePendingWords().getOrElse { return Result.failure(it) }!!
                            } else {
                                defaultType
                            }
                            pendingCondition = inner
                            flushComponent(type, explicitType = pendingWords.isNotEmpty())
                        } else if (components.isNotEmpty()) {
                            val last = components.removeAt(components.lastIndex)
                            components.add(last.copy(condition = inner))
                        } else {
                            return Result.failure(IllegalArgumentException("Unexpected condition '($inner)' in '$input'"))
                        }
                    }
                    i++
                }

                else -> {
                    val diceMatch = DICE_REGEX.matchEntire(token)
                    val flatMatch = FLAT_REGEX.matchEntire(token)

                    when {
                        diceMatch != null -> {
                            if (pendingWords.isNotEmpty()) {
                                val type = resolvePendingWords().getOrElse { return Result.failure(it) }!!
                                flushComponent(type, explicitType = true)
                            }
                            val signStr = diceMatch.groupValues[1]
                            val countStr = diceMatch.groupValues[2]
                            val sidesStr = diceMatch.groupValues[3]
                            val count = if (countStr.isEmpty()) 1 else countStr.toIntOrNull()
                                ?: return Result.failure(IllegalArgumentException("Invalid dice count in '$token'"))
                            val sides = sidesStr.toIntOrNull()
                                ?: return Result.failure(IllegalArgumentException("Invalid die sides in '$token'"))
                            if (sides < 2) {
                                return Result.failure(IllegalArgumentException("Die sides must be at least 2 in '$token'"))
                            }
                            val effectiveSign = when (signStr) {
                                "-" -> -1
                                "+" -> 1
                                else -> if (expectSign) pendingSign else 1
                            }
                            pendingDice.add(DiceTerm(count = count * effectiveSign, sides = sides))
                            hasPendingNumeric = true
                            pendingSign = 1
                            expectSign = false
                            i++
                        }

                        flatMatch != null -> {
                            if (pendingWords.isNotEmpty()) {
                                val type = resolvePendingWords().getOrElse { return Result.failure(it) }!!
                                flushComponent(type, explicitType = true)
                            }
                            val signStr = flatMatch.groupValues[1]
                            val value = flatMatch.groupValues[2].toIntOrNull()
                                ?: return Result.failure(IllegalArgumentException("Invalid number '$token'"))
                            val effectiveSign = when (signStr) {
                                "-" -> -1
                                "+" -> 1
                                else -> if (expectSign) pendingSign else 1
                            }
                            pendingFlat += value * effectiveSign
                            hasPendingNumeric = true
                            pendingSign = 1
                            expectSign = false
                            i++
                        }

                        else -> {
                            if (!hasPendingNumeric) {
                                return Result.failure(IllegalArgumentException("Expected dice or number before '$token' in '$input'"))
                            }
                            // Check if this single word or combined phrase forms a damage type
                            pendingWords.add(token)
                            val candidate = pendingWords.joinToString(" ")
                            val nextToken = rawTokens.getOrNull(i + 1)
                            val canExtendWithNext = nextToken != null &&
                                nextToken != "+" && nextToken != "-" &&
                                !(nextToken.startsWith("(") && nextToken.endsWith(")")) &&
                                !DICE_REGEX.matches(nextToken) &&
                                !FLAT_REGEX.matches(nextToken)

                            if (parseType(candidate) != null) {
                                if (canExtendWithNext && parseType("$candidate $nextToken") != null) {
                                    i++
                                } else {
                                    // Peek whether remaining text is a plain condition (not a type)
                                    val type = parseType(candidate)!!
                                    pendingWords.clear()
                                    if (canExtendWithNext && nextToken != null && parseType(nextToken) == null) {
                                        // Allow trailing condition keywords only inside parentheses or reject unknown garbage
                                        return Result.failure(IllegalArgumentException("Unexpected text '$nextToken' in '$input'"))
                                    }
                                    flushComponent(type, explicitType = true)
                                    i++
                                }
                            } else if (canExtendWithNext) {
                                i++
                            } else {
                                return Result.failure(IllegalArgumentException("Unknown damage type '$candidate' in '$input'"))
                            }
                        }
                    }
                }
            }
        }

        if (pendingWords.isNotEmpty()) {
            val type = resolvePendingWords().getOrElse { return Result.failure(it) }!!
            if (!flushComponent(type, explicitType = true)) {
                return Result.failure(IllegalArgumentException("No dice or bonus before '$type' in '$input'"))
            }
        } else if (expectSign) {
            return Result.failure(IllegalArgumentException("Trailing operator in '$input'"))
        } else if (hasPendingNumeric) {
            flushComponent(defaultType, explicitType = false)
        }

        return Result.success(DamageProfile(components).normalize())
    }

    fun format(
        profile: DamageProfile,
        dieLetter: String = "W",
        typeLabel: (DamageType, String?) -> String = { type, custom -> custom ?: type.name.lowercase().replaceFirstChar { it.uppercase() } },
        scalingLabel: (AbilityScaling) -> String = { "" },
    ): String {
        val norm = profile.normalize()
        if (norm.components.isEmpty()) return ""
        return norm.components.joinToString(" + ") { component ->
            formatComponent(component, dieLetter, typeLabel, scalingLabel)
        }
    }

    fun formatComponent(
        component: DamageComponent,
        dieLetter: String = "W",
        typeLabel: (DamageType, String?) -> String = { type, custom -> custom ?: type.name.lowercase().replaceFirstChar { it.uppercase() } },
        scalingLabel: (AbilityScaling) -> String = { "" },
    ): String {
        val expr = formatExpression(component.dice, component.flatBonus, dieLetter)
        val scaling = if (component.abilityScaling != AbilityScaling.NONE) {
            scalingLabel(component.abilityScaling).trim()
        } else {
            ""
        }
        val label = typeLabel(component.type, component.customTypeName).trim()
        val condition = component.condition?.trim()?.takeIf { it.isNotEmpty() }

        return buildString {
            if (expr.isNotEmpty()) {
                append(expr)
            }
            if (scaling.isNotEmpty()) {
                if (isNotEmpty()) append(" + ")
                append(scaling)
            }
            if (label.isNotEmpty()) {
                if (isNotEmpty()) append(' ')
                append(label)
            }
            if (condition != null) {
                if (isNotEmpty()) append(' ')
                append('(').append(condition).append(')')
            }
        }
    }

    fun formatExpression(dice: List<DiceTerm>, flatBonus: Int, dieLetter: String = "W"): String {
        val sb = StringBuilder()
        for (term in dice) {
            if (term.count == 0 || term.sides < 2) continue
            if (sb.isEmpty()) {
                sb.append(term.count).append(dieLetter).append(term.sides)
            } else if (term.count > 0) {
                sb.append(" + ").append(term.count).append(dieLetter).append(term.sides)
            } else {
                sb.append(" - ").append(-term.count).append(dieLetter).append(term.sides)
            }
        }
        if (flatBonus != 0) {
            if (sb.isEmpty()) {
                if (flatBonus > 0) sb.append('+').append(flatBonus) else sb.append(flatBonus)
            } else if (flatBonus > 0) {
                sb.append(" + ").append(flatBonus)
            } else {
                sb.append(" - ").append(-flatBonus)
            }
        }
        return sb.toString()
    }
}
