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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.data.writeTextAtomically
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

private enum class ExportTab { ENCRYPTED, TEXT, PDF, JSON }

@Composable
fun CompendiumExportDialog(
    cards: List<ExportableCard>,
    suggestedFileBaseName: String,
    jsonProvider: () -> String,
    onDismiss: () -> Unit,
    extraHeaderContent: @Composable (() -> Unit)? = null,
    includeSource: Boolean = false,
    onIncludeSourceChange: ((Boolean) -> Unit)? = null,
    jsonCacheKey: Any? = null,
    fileSaver: ((title: String, defaultFileName: String) -> File?)? = null,
    encryptedProvider: ((includeThumbnails: Boolean) -> String)? = null,
    encryptedCacheKey: Any? = null,
) {
    val cs = strings.compendium
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var activeTab by remember {
        mutableStateOf(if (encryptedProvider != null) ExportTab.ENCRYPTED else ExportTab.TEXT)
    }
    var textFormat by remember { mutableStateOf(TextExportFormat.MARKDOWN) }
    var pdfLayout by remember { mutableStateOf(PdfExportLayout.HANDOUT_A4) }
    var printerFriendly by remember { mutableStateOf(true) }
    var includeImages by remember { mutableStateOf(true) }
    var embedThumbnails by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    val formattedText = remember(cards, textFormat) { formatCardsAsText(cards, textFormat) }
    val jsonPreview = remember(cards, jsonCacheKey) { jsonProvider() }
    val encryptedCode by produceState<String?>(
        initialValue = null,
        key1 = encryptedProvider,
        key2 = encryptedCacheKey,
        key3 = embedThumbnails,
    ) {
        val provider = encryptedProvider
        if (provider == null) {
            value = null
        } else {
            value = withContext(Dispatchers.IO) { provider(embedThumbnails) }
        }
    }

    fun pickSaveFile(title: String, extension: String): File? {
        val defaultName = "${suggestedFileBaseName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "export" }}.$extension"
        if (fileSaver != null) return fileSaver(title, defaultName)
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = defaultName
        dialog.isVisible = true
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        val withExt = if (name.endsWith(".$extension", ignoreCase = true)) name else "$name.$extension"
        return File(dir, withExt)
    }

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 25f,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 560.dp, max = 760.dp)
                .fillMaxWidth(0.75f)
                .fillMaxHeight(0.8f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${cs.exportTitle} (${cards.size})",
                        color = LocalCampaignAccent.current.bright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.ParchmentMuted,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(strings.common.close, color = GrimoireColors.ParchmentMuted)
                    }
                }

                if (onIncludeSourceChange != null || extraHeaderContent != null) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (onIncludeSourceChange != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onIncludeSourceChange(!includeSource) }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                            ) {
                                Checkbox(
                                    checked = includeSource,
                                    onCheckedChange = onIncludeSourceChange,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = cs.includeSource,
                                    color = if (includeSource) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        extraHeaderContent?.invoke()
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (encryptedProvider != null) {
                        ExportTabChip(cs.tabEncrypted, activeTab == ExportTab.ENCRYPTED) {
                            activeTab = ExportTab.ENCRYPTED
                        }
                    }
                    ExportTabChip(cs.tabText, activeTab == ExportTab.TEXT) { activeTab = ExportTab.TEXT }
                    ExportTabChip(cs.tabPdf, activeTab == ExportTab.PDF) { activeTab = ExportTab.PDF }
                    ExportTabChip(
                        if (encryptedProvider != null) cs.tabPlainJson else cs.tabJson,
                        activeTab == ExportTab.JSON,
                    ) { activeTab = ExportTab.JSON }
                }

                GrimoireDivider()

                when (activeTab) {
                    ExportTab.ENCRYPTED -> {
                        val readyCode = encryptedCode
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                    .border(1.dp, LocalCampaignAccent.current.primary.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                    .padding(12.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = cs.encryptedPackageSummary(cards.size),
                                        color = LocalCampaignAccent.current.bright,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = cs.encryptedExportHint,
                                        color = GrimoireColors.ParchmentMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { embedThumbnails = !embedThumbnails }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                            ) {
                                Checkbox(
                                    checked = embedThumbnails,
                                    onCheckedChange = { embedThumbnails = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = cs.embedThumbnails,
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 13.sp,
                                )
                            }

                            val previewHeader = readyCode?.let { code ->
                                if (code.length > 220) code.take(220) + "…" else code
                            } ?: "…"
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = previewHeader,
                                    color = GrimoireColors.ParchmentMuted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            OutlinedButton(
                                enabled = !isSaving && readyCode != null && cards.isNotEmpty(),
                                onClick = {
                                    val codeToSave = readyCode ?: return@OutlinedButton
                                    scope.launch {
                                        val target = withContext(Dispatchers.IO) {
                                            pickSaveFile(cs.saveEncryptedFile, "dndloot")
                                        } ?: return@launch
                                        isSaving = true
                                        try {
                                            NotificationCenter.reportingFailure(cs.saveEncryptedFile) {
                                                withContext(Dispatchers.IO) {
                                                    target.parentFile?.mkdirs()
                                                    target.writeTextAtomically(codeToSave)
                                                }
                                                NotificationCenter.success(cs.exportedTo(target.name))
                                            }
                                        } finally {
                                            isSaving = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = GrimoireColors.ParchmentLight,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                            ) {
                                Text(
                                    cs.saveEncryptedFile,
                                    color = if (!isSaving && readyCode != null && cards.isNotEmpty()) GrimoireColors.ParchmentLight else GrimoireColors.ParchmentDim,
                                )
                            }
                            Button(
                                enabled = readyCode != null && cards.isNotEmpty(),
                                onClick = {
                                    val codeToCopy = readyCode ?: return@Button
                                    clipboard.setText(AnnotatedString(codeToCopy))
                                    NotificationCenter.success(cs.copiedToClipboard)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LocalCampaignAccent.current.primary,
                                    contentColor = GrimoireColors.Background,
                                    disabledContainerColor = GrimoireColors.SurfaceHover,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                            ) {
                                Text(
                                    cs.copyEncryptedCode,
                                    color = if (readyCode != null && cards.isNotEmpty()) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    ExportTab.TEXT -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportTabChip(cs.formatDiscord, textFormat == TextExportFormat.DISCORD) {
                                textFormat = TextExportFormat.DISCORD
                            }
                            ExportTabChip(cs.formatPlainText, textFormat == TextExportFormat.PLAIN_TEXT) {
                                textFormat = TextExportFormat.PLAIN_TEXT
                            }
                            ExportTabChip(cs.formatMarkdown, textFormat == TextExportFormat.MARKDOWN) {
                                textFormat = TextExportFormat.MARKDOWN
                            }
                        }

                        val textScrollState = rememberScrollState()
                        val smoothScroll = rememberSmoothScrollEnabled()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .smoothMouseWheelScroll(textScrollState, enabled = smoothScroll)
                                    .verticalScroll(textScrollState)
                                    .padding(top = 12.dp, bottom = 12.dp, start = 12.dp, end = 18.dp),
                            ) {
                                Text(
                                    text = formattedText,
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            GrimoireVerticalScrollbar(
                                adapter = rememberScrollbarAdapter(textScrollState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = {
                                    clipboard.setText(AnnotatedString(formattedText))
                                    NotificationCenter.success(cs.copiedToClipboard)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LocalCampaignAccent.current.primary,
                                    contentColor = GrimoireColors.Background,
                                    disabledContainerColor = GrimoireColors.SurfaceHover,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                            ) {
                                Text(cs.copyToClipboard, color = GrimoireColors.Background, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    ExportTab.PDF -> {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportTabChip(cs.pdfLayoutHandout, pdfLayout == PdfExportLayout.HANDOUT_A4) {
                                    pdfLayout = PdfExportLayout.HANDOUT_A4
                                }
                                ExportTabChip(cs.pdfLayout2x2, pdfLayout == PdfExportLayout.CARDS_2X2) {
                                    pdfLayout = PdfExportLayout.CARDS_2X2
                                }
                                ExportTabChip(cs.pdfLayout3x3, pdfLayout == PdfExportLayout.CARDS_3X3) {
                                    pdfLayout = PdfExportLayout.CARDS_3X3
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { printerFriendly = !printerFriendly }
                                    .padding(vertical = 4.dp),
                            ) {
                                Checkbox(
                                    checked = printerFriendly,
                                    onCheckedChange = { printerFriendly = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = if (printerFriendly) cs.printerFriendly else cs.parchmentStyle,
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 13.sp,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { includeImages = !includeImages }
                                    .padding(vertical = 2.dp),
                            ) {
                                Checkbox(
                                    checked = includeImages,
                                    onCheckedChange = { includeImages = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = LocalCampaignAccent.current.primary,
                                        uncheckedColor = GrimoireColors.BorderBronze,
                                        checkmarkColor = GrimoireColors.Background,
                                    ),
                                )
                                Text(
                                    text = cs.includeImages,
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 13.sp,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                    .padding(12.dp),
                            ) {
                                Text(
                                    text = cards.joinToString("\n") { "• ${it.title} (${it.subtitle})" },
                                    color = GrimoireColors.ParchmentMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                enabled = !isSaving && cards.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        val target = withContext(Dispatchers.IO) {
                                            pickSaveFile(cs.savePdf, "pdf")
                                        } ?: return@launch
                                        isSaving = true
                                        try {
                                            NotificationCenter.reportingFailure(cs.savePdf) {
                                                CompendiumPdfExporter.writeCardsPdf(
                                                    cards = cards,
                                                    targetFile = target,
                                                    options = PdfExportOptions(
                                                        layout = pdfLayout,
                                                        printerFriendly = printerFriendly,
                                                        includeImages = includeImages,
                                                    ),
                                                )
                                                NotificationCenter.success(cs.exportedTo(target.name))
                                            }
                                        } finally {
                                            isSaving = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LocalCampaignAccent.current.primary,
                                    contentColor = GrimoireColors.Background,
                                    disabledContainerColor = GrimoireColors.SurfaceHover,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                            ) {
                                Text(
                                    cs.savePdf,
                                    color = if (!isSaving && cards.isNotEmpty()) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    ExportTab.JSON -> {
                        val jsonScrollState = rememberScrollState()
                        val smoothScroll = rememberSmoothScrollEnabled()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .smoothMouseWheelScroll(jsonScrollState, enabled = smoothScroll)
                                    .verticalScroll(jsonScrollState)
                                    .padding(top = 12.dp, bottom = 12.dp, start = 12.dp, end = 18.dp),
                            ) {
                                Text(
                                    text = jsonPreview,
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            GrimoireVerticalScrollbar(
                                adapter = rememberScrollbarAdapter(jsonScrollState),
                                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(jsonPreview))
                                    NotificationCenter.success(cs.copiedToClipboard)
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = GrimoireColors.ParchmentLight,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                            ) {
                                Text(cs.copyToClipboard, color = GrimoireColors.ParchmentLight)
                            }
                            Button(
                                enabled = !isSaving && cards.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        val target = withContext(Dispatchers.IO) {
                                            pickSaveFile(cs.saveJson, "json")
                                        } ?: return@launch
                                        isSaving = true
                                        try {
                                            NotificationCenter.reportingFailure(cs.saveJson) {
                                                withContext(Dispatchers.IO) {
                                                    target.parentFile?.mkdirs()
                                                    target.writeTextAtomically(jsonPreview)
                                                }
                                                NotificationCenter.success(cs.exportedTo(target.name))
                                            }
                                        } finally {
                                            isSaving = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LocalCampaignAccent.current.primary,
                                    contentColor = GrimoireColors.Background,
                                    disabledContainerColor = GrimoireColors.SurfaceHover,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                            ) {
                                Text(
                                    cs.saveJson,
                                    color = if (!isSaving && cards.isNotEmpty()) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExportTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) LocalCampaignAccent.current.container else GrimoireColors.SurfaceCard, shape)
            .border(
                1.dp,
                if (selected) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronze,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = if (selected) LocalCampaignAccent.current.onContainer else GrimoireColors.ParchmentMuted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
