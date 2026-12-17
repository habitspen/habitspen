# Smooth on the weakest phones: weak-phone simulation, quiet sync, lighter Today, Lighter effects (done)

## 1. Branch, date and status
17 December 2026, branch `perf/low-end-phones` (from `main` at `47875ea`). Not committed. Release version: **`4.0.9+28`** (`pubspec.yaml` and `lib/core/version.dart`). Android only; the server and the web app are unchanged.

## 2. Owner decisions (17 Dec 2026)
- Test and tune the Android app for the weakest ~1% of phones so it never looks laggy, using the connected Galaxy A15, made to behave like a weaker phone.
- **Lighter effects, automatic + switch:** the app turns Lighter effects on by itself when the phone can't keep up, and Settings › Appearance has a switch to undo it.
- **Later the same day (replaces the "can't keep up" trigger):** *"Keep lighter effects the default on the phones weaker than the A15."* On the A15 and faster phones the full effects stay, Liquid Glass's frost included. The frame-watching trigger was dropped, because it fired in Liquid Glass even on the A15.
- Lighter effects may: run at **60 Hz** on slow phones, give **Liquid Glass a plainer look**, drop the **blur in the strip** above the tab bar, and play **simpler celebrations**.
- Everything else must look the same as before.

## 3. What the app does now
- **Weak-phone simulation** (`frontends/mobile/tool/weak_phone.ps1 -Mode on|status|off`): Samsung Power saving with *Limit CPU speed*, busy loops on the two fast cores, 60 Hz and optionally more pixels. It saves and restores every setting. `cpu_bench_ms` in the walk-through measures it: about 63 ms on the plain A15, 180–255 ms throttled (3–4× slower, like a Cortex-A53 phone). An OpenGL ES profile build (`ORG_GRADLE_PROJECT_hpImpellerBackend=opengles`, `android/app/src/profileGles/`) is available too. Details: [mobile-gotchas.md](../../../architecture/mobile-gotchas.md#weak-phone-simulation-17-dec-2026).
- **Sync no longer stutters:**
  - Every sync round, even an empty one (0.8 s after each tick and every minute), used to drop all in-memory copies, so the app re-read the whole history and rebuilt Today: a 320 ms frame on the weak profile.
  - Now a round does that only if it changed data. Bookkeeping writes don't count, and the server's echo of the phone's own upload changes nothing, because an upsert skips identical rows.
- **Saving is quicker:** SQLite runs in WAL mode with `synchronous = NORMAL`. A saved tick took 4.4 ms on the weak profile and now takes 1.0 ms. A crash still can't corrupt anything; a sudden power cut can lose the last second of ticks, which then sync again.
- **Big sync replies** (over 64 KB) are decoded off the UI thread.
- **Memory warnings** from Android drop derived figures (scores, stats, day views, streak tables). They are rebuilt when needed.
- **Today:**
  - A tick or a sync rebuilds only the tiles that changed.
  - Tiles more than a screen away are empty boxes of their last height until they come near, so a day change builds and draws only what is near the screen. Edit layout always has every tile.
  - Tiles no longer clip their contents to the rounded corners (only slipped Avoid tiles, for their stripes). This was about a third of Today's drawing on the weak phone; screenshots differ only in edge smoothing, under 8 of 255 colour levels.
  - The Edit layout wobble turns each tile by itself, instead of rebuilding the whole grid on every frame.
- **Lighter effects** (Settings › Appearance, under High refresh rate):
  - Effects: no live blur on the tab bar, the strip above it, sheets or the confirm overlay. Liquid Glass sheets and the bar get a solid dark fill. The perfect-day burst is shorter (1.3 s) and the flame doesn't flicker. The screen runs at a steady 60 Hz.
  - Hints: *"Smoother on slower phones."*, or *"On by default on slower phones like this one."* when the app chose it. High refresh rate then reads *"60 Hz while Lighter effects is on"*.
  - **On by default on phones weaker than a Galaxy A15** (`lib/data/phone_class.dart`), checked once, 5 s after start, never in debug builds:
    - Android's low-RAM flag, or under 3.2 GB of memory (the A15 reports 3.75 GB), means weaker.
    - Otherwise a fixed speed test on a background isolate: the A15 takes 13.6–14.2 ms; slower than 19.6 ms (1.4×) means weaker. The weak profile takes 52–57 ms.
    - While Power saving is on, the check waits for a later start.
    - Stored as `auto` (on) or `normal` (off). The person's switch always wins.
  - It is kept across sign-out.
- **Walk-through additions:**
  - parts: `HP_PARTS=sync` (a tick and an empty round against a fake server), `calibrate` (speed tests, including the app's phone check);
  - switches: `HP_ONLY`, `HP_LIGHTER=on`, `HP_TRACE=<action>` (timeline, with `--no-dds`).

## 4. What was checked
- **Tests:** `flutter analyze` clean. `flutter test` in batches with one worker: **523 passed** (507 before + 16 new), 15 live sync skipped. `scripts/test_live_sync.py`: 15/15 against a real local server, no containers left.
- **New tests fail without their fix** (each checked by undoing the fix):
  - quiet sync (`quiet_sync_test.dart`);
  - tick rebuilds one tile (`app_test.dart`);
  - far tiles and the wobble not rebuilding the grid (`hp_screens_test.dart`);
  - no blur with Lighter effects (`lighter_effects_test.dart`).
- **Screenshots:**
  - Without the tile clip, Today differs from before only in edge smoothing: about 1,000–1,400 pixels per screen, each under 8 of 255 colour levels.
  - Lighter effects in all 4 themes (`50-lighter-*`) were checked by eye. Liquid Glass's sheet and bar fill was 95% solid at first, which let sharp text show through, so it is now fully solid.
- **Weak profile** (A15 at 60 Hz, fast cores 1.4 GHz plus 4 busy loops, 1.33× pixels; `cpu_bench_ms` 248 vs 254 in the baseline). Average late frames per action: **Light 48% → 9%**, Liquid Glass 76% → 74% (→ **40%** with Lighter effects).

  | Action (Light) | Late frames before → after | Worst build frame before → after |
  |---|---|---|
  | Sync after a tick | 99% → 1% | 328 → 16 ms |
  | Empty sync round | 73% → 0% | 322 → 1.3 ms |
  | Today scroll | 55% → 2% | 24 → 21 ms |
  | Week swipe (day changes) | 90% → 13% | 210 → 117 ms |
  | Month pick | 84% → 22% | 157 → 90 ms |
  | Tick to a perfect day | 99% → 7% | 62 → 64 ms |
  | Edit layout | 100% → 34% | 211 → 246 ms (the switch into it) |
  | Tiles scroll | 58% → 0% | 8 → 7 ms |
  | Tab switches | 64% → 6% | 110 → 116 ms |

  - A saved tick: 4.4 → 1.1 ms.
  - Liquid Glass with Lighter effects: Journal, Stats and Settings scrolling 9–11% late; Today still 54–96% late (drawing 17–25 ms a frame at 1.33× pixels).
  - An experiment drawing Glass's 1 px tile highlight without its rounded clip showed no gain (A/B 54% vs 66%, within noise), so it was put back.
- **Normal A15** (90 Hz, `cpu_bench_ms` 59) against the 17 Dec morning run:
  - Light 7% → **4%** late on average.
  - Day changes: worst build 53 → 39 ms (week swipe), 40 → 33 ms (month pick).
  - Untick 12% → 6%.
  - Sync rounds 3% late.
  - Liquid Glass 75% → 69% (unchanged in kind: it is drawing-bound).
- **Automatic default:**
  - The first version watched frame times. It stayed off in Light on both phones, but turned on in Liquid Glass after 8.1 s on the weak profile and **after 5.7 s on the normal A15**. The owner then chose the A15 as the line, so it was replaced by the phone check.
  - Phone check, measured with `HP_PARTS=calibrate` (profile builds): the A15 takes 13.6, 13.8 and 14.2 ms, verdict *not weaker* every time. The weak profile takes 52 and 57 ms (about 4×), verdict *unknown*, because its Power saving makes the check wait; without Power saving it would be *weaker*.
  - The first workload was 3× bigger (42–46 ms on the A15) and was cut to keep the check cheap.
- **Cold start** (release `4.0.9+28`, `am start -W` ×5): 904 ms right after install, then 440–465 ms. About 160 MB in use. A critical memory warning (`am send-trim-memory ... RUNNING_CRITICAL`) left the app running, with no crash.
- **Phone restored:** `weak_phone.ps1 -Mode off` put back Power saving 0, 2.2 GHz, 90 Hz (`refresh_rate_mode` 2), the screen size and density, the screen timeout and stay-awake, and the battery state. The release build `4.0.9+28` is installed with `install_phone_build.ps1`.
- **Interruption (corrected):** at 08:26 a weak-profile walk stopped halfway, and `com.habitspen.app` was uninstalled. The first report blamed another program; the phone's log shows otherwise:
  - The walk was typing into the login password field, and Samsung Pass autofill woke up (08:26:10).
  - The app lost its window (08:26:12), the next action recorded 0 frames, and the test failed.
  - `flutter drive` then did what it does at the end of every run: `am force-stop`, then uninstall.

  No other program or Claude session touched the phone (checked in the session transcripts). The walk was rerun in Light and Liquid Glass only. [mobile-gotchas.md](../../../architecture/mobile-gotchas.md#frame-times-on-a-real-phone) now warns about Samsung Pass.
- **Release notes** (402 characters):
  ```
  <en-US>
  Smoother on slower phones:
  • No more brief stutter after ticking a habit while signed in.
  • Changing days on a busy Today is quicker, and ticks save faster.
  • New: Settings › Appearance › Lighter effects. Plainer effects and a steady 60 Hz for slower phones. It's on by default on slower phones, and you can turn it off anytime.
  • Uses less memory when your phone runs low.
  </en-US>
  ```

## 5. Owner actions
- Commit and push `perf/low-end-phones` (nothing deploys on the server side: Android only).
- Build and upload `4.0.9+28` (commands in [play-store-release.md](../../../product/play-store-release.md)):
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
  Release notes: end of §4.

## 6. Scope
Android app, its tests and tools, and docs. Scoring, the sync protocol, the server and the web app are unchanged. Lighter effects is Android-only, like High refresh rate.

## 7. Follow-up
- **Trackers:** this repository (`habitspen/habitspen`, history from `b30ca54`, the open-source release) never contained `docs/trackers/` or `docs/logs/README.md`. They live in the private repository (`habit-tracker`), and `docs/README.md` and `AGENTS.md` here still link to them. Nothing was deleted. The decisions above are not yet in a tracker (owner decision where they go).
- **Liquid Glass stays drawing-bound** on Today (normal A15: about 70% late frames, as before this work). With the owner's rule the A15 keeps the full Glass; making Glass itself cheaper to draw is a separate job.
- **Edit layout's first frame** (switching into it) is still slow on the weak profile (about 250 ms once); the wobble itself no longer rebuilds the grid.
- The emulator check on Android 7 (API 24) was not run. The two new Android calls (`Display.supportedModes`, `ActivityManager.isLowRamDevice`/`getMemoryInfo`, `PowerManager.isPowerSaveMode`) exist since API 23 and earlier and follow the existing High refresh rate code.

## 8. Files changed
- **Android app:**
  - data: `lib/data/local_db.dart`, `sync_service.dart`, `api_client.dart` (by hand, not formatted), `repository.dart`, `system_channel.dart`
  - app and theme: `lib/app_controller.dart`, `lib/main.dart`, `lib/core/version.dart`, `pubspec.yaml`
  - UI: `lib/ui/hp_theme.dart`, `home_shell.dart`, `hp_controls.dart`, `settings_cards.dart`, `today_celebration.dart`, `today_habit_grid.dart`, `today_view.dart`; new `lib/data/phone_class.dart`
  - native: `android/app/src/main/kotlin/com/habitspen/app/MainActivity.kt`, `android/app/build.gradle.kts`, new `android/app/src/profileGles/AndroidManifest.xml`
- **Tests and tools:** new `test/quiet_sync_test.dart`, `test/lighter_effects_test.dart`; `test/app_test.dart`, `test/hp_screens_test.dart`, `test/welcome_screen_test.dart`; `integration_test/walkthrough_test.dart`, `test_driver/perf_driver.dart`, `tool/screenshots_test.dart` (*Lighter effects*, `50-lighter-*`); new `tool/weak_phone.ps1`.
- **Docs:** `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/architecture/mobile-gotchas.md`, `mobile-architecture.md`, `testing.md`, `docs/product/behaviour.md`, `app-overview-for-agents.md`, this log.
