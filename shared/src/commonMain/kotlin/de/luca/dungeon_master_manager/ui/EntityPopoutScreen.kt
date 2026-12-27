package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.EntityPopoutRequest
import de.luca.dungeon_master_manager.data.GlobalFileOpener
import de.luca.dungeon_master_manager.data.woundText
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.GrimoireTitleBar
import de.luca.dungeon_master_manager.ui.components.rememberEntityImage
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.ui.pdf.EntityPdfTab
import de.luca.dungeon_master_manager.ui.pdf.SheetBar
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.awt.Window

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntityPopoutScreen(
    request: EntityPopoutRequest,
    onClose: () -> Unit,
    onOpenEntityPopout: (EntityPopoutRequest) -> Unit,
    onOpenFileInMain: ((File) -> Unit)? = null,
    window: Window? = null,
    windowState: androidx.compose.ui.window.WindowState? = null,
    title: String = request.entityName,
    initialTab: Int = 0,
    onTabChange: (Int) -> Unit = {},
    /** True while a dialog is open that would lose its input if this screen disappeared. */
    onDialogChange: (Boolean) -> Unit = {}
) {
    GrimoireTheme {
        val coroutineScope = rememberCoroutineScope()
        val viewModel = rememberEntityViewModel(request.projectPath.ifBlank { null })
        var showEditDialog by remember { mutableStateOf(false) }
        var showLinkFileDialog by remember { mutableStateOf(false) }
        var selectedTabIndex by remember { mutableStateOf(initialTab) }
        LaunchedEffect(selectedTabIndex) { onTabChange(selectedTabIndex) }
        val isDialogOpen = showEditDialog || showLinkFileDialog
        LaunchedEffect(isDialogOpen) { onDialogChange(isDialogOpen) }

        val projectEnts by viewModel.projectEntities.collectAsState()
        val globalEnts by viewModel.globalEntities.collectAsState()

        var targetEntityId by remember { mutableStateOf(request.entityId) }
        var isGlobalEntity by remember { mutableStateOf(false) }
        var initialized by remember { mutableStateOf(false) }

        val entity = remember(projectEnts, globalEnts, targetEntityId, initialized, request.entityName) {
            val pMatch = if (request.projectPath.isNotBlank()) {
                projectEnts.find { 
                    if (targetEntityId != null) it.id == targetEntityId else it.name == request.entityName 
                }
            } else null

            if (pMatch != null) {
                isGlobalEntity = false
                pMatch
            } else {
                val gMatch = globalEnts.find { 
                    if (targetEntityId != null) it.id == targetEntityId else it.name == request.entityName 
                }
                if (gMatch != null) {
                    isGlobalEntity = true
                    gMatch
                } else null
            }
        }

        fun getNotesBaseDir(isGlobal: Boolean): File {
            return if (isGlobal) {
                ProjectRepository.globalNotesDir
            } else {
                File(request.projectPath)
            }
        }

        var fileContent by remember { mutableStateOf<String?>(null) }
        var isLoading by remember { mutableStateOf(true) }
        var loadError by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(entity?.notesFilePath, isGlobalEntity) {
            isLoading = true
            loadError = null
            if (entity?.notesFilePath != null) {
                withContext(Dispatchers.IO) {
                    val baseDir = getNotesBaseDir(isGlobalEntity)
                    val file = File(baseDir, entity.notesFilePath)
                    fileContent = null
                    if (file.exists() && file.isFile) {
                        try {
                            fileContent = DocumentSaver.read(file.path)
                        } catch (e: IOException) {
                            loadError = e.message ?: e.toString()
                        }
                    }
                }
            } else {
                fileContent = null
            }
            isLoading = false
            initialized = true
        }

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (window != null && windowState != null) {
                    GrimoireTitleBar(
                        window = window,
                        title = title,
                        windowState = windowState,
                        onCloseRequest = onClose
                    )
                }

                if (isLoading) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = GrimoireColors.GoldPrimary)
                    }
                } else if (entity == null) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            strings.entities.notFound(request.entityName),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    // Toolbar
                    Surface(color = GrimoireColors.Surface) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val textColor = MaterialTheme.colorScheme.onSurface
                            val entityColor = remember(entity.color) {
                                if (entity.color != null) {
                                    try {
                                        Color(entity.color.toULong())
                                    } catch (e: Exception) {
                                        textColor
                                    }
                                } else {
                                    textColor
                                }
                            }

                            val headerImageFile = remember(entity.imageFilePath, isGlobalEntity) {
                                viewModel.resolveEntityImageFile(entity.imageFilePath, isGlobalEntity)
                            }
                            val headerImageBitmap = rememberEntityImage(headerImageFile, maxDimension = 128)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                // Permanent Portrait Avatar Token
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(GrimoireColors.SurfaceLow)
                                        .border(2.dp, entityColor, CircleShape)
                                        .clickable { selectedTabIndex = 1 },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (headerImageBitmap != null) {
                                        Image(
                                            bitmap = headerImageBitmap,
                                            contentDescription = entity.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(entityColor.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = entity.name.trim().take(1).uppercase().ifBlank { "?" },
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = entityColor
                                            )
                                        }
                                    }
                                }

                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = entity.name,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = entityColor
                                        )
                                        Box(
                                            modifier = Modifier
                                                .background(entityColor.copy(alpha = 0.18f), RoundedCornerShape(4.dp))
                                                .border(1.dp, entityColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = strings.entities.typeName(entity.type).uppercase(),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp,
                                                color = entityColor
                                            )
                                        }
                                        entity.woundText()?.let {
                                            Text(it, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GrimoireColors.CrimsonError)
                                        }
                                    }
                                    if (isGlobalEntity) {
                                        Text(
                                            text = strings.entities.globalEntity,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { showEditDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GrimoireColors.GoldPrimary,
                                    contentColor = GrimoireColors.Background
                                )
                            ) {
                                Text(strings.common.edit)
                            }
                        }
                    }

                    remember(entity.pdfFilePath, isGlobalEntity) { viewModel.entityPdfFile(entity.pdfFilePath, isGlobalEntity) }
                        ?.let { SheetBar(it) }

                    PrimaryTabRow(
                        selectedTabIndex = selectedTabIndex,
                        containerColor = GrimoireColors.SurfaceLow,
                        contentColor = GrimoireColors.GoldPrimary,
                        indicator = {
                            TabRowDefaults.PrimaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(selectedTabIndex),
                                color = GrimoireColors.GoldPrimary
                            )
                        }
                    ) {
                        Tab(
                            selected = selectedTabIndex == 0,
                            onClick = { selectedTabIndex = 0 },
                            text = {
                                Text(
                                    strings.entities.notesTab,
                                    color = if (selectedTabIndex == 0) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
                                    fontWeight = if (selectedTabIndex == 0) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                        Tab(
                            selected = selectedTabIndex == 1,
                            onClick = { selectedTabIndex = 1 },
                            text = {
                                Text(
                                    strings.entities.portraitTab,
                                    color = if (selectedTabIndex == 1) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
                                    fontWeight = if (selectedTabIndex == 1) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                        Tab(
                            selected = selectedTabIndex == 2,
                            onClick = { selectedTabIndex = 2 },
                            text = {
                                Text(
                                    "PDF",
                                    color = if (selectedTabIndex == 2) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
                                    fontWeight = if (selectedTabIndex == 2) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                        Tab(
                            selected = selectedTabIndex == 3,
                            onClick = { selectedTabIndex = 3 },
                            text = {
                                Text(
                                    strings.entities.backlinksTab,
                                    color = if (selectedTabIndex == 3) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
                                    fontWeight = if (selectedTabIndex == 3) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        )
                    }

                    GrimoireDivider()

                    if (selectedTabIndex == 0) {
                        // --- NOTES TAB ---
                        if (fileContent != null) {
                            val entitiesList = remember(projectEnts, globalEnts) {
                                val list = mutableListOf<de.luca.dungeonmastermanager.database.Entity>()
                                list.addAll(globalEnts)
                                list.addAll(projectEnts)
                                list
                            }

                            Box(modifier = Modifier.weight(1f).padding(16.dp)) {
                                MarkdownEditor(
                                    content = fileContent ?: "",
                                    onContentChange = { newContent ->
                                        fileContent = newContent
                                        entity.notesFilePath?.let { notesPath ->
                                            val file = File(getNotesBaseDir(isGlobalEntity), notesPath)
                                            DocumentSaver.schedule(file.path, newContent)
                                        }
                                    },
                                    onOpenEntityPopout = { nestedEntityName ->
                                        onOpenEntityPopout(EntityPopoutRequest(nestedEntityName, request.projectPath))
                                    },
                                    onOpenImageInTab = { relativeOrAbsolutePath ->
                                        val file = resolveImageFile(relativeOrAbsolutePath, request.projectPath)
                                        if (file != null && file.exists() && file.isFile) {
                                            onOpenFileInMain?.invoke(file) ?: GlobalFileOpener.openFile(file)
                                        }
                                    },
                                    projectPath = request.projectPath,
                                    entities = entitiesList
                                )
                            }
                        } else if (loadError != null) {
                            Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    strings.entities.notesNotRead(loadError.orEmpty()),
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(24.dp)
                                )
                            }
                        } else {
                            Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        strings.entities.noNotes,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Button(
                                            onClick = {
                                                coroutineScope.launch {
                                                    val newPath = NotificationCenter.reportingFailure(strings.entities.notesNotCreated) {
                                                        viewModel.createTemplateFile(
                                                            isGlobal = isGlobalEntity,
                                                            entityName = entity.name,
                                                            entityType = entity.type
                                                        )
                                                    } ?: return@launch
                                                    targetEntityId = entity.id
                                                    viewModel.updateEntity(
                                                        isGlobal = isGlobalEntity,
                                                        id = entity.id,
                                                        name = entity.name,
                                                        type = entity.type,
                                                        color = entity.color,
                                                        notesFilePath = newPath,
                                                        imageFilePath = entity.imageFilePath
                                                    )
                                                    val baseDir = getNotesBaseDir(isGlobalEntity)
                                                    val file = File(baseDir, newPath)
                                                    if (file.exists() && file.isFile) {
                                                        fileContent = file.readText()
                                                    }
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = GrimoireColors.GoldPrimary,
                                                contentColor = GrimoireColors.Background
                                            )
                                        ) {
                                            Text(strings.entities.createNotes)
                                        }

                                        OutlinedButton(
                                            onClick = { showLinkFileDialog = true },
                                            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GrimoireColors.GoldPrimary)
                                        ) {
                                            Text(strings.entities.linkNotes)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (selectedTabIndex == 2) {
                        // --- PDF TAB ---
                        val entitiesList = remember(projectEnts, globalEnts) {
                            globalEnts + projectEnts
                        }
                        var pendingCreateEntity by remember { mutableStateOf<Pair<String, (String, String) -> Unit>?>(null) }
                        EntityPdfTab(
                            entity = entity,
                            isGlobal = isGlobalEntity,
                            viewModel = viewModel,
                            modifier = Modifier.weight(1f),
                            entities = entitiesList,
                            projectPath = request.projectPath,
                            onOpenEntity = { ent ->
                                onOpenEntityPopout(EntityPopoutRequest(ent.name, request.projectPath))
                            },
                            onCreateEntity = { initialName, onCreated ->
                                pendingCreateEntity = initialName to onCreated
                            }
                        )
                        pendingCreateEntity?.let { (initialName, onCreated) ->
                            CreateEntityDialog(
                                isGlobal = isGlobalEntity,
                                viewModel = viewModel,
                                initialName = initialName,
                                onDismiss = { pendingCreateEntity = null },
                                onCreate = { name, type, color, notesPath, imagePath, combat ->
                                    val newId = viewModel.addEntityReturningId(
                                        isGlobal = isGlobalEntity,
                                        name = name,
                                        type = type,
                                        color = color,
                                        notesFilePath = notesPath.ifBlank { null },
                                        imageFilePath = imagePath,
                                        combat = combat
                                    )
                                    pendingCreateEntity = null
                                    onCreated(newId, name)
                                }
                            )
                        }
                    } else if (selectedTabIndex == 3) {
                        // --- BACKLINKS TAB ---
                        val entitiesList = remember(projectEnts, globalEnts) {
                            globalEnts + projectEnts
                        }
                        EntityBacklinksTab(
                            entity = entity,
                            isGlobal = isGlobalEntity,
                            projectPath = request.projectPath,
                            entities = entitiesList,
                            onNavigate = { backlink ->
                                when (backlink.kind) {
                                    de.luca.dungeon_master_manager.data.BacklinkSourceKind.MARKDOWN -> {
                                        GlobalFileOpener.navigate(
                                            de.luca.dungeon_master_manager.data.NavigationTarget.FileTarget(
                                                File(backlink.filePath),
                                                backlink.lineIndex
                                            )
                                        )
                                    }
                                    de.luca.dungeon_master_manager.data.BacklinkSourceKind.MAP_MARKER -> {
                                        backlink.markerId?.let { mid ->
                                            GlobalFileOpener.navigate(
                                                de.luca.dungeon_master_manager.data.NavigationTarget.MapMarkerTarget(
                                                    backlink.filePath,
                                                    mid
                                                )
                                            )
                                        }
                                    }
                                    de.luca.dungeon_master_manager.data.BacklinkSourceKind.MAP_NOTE -> {
                                        if (backlink.noteId != null && backlink.mapX != null && backlink.mapY != null) {
                                            GlobalFileOpener.navigate(
                                                de.luca.dungeon_master_manager.data.NavigationTarget.MapNoteTarget(
                                                    backlink.filePath,
                                                    backlink.noteId,
                                                    backlink.mapX,
                                                    backlink.mapY
                                                )
                                            )
                                        }
                                    }
                                    de.luca.dungeon_master_manager.data.BacklinkSourceKind.PDF_FIELD,
                                    de.luca.dungeon_master_manager.data.BacklinkSourceKind.PDF_PIN -> {
                                        backlink.pdfTarget?.let { target ->
                                            GlobalFileOpener.navigate(
                                                de.luca.dungeon_master_manager.data.NavigationTarget.PdfLocationTarget(target)
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        // --- PORTRAIT / IMAGE TAB ---
                        val imageFile = remember(entity.imageFilePath, isGlobalEntity) {
                            viewModel.resolveEntityImageFile(entity.imageFilePath, isGlobalEntity)
                        }
                        val imageBitmap = rememberEntityImage(imageFile, maxDimension = 1600)

                        Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (imageBitmap != null) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val entityColor = remember(entity.color) {
                                        if (entity.color != null) {
                                            try { Color(entity.color.toULong()) } catch (_: Exception) { GrimoireColors.GoldPrimary }
                                        } else GrimoireColors.GoldPrimary
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .fillMaxWidth(0.9f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(2.dp, entityColor, RoundedCornerShape(8.dp))
                                            .background(GrimoireColors.SurfaceCard)
                                            .pointerHoverIcon(if (imageFile != null && imageFile.exists()) PointerIcon.Hand else PointerIcon.Default)
                                            .clickable(enabled = imageFile != null && imageFile.exists()) {
                                                imageFile?.let { file ->
                                                    onOpenFileInMain?.invoke(file) ?: GlobalFileOpener.openFile(file)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = imageBitmap,
                                            contentDescription = entity.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    Spacer(Modifier.height(16.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                val file = pickExternalImageFile()
                                                if (file != null && file.exists()) {
                                                    val importedPath = NotificationCenter.reportingFailure(strings.entities.imageNotImported) {
                                                        viewModel.importEntityImage(file, isGlobalEntity, entity.name)
                                                    } ?: return@OutlinedButton
                                                    targetEntityId = entity.id
                                                    viewModel.updateEntity(
                                                        isGlobal = isGlobalEntity,
                                                        id = entity.id,
                                                        name = entity.name,
                                                        type = entity.type,
                                                        color = entity.color,
                                                        notesFilePath = entity.notesFilePath,
                                                        imageFilePath = importedPath
                                                    )
                                                }
                                            },
                                            border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = GrimoireColors.GoldPrimary)
                                        ) {
                                            Text(strings.entities.changeImage)
                                        }

                                        TextButton(
                                            onClick = {
                                                targetEntityId = entity.id
                                                viewModel.updateEntity(
                                                    isGlobal = isGlobalEntity,
                                                    id = entity.id,
                                                    name = entity.name,
                                                    type = entity.type,
                                                    color = entity.color,
                                                    notesFilePath = entity.notesFilePath,
                                                    imageFilePath = null
                                                )
                                            },
                                            colors = ButtonDefaults.textButtonColors(contentColor = GrimoireColors.CrimsonError)
                                        ) {
                                            Text(strings.entities.removeImage)
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        strings.entities.noPortraitSet,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Button(
                                        onClick = {
                                            val file = pickExternalImageFile()
                                            if (file != null && file.exists()) {
                                                val importedPath = NotificationCenter.reportingFailure(strings.entities.imageNotImported) {
                                                    viewModel.importEntityImage(file, isGlobalEntity, entity.name)
                                                } ?: return@Button
                                                targetEntityId = entity.id
                                                viewModel.updateEntity(
                                                    isGlobal = isGlobalEntity,
                                                    id = entity.id,
                                                    name = entity.name,
                                                    type = entity.type,
                                                    color = entity.color,
                                                    notesFilePath = entity.notesFilePath,
                                                    imageFilePath = importedPath
                                                )
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GrimoireColors.GoldPrimary,
                                            contentColor = GrimoireColors.Background
                                        )
                                    ) {
                                        Text(strings.entities.addImage)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showEditDialog && entity != null) {
            CreateEntityDialog(
                isGlobal = isGlobalEntity,
                viewModel = viewModel,
                initialEntity = entity,
                onDismiss = { showEditDialog = false },
                onCreate = { name, type, color, notesPath, imagePath, combat ->
                    targetEntityId = entity.id
                    viewModel.updateEntity(isGlobalEntity, entity.id, name, type, color, notesPath, imagePath, combat)
                    showEditDialog = false
                }
            )
        }

        if (showLinkFileDialog && entity != null) {
            NotesFilePickerDialog(
                isGlobal = isGlobalEntity,
                entityName = entity.name,
                entityType = entity.type,
                viewModel = viewModel,
                onDismiss = { showLinkFileDialog = false },
                onFileSelected = { selectedPath ->
                    targetEntityId = entity.id
                    viewModel.updateEntity(
                        isGlobal = isGlobalEntity,
                        id = entity.id,
                        name = entity.name,
                        type = entity.type,
                        color = entity.color,
                        notesFilePath = selectedPath,
                        imageFilePath = entity.imageFilePath
                    )
                    showLinkFileDialog = false
                }
            )
        }
    }
}

private fun pickExternalImageFile(): File? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, strings.entities.selectImageTitle, java.awt.FileDialog.LOAD)
    dialog.setFilenameFilter { _, name ->
        val lower = name.lowercase()
        lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".svg")
    }
    dialog.isVisible = true
    val dir = dialog.directory
    val file = dialog.file
    return if (dir != null && file != null) File(dir, file) else null
}
