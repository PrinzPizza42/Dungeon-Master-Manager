# Map Notes Overlay (DM Notes, Smooth Velocity Drawing, Shapes, Entity Links & Temporary Player Notes)

Status: in progress (awaiting user click-through)
Branch: `map-notes-overlay`, created from `map-and-ui-polish` (after it is merged to `master`, or directly from `master`)
Other app: not affected

## Goal

Add a full vector annotation overlay to maps: DMs can draw velocity-sensitive pen strokes, semi-transparent highlighter strokes, solid/dashed arrows, tactical AoE shapes (circle/rectangle), and S/M/L text blocks with clickable `@[entityId]` entity/fight links; select, drag-to-move, recolor, edit, or delete elements via right-click or drag-eraser; undo/redo; clear all with confirmation; use quick tool hotkeys; and optionally draw onto an extended canvas outside the map edges. DM notes stay completely hidden in Player Preview, where the DM can instead sketch session-only temporary explanation notes and optionally promote them into the map's DM notes.

## Behavior

- **DM Notes Overlay (persistent per `.map`)**:
  - Toolbar button **"Notizen"** / **"Notes"** in `MapViewer` opens `MapNotesToolBar`. Activating any note tool deactivates `fogTool`, `addPinMode`, and `fightToPlace` (and vice versa).
  - Visibility eye toggle (**"Notizen einblenden"** / **"Notizen ausblenden"**) hides/shows DM notes without deleting them.
  - **Tools**:
    - **Auswählen / Select (`V`)**: left-click an element to select it (gold dashed outline); **drag** a selected/hit element to move it smoothly (one drag = one undo step); double-click a text note to edit it; stationary right-click (movement `<= touchSlop` on release) selects the hit element and opens a context menu: **Farbe ändern / Change color** (inline color swatch row), **Gestrichelt / Dashed** (for arrows & shapes), **Bearbeiten / Edit** (for text notes), **Löschen / Delete**. Pressing `Delete`/`Backspace` deletes the selected element.
    - **Stift / Pen (`P` or `B`)**: color palette (Crimson, Gold, Emerald, Cobalt, Violet, Ink Black, Parchment White) + 4 thickness presets (Thin / Medium / Thick / Bold). Draws smooth, velocity-sensitive variable-width strokes even with a mouse: starts thin, thickens on slow movement, narrows on fast sweeps, and tapers cleanly at the end.
    - **Textmarker / Highlighter (`H`)**: wide semi-transparent (`0.38f` alpha) smooth marker stroke for shading territories, routes, or regions without obscuring map details.
    - **Pfeil / Arrow (`L`)**: click-and-drag from start to end with live preview; supports solid and **dashed** toggle (for secret paths / travel routes) with arrowhead scaled to thickness.
    - **Form / Shape (`O`)**: click-and-drag **Circle / AoE** or **Rectangle** (with subtle translucent `0.16f` fill + solid/dashed outline) for spell areas, zones, or room callouts.
    - **Text / Text (`T`)**: left-click places a text block and opens `MapNoteTextEditor` popover with **S / M / L** font size presets (`12` / `16` / `22` sp) and `@` entity/fight autocomplete (same `@[entityId]` syntax as `MarkdownEditor`). When not editing, entity/fight links render in entity color (or gold) and clicking one opens `onOpenEntityPopout` or `onOpenFight` even when the Notes toolbar is closed.
    - **Radiergummi / Eraser (`E`)**: click or drag across any strokes, arrows, shapes, or text notes (translucent circular eraser cursor) to delete every touched element as one undo step.
  - **Quick single-key tool hotkeys**: while Notes mode is open, the map canvas has direct focus (`isMapDirectlyFocused`), no `Ctrl`/`Alt`/`Meta` modifier is held, and no text popover is open, `V`, `P`/`B`, `H`, `L`, `O`, `T`, `E` switch tools (intentionally avoiding `W`/`A`/`S`/`D` used for map panning).
  - **Undo / Redo**: toolbar buttons + `Ctrl+Z` / `Ctrl+Y` while Notes toolbar is open (up to 50 steps). When Fog is active (`fogTool != null`) or Notes toolbar is closed, `Ctrl+Z` / `Ctrl+Y` continue controlling Fog.
  - **Clear all**: **"Alles löschen"** / **"Clear all"** opens an `AlertDialog` confirmation before clearing (undoable while map stays open).
  - **Extended canvas beyond map edges**: toggle **"Erweiterte Leinwand"** / **"Extended canvas"** (off by default per map) expands the drawable canvas by `50%` of map dimensions on each side (`-0.50..1.50` in normalized map coords, even in Battery Saver mode) with a subtle dashed outer frame while editing. Turning it off restricts new drawing to `0.0..1.0` without deleting existing off-map notes.
  - **Persistence**: saved in `.map` JSON under `MapData.notes: MapNotes? = null`. Old `.map` files without `"notes"` load as `null` and serialize unchanged. When notes are empty and `extendedCanvas == false`, `notes` is stored as `null`.
