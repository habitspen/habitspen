# Today & Tiles Polish, Percent Streaks, and Smooth Transitions (Android `4.0.14+33`)

## 1. Branch, date and status
17 December 2026, uncommitted working tree changes on `main`. Release version: **`4.0.14+33`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app and docs only; backend and web app are unchanged (web parity follow-up noted below).

## 2. Owner decisions (17 Dec 2026)
- **Hold tile to open Edit layout:** Holding any habit tile on Today enters Edit layout mode.
- **Keep routine carousel on current tab & preserve position on scroll:** Default the routine carousel to the current routine (by time, falling back to featured/first) and keep the active card selected when scrolling down and back up on Today.
- **More opaque edit tile icon:** Make the compact/wide resize badge on tiles in Edit layout less translucent and more opaque (especially in Liquid Glass).
- **Any percent progress lights streak flame:** Any logged percent progress (`> 0%`) increments and lights the tile's streak flame on Today instead of requiring `100%`.
- **Smooth Habit Detail & edit sheet transitions:** Eliminate Frame-1 stutters when opening and closing Habit Detail/Stats and the Habit/Routine edit bottom sheets from Tiles, Today, or any screen.
- **Incomplete and Completed habit sections:** Divide Today's habit grid into **Incomplete** and **Completed** sections.
- **Slight shade on completed routines:** Give completed routine cards (and timeline Done pills) a subtle darker shade across all 4 themes.

## 3. What the app does now
- **Hold tile & opaque resize badge (`today_habit_grid.dart`):**
  - Long-pressing any habit tile on Today triggers haptic feedback and enters Edit layout mode.
  - `_ResizeBadge` uses a nearly opaque frosted surface (`#F224242E` with crisp border and shadow) in Liquid Glass while remaining 100% opaque in Light, Dark, and Black.
- **Incomplete & Completed habit sections (`today_habit_grid.dart`):**
  - On Today (outside Edit layout and Future preview), habits are grouped into **Incomplete** and **Completed** sections with count badges and hairlines, while `GlobalKey`-keyed `KeyedSubtree` slots preserve tile/flame/bar animations when a habit moves between sections.
- **Routine carousel current default, scroll persistence & completed shade (`today_carousel.dart`, `today_timeline.dart`):**
  - `TodayRoutineCarousel` mixes in `AutomaticKeepAliveClientMixin` so scrolling Today down and back up never resets the active routine card, and defaults to `currentIndex` (falling back to featured/first) on initial load and day switches.
  - Completed routine cards (`allDone`) animate to a subtle darker shade with a tinted border and shaded `Done` pill across all 4 themes; `_TimelineStatusPill` on Tiles matches.
- **Percent progress streak flame (`today_view.dart`):**
  - `liveHabitStreak` now increments and lights the flame for `HabitKind.percent` whenever `logged && value > 0` (matching `scoring.dart`'s `isSuccess` rule).
- **Smooth Habit Detail & editor sheet transitions (`hp_theme.dart`, `habit_detail_screen.dart`, `hp_controls.dart`, `hp_form_parts.dart`, `habit_form_screen.dart`, `collection_sheet.dart`):**
  - `HpPageTransitionsBuilder` removes synchronous Frame-1 `SnapshotWidget` captures and uses a leak-free `_HpPageTransition` (`320 ms` open / `280 ms` close `Curves.easeOutCubic` GPU slide + scrim in opaque themes, symmetric slide+fade in Liquid Glass).
  - `HabitDetailScreen` memoizes entries/notes/journal/month-grid per `(revision, habitId, today, month)`, defers stat count-up until the push transition finishes, and renders sections lazily via `ListView.builder`.
  - `showHpBottomSheet` removes synchronous `HpScreenSnapshot` captures, wraps sheets in `RepaintBoundary`, and uses `340 ms` / `260 ms` `Curves.easeOutCubic` `sheetAnimationStyle`; `HabitEditorSheetBody` and `RoutineEditorSheetBody` use `AppScope.stableOf(context)`, lazy `HpMoreOptions(builder: ...)`, and `ListView.builder`.

## 4. What was checked
- `dart format lib test` and `flutter analyze` (`No issues found!`).
- **Full unit & widget suite (`flutter test -j 1`):** All unit & widget tests passed (15 live sync tests skipped, 0 failed).
- **Screenshots (`flutter test tool/screenshots_test.dart`):** 19/19 passed; visually inspected Today and Tiles screenshots.

## 5. Owner actions
- Review and commit the working tree changes (Android + docs only).
- Build and upload **`4.0.14+33`**:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- **Google Play release notes** (433 characters):
  ```
  <en-US>
  Smoother Today, routines, and editors:
  • Hold any habit tile on Today to edit your layout, with crisper resize icons.
  • Habits on Today now split into Incomplete and Completed sections.
  • Any progress on a percentage habit now lights its streak flame.
  • The routine carousel starts on your current routine, stays put when scrolling, and subtly shades completed routines.
  • Opening and closing habit details and editors now glide smoothly.
  </en-US>
  ```

## 6. Scope
Android app (`frontends/mobile/`) and documentation only. Scoring (`scoring.dart`, `scoring.py`, `habits.ts`), sync protocol, backend, and web app are unchanged.

## 7. Follow-up
- Web parity (`frontends/browser/`): bring matching Incomplete/Completed Today sections, hold-to-edit-layout, completed routine shading, `currentIndex` default on RoutineCarousel, and `liveHabitStreak` percent `> 0` behaviour to the web app in a follow-up web pass.

## 8. Files changed
- **Android app:**
  - `frontends/mobile/pubspec.yaml`, `lib/core/version.dart` (`4.0.14+33`)
  - `frontends/mobile/lib/ui/today_view.dart`, `lib/ui/today_carousel.dart`, `lib/ui/today_timeline.dart`, `lib/ui/today_habit_grid.dart`
  - `frontends/mobile/lib/ui/hp_theme.dart`, `lib/ui/habit_detail_screen.dart`
  - `frontends/mobile/lib/ui/hp_controls.dart`, `lib/ui/hp_form_parts.dart`, `lib/ui/habit_form_screen.dart`, `lib/ui/collection_sheet.dart`
- **Tests:**
  - `frontends/mobile/test/today_view_test.dart`, `frontends/mobile/test/today_polish_test.dart`, `frontends/mobile/test/smooth_ui_test.dart`
- **Docs:**
  - `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/product/behaviour.md`, `docs/logs/work/2026-12/2026-12-17-today-tiles-polish-and-smoothness.md`
