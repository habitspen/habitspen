# `habits.db` is read and written with Flutter's own SQL on the bundled SQLite, not with Room

> **Partly replaced:** rule 2's schema steps and rules 5 and 6 by [ADR 0014](0014-start-fresh.md).

[ADR 0002](0002-sqlite-persistence-engine.md) chose Room 3 on `androidx.sqlite`'s bundled SQLite, on the premise that Room could open Flutter's `v9` file unchanged: "Room checks the tables against its entities and adds its bookkeeping table, nothing more". Writing the upgrade spec ([04](../04-persistence-and-upgrade.md)) we built the `v9` schema from `local_db.dart`'s SQL and read it back (21 Dec 2026, SQLite 3.50.4). Eight of the nine tables declare `id TEXT PRIMARY KEY` (or `day`, `key`) without `NOT NULL`. SQLite keeps an old rule for such keys: they may hold `NULL`, `PRAGMA table_info` reports them `notnull = 0`, and an insert of a `NULL` key succeeded. Room refuses a nullable primary key at compile time and declares its keys `NOT NULL`, and its schema check compares `notNull` column by column. Room would therefore report every phone's file as invalid. We keep ADR 0002's engine and module choices and replace its Room parts: `:core:database` runs Flutter's SQL, ported statement by statement, on `BundledSQLiteDriver`.

Numbered with the rebuild plan's ADRs. ADR 0002 is left as written (the owner's rule on existing ADRs); this record supersedes the Room and KSP parts of its rules 1, 2 and 7, its rules 3, 4, 6 and 8, and its Room-based checks.

## Decision

1. **`androidx.sqlite` alone.** `androidx.sqlite:sqlite-bundled` (`BundledSQLiteDriver`) on Android and on the PC, in the Kotlin Multiplatform module `:core:database` (ADR 0002 rules 1, 2 and 5 stand: bundled engine everywhere, JVM tests on the phone's engine, opening never destroys). No Room, no KSP.
2. **Flutter's SQL, verbatim.** The schema (version 1 and steps 2–9), the eight "update only when a column differs" upserts, the reads and their order, `markUploaded`, `startFresh`, the wipe and the guest-move statements are `const val`s in `HabitsSql` and `FlutterSchema`, copied from `local_db.dart` and changed only where 04 says so (an `id` added to `ORDER BY`s). A fresh file is made by the same steps, so its schema text equals Flutter's byte for byte.
3. **Typed functions out, SQL in.** `HabitsDb` exposes typed reads and writes; statements, cursors and driver types never leave the module (HP10). Each connection prepares a statement once and reuses it.
4. **Row counts come from `SELECT changes()`** after each data statement, which is what Flutter's `updatedRows` reads; they build the store's `ChangeSet` (04 §8.2).
5. **Our own schema check.** `SchemaCheck` requires every expected table, column (type, `NOT NULL`, default), key and index of the file's version and ignores additions, instead of Room's exact match.
6. **Schema steps from 10** are hand-written SQL in the same frame as Flutter's: one transaction each, `user_version` inside, add-only (ADR 0001 rule 5).

## Considered Options

- **Room, with a version-10 step that rebuilds the eight tables with `NOT NULL` keys.** SQLite can't alter a column's constraint, so each table would be copied into a new one on every phone, including `entries` with up to 365,000 rows on the A01: the largest write the upgrade could make, at the riskiest moment. It also tightens a constraint, which ADR 0001 rule 5 forbids, and a row with a `NULL` key would make the copy fail.
- **Room, with entities that don't match the file** (keys declared nullable by a custom `createdFrom`, or an identity hash written into `room_master_table` beforehand so Room skips its check). Both make Room believe something that isn't true: a hack the constitution bans, and Room's next release could check differently.
- **Editing `sqlite_master` (`PRAGMA writable_schema`)** to add `NOT NULL`. SQLite documents it as a way to corrupt a database; never on people's only copy.
- **SQLDelight.** Its `.sq` files would accept Flutter's DDL as written, but ADR 0002's reasons stand: no official bundled-SQLite driver on Android, and its PC tests run a different engine.

## Consequences

- About forty statements and eight row mappers are written by hand, and a wrong column name is found by a test, not by the compiler. `EveryStatementPreparesTest` prepares every constant against a real `v9` file, and `FlutterDiffTest` runs Flutter's own code on the same inputs, so a mistake fails G7 before any phone sees it.
- No KSP and no generated code: builds are faster, `:core:database` has no annotation processor, and nothing differs between the Android and JVM targets.
- Nothing Room-specific is written into `habits.db` (no `room_master_table`): after `5.0.0` the file holds only Flutter's tables, which keeps the last-resort return to Flutter (ADR 0001 rule 12) simple.
- Screens never observed Room queries anyway (ADR 0002 rule 7): the store publishes snapshots itself, so no reactive-query feature is lost.

## Checks

| Invariant | Check |
|---|---|
| A fresh file equals Flutter's; Kotlin's steps equal Flutter's | `FlutterDiffTest` ([04 §10](../04-persistence-and-upgrade.md#10-tests-and-checks)) |
| Upserts equal Flutter's `_put` | `UpsertSqlTest` |
| Every statement is valid SQL for the `v9` file | `EveryStatementPreparesTest` |
| SQL lives only in `HabitsSql` / `FlutterSchema` | Lint HP14 `HpSqlConstant` |
| No Room, SQLDelight or the phone's own SQLite | G5 bans `androidx.room`, `androidx.room3`, `app.cash.sqldelight`, `io.requery`; HP10 keeps `android.database.sqlite` and `AndroidSQLiteDriver` in test sources |
