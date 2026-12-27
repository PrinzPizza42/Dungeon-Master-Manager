package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import java.util.Locale
import kotlin.random.Random

/** High-contrast dark-theme styling for every D&D damage and healing type. */
data class DamageTypeStyle(
    val glyph: String,
    val container: Color,
    val border: Color,
    val text: Color,
)

fun damageTypeStyle(type: DamageType): DamageTypeStyle = when (type) {
    DamageType.SLASHING -> DamageTypeStyle("⚔", Color(0xFF2B2722), Color(0xFF6B6254), Color(0xFFE6DCC8))
    DamageType.PIERCING -> DamageTypeStyle("➹", Color(0xFF2A2622), Color(0xFF706558), Color(0xFFE6DCC8))
    DamageType.BLUDGEONING -> DamageTypeStyle("⚒", Color(0xFF282420), Color(0xFF685D4E), Color(0xFFE0D5C0))
    DamageType.FIRE -> DamageTypeStyle("🔥", Color(0xFF3E1F16), Color(0xFF9E4427), Color(0xFFFFB28A))
    DamageType.COLD -> DamageTypeStyle("❄", Color(0xFF172B38), Color(0xFF3B7699), Color(0xFFA8DCFF))
    DamageType.LIGHTNING -> DamageTypeStyle("⚡", Color(0xFF1C293D), Color(0xFF4C72B0), Color(0xFFB5D2FF))
    DamageType.THUNDER -> DamageTypeStyle("◌", Color(0xFF262338), Color(0xFF685E9C), Color(0xFFCFC7FF))
    DamageType.ACID -> DamageTypeStyle("☣", Color(0xFF223018), Color(0xFF5D8735), Color(0xFFC5F090))
    DamageType.POISON -> DamageTypeStyle("☠", Color(0xFF1F2E1F), Color(0xFF4D7F4D), Color(0xFFA8E6A8))
    DamageType.NECROTIC -> DamageTypeStyle("☾", Color(0xFF281F2D), Color(0xFF6F4D80), Color(0xFFD9B5ED))
    DamageType.RADIANT -> DamageTypeStyle("✦", Color(0xFF3A3117), Color(0xFFAA8B33), Color(0xFFFFE599))
    DamageType.PSYCHIC -> DamageTypeStyle("◈", Color(0xFF361F2D), Color(0xFF944978), Color(0xFFFFB3DE))
    DamageType.FORCE -> DamageTypeStyle("✧", Color(0xFF2E1E38), Color(0xFF8151A0), Color(0xFFE0BCFF))
    DamageType.HEALING -> DamageTypeStyle("♥", Color(0xFF183123), Color(0xFF3F875E), Color(0xFFA6F0C6))
    DamageType.TEMP_HP -> DamageTypeStyle("✚", Color(0xFF192E2B), Color(0xFF3E7D73), Color(0xFFA6ECE0))
    DamageType.CUSTOM -> DamageTypeStyle("◆", Color(0xFF2C261D), Color(0xFF7D6A46), Color(0xFFEDE4D0))
}

