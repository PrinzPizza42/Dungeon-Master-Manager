package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dnd_exchange.Fight
import de.luca.dungeon_master_manager.data.FightMarker
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.SavedTeams
import de.luca.dungeon_master_manager.data.findFightMarkers
import de.luca.dungeon_master_manager.data.quotedNames
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.fight.Candidate
import de.luca.dungeon_master_manager.ui.fight.DragGhost
import de.luca.dungeon_master_manager.ui.fight.Dragged
import de.luca.dungeon_master_manager.ui.fight.FighterPool
import de.luca.dungeon_master_manager.ui.fight.MAX_TEAMS
import de.luca.dungeon_master_manager.ui.fight.PoolTab
import de.luca.dungeon_master_manager.ui.fight.TEAM_COLUMN_WIDTH
import de.luca.dungeon_master_manager.ui.fight.TeamBoard
import de.luca.dungeon_master_manager.ui.fight.TeamColumn
import de.luca.dungeon_master_manager.ui.fight.TeamDrag
import de.luca.dungeon_master_manager.ui.fight.canStart
import de.luca.dungeon_master_manager.ui.fight.fighterCandidates
import de.luca.dungeon_master_manager.ui.fight.found
import de.luca.dungeon_master_manager.ui.fight.missing
import de.luca.dungeon_master_manager.ui.fight.toFight
import de.luca.dungeon_master_manager.ui.fight.warnBeforeStart
import de.luca.dungeon_master_manager.ui.pdf.ConfirmButton
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeonmastermanager.database.Entity
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

private val BOARD_PADDING = 12.dp
private val TEAM_SPACING = 10.dp
private val DRAG_SCROLL_EDGE = 40.dp
private val DRAG_SCROLL_SPEED = 600.dp

private data class DraftSnapshot(val name: String, val notes: String, val encounter: PreparedEncounter)

/** The fight that is being put together. */
private class FightDraft(name: String, initialPlayers: List<Candidate>) {
    var name by mutableStateOf(name)
    var notes by mutableStateOf("")
    val board = TeamBoard(initialPlayers)

    /** The prepared encounter this came from. Saving under its name needs no question. */
    var savedName by mutableStateOf<String?>(null)
    var savedId by mutableStateOf<String?>(null)

    private var cleanSnapshot by mutableStateOf(snapshot())

    fun countOf(candidate: Candidate) = board.countOf(candidate.ref)

    fun toEncounter(): PreparedEncounter {
        val trimmed = name.trim()
        val id = if (trimmed == savedName) savedId ?: UUID.randomUUID().toString() else UUID.randomUUID().toString()
        return board.toEncounter(id, trimmed, notes)
    }

    private fun snapshot() = DraftSnapshot(name, notes, board.toEncounter("", name.trim(), notes))

    fun markClean() {
        cleanSnapshot = snapshot()
    }

    fun isClean(): Boolean = snapshot() == cleanSnapshot

    /** Loading keeps who is there, so only adding or removing characters loses nothing. */
    fun wouldLoseChanges(): Boolean {
        fun DraftSnapshot.withoutCharacters() = copy(encounter = encounter.copy(characterTeam = 0, characterTeams = emptyMap()))
        val current = snapshot()
        val cleanTeams = cleanSnapshot.encounter.characterTeams
        return current.withoutCharacters() != cleanSnapshot.withoutCharacters() ||
            current.encounter.characterTeams.any { (id, team) -> (cleanTeams[id] ?: team) != team }
    }

    /** Keeps the chosen characters. */
    fun load(encounter: PreparedEncounter, candidates: List<Candidate>) {
        name = encounter.name
        savedName = encounter.name
        savedId = encounter.id
        notes = encounter.notes
        board.load(encounter, candidates)
        markClean()
    }
}

