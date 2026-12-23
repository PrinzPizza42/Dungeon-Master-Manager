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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dnd_exchange.CombatStats
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.InitiativeMode
import de.luca.dnd_exchange.InitiativeRule
import de.luca.dnd_exchange.Participant
import de.luca.dnd_exchange.RollKind
import de.luca.dungeon_master_manager.data.AmbushSide
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.FightMarker
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.data.PreparedRule
import de.luca.dungeon_master_manager.data.findFightMarkers
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.data.quotedNames
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.pdf.ConfirmButton
import de.luca.dungeon_master_manager.ui.pdf.SmallField
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.util.UUID

private const val PLAYER = "PC"
private const val MAX_COUNT = 30
internal val FIGHTER_TYPES = listOf(PLAYER, "NPC", "Monster")

/** An entity that can fight. [projectPath] is null for global entities. */
private data class Candidate(val entity: Entity, val projectPath: String?) {
    val ref = EntityRef(entity.id, projectPath)
    val isPlayer = entity.type == PLAYER
    val maxCount get() = if (isPlayer) 1 else MAX_COUNT
}

/** The fight that is being put together. */
private class FightDraft(name: String, ambushBonus: Int) {
    var name by mutableStateOf(name)
    var notes by mutableStateOf("")
    val counts = mutableStateMapOf<EntityRef, Int>()
    val rules = mutableStateMapOf<EntityRef, InitiativeRule>()
    var playerRule by mutableStateOf(InitiativeRule())
    var ambush by mutableStateOf<AmbushSide?>(null)
    var ambushBonus by mutableStateOf(ambushBonus)

    /** The prepared encounter this came from. Saving under its name needs no question. */
    var savedName by mutableStateOf<String?>(null)
    var savedId by mutableStateOf<String?>(null)

    fun countOf(candidate: Candidate) = counts[candidate.ref] ?: 0

    fun toEncounter(candidates: List<Candidate>) = PreparedEncounter(
        name = name.trim(),
        members = candidates.filter { !it.isPlayer && countOf(it) > 0 }.map {
            PreparedMember(it.entity.id, it.projectPath == null, it.entity.name, countOf(it), PreparedRule(rules[it.ref] ?: InitiativeRule()))
        },
        playerRule = PreparedRule(playerRule),
        ambush = ambush,
        ambushBonus = ambushBonus,
        notes = notes.trim(),
        id = if (name.trim() == savedName) savedId ?: UUID.randomUUID().toString() else UUID.randomUUID().toString()
    )

    /** Keeps the chosen characters. */
    fun load(encounter: PreparedEncounter, candidates: List<Candidate>) {
        name = encounter.name
        savedName = encounter.name
        savedId = encounter.id
        notes = encounter.notes
        playerRule = encounter.playerRule.toRule()
        ambush = encounter.ambush
        ambushBonus = encounter.ambushBonus
        candidates.filterNot { it.isPlayer }.forEach { counts.remove(it.ref) }
        rules.clear()
        for ((candidate, member) in encounter.found(candidates)) {
            counts[candidate.ref] = member.count.coerceIn(1, MAX_COUNT)
            rules[candidate.ref] = member.rule.toRule()
        }
    }
}

private fun PreparedEncounter.found(candidates: List<Candidate>): List<Pair<Candidate, PreparedMember>> = members.mapNotNull { member ->
    candidates.find { !it.isPlayer && it.entity.id == member.entityId && (it.projectPath == null) == member.isGlobal }?.to(member)
}

private fun PreparedEncounter.missing(candidates: List<Candidate>): List<PreparedMember> = members - found(candidates).map { it.second }.toSet()

