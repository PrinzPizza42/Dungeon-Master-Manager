package de.luca.dungeon_master_manager.ui

import de.luca.dungeon_master_manager.ui.fight.FIGHTER_TYPES
import de.luca.dungeon_master_manager.ui.fight.TypeFilterChip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.colorElement
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.EntityPopoutRequest
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.rememberEntityImage
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import de.luca.dungeon_master_manager.ui.theme.GrimoireCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import de.luca.dungeon_master_manager.viewmodel.CombatValues
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import kotlinx.coroutines.launch
import java.io.File

enum class EntityViewMode {
    LIST, GRID
}

private val ENTITY_FILTER_TYPES = listOf("NPC", "PC", "Place", "Item", "Monster")

internal fun filterEntities(
    entities: List<Entity>,
    query: String,
    selectedType: String?,
): List<Entity> {
    val trimmed = query.trim()
    return entities.filter { entity ->
        val matchesType = selectedType == null || entity.type == selectedType
        if (!matchesType) return@filter false
        if (trimmed.isEmpty()) return@filter true
        entity.name.contains(trimmed, ignoreCase = true) ||
            (entity.notesFilePath?.contains(trimmed, ignoreCase = true) == true)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EntityManagerDialog(
    viewModel: EntityViewModel,
    onDismiss: () -> Unit,
    isGlobalOnly: Boolean = false,
    projectPath: String? = null,
    onOpenEntityPopout: ((EntityPopoutRequest) -> Unit)? = null
) {
    val projectEntities by viewModel.projectEntities.collectAsState()
    val globalEntities by viewModel.globalEntities.collectAsState()
    val appSettings by AppSettingsRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    val viewMode = remember(appSettings.entityViewMode) {
        if (appSettings.entityViewMode == AppSettingsRepository.ENTITY_VIEW_MODE_LIST) {
            EntityViewMode.LIST
        } else {
            EntityViewMode.GRID
        }
    }

    var selectedTab by remember { mutableStateOf(if (isGlobalOnly) 1 else 0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var entityToEdit by remember { mutableStateOf<Entity?>(null) }
    var entityToDelete by remember { mutableStateOf<Entity?>(null) }

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 10f,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.85f).fillMaxHeight(0.85f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        strings.entities.dialogTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = LocalCampaignAccent.current.primary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    AppSettingsRepository.setEntityViewMode(AppSettingsRepository.ENTITY_VIEW_MODE_LIST)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.List,
                                contentDescription = strings.entities.listView,
                                tint = if (viewMode == EntityViewMode.LIST) LocalCampaignAccent.current.primary else GrimoireColors.ParchmentMuted
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    AppSettingsRepository.setEntityViewMode(AppSettingsRepository.ENTITY_VIEW_MODE_GRID)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.GridView,
                                contentDescription = strings.entities.galleryView,
                                tint = if (viewMode == EntityViewMode.GRID) LocalCampaignAccent.current.primary else GrimoireColors.ParchmentMuted
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = strings.common.close,
                                tint = GrimoireColors.ParchmentMuted
                            )
                        }
                    }
                }

                if (!isGlobalOnly) {
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = GrimoireColors.SurfaceLow,
                        contentColor = LocalCampaignAccent.current.primary,
                        indicator = {
                            TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(selectedTab),
                                color = LocalCampaignAccent.current.primary
                            )
                        }
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = {
                                Text(
                                    strings.entities.projectEntities,
                                    color = if (selectedTab == 0) LocalCampaignAccent.current.primary else GrimoireColors.ParchmentMuted,
                                    fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = {
                                Text(
                                    strings.entities.globalEntities,
                                    color = if (selectedTab == 1) LocalCampaignAccent.current.primary else GrimoireColors.ParchmentMuted,
                                    fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }
                }

                GrimoireDivider()

                // Search & Type Filter Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GrimoireColors.SurfaceLow)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(strings.entities.searchHint, color = GrimoireColors.ParchmentDim) },
                        singleLine = true,
                        trailingIcon = if (searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = strings.common.clear,
                                        tint = GrimoireColors.ParchmentMuted
                                    )
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LocalCampaignAccent.current.primary,
                            unfocusedBorderColor = GrimoireColors.BorderBronze,
                            focusedTextColor = GrimoireColors.ParchmentLight,
                            unfocusedTextColor = GrimoireColors.ParchmentLight,
                            cursorColor = LocalCampaignAccent.current.primary,
                        )
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TypeFilterChip(
                            label = strings.finder.all,
                            selected = selectedType == null,
                            onClick = { selectedType = null }
                        )
                        val worldEntityTypes = de.luca.dungeon_master_manager.data.LocalWorldSettings.current.activeEntityTypes().map { it.id }
                        worldEntityTypes.forEach { type ->
                            TypeFilterChip(
                                label = strings.entities.typeName(type),
                                selected = selectedType == type,
                                onClick = { selectedType = type }
                            )
                        }
                    }
                }

                GrimoireDivider()

                // Content
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val entitiesToShow = if (selectedTab == 0) projectEntities else globalEntities
                    val isShowingGlobal = selectedTab == 1
                    val filteredEntities = remember(entitiesToShow, searchQuery, selectedType) {
                        filterEntities(entitiesToShow, searchQuery, selectedType)
                    }
                    val grouped = remember(filteredEntities) {
                        filteredEntities.groupBy { it.type }
                    }
                    val smoothScrollEnabled = appSettings.isSmoothScrollingEnabled && !appSettings.isBatterySaverMode
                    val listState = rememberLazyListState()
                    val gridState = rememberLazyGridState()

                    if (entitiesToShow.isEmpty()) {
                        Text(
                            strings.entities.none,
                            modifier = Modifier.align(Alignment.Center),
                            color = GrimoireColors.ParchmentMuted
                        )
                    } else if (filteredEntities.isEmpty()) {
                        Text(
                            strings.entities.noMatchingEntities,
                            modifier = Modifier.align(Alignment.Center),
                            color = GrimoireColors.ParchmentMuted
                        )
                    } else {
                        if (viewMode == EntityViewMode.LIST) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .smoothMouseWheelScroll(listState, enabled = smoothScrollEnabled)
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            ) {
                                grouped.forEach { (type, entities) ->
                                    item(key = "header_$type", contentType = "header") {
                                        Text(
                                            text = strings.entities.typeName(type).uppercase(),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = LocalCampaignAccent.current.primary,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                                        )
                                    }
                                    items(entities, key = { it.id }, contentType = { "entity" }) { entity ->
                                        EntityRow(
                                            entity = entity,
                                            isGlobal = isShowingGlobal,
                                            viewModel = viewModel,
                                            canCopy = !isGlobalOnly,
                                            onDelete = { entityToDelete = entity },
                                            onCopy = { viewModel.copyEntity(entity, !isShowingGlobal) },
                                            onEdit = { entityToEdit = it },
                                            onOpen = if (onOpenEntityPopout != null) {
                                                {
                                                    onOpenEntityPopout(
                                                        EntityPopoutRequest(
                                                            entityName = entity.name,
                                                            projectPath = if (isShowingGlobal) "" else (projectPath ?: "")
                                                        )
                                                    )
                                                }
                                            } else null
                                        )
                                    }
                                }
                            }
                            VerticalScrollbar(
                                adapter = rememberScrollbarAdapter(listState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                            )
                        } else {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = 175.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .smoothMouseWheelScroll(gridState, enabled = smoothScrollEnabled)
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                grouped.forEach { (type, entities) ->
                                    item(key = "header_$type", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                                        Text(
                                            text = strings.entities.typeName(type).uppercase(),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = LocalCampaignAccent.current.primary,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                                        )
                                    }
                                    items(entities, key = { it.id }, contentType = { "entity" }) { entity ->
                                        EntityGridCard(
                                            entity = entity,
                                            isGlobal = isShowingGlobal,
                                            viewModel = viewModel,
                                            canCopy = !isGlobalOnly,
                                            onDelete = { entityToDelete = entity },
                                            onCopy = { viewModel.copyEntity(entity, !isShowingGlobal) },
                                            onEdit = { entityToEdit = it },
                                            onOpen = if (onOpenEntityPopout != null) {
                                                {
                                                    onOpenEntityPopout(
                                                        EntityPopoutRequest(
                                                            entityName = entity.name,
                                                            projectPath = if (isShowingGlobal) "" else (projectPath ?: "")
                                                        )
                                                    )
                                                }
                                            } else null
                                        )
                                    }
                                }
                            }
                            VerticalScrollbar(
                                adapter = rememberScrollbarAdapter(gridState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                            )
                        }
                    }
                }

                GrimoireDivider()

                // Footer
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { 
                            entityToEdit = null
                            showCreateDialog = true 
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalCampaignAccent.current.primary,
                            contentColor = GrimoireColors.Background
                        ),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(strings.entities.createEntity, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showCreateDialog || entityToEdit != null) {
        CreateEntityDialog(
            isGlobal = selectedTab == 1,
            viewModel = viewModel,
            initialEntity = entityToEdit,
            onDismiss = { 
                showCreateDialog = false
                entityToEdit = null 
            },
            onCreate = { name, type, color, notesPath, imagePath, combat ->
                if (entityToEdit != null) {
                    viewModel.updateEntity(selectedTab == 1, entityToEdit!!.id, name, type, color, notesPath, imagePath, combat)
                } else {
                    viewModel.addEntity(selectedTab == 1, name, type, color, notesPath, imagePath, combat)
                }
                showCreateDialog = false
                entityToEdit = null
            }
        )
    }

    if (entityToDelete != null) {
        val targetEntity = entityToDelete!!
        AlertDialog(
            onDismissRequest = { entityToDelete = null },
            title = {
                Text(strings.entities.deleteEntity, color = GrimoireColors.CrimsonError, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    strings.entities.deleteQuestion(targetEntity.name),
                    color = GrimoireColors.ParchmentLight
                )
            },
            containerColor = GrimoireColors.SurfaceCard,
            shape = RoundedCornerShape(8.dp),
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteEntity(selectedTab == 1, targetEntity.id)
                        entityToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.CrimsonError,
                        contentColor = GrimoireColors.ParchmentLight
                    )
                ) {
                    Text(strings.common.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { entityToDelete = null }) {
                    Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                }
            }
        )
    }
}

