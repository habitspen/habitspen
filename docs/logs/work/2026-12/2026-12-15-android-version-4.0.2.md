# Android version bump to 4.0.2+21

## 1. Branch, date and status
15 December 2026. Done on `chore/bump-android-4.0.2` from `main` at `f9dfc6c`. Not committed.

## 2. Owner decisions
The owner has already uploaded a bundle to Google Play, so the next upload needs a higher build number.

## 3. What the app does now
The Android app reports version `4.0.2` (build 21). Nothing else changed. This build includes the smoother Liquid Glass theme and bigger calendar tap areas from `f4ee06a`/`f9dfc6c`.

## 4. What was checked
`flutter analyze` found no issues. `flutter test` passed 458 tests with 14 live-sync tests skipped, including the check that `pubspec.yaml` and `version.dart` match.

## 5. Owner actions
Build the signed bundle in your own terminal (`cd frontends\mobile`, then `flutter build appbundle --release`) and upload `build\app\outputs\bundle\release\app-release.aab` to Play Console. The bundle from earlier today is out of date, so don't upload it.

## 6. Scope
Server, web app and `min_android_version` remain unchanged.

## 7. Follow-up
None.

## 8. Files changed
- `frontends/mobile/pubspec.yaml`
- `frontends/mobile/lib/core/version.dart`
- `AGENTS.md`
- `frontends/mobile/AGENTS.md`
- `docs/product/play-store-release.md`
- `docs/logs/work/2026-12/2026-12-15-android-version-4.0.2.md`
