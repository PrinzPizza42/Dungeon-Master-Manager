# Geizhals-Inspired Compendium Comparison System & Popout Window

Status: planned
Branch: feat/geizhals-comparison
Depends on: `plans/world-ux-and-currency-fixes.md` (`feat/world-ux-and-currency-fixes` merged first)
Other app: not directly affected; `CompendiumComparisonEngine.kt`, `CompendiumComparisonStore.kt`, and `CompendiumCompareMatrix.kt` are designed with injectable theme/actions (`ComparisonTheme`, `ComparisonColumnAction`) so they can be reused directly in the future Character Manager (e.g. with an "Equip" button and a different visual theme).

## Goal

Replace the basic 2-item comparison modal with a Geizhals-inspired, multi-entry comparison workflow for both **Items and Spells**: 1-click `⇄` compare toggles across all views, a floating collapsible Compare-Dock in the bottom-right corner that persists across search/filter changes during the session, a rich multi-column Comparison Matrix with sticky headers, freely selectable `Vergleichsbasis` (Baseline), directional Green/Red + delta evaluation (with a Neutral-Diff toggle, a live Armor `GES` modifier stepper, Set-Diff for properties/tags/classes, `Nur Unterschiede`, `+ Add entry` with similar-entry suggestions, and Markdown table export), AND **standalone Popout Comparison Windows** with live two-way sync (`Mit Vergleichsliste synchronisieren`) so the DM can keep the comparison open while continuing to search, edit, or use entries in the main window.

## Behavior

- **1-Click Collecting (`⇄` button everywhere):**
  - Every Spell and Item entry in Split compact rows, List table rows, Grid cards (top-right corner, matching Geizhals), Detail headers (`SpellDetailCard` / `ItemDetailCard`), and right-click context menus gets a compact `⇄` toggle button.
  - Muted bronze when not in comparison list; lights up in `LocalCampaignAccent.current` when included; clicking again removes it.
  - Supports **any number of entries** (2, 3, 4, 5+ — no 2-entry limit!) and stays intact across search queries, filter changes, and closing/reopening the compendium during the session.
- **Floating Compare-Dock (bottom-right of `SpellDialog` & `ItemDialog`):**
  - Appears automatically whenever ≥ 1 entry is in the comparison list (separate lists for Items and Spells).
  - **Collapsed:** compact floating bar in accent styling: `[ 3 ] Items in Vergleichsliste  ⌃`.
  - **Expanded:** scrollable list of collected entries with thumbnail/icon, name, short key stat (`RK 14+GES` / `Grad 3`), reorder buttons (`↑`/`↓`), remove icon (`🗑`), plus footer: `Liste leeren`, primary **`Jetzt vergleichen`** button (enabled when ≥ 2 entries; shows helper hint when only 1 entry), and a compact popout icon button (`↗` open directly as standalone window).
