# Android 60 fps Smoothness, UX Polish & Full Verification Wave (`4.0.15+34`)

## 1. Branch, date and status
17 December 2026. Wave planned on `main` (at `ce7dbdc`, Android `4.0.14+33`); execution branch for Prompts 1–5: `perf/smoothness-v4-wave`. Status: **Ready to run** (5-step prompt wave authored in [docs/plans/android-smoothness-v4/README.md](../../../plans/android-smoothness-v4/README.md)). Target Android release version (bumped in Prompt 5): **`4.0.15+34`**.

## 2. Owner decisions (17 Dec 2026)
- **Steady 60 fps & lightest possible effects everywhere:** Keep high refresh rate removed and run all devices (low-end and high-end) at a steady 60 fps with zero live blurs, zero unnecessary full-screen offscreen layers, and calm, premium motion.
- **Stay on Flutter for launch (no Kotlin rewrite now):** Codebase audit confirmed `frontends/mobile/` holds 52,745 lines of Dart + 20,509 lines of tests; remaining stutters come from specific app-level rendering/layout/gesture bugs rather than a Flutter ceiling, and real `arm64-v8a` Play downloads are only ~11–12 MB (of the 62.6 MB multi-ABI `.aab` with debug symbols).
- **5-step prompt wave covering every requested fix + real-device proof:**
  1. Steady 60 fps engine, controlled launch intro, page transitions, and smooth week + full month calendar swipes.
  2. Non-scrolling Welcome (no "Free, no ads, open source." banner) + smooth guest entry, continuous multi-page & finger-switching tab swipes, smooth sync item counts, lower-right self-hosted server icon, flashier premium auth acceptance burst, and jitter-free single right-side Journal jump button (`> 20` entries, flips top/bottom).
  3. Smooth Habit Detail/Stats and Habit/Routine edit popups (open & close from any screen), hold tile → Edit layout, more opaque edit resize icon, live `> 0%` percent streak flame, Today Incomplete/Completed split, routine carousel current-tab default & scroll retention, and completed routine shading.
  4. Web parity (`frontends/browser/`) and full automated verification + 4-theme screenshot audit.
  5. Real Galaxy A15 (`RF8WC04AAZY`) normal + weak-phone simulation (`weak_phone.ps1`) + OpenGL ES profiling, `adb screenrecord` video inspection, final fixes, and release `4.0.15+34` hand-off.

## 3. What the app does now (Audit of `4.0.14+33` Baseline)
Commits `27a0b4b` (`4.0.12+31`), `efb5b13` (`4.0.13+32`), and `ce7dbdc` (`4.0.14+33`) implemented first passes on Android, but `4.0.13` and `4.0.14` were never profiled on the Galaxy A15 or weak-phone simulator, and our audit identified concrete remaining defects for Prompts 1–5 to fix:
- **Step 1 targets:** Live `ImageFilter.blur` still runs in `login_screen.dart` (`_ModeSwap`, `_BlurReveal`); synchronous screen snapshot + blur still runs in `today_screen.dart` (`_openCreateMenu`); full-screen `Opacity` `saveLayer`s still run in `launch_intro.dart` and `today_week_header.dart`; `main.dart` scales root without `RepaintBoundary` and recreates `CurvedAnimation` inside `AnimatedSwitcher`; `hp_theme.dart` sets `HpPageTransitionsBuilder.delegatedTransition` to `PredictiveBackPageTransitionsBuilder.delegatedTransition` (causing mismatched outgoing transitions); `TodayScreen.barsForWeek` and `HabitDetailScreen.monthData` compute uncached calendar data on Drag Frame 1; `HpSlideLabel` uses `Opacity`.
- **Step 2 targets:** `home_shell.dart` uses a single-pointer `GestureDetector` that can stall or collide with inner pagers (`Tiles` / `TodayRoutineCarousel`) on multi-page finger-switching swipes and wakes offstage tabs synchronously mid-drag; `journal_screen.dart` wraps its full `ListView.builder` in `Opacity`, limits bottom-settle to 6 passes, and calls `setState(() {})` mid-jump (re-filtering and re-grouping 400+ entries on the UI thread).
- **Step 3 targets:** `habit_detail_screen.dart` still uses two `IntrinsicHeight` rows and builds the 6-row calendar + notes + journal synchronously on Frame 1; `showHpBottomSheet` (`hp_controls.dart`) draws a full-sheet `blurRadius: 40` shadow on every slide frame and leaves background routes painting behind tall editors; `TodayHabitTileCard` does not preview flame ignition while dragging `_draggingPct`; `Tiles` › Routines rows need completed-routine shade verification.
- **Step 4 targets:** Web `frontends/browser/src/lib/streak.ts` still requires `100%` for percent flames; web Today lacks Incomplete/Completed split, completed routine shading, and routine carousel current-tab default.
- **Step 5 targets:** Extend `integration_test/walkthrough_test.dart`, profile on `RF8WC04AAZY` (normal + weak-phone + OpenGL ES), record & inspect `adb screenrecord` videos, fix outliers, and ship `4.0.15+34`.

*(Prompts 1–5 will append completed changes below as each step finishes.)*

## 4. What was checked
- **Pre-wave audit (17 Dec 2026):** Audited `frontends/mobile/` (69 Dart files / 52,745 LOC, 39 test files / 20,509 LOC), `frontends/browser/src/lib/streak.ts`, `android/app/build.gradle.kts`, `MainActivity.kt`, and `build/app/outputs/bundle/release/app-release.aab` (62.6 MB total: ~32 MB Play Console debug symbols, ~20 MB extra ABIs, ~11–12 MB `arm64-v8a` user download).
- **Step 1–5 verification results:** *(Pending execution of Prompts 1–5.)*

## 5. Owner actions
- Commit the prompt wave files (or start directly on Prompt 1 in a fresh session).
- Run Prompts 1 → 5 **one at a time** (16 GB RAM rule), pasting each prompt's `text` block from `docs/plans/android-smoothness-v4/` into a fresh agent session.
- Reconnect and unlock the Samsung Galaxy A15 (`RF8WC04AAZY`) before running Prompt 5.

## 6. Scope
Planning & documentation only in this turn (`docs/plans/android-smoothness-v4/`, `docs/plans/README.md`, `docs/README.md`, and this progress log). No app code, backend, sync, or scoring files modified yet.

## 7. Follow-up
- Execute Prompts 1 through 5 sequentially on branch `perf/smoothness-v4-wave`.

## 8. Files changed
- **New wave:** `docs/plans/android-smoothness-v4/README.md`, `prompt-1-60fps-engine-transitions-calendars.md`, `prompt-2-welcome-swipe-auth-journal.md`, `prompt-3-today-routines-flame-editors.md`, `prompt-4-web-parity-and-verification.md`, `prompt-5-a15-profiling-video-release.md`
- **Updated docs:** `docs/plans/README.md`, `docs/README.md`
- **New progress log:** `docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md`
