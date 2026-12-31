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
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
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
                    var hidePrices by remember { mutableStateOf(true) }
                    var hidePotionEffects by remember { mutableStateOf(true) }
                    var unidentifiedMode by remember { mutableStateOf(false) }
                    var unidentifiedCoverName by remember { mutableStateOf("") }
                    val dmgStrings = strings.damage
                    val cs = strings.compendium
                    var includeSource by remember { mutableStateOf(false) }
                    val its = strings.items
                    val isGerman = strings.locale.language == "de"
                    val coverOverride = if (unidentifiedMode) unidentifiedCoverName else null
                    val card = remember(entry, includeDmNotes, includeSource, hidePrices, hidePotionEffects, unidentifiedMode, unidentifiedCoverName, I18n.language) {
                        entry.item.toExportableCard(
                            useGerman = isGerman,
                            includeDmNotes = includeDmNotes,
                            includeSource = includeSource,
                            unidentifiedMode = unidentifiedMode,
                            hidePrice = hidePrices,
                            hidePotionEffects = hidePotionEffects,
                            unidentifiedNameOverride = coverOverride,
                            dieLetter = dmgStrings.dieLetter,
                            damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
                            scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
                            categoryLabel = { cat -> its.categoryName(cat) },
                            rarityLabel = { r -> its.rarityName(r) },
                            currencyLabel = { c -> its.currencyName(c) },
                        )
                    }
                    val jsonOptions = ItemJsonExportOptions(
                        includeDmNotes = includeDmNotes,
                        hidePrices = hidePrices,
                        hidePotionEffects = hidePotionEffects,
                        unidentifiedMode = unidentifiedMode,
                        unidentifiedNameOverride = coverOverride,
                    )
                    CompendiumExportDialog(
                        cards = listOf(card),
                        suggestedFileBaseName = entry.item.name,
                        jsonProvider = { exportItemsToJson(listOf(entry.item), options = jsonOptions) },
                        jsonCacheKey = jsonOptions,
                        encryptedProvider = { includeThumbs ->
                            val imgFile = CompendiumImageStorage.resolveImageFile(
                                entry.item.imageFilePath,
                                entry.isGlobal,
                                request.projectPath.ifBlank { null },
                            )
                            exportItemsToEncryptedCode(
                                items = listOf(entry.item),
                                options = jsonOptions,
                                imageFileResolver = { imgFile },
                                includeThumbnails = includeThumbs,
                                useGerman = isGerman,
                            )
                        },
                        encryptedCacheKey = jsonOptions,
                        onDismiss = { showExportDialog = false },
                        includeSource = includeSource,
                        onIncludeSourceChange = { includeSource = it },
                        extraHeaderContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { hidePrices = !hidePrices }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                            ) {
                                Checkbox(
                                    checked = hidePrices,
                                    onCheckedChange = { hidePrices = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = cs.hidePrices,
                                    color = if (hidePrices) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { hidePotionEffects = !hidePotionEffects }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                            ) {
                                Checkbox(
                                    checked = hidePotionEffects,
                                    onCheckedChange = { hidePotionEffects = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = cs.hidePotionEffects,
                                    color = if (hidePotionEffects) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { unidentifiedMode = !unidentifiedMode }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                            ) {
                                Checkbox(
                                    checked = unidentifiedMode,
                                    onCheckedChange = { unidentifiedMode = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = cs.unidentifiedMode,
                                    color = if (unidentifiedMode) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                                    fontSize = 12.sp,
                                )
                            }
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
                            if (unidentifiedMode) {
                                OutlinedTextField(
                                    value = unidentifiedCoverName,
                                    onValueChange = { unidentifiedCoverName = it },
                                    label = { Text(cs.unidentifiedCoverName, fontSize = 11.sp) },
                                    placeholder = { Text(cs.unidentifiedCoverNameHint, fontSize = 11.sp) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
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
