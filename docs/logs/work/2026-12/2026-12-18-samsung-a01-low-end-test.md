# Samsung Galaxy A01 Low-End Device Test (`4.0.17+36`)

## 1. Branch, date and status
18 December 2026, on `main` (Android `4.0.17+36`). Status: **Complete** — full profile-mode walkthrough benchmark and release-build verification recorded on the connected **Samsung Galaxy A01** (`SM-A015F`, serial `R9PN108PDGJ`).

## 2. Owner request
Run and test Habits Pen on the connected **Samsung Galaxy A01** (lowest-performance Android test phone available) and record how the app responds.

## 3. Device profile & release-build check
- **Device:** Samsung Galaxy A01 (`SM-A015F`, serial `R9PN108PDGJ`)
- **OS & ABI:** Android 12 (API 31), **32-bit** (`armeabi-v7a`)
- **SoC / GPU:** Qualcomm Snapdragon 439 (`msm8937`, 4× Cortex-A53 @ 2.02 GHz + 4× Cortex-A53 @ 1.46 GHz), Adreno 505 (Impeller falls back from Vulkan to **OpenGL ES 3.2**)
- **Screen:** `720×1520` (`360×760 dp`, 320 dpi, steady `60.0 Hz` locked)
- **RAM:** `1.88 GB` total (`~602 MB` free before launch)
- **CPU / Storage calibration (vs. Galaxy A15):**
  - `cpu_bench_ms`: **`323.1–324.4 ms`** (~4.5–5× slower than plain Galaxy A15's `63–71 ms`, and slower than the A15 weak-phone simulation's `185–264 ms`)
  - SQLite WAL tick write (`write_ms`): **`1.08–1.18 ms`** median (`2.17–2.36 ms` max)
- **Release build (`4.0.17+36`, 32-bit `armeabi-v7a`, `21.3 MB` APK, phone-test key):**
  - First cold start after install: **`3,554 ms`** (`WaitTime: 3,585 ms`)
  - Normal cold start (subsequent launch): **`777 ms`** (`WaitTime: 784 ms`)
  - Memory usage (TOTAL PSS): **`82.6 MB`** on Welcome → **`91.0 MB`** after entering Today and swiping all 5 tabs (`Graphics: 27.6 MB`, `Native Heap: 15.6 MB`)
  - Visual & logcat check: Welcome and Today render cleanly on `720×1520` with zero crashes, zero Flutter exceptions, and zero layout overflows.
  - Extra finding in release logcat: `Reminders unavailable: PlatformException(invalid_icon, The resource ic_stat_habit could not be found...)` — worth checking if release resource shrinking strips `ic_stat_habit`.

## 4. Profile walkthrough results (Heavy dataset, steady `60.0 Hz`)
Heavy sample: **40 active + 10 archived habits, 12 routines, 540 days of history, 420 journal entries**, tested across **Light** and **Liquid Glass** (the lightest and heaviest themes). Saved locally in `frontends/mobile/build/perf/a01-heavy-rest.json` (plus console outputs from Light Today and Liquid Glass Today runs).

### Sync, Tabs, Tiles, Journal, Stats & Settings (`a01-heavy-rest.json`)
- **55 of 66** valid actions stayed **under 5% janky** (`64 of 66` under 10%).
- Selected key flows (Light / Liquid Glass):

| Flow (Heavy sample on A01) | Light (janky · build p50/max · raster p50/p90) | Liquid Glass (janky · build p50/max · raster p50/p90) |
|---|---|---|
| `login_typing` | **0.0%** (0/292) · b 0.9/10.6 · r 7.5/8.1 ms | **0.7%** (2/298) · b 1.1/16.4 · r 9.0/10.2 ms |
| `welcome_to_today` | **5.1%** (5/99) · b 0.9/93.1 · r 9.7/10.6 ms | **5.7%** (6/106) · b 0.9/56.0 · r 10.1/11.8 ms |
| `sync_empty_round` | **0.0%** (0/204) · b 1.2/2.3 · r 13.7/15.6 ms | **0.5%** (1/205) · b 1.3/2.3 · r 14.0/15.8 ms |
| `sync_tick_and_round` | **4.4%** (14/317) · b 1.2/121.7 · r 13.6/15.8 ms | **4.0%** (13/321) · b 1.1/133.2 · r 13.3/15.3 ms |
| `tab_switch_all` | **5.8%** (16/275) · b 2.4/137.1 · r 12.3/15.1 ms | **1.7%** (5/287) · b 2.5/79.2 · r 12.1/14.5 ms |
| `multi_tab_swipe` | **10.3%** (40/387) · b 2.6/28.9 · r 12.1/16.6 ms | **4.0%** (16/399) · b 2.7/11.0 · r 12.6/15.3 ms |
| `tiles_scroll` | **0.0%** (0/234) · b 1.1/6.8 · r 12.3/13.8 ms | **0.4%** (1/235) · b 1.2/4.5 · r 12.9/14.3 ms |
| `tiles_edit_habit_sheet` | **2.7%** (11/406) · b 1.1/27.7 · r 11.0/12.7 ms | **2.8%** (11/396) · b 1.1/67.7 · r 11.2/13.3 ms |
| `tiles_edit_routine_sheet` | **1.0%** (4/399) · b 1.3/38.7 · r 11.4/13.1 ms | **2.5%** (9/361) · b 1.3/35.6 · r 12.0/13.3 ms |
| `journal_scroll_year` (420 entries) | **1.1%** (9/810) · b 1.6/24.2 · r 10.7/11.9 ms | **1.5%** (12/811) · b 1.7/25.4 · r 11.0/12.0 ms |
| `journal_search_typing` | **1.5%** (4/268) · b 0.9/24.8 · r 10.7/11.1 ms | **0.4%** (1/272) · b 0.9/25.6 · r 11.2/11.8 ms |
| `journal_composer_open_close` | **1.1%** (2/187) · b 1.0/39.8 · r 11.3/13.1 ms | **0.5%** (1/184) · b 1.0/41.7 · r 11.2/13.4 ms |
| `stats_scroll` | **1.5%** (6/401) · b 1.3/111.5 · r 11.2/12.7 ms | **2.1%** (8/378) · b 1.2/117.6 · r 11.4/13.4 ms |
| `stats_calendar_swipe` | **3.0%** (9/296) · b 1.1/67.7 · r 11.7/12.3 ms | **3.2%** (9/285) · b 1.1/64.1 · r 12.1/12.6 ms |
| `settings_scroll` | **0.0%** (0/238) · b 1.0/2.8 · r 9.5/11.0 ms | **0.0%** (0/238) · b 1.0/3.0 · r 9.8/11.2 ms |
| `settings_*` (all 7 subpages) | **0.3%–1.4%** janky | **0.8%–1.4%** janky |
| `import_sheet_open_close` | **10.2%** (30/293) · r 13.0/16.6 ms | **3.3%** (10/299) · r 10.0/14.1 ms |