- **Player Preview Temporary Notes (session-only)**:
  - DM `mapData.notes` are **never** rendered or interactive when `isPlayerPreview == true`.
  - Next to **"Vorschau beenden (Esc)"** / **"Exit preview (Esc)"**, a compact **"Notizen"** / **"Notes"** toggle opens a lightweight Player Notes strip: Select (with drag-move), Pen, Highlighter, Arrow, Shape, Text (plain text only + S/M/L size — `@` autocomplete and entity popouts disabled so DM secrets cannot leak), Eraser, Undo, Redo, Clear, and **"Zu DM-Notizen hinzufügen"** / **"Add to DM notes"**.
  - Stored solely in memory (`PlayerTempMapNotesStore`, keyed by `mapFilePath`), never written to disk, cleared automatically on app exit.
  - **"Zu DM-Notizen hinzufügen"** appends only not-yet-promoted temporary elements (with fresh UUIDs) into `mapData.notes`, enables `extendedCanvas` if any promoted element lies outside `0..1`, saves the map, and shows `NotificationCenter.success`. Clicking again without new temp notes shows an info toast instead of duplicating elements.

## Not included

- No tablet/stylus pressure API (pure velocity math works on any mouse/trackpad with zero external dependencies).
- No raster/bitmap paint layer (all elements remain vector objects).
- No Player Preview Ping, Distance Ruler, Universal Search indexing of map notes, or PNG export (tracked in `plans/map-session-tools.md`).
- No changes to `Exchange.kt` or `DnD-Fight-Manager-KMP`.

## Decisions

