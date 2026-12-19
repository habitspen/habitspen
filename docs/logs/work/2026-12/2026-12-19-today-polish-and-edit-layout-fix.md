# Today UI Polish, Centered Empty States & Edit Layout Fixes (Android `4.0.21+40`)

## 1. Branch, date and status
Branch: `fix/today-ui-and-edit-layout` (from `main`), 19 December 2026. Release version: **`4.0.21+40`** (Android only; web app untouched per owner decision). Status: **Complete**. All automated checks (`flutter analyze`, 573 unit/widget tests, A01 screenshots) pass and the release build was installed on the Samsung Galaxy A01 (`R9PN108PDGJ`).

## 2. Owner decisions (19 Dec 2026)
- **Scope:** Android only for now — leave the web app unchanged.
- **Remove Today Archive button:** Remove the Archive pill from the Today screen (archived habits stay accessible on the **Tiles** tab).
- **Light grey date selection (Light theme only):** Use soft light grey (`#E4E4E9`) with dark text (`#0A0A0A`) for the selected date in the week strip and expanded month calendar in Light mode; keep Dark, Black, and Liquid Glass as they are.
- **Clean centered empty states & buttons:** Remove the grey empty-state card boxes on Today and Journal, showing a concise one-line hint and centered button(s) directly on the page:
  - Empty Today (no habits): centered **Create habit** + **Write about today**.
  - Populated Today: centered **Write about today** only.
  - Empty Journal: one centered **New entry** button (or centered **Clear filters** when filtered).
- **Edit layout fixes & floating Done pill:** Fix the instant column jump when entering Edit layout and the wild drag ping-pong/overlap behavior captured on the Galaxy A01; fade out resize badges while actively dragging; hide the top **Edit layout / Done** button while editing and turn the bottom-right floating **+** button into a floating **Done** pill.

## 3. What the app does now
- **Light grey date selection (`today_week_header.dart`):** In Light theme, both the 7-day week strip highlight pill and the expanded month calendar circle use soft light grey (`#E4E4E9`) with dark ink (`#0A0A0A`) for the date number and muted dark ink for the weekday initial. Dark, Black, and Liquid Glass keep their existing dark-theme highlights.
- **Archive removed & clean centered empty states (`today_screen.dart`, `today_habit_grid.dart`, `journal_screen.dart`):** Today no longer renders the Archive pill or sheet. When no habits exist (or on a rest day), Today displays a concise muted hint and centered **Create habit** + **Write about today** pills directly on the page; when habits are present, **Write about today** sits centered below the habit grid. On an empty Journal tab, the grey card is replaced by a concise hint and a single centered **New entry** button.
- **Rock-solid Edit layout (`today_habit_grid.dart`, `today_screen.dart`):**
  - Habit tile icons keep a constant `48 × 48 dp` layout box in both normal and Edit layout modes, eliminating the height shift that previously flipped compact tiles left/right on 360 dp phones the moment Edit layout opened.
  - Drag-to-reorder never swaps while a tile's center is still inside its own slot, drops the broken nearest-other-tile fallback (clamping only past the top/bottom grid edges), enforces a 150 ms cooldown + 16 dp hysteresis guard against immediate swap-backs, and captures current animated visual rects for smooth mid-flight FLIP redirections.
  - Protruding resize badges smoothly fade out (`140 ms`) and ignore touches while a tile is actively being dragged, then reappear on release.
  - Entering Edit layout hides the top **Edit layout** button (keeping the heading row height steady) and turns the floating **+** button into a floating **Done** pill at the bottom-right (tapping **Done** or pressing system Back exits Edit layout cleanly).

## 4. What was checked
- `flutter analyze`: **0 issues**.
- `flutter test -j 1`: **573 passed, 0 failed** (15 live-sync skipped), including updated assertions in `app_test.dart`, `smooth_ui_test.dart`, `today_view_test.dart`, and new regression tests in `today_calendar_polish_test.dart` covering light grey Light-mode date selection, dark-mode preservation, centered empty states, 360 dp column stability in Edit layout, own-slot ping-pong prevention, resize badge fade during drag, and floating **Done** pill toggle.
- `flutter test tool/screenshots_test.dart --name "A01"`: passed; visually inspected `60-screens-a01-light-1.png` and `60-screens-a01-glass-1.png`.
- Samsung Galaxy A01 (`R9PN108PDGJ`): built and installed `4.0.21+40` (`armeabi-v7a` release APK) via `frontends/mobile/tool/install_phone_build.ps1 -Serial R9PN108PDGJ`, and verified `show_touches` was restored to `0`.

## 5. Owner actions
- Commit, merge, and clean up the branch in PowerShell (never run by the agent; never pushes):
  ```powershell
  git add -A
  git commit -m "fix(mobile): refine today empty states, date highlight, and edit layout"
  git switch main
  git merge --no-edit fix/today-ui-and-edit-layout
  git branch -d fix/today-ui-and-edit-layout
  ```
- Build and upload Android **`4.0.21+40`**, signed with your upload key in `frontends/mobile/android/key.properties`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- **Google Play release notes** (393 characters):
  ```
  <en-US>
  Cleaner Today & Journal screens and smoother Edit layout:
  • Removed the Archive button from Today (archived habits stay in the Tiles tab) and centered empty-state buttons on Today and Journal.
  • Soft light grey date selection in Light mode for the week strip and month calendar.
  • Fixed Edit layout tile jumping and drag glitches, faded resize badges while dragging, and turned "+" into a floating Done pill while editing.
  </en-US>
  ```

## 6. Scope
Android app (`frontends/mobile/`) and documentation only. Zero changes to `frontends/browser/`, `backend/`, SQLite schema, sync protocol, or scoring rules.

## 7. Follow-up
- Try Edit layout and the updated Today/Journal screens directly on the Galaxy A01 (`4.0.21+40` installed).
- Consider running `/cleanup` (milestone) to tidy temporary build caches if desired.

## 8. Files changed
- `frontends/mobile/lib/ui/today_week_header.dart`
- `frontends/mobile/lib/ui/today_screen.dart`
- `frontends/mobile/lib/ui/today_habit_grid.dart`
- `frontends/mobile/lib/ui/journal_screen.dart`
- `frontends/mobile/pubspec.yaml` & `frontends/mobile/lib/core/version.dart` (`4.0.21+40`)
- `frontends/mobile/test/today_calendar_polish_test.dart`, `app_test.dart`, `smooth_ui_test.dart`, `today_view_test.dart`
- `AGENTS.md`, `frontends/mobile/AGENTS.md`, and this work log.
