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
import de.luca.dungeon_master_manager.ui.components.rememberSpellViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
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
    onOpenComparisonPopout: ((de.luca.dungeon_master_manager.data.ComparisonPopoutRequest) -> Unit)? = null,
) {
    val spellVm = rememberSpellViewModel(projectPath)
    val projectSpells by spellVm.projectSpells.collectAsState()
    val globalSpells by spellVm.globalSpells.collectAsState()
    val settings by AppSettingsRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    val ss = strings.spells
    val cs = strings.compendium

    val worldSettings = de.luca.dungeon_master_manager.data.LocalWorldSettings.current
    val allEntries = remember(projectSpells, globalSpells, isGlobalOnly, worldSettings.enabledGlobalPacks) {
        buildList {
            if (!isGlobalOnly) {
                projectSpells.forEach { add(SpellEntry(it, isGlobal = false)) }
            }
            globalSpells
                .filter { it.systemPack in worldSettings.enabledGlobalPacks }
                .forEach { add(SpellEntry(it, isGlobal = true)) }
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
    val availableTags = remember(allEntries) {
        allEntries.flatMap { it.spell.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val availableSources = remember(allEntries) {
        allEntries.mapNotNull { it.spell.source?.trim()?.takeIf { s -> s.isNotEmpty() } }.distinct().sorted()
    }
    var filtersExpanded by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var dmgMinText by remember { mutableStateOf("") }
    var dmgMaxText by remember { mutableStateOf("") }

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
    var comparePair by remember { mutableStateOf<Pair<SpellEntry, SpellEntry>?>(null) }
    val compareState by CompendiumComparisonStore.stateFor(projectPath, CompendiumCompareKind.SPELL).collectAsState()
    var compareDockExpanded by remember { mutableStateOf(false) }
    var showCompareMatrix by remember { mutableStateOf(false) }
    val compareEntries = remember(compareState.keys, allEntries) {
        val byKey = allEntries.associateBy { CompendiumEntryKey(it.isGlobal, it.spell.id) }
        compareState.keys.mapNotNull { byKey[it] }
    }
    val dockBottomPad = if (compareEntries.isNotEmpty()) 52.dp else 0.dp

    val anySubDialogOpen = showCreateEditor || editingEntry != null || pendingDelete != null || exportEntries != null || detailPopupEntry != null || showImportDialog || showCompareMatrix || comparePair != null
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
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(formatCardsAsText(listOf(card), TextExportFormat.MARKDOWN)))
        de.luca.dungeon_master_manager.data.NotificationCenter.success(cs.copiedToClipboard)
    }
    val viewMode = settings.spellViewMode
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
            Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isGlobalOnly) "✦ ${ss.globalSpells}" else "✦ ${worldSettings.spellSystem.menuLabel?.takeIf { it.isNotBlank() } ?: ss.dialogTitle}",
                        color = LocalCampaignAccent.current.bright,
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
                    if (isMultiSelect && multiSelectedKeys.size == 2) {
                        OutlinedButton(
                            onClick = {
                                val selected = allEntries.filter { "${it.isGlobal}:${it.spell.id}" in multiSelectedKeys }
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
                                exportEntries = allEntries.filter { "${it.isGlobal}:${it.spell.id}" in multiSelectedKeys }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LocalCampaignAccent.current.primary,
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
                            containerColor = LocalCampaignAccent.current.primary,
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

                val sortLabel = when (filter.sortOrder) {
                    SpellSortOrder.LEVEL_ASC -> "${ss.sortLevel} ▲"
                    SpellSortOrder.LEVEL_DESC -> "${ss.sortLevel} ▼"
                    SpellSortOrder.NAME_ASC -> "${ss.sortName} ▲"
                    SpellSortOrder.NAME_DESC -> "${ss.sortName} ▼"
                    SpellSortOrder.SCHOOL_ASC -> "${ss.sortSchool} ▲"
                    SpellSortOrder.SCHOOL_DESC -> "${ss.sortSchool} ▼"
                    SpellSortOrder.RECENT -> ss.sortRecent
                }
                val isNonDefaultFilter = filter.hasActiveFilters &&
                    !(isGlobalOnly && filter.scope == CompendiumScopeFilter.GLOBAL && filter.copy(scope = CompendiumScopeFilter.ALL).hasActiveFilters.not())
                CompactFilterToolbar(
                    query = filter.query,
                    onQueryChange = { filter = filter.copy(query = it) },
                    searchPlaceholder = ss.searchHint,
                    searchFocus = searchFocus,
                    scope = filter.scope,
                    onScopeChange = { filter = filter.copy(scope = it) },
                    showScopeFilter = !isGlobalOnly,
                    sortLabel = sortLabel,
                    sortContent = { dismiss ->
                        listOf(
                            SpellSortOrder.LEVEL_ASC to "${ss.sortLevel} ▲",
                            SpellSortOrder.LEVEL_DESC to "${ss.sortLevel} ▼",
                            SpellSortOrder.NAME_ASC to "${ss.sortName} ▲",
                            SpellSortOrder.NAME_DESC to "${ss.sortName} ▼",
                            SpellSortOrder.SCHOOL_ASC to "${ss.sortSchool} ▲",
                            SpellSortOrder.SCHOOL_DESC to "${ss.sortSchool} ▼",
                            SpellSortOrder.RECENT to ss.sortRecent,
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
                    presetItems = settings.savedSpellPresets.map { it.id to it.name },
                    onApplyPreset = { id ->
                        settings.savedSpellPresets.firstOrNull { it.id == id }?.let { preset ->
                            filter = preset.filter
                            dmgMinText = preset.filter.damageMin?.toString().orEmpty()
                            dmgMaxText = preset.filter.damageMax?.toString().orEmpty()
                        }
                    },
                    onDeletePreset = { id ->
                        scope.launch { AppSettingsRepository.deleteSpellPreset(id) }
                    },
                    onRequestSavePreset = { showSavePresetDialog = true },
                    hasActiveFilters = isNonDefaultFilter,
                    onResetFilters = {
                        filter = SpellFilterState(scope = if (isGlobalOnly) CompendiumScopeFilter.GLOBAL else CompendiumScopeFilter.ALL)
                        dmgMinText = ""
                        dmgMaxText = ""
                    },
                )

                val activeChips = buildList {
                    if (!isGlobalOnly && filter.scope != CompendiumScopeFilter.ALL) {
                        val lbl = if (filter.scope == CompendiumScopeFilter.CAMPAIGN) cs.campaign else cs.global
                        add(ActiveFilterChipItem(lbl) { filter = filter.copy(scope = CompendiumScopeFilter.ALL) })
                    }
                    if (filter.levelMin != null || filter.levelMax != null) {
                        add(ActiveFilterChipItem("${ss.level} ${filter.levelMin ?: 0}–${filter.levelMax ?: 9}") {
                            filter = filter.copy(levelMin = null, levelMax = null)
                        })
                    }
                    if (filter.levels.isNotEmpty()) {
                        add(ActiveFilterChipItem("${ss.level}: ${filter.levels.sorted().joinToString(",")}") {
                            filter = filter.copy(levels = emptySet())
                        })
                    }
                    filter.schools.forEach { scId ->
                        add(ActiveFilterChipItem(scId) { filter = filter.copy(schools = filter.schools - scId) })
                    }
                    filter.school?.let { sc ->
                        add(ActiveFilterChipItem(ss.schoolName(sc)) { filter = filter.copy(school = null) })
                    }
                    filter.classes.forEach { cls ->
                        add(ActiveFilterChipItem(cls) { filter = filter.copy(classes = filter.classes - cls) })
                    }
                    filter.tags.forEach { t ->
                        add(ActiveFilterChipItem("#$t") { filter = filter.copy(tags = filter.tags - t) })
                    }
                    filter.sources.forEach { s ->
                        add(ActiveFilterChipItem(s) { filter = filter.copy(sources = filter.sources - s) })
                    }
                    if (filter.includeNoSource) {
                        add(ActiveFilterChipItem(cs.noSource) { filter = filter.copy(includeNoSource = false) })
                    }
                    filter.damageTypes.forEach { dt ->
                        add(ActiveFilterChipItem(dt) { filter = filter.copy(damageTypes = filter.damageTypes - dt) })
                    }
                    if (filter.damageMin != null || filter.damageMax != null) {
                        val mLbl = when (filter.damageMetric) {
                            DamageFilterMetric.MIN -> cs.metricMin
                            DamageFilterMetric.AVERAGE -> cs.metricAvg
                            DamageFilterMetric.MAX -> cs.metricMax
                        }
                        add(ActiveFilterChipItem("$mLbl: ${filter.damageMin ?: "0"}–${filter.damageMax ?: "∞"}") {
                            filter = filter.copy(damageMin = null, damageMax = null)
                            dmgMinText = ""
                            dmgMaxText = ""
                        })
                    }
                    if (filter.hasDamageOnly) {
                        add(ActiveFilterChipItem(cs.damageRange) { filter = filter.copy(hasDamageOnly = false) })
                    }
                    if (filter.concentrationOnly) {
                        add(ActiveFilterChipItem(ss.concentration) { filter = filter.copy(concentrationOnly = false) })
                    }
                    if (filter.ritualOnly) {
                        add(ActiveFilterChipItem(ss.ritual) { filter = filter.copy(ritualOnly = false) })
                    }
                    if (filter.noVerbalOnly) {
                        add(ActiveFilterChipItem(ss.noVerbal) { filter = filter.copy(noVerbalOnly = false) })
                    }
                    if (filter.favoritesOnly) {
                        add(ActiveFilterChipItem("★ ${cs.favoritesOnly}") { filter = filter.copy(favoritesOnly = false) })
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
                            FilterSectionBlock(cs.levelRange) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterChipSmall(cs.all, filter.levelMin == null && filter.levelMax == null) {
                                        filter = filter.copy(levelMin = null, levelMax = null, levels = emptySet())
                                    }
                                    FilterChipSmall(ss.cantrip, filter.levelMin == 0 && filter.levelMax == 0) {
                                        filter = filter.copy(levelMin = 0, levelMax = 0, levels = emptySet())
                                    }
                                    FilterChipSmall("1–3", filter.levelMin == 1 && filter.levelMax == 3) {
                                        filter = filter.copy(levelMin = 1, levelMax = 3, levels = emptySet())
                                    }
                                    FilterChipSmall("4–6", filter.levelMin == 4 && filter.levelMax == 6) {
                                        filter = filter.copy(levelMin = 4, levelMax = 6, levels = emptySet())
                                    }
                                    FilterChipSmall("7–9", filter.levelMin == 7 && filter.levelMax == 9) {
                                        filter = filter.copy(levelMin = 7, levelMax = 9, levels = emptySet())
                                    }
                                }
                            }
                            FilterSectionBlock(ss.school) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SpellSchool.entries.forEach { sc ->
                                        val selected = sc.name in filter.schools || filter.school == sc
                                        FilterChipSmall(ss.schoolName(sc), selected) {
                                            val next = if (sc.name in filter.schools) filter.schools - sc.name else filter.schools + sc.name
                                            filter = filter.copy(schools = next, school = null)
                                        }
                                    }
                                }
                            }
                            if (availableClasses.isNotEmpty()) {
                                FilterSectionBlock(ss.classes) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        availableClasses.forEach { cls ->
                                            FilterChipSmall(cls, cls in filter.classes) {
                                                val next = if (cls in filter.classes) filter.classes - cls else filter.classes + cls
                                                filter = filter.copy(classes = next)
                                            }
                                        }
                                    }
                                }
                            }
                            if (availableTags.isNotEmpty()) {
                                FilterSectionBlock(ss.tags) {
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
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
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
                                            .padding(end = 10.dp, bottom = dockBottomPad),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        items(filteredEntries, key = { "${it.isGlobal}:${it.spell.id}" }) { entry ->
                                            val key = "${entry.isGlobal}:${entry.spell.id}"
                                            val entryKey = CompendiumEntryKey(entry.isGlobal, entry.spell.id)
                                            val inComparison = entryKey in compareState.keys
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
                                                    inComparison = inComparison,
                                                    onToggleCompare = {
                                                        CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.SPELL, entryKey)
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
                                                    inComparison = inComparison,
                                                    onToggleCompare = {
                                                        CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.SPELL, entryKey)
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
                                            val selKey = CompendiumEntryKey(selectedEntry.isGlobal, selectedEntry.spell.id)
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
                                                projectPath = projectPath,
                                                inComparison = selKey in compareState.keys,
                                                onToggleCompare = {
                                                    CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.SPELL, selKey)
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
                                        Text(ss.castingTime, color = LocalCampaignAccent.current.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(ss.range, color = LocalCampaignAccent.current.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text(cs.columnFlags, color = LocalCampaignAccent.current.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.7f))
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
                                            color = LocalCampaignAccent.current.bright,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(0.7f),
                                        )
                                        val rowEntryKey = CompendiumEntryKey(entry.isGlobal, entry.spell.id)
                                        CompareToggleIconButton(
                                            inComparison = rowEntryKey in compareState.keys,
                                            onToggle = {
                                                CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.SPELL, rowEntryKey)
                                            },
                                            contentDescription = "${cs.compareToggle}: ${entry.spell.name}",
                                            modifier = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                    val rowMenuKey = CompendiumEntryKey(entry.isGlobal, entry.spell.id)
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
                                        inComparison = rowMenuKey in compareState.keys,
                                        onToggleCompare = {
                                            CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.SPELL, rowMenuKey)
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
                                            CompendiumGridBanner(
                                                imageFilePath = entry.spell.imageFilePath,
                                                isGlobal = entry.isGlobal,
                                                projectPath = projectPath,
                                                contentDescription = entry.spell.name,
                                            )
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
                                                val gridKey = CompendiumEntryKey(entry.isGlobal, entry.spell.id)
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    CompareToggleIconButton(
                                                        inComparison = gridKey in compareState.keys,
                                                        onToggle = {
                                                            CompendiumComparisonStore.toggle(projectPath, CompendiumCompareKind.SPELL, gridKey)
                                                        },
                                                        contentDescription = "${cs.compareToggle}: ${entry.spell.name}",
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
                                                        Text("★", color = LocalCampaignAccent.current.bright, fontSize = 14.sp)
                                                    }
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
                                        inComparison = CompendiumEntryKey(entry.isGlobal, entry.spell.id) in compareState.keys,
                                        onToggleCompare = {
                                            CompendiumComparisonStore.toggle(
                                                projectPath,
                                                CompendiumCompareKind.SPELL,
                                                CompendiumEntryKey(entry.isGlobal, entry.spell.id),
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
                        val sp = entry.spell
                        CompareDockItem(
                            key = CompendiumEntryKey(entry.isGlobal, sp.id),
                            name = sp.name,
                            subtitle = "${ss.levelLabel(sp.level)} · ${ss.schoolName(sp.school)}",
                        )
                    },
                    expanded = compareDockExpanded,
                    onToggleExpanded = { compareDockExpanded = !compareDockExpanded },
                    onMoveUp = { idx -> CompendiumComparisonStore.move(projectPath, CompendiumCompareKind.SPELL, idx, idx - 1) },
                    onMoveDown = { idx -> CompendiumComparisonStore.move(projectPath, CompendiumCompareKind.SPELL, idx, idx + 1) },
                    onRemove = { key -> CompendiumComparisonStore.remove(projectPath, CompendiumCompareKind.SPELL, key) },
                    onClear = {
                        CompendiumComparisonStore.clear(projectPath, CompendiumCompareKind.SPELL)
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
                                    kind = CompendiumCompareKind.SPELL,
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
        SpellEditorDialog(
            initialSpell = null,
            initialIsGlobal = isGlobalOnly,
            allowScopeChange = !isGlobalOnly && projectPath != null,
            projectPath = projectPath,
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
            projectPath = projectPath,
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
            title = { Text(ss.deleteTitle, color = LocalCampaignAccent.current.bright) },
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
                ).let { card ->
                    val resolved = CompendiumImageStorage.resolveImageFile(it.spell.imageFilePath, it.isGlobal, projectPath)?.absolutePath
                    card.copy(imageFilePath = resolved)
                }
            }
        }
        CompendiumExportDialog(
            cards = cards,
            suggestedFileBaseName = if (entriesToExport.size == 1) entriesToExport.first().spell.name else "spells",
            jsonProvider = { exportSpellsToJson(entriesToExport.map { it.spell }) },
            encryptedProvider = { includeThumbs ->
                val fileById = entriesToExport.associate { entry ->
                    entry.spell.id to CompendiumImageStorage.resolveImageFile(entry.spell.imageFilePath, entry.isGlobal, projectPath)
                }
                exportSpellsToEncryptedCode(
                    spells = entriesToExport.map { it.spell },
                    imageFileResolver = { spell -> fileById[spell.id] },
                    includeThumbnails = includeThumbs,
                    useGerman = isGerman,
                )
            },
            encryptedCacheKey = entriesToExport,
            onDismiss = { exportEntries = null },
            includeSource = includeSource,
            onIncludeSourceChange = { includeSource = it },
        )
    }

    if (showCompareMatrix) {
        SpellComparisonOverlay(
            projectPath = projectPath,
            allEntries = allEntries,
            onEditEntry = { entry -> editingEntry = entry },
            onOpenSpellPopout = onOpenSpellPopout,
            onOpenAsWindow = onOpenComparisonPopout?.let { cb ->
                {
                    cb(
                        de.luca.dungeon_master_manager.data.ComparisonPopoutRequest(
                            kind = CompendiumCompareKind.SPELL,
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
        SpellCompareDialog(left = left, right = right, onDismiss = { comparePair = null })
    }

    if (showSavePresetDialog) {
        SavePresetDialog(
            onSave = { presetName ->
                scope.launch { AppSettingsRepository.saveSpellPreset(presetName, filter) }
                showSavePresetDialog = false
            },
            onDismiss = { showSavePresetDialog = false },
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
    } // end SpellManagerDialog root Box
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
    inComparison: Boolean = false,
    onToggleCompare: (() -> Unit)? = null,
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
                colors = CheckboxDefaults.colors(
                    checkedColor = LocalCampaignAccent.current.primary,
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
            MiniBadge(ss.concentrationShort, LocalCampaignAccent.current.bright)
        }
        if (entry.spell.isRitual) {
            MiniBadge(ss.ritualShort, Color(0xFF7FAFD4))
        }
        if (onToggleCompare != null) {
            CompareToggleIconButton(
                inComparison = inComparison,
                onToggle = onToggleCompare,
                contentDescription = "${strings.compendium.compareToggle}: ${entry.spell.name}",
            )
        }
        Text(
            text = if (entry.spell.isFavorite) "★" else "☆",
            color = if (entry.spell.isFavorite) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentDim,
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
    projectPath: String? = null,
    inComparison: Boolean = false,
    onToggleCompare: (() -> Unit)? = null,
) {
    val ss = strings.spells
    val cs = strings.compendium
    val spell = entry.spell
    val accent = spellSchoolColor(spell.school)
    val useGerman = strings.locale.language == "de"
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
                imageFilePath = spell.imageFilePath,
                isGlobal = entry.isGlobal,
                projectPath = projectPath,
                contentDescription = spell.name,
                size = 88.dp,
                onClick = { showLightbox = true },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spell.name,
                    color = LocalCampaignAccent.current.bright,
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
                if (onToggleCompare != null) {
                    CompareToggleIconButton(
                        inComparison = inComparison,
                        onToggle = onToggleCompare,
                        contentDescription = "${cs.compareToggle}: ${spell.name}",
                    )
                }
                MiniBadge(if (entry.isGlobal) cs.global else cs.campaign, GrimoireColors.ParchmentMuted)
                if (spell.isConcentration) MiniBadge(ss.concentration, LocalCampaignAccent.current.bright)
                if (spell.isRitual) MiniBadge(ss.ritual, Color(0xFF7FAFD4))
            }
        }

        GrimoireDivider(color = accent.copy(alpha = 0.45f))

        if (showLightbox && !spell.imageFilePath.isNullOrBlank()) {
            CompendiumImageLightbox(
                title = spell.name,
                imageFilePath = spell.imageFilePath,
                isGlobal = entry.isGlobal,
                projectPath = projectPath,
                onDismiss = { showLightbox = false },
            )
        }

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
                Text(ss.higherLevels, color = LocalCampaignAccent.current.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(spell.higherLevels, color = GrimoireColors.ParchmentLight, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }

        if (spell.classes.isNotEmpty() || spell.tags.isNotEmpty() || !spell.source.isNullOrBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                spell.classes.forEach { cls -> MiniBadge(cls, GrimoireColors.ParchmentMuted) }
                spell.tags.forEach { tag -> MiniBadge("#$tag", LocalCampaignAccent.current.muted) }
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
            .background(if (selected) LocalCampaignAccent.current.container else GrimoireColors.SurfaceCard, shape)
            .border(1.dp, if (selected) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronzeSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) LocalCampaignAccent.current.onContainer else GrimoireColors.ParchmentMuted,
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
            color = LocalCampaignAccent.current.primary,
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
