# Stage B check and repairs

23–24 December 2026 · Branch `fix/kotlin-stage-b-check` · laptopA. The list was complete before the first repair. Locations refer to the checked revision `b52526a`. File names are unique under `frontends/android`.

## CHECK evidence

- Read: [stage-b.md](stage-b.md), [stage-b-screens.md](stage-b-screens.md), the three BUILD logs, the changes of chats 1–3, and the matching Flutter files.
- Baseline `.\gradlew.bat check` on unchanged code: passed, 601 tests. GitHub's run on the same code: every job green.
- Seven tests were added before any repair; six failed (M1, M2, M3).
- **A01 (`R9PN108PDGJ`)**, the phone the BUILD logs left out: fresh start and Welcome, empty app, small and heavy sample, an extreme sample (310 active habits, 128 Routines, 128 Groups, 100-character, emoji and Arabic names), four themes, 2× text, largest display size, Edit layout with a dragged Tile, Reorder, both editors, sideways, Reduce motion, Remove animations, midnight while the app was open.
- **A15 (`RF8WC04AAZY`)**, heavy sample: double taps, ticks, editors.
- **TalkBack:** every button on Today, Tiles, Routines and in both editors has a name, and none is under 48 dp (days are 46 × 58 dp, as today).

### Speed on the A01 (late frames, heavy sample, one run)

| Action | New app | Today's app |
|---|---|---|
| Scroll Today | 3.3 % | 0.2 % |
| Tap to another tab | 1.4 % | 1.4 % |
| Swipe Tiles ↔ Journal | 0.3 % | 4.6 % |
| Scroll Tiles | 1.8 % | 0.6 % |
| Habits \| Routines | **6.0 %, longest pause 167 ms** (S5) | 2.6 %, 34 ms |
| Open and close an editor | 4.3 % | 3.4 % |
| One tick | **a pause of 150–200 ms** (M5) | not measured |

## Must fix

### M1 · A double tap on Add or Save saves twice

- **Where** `HabitEditorViewModel.kt` and `RoutineEditorViewModel.kt`, `write()` and `finish()`
- **Reproduce** Type a name and tap **Add** twice, 120 ms apart. On the A15 two habits appeared. After the first save the editor counts as free again while it slides away.
- **Proposed repair** Once an editor has its outcome it is finished: nothing on it saves, archives, deletes or closes again.
- **Failed before** HabitEditorViewModelTest and RoutineEditorViewModelTest · `a second tap on Add while the sheet slides out adds nothing`
- **Outcome** Fixed. A finished editor ignores every further tap.

### M2 · Quick taps are counted from an old state

- **Where** `TodayWrites.kt` and `TilesWrites.kt`, `run()` takes the data before the write waits its turn
- **Reproduce** Tap a Tile twice at once: it stays ticked. Tick the last two Tiles at once: no celebration. Tap **Completed** twice: it stays folded. The timeline chip has the same fault.
- **Proposed repair** Run a tab's writes in the order of the taps, each on what is stored when its turn comes. The day stays the one that was tapped.
- **Failed before** TodayQuickTapsTest (3 tests) and TilesViewModelTest · `two quick taps on a chip tick it and take it back`
- **Outcome** Fixed. Each write waits for the one before it and counts from what is then stored.

### M3 · Two quick taps on a Reorder arrow undo each other

- **Where** `ReorderList.kt`, `ItemRow`, and `TilesWrites.moveRow`; a row is named by its number
- **Reproduce** Tap the down arrow of the first habit twice at once. The second tap moves the habit that has meanwhile taken its place.
- **Proposed repair** Name the row, not its number, and work out the numbers when the write runs.
- **Failed before** ReorderTest · `two quick taps on an arrow move the same habit twice`
- **Outcome** Fixed for two taps before the list has moved. Once it has moved, a second tap at the same spot acts on the row now under the finger, as in today's app.

### M4 · Sideways, the phone's buttons cover the app

- **Where** `AppRoot.kt`, `HpSheet.kt`, `HpToastHost.kt`; only the insets above and below are kept
- **Reproduce** Turn a phone with three navigation buttons sideways. The score, **+** and **Reorder** lie under the buttons and can't be tapped. Today's app keeps clear of them on both sides.
- **Proposed repair** Keep the content inside the left and right insets; the background still fills the screen.
- **Failed before** new test in `:app`
- **Outcome** Fixed with one shared rule (`hpSideInsets`) for the tabs, the bar, sheets, toasts, the + menu and Welcome. SideInsetsTest failed before.

### M5 · Every tick makes the app pause

- **Where** `TodayGrid.kt`, `isFar = !isEditing && !scene.isMoving && …`
- **Reproduce** Tick a Tile. When it starts for Completed, every Tile far off the screen is built in one frame: 90–110 ms on the A15, 150–200 ms on the A01, and 2.4 seconds on the A01 with 310 habits.
- **Proposed repair** While one Tile changes places the far ones stay empty boxes; they move by less than the margin around the screen.
- **Failed before** new test in `:feature:today` counting the Tiles built by a tick
- **Outcome** Fixed. A tick builds no far Tile any more. TodayRecompositionTest failed before with 35 Tiles built. Longest pause on the A01 42–97 ms (was 150–200), on the A15 18–46 ms (was 89–110).

