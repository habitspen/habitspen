# Kotlin rebuild: Stage B, the last leftovers

## 1. Branch, date and status

Branch `fix/kotlin-stage-b-leftovers` (from `main`, `d2e87d3`), 24 December 2026, on laptopA with the A15. **Done.** Nothing is committed. Only `frontends/android/` and `docs/` changed. laptopB was building Stage C, BUILD chat 1 at the same time.

GitHub's checks for the newest push to `main` were all green, *Kotlin app checks* included.

The findings: [stage-b-check.md](../../../plans/kotlin-android-rebuild/stage-b-check.md#the-last-leftovers).

***Next:*** the owner runs the block of commands and pushes. laptopA's next chat is Stage C, BUILD chat 2, once laptopB's Stage C, BUILD chat 1 is in `main`.

## 2. Owner decisions

No new ones.

## 3. What the app does now

In **Habits Pen (new)**:

- **Reorder on Tiles** opens without a noticeable stop, also with several hundred habits. Dragging, the arrows, TalkBack and Back work as before. A second finger on another handle no longer spoils a running drag.
- **The importance word "Medium"** shows whole at large text: it shrinks to fit its button, as in today's app. The habit editor uses another control and already showed it whole; the cut one is a picker no screen uses yet.
- **Routine cards on Today:** a drag or a flick that runs past the last card goes on to the Tiles tab, as in today's app. Dragging back brings the tab back first, then the cards. In Edit layout it stays on Today.

## 4. What was checked

- **`check :app:assemblePreview`:** *BUILD SUCCESSFUL*, 654 tests, none failed. The third run: the first found a new one-off interface, which the project forbids (it is a plain class now), the second a line-order rule and a file that was briefly held open.
- **Tests seen to fail before the repair:** the first look at a long Reorder list, a second finger on another handle, a step rebuilding all 310 rows (ManyTilesTest); "Medium" cut at 2x (ControlsBehaviorTest); a drag from an earlier card past the last one, and back again (CarouselSwipeTest); a row handing its drag to the tabs while its own page moves (ShellSwipeTest). Three further tests passed before and only guard: a drag past a neighbour, a drag while the page scrolls, tabs that can't be swiped.
- **One picture changed,** `b2_controls_light_2x.png`, and was looked at.
- **A fault found on the way:** a row that sits on the page its own drag moves would have read the finger at about half its way. `detectHpSlide` now measures each step between two places read together.
- **On the A15, Reorder:** dragging a habit and a Group heading, a second finger during each, fast scrolling (no holes), Back, TalkBack in order and about ten rows deep, a double tap on an arrow.
- **On the A15, the cards:** slow drag, flick and back-and-forth past the last card; the same in Edit layout; the week strip, the tab swipe, Habits \| Routines and the percent slider still work.
- **Never run before, now run on the A15:**
  - a second finger during a drag, in Reorder and in Edit layout: it does nothing, and the drag lands;
  - a change of time zone while the app is open (Karachi to Honolulu, a day back): at the next minute tick the day and the current Routine followed;
  - 11:30 AM–12:45 PM at 2x text on the Today card, the Routine list and the editor: whole everywhere;
  - Tiles, Routines and both editors at 2x text in Black and Liquid Glass, and Reorder and Group mode in Liquid Glass: nothing to repair. Reorder cuts long names to one line, as today's app does.

Longest pause on the A15, 320 habits in 128 Groups, a separate copy of the app. "Before" was measured again today with the old code.

| Action | Before | Now |
|---|---|---|
| Open Reorder, first time after an app start | 781–853 ms | 101–112 ms |
| Open Reorder, after that | 781–853 ms | 62–77 ms |
| Leave Reorder | | 43–66 ms |
| Move a habit with an arrow | 152–197 ms | 37–48 ms |
| Move a Group of 128 with an arrow | 163–313 ms | 263–321 ms (not repaired, see 7) |

### Not run

- **Anything on the A01,** which is with laptopB.
- A second finger during a swipe (week strip, calendar, tab bar); only during the two drags.
- On the final build, only a flick past the last card was tried again on the phone; the other tries above ran on the build before the hand-over became a plain class.
- TalkBack on the Routine cards, and the hand-over to the tabs with Reduce motion on, on the phone.
- Backend, web and Flutter suites: none of their code changed.

### Not proven

- Why moving a very large Group still takes about 0.3 s.
- The pictures on GitHub's Linux machines, until the push.

## 5. Owner actions

- Run the block of commands from the report, then push.
- **Phone:** the A15 has the new `preview` build of Habits Pen (new), with its data as before. The test copy is removed and the settings changed for tests (text size, time zone, TalkBack) are back. Today's app wasn't touched.
- A Gradle helper that was running before this chat kept one build file open. It was left alone and the builds went to a temporary folder, `frontends\android\build\alt`; seven of its files (3.4 MB, ignored by Git) are still held. `.\gradlew.bat --stop` in `frontends\android` frees them, and then the folder can be deleted.

## 6. Scope

The three leftovers and the never-run checks. No scoring, ADR, `GLOSSARY.md`, library version or lint rule changed.

**For the other laptop:** no module of laptopB changed. New: a row inside a tab that runs out of its own pages can hand the drag to the tabs through `LocalHpTabSwipe` (`:core:designsystem`).

## 7. Follow-up

- **Reorder:** moving a Group of 128 with an arrow still stops the app for about 0.3 s, as before.
- Measure Reorder, K8 and K9 on the A01 when it is next connected.

## 8. Files changed

Under `frontends/android/` unless said.

- **`core/designsystem/`:** `HpSelectionControls`, `HpSlideGestures`, `HpTabSwipe` (new); `ControlsBehaviorTest`, `b2_controls_light_2x.png`.
- **`feature/today/`:** `CarouselState`, `RoutineCarousel`, `PastTheLastCard` (new); `CarouselSwipeTest` (new).
- **`feature/tiles/`:** `NearColumn`, `ReorderList`, `RowDrag`, `TilesContentBuilder`, `TilesState`; `ManyTilesTest`.
- **`app/`:** `HomeShell`, `ShellController`; `ShellSwipeTest`.
- `config/test-counts.properties`, `AGENTS.md`.
- **Docs:** `docs/plans/kotlin-android-rebuild/{README.md,stage-b-check.md}`, this log.
