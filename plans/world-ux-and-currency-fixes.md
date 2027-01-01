# World Settings UX, Live Accent Color & Full Currency Editor

Status: planned
Branch: feat/world-ux-and-currency-fixes
Other app: not affected

## Goal

Fix the two functional gaps discovered after World Customization — make the campaign accent color actually update the UI live across the entire editor and compendiums, and turn the read-only Currencies view (plus Spell Schools, Item Categories, Rarities, Damage Types, and Weapon Properties) in `CampaignWorldSettingsDialog` into a full interactive editor with conversion rates and a live currency calculator. At the same time, move the `⚙ World` button out of the cramped 3-button sidebar bottom row into the topbar beside the campaign name, restore true floating-overlay transparency and depth to `GrimoireModalOverlay`, and switch right-click quick-copy to Markdown by default.

## Behavior

- **Topbar World Settings button & clean 2×2 sidebar:**
  - Move `⚙ World` out of row 2 of `EditorSidebar` (restoring balanced 2×2 buttons: `✦ Spells | 🛡 Items` above `❖ Entities | ⚔ Start Fight` with zero text truncation).
  - Add a compact icon button (`Icons.Default.Settings` or `⚙`, `24.dp`, with tooltip / `contentDescription = strings.world.dialogTitle`) directly next to the campaign name in `EditorUnifiedTopBar` (`[⚜] [← Campaigns] | [CampaignName] [⚙] [<]`), always reachable even when the sidebar is collapsed.
  - Also register `cmd_open_world_settings` in `UniversalSearchService` (`>` command mode) so `Ctrl+F` -> `> welt` / `> world` opens it immediately.
- **True floating overlay transparency & depth:**
  - Change `GrimoireModalOverlay` default scrim from opaque-feeling `GrimoireColors.Background.copy(alpha = 0.68f)` to `Color.Black.copy(alpha = 0.44f)` so the underlying map/notes/sidebar clearly shine through.
  - Add `shadow(24.dp, RoundedCornerShape(10.dp))` and a crisp `140ms` fade + `0.97f -> 1f` scale entrance animation (skipped in battery saver mode).
  - Size top-level compendium overlays (`SpellDialog`, `ItemDialog`, `CampaignWorldSettingsDialog`) to `fillMaxWidth(0.88f).fillMaxHeight(0.88f)` (matching `EntityDialog` at `0.85f`) so clear margin reveals the backdrop around all four edges.
- **Markdown as default quick-copy format:**
  - Right-click context menus in `SpellDialog` and `ItemDialog` copy formatted **Markdown** (`TextExportFormat.MARKDOWN`, label `"Copy as Markdown"` / `"Als Markdown kopieren"`) instead of Discord.
  - Default selected text format in `CompendiumExportDialog` changes to `TextExportFormat.MARKDOWN`.
- **Live Campaign Accent Color across the entire UI:**
  - Wrap `ProjectEditorScreen` in `GrimoireTheme(accentColor = parsedAccentColor)` (not only `CompositionLocalProvider(LocalCampaignAccent)`), AND add `onPrimary: Color` to `CampaignAccentPalette` (dark text when `primary.luminance() > 0.36f`, crisp light text otherwise) so primary button text always has high contrast.
  - Read `LocalCampaignAccent.current` (instead of hardcoded `GrimoireColors.GoldPrimary` / `GoldBright` / `GoldContainer` / `BorderGold`) across:
    - `EditorUnifiedTopBar` (`⚜`, campaign name, `⚙` world button, active explorer chevron, active `TabItem` border/indicator)
    - `ProjectEditorScreen` (`SidebarButton`, explorer header `+`/`📁+`, search hover border)
    - `GrimoireComponents` (`GrimoireDivider` diamond `◆`, `GrimoireCard` default hover border) & `GrimoireScrollbars` (hover thumb)
    - `SpellDialog`, `ItemDialog`, `EntityDialog`, `CompendiumFilterUi`, `CompendiumExportDialog`, `CompendiumImportDialog`, `FileSearchOverlay`, `SpellEditorDialog`, `ItemEditorDialog`
    - `CampaignWorldSettingsDialog` itself: wrap its body in `GrimoireTheme(accentColor = draftAccentColor)` so changing the color shows a **live instant preview** inside the dialog even before clicking Save!
