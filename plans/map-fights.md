# Planned fights on the map

Status: planned
Branch: `map-fights`, created from `fight-exchange` (the prepared encounters exist only there)
Other app: not affected. `Exchange.kt` stays as it is.

## Goal

Prepared encounters can be placed on maps as markers. A click on such a marker opens the fight dialog with that encounter loaded, ready to start. The marker list of a map shows its fights and the ones that are not placed yet, and the fight dialog shows for every prepared encounter on which maps it is.

## Behavior

**On the map**
- A fight marker uses the new icon `fight.svg` and has the name of the encounter as its label.
- Left click, or a click on its hover card: opens the fight dialog with the encounter loaded. The characters are preselected as always, the user then clicks "Start fight".
- Hover card: name, who fights ("2 × Goblin, Boss"), the notes of the encounter, "Click to open".
- Right click: "Edit", "Delete" as before, plus "Open fight".
- Right click on empty space or "Add Pin" opens the marker dialog as before. It gets a checkbox "Planned fight" with a searchable selection of the encounters.
- Players never see fight markers: they are missing in the player preview, no matter what else is set.

**Marker list of the map (sidebar)**
- New filter "Fights" and a group "Fights" with the fights on this map.
- Below it the section "Not on this map" with all other prepared encounters. "Place" starts the existing "Click Map to Place" mode, and the click on the map creates the marker without another dialog.
- "Plan a fight" opens the empty fight dialog. It is shown at the end of the section "Not on this map", also if there are no encounters yet.

**Fight dialog**
- Each prepared encounter has a button "📍 <map name>" for each marker of it. A click closes the dialog, opens the map and zooms to the marker.

**Edge cases**
- Encounter deleted: its markers stay. The hover card says "This fight no longer exists." and a left click opens the marker dialog, to choose another fight or delete the marker. Saving an encounter under the old name connects the marker again.
- `.encounters.json` damaged: the list is empty, the markers stay.
- Old maps load unchanged. An older app version shows fight markers as normal pins with the right name.

## Not included

- No second list or new button in the explorer sidebar. The fight dialog is already the list for the whole campaign.
- No starting without the fight dialog, because who is there that evening is chosen in it.
- No renaming of encounters, no moving of markers, no "already fought" state. See "Ideas".

## Decisions

- The marker is linked by the name of the encounter. Names are already unique (`PreparedEncounters.save` replaces the same name) and there is no renaming. IDs would need a change of `.encounters.json` without a benefit.
- The name is stored in the existing field `title`, so label, sorting and search work without changes. The new field is only `isFight`.
- Markers of missing encounters are never removed automatically. Otherwise a damaged `.encounters.json` would empty the maps.
- All users of one campaign share one `PreparedEncounters` object. Two objects would overwrite each other's changes with old lists.

## Read first

All paths are below `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/`.

- `data/PreparedEncounters.kt`: complete, 107 lines
- `data/MapData.kt`: `MapMarker`
- `ui/StartFightDialog.kt`: `StartFightDialog`, `FightDraft.load`, `EncounterRow`
- `ui/map/MapMarkersCanvas.kt`: search for `onOpenEntityPopout` (click, context menu)
- `ui/MapViewer.kt`: search for `addPinMode`, `showMarkerDialog`, `activeHoverMarker`, `MapMarkerDialog`
- `ui/map/MapMarkerSidebar.kt`: search for `PINS`, `groupedByCategory`, `isHidden`
- `ui/ProjectEditorScreen.kt`: search for `showFightDialog`, `StandaloneFileEditorWindow`
- `PlayerMarkerCardTest` (tests): how a map is opened and clicked in a test

## Texts

Add each text in the step that uses it: `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`.

| Name | English | German | Step |
|---|---|---|---|
| `fight.encounterGone` | This fight no longer exists. | Diesen Kampf gibt es nicht mehr. | 2 |
| `fight.open` | Open fight | Kampf öffnen | 3 |
| `map.plannedFight` | Planned fight | Geplanter Kampf | 4 |
| `map.searchFight` | Search fight... | Kampf suchen... | 4 |
| `map.fights` | Fights | Kämpfe | 5 |
| `map.notOnThisMap` | Not on this map | Nicht auf dieser Karte | 5 |
| `map.place` | Place | Platzieren | 5 |
| `map.planFight` | Plan a fight | Kampf planen | 5 |

## Steps

Each step compiles, is tested and gets its own commit.