- **Normalized map-relative coordinates + aspect-correct thickness**: All coordinates are stored relative to the map image (`0.0..1.0` inside; `< 0f` or `> 1f` on extended canvas). Stroke widths are fractions of `baseMapWidth` (same convention as `FogStroke.radius` in `FogMask.kt`), and `StrokeSmoother` measures speed and normals in isotropic `(x * mapAspect, y)` space so horizontal and vertical strokes look identical on non-square maps.
- **Pure-Kotlin `perfect-freehand`-style `StrokeSmoother`**: EMA streamline + EMA velocity-to-width mapping + start/end taper + closed polygon ribbon with rounded caps rendered via `Canvas.drawPath(..., style = Fill)`. Zero external dependencies (NixOS offline build).
- **Cached `Path`s**: Committed strokes cache their `Path` in `remember(elements, mapWidthPx, mapHeightPx)` so panning/zooming never re-tessellates polygons inside `Canvas` draw scope.
- **Right-drag pan vs. right-click menu**: Middle-drag and right-drag (`> touchSlop`) pan the map while a note tool is active; stationary right-click opens the element context menu on `Release` (`<= touchSlop`).
- **Pass `mapFilePath` into `MapViewer`**: Add optional `mapFilePath: String = ""` to `MapViewer` (passed from `ContentArea.kt`) so `PlayerTempMapNotesStore` keys per `.map` file while existing tests keep compiling unchanged.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/MapData.kt`: `MapData`, `MapMarker`, `MapFog`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ContentArea.kt`: `MapViewer` call site and `fightLinks`/`toLinkEntity` pattern (lines ~106–162)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`: `handleMapKey`, War Table `Box` and layer stack, middle/right-drag pan, toolbar, `isPlayerPreview`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapFogLayer.kt`: `MapFogPaintOverlay`, `MapFogToolRow`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/FogMask.kt`: `FogHistory`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapMarkersCanvas.kt`: right-click `DropdownMenu` positioning (lines ~694–761)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MarkdownEditor.kt`: `ENTITY_MENTION_REGEX`, `findEntityQuery`, `replaceEntityQueryWithLink` (lines ~1654, ~1824–1869)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/theme/GrimoireColors.kt`: `GrimoireColors`, `parseEntityColor`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`: `MapStrings`

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Add MapNotes data model (strokes, highlighter, arrows, shapes, S/M/L text) and backward-compatible serialization
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/MapNotes.kt`:
    ```kotlin
    @Serializable
    data class StrokePoint(val x: Float, val y: Float, val widthFactor: Float = 1f)

    @Serializable
    enum class MapNoteShapeKind { CIRCLE, RECTANGLE }

    @Serializable
    sealed class MapNoteElement {
        abstract val id: String
        abstract val colorULong: String
    }

    @Serializable
    @SerialName("stroke")
    data class StrokeNote(
        override val id: String,
        override val colorULong: String,
        val baseWidthNorm: Float,
        val points: List<StrokePoint>,
        val isHighlighter: Boolean = false
    ) : MapNoteElement()

    @Serializable
    @SerialName("arrow")
    data class ArrowNote(
        override val id: String,
        override val colorULong: String,
        val strokeWidthNorm: Float,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val isDashed: Boolean = false
    ) : MapNoteElement()

    @Serializable
    @SerialName("shape")
    data class ShapeNote(
        override val id: String,
        override val colorULong: String,
        val kind: MapNoteShapeKind,
        val strokeWidthNorm: Float,
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val isFilled: Boolean = true,
        val isDashed: Boolean = false
    ) : MapNoteElement()

    @Serializable
    @SerialName("text")
    data class TextNote(
        override val id: String,
        override val colorULong: String,
        val x: Float,
        val y: Float,
        val text: String,
        val fontSizeSp: Float = 16f
    ) : MapNoteElement()

    @Serializable
    data class MapNotes(
        val elements: List<MapNoteElement> = emptyList(),
        val extendedCanvas: Boolean = false
    )
    ```
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/MapData.kt`: add `val notes: MapNotes? = null` as the last parameter of `MapData`.
  - Test: new `MapNotesSerializationTest`:
    - Round-trip JSON encode/decode of `MapData` containing `StrokeNote` (normal + highlighter + extended coords `-0.35f`, `1.25f`), `ArrowNote` (dashed), `ShapeNote` (`CIRCLE` & `RECTANGLE`), and `TextNote` (with `@[entity-1]` and custom `fontSizeSp`).
    - Legacy JSON `{"imagePath":"a.png"}` loads with `notes == null` and re-encodes identically to `{"imagePath":"a.png"}`.
  - Check: `./check.sh MapNotesSerializationTest MapFogTest`
  - Commit: "Add MapNotes data model with backward-compatible serialization"

- [x] 2. Implement aspect-correct velocity-sensitive StrokeSmoother and MapNotesGeometry
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/StrokeSmoother.kt`:
    - `data class RawStrokeSample(val x: Float, val y: Float, val timeMs: Long)`
    - `fun smoothAndWeightStroke(samples: List<RawStrokeSample>, mapAspect: Float = 1f, streamline: Float = 0.5f, minFactor: Float = 0.35f, maxFactor: Float = 1.2f, taperStartFrac: Float = 0.14f, taperEndFrac: Float = 0.08f, isHighlighter: Boolean = false): List<StrokePoint>`:
      - Applies EMA streamline smoothing, measures isotropic distance/velocity via `dx = (x1 - x0) * mapAspect`, `dy = y1 - y0`, applies EMA velocity smoothing -> fast = thinner / slow = thicker (when `isHighlighter == true`, uses tighter factor range `0.90f..1.05f` and shorter taper `0.04f` so it feels like a chisel marker), tapers start/end, and gently decimates collinear interior points.
    - `fun buildStrokeOutline(points: List<StrokePoint>, baseRadiusPx: Float, mapWidthPx: Float, mapHeightPx: Float): List<Offset>`: closed polygon outline with rounded caps (circle polygon for single-point tap).
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapNotesGeometry.kt`:
    - `sealed interface NoteTextSegment { data class Plain(val text: String) : NoteTextSegment; data class EntityRef(val entityId: String) : NoteTextSegment }`
    - `fun parseNoteTextSegments(text: String): List<NoteTextSegment>` reusing `ENTITY_MENTION_REGEX` from `ui/MarkdownEditor.kt`.
    - `fun translateNoteElement(element: MapNoteElement, dxNorm: Float, dyNorm: Float): MapNoteElement` (moves all points/endpoints/corners/origin cleanly for drag-to-move).
    - `fun hitTestNoteElement(elements: List<MapNoteElement>, mapX: Float, mapY: Float, mapAspect: Float, hitRadiusNorm: Float, textBoundsProvider: (TextNote) -> Rect?): MapNoteElement?` (topmost first: stroke/arrow point-to-segment, `CIRCLE` radial distance from center/edge, `RECTANGLE` bounds/perimeter, `TextNote` rect).
    - `fun elementsTouchedBySegment(elements: List<MapNoteElement>, x0: Float, y0: Float, x1: Float, y1: Float, mapAspect: Float, eraserRadiusNorm: Float, textBoundsProvider: (TextNote) -> Rect?): Set<String>`.
    - `fun hasExtendedCoordinates(elements: List<MapNoteElement>): Boolean`.
  - Test: new `MapNotesGeometryTest`:
    - Fast vs. slow samples produce smaller vs. larger `widthFactor`; start tapers thin; `2:1` map (`mapAspect = 2f`) gives equal `widthFactor` for equal screen-speed horizontal vs. vertical sweeps; single-point click produces valid outline (`>= 8` vertices).
    - `translateNoteElement` shifts all 4 element types accurately.
    - `hitTestNoteElement` hits stroke, arrow, circle, rectangle, and text with topmost precedence.
    - `elementsTouchedBySegment` detects multiple crossed elements.
    - `parseNoteTextSegments("Meet @[npc-1] at \\@[literal] and @[loc-2]")` parses two `EntityRef`s and preserves escaped literal.
  - Check: `./check.sh MapNotesGeometryTest`
  - Commit: "Add velocity-sensitive stroke smoother and map notes geometry helpers"

- [x] 3. Add MapNotesController (undo/redo/selection/move) and PlayerTempMapNotesStore
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapNotesState.kt`:
    - `enum class MapNoteTool { SELECT, PEN, HIGHLIGHTER, ARROW, SHAPE, TEXT, ERASER }`
    - `enum class MapNoteThickness(val widthNorm: Float)` (`THIN = 0.0022f`, `MEDIUM = 0.0042f`, `THICK = 0.0075f`, `BOLD = 0.012f`)
    - `enum class MapNoteTextSize(val sizeSp: Float)` (`SMALL = 12f`, `MEDIUM = 16f`, `LARGE = 22f`)
    - `val MAP_NOTE_PALETTE: List<Color>`: Crimson (`0xFFD94A4A`), Gold (`0xFFD4AF37`), Emerald (`0xFF4E9E68`), Cobalt (`0xFF4A8FE7`), Violet (`0xFFA66CE8`), Ink Black (`0xFF1A1817`), Parchment White (`0xFFF3E5C8`).
    - `class MapNotesHistory(private val limit: Int = 50)` (copy pattern of `FogHistory` in `ui/map/FogMask.kt`).
    - `class MapNotesController(initial: List<MapNoteElement>, private val onElementsChanged: (List<MapNoteElement>) -> Unit, maxHistory: Int = 50)`:
      - Observable `elements`, `selectedElementId`, `canUndo`, `canRedo`.
      - `addElement`, `updateElement`, `moveElement(id, dxNorm, dyNorm)`, `toggleDashed(id)`, `recolorElement(id, colorULong)`, `deleteElement(id)`, `deleteElements(ids)` (1 undo step), `clearAll()`, `undo()`, `redo()`, `syncExternal(elements)`.
    - `object PlayerTempMapNotesStore`:
      - In-memory map keyed by `mapKey: String` (never persisted to disk).
      - `get`, `set`, `clear`, `clearAll`, plus `unpromotedElements(mapKey)` and `markPromoted(mapKey, ids)` to prevent duplicate promotion.
  - Test: new `MapNotesStateTest`:
    - Add, update, move, toggleDashed, recolor, batch-erase (1 undo step), and clearAll undo/redo in exact order; history caps at 50; new edit clears redo stack.
    - `PlayerTempMapNotesStore` isolates map keys and prevents duplicate promotion.
  - Check: `./check.sh MapNotesStateTest`
  - Commit: "Add MapNotesController with undo/redo/move and session-only player notes store"

