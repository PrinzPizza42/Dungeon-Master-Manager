package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeonmastermanager.database.Entity
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.DefaultMarkerIcons
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.FinishedFight
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.Strings
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.EntityImageLoader
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import de.luca.dungeon_master_manager.ui.pdf.ToolbarButton
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

val MAP_MARKER_SIDEBAR_WIDTH = 350.dp

enum class MarkerFilterCategory(private val text: (Strings) -> String) {
    ALL({ it.map.filterAll }),
    ENTITIES({ it.entities.entities }),
    PINS({ it.map.pins }),
    FIGHTS({ it.map.fights });

    val label: String get() = text(strings)
}

enum class MarkerSortOrder(private val text: (Strings) -> String) {
    VISIBLE_FIRST({ it.map.sortVisibleFirst }),
    NAME_ASC({ it.map.sortNameAscending }),
    NAME_DESC({ it.map.sortNameDescending });

    val label: String get() = text(strings)
}

// Identify groups of markers. Entities are grouped by their type.
private const val PINS_GROUP = "Pins"
private const val FIGHTS_GROUP = "Fights"
private const val UNKNOWN_ENTITIES_GROUP = "Entity"

private fun groupTitle(group: String): String = when (group) {
    PINS_GROUP -> strings.map.pins
    FIGHTS_GROUP -> strings.map.fights
    UNKNOWN_ENTITIES_GROUP -> strings.entities.entity
    else -> strings.entities.typeName(group)
}

