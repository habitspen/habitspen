# Android App Testing, UI Pitfalls & Release Gotchas

Verification rules, date-clock hygiene, Flutter/Dart UI traps, intentional accessibility exceptions, release build testing, and `pubspec.lock` maintenance.

For mobile UI and sync architecture, see [mobile-architecture.md](mobile-architecture.md).

---

## Testing & Clock Hygiene

- **Unit & widget suite (`flutter test`):** Runs **458 tests** and skips **14 live sync tests** (run via `backend/.venv/Scripts/python scripts/test_live_sync.py` from repo root).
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
- **Bundled font glyph coverage:** Bundled `Outfit` and `Urbanist` lack `●` (`U+25CF`, rendering tofu boxes in golden tests). Use `Outfit` SemiBold `•` (`U+2022`) at 30 px / 24 px for password dots.
- **`dart format` scope:** Format only the specific files you changed (`dart format lib/ui/foo.dart`), never `dart format lib` across the whole folder, to avoid unrelated diffs. `lib/data/api_client.dart` and `lib/ui/welcome_back_screen.dart` are committed in a style the formatter rewrites: edit them by hand and don't format them.
- **Today packed-grid reorder quirk (Bug-Fix Prompt 08):** Today's grid lays out by habit list order, so compact tiles next to wide tiles can visually pack out of reading order while `‹ ›` still move the habit by one position in the list.
- **Intentional accessibility exceptions (Bug-Fix Prompt 10):** The percentage slider stays 32 dp tall (drag control, permitted), and chart axis labels stay fixed size rather than scaling with `TextScaler`.

---

## Performance Rules (`3.1.1`)

