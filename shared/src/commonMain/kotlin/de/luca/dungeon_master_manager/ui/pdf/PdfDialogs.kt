package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.*
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm")
private const val CONFIRM_TIME_MS = 4000L

@Composable
private fun PdfDialog(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(0.92f).heightIn(max = 560.dp),
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        color = GrimoireColors.GoldPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    ToolbarButton("Schließen", onClick = onClose)
                }
                content()
            }
        }
    }
}

@Composable
private fun Hint(text: String, isProblem: Boolean = false) = Text(
    text,
    fontSize = 12.sp,
    lineHeight = 17.sp,
    color = if (isProblem) MaterialTheme.colorScheme.error else GrimoireColors.ParchmentMuted
)

/** Asks once more before [onConfirm], in the button itself. */
@Composable
internal fun ConfirmButton(text: String, question: String, onConfirm: () -> Unit) {
    var isAsking by remember { mutableStateOf(false) }
    LaunchedEffect(isAsking) {
        if (isAsking) {
            delay(CONFIRM_TIME_MS)
            isAsking = false
        }
    }
    ToolbarButton(if (isAsking) question else text) {
        if (isAsking) onConfirm()
        isAsking = !isAsking
    }
}

/** Chooses the program for "Extern öffnen" and opens the PDF with it. */
@Composable
internal fun PdfProgramDialog(onOpen: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val chosen = AppSettingsRepository.settings.collectAsState().value.pdfProgramPath
    var programs by remember { mutableStateOf<List<PdfProgram>>(emptyList()) }
    LaunchedEffect(Unit) {
        programs = withContext(Dispatchers.IO) {
            val installed = PdfPrograms.installed()
            // A program picked by hand is not found automatically
            if (chosen == null || installed.any { it.path == chosen }) installed
            else installed + PdfProgram(PdfPrograms.nameOf(chosen), chosen)
        }
    }

    fun choose(path: String?) {
        scope.launch {
            AppSettingsRepository.setPdfProgramPath(path)
            onOpen()
            onClose()
        }
    }

    PdfDialog("Öffnen mit…", onClose) {
        Hint("„Extern öffnen“ benutzt ab dann immer dieses Programm. Zum Ausfüllen muss es PDF-Formulare speichern können.")
        LazyColumn(Modifier.weight(1f, fill = false)) {
            item { ProgramRow("Standardprogramm des Systems", isChosen = chosen == null) { choose(null) } }
            items(programs, key = { it.path }) { program ->
                ProgramRow(program.name, isChosen = program.path == chosen) { choose(program.path) }
            }
        }
        ToolbarButton("Anderes Programm wählen…") { pickFile("Programm auswählen")?.let { choose(it.path) } }
    }
}

@Composable
private fun ProgramRow(name: String, isChosen: Boolean, onClick: () -> Unit) {
    Text(
        (if (isChosen) "●  " else "○  ") + name,
        fontSize = 14.sp,
        color = if (isChosen) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentLight,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp)
    )
}

