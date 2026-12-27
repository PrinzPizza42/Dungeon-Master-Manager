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
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The PDF linked to an entity, for example a character sheet. */
@Composable
fun EntityPdfTab(
    entity: Entity,
    isGlobal: Boolean,
    viewModel: EntityViewModel,
    modifier: Modifier = Modifier,
    entities: List<Entity> = emptyList(),
    projectPath: String = "",
    onOpenEntity: (Entity) -> Unit = {},
    onCreateEntity: ((initialName: String, onCreated: (entityId: String, name: String) -> Unit) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var problem by remember(entity.id) { mutableStateOf<String?>(null) }
    val pdfFile = remember(entity.pdfFilePath, isGlobal) { viewModel.entityPdfFile(entity.pdfFilePath, isGlobal) }

    fun choosePdf() {
        val source = pickFile(strings.pdf.selectPdf, onlyPdfs = true) ?: return
        problem = null
        if (!FileExtensions.isPdf(source.extension)) {
            problem = strings.pdf.notAPdf(source.name)
            return
        }
        scope.launch {
            try {
                viewModel.linkPdf(isGlobal, entity.id, source)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = strings.pdf.notLinked(e.message ?: e.toString())
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) }
        if (pdfFile != null) {
            PdfViewer(
                filePath = pdfFile.path,
                fileName = pdfFile.name,
                modifier = Modifier.weight(1f),
                menuItems = listOf(
                    PdfMenuItem(strings.pdf.linkOther) { choosePdf() },
                    PdfMenuItem(strings.pdf.unlink) { viewModel.unlinkPdf(isGlobal, entity.id) }
                ),
                entities = entities,
                projectPath = projectPath,
                onOpenEntity = onOpenEntity,
                onCreateEntity = onCreateEntity
            )
        } else {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                Text(
                    strings.pdf.noneLinked,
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
                    Text(strings.pdf.link)
                }
            }
        }
    }
}
