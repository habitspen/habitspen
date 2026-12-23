# Kotlin rebuild: Stage B, chat 2 — saving, both editors, the Tiles tab (B4–B5)

## 1. Branch, date and status

Branch `feat/kotlin-b2-tiles-and-editors` (from `main`), 23 December 2026. **Done.** Both slices are built and green.

- **B4 · Saving, and both editors:** done.
- **B5 · The Tiles tab:** done.
- Nothing is committed. Nothing outside `frontends/android/`, `docs/` and the root `AGENTS.md` changed, so no CI job other than *Kotlin app checks* is affected and nothing changes for users with the next push (every push still deploys).

## 2. Owner decisions

- No new ones. Follows [stage-b.md](../../../plans/kotlin-android-rebuild/stage-b.md), [stage-b-screens.md](../../../plans/kotlin-android-rebuild/stage-b-screens.md) and the choices C21–C23 written there.
- Where the plan and today's app differed in a detail of look or wording, today's app won (K10).

## 3. What the app does now

In **Habits Pen (new)**, the Tiles tab works as it does in today's app:

- **New habit and edit habit:** live preview, name, type (fixed once saved), icons, colour, days, More options (importance, Routines, Group, reminder time), Archive with Undo, Delete with a question.
- **New routine and edit routine:** live preview, start and end time, habits, icon, colour, ring days, sound and vibration choice.
- **Leaving with changes** asks *"Discard unsaved changes?"*.
- **Habits list:** rows with their Group, a fold for each Group and for Archived (with Restore).
- **Group:** select habits and move them to a Group or a new one; rename or delete a Group.
- **Reorder:** drag a habit or a Group, or use the arrows.
- **Routines** list and **Today's timeline**, where habits can be ticked.
- **Settings › For testing:** *Load sample data* reads a made-up backup file (only while the app has no habits).

Not yet: the sound and vibration previews (Stage D), *View history & stats* opens a placeholder (Stage C), and Today is still the plain test screen (chat 3).

### Differences from today's app, found and repaired

Both apps were compared side by side on the A15 with the same data. Repaired:

- Text in the new app was tighter than today's: letter spacing and line height now match.
- Segmented controls, small pill buttons, rows, timeline, reorder rows, the empty screen.
- Editors: side margins were doubled, the percent preview showed `60%%`, the time stepper and icon grid were the wrong size, the name field was low.
- A new habit started with the wrong icon (now the sun).
- The delete and discard questions were two buttons side by side; now stacked at the bottom, with today's words.
- *"6:30 – 8:00"* is now *"6:30–8:00"*.
- **A fault from chat 1:** with three-button navigation, the last row of a list stayed hidden under the tab bar.

## 4. What was checked

- **`.\gradlew.bat check`** passes: 499 tests (was 426), format, detekt, Lint, stability, locks.
- **New tests:** each write against a real database file, `KeepThePastTest` (a weekday change alters no earlier day), refusal texts, both editors, the Tiles view model, Group mode, Reorder, redraw counts, two new Lint rules (HP01 feature visibility, HP12 ViewModel shape).
- **Pictures:** 28 new for `:feature:tiles`, 18 older ones changed by the shared look repairs. All were looked at.
- **A15 (`RF8WC04AAZY`)**, `preview` build, small and heavy sample, beside today's app: habits list, end of list, timeline, Routines, Group mode, Reorder, Move sheet, habit editor, new habit, routine editor, edit group, delete question.
- **A01 (`R9PN108PDGJ`)**, fresh start, beside today's app: empty screen, list (small and heavy sample), both editors.
- **Used by hand on the A01:** drag to reorder (kept after a restart), discard question with the keyboard up, move to a Group, fold a Group, archive and Undo. Adding and deleting a habit and a Routine were used on the A15.

### Speed (late frames, each action ten times, heavy sample, 60 Hz)

