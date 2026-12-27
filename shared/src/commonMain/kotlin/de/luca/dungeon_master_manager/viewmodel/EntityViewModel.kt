package de.luca.dungeon_master_manager.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.data.quotedNames
import de.luca.dungeon_master_manager.data.writeTextAtomically
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList

import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** The values of an entity for fights. Null where nothing was entered. */
data class CombatValues(val maxHp: Long?, val armorClass: Long?, val hp: Long? = null, val isDead: Boolean = false)

class EntityViewModel(private val projectPath: String?, private val viewModel: ProjectEditorViewModel?) : ViewModel() {

    private companion object {
        // Outlives the window that started a write, so closing it cannot drop the change
        val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val _projectEntities = MutableStateFlow<List<Entity>>(emptyList())
    val projectEntities: StateFlow<List<Entity>> = _projectEntities

    private val _globalEntities = MutableStateFlow<List<Entity>>(emptyList())
    val globalEntities: StateFlow<List<Entity>> = _globalEntities

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded

    /** Changes data in the background and tells the user if that fails. */
    private fun launchWrite(problem: String, write: suspend () -> Unit) {
        writeScope.launch { NotificationCenter.reportingFailure(problem) { write() } }
    }

    /** Stops listening to the databases. Writes that were already started still finish. */
    fun dispose() {
        viewModelScope.cancel()
    }

    init {
        val globalDb = DatabaseHelper.globalDatabase
        viewModelScope.launch(Dispatchers.IO) {
            var globalLoaded = false
            var projectLoaded = projectPath == null

            launch {
                globalDb.entityQueries.selectAll().asFlow().mapToList(Dispatchers.IO).collect {
                    _globalEntities.value = it
                    globalLoaded = true
                    if (projectLoaded) _isLoaded.value = true
                }
            }

            if (projectPath != null) {
                val projectDb = DatabaseHelper.getProjectDatabase(projectPath)
                launch {
                    projectDb.entityQueries.selectAll().asFlow().mapToList(Dispatchers.IO).collect {
                        _projectEntities.value = it
                        projectLoaded = true
                        if (globalLoaded) _isLoaded.value = true
                    }
                }
            }
        }
    }

    fun addEntity(isGlobal: Boolean, name: String, type: String, color: String?, notesFilePath: String?, imageFilePath: String? = null, combat: CombatValues? = null) {
        addEntityReturningId(isGlobal, name, type, color, notesFilePath, imageFilePath, combat)
    }

    /** Generates the entity ID up front, schedules insertion in the background, and returns the ID immediately. */
    fun addEntityReturningId(isGlobal: Boolean, name: String, type: String, color: String?, notesFilePath: String?, imageFilePath: String? = null, combat: CombatValues? = null): String {
        val id = UUID.randomUUID().toString()
        launchWrite(strings.entities.notCreated(name)) {
            val db = if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)
            db.entityQueries.insertEntity(id, name, type, color, notesFilePath, imageFilePath, null, combat?.maxHp, combat?.armorClass)
            viewModel?.loadEntityColors()
        }
        return id
    }

