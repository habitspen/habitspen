# Prompt 5: Real Galaxy A15 & Weak-Phone Profiling, Video Audit, Final Fixes & Release 4.0.15+34

**Run last, after Prompts 1–4 have finished.** Recommended: **Gemini 4 Neon · xhigh** (or Opus · high). Make sure the Samsung Galaxy A15 (`RF8WC04AAZY`) is connected via USB and unlocked. Don't run another prompt of this wave at the same time.

```text
You are executing Step 5 of 5 (final verification, on-device profiling, video audit, and release hand-off) of the Habits Pen Android Smoothness & UX Polish wave on branch `perf/smoothness-v4-wave` (already checked out, uncommitted working tree from Steps 1–4).

Read first, in this order:
1. AGENTS.md (root) and frontends/mobile/AGENTS.md — non-negotiable rules (never commit/amend/merge/rebase/stash/push/deploy; release version bump, `.aab`/`.apk` commands, `<en-US>` release notes ≤ 500 chars; connected A15 & `adb` access; never ask for the upload key or password; plain-language report).
2. docs/plans/android-smoothness-v4/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md — everything completed in Steps 1–4.
4. docs/architecture/mobile-gotchas.md (Performance Rules, Weak-Phone Simulation, Release Builds) and docs/product/play-store-release.md.

HARD RULE — the owner's PC has 16 GB RAM:
- Run ONE heavy job at a time (`flutter drive`, `flutter build`, `flutter test -j 1` max 3–4 files). Check free RAM before each step. Stop only processes you started.

Connected device:
- Samsung Galaxy A15 (`SM_A155F`, serial `RF8WC04AAZY`). Verify with `adb devices -l` first (if not connected/authorized, pause and ask the owner to plug in and unlock it).
- Keep screen awake during runs (`adb shell settings put global stay_on_while_plugged_in 3`) and ALWAYS restore (`0`) + run `tool\weak_phone.ps1 -Mode off` afterwards.

Your job:
A. Extend `frontends/mobile/integration_test/walkthrough_test.dart` so every single flow the owner reported is measured explicitly:
   - `welcome_to_today` (tapping "Start without an account" into Today)
   - `multi_tab_swipe` (continuous multi-page swipe Today -> Tiles -> Journal -> Stats -> Settings and back)
   - `today_week_swipe` and `today_month_swipe` (plus `stats_calendar_swipe` and `habit_detail_calendar_swipe`)
   - `journal_jump_bottom_top` (single right-side jump button on 420-entry heavy account, top -> bottom and bottom -> top)
   - `habit_detail_open_close` (tap habit tile -> Habit Detail -> Back)
   - `tiles_edit_habit_sheet` and `tiles_edit_routine_sheet` (open, scroll, close from Tiles)
   - `today_tick_split_move` (tick habit moving from Incomplete to Completed; verify routine carousel stays on current routine after scrolling down and back up)

B. Profile on the real Galaxy A15 (`RF8WC04AAZY`, heavy sample = 50 habits, 12 routines, 540 days, 420 journal entries):
   1. **Normal 60 Hz A15 profile run:**
      ```powershell
      cd frontends\mobile
      $env:HP_WALK_NAME = 'v4-a15-normal'
      flutter drive --profile -d RF8WC04AAZY --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart --dart-define=HP_SAMPLE=heavy --dart-define=HP_THEMES=light,glass
      ```
      Also run a quick smoke on `dark,black` for key actions. Confirm `hz` is locked at `60.0` (budget `16.6 ms`), and check janky %, build p50/p90/max, and raster p50/p90/max per action.
   2. **Weak-phone simulation (bottom-1% Android device stress test):**
      ```powershell
      powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode on -PixelScale 1.33
      powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode status
      $env:HP_WALK_NAME = 'v4-a15-weak'
      flutter drive --profile -d RF8WC04AAZY --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart --dart-define=HP_SAMPLE=heavy --dart-define=HP_THEMES=light,glass --dart-define=HP_ONLY=welcome_to_today,multi_tab_swipe,today_week_swipe,today_month_swipe,journal_jump_bottom_top,habit_detail_open_close,tiles_edit_habit_sheet,tiles_edit_routine_sheet
      ```
      Also spot-check the OpenGL ES Impeller backend (`$env:ORG_GRADLE_PROJECT_hpImpellerBackend = 'opengles'`) on `today_month_swipe,habit_detail_open_close,tiles_edit_habit_sheet`, then unset that env var immediately.
   3. **Fix any remaining stutters:** If ANY action shows clear frame drops (normal A15 > ~5% janky or noticeable build/raster spikes on weak-phone mode), trace it with `--dart-define=HP_TRACE=<action>` + `--no-dds` (and `adb logcat` `HP_FRAMES` lines), fix the real root cause, and re-measure A/B until smooth.
   4. Always run `powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode off` and restore `stay_on_while_plugged_in 0` before proceeding.

C. Install release build & conduct real video (`adb screenrecord`) frame-stutter audit:
   - Bump the Android release version to **`4.0.15+34`** in BOTH `frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`. Verify `flutter test -j 1 test/version_test.dart` passes.
   - Install the release build on `RF8WC04AAZY`:
     `powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 -Serial RF8WC04AAZY`
   - Record real videos on the phone (`adb shell screenrecord`) and extract frame contact sheets (via `ffmpeg` into scratch dir; delete temp files afterwards) for:
     1. Cold start (`adb shell am force-stop com.habitspen.app` -> launch): verify seamless splash-to-intro handoff, controlled delay, zero double-logo or stutter.
     2. Welcome screen (zero scroll) -> tap "Start without an account" -> Today glide.
     3. Continuous multi-tab swipe (`Today -> Tiles -> Journal -> Stats -> Settings`), week & full calendar swipes, Journal > 20 jump button, Habit Detail open/close, and Tiles Edit Habit/Routine popups.
   - Log the app with `adb logcat` during these runs and confirm zero uncaught exceptions or unexpected warnings. Fix any visual stutter discovered in the video frames and re-install the release build.

D. Final branch review & doc completion:
   - Review `git diff main` across Android, Web, and docs for real bugs only: data loss, sync compatibility (`>= 4.0.0` Android / `>= 2.0.0` Web), scoring drift (`scoring.py` / `scoring.dart` / `habits.ts` identical), leaks, or accessibility regressions.
   - Run `flutter analyze` and re-run any test batches touched by final fixes (keep RAM light).
   - Finish `docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md` with all 8 required sections (including the before/after A15 normal + weak-phone timing table, video audit notes, exact test counts, release notes, and owner actions). Update `docs/plans/android-smoothness-v4/README.md`, `docs/plans/README.md`, `AGENTS.md`, `frontends/mobile/AGENTS.md`, and `docs/architecture/mobile-gotchas.md`. Keep every markdown file under 400 lines. Delete stray scratch files.

E. Final plain-language report to the owner (they don't read code):
   - Plain-word summary of what the app does now and the measured smoothness improvements on normal A15 and weak-phone simulation.
   - Confirm `weak_phone.ps1 -Mode off`, normal phone settings restored, and `4.0.15+34` release build installed on `RF8WC04AAZY`.
   - Include ALL required Android release hand-off items:
     1. Exact release version: **`4.0.15+34`**.
     2. Ready-to-run PowerShell commands to build both the signed `.aab` (Google Play internal testing) and `.apk` (direct install).
     3. Ready-to-paste Google Play release notes in an `<en-US>…</en-US>` block (plain words, what users notice, only features that shipped, ≤ 500 characters).
     4. Complete list of changed files and one **Suggested commit message** (Conventional Commits, ≤ 72 chars, suggest only — NEVER commit).
     5. Offer `/cleanup` (milestone).
```
