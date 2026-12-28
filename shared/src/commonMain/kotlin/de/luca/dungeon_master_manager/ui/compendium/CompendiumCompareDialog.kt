package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.LocalWorldSettings
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent

@Composable
fun localizedItemComparisonLabels(): ItemComparisonLabels {
    val its = strings.items
    val isDe = strings.locale.language == "de"
    return ItemComparisonLabels(
        sectionBasic = if (isDe) "Basis" else "Basic",
        sectionArmor = its.armorStats,
        sectionWeapon = its.weaponStats,
        sectionProperties = its.properties,
        sectionDescription = its.description,
        category = its.category,
        subCategory = its.subCategory,
        rarity = its.rarity,
        cost = its.cost,
        weight = its.sortWeight,
        magical = its.magical,
        attunement = its.attunement,
        source = its.source,
        armorClass = its.armorClass,
        dexShort = its.dexShort,
        magicAcBonus = its.magicAcBonus,
        minStrength = its.minStrength,
        stealthDisadvantage = its.stealthDisadvantage,
        stealthDisadvText = if (isDe) "Nachteil" else "Disadvantage",
        stealthOkText = if (isDe) "OK" else "OK",
        damage = its.damage,
        versatileDamage = its.versatileDamage,
        attackBonus = its.attackBonus,
        range = its.normalRange,
        weaponProperties = its.properties,
        tags = its.tags,
        description = its.description,
        yes = if (isDe) "Ja" else "Yes",
        no = if (isDe) "Nein" else "No",
        avgSymbol = strings.compendium.metricAvg,
    )
}

@Composable
fun localizedSpellComparisonLabels(): SpellComparisonLabels {
    val ss = strings.spells
    val isDe = strings.locale.language == "de"
    return SpellComparisonLabels(
        sectionSpellData = if (isDe) "Zauberdaten" else "Spell Data",
        sectionDamage = ss.damageEffect,
        sectionDescription = ss.description,
        level = ss.level,
        school = ss.school,
        castingTime = ss.castingTime,
        range = ss.range,
        components = ss.components,
        duration = ss.duration,
        concentration = ss.concentration,
        ritual = ss.ritual,
        attackOrSave = ss.attackOrSave,
        classes = ss.classes,
        tags = ss.tags,
        source = ss.source,
        damage = ss.damageEffect,
        description = ss.description,
        higherLevels = ss.higherLevels,
        yes = if (isDe) "Ja" else "Yes",
        no = if (isDe) "Nein" else "No",
        avgSymbol = strings.compendium.metricAvg,
    )
}

@Composable
fun SpellCompareDialog(
    left: SpellEntry,
    right: SpellEntry,
    onDismiss: () -> Unit,
) {
    val worldSettings = LocalWorldSettings.current
    val ss = strings.spells
    val ds = strings.damage
    val labels = localizedSpellComparisonLabels()
    var baselineKey by remember { mutableStateOf("${left.isGlobal}:${left.spell.id}") }
    var onlyDifferences by remember { mutableStateOf(false) }
    var evalMode by remember { mutableStateOf(ComparisonEvalMode.BETTER_WORSE) }

    val matrix = remember(left, right, baselineKey, evalMode, worldSettings, strings.locale) {
        buildSpellComparisonMatrix(
            entries = listOf(left, right),
            baselineKey = baselineKey,
            worldSettings = worldSettings,
            evalMode = evalMode,
            locale = strings.locale,
            labels = labels,
            dieLetter = ds.dieLetter,
            levelLabel = { ss.levelLabel(it) },
            schoolLabel = { ss.schoolName(it.school) },
            damageTypeLabel = { t, c -> c ?: ds.typeName(t) },
        )
    }

    ComparisonOverlayShell(onDismiss = onDismiss) {
        CompendiumCompareMatrixContent(
            matrix = matrix,
            onlyDifferences = onlyDifferences,
            onOnlyDifferencesChange = { onlyDifferences = it },
            evalMode = evalMode,
            onEvalModeChange = { evalMode = it },
            dexModifier = 2,
            onDexModifierChange = {},
            onSelectBaseline = { baselineKey = it },
        )
    }
}

