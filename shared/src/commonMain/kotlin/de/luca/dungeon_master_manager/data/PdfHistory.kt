package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.i18n.strings
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class PdfVersion(val file: File, val createdAt: LocalDateTime, val label: String, val isAutomatic: Boolean)

/**
 * Earlier versions of a PDF, kept as normal files in a hidden folder next to it.
 * Everything that writes must run while [DocumentSaver] holds the file, see [DocumentSaver.withSavedFile].
 */
object PdfHistory {
    const val MAX_LABEL_LENGTH = 40
    private const val MAX_AUTOMATIC_VERSIONS = 5
    private const val AUTOMATIC_LABEL = "(automatisch)"
    private const val TIME_LENGTH = 19
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")

    private fun folderOf(pdf: File) = File(File(pdf.absoluteFile.parentFile, ".pdf-versions"), pdf.name)

    /** Newest first. */
    fun versionsOf(pdf: File): List<PdfVersion> = folderOf(pdf).listFiles().orEmpty().mapNotNull { file ->
        val time = try {
            LocalDateTime.parse(file.name.take(TIME_LENGTH), TIME_FORMAT)
        } catch (_: DateTimeParseException) {
            return@mapNotNull null
        }
        val label = file.nameWithoutExtension.drop(TIME_LENGTH).trim()
        PdfVersion(file, time, label, isAutomatic = label == AUTOMATIC_LABEL)
    }.sortedByDescending { it.createdAt }

    /** Keeps the current content of [pdf] until the user deletes the version. */
    fun keep(pdf: File, label: String): PdfVersion {
        val cleanLabel = label.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().take(MAX_LABEL_LENGTH).trim()
        val folder = folderOf(pdf)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException(strings.pdf.versionFolderNotCreated)
        val taken = versionsOf(pdf).map { it.createdAt }.toSet()
        var time = LocalDateTime.now().withNano(0)
        while (time in taken) time = time.plusSeconds(1)
        val file = File(folder, "${time.format(TIME_FORMAT)} $cleanLabel".trim() + ".pdf")
        file.writeBytesAtomically(pdf.readBytes())
        return PdfVersion(file, time, cleanLabel, isAutomatic = cleanLabel == AUTOMATIC_LABEL)
    }

    /** Keeps the state from before the first edit of a day, so that a level-up can be undone without preparing for it. */
    fun keepBeforeFirstEditOfDay(pdf: File) {
        if (!pdf.isFile || versionsOf(pdf).any { it.createdAt.toLocalDate() == LocalDate.now() }) return
        keep(pdf, AUTOMATIC_LABEL)
        versionsOf(pdf).filter { it.isAutomatic }.drop(MAX_AUTOMATIC_VERSIONS).forEach { it.file.delete() }
    }

    /** Lets the versions follow a PDF that was renamed or moved. Those of files in a moved folder move along anyway. */
    internal fun onMoved(from: File, to: File) {
        val oldFolder = folderOf(from)
        if (!oldFolder.isDirectory) return
        val newFolder = folderOf(to)
        newFolder.parentFile.mkdirs()
        if (oldFolder.renameTo(newFolder)) return
        newFolder.mkdirs()
        oldFolder.listFiles().orEmpty().forEach { it.renameTo(File(newFolder, it.name)) }
        oldFolder.delete()
    }

    internal fun onDeleted(pdf: File) {
        folderOf(pdf).deleteRecursively()
    }
}