Two runs each; method in [stage-b.md §6.2](../../../plans/kotlin-android-rebuild/stage-b.md).

| Action | A15 new | A15 today's | A01 new | A01 today's |
|---|---|---|---|---|
| Open and close the habit editor | 5.0 %, 5.0 % | 2.8 %, 3.6 % | 4.9 %, 3.8 % | 3.8 %, 5.0 % |
| Switch Habits / Routines | 4.3 %, 4.3 % | 2.1 %, 0.5 % | 5.3 %, 4.7 % | 3.6 %, 4.1 % |
| Scroll the list | 0.4 %, 0.2 % | 0.5 %, 0.5 % | 0.6 %, 0.9 % | 1.2 %, 1.0 % |

The longest single pause on the A01 while switching was 184 ms (today's app: 34–67 ms).

### Not run

- Backend, web and Flutter suites: none of their code changed.
- Dark, Black, Glass, 2× text, TalkBack, Reduce motion and Remove animations on the phones for the new screens (themes and 2× text are covered by pictures only).

### Not proven

- The pictures on GitHub's Linux machines.
- A list of several hundred habits.
- Speed after the last spacing and wording repairs (they change no movement).

## 5. Owner actions

- Try **Habits Pen (new)** on either phone.
- Run the git commands from the report, then start chat 3 with the text in [the playbook §3](../../../plans/kotlin-android-rebuild/README.md).
- **Phones:** today's app on both was an empty guest and now holds made-up sample habits. The new app holds sample habits too. Two sample files sit in each phone's `Download` folder.

## 6. Scope

Stage B, part BUILD, chat 2 (slices B4 and B5). `frontends/mobile/` was read, not edited. No ADR or `GLOSSARY.md` entry was touched.

**Plan corrected:** stage-b.md S8 asked for lazy lists on Tiles. The tab's two panes slide side by side, so it is one scrolling column with a key per row.

## 7. Follow-up

For CHECK + FIX:

- Switching to Routines pauses briefly on the A01, apparently the first time; editor opening on the A15 sits at the 5 % aim, not under it.
- Tiles builds all its rows at once, so several hundred habits may open slowly.
- At the bottom of an editor, today's app shows content fading under the phone's buttons; the new one ends above them.
- At 2× text, *"Medium"* shows as *"Me…"* (since chat 1) and the *"Edit routine"* title is cut. Today's app was not checked for the same.

## 8. Files changed

All under `frontends/android/` unless said.

- **New module `feature/tiles/`:** `editor/`, `habit/`, `routine/`, `tab/`, `navigation/`, strings, tests and pictures.
- **New module `core/ui/`:** words shared by screens and `SheetGuard`, with a test.
- **`core/data/`:** `HabitWrites`, `RoutineWrites`, `GroupWrites`, `Edits`, `HabitStore`, `WriteResult`, tests.
- **`core/database/`:** `EntryTable`, `GroupTable`, `JournalEntryTable`, `WriteTx`. **`core/domain/`:** `LimitChecks`.
- **`core/designsystem/`:** `HpEditorHeader` and `HpFoldHeading` (new), the controls, sheet, dialogs, toast, type, tokens, strings, tests and pictures.
- **`core/testing-android/`:** `SampleSnapshot`.
- **`app/`:** `AppRoot`, `AppViewModel`, `MainActivity`, navigation keys, shell, `TilesToasts` and `notyet/SampleLoader` (new), trial view model, strings, tests and pictures.
- **Build and checks:** `HabitspenAndroidFeaturePlugin`, `FeaturePublicApiDetector`, `ViewModelShapeDetector` and tests, `settings.gradle.kts`, `libs.versions.toml`, lock files, test counts, `tool/make_sample_backup.py`.
- **Docs:** `frontends/android/AGENTS.md`, root `AGENTS.md` (test count), `docs/plans/kotlin-android-rebuild/{README.md,stage-b.md}`, this log.