## Should fix

### S1 · Back in Reorder and Group mode leaves the tab

- **Where** `TilesTab.kt`; it has no Back handler
- **Reproduce** Tiles › **Reorder** › Back. The app goes to Today. The plan says Back first closes what is open; Edit layout does that.
- **Proposed repair** Back ends the mode.
- **Outcome** Fixed. Each tab tells the frame what ends its mode, and Back does that. TilesTabTest and ShellTest.

### S2 · Swiping between tabs is on where it must be off, and off where it must be on

- **Where** `AppRoot.kt`, `HomeTabs`
- **Reproduce** In Reorder a sideways swipe goes to Journal ([stage-b.md](stage-b.md) says off). Start Edit layout, tap **Journal**: swiping stays dead there and on every other tab.
- **Proposed repair** Only the tab in view decides, and Tiles reports its modes as Today does.
- **Outcome** Fixed with S1: only the tab in view decides. ShellSwipeTest failed before.

### S3 · The flame goes out for a moment when a percentage is let go

- **Where** `HabitTile.kt`, `TilePercent`
- **Reproduce** Drag an empty bar to 70 % and let go. On the recording the flame shows 1, then a grey 0, then lights again.
- **Proposed repair** The Tile keeps the value let go until the store answers, for at most a second.
- **Outcome** Fixed. TilePercentTest failed before. Filmed on the A01 from an empty bar: the flame lights once and stays.

### S4 · After waking, Today can show the day before for up to a minute

- **Where** `TodayViewModel.kt` and `TilesViewModel.kt`, `minuteTicks`
- **Reproduce** The wait for the next minute doesn't count while the phone sleeps. Found by reading. Today's app looks at the clock whenever it comes back.
- **Proposed repair** Look at the clock again each time the tab comes back into view.
- **Outcome** Fixed. Both view models look at the clock when their tab comes back. Covered by tests, not by a night on a phone.

### S5 · Switching Habits | Routines pauses, and a quick flick back is lost

