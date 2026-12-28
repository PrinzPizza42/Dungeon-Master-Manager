package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.data.writeTextAtomically
import de.luca.dungeon_master_manager.database.AppDatabase
import java.io.File

object DefaultSpells {
    const val SEED_MARKER_NAME = ".spells-seeded"

    val examples: List<SpellRecord> = listOf(
        SpellRecord(
            id = "seed-spell-fire-bolt",
            name = "Feuerblitz",
            level = 0,
            school = SpellSchool.EVOCATION,
            castingTime = "1 Aktion",
            range = "36 m (120 ft)",
            componentV = true,
            componentS = true,
            duration = "Unmittelbar",
            classes = listOf("Magier", "Zauberer"),
            tags = listOf("Angriff", "Feuer", "Beispiel"),
            attackOrSave = "Fernkampf-Zauberangriff",
            damageProfile = DamageProfile(
                listOf(DamageComponent(dice = listOf(DiceTerm(1, 10)), type = DamageType.FIRE))
            ),
            description = "Du schleuderst einen Feuerfunken auf eine Kreatur oder einen Gegenstand in Reichweite. Ein ungetragener brennbarer Gegenstand entzündet sich.",
            higherLevels = "Der Schaden steigt auf Stufe 5 (2W10), 11 (3W10) und 17 (4W10).",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-mage-hand",
            name = "Magierhand",
            level = 0,
            school = SpellSchool.CONJURATION,
            castingTime = "1 Aktion",
            range = "9 m (30 ft)",
            componentV = true,
            componentS = true,
            duration = "1 Minute",
            classes = listOf("Barde", "Hexenmeister", "Magier", "Zauberer"),
            tags = listOf("Hilfsmittel", "Beispiel"),
            description = "Eine geisterhafte Hand erscheint an einem Punkt deiner Wahl in Reichweite. Sie kann Gegenstände bis 5 kg bewegen, Türen öffnen oder Tränke ausgießen.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-healing-word",
            name = "Heilendes Wort",
            level = 1,
            school = SpellSchool.EVOCATION,
            castingTime = "1 Bonusaktion",
            range = "18 m (60 ft)",
            componentV = true,
            duration = "Unmittelbar",
            classes = listOf("Barde", "Druide", "Kleriker"),
            tags = listOf("Heilung", "Bonusaktion", "Beispiel"),
            damageProfile = DamageProfile(
                listOf(
                    DamageComponent(
                        dice = listOf(DiceTerm(1, 4)),
                        type = DamageType.HEALING,
                        abilityScaling = AbilityScaling.SPELLCASTING,
                    )
                )
            ),
            description = "Eine Kreatur deiner Wahl, die du in Reichweite sehen kannst, erhält Trefferpunkte zurück.",
            higherLevels = "Auf höheren Graden steigt die Heilung um 1W4 pro Grad über 1.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-magic-missile",
            name = "Magisches Geschoss",
            level = 1,
            school = SpellSchool.EVOCATION,
            castingTime = "1 Aktion",
            range = "36 m (120 ft)",
            componentV = true,
            componentS = true,
            duration = "Unmittelbar",
            classes = listOf("Magier", "Zauberer"),
            tags = listOf("Schaden", "Auto-Treffer", "Beispiel"),
            damageProfile = DamageProfile(
                listOf(
                    DamageComponent(
                        dice = listOf(DiceTerm(3, 4)),
                        flatBonus = 3,
                        type = DamageType.FORCE,
                    )
                )
            ),
            description = "Du erschaffst drei leuchtende Pfeile aus magischer Energie, die ihr Ziel automatisch treffen.",
            higherLevels = "Für jeden Grad über 1 entsteht ein zusätzliches Geschoss (1W4+1 Energie).",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-ice-knife",
            name = "Eismesser",
            level = 1,
            school = SpellSchool.CONJURATION,
            castingTime = "1 Aktion",
            range = "18 m (60 ft)",
            componentS = true,
            componentM = true,
            materialDetails = "Ein Tropfen Wasser oder ein Stück Eis",
            duration = "Unmittelbar",
            classes = listOf("Druide", "Magier", "Zauberer"),
            tags = listOf("Schaden", "Fläche", "Beispiel"),
            attackOrSave = "Fernkampf-Angriff + GES-RW",
            damageProfile = DamageProfile(
                listOf(
                    DamageComponent(dice = listOf(DiceTerm(1, 10)), type = DamageType.PIERCING),
                    DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.COLD, condition = "Explosion GES-RW"),
                )
            ),
            description = "Du schleuderst einen Eissplitter auf eine Kreatur. Nach dem Treffer oder Verfehlen explodiert der Splitter und zwingt nahe Kreaturen zu einem Geschicklichkeitsrettungswurf.",
            higherLevels = "Der Kälteschaden steigt um 1W6 pro Grad über 1.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-detect-magic",
            name = "Magie entdecken",
            level = 1,
            school = SpellSchool.DIVINATION,
            castingTime = "1 Aktion",
            range = "Selbst",
            componentV = true,
            componentS = true,
            duration = "Konzentration, bis zu 10 Minuten",
            isConcentration = true,
            isRitual = true,
            classes = listOf("Barde", "Druide", "Kleriker", "Magier", "Paladin", "Waldläufer", "Zauberer"),
            tags = listOf("Ritual", "Erkundung", "Beispiel"),
            description = "Während der Wirkungsdauer nimmst du Magie innerhalb von 9 m um dich herum wahr und kannst die Schule der Magie erkennen.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-misty-step",
            name = "Nebelschritt",
            level = 2,
            school = SpellSchool.CONJURATION,
            castingTime = "1 Bonusaktion",
            range = "Selbst",
            componentV = true,
            duration = "Unmittelbar",
            classes = listOf("Hexenmeister", "Magier", "Zauberer"),
            tags = listOf("Teleport", "Mobilität", "Beispiel"),
            description = "Kurz von silbernem Nebel umgeben, teleportierst du dich bis zu 9 m an einen freien Ort, den du sehen kannst.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-fireball",
            name = "Feuerball",
            level = 3,
            school = SpellSchool.EVOCATION,
            castingTime = "1 Aktion",
            range = "45 m (150 ft)",
            componentV = true,
            componentS = true,
            componentM = true,
            materialDetails = "Eine kleine Kugel aus Fledermausguano und Schwefel",
            duration = "Unmittelbar",
            classes = listOf("Magier", "Zauberer"),
            tags = listOf("Schaden", "Fläche", "Feuer", "Beispiel"),
            attackOrSave = "GES-RW (halber Schaden bei Erfolg)",
            damageProfile = DamageProfile(
                listOf(DamageComponent(dice = listOf(DiceTerm(8, 6)), type = DamageType.FIRE))
            ),
            description = "Ein heller Lichtstreif schießt zu einem Punkt deiner Wahl in Reichweite und explodiert mit lautem Brüllen in einer Kugel mit 6 m Radius.",
            higherLevels = "Der Schaden steigt um 1W6 pro Grad über 3.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-counterspell",
            name = "Gegenzauber",
            level = 3,
            school = SpellSchool.ABJURATION,
            castingTime = "1 Reaktion",
            range = "18 m (60 ft)",
            componentS = true,
            duration = "Unmittelbar",
            classes = listOf("Hexenmeister", "Magier", "Zauberer"),
            tags = listOf("Reaktion", "Verteidigung", "Beispiel"),
            description = "Du unterbrichst eine Kreatur beim Wirken eines Zaubers. Zauber bis Grad 3 scheitern automatisch; höhere Grade erfordern einen Attributswurf.",
            higherLevels = "Wirkt automatisch gegen Zauber bis zum verwendeten Grad.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-dimension-door",
            name = "Dimensionstür",
            level = 4,
            school = SpellSchool.CONJURATION,
            castingTime = "1 Aktion",
            range = "150 m (500 ft)",
            componentV = true,
            duration = "Unmittelbar",
            classes = listOf("Barde", "Hexenmeister", "Magier", "Zauberer"),
            tags = listOf("Teleport", "Mobilität", "Beispiel"),
            description = "Du teleportierst dich und optional eine willige Kreatur derselben oder kleinerer Größe an einen anderen Ort innerhalb der Reichweite.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-mass-cure-wounds",
            name = "Massenwunden heilen",
            level = 5,
            school = SpellSchool.EVOCATION,
            castingTime = "1 Aktion",
            range = "18 m (60 ft)",
            componentV = true,
            componentS = true,
            duration = "Unmittelbar",
            classes = listOf("Barde", "Druide", "Kleriker"),
            tags = listOf("Heilung", "Fläche", "Beispiel"),
            damageProfile = DamageProfile(
                listOf(
                    DamageComponent(
                        dice = listOf(DiceTerm(3, 8)),
                        type = DamageType.HEALING,
                        abilityScaling = AbilityScaling.SPELLCASTING,
                    )
                )
            ),
            description = "Bis zu sechs Kreaturen in einer Kugel mit 9 m Radius werden von einer Welle heilender Energie durchströmt.",
            higherLevels = "Die Heilung steigt um 1W8 pro Grad über 5.",
            source = "Beispiel",
        ),
        SpellRecord(
            id = "seed-spell-wish",
            name = "Wunsch",
            level = 9,
            school = SpellSchool.CONJURATION,
            castingTime = "1 Aktion",
            range = "Selbst",
            componentV = true,
            duration = "Unmittelbar",
            classes = listOf("Magier", "Zauberer"),
            tags = listOf("Legendär", "Beispiel"),
            description = "Der mächtigste Zauber, den ein Sterblicher wirken kann: Du kannst jeden anderen Zauber bis Grad 8 ohne Komponenten nachahmen oder die Realität selbst umformen.",
            source = "Beispiel",
        ),
    )

    /**
     * Seeds example spells once into [db], guarded by [markerFile].
     * Deleted or edited spells are never re-created once the marker exists.
     */
    fun seedDefaultSpellsIfNeeded(db: AppDatabase, markerFile: File) {
        if (markerFile.exists()) return
        val existingCount = db.spellQueries.selectAll().executeAsList().size
        if (existingCount == 0) {
            db.transaction {
                examples.forEach { db.insertSpellRecord(it) }
            }
        }
        markerFile.parentFile?.mkdirs()
        markerFile.writeTextAtomically("seeded\n")
    }

    const val CYBERPUNK_SEED_MARKER_NAME = ".cyberpunk-spells-seeded"

    val cyberpunkExamples: List<SpellRecord> = listOf(
        SpellRecord(
            id = "seed-cp-spell-short-circuit",
            name = "Kurzschluss",
            level = 1,
            school = SpellSchool.EVOCATION,
            schoolId = "COMBAT",
            castingTime = "1 Aktion",
            range = "20 m",
            duration = "Unmittelbar",
            classes = listOf("Netrunner"),
            tags = listOf("EMP", "Quickhack", "Cyberpunk"),
            damageProfile = DamageProfile(
                listOf(DamageComponent(dice = listOf(DiceTerm(3, 6)), type = DamageType.LIGHTNING))
            ),
            description = "Überlädt die Cyberware eines Ziels mit einem EMP-Impuls und verursacht elektrischen Schaden.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        SpellRecord(
            id = "seed-cp-spell-overheat",
            name = "Überhitzen",
            level = 2,
            school = SpellSchool.EVOCATION,
            schoolId = "COMBAT",
            castingTime = "1 Aktion",
            range = "25 m",
            duration = "3 Runden",
            classes = listOf("Netrunner"),
            tags = listOf("Plasma", "Quickhack", "Cyberpunk"),
            damageProfile = DamageProfile(
                listOf(DamageComponent(dice = listOf(DiceTerm(2, 8)), type = DamageType.FIRE))
            ),
            description = "Lässt implantierte Kühlkreisläufe des Ziels überkochen und verursacht anhaltenden Hitzeschaden.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        SpellRecord(
            id = "seed-cp-spell-reboot-optics",
            name = "Optik-Neustart",
            level = 1,
            school = SpellSchool.ILLUSION,
            schoolId = "COVERT",
            castingTime = "1 Aktion",
            range = "30 m",
            duration = "2 Runden",
            isConcentration = true,
            classes = listOf("Netrunner"),
            tags = listOf("Kontrolle", "Quickhack", "Cyberpunk"),
            description = "Erzwingt einen Systemneustart der Cyber-Optik eines Ziels und blendet es kurzzeitig.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        SpellRecord(
            id = "seed-cp-spell-synapse-burnout",
            name = "Synapsen-Burnout",
            level = 4,
            school = SpellSchool.NECROMANCY,
            schoolId = "ULTIMATE",
            castingTime = "1 Aktion",
            range = "30 m",
            duration = "Unmittelbar",
            classes = listOf("Netrunner"),
            tags = listOf("Neural", "Quickhack", "Cyberpunk"),
            damageProfile = DamageProfile(
                listOf(DamageComponent(dice = listOf(DiceTerm(6, 6)), type = DamageType.PSYCHIC))
            ),
            description = "Überflutet die neurale Schnittstelle des Ziels mit rohem Datenmüll und brennt Synapsen aus.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
    )

    fun seedCyberpunkPackIfNeeded(db: AppDatabase, markerFile: File) {
        if (markerFile.exists()) return
        val existingIds = db.spellQueries.selectAll().executeAsList().map { it.id }.toSet()
        val missing = cyberpunkExamples.filter { it.id !in existingIds }
        if (missing.isNotEmpty()) {
            db.transaction {
                missing.forEach { db.insertSpellRecord(it) }
            }
        }
        markerFile.parentFile?.mkdirs()
        markerFile.writeTextAtomically("seeded\n")
    }
}
