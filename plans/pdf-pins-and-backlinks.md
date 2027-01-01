# PDF Page Pins & Entity Backlinks

Status: done
Branch: feature/pdf-pins-and-backlinks
Other app: not affected

## Goal

The DM can pin entities, prepared fights, or quick DM notes directly onto any PDF page (including large or read-only adventure modules and rulebooks) using fast sidecar JSON files, and can inspect a new *Backlinks* (*Verweise*) tab inside every Entity Popout window to see and jump directly to every Markdown note, map marker, map text note, PDF form field, and PDF page pin that references that entity.

## Prerequisites

- `plans/pdf-entity-links.md` (`feature/pdf-entity-links`) must be merged first, because this plan builds on `PdfEntityLinks`, `EntityHoverCard`, `rememberLinkableEntities`, and `PdfLinksSidebar`.

## Behavior

- **PDF Page Pins (Sidecar JSON):**
  - Stored in `.pdf-pins/<pdfFileName>.json` inside the PDF's parent folder (hidden dot-folder, never shown in the Explorer tree; follows the PDF automatically on rename/move/delete via `DocumentSaver`, matching `PdfHistory`).
  - Works on **all** PDFs regardless of `ViewOnlyReason` (including no-field, read-only, encrypted, signed, and >64 MB PDFs) without modifying the PDF file itself.
  - **Placing pins:**
    - Toolbar toggle button `Pin setzen` (plus right-click on any non-link PDF page spot -> *Pin hier setzen…*).
    - Clicking on a page opens `PdfPinDialog` where the DM links an Entity, a Prepared/Finished Fight, or writes a standalone note with optional custom title and color.
    - Pressing `Esc` exits pin-placement mode.
  - **Interacting with pins on the page:**
    - Rendered as Grimoire pin badges (entity color + initial/portrait, `⚔` for fights, `📌` for plain notes) at normalized `(x, y)` page coordinates.
    - Toolbar toggle lets the DM hide/show pins on the current PDF (shown by default whenever pins exist).
    - Hover shows `EntityHoverCard` (with optional pin note) or a compact note card.
    - Click (or `Ctrl+Click`) opens the linked Entity Popout or Fight (or `PdfPinDialog` for a note-only pin).
    - Dragging a pin moves it smoothly and persists the updated `(x, y)` clamped to `0.02f..0.98f` on drop.
    - Right-clicking a pin shows a context menu: *Open entity/fight*, *Edit pin…*, *Delete pin*.
    - If a pinned entity is deleted, the pin is preserved with a red deleted badge (never silently deleting DM notes) and can be edited or deleted by hand.
  - **Sidebar integration:**
    - `PdfLinksSidebar` includes a *Pins* section; clicking a pin scrolls to its page and vertical position and briefly pulses/highlights it.
- **Entity Backlinks (*Verweise*) in `EntityPopoutScreen`:**
  - Adds a 4th tab (`index = 3`, keeping `0 = Notes`, `1 = Portrait`, `2 = PDF` unchanged) labeled *Verweise* / *Backlinks* (with item count once loaded).
  - Scans on `Dispatchers.IO` for references to the current entity across:
    1. **Markdown notes (`.md`):** `@[entityId]` mentions (shows file name, nearest heading or line number, and resolved snippet).
    2. **Maps (`.map`):** `markers` with matching `entityId` and `TextNote` elements containing `@[entityId]`.
    3. **PDF form fields (`.pdf`):** `/DMMEntityLinks` catalog entries with matching `entityId` (cached by `lastModified to length` so repeated opens are instant).
    4. **PDF page pins (`.pdf-pins/*.json`):** pins with matching `entityId`.
  - For project entities, scans the current campaign folder; for global entities, scans the current campaign folder (if open) plus `ProjectRepository.globalNotesDir` and `ProjectRepository.globalPdfsDir`.
  - Clicking any backlink brings the main window to front, opens the target file, and jumps directly to the exact marker, map note, PDF field, or PDF pin.
  - Includes a manual refresh button and clear empty/loading states.

## Not included

- Writing native PDF `/Text` annotations into PDF files (pins stay strictly in sidecar JSON).
- Indexing PDF pins in `UniversalSearchService` (can be added later if desired).
- Cross-campaign backlink scanning across closed campaigns.
- Jumping to an exact character line inside `MarkdownEditor` beyond opening the file/heading (uses existing `openFile` / `openHeading` behavior).

## Decisions

