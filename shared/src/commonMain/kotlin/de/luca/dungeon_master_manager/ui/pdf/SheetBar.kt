package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.SheetTemplate
import de.luca.dungeon_master_manager.data.SheetValues
import de.luca.dungeon_master_manager.data.SpellSlots
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** The hit points and spell slots of a linked character sheet, kept up to date with the file. */
@Stable
class SheetState(private val file: File) {
    private var fields by mutableStateOf<Map<String, String>>(emptyMap())
    private var template by mutableStateOf<SheetTemplate?>(null)
    private var changes = 0

    /** Null until the file is read, and for PDFs that are no known character sheet. */
    val values: SheetValues? get() = template?.read(fields)
    val canChangeHp: Boolean get() = template?.canChangeHp(fields) == true

    suspend fun followFile() {
        var loadedVersion: Pair<Long, Long>? = null
        while (true) {
            val version = withContext(Dispatchers.IO) {
                if (file.isFile) file.lastModified() to file.length() else null
            }
            if (version == null) {
                template = null
                loadedVersion = null
            } else if (version != loadedVersion) {
                val changesBefore = changes
                val read = read()
                // Values read while the user clicked are already old, so read them again
                if (changes == changesBefore) {
                    fields = read
                    template = SheetTemplate.of(read.keys)
                    loadedVersion = version
                }
            }
            delay(FILE_CHECK_INTERVAL_MS)
        }
    }

    private suspend fun read(): Map<String, String> = try {
        DocumentSaver.readPdfValues(file.path)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap()
    }

    fun damage(amount: Int) = change { it.damage(fields, amount) }
    fun heal(amount: Int) = change { it.heal(fields, amount) }
    fun setUsedSlots(level: Int, used: Int) = change { it.setUsedSlots(level, used) }

    private fun change(edit: (SheetTemplate) -> Map<String, String>) {
        val edits = edit(template ?: return)
        changes++
        fields = fields + edits
        DocumentSaver.schedulePdfFields(file.path, edits)
    }

    private companion object {
        const val FILE_CHECK_INTERVAL_MS = 1000L
    }
}

@Composable
fun rememberSheetState(file: File?): SheetState? {
    val state = remember(file) { file?.let(::SheetState) }
    LaunchedEffect(state) { state?.followFile() }
    return state
}

/** Quick buttons for what changes most often during play. Shows nothing for other PDFs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SheetBar(file: File) {
    val sheet = rememberSheetState(file) ?: return
    val values = sheet.values ?: return
    if (values.hp == null && values.slots.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth().background(GrimoireColors.SurfaceLow).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        values.hp?.let { hp ->
            HpControls(hp, values.maxHp, values.tempHp, sheet.canChangeHp, onDamage = sheet::damage, onHeal = sheet::heal)
        }
        if (values.slots.isNotEmpty()) {
            Text(strings.pdf.spellSlots, fontSize = 12.sp, color = GrimoireColors.ParchmentMuted)
            values.slots.forEach { slots -> SlotRow(slots) { sheet.setUsedSlots(slots.level, it) } }
        }
    }
}

@Composable
internal fun HpControls(hp: Int, maxHp: Int?, tempHp: Int, canChange: Boolean, onDamage: (Int) -> Unit, onHeal: (Int) -> Unit) {
    var amount by remember { mutableStateOf("") }
    fun apply(change: (Int) -> Unit) {
        change(amount.toIntOrNull() ?: 1)
        amount = ""
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            strings.pdf.hitPoints("$hp" + (maxHp?.let { "/$it" } ?: "")),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            color = if (hp * 2 <= (maxHp ?: 0) || hp == 0) GrimoireColors.CrimsonError else GrimoireColors.ParchmentLight
        )
        if (tempHp > 0) Text(strings.pdf.temporary(tempHp), fontSize = 12.sp, maxLines = 1, color = GrimoireColors.GoldPrimary)
        if (canChange) {
            ToolbarButton("−") { apply(onDamage) }
            SmallField(
                value = amount,
                onValueChange = { text -> amount = text.filter { it.isDigit() }.take(3) },
                placeholder = "1",
                modifier = Modifier.width(40.dp),
                onEnter = { apply(onDamage) }
            )
            ToolbarButton("+") { apply(onHeal) }
        }
    }
}

/** One circle per spell slot, filled while it is available. */
@Composable
private fun SlotRow(slots: SpellSlots, onUsedChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(strings.pdf.slotLevel(slots.level), fontSize = 12.sp, color = GrimoireColors.ParchmentLight, modifier = Modifier.padding(end = 3.dp))
        repeat(slots.total) { index ->
            val isAvailable = index < slots.total - slots.used
            val action = if (isAvailable) strings.pdf.useSlot(slots.level) else strings.pdf.regainSlot(slots.level)
            Box(
                Modifier
                    .semantics { contentDescription = action }
                    .clip(CircleShape)
                    .clickable { onUsedChange(if (isAvailable) slots.used + 1 else slots.used - 1) }
                    .padding(3.dp)
                    .size(13.dp)
                    .border(1.5.dp, GrimoireColors.GoldPrimary, CircleShape)
                    .background(if (isAvailable) GrimoireColors.GoldPrimary else GrimoireColors.SurfaceLow, CircleShape)
            )
        }
    }
}

@Composable
internal fun SmallField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onEnter: () -> Unit = {}
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = GrimoireColors.ParchmentLight, fontSize = 13.sp),
        cursorBrush = SolidColor(GrimoireColors.GoldPrimary),
        modifier = modifier.onPreviewKeyEvent { event ->
            val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
            if (isEnter && event.type == KeyEventType.KeyDown) onEnter()
            isEnter
        },
        decorationBox = { input ->
            Box(
                Modifier
                    .height(30.dp)
                    .background(GrimoireColors.Background, RoundedCornerShape(4.dp))
                    .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) Text(placeholder, fontSize = 13.sp, maxLines = 1, color = GrimoireColors.ParchmentDim)
                input()
            }
        }
    )
}