- **Full Currency & Conversion Editor + Complete World Settings Editing:**
  - Add a dedicated **Currencies & Units** tab in `CampaignWorldSettingsDialog` featuring:
    - **1-click Currency Presets** (independent of the whole world preset): *D&D 5e (CP/SP/EP/GP/PP)*, *Decimal Fantasy (100 CP = 1 SP, 100 SP = 1 GP)*, *DSA (Dukaten/Silbertaler/Heller/Kreuzer)*, *Single Currency (€$ / Credits)*.
    - **Editable Currency List** (add, inline edit `Name` & `Short Symbol`, reorder `↑`/`↓`, delete guarded so ≥ 1 currency remains):
      - **Base currency (1×)** radio selector (automatically normalizes all other multipliers relative to the chosen base).
      - **Conversion rate input mode toggle:**
        - *Relative to previous smaller unit* (e.g. `1 Silber = [10] Kupfer`, `1 Gold = [10] Silber`, `1 Platin = [10] Gold`) — default, super intuitive!
        - *Direct multiplier to base unit* (e.g. `×100`).
      - **Default currency** star selector (used as default in new items) + **Allow decimals** checkbox per currency.
    - **Live Conversion Chain & Interactive Calculator:** displays e.g. `1 PM = 10 GM = 100 SM = 1.000 KM` plus a compact `[Amount] [From Currency ▾] → ...` live converter right below so the DM can verify their rates immediately.
    - Optional **"Auto-normalize display"** checkbox (default `false`, opt-in: e.g. formats `150 KM` as `1 GM, 5 SM` when enabled).
    - Weight & Distance unit inputs (`lb`/`kg`, `m`/`ft`) live right in the same tab.
  - Close all remaining inline-edit gaps in `CampaignWorldSettingsDialog`:
    - **Damage Types:** edit existing name, glyph, and color (`colorElement`) inline.
    - **Spells:** edit school name, color (`colorElement`), delete custom schools, edit `zeroLevelLabel` and `defaultClasses`.
    - **Items:** add/edit/recolor/delete Item Categories (with `defaultHasWeaponStats` / `defaultHasArmorStats` toggles), add/edit/recolor/reorder/delete **Item Rarities**, and add/remove **Weapon Properties**.
  - Wire `LocalWorldSettings.current` fully into `ItemEditorDialog.kt`, `ItemDialog.kt`, and `SpellEditorDialog.kt` so custom currencies, categories, rarities, weapon properties, schools, and units actually drive every dropdown and display!

## Not included

- The Geizhals-inspired comparison dock, multi-column matrix, and popout comparison window (covered in `plans/geizhals-comparison.md`).

## Decisions

