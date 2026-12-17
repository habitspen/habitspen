# Steady 60 fps, Lightweight Effects Everywhere, Smooth Page/Tab Motion & Single Journal Jump Button (Android `4.0.12+31`)

## 1. Branch, date and status
17 December 2026, branch `perf/steady-60fps-smooth-motion` (from `main` at `4184634`). Not committed. Release version: **`4.0.12+31`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app and docs only; backend and web app are unchanged.

## 2. Owner decisions (17 Dec 2026)
- **Steady 60 fps & lightweight effects everywhere:** Remove both **High refresh rate** and **Lighter effects** switches from Settings › Appearance (and the startup phone-speed check). Run all devices at a steady 60 Hz with zero live `BackdropFilter` screen blurs. Liquid Glass keeps its glowing backdrop, translucent cards over glows, and top specular edge highlights, while floating sheets, the bottom bar, and floating buttons use crisp solid `#14141A` fills.
- **Controlled app-open intro & smooth page/tab switching:** Add a calm, controlled hold + GPU-light launch intro when opening the app, smooth directional tab switching animations, and crisp slide-and-fade pushed-page transitions that run smoothly on slow phones.
- **Calendar swipe smoothness:** Eliminate the stutter when swiping left/right on both the week strip and full month calendars on the Galaxy A15 and low-end phones.
- **Journal jump button:** Replace the bottom-left horizontal `↑ | ↓` pill with a **single vertical button** on the **right side** above the Pen FAB, shown only when there are **more than 20 journal entries** (and the list is scrollable). It follows the user's last scroll direction (`↓` while scrolling down to jump to bottom; `↑` while scrolling up to jump to top), flips at both ends, and scrolls smoothly without jitter.
- **Scope:** Android only for now.

## 3. What the app does now
- **Steady 60 fps & zero live blur (`MainActivity.kt`, `system_channel.dart`, `app_controller.dart`, `hp_theme.dart`, `home_shell.dart`, `hp_controls.dart`, `today_screen.dart`, `today_celebration.dart`, `settings_cards.dart`):**
  - Deleted `lib/data/phone_class.dart`, removed `High refresh rate` and `Lighter effects` from Settings › Appearance, and cleaned up retired `high_refresh` / `lighter_effects` metadata keys on startup.
  - `MainActivity.kt` requests a steady 60 Hz (`preferredDisplayModeId` + `preferredRefreshRate = 60.0f`) on start and `onResume`.
  - Zero `BackdropFilter` widgets across all 4 themes (`barBlurSigma`, `surfaceBlurSigma`, `sheetBlurSigma`, and `liftedBlurSigma` all `0.0`).
  - Today's 100% celebration uses a crisp `1.3 s` burst with a calm lit flame (no continuous flicker loop).
- **Controlled cold-start intro (`launch_intro.dart`, `main.dart`):**
  - `HpLaunchIntro` holds Android's splash picture for `260 ms` (`hpLaunchIntroHold`) then plays a `780 ms` GPU-only `Transform.scale` / `Transform.translate` / `Opacity` animation (caching `HpBrandMark` and wordmark once in `RepaintBoundary`s).
  - Underlying app performs a subtle `0.985 → 1.0` settle as the intro fades out; heavy timezone decoding and reminder scheduling (`Reminders.preloadTimeZones()` + `reminders.init()`) wait until `onIntroDone` fires so nothing competes with the opening animation.
- **Directional tab & page transitions (`home_shell.dart`, `hp_theme.dart`):**
  - Tapping a tab slides outgoing and incoming `RepaintBoundary` tab layers side-by-side over `240 ms` (`Curves.easeOutCubic`) with zero blank cover flash (`280 ms` pill glide; Reduce motion keeps a `120 ms` fade-only cover).
  - `HpPageTransitionsBuilder` uses `260 ms` forward / `220 ms` reverse slide-and-fade with `-6%` parallax on the frozen `HpPageSnapshot` texture (transparent fallback on Glass), keeping Android's native predictive back preview during back-swipes.
- **Smooth week & month calendars (`hp_slide_pager.dart`, `today_week_header.dart`, `today_screen.dart`, `stats_charts.dart`, `habit_detail_screen.dart`):**
  - All month calendars pad to 6 rows so 5- and 6-row months share identical height and `RenderSlidePager` stays on its paint-only fast path (zero mid-swipe page re-layouts and no per-frame `markNeedsSemanticsUpdate()`).
  - `_MonthDayCell` uses a stateless `GestureDetector` instead of `HpPress` (eliminating 42 controller allocations per new month), off-week sliding pages skip `_AnimatedWeekCrown` controllers, and `TodayScreen` pre-warms adjacent week scores when idle.
