# Rich fight summary (with highlights & team grouping) and extended event formatting

Status: planned
Branch: `rich-fight-summary`, created from `master`
Other app: `DnD-Fight-Manager-KMP/plans/rich-fight-log.md` goes first. **Start here only when all its steps are done.**

## Goal

The `## Summary` / `## Zusammenfassung` section at the top of every exported campaign fight log starts with a concise battle highlight line (duration in rounds & in-game seconds, total damage, total healing, biggest single hit), collects detailed per-participant combat statistics (including attackers/healers who took no damage), and groups participants by team with team totals when teams exist. The round-by-round log also formats all new event kinds (`REVIVED`, `DEATH_SAVE`, `TEMP_HP`, `STAT_CHANGED`, `COUNTER_CHANGED`, expired conditions), absorbed temp HP, overkill damage, and condition causes.

## Behavior

- **Summary (`## Summary` / `## Zusammenfassung`):**
  - **Highlight line** right under `## Summary`:
    - DE: `*4 Runden (24 Sek.) · 85 Schaden gesamt · 14 Heilung · Höchster Treffer: 18 (Mira)*`
    - EN: `*4 rounds (24 sec) · 85 total damage · 14 healing · Biggest hit: 18 (Mira)*`
    - Zero parts (e.g. 0 healing or no single hit) are omitted.
  - **Per-participant lines:** lists every fighter who participated in any combat event (as `fighter` OR as `source`), ordered by `result.fighters` order first, then any additional names in order of first appearance. Shows only non-zero / relevant metrics:
    - **Damage dealt** (`source` on `DAMAGE`): e.g. `34 Schaden ausgeteilt (3 Treffer, max. 14)` / `34 damage dealt (3 hits, max 14)` (omit hit count & max when only 1 hit).
    - **Defeated / Knockouts** (`source` on `DAMAGE` that drops a fighter from >0 to 0 HP): e.g. `2 besiegt` / `2 defeated`.
    - **Damage taken** (`fighter` on `DAMAGE`): e.g. `12 Schaden erlitten` / `12 damage taken`.
    - **Healing given** (`source` on `HEALING` / `REVIVED` with `amount > 0`): e.g. `10 Heilung gewirkt` / `10 healing given`.
    - **Healing received** (`fighter` on `HEALING` / `REVIVED` with `amount > 0`): e.g. `8 geheilt` / `8 healed`.
    - **Temp HP received** (`fighter` on `TEMP_HP` with `amount > 0`): e.g. `10 temporäre TP` / `10 temp HP`.
    - **Death saves** (`DEATH_SAVE`): e.g. `Rettungswürfe: 2✓ 1✗` / `death saves: 2✓ 1✗` (with `(stabil)` / `(stable)` or `(tot)` / `(dead)` if reached 3).
    - **Fell in round(s):** e.g. `gefallen in Runde 1, 3` / `fell in round 1, 3`.
    - **Revived in round(s):** e.g. `wiederbelebt in Runde 2` / `revived in round 2`.
    - **Conditions received** (`CONDITION_ADDED`, distinct names): e.g. `Zustände: Vergiftet, Liegend` / `conditions: Vergiftet, Liegend`.
  - **Team grouping in `## Summary`:**
    - When `result.fighters` contains at least 2 distinct team groups (same threshold `byTeam.size >= 2` as `FightResults.toMarkdown`), group the summary lines under `### <Team>` subheadings with compact team totals in parentheses when non-zero, e.g.:
      - DE: `### Helden (54 Schaden ausgeteilt, 16 erlitten)`
      - EN: `### Heroes (54 damage dealt, 16 taken)`
    - Active fighters without a team appear before the first team subheading (matching `## Participants`).
    - When there are fewer than 2 teams, list participants directly under `## Summary` without subheadings.
  - Notes-only fights still omit `## Summary`.
