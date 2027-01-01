# Map Session Tools (Player Ping, Distance Ruler, Searchable Map Notes & PNG Snapshot Export)

Status: in progress (awaiting user click-through)
Branch: `map-session-tools`, created from `map-notes-overlay` (after it is merged to `master`)
Other app: not affected

## Goal

Add four live-tabletop and navigation tools on top of the map and notes overlay: an animated golden Ping/Beacon for pointing out spots in Player Preview, a drag-to-measure Distance Ruler with optional per-map scale calibration, Universal Search (`Ctrl+F`) indexing & jump-to for map text notes, and off-main-thread PNG snapshot export for both Player View (respecting Fog of War, hiding DM secrets) and DM View.

## Behavior

- **Ping / Beacon (Player Preview & DM view)**:
  - **`Alt` + Left-Click** anywhere on the map (without switching tools) or clicking while the toolbar **"Ping"** mode is active emits an animated concentric golden shockwave ring at that map coordinate, auto-fading over `1.4s`. Multiple rapid pings can overlap cleanly.
  - Never modifies the `.map` file or adds undo steps.
  - In Battery Saver mode (`isEcoMode`), displays a clean static golden beacon ring for `0.9s` with no per-frame animation.
- **Distance Ruler & Per-Map Scale Calibration**:
  - Toolbar toggle **"Lineal"** / **"Ruler"** in both DM view and Player Preview (mutually exclusive with Fog, Notes, Add Pin, and Ping).
  - Left-click and drag across the map to draw a temporary dashed golden measurement line with end caps and a live readable pill badge at the midpoint:
    - When calibrated: displays real distance in the map's unit (e.g., `"35 ft (7 Felder)"` / `"35 ft (7 sq)"` when `unit == "ft"`, `"12.5 m"`, `"4.2 km"`, `"2.0 mi"`, `"8 sq"`).
    - When uncalibrated: displays relative span (`"24 % der Kartenbreite"` / `"24% of map width"`) plus a subtle hint in DM view to calibrate.
  - In DM view only (never shown in Player Preview), the active Ruler strip offers **"Maßstab kalibrieren" / "Calibrate scale"** (drag a known reference segment -> compact dialog asks for real distance & unit `ft` / `m` / `km` / `mi` / `sq` -> saved in `.map` under `MapData.scale: MapScale? = null`) and **"Maßstab löschen" / "Clear scale"**. Old `.map` files without `scale` load with `scale == null` and serialize unchanged.
- **Map Text Notes in Universal Search (`Ctrl+F`)**:
  - `UniversalSearchService` indexes every `TextNote` inside `.map` files (`SearchItemType.MAP_NOTE`), resolving `@[entityId]` links to their current entity or fight names so searching `"Goblin"` finds a map text note containing `@[goblin-id]`.
  - Supports prefix `note:` / `notiz:` (and appears in general & `m:` searches).
  - Selecting a `MAP_NOTE` result in `FileSearchOverlay` shows the map name and full resolved note snippet; pressing `Enter` opens the `.map` tab, ensures DM notes are visible, smoothly pans & zooms onto `(note.x, note.y)` (same animation as `focusOnMarker`), and pulses a gold highlight around that note for `3s`.
- **Export Map Snapshot (PNG)**:
  - Toolbar button **"Exportieren (PNG)" / "Export PNG"**:
    - In Player Preview: opens native Save dialog (`<mapName>-player.png`) and exports the exact Player View (map + opaque Fog of War if enabled + only `playerVisibleMarkers` + active temporary player notes; **never** hidden/fogged markers, planned fights, or DM notes).
    - In DM view: opens a compact 2-item dropdown: **"Spieleransicht als PNG..." / "Export Player View (PNG)..."** and **"DM-Ansicht als PNG..." / "Export DM View (PNG)..."** (DM view includes translucent fog, all markers, and DM notes, expanding canvas margins if `extendedCanvas` has off-map notes).
  - Runs off the UI thread (`withContext(Dispatchers.IO)`), writes atomically via `writeBytesAtomically`, caps longest dimension at `4096 px` to avoid JVM OOM on huge maps, and reports success/failure via `NotificationCenter`.

