package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dnd_exchange.Fight
import de.luca.dungeon_master_manager.data.FightMarker
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.findFightMarkers
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.data.quotedNames
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.fight.Candidate
import de.luca.dungeon_master_manager.ui.fight.FIGHTER_TYPES
import de.luca.dungeon_master_manager.ui.fight.TeamBoard
import de.luca.dungeon_master_manager.ui.fight.found
import de.luca.dungeon_master_manager.ui.fight.missing
import de.luca.dungeon_master_manager.ui.fight.toFight
import de.luca.dungeon_master_manager.ui.pdf.ConfirmButton
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** The fight that is being put together. */
private class FightDraft(name: String, initialPlayers: List<Candidate>) {
    var name by mutableStateOf(name)
    var notes by mutableStateOf("")
    val board = TeamBoard(initialPlayers)

    /** The prepared encounter this came from. Saving under its name needs no question. */
    var savedName by mutableStateOf<String?>(null)
    var savedId by mutableStateOf<String?>(null)

    fun countOf(candidate: Candidate) = board.countOf(candidate.ref)

    fun toEncounter(): PreparedEncounter {
        val trimmed = name.trim()
        val id = if (trimmed == savedName) savedId ?: UUID.randomUUID().toString() else UUID.randomUUID().toString()
        return board.toEncounter(id, trimmed, notes)
    }

    /** Keeps the chosen characters. */
    fun load(encounter: PreparedEncounter, candidates: List<Candidate>) {
        name = encounter.name
        savedName = encounter.name
        savedId = encounter.id
        notes = encounter.notes
        board.load(encounter, candidates)
    }
}

