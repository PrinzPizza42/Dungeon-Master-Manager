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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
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
import de.luca.dungeon_master_manager.ui.components.rememberItemViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import kotlinx.coroutines.launch

fun itemRarityColor(rarity: ItemRarity): Color = when (rarity) {
    ItemRarity.COMMON -> GrimoireColors.ParchmentMuted
    ItemRarity.UNCOMMON -> Color(0xFF52B788)
    ItemRarity.RARE -> Color(0xFF5B9BD5)
    ItemRarity.VERY_RARE -> Color(0xFFB388EB)
    ItemRarity.LEGENDARY -> Color(0xFFF4A261)
    ItemRarity.ARTIFACT -> Color(0xFFE76F51)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemManagerDialog(
    projectPath: String?,
    isGlobalOnly: Boolean = false,
    onDismiss: () -> Unit,
    onOpenItemPopout: ((ItemEntry) -> Unit)? = null,
    onCreateEntityFromItem: ((ItemEntry) -> Unit)? = null,
) {
    val itemVm = rememberItemViewModel(projectPath)
    val projectItems by itemVm.projectItems.collectAsState()
    val globalItems by itemVm.globalItems.collectAsState()
    val settings by AppSettingsRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    val its = strings.items
    val cs = strings.compendium

    val allEntries = remember(projectItems, globalItems, isGlobalOnly) {
        buildList {
            if (!isGlobalOnly) projectItems.forEach { add(ItemEntry(it, isGlobal = false)) }
            globalItems.forEach { add(ItemEntry(it, isGlobal = true)) }
        }
    }

    var filter by remember {
        mutableStateOf(
            ItemFilterState(scope = if (isGlobalOnly) CompendiumScopeFilter.GLOBAL else CompendiumScopeFilter.ALL)
        )
    }

    val filteredEntries = remember(allEntries, filter, I18n.language) {
        filterAndRankItems(allEntries, filter, categoryLabel = { its.categoryName(it) })
    }

    var selectedKey by remember { mutableStateOf<String?>(null) }
    val selectedEntry = remember(filteredEntries, selectedKey) {
        filteredEntries.firstOrNull { "${it.isGlobal}:${it.item.id}" == selectedKey }
            ?: filteredEntries.firstOrNull()
    }

    var isMultiSelect by remember { mutableStateOf(false) }
    var multiSelectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }

    var editingEntry by remember { mutableStateOf<ItemEntry?>(null) }
    var showCreateEditor by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ItemEntry?>(null) }
    var exportEntries by remember { mutableStateOf<List<ItemEntry>?>(null) }
    var detailPopupEntry by remember { mutableStateOf<ItemEntry?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    val anySubDialogOpen = showCreateEditor || editingEntry != null || pendingDelete != null || exportEntries != null || detailPopupEntry != null || showImportDialog
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val copyItemForDiscord: (ItemEntry) -> Unit = { entry ->
        val dmgStrings = strings.damage
        val isGerman = strings.locale.language == "de"
        val card = entry.item.toExportableCard(
            useGerman = isGerman,
            includeDmNotes = false,
            dieLetter = dmgStrings.dieLetter,
            damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
            scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
            categoryLabel = { cat -> its.categoryName(cat) },
            rarityLabel = { r -> its.rarityName(r) },
            currencyLabel = { c -> its.currencyName(c) },
        )
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(formatCardsAsText(listOf(card), TextExportFormat.DISCORD)))
        de.luca.dungeon_master_manager.data.NotificationCenter.success(cs.copiedToClipboard)
    }
    val viewMode = settings.itemViewMode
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
                                val idx = filteredEntries.indexOfFirst { "${it.isGlobal}:${it.item.id}" == selectedKey }
                                val next = filteredEntries[(idx + 1).coerceAtMost(filteredEntries.lastIndex)]
                                selectedKey = "${next.isGlobal}:${next.item.id}"
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            if (filteredEntries.isNotEmpty()) {
                                val idx = filteredEntries.indexOfFirst { "${it.isGlobal}:${it.item.id}" == selectedKey }
                                val prev = filteredEntries[(idx - 1).coerceAtLeast(0)]
                                selectedKey = "${prev.isGlobal}:${prev.item.id}"
                            }
                            true
                        }
                        Key.Enter -> {
                            if (selectedEntry != null) {
                                itemVm.markViewed(selectedEntry.isGlobal, selectedEntry.item.id)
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
                        text = if (isGlobalOnly) "🛡 ${its.globalItems}" else "🛡 ${its.dialogTitle}",
                        color = GrimoireColors.GoldBright,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("(${filteredEntries.size})", color = GrimoireColors.ParchmentMuted, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))

                    ExportTabChip(cs.splitView, viewMode == AppSettingsRepository.COMPENDIUM_VIEW_SPLIT) {
                        scope.launch { AppSettingsRepository.setItemViewMode(AppSettingsRepository.COMPENDIUM_VIEW_SPLIT) }
                    }
                    ExportTabChip(cs.listView, viewMode == AppSettingsRepository.COMPENDIUM_VIEW_LIST) {
                        scope.launch { AppSettingsRepository.setItemViewMode(AppSettingsRepository.COMPENDIUM_VIEW_LIST) }
                    }
                    ExportTabChip(cs.gridView, viewMode == AppSettingsRepository.COMPENDIUM_VIEW_GRID) {
                        scope.launch { AppSettingsRepository.setItemViewMode(AppSettingsRepository.COMPENDIUM_VIEW_GRID) }
                    }

                    Spacer(Modifier.width(6.dp))

                    ExportTabChip(if (isMultiSelect) cs.doneSelecting else cs.selectMode, isMultiSelect) {
                        isMultiSelect = !isMultiSelect
                        if (!isMultiSelect) multiSelectedKeys = emptySet()
                    }
                    if (isMultiSelect && multiSelectedKeys.isNotEmpty()) {
                        Button(
                            onClick = {
                                exportEntries = allEntries.filter { "${it.isGlobal}:${it.item.id}" in multiSelectedKeys }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GrimoireColors.GoldPrimary,
                                contentColor = GrimoireColors.Background,
                            ),
                        ) {
                            Text(cs.exportSelected(multiSelectedKeys.size), color = GrimoireColors.Background, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                        ),
                    ) {
                        Text(its.newItem, color = GrimoireColors.Background, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    TextButton(onClick = onDismiss) {
                        Text(strings.common.close, color = GrimoireColors.ParchmentMuted)
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Search bar
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = { filter = filter.copy(query = it) },
                    placeholder = { Text(its.searchHint, color = GrimoireColors.ParchmentDim, fontSize = 13.sp) },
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

                // Filters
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

                    ItemCategory.entries.forEach { cat ->
                        FilterChipSmall(its.categoryName(cat), cat in filter.categories) {
                            val next = if (cat in filter.categories) filter.categories - cat else filter.categories + cat
                            filter = filter.copy(categories = next)
                        }
                    }

                    FilterChipSmall(its.magical, filter.magicalOnly) {
                        filter = filter.copy(magicalOnly = !filter.magicalOnly)
                    }
                    FilterChipSmall(its.attunement, filter.attunementOnly) {
                        filter = filter.copy(attunementOnly = !filter.attunementOnly)
                    }
                    FilterChipSmall("★ ${cs.favoritesOnly}", filter.favoritesOnly) {
                        filter = filter.copy(favoritesOnly = !filter.favoritesOnly)
                    }
                    if (ItemCategory.ARMOR in filter.categories) {
                        FilterChipSmall(its.stealthOk, filter.stealthOkOnly) {
                            filter = filter.copy(stealthOkOnly = !filter.stealthOkOnly)
                        }
                    }

                    var rarityMenu by remember { mutableStateOf(false) }
                    Box {
                        FilterChipSmall(
                            label = filter.rarity?.let { its.rarityName(it) } ?: its.rarity,
                            selected = filter.rarity != null,
                            onClick = { rarityMenu = true },
                        )
                        DropdownMenu(
                            expanded = rarityMenu,
                            onDismissRequest = { rarityMenu = false },
                            modifier = Modifier.background(GrimoireColors.SurfaceCard),
                        ) {
                            DropdownMenuItem(
                                text = { Text(cs.all, color = GrimoireColors.ParchmentLight) },
                                onClick = {
                                    filter = filter.copy(rarity = null)
                                    rarityMenu = false
                                },
                            )
                            ItemRarity.entries.forEach { r ->
                                DropdownMenuItem(
                                    text = { Text(its.rarityName(r), color = itemRarityColor(r)) },
                                    onClick = {
                                        filter = filter.copy(rarity = r)
                                        rarityMenu = false
                                    },
                                )
                            }
                        }
                    }

                    var sortMenu by remember { mutableStateOf(false) }
                    Box {
                        val sortLabel = when (filter.sortOrder) {
                            ItemSortOrder.NAME_ASC -> "${its.sortName} ▲"
                            ItemSortOrder.NAME_DESC -> "${its.sortName} ▼"
                            ItemSortOrder.CATEGORY_ASC -> "${its.sortCategory} ▲"
                            ItemSortOrder.CATEGORY_DESC -> "${its.sortCategory} ▼"
                            ItemSortOrder.COST_ASC -> its.sortCostAsc
                            ItemSortOrder.COST_DESC -> its.sortCostDesc
                            ItemSortOrder.WEIGHT_ASC -> "${its.sortWeight} ▲"
                            ItemSortOrder.WEIGHT_DESC -> "${its.sortWeight} ▼"
                            ItemSortOrder.RARITY_ASC -> "${its.sortRarity} ▲"
                            ItemSortOrder.RARITY_DESC -> "${its.sortRarity} ▼"
                            ItemSortOrder.RECENT -> its.sortRecent
                        }
                        FilterChipSmall("${cs.sortLabel}: $sortLabel", false) { sortMenu = true }
                        DropdownMenu(
                            expanded = sortMenu,
                            onDismissRequest = { sortMenu = false },
                            modifier = Modifier.background(GrimoireColors.SurfaceCard),
                        ) {
                            listOf(
                                ItemSortOrder.NAME_ASC to its.sortName,
                                ItemSortOrder.CATEGORY_ASC to its.sortCategory,
                                ItemSortOrder.COST_ASC to its.sortCostAsc,
                                ItemSortOrder.COST_DESC to its.sortCostDesc,
                                ItemSortOrder.WEIGHT_ASC to its.sortWeight,
                                ItemSortOrder.RARITY_DESC to its.sortRarity,
                                ItemSortOrder.RECENT to its.sortRecent,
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
                                filter = ItemFilterState(scope = if (isGlobalOnly) CompendiumScopeFilter.GLOBAL else CompendiumScopeFilter.ALL)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(cs.resetFilters, color = GrimoireColors.CrimsonError, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                GrimoireDivider()
                Spacer(Modifier.height(10.dp))

                if (filteredEntries.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (allEntries.isEmpty()) its.noItems else cs.noMatches,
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
                                        items(filteredEntries, key = { "${it.isGlobal}:${it.item.id}" }) { entry ->
                                            val key = "${entry.isGlobal}:${entry.item.id}"
                                            var menuExpanded by remember { mutableStateOf(false) }
                                            Box {
                                                ItemCompactRow(
                                                    entry = entry,
                                                    selected = selectedEntry != null && key == "${selectedEntry.isGlobal}:${selectedEntry.item.id}",
                                                    showCheckbox = isMultiSelect,
                                                    checked = key in multiSelectedKeys,
                                                    onCheckedChange = { checked ->
                                                        multiSelectedKeys = if (checked) multiSelectedKeys + key else multiSelectedKeys - key
                                                    },
                                                    onClick = {
                                                        selectedKey = key
                                                        itemVm.markViewed(entry.isGlobal, entry.item.id)
                                                    },
                                                    onToggleFavorite = {
                                                        itemVm.toggleFavorite(entry.isGlobal, entry.item.id, !entry.item.isFavorite)
                                                    },
                                                    modifier = Modifier.onSecondaryClick { menuExpanded = true },
                                                )
                                                CompendiumEntryContextMenu(
                                                    expanded = menuExpanded,
                                                    onDismiss = { menuExpanded = false },
                                                    isFavorite = entry.item.isFavorite,
                                                    isGlobal = entry.isGlobal,
                                                    canCopyScope = !isGlobalOnly && projectPath != null,
                                                    onEdit = { editingEntry = entry },
                                                    onPopout = onOpenItemPopout?.let { cb -> { cb(entry) } },
                                                    onCopyForDiscord = { copyItemForDiscord(entry) },
                                                    onExport = { exportEntries = listOf(entry) },
                                                    onDuplicate = {
                                                        val newId = itemVm.duplicateItem(entry.isGlobal, entry.item)
                                                        selectedKey = "${entry.isGlobal}:$newId"
                                                    },
                                                    onCopyScope = { itemVm.copyItem(entry.item, toGlobal = !entry.isGlobal) },
                                                    onToggleFavorite = { itemVm.toggleFavorite(entry.isGlobal, entry.item.id, !entry.item.isFavorite) },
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
                                            ItemDetailCard(
                                                entry = selectedEntry,
                                                canCopyScope = !isGlobalOnly && projectPath != null,
                                                onEdit = { editingEntry = selectedEntry },
                                                onToggleFavorite = {
                                                    itemVm.toggleFavorite(selectedEntry.isGlobal, selectedEntry.item.id, !selectedEntry.item.isFavorite)
                                                },
                                                onDuplicate = {
                                                    val newId = itemVm.duplicateItem(selectedEntry.isGlobal, selectedEntry.item)
                                                    selectedKey = "${selectedEntry.isGlobal}:$newId"
                                                },
                                                onCopyScope = {
                                                    itemVm.copyItem(selectedEntry.item, toGlobal = !selectedEntry.isGlobal)
                                                },
                                                onExport = { exportEntries = listOf(selectedEntry) },
                                                onPopout = onOpenItemPopout?.let { cb -> { cb(selectedEntry) } },
                                                onCreateEntity = onCreateEntityFromItem?.let { cb -> { cb(selectedEntry) } },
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
                                                ItemSortOrder.NAME_ASC -> true
                                                ItemSortOrder.NAME_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == ItemSortOrder.NAME_ASC) ItemSortOrder.NAME_DESC else ItemSortOrder.NAME_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(2f),
                                        )
                                        SortableHeaderCell(
                                            label = its.category,
                                            ascending = when (filter.sortOrder) {
                                                ItemSortOrder.CATEGORY_ASC -> true
                                                ItemSortOrder.CATEGORY_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == ItemSortOrder.CATEGORY_ASC) ItemSortOrder.CATEGORY_DESC else ItemSortOrder.CATEGORY_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(1.1f),
                                        )
                                        Text(cs.columnStats, color = GrimoireColors.GoldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f))
                                        SortableHeaderCell(
                                            label = its.cost,
                                            ascending = when (filter.sortOrder) {
                                                ItemSortOrder.COST_ASC -> true
                                                ItemSortOrder.COST_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == ItemSortOrder.COST_ASC) ItemSortOrder.COST_DESC else ItemSortOrder.COST_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(0.9f),
                                        )
                                        SortableHeaderCell(
                                            label = its.weightLb,
                                            ascending = when (filter.sortOrder) {
                                                ItemSortOrder.WEIGHT_ASC -> true
                                                ItemSortOrder.WEIGHT_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == ItemSortOrder.WEIGHT_ASC) ItemSortOrder.WEIGHT_DESC else ItemSortOrder.WEIGHT_ASC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(0.7f),
                                        )
                                        SortableHeaderCell(
                                            label = its.rarity,
                                            ascending = when (filter.sortOrder) {
                                                ItemSortOrder.RARITY_ASC -> true
                                                ItemSortOrder.RARITY_DESC -> false
                                                else -> null
                                            },
                                            onClick = {
                                                val next = if (filter.sortOrder == ItemSortOrder.RARITY_DESC) ItemSortOrder.RARITY_ASC else ItemSortOrder.RARITY_DESC
                                                filter = filter.copy(sortOrder = next)
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                items(filteredEntries, key = { "${it.isGlobal}:${it.item.id}" }) { entry ->
                                    val key = "${entry.isGlobal}:${entry.item.id}"
                                    val item = entry.item
                                    var menuExpanded by remember { mutableStateOf(false) }
                                    val statSummary = buildList {
                                        item.armorStats?.let { add("${its.armorClass} ${it.formatAc(its.dexShort, "max.")}") }
                                        item.weaponStats?.takeIf { !it.damage.isEmpty() }?.let {
                                            add(DamageParser.format(it.damage, strings.damage.dieLetter, { t, c -> c ?: strings.damage.typeName(t) }))
                                        }
                                    }.joinToString(" · ")
                                    Box {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(GrimoireColors.SurfaceCard)
                                            .onSecondaryClick { menuExpanded = true }
                                            .clickable {
                                                selectedKey = key
                                                itemVm.markViewed(entry.isGlobal, item.id)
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
                                        Text((if (item.isFavorite) "★ " else "") + item.name, color = GrimoireColors.ParchmentLight, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(2f))
                                        Text(its.categoryName(item.category), color = GrimoireColors.ParchmentMuted, fontSize = 12.sp, modifier = Modifier.weight(1.1f))
                                        Text(statSummary.ifEmpty { "-" }, color = GrimoireColors.ParchmentLight, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
                                        Text(item.cost?.format { its.currencyName(it) } ?: "-", color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, modifier = Modifier.weight(0.9f))
                                        Text(item.weightLb?.let { "$it lb" } ?: "-", color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, modifier = Modifier.weight(0.7f))
                                        Text(its.rarityName(item.rarity), color = itemRarityColor(item.rarity), fontSize = 11.sp, modifier = Modifier.weight(1f))
                                    }
                                    CompendiumEntryContextMenu(
                                        expanded = menuExpanded,
                                        onDismiss = { menuExpanded = false },
                                        isFavorite = entry.item.isFavorite,
                                        isGlobal = entry.isGlobal,
                                        canCopyScope = !isGlobalOnly && projectPath != null,
                                        onEdit = { editingEntry = entry },
                                        onPopout = onOpenItemPopout?.let { cb -> { cb(entry) } },
                                        onCopyForDiscord = { copyItemForDiscord(entry) },
                                        onExport = { exportEntries = listOf(entry) },
                                        onDuplicate = {
                                            val newId = itemVm.duplicateItem(entry.isGlobal, entry.item)
                                            selectedKey = "${entry.isGlobal}:$newId"
                                        },
                                        onCopyScope = { itemVm.copyItem(entry.item, toGlobal = !entry.isGlobal) },
                                        onToggleFavorite = { itemVm.toggleFavorite(entry.isGlobal, entry.item.id, !entry.item.isFavorite) },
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
                                items(filteredEntries, key = { "${it.isGlobal}:${it.item.id}" }) { entry ->
                                    val key = "${entry.isGlobal}:${entry.item.id}"
                                    val item = entry.item
                                    val accent = itemRarityColor(item.rarity)
                                    var menuExpanded by remember { mutableStateOf(false) }
                                    Box {
                                    GrimoireCard(
                                        modifier = Modifier.onSecondaryClick { menuExpanded = true },
                                        borderColor = accent.copy(alpha = 0.5f),
                                        borderHoverColor = accent,
                                        onClick = {
                                            selectedKey = key
                                            itemVm.markViewed(entry.isGlobal, item.id)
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
                                                Text(item.name, color = GrimoireColors.ParchmentLight, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                if (isMultiSelect) {
                                                    Checkbox(
                                                        checked = key in multiSelectedKeys,
                                                        onCheckedChange = { checked ->
                                                            multiSelectedKeys = if (checked) multiSelectedKeys + key else multiSelectedKeys - key
                                                        },
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                } else if (item.isFavorite) {
                                                    Text("★", color = GrimoireColors.GoldBright, fontSize = 14.sp)
                                                }
                                            }
                                            Text(
                                                text = "${its.categoryName(item.category)} · ${its.rarityName(item.rarity)}",
                                                color = accent,
                                                fontSize = 11.sp,
                                            )
                                            item.armorStats?.let {
                                                Text("${its.armorClass}: ${it.formatAc(its.dexShort, "max.")}", color = GrimoireColors.GoldBright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            item.weaponStats?.takeIf { !it.damage.isEmpty() }?.let {
                                                DamagePills(it.damage, compact = true, enableRoller = false)
                                            }
                                        }
                                    }
                                    CompendiumEntryContextMenu(
                                        expanded = menuExpanded,
                                        onDismiss = { menuExpanded = false },
                                        isFavorite = entry.item.isFavorite,
                                        isGlobal = entry.isGlobal,
                                        canCopyScope = !isGlobalOnly && projectPath != null,
                                        onEdit = { editingEntry = entry },
                                        onPopout = onOpenItemPopout?.let { cb -> { cb(entry) } },
                                        onCopyForDiscord = { copyItemForDiscord(entry) },
                                        onExport = { exportEntries = listOf(entry) },
                                        onDuplicate = {
                                            val newId = itemVm.duplicateItem(entry.isGlobal, entry.item)
                                            selectedKey = "${entry.isGlobal}:$newId"
                                        },
                                        onCopyScope = { itemVm.copyItem(entry.item, toGlobal = !entry.isGlobal) },
                                        onToggleFavorite = { itemVm.toggleFavorite(entry.isGlobal, entry.item.id, !entry.item.isFavorite) },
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
        ItemEditorDialog(
            initialItem = null,
            initialIsGlobal = isGlobalOnly,
            allowScopeChange = !isGlobalOnly && projectPath != null,
            onSave = { record, toGlobal ->
                val newId = itemVm.addItem(toGlobal, record)
                selectedKey = "$toGlobal:$newId"
                showCreateEditor = false
            },
            onDismiss = { showCreateEditor = false },
        )
    }

    editingEntry?.let { entry ->
        ItemEditorDialog(
            initialItem = entry.item,
            initialIsGlobal = entry.isGlobal,
            allowScopeChange = false,
            onSave = { updated, _ ->
                itemVm.updateItem(entry.isGlobal, updated)
                editingEntry = null
            },
            onDismiss = { editingEntry = null },
        )
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = GrimoireColors.SurfaceCard,
            title = { Text(its.deleteTitle, color = GrimoireColors.GoldBright) },
            text = { Text(its.deleteQuestion(entry.item.name), color = GrimoireColors.ParchmentLight) },
            confirmButton = {
                Button(
                    onClick = {
                        itemVm.deleteItem(entry.isGlobal, entry.item.id)
                        pendingDelete = null
                        if (detailPopupEntry?.item?.id == entry.item.id) detailPopupEntry = null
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
        val current = allEntries.firstOrNull { it.isGlobal == entry.isGlobal && it.item.id == entry.item.id } ?: entry
        de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
            onDismissRequest = { detailPopupEntry = null },
            zIndex = 18f,
        ) {
            Surface(
                modifier = Modifier.widthIn(min = 480.dp, max = 660.dp).fillMaxHeight(0.82f),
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
                        ItemDetailCard(
                            entry = current,
                            canCopyScope = !isGlobalOnly && projectPath != null,
                            onEdit = { editingEntry = current },
                            onToggleFavorite = { itemVm.toggleFavorite(current.isGlobal, current.item.id, !current.item.isFavorite) },
                            onDuplicate = { itemVm.duplicateItem(current.isGlobal, current.item) },
                            onCopyScope = { itemVm.copyItem(current.item, toGlobal = !current.isGlobal) },
                            onExport = { exportEntries = listOf(current) },
                            onPopout = onOpenItemPopout?.let { cb -> { cb(current) } },
                            onCreateEntity = onCreateEntityFromItem?.let { cb -> { cb(current) } },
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
        var includeDmNotes by remember { mutableStateOf(false) }
        var includeSource by remember { mutableStateOf(false) }
        val dmgStrings = strings.damage
        val isGerman = strings.locale.language == "de"
        val cards = remember(entriesToExport, includeDmNotes, includeSource, I18n.language) {
            entriesToExport.map {
                it.item.toExportableCard(
                    useGerman = isGerman,
                    includeDmNotes = includeDmNotes,
                    includeSource = includeSource,
                    dieLetter = dmgStrings.dieLetter,
                    damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
                    scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
                    categoryLabel = { cat -> its.categoryName(cat) },
                    rarityLabel = { r -> its.rarityName(r) },
                    currencyLabel = { c -> its.currencyName(c) },
                )
            }
        }
        CompendiumExportDialog(
            cards = cards,
            suggestedFileBaseName = if (entriesToExport.size == 1) entriesToExport.first().item.name else "items",
            jsonProvider = { exportItemsToJson(entriesToExport.map { it.item }, includeDmNotes = includeDmNotes) },
            onDismiss = { exportEntries = null },
            includeSource = includeSource,
            onIncludeSourceChange = { includeSource = it },
            extraHeaderContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { includeDmNotes = !includeDmNotes }
                        .padding(vertical = 2.dp),
                ) {
                    Checkbox(
                        checked = includeDmNotes,
                        onCheckedChange = { includeDmNotes = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = GrimoireColors.CrimsonError,
                            uncheckedColor = GrimoireColors.BorderBronze,
                            checkmarkColor = Color.White,
                        ),
                    )
                    Text(
                        text = its.includeDmNotes,
                        color = if (includeDmNotes) GrimoireColors.OnErrorContainer else GrimoireColors.ParchmentMuted,
                        fontSize = 12.sp,
                    )
                }
            },
        )
    }

    if (showImportDialog) {
        CompendiumImportDialog(
            title = "${cs.importTitle}: ${its.items}",
            initialIsGlobal = isGlobalOnly,
            allowScopeChange = !isGlobalOnly && projectPath != null,
            existingNamesForScope = { isGlob ->
                (if (isGlob) globalItems else projectItems).map { it.name }.toSet()
            },
            parser = { raw, existing -> CompendiumImporter.parseItems(raw, existing) },
            itemLabel = { it.name },
            onImport = { records, toGlobal, strategy ->
                itemVm.importItems(records, toGlobal, strategy)
            },
            onDismiss = { showImportDialog = false },
        )
    }
}

@Composable
private fun ItemCompactRow(
    entry: ItemEntry,
    selected: Boolean,
    showCheckbox: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val its = strings.items
    val item = entry.item
    val accent = itemRarityColor(item.rarity)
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
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp, 26.dp)
                .background(accent, RoundedCornerShape(2.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(item.name, color = GrimoireColors.ParchmentLight, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = buildList {
                add(item.subCategory?.takeIf { it.isNotBlank() } ?: its.categoryName(item.category))
                add(if (entry.isGlobal) strings.compendium.global else strings.compendium.campaign)
            }.joinToString(" · ")
            Text(sub, color = GrimoireColors.ParchmentDim, fontSize = 11.sp, maxLines = 1)
        }
        item.armorStats?.let {
            MiniBadge("${its.armorClass} ${it.formatAc(its.dexShort, "max.")}", GrimoireColors.GoldBright)
        }
        if (item.isMagical) {
            MiniBadge("✦", Color(0xFFB388EB))
        }
        Text(
            text = if (item.isFavorite) "★" else "☆",
            color = if (item.isFavorite) GrimoireColors.GoldBright else GrimoireColors.ParchmentDim,
            fontSize = 15.sp,
            modifier = Modifier.clickable(onClick = onToggleFavorite).padding(2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemDetailCard(
    entry: ItemEntry,
    canCopyScope: Boolean,
    onEdit: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyScope: () -> Unit,
    onExport: () -> Unit,
    onPopout: (() -> Unit)? = null,
    onCreateEntity: (() -> Unit)? = null,
    onDelete: () -> Unit,
) {
    val its = strings.items
    val cs = strings.compendium
    val item = entry.item
    val accent = itemRarityColor(item.rarity)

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
                Text(item.name, color = GrimoireColors.GoldBright, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${item.subCategory?.takeIf { it.isNotBlank() } ?: its.categoryName(item.category)} · ${its.rarityName(item.rarity)}",
                    color = accent,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniBadge(if (entry.isGlobal) cs.global else cs.campaign, GrimoireColors.ParchmentMuted)
                if (item.isMagical) MiniBadge(its.magical, Color(0xFFB388EB))
                if (item.requiresAttunement) MiniBadge(its.attunement, GrimoireColors.GoldBright)
            }
        }

        GrimoireDivider(color = accent.copy(alpha = 0.45f))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item.cost?.let { StatLine(its.cost, it.format { c -> its.currencyName(c) }) }
            item.weightLb?.let {
                val formatted = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                StatLine(its.weightLb, "$formatted lb")
            }
            if (item.requiresAttunement && !item.attunementRequirement.isNullOrBlank()) {
                StatLine(its.attunementRequirement, item.attunementRequirement)
            }
        }

        item.armorStats?.let { armor ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(its.armorStats, color = GrimoireColors.GoldPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                StatLine(its.armorClass, armor.formatAc(its.dexShort, "max."))
                armor.minStrength?.let { StatLine(its.minStrength, it.toString()) }
                if (armor.stealthDisadvantage) StatLine(its.stealthDisadvantage, "✓")
            }
        }

        item.weaponStats?.let { weapon ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(its.weaponStats, color = GrimoireColors.GoldPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (!weapon.damage.isEmpty()) {
                    DamagePills(weapon.damage, enableRoller = true)
                }
                weapon.versatileDamage?.takeIf { !it.isEmpty() }?.let { vd ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${its.versatileDamage}:", color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                        DamagePills(vd, compact = true, enableRoller = true)
                    }
                }
                if (weapon.attackBonus != 0) {
                    val sign = if (weapon.attackBonus > 0) "+" else ""
                    StatLine(its.attackBonus, "$sign${weapon.attackBonus}")
                }
                weapon.formatRange()?.let { StatLine(its.normalRange, it) }
                if (weapon.properties.isNotEmpty()) {
                    StatLine(its.properties, weapon.properties.joinToString(", "))
                }
            }
        }

        if (item.description.isNotBlank()) {
            Text(item.description, color = GrimoireColors.ParchmentLight, fontSize = 13.5.sp, lineHeight = 20.sp)
        }

        if (!item.dmNotes.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.ErrorContainer, RoundedCornerShape(6.dp))
                    .border(1.dp, GrimoireColors.CrimsonError.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("🔒 ${its.dmNotes}", color = GrimoireColors.OnErrorContainer, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(item.dmNotes, color = GrimoireColors.ParchmentLight, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }

        if (item.tags.isNotEmpty() || !item.source.isNullOrBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item.tags.forEach { tag -> MiniBadge("#$tag", GrimoireColors.GoldMuted) }
                item.source?.let { src -> MiniBadge(src, GrimoireColors.ParchmentDim) }
            }
        }

        GrimoireDivider()

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DetailActionButton(strings.common.edit, onEdit)
            DetailActionButton(if (item.isFavorite) "★ ${cs.favorite}" else "☆ ${cs.favorite}", onToggleFavorite)
            DetailActionButton(cs.duplicate, onDuplicate)
            if (canCopyScope) {
                DetailActionButton(if (entry.isGlobal) cs.copyToCampaign else cs.copyToGlobal, onCopyScope)
            }
            DetailActionButton(cs.export, onExport)
            if (onPopout != null) {
                DetailActionButton(strings.common.openAsWindow, onPopout)
            }
            if (onCreateEntity != null) {
                DetailActionButton(cs.createAsEntity, onCreateEntity)
            }
            TextButton(onClick = onDelete) {
                Text(strings.common.delete, color = GrimoireColors.CrimsonError, fontSize = 12.sp)
            }
        }
    }
}