## Not included

- No permanent multi-segment measurement polylines or snap-to-grid overlay (single straight-line ruler keeps the UI fast and works on gridless world/region maps too).
- No network-synced pings (single-machine local desktop / second-screen Player Preview only).
- No PDF or SVG map export (PNG only).
- No changes to `Exchange.kt` or `DnD-Fight-Manager-KMP`.

## Decisions

- **Reuse Skia directly for PNG export**: `FogMask.kt` (`drawFogMask`), `MarkerIconCache.kt`, `EntityImageLoader.kt`, and `StrokeSmoother.kt` (`buildStrokeOutline`) already use Skia/JVM APIs, so `MapSnapshotExporter` composites on a `Surface.makeRasterN32Premul` entirely on `Dispatchers.IO` with zero new dependencies and exact visual fidelity.
- **Reuse `focusOnMarker` camera math for jumping to `MAP_NOTE`**: Extract a shared `focusOnPoint(x: Float, y: Float)` helper inside `MapViewer.kt` so focusing a marker or a searched map text note uses the exact same sidebar-aware pan/zoom animation.
- **Per-map `MapScale` stored in aspect-independent width-normalized units**: Measuring distance via `hypot((x2 - x1), (y2 - y1) / mapAspect)` (fraction of map width) guarantees identical measurements horizontally, vertically, and diagonally on non-square maps and across window resizes.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/MapData.kt`: `MapData`, `MapFog`, `MapMarker`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/MapNotes.kt`: `MapNotes`, `MapNoteElement`, `StrokeNote`, `ArrowNote`, `ShapeNote`, `TextNote`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`: `focusOnMarker`, toolbar, `isPlayerPreview`, layer stack, `handleMapKey`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapMarkersCanvas.kt`: golden ripple shockwave (lines ~674–690)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/FogMask.kt`: `drawFogMask`, `playerVisibleMarkers`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/StrokeSmoother.kt`: `buildStrokeOutline`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapNotesGeometry.kt`: `parseNoteTextSegments`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/UniversalSearchService.kt`: `SearchItemType`, `SearchResultItem`, `CachedFile`, `collectFiles`, `parseQuery`, `search`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/FileSearchOverlay.kt`: `handlePrimaryAction`, `SearchResultRow`, `SearchItemLeadingIcon`, `SearchPreviewPane`, action footer
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/viewmodel/ProjectEditorViewModel.kt`: `openMapAtMarker`, `targetMapMarkerId`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ContentArea.kt`: `MapViewer` call site
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/AtomicFileWriter.kt`: `File.writeBytesAtomically`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`: `MapStrings`, `SearchStrings`

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Add Ping / Beacon overlay (Alt-click & Ping mode)
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapPingOverlay.kt`:
    ```kotlin
    data class MapPing(
        val id: String,
        val x: Float, // normalized map coord
        val y: Float,
        val createdAtMs: Long
    )

    internal data class PingRingVisual(
        val primaryFraction: Float,
        val primaryAlpha: Float,
        val secondaryFraction: Float,
        val secondaryAlpha: Float,
        val isAlive: Boolean
    )

    internal fun pingRingVisual(elapsedMs: Long, durationMs: Long = 1400L): PingRingVisual
    ```
    - Composable `MapPingOverlay(pings: List<MapPing>, mapWidthPx: Float, mapHeightPx: Float, canvasOffsetX: Float, canvasOffsetY: Float, scaleProvider: () -> Float, isEcoMode: Boolean, onExpire: (Set<String>) -> Unit)`:
      - When `pings.isNotEmpty()`, drives `withFrameNanos` (or a single `delay(900)` in `isEcoMode`) until all pings expire, calling `onExpire` for finished IDs so idle maps consume zero CPU.
      - Draws 2 staggered expanding golden concentric rings (`GrimoireColors.GoldBright`, `GrimoireColors.GoldPrimary`, `GrimoireColors.GoldContainer`) plus a soft center glint scaled with `1f / scale` so pings look crisp at any zoom level.
  - Test: new `MapPingTest`:
    - `pingRingVisual` at `0ms`, `350ms`, `700ms`, `1400ms`, `2000ms`: verifies `isAlive`, monotonically increasing radius fraction, fade-out to `0f`, and staggered secondary ring start.
  - Check: `./check.sh MapPingTest`
  - Commit: "Add animated golden map ping beacon overlay"

