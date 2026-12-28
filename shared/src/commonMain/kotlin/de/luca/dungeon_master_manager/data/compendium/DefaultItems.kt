package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.data.writeTextAtomically
import de.luca.dungeon_master_manager.database.AppDatabase
import java.io.File

object DefaultItems {
    const val SEED_MARKER_NAME = ".items-seeded"

    private fun armor(
        id: String,
        name: String,
        subCategory: String,
        gp: Int,
        baseAc: Int,
        addsDex: Boolean = false,
        maxDex: Int? = null,
        isShield: Boolean = false,
        minStr: Int? = null,
        stealthDisadv: Boolean = false,
        weightLb: Double,
    ) = ItemRecord(
        id = id,
        name = name,
        category = if (isShield) ItemCategory.SHIELD else ItemCategory.ARMOR,
        subCategory = subCategory,
        rarity = ItemRarity.COMMON,
        cost = ItemCost(gp, ItemCurrency.GP),
        weightLb = weightLb,
        tags = listOf(subCategory),
        armorStats = ArmorStats(
            baseAc = baseAc,
            addsDex = addsDex,
            maxDexBonus = maxDex,
            isAcBonus = isShield,
            minStrength = minStr,
            stealthDisadvantage = stealthDisadv,
        ),
        source = "Items_dnd.txt",
    )

    private fun weapon(
        id: String,
        name: String,
        costAmount: Int,
        currency: ItemCurrency,
        diceSides: Int,
        damageType: DamageType,
        weightLb: Double,
        normalRange: Int? = null,
        longRange: Int? = null,
        properties: List<String> = emptyList(),
        versatileSides: Int? = null,
    ) = ItemRecord(
        id = id,
        name = name,
        category = ItemCategory.WEAPON,
        subCategory = "Einfache Nahkampfwaffe",
        rarity = ItemRarity.COMMON,
        cost = ItemCost(costAmount, currency),
        weightLb = weightLb,
        tags = properties,
        weaponStats = WeaponStats(
            damage = DamageProfile(
                listOf(DamageComponent(dice = listOf(DiceTerm(1, diceSides)), type = damageType))
            ),
            versatileDamage = versatileSides?.let {
                DamageProfile(listOf(DamageComponent(dice = listOf(DiceTerm(1, it)), type = damageType)))
            },
            normalRangeMeters = normalRange,
            longRangeMeters = longRange,
            properties = properties,
        ),
        source = "Items_dnd.txt",
    )

