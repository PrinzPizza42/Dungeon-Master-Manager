package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.parseHexColor
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.grimoireScrollbarStyle
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import kotlinx.coroutines.launch

/**
 * Injectable visual theme for [CompendiumCompareMatrixContent] so the matrix can be reused
 * verbatim in other apps (such as the Character Manager) with a different visual palette.
 */
data class ComparisonTheme(
    val background: Color,
    val surface: Color,
    val surfaceCard: Color,
    val border: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val accentBright: Color,
    val accentOnPrimary: Color,
    val betterText: Color,
    val betterBg: Color,
    val worseText: Color,
    val worseBg: Color,
    val neutralDiffText: Color,
    val neutralDiffBg: Color,
)

@Composable
fun defaultGrimoireComparisonTheme(): ComparisonTheme {
    val accent = LocalCampaignAccent.current
    return ComparisonTheme(
        background = GrimoireColors.Background,
        surface = GrimoireColors.Surface,
        surfaceCard = GrimoireColors.SurfaceCard,
        border = GrimoireColors.BorderBronze,
        text = GrimoireColors.ParchmentLight,
        textMuted = GrimoireColors.ParchmentMuted,
        accent = accent.primary,
        accentBright = accent.bright,
        accentOnPrimary = accent.onPrimary,
        betterText = GrimoireColors.EmeraldSuccess,
        betterBg = Color(0xFF1A3324),
        worseText = GrimoireColors.CrimsonError,
        worseBg = Color(0xFF381A1A),
        neutralDiffText = accent.bright,
        neutralDiffBg = GrimoireColors.SurfaceActive.copy(alpha = 0.72f),
    )
}

data class ComparisonColumnAction(
    val label: String,
    val onClick: () -> Unit,
)