- [x] 2. Add MapScale persistence model and MapRulerOverlay (measurement & calibration)
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/MapData.kt`:
    - Add:
      ```kotlin
      @Serializable
      data class MapScale(
          val normalizedLength: Float, // distance as fraction of map width
          val realDistance: Float,
          val unit: String = "ft" // "ft", "m", "km", "mi", "sq"
      )
      ```
    - Add `val scale: MapScale? = null` at the end of `MapData`.
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapRulerOverlay.kt`:
    - Pure helpers:
      ```kotlin
      internal fun normalizedWidthDistance(x1: Float, y1: Float, x2: Float, y2: Float, mapAspect: Float): Float
      internal fun computeCalibrationScale(x1: Float, y1: Float, x2: Float, y2: Float, mapAspect: Float, realDistance: Float, unit: String): MapScale?
      internal fun formatMeasuredDistance(normWidthDist: Float, scale: MapScale?, squareLabel: String, percentLabel: (Int) -> String): String
      ```
      (`normalizedWidthDistance = hypot(x2 - x1, (y2 - y1) / mapAspect)`; if `unit == "ft"`, also append `(${(dist / 5f).roundToInt()} $squareLabel)` for D&D 5-ft squares!).
    - Composable `MapRulerOverlay(...)`:
      - Handles primary-button drag (middle/right-drag still pans via `onPanBy`), draws dashed golden measurement line + start/end cross ticks + high-contrast midpoint badge (scaled inversely by `scaleProvider()` so text stays crisp and readable at any zoom).
      - When `isCalibrating == true`, releasing a drag `> 4.dp` calls `onCalibrationDragged(normWidthDist)` instead of clearing immediately so `MapViewer` opens `MapScaleCalibrationDialog` (distance `OutlinedTextField` + unit chips `ft` / `m` / `km` / `mi` / `sq` + explicit active/disabled button colors).
  - Test: new `MapRulerTest`:
    - Legacy `.map` JSON `{"imagePath":"a.png"}` loads with `scale == null` and re-encodes identically.
    - Round-trip `MapData` with `MapScale`.
    - `normalizedWidthDistance` on a `2:1` map (`mapAspect = 2f`): horizontal delta `0.5f` and vertical delta `1.0f` yield the exact same width-normalized distance (`0.5f`).
    - `computeCalibrationScale` rejects zero-length drag or `<= 0f` distance; `formatMeasuredDistance` formats `ft` with 5-ft square count, `m`, `km`, and uncalibrated `%`.
  - Check: `./check.sh MapRulerTest MapFogTest`
  - Commit: "Add MapScale persistence and MapRulerOverlay with calibration"

