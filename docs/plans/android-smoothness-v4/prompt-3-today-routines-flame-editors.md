# Prompt 3: Today Split, Routine Carousel, Percent Flame, Opaque Edit Badge & Smooth Detail/Editors

**Run after Prompt 2 has finished.** Recommended: **Gemini 4 Neon · high** (or Opus · high). Don't run another prompt of this wave at the same time.

```text
You are executing Step 3 of 5 in the Habits Pen Android Smoothness & UX Polish wave on branch `perf/smoothness-v4-wave` (already checked out, uncommitted working tree from Steps 1–2).

Read first, in this order:
1. AGENTS.md (root) and frontends/mobile/AGENTS.md — non-negotiable rules (never commit/amend/merge/rebase/stash/push/deploy; plain-language report; scoring invariant; formatting rules).
2. docs/plans/android-smoothness-v4/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md — what Steps 1–2 completed.
4. docs/architecture/mobile-gotchas.md.

HARD RULE — the owner's PC has 16 GB RAM:
- Run `flutter test -j 1` on at most 3–4 test files per command. Never the whole suite at once, never two heavy jobs at once.
- Check free RAM before each heavy step: `Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`.
- Format ONLY changed Dart files (`dart format <file>`). NEVER format `lib/data/api_client.dart` or `lib/ui/welcome_back_screen.dart`.

Owner goals for Step 3 (must run smoothly on BOTH low-end and high-end phones):
- Clicking a habit tile opens AND closes its Details/Stats page smoothly with zero Frame-1 stutter.
- Opening AND closing the Edit popup for both Habits and Routines (from Tiles, Today, Habit Detail, or any page) glides smoothly with zero stutter.
- Holding any habit tile on Today opens Edit layout mode.
- The edit-layout tile resize icon is less translucent and clearly more opaque across all 4 themes.
- Scrolling down Today and scrolling back up to the routine carousel keeps the current/selected routine tab — never snapping back to the first tab; initial default is the current routine, not the first.
- Any percent progress (> 0%) marks a flame increase on the streak instead of requiring 100% (without altering `scoring.dart` rules — `scoring.dart`'s `isSuccess` already treats percent `> 0` as success).
- Today's habits are divided cleanly into Incomplete and Completed sections.
- Completed routines have a clear, tasteful slight shade across all 4 themes.

Your job:
A. Eliminate Frame-1 open/close stutters on Habit Detail/Stats (`habit_detail_screen.dart`):
   - Remove BOTH `IntrinsicHeight` wrappers around the 2×2 stat tile rows (lines ~605 and ~647). Use clean equal-height constraints (`ConstrainedBox(minHeight: ...)`) so each row lays out in a single pass instead of two.
   - Defer heavy below-the-fold sections (the 6-row `_DetailMonthCalendarCard`, 7/30/90 completion bars, Notes card, and linked Journal entries card) until the route push animation completes (`_entered == true`, showing lightweight fixed-height surface placeholders during the slide-in, and immediate rendering when `hpNoMotion(context)` is true). That keeps Frame 1 limited to the header + 2×2 stat tiles so both open AND close transitions hold 60 fps on slow phones.
   - Confirm popping `HabitDetailScreen` does not trigger unnecessary rebuilds or layout shifts during the reverse slide.

B. Eliminate Frame-1 open/close stutters on Habit & Routine Edit bottom sheets (`hp_controls.dart`, `habit_form_screen.dart`, `collection_sheet.dart`, `hp_form_parts.dart`):
   - In `showHpBottomSheet` (`hp_controls.dart`): replace the massive `BoxShadow(blurRadius: 40, spreadRadius: -12, offset: Offset(0, -14))` (which forces an expensive full-sheet shadow blur on every slide frame!) with a lightweight crisp shadow (`blurRadius: 10`, Light only) and hairline border on Dark/Black/Glass.
   - Investigate background repaint cost while a tall editor sheet slides and scrolls (remember: do NOT re-introduce slow synchronous `HpScreenSnapshot.capture` / `toImageSync` on Frame 1). Instead, use lightweight route-transition deferral inside `HabitEditorSheetBody` and `RoutineEditorSheetBody`: mount the lightweight header + preview + primary name field immediately on Frame 1, and mount heavier lower form sections (color/icon pickers, weekday toggles, routine/habit grids, More options) right after the sheet's opening frame / transition settles (or immediately under `hpNoMotion`), while keeping dirty-state tracking (`_dirty`), `PopScope`, `guardedDrag`, and all widget tests 100% intact.
   - Verify opening and closing Habit & Routine editors from Tiles (`habits_screen.dart`), Today (`+` menu), and Habit Detail all glide smoothly.

C. Polish Today habits split, hold-to-edit-layout, opaque resize badge & live percent streak flame (`today_habit_grid.dart`, `today_view.dart`, `today_screen.dart`):
   - **Hold tile to open Edit layout:** verify long-pressing any Check, Avoid, or Percent tile (wide or compact) on Today fires haptics and enters Edit layout smoothly without fighting Percent slider horizontal drags or vertical scrolling.
   - **More opaque resize badge:** inspect `_ResizeBadge` (`today_habit_grid.dart`) across all 4 themes; ensure it is solid/near-solid (e.g., `>= 96%` opaque `#F724242E` in Liquid Glass and 100% opaque in Light, Dark, Black) with crisp contrast over any habit color tint.
   - **Any percent progress lights streak flame:** verify `liveHabitStreak` in `today_view.dart` (`logged && value > 0` → `streakBefore + 1`, lit) AND wire live slider drag preview (`_draggingPct`) in `TodayHabitTileCard` so sliding a Percent habit from `0%` to `> 0%` lights and increments the flame immediately as the finger moves, and returns cleanly if dragged back to `0%`. (Never change `lib/core/scoring.dart`.)
   - **Incomplete & Completed sections:** verify Today cleanly divides habits into **Incomplete** (including partially logged percent & slipped avoid until 100%) and **Completed** (`value >= 100`) sections outside Edit layout & Future preview. Verify `_farTiles` culling heights stay exact across both sections and tapping a tile to complete/uncomplete feels smooth without scroll jumps.

