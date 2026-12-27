package de.luca.dungeon_master_manager.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class BacklinkSourceKind { MARKDOWN, MAP_MARKER, MAP_NOTE, PDF_FIELD, PDF_PIN }

data class EntityBacklink(
    val id: String,
    val kind: BacklinkSourceKind,
    val filePath: String,
    val fileName: String,
    val relativePath: String,
    /** Context label, e.g. heading, "Page 2 · Inventory", or "Map Marker". */
    val locationLabel: String,
    val snippet: String? = null,
    val lineIndex: Int? = null,
    val markerId: String? = null,
    val noteId: String? = null,
    val mapX: Float? = null,
    val mapY: Float? = null,
    val pdfTarget: PdfTarget? = null
)

private data class CachedPdfLinks(
    val version: Pair<Long, Long>,
    val metadata: PdfEntityLinkMetadata,
    val fieldPages: Map<String, Int>
)

private object PdfLinkCache {
    private val cache = ConcurrentHashMap<String, CachedPdfLinks>()

    fun read(file: File): CachedPdfLinks? {
        val version = file.lastModified() to file.length()
        val existing = cache[file.path]
        if (existing != null && existing.version == version) return existing
        val loaded = runCatching {
            PdfForm.open(file).use { form ->
                val raw = form.readRawEntityLinks()
                val fieldPages = if (raw.fields.isNotEmpty()) {
                    val map = HashMap<String, Int>()
                    form.layout().pages.forEachIndexed { pageIndex, page ->
                        for (widget in page.widgets) {
                            map.putIfAbsent(widget.fieldName, pageIndex)
                        }
                    }
                    map
                } else {
                    emptyMap()
                }
                CachedPdfLinks(version, raw, fieldPages)
            }
        }.getOrNull() ?: return null
        cache[file.path] = loaded
        return loaded
    }
}

object EntityBacklinkScanner {
    private val mapJson = Json { ignoreUnknownKeys = true }
    private val IGNORED_DIRS = setOf("map-cache", ".pdf-versions", ".pdf-pins", "build", ".gradle", ".git")
    private val HEADING_REGEX = Regex("""^#{1,6}\s+(.+)$""")