- **Full Geizhals-Style Multi-Column Comparison Matrix (`CompendiumCompareMatrix`):**
  - **Top toolbar:**
    - **`+ Eintrag hinzufügen`**: opens a compact in-place picker with instant search AND a **"Similar entries"** suggestions section (same category/subcategory for Items; same level/school for Spells) to add candidates in 1 click.
    - **`Nur Unterschiede` switch**: hides all rows where every column has the identical value.
    - **Evaluation mode toggle:** `Besser / Schlechter (Grün/Rot)` *(default)* ↔ `Nur Abweichungen (Neutral)`.
    - **`Zu Bereich springen ▾` dropdown**: jumps vertically to section (`Basis`, `Rüstung`, `Waffe & Schaden`, `Eigenschaften`, `Beschreibung` / `Zauberdaten`, `Schaden & Effekt`, `Beschreibung`).
    - **`Als Markdown kopieren`**: copies the entire comparison matrix as a clean Markdown table to clipboard.
    - **In Overlay mode:** **`Als Fenster öffnen`** button pops the comparison out into a standalone window (and closes the overlay so you can keep working in the main window!).
    - **In Popout Window mode:** **`☑ Mit Vergleichsliste synchronisieren`** checkbox (default ON: live-syncs with `⇄` clicks in the main window; turning OFF freezes the window as an independent snapshot!).
  - **Sticky top column headers + fixed left label column:**
    - 2–4 columns flex cleanly across available width; 5+ columns scroll smoothly horizontally (synchronized header + body horizontal scroll + horizontal scrollbar) while the left attribute column stays pinned!
    - Vertical scroll with `GrimoireVerticalScrollbar` + `smoothMouseWheelScroll` keeps column headers pinned at top.
    - **Each column header shows:**
      - `☑ Vergleichsbasis` checkbox/radio (default column 0; clicking any other column switches the baseline live and immediately recalculates all Green/Red colors & deltas!)
      - Reorder `←` / `→`, Remove `×`, and `⋮` menu (`Als Fenster öffnen`, `Bearbeiten`, `Als Markdown kopieren`, plus `Als Entity anlegen` for Items — implemented via generic `ComparisonColumnAction` slots for Character Manager reuse!)
      - Thumbnail image (when present), Name, Subtitle (`Category · Rarity` / `Level · School`), and quick badges.
  - **Smart Section Visibility:**
    - Armor section rows appear only if ≥ 1 compared item has `armorStats`; Weapon section rows appear only if ≥ 1 compared item has `weaponStats`.
  - **Directional Green / Red / Neutral-Gold Evaluation & Deltas (vs. Baseline):**
    - **Better (`CellDiffStatus.BETTER`):** `GrimoireColors.EmeraldSuccess` text/badge + subtle dark-green cell tint (`Color(0xFF1A3324)`).
    - **Worse (`CellDiffStatus.WORSE`):** `GrimoireColors.CrimsonError` text/badge + subtle dark-red cell tint (`Color(0xFF381A1A)`).
    - **Neutral difference (`CellDiffStatus.NEUTRAL_DIFF`):** `LocalCampaignAccent.current.bright` + `SurfaceActive` tint.
    - **Evaluation rules:**
      - *Items:*
        - Damage (`Ø` primary + `Min / Ø / Max` + interactive `DamagePills`): **Higher = Green** (`▲ +7,0 Ø`), plus damage-type diff indicator
        - Versatile Damage (`Ø`): **Higher = Green**
        - Attack Bonus / Magic AC Bonus: **Higher = Green** (`▲ +1`)
        - Armor Class (effective AC): **Higher = Green** (`▲ +2`) — whenever ≥ 1 compared armor has `addsDex = true`, the AC label cell shows a compact **`GES: +2 [-][+]` stepper** (`-2..+10`, default `+2`) and each armor cell displays `14 + GES (max. +2) → RK 16`, comparing live resulting AC!
        - Weapon Range (normal / long): **Higher = Green**
        - Cost / Price (via `worldSettings.currencyMultiplier`): **Lower (cheaper) = Green** (`▼ -40 GM`), higher = Red (`▲ +700 GM`)
        - Weight (in `worldSettings.weightUnit`): **Lower (lighter) = Green** (`▼ -25 lb`), heavier = Red
        - Min Strength required: **Lower / None = Green**
        - Stealth Disadvantage: **No disadvantage = Green**, Disadvantage = Red
        - Attunement required: **No = Green**, Yes = Red
        - Rarity / Category / Subcategory / Magical / Description: **Neutral-Gold diff**
        - Weapon Properties & Tags: **Set-Diff chips** (common muted/normal, extra vs baseline badged `+ Finesse`, missing vs baseline optionally shown dimmed `- Schwer`)
      - *Spells:*
        - Damage / Healing (`Ø` + `DamagePills`): **Higher = Green** (`▲ +14,0 Ø`)
        - Concentration: **No = Green**, Yes = Red
        - Ritual: **Yes = Green**, No = Red
        - Spell Level: **Neutral-Gold diff** with numeric delta (`+2` / `-1`)
        - School / Casting Time / Range / Components / Duration / Attack or Save / Description / Higher Levels: **Neutral-Gold diff**
        - Classes & Tags: **Set-Diff chips**
- **Standalone Comparison Popout Window (`ComparisonPopoutScreen`):**
  - Undecorated `GrimoireWindowFrame` + `GrimoireTitleBar` (`1080.dp × 760.dp`, min `680.dp × 480.dp`), styled with the campaign's `GrimoireTheme(accentColor)` and `LocalWorldSettings`.
  - When `syncWithList = true` (default), adding/removing entries via `⇄` in the main window updates the open Comparison Window in real time! When `syncWithList = false`, the window holds its own editable local copy.

