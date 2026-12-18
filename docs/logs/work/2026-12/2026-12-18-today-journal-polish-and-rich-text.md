# Today & Journal Polish, Smooth Animations & Live Rich Text (Android `4.0.17+36` + Web Underline Parity)

## 1. Branch, date and status
18 December 2026, uncommitted working tree changes on `main`. Release version: **`4.0.17+36`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app, Web Markdown underline parity (`__underline__` → `<u>`), and docs updated; backend, SQLite schema, sync protocol, and scoring rules are unchanged.

## 2. Owner decisions (18 Dec 2026)
- **Today week header & date-switch reveals:** Rounded vertical focus pill covering both weekday letter and date number, gliding smoothly across days for current, past, and future dates; subtle hide-to-reveal (`HpRevealIn`) on Routines & Habits whenever the date changes; unlimited future date preview in the expanded month calendar with smooth button press & selection animations.
- **Today habit completion & dividers:** Slower, satisfying two-beat completion (~1.0 s total: ~350 ms celebration hold in Incomplete, then ~650 ms smooth glide down to Completed; ~550 ms glide back up on untap). Incomplete and Completed divider hairlines extend full width to the consistent `18 dp` right padding.
- **Today icon-only editing, Edit layout drag & footer pills:** Tapping a habit tile's icon opens Habit Details (rest of tile does nothing; long-press still enters Edit layout); tapping a Routine card's icon opens Edit Routine (rest of card still expands/collapses). Remove the `"Hold a tile and drag to move it."` banner and make hold-and-drag reliable inside `HomeShell` (including seamless hold-from-Today carry drag). Replace the full-width Write about today card with a compact `"Write about today"` pill and an `"Archive"` pill opening an Archived habits sheet with one-tap Restore.
- **Journal search, scroll button, persistence & viewer date pill:** Center the search icon cleanly, add a smooth hidden-to-reveal search bar animation, and dismiss the keyboard on tap-outside, scroll, or tab switch (collapsing the search bar if empty, keeping it open if a query is active). Show the scroll jump button only after scrolling past at least 10 entries. Remember the last opened journal across app restarts (`last_journal_id` in local SQLite `meta`). Move the entry viewer date out of the top header into a tappable calendar pill below the title to edit the entry's date directly.
- **Journal composer rich text, toolbar, panels & smooth keyboard:** Replace `AnimatedSize` on composer panels (Mood, Link, Prompt, Journal, Date, More) with a smooth hidden-to-reveal curtain + fade + glide. Hide Mood, Link, Prompt, and `#` behind a three-dots (`⋯`) button and surface **Bold (`B`)**, **Italic (`I`)**, and **Underline (`U`)** with live rich formatting while typing (no raw `**`/`*`/`__` markers shown; cleanly saved as Markdown). Isolate keyboard insets so the keyboard appears and shrinks smoothly without jitter.

## 3. What the app does now
- **Today calendar, reveal & footer (`today_view.dart`, `today_week_header.dart`, `today_screen.dart`):**
  - `TodayWeekStripRow` renders a GPU-sliding vertical focus pill covering both weekday initial and date number (fitted cleanly at 2.0× text scale), plus tap-scale feedback and smooth selection morphs in the expanded month calendar with unlimited future date browsing.
  - Switching dates (week strip tap/swipe, expanded calendar tap, or Today pill jump) plays a lightweight `HpRevealIn` fade-and-lift on Routines, Habits, and footer pills while keeping each section a direct `ListView` child.
  - Compact `"Write about today"` pill + `"Archive"` pill sit side by side at the bottom of Today; tapping `"Archive"` opens a sheet listing archived habits with view-history and one-tap Restore.
- **Today habits, routines & Edit layout (`today_habit_grid.dart`, `today_carousel.dart`, `home_shell.dart`):**
  - Two-beat completion animation (`350 ms` celebration hold + `650 ms` glide down; `550 ms` glide up) preserves exact canonical order on untap.
  - `_HabitSectionHeader` uses `LayoutBuilder` + `ConstrainedBox` so the hairline extends all the way to the `18 dp` right padding.
  - `TodayHabitTileCard` opens Habit Detail only when tapping its icon (`hp-tile-icon-<id>`); `TodayRoutineCarousel` opens Edit Routine when tapping the routine card icon (`hp-routine-icon-btn-<id>`).
  - Edit layout drops the hint banner, lowers drag hold to `180 ms`, locks `ListView` scrolling and `HomeShell` tab swipes while dragging, supports seamless hold-from-Today carry drags, and widens drop-target hit areas with nearest-row fallback.
- **Journal screen, composer & rich text (`journal_screen.dart`, `journal_composer_sheet.dart`, `journal_markdown.dart`, `hp_controls.dart`, `hp_icons.dart`, `app_controller.dart`):**
  - Last-opened journal ID is saved in local SQLite `meta` (`last_journal_id`, cleared on sign-out/wipe) and restored on app launch.
  - Search icon is vertically centered; search bar opens/closes with `_JournalSearchReveal`; tapping outside, scrolling, or switching tabs dismisses the keyboard (and collapses the search bar when empty).
  - Scroll jump button tracks measured day heights and stays hidden until scrolled past 10 entries.
  - Entry viewer displays a tappable calendar date pill (`hp-entry-date-pill`) below the title that opens the date picker directly and updates the entry's date immediately.
  - `JournalRichEditingController` renders live **Bold**, *Italic*, and <u>Underline</u> while typing (preserving toggled B/I/U masks across initial focus gain) and round-trips to clean Markdown (`**bold**`, `*italic*`, `__underline__`, `#tags`, bullets). Toolbar shows `B`, `I`, `U`, and `⋯` (which reveals Mood, Link, Prompt, `#` with smooth `_ComposerPanelReveal`).
  - `showHpBottomSheet` isolates `MediaQuery.viewInsetsOf` into `_HpKeyboardInsetPadding`, `HomeShell` & `JournalScreen` set `resizeToAvoidBottomInset: false`, and the composer toolbar isolates keyboard insets in a leaf `Builder` so IME transitions are smooth and jitter-free.
