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
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.Participant
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import java.time.LocalDate

private const val PLAYER = "PC"
private const val MAX_COUNT = 30
private val FIGHTER_TYPES = listOf(PLAYER, "NPC", "Monster")

/** An entity that can fight. [projectPath] is null for global entities. */
private data class Candidate(val entity: Entity, val projectPath: String?) {
    val ref = EntityRef(entity.id, projectPath)
    val maxCount get() = if (entity.type == PLAYER) 1 else MAX_COUNT

    fun toParticipant(count: Int) = Participant(
        entity = ref,
        name = entity.name,
        type = entity.type,
        color = entity.color?.takeIf { it.isNotBlank() }?.let { "#%06X".format(parseEntityColor(it).toArgb() and 0xFFFFFF) },
        count = count
    )
}

/** Lets the user choose who fights. The characters of the campaign are already selected. */
@Composable
fun StartFightDialog(
    projectName: String,
    projectPath: String,
    projectEntities: List<Entity>,
    globalEntities: List<Entity>,
    onDismiss: () -> Unit,
    onStart: (Fight) -> Unit
) {
    val candidates = remember(projectEntities, globalEntities, projectPath) {
        (projectEntities.map { Candidate(it, projectPath) } + globalEntities.map { Candidate(it, null) })
            .filter { it.entity.type in FIGHTER_TYPES }
            .sortedWith(compareBy({ FIGHTER_TYPES.indexOf(it.entity.type) }, { it.entity.name.lowercase() }))
    }
    val counts = remember {
        mutableStateMapOf<EntityRef, Int>().apply {
            candidates.filter { it.entity.type == PLAYER && it.projectPath != null }.forEach { put(it.ref, 1) }
        }
    }
    var name by remember { mutableStateOf("$projectName ${LocalDate.now()}") }
    var query by remember { mutableStateOf("") }

    val participants = candidates.mapNotNull { candidate -> counts[candidate.ref]?.takeIf { it > 0 }?.let(candidate::toParticipant) }
    val shown = candidates.filter { it.entity.name.contains(query.trim(), ignoreCase = true) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.width(560.dp).fillMaxHeight(0.85f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.fight.dialogTitle, style = MaterialTheme.typography.titleLarge, color = GrimoireColors.GoldPrimary)
                    FightTextField(name, { name = it }, strings.fight.name)
                    FightTextField(query, { query = it }, strings.fight.search)
                }
                GrimoireDivider()

                if (shown.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (candidates.isEmpty()) strings.fight.noEntities else strings.fight.noMatches,
                            color = GrimoireColors.ParchmentMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                        shown.groupBy { it.entity.type }.forEach { (type, ofType) ->
                            item(key = type) {
                                Text(
                                    text = strings.entities.typeName(type).uppercase(),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = GrimoireColors.GoldPrimary,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                            }
                            items(ofType, key = { "${it.projectPath}/${it.entity.id}" }) { candidate ->
                                CandidateRow(candidate, counts[candidate.ref] ?: 0) { counts[candidate.ref] = it }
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
                    Text(strings.fight.selected(participants.sumOf { it.count }), color = GrimoireColors.ParchmentMuted, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted) }
                    Button(
                        onClick = { onStart(Fight(name.trim().ifBlank { projectName }, participants)) },
                        enabled = participants.isNotEmpty(),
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
private fun FightTextField(value: String, onValueChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = GrimoireColors.ParchmentMuted) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = GrimoireColors.GoldPrimary,
            unfocusedBorderColor = GrimoireColors.BorderBronze,
            focusedTextColor = GrimoireColors.ParchmentLight,
            unfocusedTextColor = GrimoireColors.ParchmentLight,
        )
    )
}
