package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.LocalCampaignAccent
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import java.util.UUID

@Composable
fun SpellEditorDialog(
    initialSpell: SpellRecord?,
    initialIsGlobal: Boolean,
    allowScopeChange: Boolean,
    projectPath: String? = null,
    onSave: (SpellRecord, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val ss = strings.spells
    val cs = strings.compendium
    val worldSettings = de.luca.dungeon_master_manager.data.LocalWorldSettings.current
    val spellSys = worldSettings.spellSystem
    val activeSchools = remember(worldSettings) { worldSettings.activeSchools() }
    val isNew = initialSpell == null

    var name by remember { mutableStateOf(initialSpell?.name.orEmpty()) }
    var level by remember { mutableStateOf(initialSpell?.level ?: 0) }
    var school by remember { mutableStateOf(initialSpell?.school ?: SpellSchool.EVOCATION) }
    var castingTime by remember { mutableStateOf(initialSpell?.castingTime ?: "1 Aktion") }
    var range by remember { mutableStateOf(initialSpell?.range.orEmpty()) }
    var componentV by remember { mutableStateOf(initialSpell?.componentV ?: true) }
    var componentS by remember { mutableStateOf(initialSpell?.componentS ?: true) }
    var componentM by remember { mutableStateOf(initialSpell?.componentM ?: false) }
    var materialDetails by remember { mutableStateOf(initialSpell?.materialDetails.orEmpty()) }
    var duration by remember { mutableStateOf(initialSpell?.duration ?: "Unmittelbar") }
    var isConcentration by remember { mutableStateOf(initialSpell?.isConcentration ?: false) }
    var isRitual by remember { mutableStateOf(initialSpell?.isRitual ?: false) }
    var classesText by remember { mutableStateOf(initialSpell?.classes?.joinToString(", ").orEmpty()) }
    var tagsText by remember { mutableStateOf(initialSpell?.tags?.joinToString(", ").orEmpty()) }
    var attackOrSave by remember { mutableStateOf(initialSpell?.attackOrSave.orEmpty()) }
    var damageProfile by remember { mutableStateOf(initialSpell?.damageProfile ?: DamageProfile.Empty) }
    var description by remember { mutableStateOf(initialSpell?.description.orEmpty()) }
    var higherLevels by remember { mutableStateOf(initialSpell?.higherLevels.orEmpty()) }
    var source by remember { mutableStateOf(initialSpell?.source.orEmpty()) }
    var imageFilePath by remember { mutableStateOf(initialSpell?.imageFilePath) }
    var saveToGlobal by remember { mutableStateOf(initialIsGlobal) }

    var levelExpanded by remember { mutableStateOf(false) }
    var schoolExpanded by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = GrimoireColors.ParchmentLight,
        unfocusedTextColor = GrimoireColors.ParchmentLight,
        focusedBorderColor = LocalCampaignAccent.current.primary,
        unfocusedBorderColor = GrimoireColors.BorderBronze,
        focusedLabelColor = LocalCampaignAccent.current.primary,
        unfocusedLabelColor = GrimoireColors.ParchmentMuted,
        cursorColor = LocalCampaignAccent.current.bright,
        focusedContainerColor = GrimoireColors.SurfaceLow,
        unfocusedContainerColor = GrimoireColors.SurfaceLow,
    )

    de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay(
        onDismissRequest = onDismiss,
        zIndex = 20f,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(min = 600.dp, max = 820.dp)
                .fillMaxWidth(0.8f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Text(
                    text = if (isNew) ss.newSpell.removePrefix("+ ") else ss.editSpell,
                    color = LocalCampaignAccent.current.bright,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                GrimoireDivider()

                val formScrollState = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(formScrollState, enabled = smoothScroll)
                            .verticalScroll(formScrollState)
                            .padding(top = 12.dp, bottom = 12.dp, end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                    if (isNew && allowScopeChange) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("${ss.saveTarget}:", color = GrimoireColors.ParchmentMuted, fontSize = 13.sp)
                            ExportTabChip(cs.campaign, !saveToGlobal) { saveToGlobal = false }
                            ExportTabChip(cs.global, saveToGlobal) { saveToGlobal = true }
                        }
                    }

                    CompendiumImagePicker(
                        imageFilePath = imageFilePath,
                        kind = CompendiumImageKind.SPELL,
                        isGlobal = saveToGlobal,
                        projectPath = projectPath,
                        baseName = name.ifBlank { "spell" },
                        onImageChanged = { imageFilePath = it },
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text(strings.common.name) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )

                        Box {
                            OutlinedButton(
                                onClick = { levelExpanded = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = GrimoireColors.ParchmentLight,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                val lvlLabel = if (level == 0 && !spellSys.zeroLevelLabel.isNullOrBlank()) spellSys.zeroLevelLabel else ss.levelLabel(level)
                                Text(lvlLabel, color = GrimoireColors.ParchmentLight)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = ss.level, tint = GrimoireColors.ParchmentMuted)
                            }
                            DropdownMenu(
                                expanded = levelExpanded,
                                onDismissRequest = { levelExpanded = false },
                                modifier = Modifier.background(GrimoireColors.SurfaceCard),
                            ) {
                                val minL = spellSys.minLevel.coerceAtMost(spellSys.maxLevel)
                                val maxL = spellSys.maxLevel.coerceAtLeast(minL)
                                (minL..maxL).forEach { lvl ->
                                    val optLabel = if (lvl == 0 && !spellSys.zeroLevelLabel.isNullOrBlank()) spellSys.zeroLevelLabel else ss.levelLabel(lvl)
                                    DropdownMenuItem(
                                        text = { Text(optLabel, color = GrimoireColors.ParchmentLight) },
                                        onClick = {
                                            level = lvl
                                            levelExpanded = false
                                        },
                                    )
                                }
                            }
                        }

                        Box {
                            OutlinedButton(
                                onClick = { schoolExpanded = true },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = GrimoireColors.ParchmentLight,
                                    disabledContentColor = GrimoireColors.ParchmentDim,
                                ),
                                border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                val currentSchoolDef = activeSchools.firstOrNull { it.builtIn == school }
                                Text(currentSchoolDef?.name ?: ss.schoolName(school), color = GrimoireColors.ParchmentLight)
                                Icon(Icons.Default.ArrowDropDown, contentDescription = ss.school, tint = GrimoireColors.ParchmentMuted)
                            }
                            DropdownMenu(
                                expanded = schoolExpanded,
                                onDismissRequest = { schoolExpanded = false },
                                modifier = Modifier.background(GrimoireColors.SurfaceCard),
                            ) {
                                activeSchools.forEach { scDef ->
                                    val scEnum = scDef.builtIn ?: SpellSchool.CUSTOM
                                    DropdownMenuItem(
                                        text = { Text(scDef.name, color = GrimoireColors.ParchmentLight) },
                                        onClick = {
                                            school = scEnum
                                            schoolExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = castingTime,
                            onValueChange = { castingTime = it },
                            label = { Text(ss.castingTime) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = range,
                            onValueChange = { range = it },
                            label = { Text(ss.range) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = duration,
                            onValueChange = { duration = it },
                            label = { Text(ss.duration) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        LabeledCheckbox(ss.componentV, componentV) { componentV = it }
                        LabeledCheckbox(ss.componentS, componentS) { componentS = it }
                        LabeledCheckbox(ss.componentM, componentM) { componentM = it }
                        Spacer(Modifier.width(8.dp))
                        LabeledCheckbox(ss.concentration, isConcentration) { isConcentration = it }
                        LabeledCheckbox(ss.ritual, isRitual) { isRitual = it }
                    }

                    if (componentM) {
                        OutlinedTextField(
                            value = materialDetails,
                            onValueChange = { materialDetails = it },
                            label = { Text(ss.materialDetails) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = classesText,
                            onValueChange = { classesText = it },
                            label = { Text(ss.classes) },
                            placeholder = { Text(ss.classesHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            label = { Text(ss.tags) },
                            placeholder = { Text(ss.tagsHint, color = GrimoireColors.ParchmentDim, fontSize = 12.sp) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (spellSys.defaultClasses.isNotEmpty()) {
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val currentClasses = classesText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                            spellSys.defaultClasses.forEach { cls ->
                                val isIncluded = currentClasses.any { it.equals(cls, ignoreCase = true) }
                                Box(
                                    modifier = Modifier
                                        .background(
                                            if (isIncluded) LocalCampaignAccent.current.container else GrimoireColors.SurfaceLow,
                                            RoundedCornerShape(12.dp),
                                        )
                                        .border(
                                            1.dp,
                                            if (isIncluded) LocalCampaignAccent.current.primary else GrimoireColors.BorderBronzeSubtle,
                                            RoundedCornerShape(12.dp),
                                        )
                                        .clickable {
                                            val updated = if (isIncluded) {
                                                currentClasses.filterNot { it.equals(cls, ignoreCase = true) }
                                            } else {
                                                currentClasses + cls
                                            }
                                            classesText = updated.joinToString(", ")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = cls,
                                        color = if (isIncluded) LocalCampaignAccent.current.onContainer else GrimoireColors.ParchmentMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = attackOrSave,
                            onValueChange = { attackOrSave = it },
                            label = { Text(ss.attackOrSave) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = source,
                            onValueChange = { source = it },
                            label = { Text(ss.source) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(0.6f),
                        )
                    }

                    GrimoireDivider()
                    Text(
                        text = ss.damageEffect,
                        color = LocalCampaignAccent.current.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    DamageProfileEditor(
                        profile = damageProfile,
                        onProfileChange = { damageProfile = it },
                        showScaling = true,
                    )
                    GrimoireDivider()

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text(ss.description) },
                        minLines = 4,
                        maxLines = 10,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = higherLevels,
                        onValueChange = { higherLevels = it },
                        label = { Text(ss.higherLevels) },
                        minLines = 2,
                        maxLines = 5,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(formScrollState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }

                GrimoireDivider()
                Spacer(Modifier.height(10.dp))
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
                    val canSave = name.isNotBlank()
                    Button(
                        enabled = canSave,
                        onClick = {
                            val record = SpellRecord(
                                id = initialSpell?.id ?: UUID.randomUUID().toString(),
                                name = name.trim(),
                                level = level,
                                school = school,
                                castingTime = castingTime.trim(),
                                range = range.trim(),
                                componentV = componentV,
                                componentS = componentS,
                                componentM = componentM,
                                materialDetails = materialDetails.trim().ifBlank { null },
                                duration = duration.trim(),
                                isConcentration = isConcentration,
                                isRitual = isRitual,
                                classes = classesText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                attackOrSave = attackOrSave.trim().ifBlank { null },
                                damageProfile = damageProfile.normalize(),
                                description = description.trim(),
                                higherLevels = higherLevels.trim().ifBlank { null },
                                source = source.trim().ifBlank { null },
                                isFavorite = initialSpell?.isFavorite ?: false,
                                lastViewedAt = initialSpell?.lastViewedAt ?: 0L,
                                schoolId = initialSpell?.schoolId ?: school.name,
                                systemPack = initialSpell?.systemPack ?: "dnd5e",
                                imageFilePath = imageFilePath,
                            )
                            onSave(record, saveToGlobal)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LocalCampaignAccent.current.primary,
                            contentColor = GrimoireColors.Background,
                            disabledContainerColor = GrimoireColors.SurfaceHover,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(
                            strings.common.save,
                            color = if (canSave) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = LocalCampaignAccent.current.primary,
                uncheckedColor = GrimoireColors.BorderBronze,
                checkmarkColor = GrimoireColors.Background,
            ),
        )
        Text(label, color = GrimoireColors.ParchmentLight, fontSize = 12.sp)
    }
}
