# Map Marker Precision, Keyboard Navigation, Folder Icons & Smooth Scrolling

Status: in progress (awaiting user click-through)
Branch: `map-and-ui-polish`, created from `master`
Other app: not affected

## Goal

Fix icon/token map marker drift on zoom, add continuous diagonal WASD/Arrow panning, `+`/`-` zooming, and `0`/`Home` reset to both `MapViewer` and `ImageViewer`, add custom emoji & SVG/PNG folder icons (plus D&D defaults and working folder move), add smooth mouse-wheel scrolling with a Settings toggle, and optimize and add search/type filtering to the Entities dialog.

## Behavior

- **Icon & entity-token marker precision**:
  - Map markers with default/custom icons (`iconBitmap`) and linked entity portraits (`tokenBitmap`) stay anchored to their exact `(x, y)` center at every zoom level from `0.48x` to `50.0x`, matching colored dot markers and their hover/selection halos and rims.
  - Non-square custom icons fit centered without stretching; non-square entity portraits fill their circular clip without distortion.
- **Map & Image keyboard navigation**:
  - While the map (`MapViewer`, both DM view and Player Preview) or image (`ImageViewer`) canvas itself has focus:
    - Holding `W`/`A`/`S`/`D` or `Up`/`Down`/`Left`/`Right` glides smoothly at 60fps (`620.dp/s`, or `1350.dp/s` while holding `Shift`), supporting normalized diagonal movement (e.g., `W` + `D`). A single tap also nudges immediately (`40.dp` / `100.dp` with `Shift`). Releasing focus clears all held keys so nothing ever sticks.
    - `+` (`Key.Plus`, `Key.Equals`, `Key.NumPadAdd`, or `utf16CodePoint == '+'`) zooms in by `1.25x`; `-` (`Key.Minus`, `Key.NumPadSubtract`, or `utf16CodePoint == '-'`) zooms out by `0.80x` (works on German QWERTZ and US QWERTY layouts).
    - `0` (`Key.Zero`, `Key.NumPad0`) or `Home` (`Key.MoveHome`) smoothly resets zoom and centers the view (`scale = 1f, offset = 0` in `MapViewer`; `fitToScreen` in `ImageViewer`).
  - Navigation keys are ignored when `Ctrl`, `Alt`, or `Meta` is pressed (preserving `Ctrl+W`, `Ctrl+S`, `Ctrl+P`, etc.), when a modal dialog or `liveFogEdit` is active, or when focus is inside a child text field (e.g., `MapMarkerSidebar` search bar).
  - In Battery Saver mode (`isEcoMode`), zoom/reset apply immediately without tween animation.
- **Custom folder icons & folder moving**:
  - Right-clicking any folder in `FileTreeView` shows **"Icon ändern"** / **"Change icon"**.
  - Clicking it opens a compact `FolderIconPickerDialog` with two tabs/sections:
    - **Emojis**: 24 curated D&D emoji presets (`📁`, `🏰`, `⚔️`, `🧙`, `🗺️`, `📜`, `💀`, `💎`, `🐉`, `🍺`, `🌲`, `🏛️`, `📖`, `🎭`, `🔥`, `👁️`, `⭐`, `🛡️`, `🧪`, `👑`, `🕯️`, `🗝️`, `⛺`, `⚓`) + optional custom emoji/symbol text field (trimmed, max 8 chars).
    - **Icons**: existing global SVG/PNG icons from `MarkerIconCache.iconsDir` (`~/.dungeon-master-manager/.global/Icons`) plus an **"Icon hinzufügen" / "Add icon"** button to import a new image/SVG.
    - Also includes an optional **"D&D-Standard-Icons anwenden" / "Apply D&D defaults"** button (off by default; assigns defaults only to matching existing campaign folders without overwriting custom icons already set), **"Standard zurücksetzen" / "Reset to default"**, Cancel, and Save.
  - Stored in `.project` under `ProjectConfig.folderIcons: Map<String, String> = emptyMap()`, keyed by relative folder path with `/` separators. Emoji values are stored directly (`"🏰"`); image/SVG icons from the global library are stored with prefix `"icon:"` (e.g., `"icon:castle.svg"`). Old `.project` files without `folderIcons` load with `emptyMap()`.
  - Custom icons render in `FileTreeView` (both collapsed and expanded; the rotating chevron shows expand state) and in the New File/Folder, Rename Folder, and Move File dialogs.
  - **Folder moving fixed**: Right-clicking a folder -> **"Verschieben" / "Move"** now moves directories safely (rejecting moving a folder into itself or a descendant, rejecting overwriting an existing directory of the same name, retargeting open tabs/popouts/expanded paths inside the moved folder, and remapping `folderIcons` keys). Renaming and deleting folders also remap/remove `folderIcons` keys atomically via `writeTextAtomically`.