- **Backward-compatible `WorldSettings` additions:** `defaultCurrencyId: String? = null` and `normalizeCurrencyDisplay: Boolean = false` have defaults, so all existing `.project` and `settings.json` files load unchanged.
- **Keeping `GrimoireColors.Gold*` tokens intact:** Do NOT rename or mutate `GrimoireColors` constants (some neutral/launcher surfaces and tests still expect default gold when no campaign is open); instead, campaign-scoped components read `val accent = LocalCampaignAccent.current`, which defaults to `CampaignAccentPalette.DefaultGold` when unset!
- **Currency relative-vs-direct math:** Internally `CurrencyDef.baseUnitMultiplier: Double` remains the single source of truth (sorted ascending by multiplier for chain display); relative mode simply computes `multiplier = previous.baseUnitMultiplier * stepFactor` on edit so storage stays flat, clean, and bug-free.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/theme/GrimoireTheme.kt`: `CampaignAccentPalette`, `LocalCampaignAccent`, `GrimoireTheme`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/theme/GrimoireComponents.kt`: `GrimoireDivider`, `GrimoireCard`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/GrimoireOverlay.kt`: `GrimoireModalOverlay`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/GrimoireScrollbars.kt`: `grimoireScrollbarStyle`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/components/EditorUnifiedTopBar.kt`: `EditorUnifiedTopBar` (lines 86–150)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/ProjectEditorScreen.kt`: `LocalCampaignAccent` provider (lines 348–355), `EditorSidebar` bottom buttons (lines 1428–1447), `SidebarButton`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/WorldSettings.kt`: `CurrencyDef`, `WorldSettings`, `WorldPresets`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/CampaignWorldSettingsDialog.kt`: full dialog (lines 1–605)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/ItemEditorDialog.kt`: hardcoded `ItemCategory.entries`, `ItemRarity.entries`, `ItemCurrency.entries` (lines 180–315)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/ui/compendium/SpellDialog.kt`, `ItemDialog.kt`, `CompendiumFilterUi.kt`, `CompendiumExportDialog.kt`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/UniversalSearchService.kt`: `searchCommands`

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Move `⚙ World` into `EditorUnifiedTopBar`, restore transparent floating overlays, and default quick-copy to Markdown
  - Change:
    - `EditorUnifiedTopBar.kt`: add optional `onOpenWorldSettings: (() -> Unit)? = null`; render a `24.dp` icon button (`Icons.Default.Settings` or `⚙`) right next to `projectName` before `onToggleExplorer`, with `contentDescription = strings.world.dialogTitle`.
    - `ProjectEditorScreen.kt`: pass `onOpenWorldSettings = { showWorldSettingsDialog = true }` to `EditorUnifiedTopBar`; remove `SidebarButton("⚙ ...")` from `EditorSidebar` row 2 so bottom buttons are clean 2×2 (`Spells | Items`, `Entities | Start Fight`); wire `cmd_open_world_settings` in `UniversalSearchService.kt` + `ProjectEditorScreen.kt`.
    - `GrimoireOverlay.kt`: default `scrimAlpha = 0.44f` using `Color.Black.copy(alpha = scrimAlpha)`, add subtle `140ms` fade + `0.97f -> 1f` scale entrance (skipped in battery saver mode), and drop shadow on overlay card. Update `SpellDialog.kt`, `ItemDialog.kt`, `CampaignWorldSettingsDialog.kt` container modifiers from `0.94f/0.95f` to `fillMaxWidth(0.88f).fillMaxHeight(0.88f)` + `shadow(24.dp, RoundedCornerShape(10.dp))`.
    - `SpellDialog.kt`, `ItemDialog.kt`: switch right-click quick-copy to `TextExportFormat.MARKDOWN` (i18n label `copyAsMarkdown`).
    - `CompendiumExportDialog.kt`: change initial `textFormat` to `TextExportFormat.MARKDOWN`.
    - Update `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt` (`copyAsMarkdown`, `cmdOpenWorldSettings`).
  - Check: `./check.sh OverlayAndUxPolishTest`
  - Commit: "Move World Settings to topbar, restore overlay transparency, and default quick-copy to Markdown"

- [x] 2. Wire `LocalCampaignAccent` and `GrimoireTheme(accentColor)` live across campaign UI
  - Change:
    - `GrimoireTheme.kt`: add `val onPrimary: Color` to `CampaignAccentPalette` (`if (primary.luminance() > 0.36f) GrimoireColors.Background else Color.White`, with `DefaultGold.onPrimary = GrimoireColors.Background`), and set `onPrimary = accentPalette.onPrimary` in `GrimoireTheme`.
    - `ProjectEditorScreen.kt`: wrap campaign editor content in `GrimoireTheme(accentColor = parsedAccentColor)` alongside `LocalWorldSettings`.
    - Replace hardcoded `GrimoireColors.GoldPrimary` / `GoldBright` / `GoldContainer` / `BorderGold` / `OnGoldContainer` with `val accent = LocalCampaignAccent.current` in:
      - `EditorUnifiedTopBar.kt` (emblem, campaign name, world button hover/tint, explorer icon) & `TabItem` (active indicator/text)
      - `ProjectEditorScreen.kt` (`SidebarButton`, explorer header `+`/`📁+`, search hover)
      - `GrimoireComponents.kt` (`GrimoireDivider` diamond, `GrimoireCard` default hover border) & `GrimoireScrollbars.kt` (hover thumb)
      - `CompendiumFilterUi.kt`, `SpellDialog.kt`, `ItemDialog.kt`, `SpellEditorDialog.kt`, `ItemEditorDialog.kt`, `EntityDialog.kt`, `CompendiumExportDialog.kt`, `CompendiumImportDialog.kt`, `FileSearchOverlay.kt`
      - `CampaignWorldSettingsDialog.kt`: wrap its dialog surface in `GrimoireTheme(accentColor = draft.accentColorHex?.let(::parseHexColor))` so selecting any swatch or Hex color previews the accent **live** immediately!
  - Test: extend `WorldSettingsTest.kt` to test `CampaignAccentPalette.fromColor` `onPrimary` contrast for `#00D4FF`, `#1A1A40`, `#C69B4C`, `#FFFFFF`, `#000000`.
  - Check: `./check.sh WorldSettingsTest`
  - Commit: "Apply CampaignAccentPalette live across topbar, sidebar, dialogs, and compendiums"

