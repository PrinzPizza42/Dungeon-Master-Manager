package de.luca.dungeon_master_manager.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class PdfPin(
    val id: String,
    val pageIndex: Int,
    val x: Float,
    val y: Float,
    val entityId: String? = null,
    val fightId: String? = null,
    val title: String = "",
    val note: String = "",
    val colorULong: String? = null
)

@Serializable
data class PdfPinDocument(
    val version: Int = 1,
    val pins: List<PdfPin> = emptyList()
)

/**
 * Sidecar storage for PDF page pins, stored in `.pdf-pins/<pdfName>.json` next to the PDF.
 * Works for all PDFs regardless of write protection, encryption, or file size without modifying the PDF itself.
 */
object PdfPins {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun fileFor(pdf: File): File =
        File(File(pdf.absoluteFile.parentFile, ".pdf-pins"), "${pdf.name}.json")

    fun read(pdf: File): List<PdfPin> {
        val sidecar = fileFor(pdf)
        if (!sidecar.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<PdfPinDocument>(sidecar.readText()).pins
        }.getOrDefault(emptyList())
    }

    fun write(pdf: File, pins: List<PdfPin>) {
        val sidecar = fileFor(pdf)
        if (pins.isEmpty()) {
            if (sidecar.exists()) sidecar.delete()
            val dir = sidecar.parentFile
            if (dir != null && dir.isDirectory && dir.list().isNullOrEmpty()) {
                dir.delete()
            }
            return
        }
        val dir = sidecar.parentFile ?: return
        if (!dir.isDirectory) dir.mkdirs()
        sidecar.writeTextAtomically(json.encodeToString(PdfPinDocument.serializer(), PdfPinDocument(pins = pins)))
    }

    /** Moves the pin sidecar when a single PDF is renamed or moved. Folder moves bring `.pdf-pins` along automatically. */
    internal fun onMoved(from: File, to: File) {
        val oldFile = fileFor(from)
        if (!oldFile.isFile) return
        val newFile = fileFor(to)
        newFile.parentFile?.mkdirs()
        if (!oldFile.renameTo(newFile)) {
            oldFile.copyTo(newFile, overwrite = true)
            oldFile.delete()
        }
        val oldDir = oldFile.parentFile
        if (oldDir != null && oldDir.isDirectory && oldDir.list().isNullOrEmpty()) {
            oldDir.delete()
        }
    }

    internal fun onDeleted(pdf: File) {
        val sidecar = fileFor(pdf)
        if (sidecar.exists()) sidecar.delete()
        val dir = sidecar.parentFile
        if (dir != null && dir.isDirectory && dir.list().isNullOrEmpty()) {
            dir.delete()
        }
    }
}
