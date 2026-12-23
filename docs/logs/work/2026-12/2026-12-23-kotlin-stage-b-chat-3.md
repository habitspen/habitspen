# Kotlin rebuild: Stage B, chat 3 — Today, Routine cards, Edit layout, Welcome (B6–B8)

## 1. Branch, date and status

Branch `feat/kotlin-b3-today-and-welcome` (from `main`, `fcd6ed4`), 23 December 2026, on laptopA. **Done.** All three slices are built and green, also together with laptopB's work.

- **B6 · Today's header and Tiles:** done.
- **B7 · Routine cards, parts, Edit layout, celebration:** done.
- **B8 · Welcome, and the comparison with today's app:** done on the A15. The A01 was not connected (see *Not run*).
- Nothing is committed. Nothing outside `frontends/android/`, `docs/` and the root `AGENTS.md` changed.
- **Joined with `be9af55`** (laptopB: missing checksums, a steadier `CrashRecoveryTest`), tested in a temporary copy before the commit. Nothing clashed; both had changed only `frontends/android/AGENTS.md`, in different places.

***Next:*** the owner runs the one block of commands and pushes. Then Stage B, part CHECK + FIX, in a fresh chat on laptopA.

## 2. Owner decisions

- **K18:** git commands always come in one single block (add, commit, merge, delete the branch), from every agent. Written into the root `AGENTS.md`, the playbook and [two-laptops.md §5](../../../plans/kotlin-android-rebuild/two-laptops.md#5-start-finish-join), which now has the agent test a join before the report.
- Otherwise no new ones. Follows [stage-b.md](../../../plans/kotlin-android-rebuild/stage-b.md) and [stage-b-screens.md](../../../plans/kotlin-android-rebuild/stage-b-screens.md). Where the plan and today's app differed in a detail, today's app won (K10).
- The owner asked to keep clear of laptopB's pipeline repair. `verification-metadata.xml` and `.github/` were not touched.

## 3. What the app does now

In **Habits Pen (new)**:

- **Welcome** opens on a fresh install, with its playing preview and *Try it first*. *Start without an account* leads to Today. *Log in* says that it comes in a later stage.
- **Today:** the date, score ring, week strip and month calendar; other days, with days to come as previews.
- **Tiles** of all three kinds, ticked in place, with Groups and the Completed section. Clearing a habit that has a note offers *Undo*.
- **Routine cards** to swipe, open and tick, with the dots and *Current*.
- **Edit layout:** hold a Tile to move it, or make it wide or small. A Tile never leaves its part or Group.
- **The + menu**, and **the celebration** on a perfect day.
- The plain test screen of Stage A is gone.

### Found and repaired while comparing and trying

- **Empty Tiles.** When Android rebuilt the app while another tab was open (as when the navigation bar changes), Today could come back with its Tiles blank until the next scroll. `FarTilesTest` failed before the repair and passes now; also repeated on the A15.
- *Write about today* was filled; it is grey, as in today's app.
- Small pill buttons had the wrong text size, and scrolled content ended below the status bar.
- At 2× text a taller neighbour card covered *Current*.

## 4. What was checked

- **`.\gradlew.bat check`:** *BUILD SUCCESSFUL in 2m 51s*, 583 tasks, 601 tests (was 499). The last code change came before this run.
- **The state joined with laptopB's work:** GitHub's command, `check :app:assemblePreview`: *BUILD SUCCESSFUL in 5m 25s*, 765 tasks. laptopB changed nothing that goes into the app, so the build on the A15 is the joined one.
- **New tests:** Today's view model and screen, the grid and its movement, Edit layout, carousel, celebration, far Tiles, redraw counts, Tile packing, Welcome, `ModeTest`.
- **Pictures:** 46 older ones changed through shared line heights and pill text, and new ones for Today and Welcome.
- **No new libraries:** the lock files name the same 412 as before.

### By hand on the A15 (`RF8WC04AAZY`), `preview` build

| What | What happened |
|---|---|
| Beside today's app, same heavy sample: Today in all four themes, scrolled, calendar, + menu, day to come, open card, Edit layout, empty Today, Welcome, Tiles list (Dark), Today at 2× text | equal within about a pixel after the repairs |
| Editor sheet dragged half-way with the keyboard open; swiped down | returns; closes |
| A swipe let go half-way, a flick, a slow long drag, a tap on a far tab | each ends where it should; one exception under *Follow-up* |
| Back | keyboard first, then the sheet; leaves Edit layout; Settings → Today; then leaves the app |
| *Undo* after clearing a habit with a note | tick back; the note's return is covered by a test |
| Last row, three buttons and gestures | reachable above the tab bar on Today and Tiles |
| *Remove animations* on Welcome and Today; *Reduce motion* on Today | stands still / calm, everything usable |
| Closed by Android with an unsaved edit open | opens on Today, data intact, the unsaved edit gone |
| A Tile dragged in Edit layout | trades places; kept after a restart |
| Names for TalkBack on Today and in Edit layout (read from the screen's structure) | present, also for days, cards and tabs |
| Welcome → first habit → tick | perfect day: ring to 100, crown, flame, toast |

### Speed on the A15 (late frames, heavy sample, 60 Hz, each action ten times, one run)

| Action | New app | Today's app |
|---|---|---|
| Scroll Today | 0.8 % | 0.0 % |
| Swipe weeks | 1.8 % | 3.4 % |
| Swipe Routine cards | 1.8 % | 0.6 % |
| Open and close a card | 2.7 % | 2.0 % |
| Tick in an open card | 3.4 % | not measured |
| Edit layout in and out | 3.0 % | 6.5 % |
| Month calendar | 2.2 % | 4.2 % |
| + menu | 2.0 % | 2.3 % |
| Change tabs | 0.3 % | 0.2 % |

All are under the 5 % aim.

### Not run

- **Everything on the A01** (it is with laptopB): moving Tiles, speed, small screen, the comparison. CHECK + FIX begins with it.
- TalkBack itself, spoken. The Tiles list and both editors in Black and Liquid Glass, and at 2× text, on a phone (pictures only).
- Backend, web and Flutter suites: none of their code changed.

### Not proven

- The pictures on GitHub's Linux machines.
- Speed after the empty-Tiles repair, and any speed figure beyond one run.
- Today with several hundred habits.

## 5. Owner actions

- Run the block of commands from the report, then push.
- **On the A15:** Habits Pen (new) holds made-up sample habits; three are ticked for 23 December and *Journal 2* and *Journal 3* changed places. Today's app's data is unchanged. The work profile used for fresh starts is removed; text size, animations and navigation buttons are as before.

## 6. Scope

Stage B, part BUILD, chat 3 (B6–B8). `frontends/mobile/` was read, not edited. No ADR or `GLOSSARY.md` entry was touched.

**For the other laptop:** nothing in laptopB's modules changed. `HabitTileActions.onOpen` in `:core:ui` may now be empty (a Tile without a way to open it).

## 7. Follow-up

For CHECK + FIX:

- With 50 habits, a very short flick (60–120 ms, sent by `adb`) from Routines back to Habits is ignored, because building the Habits page pauses for more than 40 ms. At 180–260 ms it worked 4 of 4 times. It belongs to the pause noted in chat 2.
- Still open from chat 2: that pause on the A01, opening an editor on the A15 at 5 %, *"Medium"* cut at 2× text.

Small differences from today's app, left as they are:

- A drag that begins on an earlier Routine card and goes past the last one doesn't become a tab swipe.
- *"Write about today · 2"* (the count) comes with the Journal in Stage C. The spinner is a steady arc.
- After Android rebuilds the app, today's app jumps to the top of Today; the new one stays near where it was, but not exactly there.

Seen in today's app (Flutter), not changed:

- After a theme change, Tile icons keep the old theme's colours until a restart.
- In dark themes there is a light strip behind the phone's buttons.

## 8. Files changed

All under `frontends/android/` unless said.

- **New modules `feature/today/` and `feature/auth/`,** with strings, tests and pictures.
- **`core/ui/`:** the shared Tile (`tile/`), week strip and calendar (`week/`), `ScaleDown`, Routine texts, tests.
- **`core/designsystem/`:** buttons, swatches, day picker, fold heading, form parts and other controls, type, colours, motion, celebration ring, rolling number, tests and pictures.
- **`core/testing-android/`:** `ScreenshotRule` (window height).
- **`feature/tiles/`:** the *Move* button, timeline and shared parts; pictures.
- **`app/`:** `AppRoot`, `AppViewModel`, `MainActivity`, `TodayToasts` (new), `ModeTest` (new), strings, pictures; the `trial` package is deleted.
- **Build:** `settings.gradle.kts`, `app/build.gradle.kts`, `core/ui/build.gradle.kts`, lock files, `config/test-counts.properties`.
- **Docs:** `frontends/android/AGENTS.md`, root `AGENTS.md`, `docs/plans/kotlin-android-rebuild/{README.md,01-charter-and-parity.md,two-laptops.md}`, `docs/trackers/decisions-ui-and-product.md`, this log.