@Composable
private fun EntityRow(
    entity: Entity,
    isGlobal: Boolean,
    viewModel: EntityViewModel,
    canCopy: Boolean,
    onDelete: (Entity) -> Unit,
    onCopy: (Entity) -> Unit,
    onEdit: (Entity) -> Unit,
    onOpen: (() -> Unit)? = null
) {
    GrimoireCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(6.dp),
        borderHoverColor = LocalCampaignAccent.current.primary
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val colorVal = parseEntityColor(entity.color)
            val imageFile = remember(entity.imageFilePath, isGlobal) {
                viewModel.resolveEntityImageFile(entity.imageFilePath, isGlobal)
            }
            val imageBitmap = rememberEntityImage(imageFile, maxDimension = 128)

            if (imageBitmap != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .border(1.5.dp, colorVal, RoundedCornerShape(4.dp))
                        .background(GrimoireColors.SurfaceLow, shape = RoundedCornerShape(4.dp))
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = entity.name,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp))
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(colorVal, shape = RoundedCornerShape(3.dp))
                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(3.dp))
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entity.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = GrimoireColors.ParchmentLight
                )
                entity.woundText()?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = GrimoireColors.CrimsonError) }
                if (!entity.notesFilePath.isNullOrBlank()) {
                    Text(
                        text = strings.common.notesFile(entity.notesFilePath),
                        style = MaterialTheme.typography.bodySmall,
                        color = GrimoireColors.ParchmentMuted
                    )
                }
            }
            if (onOpen != null) {
                TextButton(onClick = onOpen) {
                    Text(strings.common.open, color = LocalCampaignAccent.current.primary, fontWeight = FontWeight.Bold)
                }
            }
            TextButton(onClick = { onEdit(entity) }) {
                Text(strings.common.edit, color = LocalCampaignAccent.current.primary)
            }
            if (canCopy) {
                TextButton(onClick = { onCopy(entity) }) {
                    Text(if (isGlobal) strings.entities.copyToCampaign else strings.entities.copyToGlobal, color = GrimoireColors.ParchmentLight)
                }
            }
            TextButton(
                onClick = { onDelete(entity) },
                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError)
            ) {
                Text(strings.common.delete)
            }
        }
    }
}