D. Polish Routine carousel persistence & completed routine shading (`today_carousel.dart`, `today_timeline.dart`, `habits_screen.dart`):
   - Verify `TodayRoutineCarousel` defaults to `currentIndex` (falling back to featured/first) on initial load, after initial sync finishes loading routines, and on day switches — AND never resets to tab 0 when scrolling Today down to the bottom and back up, across minute ticks, or across habit ticks.
   - Verify completed routines (`allDone`) show a clear, tasteful slight shade on Today's routine cards (`_RoutineSnapCard`), Today's timeline Done pills (`today_timeline.dart`), and Tiles › Routines rows (`_RoutineRow` in `habits_screen.dart` when all due habits today are done) across all 4 themes while maintaining WCAG AA text contrast.

E. Verify Step 3 (keep RAM light):
   - Format changed Dart files only.
   - Run `cd frontends\mobile; flutter analyze`.
   - Run affected tests in small batches (`flutter test -j 1`, max 3–4 files):
     - `flutter test -j 1 test/today_view_test.dart test/today_polish_test.dart test/smooth_ui_test.dart`
     - `flutter test -j 1 test/hp_screens_test.dart test/smoothness_test.dart test/scoring_cases_test.dart`
   - Add/update tests for live percent drag flame preview, Habit Detail without `IntrinsicHeight`, deferred sheet/detail rendering, routine carousel scroll persistence across deep lists, and completed routine shading.
   - Update `docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md` (§3, §4, §8). Keep every markdown file under 400 lines.

Finish with a short plain-language summary of what improved in Step 3, exact test counts, list of changed files, and one Suggested commit message (suggest only, never commit).
```
