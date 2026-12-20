# Kotlin Android Rebuild, Step 1: Charter, Parity Inventory & Cutover (docs only)

## 1. Branch, date and status

Branch `docs/kotlin-rebuild-plan` (same commit as `main`), 20 Dec 2026. Step 1 of 12 written; waiting for the owner's answers to Q1–Q4 before Step 2.

## 2. Owner decisions (20 Dec 2026)

Given with the plan and recorded as K1–K6 in [01-charter-and-parity.md](../../../plans/kotlin-android-rebuild/01-charter-and-parity.md#1-charter): native Kotlin is final; Android 8.0 minimum; same app ID with an in-place upgrade that loses nothing; phone + widgets as `5.0.0`, then Wear OS as `5.1.0`; Routines unchanged in `5.0.0`; with App Lock on, widgets and the watch hide details and can't tick unless an opt-in switch is on.

## 3. What the app does now

Nothing changed in the apps. The plan now has a charter, a parity inventory of every Flutter `4.1.0+42` feature with a target Kotlin module, device targets, the repo layout, and an ADR for the directory, version codes and the in-place upgrade.

## 4. What was checked

- Read the step's files plus the code the upgrade depends on: `local_db.dart` (one `habits.db` in the files folder, schema version 9, Appearance choices in `meta`), `app_controller.dart` (session token and device ID in `flutter_secure_storage` 11.2.0, file `FlutterSecureStorage`), `reminders.dart` (channel IDs, 450 cap), `AndroidManifest.xml`, `MainActivity.kt`, the settings, import and journal screens.
- Flutter's own Android defaults from the installed SDK: `minSdk 24`, `targetSdk 36`; the app compiles against 37.
- Every link in the two new files resolves; both are within their line limits (290 and 38 lines).

## 5. Owner actions

Answer Q1–Q4 in [§9 of the charter](../../../plans/kotlin-android-rebuild/01-charter-and-parity.md#9-questions-for-the-owner), and say if any choice C1–C5 in §8 should change.

## 6. Scope

Docs only. Two new files under `docs/plans/kotlin-android-rebuild/` and this log. No code, tracker or index changes.

## 7. Follow-up

- Once Q1–Q4 are answered, record K1–K6 and the answers in `docs/trackers/decisions-ui-and-product.md`, and list the plan in `docs/plans/README.md` and `docs/README.md`.
- Docs that disagree with the app, found while reading: `frontends/mobile/AGENTS.md` rule 5 says there is no server switcher, but the Log in screen has **Self-hosted server**; `AGENTS.md` says 105 scoring cases, `behaviour.md` says 122.

## 8. Files changed

- `docs/plans/kotlin-android-rebuild/01-charter-and-parity.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0001-directory-and-cutover.md` (new)
- `docs/logs/work/2026-12/2026-12-20-kotlin-rebuild-step-1-charter.md` (new, this log)