@Composable
fun ItemCompareDialog(
    left: ItemEntry,
    right: ItemEntry,
    onDismiss: () -> Unit,
) {
    val worldSettings = LocalWorldSettings.current
    val its = strings.items
    val ds = strings.damage
    val labels = localizedItemComparisonLabels()
    var baselineKey by remember { mutableStateOf("${left.isGlobal}:${left.item.id}") }
    var onlyDifferences by remember { mutableStateOf(false) }
    var evalMode by remember { mutableStateOf(ComparisonEvalMode.BETTER_WORSE) }
    var dexModifier by remember { mutableStateOf(2) }

    val matrix = remember(left, right, baselineKey, evalMode, dexModifier, worldSettings, strings.locale) {
        buildItemComparisonMatrix(
            entries = listOf(left, right),
            baselineKey = baselineKey,
            worldSettings = worldSettings,
            evalMode = evalMode,
            dexModifier = dexModifier,
            locale = strings.locale,
            labels = labels,
            dieLetter = ds.dieLetter,
            categoryLabel = { its.categoryName(it.category) },
            rarityLabel = { its.rarityName(it.rarity) },
            damageTypeLabel = { t, c -> c ?: ds.typeName(t) },
        )
    }

    ComparisonOverlayShell(onDismiss = onDismiss) {
        CompendiumCompareMatrixContent(
            matrix = matrix,
            onlyDifferences = onlyDifferences,
            onOnlyDifferencesChange = { onlyDifferences = it },
            evalMode = evalMode,
            onEvalModeChange = { evalMode = it },
            dexModifier = dexModifier,
            onDexModifierChange = { dexModifier = it },
            onSelectBaseline = { baselineKey = it },
        )
    }
}