- **Round-by-round log (`## What happened` / `## Verlauf`):**
  - `DAMAGE`: include condition cause (`event.text`), absorbed temp HP (`event.absorbed`), and overkill (`event.overkill`):
    - DE: `- Mira → Alrik: 10 Schaden (6 durch Temp. TP), TP 16/20`, `- Mira → Goblin: 18 Schaden (Brennend), gefallen (6 Überschuss)`
    - EN: `- Mira → Alrik: 10 damage (6 absorbed by temp HP), HP 16/20`, `- Mira → Goblin: 18 damage (Brennend), fallen (6 overkill)`
  - `HEALING`: append `" ($cause)"` when `event.text` is non-blank.
  - `REVIVED`:
    - DE: `- Mira → Alrik: wiederbelebt (+5 TP), TP 5/20` (or without HP for players: `- Mira → Alrik: wiederbelebt (+5 TP)`)
    - EN: `- Mira → Alrik: revived (+5 HP), HP 5/20`
  - `DEATH_SAVE`:
    - DE: `- Alrik: Rettungswurf geschafft (2/3)` / `(3/3, stabil)` / `Rettungswurf fehlgeschlagen (3/3, tot)`
    - EN: `- Alrik: death save succeeded (2/3)` / `(3/3, stable)` / `death save failed (3/3, dead)`
  - `TEMP_HP`:
    - DE: `- Mira → Alrik: 8 temporäre TP` (or `keine temporären TP mehr` if 0)
    - EN: `- Mira → Alrik: 8 temp HP` (or `no temp HP left` if 0)
  - `STAT_CHANGED`:
    - DE: `- Alrik: RK 15 → 18` / `- Alrik: Max. TP 20 → 25`
    - EN: `- Alrik: AC 15 → 18` / `- Alrik: Max HP 20 → 25`
  - `COUNTER_CHANGED`:
    - DE/EN: `- Alrik: Zauberplatz 2/3`
  - `CONDITION_REMOVED` with `amount == 1`:
    - DE: `- Goblin: Vergiftet vorbei`
    - EN: `- Goblin: Vergiftet expired`
  - In `isShortLog = true` mode: `REVIVED`, `DEATH_SAVE`, `TEMP_HP`, `STAT_CHANGED`, `COUNTER_CHANGED` are formatted cleanly without being dropped.
- **Backward compatibility:** older `FightResult` files without the new event kinds or `absorbed`/`overkill` fields still parse and render cleanly.

## Not included

- No changes to the entity database or `FightResults.keepWounds`.
- No Markdown table layout (bullet list stays readable in both Markdown preview and plain text).
- No new dependencies.

## Decisions

- Keep all user-facing strings in `i18n/Strings.kt`, `EnglishStrings.kt`, and `GermanStrings.kt` per `AGENTS.md`.
- Track `wasAtZero` per fighter while iterating rounds chronologically so a knockout/kill is only credited to `event.source` when the fighter transitions from `> 0` (or unknown) to `0` HP, not on overkill hits against an already-downed fighter.
- In-game combat time in D&D 5e is `rounds * 6` seconds (e.g. 4 rounds = 24 seconds; for `>= 60` seconds format as `"1 Min. 12 Sek."` / `"1 min 12 sec"` or `"2 Min."` / `"2 min"`).

## Read first

- `shared/src/commonMain/kotlin/de/luca/dnd_exchange/Exchange.kt`: `FightEventKind`, `FightEvent`
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightEventsText.kt`: complete
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightResults.kt`: `toMarkdown` (lines 105–136, for team grouping pattern)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/Strings.kt`: lines 617–628 (`FightStrings`)
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/EnglishStrings.kt`: lines 600–615
- `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/i18n/GermanStrings.kt`: lines 612–627
- `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/FightEventsTextTest.kt`: complete
- `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/FightResultsTest.kt`: check any `toMarkdown` assertions
- `shared/src/jvmTest/kotlin/de/luca/dungeon_master_manager/ExchangeTest.kt`: complete

## Steps

Each step compiles, is tested and gets its own commit.

