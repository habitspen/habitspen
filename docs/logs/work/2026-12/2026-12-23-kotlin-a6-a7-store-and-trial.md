# Kotlin rebuild: Stage A, slices A6 & A7 — in-memory store, test screen, and "can't open" screen

## 1. Branch, date and status

Branch `feat/kotlin-a6-a7-store-and-trial`, 23 December 2026. Done: Stage A, part BUILD, slices A6 and A7 together (A6 finished and green before A7 started; verified on both the Samsung Galaxy A15 and Samsung Galaxy A01).

## 2. Owner decisions

- Combined slices A6 and A7 into one session and one branch on the owner's instruction (replacing the usual one-slice-per-session rule for this hand-off).
- No product decisions needed or changed. Follows existing decisions K10, K11, and the Stage A plan (`stage-a.md`, `02`, `02b`, `04`, `04c`, ADR 0004, ADR 0005, ADR 0007, ADR 0009, ADR 0015). No Flutter, web, backend, `shared/`, existing ADR, or `GLOSSARY.md` file was altered.

## 3. What the app does now

- **Habits Pen (new)** (`com.habitspen.app.next`, version `5.0.0`) now opens straight into a working Stage A test screen backed by the real in-memory store and `habits.db` on the phone:
  - **Splash & startup:** uses `core-splashscreen` (`Theme.HabitsPen.Starting`) to stay up while `HabitStore` opens `habits.db` on the background writer thread, never reading disk on the main thread.
  - **"Can't open" screen (`cannotopen/`):** if `habits.db` is unreadable, full, newer than the app, or hits an I/O error, shows the exact calm message and problem code from `04 §5.3` (`DB-FULL`, `DB-NEWER-<n>`, `DB-CORRUPT`, `DB-IO`) in Light + Orange (`#EA580C`) with a **Try again** button, never offering to wipe and never touching the refused file's bytes (H2).
  - **Trial screen (`trial/`):** automatically starts guest mode when signed out; lets you step between dates (`◀` date `▶`, capped at today), see the live day score (`Score 75.0` or `Nothing due`), `x of y done`, and `Perfect-day streak: n`, add Check-off, Percentage, or Avoid habits, tick or add +10% (wrapping to 0 after 100), clear a day, and inspect each habit's live streak.
- **Added plain JVM module `:core:data` (Slice A6):**
  - **`HabitStore` & `StoreMaintenance`:** single-writer store exposing `state: StateFlow<StoreState>` (`Opening`, `CannotOpen`, `Ready`), `open`, `startGuest`, `addHabit`, `logEntry`, `clearEntry`, `setDayNote`, `dayNote`, `entryNote`, `wipe`, `trimMemory`, and `close`, with `WriteResult` (`Saved`, `Refused`, `Failed`, `Gone`), `NewHabit`, and `WipeReason`.
  - **`Snapshot` & `SnapshotPatcher`:** immutable copy-on-write state keeping unchanged lists and untouched `HabitLog` objects identical (`===`) after a tick, plus synchronous `dayView`, `scores`, `habitStats`, `streaksOn`, `perfectRunBefore`, and `earliestDataDay`.
  - **`Figures` & `FigureEntries`:** process-wide bounded LRU figure cache (budget `min(max(memoryClass / 16, 1 MiB), 16 MiB)`), per-kind entry caps, `(revision, generation)` stamping so stale background work never lands after `trimMemory()`, and targeted `ChangeSet` patching so ticking one habit recomputes only that habit.
  - **Minimal `:core:database` boundary additions:** `EntrySql.SELECT_NOTED_ENTRIES` / `SnapshotReads.notedEntries()`, `GateResult<T>` (`tryTurn` / `tryExclusive`) converting `SQLiteException` at the database boundary (HP10/F04), and `checkpointTruncate()` so `-wal` shrinks to 0 bytes after removing `VACUUM_AFTER_WIPE`.
- **Real-device StrictMode findings caught and fixed during Step 4:**
  - `HabitsApplication` previously called `getDatabasePath("habits.db")` on the main thread during `onCreate()`, which triggered `File.exists()` inside `ContextImpl.getDataDir()`. Fixed by constructing `File(File(applicationInfo.dataDir, "databases"), "habits.db")` purely in memory so `onCreate()` touches zero disk.
  - On Samsung One UI (Galaxy A15), Samsung's own framework hooks (`android.app.IdsController.openIdsWindow` on resume and `com.samsung.android.rune.InputRune` on key events) trigger main-thread `DiskReadViolation` with zero app frames. `HabitsApplication` uses `penaltyListener` on API 28+ to ignore only those two Samsung OEM framework classes when no `com.habitspen.` frame is present, while still crashing immediately on any violation from app or library code.

