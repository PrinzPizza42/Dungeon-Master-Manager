package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.Combatant
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.Encounter
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.ui.pdf.*
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.random.Random

/** The current fight of a project. It is saved, so it survives closing the window or the app. */
@Stable
class EncounterState(projectPath: String) {
    private val path = File(projectPath, ".initiative.json").path
    private val json = Json { ignoreUnknownKeys = true }

    var encounter by mutableStateOf<Encounter?>(null)
        private set

    suspend fun load() {
        encounter = try {
            json.decodeFromString<Encounter>(DocumentSaver.read(path))
        } catch (_: FileNotFoundException) {
            Encounter()
        } catch (e: IOException) {
            NotificationCenter.error(strings.initiative.fightNotRead, e)
            Encounter()
        } catch (e: SerializationException) {
            NotificationCenter.error(strings.initiative.fightDamaged, e)
            Encounter()
        }
    }

    fun update(change: (Encounter) -> Encounter) {
        val old = encounter ?: return
        val new = change(old)
        if (new == old) return
        encounter = new
        DocumentSaver.schedule(path, json.encodeToString(Encounter.serializer(), new))
    }
}

@Composable
fun InitiativeScreen(projectPath: String, onOpenEntity: (String) -> Unit) {
    val entityViewModel = rememberEntityViewModel(projectPath)
    val entities by entityViewModel.projectEntities.collectAsState()
    val state = remember(projectPath) { EncounterState(projectPath) }
    LaunchedEffect(state) { state.load() }
    val encounter = state.encounter ?: return
    var isAddingEnemies by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize(), color = GrimoireColors.Background) {
        Column {
            Column(
                Modifier.fillMaxWidth().background(GrimoireColors.Surface).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        strings.initiative.round(encounter.round),
                        style = MaterialTheme.typography.titleLarge,
                        color = GrimoireColors.GoldPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    ToolbarButton(strings.initiative.back, enabled = encounter.activeId != null) { state.update { it.previousTurn() } }
                    Button(
                        onClick = { state.update { it.nextTurn() } },
                        enabled = encounter.order.any { it.initiative != null },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GrimoireColors.GoldPrimary, contentColor = GrimoireColors.Background),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(if (encounter.activeId == null) strings.initiative.start else strings.initiative.nextTurn)
                    }
                }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AddCharacterButton(entities.filter { entity -> entity.type == "PC" && encounter.order.none { it.entityId == entity.id } }) { added ->
                        state.update { it.add(added.map { entity -> Combatant(name = entity.name, entityId = entity.id) }) }
                    }
                    ToolbarButton(strings.initiative.addEnemies) { isAddingEnemies = !isAddingEnemies }
                    ToolbarButton(strings.initiative.rollEnemies, enabled = encounter.order.any { it.entityId == null && it.initiative == null }) {
                        state.update { it.rollForEnemies() }
                    }
                    if (encounter.order.isNotEmpty()) ConfirmButton(strings.initiative.end, strings.initiative.endQuestion) { state.update { it.end() } }
                }
                if (isAddingEnemies) EnemyForm { name, count, bonus, armorClass, hp ->
                    state.update { it.addEnemies(name, count, bonus, armorClass, hp) }
                }
            }
            HorizontalDivider(color = GrimoireColors.BorderBronze)

            if (encounter.order.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(strings.initiative.empty, color = GrimoireColors.ParchmentMuted)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(encounter.order, key = { it.id }) { combatant ->
                        val entity = entities.find { it.id == combatant.entityId }
                        CombatantRow(
                            combatant = combatant,
                            entity = entity,
                            sheetFile = remember(entity?.pdfFilePath) { entityViewModel.entityPdfFile(entity?.pdfFilePath, isGlobal = false) },
                            isActive = combatant.id == encounter.activeId,
                            onUpdate = { change -> state.update { it.update(combatant.id, change) } },
                            onRemove = { state.update { it.remove(combatant.id) } },
                            onOpenEntity = onOpenEntity
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCharacterButton(available: List<Entity>, onAdd: (List<Entity>) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ToolbarButton(strings.initiative.addCharacter, enabled = available.isNotEmpty()) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            fun add(entities: List<Entity>) {
                isOpen = false
                onAdd(entities)
            }
            if (available.size > 1) DropdownMenuItem(text = { Text(strings.initiative.addAll) }, onClick = { add(available) })
            available.forEach { entity -> DropdownMenuItem(text = { Text(entity.name) }, onClick = { add(listOf(entity)) }) }
        }
    }
}

@Composable
private fun EnemyForm(onAdd: (name: String, count: Int, bonus: Int, armorClass: Int?, hp: Int?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var count by remember { mutableStateOf("") }
    var bonus by remember { mutableStateOf("") }
    var armorClass by remember { mutableStateOf("") }
    var hp by remember { mutableStateOf("") }
    fun add() {
        if (name.isBlank()) return
        onAdd(name.trim(), (count.toIntOrNull() ?: 1).coerceIn(1, 30), bonus.toIntOrNull() ?: 0, armorClass.toIntOrNull(), hp.toIntOrNull())
        name = ""
        count = ""
        bonus = ""
        armorClass = ""
        hp = ""
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SmallField(name, { name = it }, strings.common.name, Modifier.weight(1f), ::add)
        SmallField(count, { count = numberInput(it) }, strings.initiative.count, Modifier.width(62.dp), ::add)
        SmallField(bonus, { bonus = numberInput(it, isSigned = true) }, strings.initiative.bonus, Modifier.width(58.dp), ::add)
        SmallField(armorClass, { armorClass = numberInput(it) }, strings.initiative.armorClass, Modifier.width(44.dp), ::add)
        SmallField(hp, { hp = numberInput(it) }, strings.initiative.hitPoints, Modifier.width(48.dp), ::add)
        ToolbarButton(strings.initiative.add, enabled = name.isNotBlank()) { add() }
    }
}

private fun numberInput(text: String, isSigned: Boolean = false): String =
    text.filterIndexed { index, char -> char.isDigit() || isSigned && index == 0 && char in "+-" }.take(4)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CombatantRow(
    combatant: Combatant,
    entity: Entity?,
    sheetFile: File?,
    isActive: Boolean,
    onUpdate: ((Combatant) -> Combatant) -> Unit,
    onRemove: () -> Unit,
    onOpenEntity: (String) -> Unit
) {
    val sheet = rememberSheetState(sheetFile)
    val values = sheet?.values
    // Decides ties and is added to rolls
    LaunchedEffect(values?.initiative) { values?.initiative?.let { bonus -> onUpdate { it.copy(bonus = bonus) } } }

    val shape = RoundedCornerShape(6.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isActive) GrimoireColors.GoldPrimary.copy(alpha = 0.16f) else GrimoireColors.SurfaceLow, shape)
            .border(1.dp, if (isActive) GrimoireColors.GoldPrimary else Color.Transparent, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CommitField(combatant.initiative?.toString().orEmpty(), strings.initiative.initiativeShort, Modifier.width(46.dp), { numberInput(it, isSigned = true) }) { text ->
            onUpdate { it.copy(initiative = text.toIntOrNull()) }
        }
        if (combatant.initiative == null) {
            ToolbarButton(strings.initiative.roll) { onUpdate { it.copy(initiative = Random.nextInt(1, 21) + it.bonus) } }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                entity?.name ?: combatant.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = when {
                    combatant.isDefeated -> GrimoireColors.ParchmentDim
                    entity != null -> GrimoireColors.GoldPrimary
                    else -> GrimoireColors.ParchmentLight
                },
                modifier = if (entity != null) Modifier.clickable { onOpenEntity(entity.name) } else Modifier
            )
            CommitField(combatant.notes, strings.initiative.notesHint, Modifier.fillMaxWidth(), { it.take(120) }) { text ->
                onUpdate { it.copy(notes = text) }
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (values?.armorClass ?: combatant.armorClass)?.let { Text(strings.pdf.armorClass(it), fontSize = 13.sp, color = GrimoireColors.ParchmentMuted) }
            val hp = combatant.hp
            when {
                sheet != null && values?.hp != null ->
                    HpControls(values.hp, values.maxHp, values.tempHp, sheet.canChangeHp, sheet::damage, sheet::heal)
                hp != null -> HpControls(
                    hp, combatant.maxHp, tempHp = 0, canChange = true,
                    onDamage = { amount -> onUpdate { it.copy(hp = ((it.hp ?: 0) - amount).coerceAtLeast(0)) } },
                    onHeal = { amount -> onUpdate { it.copy(hp = ((it.hp ?: 0) + amount).coerceAtMost(it.maxHp ?: Int.MAX_VALUE)) } }
                )
            }
        }
        ToolbarButton("✕", onClick = onRemove)
    }
}

/** Reports the text on Enter or when leaving the field, because the list is sorted by it. */
@Composable
private fun CommitField(value: String, placeholder: String, modifier: Modifier, accept: (String) -> String, onCommit: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    fun commit() {
        if (text != value) onCommit(text)
    }
    SmallField(text, { text = accept(it) }, placeholder, modifier.onFocusChanged { if (!it.hasFocus) commit() }, ::commit)
}
