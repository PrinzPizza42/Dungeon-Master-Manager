# Planned fights on the map

Status: planned
Branch: `map-fights`, created from `fight-exchange` (the prepared encounters exist only there)
Other app: not affected. `Exchange.kt` stays as it is.

## Goal

Prepared encounters can be placed on maps as markers and started from there. The marker list of a map shows its fights and the ones not placed yet, and the fight dialog shows on which maps an encounter is. When a fight is over, its marker shows the notes of the finished fight, and only then players can see it. Fights can also be renamed and linked in notes, and all markers can be moved by dragging.

## Behavior

**Planned fight on the map**
- Icon `fight.svg`, label is the current name of the encounter.
- Left click, or a click on its hover card: opens the fight dialog with the encounter loaded. The characters are preselected as always.
- Hover card: name, who fights ("2 × Goblin, Boss"), the notes of the encounter, "Click to open".
- Right click: "Edit" and "Delete" as before, plus "Open fight".
- Never visible in the player preview.

**Finished fight on the map**
- A fight is finished when the Fight Manager sent its result with a log ("Protokoll in der Kampagne speichern"). This happens by itself, without a question. Same marker, but `fight-finished.svg` is shown instead of `fight.svg`: gray instead of red. An icon the user chose stays.
- Hover card: name, "Fought on 2026-12-23", the text of the log. The log is a normal note in `Fights/` and can be edited there. The marker always shows its current text.
- Left click opens the log as a tab. Right click has "Fight again" (opens the fight dialog) and "Mark as planned" (the marker is a planned fight again, the log stays).
- Players see it like any other marker: not if it is hidden or below the fog. In the player preview, its card shows the log only after "Show notes", like the notes of every other marker.

**Marker dialog**: checkbox "Planned fight" with a searchable selection of the encounters.

**Right click on empty space**: "Plan fight here" opens the empty fight dialog. Its save button is called "Save and place", saves, places the marker there and closes the dialog.

**Marker list of the map (sidebar)**
- Filter "Fights" and a group "Fights" with the fights on this map.
- Section "Not on this map" with all other encounters that are not finished. "Place" starts the existing "Click Map to Place" mode, and the click creates the marker without a dialog. At the end the button "Plan a fight", which is also there without any encounters.

**Fight dialog**
- Each encounter has a button "📍 <map name>" per marker. A click closes the dialog, opens the map and zooms to the marker.
- If an encounter was loaded and its name changed to a free name, there is a button "Rename" next to "Save for later". It saves the encounter with everything entered under the new name. "Save for later" still creates a copy.

**Moving markers**: press the left button on any marker, drag, release. Not in the player preview.

**Links in notes**: the list after "@" also offers the fights as "⚔ <name>". It shows only the first 10 entries, entities first, so usually a part of the name has to be typed. Ctrl+click does the same as a click on the marker.

**Edge cases**
- Encounter deleted, fight not finished: the marker stays. Hover card: "This fight no longer exists." Left click opens the marker dialog.
- Encounter deleted, fight finished: everything works as before, only "Fight again" is missing.
- Log deleted, renamed or moved: the hover card shows `map.notesNotRead`, left click opens the fight dialog instead.
- Fought twice: the marker shows the newest log.
- Old maps and old `.encounters.json` files load unchanged.

## Not included

- No second list in the explorer sidebar. The fight dialog is the list for the whole campaign.
- No starting without the fight dialog, because who is there that evening is chosen in it.
- No fight links in the notes window of an entity (`EntityPopoutScreen`). It is not part of a project window and cannot open the dialog. A link copied there is shown as unknown.
- No undo for moving a marker.

## Decisions

- Encounters get an ID, because they can be renamed now. Maps and notes contain the ID, so renaming changes neither.
- Old encounters without an ID get one calculated from their name. It is the same after every start, so nothing has to be converted.
- The result of a fight is **not** written into the map file. The map may be open with unsaved edits, also in its own window, and the next save there would remove the result again. It is stored in `.finished-fights.json`, and the marker looks it up.
- That is a separate file and not a field of the encounter, so finished fights stay on the map when the encounter is deleted.
- The Fight Manager only sends the name of the fight, so results are matched by name. If the user changes the name there, the log is written but the marker stays planned. Accepted, because an ID needs a new exchange format in both apps.
- Markers of missing encounters are never removed automatically. Otherwise a damaged `.encounters.json` would empty the maps.
- Each project has one shared `PreparedEncounters` and one shared `FinishedFights` object. Two objects would overwrite each other with old lists.

