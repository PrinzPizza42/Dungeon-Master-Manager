package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.CUSTOM_IMAGE_ICON_PREFIX
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.map.MarkerIconCache
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class FolderIconTab { EMOJIS, ICONS }

internal val CURATED_DND_EMOJIS: List<String> = listOf(
    "📁", "🏰", "⚔️", "🧙", "🗺️", "📜",
    "💀", "💎", "🐉", "🍺", "🌲", "🏛️",
    "📖", "🎭", "🔥", "👁️", "⭐", "🛡️",
    "🧪", "👑", "🕯️", "🗝️", "⛺", "⚓",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FolderIconPickerDialog(
    folderName: String,
    currentIcon: String?,
    onSave: (String?) -> Unit,
    onApplyDndDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    val initialIsImageIcon = currentIcon?.startsWith(CUSTOM_IMAGE_ICON_PREFIX) == true
    var activeTab by remember {
        mutableStateOf(if (initialIsImageIcon) FolderIconTab.ICONS else FolderIconTab.EMOJIS)
    }
    var selectedIcon by remember(currentIcon) { mutableStateOf(currentIcon) }
    var customEmojiText by remember(currentIcon) {
        mutableStateOf(
            if (currentIcon != null && !currentIcon.startsWith(CUSTOM_IMAGE_ICON_PREFIX) && currentIcon !in CURATED_DND_EMOJIS) {
                currentIcon
            } else {
                ""
            }
        )
    }
    var iconFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var reloadTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(reloadTrigger) {
        iconFiles = withContext(Dispatchers.IO) {
            val dir = MarkerIconCache.iconsDir
            if (!dir.exists()) dir.mkdirs()
            dir.listFiles()
                ?.filter { it.isFile && it.extension.lowercase() in MarkerIconCache.SUPPORTED_EXTENSIONS }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GrimoireColors.SurfaceCard,
        shape = RoundedCornerShape(10.dp),
        title = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FolderIconBadge(iconValue = selectedIcon, isExpanded = false, size = 20.dp)
                    Text(
                        text = "${strings.files.chooseFolderIconTitle}: $folderName",
                        style = MaterialTheme.typography.titleMedium,
                        color = GrimoireColors.GoldPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Segmented tabs: Emojis / Icons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GrimoireColors.SurfaceLow, RoundedCornerShape(8.dp))
                        .border(1.dp, GrimoireColors.BorderBronze.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = { activeTab = FolderIconTab.EMOJIS },
                        shape = RoundedCornerShape(6.dp),
                        color = if (activeTab == FolderIconTab.EMOJIS) GrimoireColors.GoldContainer else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.files.emojiTab,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (activeTab == FolderIconTab.EMOJIS) FontWeight.Bold else FontWeight.Medium,
                                color = if (activeTab == FolderIconTab.EMOJIS) GrimoireColors.GoldBright else GrimoireColors.ParchmentMuted
                            )
                        }
                    }

                    Surface(
                        onClick = { activeTab = FolderIconTab.ICONS },
                        shape = RoundedCornerShape(6.dp),
                        color = if (activeTab == FolderIconTab.ICONS) GrimoireColors.GoldContainer else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.files.iconsTab,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (activeTab == FolderIconTab.ICONS) FontWeight.Bold else FontWeight.Medium,
                                color = if (activeTab == FolderIconTab.ICONS) GrimoireColors.GoldBright else GrimoireColors.ParchmentMuted
                            )
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(min = 360.dp, max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    FolderIconTab.EMOJIS -> {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            maxItemsInEachRow = 6,
                        ) {
                            CURATED_DND_EMOJIS.forEach { emoji ->
                                val isSelected = selectedIcon == emoji
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isSelected) GrimoireColors.GoldContainer else GrimoireColors.SurfaceLow)
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze.copy(alpha = 0.5f),
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .clickable {
                                            selectedIcon = emoji
                                            customEmojiText = ""
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = emoji, fontSize = 20.sp)
                                }
                            }
                        }

                        OutlinedTextField(
                            value = customEmojiText,
                            onValueChange = { raw ->
                                val trimmed = raw.trim().take(8)
                                customEmojiText = trimmed
                                if (trimmed.isNotEmpty()) {
                                    selectedIcon = trimmed
                                }
                            },
                            label = { Text(strings.files.customIconLabel, color = GrimoireColors.ParchmentMuted) },
                            placeholder = { Text(strings.files.customIconHint, color = GrimoireColors.ParchmentDim) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = GrimoireColors.GoldPrimary,
                                unfocusedBorderColor = GrimoireColors.BorderBronze,
                                focusedTextColor = GrimoireColors.ParchmentLight,
                                unfocusedTextColor = GrimoireColors.ParchmentLight,
                                cursorColor = GrimoireColors.GoldPrimary,
                            )
                        )
                    }

                    FolderIconTab.ICONS -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 210.dp)
                                .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                .border(1.dp, GrimoireColors.BorderBronze.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        ) {
                            if (iconFiles.isEmpty()) {
                                Text(
                                    text = strings.common.noElements,
                                    color = GrimoireColors.ParchmentMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            } else {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    iconFiles.forEach { file ->
                                        val iconValue = "$CUSTOM_IMAGE_ICON_PREFIX${file.name}"
                                        val isSelected = selectedIcon == iconValue
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (isSelected) GrimoireColors.GoldContainer else GrimoireColors.SurfaceCard)
                                                .border(
                                                    width = if (isSelected) 1.5.dp else 1.dp,
                                                    color = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze.copy(alpha = 0.5f),
                                                    shape = RoundedCornerShape(6.dp)
                                                )
                                                .clickable { selectedIcon = iconValue },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ThumbnailImage(file = file, modifier = Modifier.size(28.dp))
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                pickAndImportMarkerIcon { importedFileName ->
                                    reloadTrigger++
                                    selectedIcon = "$CUSTOM_IMAGE_ICON_PREFIX$importedFileName"
                                }
                            },
                            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = GrimoireColors.GoldPrimary
                            ),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.map.addIcon, color = GrimoireColors.GoldPrimary)
                        }
                    }
                }

                // Optional action to populate D&D default icons for standard campaign folders
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = {
                            onApplyDndDefaults()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, GrimoireColors.BorderBronze.copy(alpha = 0.7f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = GrimoireColors.ParchmentLight
                        ),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.files.applyDndDefaults, color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
                    }
                    Text(
                        text = strings.files.applyDndDefaultsWarning,
                        color = GrimoireColors.GoldPrimary.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        },
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        onSave(null)
                        onDismiss()
                    }
                ) {
                    Text(strings.files.resetDefaultIcon, color = GrimoireColors.ParchmentMuted)
                }
                TextButton(onClick = onDismiss) {
                    Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                }
                val canSave = !selectedIcon.isNullOrBlank()
                Button(
                    onClick = {
                        onSave(selectedIcon?.trim()?.takeIf { it.isNotEmpty() })
                        onDismiss()
                    },
                    enabled = canSave,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.GoldPrimary,
                        contentColor = GrimoireColors.Background,
                        disabledContainerColor = GrimoireColors.SurfaceLow,
                        disabledContentColor = GrimoireColors.ParchmentMuted.copy(alpha = 0.5f)
                    )
                ) {
                    Text(strings.common.save, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = null,
    )
}
