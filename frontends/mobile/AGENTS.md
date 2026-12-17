# Android App (Flutter): Notes for Agents

Flutter 3.47.9, offline-first Android client (`4.0.9+28`, app ID `com.habitspen.app`). Every change writes to local SQLite first (`lib/data/local_db.dart`, `repository.dart`) and syncs with the server (`sync_service.dart`). Reminders and fingerprint lock stay local to the phone. Since `3.0.0` the app can also run as a **guest** (no account, never calls the server, same limits as an account) and later move that data into a new account (`T6`–`T8`) or, by its choice, an existing one (15 Dec 2026). Project-wide rules are in [../../AGENTS.md](../../AGENTS.md).

**Every screen uses the 4-theme Habits Pen design (`HpTokens`: Light *Grey mist*, Dark *Graphite*, Black *OLED* and Liquid Glass, all open to everyone; `Outfit` + `Urbanist` bundled TTFs, 4 per-device accent colours: Orange default `#EA580C`/`#FB923C`, Blue, Green, Magenta, ≥14 px text) with the floating frosted 5-tab bar (`Today · Tiles · Journal · Stats · Settings`), matching the web app.** Signed-out/auth/lock screens follow the saved device theme and accent.

## Architecture Deep-Dives

- **Habits Pen UI, guest mode & backup file, reminders/channels/WAVs, auth, routine rules & SQLite/sync (`v1`–`v8`):** [../../docs/architecture/mobile-architecture.md](../../docs/architecture/mobile-architecture.md)
- **Testing, clock pinning, Flutter UI pitfalls, release builds & `pubspec.lock`:** [../../docs/architecture/mobile-gotchas.md](../../docs/architecture/mobile-gotchas.md)
- **Google Play upload key, releases & signature switching:** [../../docs/product/play-store-release.md](../../docs/product/play-store-release.md); store text, graphics and Data safety answers: [../../docs/product/play-store-listing.md](../../docs/product/play-store-listing.md)

---

## Codebase Map

