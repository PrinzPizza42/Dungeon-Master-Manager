package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.ItemPopoutRequest
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireTitleBar
import de.luca.dungeon_master_manager.ui.components.rememberItemViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import java.awt.Window

@Composable
fun ItemPopoutScreen(
    request: ItemPopoutRequest,
    onClose: () -> Unit,
    window: Window? = null,
    windowState: androidx.compose.ui.window.WindowState? = null,
    title: String = request.itemName,
) {
    GrimoireTheme {
        val itemVm = rememberItemViewModel(request.projectPath.ifBlank { null })
        val projectItems by itemVm.projectItems.collectAsState()
        val globalItems by itemVm.globalItems.collectAsState()
        val isLoaded by itemVm.isLoaded.collectAsState()

        var showEditDialog by remember { mutableStateOf(false) }
        var showExportDialog by remember { mutableStateOf(false) }
        var showDeleteConfirm by remember { mutableStateOf(false) }

        val entry = remember(projectItems, globalItems, request) {
            val match = if (request.isGlobal) {
                globalItems.find { it.id == request.itemId }
            } else {
                projectItems.find { it.id == request.itemId }
            }
            match?.let { ItemEntry(it, request.isGlobal) }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(GrimoireColors.Background),
        ) {
            if (window != null && windowState != null) {
                GrimoireTitleBar(
                    window = window,
                    title = title,
                    windowState = windowState,
                    onCloseRequest = onClose,
                )
            }

            if (entry == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (!isLoaded) {
                        CircularProgressIndicator(color = GrimoireColors.GoldPrimary)
                    } else {
                        Text(strings.items.noItems, color = GrimoireColors.ParchmentMuted)
                    }
                }
            } else {
                val popoutScrollState = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(popoutScrollState, enabled = smoothScroll)
                            .verticalScroll(popoutScrollState)
                            .padding(top = 18.dp, bottom = 18.dp, start = 18.dp, end = 24.dp),
                    ) {
                        ItemDetailCard(
                            entry = entry,
                            canCopyScope = request.projectPath.isNotBlank(),
                            onEdit = { showEditDialog = true },
                            onToggleFavorite = { itemVm.toggleFavorite(entry.isGlobal, entry.item.id, !entry.item.isFavorite) },
                            onDuplicate = { itemVm.duplicateItem(entry.isGlobal, entry.item) },
                            onCopyScope = { itemVm.copyItem(entry.item, toGlobal = !entry.isGlobal) },
                            onExport = { showExportDialog = true },
                            onPopout = null,
                            onDelete = { showDeleteConfirm = true },
                            projectPath = request.projectPath.ifBlank { null },
                        )
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(popoutScrollState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                    )
                    }

                if (showEditDialog) {
                    ItemEditorDialog(
                        initialItem = entry.item,
                        initialIsGlobal = entry.isGlobal,
                        allowScopeChange = false,
                        onSave = { updated, _ ->
                            itemVm.updateItem(entry.isGlobal, updated)
                            showEditDialog = false
                        },
                        onDismiss = { showEditDialog = false },
                    )
                }

                if (showExportDialog) {
                    var includeDmNotes by remember { mutableStateOf(false) }
                    val dmgStrings = strings.damage
                    var includeSource by remember { mutableStateOf(false) }
                    val its = strings.items
                    val isGerman = strings.locale.language == "de"
                    val card = remember(entry, includeDmNotes, includeSource, I18n.language) {
                        entry.item.toExportableCard(
                            useGerman = isGerman,
                            includeDmNotes = includeDmNotes,
                            includeSource = includeSource,
                            dieLetter = dmgStrings.dieLetter,
                            damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
                            scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
                            categoryLabel = { cat -> its.categoryName(cat) },
                            rarityLabel = { r -> its.rarityName(r) },
                            currencyLabel = { c -> its.currencyName(c) },
                        )
                    }
                    CompendiumExportDialog(
                        cards = listOf(card),
                        suggestedFileBaseName = entry.item.name,
                        jsonProvider = { exportItemsToJson(listOf(entry.item), includeDmNotes = includeDmNotes) },
                        onDismiss = { showExportDialog = false },
                        includeSource = includeSource,
                        onIncludeSourceChange = { includeSource = it },
                        extraHeaderContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { includeDmNotes = !includeDmNotes }
                                    .padding(vertical = 2.dp),
                            ) {
                                Checkbox(
                                    checked = includeDmNotes,
                                    onCheckedChange = { includeDmNotes = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = GrimoireColors.CrimsonError,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = Color.White,
                                    ),
                                )
                                Text(
                                    text = its.includeDmNotes,
                                    color = if (includeDmNotes) GrimoireColors.OnErrorContainer else GrimoireColors.ParchmentMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        },
                    )
                }

                if (showDeleteConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteConfirm = false },
                        containerColor = GrimoireColors.SurfaceCard,
                        title = { Text(strings.items.deleteTitle, color = GrimoireColors.GoldBright) },
                        text = { Text(strings.items.deleteQuestion(entry.item.name), color = GrimoireColors.ParchmentLight) },
                        confirmButton = {
                            Button(
                                onClick = {
                                    itemVm.deleteItem(entry.isGlobal, entry.item.id)
                                    showDeleteConfirm = false
                                    onClose()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GrimoireColors.CrimsonError,
                                    contentColor = Color.White,
                                ),
                            ) {
                                Text(strings.common.delete, color = Color.White)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDeleteConfirm = false }) {
                                Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                            }
                        },
                    )
                }
                } // end overlay Box below titlebar
            }
        }
    }
}
