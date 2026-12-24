# Choose more fighters for a running fight

Status: planned
Branch: `reinforcements`. Created from `master` in step 1 of the plan in the other app.
Other app: `DnD-Fight-Manager-KMP/plans/reinforcements.md`. **That plan goes first**, completely. Start here when `Exchange.kt` contains `FighterRequest`.

## Goal

When the Fight Manager asks for more fighters, a small window opens here. The user chooses entities and how many, and they join the running fight.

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
- A click on a row adds one, characters at most 1, others at most `MAX_COUNT`. The buttons change the number. Enter in the search adds the first hit.
- "Hinzufügen" sends them and closes the window. Without a selection it is disabled, with readable colors. "Abbrechen", Esc and the cross close it without sending.
- Dead entities can be chosen and join with full HP, with the existing warning `strings.fight.startedDead`.

## Not included

- No teams board, no prepared encounters, no saved teams in this window.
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

- [ ] 1. Create and send them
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

- [ ] 2. The screen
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
  - At 420 dp width the two dropdowns are below each other (`FlowRow`). Long names get an ellipsis.
  - Test: new `ReinforcementsTest` with `UiDriver`, in English like the others. Campaign in the test home folder with `.project` and `.entities.db`, deleted afterwards.
    - Two clicks on "Goblin", group "Wachen", "Add": the `Fight` has 2 goblins with team "Wachen", and the path of the campaign.
    - A character stays at 1 after two clicks.
    - Another campaign: the goblin is gone from the selection, a global guard stays.
    - A request with a path that does not exist: the newest campaign is selected and no folder was created.
    - Screenshot with 420 x 400 and 30 monsters in German: search and both buttons are visible.
  - Check: `./check.sh ReinforcementsTest StartFightTest`
  - Commit: "Add a window to choose reinforcements"

- [ ] 3. Open it on request
  - Change: `data/EntityInbox.kt`: new parameter `onRequestFighters: (FighterRequest) -> Unit = {}` **before** `onOpen`, because tests pass `onOpen` as trailing lambda. In `run`: `takeFighterRequests()`, of several only the last.
  - Change: `main.kt`: `var fighterRequest by remember { mutableStateOf<FighterRequest?>(null) }` and a counter for `focusTrigger`, raised with every request. A `Window` like those for entities. `onAdd`: `exitScope.launch { sendReinforcements(fight.withSheetValues(sheetOf)) }` and close. Not with a scope from the window, which ends when it closes. Show the warning for dead entities there or in the screen, as `StartFightDialog.start` does.
  - Test: `EntityInboxTest`: like `requestsAreOpenedWhileTheAppRuns`, with two requests: only the last one arrives. That existing test passes unchanged.
  - README: one line.
  - Check: `./check.sh`
  - Commit: "Open the window for reinforcements from the Fight Manager"

## Risks

- `toFight` is used for every fight. Its tests must pass unchanged.
- The app may have been started only by the request: the window appears next to the launcher, before any campaign is open.

## Done when

- [ ] `./check.sh` passes in both repos
- [ ] Click through by the user: see the plan in the other app
