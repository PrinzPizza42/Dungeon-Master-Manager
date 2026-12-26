package de.luca.dungeon_master_manager.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.findEntityQuery
import de.luca.dungeon_master_manager.ui.replaceEntityQueryWithLink
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import kotlin.math.abs

/**
 * Compact floating editor for map text notes.
 * Supports S / M / L font size presets and optional `@` entity/fight autocomplete (DM mode only).
 */
@Composable
fun MapNoteTextEditor(
    initialText: String,
    initialFontSizeSp: Float,
    color: Color,
    allowEntityLinks: Boolean,
    linkableEntities: List<Entity>,
    onSave: (text: String, fontSizeSp: Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var textValue by remember(initialText) {
        mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length)))
    }
    var selectedSize by remember(initialFontSizeSp) {
        val closest = MapNoteTextSize.entries.minByOrNull { abs(it.sizeSp - initialFontSizeSp) }
            ?: MapNoteTextSize.MEDIUM
        mutableStateOf(closest)
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val activeQuery = if (allowEntityLinks && textValue.selection.collapsed) {
        findEntityQuery(textValue.text, textValue.selection.start)
    } else {
        null
    }

    val suggestions = remember(activeQuery, linkableEntities, allowEntityLinks) {
        if (!allowEntityLinks || activeQuery == null) {
            emptyList()
        } else {
            val trimmed = activeQuery.trim()
            val filtered = if (trimmed.isEmpty()) {
                linkableEntities
            } else {
                linkableEntities.filter { it.name.contains(trimmed, ignoreCase = true) }
            }
            filtered.take(6)
        }
    }

    fun commitIfNotBlank() {
        val trimmed = textValue.text.trim()
        if (trimmed.isNotEmpty()) {
            onSave(trimmed, selectedSize.sizeSp)
        }
    }

    Surface(
        modifier = modifier.widthIn(min = 280.dp, max = 360.dp),
        color = GrimoireColors.SurfaceCard,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.5.dp, GrimoireColors.BorderGold),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header: color indicator + S / M / L size chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(color)
                            .border(1.dp, GrimoireColors.ParchmentLight.copy(alpha = 0.6f), CircleShape)
                    )
                    Text(
                        text = strings.map.notesToolText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = GrimoireColors.ParchmentLight
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MapNoteTextSize.entries.forEach { sizeOption ->
                        val isSelected = selectedSize == sizeOption
                        val label = when (sizeOption) {
                            MapNoteTextSize.SMALL -> strings.map.notesSizeSmall
                            MapNoteTextSize.MEDIUM -> strings.map.notesSizeMedium
                            MapNoteTextSize.LARGE -> strings.map.notesSizeLarge
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { selectedSize = sizeOption },
                            color = if (isSelected) GrimoireColors.GoldPrimary else GrimoireColors.SurfaceLow,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) GrimoireColors.GoldBright else GrimoireColors.BorderBronze
                            )
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) GrimoireColors.Background else GrimoireColors.ParchmentLight
                            )
                        }
                    }
                }
            }

            // Multi-line text input
            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                placeholder = {
                    Text(
                        text = if (allowEntityLinks) {
                            strings.map.notesTextPlaceholder
                        } else {
                            strings.map.notesPlayerTextPlaceholder
                        },
                        color = GrimoireColors.ParchmentDim,
                        fontSize = 13.sp
                    )
                },
                textStyle = TextStyle(
                    color = GrimoireColors.ParchmentLight,
                    fontSize = selectedSize.sizeSp.coerceIn(12f, 20f).sp
                ),
                minLines = 2,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = GrimoireColors.ParchmentLight,
                    unfocusedTextColor = GrimoireColors.ParchmentLight,
                    focusedBorderColor = GrimoireColors.GoldPrimary,
                    unfocusedBorderColor = GrimoireColors.BorderBronze,
                    cursorColor = GrimoireColors.GoldBright,
                    focusedContainerColor = GrimoireColors.SurfaceLow,
                    unfocusedContainerColor = GrimoireColors.SurfaceLow
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.key == Key.Escape -> {
                                onDismiss()
                                true
                            }
                            (event.key == Key.Enter || event.key == Key.NumPadEnter) &&
                                (event.isCtrlPressed || event.isMetaPressed) -> {
                                commitIfNotBlank()
                                true
                            }
                            else -> false
                        }
                    }
            )

            // DM-only @ entity / fight autocomplete suggestions
            if (allowEntityLinks && suggestions.isNotEmpty() && activeQuery != null) {
                Surface(
                    color = GrimoireColors.SurfaceLow,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        suggestions.forEach { entity ->
                            val entityColor = parseEntityColor(entity.color)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val (replaced, newSelection) = replaceEntityQueryWithLink(
                                            text = textValue.text,
                                            cursor = textValue.selection.start,
                                            query = activeQuery,
                                            entityId = entity.id
                                        )
                                        textValue = TextFieldValue(replaced, newSelection)
                                        focusRequester.requestFocus()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(entityColor)
                                )
                                Text(
                                    text = entity.name,
                                    color = GrimoireColors.ParchmentLight,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .background(entityColor.copy(alpha = 0.18f), RoundedCornerShape(4.dp))
                                        .border(1.dp, entityColor.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = strings.entities.typeName(entity.type),
                                        color = entityColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Action buttons with explicit active and disabled colors
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = GrimoireColors.ParchmentLight,
                        disabledContentColor = GrimoireColors.ParchmentDim
                    )
                ) {
                    Text(strings.common.cancel)
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { commitIfNotBlank() },
                    enabled = textValue.text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.GoldPrimary,
                        contentColor = GrimoireColors.Background,
                        disabledContainerColor = GrimoireColors.SurfaceHover,
                        disabledContentColor = GrimoireColors.ParchmentDim
                    )
                ) {
                    Text(strings.common.save, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