- **Smooth scrolling + Settings toggle**:
  - Mouse-wheel scrolling glides smoothly via an exponential-decay `withFrameNanos` chase loop in `EntityManagerDialog` (list & grid), Explorer sidebar (`ProjectEditorScreen`), `MapMarkerSidebar`, `SettingsDialog`, `ProjectLauncherScreen`, and `FighterPool`, with `VerticalScrollbar`s in `EntityManagerDialog`, Explorer, `MapMarkerSidebar`, and `SettingsDialog`.
  - Fine trackpad deltas (`abs(scrollDelta.y) < 0.5f`) pass through 1:1 without latency; `Ctrl`/`Meta`/`Shift` + wheel are ignored.
  - New setting **"Sanftes Scrollen" / "Smooth scrolling"** in `SettingsDialog` (`AppSettings.isSmoothScrollingEnabled: Boolean = true`, backward-compatible with old `settings.json`). Automatically disabled while Battery Saver mode is active.
- **Entities dialog performance + search & type filters**:
  - `EntityManagerDialog` gains a compact search box (matches name and notes path, with clear button) and a `FlowRow` of `TypeFilterChip`s (`All`, `NPC`, `PC`, `Place`, `Item`, `Monster`) directly below the Project/Global tabs.
  - Scroll optimization: `remember`ed filtering & `groupBy`, stable `key` and `contentType` on headers/items, `EntityGridCard` thumbnail decode lowered from `512` to `256`, `GrimoireCard` only collects settings when `texture != null`, and `rememberEntityImage` reads cached bitmaps by path without running `file.exists()`/`file.lastModified()` on the UI thread.

## Not included

- No configurable keybindings for bare WASD/Arrow/`+`/`-`/`0` keys in `SettingsDialog` (`KeybindingRegistry.keyEventToShortcut` intentionally disallows bare keys).
- No drag-and-drop moving of entire folders in `FileTreeView` (context-menu "Move" only).
- No Map Notes drawing overlay (tracked in `plans/map-notes-overlay.md`) and no Ping/Ruler/Search/Snapshot tools (tracked in `plans/map-session-tools.md`).

## Decisions

