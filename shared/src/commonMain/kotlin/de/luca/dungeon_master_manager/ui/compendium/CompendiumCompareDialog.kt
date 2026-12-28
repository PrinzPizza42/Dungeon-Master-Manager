package de.luca.dungeon_master_manager.ui.compendium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.compendium.DamageParser
import de.luca.dungeon_master_manager.data.compendium.DamageProfile
import de.luca.dungeon_master_manager.data.compendium.ItemEntry
import de.luca.dungeon_master_manager.data.compendium.SpellEntry
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireModalOverlay
import de.luca.dungeon_master_manager.ui.components.GrimoireVerticalScrollbar
import de.luca.dungeon_master_manager.ui.components.rememberSmoothScrollEnabled
import de.luca.dungeon_master_manager.ui.components.smoothMouseWheelScroll
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider

private data class CompareRow(
    val label: String,
    val left: String,
    val right: String,
)

@Composable
fun SpellCompareDialog(
    left: SpellEntry,
    right: SpellEntry,
    onDismiss: () -> Unit,
) {
    val ss = strings.spells
    val ds = strings.damage
    val dmgText: (DamageProfile) -> String = { profile ->
        if (profile.isEmpty()) "-" else {
            val st = profile.stats()
            val formatted = DamageParser.format(profile, ds.dieLetter, { t, c -> c ?: ds.typeName(t) })
            "$formatted (${st.min}/${"%.1f".format(st.average)}/${st.max})"
        }
    }
    val rows = listOf(
        CompareRow(ss.level, ss.levelLabel(left.spell.level), ss.levelLabel(right.spell.level)),
        CompareRow(ss.school, ss.schoolName(left.spell.school), ss.schoolName(right.spell.school)),
        CompareRow(ss.castingTime, left.spell.castingTime.ifBlank { "-" }, right.spell.castingTime.ifBlank { "-" }),
        CompareRow(ss.range, left.spell.range.ifBlank { "-" }, right.spell.range.ifBlank { "-" }),
        CompareRow(ss.components, left.spell.componentsSummary(strings.locale.language == "de"), right.spell.componentsSummary(strings.locale.language == "de")),
        CompareRow(ss.duration, left.spell.duration.ifBlank { "-" }, right.spell.duration.ifBlank { "-" }),
        CompareRow(ss.concentration, if (left.spell.isConcentration) "✓" else "-", if (right.spell.isConcentration) "✓" else "-"),
        CompareRow(ss.ritual, if (left.spell.isRitual) "✓" else "-", if (right.spell.isRitual) "✓" else "-"),
        CompareRow(strings.items.damage, dmgText(left.spell.damageProfile), dmgText(right.spell.damageProfile)),
    )
    CompendiumCompareScaffold(
        leftTitle = left.spell.name,
        rightTitle = right.spell.name,
        rows = rows,
        leftDmg = left.spell.damageProfile,
        rightDmg = right.spell.damageProfile,
        leftDescription = left.spell.description,
        rightDescription = right.spell.description,
        onDismiss = onDismiss,
    )
}