- **Sidecar JSON `.pdf-pins/<pdfName>.json` mirroring `PdfHistory`:** Works on every PDF (including >64 MB rulebooks and protected adventure PDFs), writes atomically in milliseconds, never alters original PDFs, and reuses the exact `DocumentSaver` move/delete hook pattern already proven by `.pdf-versions`.
- **Preserve pins when an entity is deleted:** Unlike map markers, PDF pins can hold custom DM notes; keeping them visible with a deleted-entity indicator avoids silently losing user work.
- **Extend `PdfTarget` with optional `pinId` and `y`:** Keeps all existing `PdfTarget(path, pageIndex, fieldName)` call sites source-compatible while enabling exact scroll + highlight for pins.
- **Typed `GlobalFileOpener.navigationRequests`:** Lets `EntityPopoutScreen` (which runs in its own window without direct access to `ProjectEditorViewModel`) trigger `openMapAtMarker`, `openMapAtNote`, and `openPdfAt` cleanly while preserving `GlobalFileOpener.openFile(File)`.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/PdfHistory.kt`: `PdfHistory`, `folderOf`, `onMoved`, `onDeleted`, exact sidecar storage & relocation pattern to copy for `PdfPins`.
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/DocumentSaver.kt`: `replaceOnDisk` (line 130) and `relocate` (line 156), where `PdfHistory.onDeleted` / `onMoved` are hooked.
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/PdfTextIndex.kt`: `PdfTarget`, `PdfTextIndex`, target data class and file-version cache pattern.
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/PdfEntityLinks.kt`: `PdfEntityLinkMetadata`, `PDF_ENTITY_LINKS_KEY` (added in Plan 1).
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/GlobalFileOpener.kt`: `GlobalFileOpener`, cross-window file-open bus.
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ProjectEditorScreen.kt`: `LaunchedEffect` collecting `GlobalFileOpener.openFileRequests` (lines 130–147).
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/EntityPopoutScreen.kt`: `PrimaryTabRow` and tab dispatch (lines 279–440).
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfViewer.kt`: `PdfViewer`, `LaunchedEffect(target, layout == null)` (lines 148–157), toolbar and sidebar state.
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfPageView.kt`: `PdfPageView`, pointer events and page overlay container.
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfLinksSidebar.kt`: `PdfLinksSidebar` (added in Plan 1).
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/UniversalSearchService.kt`: `resolveMapNoteDisplayText` (lines 777–797) and `.map` / `.md` scanning pattern (lines 172–250).
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`: `PdfStrings` and `EntityStrings`.

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Add PDF sidecar pin model, atomic JSON storage, and `DocumentSaver` lifecycle hooks
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/PdfPins.kt`:
      - Data classes:
        ```kotlin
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
        ```
      - `object PdfPins`:
        - `fun fileFor(pdf: File): File = File(File(pdf.absoluteFile.parentFile, ".pdf-pins"), "${pdf.name}.json")`
        - `fun read(pdf: File): List<PdfPin>` (returns `emptyList()` if missing or unreadable; uses `Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }`).
        - `fun write(pdf: File, pins: List<PdfPin>)` (if `pins.isEmpty()`, deletes the sidecar file and prunes empty `.pdf-pins` directory; otherwise creates `.pdf-pins` and writes via `writeTextAtomically`).
        - `internal fun onMoved(from: File, to: File)` (moves sidecar file for a single moved/renamed PDF; folder moves bring `.pdf-pins` along automatically).
        - `internal fun onDeleted(pdf: File)` (deletes sidecar file when a PDF is deleted).
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/DocumentSaver.kt`:
      - Call `PdfPins.onDeleted(File(path))` alongside `PdfHistory.onDeleted(File(path))` in `replaceOnDisk`.
      - Call `PdfPins.onMoved(File(from), File(to))` alongside `PdfHistory.onMoved(File(from), File(to))` in `relocate`.
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/PdfTextIndex.kt`:
      - Extend `PdfTarget`: `data class PdfTarget(val path: String, val pageIndex: Int, val fieldName: String?, val pinId: String? = null, val y: Float? = null)`.
  - Copy the pattern of: `PdfHistory.kt` (`folderOf`, `onMoved`, `onDeleted`) and `DocumentSaver.kt` (`replaceOnDisk`, `relocate`).
  - Test: New `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/PdfPinsTest.kt`:
    - Save and reload `PdfPin` list round-trip; saving empty list removes the JSON file.
    - Legacy/minimal JSON without optional fields and with unknown extra fields loads cleanly.
    - `PdfPins.onMoved` moves the sidecar when a PDF is renamed/moved; `PdfPins.onDeleted` deletes it.
    - Works identically for a read-only (`setReadOnly()`) PDF file.
  - Check: `./check.sh PdfPinsTest`
  - Commit: "Add sidecar JSON storage and lifecycle hooks for PDF page pins"

- [x] 2. Add PDF pin placement, drag-to-move, edit dialog, and sidebar integration
  - Change:
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`:
      - Add keys to `PdfStrings`:
        - `addPin` (EN: `"Add pin"`, DE: `"Pin setzen"`)
        - `addPinHere` (EN: `"Add pin here…"`, DE: `"Pin hier setzen…"`)
        - `pinPlaceHint` (EN: `"Click on a page to place a pin (Esc to cancel)."`, DE: `"Auf eine Seite klicken, um einen Pin zu setzen (Esc zum Abbrechen)."`)
        - `showPins` / `hidePins` (EN: `"Show pins"` / `"Hide pins"`, DE: `"Pins einblenden"` / `"Pins ausblenden"`)
        - `pinsSection` (EN: `"Page pins"`, DE: `"Seiten-Pins"`)
        - `newPinTitle` / `editPinTitle` (EN: `"New PDF pin"` / `"Edit PDF pin"`, DE: `"Neuer PDF-Pin"` / `"PDF-Pin bearbeiten"`)
        - `pinNoteLabel` (EN: `"Note (optional)"`, DE: `"Notiz (optional)"`)
        - `pinTitleLabel` (EN: `"Title (optional)"`, DE: `"Titel (optional)"`)
        - `editPin` / `deletePin` (EN: `"Edit pin…"` / `"Delete pin"`, DE: `"Pin bearbeiten…"` / `"Pin löschen"`)
        - `pinNotSaved` (EN: `"Could not save PDF pin"`, DE: `"PDF-Pin konnte nicht gespeichert werden"`)
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfPinDialog.kt`:
      - Modal dialog to create/edit a `PdfPin`: searchable picker for Entity / Fight (or none for note-only pin), optional title, multiline note field, color picker (defaulting to linked entity color or `GrimoireColors.GoldPrimary`), explicit text colors on active & disabled buttons.
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfPageView.kt`:
      - Accept `pins: List<PdfPin>`, `showPins: Boolean`, `isPlacingPin: Boolean`, `highlightedPinId: String?`, `onPlacePinAt: (pageIndex: Int, x: Float, y: Float) -> Unit`, `onClickPin: (PdfPin) -> Unit`, `onEditPin: (PdfPin) -> Unit`, `onDeletePin: (PdfPin) -> Unit`, `onMovePin: (pinId: String, x: Float, y: Float) -> Unit`.
      - When `isPlacingPin` is `true`, primary tap invokes `onPlacePinAt` instead of editing a field.
      - Secondary click on an area that is neither a link nor an editable multiline field opens a context menu with `strings.pdf.addPinHere`.
      - Render visible pins on top of the page as 26.dp circular/teardrop Grimoire badges positioned at `(pin.x * pageSize.width, pin.y * pageSize.height)` with hover card, click-to-open, right-click menu, gold ring when `pin.id == highlightedPinId`, and pointer drag (`detectDragGestures`) that previews live position and calls `onMovePin` on drag end.
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfViewer.kt` & `PdfLinksSidebar.kt`:
      - Load `pins` for `File(filePath)` in `LaunchedEffect(filePath)` on `Dispatchers.IO`; persist mutations on `Dispatchers.IO` inside `NotificationCenter.reportingFailure(strings.pdf.pinNotSaved)`.
      - Add `Pin setzen` toggle button and pin visibility toggle to the toolbar; handle `Esc` to exit pin-placement mode.
      - Update `LaunchedEffect(target, layout == null)` in `PdfViewer.kt` so a `PdfTarget` with `pinId != null` and `y != null` scrolls to `page.heightPt * y * zoom * DP_PER_POINT - TARGET_MARGIN` and sets `highlightedPinId` (cleared after `HIGHLIGHT_TIME_MS`).
      - Add *Page pins* section to `PdfLinksSidebar` (click scrolls & highlights pin; popout button opens entity/fight; edit/delete actions).
  - Copy the pattern of: marker placement & `EditMarkerDialog` in `ui/MapViewer.kt`, and `highlightedField` timeout in `ui/pdf/PdfViewer.kt:92-96`.
  - Test: New `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/PdfPinsUiTest.kt`:
    - Open a read-only static PDF (`TestPdf.writePages`), place a pin linked to an entity, verify `.pdf-pins/<name>.json` is created, click the pin to verify `onOpenEntity` fires, and open the sidebar to verify the pin appears and scrolls on click.
  - Check: `./check.sh PdfPinsUiTest`
  - Commit: "Add PDF page pin overlay, dialog, and sidebar section"

- [x] 3. Implement Entity Backlinks scanner across Markdown, Maps, PDF form fields, and PDF pins
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/EntityBacklinks.kt`:
      - Data classes:
        ```kotlin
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
        ```
      - Lightweight `PdfLinkCache` (same `ConcurrentHashMap<String, Pair<Pair<Long, Long>, PdfEntityLinkMetadata>>` version-keyed pattern as `PdfTextIndex`) that reads only `/DMMEntityLinks` + field page indices from a PDF without rendering pages.
      - `object EntityBacklinkScanner`:
        - `suspend fun findBacklinks(entityId: String, projectPath: String, isGlobal: Boolean, entityNamesById: Map<String, String>, fightNamesById: Map<String, String>): List<EntityBacklink>` running on `Dispatchers.IO` (rethrows `CancellationException`):
          - Walks `projectPath` (if non-blank) plus `ProjectRepository.globalNotesDir` & `ProjectRepository.globalPdfsDir` when `isGlobal`, skipping hidden dot-folders (`map-cache`, `.pdf-versions`, `.pdf-pins`, `build`, etc.).
          - `.md`: finds `@[entityId]` matches, computes line index + nearest preceding `#` heading + 1-line resolved snippet.
          - `.map`: decodes `MapData`, finds `markers` with `entityId == target` and `TextNote` elements containing `@[entityId]` (resolved via `resolveMapNoteDisplayText`).
          - `.pdf`: checks `PdfLinkCache` for form-field links with `entityId == target` -> creates `PDF_FIELD` backlink with `PdfTarget(file.path, pageIndex, fieldName)`; also reads `PdfPins.read(file)` for pins with `entityId == target` -> creates `PDF_PIN` backlink with `PdfTarget(file.path, pin.pageIndex, fieldName = null, pinId = pin.id, y = pin.y)`.
          - Deduplicates by file/location and sorts by `kind`, then `relativePath`, then page/line.
  - Copy the pattern of: `UniversalSearchService.collectFiles` (`data/UniversalSearchService.kt:172-265`) and `PdfTextIndex` version caching (`data/PdfTextIndex.kt:27-75`).
  - Test: New `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/EntityBacklinksTest.kt`:
    - Temp campaign containing a `.md` file with `@[id]`, a `.map` file with a marker + a `TextNote` mentioning `@[id]`, a `.pdf` with a `/DMMEntityLinks` entry for `id`, and a `.pdf-pins` sidecar pinning `id`.
    - Verify `EntityBacklinkScanner.findBacklinks` returns all 5 backlinks with accurate `kind`, `locationLabel`, `markerId`/`noteId`/`pdfTarget`, and excludes unrelated entities.
    - Verify corrupt `.map` or unreadable `.pdf` is skipped gracefully without failing the scan.
  - Check: `./check.sh EntityBacklinksTest`
  - Commit: "Add entity backlinks scanner for Markdown, maps, PDF fields, and PDF pins"

