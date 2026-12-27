package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.PdfPin
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import java.util.UUID

@Composable
internal fun PdfPinDialog(
    pageIndex: Int,
    x: Float,
    y: Float,
    existing: PdfPin? = null,
    entities: List<Entity>,
    onDismiss: () -> Unit,
    onSave: (PdfPin) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var selectedEntityId by remember(existing) { mutableStateOf(existing?.entityId) }
    var search by remember { mutableStateOf("") }
    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var note by remember(existing) { mutableStateOf(existing?.note.orEmpty()) }

    val filteredEntities = remember(entities, search) {
        val q = search.trim()
        if (q.isEmpty()) entities else entities.filter { it.name.contains(q, ignoreCase = true) }
    }
    val selectedEntity = remember(entities, selectedEntityId) {
        entities.firstOrNull { it.id == selectedEntityId }
    }
    val canSave = selectedEntityId != null || title.isNotBlank() || note.isNotBlank()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(0.9f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (existing == null) strings.pdf.newPinTitle else strings.pdf.editPinTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = GrimoireColors.GoldPrimary
                )

                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(strings.common.search, color = GrimoireColors.ParchmentDim) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = GrimoireColors.GoldPrimary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 150.dp)
                        .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                ) {
                    item(key = "pin-none") {
                        val isSelected = selectedEntityId == null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) GrimoireColors.GoldPrimary.copy(alpha = 0.2f) else GrimoireColors.SurfaceLow)
                                .clickable { selectedEntityId = null }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.pdf.pinNoLink,
                                fontSize = 12.sp,
                                color = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted
                            )
                        }
                    }
                    items(filteredEntities, key = { it.id }) { ent ->
                        val isSelected = ent.id == selectedEntityId
                        val dotColor = parseEntityColor(ent.color)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) GrimoireColors.GoldPrimary.copy(alpha = 0.2f) else GrimoireColors.SurfaceLow)
                                .clickable { selectedEntityId = ent.id }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                            Text(
                                text = ent.name,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentLight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = strings.entities.typeName(ent.type),
                                fontSize = 10.sp,
                                color = GrimoireColors.ParchmentMuted
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(strings.pdf.pinTitleLabel, color = GrimoireColors.ParchmentMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = GrimoireColors.GoldPrimary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(strings.pdf.pinNoteLabel, color = GrimoireColors.ParchmentMuted) },
                    minLines = 3,
                    maxLines = 5,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = GrimoireColors.GoldPrimary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (existing != null && onDelete != null) {
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = GrimoireColors.CrimsonError,
                                disabledContentColor = GrimoireColors.ParchmentDim
                            )
                        ) {
                            Text(strings.pdf.deletePin)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.ParchmentLight,
                            disabledContentColor = GrimoireColors.ParchmentDim
                        )
                    ) {
                        Text(strings.common.cancel)
                    }
                    Button(
                        onClick = {
                            val pin = PdfPin(
                                id = existing?.id ?: UUID.randomUUID().toString(),
                                pageIndex = existing?.pageIndex ?: pageIndex,
                                x = (existing?.x ?: x).coerceIn(0.02f, 0.98f),
                                y = (existing?.y ?: y).coerceIn(0.02f, 0.98f),
                                entityId = selectedEntityId,
                                fightId = existing?.fightId,
                                title = title.trim(),
                                note = note.trim(),
                                colorULong = selectedEntity?.color ?: existing?.colorULong
                            )
                            onSave(pin)
                        },
                        enabled = canSave,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrimoireColors.GoldPrimary,
                            contentColor = GrimoireColors.Background,
                            disabledContainerColor = GrimoireColors.SurfaceLow,
                            disabledContentColor = GrimoireColors.ParchmentDim
                        )
                    ) {
                        Text(strings.common.save)
                    }
                }
            }
        }
    }
}
