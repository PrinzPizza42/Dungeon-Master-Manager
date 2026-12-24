# Team board for starting fights, without initiative

Status: planned
Branch: `fight-teams`, created from `map-fights` after **all** steps of `plans/map-fights.md` are done. Both plans change `StartFightDialog.kt`.
Other app: `DnD-Fight-Manager-KMP/plans/fight-teams.md`. **That one goes first.** Its step 1 creates the branch here and changes `Exchange.kt`.

## Goal

The fight dialog becomes a large board: all possible fighters on the left, the teams as columns next to them. Fighters are added by click, keyboard or drag and drop. The Fight Manager gets the teams as groups. A single team can be saved and used again in other fights, and the log of a fight shows the teams. Everything about initiative disappears from this app: the DM decides the values and types them into the Fight Manager.

## Behavior

```
+------------------------------------------------------------------------------+
| Name of the fight [Ambush at the river ]   Notes [                         ] |
+----------------------+-------------------------------------------------------+
| [Fighters][Prep.][T.]| #Characters  2 | #Enemies  4   | #Guards  2  | + Team |
| Search [gob        ] | HP 51          | HP 61         | HP 22       |        |
| ( All PC NPC Monster)|----------------|---------------|-------------|        |
| CHARACTERS           | Mira           | Boss          | Guard       |        |
|  Mira         in 1   | HP 23 AC 18    | HP 40 AC 17   | HP 11 AC 16 |        |
| MONSTERS             | Liufre         | Goblin        |   [-] 2 [+] |        |
|  Goblin  HP 7 AC 15  | HP 28 AC 15    | HP 7 AC 15    |             |        |
|  Orc     HP 15 AC 13 |                |   [-] 3 [+]   |             |        |
+----------------------+-------------------------------------------------------+
| 8 fighters               [Rename][Save for later]  [Cancel]  [Start fight]    |
+------------------------------------------------------------------------------+
```

**Size**: a dialog over almost the whole window (95 %), also in windows of their own. A click outside does not close it. Esc closes it only if nothing was changed since it was opened, loaded or saved.

**Teams**
- A new fight has two teams: "Characters" with all characters of the campaign, and "Enemies". At least 1, at most 8 teams.
- One team is active and has a gold border. A click anywhere on a team makes it active. At the beginning it is "Enemies".
- Header: color, name, number of fighters, total max HP ("HP 61", "HP 61+" if some have no value, nothing if all have none). The name is edited directly in the header (max. 40 characters). A click on the color opens the 8 colors. "✕" deletes the team, with the usual question if it has fighters. They are back on the left then.
- "+ Team" adds "Team 3" (next free number) with the first unused color and makes it active.
- Columns are 240 dp wide and scroll horizontally if they do not fit. Each column scrolls vertically on its own.

**Adding fighters**
- Click on a fighter on the left: one more in the active team.
- Drag from the left onto a team: one more there.
- Search field, Enter: the first match goes into the active team, text and focus stay. "gob", Enter, Enter, Enter gives 3 goblins.
- The same monster can be in several teams. A character exists only once: adding it to another team moves it.
- On the left, "in 3" shows how many are already in teams.

**In a team**
- Card with color, name, HP, AC, wounds and "global" as today, and "−", count, "+" (1 to 30 per card, not for characters). "−" at 1 removes the card.
- Drag onto another team: the whole card moves, and is added to a card of the same entity there. Drag back to the left: removes it.
- Right click: "Move to <team>" for every other team, "Move one to <team>" if the count is larger than 1, "Remove". So everything works without dragging.
- If adding would exceed 30, only as many as fit are moved, the rest stays.

**While dragging**: a small copy with name and count follows the pointer, the target has a gold border and a lighter background. Released elsewhere, nothing changes.

**Prepared encounters** (second tab on the left): the rows as before with "Load", "Delete", "⚔ Start fight" and "📍". "Load" switches back to the first tab.
- An encounter saves teams with names, colors and order, also empty ones, and which team the characters were in. Not saved is, as before, which characters are there: when loading, those that are chosen now go into their saved team, new ones into the team most characters were in.
- Encounters from before this change load with "Characters" and "Enemies", and everyone in "Enemies". Their initiative settings are dropped and are gone from the file with the next save.

