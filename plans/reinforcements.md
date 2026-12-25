# Choose more fighters or a prepared fight for the Fight Manager

Status: planned
Branch: `reinforcements`. Created from `master` in step 1 of the plan in the other app.
Other app: `DnD-Fight-Manager-KMP/plans/reinforcements.md`. **That plan goes first**, completely. Start here when `Exchange.kt` contains `FighterRequest`.

## Goal

When the Fight Manager asks for more fighters, a small window opens here. The user chooses entities and how many, and they join the running fight. A second window lists the prepared fights, and one window for entities can follow the turn.

## Behavior

```
+-- Kämpfer zum Kampf hinzufügen ----------------- _ [] x -+
| Kampagne [Schattenwald v]     Gruppe [Automatisch v]     |
| [Entities suchen...                                    ] |
| (Alle) (SC) (NSC) (Monster)                              |
| MONSTER                                                  |
|  # Goblin      TP 7 · RK 15                 [-] 3 [+]    |
|  # Ork         TP 15 · RK 13                [-]   [+]    |
|----------------------------------------------------------|
| 3 Kämpfer                    [Abbrechen] [Hinzufügen]    |
+----------------------------------------------------------+
```
- An own window, independent of the main window, 620 x 640 dp, at least 420 x 400. If it is open already, a new request brings it to the front, takes over the new groups and keeps the selection.
- Campaign: the one of the fight, if it still exists, otherwise the newest. Changing it removes selected entities of the old campaign. Global entities are always listed and stay selected.
- Group: "Automatisch" (default) or one of the groups of the fight. It counts for all chosen fighters.
- Behind the types is a chip "Teams". It lists the saved teams of the campaign instead of the entities. "Hinzufügen" on a team adds its members to the selection. If nothing was selected before and the group is "Automatisch", the team itself is offered as group and selected. Missing members: the existing warning `strings.fight.missing`.
- A click on a row adds one, characters at most 1, others at most `MAX_COUNT`. The buttons change the number. Enter in the search adds the first hit.
- "Hinzufügen" sends them and closes the window. Without a selection it is disabled, with readable colors. "Abbrechen", Esc and the cross close it without sending.
- **Prepared fights** (own window, "Vorbereiteten Kampf laden", same size):
```
| Kampagne [Schattenwald v]                                |
| Brücke im Wald                                           |
|   3 × Goblin, Ork                     [⚔ Kampf starten]  |
|----------------------------------------------------------|
| Dabei: [x] Liufre  [x] Mira                  [Abbrechen] |
```
  All characters of the campaign are ticked, as in the dialog for fights. Global characters are not listed. "Kampf starten" sends the fight and closes the window. No loading, changing or deleting here.
- **Following window**: one window for entities whose content changes with the turn. It comes to the front when it is opened, never when it changes. The title begins with "Am Zug: ". Closing it is respected until the Fight Manager starts following again.
- Dead entities can be chosen and join with full HP, with the existing warning `strings.fight.startedDead`.

## Not included

- No teams board and no prepared fights in the window for reinforcements.
- No way to open it from here: `StartFightDialog` is for new fights.

## Decisions

- A new small screen instead of `StartFightDialog`: that one selects all characters by default, needs an open campaign and starts a new fight.
- Values from character sheets are read as when starting a fight (`withSheetValues`).

## Read first

- `data/EntityInbox.kt`: complete. `data/FightLauncher.kt`: complete
- `desktopApp/.../main.kt`: how the windows for entities are opened
- `ui/fight/FighterPool.kt`: `TypeFilterChip`, `SectionTitle`, `CandidateRow`, the search field
- `ui/fight/TeamBoard.kt`: `Candidate`, `toFight`. `ui/fight/TeamColumn.kt`: `CountButton`
- `ui/ProjectEditorScreen.kt`: the call of `startFight`

## Steps