@Composable
private fun EntityGridCard(
    entity: Entity,
    isGlobal: Boolean,
    viewModel: EntityViewModel,
    canCopy: Boolean,
    onDelete: (Entity) -> Unit,
    onCopy: (Entity) -> Unit,
    onEdit: (Entity) -> Unit,
    onOpen: (() -> Unit)? = null
) {
    val colorVal = parseEntityColor(entity.color)
    val imageFile = remember(entity.imageFilePath, isGlobal) {
        viewModel.resolveEntityImageFile(entity.imageFilePath, isGlobal)
    }
    val imageBitmap = rememberEntityImage(imageFile, maxDimension = 256)

    val cardClickAction: () -> Unit = onOpen ?: { onEdit(entity) }

    GrimoireCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = cardClickAction,
        shape = RoundedCornerShape(8.dp),
        borderHoverColor = LocalCampaignAccent.current.primary
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            // Portrait / Monogram Token Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.82f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(GrimoireColors.SurfaceLow)
                    .border(1.5.dp, colorVal, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = entity.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(colorVal.copy(alpha = 0.2f))
                            .border(2.dp, colorVal, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = entity.name.trim().take(1).uppercase().ifBlank { "?" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colorVal
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Name
            Text(
                text = entity.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = GrimoireColors.ParchmentLight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(4.dp))

            // Type Badge & Notes Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(colorVal.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                        .border(0.5.dp, colorVal.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = strings.entities.typeName(entity.type).uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorVal
                    )
                }

                entity.woundText()?.let { Text(it, fontSize = 10.sp, color = GrimoireColors.CrimsonError, fontWeight = FontWeight.Medium, maxLines = 1) }
                if (!entity.notesFilePath.isNullOrBlank()) {
                    Text(
                        text = strings.entities.noteBadge,
                        fontSize = 10.sp,
                        color = GrimoireColors.ParchmentMuted,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            GrimoireDivider(thickness = 0.5.dp, color = GrimoireColors.BorderBronze.copy(alpha = 0.35f))
            Spacer(Modifier.height(4.dp))

            // Action Icons: Edit, Copy, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onEdit(entity) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = strings.common.edit,
                        tint = LocalCampaignAccent.current.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (canCopy) {
                    IconButton(
                        onClick = { onCopy(entity) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = if (isGlobal) strings.entities.copyToCampaign else strings.entities.copyToGlobal,
                            tint = GrimoireColors.ParchmentLight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { onDelete(entity) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = strings.common.delete,
                        tint = GrimoireColors.CrimsonError,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CreateEntityDialog(
    isGlobal: Boolean,
    viewModel: EntityViewModel,
    initialEntity: Entity? = null,
    initialName: String = "",
    onDismiss: () -> Unit,
    onCreate: (name: String, type: String, color: String, notesPath: String, imagePath: String?, combat: CombatValues) -> Unit
) {
    var name by remember { mutableStateOf(initialEntity?.name ?: initialName) }
    var type by remember { mutableStateOf(initialEntity?.type ?: "NPC") }
    var color by remember { mutableStateOf(initialEntity?.color ?: Color.Red.value.toString()) }
    var notesPath by remember { mutableStateOf(initialEntity?.notesFilePath ?: "") }
    var imagePath by remember { mutableStateOf<String?>(initialEntity?.imageFilePath) }
    var maxHp by remember { mutableStateOf(initialEntity?.maxHp?.toString().orEmpty()) }
    var armorClass by remember { mutableStateOf(initialEntity?.armorClass?.toString().orEmpty()) }
    var hp by remember { mutableStateOf(initialEntity?.hp?.toString().orEmpty()) }
    var isDead by remember { mutableStateOf(initialEntity?.isDead == 1L) }
    var showFileSelector by remember { mutableStateOf(false) }
    val showColorPicker = remember { mutableStateOf(false) }

    val imageFile = remember(imagePath, isGlobal) { viewModel.resolveEntityImageFile(imagePath, isGlobal) }
    val imageBitmap = rememberEntityImage(imageFile, maxDimension = 256)

    val worldTypes = de.luca.dungeon_master_manager.data.LocalWorldSettings.current.activeEntityTypes().map { it.id }
    val types = if (worldTypes.isNotEmpty()) worldTypes else ENTITY_FILTER_TYPES

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { 
            Text(
                strings.entities.editorTitle(isNew = initialEntity == null, isGlobal = isGlobal),
                style = MaterialTheme.typography.titleLarge,
                color = LocalCampaignAccent.current.primary
            ) 
        },
        containerColor = GrimoireColors.SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                EntityTextField(name, { name = it }, strings.common.name, Modifier.fillMaxWidth())
                if (type in FIGHTER_TYPES) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EntityTextField(maxHp, { maxHp = it.filter(Char::isDigit).take(4) }, strings.fight.maxHp, Modifier.weight(1f))
                        EntityTextField(armorClass, { armorClass = it.filter(Char::isDigit).take(2) }, strings.fight.armorClass, Modifier.weight(1f))
                    }
                    // The players keep track of their characters themselves
                    if (initialEntity != null && type != "PC") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EntityTextField(hp, { hp = it.filter(Char::isDigit).take(4) }, strings.fight.currentHp, Modifier.width(130.dp))
                            Checkbox(
                                checked = isDead,
                                onCheckedChange = { isDead = it },
                                colors = CheckboxDefaults.colors(checkedColor = GrimoireColors.CrimsonError, uncheckedColor = GrimoireColors.BorderBronze)
                            )
                            Text(strings.fight.dead, color = GrimoireColors.ParchmentLight, modifier = Modifier.clickable { isDead = !isDead })
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(strings.entities.type, style = MaterialTheme.typography.labelMedium, color = GrimoireColors.ParchmentMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    types.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(strings.entities.typeName(t)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = LocalCampaignAccent.current.primary,
                                selectedLabelColor = GrimoireColors.Background,
                                containerColor = GrimoireColors.SurfaceLow,
                                labelColor = GrimoireColors.ParchmentLight
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = type == t,
                                borderColor = if (type == t) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronze
                            )
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(strings.entities.color, style = MaterialTheme.typography.labelMedium, color = GrimoireColors.ParchmentMuted)
                colorElement(
                    Color(color.toULong()),
                    showColorPicker,
                    onClick = { inputColor ->
                        color = inputColor.value.toString()
                    }
                )
                Spacer(Modifier.height(12.dp))
                
                Text(strings.entities.portrait, style = MaterialTheme.typography.labelMedium, color = GrimoireColors.ParchmentMuted)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (imageBitmap != null) {
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = strings.entities.imagePreview,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))
                            )
                        } else {
                            Text(
                                strings.entities.noImage,
                                style = MaterialTheme.typography.bodySmall,
                                color = GrimoireColors.ParchmentDim
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                val file = pickExternalImageFile()
                                if (file != null && file.exists()) {
                                    NotificationCenter.reportingFailure(strings.entities.imageNotImported) {
                                        imagePath = viewModel.importEntityImage(file, isGlobal, name.ifBlank { "entity" })
                                    }
                                }
                            },
                            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalCampaignAccent.current.primary)
                        ) {
                            Text(if (imagePath.isNullOrBlank()) strings.entities.selectImage else strings.entities.changeImage)
                        }

                        if (!imagePath.isNullOrBlank()) {
                            TextButton(
                                onClick = { imagePath = null },
                                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError)
                            ) {
                                Text(strings.entities.removeImage)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(strings.entities.notes, style = MaterialTheme.typography.labelMedium, color = GrimoireColors.ParchmentMuted)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = notesPath,
                        onValueChange = { notesPath = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(strings.entities.noFileSelected, color = GrimoireColors.ParchmentDim) },
                        readOnly = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LocalCampaignAccent.current.primary,
                            unfocusedBorderColor = GrimoireColors.BorderBronze,
                            focusedTextColor = GrimoireColors.ParchmentLight,
                            unfocusedTextColor = GrimoireColors.ParchmentLight,
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { showFileSelector = true },
                        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalCampaignAccent.current.primary)
                    ) {
                        Text(strings.entities.browse)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onCreate(name, type, color, notesPath, imagePath, CombatValues(maxHp.toLongOrNull(), armorClass.toLongOrNull(), hp.toLongOrNull(), isDead))
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = LocalCampaignAccent.current.primary,
                    contentColor = GrimoireColors.Background
                )
            ) { Text(if (initialEntity != null) strings.common.save else strings.common.create) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { 
                Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted) 
            }
        }
    )

    if (showFileSelector) {
        NotesFilePickerDialog(
            isGlobal = isGlobal,
            entityName = name,
            entityType = type,
            viewModel = viewModel,
            onDismiss = { showFileSelector = false },
            onFileSelected = { selectedPath ->
                notesPath = selectedPath
                showFileSelector = false
            }
        )
    }
}

