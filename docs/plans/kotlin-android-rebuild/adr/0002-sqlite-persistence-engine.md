# Room 3 on a bundled SQLite opens Flutter's `habits.db` in place

> **Partly replaced:** the Room and KSP parts by [ADR 0007](0007-sql-ported-from-flutter.md).

[ADR 0001](0001-directory-and-cutover.md) decided that Kotlin opens the Flutter app's own `habits.db` where it is (schema `user_version = 9`) and only ever adds to it. The engine must therefore adopt that exact file, run the SQL it was written with, check our SQL when we compile, be testable on the PC with the engine the phone runs, and stay small and quick on the 2 GB A01. One fact narrows the field: Flutter writes with `INSERT … ON CONFLICT … DO UPDATE … WHERE` (`local_db.dart`), which needs SQLite 3.24, while Android 8.0–10 ship SQLite 3.18–3.22. A bundled SQLite is required, not a preference. We chose Room 3 on `androidx.sqlite`'s bundled SQLite, in a Kotlin Multiplatform module.

Numbered with the rebuild plan's ADRs, separately from [docs/adr/](../../../adr/). Library status checked 20 Dec 2026: Room 3.0.0 stable since 1 Jul 2026 (Room 2.x in maintenance); `androidx.sqlite` 2.7.x stable.

## Decision

1. **Room 3 (`androidx.room3`) with `BundledSQLiteDriver`.** Every connection, on every Android version, uses the SQLite compiled into the app, never the phone's own.
2. **`:core:database` is Kotlin Multiplatform with `android` and `jvm` targets.** Entities, DAOs and the database class live in `commonMain`; KSP runs Room for both targets. On the PC the JVM target loads the same bundled SQLite built for the host, so every query, migration and Flutter-file test runs in `jvmTest` with no phone and no Robolectric. `:core:data`, a JVM library, tests the same way ([02 §1](../02-system-architecture.md#1-the-shape-in-brief)).
3. **Room's version starts at 9, Flutter's own.** Opening a Flutter file needs no migration: Room checks the tables against its entities and adds its bookkeeping table `room_master_table`, nothing more. A fresh install creates the same v9 tables directly. The first Kotlin schema change is version 10, a Room `Migration` under ADR 0001 rule 5 (add tables, nullable or defaulted columns and indexes; never drop, rename or tighten).
4. **Entities copy Flutter's tables exactly**: table and column names (`categories` holds routines; `position`, `known`, `dirty`, `deleted`), types, `NOT NULL`, defaults (`weekdays … DEFAULT 127`, `sound … DEFAULT 'chime'`, `known … DEFAULT 0`), the `(habit_id, day)` key of `entries` and the four index names. Kotlin names follow the glossary (`RoutineRow` for table `categories`); SQL names stay Flutter's.
5. **Opening is our code, and it never destroys.** `openHabitsDatabase(file, driver)` gets `filesDir/habits.db` from `:app`, sets write-ahead logging explicitly (Room would otherwise choose a rollback journal on low-memory phones) and runs `PRAGMA synchronous = NORMAL` on every connection, as Flutter does, so a tick costs about a millisecond. If the file exists and opening, validation or a migration fails, the failure becomes `OpenProblem`; the file and its `-wal` and `-shm` are never deleted, replaced or recreated (ADR 0001 rule 6).
6. **Writes keep Flutter's meaning.** The "update only when a column differs" upserts and the change count that keeps sync rounds quiet (`executeUpsert`, `writeCount`) are explicit `@Query` statements that Room checks at compile time, not `@Upsert`, which would count every row as changed.
7. **Reads feed the snapshot.** `HabitStore` bulk-loads the tables at start and runs targeted queries afterwards ([02 §5.2](../02-system-architecture.md#52-the-single-writer-contract)). Screens never observe Room queries (`Flow` DAOs): the store publishes snapshots itself, so Room's table-change tracking is never asked to watch anything.
8. **Room's schema JSON** is exported to `core/database/schemas/` and committed, so every schema change shows in review.

## Considered Options

- **SQLDelight 2.** The closest rival: SQL-first, its `.sq` files could hold Flutter's DDL word for word, and `verifyMigrations` can start from a `9.db`. Rejected: Android has no official path from SQLDelight to a bundled SQLite (requery's `sqlite-android`, a third party with irregular releases, or a driver adapter we would write and maintain); its PC tests run xerial's SQLite, a different engine from the phone's; and it is a third-party library where AndroidX now gives the same compile-time checking.
- **`androidx.sqlite` alone, SQL by hand** (as `local_db.dart` does). Same engine and no code generation, but about forty queries mapped by hand with nothing checking a column name until a test reaches it.
- **Room 2.x.** In maintenance since Room 3. Its usual open path goes through the framework's open helper, whose default error handler deletes a corrupt database file: the opposite of rule 5.
- **The phone's own SQLite.** API 26–29 lack upsert, so every Flutter write would be rewritten; behaviour would differ by Android version; and the framework's corruption handler deletes files.
- **Copying the data into a new Room-made file.** Rejected in ADR 0001: two copies of the truth and no way back to Flutter.

## Consequences

- The bundled SQLite adds about 1 MB of native code per ABI before compression; Play delivers only the phone's ABI. It is the app's only native code ([01 §3](../01-charter-and-parity.md#3-device-support-targets)).
- `room_master_table` appears in `habits.db`. Flutter `4.x` ignores tables it doesn't know and reads columns by name, so ADR 0001 rule 12 (re-releasing Flutter as a last resort) still works; `user_version` stays 9 until the first schema change.
- Room's check is strict: a phone whose file differs from Flutter's v9 fails closed as `OpenProblem` instead of misreading rows. The fixtures must therefore cover every way a Flutter install reached v9; the upgrade document lists them and designs the screen.
- KMP needs its own convention plugin (`habitspen.kmp.library`), and KSP runs twice; a few seconds per build.
- Android modules' host tests resolve the Android variant, whose native library can't load on the PC, so feature and Android-core tests run Room on `AndroidSQLiteDriver` under Robolectric. Engine-specific behaviour is covered by `:core:database`'s JVM tests and the phone upgrade tests.

## Checks

| Invariant | Check |
|---|---|
| Flutter's v9 file opens with nothing changed | `jvmTest`: real `habits.db` files written by Flutter `4.1.0+42` (guest; signed in with unsynced rows; every table filled; produced by the upgrade spec on a phone) open, pass Room's check and read back every row; a dump of every Flutter table is identical before and after. Repeated on the A15 and the A01 (G10) |
| Fresh schema equals Flutter's v9 | `jvmTest` compares `sqlite_master` and `PRAGMA table_info` of a fresh file with the Flutter fixture: tables, columns, types, defaults, keys, indexes |
| Migrations only add | `jvmTest` with Room's `MigrationTestHelper` from the v9 fixture through every version; a schema-diff test fails on a dropped or renamed column, a changed type or default, a new constraint or trigger |
| Flutter can still read an upgraded file | `jvmTest` runs the read queries of `local_db.dart` (copied into the test as text) against the upgraded fixture |
| A bad file is never destroyed | `jvmTest`: a corrupt file, a newer `user_version` and a mismatched table each give `OpenProblem` with byte-identical files |
| Bundled engine in production | HP10 keeps `android.database.sqlite` and `AndroidSQLiteDriver` out of main sources; G5 bans `androidx.room` 2.x, SQLDelight and requery |
| SQL checked at compile time | Room's KSP processor fails G1 on an unknown table or column |
