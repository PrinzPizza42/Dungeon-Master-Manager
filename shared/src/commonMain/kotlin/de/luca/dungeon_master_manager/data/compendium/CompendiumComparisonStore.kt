package de.luca.dungeon_master_manager.data.compendium

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

data class CompendiumEntryKey(
    val isGlobal: Boolean,
    val id: String,
) {
    val encoded: String get() = "$isGlobal:$id"
}

data class ComparisonListState(
    val keys: List<CompendiumEntryKey> = emptyList(),
    val baselineKey: CompendiumEntryKey? = null,
    val onlyDifferences: Boolean = false,
    val evalMode: ComparisonEvalMode = ComparisonEvalMode.BETTER_WORSE,
    val dexModifier: Int = 2,
) {
    fun resolvedBaseline(): CompendiumEntryKey? =
        baselineKey?.takeIf { it in keys } ?: keys.firstOrNull()
}

/**
 * Session-scoped reactive store holding the active Geizhals-style comparison lists
 * per `(projectPath, CompendiumCompareKind)` so both in-window overlays and detached
 * popout comparison windows can stay live-synchronized without prop-drilling.
 */
object CompendiumComparisonStore {
    private val flows = ConcurrentHashMap<Pair<String, CompendiumCompareKind>, MutableStateFlow<ComparisonListState>>()

    private fun flowFor(projectPath: String?, kind: CompendiumCompareKind): MutableStateFlow<ComparisonListState> =
        flows.computeIfAbsent(projectPath.orEmpty() to kind) { MutableStateFlow(ComparisonListState()) }

    fun stateFor(projectPath: String?, kind: CompendiumCompareKind): StateFlow<ComparisonListState> =
        flowFor(projectPath, kind).asStateFlow()

    fun toggle(projectPath: String?, kind: CompendiumCompareKind, key: CompendiumEntryKey) {
        flowFor(projectPath, kind).update { cur ->
            if (key in cur.keys) {
                val nextKeys = cur.keys - key
                val nextBase = if (cur.baselineKey == key) nextKeys.firstOrNull() else cur.baselineKey
                cur.copy(keys = nextKeys, baselineKey = nextBase)
            } else {
                val nextKeys = cur.keys + key
                val nextBase = cur.baselineKey?.takeIf { it in nextKeys } ?: nextKeys.firstOrNull()
                cur.copy(keys = nextKeys, baselineKey = nextBase)
            }
        }
    }

    fun add(projectPath: String?, kind: CompendiumCompareKind, key: CompendiumEntryKey) {
        flowFor(projectPath, kind).update { cur ->
            if (key in cur.keys) cur else {
                val nextKeys = cur.keys + key
                cur.copy(keys = nextKeys, baselineKey = cur.baselineKey ?: nextKeys.firstOrNull())
            }
        }
    }

    fun remove(projectPath: String?, kind: CompendiumCompareKind, key: CompendiumEntryKey) {
        flowFor(projectPath, kind).update { cur ->
            if (key !in cur.keys) cur else {
                val nextKeys = cur.keys - key
                val nextBase = if (cur.baselineKey == key) nextKeys.firstOrNull() else cur.baselineKey
                cur.copy(keys = nextKeys, baselineKey = nextBase)
            }
        }
    }

    fun move(projectPath: String?, kind: CompendiumCompareKind, fromIndex: Int, toIndex: Int) {
        flowFor(projectPath, kind).update { cur ->
            if (fromIndex !in cur.keys.indices || toIndex !in cur.keys.indices || fromIndex == toIndex) {
                cur
            } else {
                val next = cur.keys.toMutableList()
                val item = next.removeAt(fromIndex)
                next.add(toIndex, item)
                cur.copy(keys = next)
            }
        }
    }

    fun setBaseline(projectPath: String?, kind: CompendiumCompareKind, key: CompendiumEntryKey) {
        flowFor(projectPath, kind).update { cur ->
            if (key in cur.keys) cur.copy(baselineKey = key) else cur
        }
    }

    fun setOnlyDifferences(projectPath: String?, kind: CompendiumCompareKind, onlyDifferences: Boolean) {
        flowFor(projectPath, kind).update { it.copy(onlyDifferences = onlyDifferences) }
    }

    fun setEvalMode(projectPath: String?, kind: CompendiumCompareKind, evalMode: ComparisonEvalMode) {
        flowFor(projectPath, kind).update { it.copy(evalMode = evalMode) }
    }

    fun setDexModifier(projectPath: String?, kind: CompendiumCompareKind, dexModifier: Int) {
        flowFor(projectPath, kind).update { it.copy(dexModifier = dexModifier.coerceIn(-2, 10)) }
    }

    fun clear(projectPath: String?, kind: CompendiumCompareKind) {
        flowFor(projectPath, kind).update { cur ->
            cur.copy(keys = emptyList(), baselineKey = null)
        }
    }

    fun clearForTests() {
        flows.clear()
    }
}