- **Sub-pixel bitmap transform**: Replacing `IntOffset`/`IntSize` `drawImage` calls in `MapMarkersCanvas` with `withTransform({ translate(...); scale(...) }) { drawImage(image, topLeft = Offset.Zero, alpha = alpha) }` eliminates zoom-amplified integer truncation drift with zero per-frame allocations.
- **Shared `CanvasKeyboardNav.kt`**: Extracting key parsing and normalized diagonal vector math avoids duplicating logic between `MapViewer` and `ImageViewer`. Clearing `heldPanDirs` on `onFocusChanged { if (!it.isFocused) ... }` prevents stuck keys on focus loss or dialog open.
- **Direct-focus guard (`it.isFocused`)**: In Compose Desktop, `BasicTextField` consumes typed letters on `KEY_TYPED`, not `KeyDown`, so `KeyDown` bubbles up to parent `Box.onKeyEvent`. Checking `isMapDirectlyFocused` guarantees typing in child search fields never pans or zooms the map.
- **Folder icons in `.project` with `"icon:"` prefix**: Reuses existing `.project` JSON and `MarkerIconCache` without creating dotfiles inside campaign folders or adding dependencies.
- **`PointerEventPass.Initial` + `withFrameNanos` smooth scroll**: Intercepting wheel events in `PointerEventPass.Initial` (same pattern as `PdfViewer.kt:275`) prevents `LazyColumn`/`verticalScroll` from consuming them first, and an exponential-decay loop avoids the start/stop hitch of restarting a `tween` on every wheel notch.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapMarkersCanvas.kt`: `MapMarkersCanvas` (lines ~520–591, `tokenBitmap` and `iconBitmap` drawing)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`: `handleMapKey`, outer `Box`, `baseMapWidth`/`tableWidth`, `panBy`, toolbar `+`/`-` (lines ~304–478, ~935–996, ~1493–1526 `pickAndImportMarkerIcon`)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ImageViewer.kt`: `fitToScreen`, toolbar `+`/`-`, pan/zoom `Box` (lines ~82–120, ~170–330, ~370–460)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/ProjectConfig.kt`: `ProjectConfig`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/ProjectRepository.kt`: `listProjects`, `createProject`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FileService.kt`: `moveFileOnDisk`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/AtomicFileWriter.kt`: `File.writeTextAtomically`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/viewmodel/ProjectEditorViewModel.kt`: `deleteFile`, `renameFile`, `moveFile`, `moveInternalFile`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/FileTreeView.kt`: `FileTreeView`, `FileTreeNodeRow`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ProjectEditorScreen.kt`: `EditorSidebar`, `FileTreeView` call site, New/Rename/Move dialogs (lines ~875–1190, ~1495–1815)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/AppSettings.kt`, `data/AppSettingsRepository.kt`, `ui/SettingsDialog.kt`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/EntityDialog.kt`: `EntityManagerDialog`, `EntityRow`, `EntityGridCard` (lines ~150–285, ~369–485)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/fight/FighterPool.kt`: `TypeFilterChip` (lines ~275–295)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/EntityImageLoader.kt`: `EntityImageLoader`, `rememberEntityImage`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/theme/GrimoireComponents.kt`: `GrimoireCard`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/pdf/PdfViewer.kt`: `PdfPages` (`PointerEventPass.Initial` and `VerticalScrollbar`, lines ~272–312)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`: `FileStrings`, `SettingsStrings`, `EntityStrings`

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Fix icon and entity-token marker drift across zoom levels
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/map/MapMarkersCanvas.kt`:
    - Add:
      ```kotlin
      internal data class MarkerImageTransform(
          val translateX: Float,
          val translateY: Float,
          val scaleX: Float,
          val scaleY: Float
      )

      internal fun markerImageTransform(
          cx: Float,
          cy: Float,
          targetSize: Float,
          imageWidth: Int,
          imageHeight: Int,
          cropToFill: Boolean
      ): MarkerImageTransform
      ```
      If `imageWidth <= 0 || imageHeight <= 0`, return `MarkerImageTransform(0f, 0f, 0f, 0f)`; otherwise compute uniform scale `val s = if (cropToFill) maxOf(targetSize / imageWidth, targetSize / imageHeight) else minOf(targetSize / imageWidth, targetSize / imageHeight)`, `drawW = imageWidth * s`, `drawH = imageHeight * s`, `translateX = cx - drawW / 2f`, `translateY = cy - drawH / 2f`.
    - Add private helper `DrawScope.drawCenteredImage(image: ImageBitmap, cx: Float, cy: Float, targetSize: Float, alpha: Float, cropToFill: Boolean)` using `withTransform({ translate(t.translateX, t.translateY); scale(t.scaleX, t.scaleY, Offset.Zero) }) { drawImage(image = image, topLeft = Offset.Zero, alpha = alpha) }`.
    - Replace `drawImage(dstOffset = IntOffset(...), dstSize = IntSize(...))` for `tokenBitmap` (`cropToFill = true` inside existing `clipPath(clipOval)`) and `iconBitmap` (`cropToFill = false`). Keep all `drawCircle` rims unchanged.
  - Test: new `MapMarkerTransformTest`:
    - Center `translateX + imageWidth * scaleX / 2f == cx` and `translateY + imageHeight * scaleY / 2f == cy` (within `1e-4f`) across scales `0.25f`, `1f`, `8f`, `50f` and fractional `(123.7f, 456.3f)`.
    - Non-square `200x100`: `cropToFill = false` fits inside `targetSize` preserving 2:1 ratio; `cropToFill = true` fills `targetSize` on the shorter edge preserving 2:1 ratio.
  - Check: `./check.sh MapMarkerTransformTest MapFightTest`
  - Commit: "Keep icon and token map markers centered across zoom levels"

