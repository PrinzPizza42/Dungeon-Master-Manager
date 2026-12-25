package de.luca.dungeon_master_manager.ui.fight

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.luca.dnd_exchange.EntityRef
import de.luca.dungeon_master_manager.data.TEAM_COLORS
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.pdf.ConfirmButton
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import kotlinx.coroutines.delay

private const val DELETE_CONFIRM_MS = 4_000L
internal val TEAM_COLUMN_WIDTH = 240.dp

internal fun parseTeamColor(hex: String): Color = try {
    val clean = hex.removePrefix("#")
    Color(clean.toLong(16) or 0xFF000000L)
} catch (_: Exception) {
    GrimoireColors.GoldPrimary
}

@Composable
internal fun TeamColumn(
    team: BoardTeam,
    otherTeams: List<BoardTeam>,
    isActive: Boolean,
    canDelete: Boolean,
    canSave: Boolean,
    saveNameExists: Boolean,
    onActivate: () -> Unit,
    onRename: (String) -> Unit,
    onRecolor: (String) -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    onWaiting: (Boolean) -> Unit,
    onCount: (EntityRef, Int) -> Unit,
    onMove: (EntityRef, Int, Int) -> Unit,
    drag: TeamDrag,
    onDrop: (Dragged, Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    var colorMenuOpen by remember { mutableStateOf(false) }
    var isAskingDelete by remember(team.id) { mutableStateOf(false) }

    DisposableEffect(drag, team.id) {
        onDispose { drag.targets.remove(team.id) }
    }

    val isDropTarget = drag.dragged?.let { it.fromTeam != team.id && drag.targetAt(it.position) == team.id } == true

    LaunchedEffect(isAskingDelete) {
        if (isAskingDelete) {
            delay(DELETE_CONFIRM_MS)
            isAskingDelete = false
        }
    }

    val shape = RoundedCornerShape(8.dp)
    val totalFighters = team.entries.sumOf { it.count }
    val knownHpEntries = team.entries.filter { it.candidate.entity.maxHp != null }
    val hpText = if (knownHpEntries.isEmpty()) {
        null
    } else {
        val totalHp = knownHpEntries.sumOf { (it.candidate.entity.maxHp ?: 0L) * it.count }
        val hasUnknown = knownHpEntries.size < team.entries.size
        strings.fight.stats(totalHp, null) + if (hasUnknown) "+" else ""
    }

    Column(
        modifier = modifier
            .width(TEAM_COLUMN_WIDTH)
            .fillMaxHeight()
            .onGloballyPositioned { drag.targets[team.id] = it.boundsInWindow() }
            .clip(shape)
            .background(
                when {
                    isDropTarget -> GrimoireColors.SurfaceHover
                    isActive -> GrimoireColors.SurfaceCard
                    else -> GrimoireColors.SurfaceLow
                },
                shape
            )
            .border(
                BorderStroke(
                    width = if (isDropTarget || isActive) 2.dp else 1.dp,
                    color = if (isDropTarget || isActive) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze
                ),
                shape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onActivate
            )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box {
                    val colorLabel = strings.fight.teamColor
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(parseTeamColor(team.color), RoundedCornerShape(3.dp))
                            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(3.dp))
                            .semantics { contentDescription = colorLabel }
                            .clickable {
                                onActivate()
                                colorMenuOpen = true
                            }
                    )
                    DropdownMenu(
                        expanded = colorMenuOpen,
                        onDismissRequest = { colorMenuOpen = false },
                        modifier = Modifier
                            .background(GrimoireColors.SurfaceCard)
                            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(4.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TEAM_COLORS.chunked(4).forEach { rowColors ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowColors.forEach { hex ->
                                        val isChosen = hex.equals(team.color, ignoreCase = true)
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(parseTeamColor(hex), RoundedCornerShape(4.dp))
                                                .border(
                                                    width = if (isChosen) 2.dp else 1.dp,
                                                    color = if (isChosen) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze,
                                                    shape = RoundedCornerShape(4.dp)
                                                )
                                                .clickable {
                                                    onRecolor(hex)
                                                    colorMenuOpen = false
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val nameLabel = strings.fight.teamNameLabel
                BasicTextField(
                    value = team.name,
                    onValueChange = { onRename(it.take(MAX_TEAM_NAME_LENGTH)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleSmall.copy(
                        color = GrimoireColors.ParchmentLight,
                        fontWeight = FontWeight.Bold
                    ),
                    cursorBrush = SolidColor(GrimoireColors.GoldPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { if (it.isFocused) onActivate() }
                        .semantics { contentDescription = nameLabel },
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (team.name.isEmpty()) {
                                Text(
                                    nameLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = GrimoireColors.ParchmentDim,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    }
                )

                Text(
                    "$totalFighters",
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.GoldPrimary,
                    fontWeight = FontWeight.Bold
                )

                IconButton(
                    onClick = {
                        onActivate()
                        if (team.entries.isEmpty()) {
                            onDelete()
                        } else {
                            isAskingDelete = !isAskingDelete
                        }
                    },
                    enabled = canDelete,
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = GrimoireColors.ParchmentMuted,
                        disabledContentColor = GrimoireColors.ParchmentDim.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = strings.fight.deleteTeam,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hpText != null) {
                    Text(hpText, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.ParchmentMuted)
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                if (canSave && saveNameExists) {
                    key(team.name.trim()) {
                        ConfirmButton(strings.fight.saveTeam, strings.fight.overwriteQuestion) {
                            onActivate()
                            onSave()
                        }
                    }
                } else {
                    ToolbarButton(strings.fight.saveTeam, enabled = canSave) {
                        onActivate()
                        onSave()
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable {
                        onActivate()
                        onWaiting(!team.isWaiting)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Checkbox(
                    checked = team.isWaiting,
                    onCheckedChange = {
                        onActivate()
                        onWaiting(it)
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = GrimoireColors.GoldPrimary,
                        uncheckedColor = GrimoireColors.BorderBronze,
                        checkmarkColor = GrimoireColors.Background
                    ),
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = strings.fight.joinsLater,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isAskingDelete) {
                ToolbarButton(strings.fight.deleteQuestion) {
                    isAskingDelete = false
                    onDelete()
                }
            }
        }

        GrimoireDivider()

        if (team.entries.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    strings.fight.emptyTeam,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentDim,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(team.entries, key = { "${it.candidate.projectPath}/${it.candidate.entity.id}" }) { entry ->
                    TeamEntryCard(
                        entry = entry,
                        teamId = team.id,
                        otherTeams = otherTeams,
                        drag = drag,
                        onDrop = onDrop,
                        onActivate = onActivate,
                        onCount = { newCount -> onCount(entry.candidate.ref, newCount) },
                        onMove = { toTeamId, count -> onMove(entry.candidate.ref, toTeamId, count) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeamEntryCard(
    entry: TeamEntry,
    teamId: Int,
    otherTeams: List<BoardTeam>,
    drag: TeamDrag,
    onDrop: (Dragged, Int?) -> Unit,
    onActivate: () -> Unit,
    onCount: (Int) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    val candidate = entry.candidate
    val entity = candidate.entity
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        GrimoireCard(
            modifier = Modifier
                .fillMaxWidth()
                .fighterDragSource(drag, candidate, count = entry.count, fromTeam = teamId, onDrop = onDrop)
                .pointerInput(candidate.ref) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                onActivate()
                                menuOpen = true
                            }
                        }
                    }
                },
            onClick = onActivate
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

                if (!candidate.isPlayer) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CountButton(Icons.Default.Remove, strings.fight.fewer, enabled = true) {
                            onActivate()
                            onCount(entry.count - 1)
                        }
                        Text(
                            "${entry.count}",
                            color = GrimoireColors.GoldPrimary,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(24.dp)
                        )
                        CountButton(Icons.Default.Add, strings.fight.more, enabled = entry.count < candidate.maxCount) {
                            onActivate()
                            onCount(entry.count + 1)
                        }
                    }
                }
            }
        }

        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier
                .background(GrimoireColors.SurfaceCard)
                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(4.dp))
        ) {
            otherTeams.forEach { other ->
                DropdownMenuItem(
                    text = { Text(strings.fight.moveTo(other.name), color = GrimoireColors.ParchmentLight) },
                    onClick = {
                        menuOpen = false
                        onMove(other.id, entry.count)
                    }
                )
                if (entry.count > 1) {
                    DropdownMenuItem(
                        text = { Text(strings.fight.moveOneTo(other.name), color = GrimoireColors.ParchmentLight) },
                        onClick = {
                            menuOpen = false
                            onMove(other.id, 1)
                        }
                    )
                }
            }
            DropdownMenuItem(
                text = { Text(strings.fight.remove, color = GrimoireColors.CrimsonError) },
                onClick = {
                    menuOpen = false
                    onCount(0)
                }
            )
        }
    }
}

@Composable
internal fun CountButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = GrimoireColors.GoldPrimary,
            disabledContentColor = GrimoireColors.ParchmentDim.copy(alpha = 0.4f)
        ),
        modifier = Modifier.size(30.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
    }
}
