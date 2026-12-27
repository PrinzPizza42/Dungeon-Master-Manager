package de.luca.dungeon_master_manager.ui.fight

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.FightMarker
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.SavedTeam
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import de.luca.dungeon_master_manager.ui.pdf.ConfirmButton
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import java.io.File

internal enum class PoolTab { FIGHTERS, PREPARED, TEAMS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FighterPool(
    tab: PoolTab,
    onTabChange: (PoolTab) -> Unit,
    candidates: List<Candidate>,
    countOf: (Candidate) -> Int,
    onAddFighter: (Candidate) -> Unit,
    prepared: List<PreparedEncounter>?,
    playersCount: Int,
    markersByEncounter: Map<String, List<FightMarker>>,
    onShowMarker: ((FightMarker) -> Unit)?,
    onLoadEncounter: (PreparedEncounter) -> Unit,
    askBeforeLoading: Boolean,
    onDeleteEncounter: (PreparedEncounter) -> Unit,
    onStartEncounter: (PreparedEncounter) -> Unit,
    savedTeams: List<SavedTeam>?,
    canAddTeam: Boolean,
    onAddSavedTeam: (SavedTeam) -> Unit,
    onDeleteSavedTeam: (SavedTeam) -> Unit,
    drag: TeamDrag,
    onDrop: (Dragged, Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<String?>(null) }
    val appSettings by AppSettingsRepository.settings.collectAsState()
    val smoothScrollEnabled = appSettings.isSmoothScrollingEnabled && !appSettings.isBatterySaverMode
    val fightersListState = rememberLazyListState()
    val preparedListState = rememberLazyListState()
    val teamsListState = rememberLazyListState()

    DisposableEffect(drag) {
        onDispose { drag.targets.remove(TeamDrag.POOL) }
    }

    val isDropTarget = drag.dragged?.let { it.fromTeam != null && drag.targetAt(it.position) == TeamDrag.POOL } == true

    val shown = remember(candidates, query, selectedType) {
        val trimmed = query.trim()
        candidates.filter { candidate ->
            (selectedType == null || candidate.entity.type == selectedType) &&
                candidate.entity.name.contains(trimmed, ignoreCase = true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .onGloballyPositioned { drag.targets[TeamDrag.POOL] = it.boundsInWindow() }
            .background(if (isDropTarget) GrimoireColors.SurfaceHover else GrimoireColors.SurfaceLow)
            .then(if (isDropTarget) Modifier.border(2.dp, GrimoireColors.GoldPrimary) else Modifier)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PoolTabButton(
                label = strings.fight.fightersTab,
                selected = tab == PoolTab.FIGHTERS,
                onClick = { onTabChange(PoolTab.FIGHTERS) },
                modifier = Modifier.weight(1f)
            )
            PoolTabButton(
                label = strings.fight.preparedTab,
                selected = tab == PoolTab.PREPARED,
                onClick = { onTabChange(PoolTab.PREPARED) },
                modifier = Modifier.weight(1f)
            )
            PoolTabButton(
                label = strings.fight.teamsTab,
                selected = tab == PoolTab.TEAMS,
                onClick = { onTabChange(PoolTab.TEAMS) },
                modifier = Modifier.weight(1f)
            )
        }
        GrimoireDivider()

        when (tab) {
            PoolTab.FIGHTERS -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(strings.fight.search, color = GrimoireColors.ParchmentMuted) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
                                    shown.firstOrNull()?.let(onAddFighter)
                                    true
                                } else {
                                    false
                                }
                            },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = GrimoireColors.GoldPrimary,
                            unfocusedBorderColor = GrimoireColors.BorderBronze,
                            focusedTextColor = GrimoireColors.ParchmentLight,
                            unfocusedTextColor = GrimoireColors.ParchmentLight
                        )
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TypeFilterChip(strings.finder.all, selectedType == null) { selectedType = null }
                        FIGHTER_TYPES.forEach { type ->
                            TypeFilterChip(strings.entities.typeName(type), selectedType == type) { selectedType = type }
                        }
                    }
                }
                GrimoireDivider()

                if (shown.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (candidates.isEmpty()) strings.fight.noEntities else strings.fight.noMatches,
                            color = GrimoireColors.ParchmentMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        state = fightersListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .smoothMouseWheelScroll(fightersListState, enabled = smoothScrollEnabled),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        shown.groupBy { it.entity.type }.forEach { (type, ofType) ->
                            item(key = "header/$type") { SectionTitle(strings.entities.typeName(type)) }
                            items(ofType, key = { "${it.projectPath}/${it.entity.id}" }) { candidate ->
                                CandidateRow(
                                    candidate = candidate,
                                    count = countOf(candidate),
                                    drag = drag,
                                    onDrop = onDrop,
                                    onAdd = { onAddFighter(candidate) }
                                )
                            }
                        }
                    }
                }
            }

            PoolTab.PREPARED -> {
                if (prepared == null) {
                    Spacer(Modifier.weight(1f))
                } else if (prepared.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            strings.common.noElements,
                            color = GrimoireColors.ParchmentMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        state = preparedListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .smoothMouseWheelScroll(preparedListState, enabled = smoothScrollEnabled),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        items(prepared, key = { "prepared/${it.id}" }) { encounter ->
                            EncounterRow(
                                encounter = encounter,
                                canStart = playersCount > 0 || encounter.found(candidates).isNotEmpty(),
                                markers = markersByEncounter[encounter.id].orEmpty(),
                                onShowMarker = onShowMarker,
                                askBeforeLoading = askBeforeLoading,
                                onLoad = {
                                    onLoadEncounter(encounter)
                                    onTabChange(PoolTab.FIGHTERS)
                                },
                                onDelete = { onDeleteEncounter(encounter) },
                                onStart = { onStartEncounter(encounter) }
                            )
                        }
                    }
                }
            }

            PoolTab.TEAMS -> {
                if (savedTeams == null) {
                    Spacer(Modifier.weight(1f))
                } else if (savedTeams.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            strings.fight.noSavedTeams,
                            color = GrimoireColors.ParchmentMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        state = teamsListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .smoothMouseWheelScroll(teamsListState, enabled = smoothScrollEnabled),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        items(savedTeams, key = { "team/${it.name}" }) { team ->
                            SavedTeamRow(
                                team = team,
                                canAdd = canAddTeam,
                                onAdd = { onAddSavedTeam(team) },
                                onDelete = { onDeleteSavedTeam(team) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PoolTabButton(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) GrimoireColors.GoldContainer else GrimoireColors.SurfaceCard, shape)
            .border(BorderStroke(1.dp, if (selected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun TypeFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) GrimoireColors.GoldContainer else GrimoireColors.SurfaceCard, shape)
            .border(BorderStroke(1.dp, if (selected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
            maxLines = 1
        )
    }
}

@Composable
internal fun SectionTitle(text: String) = Text(
    text = text.uppercase(),
    style = MaterialTheme.typography.titleSmall,
    color = GrimoireColors.GoldPrimary,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.sp,
    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateRow(
    candidate: Candidate,
    count: Int,
    drag: TeamDrag,
    onDrop: (Dragged, Int?) -> Unit,
    onAdd: () -> Unit
) {
    val entity = candidate.entity
    GrimoireCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .fighterDragSource(drag, candidate, count = 1, fromTeam = null, onDrop = onDrop),
        borderColor = if (count > 0) GrimoireColors.GoldPrimary else null,
        onClick = onAdd
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .size(14.dp)
                        .background(parseEntityColor(entity.color), RoundedCornerShape(3.dp))
                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(3.dp))
                )
                Text(
                    entity.name,
                    color = GrimoireColors.ParchmentLight,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (count > 0) {
                    Text(
                        strings.fight.inTeams(count),
                        style = MaterialTheme.typography.bodySmall,
                        color = GrimoireColors.GoldPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            val wounds = entity.woundText()
            val stats = strings.fight.stats(entity.maxHp.takeIf { wounds == null }, entity.armorClass)
            if (wounds != null || stats.isNotEmpty() || candidate.projectPath == null) {
                FlowRow(
                    modifier = Modifier.padding(start = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (wounds != null) {
                        Text(wounds, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.CrimsonError)
                    }
                    if (stats.isNotEmpty()) {
                        Text(stats, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.ParchmentMuted)
                    }
                    if (candidate.projectPath == null) {
                        Text(strings.fight.global, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.ParchmentMuted)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EncounterRow(
    encounter: PreparedEncounter,
    canStart: Boolean,
    markers: List<FightMarker>,
    onShowMarker: ((FightMarker) -> Unit)?,
    askBeforeLoading: Boolean,
    onLoad: () -> Unit,
    onDelete: () -> Unit,
    onStart: () -> Unit
) {
    GrimoireCard(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column {
                Text(encounter.name, color = GrimoireColors.ParchmentLight, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    encounter.memberText,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (markers.isNotEmpty() && onShowMarker != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    markers.forEach { marker ->
                        ToolbarButton("📍 ${File(marker.mapPath).nameWithoutExtension}") { onShowMarker(marker) }
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (askBeforeLoading) {
                    ConfirmButton(strings.fight.load, strings.fight.discardQuestion, onLoad)
                } else {
                    ToolbarButton(strings.fight.load, onClick = onLoad)
                }
                ToolbarButton("⚔ ${strings.fight.start}", enabled = canStart, onClick = onStart)
                ConfirmButton(strings.common.delete, strings.fight.deleteQuestion, onDelete)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedTeamRow(
    team: SavedTeam,
    canAdd: Boolean,
    onAdd: () -> Unit,
    onDelete: () -> Unit
) {
    GrimoireCard(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .background(parseTeamColor(team.color), RoundedCornerShape(3.dp))
                            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(3.dp))
                    )
                    Text(
                        team.name,
                        color = GrimoireColors.ParchmentLight,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    team.memberText,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ToolbarButton(strings.fight.addSavedTeam, enabled = canAdd, onClick = onAdd)
                ConfirmButton(strings.common.delete, strings.fight.deleteQuestion, onDelete)
            }
        }
    }
}
