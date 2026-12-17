# Android App Testing, UI Pitfalls & Release Gotchas

Verification rules, date-clock hygiene, Flutter/Dart UI traps, intentional accessibility exceptions, release build testing, and `pubspec.lock` maintenance.

For mobile UI and sync architecture, see [mobile-architecture.md](mobile-architecture.md).

---

## Testing & Clock Hygiene

- **Unit & widget suite (`flutter test`):** Runs **523 tests** and skips **15 live sync tests** (run via `backend/.venv/Scripts/python scripts/test_live_sync.py` from repo root).
  - Live sync tests that instantiate full `AppController` must **not** use `TestWidgetsFlutterBinding` (which returns `400` for real HTTP calls).
  - The >90-day offline live sync test must stay **last** in `sync_live_test.dart` because its simulated housekeeping run affects the whole throwaway server.
  - `scripts/test_live_sync.py` writes the server's emails to a temporary folder (`HABITS_MAIL_PROVIDER=folder`), so the guest sign-up test can confirm its address through the real link (`--simulate token EMAIL`).
  - `test/sync_test.dart` exercises the sync engine against a scripted HTTP server.
- **Pinning the clock in date-dependent tests (P36):**
  ```dart
  final realClock = clock;
  clock = () => DateTime(2026, 11, 18, 12);
  addTearDown(() => clock = realClock);
  ```
  Read `todayString()` *after* setting `clock`. Always restore `realClock` (never `DateTime.now`), otherwise date sweeps break downstream tests. Month starts, year-ends, and leap days have dedicated tests in `hp_screens_test.dart` (`"on 2027-01-01, ..."`).
- **Widget test mechanics:**
  - Widget tests render text with wide metrics — wrap long text inside `Row` in `Flexible` to avoid `RenderFlex` overflows.
  - Simulate app lifecycle transitions in proper order (`leaveAndReturn` in `test/app_test.dart`); mock biometrics via `FakeAuthenticator`.
  - Navigate to Settings groups via `openSettings(tester, 'Privacy & security')` (`test/app_test.dart`).
  - Pushed pages move tabs offstage: `find.byType(HpBottomBar)` requires `skipOffstage: false`, and tapping a tab requires `pageBack()` first.
  - Pumping a second `HabitsApp` in the same `WidgetTester` retains scroll positions unless you pump an empty widget in between or pass a fresh `UniqueKey()`.
  - Windows cannot delete open SQLite files — call `LocalDb.close()` during test teardown.
  - Signed-out tests start on the welcome screen: tap **Log in / Sign up** first (`_throughWelcome` in `hp_screens_test.dart`, `pumpApp(stayOnWelcome:)` in `app_test.dart`).
  - The root `AnimatedSwitcher` (`main.dart`) can keep an outgoing `HomeShell` alive through a single long pump; pump a short frame first (e.g. 400 ms) before asserting on the new screen.
  - Keys on full-width outline buttons sit on an `Align`, so `tester.tap(find.byKey(...))` can hit empty space; tap the `HpPress` inside (`tappable(key)` in `app_test.dart` and `tool/screenshots_test.dart`).
  - After `enterText`, `pumpAndSettle` before tapping a button whose enabled state depends on that text. Stop `controller.sync` (`addTearDown(app.sync.stop)`) in tests that log in, or the periodic timer outlives the test.
- **Screenshot & icon tools (not part of plain `flutter test`):**
  - `flutter test tool/screenshots_test.dart` renders every screen with sample data and real Outfit/Urbanist fonts into `build/screenshots/` (Today, grid, Edit layout, Update required, celebration mid-flight & rest, Habit page, Stats, Habits, Routines, Edit habit/routine sheets, Settings & all 6 sub-pages, Recent activity, Lock screen, auth & reset-code states, welcome screen `12a`, and guest mode `18`–`18m` + `17c`, and the 16 Dec editors, icon names and launch intro `40`–`45` at 360×640 with 2× text).
  - `flutter test tool/icons_test.dart` regenerates Android launcher & 512 px Play Store icons.