### Today tab (Light & Liquid Glass)

| Flow (Heavy sample on A01) | Light | Liquid Glass |
|---|---|---|
| `today_scroll` | **2.1%** (8/377) · r p50 12.4 / p90 13.9 ms | **11.3%** (42/373) · r p50 13.4 / p90 16.7 ms |
| `today_month_calendar` | **2.7%** (4/146) · r p50 12.2 / p90 13.8 ms | **3.5%** (5/144) · r p50 13.3 / p90 14.4 ms |
| `today_month_swipe` | **4.3%** (18/417) · b max 449 ms · r p50 10.9 ms | **5.1%** (21/415) · b max 59.8 ms · r p50 13.3 ms |
| `today_week_swipe` | **6.8%** (19/280) · b max 294 ms · r p50 11.9 ms | **11.2%** (30/269) · b max 359.5 ms · r p50 13.1 ms |
| `today_new_habit_form` | **4.7%** (22/467) · r p50 11.2 / p90 14.6 ms | **5.3%** (25/469) · r p50 10.8 / p90 14.4 ms |
| `today_new_routine_form` | **4.6%** (20/439) · r p50 12.3 / p90 14.9 ms | **4.7%** (20/430) · r p50 12.5 / p90 15.0 ms |
| `today_tick_split_move` | **8.3%** (33/400) · b max 99.7 · r p50 13.4 ms | **8.4%** (34/406) · b max 97.6 · r p50 13.5 ms |
| `today_tick_to_perfect_day` | **5.4%** (17/316) · b max 92.2 · r p50 13.6 ms | **6.4%** (20/314) · b max 92.8 · r p50 13.5 ms |
| `today_create_menu` | **9.0%** (12/134) · b max 185.1 · r p50 13.4 ms | **10.1%** (13/129) · b max 200.7 · r p50 13.4 ms |
| `today_carousel` | **17.3%** (54/312) · r p50 12.3 / p90 18.3 ms | **18.1%** (55/304) · r p50 13.8 / p90 18.4 ms |
| `today_edit_layout` | **37.8%** (95/251) · b p50 7.2 · r p50 16.2 / p90 21.8 ms | — (not re-run) |

### Test-script notes (not A01 app bugs)
- `journal_jump_*` in `walkthrough_test.dart` reported the jump button missing because `journal_screen.dart` now hides the jump button until scrolled past 10 entries, and the test jumps to top before tapping it.
- `habit_detail_open_close` in `walkthrough_test.dart` expected tapping a Today tile body to open `HabitDetailScreen`, which changed in the 18 Dec Today polish.

## 5. Owner actions
- None required unless you want to investigate the two areas where the A01 dropped noticeable frames (`today_edit_layout` wobble at 37.8% janky and `today_carousel` horizontal snapping at 17–18% janky) or the release-build `ic_stat_habit` reminder icon warning in logcat.

## 6. Scope
Testing and measurement only on `SM-A015F` (`R9PN108PDGJ`) + this work log. Zero application code changes. Temporary USB stay-on setting was restored (`svc power stayon false`), and the release build (`4.0.17+36`, `armeabi-v7a`) remains installed on the A01.

## 7. Follow-up
- Update `frontends/mobile/integration_test/walkthrough_test.dart` when next editing mobile tests so `journal_jump_*` scrolls past 10 entries first and `habit_detail_open_close` opens Habit Detail via the current UI trigger.
- Check why `ic_stat_habit` was reported missing in release logcat on Android 12 (`Reminders unavailable: PlatformException(invalid_icon, ...)`).

## 8. Files changed
- `docs/logs/work/2026-12/2026-12-18-samsung-a01-low-end-test.md` (new work log)
