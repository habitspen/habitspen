# Contrast polish, Settings back pill, sign-out auth routing, sticky Journal header & flame alignment (Android 4.0.10)

## 1. Branch, date and status
17 December 2026, working tree on `main` at `51f9de2` (not committed). Release version: **`4.0.10+29`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app and docs only.

## 2. Owner decisions (17 Dec 2026)
- **Settings back button:** Give the back button on Settings sub-pages clear contrast so it stands out immediately instead of looking like faint muted text.
- **Welcome screen vs. login/sign-up default:** Show the welcome screen only on a fresh install. Signing out (or clearing guest data) always opens the login / sign-up page directly.
- **Journal header & scroll controls:** Keep the Journal top header (title, switcher, search, and filter controls) pinned and visible at all times, and add scroll-to-top and scroll-to-bottom buttons.
- **Flame / streak 0 ↔ 1 alignment:** Eliminate the horizontal jump and layout shift that occurred during the flame/streak animation whenever `0` or `1` appeared.
- **Overall contrast:** Increase contrast thoughtfully across borders, dividers, secondary text, inactive controls, and empty check circles across all 4 themes.

## 3. What the app does now
- **High-contrast Settings back button (`settings_screen.dart`):** Every Settings sub-page's `< Settings` back control is now a proper pill button (`HpSurfaceButton`, matching the Habit detail page) with crisp foreground ink and a clear surface fill and border across Light, Dark, Black, and Liquid Glass.
- **Welcome screen on fresh install only (`app_controller.dart`, `login_screen.dart`, `welcome_screen.dart`):**
  - Persists a phone-local `welcome_seen` flag (kept across `_wipePhone()`, sign-out, account deletion, and guest data deletion, and backfilled on startup for already-signed-in/guest upgrades).
  - A fresh install still opens on the "Try it first" welcome screen; once the app has been used (signed in, signed up, started as guest, or signed out), signing out always lands on the login / sign-up screen.
  - When cleanly signed out on the login screen (no unsynced account left on the phone), a secondary **"Start without an account"** pill remains available below **Log in** so offline guest mode is still reachable without returning to the welcome screen.
- **Sticky Journal header & scroll-to-top / scroll-to-bottom buttons (`journal_screen.dart`):**
  - The Journal top header (journal switcher, entry count, Search & Filter circles, collapsible search bar, and active filter chips) now stays pinned above the scrollable list with a subtle hairline divider when scrolled.
  - A floating capsule pill (`↑ | ↓`, 48 dp tap targets, matching the Pen FAB's surface/shadow styling and Lighter effects rules) appears on the bottom-left whenever the journal list is scrollable, letting you jump smoothly to the top or bottom in one tap (with multi-pass bottom settling for long variable-height journals, and instant jump under Reduce motion).
- **Zero layout shift on flame & `0` ↔ `1` streak rolls (`hp_controls.dart`, `today_habit_grid.dart`):**
  - Root cause: bundled `Urbanist-Bold.ttf` does not contain OpenType `tnum` figures (`'0'` is 1209 units wide vs. `'1'` at 660 units), and `HpRollingNumber` centered rolling digits inside a wider `Stack` before snapping back to a plain left-aligned `Text`.
  - `HpRollingNumber` now measures effective glyph widths once per `(style, textScaler, textDirection)`, aligns rolling digits left (`Alignment.centerLeft`), smoothly interpolates digit slot widths during transitions (including `9 ↔ 10` and routine count suffixes), and stabilizes single-digit streak counts (`suffix.isEmpty`) to a consistent minimum `'0'` width so the flame and digit never shift by even a fraction of a pixel on `0 ↔ 1`.
  - Unlit flame opacity on Today tiles bumped from `0.55` to `0.68` for crisper visibility.
- **Sharper contrast across all 4 themes (`hp_theme.dart`, `hp_controls.dart`):**
  - Strengthened `hairBorder`, `raiseBorder`, `line`, `line2`, `mute`, `off`, `placeholder`, Light `srf`/`hsrf`, Liquid Glass `card`, and the empty habit tick circle outline (`1.75 px`), making cards, pills, calendar arrows, checkboxes, dividers, and secondary labels cleaner while passing WCAG AA across all 4 themes × 4 accents × 9 habit colours.

## 4. What was checked
- `dart format` run on all 13 changed Dart files.
- `flutter analyze`: clean (`No issues found!`).
- `flutter test`: **527 passed**, 15 live sync skipped, 0 failed.
  - Added tests in `test/app_test.dart` (fresh install → WelcomeScreen, sign-out & delete-guest-data → LoginScreen), `test/journal_screen_test.dart` (pinned header stays fixed while scrolling + scroll-to-top/bottom buttons), `test/today_polish_test.dart` (`0 ↔ 1` streak roll with real `Urbanist-Bold.ttf` verifying `< 0.01 px` drift in streak rect and digit x-position), and `test/smooth_ui_test.dart` (Settings back button renders as `HpSurfaceButton`).
- Visual screenshots (`flutter test tool/screenshots_test.dart`, 19/19 passed): visually inspected `10b-settings-appearance.png`, `20-today-top-{light,dark,black,glass}.png`, `11-journal.png`, `08-stats.png`, and `12-login.png`.
- Built and installed release APK (`4.0.10+29`) on the connected **Samsung Galaxy A15** (`RF8WC04AAZY`) via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY` and verified clean launch.
- **Release notes** (404 characters):
  ```
  <en-US>
  Polish and easier reading:
  • Stronger contrast on cards, borders, secondary labels, empty check circles, and the Settings back button across all 4 themes.
  • Journal's header with search and filters now stays pinned at the top, with new scroll-to-top and scroll-to-bottom buttons.
  • Signing out now goes straight to the log in / sign up screen (the welcome screen shows only on a fresh install).
  • Fixed a tiny shift next to habit streak flames when rolling between 0 and 1.
  </en-US>
  ```

## 5. Owner actions
- Review and commit the working tree changes.
- Build and upload `4.0.10+29`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
  Release notes: end of §4.

## 6. Scope
Android app (`frontends/mobile/`) and documentation only. No changes to `backend/`, `frontends/browser/`, scoring, or sync protocol.

## 7. Follow-up
- Web parity for the pinned Journal header / scroll-to-top & bottom buttons and contrast token tuning if desired on `frontends/browser/`.
- Optional enhancement based on owner answer to the scroll-position question: tapping an already-active bottom tab icon to smoothly scroll that tab back to the top.

## 8. Files changed
- `AGENTS.md`
- `frontends/mobile/AGENTS.md`
- `frontends/mobile/pubspec.yaml`
- `frontends/mobile/lib/core/version.dart`
- `frontends/mobile/lib/app_controller.dart`
- `frontends/mobile/lib/ui/hp_theme.dart`
- `frontends/mobile/lib/ui/hp_controls.dart`
- `frontends/mobile/lib/ui/settings_screen.dart`
- `frontends/mobile/lib/ui/journal_screen.dart`
- `frontends/mobile/lib/ui/today_habit_grid.dart`
- `frontends/mobile/lib/ui/login_screen.dart`
- `frontends/mobile/lib/ui/welcome_screen.dart`
- `frontends/mobile/test/app_test.dart`
- `frontends/mobile/test/journal_screen_test.dart`
- `frontends/mobile/test/today_polish_test.dart`
- `frontends/mobile/test/smooth_ui_test.dart`
- `docs/logs/work/2026-12/2026-12-17-ui-contrast-journal-auth-flame.md` (new)
