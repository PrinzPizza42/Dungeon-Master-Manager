package de.luca.dungeon_master_manager.data.compendium

import de.luca.dungeon_master_manager.data.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.GraphicsEnvironment
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO

enum class CompendiumImageKind(val folderName: String) {
    SPELL("Spells"),
    ITEM("Items"),
}

object CompendiumImageStorage {

    private fun sanitizeBaseName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifBlank { "image" }

    private fun baseDir(isGlobal: Boolean, projectPath: String?): File? =
        if (isGlobal || projectPath.isNullOrBlank()) {
            ProjectRepository.globalImagesDir
        } else {
            File(projectPath, "Images")
        }

    fun resolveImageFile(relPath: String?, isGlobal: Boolean, projectPath: String?): File? {
        if (relPath.isNullOrBlank()) return null
        val root = baseDir(isGlobal, projectPath) ?: return null
        val direct = File(root, relPath)
        if (direct.exists()) return direct
        if (!isGlobal && !projectPath.isNullOrBlank()) {
            val alt = File(projectPath, relPath)
            if (alt.exists()) return alt
        }
        return direct
    }

    private fun nonConflictingTarget(dir: File, baseName: String, ext: String): File {
        dir.mkdirs()
        val safe = sanitizeBaseName(baseName)
        var target = File(dir, "$safe.$ext")
        var counter = 1
        while (target.exists()) {
            target = File(dir, "${safe}_$counter.$ext")
            counter++
        }
        return target
    }

    suspend fun importImageFile(
        source: File,
        kind: CompendiumImageKind,
        isGlobal: Boolean,
        projectPath: String?,
        baseName: String,
    ): String = withContext(Dispatchers.IO) {
        val root = baseDir(isGlobal, projectPath) ?: ProjectRepository.globalImagesDir
        val targetDir = File(root, kind.folderName)
        val ext = source.extension.lowercase().ifBlank { "png" }
        val target = nonConflictingTarget(targetDir, baseName, ext)
        Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        "${kind.folderName}/${target.name}"
    }

    suspend fun saveBufferedImage(
        image: BufferedImage,
        kind: CompendiumImageKind,
        isGlobal: Boolean,
        projectPath: String?,
        baseName: String,
    ): String = withContext(Dispatchers.IO) {
        val root = baseDir(isGlobal, projectPath) ?: ProjectRepository.globalImagesDir
        val targetDir = File(root, kind.folderName)
        val target = nonConflictingTarget(targetDir, baseName, "png")
        val tmp = File(targetDir, "${target.name}.tmp")
        if (!ImageIO.write(image, "png", tmp)) {
            tmp.delete()
            error("Failed to encode image as PNG")
        }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        "${kind.folderName}/${target.name}"
    }

    fun readClipboardImage(): BufferedImage? {
        if (GraphicsEnvironment.isHeadless()) return null
        return try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (!clipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)) return null
            val img = clipboard.getData(DataFlavor.imageFlavor) as? Image ?: return null
            if (img is BufferedImage) return img
            val w = img.getWidth(null)
            val h = img.getHeight(null)
            if (w <= 0 || h <= 0) return null
            val buffered = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g = buffered.createGraphics()
            g.drawImage(img, 0, 0, null)
            g.dispose()
            buffered
        } catch (_: Exception) {
            null
        }
    }

    suspend fun copyImageForScope(
        relPath: String?,
        kind: CompendiumImageKind,
        fromGlobal: Boolean,
        toGlobal: Boolean,
        projectPath: String?,
    ): String? = withContext(Dispatchers.IO) {
        if (relPath.isNullOrBlank()) return@withContext null
        if (fromGlobal == toGlobal) return@withContext relPath
        val source = resolveImageFile(relPath, fromGlobal, projectPath) ?: return@withContext null
        if (!source.exists()) return@withContext null
        importImageFile(
            source = source,
            kind = kind,
            isGlobal = toGlobal,
            projectPath = projectPath,
            baseName = source.nameWithoutExtension,
        )
    }
}
