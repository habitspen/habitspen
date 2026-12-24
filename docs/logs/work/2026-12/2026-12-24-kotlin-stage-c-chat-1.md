# Kotlin Stage C, BUILD chat 1: under the screens

## 1. Branch, date and status

`feat/kotlin-c1-under-the-screens` · laptopB · 24 Dec 2026 · **Done**, all three slices, and joined with the two Stage B repair commits the other laptop pushed during the chat. Model: Claude Sonnet 5.6.

## 2. Owner decisions

**K19:** fix the bold-and-italic fault (§7) in all three apps, as separate work.

## 3. What the app does now

- **C1.** A tap on a Tile's icon slides a page in (*‹ Today*, *Comes in a later stage of the new app.*); Back and *‹ Today* slide it out; the tab bar is hidden on it. *Write about today* opens a sheet with the same sentence. Under it: journals, entries and prompts can be written, read, searched and counted, and the app reads and writes entry text (bold, italic, underline, bullets, `#tags`) as today's app does.
- **C2.** A backup file written by today's app can be restored, and the new app writes the same file back, byte for byte. Restoring replaces everything on the phone in one step: if anything fails, nothing changes. There is no screen for it yet (Stage D); *Load sample data* in Settings now goes through the restore, so it replaces what is on the phone.
- **C3.** The new app can write the two CSV files today's app writes, byte for byte, and take in what today's app takes: a Habits Pen file, its habits and journal CSV files, and Loop's CSV or ZIP, either adding to what is on the phone or replacing it. All or nothing. There is no screen for it yet (Settings, BUILD chat 3), so nothing new shows on the phone.

## 4. What was checked

### C1

- `./gradlew resolveAllDependencies check :app:assemblePreview --write-locks --no-configuration-cache`: `BUILD SUCCESSFUL in 15m 14s`, `957 actionable tasks: 250 executed, 37 from cache, 670 up-to-date`.
- Tests before → after: `:app` 32 → 44, `:core:data` 67 → 86, `:core:database` 40 → 41, `:core:domain` 179 → 206, `:core:model` 34 → 38, `:core:ui` 9 → 11.
- Flutter's own answers for entry text come from `frontends/android/tooling/flutter-answers/`, run with **Flutter 3.50.4** (laptopB has that one, the plan names 3.47.9).
- On the A01 (preview build, data of the earlier heavy sample): tile icon → page with the bar hidden; screenshots half-way through both slides with animations slowed, then the setting put back; system Back and *‹ Today* close it; *Write about today* opens the sheet and Back closes it; the Journal tab shows its placeholder; nothing in the crash log.

***Next:*** C2, backup and restore (`stage-c.md §3.3` and §4, `04b §1–§3`).

### C2

- Same command with `-PupdateTestCounts`: `BUILD SUCCESSFUL in 9m 51s`, `981 actionable tasks: 240 executed, 9 from cache, 732 up-to-date`.
- Tests before → after: `:app` 44 → 45, `:core:data` 86 → 103, `:core:database` 41 → 47, `:core:importer` new, 17.
- Today's app's own answers for 8 backup files and the files it refuses, saved by `tooling/flutter-answers/save_backup_answers.dart`.
- A full phone (1,024 habits, 365,000 logged days) is restored and saved again with a 64 MB memory limit on the PC.
- On the A01: a 1 MB and a 13 MB backup written by today's app's code restored through *Load sample data*; habits and Routines showed, nothing in the crash log, 70 MB of memory in use afterwards.
- *Not proven:* how long the 13 MB restore takes on the A01 (the app gives no sign when it ends; it had ended about half a minute later). Journal entries can't be looked at on a phone until the Journal screens exist; the restore itself refuses to finish unless every table holds what the file did.
- *Not here:* reading a saved file back before saying "saved" (C18) belongs to the screen of Stage D.
- **Changed from Stage A to stay within that memory:** loading the snapshot lets go of its rows sooner and keeps one object a day. The test of 365,000 stored days now sets up one habit at a time, because `:core:data` tests run with 64 MB.

***Next:*** C3, CSV files and imports (`stage-c.md §3.3` and §4, `04b §4–§5`).

### C3