## Not included

- Character-specific equipping / inventory slot mutations (belongs to Character Manager; prepared cleanly via `ComparisonColumnAction` extension points!).
- Persisting comparison lists to disk across app restarts (session-scoped in memory by design, matching Geizhals browser session feel).

## Decisions

- **Clean portability for Character Manager:**
  - `CompendiumComparisonEngine.kt` imports zero Compose / DB / DMM navigation classes.
  - `CompendiumCompareMatrix.kt` accepts `theme: ComparisonTheme = defaultGrimoireComparisonTheme()` and `columnActions: (columnKey: String) -> List<ComparisonColumnAction>` so Character Manager can drop in its own theme and `"Equip"` / `"Prepare"` buttons with zero forks of the matrix layout.
- **Replacing old 2-item `CompendiumCompareDialog.kt`:** Keep old `SpellCompareDialog` / `ItemCompareDialog` functions either removed or cleanly delegating to the new matrix (remove obsolete 2-entry-only check in header since the Floating Dock handles 2..N comparisons much better!).
- **Reactive `CompendiumComparisonStore`:** Using an app-level `object CompendiumComparisonStore` backed by `MutableStateFlow` mirrors `GlobalFileOpener` / `AppSettingsRepository` and makes live sync between the main window and any popout comparison window effortless with zero prop-drilling.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/CompendiumCompareDialog.kt`: existing 2-entry comparison dialog to replace/upgrade
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/SpellDialog.kt` and `ItemDialog.kt`: row/card/detail layouts, multi-select header, context menus
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/DamagePills.kt`: `DamagePills` (with 1-click dice roller)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/WorldSettings.kt`: `currencyMultiplier`, `currencyLabel`, `weightUnit`, `distanceUnit`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/ItemData.kt` and `SpellData.kt`: `ArmorStats`, `WeaponStats`, `ItemCost`, `SpellRecord`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/ItemPopoutScreen.kt` and `SpellPopoutScreen.kt`: standalone popout screen pattern with `GrimoireTitleBar`
- `desktopApp/src/main/kotlin/de/luca/dungeon_master_manager/main.kt`: `openSpellWindows` / `openItemWindows` (lines 200–278)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/App.kt`, `ProjectEditorScreen.kt`, `ProjectLauncherScreen.kt`: popout callback plumbing

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Pure Kotlin `CompendiumComparisonEngine.kt` (Items & Spells matrix, directional Green/Red/Neutral diff, Armor DEX calc, Set-Diff, Similar suggestions, Markdown table export)
  - Change (new file): `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/CompendiumComparisonEngine.kt`
  - Signature or data model:
    ```kotlin
    enum class CompendiumCompareKind { ITEM, SPELL }
    enum class ComparisonEvalMode { BETTER_WORSE, NEUTRAL_DIFF }
    enum class CellDiffStatus { BASELINE, SAME, BETTER, WORSE, NEUTRAL_DIFF }
    enum class SetTokenState { COMMON, ADDED, REMOVED }

    data class SetDiffToken(val label: String, val state: SetTokenState)

    data class ComparisonColumnHeader(
        val key: String,
        val title: String,
        val subtitle: String,
        val badges: List<String>,
        val accentColorHex: String? = null,
        val imageFilePath: String? = null,
        val isGlobal: Boolean = false,
        val isBaseline: Boolean = false,
    )

    data class ComparisonCell(
        val displayText: String,
        val status: CellDiffStatus,
        val deltaText: String? = null,
        val damageProfile: DamageProfile? = null,
        val setDiff: List<SetDiffToken>? = null,
    )

    data class ComparisonRow(
        val id: String,
        val sectionId: String,
        val label: String,
        val cells: List<ComparisonCell>,
        val allIdentical: Boolean,
        val showDexStepper: Boolean = false,
    )

    data class ComparisonMatrix(
        val columns: List<ComparisonColumnHeader>,
        val sections: List<Pair<String, String>>,
        val rows: List<ComparisonRow>,
    )
    ```
    Implement:
    - `fun ArmorStats.effectiveAc(dexModifier: Int): Int`
    - `fun buildItemComparisonMatrix(entries: List<ItemEntry>, baselineKey: String?, worldSettings: WorldSettings, evalMode: ComparisonEvalMode, dexModifier: Int, ...): ComparisonMatrix`
    - `fun buildSpellComparisonMatrix(entries: List<SpellEntry>, baselineKey: String?, worldSettings: WorldSettings, evalMode: ComparisonEvalMode, ...): ComparisonMatrix`
    - `fun suggestSimilarItems(current: List<ItemEntry>, all: List<ItemEntry>, limit: Int = 8): List<ItemEntry>`
    - `fun suggestSimilarSpells(current: List<SpellEntry>, all: List<SpellEntry>, limit: Int = 8): List<SpellEntry>`
    - `fun exportComparisonAsMarkdownTable(matrix: ComparisonMatrix, onlyDifferences: Boolean = false): String`
  - Test (new file): `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/CompendiumComparisonEngineTest.kt`:
    - Compares 3 armors (*Lederrüstung 11+GES*, *Schuppenpanzer 14+GES max+2*, *Kettenpanzer 16*) at `dexModifier = 0` vs `dexModifier = 4`, verifying effective AC & Green/Red statuses update accurately
    - Compares 3 weapons verifying cheaper cost = `BETTER`, higher avg damage = `BETTER`, lighter weight = `BETTER`, extra property `Finesse` = `SetTokenState.ADDED`
    - Verifies switching `baselineKey` from col 0 to col 1 flips `BETTER` <-> `WORSE` and negates deltas
    - Verifies `evalMode = NEUTRAL_DIFF` maps all non-identical cells to `NEUTRAL_DIFF`
    - Verifies `allIdentical` marks identical rows so `onlyDifferences = true` filters them cleanly
    - Verifies armor rows are omitted when comparing only weapons, and weapon rows omitted when comparing only armors
    - Verifies Spell comparison: Concentration `false` = `BETTER`, Ritual `true` = `BETTER`, Level = `NEUTRAL_DIFF` with delta, higher damage avg = `BETTER`
    - Verifies `suggestSimilarItems` / `suggestSimilarSpells` prioritize matching category / level and exclude already-compared entries
    - Verifies `exportComparisonAsMarkdownTable` produces valid GFM table
  - Check: `./check.sh CompendiumComparisonEngineTest`
  - Commit: "Add portable CompendiumComparisonEngine with directional evaluation, DEX AC calc, and Markdown export"

- [x] 2. Reactive `CompendiumComparisonStore` & `ComparisonPopoutRequest`
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/compendium/CompendiumComparisonStore.kt`:
      - `data class CompendiumEntryKey(val isGlobal: Boolean, val id: String)` (`val encoded: String get() = "$isGlobal:$id"`)
      - `data class ComparisonListState(val keys: List<CompendiumEntryKey> = emptyList(), val baselineKey: CompendiumEntryKey? = null, val onlyDifferences: Boolean = false, val evalMode: ComparisonEvalMode = ComparisonEvalMode.BETTER_WORSE, val dexModifier: Int = 2)`
      - `object CompendiumComparisonStore`: manages `StateFlow<ComparisonListState>` keyed by `(projectPath.orEmpty(), CompendiumCompareKind)` with `toggle`, `add`, `remove`, `move(from, to)`, `setBaseline`, `clear`, `setOnlyDifferences`, `setEvalMode`, `setDexModifier`, and `clearForTests()`.
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/ComparisonPopoutRequest.kt`:
      - `data class ComparisonPopoutRequest(val kind: CompendiumCompareKind, val projectPath: String, val isGlobalOnly: Boolean = false, val windowId: String = "${kind.name}:${projectPath}")`
  - Test: extend `CompendiumComparisonEngineTest.kt` for store toggle/reorder/baseline fallback when baseline item is removed.
  - Check: `./check.sh CompendiumComparisonEngineTest`
  - Commit: "Add reactive CompendiumComparisonStore and ComparisonPopoutRequest"

- [x] 3. Add `⇄` compare buttons everywhere & Geizhals-style Floating Compare-Dock (`CompendiumCompareDock.kt`)
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/CompendiumCompareDock.kt`:
      - `data class CompareDockItem(val key: CompendiumEntryKey, val name: String, val subtitle: String, val imageFile: File? = null)`
      - `@Composable fun CompareToggleIconButton(inComparison: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier)` (compact `⇄` badge turning `LocalCampaignAccent.current` when active)
      - `@Composable fun CompendiumCompareDock(items: List<CompareDockItem>, expanded: Boolean, onToggleExpanded: () -> Unit, onMoveUp: (Int) -> Unit, onMoveDown: (Int) -> Unit, onRemove: (CompendiumEntryKey) -> Unit, onClear: () -> Unit, onOpenCompare: () -> Unit, onOpenComparePopout: (() -> Unit)? = null, modifier: Modifier = Modifier)`
    - Wire `CompareToggleIconButton` and `CompendiumCompareDock` (anchored `Alignment.BottomEnd` inside the main content `Box`!) into `SpellDialog.kt` and `ItemDialog.kt` across Split rows, List rows, Grid cards (top-right corner), Detail headers, and right-click context menus.
    - Add all comparison i18n strings (`compareToggle`, `compareListCount`, `clearCompareList`, `compareNow`, `compareAddMinHint`, `addEntryToCompare`, `similarSuggestions`, `onlyDifferences`, `baseline`, `evalBetterWorse`, `evalNeutral`, `jumpToSection`, `copyAsMarkdownTable`, `syncWithCompareList`, `dexModifier`, `openCompareAsWindow`) to `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`.
  - Check: `./check.sh ItemMenuTest`
  - Commit: "Add 1-click compare toggles and Geizhals-style floating Compare Dock"

