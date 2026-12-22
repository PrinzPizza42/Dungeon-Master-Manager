package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DocumentSaver
import kotlin.system.exitProcess

/** Child process for [DocumentSaverTest]: edits a file and exits before the autosave delay is over. */
fun main(args: Array<String>) {
    DocumentSaver.flushOnExit()
    DocumentSaver.schedule(args[0], "typed right before closing")
    exitProcess(0)
}