## 4. What was checked

- **Slice A6 verified green before starting A7:** all 40 `:core:data` tests (`DayViewStoreTest`, `PatchingTest`, `TickCostTest`, `WriteGateTest`, `WriteGateThreadsTest`, `StoreLimitsTest`, `TrimMemoryTest` incl. H9 1,024 ten-year habits, `WipeTest`, `LongScheduleStoreTest`, `StartGuestTest`, `DayNoteTest`, `RepositoryParityTest`), **97.98% line coverage** on `:core:data` (passing 80% line / 70% branch Kover floors), detekt, Lint, locks, and `:app:assemblePreview` all passed before any A7 code was written.
- **Full locked Kotlin check after A7 & StrictMode fix** (`.\gradlew.bat check --console=plain` with strict locks, SHA-256 verification, and configuration cache reused): **passed** (**335 unit tests**: `:app=6`, `:core:data=40`, `:core:database=36`, `:core:domain=179`, `:core:model=33`, `:core:testing=3`, `:tooling:lint-rules=20`, `build-logic:convention=18`; 0 warnings, 0 Lint/detekt issues).
- **Samsung Galaxy A15 (`RF8WC04AAZY`, 64-bit `arm64-v8a`):**
  1. `preview` build (`lib/arm64-v8a/libsqliteJni.so` verified): added 4 check-off habits (`Read`, `Walk`, `Water`, `Stretch`); ticking 3 showed `Score 75.0`, `3 of 4 done`, `Perfect-day streak: 0`; ticking 4th showed `Score 100.0`, `4 of 4 done`, `Perfect-day streak: 1` and `streak 1` on each; stepping back to yesterday, ticking `Read`, and stepping back to today showed `Read` at `streak 2` and `Perfect-day streak: 2`.
  2. **SH-16:** sent app to background, ran `adb shell am send-trim-memory com.habitspen.app.next BACKGROUND` (exit 0), resumed and confirmed identical figures.
  3. **Step 2:** force-stopped and reopened — all habits survived; cleared `Walk` and ran immediate `am force-stop` → reopened at `Score 75.0` (`3 of 4 done`); ticked `Walk` and ran immediate `am force-stop` → reopened at `Score 100.0` (`4 of 4 done`, `Perfect-day streak: 2`).
  4. **Step 3 (SY-01):** turned Aeroplane mode on (`airplane_mode_on = 1`), cleared and re-ticked `Water` cleanly offline (`75.0` → `100.0`), then restored Aeroplane mode off (`airplane_mode_on = 0`).
  5. **Step 4 (`debug` build with StrictMode):** launched and performed interactive writes cleanly (PID 17091); backed up `databases/habits.db`, overwrote it with 22 bytes of plain text (SHA-256 `8eccca70…586d3`), opened app to `Habits Pen can't open your data` + `Problem code: DB-CORRUPT`, confirmed SHA-256 unchanged after launch (H2), restored backup, tapped **Try again** and confirmed saved habit and `Score 100.0` reappeared immediately.
  6. **Step 5 & restore:** confirmed today's Flutter app (`com.habitspen.app` `4.0.17+36`) untouched beside it; reinstalled clean `preview` build on A15.
- **Samsung Galaxy A01 (`R9PN108PDGJ`, 32-bit `armeabi-v7a`, 360×760 dp):**
  1. `preview` build (`lib/armeabi-v7a/libsqliteJni.so` verified): ran the exact same 4-habit flow with screenshots — `Score 75.0` (`3 of 4 done`), `Score 100.0` (`4 of 4 done`, `Perfect-day streak: 1`), yesterday tick → `Read` `streak 2` and `Perfect-day streak: 2`, clean layout with no overlap on 360×760 dp.
  2. **SH-16:** backgrounded app, ran `am send-trim-memory com.habitspen.app.next BACKGROUND` (exit 0), resumed with identical figures.
  3. **Step 2:** force-stop & reopen, Clear `Walk` + immediate `am force-stop` (`75.0`), Tick `Walk` + immediate `am force-stop` (`100.0`) all survived.
  4. **Step 3 (SY-01):** Aeroplane mode on (`airplane_mode_on = 1`) → Clear & Tick `Water` worked identically offline (`75.0` → `100.0`) → restored Aeroplane mode off (`airplane_mode_on = 0`).
  5. **Step 4 (`debug` build with StrictMode):** launched and ran writes cleanly (PID 28180); corrupted `databases/habits.db` (22 bytes, SHA-256 `8eccca70…586d3`), verified `Habits Pen can't open your data` + `Problem code: DB-CORRUPT` screenshot and identical SHA-256 after launch (H2), restored backup, tapped **Try again** and confirmed all 4 habits (`Score 100.0`, `Perfect-day streak: 2`) reappeared immediately.
  6. **Step 5 & restore:** confirmed today's Flutter app (`com.habitspen.app` `4.1.0+42`) untouched beside it; restored `stay_on_while_plugged_in = 0`, cleaned temp `/sdcard` files, and reinstalled clean `preview` build on A01.