- **Don't subscribe to the whole controller for stable objects:** in `build`, use `AppScope.stableOf(context).repository` (rebuilds only if the controller is replaced) and listen to the repository yourself; `AppScope.of` rebuilds on every controller change (sync, plan, sign-in state). Event handlers use `AppScope.read`.
- **Motion and feedback settings come from `HpMotionScope`** (`hpNoMotion`, `hpFadeDuration`, `hpCelebrationsOn`, `hpHapticsOn`), not from `AppScope`.
- **Tab screens listen with `HpActiveListenableBuilder`**, so a hidden tab doesn't recompute on every change; `TickerMode` pauses its animations. It reuses its last build when a tab is shown or hidden without missed changes, so keep its `builder` free of clock reads that must refresh on their own (screens handle the day rollover in their own `setState`).
- **`HomeShell` makes its tab screens once** (`_habitsTab`, `_statsTab`, `_settingsTab`; Today again only when its day changes, on a re-tap of Today, or on resume). Never build them inline in `build`: a tab switch would then rebuild all five (a 40–60 ms frame on the Pixel 7).
- **Repository reads are in-memory:** never cache `repo.habits` results across frames yourself, and never write to `repo.db` expecting the repository to miss it (`LocalDb.writeCount` drops its copies). New derived figures belong in `Repository` with patching in `_entryChanged` or a full refresh.
- **Blur:** a `BackdropFilter` can't be faded by a `ShaderMask` (it blurs the mask's empty layer; checked in screenshots). Share one page copy between non-overlapping blurs with `BackdropGroup` + `BackdropFilter.grouped`; don't group blurs that must see each other's output.
- **Blur only what floats over moving content (15 Dec 2026):** each `BackdropFilter` copies and blurs the screen on every frame. Liquid Glass cards, tiles and pills sit on fixed soft glows, where a blur is invisible, so `surfaceBlurSigma` is `0` in every theme; the bottom bar blurs itself only in Glass (Light/Dark fills are 94% solid); the dragged tile and its resize badges use `liftedBlurSigma`; sheets, the Create / New entry buttons and the confirm overlay keep their blur. `hp_screens_test.dart` fails if a blur appears inside a Glass page.
- **At most 4 blurs in one `BackdropGroup`:** the strip above the tab bar has 4 bands. With a 5th, Impeller stopped sharing the page copy on a Pixel 7 (Today: 13 ms a frame instead of 7). Measure on the phone before adding one.
- **Ambient loops must end:** an endless `repeat()` redraws the whole screen 90 times a second while visible. The perfect-day flame flickers `hpFlameFlickerCycles` (6 × 1.6 s ≈ 10 s), then rests lit and still; it replays when Today is shown again, the app resumes, or the day newly reaches 100% (`smoothness_test.dart`).
- **Calendar tap gaps:** the Stats and habit-page calendars wrap each week row and day in `HpHitSlop` (in `hp_theme.dart`), which takes taps in half the 6 dp gap around a day and passes them to the nearer day without moving anything. A Stats day's slop is 12 dp tall because the picked/today ring makes its row 8 dp taller than plain days.
- **Fading a whole page:** draw the page canvas over it and fade that (`HpBackdropFill`, as the tab switch in `HomeShell` does), never an `Opacity`/`FadeTransition` around the page: that is a full-screen offscreen layer every frame, and it would hold every `BackdropFilter` on the page. Move pages with a translation over a `RepaintBoundary`, so a frame only shifts a layer.
- **Animations:** pass static subtrees through `AnimatedBuilder(child:)`; put a `RepaintBoundary` around looping or frequently moving parts (celebration art, tiles, carousel pages, chart); keep `Transform`s present at rest instead of inserting them only while moving (re-parenting rebuilds the child).
- **Measuring on the phone:** `flutter build apk --profile --target-platform android-arm64`, install per [frontends/mobile/AGENTS.md](../../frontends/mobile/AGENTS.md), then `adb logcat -s flutter` and read the `HP_FRAMES` lines (every 10 s: the screen's refresh rate, frames, janky frames over one frame at that rate (11.1 ms at 90 Hz, 8.3 ms at 120 Hz), build/raster p50/p90/p99). Settings › Appearance › **High refresh rate** (on by default, `meta['high_refresh']`) makes `AppController.start` / `setHighRefreshRate` ask `"habits/system"` › `setHighRefreshRate` for the display's fastest mode at its resolution (`preferredDisplayModeId`; off = `0`, Android's choice), because some phones hold Flutter apps at 60 Hz. Animations are time-based, so they use whatever rate the screen runs at. `test/perf_budget_test.dart` prints the tick cost on a 64-habit × 2-year account.

---

## Release Builds & `pubspec.lock`

- **Testing release builds without the owner's key:** Release builds (`flutter build appbundle --release` / `apk --release`) fail at `preReleaseBuild` if `android/key.properties` is missing (`android/app/build.gradle.kts`). To verify a release-build change, create a throwaway keystore in scratch using `keytool` ([../product/play-store-release.md](../product/play-store-release.md)) and a temporary `key.properties`, run the build, and delete both immediately. **Never ask for the owner's upload key or password.**
- **HTTPS enforcement check:** Keep `usesCleartextTraffic` absent from `android/app/src/main/AndroidManifest.xml` (debug manifest only) and keep `ApiClient._send` rejecting plain `http://` when `!ApiClient.allowPlainHttp`.
- **Dependencies (`3.1.1`):** 8 direct packages (`sqlite3`, `http`, `flutter_secure_storage`, `flutter_local_notifications`, `timezone`, `local_auth`, `local_auth_android`, `in_app_purchase`). `path_provider` (and its `jni` native libraries) still arrive in the Android build through `flutter_secure_storage_windows`; the app itself no longer uses them.
- **`pubspec.lock` & Dependabot (tracker P22):** Dependabot resolves against a newer Flutter SDK, occasionally bumping Flutter-pinned packages like `test_api` beyond what Flutter `3.47.9` accepts; running `flutter pub get` reverts them cleanly. Expect only that reversion in `pubspec.lock` diffs.
