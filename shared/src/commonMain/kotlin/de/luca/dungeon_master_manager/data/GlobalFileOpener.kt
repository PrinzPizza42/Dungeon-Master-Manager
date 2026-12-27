package de.luca.dungeon_master_manager.data

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File

sealed interface NavigationTarget {
    data class FileTarget(val file: File, val headingLine: Int? = null) : NavigationTarget
    data class MapMarkerTarget(val mapPath: String, val markerId: String) : NavigationTarget
    data class MapNoteTarget(val mapPath: String, val noteId: String, val x: Float, val y: Float) : NavigationTarget
    data class PdfLocationTarget(val target: PdfTarget) : NavigationTarget
}

object GlobalFileOpener {
    private val _openFileRequests = MutableSharedFlow<File>(extraBufferCapacity = 16)
    val openFileRequests: SharedFlow<File> = _openFileRequests.asSharedFlow()

    private val _navigationRequests = MutableSharedFlow<NavigationTarget>(extraBufferCapacity = 16)
    val navigationRequests: SharedFlow<NavigationTarget> = _navigationRequests.asSharedFlow()

    fun openFile(file: File) {
        _openFileRequests.tryEmit(file)
    }

    fun navigate(target: NavigationTarget) {
        _navigationRequests.tryEmit(target)
    }
}
