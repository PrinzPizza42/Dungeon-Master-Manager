package de.luca.dungeon_master_manager.ui.fight

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowState
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.FighterRequest
import de.luca.dnd_exchange.Team
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.ProjectInfo
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.data.SavedTeam
import de.luca.dungeon_master_manager.data.SavedTeams
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.data.quotedNames
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireTitleBar
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import java.awt.Window
import java.io.File

internal fun resolveInitialCampaignPath(requestedPath: String?, projects: List<ProjectInfo>): String? {
    if (projects.isEmpty()) return null
    if (requestedPath != null) {
        val normalized = File(requestedPath).absoluteFile.normalize().path
        projects.find { File(it.path).absoluteFile.normalize().path == normalized }?.let { return it.path }
    }
    return projects.first().path
}

internal fun snapshotSheetFiles(candidates: List<Candidate>, viewModel: EntityViewModel): Map<EntityRef, File?> =
    candidates.associate { candidate ->
        candidate.ref to viewModel.entityPdfFile(candidate.entity.pdfFilePath, candidate.projectPath == null)
    }

/** Shared window frame and campaign loading for Fight Manager picker windows. */
@Composable
internal fun FightPickerWindow(
    title: String,
    requestedProjectPath: String?,
    onClose: () -> Unit,
    window: Window?,
    windowState: WindowState?,
    content: @Composable (projects: List<ProjectInfo>, selectedPath: String?, onSelectPath: (String?) -> Unit, modifier: Modifier) -> Unit
) {
    GrimoireTheme {
        var projects by remember { mutableStateOf<List<ProjectInfo>?>(null) }
        var selectedPath by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(Unit) {
            val loaded = ProjectRepository().listProjects()
            projects = loaded
            selectedPath = resolveInitialCampaignPath(requestedProjectPath, loaded)
        }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onClose()
                        true
                    } else {
                        false
                    }
                },
            color = GrimoireColors.Surface
        ) {
            Column(Modifier.fillMaxSize()) {
                if (window != null && windowState != null) {
                    GrimoireTitleBar(
                        window = window,
                        title = title,
                        windowState = windowState,
                        onCloseRequest = onClose
                    )
                }

                val loadedProjects = projects
                if (loadedProjects == null) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = GrimoireColors.GoldPrimary)
                    }
                } else {
                    content(loadedProjects, selectedPath, { selectedPath = it }, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** [onAdd] gets the function that finds the linked sheet of an entity, for [withSheetValues]. */
@Composable
fun ReinforcementsScreen(
    request: FighterRequest,
    onClose: () -> Unit,
    onAdd: (Fight, (EntityRef) -> File?) -> Unit,
    window: Window? = null,
    windowState: WindowState? = null
) {
    FightPickerWindow(
        title = strings.fight.reinforcementsTitle,
        requestedProjectPath = request.projectPath,
        onClose = onClose,
        window = window,
        windowState = windowState
    ) { projects, selectedPath, onSelectPath, modifier ->
        ReinforcementsContent(
            request = request,
            projects = projects,
            selectedPath = selectedPath,
            onSelectPath = onSelectPath,
            onClose = onClose,
            onAdd = onAdd,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReinforcementsContent(
    request: FighterRequest,
    projects: List<ProjectInfo>,
    selectedPath: String?,
    onSelectPath: (String?) -> Unit,
    onClose: () -> Unit,
    onAdd: (Fight, (EntityRef) -> File?) -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = rememberEntityViewModel(selectedPath)
    val projectEntities by viewModel.projectEntities.collectAsState()
    val globalEntities by viewModel.globalEntities.collectAsState()
    val candidates = remember(projectEntities, globalEntities, selectedPath) {
        fighterCandidates(projectEntities, globalEntities, selectedPath)
    }

    val savedTeams = remember(selectedPath) { selectedPath?.let(SavedTeams::of) }
    LaunchedEffect(savedTeams) {
        savedTeams?.load()
    }

    val counts = remember { mutableStateMapOf<EntityRef, Int>() }
    var selectedGroup by remember { mutableStateOf<Team?>(null) }
    var extraGroup by remember { mutableStateOf<Team?>(null) }
    var query by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<String?>(null) }
    var showTeams by remember { mutableStateOf(false) }

    val availableGroups = remember(request.groups, extraGroup) {
        buildList {
            addAll(request.groups)
            extraGroup?.let { extra -> if (none { it == extra }) add(extra) }
        }
    }

    LaunchedEffect(request.groups) {
        val current = selectedGroup
        if (current != null && current != extraGroup && current !in request.groups) {
            selectedGroup = null
        }
    }

    fun selectCampaign(newPath: String) {
        if (newPath == selectedPath) return
        val toRemove = counts.keys.filter { it.projectPath != null && it.projectPath != newPath }
        toRemove.forEach { counts.remove(it) }
        onSelectPath(newPath)
    }

    fun setCount(candidate: Candidate, newCount: Int) {
        if (newCount <= 0) {
            counts.remove(candidate.ref)
        } else {
            counts[candidate.ref] = newCount.coerceIn(1, candidate.maxCount)
        }
    }

    fun addOne(candidate: Candidate) {
        val current = counts[candidate.ref] ?: 0
        setCount(candidate, current + 1)
    }

    fun addSavedTeam(team: SavedTeam) {
        val wasEmpty = counts.values.sum() == 0
        val (found, missing) = matchMembers(team.members, candidates)
        if (missing.isNotEmpty()) {
            NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
        }
        if (found.isEmpty()) return
        for ((candidate, count) in found) {
            val current = counts[candidate.ref] ?: 0
            counts[candidate.ref] = (current + count).coerceIn(1, candidate.maxCount)
        }
        if (wasEmpty && selectedGroup == null) {
            val teamGroup = request.groups.find { it.name == team.name } ?: Team(team.name, team.color)
            if (teamGroup !in request.groups) extraGroup = teamGroup
            selectedGroup = teamGroup
        }
    }

    val shown = remember(candidates, query, selectedType) {
        val trimmed = query.trim()
        candidates.filter { candidate ->
            (selectedType == null || candidate.entity.type == selectedType) &&
                candidate.entity.name.contains(trimmed, ignoreCase = true)
        }
    }

    val shownTeams = remember(savedTeams?.all, query) {
        val trimmed = query.trim()
        savedTeams?.all?.filter { trimmed.isEmpty() || it.name.contains(trimmed, ignoreCase = true) }
    }

    val totalCount = counts.values.sum()

    fun submit() {
        val chosen = candidates.mapNotNull { candidate ->
            counts[candidate.ref]?.takeIf { it > 0 }?.let { candidate to it }
        }
        if (chosen.isEmpty()) return
        val dead = chosen.map { it.first.entity }.filter { it.isDead == 1L }
        if (dead.isNotEmpty()) {
            NotificationCenter.warning(strings.fight.startedDead(quotedNames(dead.map { it.name })))
        }
        val sheetByRef = snapshotSheetFiles(chosen.map { it.first }, viewModel)
        onAdd(reinforcements(chosen, selectedPath, selectedGroup)) { ref -> sheetByRef[ref] }
    }

    Column(modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val selectedProject = projects.find { it.path == selectedPath }
                CompactDropdown(
                    label = strings.fight.campaign,
                    selectedText = selectedProject?.config?.name ?: strings.entities.none,
                    options = projects,
                    optionText = { it.config.name },
                    onSelect = { selectCampaign(it.path) },
                    enabled = projects.isNotEmpty()
                )
                val groupOptions = remember(availableGroups) { listOf<Team?>(null) + availableGroups }
                CompactDropdown(
                    label = strings.fight.group,
                    selectedText = selectedGroup?.name ?: strings.fight.automaticGroup,
                    selectedColor = selectedGroup?.color?.let { parseTeamColor(it) },
                    options = groupOptions,
                    optionText = { it?.name ?: strings.fight.automaticGroup },
                    optionColor = { team -> team?.color?.let { parseTeamColor(it) } },
                    onSelect = { selectedGroup = it }
                )
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(strings.fight.search, color = GrimoireColors.ParchmentMuted) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { event ->
                        if (!showTeams && event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
                            shown.firstOrNull()?.let(::addOne)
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
                TypeFilterChip(strings.finder.all, !showTeams && selectedType == null) {
                    showTeams = false
                    selectedType = null
                }
                FIGHTER_TYPES.forEach { type ->
                    TypeFilterChip(strings.entities.typeName(type), !showTeams && selectedType == type) {
                        showTeams = false
                        selectedType = type
                    }
                }
                TypeFilterChip(strings.fight.teamsTab, showTeams) {
                    showTeams = true
                }
            }
        }

        GrimoireDivider()

        if (showTeams) {
            when {
                selectedPath == null || shownTeams == null -> Spacer(Modifier.weight(1f))
                shownTeams.isEmpty() -> {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (savedTeams?.all.isNullOrEmpty()) strings.fight.noSavedTeams else strings.fight.noMatches,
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
                        items(shownTeams, key = { "team/${it.name}" }) { team ->
                            ReinforcementSavedTeamRow(team = team, onAdd = { addSavedTeam(team) })
                        }
                    }
                }
            }
        } else if (shown.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (candidates.isEmpty()) strings.fight.noEntities else strings.fight.noMatches,
                    color = GrimoireColors.ParchmentMuted,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                shown.groupBy { it.entity.type }.forEach { (type, ofType) ->
                    item(key = "header/$type") { SectionTitle(strings.entities.typeName(type)) }
                    items(ofType, key = { "${it.projectPath}/${it.entity.id}" }) { candidate ->
                        val count = counts[candidate.ref] ?: 0
                        ReinforcementRow(
                            candidate = candidate,
                            count = count,
                            onAdd = { addOne(candidate) },
                            onCountChange = { setCount(candidate, it) }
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
            Text(strings.fight.selected(totalCount), color = GrimoireColors.ParchmentMuted)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClose) {
                    Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                }
                Button(
                    onClick = ::submit,
                    enabled = totalCount > 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.GoldPrimary,
                        contentColor = GrimoireColors.Background,
                        disabledContainerColor = GrimoireColors.SurfaceHover,
                        disabledContentColor = GrimoireColors.ParchmentDim
                    ),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(strings.fight.addFighters, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun <T> CompactDropdown(
    label: String,
    selectedText: String,
    options: List<T>,
    optionText: (T) -> String,
    onSelect: (T) -> Unit,
    selectedColor: Color? = null,
    optionColor: (T) -> Color? = { null },
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = GrimoireColors.ParchmentMuted,
            maxLines = 1
        )
        Box {
            Row(
                modifier = Modifier
                    .widthIn(min = 140.dp, max = 200.dp)
                    .clip(shape)
                    .background(GrimoireColors.SurfaceCard, shape)
                    .border(BorderStroke(1.dp, if (expanded) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze), shape)
                    .clickable(enabled = enabled) { expanded = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (selectedColor != null) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(selectedColor, RoundedCornerShape(2.dp))
                            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(2.dp))
                    )
                }
                Text(
                    text = selectedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) GrimoireColors.ParchmentLight else GrimoireColors.ParchmentDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = strings.common.openDropdown,
                    tint = if (enabled) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(GrimoireColors.SurfaceCard)
            ) {
                options.forEach { option ->
                    val swatch = optionColor(option)
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (swatch != null) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .background(swatch, RoundedCornerShape(2.dp))
                                            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(2.dp))
                                    )
                                }
                                Text(
                                    text = optionText(option),
                                    color = GrimoireColors.ParchmentLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReinforcementRow(
    candidate: Candidate,
    count: Int,
    onAdd: () -> Unit,
    onCountChange: (Int) -> Unit
) {
    val entity = candidate.entity
    GrimoireCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        borderColor = if (count > 0) GrimoireColors.GoldPrimary else null,
        onClick = onAdd
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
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
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CountButton(Icons.Default.Remove, strings.fight.fewer, enabled = count > 0) { onCountChange(count - 1) }
                Text(
                    text = if (count > 0) "$count" else "",
                    color = GrimoireColors.GoldPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(24.dp)
                )
                CountButton(Icons.Default.Add, strings.fight.more, enabled = count < candidate.maxCount) { onCountChange(count + 1) }
            }
        }
    }
}

@Composable
private fun ReinforcementSavedTeamRow(
    team: SavedTeam,
    onAdd: () -> Unit
) {
    GrimoireCard(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            ToolbarButton(strings.fight.addSavedTeam, onClick = onAdd)
        }
    }
}