    val examples: List<ItemRecord> = listOf(
        // 13 Armors & Shields from Items_dnd.txt
        armor("seed-armor-padded", "Gefütterte Rüstung", "Leichte Rüstung", 5, 11, addsDex = true, stealthDisadv = true, weightLb = 8.0),
        armor("seed-armor-leather", "Lederrüstung", "Leichte Rüstung", 10, 11, addsDex = true, weightLb = 10.0),
        armor("seed-armor-studded-leather", "Beschlagene Lederrüstung", "Leichte Rüstung", 45, 12, addsDex = true, weightLb = 13.0),
        armor("seed-armor-hide", "Fellrüstung", "Mittelschwere Rüstung", 10, 12, addsDex = true, maxDex = 2, weightLb = 12.0),
        armor("seed-armor-chain-shirt", "Kettenhemd", "Mittelschwere Rüstung", 50, 13, addsDex = true, maxDex = 2, weightLb = 20.0),
        armor("seed-armor-scale-mail", "Schuppenpanzer", "Mittelschwere Rüstung", 50, 14, addsDex = true, maxDex = 2, stealthDisadv = true, weightLb = 45.0),
        armor("seed-armor-breastplate", "Brustplatte", "Mittelschwere Rüstung", 400, 14, addsDex = true, maxDex = 2, weightLb = 20.0),
        armor("seed-armor-half-plate", "Plattenpanzer", "Mittelschwere Rüstung", 750, 15, addsDex = true, maxDex = 2, stealthDisadv = true, weightLb = 40.0),
        armor("seed-armor-ring-mail", "Ringpanzer", "Schwere Rüstung", 30, 14, stealthDisadv = true, weightLb = 40.0),
        armor("seed-armor-chain-mail", "Kettenpanzer", "Schwere Rüstung", 75, 16, minStr = 13, stealthDisadv = true, weightLb = 55.0),
        armor("seed-armor-splint", "Schienenpanzer", "Schwere Rüstung", 200, 17, minStr = 15, stealthDisadv = true, weightLb = 60.0),
        armor("seed-armor-plate", "Ritterrüstung", "Schwere Rüstung", 1500, 18, minStr = 15, stealthDisadv = true, weightLb = 65.0),
        armor("seed-shield", "Schild", "Schild", 10, 2, isShield = true, weightLb = 6.0),

        // 10 Simple Melee Weapons from Items_dnd.txt (Wurfspeer accurate to PHB)
        weapon("seed-wpn-handaxe", "Beil", 5, ItemCurrency.GP, 6, DamageType.SLASHING, 2.0, 6, 18, listOf("Leicht", "Wurfwaffe")),
        weapon("seed-wpn-dagger", "Dolch", 2, ItemCurrency.GP, 4, DamageType.PIERCING, 1.0, 6, 18, listOf("Finesse", "Leicht", "Wurfwaffe")),
        weapon("seed-wpn-light-hammer", "Leichter Hammer", 2, ItemCurrency.GP, 4, DamageType.BLUDGEONING, 2.0, 6, 18, listOf("Leicht", "Wurfwaffe")),
        weapon("seed-wpn-quarterstaff", "Kampfstab", 2, ItemCurrency.SP, 6, DamageType.BLUDGEONING, 4.0, properties = listOf("Vielseitig"), versatileSides = 8),
        weapon("seed-wpn-club", "Knüppel", 1, ItemCurrency.SP, 4, DamageType.BLUDGEONING, 2.0, properties = listOf("Leicht")),
        weapon("seed-wpn-sickle", "Sichel", 1, ItemCurrency.GP, 4, DamageType.SLASHING, 2.0, properties = listOf("Leicht")),
        weapon("seed-wpn-spear", "Speer", 1, ItemCurrency.GP, 6, DamageType.PIERCING, 3.0, 9, 36, listOf("Wurfwaffe")),
        weapon("seed-wpn-mace", "Streitkolben", 5, ItemCurrency.GP, 6, DamageType.BLUDGEONING, 4.0),
        weapon("seed-wpn-javelin", "Wurfspeer", 5, ItemCurrency.SP, 6, DamageType.PIERCING, 2.0, 9, 36, listOf("Wurfwaffe")),
        weapon("seed-wpn-greatclub", "Zweihandknüppel", 2, ItemCurrency.SP, 8, DamageType.BLUDGEONING, 10.0, properties = listOf("Zweihändig")),

        // 3 Modular examples
        ItemRecord(
            id = "seed-item-flametongue",
            name = "Flammenzunge (Langschwert)",
            category = ItemCategory.WEAPON,
            subCategory = "Kriegswaffe",
            rarity = ItemRarity.RARE,
            isMagical = true,
            requiresAttunement = true,
            weightLb = 3.0,
            tags = listOf("Magisch", "Feuer", "Beispiel"),
            weaponStats = WeaponStats(
                damage = DamageProfile(
                    listOf(
                        DamageComponent(dice = listOf(DiceTerm(1, 8)), type = DamageType.SLASHING),
                        DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.FIRE),
                    )
                ),
                versatileDamage = DamageProfile(
                    listOf(
                        DamageComponent(dice = listOf(DiceTerm(1, 10)), type = DamageType.SLASHING),
                        DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.FIRE),
                    )
                ),
                properties = listOf("Vielseitig"),
            ),
            description = "Mit einer Bonusaktion kannst du ein Befehlswort sprechen, wodurch Flammen aus der Klinge schlagen und 12 m helles Licht spenden.",
            dmNotes = "Befehlswort: Ignis. Zündet brennbare Gegenstände in der Nähe bei Kritischem Fehlschlag.",
            source = "Beispiel",
        ),
        ItemRecord(
            id = "seed-item-healing-potion",
            name = "Heiltrank",
            category = ItemCategory.CONSUMABLE,
            subCategory = "Trank",
            rarity = ItemRarity.COMMON,
            isMagical = true,
            cost = ItemCost(50, ItemCurrency.GP),
            weightLb = 0.5,
            tags = listOf("Heilung", "Trank", "Beispiel"),
            weaponStats = WeaponStats(
                damage = DamageProfile(
                    listOf(DamageComponent(dice = listOf(DiceTerm(2, 4)), flatBonus = 2, type = DamageType.HEALING))
                ),
            ),
            description = "Eine rote Flüssigkeit, die beim Schütteln schimmert. Trinkt man sie als Aktion, heilt man 2W4 + 2 Trefferpunkte.",
            source = "Beispiel",
        ),
        ItemRecord(
            id = "seed-item-rope",
            name = "Seil (Hanf, 15 m)",
            category = ItemCategory.GEAR,
            subCategory = "Abenteuerausrüstung",
            rarity = ItemRarity.COMMON,
            cost = ItemCost(1, ItemCurrency.GP),
            weightLb = 10.0,
            tags = listOf("Ausrüstung", "Beispiel"),
            description = "Ein robustes 15 m langes Hanfseil mit 2 Trefferpunkten. Kann mit einem Stärke-Wurf (SG 17) zerrissen werden.",
            source = "Beispiel",
        ),
    )

    fun seedDefaultItemsIfNeeded(db: AppDatabase, markerFile: File) {
        if (markerFile.exists()) return
        val existingCount = db.itemQueries.selectAll().executeAsList().size
        if (existingCount == 0) {
            db.transaction {
                examples.forEach { db.insertItemRecord(it) }
            }
        }
        markerFile.parentFile?.mkdirs()
        markerFile.writeTextAtomically("seeded\n")
    }

    const val CYBERPUNK_SEED_MARKER_NAME = ".cyberpunk-items-seeded"

    val cyberpunkExamples: List<ItemRecord> = listOf(
        ItemRecord(
            id = "seed-cp-item-cyberdeck",
            name = "NetWatch Netdriver Mk.5",
            category = ItemCategory.MAGIC_ITEM,
            categoryId = "CYBERWARE",
            rarity = ItemRarity.LEGENDARY,
            isMagical = true,
            cost = ItemCost(listOf(CurrencyAmount(25000.0, "EDDIE"))),
            weightLb = 0.2,
            tags = listOf("Cyberware", "Netrunner", "Cyberpunk"),
            description = "Militärisches Cyberdeck mit erhöhter RAM-Kapazität und verbessertem Quickhack-Upload.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        ItemRecord(
            id = "seed-cp-item-smart-pistol",
            name = "Arasaka Smart-Pistole",
            category = ItemCategory.WEAPON,
            rarity = ItemRarity.RARE,
            cost = ItemCost(listOf(CurrencyAmount(4200.0, "EDDIE"))),
            weightLb = 1.1,
            tags = listOf("Smart", "Waffe", "Cyberpunk"),
            weaponStats = WeaponStats(
                damage = DamageProfile(listOf(DamageComponent(dice = listOf(DiceTerm(2, 6)), type = DamageType.PIERCING))),
                normalRangeMeters = 25,
                longRangeMeters = 60,
                properties = listOf("Smart", "Munition"),
            ),
            description = "Selbstzielende Mikroraketen-Pistole mit Smart-Link-Integration.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        ItemRecord(
            id = "seed-cp-item-monowire",
            name = "Monodraht",
            category = ItemCategory.WEAPON,
            rarity = ItemRarity.VERY_RARE,
            cost = ItemCost(listOf(CurrencyAmount(8500.0, "EDDIE"))),
            weightLb = 0.4,
            tags = listOf("Nahkampf", "Cyberware", "Cyberpunk"),
            weaponStats = WeaponStats(
                damage = DamageProfile(listOf(DamageComponent(dice = listOf(DiceTerm(2, 8)), type = DamageType.SLASHING))),
                properties = listOf("Finesse", "Thermisch"),
            ),
            description = "Hauchdünne, rasiermesserscharfe Faser in den Handgelenken mit hoher Reichweite.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        ItemRecord(
            id = "seed-cp-item-subdermal-armor",
            name = "Subdermale Panzerung",
            category = ItemCategory.ARMOR,
            rarity = ItemRarity.RARE,
            cost = ItemCost(listOf(CurrencyAmount(6000.0, "EDDIE"))),
            weightLb = 0.0,
            tags = listOf("Cyberware", "Panzerung", "Cyberpunk"),
            armorStats = ArmorStats(baseAc = 15, addsDex = false),
            description = "Ballistisches Geflecht direkt unter der Haut für unauffälligen Schutz.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
        ItemRecord(
            id = "seed-cp-item-maxdoc",
            name = "MaxDoc Mk.3",
            category = ItemCategory.CONSUMABLE,
            rarity = ItemRarity.UNCOMMON,
            cost = ItemCost(listOf(CurrencyAmount(150.0, "EDDIE"))),
            weightLb = 0.1,
            tags = listOf("Heilung", "Stim", "Cyberpunk"),
            description = "Sofort wirkender Nano-Inhalator, der Gewebe stabilisiert und Schmerzen betäubt.",
            source = "Cyberpunk Starterpack",
            systemPack = "cyberpunk",
        ),
    )

    fun seedCyberpunkPackIfNeeded(db: AppDatabase, markerFile: File) {
        if (markerFile.exists()) return
        val existingIds = db.itemQueries.selectAll().executeAsList().map { it.id }.toSet()
        val missing = cyberpunkExamples.filter { it.id !in existingIds }
        if (missing.isNotEmpty()) {
            db.transaction {
                missing.forEach { db.insertItemRecord(it) }
            }
        }
        markerFile.parentFile?.mkdirs()
        markerFile.writeTextAtomically("seeded\n")
    }
}