/** Replaces a PDF with a copy that was edited elsewhere, after showing what that changes. */
@Composable
internal fun PdfCopyDialog(pdf: File, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var isSearching by remember { mutableStateOf(true) }
    var copy by remember { mutableStateOf<File?>(null) }
    var comparison by remember { mutableStateOf<PdfComparison?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        copy = withContext(Dispatchers.IO) { findEditedCopy(pdf) }
        isSearching = false
    }
    LaunchedEffect(copy) {
        val other = copy ?: return@LaunchedEffect
        comparison = null
        problem = null
        try {
            comparison = DocumentSaver.withSavedFile(pdf.path) { comparePdfs(it, other) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = "Die Datei konnte nicht gelesen werden: ${e.reason()}"
        }
    }

    PdfDialog("Bearbeitete Kopie übernehmen", onClose) {
        val other = copy
        when {
            isSearching -> Hint("Suche im Ordner „Downloads“…")
            other == null -> Hint(
                "Im Ordner „Downloads“ liegt keine neuere Kopie von „${pdf.name}“. Wähle die Datei aus, die du im Browser oder einem anderen Programm gespeichert hast."
            )
            else -> Text(
                "${other.name}  ·  ${DATE_FORMAT.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(other.lastModified()), ZoneId.systemDefault()))}",
                fontSize = 14.sp,
                color = GrimoireColors.ParchmentLight
            )
        }
        problem?.let { Hint(it, isProblem = true) }
        comparison?.let { result ->
            when {
                result.totalFields > 0 && result.missingFields == result.totalFields ->
                    Hint("Diese Datei hat keines der Felder. Vermutlich wurde sie gedruckt statt gespeichert, oder es ist ein anderes PDF.", isProblem = true)
                result.missingFields > 0 ->
                    Hint("Dieser Datei fehlen ${result.missingFields} von ${result.totalFields} Feldern. Es ist vermutlich ein anderer Bogen.", isProblem = true)
            }
            Differences(result, before = "jetzt", after = "Kopie")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolbarButton(if (other == null) "Datei wählen…" else "Andere Datei wählen…") {
                pickFile("PDF auswählen", onlyPdfs = true)?.let { copy = it }
            }
            if (other != null) ToolbarButton("Übernehmen", enabled = comparison != null) {
                scope.launch {
                    val isDone = replacePdf(pdf, other, "Vor Übernahme einer Kopie") { problem = it }
                    if (isDone) {
                        NotificationCenter.success("Kopie übernommen. Der alte Stand liegt unter „Versionen“.")
                        onClose()
                    }
                }
            }
        }
    }
}

/** Lists earlier states of a PDF, and lets the user save and restore them. */
@Composable
internal fun PdfVersionsDialog(pdf: File, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var versions by remember { mutableStateOf<List<PdfVersion>>(emptyList()) }
    var label by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<File?>(null) }
    var comparison by remember { mutableStateOf<PdfComparison?>(null) }

    suspend fun reload() {
        versions = withContext(Dispatchers.IO) { PdfHistory.versionsOf(pdf) }
    }

    fun change(action: suspend () -> Unit) {
        scope.launch {
            problem = null
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.reason()
            }
            reload()
        }
    }

    LaunchedEffect(Unit) { reload() }

    PdfDialog("Versionen", onClose) {
        Hint("Der Stand vor der ersten Änderung eines Tages wird automatisch gesichert (die letzten 5). Eigene Stände bleiben, bis du sie löschst.")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun keep() = change {
                DocumentSaver.withSavedFile(pdf.path) { PdfHistory.keep(it, label.ifBlank { "Gesichert" }) }
                label = ""
            }
            SmallField(
                value = label,
                onValueChange = { label = it.take(PdfHistory.MAX_LABEL_LENGTH) },
                placeholder = "Name, z. B. Vor Stufe 4",
                modifier = Modifier.weight(1f),
                onEnter = ::keep
            )
            ToolbarButton("Stand sichern") { keep() }
        }
        problem?.let { Hint(it, isProblem = true) }
        if (versions.isEmpty()) Hint("Noch keine Versionen.")
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(versions, key = { it.file.path }) { version ->
                Column(
                    Modifier.fillMaxWidth().background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp)).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        if (version.isAutomatic) "Automatisch gesichert" else version.label.ifBlank { "Gesichert" },
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = GrimoireColors.ParchmentLight
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(DATE_FORMAT.format(version.createdAt), fontSize = 11.sp, color = GrimoireColors.ParchmentDim, modifier = Modifier.weight(1f))
                        ToolbarButton("Vergleichen") {
                            val isOpen = opened == version.file
                            opened = null
                            comparison = null
                            if (!isOpen) change {
                                comparison = DocumentSaver.withSavedFile(pdf.path) { comparePdfs(it, version.file) }
                                opened = version.file
                            }
                        }
                        ToolbarButton("Wiederherstellen") {
                            scope.launch {
                                if (replacePdf(pdf, version.file, "Vor Wiederherstellung") { problem = it }) {
                                    NotificationCenter.success("Version vom ${DATE_FORMAT.format(version.createdAt)} wiederhergestellt.")
                                    onClose()
                                }
                            }
                        }
                        ConfirmButton("Löschen", "Wirklich löschen?") {
                            change { withContext(Dispatchers.IO) { version.file.delete() } }
                        }
                    }
                    if (opened == version.file) comparison?.let { Differences(it, before = "jetzt", after = "Version") }
                }
            }
        }
    }
}

@Composable
private fun Differences(comparison: PdfComparison, before: String, after: String) {
    if (comparison.differences.isEmpty() && comparison.calculatedDifferences == 0) {
        if (comparison.missingFields == 0) Hint("Kein Unterschied in den Feldern.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Hint("Unterschiede ($before → $after):")
        for (difference in comparison.differences.take(MAX_SHOWN_DIFFERENCES)) {
            fun short(text: String) = text.replace('\n', ' ').ifBlank { "leer" }.let { if (it.length > 60) it.take(60) + "…" else it }
            Text(
                "${difference.fieldName}: ${short(difference.before)} → ${short(difference.after)}",
                fontSize = 12.sp,
                color = GrimoireColors.ParchmentLight
            )
        }
        val more = listOfNotNull(
            (comparison.differences.size - MAX_SHOWN_DIFFERENCES).takeIf { it > 0 }?.let { "$it weitere Felder" },
            comparison.calculatedDifferences.takeIf { it > 0 }?.let { if (it == 1) "1 berechnetes Feld" else "$it berechnete Felder" }
        )
        if (more.isNotEmpty()) Hint("und ${more.joinToString(" und ")}")
    }
}

private const val MAX_SHOWN_DIFFERENCES = 12

/** Replaces the content of [pdf] with [source] and keeps the old one as a version. */
private suspend fun replacePdf(pdf: File, source: File, label: String, onProblem: (String) -> Unit): Boolean = try {
    DocumentSaver.withSavedFile(pdf.path) { file ->
        val content = source.readBytes()
        PdfHistory.keep(file, label)
        file.writeBytesAtomically(content)
    }
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onProblem("Das PDF konnte nicht ersetzt werden: ${e.reason()}")
    false
}

internal fun pickFile(title: String, onlyPdfs: Boolean = false): File? {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
    if (onlyPdfs) dialog.setFilenameFilter { _, name -> name.endsWith(".pdf", ignoreCase = true) }
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}
