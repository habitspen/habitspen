# Android App Testing, UI Pitfalls & Release Gotchas

Verification rules, date-clock hygiene, Flutter/Dart UI traps, intentional accessibility exceptions, release build testing, and `pubspec.lock` maintenance.

For mobile UI and sync architecture, see [mobile-architecture.md](mobile-architecture.md).

---

## Testing & Clock Hygiene

- **Unit & widget suite (`flutter test`):** Runs **487 tests** and skips **15 live sync tests** (run via `backend/.venv/Scripts/python scripts/test_live_sync.py` from repo root).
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
  - `flutter test tool/screenshots_test.dart` renders every screen with sample data and real Outfit/Urbanist fonts into `build/screenshots/` (Today, grid, Edit layout, Update required, celebration mid-flight & rest, Habit page, Stats, Habits, Routines, Edit habit/routine sheets, Settings & all 6 sub-pages, Recent activity, Lock screen, auth & reset-code states, welcome screen `12a`, and guest mode `18`–`18m` + `17c`).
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
- **Blur only what floats over moving content (15 Dec 2026):** each `BackdropFilter` copies and blurs the screen on every frame. Liquid Glass cards, tiles and pills sit on fixed soft glows, where a blur is invisible, so `surfaceBlurSigma` is `0` in every theme; the bottom bar blurs itself only in Glass (Light/Dark fills are 94% solid); the dragged tile and its resize badges use `liftedBlurSigma`; sheets, the Create / New entry buttons and the confirm overlay keep their blur. `hp_screens_test.dart` fails if a blur appears inside a Glass page.
- **One blur band in the strip above the tab bar (15 Dec 2026):** on a Galaxy A15 (Mali-G57, 90 Hz) every band after the first cost 8–16 ms a frame, shared `BackdropGroup` or not: Light Today took 42 ms with 4 bands, 26 with 2, 9.5 with 1 and 8.8 with none (a Pixel 7 paid the same ~7 ms for 1 or 4). The band (`hpStripBlurHeight` 54 dp above the inset, sigma 4.5) ends behind the bar, so its edge never shows; the colour wash alone fades the page out above it. `smoothness_test.dart` fails on a second band. Measure on a weak phone before adding any blur that stays on screen.
- **Liquid Glass's glows are a picture (15 Dec 2026):** `_HpGlassBackdropPainter` (`hp_theme.dart`) draws the `#0B0B10` canvas and its three screen-sized radial glows once into an image at the screen's pixel size (`Picture.toImageSync`) and draws that image afterwards; Impeller otherwise works the gradients out on every frame (A15: Glass Today 19.8 → 15.5 ms a frame, tab switches 18.1 → 12.2 ms). Same pixels, checked on the phone. The picture is freed when the app leaves Glass.
- **Pages are pictures while they move (15 Dec 2026; Liquid Glass fix 16 Dec 2026):** `HpPageTransitionsBuilder` (`hp_theme.dart`, set in `ThemeData.pageTransitionsTheme`) wraps every page in `HpPageSnapshot`, a `SnapshotWidget` that draws the page being covered or closed once as an image for Flutter's 450 ms fade-and-slide (not during a back-swipe), so a full page with the tab bar's blur isn't redrawn on each frame of the animation. The opening page stays live. In Liquid Glass, `HpPageTransitionsBuilder` passes `fallbackColor: Colors.transparent` so Flutter's `FadeForwardsPageTransitionsBuilder` does not paint an opaque `#0B0B10` box over the root `HpBackdrop` glows during push/pop. `smoothness_test.dart` › *page transitions* checks both.
- **Long lists build lazily:** the Journal tab is a `ListView.builder` over its days, and `repo.dayView(day)` runs only for days on screen (a year of entries once built every day on each search keystroke). Keep new lists of unbounded length lazy.
- **Animate a blur's strength, not its opacity:** an `Opacity` around a `BackdropFilter` puts the blur into one more full-screen layer on every frame. Better still, blur a picture once (next rule).
- **Freeze what's behind a menu or sheet (16 Dec 2026):** Today's + menu takes one picture of the screen (`HpScreenSnapshot.capture`, from the app's root `RepaintBoundary`) and blurs a half-size copy once (`HpScreenSnapshot.blurred`); the scrim then cross-fades the sharp and blurred pictures and hides the live page (`Visibility(maintainState: true)`), so no `BackdropFilter` runs while it's open (A15 Light: 37% late frames before). The habit and routine editors open with `showHpBottomSheet(freezeBackground: true)`: `_HpFrozenSheetRoute` draws the captured picture behind its barrier and is `opaque` once fully open, so Flutter stops painting the routes underneath while the sheet scrolls (A15: 211–448 of ~600 frames late before). Widget tests have no root boundary, so they keep the live fallback (`BackdropFilter`, non-opaque sheet).
- **Per-day work is memoized (16 Dec 2026):** `Repository.dayView(day)` is cached per day (64 days, patched on ticks in `_entryChanged`), and past-day streaks come from `streakStats(day)`, which reads per-habit prefix tables (`_StreakTable`, built lazily or on idle by Today's `_warmStreakTables` at `Priority.idle`) instead of replaying each habit's history (0.11 ms vs 5–10 ms a day on desktop). `test/streak_table_test.dart` checks it equals `scoring.dart` `streaks()` on every day of 18 mixed habits, before and after ticks. Histories over 10 years fall back to `streaks()`.
- **Fixed-height grids, not `IntrinsicHeight`:** the routine editor's habit grid uses `_HabitPickTile.height` rows; `IntrinsicHeight` laid out each row twice on every frame, which hurt with dozens of habits.
- **Ambient loops must end:** an endless `repeat()` redraws the whole screen 90 times a second while visible. The perfect-day flame flickers `hpFlameFlickerCycles` (6 × 1.6 s ≈ 10 s), then rests lit and still; it replays when Today is shown again, the app resumes, or the day newly reaches 100% (`smoothness_test.dart`).
- **Calendar tap gaps:** the Stats and habit-page calendars wrap each week row and day in `HpHitSlop` (in `hp_theme.dart`), which takes taps in half the 6 dp gap around a day and passes them to the nearer day without moving anything. A Stats day's slop is 12 dp tall because the picked/today ring makes its row 8 dp taller than plain days.
- **Sliding calendars (16 Dec 2026):** Today's week strip and month calendar and the Stats and habit-page calendars use `HpSlidePager` (`lib/ui/hp_slide_pager.dart`), not `PageView` or `AnimatedSwitcher`. The page follows the finger; a flick over 300 dp/s or a drag past 35% turns it, then a critically damped spring (`hpSlideSpring`) settles it. It builds at most the two pages in view, each once, inside a `RepaintBoundary`; its render box re-lays them out at their own heights and sizes itself between the two as the slide goes (5 ↔ 6 week rows), so a frame is a re-layout with no rebuild. It takes values (`current`, `prev`, `next`), not indexes, so moving bounds never shift pages, and it tells the parent (`onSettled`) only once the slide has stopped: Today's day rebuild runs after the motion, never during it. A change from outside (the Today pill, an arrow) glides the target in as the next page, one page-width even for far jumps (380 ms); `glideChanges: false`, Reduce motion and hidden tabs jump. Month pages slide `hpMonthPageGap` (24 dp) apart; the week strip has no gap, so it reads as one row of days. `HpSlideLabel` moves the month name with it (the old one is gone by halfway; the new one appears after 40%), and `HpHeightReveal` replaces `AnimatedSize` for the week ↔ month unfold, which would lag behind the live height. `test/slide_pager_test.dart` covers it. On the Galaxy A15 the sliding pages cost about what the old swap did (Light month swipes 9% → 8% late frames, raster p90 10.7 → 10.5 ms).
- **Fading a whole page:** draw the page canvas over it and fade that (`HpBackdropFill`, as the tab switch in `HomeShell` does), never an `Opacity`/`FadeTransition` around the page: that is a full-screen offscreen layer every frame, and it would hold every `BackdropFilter` on the page. Move pages with a translation over a `RepaintBoundary`, so a frame only shifts a layer.
- **Animations:** pass static subtrees through `AnimatedBuilder(child:)`; put a `RepaintBoundary` around looping or frequently moving parts (celebration art, tiles, carousel pages, chart); keep `Transform`s present at rest instead of inserting them only while moving (re-parenting rebuilds the child).
- **Measuring on the phone:** `flutter build apk --profile --target-platform android-arm64`, install per [frontends/mobile/AGENTS.md](../../frontends/mobile/AGENTS.md), then `adb logcat -s flutter` and read the `HP_FRAMES` lines (every 10 s: the screen's refresh rate, frames, janky frames over one frame at that rate (11.1 ms at 90 Hz, 8.3 ms at 120 Hz), build/raster p50/p90/p99). Settings › Appearance › **High refresh rate** (on by default, `meta['high_refresh']`) makes `AppController.start` / `setHighRefreshRate` ask `"habits/system"` › `setHighRefreshRate` for the display's fastest mode at its resolution (`preferredDisplayModeId`; off = `0`, Android's choice), because some phones hold Flutter apps at 60 Hz. Animations are time-based, so they use whatever rate the screen runs at. `test/perf_budget_test.dart` prints the tick cost on a 64-habit × 2-year account.

---

## Frame Times on a Real Phone

- **The walk-through** (`integration_test/walkthrough_test.dart`, driven by `test_driver/perf_driver.dart`) fills a guest with a year of sample data (`integration_test/sample_data.dart`) and walks the signed-out screens and every guest screen in each theme, timing each action's frames:

  ```powershell
  cd frontends\mobile
  $env:HP_WALK_NAME = 'after'
  flutter drive --profile -d <serial> --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart
  ```

  `--dart-define=HP_THEMES=light,glass` picks themes, `--dart-define=HP_PARTS=today,journal` picks tabs, `--dart-define=HP_SAMPLE=heavy` swaps the sample for one shaped like the `heavy` test account (40 active + 10 archived habits, 12 routines, 18 months). Today's actions include the + menu and both editors (`today_new_habit_form`, `today_new_routine_form`: open, fling the form twice each way, close). Results: `build\perf\<HP_WALK_NAME>.json` plus one `HP_WALK` line per action (frames, janky, build/raster p50/p90/max). `--use-application-binary=<apk>` reruns an APK it built before.
- **Keep the phone awake and free:** `adb shell settings put global stay_on_while_plugged_in 3` for the run (put back `0` afterwards). Close any system dialog first: an Android file picker left on top stops the app from starting. The walk-through answers the backup-file picker itself (`BackupFiles.testHandler`), uses its own `walkthrough.db` and fake reminders.
- **It installs a profile build as `com.habitspen.app`:** uninstall it before installing from Play (different signature).
- Signed-in-only pages (account, devices, Recent activity, AI & MCP keys) need a server: check them by hand on a debug build against a throwaway local backend (`devdb.py temp`, `adb reverse`, `--dart-define=API_URL=...`). Their page animations are the same code as the guest pages measured here.

---

## Release Builds & `pubspec.lock`

- **Testing release builds without the owner's key:** Release builds (`flutter build appbundle --release` / `apk --release`) fail at `preReleaseBuild` if `android/key.properties` is missing (`android/app/build.gradle.kts`). To verify a release-build change, create a throwaway keystore in scratch using `keytool` ([../product/play-store-release.md](../product/play-store-release.md)) and a temporary `key.properties`, run the build, and delete both immediately. **Never ask for the owner's upload key or password.**
- **The owner's test phone (16 Dec 2026):** The connected **Samsung Galaxy A15** (`SM_A155F`, serial **`RF8WC04AAZY`**) is a dedicated development device — agents are free to use it and install or uninstall any app as needed for testing. `frontends/mobile/tool/install_phone_build.ps1 [-Serial RF8WC04AAZY]` builds a release APK (same optimised code as the Play version) and installs it with `adb install -r`, so the phone keeps its data. It signs with Android Gradle's injected signing (`-P android.injected.signing.*`) using a throwaway key at `%USERPROFILE%\.android\habitspen-phone-test.jks` (password `phonetest`; made on first use), so `android/key.properties` and the upload key are never used. Android refuses to install the Play version over it, or this over the Play version: uninstall first, which deletes the app's data. Reinstall with `install_phone_build.ps1` after every app change or `flutter drive` walk-through.
- **HTTPS enforcement check:** Keep `usesCleartextTraffic` absent from `android/app/src/main/AndroidManifest.xml` (debug manifest only) and keep `ApiClient._send` rejecting plain `http://` when `!ApiClient.allowPlainHttp`.
- **Dependencies (`3.1.1`):** 8 direct packages (`sqlite3`, `http`, `flutter_secure_storage`, `flutter_local_notifications`, `timezone`, `local_auth`, `local_auth_android`, `in_app_purchase`). `path_provider` (and its `jni` native libraries) still arrive in the Android build through `flutter_secure_storage_windows`; the app itself no longer uses them.
- **`pubspec.lock` & Dependabot (tracker P22):** Dependabot resolves against a newer Flutter SDK, occasionally bumping Flutter-pinned packages like `test_api` beyond what Flutter `3.47.9` accepts; running `flutter pub get` reverts them cleanly. Expect only that reversion in `pubspec.lock` diffs.
