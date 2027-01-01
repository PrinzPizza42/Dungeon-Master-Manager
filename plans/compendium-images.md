# Images for Spells & Items + Unidentified Player Export

Status: done
Branch: feat/compendium-images
Depends on: `plans/world-customization.md` (`feat/world-customization` merged first)
Other app: not affected

## Goal

Allow attaching images to both Spells and Items (via file picker or 1-click clipboard paste `Ctrl+V`), display crisp thumbnails in Grid cards, Split-Detail headers, and Popout windows with a click-to-zoom lightbox preview, embed images optionally into PDFBox handouts and printable cut-out cards, and add an "Unidentified Item" export option for magical items so the DM can hand players a card showing only the artwork, weight, and outward appearance before *Identify* is cast.

## Behavior

- **Image storage & migration:**
  - Add `imageFilePath TEXT` column to both `Spell.sq` and `Item.sq` (with safe `ALTER TABLE ... ADD COLUMN imageFilePath TEXT` upgrade in `DatabaseHelper.createDatabase`, preserving all existing data).
  - Global images stored under `.global/Images/Spells/<file>` and `.global/Images/Items/<file>` (stored as relative path `Spells/<file>` / `Items/<file>` relative to `ProjectRepository.globalImagesDir`).
  - Campaign images stored under `<project>/Images/Spells/<file>` and `<project>/Images/Items/<file>` (relative to `<project>`).
  - Copying a Spell or Item between Global and Campaign automatically copies its linked image file (mirroring `EntityViewModel.copyEntity`).
  - Creating an Entity from an Item (`ItemEntityBridge.kt`) also links/copies the item's image to the new Entity!
- **Selecting & pasting images in `SpellEditorDialog` and `ItemEditorDialog`:**
  - Thumbnail preview (`88.dp × 88.dp`) with `"Select image…"`, `"Paste from clipboard"` (reads `DataFlavor.imageFlavor` from AWT system clipboard, saves as PNG atomically via `ImageIO.write` on `Dispatchers.IO`, and reports friendly warning if clipboard has no image!), and `"Remove image"`.
  - Pressing `Ctrl+V` while focused on the image picker section (when no text field is focused) pastes directly from clipboard.
- **Display & Lightbox Zoom:**
  - **Card Grid view:** displays a sleek cropped thumbnail banner or corner portrait on cards that have an image (reusing `EntityImageLoader` / `rememberEntityImage` LRU cache — zero UI-thread disk I/O!).
  - **Split-Detail & Popout windows:** displays an `84.dp`–`112.dp` rounded image preview in the header; clicking it opens a clean zoomable lightbox inside `GrimoireModalOverlay` (below the topbar!) to inspect artwork at full size.
  - **Filter support:** adds optional `"Has image"` quick toggle inside the Advanced Filter Drawer of Spells and Items.
- **PDFBox Image Embedding:**
  - `ExportableCard` gains optional `imageFilePath: String?` (or resolved `File?` passed to `CompendiumPdfExporter`) and `PdfExportOptions` gains `includeImages: Boolean = true`.
  - When `includeImages` is enabled and an image exists, `CompendiumPdfExporter` embeds it cleanly (top-right thumbnail in `HANDOUT_A4` and compact banner/corner thumbnail in `CARDS_2X2` / `CARDS_3X3`, preserving aspect ratio without distorting).
  - Images in WebP/SVG or non-standard formats are safely rasterized to PNG bytes via `EntityImageLoader` / `ImageIO` before passing to `PDImageXObject.createFromByteArray(...)` so PDF generation NEVER crashes on unsupported formats.
- **Unidentified Item Export Mode:**
  - In `CompendiumExportDialog` (for Items), add checkbox **"Unidentified mode (hide magic properties)"** (default `false`).
  - When enabled:
    - Shows item name (or keeps outward name), image, basic category/subcategory, weight, and player-facing `description` (outward appearance).
    - Hides `rarity`, `isMagical` badge, `requiresAttunement`, `attackBonus`, `magicAcBonus`, magical extra damage components, `source`, and `dmNotes`.

## Not included

- Image cropping/editing tools inside the app.
- Downloading images from URLs (app is offline-first).

## Decisions

