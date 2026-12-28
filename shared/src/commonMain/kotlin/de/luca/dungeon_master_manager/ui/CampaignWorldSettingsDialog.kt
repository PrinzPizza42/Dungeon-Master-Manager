package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.colorElement
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.parseHexColor
import de.luca.dungeon_master_manager.toHexString
import de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import kotlinx.coroutines.launch

private enum class WorldSettingsTab {
    GENERAL,
    DAMAGE_TYPES,
    SPELLS,
    ITEMS,
    ENTITIES,
}

private val ACCENT_SWATCHES = listOf(
    "Gold" to "#C69B4C",
    "Cyan" to "#00D4FF",
    "Crimson" to "#D94A4A",
    "Emerald" to "#4EB878",
    "Violet" to "#A970FF",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CampaignWorldSettingsDialog(
    initialSettings: WorldSettings,
    onSave: (WorldSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val ws = strings.world
    val appSettings by AppSettingsRepository.settings.collectAsState()
    val scope = rememberCoroutineScope()

    var draft by remember(initialSettings) { mutableStateOf(initialSettings) }
    var activeTab by remember { mutableStateOf(WorldSettingsTab.GENERAL) }
    var showSavePresetPrompt by remember { mutableStateOf(false) }

    val previewAccentColor = draft.accentColorHex?.let { parseHexColor(it) }

    GrimoireTheme(accentColor = previewAccentColor) {
    val accent = LocalCampaignAccent.current
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = GrimoireColors.ParchmentLight,
        unfocusedTextColor = GrimoireColors.ParchmentLight,
        focusedBorderColor = accent.primary,
        unfocusedBorderColor = GrimoireColors.BorderBronze,
        focusedLabelColor = accent.primary,
        unfocusedLabelColor = GrimoireColors.ParchmentMuted,
        cursorColor = accent.bright,
        focusedContainerColor = GrimoireColors.SurfaceLow,
        unfocusedContainerColor = GrimoireColors.SurfaceLow,
    )

    GrimoireModalOverlay(onDismissRequest = onDismiss, zIndex = 15f) {
        Surface(
            modifier = Modifier
                .widthIn(min = 700.dp, max = 940.dp)
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.88f)
                .shadow(24.dp, RoundedCornerShape(10.dp)),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = ws.dialogTitle,
                        color = LocalCampaignAccent.current.bright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))

                    var presetMenu by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(
                            onClick = { presetMenu = true },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = GrimoireColors.ParchmentLight,
                                disabledContentColor = GrimoireColors.ParchmentDim,
                            ),
                            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                        ) {
                            Text("${ws.preset}: ${draft.presetId} ▾", color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
                        }
                        DropdownMenu(
                            expanded = presetMenu,
                            onDismissRequest = { presetMenu = false },
                            modifier = Modifier.background(GrimoireColors.SurfaceCard),
                        ) {
                            WorldPresets.ALL_BUILT_IN.forEach { (label, factory) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = GrimoireColors.ParchmentLight) },
                                    onClick = {
                                        draft = factory()
                                        presetMenu = false
                                    },
                                )
                            }
                            if (appSettings.savedWorldPresets.isNotEmpty()) {
                                HorizontalDivider(color = GrimoireColors.BorderBronzeSubtle)
                                appSettings.savedWorldPresets.forEach { saved ->
                                    DropdownMenuItem(
                                        text = { Text("★ ${saved.name}", color = LocalCampaignAccent.current.bright) },
                                        onClick = {
                                            draft = saved.settings
                                            presetMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = { showSavePresetPrompt = true },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = LocalCampaignAccent.current.primary,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(ws.saveAsPreset, color = LocalCampaignAccent.current.primary, fontSize = 12.sp)
                    }
                }

                // Tabs
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        WorldSettingsTab.GENERAL to ws.tabGeneral,
                        WorldSettingsTab.DAMAGE_TYPES to ws.tabDamageTypes,
                        WorldSettingsTab.SPELLS to ws.tabSpells,
                        WorldSettingsTab.ITEMS to ws.tabItems,
                        WorldSettingsTab.ENTITIES to ws.tabEntities,
                    ).forEach { (tab, label) ->
                        WorldTabChip(label, activeTab == tab) { activeTab = tab }
                    }
                }
                GrimoireDivider()

                // Tab Body
                val scrollState = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(scrollState, enabled = smoothScroll)
                            .verticalScroll(scrollState)
                            .padding(end = 14.dp, top = 4.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (activeTab) {
                            WorldSettingsTab.GENERAL -> {
                                Text(ws.accentColor, color = LocalCampaignAccent.current.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ACCENT_SWATCHES.forEach { (name, hex) ->
                                        val col = parseHexColor(hex) ?: LocalCampaignAccent.current.primary
                                        val selected = draft.accentColorHex.equals(hex, ignoreCase = true) ||
                                            (draft.accentColorHex == null && hex == "#C69B4C")
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (selected) GrimoireColors.SurfaceActive else GrimoireColors.SurfaceCard)
                                                .border(1.dp, if (selected) col else GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                                .clickable { draft = draft.copy(accentColorHex = hex) }
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Box(Modifier.size(14.dp).background(col, CircleShape))
                                            Text(name, color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
                                        }
                                    }
                                    TextButton(
                                        onClick = { draft = draft.copy(accentColorHex = null) },
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = GrimoireColors.ParchmentMuted,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text(ws.resetAccent, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                                    }
                                }
                                colorElement(
                                    currentColor = draft.accentColorHex?.let(::parseHexColor) ?: LocalCampaignAccent.current.primary,
                                    label = ws.customAccentPicker,
                                    onClick = { chosen -> draft = draft.copy(accentColorHex = chosen.toHexString()) },
                                )

                                GrimoireDivider()
                                Text(ws.units, color = LocalCampaignAccent.current.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedTextField(
                                        value = draft.weightUnit,
                                        onValueChange = { draft = draft.copy(weightUnit = it) },
                                        label = { Text(ws.weightUnit) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(120.dp),
                                    )
                                    OutlinedTextField(
                                        value = draft.distanceUnit,
                                        onValueChange = { draft = draft.copy(distanceUnit = it) },
                                        label = { Text(ws.distanceUnit) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(120.dp),
                                    )
                                }

                                GrimoireDivider()
                                Text(ws.enabledGlobalPacks, color = LocalCampaignAccent.current.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                listOf(
                                    WorldPresets.PACK_DND5E to "D&D 5e",
                                    WorldPresets.PACK_CYBERPUNK to "Cyberpunk / Sci-Fi",
                                    WorldPresets.PACK_UNIVERSAL to "Universal",
                                ).forEach { (packId, label) ->
                                    val checked = packId in draft.enabledGlobalPacks
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable {
                                            val next = if (checked) draft.enabledGlobalPacks - packId else draft.enabledGlobalPacks + packId
                                            draft = draft.copy(enabledGlobalPacks = next)
                                        },
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = {
                                                val next = if (it) draft.enabledGlobalPacks + packId else draft.enabledGlobalPacks - packId
                                                draft = draft.copy(enabledGlobalPacks = next)
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = LocalCampaignAccent.current.primary,
                                                uncheckedColor = GrimoireColors.BorderBronze,
                                                checkmarkColor = GrimoireColors.Background,
                                            ),
                                        )
                                        Text(label, color = GrimoireColors.ParchmentLight, fontSize = 13.sp)
                                    }
                                }
                            }

                            WorldSettingsTab.DAMAGE_TYPES -> {
                                var newName by remember { mutableStateOf("") }
                                var newGlyph by remember { mutableStateOf("◆") }
                                var newColor by remember { mutableStateOf(Color(0xFFC69B4C)) }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    OutlinedTextField(
                                        value = newName,
                                        onValueChange = { newName = it },
                                        label = { Text(ws.addNameHint) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = newGlyph,
                                        onValueChange = { newGlyph = it.take(2) },
                                        label = { Text("Icon") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(70.dp),
                                    )
                                    colorElement(currentColor = newColor, label = "", onClick = { newColor = it })
                                    Button(
                                        enabled = newName.isNotBlank(),
                                        onClick = {
                                            val id = newName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                                            draft = draft.copy(
                                                damageTypes = draft.damageTypes + DamageTypeDef(
                                                    id = id,
                                                    name = newName.trim(),
                                                    glyph = newGlyph.ifBlank { "◆" },
                                                    colorHex = newColor.toHexString(),
                                                )
                                            )
                                            newName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = LocalCampaignAccent.current.primary,
                                            contentColor = GrimoireColors.Background,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newName.isNotBlank()) GrimoireColors.Background else GrimoireColors.ParchmentDim)
                                    }
                                }

                                draft.damageTypes.forEachIndexed { idx, dt ->
                                    val dotColor = parseHexColor(dt.colorHex) ?: LocalCampaignAccent.current.primary
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(
                                            checked = dt.enabled,
                                            onCheckedChange = { enabled ->
                                                draft = draft.copy(
                                                    damageTypes = draft.damageTypes.toMutableList().also { it[idx] = dt.copy(enabled = enabled) }
                                                )
                                            },
                                        )
                                        Box(Modifier.size(12.dp).background(dotColor, CircleShape))
                                        Text("${dt.glyph} ${dt.name}", color = GrimoireColors.ParchmentLight, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                        Text(dt.colorHex, color = GrimoireColors.ParchmentDim, fontSize = 11.sp)
                                        if (dt.builtIn == null) {
                                            TextButton(
                                                onClick = {
                                                    draft = draft.copy(
                                                        damageTypes = draft.damageTypes.toMutableList().also { it.removeAt(idx) }
                                                    )
                                                },
                                                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError),
                                            ) {
                                                Text("×", color = GrimoireColors.CrimsonError)
                                            }
                                        }
                                    }
                                }
                            }

                            WorldSettingsTab.SPELLS -> {
                                val sys = draft.spellSystem
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = sys.menuLabel.orEmpty(),
                                        onValueChange = { draft = draft.copy(spellSystem = sys.copy(menuLabel = it.ifBlank { null })) },
                                        label = { Text(ws.spellMenuLabel) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = sys.minLevel.toString(),
                                        onValueChange = { v -> v.toIntOrNull()?.let { draft = draft.copy(spellSystem = sys.copy(minLevel = it)) } },
                                        label = { Text("Min") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(80.dp),
                                    )
                                    OutlinedTextField(
                                        value = sys.maxLevel.toString(),
                                        onValueChange = { v -> v.toIntOrNull()?.let { draft = draft.copy(spellSystem = sys.copy(maxLevel = it)) } },
                                        label = { Text("Max") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(80.dp),
                                    )
                                }
                                var newSchoolName by remember { mutableStateOf("") }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newSchoolName,
                                        onValueChange = { newSchoolName = it },
                                        label = { Text(ws.addNameHint) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        enabled = newSchoolName.isNotBlank(),
                                        onClick = {
                                            val id = newSchoolName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                                            draft = draft.copy(spellSystem = sys.copy(schools = sys.schools + SpellSchoolDef(id, newSchoolName.trim())))
                                            newSchoolName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = LocalCampaignAccent.current.primary,
                                            contentColor = GrimoireColors.Background,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newSchoolName.isNotBlank()) GrimoireColors.Background else GrimoireColors.ParchmentDim)
                                    }
                                }
                                sys.schools.forEachIndexed { idx, sc ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = sc.enabled,
                                            onCheckedChange = { enabled ->
                                                draft = draft.copy(
                                                    spellSystem = sys.copy(schools = sys.schools.toMutableList().also { it[idx] = sc.copy(enabled = enabled) })
                                                )
                                            },
                                        )
                                        Text(sc.name, color = GrimoireColors.ParchmentLight, modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            WorldSettingsTab.ITEMS -> {
                                Text(ws.currencies, color = LocalCampaignAccent.current.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                draft.currencies.forEachIndexed { idx, cur ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text("${cur.name} (${cur.shortLabel})", color = GrimoireColors.ParchmentLight, modifier = Modifier.weight(1f))
                                        Text("×${cur.baseUnitMultiplier}", color = GrimoireColors.ParchmentDim, fontSize = 11.sp)
                                    }
                                }
                                GrimoireDivider()
                                Text(ws.itemCategories, color = LocalCampaignAccent.current.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                draft.itemCategories.forEachIndexed { idx, cat ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = cat.enabled,
                                            onCheckedChange = { enabled ->
                                                draft = draft.copy(
                                                    itemCategories = draft.itemCategories.toMutableList().also { it[idx] = cat.copy(enabled = enabled) }
                                                )
                                            },
                                        )
                                        Text("${cat.icon} ${cat.name}", color = GrimoireColors.ParchmentLight)
                                    }
                                }
                            }

                            WorldSettingsTab.ENTITIES -> {
                                var newEntityType by remember { mutableStateOf("") }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newEntityType,
                                        onValueChange = { newEntityType = it },
                                        label = { Text(ws.addNameHint) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        enabled = newEntityType.isNotBlank(),
                                        onClick = {
                                            val t = newEntityType.trim()
                                            draft = draft.copy(entityTypes = draft.entityTypes + EntityTypeDef(t, t, enabled = true, builtIn = false))
                                            newEntityType = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = LocalCampaignAccent.current.primary,
                                            contentColor = GrimoireColors.Background,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newEntityType.isNotBlank()) GrimoireColors.Background else GrimoireColors.ParchmentDim)
                                    }
                                }
                                draft.entityTypes.forEachIndexed { idx, et ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = et.enabled,
                                            onCheckedChange = { enabled ->
                                                draft = draft.copy(
                                                    entityTypes = draft.entityTypes.toMutableList().also { it[idx] = et.copy(enabled = enabled) }
                                                )
                                            },
                                        )
                                        Text(et.name, color = GrimoireColors.ParchmentLight, modifier = Modifier.weight(1f))
                                        if (!et.builtIn) {
                                            TextButton(
                                                onClick = {
                                                    draft = draft.copy(
                                                        entityTypes = draft.entityTypes.toMutableList().also { it.removeAt(idx) }
                                                    )
                                                },
                                                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError),
                                            ) {
                                                Text("×", color = GrimoireColors.CrimsonError)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(scrollState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }

                GrimoireDivider()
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
                        onClick = { onSave(draft) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent.primary,
                            contentColor = accent.onPrimary,
                            disabledContainerColor = GrimoireColors.SurfaceActive,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(strings.common.save, color = accent.onPrimary)
                    }
                }
            }
        }
    }

    if (showSavePresetPrompt) {
        de.luca.dungeon_master_manager.ui.compendium.SavePresetDialog(
            onSave = { presetName ->
                scope.launch { AppSettingsRepository.saveWorldPreset(presetName, draft) }
                showSavePresetPrompt = false
            },
            onDismiss = { showSavePresetPrompt = false },
        )
    }
    }
}

@Composable
private fun WorldTabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val accent = LocalCampaignAccent.current
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) accent.container else GrimoireColors.SurfaceCard, shape)
            .border(1.dp, if (selected) accent.primary else GrimoireColors.BorderBronze, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = if (selected) accent.onContainer else GrimoireColors.ParchmentMuted,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