- [x] 1. Create and send them
  - Change: `ui/fight/TeamBoard.kt`: move the creation of a `Participant` out of `toFight` into `internal fun participantOf(candidate: Candidate, count: Int, totalCount: Int, team: Int?): Participant`. `toFight` uses it and behaves as before.
  - New, same file: `internal fun reinforcements(chosen: List<Pair<Candidate, Int>>, projectPath: String?, group: Team?): Fight`: name "", `teams = listOfNotNull(group)`, `team` 0 or null.
  - Change: `data/FightLauncher.kt`: `suspend fun sendReinforcements(fight: Fight, exchange: ExchangeFolder = ExchangeFolder(), timeoutMs: Long = 30_000)`, like `startFight`, with `exchange.sendReinforcements` and the texts below.
  - Texts in all three files, group `fight`:
    - `reinforcementsTitle`: "Kämpfer zum Kampf hinzufügen" / "Add fighters to the fight"
    - `campaign`: "Kampagne" / "Campaign". `group`: "Gruppe" / "Group". `automaticGroup`: "Automatisch" / "Automatic"
    - `addFighters`: "Hinzufügen" / "Add"
    - `reinforcementsSent`: "Die Kämpfer wurden an den Fight Manager geschickt." / "The fighters were sent to the Fight Manager."
    - `reinforcementsNotSent`: "Die Kämpfer konnten nicht geschickt werden" / "The fighters could not be sent"
    - `reinforcementsWaiting`: "Der Fight Manager ließ sich von hier nicht öffnen. Öffne ihn in den nächsten 10 Minuten selbst, dann kommen die Kämpfer dazu." / "The Fight Manager could not be opened from here. Open it yourself within 10 minutes and the fighters will join."
  - Test: `StartFightTest`: 2 goblins and a character with the group "Wachen": both have team 0. Without a group: no teams, `team` null. A single wounded NPC keeps its HP, two of them do not, a character does not. `sendReinforcements` with a folder that is marked as running: `waitingReinforcements()` contains it and `newestFight()` is null.
  - Check: `./check.sh StartFightTest`
  - Commit: "Create reinforcements for a running fight"

- [x] 2. The screen
  - New: `ui/fight/ReinforcementsScreen.kt`
    ```kotlin
    /** [onAdd] gets the function that finds the linked sheet of an entity, for [withSheetValues]. */
    @Composable
    fun ReinforcementsScreen(
        request: FighterRequest,
        onClose: () -> Unit,
        onAdd: (Fight, (EntityRef) -> File?) -> Unit,
        window: Window? = null,
        windowState: WindowState? = null
    )
    ```
  - Campaigns: `ProjectRepository().listProjects()` in a `LaunchedEffect`, sorted newest first already. Create the view model only after that: `rememberEntityViewModel(selectedPath)` with a path from this list or null. A path that does not exist would create a database there.
  - Candidates: filter and sort as in `StartFightDialog`. Move those lines into `internal fun fighterCandidates(projectEntities, globalEntities, projectPath): List<Candidate>` in `TeamBoard.kt` and use it in both.
  - Selection: `mutableStateMapOf<EntityRef, Int>()`. Keep the function for the sheet independent of the composition: remember the PDF paths of the chosen entities as a map when "Hinzufügen" is clicked, and use `viewModel.entityPdfFile`.
  - Make `TypeFilterChip`, `SectionTitle` and `CountButton` internal and reuse them. Rows are a `GrimoireCard` like `CandidateRow`, without dragging. Title bar as in `EntityPopoutScreen`.
  - Saved teams: `SavedTeams.of(path).load()`. Do not use `TeamBoard.addSaved`, which adds a column. Move its matching of members into `internal fun matchMembers(members: List<PreparedMember>, candidates: List<Candidate>): Pair<List<Pair<Candidate, Int>>, List<PreparedMember>>` (found, missing) and use it in both. Numbers are limited to `MAX_COUNT` together with what is already selected. Show the rows with `memberText`, without a button for deleting.
  - At 420 dp width the two dropdowns are below each other (`FlowRow`). Long names get an ellipsis.
  - Test: new `ReinforcementsTest` with `UiDriver`, in English like the others. Campaign in the test home folder with `.project` and `.entities.db`, deleted afterwards.
    - Two clicks on "Goblin", group "Wachen", "Add": the `Fight` has 2 goblins with team "Wachen", and the path of the campaign.
    - A saved team with 2 goblins and one deleted entity: 2 goblins selected, the warning is shown, the fight has the team as group. With an ork selected before: the group stays "Automatic".
    - A character stays at 1 after two clicks.
    - Another campaign: the goblin is gone from the selection, a global guard stays.
    - A request with a path that does not exist: the newest campaign is selected and no folder was created.
    - Screenshot with 420 x 400 and 30 monsters in German: search and both buttons are visible.
  - Check: `./check.sh ReinforcementsTest StartFightTest`
  - Commit: "Add a window to choose reinforcements"