- [x] 2. Add continuous diagonal WASD/Arrow panning, +/- zoom, and 0/Home reset to MapViewer and ImageViewer
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/CanvasKeyboardNav.kt`:
    ```kotlin
    internal enum class PanDirection { UP, DOWN, LEFT, RIGHT }

    internal sealed interface CanvasNavEvent {
        data class PanDir(val direction: PanDirection) : CanvasNavEvent
        data class Zoom(val factor: Float) : CanvasNavEvent
        data object ResetView : CanvasNavEvent
    }

    internal fun parseCanvasNavKey(
        key: Key,
        codePoint: Int,
        isCtrl: Boolean,
        isAlt: Boolean,
        isMeta: Boolean
    ): CanvasNavEvent?

    internal fun panDirectionVector(active: Set<PanDirection>): Offset
    ```
    - `parseCanvasNavKey`: returns `null` if `isCtrl || isAlt || isMeta`; `W`/`DirectionUp` -> `UP`; `S`/`DirectionDown` -> `DOWN`; `A`/`DirectionLeft` -> `LEFT`; `D`/`DirectionRight` -> `RIGHT`; `Plus`/`Equals`/`NumPadAdd`/`codePoint == '+'.code` -> `Zoom(1.25f)`; `Minus`/`NumPadSubtract`/`codePoint == '-'.code` -> `Zoom(0.80f)`; `Zero`/`NumPad0`/`MoveHome` -> `ResetView`.
    - `panDirectionVector`: `UP -> y += 1f`, `DOWN -> y -= 1f`, `LEFT -> x += 1f`, `RIGHT -> x -= 1f`; if length `> 0f`, normalize to unit length so diagonal movement matches cardinal speed.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`:
    - Hoist `showMarkerDialog`, `density`, `imgW`, `imgH`, `baseMapWidth`, `baseMapHeight`, `marginX`, `marginY`, `tableWidth`, `tableHeight`, and `panBy` above `handleMapKey`.
    - Extract `fun zoomBy(factor: Float)` (clamping `newTargetX`/`newTargetY` to `maxPanX`/`maxPanY`; `140ms` animation or immediate in `isEcoMode`) and `fun resetView()` (animating to `scale = 1f, offsetX = 0f, offsetY = 0f`). Wire toolbar `+` and `-` buttons to `zoomBy`.
    - Track `isMapDirectlyFocused` via `.onFocusChanged { isMapDirectlyFocused = it.isFocused; if (!it.isFocused) heldPanDirs.clear() }` placed before `.focusable()`.
    - Track `val heldPanDirs = remember { mutableStateListOf<PanDirection>() }` and `var isShiftHeld by remember { mutableStateOf(false) }`. Clear `heldPanDirs` on `showMarkerDialog != null`, `liveFogEdit != null`, or `onDispose`.
    - Add `LaunchedEffect(heldPanDirs.toSet())` running `withFrameNanos` while `heldPanDirs.isNotEmpty()` and calling `panBy(vec * speedPxPerSec * dt)` (`620.dp/s`, `1350.dp/s` with `Shift`, `dt` capped at `0.05f`).
    - In `handleMapKey` (both `KeyDown` and `KeyUp`):
      - On `KeyUp`: if `parseCanvasNavKey` is `PanDir`, remove from `heldPanDirs` and return `true`.
      - On `KeyDown` (before `if (isPlayerPreview) return false`, guarded by `isMapDirectlyFocused && showMarkerDialog == null && liveFogEdit == null`): update `isShiftHeld = event.isShiftPressed`; for `PanDir`, if newly added also apply immediate tap nudge (`40.dp` / `100.dp` with `Shift`) via `panBy`; for `Zoom`, call `zoomBy`; for `ResetView`, call `resetView()`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ImageViewer.kt`:
    - Extract `zoomBy(factor: Float)` for the `+`/`-` toolbar buttons.
    - Add `FocusRequester`, `.onFocusChanged { ... }`, `.focusRequester(...)`, `.focusable()`, press-to-focus, `heldPanDirs` `withFrameNanos` loop, and `.onKeyEvent` using the exact same `parseCanvasNavKey` and `panDirectionVector` (`ResetView` calls `fitToScreen(origW, origH, viewportSize, animate = !isEcoMode)`).
  - Test: new `CanvasKeyboardNavTest`:
    - Unit test `parseCanvasNavKey` (WASD, arrows, QWERTZ `'+'`/`'-'` codepoints, `0`/`Home`, `Ctrl`/`Alt`/`Meta` ignored) and `panDirectionVector` (cardinal = 1.0, diagonal `UP+RIGHT` = `(-0.7071, 0.7071)` length `1.0`, opposing `LEFT+RIGHT` = `Offset.Zero`).
    - Compose test (copy pattern of `MapFogTest.shortcutsWorkOnAnOpenMapWithoutClickingItFirst`): verify `MapViewer` pans/zooms/resets in both DM view and Player Preview, and typing `W`/`A`/`S`/`D` inside `MapMarkerSidebar` search does **not** pan the map.
  - Check: `./check.sh CanvasKeyboardNavTest MapFogTest MapFightTest`
  - Commit: "Add diagonal WASD/arrow panning, +/- zoom, and reset to MapViewer and ImageViewer"

- [x] 3. Persist custom folder icons (emoji + SVG/PNG), D&D defaults, and implement folder moving
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/ProjectConfig.kt`:
    - Add `val folderIcons: Map<String, String> = emptyMap()` as the last parameter of `ProjectConfig`.
    - Add constants & pure helpers in `ProjectConfig.kt`:
      - `const val CUSTOM_IMAGE_ICON_PREFIX = "icon:"`
      - `val DEFAULT_DND_FOLDER_ICONS: Map<String, String> = mapOf("Story" to "📖", "Maps" to "🗺️", "NPCs" to "🧙", "Monsters" to "🐉", "Places" to "🏰", "Items" to "💎", "Players" to "🛡️", "Notes" to "📜", "Images" to "🖼️")`
      - `internal fun relativeFolderKey(projectPath: String, folderPath: String): String?` (normalized `/` path relative to `projectPath`, `null` for root or paths outside project).
      - `internal fun remapFolderIcons(icons: Map<String, String>, oldRelPath: String, newRelPath: String?): Map<String, String>` (rewrites exact key & `oldRelPath/...` descendants; removes them when `newRelPath == null`).
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/ProjectRepository.kt`:
    - Add `suspend fun loadProjectConfig(projectPath: String): ProjectConfig?` and `suspend fun saveProjectConfig(projectPath: String, config: ProjectConfig)` using `withContext(Dispatchers.IO)` and `File(projectPath, ".project").writeTextAtomically(json.encodeToString(config))`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FileService.kt`:
    - Add `suspend fun moveDirectoryOnDisk(source: File, target: File)` using `withContext(Dispatchers.IO)` (`Files.move(source.toPath(), target.toPath())`, falling back to `copyRecursively` + `deleteRecursively` only on `AtomicMoveNotSupportedException`/cross-device error).
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/viewmodel/ProjectEditorViewModel.kt`:
    - Add `private val projectRepository = ProjectRepository()`, `private val configLock = Mutex()`, `private var currentConfig = project.config`.
    - Expose `val folderIcons: StateFlow<Map<String, String>>` initialized from `project.config.folderIcons`.
    - Add `fun setFolderIcon(folderPath: String, icon: String?)`: validates emoji (`trimmed.take(8)`) or `"icon:<fileName>"`, updates `_folderIcons` + `currentConfig` inside `configLock`, saves atomically; reports failure via `NotificationCenter.error(strings.files.folderIconNotSaved, e)` (rethrowing `CancellationException`).
    - Add `fun applyDefaultDndFolderIcons()`: finds existing top-level directories in `project.path` matching `DEFAULT_DND_FOLDER_ICONS` that do **not** already have a custom icon, sets them in one config save, and notifies via `NotificationCenter.success(strings.files.defaultIconsApplied(addedCount))` (or `NotificationCenter.info(strings.files.defaultIconsNoneNeeded)` if none added).
    - Remap/remove `folderIcons` on directory `renameFile` and `deleteFile`.
    - **Fix folder moving in `moveInternalFile`**: when `sourceFile.isDirectory`:
      - Reject moving into itself or its own descendant (`DocumentSaver.isSameOrInside(targetDir.canonicalPath, sourceFile.canonicalPath)` -> `NotificationCenter.warning(strings.files.cannotMoveFolderIntoSelf)`).
      - Reject if `destination.exists()` -> `NotificationCenter.warning(strings.files.folderExists(sourceFile.name))`.
      - Inside `relocation.withLock`: flush pending saves via `DocumentSaver.flushAll()`, move via `fileService.moveDirectoryOnDisk(sourceFile, destination)`, rewrite all paths inside `oldPath` across `_openTabs`, `_activeTabPath`, `_activeDocument`, `_poppedOutTabs`, and `_expandedPaths`, call `DocumentSaver.retarget` for each relocated open file, remap `folderIcons` and persist `.project`, reload tree and expand `targetDirPath`.
  - Texts: add to `FileStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `folderIconNotSaved`: "Folder icon could not be saved" / "Ordner-Icon konnte nicht gespeichert werden"
    - `cannotMoveFolderIntoSelf`: "A folder cannot be moved into itself." / "Ein Ordner kann nicht in sich selbst verschoben werden."
    - `defaultIconsApplied(count: Int)`: "Applied default icons to $count folder(s)." / "Standard-Icons für $count Ordner angewendet."
    - `defaultIconsNoneNeeded`: "All standard folders already have custom icons." / "Alle Standardordner haben bereits eigene Icons."
  - Test: new `FolderIconsTest`:
    - Legacy `.project` JSON without `folderIcons` deserializes with `emptyMap()`.
    - Emoji & `"icon:castle.svg"` round-trip save/load; `remapFolderIcons` exact + nested children without touching sibling prefixes (`"Story"` vs `"Storyboards"`).
    - `ProjectEditorViewModel`: `setFolderIcon`, `applyDefaultDndFolderIcons` (preserves already-customized folders), directory `renameFile` remaps icon, directory `deleteFile` removes icon, directory `moveFile` moves folder + keeps open `.md` tab working + remaps nested icons, and moving a folder into its own subfolder is blocked with warning.
  - Check: `./check.sh FolderIconsTest ProjectEditorViewModelTest`
  - Commit: "Persist custom folder icons, D&D defaults, and implement folder moving"