- [x] 4. Build MapNotesCanvas (cached paths, pen/highlighter, arrows, shapes, text links, drag-move, right-click & eraser)
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapNotesCanvas.kt`:
    - Sized to the full War Table / canvas box; receives `elements`, `activeTool`, `activeColor`, `activeThickness`, `activeShapeKind`, `isDashed`, `selectedElementId`, `extendedCanvas`, `isPlayerPreview`, `mapWidthPx`, `mapHeightPx`, `canvasOffsetX`, `canvasOffsetY`, `scaleProvider`, `entitiesById`, `fightIdByEntityId`, and callbacks (`onSelectElement`, `onAddElement`, `onMoveElement`, `onEditTextNote`, `onDeleteElements`, `onRecolorElement`, `onToggleDashed`, `onRequestNewTextAt`, `onOpenEntityPopout`, `onOpenFight`, `onPanBy`).
    - **Rendering**:
      - Cache `Path` per committed `StrokeNote` in `remember(elements, mapWidthPx, mapHeightPx)`.
      - Draw `StrokeNote` (`alpha = if (note.isHighlighter) 0.38f else 1f`, wider highlighter radius `2.6f * baseRadiusPx`), `ArrowNote` (solid or dashed shaft + filled arrowhead), `ShapeNote` (`CIRCLE` drawn as oval/circle with `0.16f` fill + solid/dashed stroke; `RECTANGLE` with `0.16f` fill + solid/dashed stroke), and live drag previews (including live `dragMoveOffset` for a selected element being dragged).
      - Draw `TextNote` boxes anchored at `(canvasOffsetX + note.x * mapWidthPx, canvasOffsetY + note.y * mapHeightPx)` with `note.fontSizeSp`: translucent dark backing, `parseNoteTextSegments` rendering entity/fight links in `parseEntityColor(entity.color)` (clickable when `!isPlayerPreview && activeTool == null`; plain non-clickable text in Player Preview; gray fallback if entity deleted). Track measured bounds per note ID for hit-testing & selection box.
      - Draw dashed gold selection frame around `selectedElementId` and subtle dashed extended-canvas boundary when `extendedCanvas && activeTool != null`.
    - **Pointer input** (copy pattern of `ui/map/MapFogLayer.kt:MapFogPaintOverlay`):
      - When `activeTool == null`: canvas does NOT consume pointer events (pan/zoom and `MapMarkersCanvas` work untouched; only `TextNote` entity link spans handle clicks in DM mode).
      - Middle-drag or right-drag (`> touchSlop`) pans via `onPanBy(...)`.
      - Stationary right-click (on `Release` with drag `<= touchSlop`): hit-tests element -> selects it and opens `DropdownMenu` (copy pattern of `ui/map/MapMarkersCanvas.kt:694`) with color swatches, "Dashed" toggle (for `ArrowNote`/`ShapeNote`), "Edit" (for `TextNote`), and "Delete".
      - `SELECT`: left-click selects/deselects; dragging a selected/hit element previews translation live and commits `onMoveElement(id, dxNorm, dyNorm)` on release; double-click on `TextNote` calls `onEditTextNote`.
      - `PEN` / `HIGHLIGHTER`: records `RawStrokeSample` with `System.currentTimeMillis()`, clamps to `0..1` if `!extendedCanvas`, commits smoothed `StrokeNote`.
      - `ARROW` / `SHAPE`: live drag preview (ignoring tiny `< 4.dp` clicks), commits `ArrowNote` / `ShapeNote`.
      - `TEXT`: left-click calls `onRequestNewTextAt(mapX, mapY)`.
      - `ERASER`: translucent eraser ring cursor, dims touched elements live during drag, commits single `onDeleteElements(touchedIds)` on release.
  - Check: `./check.sh`
  - Commit: "Add MapNotesCanvas with smooth strokes, shapes, drag-move, entity links and eraser"

- [x] 5. Build MapNoteTextEditor popover with S/M/L font sizes and @ entity/fight autocomplete
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapNoteTextEditor.kt`:
    - Compact floating `Surface` editor (`initialText`, `initialFontSizeSp`, `color`, `allowEntityLinks: Boolean`, `linkableEntities: List<Entity>`, `onSave(text: String, fontSizeSp: Float)`, `onDismiss()`).
    - Header includes compact **S / M / L** `MapNoteTextSize` chips (`12f` / `16f` / `22f` sp).
    - Reuses `findEntityQuery`, `replaceEntityQueryWithLink` (`ui/MarkdownEditor.kt`) and `parseEntityColor` (`ui/theme/GrimoireColors.kt`).
    - When `allowEntityLinks == true` (DM mode) and `findEntityQuery(...) != null`: displays filtered entity & fight suggestions (max 6 visible) with color dot, name, and localized type badge; clicking inserts `@[entity.id]`.
    - When `allowEntityLinks == false` (Player Preview): `@` does not open autocomplete.
    - Multi-line input; `Ctrl+Enter` saves, `Escape` cancels; explicit active & disabled button colors.
  - Test: new `MapNoteTextEditorTest` using `UiDriver`:
    - DM mode: typing `"Check @Gob"` shows `"Goblin"`, clicking inserts `@[<id>]`, switching size to `L` passes `22f` to `onSave`.
    - Player mode (`allowEntityLinks = false`): typing `"Check @Gob"` shows no autocomplete suggestions.
  - Check: `./check.sh MapNoteTextEditorTest`
  - Commit: "Add MapNoteTextEditor popover with font size presets and entity autocomplete"