- [x] 3. Add Currency & Conversion logic to `WorldSettings.kt` and build the Currency & Conversion Editor tab
  - Change:
    - `WorldSettings.kt`:
      - Add `val defaultCurrencyId: String? = null` and `val normalizeCurrencyDisplay: Boolean = false` to `WorldSettings`.
      - Add helpers:
        - `fun resolvedDefaultCurrencyId(): String`
        - `fun convertCurrency(amount: Double, fromId: String, toId: String): Double`
        - `fun formatConversionChain(locale: Locale = Locale.GERMAN): String`
        - `fun normalizeCost(cost: ItemCost): ItemCost` (greedily breaks `totalBaseUnits` down into largest-to-smallest configured currencies when `normalizeCurrencyDisplay` is enabled).
      - Add `object CurrencyPresets` (`DND_5E`, `DECIMAL_FANTASY`, `DSA`, `SINGLE_EURODOLLAR`).
    - `CampaignWorldSettingsDialog.kt`:
      - Add dedicated `WorldSettingsTab.CURRENCIES` ("Währungen & Einheiten" / "Currencies & Units") tab:
        - 1-click Currency Preset menu
        - Editable rows for every currency: Name, Short Label/Symbol, Base (`1×`) radio, Conversion Rate field with mode toggle (*Relative to next smaller unit* vs *Factor to Base*), Default currency star, Allow decimals checkbox, Move `↑`/`↓`, Delete (disabled if `currencies.size <= 1`), plus `+ Add currency` button
        - Live Conversion Chain preview (`1 PM = 10 GM = 100 SM = 1.000 KM`) + interactive test converter (`[10] [Gold ▾] → ...`)
        - `Auto-normalize cost display` toggle + Weight & Distance unit inputs (`lb`/`kg`, `m`/`ft`).
    - Add i18n strings to `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`.
  - Test: extend `WorldSettingsTest.kt` for `convertCurrency`, `formatConversionChain`, `normalizeCost`, and backward-compatible JSON loading without `defaultCurrencyId`/`normalizeCurrencyDisplay`.
  - Check: `./check.sh WorldSettingsTest`
  - Commit: "Add editable Currencies, conversion rates, presets, and live converter to World Settings"

