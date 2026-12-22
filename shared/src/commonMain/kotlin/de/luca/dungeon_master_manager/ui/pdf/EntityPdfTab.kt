package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.FileExtensions
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** The PDF linked to an entity, for example a character sheet. */
@Composable
fun EntityPdfTab(entity: Entity, isGlobal: Boolean, viewModel: EntityViewModel, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var problem by remember(entity.id) { mutableStateOf<String?>(null) }
    val pdfFile = remember(entity.pdfFilePath, isGlobal) { viewModel.entityPdfFile(entity.pdfFilePath, isGlobal) }

    fun choosePdf() {
        val source = pickPdfFile() ?: return
        problem = null
        if (!FileExtensions.isPdf(source.extension)) {
            problem = "'${source.name}' ist keine PDF-Datei."
            return
        }
        scope.launch {
            try {
                viewModel.linkPdf(isGlobal, entity.id, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Das PDF konnte nicht verknüpft werden: ${e.message ?: e}"
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
        if (pdfFile != null) {
            PdfViewer(filePath = pdfFile.path, fileName = pdfFile.name, modifier = Modifier.weight(1f)) {
                ToolbarButton("Ändern…") { choosePdf() }
                ToolbarButton("Verknüpfung lösen") { viewModel.unlinkPdf(isGlobal, entity.id) }
            }
        } else {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                Text(
                    "Noch kein PDF verknüpft. Es wird in den Ordner „PDFs“ kopiert, das Original bleibt unverändert.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = { choosePdf() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GrimoireColors.GoldPrimary,
                        contentColor = GrimoireColors.Background
                    )
                ) {
                    Text("+ PDF verknüpfen…")
                }
            }
        }
    }
}

private fun pickPdfFile(): File? {
    val dialog = FileDialog(null as Frame?, "PDF auswählen", FileDialog.LOAD)
    dialog.setFilenameFilter { _, name -> name.endsWith(".pdf", ignoreCase = true) }
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}
