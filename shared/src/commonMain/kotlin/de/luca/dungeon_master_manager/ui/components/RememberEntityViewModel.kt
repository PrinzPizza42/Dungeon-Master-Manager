package de.luca.dungeon_master_manager.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import de.luca.dungeon_master_manager.viewmodel.EntityViewModel
import de.luca.dungeon_master_manager.viewmodel.ProjectEditorViewModel

/**
 * An [EntityViewModel] that lives as long as the calling composable.
 * A plain `remember` would leave its database listeners running after the view is closed.
 */
@Composable
fun rememberEntityViewModel(
    projectPath: String?,
    editorViewModel: ProjectEditorViewModel? = null
): EntityViewModel {
    val viewModel = remember(projectPath, editorViewModel) { EntityViewModel(projectPath, editorViewModel) }
    DisposableEffect(viewModel) {
        onDispose { viewModel.dispose() }
    }
    return viewModel
}