data class ComparisonCandidate(
    val key: CompendiumEntryKey,
    val title: String,
    val subtitle: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompendiumCompareMatrixContent(
    matrix: ComparisonMatrix,
    onlyDifferences: Boolean,
    onOnlyDifferencesChange: (Boolean) -> Unit,
    evalMode: ComparisonEvalMode,
    onEvalModeChange: (ComparisonEvalMode) -> Unit,
    dexModifier: Int,
    onDexModifierChange: (Int) -> Unit,
    onSelectBaseline: (String) -> Unit,
    onMoveColumn: ((fromIndex: Int, toIndex: Int) -> Unit)? = null,
    onRemoveColumn: ((columnKey: String) -> Unit)? = null,
    columnActions: (columnKey: String) -> List<ComparisonColumnAction> = { emptyList() },
    similarCandidates: List<ComparisonCandidate> = emptyList(),
    allCandidates: List<ComparisonCandidate> = emptyList(),
    onAddCandidate: ((CompendiumEntryKey) -> Unit)? = null,
    onOpenAsWindow: (() -> Unit)? = null,
    syncWithList: Boolean? = null,
    onSyncWithListChange: ((Boolean) -> Unit)? = null,
    projectPath: String? = null,
    theme: ComparisonTheme = defaultGrimoireComparisonTheme(),
    modifier: Modifier = Modifier,
) {
    val cs = strings.compendium
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val hScrollState = rememberScrollState()
    val smoothScroll = rememberSmoothScrollEnabled()

    val visibleRows = remember(matrix, onlyDifferences) {
        if (onlyDifferences) matrix.rows.filterNot { it.allIdentical } else matrix.rows
    }

    // Build flat list of display items (section headers + rows) so Jump-to-Section knows exact indices
    val sectionIndexMap = remember(matrix.sections, visibleRows) {
        val map = mutableMapOf<String, Int>()
        var idx = 0
        matrix.sections.forEach { (secId, _) ->
            val secRows = visibleRows.filter { it.sectionId == secId }
            if (secRows.isNotEmpty()) {
                map[secId] = idx
                idx += 1 + secRows.size
            }
        }
        map
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // --- Toolbar ---
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            // + Add entry picker (with search + Similar suggestions)
            if (onAddCandidate != null && (similarCandidates.isNotEmpty() || allCandidates.isNotEmpty())) {
                var addMenuOpen by remember { mutableStateOf(false) }
                var addSearch by remember { mutableStateOf("") }
                Box {
                    OutlinedButton(
                        onClick = { addMenuOpen = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = theme.accentBright,
                            disabledContentColor = theme.textMuted,
                        ),
                        border = BorderStroke(1.dp, theme.accent),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(cs.addEntryToCompare, color = theme.accentBright, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    DropdownMenu(
                        expanded = addMenuOpen,
                        onDismissRequest = { addMenuOpen = false; addSearch = "" },
                        modifier = Modifier.background(theme.surfaceCard).widthIn(min = 280.dp, max = 360.dp),
                    ) {
                        OutlinedTextField(
                            value = addSearch,
                            onValueChange = { addSearch = it },
                            placeholder = { Text(strings.common.search, color = theme.textMuted, fontSize = 12.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = theme.text,
                                unfocusedTextColor = theme.text,
                                focusedBorderColor = theme.accent,
                                unfocusedBorderColor = theme.border,
                                cursorColor = theme.accentBright,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        val query = addSearch.trim().lowercase()
                        if (query.isEmpty() && similarCandidates.isNotEmpty()) {
                            Text(
                                text = cs.similarSuggestions,
                                color = theme.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                            similarCandidates.take(6).forEach { cand ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(cand.title, color = theme.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            Text(cand.subtitle, color = theme.textMuted, fontSize = 10.sp)
                                        }
                                    },
                                    onClick = {
                                        onAddCandidate(cand.key)
                                        addMenuOpen = false
                                        addSearch = ""
                                    },
                                )
                            }
                            HorizontalDivider(color = theme.border.copy(alpha = 0.5f))
                        }
                        val filteredCandidates = allCandidates
                            .filter { query.isEmpty() || it.title.lowercase().contains(query) || it.subtitle.lowercase().contains(query) }
                            .take(10)
                        filteredCandidates.forEach { cand ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(cand.title, color = theme.text, fontSize = 12.sp)
                                        Text(cand.subtitle, color = theme.textMuted, fontSize = 10.sp)
                                    }
                                },
                                onClick = {
                                    onAddCandidate(cand.key)
                                    addMenuOpen = false
                                    addSearch = ""
                                },
                            )
                        }
                    }
                }
            }

            // Only differences switch
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(theme.surfaceCard)
                    .border(1.dp, if (onlyDifferences) theme.accent else theme.border.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .clickable { onOnlyDifferencesChange(!onlyDifferences) }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Switch(
                    checked = onlyDifferences,
                    onCheckedChange = onOnlyDifferencesChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = theme.accentOnPrimary,
                        checkedTrackColor = theme.accent,
                        uncheckedThumbColor = theme.textMuted,
                        uncheckedTrackColor = theme.surface,
                    ),
                    modifier = Modifier.height(22.dp),
                )
                Text(cs.onlyDifferences, color = theme.text, fontSize = 12.sp)
            }

            // Eval mode toggle: Better/Worse <-> Neutral
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(theme.surfaceCard)
                    .border(1.dp, theme.border.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
            ) {
                val isBW = evalMode == ComparisonEvalMode.BETTER_WORSE
                Box(
                    modifier = Modifier
                        .background(if (isBW) theme.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .clickable { onEvalModeChange(ComparisonEvalMode.BETTER_WORSE) }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = cs.evalBetterWorse,
                        color = if (isBW) theme.accentBright else theme.textMuted,
                        fontSize = 11.sp,
                        fontWeight = if (isBW) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
                Box(
                    modifier = Modifier
                        .background(if (!isBW) theme.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .clickable { onEvalModeChange(ComparisonEvalMode.NEUTRAL_DIFF) }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = cs.evalNeutral,
                        color = if (!isBW) theme.accentBright else theme.textMuted,
                        fontSize = 11.sp,
                        fontWeight = if (!isBW) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }

            // Jump to section dropdown
            if (sectionIndexMap.isNotEmpty()) {
                var jumpOpen by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(
                        onClick = { jumpOpen = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.text),
                        border = BorderStroke(1.dp, theme.border),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text("${cs.jumpToSection} ▾", color = theme.text, fontSize = 11.sp)
                    }
                    DropdownMenu(
                        expanded = jumpOpen,
                        onDismissRequest = { jumpOpen = false },
                        modifier = Modifier.background(theme.surfaceCard),
                    ) {
                        matrix.sections.forEach { (secId, secLabel) ->
                            val targetIdx = sectionIndexMap[secId] ?: return@forEach
                            DropdownMenuItem(
                                text = { Text(secLabel, color = theme.text, fontSize = 12.sp) },
                                onClick = {
                                    jumpOpen = false
                                    scope.launch { listState.animateScrollToItem(targetIdx) }
                                },
                            )
                        }
                    }
                }
            }

            // Copy Markdown table
            OutlinedButton(
                enabled = matrix.columns.isNotEmpty(),
                onClick = {
                    val md = exportComparisonAsMarkdownTable(matrix, onlyDifferences = onlyDifferences)
                    clipboard.setText(AnnotatedString(md))
                    NotificationCenter.success(cs.copiedToClipboard)
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = theme.text,
                    disabledContentColor = theme.textMuted,
                ),
                border = BorderStroke(1.dp, theme.border),
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(cs.copyAsMarkdownTable, color = theme.text, fontSize = 11.sp)
            }

            // Open as window (overlay mode)
            if (onOpenAsWindow != null) {
                OutlinedButton(
                    onClick = onOpenAsWindow,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.accentBright),
                    border = BorderStroke(1.dp, theme.accent),
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text("↗ ${cs.openCompareAsWindow}", color = theme.accentBright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Sync with comparison list (popout window mode)
            if (syncWithList != null && onSyncWithListChange != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(theme.surfaceCard)
                        .border(1.dp, if (syncWithList) theme.accent else theme.border.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .clickable { onSyncWithListChange(!syncWithList) }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Checkbox(
                        checked = syncWithList,
                        onCheckedChange = onSyncWithListChange,
                        colors = CheckboxDefaults.colors(
                            checkedColor = theme.accent,
                            uncheckedColor = theme.border,
                            checkmarkColor = theme.accentOnPrimary,
                        ),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(cs.syncWithCompareList, color = theme.text, fontSize = 11.sp)
                }
            }
        }

        GrimoireDivider()

        if (matrix.columns.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(cs.compareAddMinHint, color = theme.textMuted, fontSize = 14.sp)
            }
        } else {
            val labelColWidth = 170.dp
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val availableForCols = (maxWidth - labelColWidth - 18.dp).coerceAtLeast(220.dp)
                val colWidth = maxOf(220.dp, availableForCols / matrix.columns.size)

                Column(modifier = Modifier.fillMaxSize()) {
                    // --- Sticky Column Headers (synchronized horizontal scroll!) ---
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 12.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        // Top-left corner spacer above attribute labels
                        Box(
                            modifier = Modifier
                                .width(labelColWidth)
                                .padding(end = 8.dp, bottom = 6.dp),
                        ) {
                            Text(
                                text = "${matrix.columns.size}×",
                                color = theme.textMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(hScrollState),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            matrix.columns.forEachIndexed { colIdx, col ->
                                val colBorder = if (col.isBaseline) theme.accent else theme.border.copy(alpha = 0.7f)
                                val colAccent = col.accentColorHex?.let { parseHexColor(it) } ?: theme.accentBright
                                Column(
                                    modifier = Modifier
                                        .width(colWidth)
                                        .background(theme.surfaceCard, RoundedCornerShape(8.dp))
                                        .border(if (col.isBaseline) 1.5.dp else 1.dp, colBorder, RoundedCornerShape(8.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    // Top controls row: Baseline radio + reorder + remove + actions
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .clickable { onSelectBaseline(col.key) }
                                                .padding(vertical = 2.dp, horizontal = 2.dp),
                                        ) {
                                            Text(
                                                text = if (col.isBaseline) "☑" else "☐",
                                                color = if (col.isBaseline) theme.accentBright else theme.textMuted,
                                                fontSize = 12.sp,
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                text = cs.baseline,
                                                color = if (col.isBaseline) theme.accentBright else theme.textMuted,
                                                fontSize = 10.sp,
                                                fontWeight = if (col.isBaseline) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        }
                                        Spacer(Modifier.weight(1f))
                                        if (onMoveColumn != null) {
                                            Text(
                                                text = "←",
                                                color = if (colIdx > 0) theme.textMuted else theme.textMuted.copy(alpha = 0.3f),
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .clickable(enabled = colIdx > 0) { onMoveColumn(colIdx, colIdx - 1) }
                                                    .padding(horizontal = 2.dp),
                                            )
                                            Text(
                                                text = "→",
                                                color = if (colIdx < matrix.columns.lastIndex) theme.textMuted else theme.textMuted.copy(alpha = 0.3f),
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .clickable(enabled = colIdx < matrix.columns.lastIndex) { onMoveColumn(colIdx, colIdx + 1) }
                                                    .padding(horizontal = 2.dp),
                                            )
                                        }
                                        val actions = columnActions(col.key)
                                        if (actions.isNotEmpty()) {
                                            var menuOpen by remember(col.key) { mutableStateOf(false) }
                                            Box {
                                                Text(
                                                    text = "⋮",
                                                    color = theme.textMuted,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clickable { menuOpen = true }
                                                        .padding(horizontal = 3.dp),
                                                )
                                                DropdownMenu(
                                                    expanded = menuOpen,
                                                    onDismissRequest = { menuOpen = false },
                                                    modifier = Modifier.background(theme.surfaceCard),
                                                ) {
                                                    actions.forEach { act ->
                                                        DropdownMenuItem(
                                                            text = { Text(act.label, color = theme.text, fontSize = 12.sp) },
                                                            onClick = { menuOpen = false; act.onClick() },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (onRemoveColumn != null && matrix.columns.size > 1) {
                                            Text(
                                                text = "×",
                                                color = theme.worseText,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clickable { onRemoveColumn(col.key) }
                                                    .padding(horizontal = 3.dp),
                                            )
                                        }
                                    }

                                    // Thumbnail + Title + Subtitle
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (!col.imageFilePath.isNullOrBlank()) {
                                            CompendiumThumbnail(
                                                imageFilePath = col.imageFilePath,
                                                isGlobal = col.isGlobal,
                                                projectPath = projectPath,
                                                contentDescription = col.title,
                                                size = 40.dp,
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = col.title,
                                                color = theme.accentBright,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = col.subtitle,
                                                color = colAccent,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }

                                    if (col.badges.isNotEmpty()) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            col.badges.forEach { badge ->
                                                Box(
                                                    modifier = Modifier
                                                        .background(theme.surface, RoundedCornerShape(4.dp))
                                                        .border(1.dp, theme.border.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                                ) {
                                                    Text(badge, color = theme.textMuted, fontSize = 10.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // --- Vertically scrollable attribute rows (with pinned left label + synced horizontal scroll) ---
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .smoothMouseWheelScroll(listState, enabled = smoothScroll)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            matrix.sections.forEach { (secId, secLabel) ->
                                val secRows = visibleRows.filter { it.sectionId == secId }
                                if (secRows.isNotEmpty()) {
                                    item(key = "sec_$secId") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp, bottom = 2.dp)
                                                .background(theme.surface, RoundedCornerShape(4.dp))
                                                .border(1.dp, theme.border.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = secLabel,
                                                color = theme.accent,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }

                                    items(secRows, key = { it.id }) { row ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(IntrinsicSize.Min),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            // Pinned left attribute label cell
                                            Column(
                                                modifier = Modifier
                                                    .width(labelColWidth)
                                                    .fillMaxHeight()
                                                    .padding(end = 8.dp)
                                                    .background(theme.surface, RoundedCornerShape(4.dp))
                                                    .border(1.dp, theme.border.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                                verticalArrangement = Arrangement.Center,
                                            ) {
                                                Text(
                                                    text = row.label,
                                                    color = theme.textMuted,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                if (row.showDexStepper) {
                                                    Spacer(Modifier.height(4.dp))
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        val dexSign = if (dexModifier >= 0) "+$dexModifier" else "$dexModifier"
                                                        Text(
                                                            text = "${cs.dexModifier}: $dexSign",
                                                            color = theme.accentBright,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(3.dp))
                                                                .background(theme.surfaceCard)
                                                                .border(1.dp, theme.border, RoundedCornerShape(3.dp))
                                                                .clickable { onDexModifierChange((dexModifier - 1).coerceAtLeast(-2)) }
                                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                                        ) {
                                                            Text("−", color = theme.text, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(3.dp))
                                                                .background(theme.surfaceCard)
                                                                .border(1.dp, theme.border, RoundedCornerShape(3.dp))
                                                                .clickable { onDexModifierChange((dexModifier + 1).coerceAtMost(10)) }
                                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                                        ) {
                                                            Text("+", color = theme.text, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }

                                            // Horizontally scrollable value cells
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .horizontalScroll(hScrollState),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                row.cells.forEach { cell ->
                                                    val (cellBg, cellText, cellBorder) = when (cell.status) {
                                                        CellDiffStatus.BETTER -> Triple(theme.betterBg, theme.betterText, theme.betterText.copy(alpha = 0.45f))
                                                        CellDiffStatus.WORSE -> Triple(theme.worseBg, theme.worseText, theme.worseText.copy(alpha = 0.45f))
                                                        CellDiffStatus.NEUTRAL_DIFF -> Triple(theme.neutralDiffBg, theme.neutralDiffText, theme.accent.copy(alpha = 0.4f))
                                                        CellDiffStatus.BASELINE -> Triple(theme.surfaceCard, theme.text, theme.accent.copy(alpha = 0.35f))
                                                        CellDiffStatus.SAME -> Triple(theme.surfaceCard, theme.text, theme.border.copy(alpha = 0.3f))
                                                    }
                                                    Column(
                                                        modifier = Modifier
                                                            .width(colWidth)
                                                            .fillMaxHeight()
                                                            .background(cellBg, RoundedCornerShape(4.dp))
                                                            .border(1.dp, cellBorder, RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        when {
                                                            cell.damageProfile != null && !cell.damageProfile.isEmpty() -> {
                                                                DamagePills(cell.damageProfile, compact = true, enableRoller = true)
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                ) {
                                                                    Text(cell.displayText, color = cellText, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                                                    if (!cell.deltaText.isNullOrBlank()) {
                                                                        Text(cell.deltaText, color = cellText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                                    }
                                                                }
                                                            }
                                                            cell.setDiff != null -> {
                                                                if (cell.setDiff.isEmpty()) {
                                                                    Text("—", color = theme.textMuted, fontSize = 12.sp)
                                                                } else {
                                                                    FlowRow(
                                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                                    ) {
                                                                        cell.setDiff.forEach { tok ->
                                                                            val (bg, fg, prefix) = when (tok.state) {
                                                                                SetTokenState.ADDED -> Triple(theme.betterBg, theme.betterText, "+ ")
                                                                                SetTokenState.REMOVED -> Triple(theme.worseBg.copy(alpha = 0.6f), theme.worseText.copy(alpha = 0.8f), "− ")
                                                                                SetTokenState.COMMON -> Triple(theme.surface, theme.textMuted, "")
                                                                            }
                                                                            Box(
                                                                                modifier = Modifier
                                                                                    .background(bg, RoundedCornerShape(10.dp))
                                                                                    .border(1.dp, fg.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                                            ) {
                                                                                Text("$prefix${tok.label}", color = fg, fontSize = 10.sp)
                                                                            }
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            else -> {
                                                                Row(
                                                                    modifier = Modifier.fillMaxWidth(),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                                ) {
                                                                    Text(
                                                                        text = cell.displayText,
                                                                        color = cellText,
                                                                        fontSize = 12.sp,
                                                                        modifier = Modifier.weight(1f),
                                                                    )
                                                                    if (!cell.deltaText.isNullOrBlank()) {
                                                                        Text(
                                                                            text = cell.deltaText,
                                                                            color = cellText,
                                                                            fontSize = 11.sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        GrimoireVerticalScrollbar(
                            adapter = rememberScrollbarAdapter(listState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                        )
                    }

                    if (hScrollState.maxValue > 0) {
                        HorizontalScrollbar(
                            adapter = rememberScrollbarAdapter(hScrollState),
                            style = grimoireScrollbarStyle(),
                            modifier = Modifier.fillMaxWidth().padding(start = labelColWidth, end = 12.dp, top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
