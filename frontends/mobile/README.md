# Habits Pen: Android App

The offline-first Flutter Android client (`2.0.0+`, Flutter 3.50.4). Full setup and product behaviour live in the [project README](../../README.md) and [docs/README.md](../../docs/README.md); Google Play signing and release steps live in [docs/product/play-store-release.md](../../docs/product/play-store-release.md).

## Commands

```powershell
flutter analyze
flutter test                                                 # 406 unit/widget tests (13 live sync tests skipped here)
flutter build apk --debug                                    # local testing: build\app\outputs\flutter-apk\app-debug.apk
flutter build apk --profile --target-platform android-arm64  # fast update over debug-signed PC install (keeps data)
flutter build appbundle --release                            # Google Play (needs android\key.properties)
```

Live sync tests against a real local server run from the repo root via `backend\.venv\Scripts\python scripts\test_live_sync.py`.

## Layout

- [lib/core/](lib/core/): Models, dates (`dates.dart`), app version (`version.dart`), and scoring rules (`scoring.dart`, validated against `shared/scoring-cases.json` in `test/scoring_cases_test.dart`).
- [lib/data/](lib/data/): Local SQLite database (`local_db.dart`), repository (`repository.dart`), API client (`api_client.dart`), sync engine (`sync_service.dart`), routine timeline (`routine.dart`), notification scheduler (`reminders.dart`), native audio/haptics bridge (`device_feedback.dart`), and the guest backup file (`backup.dart`, `backup_files.dart`).
- [lib/ui/](lib/ui/): White Habits Pen screens (incl. the welcome screen and guest Settings), tokens (`hp_theme.dart`), shared editor/Settings controls (`hp_controls.dart`), and SVG icon renderer (`hp_icons.dart`).
- [tool/](tool/): `screenshots_test.dart` (renders all screens to `build/screenshots/`), `icons_test.dart` (launcher & Play Store icons), and `generate_sounds.py` (synthesizes `res/raw/hp_*.wav`).

The server URL defaults to `https://web.habitspen.com` (there is no in-app server switcher; override debug builds at compile time via `--dart-define=API_URL=...`). Release builds enforce `https://` only and require `android/key.properties`.

**Agent notes & deep-dives:** [AGENTS.md](AGENTS.md), [docs/architecture/mobile-architecture.md](../../docs/architecture/mobile-architecture.md), and [docs/architecture/mobile-gotchas.md](../../docs/architecture/mobile-gotchas.md).
