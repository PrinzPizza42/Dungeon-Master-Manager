package de.luca.dungeon_master_manager.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.luca.dnd_exchange.FollowMode

/** What the window that follows the turn shows. */
class FollowWindowState {
    var request by mutableStateOf<EntityPopoutRequest?>(null)
        private set
    var focusTrigger by mutableIntStateOf(0)
        private set

    /** Kept when the turn changes, so whoever reads the sheets does not have to click again every turn. */
    var tab by mutableIntStateOf(0)

    private var isDialogOpen = false
    private var waiting: EntityPopoutRequest? = null

    fun receive(new: EntityPopoutRequest, mode: FollowMode) {
        if (mode == FollowMode.START) focusTrigger++ else if (request == null) return
        // Switching would discard what was typed in the dialog
        if (request != null && isDialogOpen) waiting = new else request = new
    }

    fun onDialogChange(isOpen: Boolean) {
        isDialogOpen = isOpen
        if (isOpen) return
        waiting?.let { request = it }
        waiting = null
    }

    fun close() {
        request = null
        waiting = null
        isDialogOpen = false
    }
}