data class SidebarMarkerItem(
    val marker: MapMarker,
    val title: String,
    val subtitle: String?,
    val entityTypeName: String?,
    val color: Color,
    val iconBitmap: ImageBitmap?,
    val tokenBitmap: ImageBitmap?,
    val linkedEntity: Entity?,
    val isEntityLinked: Boolean,
    val isHidden: Boolean,
    val fight: PreparedEncounter? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapMarkerSidebar(
    markers: List<MapMarker>,
    projectEntities: List<Entity>,
    globalEntities: List<Entity>,
    projectPath: String,
    highlightedMarkerId: String?,
    onSelectMarker: (MapMarker) -> Unit,
    onEditMarker: (MapMarker) -> Unit,
    onOpenEntityPopout: ((String) -> Unit)?,
    onUpdateMarker: (MapMarker) -> Unit,
    onUpdateMarkers: (List<MapMarker>) -> Unit,
    onClose: () -> Unit,
    encounters: List<PreparedEncounter> = emptyList(),
    finishedFights: Map<String, FinishedFight> = emptyMap(),
    onPlaceFight: (PreparedEncounter) -> Unit = {},
    onOpenFight: (FightRequest) -> Unit = {},
    onSearchFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    DisposableEffect(Unit) {
        onDispose { onSearchFocusChanged(false) }
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(MarkerFilterCategory.ALL) }
    var sortOrder by remember { mutableStateOf(MarkerSortOrder.VISIBLE_FIRST) }
    var isSortMenuOpen by remember { mutableStateOf(false) }

    // O(1) entity lookup map
    val entityById = remember(projectEntities, globalEntities) {
        val map = HashMap<String, Entity>()
        for (e in globalEntities) map[e.id] = e
        for (e in projectEntities) map[e.id] = e
        map
    }
    val encountersById = remember(encounters) { encounters.associateBy { it.id } }

    var iconsLoadedTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(markers, entityById, finishedFights, projectPath) {
        var neededReload = false
        for (marker in markers) {
            val iconName = DefaultMarkerIcons.shownFor(marker, isFinished = marker.fightId in finishedFights)
            if (iconName != null && MarkerIconCache.getIconSync(iconName) == null) {
                MarkerIconCache.getIcon(iconName)
                neededReload = true
            }
            if (marker.isEntityLinked && marker.entityId != null && marker.iconFileName.isNullOrBlank()) {
                val ent = entityById[marker.entityId]
                if (ent != null) {
                    val imgFile = EntityImageLoader.resolveEntityImageFile(ent, projectPath)
                    if (imgFile != null && EntityImageLoader.getImageSync(imgFile, maxDimension = 128) == null) {
                        launch(Dispatchers.IO) {
                            EntityImageLoader.loadImage(imgFile, maxDimension = 128)
                            iconsLoadedTrigger++
                        }
                    }
                }
            }
        }
        if (neededReload) {
            iconsLoadedTrigger++
        }
    }

    // Build items with icons and colors
    val allItems = remember(markers, entityById, encountersById, finishedFights, iconsLoadedTrigger, projectPath, I18n.language) {
        markers.map { marker ->
            var markerColor = Color.Red
            var linkedEnt: Entity? = null
            var entityName: String? = null
            val fight = marker.fightId?.let { encountersById[it] }
            val finished = marker.fightId?.let { finishedFights[it] }

            if (marker.isEntityLinked && marker.entityId != null) {
                val ent = entityById[marker.entityId]
                if (ent != null) {
                    linkedEnt = ent
                    entityName = ent.name
                    if (ent.color != null) {
                        try {
                            markerColor = Color(ent.color.toULong())
                        } catch (_: Exception) {}
                    }
                }
            } else if (marker.colorULong != null) {
                try {
                    markerColor = Color(marker.colorULong.toULong())
                } catch (_: Exception) {}
            }

            val iconBmp = DefaultMarkerIcons.shownFor(marker, isFinished = marker.fightId in finishedFights)?.let { MarkerIconCache.getIconSync(it) }
            val tokenBmp = if (marker.iconFileName.isNullOrBlank() && linkedEnt != null) {
                val imgFile = EntityImageLoader.resolveEntityImageFile(linkedEnt, projectPath)
                EntityImageLoader.getImageSync(imgFile, maxDimension = 128)
            } else null

            val title = when {
                marker.fightId != null -> fight?.name ?: finished?.name ?: marker.title.takeUnless { it.isNullOrBlank() } ?: strings.map.customPin
                marker.isEntityLinked -> entityName ?: strings.entities.unknownEntity
                else -> marker.title.takeUnless { it.isNullOrBlank() } ?: strings.map.customPin
            }

            val subtitle = when {
                marker.fightId != null -> when {
                    finished != null -> strings.fight.foughtOn(finished.date)
                    fight != null -> fight.memberText.takeUnless { it.isBlank() }
                    else -> strings.fight.encounterGone
                }
                marker.isEntityLinked -> linkedEnt?.let { strings.entities.typeName(it.type) }
                else -> marker.notes?.takeUnless { it.isBlank() }
            }

            SidebarMarkerItem(
                marker = marker,
                title = title,
                subtitle = subtitle,
                entityTypeName = linkedEnt?.let { strings.entities.typeName(it.type) },
                color = markerColor,
                iconBitmap = iconBmp,
                tokenBitmap = tokenBmp,
                linkedEntity = linkedEnt,
                isEntityLinked = marker.isEntityLinked,
                isHidden = marker.isHidden,
                fight = fight
            )
        }
    }

    // Filter items based on category chip and search query
    val filteredItems = remember(allItems, searchQuery, selectedCategory) {
        val query = searchQuery.trim().lowercase()
        allItems.filter { item ->
            val matchesCategory = when (selectedCategory) {
                MarkerFilterCategory.ALL -> true
                MarkerFilterCategory.ENTITIES -> item.isEntityLinked
                MarkerFilterCategory.PINS -> !item.isEntityLinked && item.marker.fightId == null
                MarkerFilterCategory.FIGHTS -> item.marker.fightId != null
            }
            if (!matchesCategory) return@filter false

            if (query.isEmpty()) return@filter true

            item.title.lowercase().contains(query) ||
                (item.subtitle?.lowercase()?.contains(query) == true) ||
                (item.marker.notes?.lowercase()?.contains(query) == true) ||
                (item.entityTypeName?.lowercase()?.contains(query) == true)
        }
    }

    // Group items into categories with sorting
    val groupedByCategory = remember(filteredItems, sortOrder) {
        val groups = LinkedHashMap<String, MutableList<SidebarMarkerItem>>()
        for (item in filteredItems) {
            val categoryName = when {
                item.marker.fightId != null -> FIGHTS_GROUP
                item.isEntityLinked -> item.linkedEntity?.type?.takeUnless { it.isBlank() } ?: UNKNOWN_ENTITIES_GROUP
                else -> PINS_GROUP
            }
            groups.getOrPut(categoryName) { mutableListOf() }.add(item)
        }

        groups.mapValues { (_, list) ->
            when (sortOrder) {
                MarkerSortOrder.VISIBLE_FIRST -> list.sortedWith(
                    compareBy<SidebarMarkerItem> { it.marker.isHidden }.thenBy { it.title.lowercase() }
                )
                MarkerSortOrder.NAME_ASC -> list.sortedBy { it.title.lowercase() }
                MarkerSortOrder.NAME_DESC -> list.sortedByDescending { it.title.lowercase() }
            }
        }
    }

    val showNotOnMapSection = selectedCategory == MarkerFilterCategory.ALL || selectedCategory == MarkerFilterCategory.FIGHTS
    val placedFightIds = remember(markers) { markers.mapNotNull { it.fightId }.toSet() }
    val unplacedEncounters = remember(encounters, placedFightIds, finishedFights, searchQuery) {
        val query = searchQuery.trim().lowercase()
        encounters.filter { encounter ->
            encounter.id !in placedFightIds && encounter.id !in finishedFights && (
                query.isEmpty() ||
                    encounter.name.lowercase().contains(query) ||
                    encounter.memberText.lowercase().contains(query)
            )
        }
    }

    // Accordion expansion state per category
    var expandedCategories by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hasInitializedCategories by remember { mutableStateOf(false) }

    LaunchedEffect(groupedByCategory.keys) {
        if (!hasInitializedCategories && groupedByCategory.isNotEmpty()) {
            expandedCategories = groupedByCategory.keys.toSet()
            hasInitializedCategories = true
        } else if (searchQuery.isNotBlank()) {
            // Keep matching categories open while searching
            expandedCategories = expandedCategories + groupedByCategory.keys
        }
    }

    val allMarkersCount = markers.size
    val visibleMarkersCount = markers.count { !it.isHidden }
    val allMarkersHidden = markers.isNotEmpty() && visibleMarkersCount == 0

    Surface(
        modifier = modifier
            .width(MAP_MARKER_SIDEBAR_WIDTH)
            .fillMaxHeight(),
        color = GrimoireColors.SurfaceCard,
        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        shadowElevation = 16.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = null,
                    tint = GrimoireColors.GoldPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.map.mapMarkers,
                    color = GrimoireColors.GoldPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = GrimoireColors.BronzeContainer,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "$visibleMarkersCount/$allMarkersCount",
                        color = GrimoireColors.GoldBright,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))

                // Master Toggle All Eye
                if (markers.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val newHiddenState = !allMarkersHidden
                            val updated = markers.map { it.copy(isHidden = newHiddenState) }
                            onUpdateMarkers(updated)
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (allMarkersHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (allMarkersHidden) strings.map.showAllMarkers else strings.map.hideAllMarkers,
                            tint = if (allMarkersHidden) GrimoireColors.ParchmentDim else GrimoireColors.GoldPrimary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = strings.map.closeSidebar,
                        tint = GrimoireColors.ParchmentMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            GrimoireDivider(thickness = 1.dp)

            // Search & Filter Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                var isSearchFocused by remember { mutableStateOf(false) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                        .border(
                            BorderStroke(
                                1.dp,
                                if (isSearchFocused) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze
                            ),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = strings.common.search,
                            tint = if (isSearchFocused) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = strings.map.searchMarkers,
                                    color = GrimoireColors.ParchmentDim,
                                    fontSize = 13.sp
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 13.sp
                                ),
                                cursorBrush = SolidColor(GrimoireColors.GoldPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged {
                                        isSearchFocused = it.isFocused
                                        onSearchFocusChanged(it.isFocused)
                                    }
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = strings.common.clear,
                                    tint = GrimoireColors.ParchmentMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Category Filter Chips + Sort Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MarkerFilterCategory.entries.forEach { cat ->
                            val isSelected = selectedCategory == cat
                            val count = when (cat) {
                                MarkerFilterCategory.ALL -> allItems.size
                                MarkerFilterCategory.ENTITIES -> allItems.count { it.isEntityLinked }
                                MarkerFilterCategory.PINS -> allItems.count { !it.isEntityLinked && it.marker.fightId == null }
                                MarkerFilterCategory.FIGHTS -> allItems.count { it.marker.fightId != null }
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedCategory = cat },
                                label = {
                                    Text(
                                        text = "${cat.label} ($count)",
                                        fontSize = 10.sp
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GrimoireColors.GoldPrimary,
                                    selectedLabelColor = GrimoireColors.Background,
                                    containerColor = GrimoireColors.SurfaceLow,
                                    labelColor = GrimoireColors.ParchmentLight
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze
                                ),
                                modifier = Modifier.height(26.dp)
                            )
                        }
                    }

                    // Sort Dropdown Button
                    Box {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .border(BorderStroke(1.dp, GrimoireColors.BorderBronzeSubtle), RoundedCornerShape(4.dp))
                                .clickable { isSortMenuOpen = true }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            color = GrimoireColors.SurfaceLow
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = strings.map.sortOrder,
                                    tint = GrimoireColors.GoldPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = when (sortOrder) {
                                        MarkerSortOrder.VISIBLE_FIRST -> strings.map.sortVisibleShort
                                        MarkerSortOrder.NAME_ASC -> "A–Z"
                                        MarkerSortOrder.NAME_DESC -> "Z–A"
                                    },
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = isSortMenuOpen,
                            onDismissRequest = { isSortMenuOpen = false },
                            modifier = Modifier.background(GrimoireColors.SurfaceCard)
                        ) {
                            MarkerSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            order.label,
                                            color = if (sortOrder == order) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentLight,
                                            fontSize = 12.sp,
                                            fontWeight = if (sortOrder == order) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        sortOrder = order
                                        isSortMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            GrimoireDivider(thickness = 1.dp)

            // Markers Accordion List
            if (groupedByCategory.isEmpty() && !showNotOnMapSection) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (markers.isEmpty()) strings.map.noMarkers else strings.map.noMatchingMarkers,
                        color = GrimoireColors.ParchmentMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                val appSettings by AppSettingsRepository.settings.collectAsState()
                val listState = rememberLazyListState()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(
                                state = listState,
                                enabled = appSettings.isSmoothScrollingEnabled && !appSettings.isBatterySaverMode
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                    groupedByCategory.forEach { (categoryName, categoryItems) ->
                        val isExpanded = expandedCategories.contains(categoryName)
                        val catVisibleCount = categoryItems.count { !it.marker.isHidden }
                        val catTotalCount = categoryItems.size
                        val allCategoryHidden = catVisibleCount == 0
                        val allCategoryVisible = catVisibleCount == catTotalCount

                        // Category Accordion Header
                        item(key = "header_$categoryName") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(BorderStroke(1.dp, GrimoireColors.BorderBronzeSubtle), RoundedCornerShape(6.dp))
                                    .clickable {
                                        expandedCategories = if (isExpanded) {
                                            expandedCategories - categoryName
                                        } else {
                                            expandedCategories + categoryName
                                        }
                                    },
                                color = GrimoireColors.SurfaceLow,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                        contentDescription = if (isExpanded) strings.common.collapse else strings.common.expand,
                                        tint = GrimoireColors.GoldPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = groupTitle(categoryName),
                                        color = GrimoireColors.GoldPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        color = GrimoireColors.BronzeContainer.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "$catVisibleCount/$catTotalCount",
                                            color = if (allCategoryHidden) GrimoireColors.ParchmentDim else GrimoireColors.GoldBright,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }

                                    Spacer(Modifier.weight(1f))

                                    // Category Eye Toggle (Show/Hide all in category)
                                    IconButton(
                                        onClick = {
                                            val targetHiddenState = !allCategoryHidden
                                            val updated = categoryItems.map { it.marker.copy(isHidden = targetHiddenState) }
                                            onUpdateMarkers(updated)
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (allCategoryHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (allCategoryHidden) strings.map.showAllIn(groupTitle(categoryName)) else strings.map.hideAllIn(groupTitle(categoryName)),
                                            tint = when {
                                                allCategoryHidden -> GrimoireColors.ParchmentDim
                                                allCategoryVisible -> GrimoireColors.GoldPrimary
                                                else -> GrimoireColors.GoldBright.copy(alpha = 0.8f)
                                            },
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Category Items (when expanded)
                        if (isExpanded) {
                            items(categoryItems, key = { it.marker.id }) { item ->
                                val isHighlighted = highlightedMarkerId == item.marker.id
                                val isHidden = item.marker.isHidden

                                val itemBgColor = when {
                                    isHighlighted -> GrimoireColors.GoldContainer.copy(alpha = 0.25f)
                                    isHidden -> GrimoireColors.SurfaceLow.copy(alpha = 0.45f)
                                    else -> GrimoireColors.SurfaceLow
                                }
                                val itemBorderColor = when {
                                    isHighlighted -> GrimoireColors.GoldPrimary
                                    isHidden -> GrimoireColors.BorderBronzeSubtle.copy(alpha = 0.4f)
                                    else -> GrimoireColors.BorderBronzeSubtle
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(itemBgColor, RoundedCornerShape(6.dp))
                                        .border(BorderStroke(1.dp, itemBorderColor), RoundedCornerShape(6.dp))
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { onSelectMarker(item.marker) }
                                        )
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Left Avatar / Icon
                                    val iconAlpha = if (isHidden) 0.4f else 1.0f
                                    Box(
                                        modifier = Modifier.size(32.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (item.tokenBitmap != null) {
                                            Image(
                                                bitmap = item.tokenBitmap,
                                                contentDescription = item.title,
                                                alpha = iconAlpha,
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .border(1.5.dp, item.color.copy(alpha = iconAlpha), CircleShape)
                                            )
                                        } else if (item.iconBitmap != null) {
                                            Image(
                                                bitmap = item.iconBitmap,
                                                contentDescription = item.title,
                                                alpha = iconAlpha,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(item.color.copy(alpha = iconAlpha))
                                                    .border(1.dp, Color.Black.copy(alpha = 0.5f * iconAlpha), CircleShape)
                                            )
                                        }
                                    }

                                    Spacer(Modifier.width(8.dp))

                                    // Middle Info Block
                                    Column(
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = item.title,
                                                color = when {
                                                    isHighlighted -> GrimoireColors.GoldBright
                                                    isHidden -> GrimoireColors.ParchmentDim
                                                    else -> GrimoireColors.ParchmentLight
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )

                                            if (isHidden) {
                                                Surface(
                                                    color = GrimoireColors.SurfaceCard,
                                                    shape = RoundedCornerShape(3.dp),
                                                    border = BorderStroke(0.5.dp, GrimoireColors.BorderBronzeSubtle)
                                                ) {
                                                    Text(
                                                        text = strings.map.hidden,
                                                        color = GrimoireColors.ParchmentDim,
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (item.entityTypeName != null) {
                                                Surface(
                                                    color = item.color.copy(alpha = if (isHidden) 0.1f else 0.2f),
                                                    shape = RoundedCornerShape(3.dp),
                                                    border = BorderStroke(0.5.dp, item.color.copy(alpha = if (isHidden) 0.3f else 0.6f))
                                                ) {
                                                    Text(
                                                        text = item.entityTypeName,
                                                        color = item.color.copy(alpha = if (isHidden) 0.5f else 1f),
                                                        fontSize = 8.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                                    )
                                                }
                                            } else if (!item.subtitle.isNullOrBlank()) {
                                                Text(
                                                    text = item.subtitle,
                                                    color = GrimoireColors.ParchmentDim,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            // Coords hint
                                            Text(
                                                text = "${(item.marker.x * 100).toInt()}% · ${(item.marker.y * 100).toInt()}%",
                                                color = GrimoireColors.ParchmentDim.copy(alpha = 0.7f),
                                                fontSize = 9.sp
                                            )
                                        }
                                    }

                                    // Right Action Icons
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        // Visibility Toggle Eye
                                        IconButton(
                                            onClick = {
                                                onUpdateMarker(item.marker.copy(isHidden = !item.marker.isHidden))
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = if (isHidden) strings.map.showOnMap else strings.map.hideOnMap,
                                                tint = if (isHidden) GrimoireColors.ParchmentDim else GrimoireColors.GoldPrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }

                                        if (item.marker.fightId != null) {
                                            if (item.fight != null || item.marker.fightId in finishedFights) {
                                                IconButton(
                                                    onClick = { onOpenFight(FightRequest(item.marker.fightId)) },
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.OpenInFull,
                                                        contentDescription = strings.fight.open,
                                                        tint = GrimoireColors.GoldPrimary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                        } else if (item.isEntityLinked && item.linkedEntity != null && onOpenEntityPopout != null) {
                                            IconButton(
                                                onClick = { onOpenEntityPopout(item.linkedEntity.name) },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.OpenInFull,
                                                    contentDescription = strings.map.openPopout,
                                                    tint = GrimoireColors.GoldPrimary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { onEditMarker(item.marker) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = strings.map.editMarker,
                                                tint = GrimoireColors.ParchmentMuted,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showNotOnMapSection) {
                        item(key = "header_not_on_this_map") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (groupedByCategory.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    GrimoireDivider(thickness = 1.dp)
                                    Spacer(Modifier.height(6.dp))
                                }
                                Text(
                                    text = strings.map.notOnThisMap,
                                    color = GrimoireColors.GoldPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }

                        items(unplacedEncounters, key = { "unplaced_${it.id}" }) { encounter ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                    .border(BorderStroke(1.dp, GrimoireColors.BorderBronzeSubtle), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = encounter.name,
                                        color = GrimoireColors.ParchmentLight,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (encounter.memberText.isNotBlank()) {
                                        Text(
                                            text = encounter.memberText,
                                            color = GrimoireColors.ParchmentDim,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                ToolbarButton(strings.map.place) { onPlaceFight(encounter) }
                            }
                        }

                        item(key = "plan_fight_button") {
                            Box(modifier = Modifier.padding(top = 2.dp)) {
                                ToolbarButton(strings.map.planFight) { onOpenFight(FightRequest()) }
                            }
                        }
                    }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                    )
                }
            }
        }
    }
}