- [x] 4. Add folder icon picker UI (emojis + global SVG/PNG icons + D&D defaults) and explorer rendering
  - Texts: add to `FileStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `changeFolderIcon`: "Change icon" / "Icon ändern"
    - `chooseFolderIconTitle`: "Choose Folder Icon" / "Ordner-Icon wählen"
    - `emojiTab`: "Emojis" / "Emojis"
    - `iconsTab`: "Icons" / "Icons"
    - `customIconLabel`: "Custom emoji or symbol" / "Eigenes Emoji oder Symbol"
    - `customIconHint`: "e.g. 🏰 or ★" / "z. B. 🏰 oder ★"
    - `resetDefaultIcon`: "Reset to default" / "Standard zurücksetzen"
    - `applyDndDefaults`: "Apply D&D default icons" / "D&D-Standard-Icons anwenden"
    - `moveFolder`: "Move Folder" / "Ordner verschieben"
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/MapViewer.kt`: make `pickAndImportMarkerIcon` `internal` (so `FolderIconPickerDialog` reuses it without duplicating AWT file-picker code).
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/FileTreeView.kt`:
    - Add optional parameters `folderIcons: Map<String, String> = emptyMap()`, `projectRootPath: String = ""`, `onChangeFolderIconClick: ((FileNode) -> Unit)? = null`.
    - Add reusable `internal @Composable fun FolderIconBadge(iconValue: String?, isExpanded: Boolean, size: Dp = 16.dp)`:
      - If `iconValue` starts with `CUSTOM_IMAGE_ICON_PREFIX`, loads via `MarkerIconCache.getIconSync` + `LaunchedEffect` -> `MarkerIconCache.getIcon` and renders `Image(bitmap, contentDescription = null, modifier = Modifier.size(size), contentScale = ContentScale.Fit)` (falling back to `"📁"` while loading or if missing).
      - Else renders `Text(iconValue?.takeIf { it.isNotBlank() } ?: if (isExpanded) "📂" else "📁", ...)`.
    - Use `FolderIconBadge` in `FileTreeNodeRow` for directories and add `DropdownMenuItem` for `strings.files.changeFolderIcon` to the directory right-click menu.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ProjectEditorScreen.kt`:
    - Collect `folderIcons` from `viewModel.folderIcons`, pass to `EditorSidebar` -> `FileTreeView`, and render `FolderIconBadge` in New File/Folder dropdown, Rename Folder title, and Move File/Folder dialog (filtering out `fileToMove` and its descendants when moving a directory, and showing `strings.files.moveFolder` as title).
    - Add `FolderIconPickerDialog` (copying style of rename/new-folder dialogs in `ProjectEditorScreen.kt`):
      - Segmented tabs (`Emojis` / `Icons`): Emoji tab shows 24 D&D emoji tiles + custom emoji/symbol `OutlinedTextField`; Icons tab lists `MarkerIconCache.iconsDir` images/SVGs via `ThumbnailImage` + `strings.map.addIcon` button.
      - Secondary row/button for `strings.files.applyDndDefaults` (calls `viewModel.applyDefaultDndFolderIcons()`).
      - Footer: `strings.files.resetDefaultIcon`, `strings.common.cancel`, `strings.common.save` with explicit active & disabled colors.
  - Test: add UI test to `FolderIconsTest` using `UiDriver`: right-click folder -> click "Change icon" -> pick `🐉` -> Save -> verify `🐉` renders; open again -> "Reset to default" -> default folder icon returns.
  - Check: `./check.sh FolderIconsTest`
  - Commit: "Add folder icon picker dialog and render custom folder icons"

