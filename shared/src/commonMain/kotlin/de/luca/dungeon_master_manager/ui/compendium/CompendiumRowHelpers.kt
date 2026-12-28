package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent

/**
 * Clickable table header cell showing a subtle ascending (▲) or descending (▼) sort indicator.
 * [ascending] is `true` for ascending, `false` for descending, or `null` when unsorted.
 */
@Composable
fun SortableHeaderCell(
    label: String,
    ascending: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val suffix = when (ascending) {
        true -> " ▲"
        false -> " ▼"
        null -> ""
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label + suffix,
            color = if (ascending != null) GrimoireColors.GoldBright else GrimoireColors.GoldPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Triggers [onSecondaryClick] on right-click (secondary mouse button press). */
fun Modifier.onSecondaryClick(onSecondaryClick: () -> Unit): Modifier = pointerInput(onSecondaryClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onSecondaryClick()
            }
        }
    }
}

@Composable
fun CompendiumEntryContextMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    isFavorite: Boolean,
    isGlobal: Boolean,
    canCopyScope: Boolean,
    onEdit: () -> Unit,
    onPopout: (() -> Unit)?,
    onCopyForDiscord: () -> Unit,
    onExport: () -> Unit,
    onDuplicate: () -> Unit,
    onCopyScope: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    inComparison: Boolean = false,
    onToggleCompare: (() -> Unit)? = null,
) {
    val cs = strings.compendium
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(GrimoireColors.SurfaceCard),
    ) {
        if (onToggleCompare != null) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (inComparison) "⇄ ${cs.compareRemove}" else "⇄ ${cs.compareAdd}",
                        color = LocalCampaignAccent.current.bright,
                    )
                },
                onClick = { onDismiss(); onToggleCompare() },
            )
        }
        DropdownMenuItem(
            text = { Text(strings.common.edit, color = GrimoireColors.ParchmentLight) },
            onClick = { onDismiss(); onEdit() },
        )
        if (onPopout != null) {
            DropdownMenuItem(
                text = { Text(strings.common.openAsWindow, color = GrimoireColors.ParchmentLight) },
                onClick = { onDismiss(); onPopout() },
            )
        }
        DropdownMenuItem(
            text = { Text(cs.copyAsMarkdown, color = LocalCampaignAccent.current.bright) },
            onClick = { onDismiss(); onCopyForDiscord() },
        )
        DropdownMenuItem(
            text = { Text(cs.exportPdf, color = GrimoireColors.ParchmentLight) },
            onClick = { onDismiss(); onExport() },
        )
        DropdownMenuItem(
            text = { Text(cs.duplicate, color = GrimoireColors.ParchmentLight) },
            onClick = { onDismiss(); onDuplicate() },
        )
        if (canCopyScope) {
            DropdownMenuItem(
                text = { Text(if (isGlobal) cs.copyToCampaign else cs.copyToGlobal, color = GrimoireColors.ParchmentLight) },
                onClick = { onDismiss(); onCopyScope() },
            )
        }
        DropdownMenuItem(
            text = { Text(if (isFavorite) "★ ${cs.favorite}" else "☆ ${cs.favorite}", color = GrimoireColors.ParchmentLight) },
            onClick = { onDismiss(); onToggleFavorite() },
        )
        HorizontalDivider(color = GrimoireColors.BorderBronzeSubtle)
        DropdownMenuItem(
            text = { Text(strings.common.delete, color = GrimoireColors.CrimsonError) },
            onClick = { onDismiss(); onDelete() },
        )
    }
}