---

## Flutter / Dart UI & Tooling Pitfalls

- **`TextEditingController` in bottom sheets:** Always own and dispose `TextEditingController` inside a `StatefulWidget`'s `State.dispose()`, never right after `await showModalBottomSheet(...)`, or the sheet's closing animation rebuilds against a disposed controller.
- **`AnimatedContainer` inside `Wrap`:** Passing `alignment: Alignment.center` to `AnimatedContainer` inside a `Wrap` expands it horizontally to full width and stacks pills vertically — wrap child in `Center(widthFactor: 1, child: ...)` instead.
- **Custom back buttons & `tester.pageBack()`:** Give custom back buttons `Tooltip(message: 'Back', ...)` so both TalkBack and `tester.pageBack()` recognize them cleanly.
- **Swipe-down on guarded modal bottom sheets:** Flutter's default modal sheet swipe-down pops directly without consulting `PopScope`. Editors use `showHpBottomSheet(guardedDrag: true)`, which handles vertical drag manually and calls `maybePop()`.
- **Dart record equality with `List`:** `(a, list1) == (a, list2)` compares `List` by object identity, not element equality.
- **Bundled font glyph coverage:** Bundled `Outfit` and `Urbanist` lack `●` (`U+25CF`, rendering tofu boxes in golden tests). Use `Outfit` SemiBold `•` (`U+2022`) for password dots: `hpPasswordDotStyle` (`account_screens.dart`), 20 px with 3.2 letter spacing for both the typed dots and the `••••••••` placeholder, line height pinned to the 17 px text so Show/Hide never moves the field (15 Dec 2026: the dots were 30 px, much bigger than the letters; now about as tall as lowercase letters, like the web's 22 px system bullet).
- **`dart format` scope:** Format only the specific files you changed (`dart format lib/ui/foo.dart`), never `dart format lib` across the whole folder, to avoid unrelated diffs. `lib/data/api_client.dart` and `lib/ui/welcome_back_screen.dart` are committed in a style the formatter rewrites: edit them by hand and don't format them.
- **Today packed-grid reorder quirk (Bug-Fix Prompt 08):** Today's grid lays out by habit list order, so compact tiles next to wide tiles can visually pack out of reading order while `‹ ›` still move the habit by one position in the list.
- **Intentional accessibility exceptions (Bug-Fix Prompt 10):** The percentage slider stays 32 dp tall (drag control, permitted), and chart axis labels stay fixed size rather than scaling with `TextScaler`.

---

## Performance Rules (`3.1.1`)

- **Don't subscribe to the whole controller for stable objects:** in `build`, use `AppScope.stableOf(context).repository` (rebuilds only if the controller is replaced) and listen to the repository yourself; `AppScope.of` rebuilds on every controller change (sync, sign-in state). Event handlers use `AppScope.read`.
- **Motion and feedback settings come from `HpMotionScope`** (`hpNoMotion`, `hpFadeDuration`, `hpCelebrationsOn`, `hpHapticsOn`), not from `AppScope`.
- **Tab screens listen with `HpActiveListenableBuilder`**, so a hidden tab doesn't recompute on every change; `TickerMode` pauses its animations. It reuses its last build when a tab is shown or hidden without missed changes, so keep its `builder` free of clock reads that must refresh on their own (screens handle the day rollover in their own `setState`).
- **`HomeShell` makes its tab screens once** (`_habitsTab`, `_statsTab`, `_settingsTab`; Today again only when its day changes, on a re-tap of Today, or on resume). Never build them inline in `build`: a tab switch would then rebuild all five (a 40–60 ms frame on the Pixel 7).
- **Repository reads are in-memory:** never cache `repo.habits` results across frames yourself, and never write to `repo.db` expecting the repository to miss it (`LocalDb.writeCount` drops its copies). New derived figures belong in `Repository` with patching in `_entryChanged` or a full refresh.
- **Blur:** a `BackdropFilter` can't be faded by a `ShaderMask` (it blurs the mask's empty layer; checked in screenshots, again on the A15 on 15 Dec 2026). Share one page copy between non-overlapping blurs with `BackdropGroup` + `BackdropFilter.grouped`; don't group blurs that must see each other's output.
- **Zero live `BackdropFilter` blur & steady 60 fps (17 Dec 2026):** Every theme runs with `barBlurSigma = 0`, `surfaceBlurSigma = 0`, `sheetBlurSigma = 0`, and `liftedBlurSigma = 0`. `HpFrost`, `HpBottomBarBlurStrip`, `HpBottomBar`, `HpConfirmOverlay`, and `_CreateMenuOverlay` never run live `BackdropFilter` passes; Liquid Glass keeps its cached glow backdrop (`_HpGlassBackdropPainter`), translucent cards over glows, and specular top highlights, while floating sheets, the bottom bar, and FABs use solid `#14141A` (`tokens.sheetBg`). `AppController.start()` and `MainActivity.onResume()` request a steady 60 Hz (`setSteadyRefreshRate`: `preferredDisplayModeId` + `preferredRefreshRate = 60.0f`). `lighter_effects` and `high_refresh` settings were removed (`lighter_effects_test.dart` verifies zero live blur across all 4 themes).
- **Liquid Glass's glows are a picture (15 Dec 2026):** `_HpGlassBackdropPainter` (`hp_theme.dart`) draws the `#0B0B10` canvas and its three screen-sized radial glows once into an image at the screen's pixel size (`Picture.toImageSync`) and draws that image afterwards; Impeller otherwise works the gradients out on every frame (A15: Glass Today 19.8 → 15.5 ms a frame, tab switches 18.1 → 12.2 ms). Same pixels, checked on the phone. The picture is freed when the app leaves Glass.
- **Pages are pictures while they move (15 Dec 2026; updated 17 Dec 2026):** `HpPageTransitionsBuilder` (`hp_theme.dart`) wraps every page in `HpPageSnapshot`, a `SnapshotWidget` that draws the outgoing page once as a texture during push/pop (`260 ms` forward / `220 ms` reverse horizontal slide + fade, `-6%` parallax on outgoing, transparent fallback on Glass), keeping Android's native predictive back preview during a back-swipe. `smoothness_test.dart` › *page transitions* checks it.
- **Sync only drops copies when data changed (17 Dec 2026):** `SyncService` calls `repository.notifyRemoteChange()` only if the round changed a row (`LocalDb.writeCount`). Bookkeeping (`setMeta`, `markUploaded`, `startFresh`'s known flags, `BEGIN`/`COMMIT`) goes through `executeBookkeeping` and never counts; every `put*` is an upsert `WHERE` some column differs (`executeUpsert` counts only rows really changed), so the server echoing the phone's own upload back changes nothing. `test/quiet_sync_test.dart` checks it. Count with `db.allWrites` in tests that need every statement.
- **SQLite runs in WAL mode with `synchronous = NORMAL` (17 Dec 2026):** a saved tick no longer waits for the disk (A15 weak profile: 4.4 → 1.0 ms). A crash can't corrupt the file; a sudden power cut can lose the last second of ticks, which then sync again. File databases get `-wal`/`-shm` files next to them: delete all three when removing a database (the walk-through does).
- **Big server replies are decoded off the UI thread:** `decodeJsonBody` (`api_client.dart`) uses `Isolate.run` for bodies over 64 KB (`largeReplyBytes`).
- **Memory warnings drop derived copies:** `didHaveMemoryPressure` calls `Repository.trimMemory()` (scores, stats, day views, streak tables; the values stay). Test with `adb shell am send-trim-memory com.habitspen.app RUNNING_CRITICAL`.
- **Today keeps every tile that didn't change (17 Dec 2026):** `TodayHabitGrid.didUpdateWidget` drops a tile's cached card only if `TodayHabitTile.sameAs` says it changed, so a tick or a sync rebuilds one tile. Tiles more than a screen away from view are drawn as empty boxes of their last height (`_farTiles`, never in Edit layout), so a day change builds, lays out and paints only the tiles near the screen; they are filled in a screen before they scroll into view. `hp_screens_test.dart` › *tiles far below the screen* checks it.
- **No rounded clip per tile:** a tile's `ClipRRect` clips only for slip stripes or the welcome tap ripple (everything else sits inside its 12 dp padding). A/B on the weak profile: Today 84% → 61% late frames. Screenshots differ only in edge smoothing (under 8 of 255 levels). Avoid `Clip.antiAlias` on repeated list items.
- **The Edit layout wobble moves one transform per tile:** `_JiggleTurn` listens to the animation itself; the grid's `AnimatedBuilder` doesn't, so a wobble frame never rebuilds the grid (`debugGridBuilds`, checked in `hp_screens_test.dart`).
- **Steady 60 fps & 1.3 s celebration (17 Dec 2026):** The High refresh rate and Lighter effects toggles (and `phone_class.dart`) were removed; steady 60 Hz and zero live blur apply everywhere (`tool/screenshots_test.dart` › `50-lighter-*`). The perfect-day burst plays for `1.3 s` (`hpLighterBurst`) and the flame rests calmly lit with no continuous ambient loop (`smoothness_test.dart`).
- **Long lists build lazily:** the Journal tab is a `ListView.builder` over its days, and `repo.dayView(day)` runs only for days on screen (a year of entries once built every day on each search keystroke). Keep new lists of unbounded length lazy.
- **Animate a blur's strength, not its opacity:** an `Opacity` around a `BackdropFilter` puts the blur into one more full-screen layer on every frame. Better still, blur a picture once (next rule).
- **Freeze what's behind a menu or sheet (16 Dec 2026):** Today's + menu takes one picture of the screen (`HpScreenSnapshot.capture`, from the app's root `RepaintBoundary`) and blurs a half-size copy once (`HpScreenSnapshot.blurred`); the scrim then cross-fades the sharp and blurred pictures and hides the live page (`Visibility(maintainState: true)`), so no `BackdropFilter` runs while it's open (A15 Light: 37% late frames before). The habit and routine editors open with `showHpBottomSheet(freezeBackground: true)`: `_HpFrozenSheetRoute` draws the captured picture behind its barrier and is `opaque` once fully open, so Flutter stops painting the routes underneath while the sheet scrolls (A15: 211–448 of ~600 frames late before). Widget tests have no root boundary, so they keep the live fallback (`BackdropFilter`, non-opaque sheet).
- **Per-day work is memoized (16 Dec 2026):** `Repository.dayView(day)` is cached per day (64 days, patched on ticks in `_entryChanged`), and past-day streaks come from `streakStats(day)`, which reads per-habit prefix tables (`_StreakTable`, built lazily or warmed by Today's `_warmStreakTables`: a cancelable timer that builds a few tables at a time, about 4 ms a step, only while nothing animates) instead of replaying each habit's history (0.11 ms vs 5–10 ms a day on desktop). `test/streak_table_test.dart` checks it equals `scoring.dart` `streaks()` on every day of 18 mixed habits, before and after ticks. Histories over 10 years fall back to `streaks()`.
- **No `scheduleTask(Priority.idle)` (16 Dec 2026):** an idle task that waits out an animation re-queues itself with a zero-delay timer again and again. On the phone that spins the UI thread for as long as anything animates; in widget tests the fake clock can't move on inside that loop, so a test never ends and its memory climbs by about 90 MB a second (this is what took `app_test.dart` to ~7 GB and crashed the 16 GB PC). Spread background work with a cancelable `Timer` that checks `SchedulerBinding.instance.transientCallbackCount == 0`, and cancel it in `dispose`.
- **Fixed-height grids, not `IntrinsicHeight`:** the routine editor's habit grid uses `_HabitPickTile.height` rows; `IntrinsicHeight` laid out each row twice on every frame, which hurt with dozens of habits.
- **Ambient loops must end:** an endless `repeat()` redraws the whole screen 90 times a second while visible. The perfect-day flame flickers `hpFlameFlickerCycles` (6 × 1.6 s ≈ 10 s), then rests lit and still; it replays when Today is shown again, the app resumes, or the day newly reaches 100% (`smoothness_test.dart`).
- **Calendar tap gaps:** the Stats and habit-page calendars wrap each week row and day in `HpHitSlop` (in `hp_theme.dart`), which takes taps in half the 6 dp gap around a day and passes them to the nearer day without moving anything. A Stats day's slop is 12 dp tall because the picked/today ring makes its row 8 dp taller than plain days.
- **Sliding calendars (16 Dec 2026; optimized 17 Dec 2026):** Today's week strip and month calendar and the Stats and habit-page calendars use `HpSlidePager` (`lib/ui/hp_slide_pager.dart`), not `PageView` or `AnimatedSwitcher`. All month calendars render 6 rows so 5- and 6-row months share identical height (`RenderSlidePager` stays on its paint-only fast path with zero mid-swipe page re-layouts or per-frame semantics updates). `_MonthDayCell` avoids `HpPress` controller allocations, off-week sliding pages skip `_AnimatedWeekCrown` controllers, and `TodayScreen` pre-warms adjacent week scores when idle.
- **Tab switches & Measuring on the phone:** Tap tab switches slide adjacent `RepaintBoundary` tab layers side-by-side over `240 ms` (`Curves.easeOutCubic`) with zero blank cover flash (Reduce motion keeps a `120 ms` fade-only cover). `MainActivity.kt` requests steady 60 Hz on start and `onResume`. Profile builds log `HP_FRAMES` to logcat every 10 s.
- **Latest A15 runs (17 Dec 2026, heavy sample):** Normal A15: Light `today_month_swipe` 3.3% janky, `tab_switch_all` 2.6%, `stats_calendar_swipe` 1.5%, `journal_scroll_year` 0.08%, `settings_scroll` 0%. Weak profile (60 Hz, 4 busy loops, 1.33× pixels): Light/Glass `today_month_swipe` build p50 1.4–1.5 ms / p90 3.0–3.2 ms, `glass/tab_switch_all` 18.7% janky (down from 74%). Details in [2026-12-17-steady-60fps-smooth-motion-and-journal-jump.md](../logs/work/2026-12/2026-12-17-steady-60fps-smooth-motion-and-journal-jump.md).
- **Checking the splash:** `HpLaunchIntro` (`launch_intro.dart`) holds Android's splash picture for `hpLaunchIntroHold` (260 ms), caches `HpBrandMark` and wordmark in `RepaintBoundary`s (GPU-only `Transform.scale`/`translate`), and `main.dart` defers timezone/reminder init until `onDone`.
- Signed-in-only pages (account, devices, Recent activity, AI & MCP keys) need a server: check them by hand on a debug build against a throwaway local backend (`devdb.py temp`, `adb reverse`, `--dart-define=API_URL=...`). Their page animations are the same code as the guest pages measured here.

---

## Weak-Phone Simulation (17 Dec 2026)

An emulator can't show stutter (it runs on the PC's fast processor); use it only for old-Android bugs. To make the A15 behave like a bottom-1% phone, without root:

```powershell
cd frontends\mobile
powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode on -PixelScale 1.33   # -Load 4 -Hz 60 are the defaults
powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode status
# ... flutter drive walk-through runs ...
powershell -ExecutionPolicy Bypass -File tool\weak_phone.ps1 -Mode off                    # always: puts every setting back
```

- **What it does:** Samsung Power saving with *Limit CPU speed* (fast cores 2.2 → 1.4 GHz, applied after about 10 s; the battery is reported unplugged so it applies on USB), `-Load` busy loops pinned to the two fast cores, 60 Hz (`refresh_rate_mode 0`), and optionally more pixels with the same layout (`wm size` + `wm density`). It keeps the screen awake and saves the old values in `build\weak_phone_state.json` for `-Mode off`.
- **Calibration:** the walk-through's `cpu_bench_ms` is about 63 ms on the plain A15 and 180–255 ms on the weak profile (3–4×, like a Cortex-A53 phone). It varies between runs, so compare only runs with similar `cpu_bench_ms`, and A/B a change with two runs back to back.
- **Graphics:** `-PixelScale 1.33` (4.5 Mpx) is harsher than a real 720p budget phone; drawing (raster) costs 2–3× the plain A15 there. Treat it as a stress test.
- **OpenGL ES** (what Impeller uses on phones without good Vulkan): build the profile app with `$env:ORG_GRADLE_PROJECT_hpImpellerBackend = 'opengles'` before `flutter drive`; `android/app/src/profileGles/AndroidManifest.xml` replaces the profile manifest. Release builds never change.
- **What it found (fixed, see the rules above):** every sync round wiped the in-memory copies (a 320 ms frame after each tick and every minute), day changes built and painted every habit tile (150–210 ms frames), each tile's rounded clip cost about a third of Today's drawing, and the Edit layout wobble rebuilt the grid on every frame.

---

## Release Builds & `pubspec.lock`

- **Testing release builds without the owner's key:** Release builds (`flutter build appbundle --release` / `apk --release`) fail at `preReleaseBuild` if `android/key.properties` is missing (`android/app/build.gradle.kts`). To verify a release-build change, create a throwaway keystore in scratch using `keytool` ([../product/play-store-release.md](../product/play-store-release.md)) and a temporary `key.properties`, run the build, and delete both immediately. **Never ask for the owner's upload key or password.**
- **Dedicated test phone & `adb` (owner, 17 Dec 2026):** The connected **Samsung Galaxy A15** (`SM_A155F`, serial **`RF8WC04AAZY`**) is a proper dedicated testing device — agents are free to use it however they like, and **`adb` is installed** on this PC to run any command needed for the task (installing/uninstalling apps or switching signatures, `flutter drive` profiling, `adb shell` settings/input/`dumpsys`/`gfxinfo`, `logcat`, screenshots/recordings, `adb reverse`, `tool/weak_phone.ps1`, etc.). Restore any temporary phone settings afterwards. `frontends/mobile/tool/install_phone_build.ps1 [-Serial RF8WC04AAZY]` builds a release APK (same optimised code as the Play version) and installs it with `adb install -r`, so the phone keeps its data. It signs with Android Gradle's injected signing (`-P android.injected.signing.*`) using a throwaway key at `%USERPROFILE%\.android\habitspen-phone-test.jks` (password `phonetest`; made on first use), so `android/key.properties` and the upload key are never used. Android refuses to install the Play version over it, or this over the Play version: uninstall first, which deletes the app's data. Reinstall with `install_phone_build.ps1` after every app change or `flutter drive` walk-through.
- **HTTPS enforcement check:** Keep `usesCleartextTraffic` absent from `android/app/src/main/AndroidManifest.xml` (debug manifest only) and keep `ApiClient._send` rejecting plain `http://` when `!ApiClient.allowPlainHttp`.
- **Dependencies (`3.1.1`):** 8 direct packages (`sqlite3`, `http`, `flutter_secure_storage`, `flutter_local_notifications`, `timezone`, `local_auth`, `local_auth_android`, `in_app_purchase`). `path_provider` (and its `jni` native libraries) still arrive in the Android build through `flutter_secure_storage_windows`; the app itself no longer uses them.
- **`pubspec.lock` & Dependabot (tracker P22):** Dependabot resolves against a newer Flutter SDK, occasionally bumping Flutter-pinned packages like `test_api` beyond what Flutter `3.47.9` accepts; running `flutter pub get` reverts them cleanly. Expect only that reversion in `pubspec.lock` diffs.