**Saved teams** (third tab on the left)
- The header of a team has a button "Save team". It saves name, color and everyone except characters under the name of the team, for this campaign. If that name is saved already, it asks "Overwrite?" first. Disabled for teams with only characters or nobody.
- The tab lists the saved teams with name, members, "Add" and "Delete" (with question). "Add" puts a new team with these fighters on the board and makes it active. If the name is already on the board, it becomes "Goblin patrol 2". Disabled with 8 teams.
- The team on the board is a copy. Changing it does not change the saved one, and the other way round.
- Entities that no longer exist are left out, with the usual warning.

**Log of a fight**: the participants are listed below the name of their team. The Fight Manager reports the group everyone was in at the end. Without teams in the result, or if all were in the same one, the log looks as before.

**Start**: teams without fighters are not sent. Without any fighter the button is disabled.

**Initiative**: everything is removed: rules, ambush, the bonus of entities, and reading it from character sheets. The Fight Manager does not roll any more either.

## Not included

- No drag and drop from the explorer or the map.
- No sorting of fighters within a team and no reordering of teams. The order has no effect in the fight.
- No relations between teams, such as "allied".
- No splitting of a card over several teams at once, and no dragging of entities or map markers from outside. Both were discussed and are not wanted.

## Decisions

- A dialog, not a separate window: it needs the callbacks of the map ("Save and place", "📍") and has to block the map while it is open. 95 % of the window gives the same space.
- A board with an active team instead of only drag and drop: 6 goblins would be 6 drags.
- Own drag code inside the dialog, not `dragAndDropSource` like the explorer. That one uses the drag and drop of the operating system, which cannot be tested here and is not needed within one window.
- The database column `initiativeBonus` stays, but is not used any more. Removing a column could lose data if an older version opens the campaign.
- Saved teams belong to the campaign, not to all campaigns, because their entities mostly do.
- Removing the initiative from `Exchange.kt` does not need a new `FORMAT_VERSION`: missing values were always allowed, and unknown ones are ignored.

## Read first

All paths are below `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/`.

- `ui/StartFightDialog.kt`: complete. It is replaced step by step.
- `data/PreparedEncounters.kt`: the data classes, `memberText`
- `data/FightLauncher.kt`: `withSheetValues`
- `data/FightResults.kt`: `toMarkdown` (step 6)
- `StartFightTest`, `UiDriver` (tests)

## Texts

`Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`, group `fight`.

| Name | English | German | Step |
|---|---|---|---|
| `characterTeam` | Characters | Charaktere | 2 |
| `enemyTeam` | Enemies | Gegner | 2 |
| `teamName(number)` | Team $number | Team $number | 2 |
| `addTeam` | + Team | + Team | 3 |
| `teamNameLabel` | Name of the team | Name des Teams | 3 |
| `teamColor` | Color of the team | Farbe des Teams | 3 |
| `deleteTeam` | Delete team | Team löschen | 3 |
| `fightersTab` | Fighters | Kämpfer | 3 |
| `preparedTab` | Prepared | Vorbereitet | 3 |
| `inTeams(count)` | in teams: $count | in Teams: $count | 3 |
| `emptyTeam` | Click a fighter on the left or drag one here. | Links einen Kämpfer anklicken oder hierher ziehen. | 3 |
| `moveTo(team)` | Move to $team | Nach $team verschieben | 3 |
| `moveOneTo(team)` | Move one to $team | Einen nach $team verschieben | 3 |
| `remove` | Remove | Entfernen | 3 |
| `teamsTab` | Teams | Teams | 5 |
| `saveTeam` | Save team | Team speichern | 5 |
| `addSavedTeam` | Add | Hinzufügen | 5 |
| `noSavedTeams` | Save a team on the board to use it again in other fights. | Speichere ein Team, um es in anderen Kämpfen wieder zu verwenden. | 5 |
| `teamsNotSaved` | The saved teams could not be saved | Die gespeicherten Teams konnten nicht gespeichert werden | 5 |
| `teamsNotRead(backup)` | The saved teams could not be read. The old file is kept as $backup if you save new ones | Die gespeicherten Teams konnten nicht gelesen werden. Die alte Datei bleibt als $backup erhalten, wenn du neue speicherst | 5 |

