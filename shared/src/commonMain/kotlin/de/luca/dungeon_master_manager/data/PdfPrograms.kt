package de.luca.dungeon_master_manager.data

import de.luca.dungeon_master_manager.i18n.strings
import java.io.File
import java.io.IOException

/** A program for PDFs. [path] is a program file, an app folder on macOS, or a .desktop file on Linux. */
data class PdfProgram(val name: String, val path: String)

object PdfPrograms {
    private enum class System { LINUX, WINDOWS, MAC }

    private val system: System = java.lang.System.getProperty("os.name").let {
        when {
            it.startsWith("Windows") -> System.WINDOWS
            it.startsWith("Mac") -> System.MAC
            else -> System.LINUX
        }
    }

    fun installed(): List<PdfProgram> = when (system) {
        System.LINUX -> desktopEntries(linuxApplicationFolders())
        System.WINDOWS -> windowsPrograms()
        System.MAC -> macPrograms()
    }.distinctBy { it.name }.sortedBy { it.name.lowercase() }

    fun nameOf(path: String): String =
        if (path.endsWith(".desktop")) readDesktopEntry(File(path))?.name ?: File(path).nameWithoutExtension
        else File(path).nameWithoutExtension

    /** The command that opens [file] with the program at [path]. */
    fun commandFor(path: String, file: File): List<String> {
        val program = File(path)
        if (!program.exists()) throw IOException(strings.errors.programMissing)
        return when {
            path.endsWith(".desktop") -> readDesktopEntry(program)?.commandFor(file)
                ?: throw IOException(strings.errors.programCannotOpenFiles)
            system == System.MAC && program.isDirectory -> listOf("open", "-a", path, file.absolutePath)
            else -> listOf(path, file.absolutePath)
        }
    }

    // --- Linux ---

    private class DesktopEntry(val name: String, val exec: String, val opensPdfs: Boolean) {
        fun commandFor(file: File): List<String> {
            val arguments = splitArguments(exec).mapNotNull { argument ->
                when (argument) {
                    "%f", "%F" -> file.absolutePath
                    "%u", "%U" -> file.toURI().toASCIIString().replaceFirst("file:/", "file:///")
                    "%i", "%c", "%k" -> null
                    else -> argument.replace("%%", "%")
                }
            }
            return if (Regex("%[fFuU]") in exec) arguments else arguments + file.absolutePath
        }
    }

    private fun linuxApplicationFolders(): List<File> {
        val home = java.lang.System.getProperty("user.home")
        val own = java.lang.System.getenv("XDG_DATA_HOME").orEmpty().ifBlank { "$home/.local/share" }
        val shared = java.lang.System.getenv("XDG_DATA_DIRS").orEmpty().ifBlank { "/usr/local/share:/usr/share" }
        return (listOf(own) + shared.split(':')).filter { it.isNotBlank() }.distinct().map { File(it, "applications") }
    }

    internal fun desktopEntries(folders: List<File>): List<PdfProgram> = folders
        .flatMap { folder -> folder.listFiles().orEmpty().filter { it.name.endsWith(".desktop") } }
        .mapNotNull { file -> readDesktopEntry(file)?.takeIf { it.opensPdfs }?.let { PdfProgram(it.name, file.path) } }

    private fun readDesktopEntry(file: File): DesktopEntry? {
        val lines = try {
            file.readLines()
        } catch (_: IOException) {
            return null
        }
        val values = lines.dropWhile { it.trim() != "[Desktop Entry]" }.drop(1).takeWhile { !it.startsWith("[") }
            .filter { '=' in it && !it.startsWith("#") }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        val exec = values["Exec"]
        if (exec.isNullOrBlank() || values["Hidden"] == "true" || values["Terminal"] == "true") return null
        return DesktopEntry(
            name = values["Name[${strings.locale.language}]"] ?: values["Name"] ?: file.nameWithoutExtension,
            exec = exec,
            opensPdfs = "application/pdf" in values["MimeType"].orEmpty().split(';')
        )
    }

    private fun splitArguments(command: String): List<String> =
        Regex(""""((?:[^"\\]|\\.)*)"|(\S+)""").findAll(command).map { match ->
            match.groups[1]?.value?.replace(Regex("""\\(.)"""), "$1") ?: match.value
        }.toList()

    // --- Windows and macOS ---

    private fun windowsPrograms(): List<PdfProgram> {
        val roots = listOf("ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA").mapNotNull { java.lang.System.getenv(it) }
        val programs = listOf(
            "Adobe Acrobat" to """Adobe\Acrobat DC\Acrobat\Acrobat.exe""",
            "Adobe Acrobat Reader" to """Adobe\Acrobat Reader DC\Reader\AcroRd32.exe""",
            "Microsoft Edge" to """Microsoft\Edge\Application\msedge.exe""",
            "Google Chrome" to """Google\Chrome\Application\chrome.exe""",
            "Firefox" to """Mozilla Firefox\firefox.exe""",
            "Foxit PDF Reader" to """Foxit Software\Foxit PDF Reader\FoxitPDFReader.exe""",
            "SumatraPDF" to """SumatraPDF\SumatraPDF.exe"""
        )
        return programs.flatMap { (name, path) -> roots.map { PdfProgram(name, File(it, path).path) } }
            .filter { File(it.path).isFile }
    }

    private fun macPrograms(): List<PdfProgram> {
        val names = listOf("Preview", "Adobe Acrobat", "Adobe Acrobat Reader", "Safari", "Google Chrome", "Firefox", "PDF Expert")
        val folders = listOf("/Applications", "/System/Applications", "/Applications/Adobe Acrobat DC")
        return names.flatMap { name -> folders.map { PdfProgram(name, "$it/$name.app") } }.filter { File(it.path).isDirectory }
    }
}