- [x] 6. Integrate DM Notes, Extended Canvas, Temporary Player Notes, and single-key hotkeys into MapViewer + i18n
  - Texts: add to `MapStrings` in `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`:
    - `notesButton` ("Notes" / "Notizen"), `playerNotesButton` ("Notes" / "Notizen")
    - `notesToolSelect` ("Select" / "Auswählen"), `notesToolPen` ("Pen" / "Stift"), `notesToolHighlighter` ("Highlighter" / "Textmarker"), `notesToolArrow` ("Arrow" / "Pfeil"), `notesToolShape` ("Shape" / "Form"), `notesToolText` ("Text" / "Text"), `notesToolEraser` ("Eraser" / "Radiergummi")
    - `notesShapeCircle` ("Circle / AoE" / "Kreis / Bereich"), `notesShapeRectangle` ("Rectangle" / "Rechteck"), `notesDashed` ("Dashed" / "Gestrichelt")
    - `notesShow` ("Show notes" / "Notizen einblenden"), `notesHide` ("Hide notes" / "Notizen ausblenden")
    - `notesUndo` ("Undo note change" / "Notiz rückgängig machen"), `notesRedo` ("Redo note change" / "Notiz wiederholen")
    - `notesClearAll` ("Clear all" / "Alles löschen"), `notesClearQuestion` ("Clear all notes on this map?" / "Alle Notizen auf dieser Karte löschen?"), `notesClearWarning` ("All drawings, shapes, arrows, and text notes on this map will be removed. You can undo this while the map stays open." / "Alle Zeichnungen, Formen, Pfeile und Textnotizen werden entfernt. Solange die Karte offen ist, kannst du es rückgängig machen.")
    - `notesExtendedCanvas` ("Extended canvas" / "Erweiterte Leinwand"), `notesChangeColor` ("Change color" / "Farbe ändern")
    - `notesTextPlaceholder` ("Write a map note… (@ links entities)" / "Kartennotiz schreiben… (@ verlinkt Entities)"), `notesPlayerTextPlaceholder` ("Temporary note for players…" / "Temporäre Notiz für Spieler…")
    - `notesPromoteToDm` ("Add to DM notes" / "Zu DM-Notizen hinzufügen")
    - `notesPromotedSuccess(count: Int)` ("Added $count temporary note(s) to DM notes." / "$count temporäre Notiz(en) zu den DM-Notizen hinzugefügt.")
    - `notesAlreadyPromoted` ("All current temporary notes were already added to DM notes." / "Alle aktuellen temporären Notizen wurden bereits hinzugefügt.")
    - `notesThicknessThin` / `Medium` / `Thick` / `Bold` ("Thin"/"Medium"/"Thick"/"Bold" and "Dünn"/"Mittel"/"Dick"/"Fett")
    - `notesSizeSmall` / `Medium` / `Large` ("S"/"M"/"L" in both languages)
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ContentArea.kt`:
    - Pass `mapFilePath = activeTab.filePath` into `MapViewer(...)`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`:
    - Add optional parameter `mapFilePath: String = ""` at the end of `MapViewer`.
    - Compute `mapNotesKey = mapFilePath.ifBlank { "$projectPath/${mapData.imagePath}" }`.
    - Build `linkableEntities` + `fightIdByLinkId` (copying `ContentArea.kt:118–132`).
    - Wire `dmNotesController` (saving `mapData.copy(notes = ...)` via `saveMap()`, writing `null` when empty and `!extendedCanvas`) and `playerNotesController` (backed by `PlayerTempMapNotesStore`).
    - Extended canvas sizing: `EXTENDED_CANVAS_MARGIN_FRAC = 0.50f`; when DM `extendedCanvas` is enabled, expand outer War Table `Box` and `maxPanX`/`maxPanY` to at least `baseMapWidth * 2f` x `baseMapHeight * 2f` (even in Battery Saver mode), passing exact `(canvasOffsetX, canvasOffsetY)` to `MapNotesCanvas`.
    - Layering:
      - DM view: render `MapNotesCanvas` at outer War Table `Box` level when `areDmNotesVisible` (non-blocking when `activeNoteTool == null` so markers & empty-space right-clicks keep working identically).
      - Player Preview: **never** render `dmNotesController.elements`; render `MapNotesCanvas` with `playerNotesController.elements` and `isPlayerPreview = true`.
    - Toolbar: add `"Notizen"` / `"Notes"` toggle + `MapNotesToolBar` in DM mode; add collapsible `"Notizen"` / `"Notes"` toggle + Player Notes strip (including `"Zu DM-Notizen hinzufügen"`) next to `Exit preview (Esc)` in Player Preview.
    - Keyboard in `handleMapKey`:
      - Pure helper `internal fun mapNoteToolHotkey(key: Key, isCtrl: Boolean, isAlt: Boolean, isMeta: Boolean): MapNoteTool?`: `V` -> `SELECT`, `P`/`B` -> `PEN`, `H` -> `HIGHLIGHTER`, `L` -> `ARROW`, `O` -> `SHAPE`, `T` -> `TEXT`, `E` -> `ERASER` (returns `null` if any modifier pressed; never uses `W`/`A`/`S`/`D`). Active only when `isMapDirectlyFocused`, notes panel is open, and text editor is closed.
      - `Escape`: close text editor -> deselect -> clear `activeNoteTool` -> existing fog/preview Escape behavior.
      - `Delete`/`Backspace` (when `isMapDirectlyFocused`, `selectedElementId != null`, text editor closed): delete selected element.
      - `Ctrl+Z`/`Ctrl+Y`: route to `playerNotesController` when `isPlayerPreview && isPlayerNotesOpen`; route to `dmNotesController` when `!isPlayerPreview && isDmNotesOpen && fogTool == null`; otherwise keep existing fog undo/redo untouched.
  - Test: new `MapNotesUiTest` (using `UiDriver`):
    - Unit test `mapNoteToolHotkey` (`V`, `P`, `B`, `H`, `L`, `O`, `T`, `E`, plus `W/A/S/D` and `Ctrl+P` return `null`).
    - UI test: open Notes toolbar, switch tools via buttons and hotkeys, verify Clear All confirmation dialog, verify DM notes disappear in Player Preview (`Ctrl+P`), verify temporary player notes stay separate, and verify "Add to DM notes" merges them into `mapData.notes` without duplicating on a second click.
  - Check: `./check.sh MapNotesUiTest MapFogTest MapFightTest`, then `./check.sh`
  - Commit: "Integrate DM map notes, shapes, hotkeys, and temporary player notes into MapViewer"