- **Web underline parity (`frontends/browser/src/lib/markdown.ts`, `markdown-body.tsx`, `markdown.test.ts`):**
  - Added `__underline__` parsing and `<u>` rendering with unit tests so underlined Android entries display identically on the web app.

## 4. What was checked
- **Android formatting & static analysis:** `dart format lib test`; `flutter analyze` → **0 issues**.
- **Android automated tests (`flutter test`):** **561 passed, 0 failed** (15 live sync tests skipped) across the entire suite, including new unit & widget tests for `JournalRichEditingController` (live B/I/U toggles, focus-gain mask preservation, nested combinations, Markdown round-trip), last-opened journal persistence across restart, entry viewer date pill editing, tab-switch keyboard dismissal, Today icon-only tap, Routine icon edit, full-width divider geometry, Archive sheet restore, two-beat completion pacing, and Edit layout drag-reorder inside `HomeShell`.
- **Web checks (`frontends/browser/`):** `pnpm dlx prettier@3 --write`, `pnpm lint` (**0 errors, 0 warnings**), `pnpm exec vitest run src/lib/markdown.test.ts` (**9/9 passed**), `pnpm build` (**succeeded**, 38/38 routes, TypeScript clean).
- **Samsung Galaxy A15 (`RF8WC04AAZY`):** Built and installed release APK **`4.0.17+36`** (`23.5 MB`) via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`; verified `versionName=4.0.17` / `versionCode=36` and `adb logcat -d -s flutter:E AndroidRuntime:E` (**0 errors**). (Phone screen was locked with a screen lock, so interactive on-device video capture was not run; phone settings were restored cleanly.)

## 5. Owner actions
- Review and commit the working tree changes on `main` (never committed by the agent).
- Build and upload Android **`4.0.17+36`** (signed with your upload key in `frontends/mobile/android/key.properties`):
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test
  flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- **Google Play release notes** (454 characters):
  ```
  <en-US>
  Smoother Today & Journal polish:
  • Sliding week-pill focus, date-switch reveals, unlimited future calendar preview, and a slower two-beat habit completion animation.
  • Tap habit or routine icons on Today to open/edit; smoother drag-to-reorder in Edit layout; compact Write & Archive pills.
  • Live Bold, Italic & Underline in Journal, three-dot menu for Mood/Link/Prompt/#, smoother keyboard & search, remembered last journal, and tappable entry date pill.
  </en-US>
  ```

## 6. Scope
Android app (`frontends/mobile/`), Web Markdown underline rendering parity (`frontends/browser/`), and documentation only. Zero changes to `backend/`, SQLite schema, sync protocol (`>= 4.0.0` Android / `>= 2.0.0` Web), or scoring rules (`scoring.py`, `scoring.dart`, `habits.ts`).

## 7. Follow-up
- Unlock the Samsung Galaxy A15 whenever you want to try the newly installed `4.0.17+36` build in hand; consider `/cleanup` (milestone) to tidy local caches if desired.

## 8. Files changed
- **Android app:**
  - `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/core/version.dart` (`4.0.17+36`)
  - `frontends/mobile/lib/app_controller.dart`
  - `frontends/mobile/lib/ui/home_shell.dart`
  - `frontends/mobile/lib/ui/hp_controls.dart`
  - `frontends/mobile/lib/ui/hp_icons.dart`
  - `frontends/mobile/lib/ui/today_view.dart`
  - `frontends/mobile/lib/ui/today_week_header.dart`
  - `frontends/mobile/lib/ui/today_carousel.dart`
  - `frontends/mobile/lib/ui/today_habit_grid.dart`
  - `frontends/mobile/lib/ui/today_screen.dart`
  - `frontends/mobile/lib/ui/journal_markdown.dart`
  - `frontends/mobile/lib/ui/journal_composer_sheet.dart`
  - `frontends/mobile/lib/ui/journal_screen.dart`
  - `frontends/mobile/test/app_test.dart`
  - `frontends/mobile/test/hp_screens_test.dart`
  - `frontends/mobile/test/journal_markdown_test.dart`
  - `frontends/mobile/test/journal_screen_test.dart`
  - `frontends/mobile/test/smooth_ui_test.dart`
  - `frontends/mobile/test/today_view_test.dart`
- **Web app:**
  - `frontends/browser/src/lib/markdown.ts`
  - `frontends/browser/src/components/journal/markdown-body.tsx`
  - `frontends/browser/src/lib/markdown.test.ts`
- **Docs:**
  - `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/logs/work/2026-12/2026-12-18-today-journal-polish-and-rich-text.md`