Colors, in this order: `#3B82F6`, `#EF4444`, `#22C55E`, `#F59E0B`, `#A855F7`, `#14B8A6`, `#EC4899`, `#94A3B8`.

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Remove initiative
  - `ui/StartFightDialog.kt`: remove `AmbushRow`, `RuleEditor`, `modeName`, `rollName`, `summaryOf`, `signed`, `isRolled`, `NumberField`, `Choice`, `numberInput`, and the rules in `FightDraft`, `toFight` and `CandidateRow`.
  - `data/PreparedEncounters.kt`: remove `AmbushSide`, `PreparedRule`, `PreparedMember.rule`, `playerRule`, `ambush`, `ambushBonus`. Old files still load, because the file is read with `ignoreUnknownKeys`.
  - `data/AppSettings.kt`, `data/AppSettingsRepository.kt`: remove `ambushBonus` and `setAmbushBonus`.
  - `ui/EntityDialog.kt`: remove the field for the bonus. `viewmodel/EntityViewModel.kt`: remove it from `CombatValues`, `addEntity`, `updateEntity` and from the copy to and from global.
  - `Entity.sq`: the table and `DatabaseHelper` stay as they are. Remove the column from `insertEntity` and `updateCombatValues`, with a comment in the table that it is unused.
  - `data/CharacterSheet.kt`: remove `initiative` from `SheetValues` and `read`. **Keep it in `SheetTemplate` and `of`**: the field name helps to recognize the sheet.
  - `data/FightLauncher.kt`: remove `initiativeBonus` from `withSheetValues`.
  - Texts: remove `initiativeBonus`, `initiative`, `manual`, `rollEach`, `rollOnce`, `fixed`, `normal`, `advantage`, `disadvantage`, `alwaysFirst`, `modifier`, `ambushBy`, `nobody`, `players`, `enemies`, each only if nothing uses it any more.
  - Tests: remove only checks and calls about initiative (`StartFightTest`, `CharacterSheetTest`, places that call `insertEntity` or `updateCombatValues`). Every other check in these tests stays.
  - Last, in **both** repos: remove `InitiativeRule`, `InitiativeMode`, `RollKind`, `Participant.rule` and `Participant.initiativeBonus` from `Exchange.kt`, with their keys. Keep the lines `initiativeBonus=` and `initiative=` in the sample text of `ExchangeTest`: they must be ignored now. In the Fight Manager also adapt `InitiativeTest.aFightWithRulesOpensNoWindowAndRollsNothing`: read a fight from a text with these lines. Run `./check.sh` there and commit there on its branch `fight-teams`, with the same message. **Nothing else changes in the Fight Manager:** `Fighter.initiative`, its input field, "Sortieren" and Alt+O are needed there and stay.
  - New test: an `.encounters.json` with `rule`, `playerRule`, `ambush` and `ambushBonus` loads with its members. Settings with `ambushBonus` load and keep the other values (`AppSettingsFileTest`).
  - Search at the end: `grep -rniE "initiative|ambush" shared/src/commonMain`. Only the column in `Entity.sq` and `DatabaseHelper.kt`, and the field names in `CharacterSheet.kt` may be left.
  - Check: `./check.sh StartFightTest CharacterSheetTest AppSettingsFileTest ExchangeTest`
  - Commit: "Remove initiative, it belongs to the Fight Manager"