## Read first

All paths are below `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/`. Read only what the current step names.

- `data/PreparedEncounters.kt`: complete, 107 lines
- `data/MapData.kt`: `MapMarker`
- `data/FightResults.kt`: `apply`, `writeLog`
- `ui/StartFightDialog.kt`: `StartFightDialog`, `FightDraft`, `EncounterRow`
- `ui/map/MapMarkersCanvas.kt`: the `pointerInput` block, search for `onOpenEntityPopout` and `emptySpaceContextMenuPos`
- `ui/MapViewer.kt`: search for `addPinMode`, `showMarkerDialog`, `activeHoverMarker`, `MapMarkerDialog`
- `ui/map/MapMarkerSidebar.kt`: search for `PINS`, `groupedByCategory`
- `ui/ProjectEditorScreen.kt`: search for `showFightDialog`, `StandaloneFileEditorWindow`
- `PlayerMarkerCardTest` (tests): how a map is opened and clicked in a test

## Texts

Add each text in the step that uses it: `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`.

| Name | English | German | Step |
|---|---|---|---|
| `fight.encounterGone` | This fight no longer exists. | Diesen Kampf gibt es nicht mehr. | 2 |
| `fight.rename` | Rename | Umbenennen | 2 |
| `fight.open` | Open fight | Kampf öffnen | 3 |
| `map.plannedFight` | Planned fight | Geplanter Kampf | 4 |
| `map.searchFight` | Search fight... | Kampf suchen... | 4 |
| `map.fights` | Fights | Kämpfe | 5 |
| `map.notOnThisMap` | Not on this map | Nicht auf dieser Karte | 5 |
| `map.place` | Place | Platzieren | 5 |
| `map.planFight` | Plan a fight | Kampf planen | 5 |
| `map.planFightHere` | Plan fight here | Kampf hier planen | 6 |
| `fight.saveAndPlace` | Save and place | Speichern und platzieren | 6 |
| `fight.foughtOn(date)` | Fought on $date | Gekämpft am $date | 7 |
| `fight.again` | Fight again | Nochmal kämpfen | 7 |
| `fight.markPlanned` | Mark as planned | Als geplant markieren | 7 |
| `fight.finishedNotSaved` | The map marker of the fight could not be updated | Der Marker des Kampfes konnte nicht aktualisiert werden | 7 |

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Data: IDs for encounters, fight markers, finding them
  - Change: `data/MapData.kt`, `MapMarker`: add as last field
    `val fightId: String? = null // ID of a PreparedEncounter, title is its name when it was placed`
  - Change: `data/PreparedEncounters.kt`:
    - `PreparedEncounter`: add as last field `val id: String = legacyEncounterId(name)`, with
      `internal fun legacyEncounterId(name: String) = UUID.nameUUIDFromBytes(name.toByteArray()).toString()`.
    - `fun save(encounter: PreparedEncounter): PreparedEncounter?` returns what was saved, null if not loaded. If the ID exists, that entry is replaced. Otherwise, if the name exists, that entry is replaced and **its ID is kept**. An entry with the same name but another ID is removed.
    - Companion object (no longer private, but its current members become private): `fun of(projectPath: String): PreparedEncounters` returns the same object for the same absolute, normalized path (`ConcurrentHashMap`, `computeIfAbsent`). The constructor stays public for tests.
    - `load()` is now also called while `all` is filled. It must not replace a change made while it was reading: count up `changes` in `change()`, remember it before reading, assign `all` only if it is still the same.
    - `val PreparedEncounter.memberText: String` (top level): move the `joinToString` expression from `EncounterRow` here and use it there.
  - Change: `ui/StartFightDialog.kt`, `FightDraft`: `toEncounter` passes an `id`: the one of the loaded encounter if the name is still `savedName`, otherwise `UUID.randomUUID().toString()`. Remember the ID next to `savedName`, also after saving.
  - Change: `ui/map/FogMask.kt`, `playerVisibleMarkers`: leave out markers with `fightId != null`.
  - New: `data/FightMarkers.kt`
    ```kotlin
    data class FightMarker(val encounterId: String, val mapPath: String, val markerId: String)
    suspend fun findFightMarkers(projectPath: String): List<FightMarker>
    ```
    Runs on `Dispatchers.IO`. Walk through the folder like `EntityViewModel.deleteMarkersForEntity` (skip folders and files that start with "."), but read each map with `DocumentSaver.read`, which contains unsaved edits. Do not flush and do not write. Parse with `Json { ignoreUnknownKeys = true }`. Skip blank maps and maps that throw `IOException` or `IllegalArgumentException`: the map itself reports that when it is opened. Sort by file name, ignoring case.
  - Test: new `FightMarkersTest`
    - Map JSON without `fightId` loads with `fightId == null`.
    - `[{"name":"Ambush","members":[]}]` in `.encounters.json` loads with the same ID twice in a row.
    - Saving the name of an existing encounter with another ID keeps the existing ID. Saving an existing ID with a new name renames: one entry, same ID. After writing and loading again the ID is still the same.
    - `findFightMarkers`: `Maps/b.map` (a fight and a normal pin), `Maps/a.map` (a fight), a damaged `c.map`, a blank `d.map` and a fight in `.hidden/e.map` gives exactly the fights of a.map and b.map, in this order.
    - A map changed with `DocumentSaver.schedule` and not written yet is found with its new content.
    - `of` returns the same object for `path` and `path/.`, another one for another path.
  - Test: `MapFogTest.playersOnlySeeRevealedAndVisibleMarkers`: add `MapMarker("fight", 0.5f, 0.5f, false, fightId = "1")`. The expected results stay the same.
  - Check: `./check.sh FightMarkersTest MapFogTest StartFightTest`
  - Commit: "Prepare map markers for fights"