- Same command with `-PupdateTestCounts`: `BUILD SUCCESSFUL in 13m 25s`, `981 actionable tasks: 330 executed, 32 from cache, 619 up-to-date`.
- Tests before → after: `:core:data` 103 → 108, `:core:database` 47 → 49, `:core:domain` 206 → 209, `:core:importer` 17 → 38.
- Today's app's own answers for 23 import files, saved by `tooling/flutter-answers/save_import_answers.dart`; its CSV files for 8 sets of data are compared byte for byte.
- A day listed twice in a Loop file: today's app lists both rows while asking and stores the later one; the new app keeps the later one from the start. The test compares what is stored.
- Added to `04b §5`: a CSV or Loop row dated after tomorrow is skipped (a phone that stored it could not restore its own backup), and a U+0000 in a cell is dropped.
- A merge that would pass 365,000 logged habit-days is refused with the server's sentence (`03 §7.3`). That text is in `:core:ui`, laptopA's module.
- *Phone:* nothing new to see. Habits Pen (new) on the A01 was cleared and started fresh; *Load sample data* restored the 13 MB sample within about 7 seconds, the habits were still there after closing and reopening, nothing in the crash log, 64 MB of memory in use. Today's app was not touched.
- *By hand on the A01, for what this chat put on screen:* the *Write about today* sheet stayed after a short drag and closed after a long one; with *Reduce motion* the habit page was fully there in a screenshot taken right after the tap (the setting was then put back); the last button on Today could be reached above the tab bar with three-button navigation.
- *Not run by hand:* gesture navigation, *Remove animations*, tab swipes and toasts with Undo (this chat changed none of them).
- *Not run:* imports and CSV exports on a phone (no screen for them yet); web, server and Flutter tests (nothing of theirs changed).
- *Not proven:* how long a large import takes on a phone.

***Joined with `2b6950c`*** (the other laptop's two repair commits)

- Three clashes: `HabitRows.kt` (its new list of near rows, with the archived name's tap of C1), the module table in `AGENTS.md`, the test counts.
- Full check on the joined code: `BUILD SUCCESSFUL in 9m 37s`. Test counts are the sum of both sides: `:app` 46, `:core:designsystem` 48, `:feature:tiles` 70, `:feature:today` 105.
- On the A01: a habit archived, the Archived fold opened, its name opened the placeholder page (*‹ Tiles*), *Restore* brought it back with its message; swiping between tabs; a Tile's icon on Today opened the page; no crashes.

***Next:*** nothing in this chat. Stage C, BUILD chats 2 (laptopA) and 3 (laptopB), once this is in `main`.

## For the other laptop

- The two Stage B repair commits and this chat both changed `feature/tiles/.../HabitRows.kt`, `frontends/android/AGENTS.md` and `config/test-counts.properties`. They were joined as above.
- Changed in your modules: `:core:ui` (one refusal text), the shell and the Tiles and Today tabs for the doors of C1 (`stage-c.md §3`).

## 5. Owner actions

Run the report's last commands, then `git push origin main`.

## 6. Scope

`frontends/android/` and `docs/` only.

## 7. Follow-up

- **A fault in today's app and on the website** (K19, to be fixed as separate work): bold and italic on the same words are saved as `***Wow***` and come back as `*Wow*` with stray asterisks; italic directly followed by bold loses the bold. The new app does the same until that work.

## 8. Files changed

In `frontends/android/`:

- `core/importer/` (new module): backup format, CSV writer and reader, the five imports, and their tests.
- `core/data/`, `core/database/`: backups, restore, imports, CSV exports, the staged file, journal reads and writes.
- `core/model/`, `core/domain/`: journal records, entry text, limits for journals and imports.
- `core/ui/`, `core/designsystem/`: journal drawings and words, one refusal text.
- `app/`, `feature/today/`, `feature/tiles/`, `feature/journal/`, `feature/stats/`: the doors between screens.
- `core/testing/`, `tooling/flutter-answers/`, `tool/make_sample_backup.py`: today's app's saved answers and the sample files.
- `AGENTS.md`, `config/test-counts.properties`, `settings.gradle.kts`, build files and lock files.

In `docs/`: `plans/kotlin-android-rebuild/` (`README.md`, `03`, `04b`), `trackers/decisions-ui-and-product.md` and this log.