## Risks

- Coordinate alignment across `extendedCanvas == false`, `extendedCanvas == true`, and Battery Saver mode: `canvasOffsetX`/`canvasOffsetY` must always equal the exact top-left offset of the inner `baseMapWidthDp x baseMapHeightDp` box inside the outer `graphicsLayer` box.
- Pointer contention between right-drag pan, `MapMarkersCanvas` empty-space right-click, and `MapNotesCanvas` element right-click: when `activeNoteTool == null`, `MapNotesCanvas` must not consume empty-space events so `MapFightTest` passes untouched.
- Player Preview leak guard: DM `mapData.notes`, `@` entity autocomplete, and entity link popouts must stay strictly disabled while `isPlayerPreview == true`.

## Done when

- [x] `./check.sh` passes
- [x] DM can draw smooth velocity-sensitive pen & highlighter strokes, solid/dashed arrows, circle/rectangle AoE shapes, and S/M/L text blocks with clickable `@[entityId]` links
- [x] DM can select, drag-to-move, recolor/edit/delete via right-click, drag-erase, undo/redo, clear all with confirmation, switch tools via `V/P/H/L/O/T/E`, and draw on an extended canvas
- [x] DM notes are completely hidden in Player Preview; temporary player notes vanish on restart and can be added to DM notes without duplication
- [ ] Click through by the user: draw slow/fast pen + highlighter strokes on a non-square map; place a dashed arrow, a circle AoE shape, and a text note with `@` entity link (test S/M/L); drag-move and right-click recolor/delete; test hotkeys `V/P/H/L/O/T/E` + WASD pan; toggle Extended Canvas; switch to Player Preview, sketch temporary notes, promote them to DM notes, and restart the app.