- [x] 2. Teams in the data
  - Change: `data/PreparedEncounters.kt`
    ```kotlin
    @Serializable
    data class PreparedTeam(val name: String, val color: String)
    // PreparedMember, last field:
    val team: Int = 1
    // PreparedEncounter, last fields:
    val teams: List<PreparedTeam> = emptyList(), // empty in old files, see teamsOrDefault
    val characterTeam: Int = 0,                  // for characters that are not in characterTeams
    val characterTeams: Map<String, Int> = emptyMap() // entity ID to team
    ```
    `teamsOrDefault`: `teams`, or "Characters" and "Enemies" with the first two colors. Every index is limited to the existing teams when it is read. `memberText` adds up members of the same entity: "5 × Goblin", not "3 × Goblin, 2 × Goblin".
  - New: `ui/fight/TeamBoard.kt`, without UI. Move `Candidate`, `MAX_COUNT` and `FIGHTER_TYPES` here, as internal.
    ```kotlin
    internal data class TeamEntry(val candidate: Candidate, val count: Int)
    internal data class BoardTeam(val id: Int, val name: String, val color: String, val entries: List<TeamEntry>)
    internal class TeamBoard {
        var teams: List<BoardTeam>; var activeId: Int   // both mutableStateOf with private set
        fun add(candidate: Candidate, teamId: Int)
        fun setCount(ref: EntityRef, teamId: Int, count: Int)       // 0 removes
        fun move(ref: EntityRef, from: Int, to: Int, count: Int)    // count is limited to what is there and what fits
        fun addTeam(); fun removeTeam(id: Int); fun rename(id: Int, name: String); fun recolor(id: Int, color: String)
        fun activate(id: Int)
        fun countOf(ref: EntityRef): Int                            // in all teams
        fun toEncounter(id: String, name: String, notes: String): PreparedEncounter
        fun load(encounter: PreparedEncounter, candidates: List<Candidate>)
    }
    ```
    The IDs of teams are only for the running dialog, files contain indexes. If the active team is deleted, the first one is active. After `load`, the first team other than `characterTeam` is active. `characterTeam` when saving: the team with most characters, the first one if equal, 0 without characters.
  - Move `toFight`, `found` and `missing` here. `toFight` fills `Fight.teams` and `Participant.team` and leaves out empty teams, so the indexes change. The current HP are sent only if the entity exists **once in the whole fight**, not once per team.
  - Change: `data/FightLauncher.kt`, `withSheetValues`: the same rule. Replace `participant.count == 1` by the total count of the entity in the fight.
  - `StartFightDialog` uses `TeamBoard` in place of the counts in `FightDraft`, but looks as before: "+" and "−" change characters in team 0 and all others in team 1. So the app works after this step.
  - Test: new `TeamBoardTest`
    - 3 goblins in "Enemies" and 2 in "Guards": `countOf` is 5, `memberText` is "5 × Goblin", `toFight` has 2 participants with the right team indexes and both without `hp`.
    - Adding a character to another team moves it.
    - Move 25 of 25 to a team with 10: 30 there, 5 left. Moving 1 of 1 removes the entry.
    - Save and load with 3 teams, one empty: names, colors, order and members are the same. Mira was in team 3 and is there again, a character that is new goes to `characterTeam`, one who is not chosen now does not appear.
    - An empty first team: `Fight.teams` has only the others, and the indexes fit.
    - An old encounter without teams: "Characters" and "Enemies", everyone in "Enemies". `team: 9` in the file goes into the last team.
    - 8 teams: `addTeam` does nothing. The last team cannot be deleted.
  - Test: `StartFightTest.linkedCharacterSheetsAreNewerThanTheEntity`: add a fight with the same entity in two teams, once each: no current HP from the sheet.
  - Check: `./check.sh TeamBoardTest StartFightTest FightMarkersTest`
  - Commit: "Add teams to prepared encounters and fights"

- [x] 2b. Fixes from the review of step 2. If step 3 is already in progress, finish that one first.
  - Change: `ui/StartFightDialog.kt`, `start` and `loadEncounter`: an entity in two teams is named twice in the warnings about dead and missing fighters. Use `distinctBy` on the entity (`Candidate.ref`, or `entityId` and `isGlobal` of a member) before `quotedNames`. Two different entities with the same name are still both named.
  - Change: `TeamBoardTest.entity`: the values are shifted by one, because `initiativeBonus` still is a field of `Entity`: `maxHp` ends up in `initiativeBonus` and `armorClass` in `maxHp`. Use named arguments. In `sameEntityInTwoTeamsIsCountedTogetherAndSharesNoCurrentHp` also check that both participants have `maxHp` 7 and `armorClass` 15.
  - Test: `StartFightTest`: a dead goblin in two teams of a prepared encounter, start it: the warning contains its name once.
  - Check: `./check.sh TeamBoardTest StartFightTest`
  - Commit: "Name fighters in several teams only once in warnings"

