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
import androidx.compose.ui.draw.shadow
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
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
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
    onOpenComparisonPopout: ((de.luca.dungeon_master_manager.data.ComparisonPopoutRequest) -> Unit)? = null,
) {
    val itemVm = rememberItemViewModel(projectPath)
    val projectItems by itemVm.projectItems.collectAsState()
    val globalItems by itemVm.globalItems.collectAsState()
    val settings by AppSettingsRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    val its = strings.items
    val cs = strings.compendium

    val worldSettings = de.luca.dungeon_master_manager.data.LocalWorldSettings.current
    val allEntries = remember(projectItems, globalItems, isGlobalOnly, worldSettings.enabledGlobalPacks) {
        buildList {
            if (!isGlobalOnly) projectItems.forEach { add(ItemEntry(it, isGlobal = false)) }
            globalItems
                .filter { it.systemPack in worldSettings.enabledGlobalPacks }
                .forEach { add(ItemEntry(it, isGlobal = true)) }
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
    val availableTags = remember(allEntries) {
        allEntries.flatMap { it.item.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val availableSources = remember(allEntries) {
        allEntries.mapNotNull { it.item.source?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct().sorted()
    }
    val availableWeaponProps = remember(allEntries) {
        allEntries.flatMap { it.item.weaponStats?.properties.orEmpty() }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    var filtersExpanded by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var priceMinText by remember { mutableStateOf("") }
    var priceMaxText by remember { mutableStateOf("") }
    var dmgMinText by remember { mutableStateOf("") }
    var dmgMaxText by remember { mutableStateOf("") }
    var acMinText by remember { mutableStateOf("") }
    var acMaxText by remember { mutableStateOf("") }
    var maxStrText by remember { mutableStateOf("") }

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
    var comparePair by remember { mutableStateOf<Pair<ItemEntry, ItemEntry>?>(null) }
    val compareState by CompendiumComparisonStore.stateFor(projectPath, CompendiumCompareKind.ITEM).collectAsState()
    var compareDockExpanded by remember { mutableStateOf(false) }
    var showCompareMatrix by remember { mutableStateOf(false) }
    val compareEntries = remember(compareState.keys, allEntries) {
        val byKey = allEntries.associateBy { CompendiumEntryKey(it.isGlobal, it.item.id) }
        compareState.keys.mapNotNull { byKey[it] }
    }
    val dockBottomPad = if (compareEntries.isNotEmpty()) 52.dp else 0.dp

    val anySubDialogOpen = showCreateEditor || editingEntry != null || pendingDelete != null || exportEntries != null || detailPopupEntry != null || showImportDialog || showCompareMatrix || comparePair != null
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
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(formatCardsAsText(listOf(card), TextExportFormat.MARKDOWN)))
        de.luca.dungeon_master_manager.data.NotificationCenter.success(cs.copiedToClipboard)
    }
    val viewMode = settings.itemViewMode
    val searchFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        searchFocus.requestFocus()
    }

    Box(modifier = Modifier.fillMaxSize()) {
    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 10f,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.88f)
                .shadow(24.dp, RoundedCornerShape(10.dp))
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
            Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isGlobalOnly) "🛡 ${its.globalItems}" else "🛡 ${its.dialogTitle}",
                        color = LocalCampaignAccent.current.bright,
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
                    if (isMultiSelect && multiSelectedKeys.size == 2) {
                        OutlinedButton(
                            onClick = {
                                val selected = allEntries.filter { "${it.isGlobal}:${it.item.id}" in multiSelectedKeys }
                                if (selected.size == 2) comparePair = selected[0] to selected[1]
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = LocalCampaignAccent.current.bright,
                                disabledContentColor = GrimoireColors.ParchmentDim,
                            ),
                            border = BorderStroke(1.dp, LocalCampaignAccent.current.primary),
                        ) {
                            Text(cs.compareSelected, color = LocalCampaignAccent.current.bright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (isMultiSelect && multiSelectedKeys.isNotEmpty()) {
                        Button(
                            onClick = {
                                exportEntries = allEntries.filter { "${it.isGlobal}:${it.item.id}" in multiSelectedKeys }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LocalCampaignAccent.current.primary,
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
                            containerColor = LocalCampaignAccent.current.primary,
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
                val isNonDefaultFilter = filter.hasActiveFilters &&
                    !(isGlobalOnly && filter.scope == CompendiumScopeFilter.GLOBAL && filter.copy(scope = CompendiumScopeFilter.ALL).hasActiveFilters.not())
                CompactFilterToolbar(
                    query = filter.query,
                    onQueryChange = { filter = filter.copy(query = it) },
                    searchPlaceholder = its.searchHint,
                    searchFocus = searchFocus,
                    scope = filter.scope,
                    onScopeChange = { filter = filter.copy(scope = it) },
                    showScopeFilter = !isGlobalOnly,
                    sortLabel = sortLabel,
                    sortContent = { dismiss ->
                        listOf(
                            ItemSortOrder.NAME_ASC to "${its.sortName} ▲",
                            ItemSortOrder.NAME_DESC to "${its.sortName} ▼",
                            ItemSortOrder.CATEGORY_ASC to "${its.sortCategory} ▲",
                            ItemSortOrder.COST_ASC to its.sortCostAsc,
                            ItemSortOrder.COST_DESC to its.sortCostDesc,
                            ItemSortOrder.WEIGHT_ASC to "${its.sortWeight} ▲",
                            ItemSortOrder.WEIGHT_DESC to "${its.sortWeight} ▼",
                            ItemSortOrder.RARITY_DESC to "${its.sortRarity} ▼",
                            ItemSortOrder.RECENT to its.sortRecent,
                        ).forEach { (order, label) ->
                            DropdownMenuItem(
                                text = { Text(label, color = GrimoireColors.ParchmentLight) },
                                onClick = {
                                    filter = filter.copy(sortOrder = order)
                                    dismiss()
                                },
                            )
                        }
                    },
                    activeFilterCount = filter.activeFilterCount,
                    filtersExpanded = filtersExpanded,
                    onToggleFilters = { filtersExpanded = !filtersExpanded },
                    presetItems = settings.savedItemPresets.map { it.id to it.name },
                    onApplyPreset = { id ->
                        settings.savedItemPresets.firstOrNull { it.id == id }?.let { preset ->
                            filter = preset.filter
                            priceMinText = preset.filter.priceMinBase?.let { (it / 100.0).toString() }.orEmpty()
                            priceMaxText = preset.filter.priceMaxBase?.let { (it / 100.0).toString() }.orEmpty()
                            dmgMinText = preset.filter.damageMin?.toString().orEmpty()
                            dmgMaxText = preset.filter.damageMax?.toString().orEmpty()
                            acMinText = preset.filter.armorAcMin?.toString().orEmpty()
                            acMaxText = preset.filter.armorAcMax?.toString().orEmpty()
                            maxStrText = preset.filter.maxStrengthAllowed?.toString().orEmpty()
                        }
                    },
                    onDeletePreset = { id ->
                        scope.launch { AppSettingsRepository.deleteItemPreset(id) }
                    },
                    onRequestSavePreset = { showSavePresetDialog = true },
                    hasActiveFilters = isNonDefaultFilter,
                    onResetFilters = {
                        filter = ItemFilterState(scope = if (isGlobalOnly) CompendiumScopeFilter.GLOBAL else CompendiumScopeFilter.ALL)
                        priceMinText = ""
                        priceMaxText = ""
                        dmgMinText = ""
                        dmgMaxText = ""
                        acMinText = ""
                        acMaxText = ""
                        maxStrText = ""
                    },
                )

                val activeChips = buildList {
                    if (!isGlobalOnly && filter.scope != CompendiumScopeFilter.ALL) {
                        val lbl = if (filter.scope == CompendiumScopeFilter.CAMPAIGN) cs.campaign else cs.global
                        add(ActiveFilterChipItem(lbl) { filter = filter.copy(scope = CompendiumScopeFilter.ALL) })
                    }
                    filter.categories.forEach { cat ->
                        add(ActiveFilterChipItem(its.categoryName(cat)) { filter = filter.copy(categories = filter.categories - cat) })
                    }
                    filter.rarities.forEach { rId ->
                        add(ActiveFilterChipItem(rId) { filter = filter.copy(rarities = filter.rarities - rId) })
                    }
                    filter.rarity?.let { r ->
                        add(ActiveFilterChipItem(its.rarityName(r)) { filter = filter.copy(rarity = null) })
                    }
                    if (filter.magicalOnly) add(ActiveFilterChipItem(its.magical) { filter = filter.copy(magicalOnly = false) })
                    if (filter.attunementOnly) add(ActiveFilterChipItem(its.attunement) { filter = filter.copy(attunementOnly = false) })
                    if (filter.stealthOkOnly) add(ActiveFilterChipItem(its.stealthOk) { filter = filter.copy(stealthOkOnly = false) })
                    if (filter.favoritesOnly) add(ActiveFilterChipItem("★ ${cs.favoritesOnly}") { filter = filter.copy(favoritesOnly = false) })
                    filter.weaponProperties.forEach { p ->
                        add(ActiveFilterChipItem(p) { filter = filter.copy(weaponProperties = filter.weaponProperties - p) })
                    }
                    filter.tags.forEach { t ->
                        add(ActiveFilterChipItem("#$t") { filter = filter.copy(tags = filter.tags - t) })
                    }
                    filter.sources.forEach { s ->
                        add(ActiveFilterChipItem(s) { filter = filter.copy(sources = filter.sources - s) })
                    }
                    if (filter.includeNoSource) add(ActiveFilterChipItem(cs.noSource) { filter = filter.copy(includeNoSource = false) })
                    if (filter.priceMinBase != null || filter.priceMaxBase != null) {
                        val minG = filter.priceMinBase?.let { it / 100.0 } ?: 0.0
                        val maxG = filter.priceMaxBase?.let { (it / 100.0).toString() } ?: "∞"
                        add(ActiveFilterChipItem("${its.cost}: $minG–$maxG GP") {
                            filter = filter.copy(priceMinBase = null, priceMaxBase = null)
                            priceMinText = ""
                            priceMaxText = ""
                        })
                    }
                    filter.damageTypes.forEach { dt ->
                        add(ActiveFilterChipItem(dt) { filter = filter.copy(damageTypes = filter.damageTypes - dt) })
                    }
                    if (filter.armorAcMin != null || filter.armorAcMax != null) {
                        add(ActiveFilterChipItem("${its.armorClass}: ${filter.armorAcMin ?: 0}–${filter.armorAcMax ?: "∞"}") {
                            filter = filter.copy(armorAcMin = null, armorAcMax = null)
                            acMinText = ""
                            acMaxText = ""
                        })
                    }
                }
                if (activeChips.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    ActiveFilterChipRow(activeChips)
                }

                androidx.compose.animation.AnimatedVisibility(visible = filtersExpanded) {
                    val drawerScroll = rememberScrollState()
                    val smoothScroll = rememberSmoothScrollEnabled()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .padding(top = 8.dp)
                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(8.dp))
                            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(8.dp)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .smoothMouseWheelScroll(drawerScroll, enabled = smoothScroll)
                                .verticalScroll(drawerScroll)
                                .padding(top = 10.dp, bottom = 10.dp, start = 12.dp, end = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FilterSectionBlock(its.category) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ItemCategory.entries.forEach { cat ->
                                        FilterChipSmall(its.categoryName(cat), cat in filter.categories) {
                                            val next = if (cat in filter.categories) filter.categories - cat else filter.categories + cat
                                            filter = filter.copy(categories = next)
                                        }
                                    }
                                }
                            }
                            FilterSectionBlock(its.rarity) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ItemRarity.entries.forEach { r ->
                                        val selected = r.name in filter.rarities || filter.rarity == r
                                        FilterChipSmall(its.rarityName(r), selected) {
                                            val next = if (r.name in filter.rarities) filter.rarities - r.name else filter.rarities + r.name
                                            filter = filter.copy(rarities = next, rarity = null)
                                        }
                                    }
                                }
                            }
                            FilterSectionBlock("${cs.priceRange} (GP)") {
                                NumericRangeInput(
                                    minText = priceMinText,
                                    maxText = priceMaxText,
                                    onMinChange = {
                                        priceMinText = it
                                        filter = filter.copy(priceMinBase = it.trim().replace(',', '.').toDoubleOrNull()?.times(100.0))
                                    },
                                    onMaxChange = {
                                        priceMaxText = it
                                        filter = filter.copy(priceMaxBase = it.trim().replace(',', '.').toDoubleOrNull()?.times(100.0))
                                    },
                                )
                            }
                            FilterSectionBlock(cs.damageTypes) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    DamageType.entries.filter { it != DamageType.CUSTOM }.forEach { dt ->
                                        FilterChipSmall(strings.damage.typeName(dt), dt.name in filter.damageTypes) {
                                            val next = if (dt.name in filter.damageTypes) filter.damageTypes - dt.name else filter.damageTypes + dt.name
                                            filter = filter.copy(damageTypes = next)
                                        }
                                    }
                                }
                            }
                            FilterSectionBlock(cs.damageRange) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilterChipSmall(cs.metricMin, filter.damageMetric == DamageFilterMetric.MIN) {
                                        filter = filter.copy(damageMetric = DamageFilterMetric.MIN)
                                    }
                                    FilterChipSmall(cs.metricAvg, filter.damageMetric == DamageFilterMetric.AVERAGE) {
                                        filter = filter.copy(damageMetric = DamageFilterMetric.AVERAGE)
                                    }
                                    FilterChipSmall(cs.metricMax, filter.damageMetric == DamageFilterMetric.MAX) {
                                        filter = filter.copy(damageMetric = DamageFilterMetric.MAX)
                                    }
                                    NumericRangeInput(
                                        minText = dmgMinText,
                                        maxText = dmgMaxText,
                                        onMinChange = {
                                            dmgMinText = it
                                            filter = filter.copy(damageMin = it.trim().replace(',', '.').toDoubleOrNull())
                                        },
                                        onMaxChange = {
                                            dmgMaxText = it
                                            filter = filter.copy(damageMax = it.trim().replace(',', '.').toDoubleOrNull())
                                        },
                                    )
                                }
                            }
                            if (availableWeaponProps.isNotEmpty()) {
                                FilterSectionBlock(cs.weaponProperties) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        availableWeaponProps.forEach { prop ->
                                            FilterChipSmall(prop, prop in filter.weaponProperties) {
                                                val next = if (prop in filter.weaponProperties) filter.weaponProperties - prop else filter.weaponProperties + prop
                                                filter = filter.copy(weaponProperties = next)
                                            }
                                        }
                                    }
                                }
                            }
                            FilterSectionBlock(cs.armorFilters) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    NumericRangeInput(
                                        minText = acMinText,
                                        maxText = acMaxText,
                                        onMinChange = {
                                            acMinText = it
                                            filter = filter.copy(armorAcMin = it.trim().toIntOrNull())
                                        },
                                        onMaxChange = {
                                            acMaxText = it
                                            filter = filter.copy(armorAcMax = it.trim().toIntOrNull())
                                        },
                                        minPlaceholder = cs.minAc,
                                        maxPlaceholder = cs.maxAc,
                                    )
                                    FilterChipSmall(its.stealthOk, filter.stealthOkOnly) {
                                        filter = filter.copy(stealthOkOnly = !filter.stealthOkOnly)
                                    }
                                }
                            }
                            if (availableTags.isNotEmpty()) {
                                FilterSectionBlock(its.tags) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        availableTags.forEach { t ->
                                            FilterChipSmall("#$t", t in filter.tags) {
                                                val next = if (t in filter.tags) filter.tags - t else filter.tags + t
                                                filter = filter.copy(tags = next)
                                            }
                                        }
                                    }
                                }
                            }
                            FilterSectionBlock(cs.sources) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    availableSources.forEach { s ->
                                        FilterChipSmall(s, s in filter.sources) {
                                            val next = if (s in filter.sources) filter.sources - s else filter.sources + s
                                            filter = filter.copy(sources = next)
                                        }
                                    }
                                    FilterChipSmall(cs.noSource, filter.includeNoSource) {
                                        filter = filter.copy(includeNoSource = !filter.includeNoSource)
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChipSmall(its.magical, filter.magicalOnly) {
                                    filter = filter.copy(magicalOnly = !filter.magicalOnly)
                                }
                                FilterChipSmall(its.attunement, filter.attunementOnly) {
                                    filter = filter.copy(attunementOnly = !filter.attunementOnly)
                                }
                                FilterChipSmall("★ ${cs.favoritesOnly}", filter.favoritesOnly) {
                                    filter = filter.copy(favoritesOnly = !filter.favoritesOnly)
                                }
                                FilterChipSmall("🖼 ${cs.hasImageOnly}", filter.hasImageOnly) {
                                    filter = filter.copy(hasImageOnly = !filter.hasImageOnly)
                                }
                            }
                        }
                        GrimoireVerticalScrollbar(
                            adapter = rememberScrollbarAdapter(drawerScroll),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                        )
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
                                            .padding(end = 10.dp, bottom = dockBottomPad),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(filteredEntries, key = { "${it.isGlobal}:${it.item.id}" }) { entry ->
                                            val key = "${entry.isGlobal}:${entry.item.id}"
                                            val entryKey = CompendiumEntryKey(entry.isGlobal, entry.item.id)
                                            val inComparison = entryKey in compareState.keys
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
                                                    inComparison = inComparison,
                                                    onToggleCompare = {
                                                        CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.ITEM, entryKey)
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
                                                    inComparison = inComparison,
                                                    onToggleCompare = {
                                                        CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.ITEM, entryKey)
                                                    },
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
                                            val selKey = CompendiumEntryKey(selectedEntry.isGlobal, selectedEntry.item.id)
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
                                                projectPath = projectPath,
                                                inComparison = selKey in compareState.keys,
                                                onToggleCompare = {
                                                    CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.ITEM, selKey)
                                                },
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
                                        Text(cs.columnStats, color = LocalCampaignAccent.current.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.4f))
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
                                        val formattedCost = item.cost?.let { c ->
                                            val shown = if (worldSettings.normalizeCurrencyDisplay) worldSettings.normalizeCost(c) else c
                                            shown.formatEntries(strings.locale, worldSettings::currencyLabel)
                                        }
                                        Text(formattedCost ?: "-", color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, modifier = Modifier.weight(0.9f))
                                        Text(item.weightLb?.let { "$it ${worldSettings.weightUnit}" } ?: "-", color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, modifier = Modifier.weight(0.7f))
                                        Text(its.rarityName(item.rarity), color = itemRarityColor(item.rarity), fontSize = 11.sp, modifier = Modifier.weight(1f))
                                        val rowEntryKey = CompendiumEntryKey(entry.isGlobal, item.id)
                                        CompareToggleIconButton(
                                            inComparison = rowEntryKey in compareState.keys,
                                            onToggle = {
                                                CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.ITEM, rowEntryKey)
                                            },
                                            contentDescription = "${cs.compareToggle}: ${item.name}",
                                            modifier = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                    val rowMenuEntryKey = CompendiumEntryKey(entry.isGlobal, item.id)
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
                                        inComparison = rowMenuEntryKey in compareState.keys,
                                        onToggleCompare = {
                                            CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.ITEM, rowMenuEntryKey)
                                        },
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
                                            CompendiumGridBanner(
                                                imageFilePath = item.imageFilePath,
                                                isGlobal = entry.isGlobal,
                                                projectPath = projectPath,
                                                contentDescription = item.name,
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(item.name, color = GrimoireColors.ParchmentLight, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                val gridEntryKey = CompendiumEntryKey(entry.isGlobal, item.id)
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    CompareToggleIconButton(
                                                        inComparison = gridEntryKey in compareState.keys,
                                                        onToggle = {
                                                            CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.ITEM, gridEntryKey)
                                                        },
                                                        contentDescription = "${cs.compareToggle}: ${item.name}",
                                                    )
                                                    if (isMultiSelect) {
                                                        Checkbox(
                                                            checked = key in multiSelectedKeys,
                                                            onCheckedChange = { checked ->
                                                                multiSelectedKeys = if (checked) multiSelectedKeys + key else multiSelectedKeys - key
                                                            },
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    } else if (item.isFavorite) {
                                                        Text("★", color = LocalCampaignAccent.current.bright, fontSize = 14.sp)
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "${its.categoryName(item.category)} · ${its.rarityName(item.rarity)}",
                                                color = accent,
                                                fontSize = 11.sp,
                                            )
                                            item.armorStats?.let {
                                                Text("${its.armorClass}: ${it.formatAc(its.dexShort, "max.")}", color = LocalCampaignAccent.current.bright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                                        inComparison = CompendiumEntryKey(entry.isGlobal, item.id) in compareState.keys,
                                        onToggleCompare = {
                                            CompendiumComparisonStore.toggle(
                                                projectPath,
                                                CompendiumCompareKind.ITEM,
                                                CompendiumEntryKey(entry.isGlobal, item.id),
                                            )
                                        },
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
            if (compareEntries.isNotEmpty()) {
                CompendiumCompareDock(
                    items = compareEntries.map { entry ->
                        val item = entry.item
                        val stat = item.armorStats?.let { "${its.armorClass} ${it.formatAc(its.dexShort, "max.")}" }
                            ?: item.cost?.formatEntries(strings.locale, worldSettings::currencyLabel)
                            ?: its.categoryName(item.category)
                        CompareDockItem(
                            key = CompendiumEntryKey(entry.isGlobal, item.id),
                            name = item.name,
                            subtitle = stat,
                        )
                    },
                    expanded = compareDockExpanded,
                    onToggleExpanded = { compareDockExpanded = !compareDockExpanded },
                    onMoveUp = { idx -> CompendiumComparisonStore.move(projectPath, CompendiumCompareKind.ITEM, idx, idx - 1) },
                    onMoveDown = { idx -> CompendiumComparisonStore.move(projectPath, CompendiumCompareKind.ITEM, idx, idx + 1) },
                    onRemove = { key -> CompendiumComparisonStore.remove(projectPath, CompendiumCompareKind.ITEM, key) },
                    onClear = {
                        CompendiumComparisonStore.clear(projectPath, CompendiumCompareKind.ITEM)
                        compareDockExpanded = false
                    },
                    onOpenCompare = {
                        if (compareEntries.size >= 2) {
                            showCompareMatrix = true
                        }
                    },
                    onOpenComparePopout = onOpenComparisonPopout?.let { cb ->
                        {
                            cb(
                                de.luca.dungeon_master_manager.data.ComparisonPopoutRequest(
                                    kind = CompendiumCompareKind.ITEM,
                                    projectPath = projectPath.orEmpty(),
                                    isGlobalOnly = isGlobalOnly,
                                )
                            )
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                )
            }
            } // end Surface Box
        }
    }

    if (showCreateEditor) {
        ItemEditorDialog(
            initialItem = null,
            initialIsGlobal = isGlobalOnly,
            allowScopeChange = !isGlobalOnly && projectPath != null,
            projectPath = projectPath,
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
            projectPath = projectPath,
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
            title = { Text(its.deleteTitle, color = LocalCampaignAccent.current.bright) },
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
                            projectPath = projectPath,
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
        var hidePrices by remember { mutableStateOf(true) }
        var hidePotionEffects by remember { mutableStateOf(true) }
        var unidentifiedMode by remember { mutableStateOf(false) }
        var unidentifiedCoverName by remember { mutableStateOf("") }
        val dmgStrings = strings.damage
        val isGerman = strings.locale.language == "de"
        val coverOverride = if (unidentifiedMode && entriesToExport.size == 1) unidentifiedCoverName else null
        val cards = remember(entriesToExport, includeDmNotes, includeSource, hidePrices, hidePotionEffects, unidentifiedMode, unidentifiedCoverName, I18n.language) {
            entriesToExport.map {
                it.item.toExportableCard(
                    useGerman = isGerman,
                    includeDmNotes = includeDmNotes,
                    includeSource = includeSource,
                    unidentifiedMode = unidentifiedMode,
                    hidePrice = hidePrices,
                    hidePotionEffects = hidePotionEffects,
                    unidentifiedNameOverride = coverOverride,
                    dieLetter = dmgStrings.dieLetter,
                    damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
                    scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
                    categoryLabel = { cat -> its.categoryName(cat) },
                    rarityLabel = { r -> its.rarityName(r) },
                    currencyLabel = { c -> its.currencyName(c) },
                ).let { card ->
                    val resolved = CompendiumImageStorage.resolveImageFile(it.item.imageFilePath, it.isGlobal, projectPath)?.absolutePath
                    card.copy(imageFilePath = resolved)
                }
            }
        }
        val jsonOptions = ItemJsonExportOptions(
            includeDmNotes = includeDmNotes,
            hidePrices = hidePrices,
            hidePotionEffects = hidePotionEffects,
            unidentifiedMode = unidentifiedMode,
            unidentifiedNameOverride = coverOverride,
        )
        CompendiumExportDialog(
            cards = cards,
            suggestedFileBaseName = if (entriesToExport.size == 1) entriesToExport.first().item.name else "items",
            jsonProvider = { exportItemsToJson(entriesToExport.map { it.item }, options = jsonOptions) },
            jsonCacheKey = jsonOptions,
            encryptedProvider = { includeThumbs ->
                val fileById = entriesToExport.associate { entry ->
                    entry.item.id to CompendiumImageStorage.resolveImageFile(entry.item.imageFilePath, entry.isGlobal, projectPath)
                }
                exportItemsToEncryptedCode(
                    items = entriesToExport.map { it.item },
                    options = jsonOptions,
                    imageFileResolver = { item -> fileById[item.id] },
                    includeThumbnails = includeThumbs,
                    useGerman = isGerman,
                )
            },
            encryptedCacheKey = jsonOptions,
            onDismiss = { exportEntries = null },
            includeSource = includeSource,
            onIncludeSourceChange = { includeSource = it },
            extraHeaderContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { hidePrices = !hidePrices }
                        .padding(vertical = 2.dp, horizontal = 4.dp),
                ) {
                    Checkbox(
                        checked = hidePrices,
                        onCheckedChange = { hidePrices = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = LocalCampaignAccent.current.primary,
                            uncheckedColor = GrimoireColors.BorderBronze,
                            checkmarkColor = GrimoireColors.Background,
                        ),
                    )
                    Text(
                        text = cs.hidePrices,
                        color = if (hidePrices) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                        fontSize = 12.sp,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { hidePotionEffects = !hidePotionEffects }
                        .padding(vertical = 2.dp, horizontal = 4.dp),
                ) {
                    Checkbox(
                        checked = hidePotionEffects,
                        onCheckedChange = { hidePotionEffects = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = LocalCampaignAccent.current.primary,
                            uncheckedColor = GrimoireColors.BorderBronze,
                            checkmarkColor = GrimoireColors.Background,
                        ),
                    )
                    Text(
                        text = cs.hidePotionEffects,
                        color = if (hidePotionEffects) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                        fontSize = 12.sp,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { unidentifiedMode = !unidentifiedMode }
                        .padding(vertical = 2.dp, horizontal = 4.dp),
                ) {
                    Checkbox(
                        checked = unidentifiedMode,
                        onCheckedChange = { unidentifiedMode = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = LocalCampaignAccent.current.primary,
                            uncheckedColor = GrimoireColors.BorderBronze,
                            checkmarkColor = GrimoireColors.Background,
                        ),
                    )
                    Text(
                        text = cs.unidentifiedMode,
                        color = if (unidentifiedMode) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                        fontSize = 12.sp,
                    )
                }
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
                if (unidentifiedMode && entriesToExport.size == 1) {
                    OutlinedTextField(
                        value = unidentifiedCoverName,
                        onValueChange = { unidentifiedCoverName = it },
                        label = { Text(cs.unidentifiedCoverName, fontSize = 11.sp) },
                        placeholder = { Text(cs.unidentifiedCoverNameHint, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            },
        )
    }

    if (showCompareMatrix) {
        ItemComparisonOverlay(
            projectPath = projectPath,
            allEntries = allEntries,
            onEditEntry = { entry -> editingEntry = entry },
            onOpenItemPopout = onOpenItemPopout,
            onCreateEntityFromItem = onCreateEntityFromItem,
            onOpenAsWindow = onOpenComparisonPopout?.let { cb ->
                {
                    cb(
                        de.luca.dungeon_master_manager.data.ComparisonPopoutRequest(
                            kind = CompendiumCompareKind.ITEM,
                            projectPath = projectPath.orEmpty(),
                            isGlobalOnly = isGlobalOnly,
                        )
                    )
                }
            },
            onDismiss = { showCompareMatrix = false },
        )
    }

    comparePair?.let { (left, right) ->
        ItemCompareDialog(left = left, right = right, onDismiss = { comparePair = null })
    }

    if (showSavePresetDialog) {
        SavePresetDialog(
            onSave = { presetName ->
                scope.launch { AppSettingsRepository.saveItemPreset(presetName, filter) }
                showSavePresetDialog = false
            },
            onDismiss = { showSavePresetDialog = false },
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
    } // end ItemManagerDialog root Box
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
    inComparison: Boolean = false,
    onToggleCompare: (() -> Unit)? = null,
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
            .border(1.dp, if (selected) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronzeSubtle, shape)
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
            MiniBadge("${its.armorClass} ${it.formatAc(its.dexShort, "max.")}", LocalCampaignAccent.current.bright)
        }
        if (item.isMagical) {
            MiniBadge("✦", Color(0xFFB388EB))
        }
        if (onToggleCompare != null) {
            CompareToggleIconButton(
                inComparison = inComparison,
                onToggle = onToggleCompare,
                contentDescription = "${strings.compendium.compareToggle}: ${item.name}",
            )
        }
        Text(
            text = if (item.isFavorite) "★" else "☆",
            color = if (item.isFavorite) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentDim,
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
    projectPath: String? = null,
    inComparison: Boolean = false,
    onToggleCompare: (() -> Unit)? = null,
) {
    val its = strings.items
    val cs = strings.compendium
    val item = entry.item
    val accent = itemRarityColor(item.rarity)
    var showLightbox by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CompendiumThumbnail(
                imageFilePath = item.imageFilePath,
                isGlobal = entry.isGlobal,
                projectPath = projectPath,
                contentDescription = item.name,
                size = 88.dp,
                onClick = { showLightbox = true },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, color = LocalCampaignAccent.current.bright, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "${item.subCategory?.takeIf { it.isNotBlank() } ?: its.categoryName(item.category)} · ${its.rarityName(item.rarity)}",
                    color = accent,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onToggleCompare != null) {
                    CompareToggleIconButton(
                        inComparison = inComparison,
                        onToggle = onToggleCompare,
                        contentDescription = "${cs.compareToggle}: ${item.name}",
                    )
                }
                MiniBadge(if (entry.isGlobal) cs.global else cs.campaign, GrimoireColors.ParchmentMuted)
                if (item.isMagical) MiniBadge(its.magical, Color(0xFFB388EB))
                if (item.requiresAttunement) MiniBadge(its.attunement, LocalCampaignAccent.current.bright)
            }
        }

        GrimoireDivider(color = accent.copy(alpha = 0.45f))

        if (showLightbox && !item.imageFilePath.isNullOrBlank()) {
            CompendiumImageLightbox(
                title = item.name,
                imageFilePath = item.imageFilePath,
                isGlobal = entry.isGlobal,
                projectPath = projectPath,
                onDismiss = { showLightbox = false },
            )
        }

        val detailWorldSettings = de.luca.dungeon_master_manager.data.LocalWorldSettings.current
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item.cost?.let { c ->
                val shown = if (detailWorldSettings.normalizeCurrencyDisplay) detailWorldSettings.normalizeCost(c) else c
                StatLine(its.cost, shown.formatEntries(strings.locale, detailWorldSettings::currencyLabel))
            }
            item.weightLb?.let {
                val formatted = if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                StatLine(its.sortWeight, "$formatted ${detailWorldSettings.weightUnit}")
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
                Text(its.armorStats, color = LocalCampaignAccent.current.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                Text(its.weaponStats, color = LocalCampaignAccent.current.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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

        item.consumableEffect?.takeIf { !it.isEmpty() }?.let { effect ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(its.consumableEffect, color = LocalCampaignAccent.current.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                DamagePills(effect, enableRoller = true)
            }
        }

        if (item.description.isNotBlank()) {
            Text(item.description, color = GrimoireColors.ParchmentLight, fontSize = 13.5.sp, lineHeight = 20.sp)
        }

        if (!item.hiddenEffectDescription.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                    .border(1.dp, LocalCampaignAccent.current.primary.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("🧪 ${its.hiddenEffectDescription}", color = LocalCampaignAccent.current.bright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(item.hiddenEffectDescription, color = GrimoireColors.ParchmentLight, fontSize = 13.sp, lineHeight = 19.sp)
            }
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
                item.tags.forEach { tag -> MiniBadge("#$tag", LocalCampaignAccent.current.muted) }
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
