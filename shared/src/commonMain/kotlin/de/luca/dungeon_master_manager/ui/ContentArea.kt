package de.luca.dungeon_master_manager.ui

import de.luca.dungeon_master_manager.data.PdfTarget
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.EditorTab
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.FileExtensions
import de.luca.dungeon_master_manager.data.FinishedFights
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.toLinkEntity
import de.luca.dungeon_master_manager.i18n.formatFileSize
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.openWithSystem
import de.luca.dungeon_master_manager.ui.pdf.PdfViewer
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.viewmodel.MapNoteFocusTarget
import java.io.File

/**
 * Dispatches content rendering based on the active tab's file extension.
 */
@Composable
fun ContentArea(
    activeTab: EditorTab?,
    fileContent: String?,
    isLoading: Boolean,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenEntityPopout: (String) -> Unit = {},
    onOpenImageInTab: (String) -> Unit = {},
    entities: List<de.luca.dungeonmastermanager.database.Entity> = emptyList(),
    projectPath: String = "",
    targetMapMarkerId: String? = null,
    onMarkerFocused: (() -> Unit)? = null,
    targetMapNote: MapNoteFocusTarget? = null,
    onMapNoteFocused: (() -> Unit)? = null,
    pdfTarget: PdfTarget? = null,
    onPdfTargetShown: () -> Unit = {},
    onSave: (() -> Unit)? = null,
    loadError: String? = null,
    onOpenFight: (FightRequest) -> Unit = {}
) {
    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        when {
            activeTab == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            strings.files.openFromSidebar,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        strings.common.loading,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            loadError != null -> {
                // No editor here: typing into it would overwrite the file that could not be read
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        strings.files.couldNotRead(activeTab.fileName, loadError),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            else -> {
                // Use viewer based on file extension with smooth crossfade
                Crossfade(
                    targetState = activeTab.filePath,
                    animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
                    label = "ContentAreaCrossfade"
                ) { _ ->
                    when {
                        FileExtensions.isMarkdown(activeTab.extension) -> key(activeTab.filePath) {
                            val encounters = remember(projectPath) {
                                if (projectPath.isNotBlank()) PreparedEncounters.of(projectPath) else null
                            }
                            val finished = remember(projectPath) {
                                if (projectPath.isNotBlank()) FinishedFights.of(projectPath) else null
                            }
                            LaunchedEffect(encounters) { encounters?.load() }
                            LaunchedEffect(finished) { finished?.load() }

                            val encounterList = encounters?.all.orEmpty()
                            val finishedMap = finished?.all.orEmpty()
                            val fightLinks = remember(encounterList, finishedMap) {
                                val encounterIds = encounterList.mapTo(HashSet()) { it.id }
                                val activeLinks = encounterList.map { it.toLinkEntity() to it.id }
                                val deletedFinishedLinks = finishedMap.values
                                    .filter { it.encounterId !in encounterIds }
                                    .sortedBy { it.name.lowercase() }
                                    .map { it.toLinkEntity() to it.encounterId }
                                activeLinks + deletedFinishedLinks
                            }
                            val editorEntities = remember(entities, fightLinks) {
                                entities + fightLinks.map { it.first }
                            }
                            val fightIdByLinkName = remember(fightLinks) {
                                fightLinks.associate { (entity, fightId) -> entity.name to fightId }
                            }

                            MarkdownEditor(
                                content = fileContent ?: "",
                                onContentChange = onContentChange,
                                modifier = Modifier.fillMaxSize(),
                                onOpenEntityPopout = { name ->
                                    val fightId = fightIdByLinkName[name]
                                    if (fightId != null) {
                                        onOpenFight(FightRequest(fightId))
                                    } else {
                                        onOpenEntityPopout(name)
                                    }
                                },
                                onOpenImageInTab = onOpenImageInTab,
                                projectPath = projectPath,
                                entities = editorEntities,
                                onSave = onSave
                            )
                        }
                        FileExtensions.isMap(activeTab.extension) -> key(activeTab.filePath) {
                            MapViewer(
                                projectPath = projectPath,
                                content = fileContent ?: "",
                                onContentChange = onContentChange,
                                onOpenEntityPopout = onOpenEntityPopout,
                                initialFocusMarkerId = targetMapMarkerId,
                                onMarkerFocused = onMarkerFocused,
                                initialFocusNote = targetMapNote,
                                onMapNoteFocused = onMapNoteFocused,
                                onOpenFight = onOpenFight,
                                mapFilePath = activeTab.filePath
                            )
                        }
                        FileExtensions.isImage(activeTab.extension) -> key(activeTab.filePath) {
                            ImageViewer(
                                filePath = activeTab.filePath,
                                fileName = activeTab.fileName,
                                modifier = Modifier.fillMaxSize(),
                                projectPath = projectPath
                            )
                        }
                        FileExtensions.isPdf(activeTab.extension) -> key(activeTab.filePath) {
                            PdfViewer(
                                filePath = activeTab.filePath,
                                fileName = activeTab.fileName,
                                modifier = Modifier.fillMaxSize(),
                                target = pdfTarget,
                                onTargetShown = onPdfTargetShown
                            )
                        }
                        FileExtensions.isText(activeTab.extension) -> key(activeTab.filePath) {
                            PlainTextEditor(
                                content = fileContent ?: "",
                                onContentChange = onContentChange,
                                fileName = activeTab.fileName,
                                modifier = Modifier.fillMaxSize(),
                                onSave = onSave
                            )
                        }
                        else -> key(activeTab.filePath) {
                            ExternalFileContentView(
                                filePath = activeTab.filePath,
                                fileName = activeTab.fileName,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Preview and external open view for arbitrary file types not directly editable inside the app.
 */
@Composable
fun ExternalFileContentView(
    filePath: String,
    fileName: String,
    modifier: Modifier = Modifier
) {
    val file = File(filePath)
    val ext = file.extension.lowercase()
    val exists = file.exists()
    val fileSizeFormatted = if (exists) {
        formatFileSize(file.length())
    } else {
        strings.errors.fileNotFound
    }

    val icon = when {
        FileExtensions.isAudio(ext) -> "🎵"
        FileExtensions.isArchive(ext) -> "📦"
        else -> "📄"
    }

    Box(
        modifier = modifier.background(GrimoireColors.Background).padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(8.dp))
                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(8.dp))
                .padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(icon, fontSize = 48.sp)

                Text(
                    text = fileName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = GrimoireColors.GoldPrimary
                )

                Text(
                    text = strings.files.format(".${ext.uppercase()} • $fileSizeFormatted"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GrimoireColors.ParchmentMuted
                )

                Text(
                    text = strings.files.notEditable,
                    style = MaterialTheme.typography.bodySmall,
                    color = GrimoireColors.ParchmentDim
                )

                Spacer(Modifier.height(4.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            openWithSystem(file)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrimoireColors.GoldPrimary,
                            contentColor = GrimoireColors.Background
                        ),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(strings.files.openInDefaultApp, fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            openWithSystem(file.parentFile ?: file)
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = GrimoireColors.ParchmentLight
                        ),
                        shape = RoundedCornerShape(4.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, GrimoireColors.BorderBronze)
                    ) {
                        Text(strings.files.showFolder)
                    }
                }
            }
        }
    }
}

/**
 * Raw text viewer for unknown file types.
 */
@Composable
fun RawTextContentView(content: String, modifier: Modifier = Modifier) {
    val scrollState = rememberScrollState()
    Box(modifier = modifier.padding(16.dp).verticalScroll(scrollState)) {
        Text(
            content,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
        )
    }
}

/**
 * Placeholder for content types not yet implemented.
 */
@Composable
fun PlaceholderContentView(title: String, message: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