- **Reuse `EntityImageLoader`:** `EntityImageLoader` already provides an LRU memory cache (`MAX_CACHE_ENTRIES = 160`), subsampled `ImageIO` decoding, Skia downscaling, SVG rasterization, and `rememberEntityImage(file, maxDimension)`. Reusing it guarantees smooth 60fps scrolling in Grid view with zero duplicate image pipeline.
- **Atomic PNG write for clipboard paste:** Write pasted `BufferedImage` to `<target>.tmp` on `Dispatchers.IO` and move atomically to `<target>.png` so crashes never leave corrupt half-written images.
- **Safe PDF image fallback:** If an image file is missing or unreadable during PDF generation, skip that image silently (or log) and still finish generating the PDF rather than aborting the whole export.

## Read first

- `shared/src/commonMain/sqldelight/de/luca/dungeon_master_manager/database/Spell.sq` and `Item.sq`: table definitions & queries
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/DatabaseHelper.kt`: `createDatabase` `ALTER TABLE` column-migration pattern (lines 53–61)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/viewmodel/EntityViewModel.kt`: `importEntityImage` (lines 340–364) and image copying in `copyEntity` (lines 275–296)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/EntityImageLoader.kt`: `EntityImageLoader`, `rememberEntityImage`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/CompendiumExport.kt` and `CompendiumPdfExporter.kt`: `ExportableCard`, `PdfExportOptions`, `writeCardsPdf`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/ItemEntityBridge.kt`: `createEntityFromItem`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/SpellDialog.kt`, `ItemDialog.kt`, `SpellEditorDialog.kt`, `ItemEditorDialog.kt`, `SpellPopoutScreen.kt`, `ItemPopoutScreen.kt`, `CompendiumExportDialog.kt`

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Add `imageFilePath` to `Spell.sq`, `Item.sq`, DB migration, and `CompendiumImageStorage.kt`
  - Change:
    - `Spell.sq` & `Item.sq`: append `imageFilePath TEXT` column to `CREATE TABLE`, `insert*`, `update*`.
    - `DatabaseHelper.kt`: check and `ALTER TABLE Spell ADD COLUMN imageFilePath TEXT` and `ALTER TABLE Item ADD COLUMN imageFilePath TEXT` for existing DBs.
    - `SpellData.kt` & `ItemData.kt`: add `val imageFilePath: String? = null` to `SpellRecord` and `ItemRecord` and update mappers.
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/CompendiumImageStorage.kt`:
      - `enum class CompendiumImageKind(val folderName: String) { SPELL("Spells"), ITEM("Items") }`
      - `fun resolveImageFile(relPath: String?, isGlobal: Boolean, projectPath: String?): File?`
      - `suspend fun importImageFile(source: File, kind: CompendiumImageKind, isGlobal: Boolean, projectPath: String?, baseName: String): String` (on `Dispatchers.IO`, non-conflicting filename)
      - `suspend fun saveBufferedImage(image: java.awt.image.BufferedImage, kind: CompendiumImageKind, isGlobal: Boolean, projectPath: String?, baseName: String): String` (atomic PNG write on `Dispatchers.IO`)
      - `fun readClipboardImage(): java.awt.image.BufferedImage?`
      - `suspend fun copyImageForScope(relPath: String?, kind: CompendiumImageKind, fromGlobal: Boolean, toGlobal: Boolean, projectPath: String?): String?`
    - Update `SpellViewModel.copySpell`, `ItemViewModel.copyItem`, and `ItemEntityBridge.createEntityFromItem` to copy linked images cleanly.
  - Test (new file): `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/CompendiumImagesTest.kt`:
    - Upgrades an old DB lacking `imageFilePath` on `Spell` and `Item`; verifies existing rows keep data and new `imageFilePath` round-trips
    - Tests `saveBufferedImage` + `resolveImageFile` + `copyImageForScope` (global <-> project) without touching real user home
  - Check: `./check.sh CompendiumImagesTest`
  - Commit: "Add imageFilePath to Spell and Item tables with storage, clipboard PNG writer, and scope copy"

- [x] 2. `CompendiumImagePicker` composable and integration in `SpellEditorDialog` & `ItemEditorDialog`
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/CompendiumImagePicker.kt`:
      - Shows `88.dp` rounded preview using `rememberEntityImage(resolvedFile, maxDimension = 256)`.
      - Buttons: `Select image…` (AWT `FileDialog.LOAD` filtered to PNG/JPG/JPEG/WebP/SVG, off main thread), `Paste from clipboard` (reads `readClipboardImage()` and writes PNG via `saveBufferedImage`, warns via `NotificationCenter.warning` if clipboard has no image), and `Remove` (when image set).
    - Wire `CompendiumImagePicker` into `SpellEditorDialog.kt` and `ItemEditorDialog.kt`.
    - Add i18n strings (`selectImage`, `pasteImage`, `removeImage`, `noClipboardImage`, `includeImages`, `unidentifiedMode`, `hasImageOnly`) to `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`.
  - Check: `./check.sh CompendiumImagesTest`
  - Commit: "Add CompendiumImagePicker with file selection and clipboard paste in Spell & Item editors"

