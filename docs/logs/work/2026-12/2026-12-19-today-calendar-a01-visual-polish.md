# Today Week Browsing, Per-Section Day Animations, Galaxy A01 Layouts & Visual Polish (Android `4.0.19+38`)

## 1. Branch, date and status
19 December 2026, uncommitted working-tree changes. Release version: **`4.0.19+38`** (Android only; web app untouched per owner decision). Status: **Complete**. All automated checks and A01 visual screenshots pass. No test phone was connected over USB during verification.

## 2. Owner decisions (19 Dec 2026)
- **Week swiping:** Swiping between weeks in the Today week strip leaves every day in the new week unselected until the user taps a day. The habits, routines, and score ring below keep showing the last selected day; the top month heading updates to match the week in view; and the **Today** pill shows whenever you swipe away from this week so you can glide back in one tap.
- **Day-switch animations:** Gate **Routines**, **Habits**, and the bottom **Write about today / Archive** row independently so each section only plays its fade-and-lift animation when something visible in that section actually changed (habits, done/progress state, streaks, routine status, or switching to/from a future day). If nothing changed, nothing animates.
- **Galaxy A01 (360 dp) single-line buttons:** Keep the **Today** pill on the top header row on 360 dp phones, and keep **Log in** and **Create account** side-by-side on one line in guest Settings by giving **Create account** proportional width.
- **Calendar sizing & Light theme dark grey:** Slim the week strip pill to `34 × 54 dp` (`radius 17`) and trim the full-scale month calendar circle to `36 × 36 dp`. Replace Light theme's pitch-black dark highlight fill (`#0A0A0A`) with charcoal dark grey (`#2E2E33`) across the whole Light theme.
- **Circular floating buttons:** Make Today's `+` Create button (`56 × 56`), Journal's pen button (`56 × 56`), and Journal's scroll-to-top/bottom button (`48 × 48`) complete circles.
- **Scope:** Android only for now — leave the web app untouched.

## 3. What the app does now
- **Week strip browsing (`today_screen.dart`, `today_week_header.dart`, `home_shell.dart`):** Swiping to another week no longer preselects a day (`selectedIndex = -1` while browsing another week). The last selected day's routines, habits, and score stay on screen, the month title rolls to the browsed week's month, and the **Today** pill (or tapping the **Today** bottom tab) glides the strip smoothly back to this week.
- **Smart per-section day animations (`today_screen.dart`):** Switching days compares the visible Routines, Habits, and Footer snapshots before animating. Tapping between days with identical habits, streaks, and journal counts triggers zero fade-and-lift motion; if only one section changed, only that section gently animates.
- **Single-line A01 buttons (`today_week_header.dart`, `settings_guest.dart`):** On `360 dp` screens, the **Today** button stays on the top header row alongside the month title, calendar button, and score ring (wrapping only below `320 dp` or above `1.35×` text scale). In guest Settings, **Log in** and **Create account** use a `2 : 3` flex split with single-line auto-fit so **Create account** no longer breaks onto two lines.
- **Visual polish (`today_week_header.dart`, `hp_theme.dart`, `today_screen.dart`, `journal_screen.dart`):** The week strip highlight/outline pill is now a sleeker `34 × 54 dp` capsule, the month calendar day circle is `36 × 36 dp`, Light mode's dark buttons and calendar highlights use charcoal dark grey (`#2E2E33`, `13.5:1` contrast with white text), and Today's `+`, Journal's pen, and Journal's scroll button are all complete circles.

## 4. What was checked
- `flutter analyze`: **0 issues**.
- `flutter test -j 1`: **569 passed, 0 failed** (15 live-sync skipped), including the new `test/today_calendar_polish_test.dart` (5 tests) and updated `week_fade_test.dart`, `smooth_ui_test.dart`, `hp_foundation_test.dart`, `app_test.dart`, and `hp_screens_test.dart`.
- `flutter test tool/screenshots_test.dart --name "A01"`: passed; visually inspected `60-screens-a01-light-1.png`, `60-screens-a01-light-2.png`, and `60-screens-a01-glass-1.png`.
- `adb devices -l`: no physical phone attached during this session.

## 5. Owner actions
- Review and commit the working tree (never committed by the agent). Suggested commit message: `fix(mobile): refine week browsing, day animations, A01 layout, and styling`
- Build and upload Android **`4.0.19+38`**, signed with your upload key in `frontends/mobile/android/key.properties`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- **Google Play release notes** (399 characters):
  ```
  <en-US>
  Smoother calendar browsing and visual polish:
  • Swiping between weeks no longer preselects a day; tap any day when you're ready.
  • Switching between days with unchanged habits no longer replays unnecessary animations.
  • The Today button and Settings Create account button now stay on a single line on smaller phones.
  • Slimmer calendar highlights, softer charcoal grey in Light mode, and circular floating buttons.
  </en-US>
  ```

## 6. Scope
Android app (`frontends/mobile/`) and docs only. Zero changes to `frontends/browser/`, `backend/`, SQLite schema, sync protocol, or scoring rules.

## 7. Follow-up
- Connect the Samsung Galaxy A01 (`R9PN108PDGJ`) or A15 (`RF8WC04AAZY`) and run `frontends/mobile/tool/install_phone_build.ps1 -Serial <serial>` to test `4.0.19+38` directly on hardware.
- Mirror matching visual/interaction updates to the web app later if desired.

## 8. Files changed
- `frontends/mobile/lib/ui/home_shell.dart`
- `frontends/mobile/lib/ui/today_screen.dart`
- `frontends/mobile/lib/ui/today_week_header.dart`
- `frontends/mobile/lib/ui/settings_guest.dart`
- `frontends/mobile/lib/ui/hp_theme.dart`
- `frontends/mobile/lib/ui/journal_screen.dart`
- `frontends/mobile/pubspec.yaml` & `frontends/mobile/lib/core/version.dart` (`4.0.19+38`)
- `frontends/mobile/test/today_calendar_polish_test.dart` (new)
- `frontends/mobile/test/hp_foundation_test.dart`, `smooth_ui_test.dart`, `app_test.dart`, `hp_screens_test.dart`, `week_fade_test.dart`
- `AGENTS.md`, `frontends/mobile/AGENTS.md`, and this work log.
