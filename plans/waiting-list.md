# Teams that join the fight later

Status: planned
Branch: `waiting-list`, created from `master` by step 1 of the other plan
Other app: `DnD-Fight-Manager-KMP/plans/waiting-list.md` goes first. **Start here only when all its steps are done.**

## Goal

When preparing a fight, a team can be marked as "Kommt später dazu". Its fighters wait in the Fight Manager until they are needed.

## Behavior

- Each team in "Kampf im Fight Manager starten" has the checkbox "Kommt später dazu", English "Joins later". Off for new and old teams.
- Everything else works as before for such a team: drag, count, color, move, several of them.
- At the bottom: "5 Kämpfer, 3 kommen später", English "5 fighters, 3 join later". The first number is without those waiting. Without waiting fighters it looks as today.
- "Kampf starten" needs at least one fighter who does not wait. The same for "⚔ Kampf starten" in the window with the prepared fights. Saving works with waiting fighters alone.
- Saved with the prepared fight. "Team speichern" does not save the mark: a saved team is added to a fight without it.

## Not included

- No new list and no new window: the teams already do everything needed.
- Nothing in the window for reinforcements.
- Players see nothing of it: planned fights are hidden from them already.

## Decisions

- A mark on a team instead of a separate list, so there is only one place to put fighters together.

## Read first

- `ui/fight/TeamBoard.kt`: `BoardTeam`, `toEncounter`, `load`, `toFight`. `ui/fight/TeamColumn.kt`: `TeamColumn`
- `ui/StartFightDialog.kt`: the row at the bottom. `ui/fight/PreparedFightsScreen.kt`: `canStart`

## Steps

- [x] 1. Save and send it
  - Change: `PreparedTeam` and `BoardTeam` get the last parameter `isWaiting: Boolean = false`. `TeamBoard.setWaiting(id: Int, isWaiting: Boolean)`, like `recolor`.
  - Pass it on in `TeamBoard.toEncounter`, `TeamBoard.load` and `PreparedEncounter.toFight` (`Team(...)`). `FightDraft` then notices the change by itself.
  - `characterTeam` in `toEncounter`: the team with the most characters among those that do not wait. If no such team has characters, as before. Otherwise a new character would wait without anyone noticing.
  - `internal fun PreparedEncounter.canStart(players: List<Candidate>, candidates: List<Candidate>): Boolean`: at least one participant of `toFight` is in a team that does not wait. A participant without a team counts as well.
  - Test: `TeamBoardTest`: a waiting team is still waiting after `toEncounter`, JSON and `load`. An old JSON without the field loads with false. `toFight` with an empty first team: the mark is at the right team. Two characters waiting and one not: `characterTeam` is the team of the one. `canStart` is false with only waiting ones.
  - Check: `./check.sh TeamBoardTest`, then `./check.sh`
  - Commit: "Prepare teams that join later"

- [x] 2. Show it
  - Change: `TeamColumn` gets `onWaiting: (Boolean) -> Unit`. A row below the one with "Team speichern": checkbox and text, the whole row clickable, height 28 dp, colors like the checkbox in `PreparedFightsScreen.kt`. A click also calls `onActivate`. The text fits into the 240 dp of the column in both languages.
  - Change: `StartFightDialog`: the text at the bottom, and `enabled` of "Kampf starten" with `canStart`. The condition for the save button keeps using the count of all fighters.
  - Change: `PreparedFightsContent`: `canStart` uses the new function.
  - Texts: `strings.fight.joinsLater` and `strings.fight.selectedAndWaiting(count: Int, waiting: Int)` in `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`.
  - Test: `StartFightTest`, copy `addingTeamAndClickingFighterPutsItInNewTeam`: mark the new team, start: the fight has a waiting team. Only waiting fighters: "Kampf starten" does nothing. Save, load: the mark is there. `startButtonIsVisibleAndClickableAtLargeAndSmallSizes` still passes. Screenshot in German at the small size.
  - Check: `./check.sh StartFightTest PreparedFightsTest`, then `./check.sh`
  - Commit: "Mark teams that join later"

## Risks

- An older Fight Manager refuses such a fight. Both apps have to be updated together.

## Done when

- [x] `./check.sh` passes in both repos, both on `waiting-list`
- [ ] Click through by the user: see the plan in the other app