    suspend fun findBacklinks(
        entityId: String,
        projectPath: String,
        isGlobal: Boolean,
        entityNamesById: Map<String, String> = emptyMap(),
        fightNamesById: Map<String, String> = emptyMap()
    ): List<EntityBacklink> = withContext(Dispatchers.IO) {
        if (entityId.isBlank()) return@withContext emptyList()
        // Flush pending edits so recently added links show up immediately
        DocumentSaver.flushAll()

        val roots = mutableListOf<File>()
        if (projectPath.isNotBlank()) {
            val dir = File(projectPath)
            if (dir.isDirectory) roots.add(dir)
        }
        if (isGlobal) {
            if (projectPath.isBlank()) {
                val baseDir = ProjectRepository.baseDir
                if (baseDir.isDirectory) {
                    baseDir.listFiles()
                        ?.filter { it.isDirectory && !it.name.startsWith(".") }
                        ?.sortedBy { it.name.lowercase() }
                        ?.forEach { roots.add(it) }
                }
            }
            if (ProjectRepository.globalNotesDir.isDirectory) roots.add(ProjectRepository.globalNotesDir)
            if (ProjectRepository.globalPdfsDir.isDirectory) roots.add(ProjectRepository.globalPdfsDir)
        }

        val mentionToken = "@[$entityId]"
        val results = mutableListOf<EntityBacklink>()
        val seenFiles = HashSet<String>()

        for (root in roots) {
            val files = root.walkTopDown()
                .onEnter { dir -> dir == root || (!dir.name.startsWith(".") && dir.name !in IGNORED_DIRS) }
                .filter { it.isFile && !it.name.startsWith(".") }
            for (file in files) {
                val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                if (!seenFiles.add(canonical)) continue
                val rel = runCatching { file.relativeTo(root).path }.getOrDefault(file.name)
                try {
                    when {
                        FileExtensions.isMarkdown(file.extension) -> {
                            scanMarkdown(file, rel, entityId, mentionToken, entityNamesById, results)
                        }
                        FileExtensions.isMap(file.extension) -> {
                            scanMap(file, rel, entityId, mentionToken, entityNamesById, fightNamesById, results)
                        }
                        FileExtensions.isPdf(file.extension) -> {
                            scanPdf(file, rel, entityId, results)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Corrupt or unreadable individual files must not break the whole backlink scan
                }
            }
        }

        results.sortedWith(
            compareBy(
                { it.kind.ordinal },
                { it.relativePath.lowercase() },
                { it.pdfTarget?.pageIndex ?: it.lineIndex ?: 0 },
                { it.id }
            )
        )
    }

    private fun scanMarkdown(
        file: File,
        relativePath: String,
        entityId: String,
        mentionToken: String,
        entityNamesById: Map<String, String>,
        out: MutableList<EntityBacklink>
    ) {
        val text = file.readText()
        if (!text.contains(mentionToken)) return
        val lines = text.lines()
        var currentHeading: String? = null
        lines.forEachIndexed { lineIndex, line ->
            val headingMatch = HEADING_REGEX.matchEntire(line.trim())
            if (headingMatch != null) {
                currentHeading = headingMatch.groupValues[1].trim()
            }
            if (line.contains(mentionToken)) {
                val resolvedSnippet = line.trim().replace(Regex("""@\[([^\]]+)]""")) { m ->
                    entityNamesById[m.groupValues[1]] ?: m.value
                }.take(140)
                val location = currentHeading ?: "L${lineIndex + 1}"
                out.add(
                    EntityBacklink(
                        id = "md::${file.path}::$lineIndex::$entityId",
                        kind = BacklinkSourceKind.MARKDOWN,
                        filePath = file.path,
                        fileName = file.name,
                        relativePath = relativePath,
                        locationLabel = location,
                        snippet = resolvedSnippet,
                        lineIndex = lineIndex
                    )
                )
            }
        }
    }

    private fun scanMap(
        file: File,
        relativePath: String,
        entityId: String,
        mentionToken: String,
        entityNamesById: Map<String, String>,
        fightNamesById: Map<String, String>,
        out: MutableList<EntityBacklink>
    ) {
        val raw = file.readText()
        if (raw.isBlank() || !raw.contains(entityId)) return
        val mapData = mapJson.decodeFromString<MapData>(raw)
        for (marker in mapData.markers) {
            if (marker.entityId == entityId) {
                out.add(
                    EntityBacklink(
                        id = "map-marker::${file.path}::${marker.id}",
                        kind = BacklinkSourceKind.MAP_MARKER,
                        filePath = file.path,
                        fileName = file.name,
                        relativePath = relativePath,
                        locationLabel = marker.title?.takeIf { it.isNotBlank() } ?: "Marker",
                        markerId = marker.id,
                        mapX = marker.x,
                        mapY = marker.y
                    )
                )
            }
        }
        val elements = mapData.notes?.elements.orEmpty()
        for (element in elements) {
            if (element is TextNote && element.text.contains(mentionToken)) {
                val resolved = resolveMapNoteDisplayText(element.text, entityNamesById, fightNamesById).take(140)
                out.add(
                    EntityBacklink(
                        id = "map-note::${file.path}::${element.id}",
                        kind = BacklinkSourceKind.MAP_NOTE,
                        filePath = file.path,
                        fileName = file.name,
                        relativePath = relativePath,
                        locationLabel = "Map Note",
                        snippet = resolved,
                        noteId = element.id,
                        mapX = element.x,
                        mapY = element.y
                    )
                )
            }
        }
    }

    private fun scanPdf(
        file: File,
        relativePath: String,
        entityId: String,
        out: MutableList<EntityBacklink>
    ) {
        val cached = PdfLinkCache.read(file)
        if (cached != null && cached.metadata.fields.isNotEmpty()) {
            for ((fieldName, links) in cached.metadata.fields) {
                val matches = links.filter { it.entityId == entityId }
                if (matches.isEmpty()) continue
                val pageIndex = cached.fieldPages[fieldName] ?: 0
                out.add(
                    EntityBacklink(
                        id = "pdf-field::${file.path}::$fieldName::$entityId",
                        kind = BacklinkSourceKind.PDF_FIELD,
                        filePath = file.path,
                        fileName = file.name,
                        relativePath = relativePath,
                        locationLabel = "S. ${pageIndex + 1} · $fieldName",
                        snippet = matches.first().label,
                        pdfTarget = PdfTarget(file.path, pageIndex, fieldName)
                    )
                )
            }
        }
        val pins = PdfPins.read(file)
        for (pin in pins) {
            if (pin.entityId == entityId) {
                val label = pin.title.ifBlank { "S. ${pin.pageIndex + 1} · Pin" }
                out.add(
                    EntityBacklink(
                        id = "pdf-pin::${file.path}::${pin.id}",
                        kind = BacklinkSourceKind.PDF_PIN,
                        filePath = file.path,
                        fileName = file.name,
                        relativePath = relativePath,
                        locationLabel = label,
                        snippet = pin.note.takeIf { it.isNotBlank() }?.take(140),
                        pdfTarget = PdfTarget(file.path, pin.pageIndex, fieldName = null, pinId = pin.id, y = pin.y)
                    )
                )
            }
        }
    }
}