- [x] 3. Display images in Grid cards, Detail & Popout views, Lightbox preview, and `"Has image"` filter
  - Change:
    - `SpellDialog.kt`, `ItemDialog.kt`, `SpellPopoutScreen.kt`, `ItemPopoutScreen.kt`:
      - Grid cards: display crisp `ContentScale.Crop` thumbnail when `imageFilePath != null` (using `rememberEntityImage(file, maxDimension = 320)`).
      - Detail header (`SpellDetailCard`, `ItemDetailCard`): display `92.dp` clickable thumbnail; clicking opens a full-size `CompendiumImageLightbox` inside `GrimoireModalOverlay` (strictly below topbar!).
    - `SpellSearch.kt`, `ItemSearch.kt`, `CompendiumFilterUi.kt`: add optional `hasImageOnly: Boolean = false` filter toggle.
  - Check: `./check.sh SpellMenuTest`
  - Commit: "Show Spell and Item images in Grid, Detail, Popout, and lightbox preview"

- [x] 4. Embed images in PDFBox handouts/cards & add Unidentified Item export mode
  - Change:
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/CompendiumExport.kt`:
      - Add `val imageFilePath: String? = null` to `ExportableCard` and `val includeImages: Boolean = true` to `PdfExportOptions`.
      - Add `unidentifiedMode: Boolean = false` parameter to `ItemRecord.toExportableCard(...)`: when `true`, strips magical badge, rarity, attunement, magic attack/AC bonuses, source, and DM notes while retaining image, outward description, weight, and base category.
    - `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/CompendiumPdfExporter.kt`:
      - Add helper `loadPdfImage(doc: PDDocument, file: File): PDImageXObject?` (converts via `ImageIO` to PNG byte array for universal format safety, returns `null` safely on corrupt/missing files).
      - Draw scaled aspect-ratio-preserving image thumbnail in `renderHandout` and `renderCardGrid` when `options.includeImages && card.imageFilePath != null`.
    - `CompendiumExportDialog.kt`: add `"Include images"` toggle (in PDF tab, default `true`) and `"Unidentified mode"` toggle (for Items, default `false`).
  - Test: extend `CompendiumImagesTest.kt`:
    - Writes a real 64×64 PNG to temp dir, exports a Spell and an Item with `includeImages = true` in both `HANDOUT_A4` and `CARDS_2X2`, reloads generated PDF with PDFBox `Loader.loadPDF`, and asserts page resources contain an `XObject` image (`page.resources.xObjectNames.any()`) AND text is intact!
    - Tests `unidentifiedMode = true` on *Flammenzunge*: verifies magical badge, rarity (`Rare`), attunement, `+2W6 Feuer` / DM notes are omitted while name/category/weight/description remain.
    - UI test via `UiDriver`: toggles `"Unidentified mode"` in `CompendiumExportDialog` and verifies preview updates immediately.
  - Check: `./check.sh CompendiumImagesTest`
  - Commit: "Embed Spell & Item images in PDF exports and add Unidentified Item export mode"

## Risks

- Very large user images (e.g. 4K PNGs) embedded raw into PDFBox would create huge multi-megabyte handouts; downscale images to max `600px` dimension before encoding PNG/JPEG bytes inside `CompendiumPdfExporter.loadPdfImage` to keep PDF files crisp and lightweight!
- Headless JVM tests (`java.awt.headless = true` in `shared/build.gradle.kts`) throw `HeadlessException` if `Toolkit.getDefaultToolkit().systemClipboard` is touched directly; guard `readClipboardImage()` with `if (GraphicsEnvironment.isHeadless()) return null` and test `saveBufferedImage` directly.

## Done when

- [ ] `./check.sh` passes
- [ ] Spells and Items support attaching images via file picker and clipboard paste (`Ctrl+V` / button), displaying in Grid, Detail, Popout, and click-to-zoom lightbox
- [ ] PDF handouts and 2×2 / 3×3 cards embed images cleanly (when enabled) and Item export offers an Unidentified mode hiding magic properties
- [ ] Click through by the user: attach an artwork to a Spell & Item (try both file picker and clipboard paste), inspect it in Grid view & click-to-zoom lightbox, export a PDF card with the image embedded, and test Unidentified mode on a magic weapon
