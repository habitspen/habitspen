# Android App (Flutter): Notes for Agents

Flutter 3.47.9, offline-first Android client (`4.0.1+20`, app ID `com.habitspen.app`). Every change writes to local SQLite first (`lib/data/local_db.dart`, `repository.dart`) and syncs with the server (`sync_service.dart`). Reminders and fingerprint lock stay local to the phone. Since `3.0.0` the app can also run as a **guest** (no account, never calls the server, free limits) and later move that data into a brand-new account (`T6`–`T8`). Project-wide rules are in [../../AGENTS.md](../../AGENTS.md).

**Every screen uses the 4-theme Habits Pen design (`HpTokens`: Light *Grey mist* & Dark *Graphite* free; Black *OLED* & Liquid Glass Pro; `Outfit` + `Urbanist` bundled TTFs, `#EA580C`/`#FB923C` accent, ≥14 px text) with the floating frosted 5-tab bar (`Today · Tiles · Journal · Stats · Settings`), matching the web app.** Free & Guest accounts can preview Pro themes inside Settings › Appearance (auto-reverting on leave). Signed-out/auth/lock screens follow the saved device theme.

## Architecture Deep-Dives

- **Habits Pen UI, guest mode & backup file, reminders/channels/WAVs, auth, routine rules & SQLite/sync (`v1`–`v8`):** [../../docs/architecture/mobile-architecture.md](../../docs/architecture/mobile-architecture.md)
- **Testing, clock pinning, Flutter UI pitfalls, release builds & `pubspec.lock`:** [../../docs/architecture/mobile-gotchas.md](../../docs/architecture/mobile-gotchas.md)
- **Google Play upload key, releases & signature switching:** [../../docs/product/play-store-release.md](../../docs/product/play-store-release.md); store text, graphics and Data safety answers: [../../docs/product/play-store-listing.md](../../docs/product/play-store-listing.md)

---

## Codebase Map