internal fun formatAverage(value: Double, locale: Locale): String =
    if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(locale, "%.1f", value)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DamagePills(
    profile: DamageProfile,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    enableRoller: Boolean = true,
    random: Random = Random.Default,
) {
    val norm = remember(profile) { profile.normalize() }
    if (norm.components.isEmpty()) return

    val dmgStrings = strings.damage
    val dieLetter = dmgStrings.dieLetter
    var showRoller by remember { mutableStateOf(false) }

    val rowModifier = if (enableRoller) {
        modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { showRoller = true }
    } else {
        modifier
    }

    FlowRow(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        norm.components.forEachIndexed { index, component ->
            if (index > 0 && component.condition == null) {
                Text(
                    text = "+",
                    color = GrimoireColors.ParchmentMuted,
                    fontSize = if (compact) 11.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
            DamageComponentPill(component = component, dieLetter = dieLetter, compact = compact)
        }
    }

    if (showRoller && enableRoller) {
        DamageRollerDialog(
            profile = norm,
            random = random,
            onDismiss = { showRoller = false },
        )
    }
}

@Composable
private fun DamageComponentPill(
    component: DamageComponent,
    dieLetter: String,
    compact: Boolean,
) {
    val dmgStrings = strings.damage
    val style = damageTypeStyle(component.type)
    val label = DamageParser.formatComponent(
        component = component,
        dieLetter = dieLetter,
        typeLabel = { type, custom -> custom ?: dmgStrings.typeName(type) },
        scalingLabel = { scaling -> dmgStrings.scalingName(scaling) },
    )
    val shape = RoundedCornerShape(4.dp)

    Row(
        modifier = Modifier
            .clip(shape)
            .background(style.container, shape)
            .border(BorderStroke(1.dp, style.border), shape)
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = style.glyph,
            color = style.text,
            fontSize = if (compact) 10.sp else 12.sp,
        )
        Text(
            text = label,
            color = style.text,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DamageRollerDialog(
    profile: DamageProfile,
    random: Random,
    onDismiss: () -> Unit,
) {
    val dmgStrings = strings.damage
    val locale = strings.locale
    val dieLetter = dmgStrings.dieLetter
    val stats = remember(profile) { profile.stats() }

    var isCritical by remember { mutableStateOf(false) }
    var rollCounter by remember { mutableStateOf(0) }
    val rollResult = remember(profile, isCritical, rollCounter) {
        profile.roll(critical = isCritical, random = random)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GrimoireColors.SurfaceCard,
        titleContentColor = GrimoireColors.ParchmentLight,
        textContentColor = GrimoireColors.ParchmentLight,
        title = {
            Text(
                text = dmgStrings.rollDamage,
                color = GrimoireColors.GoldBright,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = dmgStrings.minAvgMax(
                        min = stats.min,
                        avg = formatAverage(stats.average, locale),
                        max = stats.max,
                    ),
                    color = GrimoireColors.ParchmentMuted,
                    fontSize = 13.sp,
                )

                if (stats.byType.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        stats.byType.forEach { (key, typeStats) ->
                            val style = damageTypeStyle(key.type)
                            val typeName = key.customTypeName ?: dmgStrings.typeName(key.type)
                            Text(
                                text = "${style.glyph} $typeName: ${dmgStrings.minAvgMax(typeStats.min, formatAverage(typeStats.average, locale), typeStats.max)}",
                                color = style.text,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }

                GrimoireDivider()

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { isCritical = !isCritical }
                        .padding(vertical = 2.dp),
                ) {
                    Checkbox(
                        checked = isCritical,
                        onCheckedChange = { isCritical = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = GrimoireColors.GoldPrimary,
                            uncheckedColor = GrimoireColors.BorderBronze,
                            checkmarkColor = GrimoireColors.Background,
                        ),
                    )
                    Text(
                        text = dmgStrings.criticalHit,
                        color = GrimoireColors.ParchmentLight,
                        fontSize = 13.sp,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = dmgStrings.total,
                            color = GrimoireColors.ParchmentMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "${rollResult.total}",
                            color = if (isCritical) GrimoireColors.GoldBright else GrimoireColors.ParchmentLight,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    GrimoireDivider(color = GrimoireColors.BorderBronzeSubtle)

                    rollResult.components.forEach { compRoll ->
                        val style = damageTypeStyle(compRoll.component.type)
                        val typeName = compRoll.component.customTypeName ?: dmgStrings.typeName(compRoll.component.type)
                        val diceBreakdown = compRoll.diceRolls.joinToString(" + ") { detail ->
                            "${detail.rolls.size}$dieLetter${detail.sides}[${detail.rolls.joinToString(", ")}]"
                        }
                        val bonusText = when {
                            compRoll.flatBonus > 0 && diceBreakdown.isNotEmpty() -> " + ${compRoll.flatBonus}"
                            compRoll.flatBonus > 0 -> "+${compRoll.flatBonus}"
                            compRoll.flatBonus < 0 && diceBreakdown.isNotEmpty() -> " - ${-compRoll.flatBonus}"
                            compRoll.flatBonus < 0 -> "${compRoll.flatBonus}"
                            else -> ""
                        }
                        val condSuffix = compRoll.component.condition?.let { " ($it)" }.orEmpty()
                        Text(
                            text = "${style.glyph} ${compRoll.total} $typeName$condSuffix — $diceBreakdown$bonusText",
                            color = style.text,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { rollCounter++ },
                colors = ButtonDefaults.buttonColors(
                    containerColor = GrimoireColors.GoldPrimary,
                    contentColor = GrimoireColors.Background,
                    disabledContainerColor = GrimoireColors.SurfaceHover,
                    disabledContentColor = GrimoireColors.ParchmentDim,
                ),
            ) {
                Text(dmgStrings.reroll, color = GrimoireColors.Background, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = GrimoireColors.ParchmentMuted,
                    disabledContentColor = GrimoireColors.ParchmentDim,
                ),
            ) {
                Text(strings.common.close, color = GrimoireColors.ParchmentMuted)
            }
        },
    )
}
