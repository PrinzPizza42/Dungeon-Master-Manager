package de.luca.dungeon_master_manager.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import de.luca.dungeon_master_manager.viewmodel.ItemViewModel

@Composable
fun rememberItemViewModel(projectPath: String?): ItemViewModel {
    val viewModel = remember(projectPath) { ItemViewModel(projectPath) }
    DisposableEffect(viewModel) {
        onDispose { viewModel.dispose() }
    }
    return viewModel
}