- [x] 1. Sync `Exchange.kt` and add i18n strings for new events, highlights, and team totals
  - Change: verify `shared/src/commonMain/kotlin/de/luca/dnd_exchange/Exchange.kt` is byte-for-byte identical to `../DnD-Fight-Manager-KMP/composeApp/src/jvmMain/kotlin/de/luca/dnd_exchange/Exchange.kt`.
  - Change: `Strings.kt`, `EnglishStrings.kt`, `GermanStrings.kt` (in `FightStrings`): add:
    - `damageDealt(amount: Int, hits: Int, maxHit: Int)`:
      - EN: if `hits >= 2` `"$amount damage dealt ($hits hits, max $maxHit)"` else `"$amount damage dealt"`
      - DE: if `hits >= 2` `"$amount Schaden ausgeteilt ($hits Treffer, max. $maxHit)"` else `"$amount Schaden ausgeteilt"`
    - `defeatedCount(count: Int)`: EN `"$count defeated"`, DE `"$count besiegt"`
    - `healingGiven(amount: Int)`: EN `"$amount healing given"`, DE `"$amount Heilung gewirkt"`
    - `tempHp(amount: Int)`: EN `"$amount temp HP"`, DE `"$amount temporäre TP"`
    - `tempHpCleared`: EN `"no temp HP left"`, DE `"keine temporären TP mehr"`
    - `absorbedByTempHp(amount: Int)`: EN `"$amount absorbed by temp HP"`, DE `"$amount durch Temp. TP"`
    - `overkill(amount: Int)`: EN `"$amount overkill"`, DE `"$amount Überschuss"`
    - `revived(amount: Int?, cause: String?)`:
      - EN: detail of `amount?.let { "+$it HP" }` and `cause`; `"revived ($detail)"` or `"revived"`
      - DE: detail of `amount?.let { "+$it TP" }` and `cause`; `"wiederbelebt ($detail)"` or `"wiederbelebt"`
    - `revivedInRound(rounds: String)`: EN `"revived in round $rounds"`, DE `"wiederbelebt in Runde $rounds"`
    - `deathSave(isSuccess: Boolean, count: Int)`:
      - EN: `"death save ${if (isSuccess) "succeeded" else "failed"} ($count/3${if (count >= 3) if (isSuccess) ", stable" else ", dead" else ""})"`
      - DE: `"Rettungswurf ${if (isSuccess) "geschafft" else "fehlgeschlagen"} ($count/3${if (count >= 3) if (isSuccess) ", stabil" else ", tot" else ""})"`
    - `deathSavesSummary(successes: Int, failures: Int, isStable: Boolean, isDead: Boolean)`:
      - EN: `"death saves: ${successes}✓ ${failures}✗${if (isDead) " (dead)" else if (isStable) " (stable)" else ""}"`
      - DE: `"Rettungswürfe: ${successes}✓ ${failures}✗${if (isDead) " (tot)" else if (isStable) " (stabil)" else ""}"`
    - `statChanged(stat: String, old: Int?, new: Int?)`:
      - Map `"ac"` -> EN `"AC"` / DE `"RK"`, `"max_hp"` -> EN `"Max HP"` / DE `"Max. TP"`.
      - Format `"$label $old → $new"`, `"$label $new"`, or `"$label removed"` / `"$label entfernt"`.
    - `conditionExpired(name: String)`: EN `"$name expired"`, DE `"$name vorbei"`
    - `conditionsSummary(names: String)`: EN `"conditions: $names"`, DE `"Zustände: $names"`
    - `inGameDuration(rounds: Int)`:
      - `val sec = rounds * 6; val min = sec / 60; val rem = sec % 60`
      - EN: `"${rounds(rounds)} (${if (min == 0) "$sec sec" else if (rem == 0) "$min min" else "$min min $rem sec"})"`
      - DE: `"${rounds(rounds)} (${if (min == 0) "$sec Sek." else if (rem == 0) "$min Min." else "$min Min. $rem Sek."})"`
    - `totalDamage(amount: Int)`: EN `"$amount total damage"`, DE `"$amount Schaden gesamt"`
    - `totalHealing(amount: Int)`: EN `"$amount healing"`, DE `"$amount Heilung"`
    - `biggestHit(amount: Int, actor: String)`: EN `"biggest hit: $amount ($actor)"`, DE `"höchster Treffer: $amount ($actor)"`
    - `teamTotals(dealt: Int, taken: Int)`:
      - EN: `listOfNotNull(dealt.takeIf { it > 0 }?.let { "$it damage dealt" }, taken.takeIf { it > 0 }?.let { "$it taken" }).joinToString(", ")`
      - DE: `listOfNotNull(dealt.takeIf { it > 0 }?.let { "$it Schaden ausgeteilt" }, taken.takeIf { it > 0 }?.let { "$it erlitten" }).joinToString(", ")`
  - Test: `ExchangeTest` round-trip with new `FightEventKind` values + `absorbed`/`overkill`.
  - Check: `./check.sh ExchangeTest`
  - Commit: "Sync Exchange.kt and add i18n strings for fight summary, highlights and events"

