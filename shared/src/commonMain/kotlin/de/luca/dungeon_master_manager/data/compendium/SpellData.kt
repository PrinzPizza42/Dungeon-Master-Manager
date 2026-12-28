package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.database.AppDatabase
import de.luca.dungeonmastermanager.database.Spell
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class SpellSchool {
    ABJURATION,
    CONJURATION,
    DIVINATION,
    ENCHANTMENT,
    EVOCATION,
    ILLUSION,
    NECROMANCY,
    TRANSMUTATION,
    CUSTOM;

    companion object {
        fun fromStored(raw: String?): SpellSchool =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM
    }
}

@Serializable
data class SpellRecord(
    val id: String,
    val name: String,
    val level: Int = 0,
    val school: SpellSchool = SpellSchool.EVOCATION,
    val castingTime: String = "",
    val range: String = "",
    val componentV: Boolean = false,
    val componentS: Boolean = false,
    val componentM: Boolean = false,
    val materialDetails: String? = null,
    val duration: String = "",
    val isConcentration: Boolean = false,
    val isRitual: Boolean = false,
    val classes: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val attackOrSave: String? = null,
    val damageProfile: DamageProfile = DamageProfile.Empty,
    val description: String = "",
    val higherLevels: String? = null,
    val source: String? = null,
    val isFavorite: Boolean = false,
    val lastViewedAt: Long = 0L,
    val schoolId: String = school.name,
    val systemPack: String = "dnd5e",
    val imageFilePath: String? = null,
) {
    fun componentsSummary(): String = buildList {
        if (componentV) add("V")
        if (componentS) add("G")
        if (componentM) add("M")
    }.joinToString(", ")

    fun componentsSummary(useGermanGestures: Boolean): String = buildList {
        if (componentV) add("V")
        if (componentS) add(if (useGermanGestures) "G" else "S")
        if (componentM) add("M")
    }.joinToString(", ")
}

data class SpellEntry(
    val spell: SpellRecord,
    val isGlobal: Boolean,
)

private val compendiumListJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

internal fun encodeStringList(list: List<String>): String =
    compendiumListJson.encodeToString(list.map { it.trim() }.filter { it.isNotEmpty() })

internal fun decodeStringList(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
        compendiumListJson.decodeFromString<List<String>>(raw)
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}

fun Spell.toRecord(): SpellRecord = SpellRecord(
    id = id,
    name = name,
    level = level.toInt(),
    school = SpellSchool.fromStored(school),
    castingTime = castingTime,
    range = spellRange,
    componentV = componentV != 0L,
    componentS = componentS != 0L,
    componentM = componentM != 0L,
    materialDetails = materialDetails,
    duration = duration,
    isConcentration = isConcentration != 0L,
    isRitual = isRitual != 0L,
    classes = decodeStringList(classesJson),
    tags = decodeStringList(tagsJson),
    attackOrSave = attackOrSave,
    damageProfile = DamageProfile.decodeOrEmpty(damageProfileJson),
    description = description,
    higherLevels = higherLevels,
    source = source,
    isFavorite = isFavorite != 0L,
    lastViewedAt = lastViewedAt,
    schoolId = school,
    systemPack = systemPack,
    imageFilePath = imageFilePath,
)

fun AppDatabase.insertSpellRecord(record: SpellRecord) {
    spellQueries.insertSpell(
        id = record.id,
        name = record.name,
        level = record.level.toLong(),
        school = record.schoolId.ifBlank { record.school.name },
        castingTime = record.castingTime,
        spellRange = record.range,
        componentV = if (record.componentV) 1L else 0L,
        componentS = if (record.componentS) 1L else 0L,
        componentM = if (record.componentM) 1L else 0L,
        materialDetails = record.materialDetails,
        duration = record.duration,
        isConcentration = if (record.isConcentration) 1L else 0L,
        isRitual = if (record.isRitual) 1L else 0L,
        classesJson = encodeStringList(record.classes),
        tagsJson = encodeStringList(record.tags),
        attackOrSave = record.attackOrSave,
        damageProfileJson = record.damageProfile.encodeToJson(),
        description = record.description,
        higherLevels = record.higherLevels,
        source = record.source,
        isFavorite = if (record.isFavorite) 1L else 0L,
        lastViewedAt = record.lastViewedAt,
        systemPack = record.systemPack.ifBlank { "dnd5e" },
        imageFilePath = record.imageFilePath,
    )
}

fun AppDatabase.updateSpellRecord(record: SpellRecord) {
    spellQueries.updateSpell(
        name = record.name,
        level = record.level.toLong(),
        school = record.schoolId.ifBlank { record.school.name },
        castingTime = record.castingTime,
        spellRange = record.range,
        componentV = if (record.componentV) 1L else 0L,
        componentS = if (record.componentS) 1L else 0L,
        componentM = if (record.componentM) 1L else 0L,
        materialDetails = record.materialDetails,
        duration = record.duration,
        isConcentration = if (record.isConcentration) 1L else 0L,
        isRitual = if (record.isRitual) 1L else 0L,
        classesJson = encodeStringList(record.classes),
        tagsJson = encodeStringList(record.tags),
        attackOrSave = record.attackOrSave,
        damageProfileJson = record.damageProfile.encodeToJson(),
        description = record.description,
        higherLevels = record.higherLevels,
        source = record.source,
        systemPack = record.systemPack.ifBlank { "dnd5e" },
        imageFilePath = record.imageFilePath,
        id = record.id,
    )
}