- [ ] 1. Data: shared encounters, fight markers, finding them
  - Change: `data/MapData.kt`, `MapMarker`: add as last field
    `val isFight: Boolean = false // title is the name of a PreparedEncounter`
  - Change: `data/PreparedEncounters.kt`:
    - In the companion object (no longer private, but its current members become private): `fun of(projectPath: String): PreparedEncounters`, which returns the same object for the same path (`ConcurrentHashMap`, `getOrPut`). The constructor stays public for the tests.
    - `load()` is now also called while `all` is already filled. It must not replace a change made while it was reading: count up `private var changes = 0` in `change()`, remember the number before reading in `load()`, and assign `all` only if it is still the same.
    - `val PreparedEncounter.memberText: String` (top level): move the `joinToString` expression from `EncounterRow` here and use it there.
  - Change: `ui/map/FogMask.kt`, `playerVisibleMarkers`: leave out markers with `isFight`.
  - New: `data/FightMarkers.kt`
    ```kotlin
    data class FightMarker(val encounterName: String, val mapPath: String, val markerId: String)
    suspend fun findFightMarkers(projectPath: String): List<FightMarker>
    ```
    Runs on `Dispatchers.IO`. Walk through the folder like `EntityViewModel.deleteMarkersForEntity` (skip folders and files that start with "."), but read each map with `DocumentSaver.read`, which contains unsaved edits. Do not flush and do not write. Parse with `Json { ignoreUnknownKeys = true }`. Skip blank maps and maps that throw `IOException` or `IllegalArgumentException`: the map itself reports that when it is opened. Sort by file name, ignoring case.
  - Test: new `FightMarkersTest`
    - Map JSON without `isFight` loads with `isFight == false`.
    - `findFightMarkers`: a project with `Maps/b.map` (fight "Ambush" and a normal pin "Ambush"), `Maps/a.map` (fight "Boss"), a damaged `c.map`, a blank `d.map` and a fight in `.hidden/e.map` returns exactly Boss (a.map), Ambush (b.map), in this order.
    - A map changed with `DocumentSaver.schedule` and not written yet is found with its new content.
    - `PreparedEncounters.of(path)` returns the same object twice, and another one for another path.
    - Two calls in a row, `save` then `load`, keep the saved encounter.
  - Test: `MapFogTest.playersOnlySeeRevealedAndVisibleMarkers`: add `MapMarker("fight", 0.5f, 0.5f, false, isFight = true)`. The expected results stay the same.
  - Check: `./check.sh FightMarkersTest MapFogTest StartFightTest`
  - Commit: "Prepare map markers for fights"

- [ ] 2. The fight dialog opens with an encounter and shows its maps
  - Change: `ui/StartFightDialog.kt`, `StartFightDialog`: two new parameters at the end, so existing calls keep working:
    `initialEncounter: String? = null, onShowMarker: ((FightMarker) -> Unit)? = null`
    - Use `PreparedEncounters.of(projectPath)` instead of the constructor.
    - After `prepared.load()` in the same `LaunchedEffect`: if `initialEncounter` is set, load that encounter the way `onLoad` of `EncounterRow` does, including the warning about missing entities (move this into a local function used by both). If it does not exist: `NotificationCenter.warning(strings.fight.encounterGone)`.
    - If `onShowMarker` is set, load `findFightMarkers(projectPath)` once with `produceState`.
    - `EncounterRow`: new parameters `markers: List<FightMarker>, onShowMarker: (FightMarker) -> Unit`. Below the members a `FlowRow` with one `ToolbarButton("📍 ${File(it.mapPath).nameWithoutExtension}")` per marker. No row if there are none.
  - Change: `ui/ProjectEditorScreen.kt`:
    - Move the existing `StartFightDialog(...)` call into a private composable `ProjectFightDialog(...)` with the parameters it needs, plus `initialEncounter`, `onShowMarker` and `scope: CoroutineScope`. Step 3 uses it a second time.
    - **Pass `coroutineScope` of `ProjectEditorScreen` as `scope`.** A `rememberCoroutineScope()` inside the new composable is cancelled as soon as the dialog closes, and the fight would never be sent.
    - `onShowMarker`: close the dialog, then `viewModel.openMapAtMarker(marker.mapPath, marker.markerId)`.
  - Test: `StartFightTest`
    - `initialEncounter = "Ambush"` with 3 goblins and one character: "4 fighters" is shown without a click, and "Start fight" starts exactly these.
    - `initialEncounter = "Gone"`: the notification "This fight no longer exists." appears and the dialog is usable ("1 fighter").
    - A map `cave.map` with a marker for "Ambush": a click on "📍 cave" calls `onShowMarker` with the right marker ID.
  - Check: `./check.sh StartFightTest`
  - Commit: "Show the maps of prepared encounters in the fight dialog"

