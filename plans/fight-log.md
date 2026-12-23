# What happened each round in the log of a fight

Status: planned
Branch: `fight-log`, created from `fight-teams`. Step 1 of the other plan creates it.
Other app: `DnD-Fight-Manager-KMP/plans/fight-log.md`. **That one goes first**, all 4 steps.

## Goal

The log of a finished fight lists what happened each round: damage, healing, conditions and who fell, with whose turn it was.

## Behavior

```
# Ambush at the river
2026-12-23 20:15 · 2 rounds

## Participants
...

## What happened
### Round 1
- Mira → Goblin 1: 7 damage, fallen
- Goblin 2 → Mira: 4 damage
- Mira: 5 healed
### Round 2
- Liufre → Boss: 12 damage, HP 28/40
- Liufre → Boss: Vergiftet (3 turns)
- Boss: no longer Vergiftet

## Notes
...
```

- The section is between the participants and the notes. Without entries it is missing, and the log looks exactly as before.
- The name before the arrow is whoever had the turn. Without an arrow it was the fighter's own turn, or nobody's.
- Rounds are sorted by number, entries within a round stay in the order they were sent. Rounds without entries are missing.
- At 0 HP: "fallen" instead of the HP. HP are missing if the Fight Manager did not send any, as for characters.
- Names of conditions stay as they were entered in the Fight Manager.
- The log stays a normal, editable markdown file. On the map, players see it only after "Show notes", like the rest of the log.

## Not included

- No links in this section. They are in the participants already, and names are easier to read here.
- No changes to logs that already exist.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightResults.kt`: `FightResult.toMarkdown`, `state`, `oneLine`
- `FightResultsTest.aResultBecomesALogAndWounds`

## Steps

- [ ] 1. Write the rounds into the log
  - Change: `data/FightResults.kt`: new `private fun StringBuilder.appendEvents(events: List<FightEvent>)`, called in `toMarkdown` before the notes. All names through `oneLine()`. An event that gives no text (`HP_SET` without HP) is left out, also its round if nothing else is in it.
  - Texts, in `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`, group `fight`. `hpNow` and `fallen` exist already.

    | Name | English | German |
    |---|---|---|
    | `whatHappened` | What happened | Verlauf |
    | `roundNumber(round)` | Round $round | Runde $round |
    | `damageTaken(amount)` | $amount damage | $amount Schaden |
    | `healed(amount)` | $amount healed | $amount geheilt |
    | `conditionAdded(name, turns)` | $name / $name (1 turn) / $name ($turns turns) | $name / $name (1 Zug) / $name ($turns Züge) |
    | `conditionRemoved(name)` | no longer $name | nicht mehr $name |

  - Test: `FightResultsTest`
    - The existing test passes unchanged.
    - A result with the events of the example above gives exactly that section. Send the events of round 2 first.
    - A result without notes: the section is the last one. A name with a line break stays in one line.
    - A single `HP_SET` without `hp`: no section.
  - Check: `./check.sh FightResultsTest`, then `./check.sh`
  - Commit: "List what happened each round in the log of a fight"

## Done when

- [ ] `./check.sh` passes in both repos
- [ ] Click through by the user: end a fight with several rounds. The log shows them, also on the marker of the fight on the map.

## Ideas

Not agreed yet. Do not build these without a request.

1. **Summary** at the top of the section: damage taken and healed per fighter, and in which round someone fell.
2. **Short version**: one line per fighter and round, "Boss: 24 damage (3 hits), HP 16/40", for long fights.
