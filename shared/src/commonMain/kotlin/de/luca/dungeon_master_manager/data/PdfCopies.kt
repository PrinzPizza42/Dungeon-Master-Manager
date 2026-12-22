package de.luca.dungeon_master_manager.data

import java.io.File

data class PdfDifference(val fieldName: String, val before: String, val after: String)

/** What changes in a form when its file is replaced by another one. */
data class PdfComparison(
    val differences: List<PdfDifference>,
    /** Differences in fields that the PDF calculates itself. */
    val calculatedDifferences: Int,
    /** Fields that the other file does not have. Many of them mean that it is a different form or a printout. */
    val missingFields: Int,
    val totalFields: Int
)

fun comparePdfs(current: File, other: File): PdfComparison {
    val before = PdfForm.open(current).use { it.layout().fields }
    val after = PdfForm.open(other).use { it.layout().fields }
    val changed = before.values.filter { field -> after[field.name].let { it != null && it.value != field.value } }
    return PdfComparison(
        differences = changed.filterNot { it.isCalculated }.map { PdfDifference(it.name, it.value, after.getValue(it.name).value) },
        calculatedDifferences = changed.count { it.isCalculated },
        missingFields = before.keys.count { it !in after },
        totalFields = before.size
    )
}

/** The newest file in [folder] that a browser may have saved as an edited copy of [pdf], if it is newer than [pdf]. */
fun findEditedCopy(pdf: File, folder: File = File(System.getProperty("user.home"), "Downloads")): File? {
    val name = nameWithoutCopySuffix(pdf)
    return folder.listFiles().orEmpty()
        .filter { it.isFile && FileExtensions.isPdf(it.extension) && nameWithoutCopySuffix(it) == name }
        .filter { it.lastModified() > pdf.lastModified() }
        .maxByOrNull { it.lastModified() }
}

/** Browsers and this app add numbers such as " (1)" or "_1" to names that are taken. */
private fun nameWithoutCopySuffix(file: File): String =
    file.nameWithoutExtension.lowercase().replace(Regex("""([ _-]*\(\d+\)|[ _-]\d{1,2}| - (kopie|copy))+$"""), "")