- [ ] 3. Fight markers on the map open the fight
  - Change: `data/DefaultMarkerIcons.kt`: add `fight.svg` at the end of `ICONS` with exactly this content:
    ```xml
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100">
        <circle cx="50" cy="50" r="46" fill="#991B1B" stroke="#0F172A" stroke-width="4"/>
        <g stroke="#0F172A" stroke-width="3" stroke-linejoin="round">
            <g transform="rotate(45 50 50)">
                <path d="M45,64 L45,20 L50,10 L55,20 L55,64 Z" fill="#E2E8F0"/>
                <rect x="36" y="64" width="28" height="7" rx="2" fill="#FBBF24"/>
                <rect x="46" y="71" width="8" height="16" rx="2" fill="#78350F"/>
            </g>
            <g transform="rotate(-45 50 50)">
                <path d="M45,64 L45,20 L50,10 L55,20 L55,64 Z" fill="#E2E8F0"/>
                <rect x="36" y="64" width="28" height="7" rx="2" fill="#FBBF24"/>
                <rect x="46" y="71" width="8" height="16" rx="2" fill="#78350F"/>
            </g>
        </g>
    </svg>
    ```
    and `const val FIGHT_ICON = "fight.svg"` in the object.
  - Change: `ui/map/MapMarkersCanvas.kt`, `MapMarkersCanvas`: new parameter `onOpenFight: (MapMarker) -> Unit = {}`. The left click calls it for `isFight` (before the check for entities). Context menu: "Open fight" for `isFight`, like the existing `strings.map.openEntity`.
  - Change: `ui/MapViewer.kt`, `MapViewer`: new parameter at the end `onOpenFight: (encounterName: String?) -> Unit = {}`. Null means an empty dialog (used in step 5).
    - `val encounters = remember(projectPath) { PreparedEncounters.of(projectPath) }` and load it in a `LaunchedEffect`. Both must be above the first `return` of the composable, next to `viewModel`.
    - Local function `openFight(marker: MapMarker)`: if `encounters.all` is loaded and has no encounter named `marker.title`, set `showMarkerDialog = marker`, otherwise `onOpenFight(marker.title)`. Use it for the canvas and the click on the hover card.
    - Hover card, branch "STANDALONE MARKER": for `isFight` show `memberText` and below it the notes of the encounter in place of the marker notes, or `strings.fight.encounterGone`. The last line is then `strings.common.clickToOpen`.
  - Change: `ui/ContentArea.kt`, `ContentArea`: pass on `onOpenFight: (String?) -> Unit = {}`.
  - Change: `ui/ProjectEditorScreen.kt`:
    - Main window: remember the encounter name next to `showFightDialog`. The sidebar button and `cmd_start_fight` must reset it to null, or they open the last fight again.
    - `StandaloneFileEditorWindow`: new parameter `fightDialog: @Composable (encounterName: String?, onDismiss: () -> Unit) -> Unit = { _, _ -> }`. It keeps its own "is open" state and shows the dialog itself. Otherwise the dialog of a map in its own window would open in the main window behind it. The caller fills it with `ProjectFightDialog`.
  - Test: new `MapFightTest`. Copy the setup and helpers of `PlayerMarkerCardTest` (the click has to send `buttons`, or the canvas ignores it), without switching to the preview, and use `boundsInWindow` instead of `boundsInRoot`, because dialogs are involved. Save the encounter "Ambush" (2 goblins, notes "Trap") and place fight markers for "Ambush" at 0.5/0.5 (= pixel 600/400) and "Gone" at 0.25/0.5 (= pixel 384/400).
    - Click on "Ambush": `onOpenFight` gets "Ambush".
    - Click on "Gone": `onOpenFight` is not called and "Save Marker" is shown.
    - Moving the pointer onto "Ambush" shows "2 × Goblin" and "Trap".
    - In the player preview (Ctrl+P), a click on "Ambush" opens nothing.
    - After all of this, the map content is unchanged: both markers still exist.
  - Test: `MarkerIconCacheTest`: `rasterizeSvg` of `fight.svg` is not null.
  - Check: `./check.sh MapFightTest MarkerIconCacheTest PlayerMarkerCardTest`
  - Commit: "Open planned fights from the map"