- [x] 2. Format all new event kinds, absorbed/overkill, and condition causes in `FightEventsText.kt`
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightEventsText.kt`:
    - In `FightEvent.toLine()`:
      - `DAMAGE`: combine optional `text` (cause) and `absorbed` inside parentheses after `damageTaken(amount)`, and when `hp != null && hp <= 0 && (overkill ?: 0) > 0` format `"${strings.fight.fallen} (${strings.fight.overkill(overkill)})"`.
      - `HEALING`: append `" ($cause)"` when `text` is non-blank.
      - `CONDITION_REMOVED`: if `amount == 1` use `strings.fight.conditionExpired(name)` else `strings.fight.conditionRemoved(name)`.
      - Add branches for `REVIVED`, `DEATH_SAVE`, `TEMP_HP`, `STAT_CHANGED`, `COUNTER_CHANGED`.
    - In `shortRoundLines(roundEvents)`:
      - Handle `REVIVED`, `DEATH_SAVE`, `TEMP_HP`, `STAT_CHANGED`, `COUNTER_CHANGED` cleanly so no event is dropped; `REVIVED` with `amount` also adds to `state.healing` and updates `lastHp`.
  - Test: `FightEventsTextTest`: tests covering `REVIVED`, `DEATH_SAVE` (1/3, 3/3 stable, 3/3 dead), `TEMP_HP`, `STAT_CHANGED` (ac, max_hp), `COUNTER_CHANGED`, `CONDITION_REMOVED` expired (`amount = 1`), `absorbed`, `overkill`, and `DAMAGE`/`HEALING` with condition `cause` in both normal and `isShortLog = true` modes.
  - Check: `./check.sh FightEventsTextTest`
  - Commit: "Format extended fight events, absorbed/overkill and condition causes"

- [x] 3. Enrich `## Summary` with battle highlights and per-participant combat statistics
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightEventsText.kt`:
    - Extend `FighterSummary` with `damageDealt`, `hitsDealt`, `maxHitDealt`, `defeated`, `damageTaken`, `healingGiven`, `healingReceived`, `tempHpReceived`, `deathSaveSuccesses`, `deathSaveFailures`, `stabilized`, `diedBySaves`, `wasAtZero`, `fellInRounds`, `revivedInRounds`, `conditionsReceived`.
    - Track fight-wide `totalDamage`, `totalHealing`, and `biggestHit: Pair<String, Int>?` (using `event.source ?: event.fighter`).
    - Pre-seed participant order from `fighters: List<FighterResult>` while omitting anyone with zero recorded activity.
    - Emit the italic highlight line (`*...*`) at the top of `## Summary`, followed by each participant's summary bullet line.
  - Test: `FightEventsTextTest` (update existing summary assertions + add `summaryCollectsHighlightsDamageDealtKillsHealingTempHpDeathSavesRevivesAndConditions`) and `FightResultsTest`.
  - Check: `./check.sh FightEventsTextTest` and `./check.sh FightResultsTest`
  - Commit: "Add battle highlights and detailed per-participant statistics to fight summary"

- [x] 4. Group `## Summary` by teams with team totals
  - Change: `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/data/FightEventsText.kt`:
    - Copy the team grouping pattern of `FightResults.toMarkdown` (`fighters.groupBy { it.team?.oneLine()?.takeIf { it.isNotEmpty() } }`).
    - Build a lookup `teamByFighterName: Map<String, String?>` from `result.fighters`.
    - When active summary entries span `>= 2` distinct team buckets (including `null` vs named team, or 2+ named teams):
      - Output unteamed active fighters first (if any).
      - For each named team with at least one active fighter, output `### $team` (or `### $team (${strings.fight.teamTotals(teamDealt, teamTaken)})` when non-empty), followed by its fighters' summary lines.
    - Otherwise output the flat list as in Step 3.
  - Test: `FightEventsTextTest`: add test with two teams (`"Heroes"` and `"Goblins"`) verifying `### Heroes (...)` and `### Goblins (...)` subheadings, accurate team dealt/taken totals, and unteamed fighters placed first; verify single-team / no-team fights stay flat.
  - Check: `./check.sh FightEventsTextTest`, `./check.sh FightResultsTest`, then `./check.sh`
  - Commit: "Group fight summary by teams with team damage totals"

## Risks

- `FightResultsTest` may assert exact Markdown output from `toMarkdown()`; update any affected expectations when events are present.
- Team totals must sum `damageDealt` and `damageTaken` across the team's active fighters (note: friendly fire is naturally included in both dealt and taken for that team, which is accurate).

## Done when

- [x] `./check.sh` passes
- [x] Exported `.md` fight log in a campaign shows the highlight line, team-grouped `## Zusammenfassung` / `## Summary` with all participant metrics, and all new event types in `## Verlauf` / `## What happened`
- [ ] Click through by the user: finish a fight with 2 teams in Fight Manager with damage, temp HP absorption, overkill, kills, healing, revives, death saves, and conditions, send to Dungeon Master Manager, and inspect the generated Markdown log in `Fights/`