@Composable
fun ItemComparisonOverlay(
    projectPath: String?,
    allEntries: List<ItemEntry>,
    onEditEntry: (ItemEntry) -> Unit,
    onOpenItemPopout: ((ItemEntry) -> Unit)? = null,
    onCreateEntityFromItem: ((ItemEntry) -> Unit)? = null,
    onOpenAsWindow: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val worldSettings = LocalWorldSettings.current
    val its = strings.items
    val cs = strings.compendium
    val ds = strings.damage
    val labels = localizedItemComparisonLabels()
    val clipboard = LocalClipboardManager.current
    val state by CompendiumComparisonStore.stateFor(projectPath, CompendiumCompareKind.ITEM).collectAsState()

    val byKey = remember(allEntries) { allEntries.associateBy { CompendiumEntryKey(it.isGlobal, it.item.id) } }
    val comparedEntries = remember(state.keys, byKey) { state.keys.mapNotNull { byKey[it] } }
    val similar = remember(comparedEntries, allEntries) {
        suggestSimilarItems(comparedEntries, allEntries, limit = 8).map { e ->
            ComparisonCandidate(
                key = CompendiumEntryKey(e.isGlobal, e.item.id),
                title = e.item.name,
                subtitle = "${its.categoryName(e.item.category)} · ${its.rarityName(e.item.rarity)}",
            )
        }
    }
    val remainingCandidates = remember(state.keys, allEntries) {
        val currentSet = state.keys.toSet()
        allEntries
            .filter { CompendiumEntryKey(it.isGlobal, it.item.id) !in currentSet }
            .map { e ->
                ComparisonCandidate(
                    key = CompendiumEntryKey(e.isGlobal, e.item.id),
                    title = e.item.name,
                    subtitle = "${its.categoryName(e.item.category)} · ${its.rarityName(e.item.rarity)}",
                )
            }
    }

    val matrix = remember(comparedEntries, state.baselineKey, state.evalMode, state.dexModifier, worldSettings, strings.locale) {
        buildItemComparisonMatrix(
            entries = comparedEntries,
            baselineKey = state.resolvedBaseline()?.encoded,
            worldSettings = worldSettings,
            evalMode = state.evalMode,
            dexModifier = state.dexModifier,
            locale = strings.locale,
            labels = labels,
            dieLetter = ds.dieLetter,
            categoryLabel = { its.categoryName(it.category) },
            rarityLabel = { its.rarityName(it.rarity) },
            damageTypeLabel = { t, c -> c ?: ds.typeName(t) },
        )
    }

    ComparisonOverlayShell(onDismiss = onDismiss) {
        CompendiumCompareMatrixContent(
            matrix = matrix,
            onlyDifferences = state.onlyDifferences,
            onOnlyDifferencesChange = { CompendiumComparisonStore.setOnlyDifferences(projectPath, CompendiumCompareKind.ITEM, it) },
            evalMode = state.evalMode,
            onEvalModeChange = { CompendiumComparisonStore.setEvalMode(projectPath, CompendiumCompareKind.ITEM, it) },
            dexModifier = state.dexModifier,
            onDexModifierChange = { CompendiumComparisonStore.setDexModifier(projectPath, CompendiumCompareKind.ITEM, it) },
            onSelectBaseline = { encoded ->
                state.keys.firstOrNull { it.encoded == encoded }?.let {
                    CompendiumComparisonStore.setBaseline(projectPath, CompendiumCompareKind.ITEM, it)
                }
            },
            onMoveColumn = { from, to -> CompendiumComparisonStore.move(projectPath, CompendiumCompareKind.ITEM, from, to) },
            onRemoveColumn = { encoded ->
                state.keys.firstOrNull { it.encoded == encoded }?.let {
                    CompendiumComparisonStore.remove(projectPath, CompendiumCompareKind.ITEM, it)
                }
            },
            columnActions = { encoded ->
                val entry = comparedEntries.firstOrNull { "${it.isGlobal}:${it.item.id}" == encoded } ?: return@CompendiumCompareMatrixContent emptyList()
                buildList {
                    if (onOpenItemPopout != null) {
                        add(ComparisonColumnAction(strings.common.openAsWindow) { onOpenItemPopout(entry) })
                    }
                    add(ComparisonColumnAction(strings.common.edit) { onEditEntry(entry) })
                    add(
                        ComparisonColumnAction(cs.copyAsMarkdown) {
                            val card = entry.item.toExportableCard(
                                useGerman = strings.locale.language == "de",
                                includeDmNotes = false,
                                dieLetter = ds.dieLetter,
                                damageTypeLabel = { t, c -> c ?: ds.typeName(t) },
                                scalingLabel = { ds.scalingName(it) },
                                categoryLabel = { its.categoryName(it) },
                                rarityLabel = { its.rarityName(it) },
                                currencyLabel = { its.currencyName(it) },
                            )
                            clipboard.setText(AnnotatedString(formatCardsAsText(listOf(card), TextExportFormat.MARKDOWN)))
                            NotificationCenter.success(cs.copiedToClipboard)
                        }
                    )
                    if (onCreateEntityFromItem != null) {
                        add(ComparisonColumnAction(cs.createAsEntity) { onCreateEntityFromItem(entry) })
                    }
                }
            },
            similarCandidates = similar,
            allCandidates = remainingCandidates,
            onAddCandidate = { key -> CompendiumComparisonStore.add(projectPath, CompendiumCompareKind.ITEM, key) },
            onOpenAsWindow = onOpenAsWindow?.let { cb ->
                {
                    onDismiss()
                    cb()
                }
            },
            projectPath = projectPath,
        )
    }
}

