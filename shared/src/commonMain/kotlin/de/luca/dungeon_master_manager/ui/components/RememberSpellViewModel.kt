package de.luca.dungeon_master_manager.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import de.luca.dungeon_master_manager.viewmodel.SpellViewModel

/**
 * A [SpellViewModel] that lives as long as the calling composable.
 */
@Composable
fun rememberSpellViewModel(projectPath: String?): SpellViewModel {
    val viewModel = remember(projectPath) { SpellViewModel(projectPath) }
    DisposableEffect(viewModel) {
        onDispose { viewModel.dispose() }
    }
    return viewModel
}
