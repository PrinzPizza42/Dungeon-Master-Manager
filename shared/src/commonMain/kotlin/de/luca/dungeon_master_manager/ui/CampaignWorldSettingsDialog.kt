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
    CURRENCIES,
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
                        WorldSettingsTab.CURRENCIES to ws.tabCurrencies,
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

                            WorldSettingsTab.CURRENCIES -> {
                                CurrenciesAndUnitsTab(
                                    draft = draft,
                                    onDraftChange = { draft = it },
                                    fieldColors = fieldColors,
                                )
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
                                        OutlinedTextField(
                                            value = dt.glyph,
                                            onValueChange = { g ->
                                                draft = draft.copy(
                                                    damageTypes = draft.damageTypes.toMutableList().also { it[idx] = dt.copy(glyph = g.take(2)) }
                                                )
                                            },
                                            singleLine = true,
                                            colors = fieldColors,
                                            modifier = Modifier.width(56.dp),
                                        )
                                        OutlinedTextField(
                                            value = dt.name,
                                            onValueChange = { n ->
                                                draft = draft.copy(
                                                    damageTypes = draft.damageTypes.toMutableList().also { it[idx] = dt.copy(name = n) }
                                                )
                                            },
                                            singleLine = true,
                                            colors = fieldColors,
                                            modifier = Modifier.weight(1f),
                                        )
                                        colorElement(
                                            currentColor = dotColor,
                                            label = "",
                                            onClick = { chosen ->
                                                draft = draft.copy(
                                                    damageTypes = draft.damageTypes.toMutableList().also { it[idx] = dt.copy(colorHex = chosen.toHexString()) }
                                                )
                                            },
                                        )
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
                                OutlinedTextField(
                                    value = sys.zeroLevelLabel.orEmpty(),
                                    onValueChange = { draft = draft.copy(spellSystem = sys.copy(zeroLevelLabel = it.ifBlank { null })) },
                                    label = { Text(ws.zeroLevelLabel) },
                                    singleLine = true,
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                // Default classes chip editor
                                Text(ws.defaultClasses, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    sys.defaultClasses.forEach { cls ->
                                        Row(
                                            modifier = Modifier
                                                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(14.dp))
                                                .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(14.dp))
                                                .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(cls, color = GrimoireColors.ParchmentLight, fontSize = 11.sp)
                                            Text(
                                                "×",
                                                color = GrimoireColors.CrimsonError,
                                                fontSize = 12.sp,
                                                modifier = Modifier.clickable {
                                                    draft = draft.copy(spellSystem = sys.copy(defaultClasses = sys.defaultClasses - cls))
                                                }.padding(horizontal = 4.dp),
                                            )
                                        }
                                    }
                                }
                                var newClassName by remember { mutableStateOf("") }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newClassName,
                                        onValueChange = { newClassName = it },
                                        label = { Text(ws.defaultClasses) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        enabled = newClassName.isNotBlank(),
                                        onClick = {
                                            val trimmed = newClassName.trim()
                                            if (trimmed.isNotEmpty() && sys.defaultClasses.none { it.equals(trimmed, ignoreCase = true) }) {
                                                draft = draft.copy(spellSystem = sys.copy(defaultClasses = sys.defaultClasses + trimmed))
                                            }
                                            newClassName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent.primary,
                                            contentColor = accent.onPrimary,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newClassName.isNotBlank()) accent.onPrimary else GrimoireColors.ParchmentDim)
                                    }
                                }

                                GrimoireDivider()
                                var newSchoolName by remember { mutableStateOf("") }
                                var newSchoolColor by remember { mutableStateOf(Color(0xFFC69B4C)) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newSchoolName,
                                        onValueChange = { newSchoolName = it },
                                        label = { Text(ws.addNameHint) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    colorElement(currentColor = newSchoolColor, label = "", onClick = { newSchoolColor = it })
                                    Button(
                                        enabled = newSchoolName.isNotBlank(),
                                        onClick = {
                                            val id = newSchoolName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                                            draft = draft.copy(
                                                spellSystem = sys.copy(
                                                    schools = sys.schools + SpellSchoolDef(id, newSchoolName.trim(), colorHex = newSchoolColor.toHexString())
                                                )
                                            )
                                            newSchoolName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent.primary,
                                            contentColor = accent.onPrimary,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newSchoolName.isNotBlank()) accent.onPrimary else GrimoireColors.ParchmentDim)
                                    }
                                }
                                sys.schools.forEachIndexed { idx, sc ->
                                    val scColor = parseHexColor(sc.colorHex) ?: accent.primary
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
                                            checked = sc.enabled,
                                            onCheckedChange = { enabled ->
                                                draft = draft.copy(
                                                    spellSystem = sys.copy(schools = sys.schools.toMutableList().also { it[idx] = sc.copy(enabled = enabled) })
                                                )
                                            },
                                        )
                                        OutlinedTextField(
                                            value = sc.name,
                                            onValueChange = { n ->
                                                draft = draft.copy(
                                                    spellSystem = sys.copy(schools = sys.schools.toMutableList().also { it[idx] = sc.copy(name = n) })
                                                )
                                            },
                                            singleLine = true,
                                            colors = fieldColors,
                                            modifier = Modifier.weight(1f),
                                        )
                                        colorElement(
                                            currentColor = scColor,
                                            label = "",
                                            onClick = { chosen ->
                                                draft = draft.copy(
                                                    spellSystem = sys.copy(schools = sys.schools.toMutableList().also { it[idx] = sc.copy(colorHex = chosen.toHexString()) })
                                                )
                                            },
                                        )
                                        if (sc.builtIn == null) {
                                            TextButton(
                                                onClick = {
                                                    draft = draft.copy(
                                                        spellSystem = sys.copy(schools = sys.schools.toMutableList().also { it.removeAt(idx) })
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

                            WorldSettingsTab.ITEMS -> {
                                // Item Categories
                                Text(ws.itemCategories, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                var newCatName by remember { mutableStateOf("") }
                                var newCatIcon by remember { mutableStateOf("◆") }
                                var newCatColor by remember { mutableStateOf(Color(0xFFC69B4C)) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newCatName,
                                        onValueChange = { newCatName = it },
                                        label = { Text(ws.addNameHint) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = newCatIcon,
                                        onValueChange = { newCatIcon = it.take(2) },
                                        label = { Text("Icon") },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.width(66.dp),
                                    )
                                    colorElement(currentColor = newCatColor, label = "", onClick = { newCatColor = it })
                                    Button(
                                        enabled = newCatName.isNotBlank(),
                                        onClick = {
                                            val id = newCatName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                                            draft = draft.copy(
                                                itemCategories = draft.itemCategories + ItemCategoryDef(
                                                    id = id,
                                                    name = newCatName.trim(),
                                                    icon = newCatIcon.ifBlank { "◆" },
                                                    colorHex = newCatColor.toHexString(),
                                                )
                                            )
                                            newCatName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent.primary,
                                            contentColor = accent.onPrimary,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newCatName.isNotBlank()) accent.onPrimary else GrimoireColors.ParchmentDim)
                                    }
                                }
                                draft.itemCategories.forEachIndexed { idx, cat ->
                                    val catColor = parseHexColor(cat.colorHex) ?: accent.primary
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Checkbox(
                                                checked = cat.enabled,
                                                onCheckedChange = { enabled ->
                                                    draft = draft.copy(
                                                        itemCategories = draft.itemCategories.toMutableList().also { it[idx] = cat.copy(enabled = enabled) }
                                                    )
                                                },
                                            )
                                            OutlinedTextField(
                                                value = cat.icon,
                                                onValueChange = { ic ->
                                                    draft = draft.copy(
                                                        itemCategories = draft.itemCategories.toMutableList().also { it[idx] = cat.copy(icon = ic.take(2)) }
                                                    )
                                                },
                                                singleLine = true,
                                                colors = fieldColors,
                                                modifier = Modifier.width(56.dp),
                                            )
                                            OutlinedTextField(
                                                value = cat.name,
                                                onValueChange = { n ->
                                                    draft = draft.copy(
                                                        itemCategories = draft.itemCategories.toMutableList().also { it[idx] = cat.copy(name = n) }
                                                    )
                                                },
                                                singleLine = true,
                                                colors = fieldColors,
                                                modifier = Modifier.weight(1f),
                                            )
                                            colorElement(
                                                currentColor = catColor,
                                                label = "",
                                                onClick = { chosen ->
                                                    draft = draft.copy(
                                                        itemCategories = draft.itemCategories.toMutableList().also { it[idx] = cat.copy(colorHex = chosen.toHexString()) }
                                                    )
                                                },
                                            )
                                            if (cat.builtIn == null) {
                                                TextButton(
                                                    onClick = {
                                                        draft = draft.copy(
                                                            itemCategories = draft.itemCategories.toMutableList().also { it.removeAt(idx) }
                                                        )
                                                    },
                                                    colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError),
                                                ) {
                                                    Text("×", color = GrimoireColors.CrimsonError)
                                                }
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.padding(start = 42.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.clickable {
                                                    draft = draft.copy(
                                                        itemCategories = draft.itemCategories.toMutableList().also {
                                                            it[idx] = cat.copy(defaultHasWeaponStats = !cat.defaultHasWeaponStats)
                                                        }
                                                    )
                                                },
                                            ) {
                                                Checkbox(
                                                    checked = cat.defaultHasWeaponStats,
                                                    onCheckedChange = { checked ->
                                                        draft = draft.copy(
                                                            itemCategories = draft.itemCategories.toMutableList().also {
                                                                it[idx] = cat.copy(defaultHasWeaponStats = checked)
                                                            }
                                                        )
                                                    },
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(ws.hasWeaponStats, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.clickable {
                                                    draft = draft.copy(
                                                        itemCategories = draft.itemCategories.toMutableList().also {
                                                            it[idx] = cat.copy(defaultHasArmorStats = !cat.defaultHasArmorStats)
                                                        }
                                                    )
                                                },
                                            ) {
                                                Checkbox(
                                                    checked = cat.defaultHasArmorStats,
                                                    onCheckedChange = { checked ->
                                                        draft = draft.copy(
                                                            itemCategories = draft.itemCategories.toMutableList().also {
                                                                it[idx] = cat.copy(defaultHasArmorStats = checked)
                                                            }
                                                        )
                                                    },
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(ws.hasArmorStats, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }

                                // Item Rarities
                                GrimoireDivider()
                                Text(ws.itemRarities, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                var newRarityName by remember { mutableStateOf("") }
                                var newRarityColor by remember { mutableStateOf(Color(0xFFA970FF)) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newRarityName,
                                        onValueChange = { newRarityName = it },
                                        label = { Text(ws.addNameHint) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    colorElement(currentColor = newRarityColor, label = "", onClick = { newRarityColor = it })
                                    Button(
                                        enabled = newRarityName.isNotBlank(),
                                        onClick = {
                                            val id = newRarityName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                                            val nextOrder = (draft.itemRarities.maxOfOrNull { it.order } ?: -1) + 1
                                            draft = draft.copy(
                                                itemRarities = draft.itemRarities + ItemRarityDef(
                                                    id = id,
                                                    name = newRarityName.trim(),
                                                    colorHex = newRarityColor.toHexString(),
                                                    order = nextOrder,
                                                )
                                            )
                                            newRarityName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent.primary,
                                            contentColor = accent.onPrimary,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newRarityName.isNotBlank()) accent.onPrimary else GrimoireColors.ParchmentDim)
                                    }
                                }
                                val sortedRarities = draft.itemRarities.sortedBy { it.order }
                                sortedRarities.forEachIndexed { idx, rar ->
                                    val rColor = parseHexColor(rar.colorHex) ?: GrimoireColors.ParchmentMuted
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Column {
                                            Text(
                                                "↑",
                                                color = if (idx > 0) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim.copy(alpha = 0.4f),
                                                fontSize = 11.sp,
                                                modifier = Modifier.clickable(enabled = idx > 0) {
                                                    val list = sortedRarities.toMutableList()
                                                    val item = list.removeAt(idx)
                                                    list.add(idx - 1, item)
                                                    draft = draft.copy(itemRarities = list.mapIndexed { i, r -> r.copy(order = i) })
                                                }.padding(horizontal = 4.dp),
                                            )
                                            Text(
                                                "↓",
                                                color = if (idx < sortedRarities.lastIndex) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim.copy(alpha = 0.4f),
                                                fontSize = 11.sp,
                                                modifier = Modifier.clickable(enabled = idx < sortedRarities.lastIndex) {
                                                    val list = sortedRarities.toMutableList()
                                                    val item = list.removeAt(idx)
                                                    list.add(idx + 1, item)
                                                    draft = draft.copy(itemRarities = list.mapIndexed { i, r -> r.copy(order = i) })
                                                }.padding(horizontal = 4.dp),
                                            )
                                        }
                                        Checkbox(
                                            checked = rar.enabled,
                                            onCheckedChange = { enabled ->
                                                draft = draft.copy(
                                                    itemRarities = sortedRarities.toMutableList().also { it[idx] = rar.copy(enabled = enabled) }
                                                )
                                            },
                                        )
                                        OutlinedTextField(
                                            value = rar.name,
                                            onValueChange = { n ->
                                                draft = draft.copy(
                                                    itemRarities = sortedRarities.toMutableList().also { it[idx] = rar.copy(name = n) }
                                                )
                                            },
                                            singleLine = true,
                                            colors = fieldColors,
                                            modifier = Modifier.weight(1f),
                                        )
                                        colorElement(
                                            currentColor = rColor,
                                            label = "",
                                            onClick = { chosen ->
                                                draft = draft.copy(
                                                    itemRarities = sortedRarities.toMutableList().also { it[idx] = rar.copy(colorHex = chosen.toHexString()) }
                                                )
                                            },
                                        )
                                        if (rar.builtIn == null) {
                                            TextButton(
                                                onClick = {
                                                    draft = draft.copy(
                                                        itemRarities = sortedRarities.toMutableList().also { it.removeAt(idx) }
                                                            .mapIndexed { i, r -> r.copy(order = i) }
                                                    )
                                                },
                                                colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError),
                                            ) {
                                                Text("×", color = GrimoireColors.CrimsonError)
                                            }
                                        }
                                    }
                                }

                                // Weapon Properties chip editor
                                GrimoireDivider()
                                Text(ws.weaponProperties, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    draft.weaponProperties.forEach { prop ->
                                        Row(
                                            modifier = Modifier
                                                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(14.dp))
                                                .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(14.dp))
                                                .padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(prop, color = GrimoireColors.ParchmentLight, fontSize = 11.sp)
                                            Text(
                                                "×",
                                                color = GrimoireColors.CrimsonError,
                                                fontSize = 12.sp,
                                                modifier = Modifier.clickable {
                                                    draft = draft.copy(weaponProperties = draft.weaponProperties - prop)
                                                }.padding(horizontal = 4.dp),
                                            )
                                        }
                                    }
                                }
                                var newPropName by remember { mutableStateOf("") }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = newPropName,
                                        onValueChange = { newPropName = it },
                                        label = { Text(ws.weaponProperties) },
                                        singleLine = true,
                                        colors = fieldColors,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        enabled = newPropName.isNotBlank(),
                                        onClick = {
                                            val trimmed = newPropName.trim()
                                            if (trimmed.isNotEmpty() && draft.weaponProperties.none { it.equals(trimmed, ignoreCase = true) }) {
                                                draft = draft.copy(weaponProperties = draft.weaponProperties + trimmed)
                                            }
                                            newPropName = ""
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent.primary,
                                            contentColor = accent.onPrimary,
                                            disabledContainerColor = GrimoireColors.SurfaceActive,
                                            disabledContentColor = GrimoireColors.ParchmentDim,
                                        ),
                                    ) {
                                        Text("+", color = if (newPropName.isNotBlank()) accent.onPrimary else GrimoireColors.ParchmentDim)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrenciesAndUnitsTab(
    draft: WorldSettings,
    onDraftChange: (WorldSettings) -> Unit,
    fieldColors: TextFieldColors,
) {
    val ws = strings.world
    val accent = LocalCampaignAccent.current
    var relativeMode by remember { mutableStateOf(true) }
    var presetMenuOpen by remember { mutableStateOf(false) }

    // Header row: presets + conversion input mode toggle
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(ws.currencies, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Spacer(Modifier.weight(1f))

        WorldTabChip(ws.currencyModeRelative, relativeMode) { relativeMode = true }
        WorldTabChip(ws.currencyModeDirect, !relativeMode) { relativeMode = false }

        Box {
            OutlinedButton(
                onClick = { presetMenuOpen = true },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = GrimoireColors.ParchmentLight,
                    disabledContentColor = GrimoireColors.ParchmentDim,
                ),
                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text("${ws.currencyPresets} ▾", color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
            }
            DropdownMenu(
                expanded = presetMenuOpen,
                onDismissRequest = { presetMenuOpen = false },
                modifier = Modifier.background(GrimoireColors.SurfaceCard),
            ) {
                CurrencyPresets.ALL.forEach { (label, list) ->
                    DropdownMenuItem(
                        text = { Text(label, color = GrimoireColors.ParchmentLight) },
                        onClick = {
                            onDraftChange(
                                draft.copy(
                                    currencies = list,
                                    defaultCurrencyId = list.firstOrNull { it.id == "GP" }?.id ?: list.firstOrNull()?.id,
                                )
                            )
                            presetMenuOpen = false
                        },
                    )
                }
            }
        }
    }

    val resolvedDefaultId = draft.resolvedDefaultCurrencyId()
    val baseId = draft.currencies.minByOrNull { kotlin.math.abs(it.baseUnitMultiplier - 1.0) }?.id

    // Editable currency list
    draft.currencies.forEachIndexed { idx, cur ->
        val isBase = cur.id == baseId
        val isDefault = cur.id.equals(resolvedDefaultId, ignoreCase = true)
        val prevCur = if (idx > 0) draft.currencies[idx - 1] else null

        val displayedFactor = remember(cur.baseUnitMultiplier, prevCur?.baseUnitMultiplier, relativeMode) {
            val raw = if (relativeMode && prevCur != null) {
                cur.baseUnitMultiplier / prevCur.baseUnitMultiplier.coerceAtLeast(0.0001)
            } else {
                cur.baseUnitMultiplier
            }
            if (raw % 1.0 == 0.0) raw.toLong().toString() else "%.4f".format(java.util.Locale.US, raw).trimEnd('0').trimEnd('.')
        }
        var factorText by remember(cur.id, relativeMode, displayedFactor) { mutableStateOf(displayedFactor) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                .border(1.dp, if (isDefault) accent.border else GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Reorder up/down
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Text(
                        text = "↑",
                        color = if (idx > 0) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim.copy(alpha = 0.4f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clickable(enabled = idx > 0) {
                                val next = draft.currencies.toMutableList()
                                val item = next.removeAt(idx)
                                next.add(idx - 1, item)
                                onDraftChange(draft.copy(currencies = next))
                            }
                            .padding(horizontal = 4.dp),
                    )
                    Text(
                        text = "↓",
                        color = if (idx < draft.currencies.lastIndex) GrimoireColors.ParchmentMuted else GrimoireColors.ParchmentDim.copy(alpha = 0.4f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clickable(enabled = idx < draft.currencies.lastIndex) {
                                val next = draft.currencies.toMutableList()
                                val item = next.removeAt(idx)
                                next.add(idx + 1, item)
                                onDraftChange(draft.copy(currencies = next))
                            }
                            .padding(horizontal = 4.dp),
                    )
                }

                // Base (1x) radio
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        val factor = cur.baseUnitMultiplier.coerceAtLeast(0.0001)
                        val normalized = draft.currencies.map { c ->
                            c.copy(baseUnitMultiplier = (c.baseUnitMultiplier / factor).coerceAtLeast(0.0001))
                        }
                        onDraftChange(draft.copy(currencies = normalized))
                    },
                ) {
                    RadioButton(
                        selected = isBase,
                        onClick = {
                            val factor = cur.baseUnitMultiplier.coerceAtLeast(0.0001)
                            val normalized = draft.currencies.map { c ->
                                c.copy(baseUnitMultiplier = (c.baseUnitMultiplier / factor).coerceAtLeast(0.0001))
                            }
                            onDraftChange(draft.copy(currencies = normalized))
                        },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = accent.primary,
                            unselectedColor = GrimoireColors.BorderBronze,
                        ),
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(ws.currencyBase, color = if (isBase) accent.bright else GrimoireColors.ParchmentDim, fontSize = 10.sp)
                }

                // Name
                OutlinedTextField(
                    value = cur.name,
                    onValueChange = { v ->
                        val next = draft.currencies.toMutableList()
                        next[idx] = cur.copy(name = v)
                        onDraftChange(draft.copy(currencies = next))
                    },
                    label = { Text(ws.currencyName, fontSize = 10.sp) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1.2f),
                )

                // Short label
                OutlinedTextField(
                    value = cur.shortLabel,
                    onValueChange = { v ->
                        val next = draft.currencies.toMutableList()
                        next[idx] = cur.copy(shortLabel = v.take(6))
                        onDraftChange(draft.copy(currencies = next))
                    },
                    label = { Text(ws.currencyShort, fontSize = 10.sp) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.width(86.dp),
                )

                // Conversion factor
                if (relativeMode && prevCur != null) {
                    Text("1 ${cur.shortLabel} =", color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                    OutlinedTextField(
                        value = factorText,
                        onValueChange = { raw ->
                            factorText = raw
                            val parsed = raw.replace(',', '.').toDoubleOrNull()
                            if (parsed != null && parsed >= 0.0001) {
                                val next = draft.currencies.toMutableList()
                                next[idx] = cur.copy(
                                    baseUnitMultiplier = (prevCur.baseUnitMultiplier * parsed).coerceAtLeast(0.0001)
                                )
                                onDraftChange(draft.copy(currencies = next))
                            }
                        },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.width(82.dp),
                    )
                    Text(prevCur.shortLabel, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                } else {
                    OutlinedTextField(
                        value = factorText,
                        onValueChange = { raw ->
                            factorText = raw
                            val parsed = raw.replace(',', '.').toDoubleOrNull()
                            if (parsed != null && parsed >= 0.0001) {
                                val next = draft.currencies.toMutableList()
                                next[idx] = cur.copy(baseUnitMultiplier = parsed)
                                onDraftChange(draft.copy(currencies = next))
                            }
                        },
                        label = { Text("×", fontSize = 10.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.width(92.dp),
                    )
                }

                // Default currency star
                TextButton(
                    onClick = { onDraftChange(draft.copy(defaultCurrencyId = cur.id)) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (isDefault) accent.bright else GrimoireColors.ParchmentDim,
                    ),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (isDefault) "★" else "☆",
                        color = if (isDefault) accent.bright else GrimoireColors.ParchmentDim,
                        fontSize = 15.sp,
                    )
                }

                // Delete (guarded >= 1)
                TextButton(
                    enabled = draft.currencies.size > 1,
                    onClick = {
                        val next = draft.currencies.toMutableList().also { it.removeAt(idx) }
                        val nextDefault = if (draft.defaultCurrencyId == cur.id) next.firstOrNull()?.id else draft.defaultCurrencyId
                        onDraftChange(draft.copy(currencies = next, defaultCurrencyId = nextDefault))
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = GrimoireColors.CrimsonError,
                        disabledContentColor = GrimoireColors.ParchmentDim.copy(alpha = 0.4f),
                    ),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        "×",
                        color = if (draft.currencies.size > 1) GrimoireColors.CrimsonError else GrimoireColors.ParchmentDim.copy(alpha = 0.4f),
                    )
                }
            }

            // Secondary compact row: decimals toggle + default badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 26.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable {
                        val next = draft.currencies.toMutableList()
                        next[idx] = cur.copy(allowDecimals = !cur.allowDecimals)
                        onDraftChange(draft.copy(currencies = next))
                    },
                ) {
                    Checkbox(
                        checked = cur.allowDecimals,
                        onCheckedChange = { checked ->
                            val next = draft.currencies.toMutableList()
                            next[idx] = cur.copy(allowDecimals = checked)
                            onDraftChange(draft.copy(currencies = next))
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = accent.primary,
                            uncheckedColor = GrimoireColors.BorderBronze,
                            checkmarkColor = accent.onPrimary,
                        ),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(ws.currencyAllowDecimals, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp)
                }
                if (isDefault) {
                    Text("★ ${ws.currencyDefault}", color = accent.bright, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    // Add new currency row
    var newCurName by remember { mutableStateOf("") }
    var newCurShort by remember { mutableStateOf("") }
    var newCurFactor by remember { mutableStateOf("10") }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = newCurName,
            onValueChange = { newCurName = it },
            label = { Text(ws.currencyName) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = newCurShort,
            onValueChange = { newCurShort = it.take(6) },
            label = { Text(ws.currencyShort) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.width(90.dp),
        )
        OutlinedTextField(
            value = newCurFactor,
            onValueChange = { newCurFactor = it },
            label = { Text(ws.currencyFactor) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.width(96.dp),
        )
        val canAdd = newCurName.isNotBlank() && newCurShort.isNotBlank()
        Button(
            enabled = canAdd,
            onClick = {
                val idBase = newCurShort.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_").ifBlank { "CUR" }
                val uniqueId = if (draft.currencies.none { it.id.equals(idBase, ignoreCase = true) }) {
                    idBase
                } else {
                    "${idBase}_${draft.currencies.size + 1}"
                }
                val factor = newCurFactor.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0001) ?: 1.0
                onDraftChange(
                    draft.copy(
                        currencies = draft.currencies + CurrencyDef(
                            id = uniqueId,
                            name = newCurName.trim(),
                            shortLabel = newCurShort.trim(),
                            baseUnitMultiplier = factor,
                            allowDecimals = true,
                        )
                    )
                )
                newCurName = ""
                newCurShort = ""
                newCurFactor = "10"
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = accent.primary,
                contentColor = accent.onPrimary,
                disabledContainerColor = GrimoireColors.SurfaceActive,
                disabledContentColor = GrimoireColors.ParchmentDim,
            ),
        ) {
            Text("+ ${ws.addCurrency}", color = if (canAdd) accent.onPrimary else GrimoireColors.ParchmentDim, fontSize = 12.sp)
        }
    }

    // Live Conversion Chain + Interactive Test Converter
    GrimoireDivider()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(ws.conversionChain, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(
            text = draft.formatConversionChain(strings.locale),
            color = GrimoireColors.ParchmentLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )

        var calcAmountText by remember { mutableStateOf("10") }
        var calcFromId by remember(draft.currencies) {
            mutableStateOf(draft.resolvedDefaultCurrencyId())
        }
        var calcMenuOpen by remember { mutableStateOf(false) }

        Text(ws.conversionCalculator, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = calcAmountText,
                onValueChange = { calcAmountText = it },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.width(96.dp),
            )
            Box {
                OutlinedButton(
                    onClick = { calcMenuOpen = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = GrimoireColors.ParchmentLight),
                    border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                ) {
                    val curObj = draft.currencies.firstOrNull { it.id == calcFromId } ?: draft.currencies.firstOrNull()
                    Text("${curObj?.name ?: calcFromId} (${curObj?.shortLabel ?: calcFromId}) ▾", color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
                }
                DropdownMenu(
                    expanded = calcMenuOpen,
                    onDismissRequest = { calcMenuOpen = false },
                    modifier = Modifier.background(GrimoireColors.SurfaceCard),
                ) {
                    draft.currencies.forEach { cur ->
                        DropdownMenuItem(
                            text = { Text("${cur.name} (${cur.shortLabel})", color = GrimoireColors.ParchmentLight) },
                            onClick = {
                                calcFromId = cur.id
                                calcMenuOpen = false
                            },
                        )
                    }
                }
            }
            Text("→", color = accent.bright, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            val calcAmount = calcAmountText.replace(',', '.').toDoubleOrNull() ?: 0.0
            val nf = remember(strings.locale) {
                java.text.NumberFormat.getNumberInstance(strings.locale).apply {
                    isGroupingUsed = true
                    minimumFractionDigits = 0
                    maximumFractionDigits = 2
                }
            }
            val convertedPreview = draft.currencies
                .filter { it.id != calcFromId }
                .joinToString("  ·  ") { target ->
                    val converted = draft.convertCurrency(calcAmount, calcFromId, target.id)
                    "${nf.format(converted)} ${target.shortLabel}"
                }
            Text(
                text = convertedPreview.ifBlank { "—" },
                color = GrimoireColors.ParchmentLight,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }

    // Auto-normalize cost display toggle
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable {
            onDraftChange(draft.copy(normalizeCurrencyDisplay = !draft.normalizeCurrencyDisplay))
        },
    ) {
        Checkbox(
            checked = draft.normalizeCurrencyDisplay,
            onCheckedChange = { onDraftChange(draft.copy(normalizeCurrencyDisplay = it)) },
            colors = CheckboxDefaults.colors(
                checkedColor = accent.primary,
                uncheckedColor = GrimoireColors.BorderBronze,
                checkmarkColor = accent.onPrimary,
            ),
        )
        Column {
            Text(ws.autoNormalizeCosts, color = GrimoireColors.ParchmentLight, fontSize = 13.sp)
            Text(ws.autoNormalizeCostsHint, color = GrimoireColors.ParchmentDim, fontSize = 11.sp)
        }
    }

    // Weight & Distance units
    GrimoireDivider()
    Text(ws.units, color = accent.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = draft.weightUnit,
            onValueChange = { onDraftChange(draft.copy(weightUnit = it)) },
            label = { Text(ws.weightUnit) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.width(120.dp),
        )
        OutlinedTextField(
            value = draft.distanceUnit,
            onValueChange = { onDraftChange(draft.copy(distanceUnit = it)) },
            label = { Text(ws.distanceUnit) },
            singleLine = true,
            colors = fieldColors,
            modifier = Modifier.width(120.dp),
        )
    }
}
