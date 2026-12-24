# Kotlin rebuild: Stage B, CHECK + FIX

## 1. Branch, date and status

Branch `fix/kotlin-stage-b-check` (from `main`, `b52526a`), 23–24 December 2026, on laptopA with both phones. **Done.** Nothing is committed. Only `frontends/android/` and `docs/` changed. `origin/main` had not moved before the report, so there was nothing to join.

The findings, with their outcomes: [stage-b-check.md](../../../plans/kotlin-android-rebuild/stage-b-check.md).

***Next:*** the owner runs the block of commands and pushes. laptopA's next chat is Stage C, BUILD chat 2, once laptopB's Stage C, BUILD chat 1 is in `main`.

## 2. Owner decisions

No new ones. Where the plan and today's app differed, today's app won (K10); the plan is corrected in three places.

## 3. What the app does now

In **Habits Pen (new)**:

- A double tap on **Add** or **Save** saves once.
- Quick taps on a Tile, a timeline chip or the Completed heading all count.
- A tick no longer makes the app pause while the Tile moves to Completed.
- Sideways, nothing lies under the phone's own buttons or the camera.
- Back ends Reorder and Group mode. Swiping between tabs is off only while the tab in view is in such a mode.
- Quick flicks arrive, on tabs, weeks, Routine cards and **Habits | Routines**, also on a slow phone. That switch pauses less.
- Long Arabic and Urdu names keep all their letters.
- The flame stays lit when a percentage is let go. After the phone slept over midnight, Today shows the new day at once.
- Smaller things: the editor's title and times fit at large text, button heights and colours are as in today's app, TalkBack says whether Archived is open, and an order that couldn't be saved goes back.

## 4. What was checked

- **`.\gradlew.bat check`:** *BUILD SUCCESSFUL in 5m 31s*, 587 tasks. GitHub's command, `check :app:assemblePreview`, in a clean copy of the working tree: *BUILD SUCCESSFUL in 7m 58s*, 765 tasks, 627 tests (was 601).
- Every *must fix* and *should fix* has a test. The list names those that were seen to fail before the repair. The lost letter of S7 shows only on a phone, so its test covers the rule, not the picture.
- **On the A01, final build:** double Add, one and two arrow taps, ten flicks of 60–120 ms (all arrive), Arabic names on Today, Tiles and in the editor, a percentage filmed while it was let go, a Routine's editor at 2× text, ticks and speed. Sideways and Back in Reorder were looked at on the build before it; their code was only reformatted after that.
- **On the A15:** double Add, Back in Reorder, ticks, the habit editor's buttons.

| Longest pause of a tick, heavy sample | Before | Now |
|---|---|---|
| A15 | 89–110 ms | 18–46 ms |
| A01 | 150–200 ms | 42–97 ms |

### Not run

- TalkBack's voice itself, a phone call in between, a second finger during a drag, the first day of history and 29 February on a phone.
- 128 Groups on a phone. Today's app with several hundred habits, as a comparison.
- Very long time ranges (*"11:30 AM–12:45 PM"*) at 2× text on a phone.
- Backend, web and Flutter suites: none of their code changed.

### Not proven

- The pictures on GitHub's Linux machines, until the push.
- A real night: that Today changes its day after the phone slept is covered by tests only.
- Flicks were sent by `adb`, not by a finger.

## 5. Owner actions

- Run the block of commands from the report, then push.
- **Phones:** both have the repaired `preview` build. The A15's sample is as before (test habit deleted, today's ticks taken back). The A01's Habits Pen (new) was started afresh and holds the heavy sample as a guest. Today's app was only opened and looked at. Settings changed for tests (text size, rotation, animations) are back.

## 6. Scope

Stage B, part CHECK + FIX. `frontends/mobile/` was read, not edited. No scoring, ADR, `GLOSSARY.md`, version or lint rule changed.

**For the other laptop:** no module of laptopB changed. New and useful for Settings and Stats: `hpSideInsets()` for anything at the screen's edge, `.forName(name)` for names people typed, and the section *Habits That Keep Screens Right* in [frontends/android/AGENTS.md](../../../../frontends/android/AGENTS.md).

## 7. Follow-up

- **K7–K10** of the list: the 12/24-hour setting is noticed only after a restart of the screen; opening Edit layout or a large folded Group builds many Tiles at once; with 310 habits the first look at Tiles takes about 2 seconds on the A01; turning the phone closes an open Routine card and the calendar.
- Opening and closing an editor measured 5.9 % late frames on the A01 in one run (4.3 % before). Stage F measures it properly.
- A second tap on a Reorder arrow, after the list has moved, hits the row now under the finger. Today's app does the same.
- A drag from an earlier Routine card past the last one doesn't become a tab swipe (known from chat 3).
- **On this PC:** a Gradle process from before this chat keeps build files open, so `install_phone_build.ps1` can fail with *"being used by another process"*. `.\gradlew.bat --stop` ends it.

## 8. Files changed

Under `frontends/android/` unless said.

- **`app/`:** `AppRoot`, `HomeLinks` (new, taken out of `AppRoot`), `HomeShell`, `HpBottomBar`, `ShellController`; `ShellTest`, `ShellSwipeTest`, `SideInsetsTest` (new).
- **`core/designsystem/`:** `HpSlideGestures`, `HpSlidePager`, `HpSheet`, `HpToastHost`, `HpEditorHeader`, `HpFormParts`, `HpFoldHeading`, `SideInsets` (new), `NameStyle` (new); `HpSlidePagerTest`, `NameStyleTest` (new).
- **`core/ui/`:** `HabitTile`; `TilePercentTest` (new).
- **`feature/today/`:** view model, writes, session, state, content, grid, + menu, Routine cards, `TodayTab`; tests, `TodayQuickTapsTest` (new).
- **`feature/tiles/`:** both editors, the tab's view model, writes, session, state and lists, `TilesTab`, strings; tests, `TilesTabTest` (new), one picture.
- **`feature/auth/`:** `WelcomeScreen`.
- `config/test-counts.properties`, `AGENTS.md`.
- **Docs:** `docs/README.md`, `docs/plans/README.md`, `docs/plans/kotlin-android-rebuild/{README.md,stage-b.md,stage-b-screens.md,stage-b-check.md}` (the last one new), this log.