private fun PreparedEncounter.toFight(players: List<Candidate>, candidates: List<Candidate>, projectPath: String): Fight {
    fun InitiativeRule.withAmbush(side: AmbushSide) = if (ambush == side) copy(modifier = modifier + ambushBonus) else this
    fun participant(candidate: Candidate, count: Int, rule: InitiativeRule): Participant {
        val entity = candidate.entity
        return Participant(
            entity = candidate.ref,
            name = entity.name,
            type = entity.type,
            color = entity.color?.takeIf { it.isNotBlank() }?.let { "#%06X".format(parseEntityColor(it).toArgb() and 0xFFFFFF) },
            count = count,
            initiativeBonus = entity.initiativeBonus?.toInt() ?: 0,
            rule = rule,
            stats = CombatStats(
                armorClass = entity.armorClass?.toInt(),
                maxHp = entity.maxHp?.toInt(),
                // Several creatures cannot share the wounds of one entity, and someone dead who fights again starts afresh
                hp = entity.hp?.toInt().takeIf { !candidate.isPlayer && count == 1 && entity.isDead != 1L }
            )
        )
    }
    return Fight(
        name = name,
        participants = players.map { participant(it, 1, playerRule.toRule().withAmbush(AmbushSide.PLAYERS)) } +
            found(candidates).map { (candidate, member) ->
                participant(candidate, member.count.coerceIn(1, MAX_COUNT), member.rule.toRule().withAmbush(AmbushSide.ENEMIES))
            },
        notes = notes,
        projectPath = projectPath
    )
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
    val scope = rememberCoroutineScope()
    val candidates = remember(projectEntities, globalEntities, projectPath) {
        (projectEntities.map { Candidate(it, projectPath) } + globalEntities.map { Candidate(it, null) })
            .filter { it.entity.type in FIGHTER_TYPES }
            .sortedWith(compareBy({ FIGHTER_TYPES.indexOf(it.entity.type) }, { it.entity.name.lowercase() }))
    }
    val draft = remember {
        FightDraft("$projectName ${LocalDate.now()}", AppSettingsRepository.settings.value.ambushBonus).apply {
            candidates.filter { it.isPlayer && it.projectPath != null }.forEach { counts[it.ref] = 1 }
        }
    }
    val prepared = remember(projectPath) { PreparedEncounters.of(projectPath) }
    fun loadEncounter(encounter: PreparedEncounter) {
        val missing = encounter.missing(candidates)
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
        val missing = encounter.missing(candidates)
        if (missing.isNotEmpty()) NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
        val dead = encounter.found(candidates).map { it.first.entity }.filter { it.isDead == 1L }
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
                    AmbushRow(draft) { bonus -> scope.launch { AppSettingsRepository.setAmbushBonus(bonus) } }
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
                            if (type == PLAYER && players.isNotEmpty()) {
                                item(key = "playerRule") { RuleEditor(draft.playerRule) { draft.playerRule = it } }
                            }
                            items(ofType, key = { "${it.projectPath}/${it.entity.id}" }) { candidate ->
                                CandidateRow(
                                    candidate = candidate,
                                    count = draft.countOf(candidate),
                                    onCount = { draft.counts[candidate.ref] = it },
                                    rule = draft.rules[candidate.ref] ?: InitiativeRule(),
                                    onRule = { draft.rules[candidate.ref] = it }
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
                            val encounter = draft.toEncounter(candidates).let { if (id != null) it.copy(id = id) else it }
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
                        onClick = { start(draft.toEncounter(candidates).let { it.copy(name = it.name.ifBlank { projectName }) }) },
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

@Composable
private fun AmbushRow(draft: FightDraft, onBonusChosen: (Int) -> Unit) {
    Row(
        modifier = Modifier.height(30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(strings.fight.ambushBy, fontSize = 13.sp, color = GrimoireColors.ParchmentMuted)
        Choice(strings.fight.nobody, draft.ambush == null) { draft.ambush = null }
        Choice(strings.fight.enemies, draft.ambush == AmbushSide.ENEMIES) { draft.ambush = AmbushSide.ENEMIES }
        Choice(strings.fight.players, draft.ambush == AmbushSide.PLAYERS) { draft.ambush = AmbushSide.PLAYERS }
        if (draft.ambush != null) {
            Text(strings.fight.modifier, fontSize = 13.sp, color = GrimoireColors.ParchmentMuted)
            NumberField(draft.ambushBonus) {
                draft.ambushBonus = it
                onBonusChosen(it)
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
private fun CandidateRow(candidate: Candidate, count: Int, onCount: (Int) -> Unit, rule: InitiativeRule, onRule: (InitiativeRule) -> Unit) {
    val entity = candidate.entity
    GrimoireCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        borderColor = if (count > 0) GrimoireColors.GoldPrimary else null
    ) {
        Column {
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
            if (count > 0 && !candidate.isPlayer) {
                Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp)) { RuleEditor(rule, onRule) }
            }
        }
    }
}

private fun signed(number: Int) = if (number >= 0) "+$number" else "$number"

private fun modeName(mode: InitiativeMode) = when (mode) {
    InitiativeMode.MANUAL -> strings.fight.manual
    InitiativeMode.ROLL_EACH -> strings.fight.rollEach
    InitiativeMode.ROLL_ONCE -> strings.fight.rollOnce
    InitiativeMode.FIXED -> strings.fight.fixed
}

private fun rollName(roll: RollKind) = when (roll) {
    RollKind.NORMAL -> strings.fight.normal
    RollKind.ADVANTAGE -> strings.fight.advantage
    RollKind.DISADVANTAGE -> strings.fight.disadvantage
}

private val InitiativeRule.isRolled get() = mode == InitiativeMode.ROLL_EACH || mode == InitiativeMode.ROLL_ONCE

private fun summaryOf(rule: InitiativeRule) = listOfNotNull(
    modeName(rule.mode) + if (rule.mode == InitiativeMode.FIXED) " ${rule.fixedValue}" else "",
    rollName(rule.roll).takeIf { rule.isRolled && rule.roll != RollKind.NORMAL },
    signed(rule.modifier).takeIf { rule.modifier != 0 },
    strings.fight.alwaysFirst.takeIf { rule.alwaysFirst }
).joinToString()

/** One line that opens the settings when clicked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(rule: InitiativeRule, onChange: (InitiativeRule) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ToolbarButton("${strings.fight.initiative(summaryOf(rule))} ${if (isOpen) "▴" else "▾"}") { isOpen = !isOpen }
        if (isOpen) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InitiativeMode.entries.forEach { mode -> Choice(modeName(mode), rule.mode == mode) { onChange(rule.copy(mode = mode)) } }
                if (rule.mode == InitiativeMode.FIXED) NumberField(rule.fixedValue) { onChange(rule.copy(fixedValue = it)) }
            }
            if (rule.isRolled) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RollKind.entries.forEach { roll -> Choice(rollName(roll), rule.roll == roll) { onChange(rule.copy(roll = roll)) } }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(strings.fight.modifier, fontSize = 13.sp, color = GrimoireColors.ParchmentMuted)
                NumberField(rule.modifier) { onChange(rule.copy(modifier = it)) }
                Choice(strings.fight.alwaysFirst, rule.alwaysFirst) { onChange(rule.copy(alwaysFirst = !rule.alwaysFirst)) }
            }
        }
    }
}

/** A small button that shows whether it is chosen. */
@Composable
private fun Choice(text: String, isSelected: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.SurfaceLow,
            contentColor = if (isSelected) GrimoireColors.Background else GrimoireColors.ParchmentLight
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Text(text, fontSize = 12.sp, maxLines = 1)
    }
}

/** Up to three digits with an optional sign. */
internal fun numberInput(text: String): String {
    val sign = text.firstOrNull()?.takeIf { it in "+-" }?.toString().orEmpty()
    return sign + text.filter { it.isDigit() }.take(3)
}

@Composable
private fun NumberField(value: Int, onChange: (Int) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    // Changed from outside. An empty field counts as 0 and may stay empty while typing.
    LaunchedEffect(value) { if ((text.toIntOrNull() ?: 0) != value) text = value.toString() }
    SmallField(text, {
        text = numberInput(it)
        onChange(text.toIntOrNull() ?: 0)
    }, "0", Modifier.width(52.dp))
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