- [x] 2. The fight dialog opens with an encounter, shows its maps and renames
  - New: in `data/FightMarkers.kt`
    ```kotlin
    /** What the fight dialog opens with. */
    class FightRequest(
        val encounterId: String? = null,
        /** Opens the dialog even if the fight is finished. */
        val isAgain: Boolean = false,
        /** If set, saving calls this and closes the dialog. */
        val onSaved: ((PreparedEncounter) -> Unit)? = null
    )
    ```
    `isAgain` is used in step 7, `onSaved` in step 6.
  - Change: `ui/StartFightDialog.kt`, `StartFightDialog`: two new parameters at the end:
    `request: FightRequest = FightRequest(), onShowMarker: ((FightMarker) -> Unit)? = null`
    - Use `PreparedEncounters.of(projectPath)` instead of the constructor.
    - After `prepared.load()` in the same `LaunchedEffect`: if `encounterId` is set, load that encounter the way `onLoad` of `EncounterRow` does, including the warning about missing entities (one local function for both). If it does not exist: `NotificationCenter.warning(strings.fight.encounterGone)`.
    - If `onShowMarker` is set, load `findFightMarkers(projectPath)` once with `produceState`.
    - `EncounterRow`: below the members a `FlowRow` with one `ToolbarButton("📍 ${File(it.mapPath).nameWithoutExtension}")` per marker. No row if there are none.
    - "Rename": `ToolbarButton` before "Save for later", shown under the same conditions as that one, and only if `savedName` is set, the name differs from it and no encounter has the new name. Saves with the ID of the loaded encounter, then behaves like after saving.
  - Change: `ui/ProjectEditorScreen.kt`:
    - Replace `showFightDialog` by `var fightRequest by remember { mutableStateOf<FightRequest?>(null) }`. The sidebar button and `cmd_start_fight` set `FightRequest()`.
    - Move the `StartFightDialog(...)` call into a private composable `ProjectFightDialog(...)` with the parameters it needs, plus `request`, `onShowMarker` and `scope: CoroutineScope`. Step 3 uses it a second time.
    - **Pass `coroutineScope` of `ProjectEditorScreen` as `scope`.** A `rememberCoroutineScope()` inside the new composable is cancelled as soon as the dialog closes, and the fight would never be sent.
    - `onShowMarker`: close the dialog, then `viewModel.openMapAtMarker(marker.mapPath, marker.markerId)`.
  - Test: `StartFightTest`
    - Request for an encounter with 3 goblins, one character: "4 fighters" is shown without a click, "Start fight" starts exactly these.
    - Request with an unknown ID: the notification appears and the dialog is usable ("1 fighter").
    - A map `cave.map` with a marker for the encounter: a click on "📍 cave" calls `onShowMarker` with the right marker ID.
    - Load "Ambush", type "2" into the name, "Rename": one encounter with another name and the same ID. The same with "Save for later": two encounters with different IDs.
  - Check: `./check.sh StartFightTest`
  - Commit: "Show the maps of prepared encounters and rename them"