- [x] 4. Add cross-window navigation targets and the Backlinks tab in `EntityPopoutScreen`
  - Change:
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`:
      - Add keys to `EntityStrings`:
        - `backlinksTab` (EN: `"Backlinks"`, DE: `"Verweise"`)
        - `backlinksTabCount(count: Int)` (EN: `"Backlinks ($count)"`, DE: `"Verweise ($count)"`)
        - `noBacklinks` (EN: `"This entity is not linked anywhere yet."`, DE: `"Diese Entity ist noch nirgends verlinkt."`)
        - `noBacklinksHint` (EN: `"Mention it with @ in notes, map notes, or PDF fields, or pin it on a map or PDF."`, DE: `"Erwähne sie mit @ in Notizen, Kartennotizen oder PDF-Feldern, oder setze einen Pin auf einer Karte oder einem PDF."`)
        - `backlinksNotesGroup` (EN: `"Notes"`, DE: `"Notizen"`)
        - `backlinksMapsGroup` (EN: `"Maps"`, DE: `"Karten"`)
        - `backlinksPdfsGroup` (EN: `"PDFs"`, DE: `"PDFs"`)
        - `backlinkPinLocation(page: Int)` (EN: `"Page $page · Pin"`, DE: `"Seite $page · Pin"`)
        - `refreshBacklinks` (EN: `"Refresh"`, DE: `"Aktualisieren"`)
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/GlobalFileOpener.kt`:
      - Add `sealed interface NavigationTarget`:
        - `data class FileTarget(val file: File, val headingLine: Int? = null) : NavigationTarget`
        - `data class MapMarkerTarget(val mapPath: String, val markerId: String) : NavigationTarget`
        - `data class MapNoteTarget(val mapPath: String, val noteId: String, val x: Float, val y: Float) : NavigationTarget`
        - `data class PdfLocationTarget(val target: PdfTarget) : NavigationTarget`
      - Add `val navigationRequests: SharedFlow<NavigationTarget>` and `fun navigate(target: NavigationTarget)` alongside existing `openFile(file: File)` (unchanged).
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ProjectEditorScreen.kt`:
      - Collect `GlobalFileOpener.navigationRequests` alongside `openFileRequests`: dispatch to `viewModel.openFile` / `openHeading` / `openMapAtMarker` / `openMapAtNote` / `openPdfAt` and bring `window` to front (unminimizing if needed).
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/EntityBacklinksTab.kt`:
      - `@Composable fun EntityBacklinksTab(entity: Entity, isGlobal: Boolean, projectPath: String, entities: List<Entity>, onNavigate: (EntityBacklink) -> Unit, modifier: Modifier = Modifier)`:
        - Loads backlinks asynchronously via `EntityBacklinkScanner.findBacklinks` (reloads when `entity.id` or refresh counter changes).
        - Displays a refresh bar + `LazyColumn` (with stable keys `item.id`) grouped into *Notes*, *Maps*, and *PDFs* with location subtitle, preview snippet, and clickable cards styled with `GrimoireColors.SurfaceCard` / `BorderBronze`.
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/EntityPopoutScreen.kt`:
      - Add 4th tab (`index = 3`) in `PrimaryTabRow` for `strings.entities.backlinksTab` (showing count once loaded) and render `EntityBacklinksTab` when `selectedTabIndex == 3`, routing clicks to `GlobalFileOpener.navigate(...)`.
  - Copy the pattern of: `ProjectEditorScreen.kt` (lines 130–147) for bringing the main window to front, and `EntityPopoutScreen.kt` (lines 279–323) for `PrimaryTabRow` styling.
  - Test: New `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/EntityBacklinksUiTest.kt`:
    - Render `EntityBacklinksTab` for a temp campaign with Markdown, Map, PDF field, and PDF pin references; assert all groups render and clicking a PDF field backlink emits the expected `PdfTarget` to `onNavigate`.
  - Check: `./check.sh`
  - Commit: "Add Entity Backlinks tab and cross-window jump navigation"

## Risks

- **Stale PDF link cache after edits:** If a user links an entity in a PDF and immediately checks the *Backlinks* tab, `PdfLinkCache` must see the new file version (`lastModified to length`) and also flush pending `DocumentSaver` edits or reflect in-memory changes. Mitigated by calling `DocumentSaver.flushAll()` (or checking pending `DocumentSaver` edits) before scanning in `EntityBacklinkScanner.findBacklinks`.
- **Pin drag vs. scroll / click gestures on `PdfPageView`:** Dragging a pin inside a scrollable `LazyColumn` must consume pointer events on the pin badge so the page doesn't scroll horizontally/vertically while repositioning. Mitigated by attaching `pointerInput(pin.id) { detectDragGestures(...) }` directly to the pin badge Box.
- **Performance on large campaigns with many PDFs:** Scanning dozens of PDFs on every tab switch could feel slow if uncached. Mitigated by caching `/DMMEntityLinks` per `(lastModified, length)` in `PdfLinkCache` and running the scan strictly on `Dispatchers.IO`.

## Done when

- [x] `./check.sh` passes
- [ ] Pins can be placed, edited, dragged, clicked, and deleted on both form PDFs and read-only/static PDFs, persist in `.pdf-pins/<name>.json`, and follow the PDF on rename/move/delete
- [ ] The *Verweise* / *Backlinks* tab in `EntityPopoutScreen` lists all Markdown, Map, PDF field, and PDF pin references and jumps directly to the exact location in the main window
- [ ] Click through by the user:
  1. Open a static/read-only PDF, click *Pin setzen*, place an Entity pin and a Fight pin, drag one pin to a new spot, close and reopen the PDF to verify persistence.
  2. Rename the PDF in the Explorer and verify its pins remain intact.
  3. Open the pinned entity's Popout window -> switch to the *Verweise* tab -> verify Markdown notes, Map markers/notes, PDF form fields, and PDF pins all appear.
  4. Click a PDF field backlink and a PDF pin backlink and verify the main window comes to front, opens the PDF, scrolls to the exact spot, and highlights the field/pin.
