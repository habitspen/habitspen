# Kotlin rebuild: Stage A, slice A5 — local database and write gate

## 1. Branch, date and status

Branch `feat/kotlin-a5-database`, 22 December 2026. Done: Stage A, part BUILD, slice A5 (verified on both the Samsung Galaxy A15 and Samsung Galaxy A01).

## 2. Owner decisions

None needed, none taken. Follows existing decisions K10, K11, and the Stage A plan (`stage-a.md`, `02`, `02b`, `04`, `04c`, ADR 0007, ADR 0009, ADR 0015). No Flutter, web, backend, `shared/`, existing ADR, or `GLOSSARY.md` file was altered.

## 3. What the app does now

- On screen, **Habits Pen (new)** (`com.habitspen.app.next`, version `5.0.0`) now shows a third line below today's date and the sample score: **`Habits saved: 0`**, read from a real bundled SQLite `habits.db` file on the phone (`lib/arm64-v8a/libsqliteJni.so` on A15, `lib/armeabi-v7a/libsqliteJni.so` on A01).
- Added plain JVM module **`:core:database`** (`androidx.sqlite:sqlite-bundled` 2.7.1 / SQLite 3.50.1):
  - **Schema & open flow (`Schema.kt`, `OpenDecision.kt`, `OpenProblem.kt`, `HabitsDb.kt`):** initializes all 9 Flutter-compatible tables (`categories`, `groups`, `habits`, `entries`, `day_notes`, `journals`, `journal_entries`, `journal_prompts`, `meta`) and 4 indexes at `user_version = 1` in WAL mode with `synchronous = NORMAL`, `foreign_keys = OFF`, and `busy_timeout = 5000`. Existing files are inspected read-only before opening for writing; refused files (corrupt header, truncated file, orphan WAL, `user_version = 0` with tables, newer schema version even inside an uncheckpointed `-wal`) stay byte-identical and return `OpenResult.CannotOpen(problem)`. Owns separate writer and read-only reader connections (closing reader first to avoid SQLite 3.50.1's WAL-reset bug).
  - **Table SQL, rows, and mappers:** one file per table (`RoutineTable.kt`, `GroupTable.kt`, `HabitTable.kt`, `EntryTable.kt`, `DayNoteTable.kt`, `JournalTable.kt`, `JournalEntryTable.kt`, `JournalPromptTable.kt`, `MetaTable.kt`) with `*Sql` `const val`s matching Flutter `local_db.dart`'s 8 `_put` upserts, canonical `ORDER BY ..., id` snapshot reads, `SELECT changes()` tracking, value vs. note-only entry change classification (H10), non-throwing mappers (skipping invalid habit/entry dates and recovering impossible journal-entry days from UTC `entry_at`), and Flutter-order wipe keeping device settings.
  - **Write serialization (`WriteGate.kt`, `WriteTx.kt`, `ChangeSet.kt`, `MetaKey.kt`):** single `Mutex` serializing every `turn { }` (non-suspending `BEGIN IMMEDIATE` transaction + snapshot preparation + `COMMIT` + publication under `NonCancellable`), multi-step `exclusive { }` turns, `withoutTransaction { }`, monotonic `epoch`, and all 25 `MetaKey` entries split into observable vs. bookkeeping and kept-across-wipe.
- Added **`TempHabitsDb`** in `:core:testing` for real-file WAL and reopen tests.
- Added **two Android Lint checks** in `:tooling:lint-rules`: **HP14 (`HpSqlConstant`)** enforcing `*Sql` `const val`s in `:core:database`, and **HP10 (`HpApiOwner`)** enforcing API ownership for `androidx.sqlite`, `HabitsDb`, platform SQLite, `Mutex`/`synchronized`, and `CoroutineScope`/`Channel`/`MutableSharedFlow`.
- Added `:core:database` Kover coverage floor (80% line / 70% branch) in `build-logic` and refreshed all lockfiles and SHA-256 checksums.
- Caught and fixed a real-device Android crash during phone testing: `Files.getFileStore` throws `SecurityException: getFileStore` on Android, so `HabitsDb` takes an explicit `freeBytes: () -> Long` lambda and `HabitsApplication` supplies it via Android's `StorageManager.getAllocatableBytes` (with `StatFs` fallback).

## 4. What was checked

- **Full locked Kotlin check** (`.\gradlew.bat check :core:database:koverLog --console=plain` with strict locks, SHA-256 verification, and configuration cache reused): **passed** (289 unit tests: 36 in `:core:database` across `SchemaTest`, `OpenDecisionTest`, `OpenProblemTest`, `CrashRecoveryTest` [incl. second JVM killed via `destroyForcibly()` between commits and mid-commit], `UpsertSqlTest`, `QuietWriteTest`, `EveryStatementPreparesTest`, `HabitOrderTest`, `MetaKeyTest`, and `GateStepsTest`; 179 in `:core:domain`; 33 in `:core:model`; 3 in `:core:testing`; 20 in `:tooling:lint-rules` [+4 HP10/HP14 tests]; 18 in `build-logic:convention` [+1 floor test]; 0 warnings, 0 Lint/detekt issues).
- **Kover coverage on `:core:database`:** **94.82% line coverage**, passing the 80% line / 70% branch floors.
- **Samsung Galaxy A15 (`RF8WC04AAZY`, 64-bit `arm64-v8a`):**
  - Built and installed `5.0.0` `preview` APK via `frontends/android/tool/install_phone_build.ps1 -Serial RF8WC04AAZY` (verified `lib/arm64-v8a/libsqliteJni.so` bundled, no stray ABIs).
  - Launched cleanly (PID 8299) beside today's Flutter app; screenshot confirmed `Wednesday, December 23` / `3 of 4 habits done: 75.0` / `Habits saved: 0`.
- **Samsung Galaxy A01 (`R9PN108PDGJ`, 32-bit `armeabi-v7a`):**
  - Built and installed `5.0.0` `preview` APK via `frontends/android/tool/install_phone_build.ps1 -Serial R9PN108PDGJ` (verified `lib/armeabi-v7a/libsqliteJni.so` bundled, no stray ABIs).
  - Launched cleanly (PID 9554) beside today's Flutter app; screenshot confirmed all three lines including `Habits saved: 0`.
- **Not run:** backend, web, and Flutter test suites (unchanged); Trivy `--android` scan (Docker not started in this session — CI runs `bash scripts/scan_vulnerabilities.sh --android`).

## 5. Owner actions

1. Commit and merge branch `feat/kotlin-a5-database` with the PowerShell commands at the end of the report.
2. Start the next session with the A6 line from [docs/plans/kotlin-android-rebuild/README.md](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Slice A5 only: `:core:database` module, bundled SQLite setup, schema v1, all 9 table SQL/row/mapper files, `HabitsDb`, `OpenDecision`, `OpenProblem`, `WriteGate`, `WriteTx`, `ChangeSet`, `MetaKey`; `TempHabitsDb` in `:core:testing`; HP14 and HP10 lint checks + tests; `:core:database` coverage floor; `:app` third preview line; all ten database test suites; refreshed lockfiles, SHA-256 verification metadata, and test-count ratchet; preview builds verified on both A15 and A01; synchronized docs and work log. Left out per plan: `markUploaded`, `startFresh`, `dirtyCount`, guest-move SQL (Stage E), journal pages/counts and stage DB (Stage C), schema migrations > 1.

## 7. Follow-up

- Next slice: **A6** (`:core:data` — `HabitStore`, `StoreState`, `Snapshot`, `Figures`, `WriteResult`, `NewHabit`, `WipeReason`, and all in-memory patching, memory-trim, limits, and concurrency tests).

## 8. Files changed

- **New under `frontends/android/core/database/`:** `build.gradle.kts`, `gradle.lockfile`, `src/main/kotlin/com/habitspen/core/database/` (`ChangeSet.kt`, `DayNoteTable.kt`, `EntryTable.kt`, `GroupTable.kt`, `HabitTable.kt`, `HabitsDb.kt`, `JournalEntryTable.kt`, `JournalPromptTable.kt`, `JournalTable.kt`, `JsonCodec.kt`, `MetaKey.kt`, `MetaTable.kt`, `OpenDecision.kt`, `OpenProblem.kt`, `RoutineTable.kt`, `Schema.kt`, `StatementCache.kt`, `WriteGate.kt`, `WriteTx.kt`), and `src/test/kotlin/com/habitspen/core/database/` (`CrashRecoveryTest.kt`, `CrashWriterMain.kt`, `EveryStatementPreparesTest.kt`, `GateStepsTest.kt`, `HabitOrderTest.kt`, `MetaKeyTest.kt`, `OpenDecisionTest.kt`, `OpenProblemTest.kt`, `QuietWriteTest.kt`, `SchemaTest.kt`, `UpsertSqlTest.kt`).
- **New under `frontends/android/core/testing/`:** `src/main/kotlin/com/habitspen/core/testing/TempHabitsDb.kt`.
- **New under `frontends/android/tooling/lint-rules/`:** `ApiOwnerDetector.kt`, `SqlConstantDetector.kt`, `ApiOwnerDetectorTest.kt`, `SqlConstantDetectorTest.kt`.
- **Modified under `frontends/android/`:** `AGENTS.md`, `settings.gradle.kts`, `gradle/libs.versions.toml`, `gradle/verification-metadata.xml`, `config/test-counts.properties`, `build-logic/convention/src/main/kotlin/com/habitspen/buildlogic/CoverageFloors.kt`, `build-logic/convention/src/test/kotlin/com/habitspen/buildlogic/CoverageFloorsTest.kt`, `tooling/lint-rules/src/main/kotlin/com/habitspen/tooling/lintrules/HabitsLintRegistry.kt`, `core/testing/build.gradle.kts`, `app/build.gradle.kts`, `app/src/main/kotlin/com/habitspen/app/AppGraph.kt`, `app/src/main/kotlin/com/habitspen/app/HabitsApplication.kt`, `app/src/main/kotlin/com/habitspen/app/MainActivity.kt`, and refreshed `gradle.lockfile`s (`app/`, `core/testing/`, `core/model/`, `core/domain/`, `tooling/lint-rules/`, `build-logic/convention/`, root).
- **Modified docs:** `AGENTS.md`, `docs/architecture/testing.md`, `docs/plans/kotlin-android-rebuild/README.md`.
- **New work log:** `docs/logs/work/2026-12/2026-12-22-kotlin-a5-database.md`.
