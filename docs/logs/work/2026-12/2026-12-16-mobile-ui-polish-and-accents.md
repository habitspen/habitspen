# Accent colours, swipeable tabs, smooth theme transitions & Settings polish (Android 4.0.6)

## 1. Branch, date and status
16 December 2026. Android and documentation, on `mobile-ui-polish-accents` from `main` at `6f2939a`. Not committed.

## 2. Owner decisions (16 Dec 2026)
- **4 accent colours (per device):** Orange (default), Blue, Green, and Magenta. Android only for now; web parity follows in a separate change.
- **Theme switching:** Soft, seamless cross-dissolve (~360 ms; 120 ms under Reduce motion; instant under Android's OS-level Remove animations).
- **Tab swiping:** Swipe left/right across the 5 main tabs (`Today · Tiles · Journal · Stats · Settings`). Inside Tiles, swiping moves between `Habits` and `Routines` first, then yields past either edge to `Today` or `Journal`.
- **Settings polish:** Sub-page headers stay pinned while scrolling; the `Match device | Reduce` motion toggle glides smoothly even when Reduce motion is active; leaving any Settings sub-page in Liquid Glass no longer flashes black.
- **Habits / Routines switcher:** Larger, GPU-composited sliding pill linked 1:1 to swipe progress, with side-by-side page sliding.
- **Test phone & test accounts:** Document the connected Samsung Galaxy A15 (`SM_A155F`, serial `RF8WC04AAZY`) as a dedicated dev device agents may freely install/uninstall on. Keep the 5 manual test account credentials strictly in git-ignored `test-accounts.local.md` at the repo root (never committed).
- **Release hand-off rule:** After every Android change when suggesting a commit message, bump the version and provide the release version, ready-to-run PowerShell commands to build both `.aab` and `.apk`, and ready-to-paste Google Play `<en-US>` release notes (≤ 500 characters).

## 3. What the app does now
- **4 accent colours (`Settings › Appearance`):** Choose **Orange** (default), **Blue**, **Green**, or **Magenta**. Saved per device in local metadata (`hp_accent`, preserved across account sign-out). Every theme (Light, Dark, Black, Liquid Glass), calendar heatmap shade, active pill, FAB, avatar, toast, celebration flame core, and Liquid Glass glow triad adapts with WCAG AA contrast.
- **Seamless theme & accent cross-dissolve:** Switching themes or accents snapshots the previous frame once and cross-dissolves smoothly into the new look in 360 ms (`Curves.easeInOutCubic`; 120 ms under Reduce motion; instant under OS Remove animations).
- **Sticky Settings sub-page headers:** Opening any Settings option pins the `← Settings` button and page heading at the top at all times while the cards scroll underneath behind a subtle hairline divider.
- **Motion toggle exception:** The `Match device | Reduce` toggle in **Settings › Appearance** glides smoothly back and forth even when `Reduce` is turned on (only Android's OS-level *Remove animations* makes it instant).
- **Liquid Glass back-navigation fix:** Leaving Appearance or any other Settings sub-page in Liquid Glass no longer flashes a flat black background before the glowing canvas returns.
- **Larger, fixed `Habits | Routines` pill & page slide:** The switcher is taller (`52 dp`, `16.5 px` text), slides on the GPU in lockstep with your finger, and tints labels smoothly. `Habits` and `Routines` now slide side by side via `HpSlidePager` instead of cross-fading awkwardly, and the Today's timeline height interpolates cleanly.
- **Swipe between tabs:** Drag left or right anywhere on the main tabs (`Today ↔ Tiles (Habits ↔ Routines) ↔ Journal ↔ Stats ↔ Settings`) to move between pages with the bottom bar's sliding pill following your finger live. Inner horizontal controls (week strip, month calendars, habit sliders, Today's Edit layout mode, and Habits reorder mode) continue to work normally without triggering tab swipes.
- **Version:** **4.0.6+25**.

## 4. What was checked
- `dart format` run on all 16 changed Dart files.
- `flutter analyze`: clean (0 issues).
- `flutter test`: **504 passed**, 15 live sync tests skipped, 0 failed.
  - Added tests in `test/hp_foundation_test.dart`, `test/smoothness_test.dart`, and `test/smooth_ui_test.dart` covering all 4 accents × 4 themes (including WCAG AA contrast across all 96 calendar shades and persistence across restarts), pinned Settings headers, Motion toggle animation under Reduce motion, Liquid Glass transparent transition fallback, `Habits | Routines` pill sizing/sync and edge-yielding swipe, and 5-tab finger-following swipe with Edit layout lock.
- Screenshots (`flutter test tool/screenshots_test.dart` for `settings` and `habits`) visually inspected for `10b-settings-appearance.png`, `06-habits.png`, and `06b-routines.png`.
- Built release APK (`4.0.6+25`) and installed on the connected **Samsung Galaxy A15** (`RF8WC04AAZY`) via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`, then launched `com.habitspen.app` and verified clean Impeller (Vulkan) startup with zero runtime errors in `adb logcat`.

## 5. Owner actions
- Try the new `4.0.6+25` build already installed on the Galaxy A15: test the 4 accent colours, theme cross-dissolve, Liquid Glass back navigation, sticky Settings headers, Motion toggle under Reduce motion, `Habits | Routines` pill, and horizontal tab swiping.
- Commit branch `mobile-ui-polish-accents`, then build the signed `.aab` (for Google Play internal testing) and `.apk` (for direct install). Play release notes:

```
<en-US>
Pick your accent colour: Orange, Blue, Green, or Magenta in Settings › Appearance (all 4 themes). Swipe left or right to switch tabs, including across Habits and Routines. Switching themes now glides with a soft cross-dissolve, Liquid Glass no longer flashes black when leaving Settings pages, Settings headers stay pinned while scrolling, the Motion toggle glides smoothly even with Reduce motion on, and the Habits/Routines pill is larger and smoother.
</en-US>
```

## 6. Scope
Android app and documentation only. No scoring, database schema, sync, backend, or web changes.

## 7. Follow-up
- **Web parity:** Bring the 4 per-device accent colours (Orange, Blue, Green, Magenta), smooth theme cross-dissolve, sticky Settings sub-page headers, Motion toggle exception, and horizontal tab swiping to `frontends/browser/`.

## 8. Files changed
- `.gitignore` (ignored `/test-accounts.local.md`)
- `AGENTS.md`, `frontends/mobile/AGENTS.md`
- `docs/architecture/mobile-architecture.md`, `docs/architecture/mobile-gotchas.md`, `docs/architecture/testing.md`
- `docs/product/behaviour.md`, `docs/product/play-store-release.md`, `docs/product/ui-ux-brief.md`
- `docs/logs/work/2026-12/2026-12-16-mobile-ui-polish-and-accents.md` (new)
- `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/core/version.dart`
- `frontends/mobile/lib/app_controller.dart`, `frontends/mobile/lib/main.dart`
- `frontends/mobile/lib/ui/hp_theme.dart`, `hp_controls.dart`, `hp_slide_pager.dart`, `home_shell.dart`
- `frontends/mobile/lib/ui/habits_screen.dart`, `settings_screen.dart`, `settings_cards.dart`
- `frontends/mobile/lib/ui/today_screen.dart`, `today_habit_grid.dart`, `today_celebration.dart`
- `frontends/mobile/test/hp_foundation_test.dart`, `test/smooth_ui_test.dart`, `test/smoothness_test.dart`