- **Single right-side Journal jump button (`journal_screen.dart`):**
  - Shown at `right: 18` above the Pen FAB only when `> 20` entries exist and the list is scrollable.
  - Smoothly rotates `↓` ↔ `↑` (`200 ms`) following scroll direction (auto-flipping at top/bottom).
  - Short jumps (`≤ 1.8×` viewport) glide in a single `300 ms` `animateTo`; long jumps (`> 1.8×` viewport) fade out (`110 ms`), skip intermediate day `dayView` calculations while settling silently, then fade back in while gliding smoothly to the exact top or bottom.

## 4. What was checked
- `dart format` run on all changed Dart files; `flutter analyze` clean (`No issues found!`).
- **Full unit & widget suite (`flutter test -j 1` in batches):** **523 passed**, 15 live sync skipped, 0 failed.
- **Screenshots (`flutter test tool/screenshots_test.dart`):** **19/19 passed**; visually inspected `10b-settings-appearance.png`, `20-today-top-glass.png`, and `22-tab-switch-100ms-light.png`.
- **Real Galaxy A15 (`RF8WC04AAZY`, heavy sample = 40+10 habits, 12 routines, 540 days, 420 journal entries):**
  - Normal A15: `light/today_month_swipe` **3.3%** janky (build p50 1.4 ms, p90 2.4 ms, raster p90 9.4 ms), `light/tab_switch_all` **2.6%** janky, `light/stats_calendar_swipe` **1.5%** janky, `light/journal_scroll_year` **0.08%** janky, `light/settings_scroll` **0%** janky; Liquid Glass `tab_switch_all` **4.2%** janky, `today_month_swipe` **7.7%** janky, `journal_scroll_year` **0.3%** janky, `stats_calendar_swipe` **2.2%** janky.
  - Weak-phone simulation (`weak_phone.ps1 -Mode on -PixelScale 1.33`: 60 Hz, throttled CPU, 4 busy loops, `1436×3112` 1.33× pixels, `cpu_bench_ms` 262.7 ms): `light/today_month_swipe` build p50 **1.4 ms** / p90 **3.0 ms** / max **42.1 ms**; `glass/today_month_swipe` build p50 **1.5 ms** / p90 **3.2 ms** / max **38.4 ms**; `glass/tab_switch_all` **18.7%** janky (down from 74% before); `glass/journal_scroll_year` **9.6%** janky.
  - Installed release build **`4.0.12+31`** (`23.4 MB`) via `tool/install_phone_build.ps1 -Serial RF8WC04AAZY`, recorded cold start (`screenrecord` + `ffmpeg` contact sheet `hp_launch_sheet.png`) and inspected frames: seamless handoff from Android splash to `HpLaunchIntro` to live Welcome preview with zero double-logo or stutter. Phone restored (`weak_phone.ps1 -Mode off`, `stay_on_while_plugged_in 0`).
- **Release notes** (398 characters):
  ```
  <en-US>
  Smoother everywhere at a steady 60 fps:
  • Steady 60 fps and lightweight effects are now standard on every phone (removed High refresh rate and Lighter effects toggles).
  • Smoother app-open animation, directional tab switching, and faster page transitions.
  • Much smoother left/right swiping on week and month calendars.
  • Journal now has a single vertical jump button on the right (for 21+ entries) with silky-smooth scrolling to top or bottom.
  </en-US>
  ```

## 5. Owner actions
- Review and commit the working tree changes on `perf/steady-60fps-smooth-motion` (Android + docs only).
- Build and upload `4.0.12+31`:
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
- Optional web parity for the single Journal scroll-to-top/bottom button if desired later.

## 8. Files changed
- **Android app:**
  - `frontends/mobile/pubspec.yaml`, `lib/core/version.dart` (`4.0.12+31`)
  - `android/app/src/main/kotlin/com/habitspen/app/MainActivity.kt`
  - `lib/data/system_channel.dart`, deleted `lib/data/phone_class.dart`
  - `lib/app_controller.dart`, `lib/main.dart`
  - `lib/ui/hp_theme.dart`, `home_shell.dart`, `hp_controls.dart`, `settings_cards.dart`, `launch_intro.dart`, `hp_slide_pager.dart`, `today_screen.dart`, `today_celebration.dart`, `today_week_header.dart`, `stats_charts.dart`, `habit_detail_screen.dart`, `journal_screen.dart`
- **Tests & tools:** `test/app_test.dart`, `test/lighter_effects_test.dart`, `test/hp_foundation_test.dart`, `test/today_polish_test.dart`, `test/smoothness_test.dart`, `test/hp_screens_test.dart`, `test/journal_screen_test.dart`, `tool/screenshots_test.dart`, `integration_test/walkthrough_test.dart`
- **Docs:** `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/architecture/mobile-gotchas.md`, `docs/architecture/mobile-architecture.md`, `docs/product/behaviour.md`, and this log.
