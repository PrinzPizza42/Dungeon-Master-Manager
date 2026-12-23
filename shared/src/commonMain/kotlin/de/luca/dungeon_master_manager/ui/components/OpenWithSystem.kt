package de.luca.dungeon_master_manager.ui.components

import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PdfPrograms
import de.luca.dungeon_master_manager.i18n.strings
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A program that fails later than this was open and usable, so its exit code says nothing about opening the file. */
private const val START_PHASE_SECONDS = 10L

/** Opens a file in its default program, or a folder in the file manager. Tells the user if that is not possible. */
fun openWithSystem(file: File): Boolean =
    NotificationCenter.reportingFailure(problemOpening(file)) {
        if (!file.exists()) throw IOException(strings.errors.fileNotFound)
        val isLinux = System.getProperty("os.name").startsWith("Linux")
        if (!isLinux || !startOpener("xdg-open", file)) {
            if (!Desktop.isDesktopSupported()) throw IOException(strings.errors.notSupportedBySystem)
            Desktop.getDesktop().open(file)
        }
    } != null

/** Opens a PDF in the program the user chose for that in this app, or else in the default one. */
fun openPdfExternally(file: File): Boolean {
    val program = AppSettingsRepository.settings.value.pdfProgramPath ?: return openWithSystem(file)
    return NotificationCenter.reportingFailure(problemOpening(file)) {
        if (!file.exists()) throw IOException(strings.errors.fileNotFound)
        if (!startProgram(PdfPrograms.commandFor(program, file), file)) {
            throw IOException(strings.errors.programNotStarted)
        }
    } != null
}

/**
 * Starts [opener] with [file] and reports in the background if it fails. Returns false if [opener] is not installed.
 *
 * Java's Desktop is no replacement on Linux: it passes on the library path this app was started with, which makes
 * other programs crash, and it still reports success.
 */
internal fun startOpener(opener: String, file: File): Boolean = startProgram(listOf(opener, file.absolutePath), file)

private fun startProgram(command: List<String>, file: File): Boolean {
    val process = try {
        ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .apply { environment().remove("LD_LIBRARY_PATH") }
            .start()
    } catch (_: IOException) {
        return false
    }
    val startedAt = System.nanoTime()
    process.onExit().thenAccept {
        val seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startedAt)
        if (it.exitValue() != 0 && seconds < START_PHASE_SECONDS) {
            NotificationCenter.error(strings.errors.checkProgram(problemOpening(file)))
        }
    }
    return true
}

private fun problemOpening(file: File) = strings.errors.couldNotOpen(file.name)