- [x] 3. Fight markers on the map open the fight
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
  - Change: `ui/map/MapMarkersCanvas.kt`: new parameters `fightNames: Map<String, String> = emptyMap()` (ID to current name) and `onOpenFight: (MapMarker) -> Unit = {}`. `labelText` of a fight is `fightNames[fightId] ?: title`, and `fightNames` belongs to the keys of `renderDataList`. The left click calls `onOpenFight` for fights (before the check for entities). Context menu: "Open fight" if `fightNames` contains the ID, like the existing `strings.map.openEntity`.
  - Change: `ui/MapViewer.kt`, `MapViewer`: new parameter at the end `onOpenFight: (FightRequest) -> Unit = {}`.
    - `val encounters = remember(projectPath) { PreparedEncounters.of(projectPath) }` and load it in a `LaunchedEffect`. Both must be above the first `return` of the composable, next to `viewModel`.
    - Local function `openFight(marker)`: if `encounters.all` is loaded and does not contain the ID, `showMarkerDialog = marker`, otherwise `onOpenFight(FightRequest(marker.fightId))`. Use it for the canvas and the hover card.
    - Hover card, branch "STANDALONE MARKER": for fights show `memberText` and the notes of the encounter in place of the marker notes, or `strings.fight.encounterGone`. The last line is then `strings.common.clickToOpen`.
  - Change: `ui/ContentArea.kt`, `ContentArea`: pass on `onOpenFight: (FightRequest) -> Unit = {}`.
  - Change: `ui/ProjectEditorScreen.kt`: the main window sets `fightRequest`. `StandaloneFileEditorWindow` gets the parameter `fightDialog: @Composable (request: FightRequest, onDismiss: () -> Unit) -> Unit = { _, _ -> }`, keeps its own request and shows the dialog itself. Otherwise the dialog of a map in its own window would open in the main window behind it. The caller fills it with `ProjectFightDialog`.
  - Test: new `MapFightTest`. Copy the setup and helpers of `PlayerMarkerCardTest` (the click has to send `buttons`, or the canvas ignores it), without switching to the preview, and use `boundsInWindow` instead of `boundsInRoot`, because dialogs are involved. Save the encounter "Ambush" (2 goblins, notes "Trap"). Fight markers: "Ambush" at 0.5/0.5 (= pixel 600/400), title "Old name", and one with an unknown ID at 0.25/0.5 (= pixel 384/400).
    - Click on "Ambush": `onOpenFight` gets its ID.
    - Click on the unknown one: `onOpenFight` is not called, "Save Marker" is shown.
    - Moving the pointer onto "Ambush" shows "Ambush", "2 × Goblin" and "Trap", not "Old name".
    - In the player preview (Ctrl+P) a click on "Ambush" opens nothing.
    - The map content is unchanged after each of these.
  - Test: `MarkerIconCacheTest`: `rasterizeSvg` of `fight.svg` is not null.
  - Check: `./check.sh MapFightTest MarkerIconCacheTest PlayerMarkerCardTest`
  - Commit: "Open planned fights from the map"

- [x] 4. Choose a planned fight in the marker dialog
  - Change: `ui/MapViewer.kt`, `MapMarkerDialog`: new parameter `encounters: List<PreparedEncounter>`.
    - Checkbox `strings.map.plannedFight` after "Link to Entity". Ticking one unticks the other. Use a `FlowRow` for the checkboxes, each together with its text in a `Row`, because three do not fit in one line in German.
    - Ticked: a text field with a dropdown in place of title and notes. Copy the block for `entitySearch`, with `strings.map.searchFight`. An existing marker starts with its fight selected, even if that is gone. No color selection. "Hidden" stays, it matters once the fight is finished.
    - If no icon was chosen, ticking selects `DefaultMarkerIcons.FIGHT_ICON`. Unticking removes this icon again, but not another one.
    - Save: `fightId = <ID>, title = <name>, isEntityLinked = false, entityId = null, notes = null`. All other markers get `fightId = null`. "Save Marker" is enabled only if a fight is selected.
  - Test: `MapFightTest`
    - Right click on empty space at 800/500, "Add Pin here", tick "Planned fight", choose "Ambush", "Save Marker": a new marker with the ID and name of "Ambush" and icon "fight.svg".
    - "Save Marker" without a chosen fight changes nothing.
    - Unticking on an existing fight marker and saving gives a normal pin without `fightId` and icon.
  - Check: `./check.sh MapFightTest`
  - Commit: "Add planned fights to the marker dialog"

