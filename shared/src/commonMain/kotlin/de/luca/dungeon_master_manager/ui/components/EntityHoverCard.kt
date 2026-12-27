package de.luca.dungeon_master_manager.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import java.io.File

@Composable
fun EntityHoverCard(
    entity: Entity,
    projectPath: String,
    modifier: Modifier = Modifier,
    hintText: String = strings.editor.ctrlClick,
    extraSubtitle: String? = null
) {
    val entColor = remember(entity.color) { parseEntityColor(entity.color) }
    val imageFile = remember(entity.imageFilePath, projectPath) {
        EntityImageLoader.resolveEntityImageFile(entity, projectPath)
    }
    val imageBitmap = rememberEntityImage(imageFile)
    val cardWidthDp = 260.dp

    Surface(
        modifier = modifier
            .width(cardWidthDp)
            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(8.dp)),
        color = GrimoireColors.SurfaceCard,
        shadowElevation = 12.dp,
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val fileExists = imageFile != null && imageFile.exists() && imageFile.isFile
            if (fileExists) {
                if (imageBitmap != null) {
                    val imgW = imageBitmap.width.toFloat()
                    val imgH = imageBitmap.height.toFloat()
                    val aspectRatio = if (imgH > 0f) imgW / imgH else 1f
                    val maxAllowedW = cardWidthDp - 20.dp
                    val targetH = 190.dp
                    val (dispW, dispH) = if (targetH * aspectRatio <= maxAllowedW) {
                        Pair((targetH * aspectRatio).coerceAtLeast(60.dp), targetH)
                    } else {
                        Pair(maxAllowedW, (maxAllowedW / aspectRatio).coerceAtLeast(60.dp))
                    }

                    Box(
                        modifier = Modifier
                            .size(dispW, dispH)
                            .clip(RoundedCornerShape(6.dp))
                            .background(GrimoireColors.SurfaceLow)
                            .border(1.5.dp, entColor, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = entity.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                            .border(1.dp, entColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            strings.common.loadingPortrait,
                            color = GrimoireColors.ParchmentMuted,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                // Grimoire Emblem Fallback
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(GrimoireColors.SurfaceLow)
                        .border(1.dp, GrimoireColors.BorderBronze.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(entColor.copy(alpha = 0.18f))
                                .border(2.dp, entColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = entity.name.trim().take(1).uppercase().ifBlank { "?" },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = entColor
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = strings.common.noPortrait,
                            color = GrimoireColors.ParchmentMuted,
                            fontSize = 11.sp
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Title & Type Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = entity.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = GrimoireColors.ParchmentLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .background(entColor.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                        .border(1.dp, entColor.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = strings.entities.typeName(entity.type).uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = entColor
                    )
                }
            }

            if (!extraSubtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = extraSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentLight,
                    fontSize = 11.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!entity.notesFilePath.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = strings.common.notesFile(File(entity.notesFilePath).name),
                        style = MaterialTheme.typography.bodySmall,
                        color = GrimoireColors.ParchmentMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            GrimoireDivider(thickness = 0.5.dp, color = GrimoireColors.BorderBronze.copy(alpha = 0.4f))
            Spacer(Modifier.height(6.dp))
            Text(
                text = hintText,
                color = GrimoireColors.GoldPrimary.copy(alpha = 0.8f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