- `lib/core/`: Models, `dates.dart` (injectable `clock`), `version.dart`, and `scoring.dart` (must stay identical to `backend/app/services/scoring.py` and pass `../../shared/scoring-cases.json` in `test/scoring_cases_test.dart`).
- `lib/app_controller.dart`: App state and modes (`AppMode.signedOut | guest | signedIn`; guest = `meta['mode']`), guest start/sign-up/delete/backup, the guest-to-account move in `login()`, biometric lock, local Appearance prefs (`theme`, `hp_accent`, `celebrations`, `reduce_motion`, `haptics`, `high_refresh`, `lighter_effects`: unset / `auto` / `on` / `off`), all kept across sign-out by `_wipePhone`, account actions, `movedServers` migration, and syncing `reminders.update(...)` on local data changes.
- `lib/data/`: `local_db.dart` (SQLite schema v8 in WAL mode, `writeCount` counting only real data changes), `repository.dart` (in-memory habits/routines/values patched per tick + memoized stats/scores/moodStats + local account limits matching `backend/app/config.py`: `512` active / `1,024` habits incl. archived, `128` routines, `32` journals, `128` journal entries/day, `50,000` journal entries, `100` prompts, `50,000`-char entry body, plus `groupDigits`), `api_client.dart`, `sync_service.dart` (chunked upload/paged download + `_generation` race guard), `routine.dart` (mirrors web `routine.ts` & `../../shared/routine-cases.json`), `reminders.dart` (mutex + `routine_v1_*` channels + 450-alarm cap), `device_feedback.dart` (MethodChannel `"habits/feedback"`), `backup.dart` (guest backup file: build, validate with the server's rules and account limits; files over 1 MB read in `Isolate.run`) + `backup_files.dart` (MethodChannel `"habits/backup"`, `testHandler`), `csv_export.dart`, `system_channel.dart` (MethodChannel `"habits/system"`: files folder, time zone, open URL, high refresh rate, `phoneFacts`; `testHandler`), `phone_class.dart` (`checkPhone`: weaker than a Galaxy A15? Lighter effects' default), `app_lock.dart`, `guest_merge.dart` (`GuestPhoneData`, `GuestLoginChoice`, and `guestDataDoesNotFit`: the read-only check that a guest's data fits an existing account before it moves in). The token store (encrypted storage + persistent `device_id`) lives inside `lib/app_controller.dart`; there is no `token_store.dart`.
- `lib/ui/`: `hp_theme.dart` (incl. the `HpSpace` spacing scale and `HpScreenSnapshot`, the frozen screen picture behind editor sheets and the + menu), `hp_controls.dart` (incl. the 81 grouped habit icons `hpHabitIconGroups` and 20 routine icons from `../../shared/habit-icons.json`), `hp_form_parts.dart` (editor sections, grouped icon picker with names on long-press, *More options* fold), `hp_icons.dart`, `launch_intro.dart` (logo animation after Android's splash, cold start only), `home_shell.dart` (5 tabs), `hp_slide_pager.dart` (`HpSlidePager` finger-following pager for the week strip and every month calendar, `HpSlideLabel`, `HpHeightReveal`), `today_*.dart` (incl. shared `TodayWeekStripRow` and `TodayHabitTileCard`), `habits_screen.dart`, `habit_form_screen.dart`, `collection_sheet.dart`, `journal_*.dart`, `stats_*.dart`, `habit_detail_screen.dart`, `settings_*.dart` (incl. `settings_ai.dart`), `activity.dart`, `lock_screen.dart`, `welcome_screen.dart` + `welcome_preview.dart` ("Try it first" live in-memory Today preview, Start without an account / Log in or sign up), `login_screen.dart` (`openGuestAccount(context, signUp:)` for guests), `guest_login_sheet.dart` (*"Bring this phone's data?"* card), `settings_guest.dart` (guest Settings pages, part of `settings_screen.dart`), `account_screens.dart`, `reset_code_screen.dart`, `welcome_back_screen.dart` (also *"Moving your phone's data…"*), `links.dart`, `frame_stats.dart` (profile builds only: `HP_FRAMES` frame timings in logcat),
- `android/.../MainActivity.kt`: `"habits/system"` MethodChannel (files folder, time zone, browser, `preferredDisplayModeId` for High refresh rate and Lighter effects' steady 60 Hz, `phoneFacts`), `"habits/feedback"` MethodChannel (WAV sound preview via `MediaPlayer` + `VibrationEffect` waveforms + haptics) and `"habits/backup"` MethodChannel (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`, no storage permission).
- `test/support/guest_server.dart`: in-memory sync server (sign-up, confirm, login, logout, `/api/sync` with the server's refusals, the account's lists for the fit check, `addRow` for an account that already has data) for `guest_sync_test.dart`.
- `integration_test/` + `test_driver/perf_driver.dart`: the on-phone walk-through (`walkthrough_test.dart`, sample guest data in `sample_data.dart`; `--dart-define=HP_SAMPLE=heavy` matches the heavy test account): every screen in all 4 themes on a real phone in profile mode, frame times per action written to `build/perf/<HP_WALK_NAME>.json`; `HP_PARTS=sync`/`calibrate` (also the phone check), `HP_ONLY`, `HP_LIGHTER=on`, `HP_TRACE=<action>` with `--no-dds` (command in [mobile-gotchas.md](../../docs/architecture/mobile-gotchas.md#frame-times-on-a-real-phone)).
- `tool/`: `screenshots_test.dart`, `persona_screenshots_test.dart` (fresh install / two weeks / one year, for redesign work; see `docs/product/app-overview-for-agents.md`), `icons_test.dart`, `icon_sheet_test.dart` (every habit and routine icon, at rest and done, in `build/screenshots/icon-sheet.png`), `weak_phone.ps1` (`-Mode on|status|off`: makes the A15 behave like a bottom-1% phone, see [mobile-gotchas.md](../../docs/architecture/mobile-gotchas.md#weak-phone-simulation-17-dec-2026)), `install_phone_build.ps1` (release build signed with a throwaway phone-test key, installed over the phone's copy, keeping its data), `generate_sounds.py`, `make_upload_key.ps1` (owner runs it once to create the upload key and `key.properties`; agents never run it with the real password).

---

## Non-Negotiable Mobile Invariants

1. **Web & scoring parity:** Keep screens, behaviour, colours, icons, and date-with-month rules aligned with [../browser/AGENTS.md](../browser/AGENTS.md). Never alter `scoring.dart` behaviour.
2. **Sync protocol compatibility:** Only add fields; default missing fields cleanly in `fromJson()`. Never break versions `>= min_android_version` (`4.0.0`). Raise `version:` in `pubspec.yaml` and `appVersion` in `lib/core/version.dart` together (`test/version_test.dart` enforces parity). Every request sends `X-Habits-Client: android/<version>`.
3. **Auth `401` routing:** Route any new authenticated network call's `401` errors through `AppController.handleUnauthorized` so remote sign-outs and `account_deleted` clean up reminders, privacy screen, and local data consistently.
4. **Local quotas stay in step:** `Repository`, `backup.dart`, and `guest_merge.dart` enforce the single set of account limits (`512` active / `1,024` habits incl. archived, `128` routines, `32` journals, `128` journal entries/day, `50,000` journal entries, `365,000` logged habit-days, `100` prompts, `50,000`-char entry body) matching `backend/app/config.py`.
5. **HTTPS-only release builds:** Main `AndroidManifest.xml` has no `usesCleartextTraffic` (only `src/debug/AndroidManifest.xml` permits `http://`), and `ApiClient._send` refuses `http://` unless `kDebugMode` / test flag. Never add an in-app server switcher (server URL is fixed to `https://web.habitspen.com`, build-time `--dart-define=API_URL=...` only).
6. **Date-safe tests:** Any date-dependent test must pin `clock` in `lib/core/dates.dart` and restore the *previous* clock in `addTearDown` (never `DateTime.now`).
7. **Guests stay local and are never wiped without asking:** A guest makes no `/api/*` call until it taps **Log in** or **Create account** (`app_test.dart` asserts zero requests from guest Settings). `login()` to the pending sign-up address moves the data (`prepareGuestMove` + `SyncService.guestMoveKey`). Any other account returns a `GuestLoginChoice` and changes nothing until the guest chooses (`finishGuestLogin` add, after the read-only `guestDataDoesNotFit` check, or replace; `cancelGuestLogin`); only an empty guest phone is wiped without asking. Data from a *different* account or server is wiped at log-in as before. Guests share the same limits as accounts, backup restores included.

---

## Verification Commands

**Connected test phone (owner, 16 Dec 2026):** The connected **Samsung Galaxy A15** (`SM_A155F`, serial **`RF8WC04AAZY`**) is a dedicated development device — agents are free to use it and install or uninstall any app (or switch build signatures) as needed for testing. After every app change, once tests pass (and after any `flutter drive` walk-through), reinstall the latest release build on `RF8WC04AAZY` with `tool/install_phone_build.ps1`.

**Test accounts & release hand-off:** Five manual test accounts (`fresh`, `starter`, `year`, `heavy`, `sync`) are documented in [../../docs/architecture/testing.md](../../docs/architecture/testing.md#manual-test-accounts); real credentials live only in git-ignored `test-accounts.local.md` at the repo root (never commit them). Whenever suggesting a commit message after a mobile change, also give the bumped release version, signed `.aab` (Google Play internal testing) and `.apk` build commands, and ready-to-paste `<en-US>` release notes (≤ 500 chars).

```powershell
cd frontends\mobile
flutter analyze
flutter test
flutter test tool/screenshots_test.dart         # visual inspection in build/screenshots/
powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 -Serial <serial>   # latest app on the owner's phone
```

From the repo root (Docker Desktop running):

```powershell
backend\.venv\Scripts\python scripts\test_live_sync.py   # runs the 15 live sync tests
```