- [x] 3. Wire Ping and Ruler into MapViewer toolbar + i18n
  - Texts: add to `MapStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `pingTool`: "Ping" / "Ping"
    - `pingHint`: "Click (or Alt+Click anytime) to ping" / "Klicken (oder jederzeit Alt+Klick) zum Pingen"
    - `rulerTool`: "Ruler" / "Lineal"
    - `calibrateScale`: "Calibrate scale" / "Maßstab kalibrieren"
    - `calibratingPrompt`: "Drag a known distance on the map" / "Ziehe eine bekannte Strecke auf der Karte"
    - `clearScale`: "Clear scale" / "Maßstab löschen"
    - `scaleDialogTitle`: "Set Map Scale" / "Kartenmaßstab festlegen"
    - `scaleDistanceLabel`: "Distance" / "Entfernung"
    - `scaleUnitLabel`: "Unit" / "Einheit"
    - `scaleSquaresShort`: "sq" / "Felder"
    - `scaleUncalibratedPercent(pct: Int)`: "$pct% of map width" / "$pct % der Kartenbreite"
    - `scaleSaved`: "Map scale saved." / "Kartenmaßstab gespeichert."
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`:
    - Add `var activePings by remember { mutableStateOf<List<MapPing>>(emptyList()) }`, `var isPingMode by remember { mutableStateOf(false) }`, `var isRulerMode by remember { mutableStateOf(false) }`, `var isCalibratingScale by remember { mutableStateOf(false) }`, `var pendingCalibrationNormDist by remember { mutableStateOf<Float?>(null) }`.
    - Keep `isPingMode`, `isRulerMode`, `fogTool`, `activeNoteTool`, and `addPinMode` mutually exclusive (activating one clears the others).
    - Intercept `Alt + Primary Press` at the map pointer layer (in both DM view and Player Preview) to append a `MapPing` without switching tools or modifying `.map`.
    - Render `MapPingOverlay` above markers/notes and `MapRulerOverlay` when `isRulerMode`.
    - Add **Ruler** toggle (+ Calibrate / Clear scale row when active) to DM toolbar, and **Ping** + **Ruler** toggles to Player Preview toolbar (no calibration controls in Player Preview).
    - Update `Escape` in `handleMapKey` to cancel `isCalibratingScale` / `isRulerMode` / `isPingMode` cleanly.
  - Test: new `MapSessionToolsUiTest` (using `UiDriver`):
    - Open `MapViewer`, toggle Ruler, verify DM calibration button is shown; enter Player Preview (`Ctrl+P`), verify Ping and Ruler buttons appear while "Calibrate scale" is NOT shown; verify `Alt+Click` does not mutate `.map` content.
  - Check: `./check.sh MapSessionToolsUiTest MapFogTest MapFightTest`
  - Commit: "Integrate map ping beacon and distance ruler into MapViewer"