- `lib/core/`: Models, `dates.dart` (injectable `clock`), `version.dart`, and `scoring.dart` (must stay identical to `backend/app/services/scoring.py` and pass `../../shared/scoring-cases.json` in `test/scoring_cases_test.dart`).
- `lib/app_controller.dart`: App state and modes (`AppMode.signedOut | guest | signedIn`; guest = `meta['mode']`), guest start/sign-up/delete/backup, the guest-to-account move in `login()`, biometric lock, local Appearance prefs (`theme`, `last_free_theme`, `celebrations`, `reduce_motion`, `haptics`, `high_refresh`, plus in-memory Pro-theme preview) and unconfirmed Play purchases, all kept across sign-out by `_wipePhone`, account actions, `movedServers` migration, and syncing `reminders.update(...)` on local data changes.
- `lib/data/`: `local_db.dart` (SQLite schema v8, `writeCount`), `repository.dart` (in-memory habits/routines/values patched per tick + memoized stats/scores/moodStats + local plan limits from `assets/plan-limits.json` + hard ceilings `300`/`100`/`50,000`/`100`), `api_client.dart`, `billing.dart` (`BillingService` + `PlayBillingGateway` wrapping `in_app_purchase` / Play Billing Library `9.1.0`, offline retry queue in `meta['pending_play_purchases']`, tagged per account and kept across sign-out, plus a quiet Play check for unacknowledged purchases at log-in/start), `sync_service.dart` (chunked upload/paged download + `_generation` race guard + `onSynced` billing retry hook, not awaited), `routine.dart` (mirrors web `routine.ts` & `../../shared/routine-cases.json`), `reminders.dart` (mutex + `routine_v1_*` channels + 450-alarm cap), `device_feedback.dart` (MethodChannel `"habits/feedback"`), `backup.dart` (guest backup file: build, validate with the server's rules, free-limit check; files over 1 MB read in `Isolate.run`) + `backup_files.dart` (MethodChannel `"habits/backup"`, `testHandler`), `system_channel.dart` (MethodChannel `"habits/system"`: files folder, time zone, open URL, high refresh rate; `testHandler`), `app_lock.dart`. The token store (encrypted storage + persistent `device_id`) lives inside `lib/app_controller.dart`; there is no `token_store.dart`.
- `lib/ui/`: `hp_theme.dart`, `hp_controls.dart`, `hp_icons.dart`, `home_shell.dart` (5 tabs), `today_*.dart`, `habits_screen.dart`, `habit_form_screen.dart`, `collection_sheet.dart`, `journal_*.dart`, `stats_*.dart`, `habit_detail_screen.dart`, `settings_*.dart` (incl. `settings_ai.dart`), `activity.dart`, `lock_screen.dart`, `welcome_screen.dart` (Start without an account / Log in / Sign up), `login_screen.dart` (`openCloudSync`, guest Sign-up-only mode), `settings_guest.dart` (guest Settings pages, part of `settings_screen.dart`), `account_screens.dart`, `reset_code_screen.dart`, `welcome_back_screen.dart` (also *"Moving your phone's data…"*), `links.dart`, `frame_stats.dart` (profile builds only: `HP_FRAMES` frame timings in logcat).
- `android/.../MainActivity.kt`: `"habits/system"` MethodChannel (files folder, time zone, browser, `preferredDisplayModeId` for High refresh rate), `"habits/feedback"` MethodChannel (WAV sound preview via `MediaPlayer` + `VibrationEffect` waveforms + haptics) and `"habits/backup"` MethodChannel (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`, no storage permission).
- `test/support/guest_server.dart`: in-memory sync server (sign-up, confirm, login, `/api/sync` with the server's refusals) for `guest_sync_test.dart`.
- `tool/`: `screenshots_test.dart`, `icons_test.dart`, `generate_sounds.py`, `make_upload_key.ps1` (owner runs it once to create the upload key and `key.properties`; agents never run it with the real password).

---

## Non-Negotiable Mobile Invariants

1. **Web & scoring parity:** Keep screens, behaviour, colours, icons, and date-with-month rules aligned with [../browser/AGENTS.md](../browser/AGENTS.md). Never alter `scoring.dart` behaviour.
2. **Sync protocol compatibility:** Only add fields; default missing fields cleanly in `fromJson()`. Never break versions `>= min_android_version` (`3.0.0`). Raise `version:` in `pubspec.yaml` and `appVersion` in `lib/core/version.dart` together (`test/version_test.dart` enforces parity). Every request sends `X-Habits-Client: android/<version>`.
3. **Auth `401` routing:** Route any new authenticated network call's `401` errors through `AppController.handleUnauthorized` so remote sign-outs and `account_deleted` clean up reminders, privacy screen, and local data consistently.
4. **Local quotas stay in step:** `Repository` enforces Free/Pro plan limits from `assets/plan-limits.json` (mirrored from `shared/plan-limits.json`) before saving, and keeps the hard ceilings (`300` habits incl. archived, `100` routines, `50,000` logs, `100` prompts) matching `backend/app/config.py`.
5. **HTTPS-only release builds:** Main `AndroidManifest.xml` has no `usesCleartextTraffic` (only `src/debug/AndroidManifest.xml` permits `http://`), and `ApiClient._send` refuses `http://` unless `kDebugMode` / test flag. Never add an in-app server switcher (server URL is fixed to `https://web.habitspen.com`, build-time `--dart-define=API_URL=...` only).
6. **Date-safe tests:** Any date-dependent test must pin `clock` in `lib/core/dates.dart` and restore the *previous* clock in `addTearDown` (never `DateTime.now`).
7. **Guests stay local and are never wiped by a login:** A guest makes no `/api/*` call until **Turn on cloud sync** (sign-up only; `app_test.dart` asserts zero requests). `login()` from guest mode accepts only the pending sign-up address and moves the data (`prepareGuestMove` + `SyncService.guestMoveKey`); only data from a *different* account or server is wiped. Guests always get the free limits, backup restores included.

---

## Verification Commands

```powershell
cd frontends\mobile
flutter analyze
flutter test
flutter test tool/screenshots_test.dart         # visual inspection in build/screenshots/
```

From the repo root (Docker Desktop running):

```powershell
backend\.venv\Scripts\python scripts\test_live_sync.py   # runs the 14 live sync tests
```