/** Lets the user choose who fights, or start a prepared encounter. The characters of the campaign are already selected. */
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
        (projectEntities.map { Candidate(it, projectPath) } + globalEntities.map { Candidate(it, null) })
            .filter { it.entity.type in FIGHTER_TYPES }
            .sortedWith(compareBy({ FIGHTER_TYPES.indexOf(it.entity.type) }, { it.entity.name.lowercase() }))
    }
    val draft = remember {
        FightDraft("$projectName ${LocalDate.now()}", candidates.filter { it.isPlayer && it.projectPath != null })
    }
    val prepared = remember(projectPath) { PreparedEncounters.of(projectPath) }
    fun loadEncounter(encounter: PreparedEncounter) {
        val missing = encounter.missing(candidates).distinctBy { it.entityId to it.isGlobal }
        if (missing.isNotEmpty()) NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
        draft.load(encounter, candidates)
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
    var query by remember { mutableStateOf("") }

    fun matches(name: String) = name.contains(query.trim(), ignoreCase = true)
    val shown = candidates.filter { matches(it.entity.name) }
    val shownEncounters = prepared.all.orEmpty().filter { matches(it.name) }
    val players = candidates.filter { it.isPlayer && draft.countOf(it) > 0 }
    val fighterCount = candidates.sumOf(draft::countOf)

    fun start(encounter: PreparedEncounter) {
        val missing = encounter.missing(candidates).distinctBy { it.entityId to it.isGlobal }
        if (missing.isNotEmpty()) NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
        val dead = encounter.found(candidates).map { it.first }.distinctBy { it.ref }.map { it.entity }.filter { it.isDead == 1L }
        if (dead.isNotEmpty()) NotificationCenter.warning(strings.fight.startedDead(quotedNames(dead.map { it.name })))
        onStart(encounter.toFight(players, candidates, projectPath))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.width(660.dp).fillMaxHeight(0.9f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.fight.dialogTitle, style = MaterialTheme.typography.titleLarge, color = GrimoireColors.GoldPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FightTextField(draft.name, { draft.name = it }, strings.fight.name, Modifier.weight(1f))
                        FightTextField(query, { query = it }, strings.fight.search, Modifier.weight(1f))
                    }
                    FightTextField(draft.notes, { draft.notes = it }, strings.fight.notes, Modifier.fillMaxWidth(), maxLines = 3)
                }
                GrimoireDivider()

                if (prepared.all == null) {
                    // Encounters added above the list later would be scrolled out of view
                    Spacer(Modifier.weight(1f))
                } else if (shown.isEmpty() && shownEncounters.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (candidates.isEmpty()) strings.fight.noEntities else strings.fight.noMatches,
                            color = GrimoireColors.ParchmentMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                        if (shownEncounters.isNotEmpty()) {
                            item(key = "prepared") { SectionTitle(strings.fight.prepared) }
                            items(shownEncounters, key = { "prepared/${it.id}" }) { encounter ->
                                EncounterRow(
                                    encounter = encounter,
                                    canStart = players.isNotEmpty() || encounter.found(candidates).isNotEmpty(),
                                    markers = markersByEncounter[encounter.id].orEmpty(),
                                    onShowMarker = onShowMarker,
                                    onLoad = { loadEncounter(encounter) },
                                    onDelete = { prepared.delete(encounter.name) },
                                    onStart = { start(encounter) }
                                )
                            }
                        }
                        shown.groupBy { it.entity.type }.forEach { (type, ofType) ->
                            item(key = type) { SectionTitle(strings.entities.typeName(type)) }
                            items(ofType, key = { "${it.projectPath}/${it.entity.id}" }) { candidate ->
                                val current = draft.countOf(candidate)
                                CandidateRow(
                                    candidate = candidate,
                                    count = current,
                                    onCount = { newCount ->
                                        val teamId = if (candidate.isPlayer) {
                                            draft.board.teams.first().id
                                        } else {
                                            (draft.board.teams.getOrNull(1) ?: draft.board.teams.first()).id
                                        }
                                        if (newCount > current) {
                                            draft.board.add(candidate, teamId)
                                        } else if (newCount < current) {
                                            val sourceTeam = draft.board.teams.find { it.id == teamId && it.entries.any { e -> e.candidate.ref == candidate.ref } }
                                                ?: draft.board.teams.lastOrNull { it.entries.any { e -> e.candidate.ref == candidate.ref } }
                                            if (sourceTeam != null) {
                                                val entryCount = sourceTeam.entries.first { it.candidate.ref == candidate.ref }.count
                                                draft.board.setCount(candidate.ref, sourceTeam.id, entryCount - (current - newCount))
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                GrimoireDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.fight.selected(fighterCount), color = GrimoireColors.ParchmentMuted, modifier = Modifier.weight(1f))
                    val name = draft.name.trim()
                    if (name.isNotEmpty() && prepared.all != null && fighterCount > players.size) {
                        fun save(id: String? = null) {
                            val encounter = draft.toEncounter().let { if (id != null) it.copy(id = id) else it }
                            val saved = prepared.save(encounter) ?: return
                            draft.savedName = saved.name
                            draft.savedId = saved.id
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
                    TextButton(onClick = onDismiss) { Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted) }
                    Button(
                        onClick = { start(draft.toEncounter().let { it.copy(name = it.name.ifBlank { projectName }) }) },
                        enabled = fighterCount > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = GrimoireColors.GoldPrimary, contentColor = GrimoireColors.Background),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(strings.fight.start, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) = Text(
    text = text.uppercase(),
    style = MaterialTheme.typography.titleSmall,
    color = GrimoireColors.GoldPrimary,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.sp,
    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EncounterRow(
    encounter: PreparedEncounter,
    canStart: Boolean,
    markers: List<FightMarker>,
    onShowMarker: ((FightMarker) -> Unit)?,
    onLoad: () -> Unit,
    onDelete: () -> Unit,
    onStart: () -> Unit
) {
    GrimoireCard(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(encounter.name, color = GrimoireColors.ParchmentLight, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    encounter.memberText,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (markers.isNotEmpty() && onShowMarker != null) {
                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        markers.forEach { marker ->
                            ToolbarButton("📍 ${File(marker.mapPath).nameWithoutExtension}") { onShowMarker(marker) }
                        }
                    }
                }
            }
            ConfirmButton(strings.common.delete, strings.fight.deleteQuestion, onDelete)
            ToolbarButton(strings.fight.load, onClick = onLoad)
            ToolbarButton("⚔ ${strings.fight.start}", enabled = canStart, onClick = onStart)
        }
    }
}

@Composable
private fun CandidateRow(candidate: Candidate, count: Int, onCount: (Int) -> Unit) {
    val entity = candidate.entity
    GrimoireCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        borderColor = if (count > 0) GrimoireColors.GoldPrimary else null
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(16.dp)
                    .background(parseEntityColor(entity.color), RoundedCornerShape(3.dp))
                    .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(3.dp))
            )
            Spacer(Modifier.width(12.dp))
            Text(
                entity.name,
                color = GrimoireColors.ParchmentLight,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val wounds = entity.woundText()
            if (wounds != null) {
                Text(wounds, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.CrimsonError, modifier = Modifier.padding(start = 8.dp))
            }
            val stats = strings.fight.stats(entity.maxHp.takeIf { wounds == null }, entity.armorClass)
            if (stats.isNotEmpty()) {
                Text(stats, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.ParchmentMuted, modifier = Modifier.padding(horizontal = 8.dp))
            }
            if (candidate.projectPath == null) {
                Text(strings.fight.global, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.ParchmentMuted)
            }
            CountButton(Icons.Default.Remove, strings.fight.fewer, enabled = count > 0) { onCount(count - 1) }
            Text(
                "$count",
                color = if (count > 0) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentDim,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp)
            )
            CountButton(Icons.Default.Add, strings.fight.more, enabled = count < candidate.maxCount) { onCount(count + 1) }
        }
    }
}

@Composable
private fun CountButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = GrimoireColors.GoldPrimary,
            disabledContentColor = GrimoireColors.ParchmentDim.copy(alpha = 0.4f)
        ),
        modifier = Modifier.size(36.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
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
            unfocusedTextColor = GrimoireColors.ParchmentLight,
        )
    )
}