- [x] 4. Index Map Text Notes in Universal Search (Ctrl+F) with jump-to-note
  - Texts: add to `SearchStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `mapNote`: "🗒️ Map Note" / "🗒️ Kartennotiz"
    - `mapNoteBadge`: "Note" / "Notiz"
    - `zoomToNote`: "Jump to map note" / "Zur Kartennotiz springen"
    - `enterOpensMapNote`: "Press Enter to open map and jump to this note." / "Enter öffnet die Karte und springt zu dieser Notiz."
    - Update `hint` in both languages to mention `'note:'` / `'notiz:'` if concise.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/UniversalSearchService.kt`:
    - Add `MAP_NOTE` to `SearchItemType`.
    - Add optional fields to `SearchResultItem`: `val noteId: String? = null`, `val mapX: Float? = null`, `val mapY: Float? = null`.
    - Add `data class CachedMapNote(val id: String, val x: Float, val y: Float, val text: String)` and `val mapNotes: List<CachedMapNote> = emptyList()` to `CachedFile`.
    - In `collectFiles`: when parsing `.map`, also collect `mapData.notes?.elements?.filterIsInstance<TextNote>()` into `mapNotes`.
    - Add pure helper `internal fun resolveMapNoteDisplayText(rawText: String, entityNamesById: Map<String, String>, fightNamesById: Map<String, String>): String` replacing `@[id]` tokens with entity/fight display names.
    - In `parseQuery`: add `"note", "notiz"` -> `ParsedPrefix(cleanQuery = queryAfter, typeFilter = SearchItemType.MAP_NOTE)`.
    - In `search`: match `CachedMapNote` resolved text when `parsed.typeFilter == null || parsed.typeFilter == SearchItemType.MAP_NOTE || parsed.extensionFilter?.contains("map") == true`, emitting `SearchItemType.MAP_NOTE` items (title = single-line summary `<= 72 chars`, `previewSnippet = resolvedText`, `noteId`, `mapX`, `mapY`).
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/viewmodel/ProjectEditorViewModel.kt`:
    - Add `data class MapNoteFocusTarget(val noteId: String, val x: Float, val y: Float)`.
    - Add `_targetMapNote` / `val targetMapNote: StateFlow<MapNoteFocusTarget?>`, `fun openMapAtNote(mapFilePath: String, noteId: String, x: Float, y: Float)` (copy pattern of `openMapAtMarker`), and `fun clearTargetMapNote()`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/FileSearchOverlay.kt`, `ui/ProjectEditorScreen.kt`, `ui/ContentArea.kt`, `ui/MapViewer.kt`:
    - Handle `SearchItemType.MAP_NOTE` in `FileSearchOverlay` (`handlePrimaryAction` calls new optional callback `onOpenMapNote: (String, String, Float, Float) -> Unit = { _, _, _, _ -> }`, `SearchResultRow` badge, `SearchItemLeadingIcon` `"🗒️"`, `SearchPreviewPane`, and action footer `strings.finder.zoomToNote`).
    - Plumb `targetMapNote` / `onMapNoteFocused` from `ProjectEditorViewModel` -> `ProjectEditorScreen` -> `ContentArea` -> `MapViewer`.
    - In `MapViewer.kt`: extract `fun focusOnPoint(x: Float, y: Float)` shared by `focusOnMarker` and a `LaunchedEffect(initialFocusNote, viewportSize)` that ensures `areDmNotesVisible = true`, selects/highlights `noteId` briefly for `3s`, calls `focusOnPoint(target.x, target.y)`, and invokes `onMapNoteFocused`.
  - Test: extend `UniversalSearchServiceTest`:
    - Create a `.map` containing a `TextNote` referencing an entity `@[ent-1]` + plain clue text; verify searching either the clue text or the entity name returns `SearchItemType.MAP_NOTE` with resolved snippet, `noteId`, `mapX`, `mapY`, and `note:` prefix filters to `MAP_NOTE` only.
  - Check: `./check.sh UniversalSearchServiceTest`
  - Commit: "Index map text notes in Universal Search with jump-to-note"

