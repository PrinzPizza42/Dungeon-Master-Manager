package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemEditorDialog(
    initialItem: ItemRecord?,
    initialIsGlobal: Boolean,
    allowScopeChange: Boolean,
    projectPath: String? = null,
    onSave: (ItemRecord, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val its = strings.items
    val cs = strings.compendium
    val worldSettings = de.luca.dungeon_master_manager.data.LocalWorldSettings.current
    val activeCategories = remember(worldSettings) { worldSettings.activeItemCategories() }
    val activeRarities = remember(worldSettings) { worldSettings.activeItemRarities() }
    val availableCurrencies = remember(worldSettings) { worldSettings.currencies }
    val defaultCurId = remember(worldSettings) { worldSettings.resolvedDefaultCurrencyId() }
    val isNew = initialItem == null

    var name by remember { mutableStateOf(initialItem?.name.orEmpty()) }
    var category by remember { mutableStateOf(initialItem?.category ?: ItemCategory.GEAR) }
    var subCategory by remember { mutableStateOf(initialItem?.subCategory.orEmpty()) }
    var rarity by remember { mutableStateOf(initialItem?.rarity ?: ItemRarity.COMMON) }
    var isMagical by remember { mutableStateOf(initialItem?.isMagical ?: false) }
    var requiresAttunement by remember { mutableStateOf(initialItem?.requiresAttunement ?: false) }
    var attunementRequirement by remember { mutableStateOf(initialItem?.attunementRequirement.orEmpty()) }
    var costRows by remember {
        mutableStateOf(
            initialItem?.cost?.entries?.takeIf { it.isNotEmpty() }?.map { entry ->
                val text = if (entry.amount % 1.0 == 0.0) entry.amount.toLong().toString()
                else entry.amount.toString().replace('.', ',')
                text to entry.currencyId
            } ?: listOf("" to defaultCurId)
        )
    }
    var weightText by remember { mutableStateOf(initialItem?.weightLb?.toString().orEmpty()) }
    var tagsText by remember { mutableStateOf(initialItem?.tags?.joinToString(", ").orEmpty()) }
    var description by remember { mutableStateOf(initialItem?.description.orEmpty()) }
    var hiddenEffectDescription by remember { mutableStateOf(initialItem?.hiddenEffectDescription.orEmpty()) }
    var dmNotes by remember { mutableStateOf(initialItem?.dmNotes.orEmpty()) }
    var source by remember { mutableStateOf(initialItem?.source.orEmpty()) }
    var imageFilePath by remember { mutableStateOf(initialItem?.imageFilePath) }
    var saveToGlobal by remember { mutableStateOf(initialIsGlobal) }

    // Modular Weapon block
    var hasWeaponStats by remember { mutableStateOf(initialItem?.weaponStats != null || (isNew && category == ItemCategory.WEAPON)) }
    var weaponDamage by remember { mutableStateOf(initialItem?.weaponStats?.damage ?: DamageProfile.Empty) }
    var versatileDamage by remember { mutableStateOf(initialItem?.weaponStats?.versatileDamage ?: DamageProfile.Empty) }
    var showVersatile by remember { mutableStateOf(initialItem?.weaponStats?.versatileDamage?.isEmpty() == false) }
    var attackBonusText by remember { mutableStateOf(initialItem?.weaponStats?.attackBonus?.takeIf { it != 0 }?.toString().orEmpty()) }
    var normalRangeText by remember { mutableStateOf(initialItem?.weaponStats?.normalRangeMeters?.toString().orEmpty()) }
    var longRangeText by remember { mutableStateOf(initialItem?.weaponStats?.longRangeMeters?.toString().orEmpty()) }
    var weaponPropsText by remember { mutableStateOf(initialItem?.weaponStats?.properties?.joinToString(", ").orEmpty()) }

    // Modular Armor block
    var hasArmorStats by remember { mutableStateOf(initialItem?.armorStats != null) }
    var baseAcText by remember { mutableStateOf((initialItem?.armorStats?.baseAc ?: 11).toString()) }
    var isAcBonus by remember { mutableStateOf(initialItem?.armorStats?.isAcBonus ?: false) }
    var addsDex by remember { mutableStateOf(initialItem?.armorStats?.addsDex ?: false) }
    var maxDexText by remember { mutableStateOf(initialItem?.armorStats?.maxDexBonus?.toString().orEmpty()) }
    var magicAcText by remember { mutableStateOf(initialItem?.armorStats?.magicAcBonus?.takeIf { it != 0 }?.toString().orEmpty()) }
    var minStrText by remember { mutableStateOf(initialItem?.armorStats?.minStrength?.toString().orEmpty()) }
    var stealthDisadv by remember { mutableStateOf(initialItem?.armorStats?.stealthDisadvantage ?: false) }

    // Modular Consumable Effect block (potions, scrolls, elixirs)
    var hasConsumableEffect by remember {
        mutableStateOf(initialItem?.consumableEffect?.isEmpty() == false || (isNew && category == ItemCategory.CONSUMABLE))
    }
    var consumableEffect by remember { mutableStateOf(initialItem?.consumableEffect ?: DamageProfile.Empty) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = GrimoireColors.ParchmentLight,
        unfocusedTextColor = GrimoireColors.ParchmentLight,
        focusedBorderColor = LocalCampaignAccent.current.primary,
        unfocusedBorderColor = GrimoireColors.BorderBronze,
        focusedLabelColor = LocalCampaignAccent.current.primary,
        unfocusedLabelColor = GrimoireColors.ParchmentMuted,
        cursorColor = LocalCampaignAccent.current.bright,
        focusedContainerColor = GrimoireColors.SurfaceLow,
        unfocusedContainerColor = GrimoireColors.SurfaceLow,
    )

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 20f,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 620.dp, max = 860.dp)
                .fillMaxWidth(0.84f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Text(
                    text = if (isNew) its.newItem.removePrefix("+ ") else its.editItem,
                    color = LocalCampaignAccent.current.bright,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                GrimoireDivider()

                val formScrollState = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(formScrollState, enabled = smoothScroll)
                            .verticalScroll(formScrollState)
                            .padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                    if (isNew && allowScopeChange) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("${strings.spells.saveTarget}:", color = GrimoireColors.ParchmentMuted, fontSize = 13.sp)
                            ExportTabChip(cs.campaign, !saveToGlobal) { saveToGlobal = false }
                            ExportTabChip(cs.global, saveToGlobal) { saveToGlobal = true }
                        }
                    }

                    CompendiumImagePicker(
                        imageFilePath = imageFilePath,
                        kind = CompendiumImageKind.ITEM,
                        isGlobal = saveToGlobal,
                        projectPath = projectPath,
                        baseName = name.ifBlank { "item" },
                        onImageChanged = { imageFilePath = it },
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(strings.common.name) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )

                        var catMenu by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(
                                onClick = { catMenu = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = GrimoireColors.ParchmentLight,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text(its.categoryName(category), color = GrimoireColors.ParchmentLight)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = its.category, tint = GrimoireColors.ParchmentMuted)
                            }
                            DropdownMenu(
                                expanded = catMenu,
                                onDismissRequest = { catMenu = false },
                                modifier = Modifier.background(GrimoireColors.SurfaceCard),
                            ) {
                                activeCategories.forEach { catDef ->
                                    val catEnum = catDef.builtIn ?: ItemCategory.OTHER
                                    DropdownMenuItem(
                                        text = { Text("${catDef.icon} ${catDef.name}", color = GrimoireColors.ParchmentLight) },
                                        onClick = {
                                            category = catEnum
                                            if (catDef.defaultHasWeaponStats && !hasWeaponStats) hasWeaponStats = true
                                            if (catDef.defaultHasArmorStats && !hasArmorStats) {
                                                hasArmorStats = true
                                                if (catEnum == ItemCategory.SHIELD) isAcBonus = true
                                            }
                                            if (catEnum == ItemCategory.CONSUMABLE && !hasConsumableEffect) {
                                                hasConsumableEffect = true
                                            }
                                            catMenu = false
                                        },
                                    )
                                }
                            }
                        }

                        var rarMenu by remember { mutableStateOf(false) }
                        Box {
                            val rColor = itemRarityColor(rarity)
                            OutlinedButton(
                                onClick = { rarMenu = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = rColor,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, rColor.copy(alpha = 0.6f)),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text(its.rarityName(rarity), color = rColor)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = its.rarity, tint = rColor)
                            }
                            DropdownMenu(
                                expanded = rarMenu,
                                onDismissRequest = { rarMenu = false },
                                modifier = Modifier.background(GrimoireColors.SurfaceCard),
                            ) {
                                activeRarities.forEach { rarDef ->
                                    val rEnum = rarDef.builtIn ?: ItemRarity.COMMON
                                    val rCol = de.luca.dungeon_master_manager.parseHexColor(rarDef.colorHex) ?: itemRarityColor(rEnum)
                                    DropdownMenuItem(
                                        text = { Text(rarDef.name, color = rCol) },
                                        onClick = {
                                            rarity = rEnum
                                            rarMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = subCategory,
                            onValueChange = { subCategory = it },
                            label = { Text(its.subCategory) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                            costRows.forEachIndexed { idx, (amountText, currencyId) ->
                                val curDef = availableCurrencies.firstOrNull { it.id.equals(currencyId, ignoreCase = true) }
                                val allowDec = curDef?.allowDecimals ?: true
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedTextField(
                                        value = amountText,
                                        onValueChange = { raw ->
                                            val filtered = raw.filter { ch ->
                                                ch.isDigit() || (allowDec && (ch == ',' || ch == '.'))
                                            }
                                            costRows = costRows.toMutableList().also { it[idx] = filtered to currencyId }
                                        },
                                        label = { Text(its.cost) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(110.dp),
                                    )
                                    var curMenu by remember(idx) { mutableStateOf(false) }
                                    Box {
                                        OutlinedButton(
                                            onClick = { curMenu = true },
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = GrimoireColors.ParchmentLight,
                                                disabledContentColor = GrimoireColors.ParchmentDim,
                                            ),
                                            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                                            modifier = Modifier.padding(top = 6.dp),
                                        ) {
                                            Text(worldSettings.currencyLabel(currencyId), color = GrimoireColors.ParchmentLight)
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = its.currency, tint = GrimoireColors.ParchmentMuted)
                                        }
                                        DropdownMenu(
                                            expanded = curMenu,
                                            onDismissRequest = { curMenu = false },
                                            modifier = Modifier.background(GrimoireColors.SurfaceCard),
                                        ) {
                                            availableCurrencies.forEach { cur ->
                                                DropdownMenuItem(
                                                    text = { Text("${cur.name} (${cur.shortLabel})", color = GrimoireColors.ParchmentLight) },
                                                    onClick = {
                                                        costRows = costRows.toMutableList().also { it[idx] = amountText to cur.id }
                                                        curMenu = false
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    if (costRows.size > 1) {
                                        TextButton(
                                            onClick = { costRows = costRows.toMutableList().also { it.removeAt(idx) } },
                                            colors = ButtonDefaults.textButtonColors(
                                                contentColor = GrimoireColors.CrimsonError,
                                                disabledContentColor = GrimoireColors.ParchmentDim,
                                            ),
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text("×", color = GrimoireColors.CrimsonError, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TextButton(
                                    onClick = {
                                        val nextCurId = availableCurrencies.firstOrNull {
                                            it.id.equals("CP", ignoreCase = true) && costRows.none { r -> r.second.equals(it.id, ignoreCase = true) }
                                        }?.id ?: availableCurrencies.firstOrNull { c ->
                                            costRows.none { r -> r.second.equals(c.id, ignoreCase = true) }
                                        }?.id ?: defaultCurId
                                        costRows = costRows + ("" to nextCurId)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = LocalCampaignAccent.current.primary,
                                        disabledContentColor = GrimoireColors.ParchmentDim,
                                    ),
                                ) {
                                    Text(cs.addCurrency, color = LocalCampaignAccent.current.primary, fontSize = 11.sp)
                                }
                                val previewEntries = costRows.mapNotNull { (txt, curId) ->
                                    val amt = txt.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 } ?: return@mapNotNull null
                                    CurrencyAmount(amt, curId)
                                }
                                if (previewEntries.isNotEmpty()) {
                                    val rawCost = ItemCost(previewEntries)
                                    val shownCost = if (worldSettings.normalizeCurrencyDisplay) worldSettings.normalizeCost(rawCost) else rawCost
                                    Text(
                                        text = shownCost.formatEntries(strings.locale) { id ->
                                            worldSettings.currencies.firstOrNull { it.id.equals(id, ignoreCase = true) }?.name
                                                ?: worldSettings.currencyLabel(id)
                                        },
                                        color = GrimoireColors.ParchmentMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = weightText,
                            onValueChange = { weightText = it },
                            label = { Text("${its.sortWeight} (${worldSettings.weightUnit})") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.width(110.dp),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        ItemCheckbox(its.magical, isMagical) { isMagical = it }
                        ItemCheckbox(its.attunement, requiresAttunement) { requiresAttunement = it }
                        if (requiresAttunement) {
                            OutlinedTextField(
                                value = attunementRequirement,
                                onValueChange = { attunementRequirement = it },
                                label = { Text(its.attunementRequirement) },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            label = { Text(its.tags) },
                            placeholder = { Text(its.tagsHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = source,
                            onValueChange = { source = it },
                            label = { Text(its.source) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(0.6f),
                        )
                    }

                    GrimoireDivider()

                    // Modular Weapon block
                    ItemCheckbox(its.enableWeaponStats, hasWeaponStats) { hasWeaponStats = it }
                    if (hasWeaponStats) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(its.weaponStats, color = LocalCampaignAccent.current.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(its.damage, color = GrimoireColors.ParchmentMuted, fontSize = 12.sp)
                            DamageProfileEditor(
                                profile = weaponDamage,
                                onProfileChange = { weaponDamage = it },
                                showScaling = true,
                            )

                            ItemCheckbox(its.versatileDamage, showVersatile) { showVersatile = it }
                            if (showVersatile) {
                                DamageProfileEditor(
                                    profile = versatileDamage,
                                    onProfileChange = { versatileDamage = it },
                                    showScaling = false,
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = attackBonusText,
                                    onValueChange = { attackBonusText = it },
                                    label = { Text(its.attackBonus) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(120.dp),
                                )
                                OutlinedTextField(
                                    value = normalRangeText,
                                    onValueChange = { normalRangeText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text(its.normalRange) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(120.dp),
                                )
                                OutlinedTextField(
                                    value = longRangeText,
                                    onValueChange = { longRangeText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text(its.longRange) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(140.dp),
                                )
                            }
                            OutlinedTextField(
                                value = weaponPropsText,
                                onValueChange = { weaponPropsText = it },
                                label = { Text(its.properties) },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (worldSettings.weaponProperties.isNotEmpty()) {
                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val currentProps = weaponPropsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                    worldSettings.weaponProperties.forEach { prop ->
                                        val isIncluded = currentProps.any { it.equals(prop, ignoreCase = true) }
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    if (isIncluded) LocalCampaignAccent.current.container else GrimoireColors.SurfaceLow,
                                                    RoundedCornerShape(12.dp),
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isIncluded) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronzeSubtle,
                                                    RoundedCornerShape(12.dp),
                                                )
                                                .clickable {
                                                    val updated = if (isIncluded) {
                                                        currentProps.filterNot { it.equals(prop, ignoreCase = true) }
                                                    } else {
                                                        currentProps + prop
                                                    }
                                                    weaponPropsText = updated.joinToString(", ")
                                                }
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = prop,
                                                color = if (isIncluded) LocalCampaignAccent.current.onContainer else GrimoireColors.ParchmentMuted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Modular Armor block
                    ItemCheckbox(its.enableArmorStats, hasArmorStats) { hasArmorStats = it }
                    if (hasArmorStats) {
                        val previewArmor = ArmorStats(
                            baseAc = baseAcText.toIntOrNull() ?: 10,
                            addsDex = addsDex,
                            maxDexBonus = maxDexText.toIntOrNull(),
                            isAcBonus = isAcBonus,
                            magicAcBonus = magicAcText.toIntOrNull() ?: 0,
                            minStrength = minStrText.toIntOrNull(),
                            stealthDisadvantage = stealthDisadv,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(its.armorStats, color = LocalCampaignAccent.current.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "${its.armorClass}: ${previewArmor.formatAc(its.dexShort, "max.")}",
                                    color = LocalCampaignAccent.current.bright,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = baseAcText,
                                    onValueChange = { baseAcText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text(its.baseAc) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(100.dp),
                                )
                                OutlinedTextField(
                                    value = magicAcText,
                                    onValueChange = { magicAcText = it },
                                    label = { Text(its.magicAcBonus) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(120.dp),
                                )
                                OutlinedTextField(
                                    value = maxDexText,
                                    onValueChange = { maxDexText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text(its.maxDexBonus) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(120.dp),
                                )
                                OutlinedTextField(
                                    value = minStrText,
                                    onValueChange = { minStrText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text(its.minStrength) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.width(110.dp),
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ItemCheckbox(its.isAcBonus, isAcBonus) { isAcBonus = it }
                                ItemCheckbox(its.addsDex, addsDex) { addsDex = it }
                                ItemCheckbox(its.stealthDisadvantage, stealthDisadv) { stealthDisadv = it }
                            }
                        }
                    }

                    GrimoireDivider()

                    // Modular Consumable Effect block
                    ItemCheckbox(its.consumableEffect, hasConsumableEffect) { hasConsumableEffect = it }
                    if (hasConsumableEffect) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(its.consumableEffect, color = LocalCampaignAccent.current.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            DamageProfileEditor(
                                profile = consumableEffect,
                                onProfileChange = { consumableEffect = it },
                                showScaling = false,
                            )
                        }
                    }

                    GrimoireDivider()

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text(its.description) },
                        placeholder = { Text(its.descriptionAppearanceHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                        minLines = 3,
                        maxLines = 8,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = hiddenEffectDescription,
                        onValueChange = { hiddenEffectDescription = it },
                        label = { Text("🧪 ${its.hiddenEffectDescription}") },
                        placeholder = { Text(its.hiddenEffectDescriptionHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 6,
                        colors = fieldColors.copy(
                            unfocusedIndicatorColor = LocalCampaignAccent.current.primary.copy(alpha = 0.5f),
                            focusedIndicatorColor = LocalCampaignAccent.current.primary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = dmNotes,
                        onValueChange = { dmNotes = it },
                        label = { Text("🔒 ${its.dmNotes}") },
                        placeholder = { Text(its.dmNotesHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                        minLines = 2,
                        maxLines = 5,
                        colors = fieldColors.copy(
                            unfocusedIndicatorColor = GrimoireColors.CrimsonError.copy(alpha = 0.5f),
                            focusedIndicatorColor = GrimoireColors.CrimsonError,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(formScrollState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }

                GrimoireDivider()
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.ParchmentMuted,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                    }
                    val canSave = name.isNotBlank()
                    Button(
                        enabled = canSave,
                        onClick = {
                            val parsedCost = costRows.mapNotNull { (txt, curId) ->
                                val amt = txt.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 } ?: return@mapNotNull null
                                CurrencyAmount(amt, curId)
                            }.takeIf { it.isNotEmpty() }?.let { ItemCost(it) }
                            val parsedWeight = weightText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 }
                            val weaponStats = if (hasWeaponStats) {
                                WeaponStats(
                                    damage = weaponDamage.normalize(),
                                    versatileDamage = if (showVersatile && !versatileDamage.isEmpty()) versatileDamage.normalize() else null,
                                    attackBonus = attackBonusText.trim().toIntOrNull() ?: 0,
                                    normalRangeMeters = normalRangeText.toIntOrNull(),
                                    longRangeMeters = longRangeText.toIntOrNull(),
                                    properties = weaponPropsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                )
                            } else null
                            val armorStats = if (hasArmorStats) {
                                ArmorStats(
                                    baseAc = baseAcText.toIntOrNull() ?: 10,
                                    addsDex = addsDex,
                                    maxDexBonus = maxDexText.toIntOrNull(),
                                    isAcBonus = isAcBonus,
                                    magicAcBonus = magicAcText.toIntOrNull() ?: 0,
                                    minStrength = minStrText.toIntOrNull(),
                                    stealthDisadvantage = stealthDisadv,
                                )
                            } else null

                            val record = ItemRecord(
                                id = initialItem?.id ?: UUID.randomUUID().toString(),
                                name = name.trim(),
                                category = category,
                                subCategory = subCategory.trim().ifBlank { null },
                                rarity = rarity,
                                isMagical = isMagical,
                                requiresAttunement = requiresAttunement,
                                attunementRequirement = attunementRequirement.trim().ifBlank { null },
                                cost = parsedCost,
                                weightLb = parsedWeight,
                                tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                weaponStats = weaponStats,
                                armorStats = armorStats,
                                description = description.trim(),
                                dmNotes = dmNotes.trim().ifBlank { null },
                                source = source.trim().ifBlank { null },
                                isFavorite = initialItem?.isFavorite ?: false,
                                lastViewedAt = initialItem?.lastViewedAt ?: 0L,
                                categoryId = initialItem?.categoryId ?: category.name,
                                rarityId = initialItem?.rarityId ?: rarity.name,
                                systemPack = initialItem?.systemPack ?: "dnd5e",
                                imageFilePath = imageFilePath,
                                consumableEffect = if (hasConsumableEffect && !consumableEffect.isEmpty()) consumableEffect.normalize() else null,
                                hiddenEffectDescription = hiddenEffectDescription.trim().ifBlank { null },
                            )
                            onSave(record, saveToGlobal)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalCampaignAccent.current.primary,
                            contentColor = GrimoireColors.Background,
                            disabledContainerColor = GrimoireColors.SurfaceHover,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(
                            strings.common.save,
                            color = if (canSave) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = LocalCampaignAccent.current.primary,
                uncheckedColor = GrimoireColors.BorderBronze,
                checkmarkColor = GrimoireColors.Background,
            ),
        )
        Text(label, color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
    }
}