- [x] 5. Add smooth mouse-wheel scrolling, scrollbars, and Settings toggle
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/AppSettings.kt`:
    - Add `val isSmoothScrollingEnabled: Boolean = true` as the last parameter of `AppSettings`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/AppSettingsRepository.kt`:
    - Add `suspend fun setSmoothScrollingEnabled(enabled: Boolean) { updateSettings { it.copy(isSmoothScrollingEnabled = enabled) } }`.
  - Texts: add to `SettingsStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `smoothScrolling`: "Smooth Scrolling" / "Sanftes Scrollen"
    - `smoothScrollingHint`: "Smoothly animate mouse-wheel scrolling in menus and lists (disabled in Battery Saver mode)." / "Scrollt Menüs und Listen mit dem Mausrad flüssig animiert (im Energiesparmodus deaktiviert)."
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/SettingsDialog.kt`:
    - Add Smooth Scrolling `Switch` row below Battery Saver Mode (disabled with explicit muted color when `settings.isBatterySaverMode` is true, copying the Battery Saver row layout).
  - New: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/SmoothScroll.kt`:
    - Pure helpers:
      ```kotlin
      internal fun computeSmoothScrollStep(remainingPx: Float, dtSeconds: Float, decayRate: Float = 16f): Float
      internal fun shouldAnimateWheelDelta(deltaY: Float): Boolean // abs(deltaY) >= 0.5f
      ```
    - Modifier:
      ```kotlin
      fun Modifier.smoothMouseWheelScroll(
          state: ScrollableState,
          enabled: Boolean = true,
          stepPx: Float = 72f
      ): Modifier
      ```
      Uses `Modifier.onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial)` (copy pattern of `ui/pdf/PdfViewer.kt:275`):
      - Ignores `!enabled`, `deltaY == 0f`, `isCtrlPressed`, `isMetaPressed`, `isShiftPressed`.
      - Passes fine trackpad deltas (`!shouldAnimateWheelDelta(deltaY)`) through unconsumed.
      - Consumes notched wheel events, resets leftover momentum on sign reversal, accumulates `remainingPx += deltaY * stepPx`, and runs a single `withFrameNanos` coroutine driving `state.scrollBy(step)` (stopping cleanly when `abs(remainingPx) < 0.5f` or `abs(consumed) < 0.01f`).
  - Change: apply `.smoothMouseWheelScroll(..., enabled = settings.isSmoothScrollingEnabled && !settings.isBatterySaverMode)` (plus `VerticalScrollbar` matching `ui/pdf/PdfViewer.kt:308` where useful) to:
    - `ui/ProjectEditorScreen.kt` (Explorer `scrollState` + `VerticalScrollbar`)
    - `ui/map/MapMarkerSidebar.kt` (marker `LazyColumn` state + `VerticalScrollbar`)
    - `ui/SettingsDialog.kt` (settings `scrollState` + `VerticalScrollbar`)
    - `ui/ProjectLauncherScreen.kt` (campaign `LazyColumn` state)
    - `ui/fight/FighterPool.kt` (fighter/prepared/teams `LazyColumn` states)
  - Test:
    - Add test in `AppSettingsFileTest`: old JSON without `isSmoothScrollingEnabled` loads with `isSmoothScrollingEnabled == true`, and saving `false` persists and reloads.
    - New `SmoothScrollTest`: `computeSmoothScrollStep` converges monotonically without overshoot, snaps near zero, and `shouldAnimateWheelDelta` separates `±1f` wheel notches from `±0.12f` trackpad deltas.
  - Check: `./check.sh AppSettingsFileTest SmoothScrollTest`
  - Commit: "Add smooth mouse-wheel scrolling with Settings toggle and scrollbars"

- [x] 6. Optimize Entities menu scroll performance and add search & type filter bar
  - Texts: add to `EntityStrings` (`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`):
    - `searchHint`: "Search entities..." / "Entities suchen..."
    - `noMatchingEntities`: "No entities match your search." / "Keine Entities passen zu deiner Suche."
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/EntityImageLoader.kt`:
    - Add `fun getCachedImageByPath(file: File?, maxDimension: Int = 512): ImageBitmap?` reading the LRU `cache` by `"${file.absolutePath}:"` prefix without calling `file.exists()` or `file.lastModified()` on the UI thread.
    - Update `rememberEntityImage(file, maxDimension)` to initialize from `getCachedImageByPath` and run `getExactImageSync`/`loadImage` inside `LaunchedEffect(file?.absolutePath, maxDimension)` on `Dispatchers.IO`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/theme/GrimoireComponents.kt`:
    - In `GrimoireCard`, only collect `AppSettingsRepository.settings.collectAsState()` inside `if (texture != null)`.
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/EntityDialog.kt`:
    - Add pure helper `internal fun filterEntities(entities: List<Entity>, query: String, selectedType: String?): List<Entity>` (matches `selectedType` if non-null and case-insensitive substring on `name` or `notesFilePath`).
    - Add a compact search `OutlinedTextField` (with clear `✕` icon) and `FlowRow` of `TypeFilterChip`s (`strings.finder.all`, `"NPC"`, `"PC"`, `"Place"`, `"Item"`, `"Monster"` — reusing `TypeFilterChip` from `ui/fight/FighterPool.kt`) between the tabs and content area.
    - Wrap filtering and `groupBy { it.type }` in `remember(...)`.
    - Add `listState = rememberLazyListState()` and `gridState = rememberLazyGridState()`, apply `.smoothMouseWheelScroll(..., enabled = appSettings.isSmoothScrollingEnabled && !appSettings.isBatterySaverMode)`, and overlay `VerticalScrollbar`.
    - Add `key = "header_$type", contentType = "header"` on header `item`s and `contentType = "entity"` on entity `items(...)`.
    - Change `EntityGridCard` `rememberEntityImage(imageFile, maxDimension = 512)` to `maxDimension = 256`.
  - Test: new `EntityDialogFilterTest`:
    - Unit test `filterEntities` by name, notes path, type filter, combined query + type, and empty query.
    - UI test with `UiDriver` opening `EntityManagerDialog`, filtering by type chip and search text, verifying matching entities stay visible and non-matching ones disappear.
  - Check: `./check.sh EntityDialogFilterTest EntityImageLoaderTest`, then `./check.sh`
  - Commit: "Optimize Entities menu scrolling and add search and type filters"

