package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.compendium.CompendiumEntryKey
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import java.io.File

data class CompareDockItem(
    val key: CompendiumEntryKey,
    val name: String,
    val subtitle: String,
    val imageFile: File? = null,
)

@Composable
fun CompareToggleIconButton(
    inComparison: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val accent = LocalCampaignAccent.current
    val cs = strings.compendium
    val desc = contentDescription ?: cs.compareToggle
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (inComparison) accent.container else GrimoireColors.SurfaceLow.copy(alpha = 0.8f),
                shape,
            )
            .border(
                1.dp,
                if (inComparison) accent.primary else GrimoireColors.BorderBronzeSubtle,
                shape,
            )
            .semantics { this.contentDescription = desc }
            .clickable(onClick = onToggle)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "⇄",
            color = if (inComparison) accent.bright else GrimoireColors.ParchmentMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun CompendiumCompareDock(
    items: List<CompareDockItem>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onRemove: (CompendiumEntryKey) -> Unit,
    onClear: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenComparePopout: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val cs = strings.compendium
    val accent = LocalCampaignAccent.current
    val shape = RoundedCornerShape(10.dp)

    Surface(
        modifier = modifier
            .widthIn(min = 270.dp, max = 380.dp)
            .shadow(16.dp, shape),
        shape = shape,
        color = GrimoireColors.Surface,
        border = BorderStroke(1.dp, accent.primary),
    ) {
        Column {
            // Header bar (always visible, toggles expanded/collapsed)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.container.copy(alpha = 0.85f))
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .background(accent.primary, RoundedCornerShape(10.dp))
                        .padding(horizontal = 7.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = items.size.toString(),
                        color = accent.onPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = cs.compareListCount(items.size),
                    color = accent.onContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!expanded && items.size >= 2) {
                    Text(
                        text = "⇄",
                        color = accent.bright,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onOpenCompare)
                            .padding(horizontal = 4.dp),
                    )
                }
                Text(
                    text = if (expanded) "⌄" else "⌃",
                    color = accent.bright,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val listScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(listScroll),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        items.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        color = GrimoireColors.ParchmentLight,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.subtitle.isNotBlank()) {
                                        Text(
                                            text = item.subtitle,
                                            color = GrimoireColors.ParchmentDim,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = "↑",
                                    color = if (idx > 0) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim.copy(alpha = 0.35f),
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clickable(enabled = idx > 0) { onMoveUp(idx) }
                                        .padding(horizontal = 3.dp, vertical = 2.dp),
                                )
                                Text(
                                    text = "↓",
                                    color = if (idx < items.lastIndex) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim.copy(alpha = 0.35f),
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clickable(enabled = idx < items.lastIndex) { onMoveDown(idx) }
                                        .padding(horizontal = 3.dp, vertical = 2.dp),
                                )
                                Text(
                                    text = "×",
                                    color = GrimoireColors.CrimsonError,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { onRemove(item.key) }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    if (items.size < 2) {
                        Text(
                            text = cs.compareAddMinHint,
                            color = GrimoireColors.ParchmentMuted,
                            fontSize = 11.sp,
                        )
                    }

                    GrimoireDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TextButton(
                            onClick = onClear,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = GrimoireColors.ParchmentMuted,
                                disabledContentColor = GrimoireColors.ParchmentDim,
                            ),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(cs.clearCompareList, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        if (onOpenComparePopout != null) {
                            OutlinedButton(
                                enabled = items.size >= 2,
                                onClick = onOpenComparePopout,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = accent.bright,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, if (items.size >= 2) accent.border else GrimoireColors.BorderBronzeSubtle),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "↗",
                                    color = if (items.size >= 2) accent.bright else GrimoireColors.ParchmentDim,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Button(
                            enabled = items.size >= 2,
                            onClick = onOpenCompare,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent.primary,
                                contentColor = accent.onPrimary,
                                disabledContainerColor = GrimoireColors.SurfaceActive,
                                disabledContentColor = GrimoireColors.ParchmentDim,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = cs.compareNow,
                                color = if (items.size >= 2) accent.onPrimary else GrimoireColors.ParchmentDim,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
