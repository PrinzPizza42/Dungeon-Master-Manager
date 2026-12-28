package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.compendium.ImportConflictStrategy
import de.luca.dungeon_master_manager.data.compendium.ImportPreview
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
fun <T> CompendiumImportDialog(
    title: String,
    initialIsGlobal: Boolean,
    allowScopeChange: Boolean,
    existingNamesForScope: (isGlobal: Boolean) -> Set<String>,
    parser: (raw: String, existingNames: Set<String>) -> ImportPreview<T>,
    itemLabel: (T) -> String,
    onImport: (records: List<T>, isGlobal: Boolean, strategy: ImportConflictStrategy) -> Unit,
    onDismiss: () -> Unit,
    onPickFile: (() -> File?)? = null,
) {
    val cs = strings.compendium
    val scope = rememberCoroutineScope()

    var rawText by remember { mutableStateOf("") }
    var targetGlobal by remember { mutableStateOf(initialIsGlobal) }
    var strategy by remember { mutableStateOf(ImportConflictStrategy.SKIP) }

    val existingNames = remember(targetGlobal, existingNamesForScope) {
        existingNamesForScope(targetGlobal)
    }
    val preview = remember(rawText, existingNames) {
        parser(rawText, existingNames)
    }

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 25f,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 600.dp, max = 820.dp)
                .fillMaxWidth(0.8f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        color = LocalCampaignAccent.current.bright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    if (onPickFile != null) {
                                        onPickFile()
                                    } else {
                                        val fd = FileDialog(null as Frame?, cs.importChooseFile, FileDialog.LOAD)
                                        fd.isVisible = true
                                        val dir = fd.directory ?: return@withContext null
                                        val name = fd.file ?: return@withContext null
                                        File(dir, name)
                                    }
                                } ?: return@launch
                                NotificationCenter.reportingFailure(cs.importChooseFile) {
                                    val content = withContext(Dispatchers.IO) { file.readText() }
                                    rawText = content
                                }
                            }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = LocalCampaignAccent.current.primary,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                    ) {
                        Text(cs.importChooseFile, color = LocalCampaignAccent.current.primary, fontSize = 12.sp)
                    }
                }

                if (allowScopeChange) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("${strings.spells.saveTarget}:", color = GrimoireColors.ParchmentMuted, fontSize = 12.sp)
                        ExportTabChip(cs.campaign, !targetGlobal) { targetGlobal = false }
                        ExportTabChip(cs.global, targetGlobal) { targetGlobal = true }
                    }
                }

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = { Text(cs.importPasteHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = GrimoireColors.ParchmentLight,
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = LocalCampaignAccent.current.primary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze,
                        cursorColor = LocalCampaignAccent.current.bright,
                        focusedContainerColor = GrimoireColors.SurfaceLow,
                        unfocusedContainerColor = GrimoireColors.SurfaceLow,
                    ),
                    modifier = Modifier.fillMaxWidth().weight(0.45f),
                )

                Text(
                    text = cs.importPreviewSummary(
                        valid = preview.valid.size,
                        duplicates = preview.duplicateNames.size,
                        errors = preview.errors.size,
                    ),
                    color = if (preview.errors.isNotEmpty()) GrimoireColors.OnErrorContainer else LocalCampaignAccent.current.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                // Conflict strategy (SKIP is safest default)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StrategyChip(cs.importStrategySkip, strategy == ImportConflictStrategy.SKIP) {
                        strategy = ImportConflictStrategy.SKIP
                    }
                    StrategyChip(cs.importStrategyOverwrite, strategy == ImportConflictStrategy.OVERWRITE) {
                        strategy = ImportConflictStrategy.OVERWRITE
                    }
                    StrategyChip(cs.importStrategyKeepBoth, strategy == ImportConflictStrategy.KEEP_BOTH) {
                        strategy = ImportConflictStrategy.KEEP_BOTH
                    }
                }

                // Preview list
                val previewScrollState = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.35f)
                        .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                        .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(previewScrollState, enabled = smoothScroll)
                            .verticalScroll(previewScrollState)
                            .padding(top = 10.dp, bottom = 10.dp, start = 10.dp, end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        preview.errors.forEach { err ->
                            val prefix = err.lineNumber?.let { "L$it: " }.orEmpty()
                            Text(
                                text = "✕ $prefix${err.reason}",
                                color = GrimoireColors.CrimsonError,
                                fontSize = 11.sp,
                            )
                        }
                        preview.valid.forEach { rec ->
                            val label = itemLabel(rec)
                            val isDup = label in preview.duplicateNames
                            Text(
                                text = if (isDup) "⚠ $label (dup)" else "✓ $label",
                                color = if (isDup) LocalCampaignAccent.current.bright else GrimoireColors.EmeraldSuccess,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(previewScrollState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                    )
                }

                GrimoireDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                    }
                    val canImport = preview.valid.isNotEmpty()
                    Button(
                        enabled = canImport,
                        onClick = {
                            onImport(preview.valid, targetGlobal, strategy)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalCampaignAccent.current.primary,
                            contentColor = GrimoireColors.Background,
                            disabledContainerColor = GrimoireColors.SurfaceHover,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(
                            "${cs.importConfirm} (${preview.valid.size})",
                            color = if (canImport) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StrategyChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = Modifier
            .background(if (selected) LocalCampaignAccent.current.container else GrimoireColors.SurfaceCard, shape)
            .border(1.dp, if (selected) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronze, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (selected) LocalCampaignAccent.current.onContainer else GrimoireColors.ParchmentMuted,
            fontSize = 11.sp,
        )
    }
}
