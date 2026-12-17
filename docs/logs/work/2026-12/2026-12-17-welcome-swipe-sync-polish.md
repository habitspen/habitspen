# Non-Scrolling Welcome, Multi-Tab Swiping, Smooth Sync Counts & Auth Polish (Android `4.0.13+32`)

## 1. Branch, date and status
17 December 2026, working tree changes on `perf/steady-60fps-smooth-motion` (uncommitted). Release version: **`4.0.13+32`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app and docs only; backend and web app are unchanged.

## 2. Owner decisions (17 Dec 2026)
- **Non-scrolling welcome screen & cleaner footer:** Remove `"Free, no ads, open source."` from `WelcomeScreen` and remove `SingleChildScrollView` so no phone ever has to scroll on the welcome screen, even on compact devices or large accessibility text sizes.
- **Smooth guest entry:** Clicking `"Start without an account"` transitions smoothly into the Today tab.
- **Uninterrupted multi-page tab swiping:** Allow swiping continuously across multiple main tabs (`Today · Tiles · Journal · Stats · Settings`) in a single gesture, including when switching fingers mid-swipe.
- **Smoothly increasing download counts:** Animate `"items loaded so far"` / `"items downloaded"` numbers smoothly as sync pages arrive.
- **Self-hosted server icon:** Move the self-hosted server toggle to the lower-right corner of the login screen as a simple backend server icon matching the Habits Pen icon style (no visible `"Self-hosted server"` text).
- **Flashier, premium auth acceptance animation:** Enhance the login (`WelcomeBackScreen`) and sign-up (`_CheckEmailStep`) acceptance micro-animations while keeping them light and premium.

## 3. What the app does now
- **Non-scrolling Welcome (`welcome_screen.dart`, `welcome_preview.dart`):**
  - Removed `footerLine` (`"Free, no ads, open source."`) and `SingleChildScrollView`.
  - Uses `Expanded` + `FittedBox(fit: BoxFit.scaleDown)` for the upper lockup, live Today preview, and headline/subline, with `compact` spacing on shorter viewports (`availH < 680`) and full-width bottom-pinned CTAs whose labels also scale cleanly at `2.0x` text scale.
  - Updated `_measureReadTickCenter()` in `WelcomeTodayPreview` to use `ancestor: stageObj` so the demo touch indicator stays aligned if `FittedBox` scales the preview.
- **Smooth Welcome → Today transition (`main.dart`):**
  - Root `AnimatedSwitcher` uses a `420 ms` / `260 ms` custom `RepaintBoundary` transition (`FadeTransition` + subtle `SlideTransition` + `0.975 -> 1.0` scale-in for `HomeShell`, while `WelcomeScreen` gently recedes at `1.0 -> 0.96`).
- **Multi-page tab swiping (`home_shell.dart`):**
  - `_onTabDragUpdate` now rolls `_tab` forward/backward continuously across `0..4` whenever drag offset crosses `±1.0`, firing light haptics per page boundary and keeping `HpBottomBar`'s sliding pill tracking seamlessly across finger handoffs.
- **Smoothly counting download numbers (`hp_skeleton.dart`, `welcome_back_screen.dart`, `settings_cards.dart`):**
  - Added `HpAnimatedCountText` (eagerly initialized in `initState()`, `Curves.easeOutCubic`, adaptive duration for tiny vs. large batches, instant snap under Reduce motion, accurate target `Semantics` label) and wired it into `HpSyncingBanner`, `WelcomeBackScreen`, and Settings › Data & sync.
- **Lower-right self-hosted server icon (`hp_icons.dart`, `account_screens.dart`, `login_screen.dart`):**
  - Added `HpIconName.server` (`24×24`, `1.8` stroke, `.f` + `.o` roles) and a `footer` slot in `HpAuthScaffold`.
  - `LoginScreen` pins the `44×44` circular server button (`hp-selfhost-toggle`) to the lower-right corner with tooltip/semantics only, revealing a `_BlurReveal`-animated `HpAuthField` (`hp-selfhost-url`) when tapped.
- **Login & sign-up acceptance burst (`account_screens.dart`, `welcome_back_screen.dart`, `login_screen.dart`):**
  - Added GPU-light `HpAuthSuccessBurst` (radial accent aura, two staggered expanding rings, six geometric micro-glints, spring-pop + `-3.5°` tilt settle, single diagonal sheen sweep, and corner `HpIconName.check` badge) and wired it into `WelcomeBackScreen` (`1550 ms` + haptic tick) and `_CheckEmailStep` (`760 ms` + haptic tick).

## 4. What was checked
- `dart format` run on all changed Dart files; `flutter analyze` clean (`No issues found!`).
- **Full unit & widget suite (`flutter test -j 1`):** **528 passed**, 15 live sync skipped, 0 failed (including new tests for non-scrolling `WelcomeScreen` on `360x640` at `1.0x`/`2.0x` across all 4 themes, single-finger and two-finger relay multi-tab swipes, `HpAnimatedCountText`, lower-right `HpIconName.server`, and `HpAuthSuccessBurst`).
- **Screenshots (`flutter test tool/screenshots_test.dart`):** **19/19 passed**; visually inspected `12a-welcome.png`, `23-welcome-glass.png`, `12-login.png`, `23-login-dark.png`, and `12b-welcome-back.png`.
- **Release build installed on Galaxy A15 (`RF8WC04AAZY`):** `tool/install_phone_build.ps1 -Serial RF8WC04AAZY` for `4.0.13+32`.
- **Release notes** (454 characters):
  ```
  <en-US>
  Smoother onboarding, swiping, and sign-in:
  • The welcome screen now fits on every phone with no scrolling needed.
  • Starting without an account glides smoothly into Today.
  • Swipe seamlessly across multiple tabs in one motion—even when switching fingers.
  • Downloading item counts now roll up smoothly during sync.
  • Moved the self-hosted server option to a clean lower-right icon on the login screen.
  • Polished login and sign-up acceptance animations.
  </en-US>
  ```

## 5. Owner actions
- Review and commit the working tree changes (Android + docs only).
- Build and upload `4.0.13+32`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```

## 6. Scope
Android app (`frontends/mobile/`) and documentation only. Scoring, sync protocol, backend, and web app are unchanged.

## 7. Follow-up
- None.

## 8. Files changed
- **Android app:**
  - `frontends/mobile/pubspec.yaml`, `lib/core/version.dart` (`4.0.13+32`)
  - `lib/main.dart`
  - `lib/ui/welcome_screen.dart`, `lib/ui/welcome_preview.dart`
  - `lib/ui/home_shell.dart`
  - `lib/ui/hp_skeleton.dart`, `lib/ui/welcome_back_screen.dart`, `lib/ui/settings_cards.dart`
  - `lib/ui/hp_icons.dart`, `lib/ui/account_screens.dart`, `lib/ui/login_screen.dart`
- **Tests:**
  - `frontends/mobile/test/welcome_screen_test.dart`, `test/app_test.dart`, `test/smooth_ui_test.dart`, `test/initial_sync_loading_test.dart`, `test/stats_settings_auth_test.dart`
- **Docs:**
  - `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/logs/work/2026-12/2026-12-17-welcome-swipe-sync-polish.md`
