package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.rememberSpellViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import kotlinx.coroutines.launch

fun spellSchoolColor(school: SpellSchool): Color = when (school) {
    SpellSchool.ABJURATION -> Color(0xFF5D92C4)
    SpellSchool.CONJURATION -> Color(0xFFD1A447)
    SpellSchool.DIVINATION -> Color(0xFF8AA8C7)
    SpellSchool.ENCHANTMENT -> Color(0xFFCC7AB8)
    SpellSchool.EVOCATION -> Color(0xFFD96443)
    SpellSchool.ILLUSION -> Color(0xFF9C7CE0)
    SpellSchool.NECROMANCY -> Color(0xFF72B07D)
    SpellSchool.TRANSMUTATION -> Color(0xFFC98B49)
    SpellSchool.CUSTOM -> GrimoireColors.GoldPrimary
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpellManagerDialog(
    projectPath: String?,
    isGlobalOnly: Boolean = false,
    onDismiss: () -> Unit,
    onOpenSpellPopout: ((SpellEntry) -> Unit)? = null,
) {
    val spellVm = rememberSpellViewModel(projectPath)
    val projectSpells by spellVm.projectSpells.collectAsState()
    val globalSpells by spellVm.globalSpells.collectAsState()
    val settings by AppSettingsRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    val ss = strings.spells
    val cs = strings.compendium

    val allEntries = remember(projectSpells, globalSpells, isGlobalOnly) {
        buildList {
            if (!isGlobalOnly) {
                projectSpells.forEach { add(SpellEntry(it, isGlobal = false)) }
            }
            globalSpells.forEach { add(SpellEntry(it, isGlobal = true)) }
        }
    }

    var filter by remember {
        mutableStateOf(
            SpellFilterState(
                scope = if (isGlobalOnly) CompendiumScopeFilter.GLOBAL else CompendiumScopeFilter.ALL
            )
        )
    }

    val filteredEntries = remember(allEntries, filter, I18n.language) {
        filterAndRankSpells(allEntries, filter, schoolLabel = { ss.schoolName(it) })
    }

    val availableClasses = remember(allEntries) {
        allEntries.flatMap { it.spell.classes }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    var selectedKey by remember { mutableStateOf<String?>(null) }
    val selectedEntry = remember(filteredEntries, selectedKey) {
        filteredEntries.firstOrNull { "${it.isGlobal}:${it.spell.id}" == selectedKey }
            ?: filteredEntries.firstOrNull()
    }

    var isMultiSelect by remember { mutableStateOf(false) }
    var multiSelectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    var editingEntry by remember { mutableStateOf<SpellEntry?>(null) }
    var showCreateEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<SpellEntry?>(null) }
    var exportEntries by remember { mutableStateOf<List<SpellEntry>?>(null) }
    var detailPopupEntry by remember { mutableStateOf<SpellEntry?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    val anySubDialogOpen = showCreateEditor || editingEntry != null || pendingDelete != null || exportEntries != null || detailPopupEntry != null || showImportDialog
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val copySpellForDiscord: (SpellEntry) -> Unit = { entry ->
        val dmgStrings = strings.damage
        val isGerman = strings.locale.language == "de"
        val card = entry.spell.toExportableCard(
            useGerman = isGerman,
            dieLetter = dmgStrings.dieLetter,
            damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
            scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
            schoolLabel = { school -> ss.schoolName(school) },
        )
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(formatCardsAsText(listOf(card), TextExportFormat.DISCORD)))
        de.luca.dungeon_master_manager.data.NotificationCenter.success(cs.copiedToClipboard)
    }
    val viewMode = settings.spellViewMode
    val searchFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        searchFocus.requestFocus()
    }

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 10f,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.95f)
                .onPreviewKeyEvent { event ->
                    if (anySubDialogOpen || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Escape -> {
                            onDismiss()
                            true
                        }
                        Key.DirectionDown -> {
                            if (filteredEntries.isNotEmpty()) {
                                val idx = filteredEntries.indexOfFirst { "${it.isGlobal}:${it.spell.id}" == selectedKey }
                                val next = filteredEntries[(idx + 1).coerceAtMost(filteredEntries.lastIndex)]
                                selectedKey = "${next.isGlobal}:${next.spell.id}"
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            if (filteredEntries.isNotEmpty()) {
                                val idx = filteredEntries.indexOfFirst { "${it.isGlobal}:${it.spell.id}" == selectedKey }
                                val prev = filteredEntries[(idx - 1).coerceAtLeast(0)]
                                selectedKey = "${prev.isGlobal}:${prev.spell.id}"
                            }
                            true
                        }
                        Key.Enter -> {
                            if (selectedEntry != null) {
                                spellVm.markViewed(selectedEntry.isGlobal, selectedEntry.spell.id)
                                if (viewMode != AppSettingsRepository.COMPENDIUM_VIEW_SPLIT) {
                                    detailPopupEntry = selectedEntry
                                }
                                true
                            } else false
                        }
                        else -> false
                    }
                },
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Background,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isGlobalOnly) "✦ ${ss.globalSpells}" else "✦ ${ss.dialogTitle}",
                        color = GrimoireColors.GoldBright,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "(${filteredEntries.size})",
                        color = GrimoireColors.ParchmentMuted,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.weight(1f))

                    // View mode toggle
                    ExportTabChip(cs.splitView, viewMode == AppSettingsRepository.COMPENDIUM_VIEW_SPLIT) {
                        scope.launch { AppSettingsRepository.setSpellViewMode(AppSettingsRepository.COMPENDIUM_VIEW_SPLIT) }
                    }
                    ExportTabChip(cs.listView, viewMode == AppSettingsRepository.COMPENDIUM_VIEW_LIST) {
                        scope.launch { AppSettingsRepository.setSpellViewMode(AppSettingsRepository.COMPENDIUM_VIEW_LIST) }
                    }
                    ExportTabChip(cs.gridView, viewMode == AppSettingsRepository.COMPENDIUM_VIEW_GRID) {
                        scope.launch { AppSettingsRepository.setSpellViewMode(AppSettingsRepository.COMPENDIUM_VIEW_GRID) }
                    }

                    Spacer(Modifier.width(6.dp))

                    ExportTabChip(if (isMultiSelect) cs.doneSelecting else cs.selectMode, isMultiSelect) {
                        isMultiSelect = !isMultiSelect
                        if (!isMultiSelect) multiSelectedKeys = emptySet()
                    }
                    if (isMultiSelect && multiSelectedKeys.isNotEmpty()) {
                        Button(
                            onClick = {
                                exportEntries = allEntries.filter { "${it.isGlobal}:${it.spell.id}" in multiSelectedKeys }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GrimoireColors.GoldPrimary,
                                contentColor = GrimoireColors.Background,
                                disabledContainerColor = GrimoireColors.SurfaceHover,
                                disabledContentColor = GrimoireColors.ParchmentDim,
                            ),
                        ) {
                            Text(
                                cs.exportSelected(multiSelectedKeys.size),
                                color = GrimoireColors.Background,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = GrimoireColors.ParchmentLight,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                    ) {
                        Text(cs.importButton, color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
                    }

                    Button(
                        onClick = { showCreateEditor = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrimoireColors.GoldPrimary,
                            contentColor = GrimoireColors.Background,
                            disabledContainerColor = GrimoireColors.SurfaceHover,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(ss.newSpell, color = GrimoireColors.Background, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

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

                Spacer(Modifier.height(10.dp))

                // Search bar
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = { filter = filter.copy(query = it) },
                    placeholder = { Text(ss.searchHint, color = GrimoireColors.ParchmentDim, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = GrimoireColors.GoldPrimary) },
                    trailingIcon = {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { filter = filter.copy(query = "") }) {
                                Icon(Icons.Default.Close, contentDescription = strings.common.clear, tint = GrimoireColors.ParchmentMuted)
                            }
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = GrimoireColors.GoldPrimary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze,
                        cursorColor = GrimoireColors.GoldBright,
                        focusedContainerColor = GrimoireColors.SurfaceLow,
                        unfocusedContainerColor = GrimoireColors.SurfaceLow,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                )

                Spacer(Modifier.height(8.dp))

                // Filter bar
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!isGlobalOnly) {
                        FilterChipSmall(cs.all, filter.scope == CompendiumScopeFilter.ALL) {
                            filter = filter.copy(scope = CompendiumScopeFilter.ALL)
                        }
                        FilterChipSmall(cs.campaign, filter.scope == CompendiumScopeFilter.CAMPAIGN) {
                            filter = filter.copy(scope = CompendiumScopeFilter.CAMPAIGN)
                        }
                        FilterChipSmall(cs.global, filter.scope == CompendiumScopeFilter.GLOBAL) {
                            filter = filter.copy(scope = CompendiumScopeFilter.GLOBAL)
                        }
                    }

                    (0..9).forEach { lvl ->
                        FilterChipSmall(ss.levelShort(lvl), lvl in filter.levels) {
                            val next = if (lvl in filter.levels) filter.levels - lvl else filter.levels + lvl
                            filter = filter.copy(levels = next)
                        }
                    }

                    FilterChipSmall(ss.concentration, filter.concentrationOnly) {
                        filter = filter.copy(concentrationOnly = !filter.concentrationOnly)
                    }
                    FilterChipSmall(ss.ritual, filter.ritualOnly) {
                        filter = filter.copy(ritualOnly = !filter.ritualOnly)
                    }
                    FilterChipSmall(ss.noVerbal, filter.noVerbalOnly) {
                        filter = filter.copy(noVerbalOnly = !filter.noVerbalOnly)
                    }
                    FilterChipSmall("★ ${cs.favoritesOnly}", filter.favoritesOnly) {
                        filter = filter.copy(favoritesOnly = !filter.favoritesOnly)
                    }

                    // School dropdown
                    var schoolMenu by remember { mutableStateOf(false) }
                    Box {
                        FilterChipSmall(
                            label = filter.school?.let { ss.schoolName(it) } ?: ss.school,
                            selected = filter.school != null,
                            onClick = { schoolMenu = true },
                        )
                        DropdownMenu(
                            expanded = schoolMenu,
                            onDismissRequest = { schoolMenu = false },
                            modifier = Modifier.background(GrimoireColors.SurfaceCard),
                        ) {
                            DropdownMenuItem(
                                text = { Text(cs.all, color = GrimoireColors.ParchmentLight) },
                                onClick = {
                                    filter = filter.copy(school = null)
                                    schoolMenu = false
                                },
                            )
                            SpellSchool.entries.forEach { sc ->
                                DropdownMenuItem(
                                    text = { Text(ss.schoolName(sc), color = spellSchoolColor(sc)) },
                                    onClick = {
                                        filter = filter.copy(school = sc)
                                        schoolMenu = false
                                    },
                                )
                            }
                        }
                    }

                    if (availableClasses.isNotEmpty()) {
                        var classMenu by remember { mutableStateOf(false) }
                        Box {
                            FilterChipSmall(
                                label = filter.className ?: ss.classes,
                                selected = filter.className != null,
                                onClick = { classMenu = true },
                            )
                            DropdownMenu(
                                expanded = classMenu,
                                onDismissRequest = { classMenu = false },
                                modifier = Modifier.background(GrimoireColors.SurfaceCard),
                            ) {
                                DropdownMenuItem(
                                    text = { Text(cs.all, color = GrimoireColors.ParchmentLight) },
                                    onClick = {
                                        filter = filter.copy(className = null)
                                        classMenu = false
                                    },
                                )
                                availableClasses.forEach { cls ->
                                    DropdownMenuItem(
                                        text = { Text(cls, color = GrimoireColors.ParchmentLight) },
                                        onClick = {
                                            filter = filter.copy(className = cls)
                                            classMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // Sort dropdown
                    var sortMenu by remember { mutableStateOf(false) }
                    Box {
                        val sortLabel = when (filter.sortOrder) {
                            SpellSortOrder.LEVEL_ASC -> "${ss.sortLevel} ▲"
                            SpellSortOrder.LEVEL_DESC -> "${ss.sortLevel} ▼"
                            SpellSortOrder.NAME_ASC -> "${ss.sortName} ▲"
                            SpellSortOrder.NAME_DESC -> "${ss.sortName} ▼"
                            SpellSortOrder.SCHOOL_ASC -> "${ss.sortSchool} ▲"
                            SpellSortOrder.SCHOOL_DESC -> "${ss.sortSchool} ▼"
                            SpellSortOrder.RECENT -> ss.sortRecent
                        }
                        FilterChipSmall("${cs.sortLabel}: $sortLabel", false) { sortMenu = true }
                        DropdownMenu(
                            expanded = sortMenu,
                            onDismissRequest = { sortMenu = false },
                            modifier = Modifier.background(GrimoireColors.SurfaceCard),
                        ) {
                            listOf(
                                SpellSortOrder.LEVEL_ASC to ss.sortLevel,
                                SpellSortOrder.NAME_ASC to ss.sortName,
                                SpellSortOrder.SCHOOL_ASC to ss.sortSchool,
                                SpellSortOrder.RECENT to ss.sortRecent,
                            ).forEach { (order, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = GrimoireColors.ParchmentLight) },
                                    onClick = {
                                        filter = filter.copy(sortOrder = order)
                                        sortMenu = false
                                    },
                                )
                            }
                        }
                    }

                    if (filter.hasActiveFilters && !(isGlobalOnly && filter.scope == CompendiumScopeFilter.GLOBAL && filter.copy(scope = CompendiumScopeFilter.ALL).hasActiveFilters.not())) {
                        TextButton(
                            onClick = {
                                filter = SpellFilterState(
                                    scope = if (isGlobalOnly) CompendiumScopeFilter.GLOBAL else CompendiumScopeFilter.ALL
                                )
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(cs.resetFilters, color = GrimoireColors.CrimsonError, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                GrimoireDivider()
                Spacer(Modifier.height(10.dp))

                // Body
                if (filteredEntries.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (allEntries.isEmpty()) ss.noSpells else cs.noMatches,
                            color = GrimoireColors.ParchmentMuted,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    when (viewMode) {
                        AppSettingsRepository.COMPENDIUM_VIEW_SPLIT -> {
                            val smoothScroll = rememberSmoothScrollEnabled()
                            val splitListState = rememberLazyListState()
                            val splitDetailScrollState = rememberScrollState()
                            Row(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(modifier = Modifier.weight(0.4f).fillMaxHeight()) {
                                    LazyColumn(
                                        state = splitListState,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .smoothMouseWheelScroll(splitListState, enabled = smoothScroll)
                                            .padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(filteredEntries, key = { "${it.isGlobal}:${it.spell.id}" }) { entry ->
                                            val key = "${entry.isGlobal}:${entry.spell.id}"
                                            var menuExpanded by remember { mutableStateOf(false) }
                                            Box {
                                                SpellCompactRow(
                                                    entry = entry,
                                                    selected = selectedEntry != null && key == "${selectedEntry.isGlobal}:${selectedEntry.spell.id}",
                                                    showCheckbox = isMultiSelect,
                                                    checked = key in multiSelectedKeys,
                                                    onCheckedChange = { checked ->
                                                        multiSelectedKeys = if (checked) multiSelectedKeys + key else multiSelectedKeys - key
                                                    },
                                                    onClick = {
                                                        selectedKey = key
                                                        spellVm.markViewed(entry.isGlobal, entry.spell.id)
                                                    },
                                                    onToggleFavorite = {
                                                        spellVm.toggleFavorite(entry.isGlobal, entry.spell.id, !entry.spell.isFavorite)
                                                    },
                                                    modifier = Modifier.onSecondaryClick { menuExpanded = true },
                                                )
                                                CompendiumEntryContextMenu(
                                                    expanded = menuExpanded,
                                                    onDismiss = { menuExpanded = false },
                                                    isFavorite = entry.spell.isFavorite,
                                                    isGlobal = entry.isGlobal,
                                                    canCopyScope = !isGlobalOnly && projectPath != null,
                                                    onEdit = { editingEntry = entry },
                                                    onPopout = onOpenSpellPopout?.let { cb -> { cb(entry) } },
                                                    onCopyForDiscord = { copySpellForDiscord(entry) },
                                                    onExport = { exportEntries = listOf(entry) },
                                                    onDuplicate = {
                                                        val newId = spellVm.duplicateSpell(entry.isGlobal, entry.spell)
                                                        selectedKey = "${entry.isGlobal}:$newId"
                                                    },
                                                    onCopyScope = { spellVm.copySpell(entry.spell, toGlobal = !entry.isGlobal) },
                                                    onToggleFavorite = { spellVm.toggleFavorite(entry.isGlobal, entry.spell.id, !entry.spell.isFavorite) },
                                                    onDelete = { pendingDelete = entry },
                                                )
                                            }
                                        }
                                    }
                                    GrimoireVerticalScrollbar(
                                        adapter = rememberScrollbarAdapter(splitListState),
                                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(0.6f)
                                        .fillMaxHeight()
                                        .background(GrimoireColors.Surface, RoundedCornerShape(8.dp))
                                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(8.dp)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .smoothMouseWheelScroll(splitDetailScrollState, enabled = smoothScroll)
                                            .verticalScroll(splitDetailScrollState)
                                            .padding(top = 16.dp, bottom = 16.dp, start = 16.dp, end = 22.dp),
                                    ) {
                                        if (selectedEntry != null) {
                                            SpellDetailCard(
                                                entry = selectedEntry,
                                                canCopyScope = !isGlobalOnly && projectPath != null,
                                                onEdit = { editingEntry = selectedEntry },
                                                onToggleFavorite = {
                                                    spellVm.toggleFavorite(selectedEntry.isGlobal, selectedEntry.spell.id, !selectedEntry.spell.isFavorite)
                                                },
                                                onDuplicate = {
                                                    val newId = spellVm.duplicateSpell(selectedEntry.isGlobal, selectedEntry.spell)
                                                    selectedKey = "${selectedEntry.isGlobal}:$newId"
                                                },
                                                onCopyScope = {
                                                    spellVm.copySpell(selectedEntry.spell, toGlobal = !selectedEntry.isGlobal)
                                                },
                                                onExport = { exportEntries = listOf(selectedEntry) },
                                                onPopout = onOpenSpellPopout?.let { cb -> { cb(selectedEntry) } },
                                                onDelete = { pendingDelete = selectedEntry },
                                            )
                                        }
                                    }
                                    GrimoireVerticalScrollbar(
                                        adapter = rememberScrollbarAdapter(splitDetailScrollState),
                                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                                    )
                                }
                            }
                        }

                        AppSettingsRepository.COMPENDIUM_VIEW_LIST -> {
                            val listState = rememberLazyListState()
                            val smoothScroll = rememberSmoothScrollEnabled()
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .smoothMouseWheelScroll(listState, enabled = smoothScroll)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                item {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SortableHeaderCell(
                                            label = strings.common.name,
                                            ascending = when (filter.sortOrder) {
                                                SpellSortOrder.NAME_ASC -> true
                                                SpellSortOrder.NAME_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == SpellSortOrder.NAME_ASC) SpellSortOrder.NAME_DESC else SpellSortOrder.NAME_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(2f),
                                        )
                                        SortableHeaderCell(
                                            label = ss.level,
                                            ascending = when (filter.sortOrder) {
                                                SpellSortOrder.LEVEL_ASC -> true
                                                SpellSortOrder.LEVEL_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == SpellSortOrder.LEVEL_ASC) SpellSortOrder.LEVEL_DESC else SpellSortOrder.LEVEL_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(0.7f),
                                        )
                                        SortableHeaderCell(
                                            label = ss.school,
                                            ascending = when (filter.sortOrder) {
                                                SpellSortOrder.SCHOOL_ASC -> true
                                                SpellSortOrder.SCHOOL_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == SpellSortOrder.SCHOOL_ASC) SpellSortOrder.SCHOOL_DESC else SpellSortOrder.SCHOOL_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(1.2f),
                                        )
                                        Text(ss.castingTime, color = GrimoireColors.GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(ss.range, color = GrimoireColors.GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(cs.columnFlags, color = GrimoireColors.GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.7f))
                                    }
                                }
                                items(filteredEntries, key = { "${it.isGlobal}:${it.spell.id}" }) { entry ->
                                    val key = "${entry.isGlobal}:${entry.spell.id}"
                                    var menuExpanded by remember { mutableStateOf(false) }
                                    Box {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(GrimoireColors.SurfaceCard)
                                            .onSecondaryClick { menuExpanded = true }
                                            .clickable {
                                                selectedKey = key
                                                spellVm.markViewed(entry.isGlobal, entry.spell.id)
                                                detailPopupEntry = entry
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (isMultiSelect) {
                                            Checkbox(
                                                checked = key in multiSelectedKeys,
                                                onCheckedChange = { checked ->
                                                    multiSelectedKeys = if (checked) multiSelectedKeys + key else multiSelectedKeys - key
                                                },
                                                modifier = Modifier.size(20.dp).padding(end = 6.dp),
                                            )
                                        }
                                        Text(
                                            text = (if (entry.spell.isFavorite) "★ " else "") + entry.spell.name,
                                            color = GrimoireColors.ParchmentLight,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(2f),
                                        )
                                        Text(
                                            text = ss.levelShort(entry.spell.level),
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.weight(0.7f),
                                        )
                                        Text(
                                            text = ss.schoolName(entry.spell.school),
                                            color = spellSchoolColor(entry.spell.school),
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1.2f),
                                        )
                                        Text(
                                            text = entry.spell.castingTime,
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = entry.spell.range,
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = buildList {
                                                if (entry.spell.isConcentration) add(ss.concentrationShort)
                                                if (entry.spell.isRitual) add(ss.ritualShort)
                                            }.joinToString(" "),
                                            color = GrimoireColors.GoldBright,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(0.7f),
                                        )
                                    }
                                    CompendiumEntryContextMenu(
                                        expanded = menuExpanded,
                                        onDismiss = { menuExpanded = false },
                                        isFavorite = entry.spell.isFavorite,
                                        isGlobal = entry.isGlobal,
                                        canCopyScope = !isGlobalOnly && projectPath != null,
                                        onEdit = { editingEntry = entry },
                                        onPopout = onOpenSpellPopout?.let { cb -> { cb(entry) } },
                                        onCopyForDiscord = { copySpellForDiscord(entry) },
                                        onExport = { exportEntries = listOf(entry) },
                                        onDuplicate = {
                                            val newId = spellVm.duplicateSpell(entry.isGlobal, entry.spell)
                                            selectedKey = "${entry.isGlobal}:$newId"
                                        },
                                        onCopyScope = { spellVm.copySpell(entry.spell, toGlobal = !entry.isGlobal) },
                                        onToggleFavorite = { spellVm.toggleFavorite(entry.isGlobal, entry.spell.id, !entry.spell.isFavorite) },
                                        onDelete = { pendingDelete = entry },
                                    )
                                    }
                                }
                            }
                            GrimoireVerticalScrollbar(
                                adapter = rememberScrollbarAdapter(listState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            )
                            }
                        }

                        else -> {
                            val gridState = rememberLazyGridState()
                            val smoothScroll = rememberSmoothScrollEnabled()
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = 260.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .smoothMouseWheelScroll(gridState, enabled = smoothScroll)
                                    .padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(filteredEntries, key = { "${it.isGlobal}:${it.spell.id}" }) { entry ->
                                    val key = "${entry.isGlobal}:${entry.spell.id}"
                                    val accent = spellSchoolColor(entry.spell.school)
                                    var menuExpanded by remember { mutableStateOf(false) }
                                    Box {
                                    GrimoireCard(
                                        modifier = Modifier.onSecondaryClick { menuExpanded = true },
                                        borderColor = accent.copy(alpha = 0.5f),
                                        borderHoverColor = accent,
                                        onClick = {
                                            selectedKey = key
                                            spellVm.markViewed(entry.isGlobal, entry.spell.id)
                                            detailPopupEntry = entry
                                        },
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = entry.spell.name,
                                                    color = GrimoireColors.ParchmentLight,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (isMultiSelect) {
                                                    Checkbox(
                                                        checked = key in multiSelectedKeys,
                                                        onCheckedChange = { checked ->
                                                            multiSelectedKeys = if (checked) multiSelectedKeys + key else multiSelectedKeys - key
                                                        },
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                } else if (entry.spell.isFavorite) {
                                                    Text("★", color = GrimoireColors.GoldBright, fontSize = 14.sp)
                                                }
                                            }
                                            Text(
                                                text = "${ss.levelLabel(entry.spell.level)} · ${ss.schoolName(entry.spell.school)}",
                                                color = accent,
                                                fontSize = 11.sp,
                                            )
                                            if (!entry.spell.damageProfile.isEmpty()) {
                                                DamagePills(entry.spell.damageProfile, compact = true, enableRoller = false)
                                            }
                                            Text(
                                                text = entry.spell.description,
                                                color = GrimoireColors.ParchmentMuted,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    CompendiumEntryContextMenu(
                                        expanded = menuExpanded,
                                        onDismiss = { menuExpanded = false },
                                        isFavorite = entry.spell.isFavorite,
                                        isGlobal = entry.isGlobal,
                                        canCopyScope = !isGlobalOnly && projectPath != null,
                                        onEdit = { editingEntry = entry },
                                        onPopout = onOpenSpellPopout?.let { cb -> { cb(entry) } },
                                        onCopyForDiscord = { copySpellForDiscord(entry) },
                                        onExport = { exportEntries = listOf(entry) },
                                        onDuplicate = {
                                            val newId = spellVm.duplicateSpell(entry.isGlobal, entry.spell)
                                            selectedKey = "${entry.isGlobal}:$newId"
                                        },
                                        onCopyScope = { spellVm.copySpell(entry.spell, toGlobal = !entry.isGlobal) },
                                        onToggleFavorite = { spellVm.toggleFavorite(entry.isGlobal, entry.spell.id, !entry.spell.isFavorite) },
                                        onDelete = { pendingDelete = entry },
                                    )
                                    }
                                }
                            }
                            GrimoireVerticalScrollbar(
                                adapter = rememberScrollbarAdapter(gridState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                            )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateEditor) {
        SpellEditorDialog(
            initialSpell = null,
            initialIsGlobal = isGlobalOnly,
            allowScopeChange = !isGlobalOnly && projectPath != null,
            onSave = { record, toGlobal ->
                val newId = spellVm.addSpell(toGlobal, record)
                selectedKey = "$toGlobal:$newId"
                showCreateEditor = false
            },
            onDismiss = { showCreateEditor = false },
        )
    }

    editingEntry?.let { entry ->
        SpellEditorDialog(
            initialSpell = entry.spell,
            initialIsGlobal = entry.isGlobal,
            allowScopeChange = false,
            onSave = { updated, _ ->
                spellVm.updateSpell(entry.isGlobal, updated)
                editingEntry = null
            },
            onDismiss = { editingEntry = null },
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = GrimoireColors.SurfaceCard,
            title = { Text(ss.deleteTitle, color = GrimoireColors.GoldBright) },
            text = { Text(ss.deleteQuestion(entry.spell.name), color = GrimoireColors.ParchmentLight) },
            confirmButton = {
                Button(
                    onClick = {
                        spellVm.deleteSpell(entry.isGlobal, entry.spell.id)
                        pendingDelete = null
                        if (detailPopupEntry?.spell?.id == entry.spell.id) detailPopupEntry = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.CrimsonError,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(strings.common.delete, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                }
            },
        )
    }

    detailPopupEntry?.let { entry ->
        val current = allEntries.firstOrNull { it.isGlobal == entry.isGlobal && it.spell.id == entry.spell.id } ?: entry
        de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
            onDismissRequest = { detailPopupEntry = null },
            zIndex = 18f,
        ) {
            Surface(
                modifier = Modifier.widthIn(min = 480.dp, max = 660.dp).fillMaxHeight(0.8f),
                shape = RoundedCornerShape(10.dp),
                color = GrimoireColors.Surface,
                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
            ) {
                val popupScroll = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .smoothMouseWheelScroll(popupScroll, enabled = smoothScroll)
                            .verticalScroll(popupScroll)
                            .padding(top = 18.dp, bottom = 18.dp, start = 18.dp, end = 24.dp),
                    ) {
                        SpellDetailCard(
                            entry = current,
                            canCopyScope = !isGlobalOnly && projectPath != null,
                            onEdit = { editingEntry = current },
                            onToggleFavorite = { spellVm.toggleFavorite(current.isGlobal, current.spell.id, !current.spell.isFavorite) },
                            onDuplicate = { spellVm.duplicateSpell(current.isGlobal, current.spell) },
                            onCopyScope = { spellVm.copySpell(current.spell, toGlobal = !current.isGlobal) },
                            onExport = { exportEntries = listOf(current) },
                            onPopout = onOpenSpellPopout?.let { cb -> { cb(current) } },
                            onDelete = { pendingDelete = current },
                        )
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(popupScroll),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                    )
                }
            }
        }
    }

    exportEntries?.let { entriesToExport ->
        var includeSource by remember { mutableStateOf(false) }
        val dmgStrings = strings.damage
        val isGerman = strings.locale.language == "de"
        val cards = remember(entriesToExport, includeSource, I18n.language) {
            entriesToExport.map {
                it.spell.toExportableCard(
                    useGerman = isGerman,
                    includeSource = includeSource,
                    dieLetter = dmgStrings.dieLetter,
                    damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
                    scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
                    schoolLabel = { school -> ss.schoolName(school) },
                )
            }
        }
        CompendiumExportDialog(
            cards = cards,
            suggestedFileBaseName = if (entriesToExport.size == 1) entriesToExport.first().spell.name else "spells",
            jsonProvider = { exportSpellsToJson(entriesToExport.map { it.spell }) },
            onDismiss = { exportEntries = null },
            includeSource = includeSource,
            onIncludeSourceChange = { includeSource = it },
        )
    }

    if (showImportDialog) {
        CompendiumImportDialog(
            title = "${cs.importTitle}: ${ss.spells}",
            initialIsGlobal = isGlobalOnly,
            allowScopeChange = !isGlobalOnly && projectPath != null,
            existingNamesForScope = { isGlob ->
                (if (isGlob) globalSpells else projectSpells).map { it.name }.toSet()
            },
            parser = { raw, existing -> CompendiumImporter.parseSpells(raw, existing) },
            itemLabel = { it.name },
            onImport = { records, toGlobal, strategy ->
                spellVm.importSpells(records, toGlobal, strategy)
            },
            onDismiss = { showImportDialog = false },
        )
    }
}

@Composable
private fun SpellCompactRow(
    entry: SpellEntry,
    selected: Boolean,
    showCheckbox: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ss = strings.spells
    val accent = spellSchoolColor(entry.spell.school)
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) GrimoireColors.SurfaceActive else GrimoireColors.SurfaceCard, shape)
            .border(1.dp, if (selected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronzeSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showCheckbox) {
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.size(20.dp),
                colors = CheckboxDefaults.colors(
                    checkedColor = GrimoireColors.GoldPrimary,
                    uncheckedColor = GrimoireColors.BorderBronze,
                    checkmarkColor = GrimoireColors.Background,
                ),
            )
        }
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(accent.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = ss.levelShort(entry.spell.level),
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.spell.name,
                color = GrimoireColors.ParchmentLight,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${ss.schoolName(entry.spell.school)} · ${if (entry.isGlobal) strings.compendium.global else strings.compendium.campaign}",
                color = GrimoireColors.ParchmentDim,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        if (entry.spell.isConcentration) {
            MiniBadge(ss.concentrationShort, GrimoireColors.GoldBright)
        }
        if (entry.spell.isRitual) {
            MiniBadge(ss.ritualShort, Color(0xFF7FAFD4))
        }
        Text(
            text = if (entry.spell.isFavorite) "★" else "☆",
            color = if (entry.spell.isFavorite) GrimoireColors.GoldBright else GrimoireColors.ParchmentDim,
            fontSize = 15.sp,
            modifier = Modifier.clickable(onClick = onToggleFavorite).padding(2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpellDetailCard(
    entry: SpellEntry,
    canCopyScope: Boolean,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyScope: () -> Unit,
    onExport: () -> Unit,
    onPopout: (() -> Unit)? = null,
    onDelete: () -> Unit,
) {
    val ss = strings.spells
    val cs = strings.compendium
    val spell = entry.spell
    val accent = spellSchoolColor(spell.school)
    val useGerman = strings.locale.language == "de"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spell.name,
                    color = GrimoireColors.GoldBright,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "${ss.levelLabel(spell.level)} · ${ss.schoolName(spell.school)}",
                    color = accent,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                MiniBadge(if (entry.isGlobal) cs.global else cs.campaign, GrimoireColors.ParchmentMuted)
                if (spell.isConcentration) MiniBadge(ss.concentration, GrimoireColors.GoldBright)
                if (spell.isRitual) MiniBadge(ss.ritual, Color(0xFF7FAFD4))
            }
        }

        GrimoireDivider(color = accent.copy(alpha = 0.45f))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StatLine(ss.castingTime, spell.castingTime)
            StatLine(ss.range, spell.range)
            val compStr = buildString {
                append(spell.componentsSummary(useGermanGestures = useGerman).ifEmpty { "-" })
                if (spell.componentM && !spell.materialDetails.isNullOrBlank()) {
                    append(" (${spell.materialDetails})")
                }
            }
            StatLine(ss.components, compStr)
            StatLine(ss.duration, spell.duration)
            if (!spell.attackOrSave.isNullOrBlank()) {
                StatLine(ss.attackOrSave, spell.attackOrSave)
            }
        }

        if (!spell.damageProfile.isEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ss.damageEffect, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                DamagePills(spell.damageProfile, enableRoller = true)
            }
        }

        GrimoireDivider(color = GrimoireColors.BorderBronzeSubtle)

        if (spell.description.isNotBlank()) {
            Text(
                text = spell.description,
                color = GrimoireColors.ParchmentLight,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
            )
        }

        if (!spell.higherLevels.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(ss.higherLevels, color = GrimoireColors.GoldPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(spell.higherLevels, color = GrimoireColors.ParchmentLight, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }

        if (spell.classes.isNotEmpty() || spell.tags.isNotEmpty() || !spell.source.isNullOrBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                spell.classes.forEach { cls -> MiniBadge(cls, GrimoireColors.ParchmentMuted) }
                spell.tags.forEach { tag -> MiniBadge("#$tag", GrimoireColors.GoldMuted) }
                spell.source?.let { src -> MiniBadge(src, GrimoireColors.ParchmentDim) }
            }
        }

        GrimoireDivider()

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DetailActionButton(strings.common.edit, onEdit)
            DetailActionButton(if (spell.isFavorite) "★ ${cs.favorite}" else "☆ ${cs.favorite}", onToggleFavorite)
            DetailActionButton(cs.duplicate, onDuplicate)
            if (canCopyScope) {
                DetailActionButton(if (entry.isGlobal) cs.copyToCampaign else cs.copyToGlobal, onCopyScope)
            }
            DetailActionButton(cs.export, onExport)
            if (onPopout != null) {
                DetailActionButton(strings.common.openAsWindow, onPopout)
            }
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError),
            ) {
                Text(strings.common.delete, color = GrimoireColors.CrimsonError, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun FilterChipSmall(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) GrimoireColors.GoldContainer else GrimoireColors.SurfaceCard, shape)
            .border(1.dp, if (selected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronzeSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) GrimoireColors.OnGoldContainer else GrimoireColors.ParchmentMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
internal fun MiniBadge(label: String, color: Color) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.16f), shape)
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(text = label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun StatLine(label: String, value: String) {
    if (value.isBlank()) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "$label:",
            color = GrimoireColors.GoldPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = value,
            color = GrimoireColors.ParchmentLight,
            fontSize = 12.5.sp,
        )
    }
}

@Composable
internal fun DetailActionButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = GrimoireColors.ParchmentLight,
            disabledContentColor = GrimoireColors.ParchmentDim,
        ),
        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(label, color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
    }
}
