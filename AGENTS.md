# Dungeon Master Manager

Desktop app for a D&D game master: campaigns with markdown notes, entities (NPCs, monsters, characters, places, items), maps and PDF sheets. Kotlin, Compose Desktop, SQLDelight. Fights are only prepared here. They run in the separate app DnD-Fight-Manager-KMP.

## How to work

1. If you were given a plan (`plans/<name>.md`), follow it. It was written by someone who read the code. Read the files it names, not the whole project.
2. If there is no plan and the feature touches more than about 3 files, write one from `plans/TEMPLATE.md` first and ask the user to confirm it.
3. Run `git status`. Leave changes you did not make alone. Work on the branch named in the plan, never on `master`.
4. Do one step of the plan at a time. After each: `./check.sh <TestClass>`. Before each commit: `./check.sh` (about 3 minutes, so set a long timeout).
5. Commit after every step that works. Add files by name, never `git add -A`. Do not push.
6. Tick off finished steps in the plan, so someone else can continue.

Stop and ask the user instead of guessing when:
- the code does not match the plan (a named class or function is missing)
- the same error is still there after 3 different attempts
- you would need a new dependency, a change of the save format that is not in the plan, or to delete a feature

Never do these to get a green check: delete or weaken a test, catch and ignore an exception, or report something as tested that you did not run.

## Rules

- Search for an existing composable or helper before you write a new one. Change only what the feature needs: no reformatting, renaming or cleanup elsewhere.
- Files saved by older versions must still load. Add a test with an old file whenever a format changes.
- Do not add dependencies or modules. The app is packaged offline by NixOS with a pinned dependency list.
- `Exchange.kt` is identical in this app and in `DnD-Fight-Manager-KMP` (expected in the folder next to this one). It may use only the JDK. Change both copies together and raise `FORMAT_VERSION` if an older app would misunderstand the new files.
- Automation of something the user does by hand is optional and off by default. Ask before replacing or deleting the user's work.
- Do file work in `withContext(Dispatchers.IO)` and show failures to the user. Rethrow `CancellationException`.
- Set text colors explicitly, also for disabled buttons. The defaults are often unreadable here.
- Comments explain why, not what. Write them in English.
- Tests and experiments must never touch the user's real data in `~/.dungeon-master-manager` and `~/.dnd-exchange`. Gradle tests already use a separate home folder.

## Where things are

Code is in `shared/src/commonMain/kotlin/de/luca/dungeon_master_manager/`, the `main` function in `desktopApp`, tests in `shared/src/jvmTest/`.

- `data/`: files, settings and logic without UI. `ProjectRepository` (campaigns), `DatabaseHelper` (entities), `DocumentSaver` (autosave), `NotificationCenter` (messages to the user), `FightLauncher`, `EntityInbox`, `FightResults` (exchange with the Fight Manager)
- `viewmodel/`: `ProjectEditorViewModel`, `EntityViewModel`, `ProjectLauncherViewModel`
- `ui/`: one file per screen or dialog, with `ui/map/` and `ui/pdf/`. `MarkdownEditor.kt`, `ProjectEditorScreen.kt` and `MapViewer.kt` are over 1,600 lines: search in them instead of reading them completely
- `ui/theme/`: `GrimoireColors`, `GrimoireComponents`, `GrimoireEffects`. Use these for all new UI

## Recipes

- **New text:** add it to `i18n/Strings.kt`, `EnglishStrings.kt` and `GermanStrings.kt`, then use `strings.<group>.<name>`. Never write UI text directly in the code.
- **New shortcut:** add an ID to `KeybindingAction` and an entry to `KeybindingRegistry` in `data/KeybindingSettings.kt`, with texts in all languages.
- **New database column:** add it at the end of the table in `Entity.sq` and to the column list in `DatabaseHelper.createDatabase`, which upgrades old databases. Write it with its own query, like `updateWounds`, so other edits keep it. Tests that create an `Entity` directly need the new value too. Upgrade test: `StartFightTest`.
- **Message to the user:** `NotificationCenter.success/warning/error`. For work that can fail: `NotificationCenter.reportingFailure(problem) { ... }`.
- **Writing a file:** `writeTextAtomically`, so a crash leaves no half-written file.
- **UI test:** use `UiDriver` (clicks by label, types, waits for text). Example: `StartFightTest`. `screenshot(file)` saves a picture: look at it if you can see images.

## Report when done

In a few lines: what works and how to use it, what differs from the plan, what you tested and how, what nobody tested. If you could not look at the UI yourself, say so and list what the user should click through.