@Composable
private fun EntityTextField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = GrimoireColors.ParchmentMuted, maxLines = 1) },
        singleLine = true,
        modifier = modifier,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = LocalCampaignAccent.current.primary,
            unfocusedBorderColor = GrimoireColors.BorderBronze,
            focusedTextColor = GrimoireColors.ParchmentLight,
            unfocusedTextColor = GrimoireColors.ParchmentLight,
        )
    )
}

@Composable
fun NotesFilePickerDialog(
    isGlobal: Boolean,
    entityName: String,
    entityType: String,
    viewModel: EntityViewModel,
    onDismiss: () -> Unit,
    onFileSelected: (String) -> Unit
) {
    val availableFiles = remember(isGlobal, entityType) { viewModel.getAvailableMdFiles(isGlobal, entityType) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { 
            Text(
                strings.entities.selectNotesFile,
                style = MaterialTheme.typography.titleLarge,
                color = LocalCampaignAccent.current.primary
            ) 
        },
        containerColor = GrimoireColors.SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
                Button(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    onClick = {
                        NotificationCenter.reportingFailure(strings.entities.notesNotCreated) {
                            viewModel.createTemplateFile(isGlobal, entityName.ifBlank { strings.entities.unnamed }, entityType)
                        }?.let(onFileSelected)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LocalCampaignAccent.current.container,
                        contentColor = LocalCampaignAccent.current.bright
                    ),
                    border = BorderStroke(1.dp, LocalCampaignAccent.current.border)
                ) {
                    Text(strings.entities.createTemplateIn("${entityType}s/"))
                }

                OutlinedButton(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    onClick = {
                        val file = pickExternalFile()
                        if (file != null && file.exists()) {
                            NotificationCenter.reportingFailure(strings.entities.fileNotImported(file.name)) {
                                viewModel.importExternalMdFile(file, isGlobal, entityType)
                            }?.let(onFileSelected)
                        }
                    },
                    border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalCampaignAccent.current.primary)
                ) {
                    Text(strings.entities.importMarkdown)
                }
                
                GrimoireDivider(modifier = Modifier.padding(vertical = 6.dp))
                
                if (availableFiles.isEmpty()) {
                    Text(strings.entities.noMarkdownFiles, color = GrimoireColors.ParchmentMuted)
                } else {
                    val typePrefix = "${entityType}s${File.separator}"
                    val typePrefixSlash = "${entityType}s/"
                    LazyColumn {
                        items(availableFiles) { file ->
                            val isRelevant = file.startsWith(typePrefix, ignoreCase = true) || file.startsWith(typePrefixSlash, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onFileSelected(file)
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = file,
                                    color = if (isRelevant) LocalCampaignAccent.current.primary else GrimoireColors.ParchmentLight,
                                    fontWeight = if (isRelevant) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { 
                Text(strings.common.close, color = GrimoireColors.ParchmentMuted) 
            }
        }
    )
}

private fun pickExternalFile(): File? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, strings.entities.selectMarkdownTitle, java.awt.FileDialog.LOAD)
    dialog.setFilenameFilter { _, name -> name.lowercase().endsWith(".md") }
    dialog.isVisible = true
    val dir = dialog.directory
    val file = dialog.file
    return if (dir != null && file != null) File(dir, file) else null
}

private fun pickExternalImageFile(): File? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, strings.entities.selectImageTitle, java.awt.FileDialog.LOAD)
    dialog.setFilenameFilter { _, name ->
        val lower = name.lowercase()
        lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".svg")
    }
    dialog.isVisible = true
    val dir = dialog.directory
    val file = dialog.file
    return if (dir != null && file != null) File(dir, file) else null
}