- [x] 5. Fights in the marker list
  - Change: `ui/map/MapMarkerSidebar.kt`:
    - New parameters `encounters: List<PreparedEncounter>, onPlaceFight: (PreparedEncounter) -> Unit, onOpenFight: (FightRequest) -> Unit`.
    - `MarkerFilterCategory.FIGHTS` and a `FIGHTS_GROUP` like `PINS_GROUP`. Check every place that treats "not linked to an entity" as a pin: filter, count and grouping.
    - The four filters do not fit next to the sort button (350 dp): put them in a `FlowRow` with `Modifier.weight(1f)`.
    - Title of a fight: current name, otherwise `marker.title`. Subtitle: `memberText`, or `strings.fight.encounterGone`. In place of the button for the entity window: one that opens the fight, described as `strings.fight.open`, only if the encounter exists. The eye works like for other markers.
    - Section `strings.map.notOnThisMap` after the groups, with the filters ALL and FIGHTS: encounters without a marker on this map, filtered by the search field (name and `memberText`). Each with name, `memberText` and `ToolbarButton(strings.map.place)`. At the end `ToolbarButton(strings.map.planFight)`, which calls `onOpenFight(FightRequest())`.
    - The message for an empty list appears only if this section is not shown either.
  - Change: `ui/MapViewer.kt`:
    - Local function `fightMarker(encounter, x, y)`: a `MapMarker` with a new UUID, `fightId`, `title` and the fight icon.
    - `var fightToPlace by remember { mutableStateOf<PreparedEncounter?>(null) }`. `onPlaceFight` sets it, then does what the "Add Pin" button does when switched on. The "Add Pin" button sets it to null on every click.
    - `onAddPin`: if `addPinMode` is on and `fightToPlace` is set, add the marker to `mapData`, call `saveMap()` and reset both. Check `addPinMode` first: "Add Pin here" calls the same function and must not place an old fight.
  - Test: `MapFightTest`
    - Open the list, "Place" for the encounter "Boss", click at 800/500: one more marker with the ID of "Boss", no dialog. "Boss" is no longer under "Not on this map".
    - "Place", then "Click Map to Place" (switches the mode off), then right click and "Add Pin here": the normal marker dialog opens.
    - The filter "Pins" shows no fights.
  - Check: `./check.sh MapFightTest`
  - Commit: "List planned fights next to the map"

- [x] 6. Plan a fight at a place on the map
  - Change: `ui/map/MapMarkersCanvas.kt`: new parameter `onPlanFight: ((x: Float, y: Float) -> Unit)? = null`, and "Plan fight here" below "Add Pin here" in the menu for empty space.
  - Change: `ui/MapViewer.kt`: `onPlanFight` calls `onOpenFight(FightRequest(onSaved = { ... }))`, which adds `fightMarker(...)`. The callback runs much later, so it must not use the `mapData` it was created with: read it through `rememberUpdatedState(mapData)` and pass the new JSON directly to `onContentChange`. Otherwise changes made in between are lost.
  - Change: `ui/StartFightDialog.kt`: if `request.onSaved` is set, "Save for later" is called `strings.fight.saveAndPlace` and calls `onSaved` with the result of `prepared.save`, then `onDismiss`. The same for the overwrite question. "Rename" is not shown.
  - Test: `MapFightTest`: right click at 800/500, "Plan fight here", take the request from `onOpenFight`, call its `onSaved` twice with two different encounters: both new markers and the old ones are in the content.
  - Test: `StartFightTest`: with `onSaved`, one goblin and "Save and place": the callback gets the saved encounter with the ID in the file, and the dialog is dismissed.
  - Check: `./check.sh MapFightTest StartFightTest`
  - Commit: "Plan fights directly on the map"

