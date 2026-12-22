# Kotlin rebuild: Stage A, slice A4 — routines, Groups, and limit checks

## 1. Branch, date and status

Branch `feat/kotlin-a4-routines-groups-limits`, 22 December 2026. Done: Stage A, part BUILD, slice A4 (verified on both the Samsung Galaxy A15 and Samsung Galaxy A01).

## 2. Owner decisions

None needed, none taken. Follows existing decisions G5–G27, K10, K11, and the Stage A plan (`stage-a.md`, `02`, `02b`, `03`, `03b`). No shared case, server rule, or Flutter file was altered.

## 3. What the app does now

- On screen, **Habits Pen (new)** (`com.habitspen.app.next`, version `5.0.0`) still opens cleanly with today's date and the sample score line from slice A3 (A4 adds pure rules only).
- `:core:domain` now holds the full set of pure business rules for all four packages:
  - **`routine`**: `isFinished`, `StopMark`, `RoutineStop`, `routineTimeline`, `inDayOrder`, `currentRoutineIndex`, `routineDurationMinutes`, `freeColor`, `autoRoutineIcon`, and `resolveRoutineIcon` (multi-routine membership, "Other" stop, overnight durations, and all 20 shared cases from `shared/routine-cases.json`).
  - **`groups`**: `MAX_GROUP_NAME` (40), `MAX_SYNC_GROUP_NAME` (60), `RESERVED_GROUP_NAME` (`"Completed"`), `GroupNameProblem`, `groupNameProblem`, `liveGroupId`, `HabitPart`, `habitParts`, `inParts`, `ReorderLine`, `ReorderResult`, `reorderLines`, `reorderResult`, `movedGroupIds`, canonical comparators (`HABIT_ORDER`, `GROUP_ORDER`, `ROUTINE_ORDER`), and `sameNameJoins` for guest moves.
  - **`limits`**: `WriteProblem`, `LimitRefusal`, `TextField`, `TextProblem`, all write-validation checks in Flutter's exact order (`checkNewHabit`, `checkRestoreHabit`, `checkNewRoutine`, `checkNewGroup`, `checkRenameJournal`, `checkNewJournal`, `checkNewJournalEntry`, `checkEditJournalEntry`, `checkEditPrompt`, `checkNewPrompt`), `nextPosition`, `nextStamp`, and `clampTypedText` (grapheme-safe soft/hard editor caps using `BreakIterator`).
- `DomainPackagesTest` enforces the `02 §4` rule that `groups` and `limits` never depend on `scoring` or `routine`.
- The test-count ratchet records **179** tests in `:core:domain` (**248** total across the Kotlin build).

## 4. What was checked

- **Full locked Kotlin check** (`.\gradlew.bat check --console=plain` with strict locks, SHA-256 verification, and configuration cache): **passed** (248 unit tests: 179 in `:core:domain` [+50 new: 9 timeline + 11 Current shared cases, 7 routine helper tests, 2 membership tests, 7 Group tests, 8 limit/stamp/position tests, 4 typing-cap tests, 2 package-boundary tests], 33 in `:core:model`, 3 in `:core:testing`, 16 in `:tooling:lint-rules`, 17 in `build-logic:convention`; 0 warnings, 0 Lint/detekt issues).
- **Kover coverage on `:core:domain`** (`:core:domain:koverLog` + `:core:domain:koverVerify`): **99.38% line coverage**, passing the 90% line / 85% branch floors.
- **Samsung Galaxy A15 (`RF8WC04AAZY`, 64-bit `arm64-v8a`):**
  - Built and installed `5.0.0` `preview` APK via `frontends/android/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`.
  - Launched cleanly (PID 3848) beside today's Flutter app (`com.habitspen.app`).
- **Samsung Galaxy A01 (`R9PN108PDGJ`, 32-bit `armeabi-v7a`):**
  - Built and installed `5.0.0` `preview` APK via `frontends/android/tool/install_phone_build.ps1 -Serial R9PN108PDGJ`.
  - Launched cleanly (PID 4772) beside today's Flutter app (`com.habitspen.app`).
- **Not run:** backend, web, and Flutter test suites (`frontends/mobile/`, `frontends/browser/`, and `backend/` were not edited); Trivy scan (no dependency or lockfile changes).

## 5. Owner actions

1. Commit and merge branch `feat/kotlin-a4-routines-groups-limits` with the PowerShell commands at the end of the report.
2. Start the next session with the A5 line from [docs/plans/kotlin-android-rebuild/README.md](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Slice A4 only: `:core:domain` packages `routine` and `groups`, plus the limit/text checks, `nextPosition`, `nextStamp`, and `clampTypedText` in `limits`; all six required test suites (`RoutineCasesTest`, `MembershipTest`, `GroupsTest`, `LimitChecksTest`, `ClampTypedTextTest`, `DomainPackagesTest`); updated test-count ratchet; preview build verified on both test phones; synchronized docs and work log. Left out per plan: `planReminders` (Stage D), refusal display strings (Stage B `:core:ui`), and file/server by-operation limits (Stages C and E). No changes to `frontends/mobile/`, `frontends/browser/`, `backend/`, `shared/`, existing ADRs, or `GLOSSARY.md`.

## 7. Follow-up

- Next slice: **A5** (`:core:database` — `HabitsDb`, table SQL/mappers, `Schema`, `OpenDecision`, `OpenProblem`, `WriteGate`, `WriteTx`, `ChangeSet`, `MetaKey`, `TempHabitsDb`, and two lint checks).

## 8. Files changed

- **New under `frontends/android/core/domain/src/main/kotlin/com/habitspen/core/domain/`:** `routine/RoutineRules.kt`, `groups/Groups.kt`, `limits/LimitChecks.kt`, `limits/TypingCaps.kt`.
- **New under `frontends/android/core/domain/src/test/kotlin/com/habitspen/core/domain/`:** `routine/RoutineCasesTest.kt`, `routine/MembershipTest.kt`, `groups/GroupsTest.kt`, `limits/LimitChecksTest.kt`, `limits/ClampTypedTextTest.kt`, `DomainPackagesTest.kt`.
- **Modified under `frontends/android/`:** `AGENTS.md`, `config/test-counts.properties`.
- **Modified docs:** `AGENTS.md`, `docs/architecture/testing.md`, `docs/plans/kotlin-android-rebuild/README.md`.
- **New work log:** `docs/logs/work/2026-12/2026-12-22-kotlin-a4-routines-groups-limits.md`.