- [x] 3. The board, with click, keyboard and menu
  - New: `ui/fight/TeamColumn.kt` (column and card), `ui/fight/FighterPool.kt` (both tabs on the left). `StartFightDialog` keeps its signature, the header, the footer and everything from `map-fights.md`: `request`, `onShowMarker`, "Rename", "Save and place".
  - Take over `CandidateRow` and `EncounterRow` instead of writing new ones. `EncounterRow` is too wide for the left side: put its buttons below the text, in a `FlowRow`.
  - Left side 35 % of the width, between 220 and 340 dp. Header and footer wrap with `FlowRow`, because windows can be only 400 dp wide. Name and notes are next to each other from 700 dp, otherwise below each other.
  - `DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)`. For Esc: `onDismissRequest` calls `onDismiss` only if name, notes and `toEncounter` are the same as after opening, loading or saving. "Cancel" always closes.
  - Colors: 14 dp square that opens a `DropdownMenu` with the 8 colors. Not `colorElement`, that one offers any color.
  - Descriptions of the icon buttons: `strings.fight.more` and `fewer` as before, `teamColor`, `deleteTeam`.
  - The labels in `StartFightTest` change: first click the team, then the fighter. Adapt the way, not what is checked.
  - Test: `StartFightTest`
    - Click "Goblin" 3 times: "in teams: 3" on the left, 3 in "Enemies" in the started fight.
    - "+ Team", click "Goblin": it is in "Team 3", and the fight has the teams "Characters" and "Team 3" (nobody is in "Enemies").
    - Type "gob" into the search and press Enter twice: 2 goblins.
    - Right click on the goblin card, "Move one to Characters": 1 there.
    - Delete a team with fighters: only after the question, and they are no longer counted.
    - 1000 x 800 and 500 x 600: "Start fight" is visible and can be clicked.
  - Look at screenshots of both sizes, in German too, with 2 and with 6 teams.
  - Check: `./check.sh StartFightTest TeamBoardTest MapFightTest`
  - Commit: "Add a team board to the fight dialog"

- [x] 4. Drag and drop
  - New: `ui/fight/TeamDrag.kt`
    ```kotlin
    internal class TeamDrag {
        var dragged: Dragged? by mutableStateOf(null)   // candidate, count, fromTeam (null: from the left), position
        val targets = mutableMapOf<Int, Rect>()          // team ID to bounds, POOL = -1 for the left side
        fun targetAt(position: Offset): Int?
    }
    ```
    One object per dialog. All positions are in the coordinates of the window: `LayoutCoordinates.localToWindow` and `boundsInWindow`.
  - Cards on both sides: `pointerInput(ref, teamId)` with `detectDragGestures`. A click still works, because dragging starts only after some movement. Read the current state through `rememberUpdatedState`, or the drag uses old counts.
  - Targets report their bounds with `onGloballyPositioned` and remove them in `onDispose`. `targetAt` ignores teams that are scrolled out of the visible part of the board, or a drop on the left side could hit a hidden column behind it.
  - The copy at the pointer is drawn last in a `Box` over the whole dialog and does not receive clicks.
  - End, cancel and disposal of the dragged card all set `dragged = null`. Lists are lazy, so a card can disappear during a drag.
  - Drop: from the left `add`, between teams `move` with the whole count, onto the left side `setCount(..., 0)`, onto its own team nothing. The target becomes the active team.
  - Test: `UiDriver` gets `suspend fun drag(from: Offset, to: Offset)`: move, press, 5 moves in between, release, with `buttons = PointerButtons(isPrimaryPressed = true)` while pressed. And `fun centerOf(label: String, index: Int = 0): Offset`.
  - Test: `StartFightTest`
    - Drag "Goblin" from the left onto "Characters": it is there.
    - Drag a card with 3 goblins from "Enemies" to "Characters": 3 there, none in "Enemies".
    - Drag it back to the left: gone. Drag it onto the header: nothing changes.
  - Test: `TeamDrag.targetAt`: inside, outside, hidden behind the left side.
  - Check: `./check.sh StartFightTest`, then `./check.sh`
  - Commit: "Drag fighters between teams"

