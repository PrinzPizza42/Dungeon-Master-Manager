package de.luca.dungeon_master_manager.viewmodel

import de.luca.dungeon_master_manager.data.PdfTarget
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.EditorTab
import de.luca.dungeon_master_manager.data.FileExtensions
import de.luca.dungeon_master_manager.data.FileNode
import de.luca.dungeon_master_manager.data.FileService
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.ProjectInfo
import de.luca.dungeon_master_manager.data.quotedNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files

enum class ConflictAction { OVERWRITE, RENAME, SKIP }
data class ConflictDecision(val action: ConflictAction, val applyToAll: Boolean)

data class FileConflictPrompt(
    val fileName: String,
    val targetFolderDisplayName: String,
    val remainingFilesCount: Int,
    val onDecision: (ConflictDecision) -> Unit,
    val onCancelBatch: () -> Unit,
)

/** The document shown in the main editor. Path and content change together, so they can never be mixed up. */
data class ActiveDocument(
    val path: String? = null,
    val content: String? = null,
    val isLoading: Boolean = false,
    /** Set when the file could not be read. There is no editable content then. */
    val loadError: String? = null,
)

class ProjectEditorViewModel(
    val project: ProjectInfo,
) : ViewModel() {
    private val fileService = FileService()

    /** Held while a file already has its new path on disk, but the open editors may still have the old one. */
    private val relocation = Mutex()

    // File tree
    private val _fileTree = MutableStateFlow<FileNode?>(null)
    val fileTree: StateFlow<FileNode?> = _fileTree

    private val _expandedPaths = MutableStateFlow<Set<String>>(emptySet())
    val expandedPaths: StateFlow<Set<String>> = _expandedPaths

    // Tabs
    private val _openTabs = MutableStateFlow<List<EditorTab>>(emptyList())
    val openTabs: StateFlow<List<EditorTab>> = _openTabs

    data class PoppedOutTab(val tab: EditorTab, val focusTrigger: Int = 0)
    private val _poppedOutTabs = MutableStateFlow<List<PoppedOutTab>>(emptyList())
    val poppedOutTabs: StateFlow<List<PoppedOutTab>> = _poppedOutTabs

    private val _activeTabPath = MutableStateFlow<String?>(null)
    val activeTabPath: StateFlow<String?> = _activeTabPath

    private val _activeDocument = MutableStateFlow(ActiveDocument())
    val activeDocument: StateFlow<ActiveDocument> = _activeDocument

    private val _entityColors = MutableStateFlow<Map<String, String>>(emptyMap())
    val entityColors: StateFlow<Map<String, String>> = _entityColors

    // Conflicts
    private val _pendingConflict = MutableStateFlow<FileConflictPrompt?>(null)
    val pendingConflict: StateFlow<FileConflictPrompt?> = _pendingConflict

    val searchService = de.luca.dungeon_master_manager.data.UniversalSearchService(project.path)
    private val _isFileSearchOpen = MutableStateFlow(false)
    val isFileSearchOpen: StateFlow<Boolean> = _isFileSearchOpen

    private val _targetMapMarkerId = MutableStateFlow<String?>(null)
    val targetMapMarkerId: StateFlow<String?> = _targetMapMarkerId

    init {
        loadFileTree()
        loadEntityColors()
    }

    fun openFileSearch() {
        searchService.invalidateCache()
        _isFileSearchOpen.value = true
    }

    fun closeFileSearch() {
        _isFileSearchOpen.value = false
    }

    fun toggleFileSearch() {
        if (_isFileSearchOpen.value) {
            closeFileSearch()
        } else {
            openFileSearch()
        }
    }

    fun openHeading(filePath: String, headingIndex: Int) {
        val file = File(filePath)
        if (file.exists()) {
            openFile(FileNode(name = file.name, path = file.absolutePath, isDirectory = false))
        }
    }

    fun openMapAtMarker(mapFilePath: String, markerId: String) {
        _targetMapMarkerId.value = markerId
        val file = File(mapFilePath)
        if (file.exists()) {
            openFile(FileNode(name = file.name, path = file.absolutePath, isDirectory = false))
        }
    }

    private val _pdfTarget = MutableStateFlow<PdfTarget?>(null)
    /** Where to scroll in a PDF that was opened from the search. */
    val pdfTarget: StateFlow<PdfTarget?> = _pdfTarget

    fun openPdfAt(target: PdfTarget) {
        _pdfTarget.value = target
        val file = File(target.path)
        if (file.exists()) {
            openFile(FileNode(name = file.name, path = file.absolutePath, isDirectory = false))
        }
    }

    fun clearPdfTarget() {
        _pdfTarget.value = null
    }

    fun clearTargetMapMarkerId() {
        _targetMapMarkerId.value = null
    }

    fun expandTargetDir(targetDirPath: String) {
        val pathsToAdd = mutableSetOf<String>()
        var current: File? = File(targetDirPath)
        val rootCanonical = try { File(project.path).canonicalFile } catch (_: Exception) { File(project.path) }
        while (current != null) {
            pathsToAdd.add(current.absolutePath)
            if (try { current.canonicalFile == rootCanonical } catch (_: Exception) { false }) break
            current = current.parentFile
        }
        _expandedPaths.value = _expandedPaths.value + pathsToAdd
    }

    fun loadEntityColors() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val db = de.luca.dungeon_master_manager.data.DatabaseHelper.getProjectDatabase(project.path)
                val globalDb = de.luca.dungeon_master_manager.data.DatabaseHelper.globalDatabase
                
                val projectEntities = db.entityQueries.selectAll().executeAsList()
                val globalEntities = globalDb.entityQueries.selectAll().executeAsList()
                
                val colorMap = mutableMapOf<String, String>()
                // Global entities lower priority than project entities (project overwrites global)
                globalEntities.forEach { entity ->
                    if (entity.color != null) colorMap[entity.name] = entity.color
                }
                projectEntities.forEach { entity ->
                    if (entity.color != null) colorMap[entity.name] = entity.color
                }
                
                _entityColors.value = colorMap
            }
        }
    }

    fun loadFileTree() {
        viewModelScope.launch {
            val tree = fileService.buildFileTree(project.path)
            _fileTree.value = tree
            // Auto-expand the root
            _expandedPaths.value = _expandedPaths.value + tree.path

            relocation.withLock { closeMissingFiles() }
        }
    }

    /** Closes open tabs and popped-out tabs whose files no longer exist on disk. */
    private fun closeMissingFiles() {
        val missingTabs = _openTabs.value.filterNot { File(it.filePath).exists() }
        for (missing in missingTabs) {
            closeTab(missing.filePath)
        }
        val missingPopped = _poppedOutTabs.value.filterNot { File(it.tab.filePath).exists() }
        for (missing in missingPopped) {
            closePoppedOutTab(missing.tab.filePath)
        }
        // Our own changes update or close their editors themselves, so these were removed by another program
        val missingNames = missingTabs.map { it.fileName } + missingPopped.map { it.tab.fileName }
        if (missingNames.isNotEmpty()) {
            NotificationCenter.warning("Geschlossen, weil nicht mehr vorhanden: ${quotedNames(missingNames)}")
        }
    }

    fun onDragTransferCompleted(filePath: String) {
        viewModelScope.launch {
            delay(150)
            loadFileTree()
            if (!File(filePath).exists()) {
                closeTab(filePath)
                closePoppedOutTab(filePath)
            }
        }
    }

    fun toggleExpanded(path: String) {
        _expandedPaths.value = if (path in _expandedPaths.value) {
            _expandedPaths.value - path
        } else {
            _expandedPaths.value + path
        }
    }

    fun popOutTab(filePath: String) {
        val tab = _openTabs.value.find { it.filePath == filePath } ?: return
        closeTab(filePath)
        val poppedIndex = _poppedOutTabs.value.indexOfFirst { it.tab.filePath == filePath }
        if (poppedIndex != -1) {
            val old = _poppedOutTabs.value[poppedIndex]
            val newList = _poppedOutTabs.value.toMutableList()
            newList[poppedIndex] = old.copy(focusTrigger = old.focusTrigger + 1)
            _poppedOutTabs.value = newList
            return
        }
        _poppedOutTabs.value = _poppedOutTabs.value + PoppedOutTab(tab)
    }

    fun openAsWindow(node: FileNode) {
        if (node.isDirectory) return

        val actualPath = if (node.isVirtualHeading) {
            node.path.substringBefore("::heading::")
        } else {
            node.path
        }
        val actualName = if (node.isVirtualHeading) actualPath.substringAfterLast(File.separator) else node.name
        val actualExtension = if (node.isVirtualHeading) "md" else node.extension

        // Check if already popped out, focus it if so
        val poppedIndex = _poppedOutTabs.value.indexOfFirst { it.tab.filePath == actualPath }
        if (poppedIndex != -1) {
            val old = _poppedOutTabs.value[poppedIndex]
            val newList = _poppedOutTabs.value.toMutableList()
            newList[poppedIndex] = old.copy(focusTrigger = old.focusTrigger + 1)
            _poppedOutTabs.value = newList
            return
        }

        // Close it from main tabs if it's there
        closeTab(actualPath)

        val tab = EditorTab(
            filePath = actualPath,
            fileName = actualName,
            extension = actualExtension,
        )
        _poppedOutTabs.value = _poppedOutTabs.value + PoppedOutTab(tab)
    }

    fun closePoppedOutTab(filePath: String) {
        _poppedOutTabs.value = _poppedOutTabs.value.filter { it.tab.filePath != filePath }
    }

    /** Open a file in a tab (or switch to it if already open). */
    fun openFile(node: FileNode) {
        if (node.isDirectory) {
            toggleExpanded(node.path)
            return
        }

        val actualPath = if (node.isVirtualHeading) {
            node.path.substringBefore("::heading::")
        } else {
            node.path
        }
        val actualName = if (node.isVirtualHeading) actualPath.substringAfterLast(File.separator) else node.name
        val actualExtension = if (node.isVirtualHeading) "md" else node.extension

        // Check if it's already popped out
        val poppedIndex = _poppedOutTabs.value.indexOfFirst { it.tab.filePath == actualPath }
        if (poppedIndex != -1) {
            val old = _poppedOutTabs.value[poppedIndex]
            val newList = _poppedOutTabs.value.toMutableList()
            newList[poppedIndex] = old.copy(focusTrigger = old.focusTrigger + 1)
            _poppedOutTabs.value = newList
            return
        }

        // Add tab if not already open
        val existingTab = _openTabs.value.find { it.filePath == actualPath }
        if (existingTab == null) {
            _openTabs.value = _openTabs.value + EditorTab(
                filePath = actualPath,
                fileName = actualName,
                extension = actualExtension,
            )
        }

        // Switch to this tab
        selectTab(actualPath)
    }

    /** Switch to an already-open tab. */
    fun selectTab(filePath: String) {
        _activeTabPath.value = filePath
        loadFileContent(filePath)
    }

    /** Close a tab. If it was active, switch to an adjacent tab. */
    fun closeTab(filePath: String) {
        val tabs = _openTabs.value
        val index = tabs.indexOfFirst { it.filePath == filePath }
        if (index == -1) return

        val newTabs = tabs.filterIndexed { i, _ -> i != index }
        _openTabs.value = newTabs

        // If active tab is closed, pick a new one
        if (_activeTabPath.value == filePath) {
            val newActive = when {
                newTabs.isEmpty() -> null
                index < newTabs.size -> newTabs[index].filePath
                else -> newTabs.last().filePath
            }
            _activeTabPath.value = newActive
            if (newActive != null) {
                loadFileContent(newActive)
            } else {
                loadJob?.cancel()
                _activeDocument.value = ActiveDocument()
            }
        }
    }

    private var loadJob: Job? = null

    /**
     * Update the content of an open file and auto-save it after a short delay.
     * Takes the path from the editor, because the active tab may already have changed.
     */
    fun updateFileContent(filePath: String, newContent: String) {
        val ext = filePath.substringAfterLast('.', "").lowercase()
        if (!FileExtensions.isEditableText(ext)) return
        if (_openTabs.value.none { it.filePath == filePath }) return

        val document = _activeDocument.value
        if (document.path == filePath) {
            if (document.isLoading || document.loadError != null) return
            _activeDocument.value = document.copy(content = newContent)
        }
        DocumentSaver.schedule(filePath, newContent)
    }

    /** Immediately writes active file content without waiting for the auto-save delay */
    fun saveActiveFileImmediately() {
        val document = _activeDocument.value
        val path = document.path ?: return
        val content = document.content ?: return
        val ext = path.substringAfterLast('.', "").lowercase()
        if (!FileExtensions.isEditableText(ext)) return

        DocumentSaver.schedule(path, content)
        viewModelScope.launch { DocumentSaver.flush(path) }
    }

    /** Called for every file saved by any editor window. */
    fun onFileSaved(filePath: String) {
        // If its a story file, reload tree to update outline
        if (DocumentSaver.isSameOrInside(filePath, project.path) && filePath.contains("Story")) {
            loadFileTree()
        }
    }

    fun onEntityDeleted(entityId: String) {
        loadEntityColors()
        val document = _activeDocument.value
        val path = document.path ?: return
        val currentContent = document.content
        if (!path.endsWith(".map") || currentContent.isNullOrBlank()) return
        try {
            val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
            val mapData = json.decodeFromString<MapData>(currentContent)
            val remainingMarkers = mapData.markers.filterNot { it.entityId == entityId }
            if (remainingMarkers.size != mapData.markers.size) {
                val updatedJson = json.encodeToString(mapData.copy(markers = remainingMarkers))
                if (_activeDocument.compareAndSet(document, document.copy(content = updatedJson))) {
                    DocumentSaver.schedule(path, updatedJson)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun loadFileContent(filePath: String) {
        // A slow load of another tab must not finish into this one
        loadJob?.cancel()

        val ext = filePath.substringAfterLast('.', "").lowercase()
        if (!FileExtensions.isEditableText(ext)) {
            // Binary or non-editable files are not read into text memory
            _activeDocument.value = ActiveDocument(filePath, content = "")
            return
        }

        _activeDocument.value = ActiveDocument(filePath, isLoading = true)
        loadJob = viewModelScope.launch {
            _activeDocument.value = try {
                ActiveDocument(filePath, content = DocumentSaver.read(filePath))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ActiveDocument(filePath, loadError = e.message ?: e.toString())
            }
        }
    }

    /** Create a new file in the specified folder (or project root) and open it */
    fun createNewFile(folderName: String, fileName: String) {
        viewModelScope.launch {
            try {
                val safeName = if (fileName.contains(".")) fileName else "$fileName.md"
                val targetDir = if (folderName.isBlank() || folderName == "/") {
                    File(project.path)
                } else {
                    File(project.path, folderName)
                }
                val newFile = File(targetDir, safeName)
                
                if (newFile.exists()) {
                    NotificationCenter.warning("Datei '$safeName' existiert bereits.")
                    return@launch
                }

                newFile.parentFile?.mkdirs()
                newFile.createNewFile()
                
                if (safeName.endsWith(".md", ignoreCase = true)) {
                    val title = safeName.substringBeforeLast('.')
                    fileService.writeFile(newFile.absolutePath, "# $title\n\n")
                } else if (safeName.endsWith(".map", ignoreCase = true)) {
                    fileService.writeFile(newFile.absolutePath, "{\"imagePath\": \"\", \"markers\": []}")
                } else {
                    fileService.writeFile(newFile.absolutePath, "")
                }
                
                loadFileTree()
                expandTargetDir(newFile.parentFile.absolutePath)
                
                // Switch to the newly created file tab
                val newNode = FileNode(
                    name = newFile.name,
                    path = newFile.absolutePath,
                    isDirectory = false
                )
                openFile(newNode)
                NotificationCenter.success("Datei '$safeName' erstellt.")
            } catch (e: Exception) {
                NotificationCenter.error("Fehler beim Erstellen der Datei", e)
            }
        }
    }

    /** Create a new directory in the specified folder (or project root) */
    fun createNewFolder(parentRelativePath: String, folderName: String) {
        viewModelScope.launch {
            try {
                val cleanName = folderName.trim().trim('/', '\\')
                if (cleanName.isBlank()) return@launch

                val targetDir = if (parentRelativePath.isBlank() || parentRelativePath == "/") {
                    File(project.path)
                } else {
                    File(project.path, parentRelativePath)
                }

                val newDir = File(targetDir, cleanName)
                if (newDir.exists()) {
                    NotificationCenter.warning("Ordner '$cleanName' existiert bereits.")
                    return@launch
                }

                if (newDir.mkdirs()) {
                    loadFileTree()
                    expandTargetDir(newDir.absolutePath)
                    NotificationCenter.success("Ordner '$cleanName' erstellt.")
                } else {
                    NotificationCenter.error("Konnte Ordner '$cleanName' nicht erstellen.")
                }
            } catch (e: Exception) {
                NotificationCenter.error("Fehler beim Erstellen des Ordners", e)
            }
        }
    }

    /** Closes the tabs and windows of a file, or of everything in a folder. */
    private fun closeEditorsIn(path: String) {
        _openTabs.value.filter { DocumentSaver.isSameOrInside(it.filePath, path) }
            .forEach { closeTab(it.filePath) }
        _poppedOutTabs.value.filter { DocumentSaver.isSameOrInside(it.tab.filePath, path) }
            .forEach { closePoppedOutTab(it.tab.filePath) }
    }

    fun deleteFile(node: FileNode) {
        viewModelScope.launch {
            try {
                // Close editors first so nothing can be typed into a file that is going away
                closeEditorsIn(node.path)

                val file = File(node.path)
                val deleted = DocumentSaver.replaceOnDisk(node.path) { file.deleteRecursively() }
                if (!deleted) NotificationCenter.error("'${node.name}' konnte nicht vollständig gelöscht werden.")
            } catch (e: Exception) {
                NotificationCenter.error("Fehler beim Löschen", e)
            }
            loadFileTree()
        }
    }

    fun renameFile(node: FileNode, newName: String) {
        viewModelScope.launch {
            try {
                val oldFile = File(node.path)
                val newFile = File(oldFile.parentFile, newName)
                relocation.withLock {
                    DocumentSaver.relocate(oldFile.path, newFile.path) {
                        // renameTo replaces an existing file without asking on Linux and macOS.
                        // The same file is fine: that is a change of upper/lower case only.
                        if (newFile.exists() && !Files.isSameFile(oldFile.toPath(), newFile.toPath())) {
                            throw IOException("'$newName' existiert bereits.")
                        }
                        if (!oldFile.renameTo(newFile)) throw IOException("'${node.name}' konnte nicht umbenannt werden.")
                    }
                    closeEditorsIn(node.path)
                    DocumentSaver.retarget(oldFile.path, newFile.path)
                }
                loadFileTree()
            } catch (e: Exception) {
                NotificationCenter.error("Fehler beim Umbenennen", e)
            }
        }
    }

    fun moveFile(node: FileNode, newParentFolderName: String) {
        val targetDirPath = if (newParentFolderName.isBlank() || newParentFolderName == "/") {
            project.path
        } else {
            "${project.path}${File.separator}$newParentFolderName"
        }
        moveInternalFile(node.path, targetDirPath)
    }

    fun moveInternalFile(sourceFilePath: String, targetDirPath: String) {
        viewModelScope.launch {
            val sourceFile = File(sourceFilePath)
            if (!sourceFile.exists() || sourceFile.isDirectory) return@launch

            val targetDir = File(targetDirPath)
            val isSameDir = try {
                sourceFile.canonicalFile.parentFile == targetDir.canonicalFile
            } catch (_: Exception) {
                false
            }
            if (isSameDir) return@launch // No-op

            var destination = File(targetDir, sourceFile.name)
            val targetFolderDisplayName = if (try { targetDir.canonicalFile == File(project.path).canonicalFile } catch(_: Exception) { false }) {
                "Projekt-Root"
            } else {
                targetDir.name
            }

            if (destination.exists()) {
                val deferred = CompletableDeferred<ConflictDecision?>()
                _pendingConflict.value = FileConflictPrompt(
                    fileName = sourceFile.name,
                    targetFolderDisplayName = targetFolderDisplayName,
                    remainingFilesCount = 0,
                    onDecision = { decision ->
                        _pendingConflict.value = null
                        deferred.complete(decision)
                    },
                    onCancelBatch = {
                        _pendingConflict.value = null
                        deferred.complete(null)
                    }
                )
                val result = deferred.await() ?: return@launch
                when (result.action) {
                    ConflictAction.SKIP -> return@launch
                    ConflictAction.RENAME -> {
                        destination = fileService.generateUniqueTargetFile(targetDir, sourceFile.name)
                    }
                    ConflictAction.OVERWRITE -> {
                        // Will overwrite
                    }
                }
            }

            try {
                val oldPath = sourceFile.absolutePath
                val newPath = destination.absolutePath
                relocation.withLock {
                    DocumentSaver.relocate(oldPath, newPath) {
                        fileService.moveFileOnDisk(sourceFile, destination, overwrite = true)
                    }

                    // Editors of an overwritten file still hold its old text, so close them
                    if (oldPath != newPath) {
                        closeTab(newPath)
                        closePoppedOutTab(newPath)
                    }

                    // Update open tabs
                    _openTabs.value = _openTabs.value.map { tab ->
                        if (tab.filePath == oldPath) {
                            tab.copy(filePath = newPath, fileName = destination.name, extension = destination.extension.lowercase())
                        } else tab
                    }

                    // Update active tab path
                    if (_activeTabPath.value == oldPath) {
                        _activeTabPath.value = newPath
                        if (_activeDocument.value.isLoading) {
                            loadFileContent(newPath)
                        } else {
                            _activeDocument.value = _activeDocument.value.copy(path = newPath)
                        }
                    }

                    // Update popped out tabs
                    _poppedOutTabs.value = _poppedOutTabs.value.map { popped ->
                        if (popped.tab.filePath == oldPath) {
                            popped.copy(tab = popped.tab.copy(filePath = newPath, fileName = destination.name, extension = destination.extension.lowercase()))
                        } else popped
                    }
                    DocumentSaver.retarget(oldPath, newPath)
                }

                loadFileTree()
                expandTargetDir(targetDirPath)
            } catch (e: Exception) {
                NotificationCenter.error("Fehler beim Verschieben", e)
            }
        }
    }

    fun importExternalFiles(rawFiles: List<File>, targetDirPath: String) {
        viewModelScope.launch {
            val targetDir = File(targetDirPath)
            val validation = fileService.validateExternalDrop(rawFiles, targetDir)

            if (validation.validFiles.isEmpty()) {
                if (validation.skippedDirectories > 0 && rawFiles.all { it.isDirectory }) {
                    NotificationCenter.warning("Ordner können nicht per Drag & Drop importiert werden.")
                } else if (validation.skippedDotFiles > 0 && rawFiles.all { it.name.startsWith(".") }) {
                    NotificationCenter.warning("Versteckte Systemdateien können nicht importiert werden.")
                } else if (validation.skippedSameDirectory > 0) {
                    // Same directory no-op
                } else {
                    NotificationCenter.warning("Keine gültigen Dateien zum Importieren gefunden.")
                }
                return@launch
            }

            val targetFolderDisplayName = if (try { targetDir.canonicalFile == File(project.path).canonicalFile } catch(_: Exception) { false }) {
                "Projekt-Root"
            } else {
                targetDir.name
            }

            var applyToAllDecision: ConflictAction? = null
            val successfullyImported = mutableListOf<File>()
            val failedNames = mutableListOf<String>()

            for ((index, sourceFile) in validation.validFiles.withIndex()) {
                var destination = File(targetDir, sourceFile.name)

                if (destination.exists()) {
                    val actionToTake = if (applyToAllDecision != null) {
                        applyToAllDecision
                    } else {
                        val deferred = CompletableDeferred<ConflictDecision?>()
                        val remainingCount = validation.validFiles.size - 1 - index
                        _pendingConflict.value = FileConflictPrompt(
                            fileName = sourceFile.name,
                            targetFolderDisplayName = targetFolderDisplayName,
                            remainingFilesCount = remainingCount,
                            onDecision = { decision ->
                                _pendingConflict.value = null
                                deferred.complete(decision)
                            },
                            onCancelBatch = {
                                _pendingConflict.value = null
                                deferred.complete(null)
                            }
                        )
                        val result = deferred.await()
                        if (result == null) {
                            // User cancelled remainder of batch
                            break
                        }
                        if (result.applyToAll) {
                            applyToAllDecision = result.action
                        }
                        result.action
                    }

                    when (actionToTake) {
                        ConflictAction.SKIP -> {
                            continue
                        }
                        ConflictAction.RENAME -> {
                            destination = fileService.generateUniqueTargetFile(targetDir, sourceFile.name)
                        }
                        ConflictAction.OVERWRITE -> {
                            // Will overwrite
                        }
                    }
                }

                try {
                    DocumentSaver.replaceOnDisk(destination.absolutePath) {
                        fileService.copyFile(sourceFile, destination, overwrite = true)
                    }
                    successfullyImported.add(destination)

                    // If overwritten file was active tab, reload content
                    if (_activeTabPath.value == destination.absolutePath) {
                        loadFileContent(destination.absolutePath)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                    failedNames.add(sourceFile.name)
                }
            }

            if (failedNames.isNotEmpty()) {
                NotificationCenter.error("Import fehlgeschlagen: ${quotedNames(failedNames)}")
            }

            if (successfullyImported.isNotEmpty()) {
                loadFileTree()
                expandTargetDir(targetDirPath)

                val skipped = listOfNotNull(
                    "${validation.skippedDirectories} Ordner".takeIf { validation.skippedDirectories > 0 },
                    "${validation.skippedDotFiles} Systemdatei(en)".takeIf { validation.skippedDotFiles > 0 }
                )
                if (skipped.isNotEmpty()) {
                    NotificationCenter.warning("${successfullyImported.size} Datei(en) importiert – ${skipped.joinToString(" und ")} übersprungen.")
                } else if (successfullyImported.size > 1) {
                    NotificationCenter.success("${successfullyImported.size} Dateien importiert.")
                }

                // If exactly 1 file was imported, open it
                if (successfullyImported.size == 1) {
                    val single = successfullyImported.first()
                    openFile(FileNode(name = single.name, path = single.absolutePath, isDirectory = false))
                }
            } else if (validation.skippedDirectories > 0) {
                NotificationCenter.warning("Ordner können nicht per Drag & Drop importiert werden.")
            }
        }
    }
}
