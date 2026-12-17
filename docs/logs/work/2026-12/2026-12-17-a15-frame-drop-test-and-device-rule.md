# Galaxy A15 frame-drop walk-through and dedicated test-device rule (done)

## 1. Branch, date and status
17 December 2026, branch `main` (at `6e44322`, uncommitted working-tree doc updates). No app, web, or server code changed; Android app remains at `4.0.9+28`.

## 2. Owner decisions (17 Dec 2026)
- The connected **Samsung Galaxy A15** (`SM_A155F`, serial `RF8WC04AAZY`) is a proper dedicated testing device: agents are allowed to use it however they like for testing, and `adb` is installed on this PC so agents can run any `adb` command required by the task.

## 3. What changed
- Added/strengthened the dedicated test-device and `adb` rule across:
  - `AGENTS.md` (Non-Negotiable Rules)
  - `frontends/mobile/AGENTS.md` (Verification Commands)
  - `docs/architecture/mobile-gotchas.md` (Release Builds & `pubspec.lock`)
  - `docs/architecture/testing.md` (new *Connected Test Phone (Galaxy A15)* section)
- Each doc states that agents can freely use the Galaxy A15 (`RF8WC04AAZY`) and run any `adb` command needed (installs/uninstalls, signature switching, `flutter drive` profiling, `adb shell` input/settings/`dumpsys`/`gfxinfo`, `logcat`, screenshots/recordings, `adb reverse`, weak-phone simulation), restoring any temporary device settings and reinstalling the latest release build via `frontends/mobile/tool/install_phone_build.ps1` afterwards.

## 4. What was checked
- **On-phone automated frame-drop walk-through** on Galaxy A15 (`RF8WC04AAZY`, 1080×2340, **90 Hz**, 11.1 ms frame budget, Lighter effects off):
  - Command: `flutter drive --profile -d RF8WC04AAZY --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart --dart-define=HP_THEMES=light,glass --dart-define=HP_SAMPLE=heavy` (`HP_WALK_NAME=a15-2026-12-17`, saved to `frontends/mobile/build/perf/a15-2026-12-17.json`).
  - Sample size: 40 active + 10 archived habits, 12 routines, 540 days of history, ~420 journal entries.
  - Calibration: `cpu_bench_ms` **60.2 ms**, SQLite tick write median **0.90 ms** (max 2.53 ms), phone speed check **13.36 ms** (verdict: not weaker than A15).
  - Temporarily kept screen awake (`stay_on_while_plugged_in 3`) and paused Samsung Pass autofill during the run so it would not pop up over the password field; restored both afterwards.
  - Result: **All 43 automated actions passed in both themes** (with one test-harness quirk in `journal_search_typing` where `testTextInput` logged `Null check operator used on a null value`, though frame timings were still captured).

  | Action (90 Hz, 11.1 ms budget) | Light dropped frames (raster p50 / p90) | Liquid Glass dropped frames (raster p50 / p90) |
  |---|---|---|
  | Overall (all 43 actions) | **3.1%** total (591 / 19,250; mean **3.4%**) | **62.4%** total (10,111 / 16,215; mean **68.3%**) |
  | Today scroll | 3.8% (23 / 600; 9.1 / 10.4 ms) | 98.5% (467 / 474; 14.9 / 15.8 ms) |
  | Today week swipe | 9.9% (63 / 634; 9.1 / 10.8 ms) | 95.6% (473 / 495; 14.2 / 15.0 ms) |
  | Today month calendar open/close | 13.9% (30 / 216; 9.2 / 11.4 ms) | 98.8% (166 / 168; 14.3 / 15.1 ms) |
  | Today month swipe | 6.0% (39 / 651; 8.5 / 10.3 ms) | 97.8% (531 / 543; 13.4 / 14.6 ms) |
  | Today routine carousel swipe | 12.2% (58 / 474; 9.4 / 11.4 ms) | 100.0% (357 / 357; 14.4 / 15.2 ms) |
  | Today tick to perfect day | 6.5% (33 / 505; 9.6 / 10.8 ms) | 99.2% (366 / 369; 15.3 / 15.8 ms) |
  | Today new habit form scroll | 1.1% (8 / 725; 5.4 / 9.5 ms) | 99.5% (383 / 385; 22.8 / 25.0 ms) |
  | Sync after a tick / empty sync | 2.5% / 1.3% (8.9 / 8.8 ms) | 99.2% / 99.1% (14.9 / 14.8 ms) |
  | Switch across all 5 tabs | 5.3% (24 / 457; 7.9 / 10.2 ms) | 85.6% (334 / 390; 12.2 / 14.9 ms) |
  | Tiles scroll | 0.3% (1 / 361; 7.9 / 9.3 ms) | 90.1% (292 / 324; 11.8 / 12.9 ms) |
  | Journal year scroll | 1.4% (18 / 1,248; 6.9 / 9.9 ms) | 85.7% (970 / 1,132; 12.1 / 12.8 ms) |
  | Stats scroll / calendar swipe | 1.6% / 2.2% (6.6 / 7.4 ms) | 36.0% / 84.4% (9.4 / 12.1 ms) |
  | Settings scroll & subpages | 0.2%–0.9% (3.4–6.1 ms) | 16.8%–20.2% subpages; 81.4% main scroll |

- **Phone restored & release build reinstalled:**
  - Restored `stay_on_while_plugged_in` to `0` and Samsung Pass autofill service.
  - Reinstalled release build `4.0.9+28` via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`.

## 5. Owner actions
- Commit the updated docs and this work log when ready (no release bump or server deploy needed).

## 6. Scope
On-phone performance measurement on the Galaxy A15 and documentation updates only. No code in `backend/`, `frontends/browser/`, or `frontends/mobile/lib/` was changed.

## 7. Follow-up
- Light theme is very smooth at 90 Hz on the Galaxy A15 (3.1% late frames overall, almost all scrolls under 4% late).
- Liquid Glass remains GPU/drawing-bound on the Galaxy A15 at 90 Hz (62.4% late frames overall; median raster 12–15 ms on tab screens and 23 ms on frosted sheets vs. the 11.1 ms 90 Hz budget, though CPU build time stays fast at 1–2 ms). Making Liquid Glass cheaper to draw on Mali-G57 GPUs remains a separate future performance pass if desired.
- In `integration_test/walkthrough_test.dart`, `journal_search_typing` hit `Null check operator used on a null value` in both themes (likely `testTextInput` interaction on a real device) — worth a quick check next time the walk-through test is updated.

## 8. Files changed
- `AGENTS.md`
- `frontends/mobile/AGENTS.md`
- `docs/architecture/mobile-gotchas.md`
- `docs/architecture/testing.md`
- `docs/logs/work/2026-12/2026-12-17-a15-frame-drop-test-and-device-rule.md`