- [x] 3. Open it on request
  - Change: `data/EntityInbox.kt`: new parameter `onRequestFighters: (FighterRequest) -> Unit = {}` **before** `onOpen`, because tests pass `onOpen` as trailing lambda. In `run`: `takeFighterRequests()`, of several only the last. `REINFORCEMENTS` only here, the other kind comes in step 4.
  - Change: `main.kt`: `var fighterRequest by remember { mutableStateOf<FighterRequest?>(null) }` and a counter for `focusTrigger`, raised with every request. A `Window` like those for entities. `onAdd`: `exitScope.launch { sendReinforcements(fight.withSheetValues(sheetOf)) }` and close. Not with a scope from the window, which ends when it closes. Show the warning for dead entities there or in the screen, as `StartFightDialog.start` does.
  - Test: `EntityInboxTest`: like `requestsAreOpenedWhileTheAppRuns`, with two requests: only the last one arrives. That existing test passes unchanged.
  - README: one line.
  - Check: `./check.sh`
  - Commit: "Open the window for reinforcements from the Fight Manager"

- [x] 4. Window with the prepared fights
  - New: `ui/fight/PreparedFightsScreen.kt`, `@Composable fun PreparedFightsScreen(request: FighterRequest, onClose, onStart: (Fight, (EntityRef) -> File?) -> Unit, window, windowState)`. Campaigns, candidates and the function for sheets as in step 2: move what both need into shared functions instead of copying it.
  - `PreparedEncounters.of(path).load()`, `encounter.toFight(players, candidates, path)`. Warnings for missing and dead entities exactly as in `StartFightDialog.start`: move them into a function that both use.
  - `main.kt`: a second `Window` like in step 3, for `PREPARED_FIGHTS`. `onStart` uses `startFight(fight.withSheetValues(...))`.
  - Texts: `preparedFightsTitle` "Vorbereiteten Kampf laden" / "Load a prepared fight", `present` "Dabei:" / "Present:", `noPrepared` "Diese Kampagne hat keine vorbereiteten Kämpfe." / "This campaign has no prepared fights."
  - Test: new `PreparedFightsTest`: a fight with 3 goblins and two characters, one of them unticked, equals the `Fight` that `StartFightDialog` creates for the same choice. Another campaign shows its own fights. An empty one shows the text.
  - Check: `./check.sh PreparedFightsTest StartFightTest`, then `./check.sh`
  - Commit: "Choose a prepared fight for the Fight Manager"

- [x] 5. Window that follows the turn
  - Change: `data/EntityInbox.kt`: requests with `follow` go to a new parameter `onFollow: (EntityPopoutRequest, FollowMode) -> Unit = { _, _ -> }`, also before `onOpen`. Of several at once: only the last one counts, with `START` if any of them was.
  - Change: `main.kt`: `var followRequest by remember { mutableStateOf<EntityPopoutRequest?>(null) }`. `START` sets it and raises a counter for `focusTrigger`, `UPDATE` changes it only if it is not null, closing sets it to null. It is separate from `openEntityWindows`.
  - The `Window` stays the same, only its content changes: `key(followRequest) { EntityPopoutScreen(...) }`, because that screen remembers the entity it was opened with. `focusTrigger` must not depend on the entity.
  - Notes that are being edited there are saved by `DocumentSaver`. Check that text typed directly before a change of the turn arrives in the file, and call the function that is used when a window closes if it does not.
  - Text: `onTurn(title)`: "Am Zug: $title" / "On turn: $title".
  - Test: `EntityInboxTest`: normal requests still reach `onOpen` only. `START` and `UPDATE` reach `onFollow`. Two `UPDATE` at once: the last one.
  - Look at it on a virtual display or let the user check it: the window must not come to the front when the turn changes.
  - Check: `./check.sh`
  - Commit: "Show whoever has the turn in one window"

- [x] 6. Keep dialogs and the tab when the turn changes (found in the review)
  - The window that follows the turn discarded an open dialog, with everything typed in it, and went back to the notes. `FollowWindowState` now waits until the dialog is closed, then shows whoever has the turn, and keeps the tab.
  - Test: `FollowWindowTest`

## Risks

- `toFight` is used for every fight. Its tests must pass unchanged.
- The app may have been started only by the request: the window appears next to the launcher, before any campaign is open.

## Done when

- [x] `./check.sh` passes in both repos
- [ ] Click through by the user: see the plan in the other app
