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

class SpellViewModel(private val projectPath: String?) : ViewModel() {

    private companion object {
        // Outlives the dialog/popout that triggered a write, so closing it cannot drop the change
        val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val _projectSpells = MutableStateFlow<List<SpellRecord>>(emptyList())
    val projectSpells: StateFlow<List<SpellRecord>> = _projectSpells

    private val _globalSpells = MutableStateFlow<List<SpellRecord>>(emptyList())
    val globalSpells: StateFlow<List<SpellRecord>> = _globalSpells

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
            NotificationCenter.reportingFailure("Could not seed default spells") {
                val marker = File(ProjectRepository.globalDir, DefaultSpells.SEED_MARKER_NAME)
                DefaultSpells.seedDefaultSpellsIfNeeded(globalDb, marker)
                val cpMarker = File(ProjectRepository.globalDir, DefaultSpells.CYBERPUNK_SEED_MARKER_NAME)
                DefaultSpells.seedCyberpunkPackIfNeeded(globalDb, cpMarker)
            }

            var globalLoaded = false
            var projectLoaded = projectPath == null

            launch {
                globalDb.spellQueries.selectAll().asFlow().mapToList(Dispatchers.IO).collect { rows ->
                    _globalSpells.value = rows.map { it.toRecord() }
                    globalLoaded = true
                    if (projectLoaded) _isLoaded.value = true
                }
            }

            if (projectPath != null) {
                val projectDb = DatabaseHelper.getProjectDatabase(projectPath)
                launch {
                    projectDb.spellQueries.selectAll().asFlow().mapToList(Dispatchers.IO).collect { rows ->
                        _projectSpells.value = rows.map { it.toRecord() }
                        projectLoaded = true
                        if (globalLoaded) _isLoaded.value = true
                    }
                }
            }
        }
    }

    private fun dbFor(isGlobal: Boolean) =
        if (isGlobal) DatabaseHelper.globalDatabase else DatabaseHelper.getProjectDatabase(projectPath!!)

    fun addSpell(isGlobal: Boolean, spell: SpellRecord): String {
        val id = spell.id.ifBlank { UUID.randomUUID().toString() }
        val toInsert = spell.copy(id = id)
        launchWrite(strings.errors.couldNotSave(toInsert.name, "DB")) {
            dbFor(isGlobal).insertSpellRecord(toInsert)
        }
        return id
    }

    fun updateSpell(isGlobal: Boolean, spell: SpellRecord) {
        launchWrite(strings.errors.couldNotSave(spell.name, "DB")) {
            dbFor(isGlobal).updateSpellRecord(spell)
        }
    }

    fun deleteSpell(isGlobal: Boolean, id: String) {
        launchWrite(strings.common.delete) {
            dbFor(isGlobal).spellQueries.deleteSpell(id)
        }
    }

    fun duplicateSpell(isGlobal: Boolean, spell: SpellRecord): String {
        val copy = spell.copy(
            id = UUID.randomUUID().toString(),
            name = "${spell.name} (Copy)",
            isFavorite = false,
            lastViewedAt = 0L,
        )
        return addSpell(isGlobal, copy)
    }

    fun copySpell(spell: SpellRecord, toGlobal: Boolean): String {
        val copy = spell.copy(id = UUID.randomUUID().toString())
        launchWrite(strings.errors.couldNotSave(spell.name, "DB")) {
            val copiedImg = CompendiumImageStorage.copyImageForScope(
                relPath = spell.imageFilePath,
                kind = CompendiumImageKind.SPELL,
                fromGlobal = !toGlobal,
                toGlobal = toGlobal,
                projectPath = projectPath,
            )
            dbFor(toGlobal).insertSpellRecord(copy.copy(imageFilePath = copiedImg))
            NotificationCenter.success(
                if (toGlobal) strings.entities.copiedToGlobal(spell.name) else strings.entities.copiedToCampaign(spell.name)
            )
        }
        return copy.id
    }

    fun toggleFavorite(isGlobal: Boolean, id: String, favorite: Boolean) {
        launchWrite(strings.common.save) {
            dbFor(isGlobal).spellQueries.updateFavorite(if (favorite) 1L else 0L, id)
        }
    }

    fun markViewed(isGlobal: Boolean, id: String) {
        val now = System.currentTimeMillis()
        launchWrite(strings.common.save) {
            dbFor(isGlobal).spellQueries.updateLastViewed(now, id)
        }
    }

    fun importSpells(
        records: List<SpellRecord>,
        isGlobal: Boolean,
        strategy: ImportConflictStrategy,
    ) {
        launchWrite(strings.compendium.importTitle) {
            val db = dbFor(isGlobal)
            var inserted = 0
            var updated = 0
            var skipped = 0
            db.transaction {
                val existingByName = db.spellQueries.selectAll().executeAsList()
                    .associateBy { normalizeForSearch(it.name) }
                for (rec in records) {
                    val key = normalizeForSearch(rec.name)
                    val existing = existingByName[key]
                    if (existing != null) {
                        when (strategy) {
                            ImportConflictStrategy.SKIP -> skipped++
                            ImportConflictStrategy.OVERWRITE -> {
                                db.updateSpellRecord(rec.copy(id = existing.id))
                                updated++
                            }
                            ImportConflictStrategy.KEEP_BOTH -> {
                                db.insertSpellRecord(rec.copy(id = UUID.randomUUID().toString()))
                                inserted++
                            }
                        }
                    } else {
                        db.insertSpellRecord(rec.copy(id = rec.id.ifBlank { UUID.randomUUID().toString() }))
                        inserted++
                    }
                }
            }
            NotificationCenter.success(strings.compendium.importDone(inserted, updated, skipped))
        }
    }
}
