package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.parseHexColor
import de.luca.dungeon_master_manager.ui.components.GrimoireTitleBar
import de.luca.dungeon_master_manager.ui.components.rememberItemViewModel
import de.luca.dungeon_master_manager.ui.components.rememberSpellViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import java.awt.Window
import java.io.File

@Composable
fun ComparisonPopoutScreen(
    request: ComparisonPopoutRequest,
    onClose: () -> Unit,
    window: Window? = null,
    windowState: WindowState? = null,
    title: String = strings.compendium.compareTitle,
    onOpenItemPopout: ((ItemPopoutRequest) -> Unit)? = null,
    onOpenSpellPopout: ((SpellPopoutRequest) -> Unit)? = null,
) {
    val projectPathOrNull = request.projectPath.ifBlank { null }
    var worldSettings by remember(request.projectPath) { mutableStateOf(WorldPresets.dnd5e()) }
    LaunchedEffect(request.projectPath) {
        if (request.projectPath.isNotBlank()) {
            val loaded = ProjectRepository().loadProjectConfig(request.projectPath)?.effectiveWorldSettings()
            if (loaded != null) worldSettings = loaded
        }
    }
    val parsedAccent = remember(worldSettings.accentColorHex) {
        worldSettings.accentColorHex?.let { parseHexColor(it) }
    }

    GrimoireTheme(accentColor = parsedAccent) {
        CompositionLocalProvider(LocalWorldSettings provides worldSettings) {
            val storeState by CompendiumComparisonStore.stateFor(projectPathOrNull, request.kind).collectAsState()
            var syncWithList by remember { mutableStateOf(true) }
            var detachedState by remember { mutableStateOf(storeState) }

            val activeState = if (syncWithList) storeState else detachedState

            fun updateState(
                storeAction: () -> Unit,
                localTransform: (ComparisonListState) -> ComparisonListState,
            ) {
                if (syncWithList) {
                    storeAction()
                } else {
                    detachedState = localTransform(detachedState)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(GrimoireColors.Background),
            ) {
                if (window != null && windowState != null) {
                    GrimoireTitleBar(
                        window = window,
                        title = title,
                        windowState = windowState,
                        onCloseRequest = onClose,
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
                    when (request.kind) {
                        CompendiumCompareKind.ITEM -> {
                            ItemComparisonPopoutBody(
                                projectPath = projectPathOrNull,
                                isGlobalOnly = request.isGlobalOnly,
                                state = activeState,
                                syncWithList = syncWithList,
                                onSyncWithListChange = { next ->
                                    if (!next) detachedState = storeState
                                    syncWithList = next
                                },
                                onOnlyDifferencesChange = { v ->
                                    updateState(
                                        { CompendiumComparisonStore.setOnlyDifferences(projectPathOrNull, CompendiumCompareKind.ITEM, v) },
                                        { it.copy(onlyDifferences = v) },
                                    )
                                },
                                onEvalModeChange = { m ->
                                    updateState(
                                        { CompendiumComparisonStore.setEvalMode(projectPathOrNull, CompendiumCompareKind.ITEM, m) },
                                        { it.copy(evalMode = m) },
                                    )
                                },
                                onDexModifierChange = { d ->
                                    val clamped = d.coerceIn(-2, 10)
                                    updateState(
                                        { CompendiumComparisonStore.setDexModifier(projectPathOrNull, CompendiumCompareKind.ITEM, clamped) },
                                        { it.copy(dexModifier = clamped) },
                                    )
                                },
                                onSelectBaseline = { key ->
                                    updateState(
                                        { CompendiumComparisonStore.setBaseline(projectPathOrNull, CompendiumCompareKind.ITEM, key) },
                                        { cur -> if (key in cur.keys) cur.copy(baselineKey = key) else cur },
                                    )
                                },
                                onMove = { from, to ->
                                    updateState(
                                        { CompendiumComparisonStore.move(projectPathOrNull, CompendiumCompareKind.ITEM, from, to) },
                                        { cur ->
                                            if (from !in cur.keys.indices || to !in cur.keys.indices) cur
                                            else {
                                                val list = cur.keys.toMutableList()
                                                val item = list.removeAt(from)
                                                list.add(to, item)
                                                cur.copy(keys = list)
                                            }
                                        },
                                    )
                                },
                                onRemove = { key ->
                                    updateState(
                                        { CompendiumComparisonStore.remove(projectPathOrNull, CompendiumCompareKind.ITEM, key) },
                                        { cur ->
                                            val next = cur.keys - key
                                            cur.copy(keys = next, baselineKey = if (cur.baselineKey == key) next.firstOrNull() else cur.baselineKey)
                                        },
                                    )
                                },
                                onAdd = { key ->
                                    updateState(
                                        { CompendiumComparisonStore.add(projectPathOrNull, CompendiumCompareKind.ITEM, key) },
                                        { cur ->
                                            if (key in cur.keys) cur
                                            else cur.copy(keys = cur.keys + key, baselineKey = cur.baselineKey ?: key)
                                        },
                                    )
                                },
                                onOpenItemPopout = onOpenItemPopout,
                            )
                        }

                        CompendiumCompareKind.SPELL -> {
                            SpellComparisonPopoutBody(
                                projectPath = projectPathOrNull,
                                isGlobalOnly = request.isGlobalOnly,
                                state = activeState,
                                syncWithList = syncWithList,
                                onSyncWithListChange = { next ->
                                    if (!next) detachedState = storeState
                                    syncWithList = next
                                },
                                onOnlyDifferencesChange = { v ->
                                    updateState(
                                        { CompendiumComparisonStore.setOnlyDifferences(projectPathOrNull, CompendiumCompareKind.SPELL, v) },
                                        { it.copy(onlyDifferences = v) },
                                    )
                                },
                                onEvalModeChange = { m ->
                                    updateState(
                                        { CompendiumComparisonStore.setEvalMode(projectPathOrNull, CompendiumCompareKind.SPELL, m) },
                                        { it.copy(evalMode = m) },
                                    )
                                },
                                onSelectBaseline = { key ->
                                    updateState(
                                        { CompendiumComparisonStore.setBaseline(projectPathOrNull, CompendiumCompareKind.SPELL, key) },
                                        { cur -> if (key in cur.keys) cur.copy(baselineKey = key) else cur },
                                    )
                                },
                                onMove = { from, to ->
                                    updateState(
                                        { CompendiumComparisonStore.move(projectPathOrNull, CompendiumCompareKind.SPELL, from, to) },
                                        { cur ->
                                            if (from !in cur.keys.indices || to !in cur.keys.indices) cur
                                            else {
                                                val list = cur.keys.toMutableList()
                                                val item = list.removeAt(from)
                                                list.add(to, item)
                                                cur.copy(keys = list)
                                            }
                                        },
                                    )
                                },
                                onRemove = { key ->
                                    updateState(
                                        { CompendiumComparisonStore.remove(projectPathOrNull, CompendiumCompareKind.SPELL, key) },
                                        { cur ->
                                            val next = cur.keys - key
                                            cur.copy(keys = next, baselineKey = if (cur.baselineKey == key) next.firstOrNull() else cur.baselineKey)
                                        },
                                    )
                                },
                                onAdd = { key ->
                                    updateState(
                                        { CompendiumComparisonStore.add(projectPathOrNull, CompendiumCompareKind.SPELL, key) },
                                        { cur ->
                                            if (key in cur.keys) cur
                                            else cur.copy(keys = cur.keys + key, baselineKey = cur.baselineKey ?: key)
                                        },
                                    )
                                },
                                onOpenSpellPopout = onOpenSpellPopout,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemComparisonPopoutBody(
    projectPath: String?,
    isGlobalOnly: Boolean,
    state: ComparisonListState,
    syncWithList: Boolean,
    onSyncWithListChange: (Boolean) -> Unit,
    onOnlyDifferencesChange: (Boolean) -> Unit,
    onEvalModeChange: (ComparisonEvalMode) -> Unit,
    onDexModifierChange: (Int) -> Unit,
    onSelectBaseline: (CompendiumEntryKey) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (CompendiumEntryKey) -> Unit,
    onAdd: (CompendiumEntryKey) -> Unit,
    onOpenItemPopout: ((ItemPopoutRequest) -> Unit)?,
) {
    val itemVm = rememberItemViewModel(projectPath)
    val projectItems by itemVm.projectItems.collectAsState()
    val globalItems by itemVm.globalItems.collectAsState()
    val worldSettings = LocalWorldSettings.current
    val its = strings.items
    val cs = strings.compendium
    val ds = strings.damage
    val labels = localizedItemComparisonLabels()
    val clipboard = LocalClipboardManager.current

    var editingEntry by remember { mutableStateOf<ItemEntry?>(null) }

    val allEntries = remember(projectItems, globalItems, isGlobalOnly, worldSettings.enabledGlobalPacks) {
        buildList {
            if (!isGlobalOnly) projectItems.forEach { add(ItemEntry(it, isGlobal = false)) }
            globalItems
                .filter { it.systemPack in worldSettings.enabledGlobalPacks }
                .forEach { add(ItemEntry(it, isGlobal = true)) }
        }
    }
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
    val remaining = remember(state.keys, allEntries) {
        val currentSet = state.keys.toSet()
        allEntries.filter { CompendiumEntryKey(it.isGlobal, it.item.id) !in currentSet }.map { e ->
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

    CompendiumCompareMatrixContent(
        matrix = matrix,
        onlyDifferences = state.onlyDifferences,
        onOnlyDifferencesChange = onOnlyDifferencesChange,
        evalMode = state.evalMode,
        onEvalModeChange = onEvalModeChange,
        dexModifier = state.dexModifier,
        onDexModifierChange = onDexModifierChange,
        onSelectBaseline = { encoded -> state.keys.firstOrNull { it.encoded == encoded }?.let(onSelectBaseline) },
        onMoveColumn = onMove,
        onRemoveColumn = { encoded -> state.keys.firstOrNull { it.encoded == encoded }?.let(onRemove) },
        columnActions = { encoded ->
            val entry = comparedEntries.firstOrNull { "${it.isGlobal}:${it.item.id}" == encoded } ?: return@CompendiumCompareMatrixContent emptyList()
            buildList {
                if (onOpenItemPopout != null) {
                    add(
                        ComparisonColumnAction(strings.common.openAsWindow) {
                            onOpenItemPopout(
                                ItemPopoutRequest(
                                    itemId = entry.item.id,
                                    itemName = entry.item.name,
                                    isGlobal = entry.isGlobal,
                                    projectPath = projectPath.orEmpty(),
                                )
                            )
                        }
                    )
                }
                add(ComparisonColumnAction(strings.common.edit) { editingEntry = entry })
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
            }
        },
        similarCandidates = similar,
        allCandidates = remaining,
        onAddCandidate = onAdd,
        syncWithList = syncWithList,
        onSyncWithListChange = onSyncWithListChange,
        projectPath = projectPath,
    )

    editingEntry?.let { entry ->
        ItemEditorDialog(
            initialItem = entry.item,
            initialIsGlobal = entry.isGlobal,
            allowScopeChange = false,
            projectPath = projectPath,
            onSave = { updated, _ ->
                itemVm.updateItem(entry.isGlobal, updated)
                editingEntry = null
            },
            onDismiss = { editingEntry = null },
        )
    }
}

@Composable
private fun SpellComparisonPopoutBody(
    projectPath: String?,
    isGlobalOnly: Boolean,
    state: ComparisonListState,
    syncWithList: Boolean,
    onSyncWithListChange: (Boolean) -> Unit,
    onOnlyDifferencesChange: (Boolean) -> Unit,
    onEvalModeChange: (ComparisonEvalMode) -> Unit,
    onSelectBaseline: (CompendiumEntryKey) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (CompendiumEntryKey) -> Unit,
    onAdd: (CompendiumEntryKey) -> Unit,
    onOpenSpellPopout: ((SpellPopoutRequest) -> Unit)?,
) {
    val spellVm = rememberSpellViewModel(projectPath)
    val projectSpells by spellVm.projectSpells.collectAsState()
    val globalSpells by spellVm.globalSpells.collectAsState()
    val worldSettings = LocalWorldSettings.current
    val ss = strings.spells
    val cs = strings.compendium
    val ds = strings.damage
    val labels = localizedSpellComparisonLabels()
    val clipboard = LocalClipboardManager.current

    var editingEntry by remember { mutableStateOf<SpellEntry?>(null) }

    val allEntries = remember(projectSpells, globalSpells, isGlobalOnly, worldSettings.enabledGlobalPacks) {
        buildList {
            if (!isGlobalOnly) projectSpells.forEach { add(SpellEntry(it, isGlobal = false)) }
            globalSpells
                .filter { it.systemPack in worldSettings.enabledGlobalPacks }
                .forEach { add(SpellEntry(it, isGlobal = true)) }
        }
    }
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
    val remaining = remember(state.keys, allEntries) {
        val currentSet = state.keys.toSet()
        allEntries.filter { CompendiumEntryKey(it.isGlobal, it.spell.id) !in currentSet }.map { e ->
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

    CompendiumCompareMatrixContent(
        matrix = matrix,
        onlyDifferences = state.onlyDifferences,
        onOnlyDifferencesChange = onOnlyDifferencesChange,
        evalMode = state.evalMode,
        onEvalModeChange = onEvalModeChange,
        dexModifier = state.dexModifier,
        onDexModifierChange = {},
        onSelectBaseline = { encoded -> state.keys.firstOrNull { it.encoded == encoded }?.let(onSelectBaseline) },
        onMoveColumn = onMove,
        onRemoveColumn = { encoded -> state.keys.firstOrNull { it.encoded == encoded }?.let(onRemove) },
        columnActions = { encoded ->
            val entry = comparedEntries.firstOrNull { "${it.isGlobal}:${it.spell.id}" == encoded } ?: return@CompendiumCompareMatrixContent emptyList()
            buildList {
                if (onOpenSpellPopout != null) {
                    add(
                        ComparisonColumnAction(strings.common.openAsWindow) {
                            onOpenSpellPopout(
                                SpellPopoutRequest(
                                    spellId = entry.spell.id,
                                    spellName = entry.spell.name,
                                    isGlobal = entry.isGlobal,
                                    projectPath = projectPath.orEmpty(),
                                )
                            )
                        }
                    )
                }
                add(ComparisonColumnAction(strings.common.edit) { editingEntry = entry })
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
        allCandidates = remaining,
        onAddCandidate = onAdd,
        syncWithList = syncWithList,
        onSyncWithListChange = onSyncWithListChange,
        projectPath = projectPath,
    )

    editingEntry?.let { entry ->
        SpellEditorDialog(
            initialSpell = entry.spell,
            initialIsGlobal = entry.isGlobal,
            allowScopeChange = false,
            projectPath = projectPath,
            onSave = { updated, _ ->
                spellVm.updateSpell(entry.isGlobal, updated)
                editingEntry = null
            },
            onDismiss = { editingEntry = null },
        )
    }
}
