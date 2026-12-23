package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.EntityImageLoader
import de.luca.dungeon_master_manager.ui.components.rememberEntityImage
import de.luca.dungeon_master_manager.ui.parseMarkdown
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalFantasyFontFamily
import de.luca.dungeonmastermanager.database.Entity
import java.io.File
import java.io.IOException

val PLAYER_MARKER_CARD_WIDTH = 360.dp

/**
 * What players see after a click on a marker in the player preview. Nothing here can be edited.
 * Notes may hold secrets of the DM, so each marker starts without them until the DM shows them.
 */
@Composable
fun PlayerMarkerCard(
    marker: MapMarker,
    projectEntities: List<Entity>,
    globalEntities: List<Entity>,
    projectPath: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    fightLog: File? = null,
    fightName: String? = null
) {
    val projectEntity = projectEntities.find { marker.isEntityLinked && it.id == marker.entityId }
    val entity = projectEntity ?: globalEntities.find { marker.isEntityLinked && it.id == marker.entityId }
    val color = remember(entity?.color, marker.colorULong) {
        val stored = if (entity != null) entity.color else marker.colorULong
        stored?.toULongOrNull()?.let { Color(it) } ?: Color.Red
    }
    val notesFile = remember(entity, projectEntity, fightLog) {
        if (entity != null) {
            entity.notesFilePath?.takeIf { it.isNotBlank() }
                ?.let { File(if (projectEntity != null) File(projectPath) else ProjectRepository.globalNotesDir, it) }
                ?.takeIf { it.isFile }
        } else {
            fightLog
        }
    }
    val hasNotes = if (entity != null || fightLog != null) notesFile != null else !marker.notes.isNullOrBlank()
    var areNotesShown by remember(marker.id) { mutableStateOf(false) }

    Surface(
        modifier = modifier.width(PLAYER_MARKER_CARD_WIDTH),
        color = GrimoireColors.SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        shadowElevation = 12.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entity == null) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entity?.name ?: fightName ?: marker.title.orEmpty().ifBlank { strings.common.marker },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = GrimoireColors.ParchmentLight
                    )
                    if (entity != null) {
                        Text(
                            text = strings.entities.typeName(entity.type).uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            color = color
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = strings.common.close, tint = GrimoireColors.ParchmentMuted)
                }
            }

            Column(modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                val image = rememberEntityImage(
                    remember(entity, projectPath) { entity?.let { EntityImageLoader.resolveEntityImageFile(it, projectPath) } },
                    maxDimension = 1024
                )
                if (image != null) {
                    Spacer(Modifier.height(12.dp))
                    Image(
                        bitmap = image,
                        contentDescription = entity?.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.5.dp, color, RoundedCornerShape(6.dp))
                    )
                }
                if (hasNotes && areNotesShown) {
                    Spacer(Modifier.height(12.dp))
                    PlayerNotes(
                        file = notesFile,
                        markerNotes = marker.notes.orEmpty(),
                        entities = remember(projectEntities, globalEntities) { globalEntities + projectEntities }
                    )
                }
            }

            if (hasNotes) {
                TextButton(onClick = { areNotesShown = !areNotesShown }, modifier = Modifier.align(Alignment.End)) {
                    Text(if (areNotesShown) strings.map.hideNotes else strings.map.showNotes)
                }
            }
        }
    }
}

/** Notes of an entity from its Markdown [file], or the plain [markerNotes] if there is none. */
@Composable
internal fun PlayerNotes(file: File?, markerNotes: String, entities: List<Entity>) {
    val style = MaterialTheme.typography.bodyMedium
    if (file == null) {
        Text(markerNotes, style = style, color = GrimoireColors.ParchmentLight)
        return
    }

    val loaded by produceState<Result<String>?>(null, file) {
        value = try {
            Result.success(DocumentSaver.read(file.path))
        } catch (e: IOException) {
            Result.failure(e)
        }
    }
    val fantasyFamily = LocalFantasyFontFamily.current
    val result = loaded ?: return
    val text = result.getOrNull()
    if (text == null) {
        Text(strings.map.notesNotRead, style = style, color = MaterialTheme.colorScheme.error)
    } else {
        Text(
            remember(text, entities, fantasyFamily) {
                parseMarkdown(text.trim(), GrimoireColors.GoldPrimary, null, entities, fantasyFamily, 14).first
            },
            style = style,
            color = GrimoireColors.ParchmentLight
        )
    }
}