- **Not run:** backend, web, and Flutter test suites (unchanged); Trivy `--android` scan (Docker not started in this session — CI runs `bash scripts/scan_vulnerabilities.sh --android`).

## 5. Owner actions

1. Commit and merge branch `feat/kotlin-a6-a7-store-and-trial` with the PowerShell commands at the end of the report.
2. Start the next session with the Stage A **CHECK** line from [docs/plans/kotlin-android-rebuild/README.md](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Slices A6 and A7 together: `:core:data` module (`HabitStore`, `StoreState`, `Snapshot`, `SnapshotPatcher`, `Figures`, `FigureEntries`, `StoreMaintenance`, `WriteResult`, `NewHabit`, `WipeReason`) + 40 unit tests and Kover floor; minimal `:core:database` helpers (`SELECT_NOTED_ENTRIES`, `GateResult`, `checkpointTruncate`); `:app` splash screen, `onTrimMemory`, `CannotOpenScreen` (`04 §5.3`), Stage A `TrialScreen` & `TrialViewModel`, StrictMode startup fix, and 6 unit tests; refreshed lockfiles, SHA-256 verification metadata, and test-count ratchet (335 tests); full 5-step + SH-16 verification on both Galaxy A15 and Galaxy A01; synchronized docs and work log.

## 7. Follow-up

- Next step: **Stage A, part CHECK** (independent review of Stage A slices A1–A7).

## 8. Files changed

- **New under `frontends/android/core/data/`:** `build.gradle.kts`, `gradle.lockfile`, `src/main/kotlin/com/habitspen/core/data/` (`FigureEntries.kt`, `Figures.kt`, `HabitStore.kt`, `Snapshot.kt`, `SnapshotPatcher.kt`, `StoreMaintenance.kt`, `StoreState.kt`, `WriteResult.kt`), and `src/test/kotlin/com/habitspen/core/data/` (`DayNoteTest.kt`, `DayViewStoreTest.kt`, `LongScheduleStoreTest.kt`, `PatchingTest.kt`, `RepositoryParityTest.kt`, `StartGuestTest.kt`, `StoreLimitsTest.kt`, `StoreTestSupport.kt`, `TickCostTest.kt`, `TrimMemoryTest.kt`, `WipeTest.kt`, `WriteGateTest.kt`, `WriteGateThreadsTest.kt`).
- **New under `frontends/android/app/`:** `src/main/kotlin/com/habitspen/app/cannotopen/` (`CannotOpenScreen.kt`, `OpenProblemText.kt`), `src/main/kotlin/com/habitspen/app/trial/` (`TrialScreen.kt`, `TrialViewModel.kt`), and `src/test/kotlin/com/habitspen/app/` (`cannotopen/OpenProblemTextTest.kt`, `trial/TrialViewModelTest.kt`).
- **Modified under `frontends/android/`:** `AGENTS.md`, `settings.gradle.kts`, `gradle/libs.versions.toml`, `gradle/verification-metadata.xml`, `config/test-counts.properties`, `build-logic/convention/src/main/kotlin/com/habitspen/buildlogic/` (`CoverageFloors.kt`, `HabitspenAndroidApplicationPlugin.kt`, `HabitspenQualityPlugin.kt`), `build-logic/convention/src/test/kotlin/com/habitspen/buildlogic/CoverageFloorsTest.kt`, `core/database/src/main/kotlin/com/habitspen/core/database/` (`EntryTable.kt`, `HabitsDb.kt`, `WriteGate.kt`, `WriteTx.kt`), `core/database/src/test/kotlin/com/habitspen/core/database/EveryStatementPreparesTest.kt`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/` (`strings.xml`, `themes.xml`), `app/src/main/kotlin/com/habitspen/app/` (`AppGraph.kt`, `HabitsApplication.kt`, `MainActivity.kt`), and refreshed `gradle.lockfile`s (`app/`, `core/database/`, `core/domain/`, `core/model/`, `core/testing/`).
- **Modified docs:** `AGENTS.md`, `docs/architecture/testing.md`, `docs/plans/kotlin-android-rebuild/README.md`.
- **New work log:** `docs/logs/work/2026-12/2026-12-23-kotlin-a6-a7-store-and-trial.md`.