- [x] 4. Complete inline editing in `CampaignWorldSettingsDialog` & wire `LocalWorldSettings` into Item/Spell editors
  - Change:
    - `CampaignWorldSettingsDialog.kt`:
      - **Damage Types tab:** allow inline editing of name, glyph, and color (`colorElement`) for every row.
      - **Spells tab:** allow inline editing of school name & color (`colorElement`), deleting custom schools, editing `zeroLevelLabel`, and adding/removing `defaultClasses`.
      - **Items tab:** allow adding, inline renaming, icon & color (`colorElement`) editing, `defaultHasWeaponStats`/`defaultHasArmorStats` toggles, and deleting custom Item Categories; add full **Item Rarities** editor (add, rename, color via `colorElement`, reorder, delete custom) and **Weapon Properties** chip editor (add/remove suggestions).
    - `ItemEditorDialog.kt` & `ItemDialog.kt`:
      - Replace hardcoded `ItemCategory.entries`, `ItemRarity.entries`, and `ItemCurrency.entries` with `LocalWorldSettings.current.activeItemCategories()`, `activeItemRarities()`, and `currencies`!
      - Respect `currency.allowDecimals` when filtering cost input, use `worldSettings.resolvedDefaultCurrencyId()` for new items, display `worldSettings.weightUnit` instead of hardcoded `"lb"`, and pass `worldSettings.currencyMultiplier` / `worldSettings.currencyLabel` into `ItemCost.format` & `ItemCost.totalBaseUnits` & price filter!
    - `SpellEditorDialog.kt` & `SpellDialog.kt`: ensure schools, custom menu label, min/max level range, and class suggestions all come cleanly from `LocalWorldSettings.current`.
  - Check: `./check.sh ItemMenuTest`
  - Commit: "Complete inline World Settings editors and wire custom currencies/categories/rarities into Item & Spell dialogs"

- [x] 5. End-to-end UI tests for Topbar World button, Accent preview, Currency editor & Markdown default
  - Change (new file): `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/WorldUxAndCurrencyFixesTest.kt`
  - Test:
    - UI test via `UiDriver` opening `CampaignWorldSettingsDialog`, switching to `Currencies & Units` tab, adding a currency `"Taler"` (`"TL"`, multiplier `25`), verifying conversion chain updates, saving, and verifying `"TL"` appears in `ItemEditorDialog` currency dropdown
    - UI test verifying `CompendiumExportDialog` defaults to Markdown and right-click quick-copy outputs Markdown (`## ...`)
    - UI test verifying `CampaignWorldSettingsDialog` live accent switch applies without crashing and `EditorUnifiedTopBar` invokes `onOpenWorldSettings`
  - Check: `./check.sh WorldUxAndCurrencyFixesTest`
  - Commit: "Add UI tests for topbar World Settings, live accent, currency editor, and Markdown quick-copy"

## Risks

- When converting relative currency factors (`1 Gold = 10 Silber`) to `baseUnitMultiplier`, guard against `0` or negative inputs (clamp to `>= 0.0001` or reject invalid input inline) so division-by-zero can never happen in `convertCurrency`.
- When updating `GrimoireColors.Gold*` references to `LocalCampaignAccent.current`, keep semantic status colors (`EmeraldSuccess`, `CrimsonError`, school/rarity/damage colors) unchanged so they never lose meaning on non-gold themes!

## Done when

- [x] `./check.sh` passes
- [x] `⚙` World button sits cleanly beside the campaign name in `EditorUnifiedTopBar` and sidebar bottom is symmetric 2×2 with full labels
- [x] Overlays show a clearly semi-transparent backdrop (`0.44f`) with drop shadow and entrance animation
- [x] Changing Campaign Accent Color (presets or Hex/HSV picker) immediately tints the live campaign UI and previews inside World Settings
- [x] Currencies, conversion rates, presets, live converter, plus Damage Types, Spell Schools, Item Categories, Rarities & Weapon Properties are all fully editable and reflected in Item/Spell editors
- [x] Right-click quick-copy exports Markdown by default
- [ ] Click through by the user: click `⚙` beside the campaign name, switch accent color to Cyan `#00D4FF` and verify topbar/sidebar/dialogs update live, add a custom currency & test conversion, create an item with that currency, and verify overlays show the map/editor transparently behind them
