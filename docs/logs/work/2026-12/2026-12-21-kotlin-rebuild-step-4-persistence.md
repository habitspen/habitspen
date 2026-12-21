# Kotlin Android Rebuild, Step 4: Local Database, Flutter Upgrade, Backups & ADR 0007 (docs only)

## 1. Branch, date and status

Branch `docs/kotlin-persistence-upgrade`, made from `main` at `07b1dfb` (steps 1–3 merged), 21 Dec 2026. Step 4 of 12 written. The owner's questions Q1–Q4 from step 1 are still open; none of them blocks this step.

## 2. Owner decisions

None new. Four agent choices are told for the owner to object to:

- **C9** ([04 §11](../../../plans/kotlin-android-rebuild/04-persistence-and-upgrade.md#11-choices-told--questions)): if the saved data can't be opened, the app says so, says nothing was deleted, and offers **Try again** and **Save a copy** (behind the phone's screen lock), with a short problem code. It never offers to start over.
- **C10** (same place): if the sign-in can't be carried over from 4.1.0, the app opens on the log-in screen with all data kept and says "You were signed out. Log in again to keep syncing."
- **C11** ([04b §8](../../../plans/kotlin-android-rebuild/04b-backup-export-import.md#8-differences-from-flutter)): **Merge** from a file on a guest phone obeys the same limits as everything else; a CSV or Loop file with more than 365,000 check-ins is refused.
- **C12** (same place): an import that fails while saving says "Couldn't import the file. Nothing on this phone changed." instead of the program's error text.

One technical decision changed: **ADR 0007** replaces the Room parts of ADR 0002 (see §3). ADR 0002 itself was not edited, because existing ADRs aren't changed without the owner's say.

## 3. What the app does now

Nothing changed in the apps. The plan now says exactly how the Kotlin app will keep data on the phone:

- **The Flutter database is opened where it is**, with the same SQL the Flutter app uses. Writing this step showed that Room (chosen in step 2) would have refused every phone's file: 8 of the 9 tables have a key that SQLite allows to be empty, and Room doesn't accept such keys. So the database code is Flutter's own SQL, ported line by line ([ADR 0007](../../../plans/kotlin-android-rebuild/adr/0007-sql-ported-from-flutter.md)).
- **Old phones upgrade without losing a row:** files from any Flutter version go through Flutter's own upgrade steps, each all-or-nothing, after a safety copy of the file is made. A file that can't be opened is never emptied or deleted; the app shows a "can't open" screen instead (C9).
- **The sign-in moves once:** the session saved by Flutter's secure-storage plugin is decrypted with exactly that plugin's method and moved to the Kotlin app's own encrypted store. If that's impossible, the phone opens signed out with everything kept (C10).
- **Signing out cleans the file:** the old account's data is removed from the database file itself, not just hidden, and the temporary log file shrinks to nothing; Appearance choices stay, as in Flutter.
- **A tick stays cheap:** only that habit's figures are recomputed, reminders aren't re-planned, and a sync round that changes nothing redraws nothing. When Android is short of memory, the app drops computed figures and keeps the data.
- **Backups, CSV exports and imports** follow Flutter word for word, read big files in pieces so the small A01 doesn't run out of memory, and never need a storage permission ([04b](../../../plans/kotlin-android-rebuild/04b-backup-export-import.md)).

## 4. What was checked

- Read the step's inputs: 02, ADR 0001, ADR 0002, 03, 03b; Flutter `local_db.dart`, `repository.dart`, `backup.dart`, `backup_files.dart`, `csv_export.dart`, `importers/` (all four), `guest_merge.dart`, the backup, import and wipe parts of `app_controller.dart`, `import_sheet.dart`, `MainActivity.kt`'s file channel, `test/import_export_test.dart`; the `flutter_secure_storage` `11.2.0` plugin's Java source in the pub cache; the server's CSV exports (`routers/stats.py`); `shared/import-cases/` (3 files).
- **Built the v9 database from Flutter's SQL** with SQLite 3.50.4 and read every table: columns, types, defaults, keys and the 4 indexes match 04 §3; 8 tables report their key as nullable and a NULL key was accepted.
- **Ran the database claims** (SQLite 3.50.4): a rolled-back step leaves `user_version` and the tables as they were; Flutter's upsert gives `changes()` 1, 0 for an identical row, 1 for a changed one; `VACUUM INTO` copies rows still in the `-wal`, with the version; after the wipe sequence a marker string from 300 deleted journal entries is gone from the file (348 copies before, 0 after), the `-wal` is 0 bytes and the theme is kept; `ADD COLUMN` rewrites the stored table text, so only Flutter's steps give Flutter's schema text.
- **Ran Dart 3** for the import rules: the `\s` set (Dart's trim set without U+0085), `num.tryParse` on every form listed in 04b §5.4, and rounding of halves.
- Every link and `#anchor` in the fourteen plan files, `GLOSSARY.md` and this log resolves (188 links in the plan files, 0 problems; the checker caught a planted broken anchor). Line counts: 04 288/400, 04b 208/400, ADR 0007 38, 02 325/400, 02b 246/400.

## 5. Owner actions

- Say if any of choices C9–C12 should change.
- Say whether ADR 0002 may get one line at the top pointing to ADR 0007 (nothing else in it would change). Until then ADR 0007 says which parts it replaces.
- Answer Q1–Q4 in [§9 of the charter](../../../plans/kotlin-android-rebuild/01-charter-and-parity.md#9-questions-for-the-owner) when ready.

## 6. Scope

Docs only: two new plan files, ADR 0007, matching edits to 01, 02, 02b and 03b (Room replaced, lint check HP14 added, links to the new files), and this log. No code, tracker, glossary or ADR 0002 changes.

## 7. Follow-up

- **The step brief asked for a "10-column CSV export"**: no export in the repository has 10 columns (Flutter's habits log has 7 and its journal 6; the server's two have 11). The plan follows Flutter (04b §4).
- **Flutter `4.1.0+42` gaps found, fixed only in the Kotlin plan (04b §8):** a guest's Merge import skips the limits; both CSV importers store impossible dates such as `2026-02-30`; journal CSV import keeps more than 10 tags; name cuts can split an emoji. Kept as Flutter on purpose: a backup restore doesn't check the 1,024 total habits (no real backup can pass it). Recorded here because `docs/trackers/problems-open.md` does not exist.
- **For the implementation steps:** add Loop Habit Tracker `.csv` and `.zip` examples to `shared/import-cases/`; build the `frontends/android/tooling/flutter-diff/` test package that runs Flutter's own code beside Kotlin's (04 §10); if an older Flutter release (a `4.0.x` build, database version 8) can still be installed, run the phone upgrade test from it too.
- `AGENTS.md` names `docs/logs/README.md`, `docs/trackers/decisions-active.md` and `docs/trackers/problems-open.md`; none of them exists. Still open from steps 1–3: list the plan in `docs/plans/README.md` and `docs/README.md` once Q1–Q4 are answered.

## 8. Files changed

- `docs/plans/kotlin-android-rebuild/04-persistence-and-upgrade.md` (new)
- `docs/plans/kotlin-android-rebuild/04b-backup-export-import.md` (new)
- `docs/plans/kotlin-android-rebuild/adr/0007-sql-ported-from-flutter.md` (new)
- `docs/plans/kotlin-android-rebuild/02-system-architecture.md` (database rows and tree, ADR links, snapshot contents, start-up and "can't open" links, banned libraries, KSP removed, HP01–HP14)
- `docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md` (in-memory `habits.db` instead of Room, new HP14, HP10 owners)
- `docs/plans/kotlin-android-rebuild/03b-domain-rules-spec.md` (two references to the database document)
- `docs/plans/kotlin-android-rebuild/01-charter-and-parity.md` (§7 links to 04)
- `docs/logs/work/2026-12/2026-12-21-kotlin-rebuild-step-4-persistence.md` (new, this log)
