# Kotlin rebuild: Stage A, slice A3 — scoring engine, streaks, and limit constants

## 1. Branch, date and status

Branch `feat/kotlin-a3-scoring`, 22 December 2026. Done: Stage A, part BUILD, slice A3 (verified on both the Samsung Galaxy A15 and Samsung Galaxy A01).

## 2. Owner decisions

None needed, none taken. Follows existing decisions K7, K10, K11, C8, and the Stage A plan (`stage-a.md`, `02b`, `03`, `03b`). No shared case, server rule, or tolerance was altered.

## 3. What the app does now

- **Habits Pen (new)** (`com.habitspen.app.next`, version `5.0.0`) now shows a second line underneath today's date, computed directly on the phone by the new `:core:domain` scoring engine: **3 of 4 habits done: 75.0**.
- The pure `:core:domain` JVM library now holds the complete scoring and streak engine (`HabitLog`, `Plan`, `oneDecimal`, `isSuccess`, `isComplete`, `dayScore`, `dayTotals`, `dayView`, `dayPoints`, `streaks`, `windowStats`, `habitStats`, `earliestDataDay`, `perfectRunBefore`, `perfectStreakOn`, `streakBefore`, `tileStreak`, `changeWeekdays`, `shortenSchedule`, and `StreakTable`) plus the server-matched limit constants in `Limits.kt`.
- Every one of the 112 cross-platform cases in `shared/scoring-cases.json` passes identically to the server, including the 7 long-schedule shortening cases (K7: never altering past due days), and `LimitsMatchServerTest` parses `backend/app/config.py`, `schemas.py`, and `services/store.py` in place to confirm every constant matches.
- Kover enforces the 90% line / 85% branch coverage floor on `:core:domain` (`CoverageFloors`), and the test-count ratchet records 129 tests in `:core:domain` (198 total).

## 4. What was checked

- **Full locked Kotlin check** (`.\gradlew.bat check --console=plain` with strict locks, SHA-256 verification, and configuration cache): **passed** (198 unit tests: 129 in `:core:domain` [112 shared cases + 17 dedicated tests], 33 in `:core:model`, 3 in `:core:testing`, 16 in `:tooling:lint-rules`, 17 in `build-logic:convention`; 0 warnings, 0 Lint/detekt issues).
- **Kover coverage on `:core:domain`** (`:core:domain:koverLog` + `:core:domain:koverVerify`): **99.34% line coverage**, passing the 90% line / 85% branch floors.
- **Trivy vulnerability scan** (`bash scripts/scan_vulnerabilities.sh --android`): **0 vulnerabilities** (`android:releaseRuntimeClasspath: clean`).
- **Samsung Galaxy A15 (`RF8WC04AAZY`, 64-bit `arm64-v8a`):**
  - Built and installed `5.0.0` `preview` APK (**692.3 KB**) via `frontends/android/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`.
  - Launched cleanly (PID 1848); screenshot and UI dump confirmed centred black text on white: **Tuesday, December 22** and **3 of 4 habits done: 75.0**.
  - Confirmed today's Flutter app (`com.habitspen.app`) stays installed and untouched beside it.
- **Samsung Galaxy A01 (`R9PN108PDGJ`, 32-bit `armeabi-v7a`, 360×760 dp):**
  - Built and installed `5.0.0` `preview` APK (**689.7 KB**) via `frontends/android/tool/install_phone_build.ps1 -Serial R9PN108PDGJ`.
  - Launched cleanly (PID 3599); screenshot and UI dump confirmed centred black text on white: **Tuesday, December 22** and **3 of 4 habits done: 75.0**.
  - Confirmed today's Flutter app (`com.habitspen.app`) stays installed and untouched beside it.
- **Not run:** backend, web, and Flutter test suites (`frontends/mobile/`, `frontends/browser/`, and `backend/` were not edited).

## 5. Owner actions

1. Commit and merge branch `feat/kotlin-a3-scoring` with the PowerShell commands at the end of the report.
2. Start the next session with the A4 line from [docs/plans/kotlin-android-rebuild/README.md](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Slice A3 only: `:core:domain` packages `scoring` and `limits` (`Limits.kt` constants), all 7 required unit test suites (`ScoringCasesTest`, `StreakTableTest`, `ShortenScheduleTest`, `PerfectRunTest`, `TileStreakTest`, `DayNumbersTest`, `LimitsMatchServerTest`), Kover 90/85 floor for `:core:domain` in `build-logic`, `:app` second preview line computed on-device via `dayView`, refreshed lockfiles and test-count ratchet, and synchronized docs. Routines, Groups, and limit-check functions wait for slice A4. No changes to `frontends/mobile/`, `frontends/browser/`, `backend/`, `shared/`, existing ADRs, or `GLOSSARY.md`.

## 7. Follow-up

- Next slice: **A4** (`:core:domain` packages `routine`, `groups`, and limit checks / `nextPosition` / `nextStamp` / `clampTypedText`).

## 8. Files changed

- **New under `frontends/android/core/domain/`:** `build.gradle.kts`, `gradle.lockfile`, `limits/Limits.kt`, `scoring/DayNumbers.kt`, `scoring/HabitLog.kt`, `scoring/Plan.kt`, `scoring/ScoringTypes.kt`, `scoring/Scoring.kt`, `scoring/ScheduleChanges.kt`, `scoring/StreakTable.kt`, and 7 test files (`limits/LimitsMatchServerTest.kt`, `scoring/ScoringCasesTest.kt`, `scoring/StreakTableTest.kt`, `scoring/ShortenScheduleTest.kt`, `scoring/PerfectRunTest.kt`, `scoring/TileStreakTest.kt`, `scoring/DayNumbersTest.kt`).
- **Modified under `frontends/android/`:** `AGENTS.md`, `settings.gradle.kts`, `config/test-counts.properties`, `app/build.gradle.kts`, `app/src/main/kotlin/com/habitspen/app/MainActivity.kt`, `build-logic/convention/src/main/kotlin/com/habitspen/buildlogic/CoverageFloors.kt`, `build-logic/convention/src/test/kotlin/com/habitspen/buildlogic/CoverageFloorsTest.kt`, `core/model/gradle.lockfile`, `core/testing/gradle.lockfile`.
- **Modified docs:** `AGENTS.md`, `docs/architecture/testing.md`, `docs/plans/kotlin-android-rebuild/README.md`.
- **New work log:** `docs/logs/work/2026-12/2026-12-22-kotlin-a3-scoring.md`.