- [ ] 4. Choose a planned fight in the marker dialog
  - Change: `ui/MapViewer.kt`, `MapMarkerDialog`: new parameter `encounters: List<PreparedEncounter>`.
    - Checkbox `strings.map.plannedFight` after "Link to Entity". The two exclude each other: ticking one unticks the other. Use a `FlowRow` for the checkboxes, each together with its text in a `Row`, because three do not fit in one line in German.
    - Ticked: a text field with a dropdown in place of title and notes. Copy the block for `entitySearch`, with `strings.map.searchFight`. An existing marker starts with its `title` selected, even if that encounter is gone.
    - Ticked: no "Hidden" checkbox and no color selection. If no icon was chosen, select `DefaultMarkerIcons.FIGHT_ICON`. Unticking removes this icon again, but not another one.
    - Save: `isFight = true, isEntityLinked = false, entityId = null, title = <encounter name>, notes = null, isHidden = false`. For all other markers `isFight = false`. "Save Marker" is enabled only if a fight is selected.
  - Test: `MapFightTest`
    - Right click on empty space at 800/500, "Add Pin here", tick "Planned fight", choose "Ambush", "Save Marker": the content has a new marker with `isFight`, title "Ambush" and icon "fight.svg".
    - "Save Marker" without a chosen fight changes nothing.
    - Unticking "Planned fight" on an existing fight marker and saving gives a normal pin with `isFight == false` and no icon.
  - Check: `./check.sh MapFightTest`
  - Commit: "Add planned fights to the marker dialog"

- [ ] 5. Fights in the marker list
  - Change: `ui/map/MapMarkerSidebar.kt`:
    - `MapMarkerSidebar`: new parameters `encounters: List<PreparedEncounter>, onPlaceFight: (PreparedEncounter) -> Unit, onOpenFight: (String?) -> Unit`.
    - `MarkerFilterCategory.FIGHTS` and a `FIGHTS_GROUP` like `PINS_GROUP`. `PINS` no longer contains fights. Check every place that treats "not linked to an entity" as a pin: filter, count and grouping.
    - The four filters do not fit next to the sort button (350 dp): put them in a `FlowRow` with `Modifier.weight(1f)`.
    - Fights cannot be hidden: no eye on their rows and group header, and "hide all" and its counter in the header leave them out. The group header shows only the number of fights.
    - Subtitle of a fight: `memberText`, or `strings.fight.encounterGone`. In place of the button for the entity window: a button that calls `onOpenFight(title)`, described as `strings.fight.open`, only if the encounter exists.
    - Section `strings.map.notOnThisMap` after the groups, with the filters ALL and FIGHTS: encounters whose name is not the title of a fight marker of this map, filtered by the search field (name and `memberText`). Each with name, `memberText` and `ToolbarButton(strings.map.place)`. At the end `ToolbarButton(strings.map.planFight)`, which calls `onOpenFight(null)`.
    - The message for an empty list now appears only if this section is not shown either.
  - Change: `ui/MapViewer.kt`:
    - `var fightToPlace by remember { mutableStateOf<PreparedEncounter?>(null) }`. `onPlaceFight` sets it, then does what the "Add Pin" button does when switched on. The "Add Pin" button sets it to null on every click.
    - `onAddPin`: if `addPinMode` is on and `fightToPlace` is set, add the marker to `mapData` directly, call `saveMap()` and reset both. Check `addPinMode` first: "Add Pin here" from the context menu calls the same function and must not place an old fight.
  - Test: `MapFightTest`
    - Open the list, "Place" for the encounter "Boss", click at 800/500: one more marker with `isFight`, title "Boss", icon "fight.svg", and no dialog. "Boss" is no longer under "Not on this map".
    - "Place", then "Click Map to Place" (switches the mode off), then right click and "Add Pin here": the normal marker dialog opens.
    - "Hide all markers on map" leaves `isHidden == false` for fights.
    - The filter "Pins" shows no fights.
  - Check: `./check.sh MapFightTest`, then `./check.sh`
  - Commit: "List planned fights next to the map"

## Risks

- The fight is not sent because the coroutine scope belongs to the closed dialog (step 2). No test covers this, so try it in the app.
- Encounters overwrite each other if somebody uses the constructor of `PreparedEncounters` again outside of tests.
- Known limit: "📍" for a map that is open in its own window brings that window to the front but does not zoom. The search has the same limit. Do not fix it here.

## Done when

- [ ] `./check.sh` passes
- [ ] A campaign from before this change opens with all its markers
- [ ] Click through by the user:
  1. Open a map, open the marker list, place a fight, hover over it, click it, start it. The Fight Manager gets it.
  2. The same with the map in its own window: the dialog opens in that window.
  3. Player preview: no fight is visible.
  4. Fight dialog: "📍" jumps to the marker.
  5. German: checkboxes and filters are not cut off.

## Ideas

Not agreed yet. Do not build these without a request.

1. Fights that are over get a check mark on the map: `FightResults` receives the result with the name of the fight.
2. "Plan fight here" in the context menu of the map: opens the empty fight dialog and places the encounter there when it is saved.
3. Move markers by dragging. At the moment a marker has to be deleted and placed again.
4. Rename an encounter and update its markers. At the moment a new name creates a copy.
5. Links to fights in the markdown notes, like the links to entities.