/** Lets the user choose who fights, or start a prepared encounter. The characters of the campaign are already selected. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StartFightDialog(
    projectName: String,
    projectPath: String,
    projectEntities: List<Entity>,
    globalEntities: List<Entity>,
    onDismiss: () -> Unit,
    onStart: (Fight) -> Unit,
    request: FightRequest = FightRequest(),
    onShowMarker: ((FightMarker) -> Unit)? = null
) {
    val candidates = remember(projectEntities, globalEntities, projectPath) {
        fighterCandidates(projectEntities, globalEntities, projectPath)
    }
    val draft = remember {
        FightDraft("$projectName ${LocalDate.now()}", candidates.filter { it.isPlayer && it.projectPath != null })
    }
    val prepared = remember(projectPath) { PreparedEncounters.of(projectPath) }
    val savedTeams = remember(projectPath) { SavedTeams.of(projectPath) }
    var poolTab by remember { mutableStateOf(PoolTab.FIGHTERS) }
    val drag = remember { TeamDrag() }
    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    fun handleDrop(dragged: Dragged, target: Int?) {
        when {
            target == null -> Unit
            target == TeamDrag.POOL -> {
                if (dragged.fromTeam != null) {
                    draft.board.setCount(dragged.candidate.ref, dragged.fromTeam, 0)
                }
            }
            dragged.fromTeam == null -> {
                draft.board.add(dragged.candidate, target)
                draft.board.activate(target)
            }
            dragged.fromTeam != target -> {
                draft.board.move(dragged.candidate.ref, dragged.fromTeam, target, dragged.count)
                draft.board.activate(target)
            }
        }
    }

    fun loadEncounter(encounter: PreparedEncounter) {
        val missing = encounter.missing(candidates).distinctBy { it.entityId to it.isGlobal }
        if (missing.isNotEmpty()) NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
        draft.load(encounter, candidates)
    }

    LaunchedEffect(savedTeams) {
        savedTeams.load()
    }

    LaunchedEffect(prepared) {
        prepared.load()
        val encounterId = request.encounterId ?: return@LaunchedEffect
        val encounter = prepared.all.orEmpty().find { it.id == encounterId }
        if (encounter != null) {
            loadEncounter(encounter)
        } else {
            NotificationCenter.warning(strings.fight.encounterGone)
        }
    }

    val markers by produceState<List<FightMarker>>(emptyList(), projectPath, onShowMarker != null) {
        if (onShowMarker != null) value = findFightMarkers(projectPath)
    }
    val markersByEncounter = remember(markers) { markers.groupBy { it.encounterId } }
    val players = candidates.filter { it.isPlayer && draft.countOf(it) > 0 }
    val fighterCount = candidates.sumOf(draft::countOf)

    fun start(encounter: PreparedEncounter) {
        encounter.warnBeforeStart(candidates)
        onStart(encounter.toFight(players, candidates, projectPath))
    }

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = { if (draft.isClean()) onDismiss() },
        dismissOnClickOutside = false,
        zIndex = 10f,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize(0.95f)
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        if (draft.isClean()) onDismiss()
                        true
                    } else {
                        false
                    }
                },
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { overlayCoords = it }
            ) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                val wideHeader = maxWidth >= 700.dp
                val poolWidth = (maxWidth * 0.35f).coerceIn(220.dp, 340.dp)

                Column(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            strings.fight.dialogTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = GrimoireColors.GoldPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        if (wideHeader) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                FightTextField(draft.name, { draft.name = it }, strings.fight.name, Modifier.weight(1f))
                                FightTextField(draft.notes, { draft.notes = it }, strings.fight.notes, Modifier.weight(1f), maxLines = 2)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FightTextField(draft.name, { draft.name = it }, strings.fight.name, Modifier.fillMaxWidth())
                                FightTextField(draft.notes, { draft.notes = it }, strings.fight.notes, Modifier.fillMaxWidth(), maxLines = 2)
                            }
                        }
                    }
                    GrimoireDivider()

                    var scrollRequest by remember { mutableIntStateOf(0) }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        FighterPool(
                            tab = poolTab,
                            onTabChange = { poolTab = it },
                            candidates = candidates,
                            countOf = draft::countOf,
                            onAddFighter = { candidate ->
                                draft.board.add(candidate, draft.board.activeId)
                                scrollRequest++
                            },
                            prepared = prepared.all,
                            playersCount = players.size,
                            markersByEncounter = markersByEncounter,
                            onShowMarker = onShowMarker,
                            onLoadEncounter = ::loadEncounter,
                            askBeforeLoading = draft.wouldLoseChanges(),
                            onDeleteEncounter = { prepared.delete(it.name) },
                            onStartEncounter = ::start,
                            savedTeams = savedTeams.all,
                            canAddTeam = draft.board.teams.size < MAX_TEAMS,
                            onAddSavedTeam = { team ->
                                val missing = draft.board.addSaved(team, candidates).distinctBy { it.entityId to it.isGlobal }
                                if (missing.isNotEmpty()) NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
                            },
                            onDeleteSavedTeam = { savedTeams.delete(it.name) },
                            drag = drag,
                            onDrop = ::handleDrop,
                            modifier = Modifier.width(poolWidth)
                        )
                        VerticalDivider(color = GrimoireColors.BorderBronze, thickness = 1.dp)

                        val boardScroll = rememberScrollState()
                        val allTeams = draft.board.teams
                        val activeId = draft.board.activeId
                        val activeIndex = allTeams.indexOfFirst { it.id == activeId }
                        val activeFighterCount = allTeams.getOrNull(activeIndex)?.entries?.sumOf { it.count } ?: 0
                        val density = LocalDensity.current
                        var previousTeamCount by remember { mutableStateOf(allTeams.size) }
                        var previousActiveId by remember { mutableStateOf<Int?>(null) }
                        var previousActiveCount by remember { mutableStateOf(activeFighterCount) }
                        var previousScrollRequest by remember { mutableIntStateOf(0) }

                        DisposableEffect(drag) {
                            onDispose { drag.boardBounds = null }
                        }

                        LaunchedEffect(boardScroll.viewportSize > 0, allTeams.size, activeId, activeFighterCount, scrollRequest) {
                            val viewportWidth = boardScroll.viewportSize.takeIf { it > 0 }
                                ?: drag.boardBounds?.width?.roundToInt()?.takeIf { it > 0 }
                                ?: return@LaunchedEffect
                            val teamAdded = allTeams.size > previousTeamCount
                            val activeChanged = activeId != previousActiveId
                            val fighterAdded = activeFighterCount > previousActiveCount
                            val requested = scrollRequest != previousScrollRequest
                            previousTeamCount = allTeams.size
                            previousActiveId = activeId
                            previousActiveCount = activeFighterCount
                            previousScrollRequest = scrollRequest

                            if (drag.dragged != null) return@LaunchedEffect
                            if (teamAdded) {
                                boardScroll.animateScrollTo(boardScroll.maxValue)
                                return@LaunchedEffect
                            }
                            if (!activeChanged && !fighterAdded && !requested) return@LaunchedEffect
                            if (activeIndex < 0) return@LaunchedEffect

                            val paddingPx = with(density) { BOARD_PADDING.toPx() }
                            val columnWidthPx = with(density) { TEAM_COLUMN_WIDTH.toPx() }
                            val spacingPx = with(density) { TEAM_SPACING.toPx() }
                            val colLeft = paddingPx + activeIndex * (columnWidthPx + spacingPx)
                            val colRight = colLeft + columnWidthPx
                            val current = boardScroll.value.toFloat()
                            val target = when {
                                colLeft < current -> (colLeft - paddingPx).coerceAtLeast(0f)
                                colRight > current + viewportWidth -> (colRight + paddingPx - viewportWidth).coerceAtMost(colLeft)
                                else -> current
                            }.roundToInt().coerceIn(0, boardScroll.maxValue)
                            if (target != boardScroll.value) {
                                boardScroll.animateScrollTo(target)
                            }
                        }

                        val isDragging = drag.dragged != null
                        LaunchedEffect(isDragging) {
                            if (!isDragging) return@LaunchedEffect
                            val edgePx = with(density) { DRAG_SCROLL_EDGE.toPx() }
                            val speedPxPerSec = with(density) { DRAG_SCROLL_SPEED.toPx() }
                            var lastFrameNanos = 0L
                            while (true) {
                                val frameNanos = withFrameNanos { it }
                                val dtSeconds = if (lastFrameNanos == 0L) 0f else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                                lastFrameNanos = frameNanos
                                val pos = drag.dragged?.position ?: break
                                val bounds = drag.boardBounds ?: continue
                                if (pos.y !in bounds.top..bounds.bottom) continue
                                val direction = when {
                                    pos.x in bounds.left..(bounds.left + edgePx) -> -1f
                                    pos.x in (bounds.right - edgePx)..bounds.right -> 1f
                                    else -> 0f
                                }
                                if (direction != 0f && dtSeconds > 0f) {
                                    boardScroll.scrollBy(direction * speedPxPerSec * dtSeconds)
                                }
                            }
                        }

                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .onGloballyPositioned { drag.boardBounds = it.boundsInWindow() }
                                    .horizontalScroll(boardScroll)
                                    .padding(BOARD_PADDING),
                                horizontalArrangement = Arrangement.spacedBy(TEAM_SPACING),
                                verticalAlignment = Alignment.Top
                            ) {
                                allTeams.forEach { team ->
                                    TeamColumn(
                                        team = team,
                                        otherTeams = allTeams.filter { it.id != team.id },
                                        isActive = team.id == draft.board.activeId,
                                        canDelete = allTeams.size > 1,
                                        canSave = savedTeams.all != null && draft.board.toSavedTeam(team.id) != null,
                                        saveNameExists = savedTeams.all.orEmpty().any { it.name == team.name.trim() },
                                        onActivate = {
                                            draft.board.activate(team.id)
                                            scrollRequest++
                                        },
                                        onRename = { draft.board.rename(team.id, it) },
                                        onRecolor = { draft.board.recolor(team.id, it) },
                                        onDelete = { draft.board.removeTeam(team.id) },
                                        onSave = {
                                            val toSave = draft.board.toSavedTeam(team.id) ?: return@TeamColumn
                                            savedTeams.save(toSave)?.let {
                                                NotificationCenter.success(strings.fight.encounterSaved(it.name))
                                            }
                                        },
                                        onWaiting = { draft.board.setWaiting(team.id, it) },
                                        onCount = { ref, count -> draft.board.setCount(ref, team.id, count) },
                                        onMove = { ref, toTeamId, count -> draft.board.move(ref, team.id, toTeamId, count) },
                                        drag = drag,
                                        onDrop = ::handleDrop
                                    )
                                }
                                ToolbarButton(
                                    text = strings.fight.addTeam,
                                    enabled = allTeams.size < MAX_TEAMS,
                                    onClick = { draft.board.addTeam() }
                                )
                            }
                            if (boardScroll.maxValue > 0) {
                                HorizontalScrollbar(
                                    adapter = rememberScrollbarAdapter(boardScroll),
                                    style = ScrollbarStyle(
                                        minimalHeight = 24.dp,
                                        thickness = 8.dp,
                                        shape = RoundedCornerShape(4.dp),
                                        hoverDurationMillis = 150,
                                        unhoverColor = GrimoireColors.GoldPrimary.copy(alpha = 0.6f),
                                        hoverColor = GrimoireColors.GoldPrimary
                                    ),
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = BOARD_PADDING, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    GrimoireDivider()
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        val waitingCount = draft.board.teams.filter { it.isWaiting }.sumOf { team -> team.entries.sumOf { it.count } }
                        val activeCount = fighterCount - waitingCount
                        Text(
                            if (waitingCount > 0) strings.fight.selectedAndWaiting(activeCount, waitingCount) else strings.fight.selected(fighterCount),
                            color = GrimoireColors.ParchmentMuted
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            val name = draft.name.trim()
                            if (name.isNotEmpty() && prepared.all != null && fighterCount > players.size) {
                                fun save(id: String? = null) {
                                    val encounter = draft.toEncounter().let { if (id != null) it.copy(id = id) else it }
                                    val saved = prepared.save(encounter) ?: return
                                    draft.savedName = saved.name
                                    draft.savedId = saved.id
                                    draft.markClean()
                                    NotificationCenter.success(strings.fight.encounterSaved(saved.name))
                                    request.onSaved?.let {
                                        it(saved)
                                        onDismiss()
                                    }
                                }
                                val nameExists = prepared.all.orEmpty().any { it.name == name }
                                val savedId = draft.savedId
                                if (request.onSaved == null && draft.savedName != null && savedId != null && name != draft.savedName && !nameExists) {
                                    ToolbarButton(strings.fight.rename) { save(savedId) }
                                }
                                val saveLabel = if (request.onSaved != null) strings.fight.saveAndPlace else strings.fight.saveEncounter
                                if (name != draft.savedName && nameExists) {
                                    ConfirmButton(saveLabel, strings.fight.overwriteQuestion) { save() }
                                } else {
                                    ToolbarButton(saveLabel) { save() }
                                }
                            }
                            TextButton(onClick = onDismiss) {
                                Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                            }
                            Button(
                                onClick = { start(draft.toEncounter().let { it.copy(name = it.name.ifBlank { projectName }) }) },
                                enabled = draft.toEncounter().canStart(players, candidates),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GrimoireColors.GoldPrimary,
                                    contentColor = GrimoireColors.Background,
                                    disabledContainerColor = GrimoireColors.SurfaceHover,
                                    disabledContentColor = GrimoireColors.ParchmentDim
                                ),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(strings.fight.start, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
                drag.dragged?.let { dragged ->
                    DragGhost(dragged, overlayCoords)
                }
            }
        }
    }
}

@Composable
private fun FightTextField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier, maxLines: Int = 1) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = GrimoireColors.ParchmentMuted) },
        singleLine = maxLines == 1,
        maxLines = maxLines,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = GrimoireColors.GoldPrimary,
            unfocusedBorderColor = GrimoireColors.BorderBronze,
            focusedTextColor = GrimoireColors.ParchmentLight,
            unfocusedTextColor = GrimoireColors.ParchmentLight
        )
    )
}
