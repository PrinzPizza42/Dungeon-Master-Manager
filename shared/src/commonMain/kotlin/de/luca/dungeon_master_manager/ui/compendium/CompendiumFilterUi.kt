package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.compendium.CompendiumScopeFilter
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent

data class ActiveFilterChipItem(
    val label: String,
    val onRemove: () -> Unit,
)

@Composable
fun CompactFilterToolbar(
    query: String,
    onQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    searchFocus: FocusRequester,
    scope: CompendiumScopeFilter,
    onScopeChange: (CompendiumScopeFilter) -> Unit,
    showScopeFilter: Boolean,
    sortLabel: String,
    sortContent: @Composable (dismiss: () -> Unit) -> Unit,
    activeFilterCount: Int,
    filtersExpanded: Boolean,
    onToggleFilters: () -> Unit,
    presetItems: List<Pair<String, String>>,
    onApplyPreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onRequestSavePreset: () -> Unit,
    hasActiveFilters: Boolean,
    onResetFilters: () -> Unit,
) {
    val cs = strings.compendium
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Search box
        Row(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = LocalCampaignAccent.current.muted,
                modifier = Modifier.size(16.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = searchPlaceholder,
                        color = GrimoireColors.ParchmentDim,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = GrimoireColors.ParchmentLight, fontSize = 12.sp),
                    cursorBrush = SolidColor(LocalCampaignAccent.current.bright),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = strings.common.clear,
                    tint = GrimoireColors.ParchmentMuted,
                    modifier = Modifier.size(15.dp).clickable { onQueryChange("") },
                )
            }
        }

        // Scope dropdown
        if (showScopeFilter) {
            var scopeMenu by remember { mutableStateOf(false) }
            Box {
                val scopeLabel = when (scope) {
                    CompendiumScopeFilter.ALL -> cs.all
                    CompendiumScopeFilter.CAMPAIGN -> cs.campaign
                    CompendiumScopeFilter.GLOBAL -> cs.global
                }
                ToolbarDropdownChip(
                    label = "$scopeLabel ▾",
                    active = scope != CompendiumScopeFilter.ALL,
                    onClick = { scopeMenu = true },
                )
                DropdownMenu(
                    expanded = scopeMenu,
                    onDismissRequest = { scopeMenu = false },
                    modifier = Modifier.background(GrimoireColors.SurfaceCard),
                ) {
                    listOf(
                        CompendiumScopeFilter.ALL to cs.all,
                        CompendiumScopeFilter.CAMPAIGN to cs.campaign,
                        CompendiumScopeFilter.GLOBAL to cs.global,
                    ).forEach { (sc, label) ->
                        DropdownMenuItem(
                            text = { Text(label, color = if (scope == sc) LocalCampaignAccent.current.bright else GrimoireColors.ParchmentLight) },
                            onClick = {
                                onScopeChange(sc)
                                scopeMenu = false
                            },
                        )
                    }
                }
            }
        }

        // Sort dropdown
        var sortMenu by remember { mutableStateOf(false) }
        Box {
            ToolbarDropdownChip(
                label = "${cs.sortLabel}: $sortLabel ▾",
                active = false,
                onClick = { sortMenu = true },
            )
            DropdownMenu(
                expanded = sortMenu,
                onDismissRequest = { sortMenu = false },
                modifier = Modifier.background(GrimoireColors.SurfaceCard),
            ) {
                sortContent { sortMenu = false }
            }
        }

        // Filters toggle button
        val filterBtnLabel = if (activeFilterCount > 0) "⚙ ${cs.filters} ($activeFilterCount)" else "⚙ ${cs.filters}"
        ToolbarDropdownChip(
            label = if (filtersExpanded) "$filterBtnLabel ▲" else "$filterBtnLabel ▾",
            active = filtersExpanded || activeFilterCount > 0,
            onClick = onToggleFilters,
        )

        // Presets menu
        var presetMenu by remember { mutableStateOf(false) }
        Box {
            ToolbarDropdownChip(
                label = "★ ${cs.presets} ▾",
                active = presetItems.isNotEmpty(),
                onClick = { presetMenu = true },
            )
            DropdownMenu(
                expanded = presetMenu,
                onDismissRequest = { presetMenu = false },
                modifier = Modifier.background(GrimoireColors.SurfaceCard),
            ) {
                DropdownMenuItem(
                    text = { Text(cs.savePreset, color = LocalCampaignAccent.current.bright, fontWeight = FontWeight.SemiBold) },
                    onClick = {
                        presetMenu = false
                        onRequestSavePreset()
                    },
                )
                HorizontalDivider(color = GrimoireColors.BorderBronzeSubtle)
                if (presetItems.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(cs.noPresets, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                        enabled = false,
                        onClick = {},
                    )
                } else {
                    presetItems.forEach { (id, name) ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(name, color = GrimoireColors.ParchmentLight, modifier = Modifier.weight(1f))
                                    Text(
                                        text = "×",
                                        color = GrimoireColors.CrimsonError,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clickable {
                                                onDeletePreset(id)
                                            }
                                            .padding(horizontal = 4.dp),
                                    )
                                }
                            },
                            onClick = {
                                onApplyPreset(id)
                                presetMenu = false
                            },
                        )
                    }
                }
            }
        }

        if (hasActiveFilters) {
            TextButton(
                onClick = onResetFilters,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = LocalCampaignAccent.current.muted,
                    disabledContentColor = GrimoireColors.ParchmentDim,
                ),
            ) {
                Text(cs.resetFilters, color = LocalCampaignAccent.current.muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ToolbarDropdownChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(shape)
            .background(if (active) LocalCampaignAccent.current.container else GrimoireColors.SurfaceCard, shape)
            .border(1.dp, if (active) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronze, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) LocalCampaignAccent.current.onContainer else GrimoireColors.ParchmentLight,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActiveFilterChipRow(
    chips: List<ActiveFilterChipItem>,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        chips.forEach { chip ->
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(LocalCampaignAccent.current.container.copy(alpha = 0.85f), shape)
                    .border(1.dp, LocalCampaignAccent.current.primary.copy(alpha = 0.7f), shape)
                    .clickable(onClick = chip.onRemove)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = chip.label,
                    color = LocalCampaignAccent.current.onContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "×",
                    color = LocalCampaignAccent.current.onContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun FilterSectionBlock(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = title,
            color = LocalCampaignAccent.current.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
        content()
    }
}

@Composable
fun NumericRangeInput(
    minText: String,
    maxText: String,
    onMinChange: (String) -> Unit,
    onMaxChange: (String) -> Unit,
    minPlaceholder: String = strings.compendium.rangeFrom,
    maxPlaceholder: String = strings.compendium.rangeTo,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompactRangeField(
            value = minText,
            onValueChange = onMinChange,
            placeholder = minPlaceholder,
            modifier = Modifier.width(68.dp),
        )
        Text("–", color = GrimoireColors.ParchmentMuted, fontSize = 12.sp)
        CompactRangeField(
            value = maxText,
            onValueChange = onMaxChange,
            placeholder = maxPlaceholder,
            modifier = Modifier.width(68.dp),
        )
    }
}

@Composable
private fun CompactRangeField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(28.dp)
            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(4.dp))
            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = GrimoireColors.ParchmentDim, fontSize = 11.sp, maxLines = 1)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = GrimoireColors.ParchmentLight, fontSize = 11.sp),
            cursorBrush = SolidColor(LocalCampaignAccent.current.bright),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun SavePresetDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = strings.compendium
    var name by remember { mutableStateOf("") }
    GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 30f,
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 340.dp, max = 440.dp),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.SurfaceCard,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = cs.savePresetTitle,
                    color = LocalCampaignAccent.current.bright,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(cs.presetNameHint) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GrimoireColors.ParchmentLight,
                        unfocusedTextColor = GrimoireColors.ParchmentLight,
                        focusedBorderColor = LocalCampaignAccent.current.primary,
                        unfocusedBorderColor = GrimoireColors.BorderBronze,
                        focusedLabelColor = LocalCampaignAccent.current.primary,
                        unfocusedLabelColor = GrimoireColors.ParchmentMuted,
                        cursorColor = LocalCampaignAccent.current.bright,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.ParchmentMuted,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(strings.common.cancel, color = GrimoireColors.ParchmentMuted)
                    }
                    Button(
                        enabled = name.isNotBlank(),
                        onClick = { onSave(name.trim()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalCampaignAccent.current.primary,
                            contentColor = GrimoireColors.Background,
                            disabledContainerColor = GrimoireColors.SurfaceActive,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(
                            strings.common.save,
                            color = if (name.isNotBlank()) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                        )
                    }
                }
            }
        }
    }
}