@Composable
fun ItemCompareDialog(
    left: ItemEntry,
    right: ItemEntry,
    onDismiss: () -> Unit,
) {
    val its = strings.items
    val ds = strings.damage
    val dmgText: (DamageProfile?) -> String = { profile ->
        if (profile == null || profile.isEmpty()) "-" else {
            val st = profile.stats()
            val formatted = DamageParser.format(profile, ds.dieLetter, { t, c -> c ?: ds.typeName(t) })
            "$formatted (${st.min}/${"%.1f".format(st.average)}/${st.max})"
        }
    }
    val l = left.item
    val r = right.item
    val rows = listOf(
        CompareRow(its.category, its.categoryName(l.category), its.categoryName(r.category)),
        CompareRow(its.rarity, its.rarityName(l.rarity), its.rarityName(r.rarity)),
        CompareRow(its.cost, l.cost?.format { its.currencyName(it) } ?: "-", r.cost?.format { its.currencyName(it) } ?: "-"),
        CompareRow(its.weightLb, l.weightLb?.let { "$it lb" } ?: "-", r.weightLb?.let { "$it lb" } ?: "-"),
        CompareRow(its.armorClass, l.armorStats?.formatAc(its.dexShort, "max.") ?: "-", r.armorStats?.formatAc(its.dexShort, "max.") ?: "-"),
        CompareRow(its.damage, dmgText(l.weaponStats?.damage), dmgText(r.weaponStats?.damage)),
        CompareRow(its.properties, l.weaponStats?.properties?.joinToString(", ")?.ifBlank { "-" } ?: "-", r.weaponStats?.properties?.joinToString(", ")?.ifBlank { "-" } ?: "-"),
        CompareRow(its.magical, if (l.isMagical) "✓" else "-", if (r.isMagical) "✓" else "-"),
        CompareRow(its.attunement, if (l.requiresAttunement) "✓" else "-", if (r.requiresAttunement) "✓" else "-"),
    )
    CompendiumCompareScaffold(
        leftTitle = l.name,
        rightTitle = r.name,
        rows = rows,
        leftDmg = l.weaponStats?.damage,
        rightDmg = r.weaponStats?.damage,
        leftDescription = l.description,
        rightDescription = r.description,
        onDismiss = onDismiss,
    )
}

@Composable
private fun CompendiumCompareScaffold(
    leftTitle: String,
    rightTitle: String,
    rows: List<CompareRow>,
    leftDmg: DamageProfile?,
    rightDmg: DamageProfile?,
    leftDescription: String,
    rightDescription: String,
    onDismiss: () -> Unit,
) {
    val cs = strings.compendium
    GrimoireModalOverlay(onDismissRequest = onDismiss, zIndex = 24f) {
        Surface(
            modifier = Modifier
                .widthIn(min = 680.dp, max = 960.dp)
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = cs.compareTitle,
                        color = GrimoireColors.GoldBright,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.ParchmentMuted,
                            disabledContentColor = GrimoireColors.ParchmentDim,
                        ),
                    ) {
                        Text(strings.common.close, color = GrimoireColors.ParchmentMuted)
                    }
                }
                GrimoireDivider()

                // Column titles
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Spacer(Modifier.width(140.dp))
                    Text(leftTitle, color = GrimoireColors.GoldBright, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(rightTitle, color = GrimoireColors.GoldBright, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }

                val scrollState = rememberScrollState()
                val smoothScroll = rememberSmoothScrollEnabled()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothMouseWheelScroll(scrollState, enabled = smoothScroll)
                            .verticalScroll(scrollState)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rows.forEach { row ->
                            val differs = row.left != row.right
                            val bg = if (differs) GrimoireColors.SurfaceActive.copy(alpha = 0.7f) else GrimoireColors.SurfaceCard
                            val textColor = if (differs) GrimoireColors.GoldBright else GrimoireColors.ParchmentLight
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(bg, RoundedCornerShape(4.dp))
                                    .border(1.dp, if (differs) GrimoireColors.GoldPrimary.copy(alpha = 0.35f) else GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(row.label, color = GrimoireColors.ParchmentMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(130.dp))
                                Text(row.left, color = textColor, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(row.right, color = textColor, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            }
                        }

                        if ((leftDmg != null && !leftDmg.isEmpty()) || (rightDmg != null && !rightDmg.isEmpty())) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Spacer(Modifier.width(140.dp))
                                Box(Modifier.weight(1f)) {
                                    if (leftDmg != null && !leftDmg.isEmpty()) DamagePills(leftDmg, compact = true, enableRoller = false)
                                }
                                Box(Modifier.weight(1f)) {
                                    if (rightDmg != null && !rightDmg.isEmpty()) DamagePills(rightDmg, compact = true, enableRoller = false)
                                }
                            }
                        }

                        GrimoireDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Spacer(Modifier.width(140.dp))
                            Text(leftDescription.ifBlank { "-" }, color = GrimoireColors.ParchmentLight, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(rightDescription.ifBlank { "-" }, color = GrimoireColors.ParchmentLight, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        }
                    }
                    GrimoireVerticalScrollbar(
                        adapter = rememberScrollbarAdapter(scrollState),
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    )
                }
            }
        }
    }
}