- [x] 5. Save single teams
  - New: `data/SavedTeams.kt`
    ```kotlin
    @Serializable
    data class SavedTeam(val name: String, val color: String, val members: List<PreparedMember>) // PreparedMember.team is not used here
    class SavedTeams(projectPath: String) // file ".saved-teams.json"
    ```
    Copy the structure of `PreparedEncounters`: `of`, `load`, the change counter, the backup of a damaged file, writing one at a time with `writeTextAtomically`. The name identifies a team: `save(team)` replaces the one with the same name, `delete(name)`. Sorted by name.
  - Change: `ui/fight/TeamBoard.kt`:
    - `fun toSavedTeam(teamId: Int): SavedTeam?`, null if there is nobody but characters.
    - `fun addSaved(team: SavedTeam, candidates: List<Candidate>): List<PreparedMember>` returns the missing ones. Find candidates like `found` does.
  - Change: `ui/fight/TeamColumn.kt`: button in the header. `ui/fight/FighterPool.kt`: third tab. Copy the row from `EncounterRow`, the text of the members comes from the same function as `memberText`.
  - Test: `TeamBoardTest`
    - A team with 2 goblins and Mira is saved with only the goblins. A team with only Mira gives null.
    - Adding it twice: "Goblin patrol" and "Goblin patrol 2" with 2 goblins each. After changing one, the other and the saved one are the same as before.
    - One member no longer exists: it is returned, the others are there. With 8 teams nothing is added.
  - Test: `StartFightTest`: save the team "Enemies" with 2 goblins, open the dialog again, tab "Teams", "Add", "Start fight": the 2 goblins are in the fight. Saving the same name again asks first.
  - Check: `./check.sh TeamBoardTest StartFightTest`
  - Commit: "Save teams to use them again"

- [x] 6. Teams in the log
  - Change: `data/FightResults.kt`, `FightResult.toMarkdown`: with at least 2 different values of `FighterResult.team` (null counts as one), first the fighters without a team, directly below "## Participants", then for each team, in the order they appear, a blank line, `### <name>` in one line, and its fighters. Otherwise as before.
  - Test: `FightResultsTest`: the existing log without teams is exactly the same. With Mira in "Helden", Boss and Goblin 1 in "Bande" and "Von Hand" without a team:
    ```
    ## Participants
    - Von Hand

    ### Helden
    - @[1]

    ### Bande
    - @[2]: HP 12/40
    - Goblin 1 (@[3]): fallen
    ```
  - Check: `./check.sh FightResultsTest`, then `./check.sh`
  - Commit: "Show the teams in the log of a fight"

- [x] 7. Reach teams that do not fit. Do this before `plans/fight-log.md` is started, which branches off here.
  - Problem: from the third or fourth team on, or in a small window from the second, columns are outside of the visible part. Nothing shows that, and a normal mouse wheel does not scroll sideways. In a window of 500 dp the active team "Enemies" is not visible at all, so a click on the left seems to do nothing.
  - Change: `ui/StartFightDialog.kt`, the row with the teams: a `HorizontalScrollbar` below it with `rememberScrollbarAdapter(boardScroll)`, only if `boardScroll.maxValue > 0`. Use the colors of the scrollbars that exist in the app, if there are any, otherwise `GrimoireColors.BorderBronze` and `GoldPrimary`. The columns end above it.
  - Change: when the active team changes or a fighter is added to it, scroll until its column is completely visible. The position follows from the index of the team, `TEAM_COLUMN_WIDTH` and the spacing. Do not scroll while something is dragged.
  - Change: while a fighter is dragged within 40 dp of the left or right edge of `drag.boardBounds`, scroll in this direction, in a `LaunchedEffect` with `withFrameNanos`. It stops when the pointer leaves the edge or the drag ends.
  - Test: `StartFightTest`
    - 500 x 600: click "Goblin" on the left. The card in "Enemies" is within the window afterwards.
    - 1000 x 800 with 6 teams: click the first team after scrolling back, the column is completely visible.
    - Drag to the right edge and wait there: the last team becomes visible, and dropping on it adds the fighter.
  - Look at screenshots of both sizes.
  - Check: `./check.sh StartFightTest`, then `./check.sh`
  - Commit: "Make teams outside of the window reachable"

## Risks

- Step 1 changes many tests. In the review, check that only initiative was removed from them.
- Wounds: an entity in two teams must not hand its current HP to two fighters.
- `UiDriver` clicks by label. "Goblin" exists on the left and in the team now, so the tests need the index.

## Done when

- [ ] `./check.sh` passes in both repos
- [x] The search from step 1 finds nothing else
- [ ] An encounter from before this change opens and starts
- [ ] Click through by the user:
  1. Three teams, fighters by click, Enter and drag. Start: the Fight Manager shows the same teams and colors.
  2. Save, close, load: the same teams.
  3. "Plan fight here" on the map still saves and places.
  4. The same from a map in its own small window.
  5. Save a team, add it to another fight.
  6. End a fight with the log: it lists the teams.
