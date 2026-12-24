# Kotlin rebuild: Stage B, follow-ups K7–K10

## 1. Branch, date and status

Branch `fix/kotlin-stage-b-follow-ups` (from `main`, `5f494b8`), 24 December 2026, on laptopA with the A15. **Done.** Nothing is committed. Only `frontends/android/` and `docs/` changed. `origin/main` had not moved before the report, so there was nothing to join.

The findings, with their outcomes: [stage-b-check.md](../../../plans/kotlin-android-rebuild/stage-b-check.md#k7k10-the-follow-up).

***Next:*** the owner runs the block of commands and pushes. laptopA's next chat is Stage C, BUILD chat 2, once laptopB's Stage C, BUILD chat 1 is in `main`.

## 2. Owner decisions

No new ones.

## 3. What the app does now

In **Habits Pen (new)**:

- Switching the phone between 12 and 24 hours changes every time in the app at once, also while it is open.
- With several hundred habits, opening the Tiles tab, Group mode, Edit layout and large Groups no longer makes the app stand still. What can be seen comes first; the rest follows unnoticed.
- Turning the phone keeps an open Routine card open, keeps the card in the middle, and keeps the month the calendar shows. On another day the cards start afresh.

The list said that turning closes the calendar. It didn't: the calendar stayed open but jumped back to the current month.

## 4. What was checked

- **`.\gradlew.bat check`:** GitHub's command, `check :app:assemblePreview`: *BUILD SUCCESSFUL in 8m 21s*, 765 tasks. How many tests: `config/test-counts.properties`. No recorded picture changed.
- **Tests seen to fail before the repair:** opening Edit layout and opening a large Group (TodayRecompositionTest); the first look at Tiles, many small Groups, Group mode and Archived, times (ManyTilesTest); the open Routine card and the calendar's month (TurnedPhoneTest).
- **On the A15:** the clock switched while Today, Tiles and Routines were open; the phone turned and turned back with a card and the calendar open, and deep in the list of Tiles; pictures while scrolling fast and while a Group folds: no holes.

Longest pause on the A15, 320 habits in 128 Groups (a Group of 128 for the two Group rows), a separate copy of the app. After the measuring five lines were tidied for the style rules, without a change in what they do:

| Action | Before | Now |
|---|---|---|
| First look at Tiles | 580–619 ms | 47–50 ms |
| App start, while the tabs are prepared | 468 ms | 69 ms |
| Group mode on | 538 ms | 92 ms |
| Open Edit layout | 628–787 ms | 48–64 ms |
| Leave Edit layout | about 195 ms | 41–42 ms |
| Close a large Group on Today | 640–792 ms | 74–80 ms |
| Open a large Group on Today | 471–481 ms | 51–66 ms |
| Scroll Tiles, slow and fast | 22–37 ms | 21–24 ms |
| **Reorder on Tiles** | **651 ms** | **544 ms** (not repaired, see 7) |

### Not run

- **Anything on the A01**, which is with laptopB. The 2 seconds of K9 were measured there, so the gain on that phone is still to be seen.
- TalkBack through a long list of Tiles. Rows further than about one screen away follow a moment later.
- Backend, web and Flutter suites: none of their code changed.

### Not proven

- For three new tests (the card in the middle, the card's clock, a list turned deep in the middle) it isn't clear that they failed before because of the fault itself; the first two behaviours were seen on the phone.
- The pictures on GitHub's Linux machines, until the push.

## 5. Owner actions

- Run the block of commands from the report, then push.
- **Phone:** the A15 has the new `preview` build of Habits Pen (new), with its data as before. The measuring copy is removed and the settings changed for tests (clock, rotation, animations) are back. Today's app wasn't touched.

## 6. Scope

K7–K10 of the Stage B check. No scoring, ADR, `GLOSSARY.md`, library version or lint rule changed.

**For the other laptop:** no module of laptopB changed. New and useful for Settings and Stats: read `HpTheme.is24Hour` wherever a time is written (`isPhone24HourFormat` is gone from outside the design system), and keep what someone opened with `rememberSaveable`. `NearColumn`, for lists of hundreds of rows, lives in `:feature:tiles`; if Settings or Stats need it, ask laptopA to move it to `:core:ui`.

## 7. Follow-up

- **Reorder on Tiles** still builds every row at once: about half a second on the A15 with 320 habits. It was not in the list.
- Measure K8 and K9 on the A01 when it is next connected.

## 8. Files changed

Under `frontends/android/` unless said.

- **`core/designsystem/`:** `PhoneClock` (new), `HpTheme`, `HpTimeStepper`; `PhoneClockTest` (new).
- **`core/ui/`:** `RoutineText`.
- **`feature/today/`:** `FarTiles`, `GridLayout`, `GridMover`, `GridScene`, `TodayGrid`, `TodayHeader`, `CardTitle`, `CarouselState`, `RoutineCarousel`; `TodayRecompositionTest`, `TurnedPhoneTest` (new).
- **`feature/tiles/`:** `NearColumn` (new), `HabitRows`, `HabitsPane`, `RoutinesPane`, `Timeline`, `RoutinePreview`; `ManyTilesTest` (new).
- `config/test-counts.properties`, `AGENTS.md`.
- **Docs:** `docs/plans/kotlin-android-rebuild/{README.md,stage-b.md,stage-b-check.md}`, this log.
