package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.SpellPopoutRequest
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.I18n
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireTitleBar
import de.luca.dungeon_master_manager.ui.components.rememberSpellViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import java.awt.Window

@Composable
fun SpellPopoutScreen(
    request: SpellPopoutRequest,
    onClose: () -> Unit,
    window: Window? = null,
    windowState: androidx.compose.ui.window.WindowState? = null,
    title: String = request.spellName,
) {
    GrimoireTheme {
        val spellVm = rememberSpellViewModel(request.projectPath.ifBlank { null })
        val projectSpells by spellVm.projectSpells.collectAsState()
        val globalSpells by spellVm.globalSpells.collectAsState()
        val isLoaded by spellVm.isLoaded.collectAsState()

        var showEditDialog by remember { mutableStateOf(false) }
        var showExportDialog by remember { mutableStateOf(false) }
        var showDeleteConfirm by remember { mutableStateOf(false) }

        val entry = remember(projectSpells, globalSpells, request) {
            val match = if (request.isGlobal) {
                globalSpells.find { it.id == request.spellId }
            } else {
                projectSpells.find { it.id == request.spellId }
            }
            match?.let { SpellEntry(it, request.isGlobal) }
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
                        Text(
                            text = strings.spells.noSpells,
                            color = GrimoireColors.ParchmentMuted,
                        )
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
                        SpellDetailCard(
                            entry = entry,
                            canCopyScope = request.projectPath.isNotBlank(),
                            onEdit = { showEditDialog = true },
                            onToggleFavorite = {
                                spellVm.toggleFavorite(entry.isGlobal, entry.spell.id, !entry.spell.isFavorite)
                            },
                            onDuplicate = {
                                spellVm.duplicateSpell(entry.isGlobal, entry.spell)
                            },
                            onCopyScope = {
                                spellVm.copySpell(entry.spell, toGlobal = !entry.isGlobal)
                            },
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
                    SpellEditorDialog(
                        initialSpell = entry.spell,
                        initialIsGlobal = entry.isGlobal,
                        allowScopeChange = false,
                        onSave = { updated, _ ->
                            spellVm.updateSpell(entry.isGlobal, updated)
                            showEditDialog = false
                        },
                        onDismiss = { showEditDialog = false },
                    )
                }

                if (showExportDialog) {
                    var includeSource by remember { mutableStateOf(false) }
                    val dmgStrings = strings.damage
                    val ss = strings.spells
                    val isGerman = strings.locale.language == "de"
                    val card = remember(entry, includeSource, I18n.language) {
                        entry.spell.toExportableCard(
                            useGerman = isGerman,
                            includeSource = includeSource,
                            dieLetter = dmgStrings.dieLetter,
                            damageTypeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
                            scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
                            schoolLabel = { school -> ss.schoolName(school) },
                        )
                    }
                    CompendiumExportDialog(
                        cards = listOf(card),
                        suggestedFileBaseName = entry.spell.name,
                        jsonProvider = { exportSpellsToJson(listOf(entry.spell)) },
                        encryptedProvider = { includeThumbs ->
                            val imgFile = CompendiumImageStorage.resolveImageFile(
                                entry.spell.imageFilePath,
                                entry.isGlobal,
                                request.projectPath.ifBlank { null },
                            )
                            exportSpellsToEncryptedCode(
                                spells = listOf(entry.spell),
                                imageFileResolver = { imgFile },
                                includeThumbnails = includeThumbs,
                                useGerman = isGerman,
                            )
                        },
                        encryptedCacheKey = entry,
                        onDismiss = { showExportDialog = false },
                        includeSource = includeSource,
                        onIncludeSourceChange = { includeSource = it },
                    )
                }

                if (showDeleteConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteConfirm = false },
                        containerColor = GrimoireColors.SurfaceCard,
                        title = { Text(strings.spells.deleteTitle, color = GrimoireColors.GoldBright) },
                        text = {
                            Text(
                                strings.spells.deleteQuestion(entry.spell.name),
                                color = GrimoireColors.ParchmentLight,
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    spellVm.deleteSpell(entry.isGlobal, entry.spell.id)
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
