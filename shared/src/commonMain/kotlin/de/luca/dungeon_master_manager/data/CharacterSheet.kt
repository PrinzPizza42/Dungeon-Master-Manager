package de.luca.dungeon_master_manager.data

data class SpellSlots(val level: Int, val total: Int, val used: Int)

/** The values of a character sheet that matter during a fight. Null where the sheet is empty. */
data class SheetValues(
    val armorClass: Int?,
    val initiative: Int?,
    val maxHp: Int?,
    /** An empty field counts as unhurt. */
    val hp: Int?,
    val tempHp: Int,
    val slots: List<SpellSlots>
)

/**
 * Names of the fields that hold these values in one kind of character sheet.
 * The functions that change something return the new field values.
 */
class SheetTemplate private constructor(
    private val armorClass: String,
    private val initiative: String,
    private val maxHp: String,
    private val hp: String,
    private val tempHp: String,
    private val totalSlots: (level: Int) -> String,
    private val usedSlots: (level: Int) -> String
) {
    fun read(fields: Map<String, String>) = SheetValues(
        armorClass = numberIn(fields[armorClass]),
        initiative = numberIn(fields[initiative]),
        maxHp = numberIn(fields[maxHp]),
        hp = numberIn(fields[hp].orEmpty().ifBlank { fields[maxHp] }),
        tempHp = numberIn(fields[tempHp]) ?: 0,
        slots = (1..9).mapNotNull { level ->
            val total = numberIn(fields[totalSlots(level)])?.takeIf { it > 0 } ?: return@mapNotNull null
            SpellSlots(level, total, (numberIn(fields[usedSlots(level)]) ?: 0).coerceIn(0, total))
        }
    )

    /** False if the player wrote more than a number there, which would be lost. */
    fun canChangeHp(fields: Map<String, String>): Boolean =
        read(fields).hp != null && listOf(hp, tempHp).all { fields[it].orEmpty().isBlank() || PLAIN_NUMBER.matches(fields[it]!!) }

    /** Temporary hit points are lost first. */
    fun damage(fields: Map<String, String>, amount: Int): Map<String, String> {
        val values = read(fields)
        val absorbed = minOf(values.tempHp, amount)
        val newHp = ((values.hp ?: 0) - (amount - absorbed)).coerceAtLeast(0)
        return mapOf(hp to "$newHp") + if (absorbed > 0) mapOf(tempHp to "${values.tempHp - absorbed}") else emptyMap()
    }

    fun heal(fields: Map<String, String>, amount: Int): Map<String, String> {
        val values = read(fields)
        val current = values.hp ?: 0
        return mapOf(hp to "${(current + amount).coerceAtMost(maxOf(values.maxHp ?: Int.MAX_VALUE, current))}")
    }

    fun setUsedSlots(level: Int, used: Int): Map<String, String> = mapOf(usedSlots(level) to "$used")

    companion object {
        private val PLAIN_NUMBER = Regex("""\s*[+-]?\d{1,4}\s*""")
        private val NUMBER = Regex("""[+\-−–]?\s*\d{1,4}""")

        private val KNOWN = listOf(
            // German sheet for D&D 5
            SheetTemplate(
                armorClass = "Rüstungsklasse", initiative = "Initiative",
                maxHp = "TrefferpunkteMaximum", hp = "AktTrefferpunkte", tempHp = "TempTrefferpunkte",
                totalSlots = { "ZauberplätzeGesamt$it" }, usedSlots = { "ZauberplätzeVerbraucht$it" }
            ),
            // Official sheet by Wizards of the Coast. Its "remaining" fields are labelled "expended" on the page.
            SheetTemplate(
                armorClass = "AC", initiative = "Initiative",
                maxHp = "HPMax", hp = "HPCurrent", tempHp = "HPTemp",
                totalSlots = { "SlotsTotal ${it + 18}" }, usedSlots = { "SlotsRemaining ${it + 18}" }
            )
        )

        /** The template that a form with these fields was made from, or null if it is not known. */
        fun of(fieldNames: Set<String>): SheetTemplate? =
            KNOWN.firstOrNull { sheet -> fieldNames.containsAll(listOf(sheet.armorClass, sheet.initiative, sheet.maxHp, sheet.hp, sheet.tempHp)) }

        private fun numberIn(text: String?): Int? =
            text?.let(NUMBER::find)?.value?.replace(Regex("[−–]"), "-")?.filterNot { it.isWhitespace() }?.toIntOrNull()
    }
}