- [x] 5. Add off-main-thread Map Snapshot PNG export (Player View & DM View)
  - Texts: add to `MapStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `exportPng`: "Export PNG" / "PNG exportieren"
    - `exportPlayerView`: "Export Player View (PNG)..." / "Spieleransicht als PNG..."
    - `exportDmView`: "Export DM View (PNG)..." / "DM-Ansicht als PNG..."
    - `exportDialogTitle`: "Save Map Snapshot" / "Karten-Schnappschuss speichern"
    - `exportSuccess(fileName: String)`: "Map exported to '$fileName'." / "Karte als '$fileName' exportiert."
    - `exportFailed`: "Map could not be exported" / "Karte konnte nicht exportiert werden"
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapSnapshotExporter.kt`:
    ```kotlin
    object MapSnapshotExporter {
        const val MAX_EXPORT_DIMENSION = 4096

        suspend fun exportToPng(
            imageFile: File,
            mapData: MapData,
            fogMask: FogMask?,
            projectEntities: List<Entity>,
            globalEntities: List<Entity>,
            projectPath: String,
            finishedFights: Set<String>,
            isPlayerView: Boolean,
            playerTempNotes: List<MapNoteElement> = emptyList(),
            outputFile: File
        )
    }
    ```
    - Runs entirely in `withContext(Dispatchers.IO)` (rethrows `CancellationException`).
    - Decodes `imageFile` via Skia `Image.makeFromEncoded(imageFile.readBytes())` (scaled down proportionally if longest side `> MAX_EXPORT_DIMENSION`).
    - If `!isPlayerView && mapData.notes?.extendedCanvas == true && hasExtendedCoordinates(mapData.notes.elements)`, expands the output surface margins (capped at `MAX_EXPORT_DIMENSION`, filling margin with `GrimoireColors.Background`) so off-map DM notes are included cleanly.
    - Composites in order on `Surface.makeRasterN32Premul`:
      1. Base map image.
      2. Fog of War (`drawFogMask` with `alpha = 1f` for Player View or `0.5f` for DM View, plus `FogBaseColor` `SrcAtop`, whenever `mapData.fog?.isEnabled == true`).
      3. Markers: strictly `playerVisibleMarkers(mapData.markers, mapData.fog?.isEnabled == true, fogMask, finishedFights)` for Player View; all `mapData.markers` for DM View (drawing colored dot, `MarkerIconCache` icon, or circular `EntityImageLoader` token using the same centered aspect-safe math).
      4. Notes: **Player View draws ONLY `playerTempNotes` (never `mapData.notes`)**; DM View draws `mapData.notes?.elements.orEmpty()` (strokes via `buildStrokeOutline`, arrows, shapes, and text notes with `@[entityId]` resolved to entity names).
    - Encodes via `surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes` and writes via `outputFile.writeBytesAtomically(bytes)`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`:
    - Add native Save dialog helper `pickSnapshotSaveFile(defaultName: String): File?` (`java.awt.FileDialog(SAVE)`, appending `.png` if missing).
    - In Player Preview toolbar: add **"PNG exportieren" / "Export PNG"** button exporting `isPlayerView = true` with `playerNotesController.elements`.
    - In DM toolbar: add **"PNG exportieren" / "Export PNG"** button opening a 2-option `DropdownMenu` (`exportPlayerView` / `exportDmView`).
    - Launch export in `coroutineScope.launch` wrapped in `NotificationCenter.reportingFailure(strings.map.exportFailed)`, showing `NotificationCenter.success(strings.map.exportSuccess(file.name))` on completion.
  - Test: new `MapSnapshotExporterTest`:
    - Build a test `400x200` bright-red PNG map with half-covered `FogMask`, one hidden marker, one visible marker, one bright-green DM `StrokeNote`, and one bright-blue temporary player `StrokeNote`.
    - Export `isPlayerView = true`: verify valid PNG, covered half is dark fog (not bright red), DM green stroke pixels are **absent**, player blue stroke pixels are **present**.
    - Export `isPlayerView = false`: verify valid PNG, covered half is translucent fog (reddish tint > player fog), DM green stroke pixels are **present**, player blue stroke pixels are **absent**.
  - Check: `./check.sh MapSnapshotExporterTest`, then `./check.sh`
  - Commit: "Add off-main-thread PNG snapshot export for Player and DM map views"

## Risks

- Very large map source images (e.g., 10,000×10,000 px) could use significant RAM during PNG export if decoded naively; `MAX_EXPORT_DIMENSION = 4096` bounds the output surface size, and Skia surfaces/images must be closed with `.use { ... }`.
- Player View PNG export must **never** leak DM notes, hidden markers, fogged markers, or planned fights—verify strictly in `MapSnapshotExporterTest`.
- `Alt + Left-Click` quick ping must not interfere with normal clicks or keyboard shortcuts (`Alt+Tab`, `Alt+E`, etc.).

## Done when

- [x] `./check.sh` passes
- [x] `Alt+Click` and the Player Preview Ping button emit smooth golden beacon rings without editing `.map` files
- [x] Distance Ruler measures cleanly in DM view and Player Preview, and per-map scale calibration persists backward-compatibly in `.map`
- [x] Universal Search (`Ctrl+F`) finds map text notes (including by linked entity name) and jumps directly to them on the map
- [x] PNG snapshot export works for both Player View (fogged, no DM secrets) and DM View off the main thread
- [ ] Click through by the user: calibrate a map's scale in `ft`, measure in DM & Player Preview; `Alt+Click` to ping in Player Preview; search a map text note via `Ctrl+F` (`note:`) and jump to it; export both Player View and DM View PNGs and inspect the exported images.
