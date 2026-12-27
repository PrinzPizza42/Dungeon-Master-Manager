package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider

private val STANDARD_DIE_SIDES = listOf(4, 6, 8, 10, 12, 20, 100)

@Composable
fun DamageProfileEditor(
    profile: DamageProfile,
    onProfileChange: (DamageProfile) -> Unit,
    modifier: Modifier = Modifier,
    showScaling: Boolean = true,
) {
    val dmgStrings = strings.damage
    val dieLetter = dmgStrings.dieLetter
    val locale = strings.locale

    var quickInput by remember { mutableStateOf("") }
    var quickError by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = GrimoireColors.ParchmentLight,
        unfocusedTextColor = GrimoireColors.ParchmentLight,
        focusedBorderColor = GrimoireColors.GoldPrimary,
        unfocusedBorderColor = GrimoireColors.BorderBronze,
        focusedLabelColor = GrimoireColors.GoldPrimary,
        unfocusedLabelColor = GrimoireColors.ParchmentMuted,
        cursorColor = GrimoireColors.GoldBright,
        errorBorderColor = GrimoireColors.CrimsonError,
        errorTextColor = GrimoireColors.ParchmentLight,
        errorLabelColor = GrimoireColors.CrimsonError,
        focusedContainerColor = GrimoireColors.SurfaceLow,
        unfocusedContainerColor = GrimoireColors.SurfaceLow,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Quick-parse input bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = quickInput,
                onValueChange = {
                    quickInput = it
                    quickError = null
                },
                label = { Text(dmgStrings.quickInputHint, fontSize = 12.sp) },
                isError = quickError != null,
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val result = DamageParser.parse(quickInput)
                    result.fold(
                        onSuccess = { parsed ->
                            quickError = null
                            onProfileChange(parsed)
                        },
                        onFailure = { err ->
                            quickError = err.message ?: dmgStrings.invalidExpression
                        },
                    )
                },
                enabled = quickInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GrimoireColors.GoldPrimary,
                    contentColor = GrimoireColors.Background,
                    disabledContainerColor = GrimoireColors.SurfaceHover,
                    disabledContentColor = GrimoireColors.ParchmentDim,
                ),
            ) {
                Text(
                    dmgStrings.applyQuickInput,
                    color = if (quickInput.isNotBlank()) GrimoireColors.Background else GrimoireColors.ParchmentDim,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (quickError != null) {
            Text(
                text = "${dmgStrings.invalidExpression}: $quickError",
                color = GrimoireColors.CrimsonError,
                fontSize = 12.sp,
            )
        }

        // Live preview
        if (profile.components.isNotEmpty() && !profile.isEmpty()) {
            val stats = remember(profile) { profile.stats() }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                    .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DamagePills(profile = profile, enableRoller = false)
                Text(
                    text = dmgStrings.minAvgMax(stats.min, formatAverage(stats.average, locale), stats.max),
                    color = GrimoireColors.ParchmentMuted,
                    fontSize = 11.sp,
                )
            }
        } else {
            Text(
                text = dmgStrings.noDamageConfigured,
                color = GrimoireColors.ParchmentDim,
                fontSize = 12.sp,
            )
        }

        // Editable component rows
        profile.components.forEachIndexed { index, component ->
            key(index) {
                DamageComponentRow(
                    component = component,
                    dieLetter = dieLetter,
                    showScaling = showScaling,
                    fieldColors = fieldColors,
                    onChange = { updated ->
                        val next = profile.components.toMutableList()
                        next[index] = updated
                        onProfileChange(DamageProfile(next))
                    },
                    onRemove = {
                        val next = profile.components.toMutableList()
                        next.removeAt(index)
                        onProfileChange(DamageProfile(next))
                    },
                )
            }
        }

        if (profile.components.isNotEmpty()) {
            GrimoireDivider(color = GrimoireColors.BorderBronzeSubtle)
        }

        OutlinedButton(
            onClick = {
                val added = DamageComponent(
                    dice = listOf(DiceTerm(1, 6)),
                    flatBonus = 0,
                    type = DamageType.SLASHING,
                )
                onProfileChange(DamageProfile(profile.components + added))
            },
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = GrimoireColors.GoldPrimary,
                disabledContentColor = GrimoireColors.ParchmentDim,
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Text(dmgStrings.addComponent, color = GrimoireColors.GoldPrimary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DamageComponentRow(
    component: DamageComponent,
    dieLetter: String,
    showScaling: Boolean,
    fieldColors: TextFieldColors,
    onChange: (DamageComponent) -> Unit,
    onRemove: () -> Unit,
) {
    val dmgStrings = strings.damage
    val firstDie = component.dice.firstOrNull()
    val extraDice = if (component.dice.size > 1) component.dice.drop(1) else emptyList()
    var countText by remember(component) { mutableStateOf((firstDie?.count ?: 0).toString()) }
    var bonusText by remember(component) { mutableStateOf(component.flatBonus.toString()) }

    var sidesExpanded by remember { mutableStateOf(false) }
    var typeExpanded by remember { mutableStateOf(false) }
    var scalingExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
            .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Dice count
            OutlinedTextField(
                value = countText,
                onValueChange = { raw ->
                    countText = raw
                    val parsed = raw.trim().toIntOrNull()?.coerceAtLeast(0)
                    if (parsed != null) {
                        val sides = firstDie?.sides ?: 6
                        val nextDice = if (parsed > 0) listOf(DiceTerm(parsed, sides)) + extraDice else extraDice
                        onChange(component.copy(dice = nextDice))
                    }
                },
                label = { Text(dmgStrings.diceCount, fontSize = 11.sp) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.width(68.dp),
            )

            // Die sides dropdown
            Box {
                val currentSides = firstDie?.sides ?: 6
                OutlinedButton(
                    onClick = { sidesExpanded = true },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = GrimoireColors.ParchmentLight,
                        disabledContentColor = GrimoireColors.ParchmentDim,
                    ),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GrimoireColors.BorderBronze),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text("$dieLetter$currentSides", color = GrimoireColors.ParchmentLight, fontSize = 13.sp)
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = dmgStrings.dieSides,
                        tint = GrimoireColors.ParchmentMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = sidesExpanded,
                    onDismissRequest = { sidesExpanded = false },
                    modifier = Modifier.background(GrimoireColors.SurfaceCard),
                ) {
                    STANDARD_DIE_SIDES.forEach { sides ->
                        DropdownMenuItem(
                            text = { Text("$dieLetter$sides", color = GrimoireColors.ParchmentLight) },
                            onClick = {
                                sidesExpanded = false
                                val count = firstDie?.count ?: 1
                                val nextDice = if (count > 0) listOf(DiceTerm(count, sides)) + extraDice else listOf(DiceTerm(1, sides)) + extraDice
                                onChange(component.copy(dice = nextDice))
                            },
                        )
                    }
                }
            }

            // Flat bonus
            OutlinedTextField(
                value = bonusText,
                onValueChange = { raw ->
                    bonusText = raw
                    val parsed = raw.trim().toIntOrNull()
                    if (parsed != null) {
                        onChange(component.copy(flatBonus = parsed))
                    } else if (raw.isBlank()) {
                        onChange(component.copy(flatBonus = 0))
                    }
                },
                label = { Text(dmgStrings.flatBonus, fontSize = 11.sp) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.width(74.dp),
            )

            // Damage type dropdown
            Box(modifier = Modifier.weight(1f)) {
                val style = damageTypeStyle(component.type)
                OutlinedButton(
                    onClick = { typeExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = style.container,
                        contentColor = style.text,
                        disabledContentColor = GrimoireColors.ParchmentDim,
                    ),
                    border = androidx.compose.foundation.BorderStroke(1.dp, style.border),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        "${style.glyph} ${dmgStrings.typeName(component.type)}",
                        color = style.text,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = dmgStrings.damageType,
                        tint = style.text,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = typeExpanded,
                    onDismissRequest = { typeExpanded = false },
                    modifier = Modifier.background(GrimoireColors.SurfaceCard),
                ) {
                    DamageType.entries.forEach { dt ->
                        val itemStyle = damageTypeStyle(dt)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "${itemStyle.glyph} ${dmgStrings.typeName(dt)}",
                                    color = itemStyle.text,
                                )
                            },
                            onClick = {
                                typeExpanded = false
                                onChange(
                                    component.copy(
                                        type = dt,
                                        customTypeName = if (dt == DamageType.CUSTOM) component.customTypeName else null,
                                    )
                                )
                            },
                        )
                    }
                }
            }

            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = dmgStrings.removeComponent,
                    tint = GrimoireColors.CrimsonError,
                )
            }
        }

        if (component.type == DamageType.CUSTOM) {
            OutlinedTextField(
                value = component.customTypeName.orEmpty(),
                onValueChange = { onChange(component.copy(customTypeName = it)) },
                label = { Text(dmgStrings.customTypeName, fontSize = 11.sp) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = component.condition.orEmpty(),
                onValueChange = { onChange(component.copy(condition = it.ifBlank { null })) },
                label = { Text(dmgStrings.conditionOptional, fontSize = 11.sp) },
                placeholder = { Text(dmgStrings.conditionHint, color = GrimoireColors.ParchmentDim, fontSize = 11.sp) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.weight(1f),
            )

            if (showScaling) {
                Box {
                    OutlinedButton(
                        onClick = { scalingExpanded = true },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = GrimoireColors.ParchmentLight,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, GrimoireColors.BorderBronze),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            "${dmgStrings.abilityScaling}: ${dmgStrings.scalingName(component.abilityScaling)}",
                            color = GrimoireColors.ParchmentLight,
                            fontSize = 12.sp,
                        )
                        Icon(
                            Icons.Default.ArrowDropDown,
                            contentDescription = dmgStrings.abilityScaling,
                            tint = GrimoireColors.ParchmentMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = scalingExpanded,
                        onDismissRequest = { scalingExpanded = false },
                        modifier = Modifier.background(GrimoireColors.SurfaceCard),
                    ) {
                        AbilityScaling.entries.forEach { scaling ->
                            DropdownMenuItem(
                                text = { Text(dmgStrings.scalingName(scaling), color = GrimoireColors.ParchmentLight) },
                                onClick = {
                                    scalingExpanded = false
                                    onChange(component.copy(abilityScaling = scaling))
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