- **Where** `HpSlidePager.kt`; the side that isn't shown is thrown away and built again
- **Reproduce** Heavy sample on the A01: pauses up to 167 ms, 6 % late frames. A 60–120 ms flick back to Habits does nothing (chat 3's log).
- **Proposed repair** Keep the other side built once it has been seen, and build it ahead in a quiet moment.
- **Outcome** Fixed, with two causes. The pause: both sides stay built. **The lost flick had another cause than this list says:** a slow phone delivers a whole flick in one piece, and only its last point was read, so it had no length and no speed; the point where the finger lifts was ignored too. `detectHpSlide` now reads both, for tabs, weeks and Routine cards too. Two tests in HpSlidePagerTest failed before. On the A01 10 of 10 flicks of 60–120 ms arrive, and late frames fell from 6.0 % to 1.9–2.3 %.

### S6 · A second tap on a Group sheet acts again

- **Where** `TilesViewModel.onEvent`; the sheet still takes taps while it slides away
- **Reproduce** Select a habit, **New group**, tap **Create group** twice. The second tap is refused with *"already exists"* although all went well.
- **Proposed repair** A sheet's answer counts only while that sheet is open.
- **Outcome** Fixed. TilesViewModelTest and GroupModeTest.

### S7 · Long names in Arabic script lose a letter

- **Where** `HabitTile.kt`, `HabitRows.kt` and other names cut with "…"
- **Reproduce** A name of three lines or more in Arabic or Urdu. The first letter of its last visible line is missing on both tabs and in the editor's preview.
- **Proposed repair** Find the setting that keeps the line inside its box, once for every name.
- **Outcome** Fixed. The cause was the extra room between letters (0.25 sp) that the app gives all text: Android then measures a cut line wrongly, but only on a phone, not in the test pictures. Names with Arabic or Hebrew letters are written without it (`forName`). NameStyleTest covers the rule; the letter itself was checked on the A01.

## Small

All are repaired: K1–K6 and K11 (found during the repairs) in this chat, K7–K10 on 24 December 2026 in [a chat of their own](#k7k10-the-follow-up).

| No. | Where | What | Proposed repair |
|---|---|---|---|
| K1 | `HpEditorHeader.kt` | At 2× text the title reads *"Edit rou…"*, while Cancel and Save shrink | shrink it too |
| K2 | `RoutinePreview.kt`, `TimeRange` | A long time range is cut with "…" at large text; today's app shrinks it | shrink it |
| K3 | `HabitEditorScreen.kt` | *"Hides it from Today…"* starts at the left; today's app centres it | centre it |
| K4 | `HabitEditorScreen.kt` | **View history & stats** has the colour of a card; in today's app it is a shade darker | use that colour |
| K5 | `HabitRows.kt`, `ArchivedHeading` | TalkBack doesn't say whether Archived is open; today's app does | say it |
| K6 | `EditDrag.kt`, `TodayGrid.kt` | If the phone can't save a new order, the Tiles stay in it until something else changes | go back to the stored order |
| K7 | five places with `remember(context) { isPhone24HourFormat }` | Changing the phone between 12 and 24 hours shows only after a restart of the screen | repaired in the follow-up |
| K8 | `TodayGrid.kt` | Opening Edit layout, or a large folded Group, still builds many Tiles at once | repaired in the follow-up |
| K9 | `TilesScreen.kt` | With 310 habits the first look at Tiles takes about 2 seconds on the A01 | repaired in the follow-up, not yet measured on the A01 |
| K10 | `RoutineCarousel.kt`, `TodayHeader.kt` | Turning the phone closes an open Routine card and the calendar | repaired in the follow-up |
| K11 | `HpFormParts.kt`, `EditorParts.kt` | *More options* stood about 12 dp lower than in today's app, and the wide buttons were 52 instead of 48 dp high | repaired |

K5 and K6 have a test that failed before. K1 changed one recorded picture. K2, K3, K4 and K11 were compared by eye.

### K7–K10: the follow-up

Branch `fix/kotlin-stage-b-follow-ups`, laptopA with the A15. Details: [work log](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-follow-ups.md).

- **K7** `HpTheme.is24Hour` listens to the phone's setting. All six places that write a time read it from there. PhoneClockTest.
- **K8** Edit layout and a folded or opened Group build only the Tiles near the screen; the others follow. TodayRecompositionTest: the tests for Edit layout and for opening a large Group failed before.
- **K9** The lists of Tiles build what can be seen first (`NearColumn`); the other rows follow a few at a time while nothing moves, and stay. ManyTilesTest.
- **K10** The open Routine card, the card in the middle and the calendar's month outlive a turn. **The list was wrong about the calendar:** it stayed open, but jumped back to the current month. TurnedPhoneTest.

| Longest pause on the A15, 320 habits in 128 Groups | Before | Now |
|---|---|---|
| First look at Tiles | 580–619 ms | 47–50 ms |
| App start, while the tabs are prepared | 468 ms | 69 ms |
| Open Edit layout | 628–787 ms | 48–64 ms |
| Leave Edit layout | about 195 ms | 41–42 ms |
| Close a Group of 128 | 640–792 ms | 74–80 ms |
| Open a Group of 128 | 471–481 ms | 51–66 ms |

### The last leftovers

Branch `fix/kotlin-stage-b-leftovers`, laptopA with the A15. Details: [work log](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-leftovers.md).

- **Reorder** builds only the rows near the screen; a step builds only the rows it changes. A second finger no longer loses a running drag. ManyTilesTest.
- **The word "Medium"** of the importance picker shrinks at large text instead of ending in "…", as today's app does. The habit editor uses another control and was already whole. ControlsBehaviorTest.
- **A drag that runs past the last Routine card** goes on to the Tiles tab, as in today's app ([stage-b-screens.md](stage-b-screens.md) §3 asked for it). CarouselSwipeTest, ShellSwipeTest.

| Longest pause on the A15, 320 habits in 128 Groups | Before | Now |
|---|---|---|
| Open Reorder | 781–853 ms | 62–77 ms; 101–112 ms the first time after an app start |
| Move a habit with an arrow | 152–197 ms | 37–48 ms |
| Move a Group of 128 with an arrow | 163–313 ms | 263–321 ms (not repaired) |

## Mistakes in the plan

- **P1** [stage-b-screens.md](stage-b-screens.md) §3 describes a second line on wide Tiles. Today's app works it out and never draws it.
- **P2** The same file gives Tiles a Routines line under the title. Today's app always says *"12 active habits"*.
- **P3** It says a tap on a Tile's body would open the Habit page. Only the icon does.

All three are corrected in the plan.

**CHECK verdict** Stage B needs the repairs above before Stage C builds on it.

## FIX verification

- `.\gradlew.bat check`: *BUILD SUCCESSFUL in 5m 31s*, 587 tasks. GitHub's command, `check :app:assemblePreview`, in a clean copy of the working tree: *BUILD SUCCESSFUL in 7m 58s*, 765 tasks, 627 tests (was 601).
- Repaired places were looked at on the A01; double taps, ticks, editor and Back also on the A15. Speed was measured on both.
- Speed on the A01 after the repairs: scroll Today 3.3–3.5 %, tap to another tab 1.0 %, swipe Tiles ↔ Journal 0.0 %, scroll Tiles 0.7 %, Habits \| Routines 1.9–2.3 %, open and close an editor 5.9 % (one run; was 4.3 %).
- What was not run is in the [work log](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-check-fix.md).

**Final verdict** Stage B is good enough to go on to Stage C.