- [x] 7. Finished fights show their notes, also to players
  - New: `data/FinishedFights.kt`
    ```kotlin
    @Serializable
    data class FinishedFight(val encounterId: String, val name: String, val date: String, val log: String) // log: relative to the project, with "/"
    class FinishedFights(projectPath: String) // file ".finished-fights.json"
    ```
    Copy the structure of `PreparedEncounters`: `of`, `load`, the change counter, the backup of a damaged file, writing one at a time with `writeTextAtomically`. `all` is a `Map<String, FinishedFight>?` by encounter ID, the file contains the list.
    - `suspend fun record(fight: FinishedFight)`: loads first if necessary, replaces the entry with the same ID, returns after writing and throws if that fails.
    - `fun remove(encounterId: String)`: like `PreparedEncounters.delete`.
    - `fun logFile(encounterId: String): File?`: null if there is no entry or the file does not exist.
  - Change: `data/FightResults.kt`: after the log was written, look for an encounter with exactly `result.name.trim()` in `PreparedEncounters.of(campaign.path)` (load it first) and record it. No encounter: do nothing, most fights are not prepared. Do this in `takeOver`, **after** `exchange.discard(received)`, in its own `NotificationCenter.reportingFailure(strings.fight.finishedNotSaved)`: a failure here must not repeat the result, or the log is written twice. For that `apply` returns the log file.
  - Change: `ui/map/FogMask.kt`, `playerVisibleMarkers`: new last parameter `finishedFights: Set<String> = emptySet()`. Leave out only fights that are not in it. Hidden and fog apply as for every marker.
  - Change: `ui/MapViewer.kt`: load `FinishedFights.of(projectPath)` next to `encounters`.
    - Pass its IDs to **both** calls of `playerVisibleMarkers`, and add them to the keys of the `remember` around `renderedMarkers`. While it is not loaded, players see no fights.
    - `openFight`: a finished fight never opens the marker dialog.
    - Hover card of a finished fight: `strings.fight.foughtOn(date)` and the log in place of members and notes, at most 180 dp high and cut off. Use `PlayerNotes` from `PlayerMarkerCard.kt` for it (make it internal). It also shows `map.notesNotRead`.
  - Change: `ui/map/PlayerMarkerCard.kt`, `PlayerMarkerCard`: new parameter `fightLog: File? = null`, used as `notesFile` if there is no entity. The notes stay closed at first: the log contains the notes of the DM.
  - Change: `ui/map/MapMarkersCanvas.kt`: parameters `finishedFights: Set<String>`, `onFightAgain`, `onMarkPlanned`. Context menu of a finished fight: "Fight again" in place of "Open fight" (only if the encounter exists, with `isAgain = true`) and "Mark as planned".
  - Change: `ui/map/MapMarkerSidebar.kt`: subtitle `foughtOn(date)` for finished fights, and they are missing under "Not on this map".
  - Change: `ui/ProjectEditorScreen.kt`: one function for both windows: if the request has an ID, `isAgain` is false and `logFile(ID)` is not null, open that file, otherwise the dialog. Main window: `viewModel.openFile`. Own window: `GlobalFileOpener.openFile`.
  - Test: `FightResultsTest`
    - Encounter "Am Fluss: Teil 1" exists, `receive(result)`: the entry has its ID, date "2026-12-23" and log "Fights/2026-12-23 Am Fluss_ Teil 1.md". A second result replaces it with the second log.
    - No such encounter: `.finished-fights.json` is not created, the log is.
    - `.finished-fights.json` is a folder: one log, an error message, and a second `takeOver` writes no second log.
  - Test: `MapFogTest`: the fight from step 1 is visible with `finishedFights = setOf("1")`, but not if it is hidden or covered.
  - Test: `MapFightTest`, "Ambush" finished with a log containing "The bridge is gone":
    - The hover card shows that text. In the player preview a click shows the name, and the text only after "Show notes".
    - "Mark as planned": no longer visible in the player preview, the log file still exists.
    - The encounter is deleted: a click still calls `onOpenFight` with the ID.
  - Check: `./check.sh FightResultsTest MapFogTest MapFightTest PlayerMarkerCardTest`
  - Commit: "Show the notes of finished fights on the map"

