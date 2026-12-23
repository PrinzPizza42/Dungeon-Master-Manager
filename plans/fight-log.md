# What happened each round in the log of a fight

Status: planned
Branch: `fight-log`, created from `fight-teams`. Step 1 of the other plan creates it.
Other app: `DnD-Fight-Manager-KMP/plans/fight-log.md`. **That one goes first**, all 7 steps.

## Goal

The log of a finished fight has a summary per fighter and lists what happened each round, in full or in a short version.

## Behavior

Full version:
```
# Ambush at the river
2026-12-23 20:15 · 2 rounds

## Participants
...

## Summary
- Goblin 1: 7 damage, fell in round 1
- Mira: 4 damage, 5 healed
- Boss: 20 damage

## What happened
### Round 1
- Mira → Goblin 1: 7 damage, fallen
- Goblin 2 → Mira: 4 damage
- Mira: 5 healed
### Round 2
- *The bridge collapses*
- Ork joins the fight
- Liufre → Boss: 12 damage, HP 28/40
- Mira → Boss: 8 damage, HP 20/40
- Liufre → Boss: Vergiftet (3 turns)

## Notes
...
```

Short version (`isShortLog`), only the rounds are different:
```
### Round 1
- Goblin 1: 7 damage, fallen
- Mira: 4 damage, 5 healed
### Round 2
- *The bridge collapses*
- Ork joins the fight
- Boss: 20 damage (2 hits), HP 20/40, Vergiftet (3 turns)
```

- Both sections are between the participants and the notes. Without entries they are missing, and the log looks exactly as before.
- The name before the arrow is who did it. Without an arrow it was the fighter itself or nobody.
- Rounds are sorted by number, entries within a round stay in the order they were sent. Rounds without entries are missing.
- At 0 HP: "fallen" instead of the HP. HP are missing if the Fight Manager did not send any, as for characters.
- **Summary**: everyone with damage or healing, in the order they first appear. Without any, the section is missing. Numbers are added up as they were typed, also beyond 0 HP. "fell in round 1, 3": every time the HP reach 0 and were not 0 at the entry before of the same fighter. Fighters with the same name are added together.
- **Short version**: first notes, arrivals and departures of the round in their order, then one line per fighter in the order they first appear: damage, "(2 hits)" from 2 on, healing, the last known HP or "fallen", then conditions in their order.
- Names of conditions stay as they were entered in the Fight Manager.
- The log stays a normal, editable markdown file. On the map, players see it only after "Show notes", like the rest of the log.

## Not included

- No links in these sections. They are in the participants already, and names are easier to read here.
- No changes to logs that already exist.

## Read first

- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightResults.kt`: `FightResult.toMarkdown`, `oneLine`
- `FightResultsTest.aResultBecomesALogAndWounds`

## Steps

- [ ] 1. Write the rounds into the log
  - New: `data/FightEventsText.kt`: `internal fun FightResult.eventsToMarkdown(): String`, empty without anything to show. `toMarkdown` in `data/FightResults.kt` puts it before the notes. All names, conditions and notes through `oneLine()`, which has to become internal. An event that gives no text (`HP_SET` without HP) is left out, also its round if nothing else is in it.
  - Texts, in `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt`, group `fight`. `hpNow` and `fallen` exist already. Add those for step 2 there.

    | Name | English | German | Step |
    |---|---|---|---|
    | `whatHappened` | What happened | Verlauf | 1 |
    | `roundNumber(round)` | Round $round | Runde $round | 1 |
    | `damageTaken(amount)` | $amount damage | $amount Schaden | 1 |
    | `healed(amount)` | $amount healed | $amount geheilt | 1 |
    | `conditionAdded(name, turns)` | $name / $name (1 turn) / $name ($turns turns) | $name / $name (1 Zug) / $name ($turns Züge) | 1 |
    | `conditionRemoved(name)` | no longer $name | nicht mehr $name | 1 |
    | `joined(name)` | $name joins the fight | $name kommt dazu | 1 |
    | `left(name)` | $name leaves the fight | $name verlässt den Kampf | 1 |
    | `summary` | Summary | Zusammenfassung | 2 |
    | `fellInRound(rounds)` | fell in round $rounds | gefallen in Runde $rounds | 2 |
    | `hits(count)` | $count hits | $count Treffer | 2 |

  - Test: new `FightEventsTextTest`. Set the language like `FightResultsTest` does.
    - The events of the example above give exactly the part "What happened". Send the events of round 2 first.
    - A name with a line break stays in one line. A single `HP_SET` without `hp`: empty.
  - Test: `FightResultsTest`: the existing test passes unchanged. With events and without notes, the section is the last one.
  - Check: `./check.sh FightEventsTextTest FightResultsTest`
  - Commit: "List what happened each round in the log of a fight"

- [ ] 2. Summary and short version
  - Change: `data/FightEventsText.kt`: the summary before the rounds, and the short version if `isShortLog`.
  - Test: `FightEventsTextTest`
    - Both examples above exactly, including the summary.
    - Someone falls in round 1, takes 3 more damage at 0, is healed in round 2 and falls in round 3: "fell in round 1, 3".
    - Only notes: no summary.
  - Check: `./check.sh FightEventsTextTest FightResultsTest`, then `./check.sh`
  - Commit: "Add a summary and a short version of the rounds"

## Done when

- [ ] `./check.sh` passes in both repos
- [ ] Click through by the user: end a fight with several rounds, once in full and once with "kurz". The log shows them, also on the marker of the fight on the map.