@Composable
fun SpellComparisonOverlay(
    projectPath: String?,
    allEntries: List<SpellEntry>,
    onEditEntry: (SpellEntry) -> Unit,
    onOpenSpellPopout: ((SpellEntry) -> Unit)? = null,
    onOpenAsWindow: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val worldSettings = LocalWorldSettings.current
    val ss = strings.spells
    val cs = strings.compendium
    val ds = strings.damage
    val labels = localizedSpellComparisonLabels()
    val clipboard = LocalClipboardManager.current
    val state by CompendiumComparisonStore.stateFor(projectPath, CompendiumCompareKind.SPELL).collectAsState()

    val byKey = remember(allEntries) { allEntries.associateBy { CompendiumEntryKey(it.isGlobal, it.spell.id) } }
    val comparedEntries = remember(state.keys, byKey) { state.keys.mapNotNull { byKey[it] } }
    val similar = remember(comparedEntries, allEntries) {
        suggestSimilarSpells(comparedEntries, allEntries, limit = 8).map { e ->
            ComparisonCandidate(
                key = CompendiumEntryKey(e.isGlobal, e.spell.id),
                title = e.spell.name,
                subtitle = "${ss.levelLabel(e.spell.level)} · ${ss.schoolName(e.spell.school)}",
            )
        }
    }
    val remainingCandidates = remember(state.keys, allEntries) {
        val currentSet = state.keys.toSet()
        allEntries
            .filter { CompendiumEntryKey(it.isGlobal, it.spell.id) !in currentSet }
            .map { e ->
                ComparisonCandidate(
                    key = CompendiumEntryKey(e.isGlobal, e.spell.id),
                    title = e.spell.name,
                    subtitle = "${ss.levelLabel(e.spell.level)} · ${ss.schoolName(e.spell.school)}",
                )
            }
    }

    val matrix = remember(comparedEntries, state.baselineKey, state.evalMode, worldSettings, strings.locale) {
        buildSpellComparisonMatrix(
            entries = comparedEntries,
            baselineKey = state.resolvedBaseline()?.encoded,
            worldSettings = worldSettings,
            evalMode = state.evalMode,
            locale = strings.locale,
            labels = labels,
            dieLetter = ds.dieLetter,
            levelLabel = { ss.levelLabel(it) },
            schoolLabel = { ss.schoolName(it.school) },
            damageTypeLabel = { t, c -> c ?: ds.typeName(t) },
        )
    }

    ComparisonOverlayShell(onDismiss = onDismiss) {
        CompendiumCompareMatrixContent(
            matrix = matrix,
            onlyDifferences = state.onlyDifferences,
            onOnlyDifferencesChange = { CompendiumComparisonStore.setOnlyDifferences(projectPath, CompendiumCompareKind.SPELL, it) },
            evalMode = state.evalMode,
            onEvalModeChange = { CompendiumComparisonStore.setEvalMode(projectPath, CompendiumCompareKind.SPELL, it) },
            dexModifier = state.dexModifier,
            onDexModifierChange = {},
            onSelectBaseline = { encoded ->
                state.keys.firstOrNull { it.encoded == encoded }?.let {
                    CompendiumComparisonStore.setBaseline(projectPath, CompendiumCompareKind.SPELL, it)
                }
            },
            onMoveColumn = { from, to -> CompendiumComparisonStore.move(projectPath, CompendiumCompareKind.SPELL, from, to) },
            onRemoveColumn = { encoded ->
                state.keys.firstOrNull { it.encoded == encoded }?.let {
                    CompendiumComparisonStore.remove(projectPath, CompendiumCompareKind.SPELL, it)
                }
            },
            columnActions = { encoded ->
                val entry = comparedEntries.firstOrNull { "${it.isGlobal}:${it.spell.id}" == encoded } ?: return@CompendiumCompareMatrixContent emptyList()
                buildList {
                    if (onOpenSpellPopout != null) {
                        add(ComparisonColumnAction(strings.common.openAsWindow) { onOpenSpellPopout(entry) })
                    }
                    add(ComparisonColumnAction(strings.common.edit) { onEditEntry(entry) })
                    add(
                        ComparisonColumnAction(cs.copyAsMarkdown) {
                            val card = entry.spell.toExportableCard(
                                useGerman = strings.locale.language == "de",
                                dieLetter = ds.dieLetter,
                                damageTypeLabel = { t, c -> c ?: ds.typeName(t) },
                                scalingLabel = { ds.scalingName(it) },
                                schoolLabel = { ss.schoolName(it) },
                            )
                            clipboard.setText(AnnotatedString(formatCardsAsText(listOf(card), TextExportFormat.MARKDOWN)))
                            NotificationCenter.success(cs.copiedToClipboard)
                        }
                    )
                }
            },
            similarCandidates = similar,
            allCandidates = remainingCandidates,
            onAddCandidate = { key -> CompendiumComparisonStore.add(projectPath, CompendiumCompareKind.SPELL, key) },
            onOpenAsWindow = onOpenAsWindow?.let { cb ->
                {
                    onDismiss()
                    cb()
                }
            },
            projectPath = projectPath,
        )
    }
}

@Composable
private fun ComparisonOverlayShell(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = strings.compendium
    GrimoireModalOverlay(onDismissRequest = onDismiss, zIndex = 24f) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.90f)
                .shadow(24.dp, RoundedCornerShape(10.dp)),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = cs.compareTitle,
                        color = LocalCampaignAccent.current.bright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.ParchmentMuted,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(strings.common.close, color = GrimoireColors.ParchmentMuted)
                    }
                }
                content()
            }
        }
    }
}