    /** Keeps the values for fights if [combat] is null. */
    fun updateEntity(isGlobal: Boolean, id: String, name: String, type: String, color: String?, notesFilePath: String?, imageFilePath: String? = null, combat: CombatValues? = null) {
        launchWrite(strings.entities.changesNotSaved(name)) {
            val db = if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)
            db.transaction {
                db.entityQueries.updateEntity(name, type, color, notesFilePath, imageFilePath, id)
                if (combat != null) {
                    db.entityQueries.updateCombatValues(combat.maxHp, combat.armorClass, id)
                    db.entityQueries.updateWounds(combat.hp.takeUnless { combat.isDead }, if (combat.isDead) 1 else null, id)
                }
            }
            viewModel?.loadEntityColors()
        }
    }

    fun deleteEntity(isGlobal: Boolean, id: String) {
        launchWrite(strings.entities.notFullyDeleted) {
            val db = if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)
            db.entityQueries.deleteEntity(id)
            deleteMarkersForEntity(isGlobal, id)
            viewModel?.onEntityDeleted(id)
        }
    }

    private suspend fun deleteMarkersForEntity(isGlobal: Boolean, entityId: String) {
        // Maps may have unsaved edits that would otherwise be read stale here
        DocumentSaver.flushAll()
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
        val projectDirs = mutableSetOf<File>()

        if (projectPath != null) {
            projectDirs.add(File(projectPath))
        }

        if (isGlobal) {
            val baseDir = ProjectRepository.baseDir
            if (baseDir.exists() && baseDir.isDirectory) {
                baseDir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.forEach {
                    projectDirs.add(it)
                }
            }
        }

        val failedMaps = mutableListOf<String>()
        for (dir in projectDirs) {
            if (!dir.exists()) continue
            val mapFiles = dir.walkTopDown()
                .onEnter { it == dir || !it.name.startsWith(".") }
                .filter { it.isFile && it.extension == "map" && !it.name.startsWith(".") }
            for (mapFile in mapFiles) {
                try {
                    val text = mapFile.readText()
                    if (text.isNotBlank()) {
                        val mapData = json.decodeFromString<MapData>(text)
                        val remainingMarkers = mapData.markers.filterNot { it.entityId == entityId }
                        if (remainingMarkers.size != mapData.markers.size) {
                            val updatedMapData = mapData.copy(markers = remainingMarkers)
                            mapFile.writeTextAtomically(json.encodeToString(updatedMapData))
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    failedMaps.add(mapFile.name)
                }
            }
        }
        if (failedMaps.isNotEmpty()) {
            NotificationCenter.warning(strings.entities.markersNotRemoved(quotedNames(failedMaps)))
        }
    }

    private fun resolveNonConflictingFile(parentDir: File, baseName: String, extension: String): File {
        var candidate = File(parentDir, "$baseName.$extension")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parentDir, "${baseName}_$counter.$extension")
            counter++
        }
        return candidate
    }

    fun resolveEntityImageFile(imagePath: String?, isGlobal: Boolean): File? {
        if (imagePath.isNullOrBlank()) return null
        val baseDir = if (isGlobal) {
            ProjectRepository.globalImagesDir
        } else {
            if (projectPath.isNullOrBlank()) null else File(projectPath)
        } ?: return null
        val file = File(baseDir, imagePath)
        return if (file.exists() && file.isFile) file else null
    }

    /** Folder that the PDF links of global or project entities are relative to. */
    private fun pdfBaseDir(isGlobal: Boolean): File? =
        if (isGlobal) ProjectRepository.globalPdfsDir else projectPath?.let { File(it) }

    /** Where the linked PDF should be. It may have been moved or deleted since. */
    fun entityPdfFile(pdfPath: String?, isGlobal: Boolean): File? {
        if (pdfPath.isNullOrBlank()) return null
        return pdfBaseDir(isGlobal)?.let { File(it, pdfPath) }
    }

    /**
     * Links [source] to an entity. A file from elsewhere is copied into the project first.
     * One that is already there is linked in place, so that there is only one version to edit.
     */
    suspend fun linkPdf(isGlobal: Boolean, entityId: String, source: File) {
        writeScope.async {
            val pdfPath = importPdf(source, isGlobal)
            val db = if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)
            db.entityQueries.updateEntityPdf(pdfPath, entityId)
            if (!isGlobal) viewModel?.loadFileTree()
        }.await()
    }

    /** Removes the link only, the file is kept. */
    fun unlinkPdf(isGlobal: Boolean, entityId: String) {
        launchWrite(strings.entities.pdfNotUnlinked) {
            val db = if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)
            db.entityQueries.updateEntityPdf(null, entityId)
        }
    }

    private fun importPdf(source: File, isGlobal: Boolean): String {
        val baseDir = pdfBaseDir(isGlobal)!!.canonicalFile
        val sourceFile = source.canonicalFile
        val linkedFile = if (sourceFile.startsWith(baseDir)) {
            sourceFile
        } else {
            val targetDir = if (isGlobal) baseDir else File(baseDir, "PDFs")
            targetDir.mkdirs()
            val target = resolveNonConflictingFile(targetDir, sourceFile.nameWithoutExtension, "pdf")
            sourceFile.copyTo(target)
        }
        return linkedFile.relativeTo(baseDir).invariantSeparatorsPath
    }

    fun copyEntity(entity: Entity, toGlobal: Boolean) {
        launchWrite(strings.entities.notCopied(entity.name)) {
            // Copy what the user sees, not what the last autosave wrote
            DocumentSaver.flushAll()
            var targetNotesPath = entity.notesFilePath
            if (!entity.notesFilePath.isNullOrBlank()) {
                val sourceRootDir = if (toGlobal) {
                    if (projectPath != null) File(projectPath) else null
                } else {
                    ProjectRepository.globalNotesDir
                }

                val targetRootDir = if (toGlobal) {
                    ProjectRepository.globalNotesDir
                } else {
                    if (projectPath != null) File(projectPath) else null
                }

                if (sourceRootDir != null && targetRootDir != null) {
                    val sourceFile = File(sourceRootDir, entity.notesFilePath)
                    if (sourceFile.exists() && sourceFile.isFile) {
                        val relativeParent = File(entity.notesFilePath).parentFile?.path ?: "${entity.type}s"
                        val targetDir = File(targetRootDir, relativeParent).also { it.mkdirs() }
                        val baseName = sourceFile.nameWithoutExtension
                        val targetFile = resolveNonConflictingFile(targetDir, baseName, sourceFile.extension.ifBlank { "md" })
                        sourceFile.copyTo(targetFile, overwrite = false)
                        targetNotesPath = if (relativeParent.isBlank() || relativeParent == ".") {
                            targetFile.name
                        } else {
                            "$relativeParent${File.separator}${targetFile.name}"
                        }
                    }
                }
            }

            var targetImagePath = entity.imageFilePath
            if (!entity.imageFilePath.isNullOrBlank()) {
                val sourceFile = resolveEntityImageFile(entity.imageFilePath, isGlobal = !toGlobal)
                if (sourceFile != null && sourceFile.exists()) {
                    val targetDir = if (toGlobal) {
                        ProjectRepository.globalImagesDir.also { it.mkdirs() }
                    } else {
                        if (projectPath != null) File(projectPath, "Images${File.separator}Entities").also { it.mkdirs() } else null
                    }
                    if (targetDir != null) {
                        val baseName = sourceFile.nameWithoutExtension
                        val ext = sourceFile.extension.ifBlank { "png" }
                        val targetFile = resolveNonConflictingFile(targetDir, baseName, ext)
                        sourceFile.copyTo(targetFile, overwrite = false)
                        targetImagePath = if (toGlobal) {
                            targetFile.name
                        } else {
                            "Images${File.separator}Entities${File.separator}${targetFile.name}"
                        }
                    }
                }
            }

            val sourcePdf = entityPdfFile(entity.pdfFilePath, isGlobal = !toGlobal)?.takeIf { it.isFile }
            val targetPdfPath = sourcePdf?.let { importPdf(it, isGlobal = toGlobal) }

            val destDb = if (toGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)
            val copyId = UUID.randomUUID().toString()
            destDb.entityQueries.insertEntity(copyId, entity.name, entity.type, entity.color, targetNotesPath, targetImagePath, targetPdfPath, entity.maxHp, entity.armorClass)
            destDb.entityQueries.updateWounds(entity.hp, entity.isDead, copyId)
            // The copy is on the other tab, so nothing else shows that it worked
            NotificationCenter.success(
                if (toGlobal) strings.entities.copiedToGlobal(entity.name) else strings.entities.copiedToCampaign(entity.name)
            )

            if (!toGlobal) {
                viewModel?.loadFileTree()
            }
            viewModel?.loadEntityColors()
        }
    }

    fun importExternalMdFile(sourceFile: File, isGlobal: Boolean, entityType: String): String {
        val rootPath = if (isGlobal) {
            ProjectRepository.globalNotesDir
        } else {
            if (projectPath != null) File(projectPath) else return ""
        }

        val pluralType = "${entityType}s"
        val typeFolder = File(rootPath, pluralType).also { it.mkdirs() }

        val baseName = sourceFile.nameWithoutExtension.ifBlank { "imported_note" }
        val ext = sourceFile.extension.ifBlank { "md" }
        val targetFile = resolveNonConflictingFile(typeFolder, baseName, ext)

        sourceFile.copyTo(targetFile, overwrite = false)

        if (!isGlobal) {
            viewModel?.loadFileTree()
        }

        return "$pluralType${File.separator}${targetFile.name}"
    }

    fun importEntityImage(sourceFile: File, isGlobal: Boolean, entityName: String): String {
        val targetDir = if (isGlobal) {
            ProjectRepository.globalImagesDir.also { it.mkdirs() }
        } else {
            if (projectPath != null) {
                File(projectPath, "Images${File.separator}Entities").also { it.mkdirs() }
            } else return ""
        }

        val safeName = entityName.replace(Regex("[^a-zA-Z0-9.-]"), "_").ifBlank { "entity_image" }
        val ext = sourceFile.extension.ifBlank { "png" }
        val targetFile = resolveNonConflictingFile(targetDir, safeName, ext)

        sourceFile.copyTo(targetFile, overwrite = false)

        if (!isGlobal) {
            viewModel?.loadFileTree()
        }

        return if (isGlobal) {
            targetFile.name
        } else {
            "Images${File.separator}Entities${File.separator}${targetFile.name}"
        }
    }

    fun getAvailableMdFiles(isGlobal: Boolean, entityType: String): List<String> {
        val rootPath = if (isGlobal) {
            ProjectRepository.globalNotesDir
        } else {
            if (projectPath != null) File(projectPath) else return emptyList()
        }

        if (!rootPath.exists()) return emptyList()

        val rootAbsPath = rootPath.absolutePath
        val allMdFiles = rootPath.walkTopDown()
            .onEnter { it == rootPath || !it.name.startsWith(".") }
            .filter { it.isFile && it.extension.equals("md", ignoreCase = true) }
            .map { it.absolutePath.removePrefix(rootAbsPath).removePrefix(File.separator) }
            .toList()

        // Sort by relevance (files in the folder matching the entity type go first)
        val pluralType = "${entityType}s"
        val typeFolder = "$pluralType${File.separator}"
        val typeFolderSlash = "$pluralType/"
        return allMdFiles.sortedByDescending { it.startsWith(typeFolder, ignoreCase = true) || it.startsWith(typeFolderSlash, ignoreCase = true) }
    }

    fun createTemplateFile(isGlobal: Boolean, entityName: String, entityType: String): String {
        val rootPath = if (isGlobal) {
            ProjectRepository.globalNotesDir
        } else {
            if (projectPath != null) File(projectPath) else return ""
        }

        val pluralType = "${entityType}s"
        val typeFolder = File(rootPath, pluralType).also { it.mkdirs() }

        // Sanitize name for file
        val safeName = entityName.replace(Regex("[^a-zA-Z0-9.-]"), "_").ifBlank { "unnamed" }
        val file = resolveNonConflictingFile(typeFolder, safeName, "md")

        file.writeText(strings.entities.notesTemplate(entityName))

        if (!isGlobal) {
            viewModel?.loadFileTree()
        }

        return "$pluralType${File.separator}${file.name}"
    }
}