## Risks

- `PointerEventType.Scroll` delta scaling differs slightly across Linux X11/Wayland, Windows, and macOS mice vs. trackpads; verify `stepPx = 72f` and the `0.5f` trackpad threshold manually with a real scroll wheel.
- Moving `MapViewer` geometry above `handleMapKey` touches a large file (`MapViewer.kt`); keep edits minimal and verify `MapFogTest` and `MapFightTest` pass unchanged.
- Directory moving in `ProjectEditorViewModel.moveInternalFile` must preserve open-tab contents and pending `DocumentSaver` edits; test with a dirty open `.md` file inside a moved folder.

## Done when

- [x] `./check.sh` passes
- [x] Icon and entity-token markers stay rock-solid on their coordinates from `0.48x` to `50x` zoom
- [x] Smooth diagonal WASD/Arrow panning, `+`/`-` zoom, and `0`/`Home` reset work in `MapViewer` (DM & Player Preview) and `ImageViewer` without triggering while typing
- [x] Folders support custom emoji & SVG/PNG icons, optional D&D default preset application, and safe folder moving with icon & open-tab remapping
- [x] Smooth scrolling works across menus, can be toggled in Settings, and Entities dialog scrolls smoothly with search & type filtering
- [ ] Click through by the user: zoom icon/portrait markers from 0.5x to 12x; hold W+D diagonally, tap `+`/`-`/`0`, and type `"Wald"` in marker search; set emoji & SVG folder icons, apply D&D defaults, move/rename/reset a folder; toggle Smooth Scrolling in Settings; search/filter and scroll a large Entities grid.