- [x] 4. Full Multi-Column `CompendiumCompareMatrix` UI (with Sticky Headers, Baseline, DEX Stepper, `+ Add` + Similar Suggestions, & Reusable Theme/Actions)
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/CompendiumCompareMatrix.kt`:
      - `data class ComparisonTheme(val background: Color, val surface: Color, val surfaceCard: Color, val border: Color, val text: Color, val textMuted: Color, val accent: Color, val accentBright: Color, val accentOnPrimary: Color, val betterText: Color, val betterBg: Color, val worseText: Color, val worseBg: Color, val neutralDiffText: Color, val neutralDiffBg: Color)` + `@Composable fun defaultGrimoireComparisonTheme(): ComparisonTheme`
      - `data class ComparisonColumnAction(val label: String, val onClick: () -> Unit)`
      - `@Composable fun CompendiumCompareMatrixContent(...)`:
        - Top toolbar: `+ Add entry` (opens searchable dropdown with **"Similar suggestions"** section!), `Only differences` Switch, `Better/Worse ↔ Neutral` chip toggle, `Jump to section ▾`, `Copy Markdown table`, optional `Open as window` button, optional `☑ Sync with comparison list` checkbox (for popout mode!).
        - Sticky column headers synchronized with horizontal `ScrollState` (2–4 columns share width responsively via `BoxWithConstraints`; 5+ columns use min `220.dp` width with `HorizontalScrollbar`).
        - Vertical `LazyColumn` / scrollable body with `GrimoireVerticalScrollbar` + `smoothMouseWheelScroll` while column headers stay pinned at top and left attribute column stays pinned at left!
        - Baseline checkbox (`☑ Vergleichsbasis`), `←`/`→` reorder, `×` remove, `⋮` actions menu (`columnActions`), thumbnail + title + subtitle.
        - Interactive `GES` stepper (`-` / `+`) rendered inside the Armor Class row label when `row.showDexStepper` is true.
        - Interactive `DamagePills` (1-click dice roller!) + Set-Diff tokens (`+ Finesse`, `- Schwer`) + Green/Red/Neutral cell highlights & delta badges.
    - Replace old 2-column `CompendiumCompareDialog.kt` with `SpellComparisonOverlay` & `ItemComparisonOverlay` wrapping `CompendiumCompareMatrixContent` in `GrimoireModalOverlay` (with `zIndex = 24f`), wired from `SpellDialog` & `ItemDialog` Dock `"Jetzt vergleichen"`.
  - Check: `./check.sh CompendiumComparisonEngineTest`
  - Commit: "Build full multi-column Geizhals-style CompendiumCompareMatrix UI"

- [x] 5. Standalone `ComparisonPopoutScreen` window with Live Sync + full UI tests
  - Change:
    - New file `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/ComparisonPopoutScreen.kt`:
      - Uses `GrimoireTitleBar`, `rememberItemViewModel` / `rememberSpellViewModel`, loads campaign `WorldSettings` (from `ProjectRepository.loadProjectConfig` when `projectPath` is non-blank, otherwise global default) so it applies the campaign's accent color & currencies/units!
      - Supports **`syncWithList: Boolean`** (default `true`): when `true`, observes `CompendiumComparisonStore.stateFor(projectPath, kind)` live (so clicking `⇄` in the main window immediately adds/removes columns in the popout window!); when `false`, detaches to a local editable copy of `ComparisonListState`.
      - Supports `onOpenItemPopout`, `onOpenSpellPopout`, inline Edit dialog, and `+ Add entry` right inside the standalone window!
    - Wire `openComparisonWindows` in `desktopApp/src/main/kotlin/de/luca/dungeon_master_manager/main.kt` (default `1080.dp × 760.dp`, min `680.dp × 480.dp`, deduplicate + `focusTrigger`), pass `onOpenComparisonPopout` through `App.kt`, `ProjectEditorScreen.kt`, `ProjectLauncherScreen.kt`, `SpellDialog.kt`, `ItemDialog.kt`.
    - New test file `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/GeizhalsComparisonTest.kt`:
      - UI test via `UiDriver`: clicks `⇄` on 3 items in `ItemManagerDialog` across two different search terms, verifies Floating Dock shows `3`, expands dock, clicks `Jetzt vergleichen`
      - Verifies all 3 items appear as columns, switches `Vergleichsbasis` to column 2, toggles `Nur Unterschiede`, steps `GES` modifier `+`, and verifies effective AC updates
      - Tests `ComparisonPopoutScreen` live sync: while popout is rendered, calls `CompendiumComparisonStore.toggle(...)` to add a 4th item and asserts the 4th column appears live; turns off `"Mit Vergleichsliste synchronisieren"`, adds a 5th item to the store, and asserts the detached popout does NOT change!
  - Check: `./check.sh GeizhalsComparisonTest`
  - Commit: "Add live-synced ComparisonPopoutScreen window and end-to-end comparison UI tests"

## Risks

- Synchronizing horizontal scroll between sticky column headers and the vertically scrolling attribute rows must share the exact same `ScrollState` (`rememberScrollState()`) and identical column widths (computed from `BoxWithConstraints` `maxWidth`, e.g. `colWidth = maxOf(220.dp, (availableWidth - labelColWidth) / columnCount)`) so headers and cells NEVER drift out of alignment!
- In `SpellDialog` and `ItemDialog`, add bottom padding (`padding(bottom = 52.dp)`) to the list/grid/detail scroll areas whenever the Floating Compare-Dock is visible so the last row is never hidden behind the dock.
- Ensure `CompendiumComparisonStore.clearForTests()` is called in `@AfterTest` of tests so comparison state never leaks between test cases.

## Done when

- [x] `./check.sh` passes
- [x] Every Spell & Item row/card/detail has a `⇄` toggle and the Floating Compare-Dock appears bottom-right with reorder, clear, open overlay, and open standalone window actions
- [x] Multi-column Comparison Matrix supports 2..N items/spells, sticky headers, selectable `Vergleichsbasis`, Green/Red/Neutral diff highlighting with deltas, live Armor `GES` stepper, Set-Diff chips, `Nur Unterschiede`, `+ Add entry` with similar suggestions, and Markdown table export
- [x] Clicking `"Als Fenster öffnen"` pops the comparison into its own window with live two-way sync (`Mit Vergleichsliste synchronisieren`) so you can compare while browsing/editing in the main window
- [ ] Click through by the user: add 3–4 armors/weapons via `⇄` across searches, expand the floating dock, pop out the comparison as a separate window, add another item via `⇄` in the main window and watch it appear live, switch `Vergleichsbasis`, adjust the `GES` stepper, toggle `Nur Unterschiede`, and copy the Markdown table
