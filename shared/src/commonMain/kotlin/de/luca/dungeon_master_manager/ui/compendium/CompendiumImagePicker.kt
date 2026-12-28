package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.compendium.CompendiumImageKind
import de.luca.dungeon_master_manager.data.compendium.CompendiumImageStorage
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay
import de.luca.dungeon_master_manager.ui.components.rememberEntityImage
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@Composable
fun CompendiumImagePicker(
    imageFilePath: String?,
    kind: CompendiumImageKind,
    isGlobal: Boolean,
    projectPath: String?,
    baseName: String,
    onImageChanged: (String?) -> Unit,
) {
    val cs = strings.compendium
    val scope = rememberCoroutineScope()
    val resolvedFile = remember(imageFilePath, isGlobal, projectPath) {
        CompendiumImageStorage.resolveImageFile(imageFilePath, isGlobal, projectPath)
    }
    val bitmap = rememberEntityImage(resolvedFile, maxDimension = 256)

    fun pasteFromClipboard() {
        scope.launch {
            NotificationCenter.reportingFailure(cs.pasteImage) {
                val img = withContext(Dispatchers.IO) { CompendiumImageStorage.readClipboardImage() }
                if (img == null) {
                    NotificationCenter.warning(cs.noClipboardImage)
                    return@reportingFailure
                }
                val rel = CompendiumImageStorage.saveBufferedImage(
                    image = img,
                    kind = kind,
                    isGlobal = isGlobal,
                    projectPath = projectPath,
                    baseName = baseName.ifBlank { kind.folderName.lowercase() },
                )
                onImageChanged(rel)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.V) {
                    pasteFromClipboard()
                    true
                } else {
                    false
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(GrimoireColors.SurfaceLow)
                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = baseName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text("🖼", fontSize = 24.sp, color = GrimoireColors.ParchmentDim)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            NotificationCenter.reportingFailure(cs.selectImage) {
                                val picked = withContext(Dispatchers.IO) { pickImageFile() } ?: return@reportingFailure
                                val rel = CompendiumImageStorage.importImageFile(
                                    source = picked,
                                    kind = kind,
                                    isGlobal = isGlobal,
                                    projectPath = projectPath,
                                    baseName = baseName.ifBlank { picked.nameWithoutExtension },
                                )
                                onImageChanged(rel)
                            }
                        }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = GrimoireColors.ParchmentLight,
                        disabledContentColor = GrimoireColors.ParchmentDim,
                    ),
                    border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                ) {
                    Text(cs.selectImage, color = GrimoireColors.ParchmentLight, fontSize = 11.sp)
                }

                OutlinedButton(
                    onClick = { pasteFromClipboard() },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = GrimoireColors.GoldPrimary,
                        disabledContentColor = GrimoireColors.ParchmentDim,
                    ),
                    border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                ) {
                    Text(cs.pasteImage, color = GrimoireColors.GoldPrimary, fontSize = 11.sp)
                }
            }
            if (!imageFilePath.isNullOrBlank()) {
                TextButton(
                    onClick = { onImageChanged(null) },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = GrimoireColors.CrimsonError,
                        disabledContentColor = GrimoireColors.ParchmentDim,
                    ),
                ) {
                    Text(cs.removeImage, color = GrimoireColors.CrimsonError, fontSize = 11.sp)
                }
            }
        }
    }
}

private fun pickImageFile(): File? {
    val fd = FileDialog(null as Frame?, strings.compendium.selectImage, FileDialog.LOAD)
    fd.setFilenameFilter { _, name ->
        val lower = name.lowercase()
        lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") || lower.endsWith(".svg")
    }
    fd.isVisible = true
    val dir = fd.directory ?: return null
    val file = fd.file ?: return null
    return File(dir, file)
}

@Composable
fun CompendiumThumbnail(
    imageFilePath: String?,
    isGlobal: Boolean,
    projectPath: String?,
    contentDescription: String,
    size: Dp = 88.dp,
    maxDimension: Int = 256,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (imageFilePath.isNullOrBlank()) return
    val file = remember(imageFilePath, isGlobal, projectPath) {
        CompendiumImageStorage.resolveImageFile(imageFilePath, isGlobal, projectPath)
    }
    val bitmap = rememberEntityImage(file, maxDimension = maxDimension) ?: return
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(GrimoireColors.SurfaceLow)
            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(8.dp))
            .then(clickMod),
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun CompendiumGridBanner(
    imageFilePath: String?,
    isGlobal: Boolean,
    projectPath: String?,
    contentDescription: String,
) {
    if (imageFilePath.isNullOrBlank()) return
    val file = remember(imageFilePath, isGlobal, projectPath) {
        CompendiumImageStorage.resolveImageFile(imageFilePath, isGlobal, projectPath)
    }
    val bitmap = rememberEntityImage(file, maxDimension = 320) ?: return
    Image(
        bitmap = bitmap,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp)),
    )
}

@Composable
fun CompendiumImageLightbox(
    title: String,
    imageFilePath: String,
    isGlobal: Boolean,
    projectPath: String?,
    onDismiss: () -> Unit,
) {
    val file = remember(imageFilePath, isGlobal, projectPath) {
        CompendiumImageStorage.resolveImageFile(imageFilePath, isGlobal, projectPath)
    }
    val bitmap = rememberEntityImage(file, maxDimension = 1400)
    GrimoireModalOverlay(onDismissRequest = onDismiss, zIndex = 35f) {
        Surface(
            modifier = Modifier.widthIn(min = 320.dp, max = 960.dp).heightIn(min = 240.dp, max = 720.dp),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.SurfaceCard,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, color = GrimoireColors.GoldBright, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().clip(RoundedCornerShape(6.dp)),
                    )
                }
            }
        }
    }
}
