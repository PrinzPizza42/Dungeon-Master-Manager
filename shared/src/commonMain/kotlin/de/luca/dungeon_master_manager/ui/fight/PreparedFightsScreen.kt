package de.luca.dungeon_master_manager.ui.fight

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.FighterRequest
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.ProjectInfo
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import java.awt.Window
import java.io.File

/** [onStart] gets the function that finds the linked sheet of an entity, for [withSheetValues]. */
@Composable
fun PreparedFightsScreen(
    request: FighterRequest,
    onClose: () -> Unit,
    onStart: (Fight, (EntityRef) -> File?) -> Unit,
    window: Window? = null,
    windowState: WindowState? = null
) {
    FightPickerWindow(
        title = strings.fight.preparedFightsTitle,
        requestedProjectPath = request.projectPath,
        onClose = onClose,
        window = window,
        windowState = windowState
    ) { projects, selectedPath, onSelectPath, modifier ->
        PreparedFightsContent(
            projects = projects,
            selectedPath = selectedPath,
            onSelectPath = onSelectPath,
            onClose = onClose,
            onStart = onStart,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreparedFightsContent(
    projects: List<ProjectInfo>,
    selectedPath: String?,
    onSelectPath: (String?) -> Unit,
    onClose: () -> Unit,
    onStart: (Fight, (EntityRef) -> File?) -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = rememberEntityViewModel(selectedPath)
    val projectEntities by viewModel.projectEntities.collectAsState()
    val globalEntities by viewModel.globalEntities.collectAsState()
    val candidates = remember(projectEntities, globalEntities, selectedPath) {
        fighterCandidates(projectEntities, globalEntities, selectedPath)
    }

    val prepared = remember(selectedPath) { selectedPath?.let(PreparedEncounters::of) }
    LaunchedEffect(prepared) {
        prepared?.load()
    }

    val campaignPlayers = remember(candidates) {
        candidates.filter { it.isPlayer && it.projectPath != null }
    }
    val unticked = remember(selectedPath) { mutableStateMapOf<EntityRef, Boolean>() }
    val presentPlayers = campaignPlayers.filter { unticked[it.ref] != true }

    fun start(encounter: PreparedEncounter) {
        val path = selectedPath ?: return
        encounter.warnBeforeStart(candidates)
        val fight = encounter.toFight(presentPlayers, candidates, path)
        val used = (presentPlayers + encounter.found(candidates).map { it.first }).distinctBy { it.ref }
        val sheetByRef = snapshotSheetFiles(used, viewModel)
        onStart(fight) { ref -> sheetByRef[ref] }
    }

    Column(modifier) {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            val selectedProject = projects.find { it.path == selectedPath }
            CompactDropdown(
                label = strings.fight.campaign,
                selectedText = selectedProject?.config?.name ?: strings.entities.none,
                options = projects,
                optionText = { it.config.name },
                onSelect = { onSelectPath(it.path) },
                enabled = projects.isNotEmpty()
            )
        }

        GrimoireDivider()

        val encounters = prepared?.all
        when {
            selectedPath == null || encounters == null -> Spacer(Modifier.weight(1f))
            encounters.isEmpty() -> {
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        strings.fight.noPrepared,
                        color = GrimoireColors.ParchmentMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    items(encounters, key = { it.id }) { encounter ->
                        val canStart = presentPlayers.isNotEmpty() || encounter.found(candidates).isNotEmpty()
                        PreparedFightRow(
                            encounter = encounter,
                            canStart = canStart,
                            onStart = { start(encounter) }
                        )
                    }
                }
            }
        }

        GrimoireDivider()

        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (campaignPlayers.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        strings.fight.present,
                        style = MaterialTheme.typography.bodySmall,
                        color = GrimoireColors.ParchmentMuted
                    )
                    campaignPlayers.forEach { player ->
                        val checked = unticked[player.ref] != true
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { unticked[player.ref] = checked }
                                .padding(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { unticked[player.ref] = !it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = GrimoireColors.GoldPrimary,
                                    uncheckedColor = GrimoireColors.BorderBronze,
                                    checkmarkColor = GrimoireColors.Background
                                ),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = player.entity.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = GrimoireColors.ParchmentLight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }

            TextButton(onClick = onClose) {
                Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
            }
        }
    }
}

@Composable
private fun PreparedFightRow(
    encounter: PreparedEncounter,
    canStart: Boolean,
    onStart: () -> Unit
) {
    GrimoireCard(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    encounter.name,
                    color = GrimoireColors.ParchmentLight,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    encounter.memberText,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ToolbarButton("⚔ ${strings.fight.start}", enabled = canStart, onClick = onStart)
        }
    }
}