- [x] 8. Move markers by dragging
  - Change: `ui/map/MapMarkersCanvas.kt`: new parameter `onMoveMarker: (MapMarker, x: Float, y: Float) -> Unit`. In the `pointerInput` block, only without `isReadOnly` and `addPinMode`:
    - Press of the left button on a marker only remembers marker and position, and consumes the event as before. The click action moves to the release.
    - Move while pressed: dragging starts once the distance on the screen (`distance * scaleProvider()`) is larger than `viewConfiguration.touchSlop`. From then on keep the position in a state that only the drawing reads. Consume every move after such a press, otherwise the map moves too. No hover card while dragging.
    - Release: `onMoveMarker` with the position limited to 0..1 if it was dragged, otherwise the click action.
    - The marker keeps its distance to the pointer from the press, so it does not jump.
    - Do not change `markers` while dragging: they are a key of the `pointerInput`, which would restart and lose the drag. Reset the state in `finally`.
  - Change: `ui/MapViewer.kt`: `onMoveMarker` works like `onUpdateMarker` of the sidebar.
  - Test: `MapFightTest`: press on "Ambush" at 600/400, move to 700/450 in steps, release: only x and y of this marker changed, x is larger than 0.5, y is larger than 0.5, `onOpenFight` was not called, and the marker can be clicked at 700/450. Moving 2 pixels counts as a click.
  - Check: `./check.sh MapFightTest PlayerMarkerCardTest`
  - Commit: "Move map markers by dragging"

- [x] 9. Links to fights in notes, and the new names in the search
  - New: in `data/FightMarkers.kt`: `fun PreparedEncounter.toLinkEntity(): Entity` with ID `"fight:$id"`, name `"⚔ $name"`, type `"Fight"`, `color = Color.Red.value.toString()`, the rest null. The editor then offers, draws and opens fights like entities, without changes in `MarkdownEditor.kt`. These objects must never reach the database or another screen.
  - Change: `ui/ContentArea.kt`, only the branch for Markdown: load `PreparedEncounters.of(projectPath)`, pass `entities + link entities` (in a `remember`), and in `onOpenEntityPopout` check first if the name belongs to a link entity. If so, call `onOpenFight(FightRequest(id))`. Finished fights of deleted encounters come from `FinishedFights` with their stored name.
  - Change: `i18n/GermanStrings.kt`, `typeName`: `"Fight" -> "Kampf"`.
  - Change: `data/UniversalSearchService.kt`: `CachedMarker` gets `fightId`. While searching, the name of a fight marker is the current one from `PreparedEncounters.of(projectPath)`, loaded in `ensureIndex`, otherwise `title`.
  - Test: `parseMarkdown("@[fight:1]", ...)` with the link entity shows "⚔ Ambush", like the tests for entities in `MarkdownParserTest`. After renaming the encounter, the same text shows the new name.
  - Test: `UniversalSearchServiceTest`: a fight marker with the title "Old" of an encounter called "New" is found as "New".
  - Check: `./check.sh MarkdownParserTest UniversalSearchServiceTest`, then `./check.sh`
  - Commit: "Link fights in notes"

## Risks

- The fight is not sent because the coroutine scope belongs to the closed dialog (step 2). No test covers this, so try it in the app.
- Players see something too early: every call of `playerVisibleMarkers` needs the finished fights, and the default must stay "none".
- Encounters overwrite each other if the constructor of `PreparedEncounters` is used again outside of tests.
- Known limit: "📍" for a map that is open in its own window brings that window to the front but does not zoom. The search has the same limit. Do not fix it here.

## Done when

- [ ] `./check.sh` passes
- [ ] A campaign from before this change opens with all its markers and encounters
- [ ] Click through by the user:
  1. Place a fight from the marker list, hover, click, start. The Fight Manager gets it.
  2. Player preview: the fight is not visible. End it in the Fight Manager with the log. Now it is, with its notes behind "Show notes".
  3. The same with the map in its own window: the dialog opens in that window.
  4. "Plan fight here", "📍" in the fight dialog, and renaming: map and links show the new name.
  5. Drag a marker, and drag the map next to it.
  6. Type "@" and a part of the name in a note, choose the fight, Ctrl+click it.
  7. German: checkboxes, filters and buttons are not cut off.
