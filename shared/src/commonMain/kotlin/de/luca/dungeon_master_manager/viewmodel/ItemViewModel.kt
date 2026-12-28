package de.luca.dungeon_master_manager.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import de.luca.dungeon_master_manager.data.DatabaseHelper
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.ProjectRepository
import de.luca.dungeon_master_manager.data.compendium.*
import de.luca.dungeon_master_manager.i18n.strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class ItemViewModel(private val projectPath: String?) : ViewModel() {

    private companion object {
        val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val _projectItems = MutableStateFlow<List<ItemRecord>>(emptyList())
    val projectItems: StateFlow<List<ItemRecord>> = _projectItems

    private val _globalItems = MutableStateFlow<List<ItemRecord>>(emptyList())
    val globalItems: StateFlow<List<ItemRecord>> = _globalItems

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded

    private fun launchWrite(problem: String, write: suspend () -> Unit) {
        writeScope.launch { NotificationCenter.reportingFailure(problem) { write() } }
    }

    fun dispose() {
        viewModelScope.cancel()
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val globalDb = DatabaseHelper.globalDatabase
            NotificationCenter.reportingFailure("Could not seed default items") {
                val marker = File(ProjectRepository.globalDir, DefaultItems.SEED_MARKER_NAME)
                DefaultItems.seedDefaultItemsIfNeeded(globalDb, marker)
                val cpMarker = File(ProjectRepository.globalDir, DefaultItems.CYBERPUNK_SEED_MARKER_NAME)
                DefaultItems.seedCyberpunkPackIfNeeded(globalDb, cpMarker)
            }

            var globalLoaded = false
            var projectLoaded = projectPath == null

            launch {
                globalDb.itemQueries.selectAll().asFlow().mapToList(Dispatchers.IO).collect { rows ->
                    _globalItems.value = rows.map { it.toRecord() }
                    globalLoaded = true
                    if (projectLoaded) _isLoaded.value = true
                }
            }

            if (projectPath != null) {
                val projectDb = DatabaseHelper.getProjectDatabase(projectPath)
                launch {
                    projectDb.itemQueries.selectAll().asFlow().mapToList(Dispatchers.IO).collect { rows ->
                        _projectItems.value = rows.map { it.toRecord() }
                        projectLoaded = true
                        if (globalLoaded) _isLoaded.value = true
                    }
                }
            }
        }
    }

    private fun dbFor(isGlobal: Boolean) =
        if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)

    fun addItem(isGlobal: Boolean, item: ItemRecord): String {
        val id = item.id.ifBlank { UUID.randomUUID().toString() }
        val toInsert = item.copy(id = id)
        launchWrite(strings.errors.couldNotSave(toInsert.name, "DB")) {
            dbFor(isGlobal).insertItemRecord(toInsert)
        }
        return id
    }

    fun updateItem(isGlobal: Boolean, item: ItemRecord) {
        launchWrite(strings.errors.couldNotSave(item.name, "DB")) {
            dbFor(isGlobal).updateItemRecord(item)
        }
    }

    fun deleteItem(isGlobal: Boolean, id: String) {
        launchWrite(strings.common.delete) {
            dbFor(isGlobal).itemQueries.deleteItem(id)
        }
    }

    fun duplicateItem(isGlobal: Boolean, item: ItemRecord): String {
        val copy = item.copy(
            id = UUID.randomUUID().toString(),
            name = "${item.name} (Copy)",
            isFavorite = false,
            lastViewedAt = 0L,
        )
        return addItem(isGlobal, copy)
    }

    fun copyItem(item: ItemRecord, toGlobal: Boolean): String {
        val copy = item.copy(id = UUID.randomUUID().toString())
        launchWrite(strings.errors.couldNotSave(item.name, "DB")) {
            val copiedImg = CompendiumImageStorage.copyImageForScope(
                relPath = item.imageFilePath,
                kind = CompendiumImageKind.ITEM,
                fromGlobal = !toGlobal,
                toGlobal = toGlobal,
                projectPath = projectPath,
            )
            dbFor(toGlobal).insertItemRecord(copy.copy(imageFilePath = copiedImg))
            NotificationCenter.success(
                if (toGlobal) strings.entities.copiedToGlobal(item.name) else strings.entities.copiedToCampaign(item.name)
            )
        }
        return copy.id
    }

    fun toggleFavorite(isGlobal: Boolean, id: String, favorite: Boolean) {
        launchWrite(strings.common.save) {
            dbFor(isGlobal).itemQueries.updateFavorite(if (favorite) 1L else 0L, id)
        }
    }

    fun markViewed(isGlobal: Boolean, id: String) {
        val now = System.currentTimeMillis()
        launchWrite(strings.common.save) {
            dbFor(isGlobal).itemQueries.updateLastViewed(now, id)
        }
    }

    fun importItems(
        records: List<ItemRecord>,
        isGlobal: Boolean,
        strategy: ImportConflictStrategy,
    ) {
        launchWrite(strings.compendium.importTitle) {
            val db = dbFor(isGlobal)
            var inserted = 0
            var updated = 0
            var skipped = 0
            db.transaction {
                val existingByName = db.itemQueries.selectAll().executeAsList()
                    .associateBy { normalizeForSearch(it.name) }
                for (rec in records) {
                    val key = normalizeForSearch(rec.name)
                    val existing = existingByName[key]
                    if (existing != null) {
                        when (strategy) {
                            ImportConflictStrategy.SKIP -> skipped++
                            ImportConflictStrategy.OVERWRITE -> {
                                db.updateItemRecord(rec.copy(id = existing.id))
                                updated++
                            }
                            ImportConflictStrategy.KEEP_BOTH -> {
                                db.insertItemRecord(rec.copy(id = UUID.randomUUID().toString()))
                                inserted++
                            }
                        }
                    } else {
                        db.insertItemRecord(rec.copy(id = rec.id.ifBlank { UUID.randomUUID().toString() }))
                        inserted++
                    }
                }
            }
            NotificationCenter.success(strings.compendium.importDone(inserted, updated, skipped))
        }
    }
}
