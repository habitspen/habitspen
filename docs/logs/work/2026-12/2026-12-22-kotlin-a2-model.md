# Kotlin rebuild: Stage A, slice A2 — records, days, text rules, and DateText

## 1. Branch, date and status

Branch `feat/kotlin-a2-model`, 22 December 2026. Done: Stage A, part BUILD, slice A2 (verified on Samsung Galaxy A15; Samsung Galaxy A01 check is still to do because another agent was using the A01).

## 2. Owner decisions

None needed, none taken. Follows existing decisions K10, K11, ADR 0006, and the Stage A plan (`stage-a.md`, `02b`, `03`).

## 3. What the app does now

- **Habits Pen (new)** (`com.habitspen.app.next`, version `5.0.0`) now displays today's date formatted with the new `:core:model` formatter (`weekdayMonthDay`), for example **Tuesday, December 22**, read through `SystemZoneClock` in `AppGraph`.
- When the phone's date is changed in Android Settings and the app is resumed or reopened, the displayed date updates immediately to the new date (for example **Friday, January 1**), and returns to today's date once automatic date and time is turned back on.
- The pure `:core:model` library now holds all Stage A records (`Habit`, `ScheduleSegment`, `Group`, `Entry`, `DayNote`, `Routine`, `RoutineTime`, `Journal`, `JournalLink`, `JournalEntry`, `JournalPrompt`, `BuiltInPrompt` + `BUILT_IN_PROMPTS`), typed value-class IDs, wire enums, `PaletteColor` (9) and `ColorKey` (24), `IconKey` and `IconSet` (11 sets / 81 habit icons + 20 routine icons), `WeekdayMask`, day bounds & `SystemZoneClock`, all fixed-English `DateText` formatters (SH-13), Dart-compatible text functions (`codePointLength`, `takeCodePoints`, `trimWhiteSpace`, `foldCase`, `groupDigits`, `compareCodePoints`), and journal tag helpers.
- `:core:testing` provides `SharedFiles` (reading `shared/` and `backend/app/` in place via Gradle task inputs) and `MutableClock` for deterministic tests.
- Four more custom Android Lint checks are active in `:tooling:lint-rules` (HP05 interface allowlist, HP06 exposed mutable state and `:core:model` `var` ban, HP11 glossary words, HP13 UTF-16 `.length` against `MAX_*` limits), and Kover enforces the 90% line / 85% branch coverage floor on `:core:model`.

## 4. What was checked

- **Full locked Kotlin check & preview build** (`.\gradlew.bat check :app:assemblePreview --console=plain` with strict locks, SHA-256 verification, and configuration cache): **passed** (69 unit tests: 33 in `:core:model`, 3 in `:core:testing`, 16 in `:tooling:lint-rules`, 17 in `build-logic:convention`; 0 warnings, 0 Lint/detekt issues).
- **Kover coverage on `:core:model`** (`.\gradlew.bat :core:model:koverLog` + `:core:model:koverVerify`): **98.50% line coverage**, passing the 90% line / 85% branch floors.
- **Trivy vulnerability scan** (`bash scripts/scan_vulnerabilities.sh --android`): **0 vulnerabilities** (`android:releaseRuntimeClasspath: clean`).
- **Samsung Galaxy A15 (`RF8WC04AAZY`):**
  - Built and installed `5.0.0` (`arm64-v8a` `preview`, **676.3 KB**) via `frontends/android/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`.
  - Captured and inspected screenshot showing centred black text **Tuesday, December 22** on white.
  - Changed the A15's date in Android Date & Time settings to **January 1, 2027**, confirmed **Habits Pen (new)** immediately showed **Friday, January 1** on resume and after force-stop + cold reopen (verified by screenshot and UI dump).
  - Restored automatic date and time (`is_auto_detection_enabled: true`, `auto_time: 1`, `Tue Dec 22 PKT 2026`), reopened **Habits Pen (new)**, and confirmed it displayed **Tuesday, December 22** again.
  - Confirmed today's Flutter app (`com.habitspen.app`) still launches untouched beside it.
- **Samsung Galaxy A01 (`R9PN108PDGJ`):** **check is still to do.** Another agent was using the A01 during this session, so the A01 was never touched.
- **Not run:** backend, web, and Flutter test suites (`frontends/mobile/`, `frontends/browser/`, and `backend/` were not edited).

## 5. Owner actions

1. Commit and merge branch `feat/kotlin-a2-model` with the PowerShell commands at the end of the report.
2. When the Samsung A01 is free, run `powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial R9PN108PDGJ` to verify the 32-bit (`armeabi-v7a`) preview build on the A01.
3. Start the next session with the A3 line from [docs/plans/kotlin-android-rebuild/README.md](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Slice A2 only: `:core:model`, `:core:testing` (`SharedFiles`, `MutableClock`), four Lint checks (HP05, HP06, HP11, HP13) + unit tests, Kover coverage floor configuration in `build-logic` (`CoverageFloors`), `ModuleRulesTest` updates, `:app` date screen using `SystemZoneClock` + `weekdayMonthDay`, refreshed lockfiles/checksums/test-count ratchet, and doc updates. `StoredSession` is intentionally left for Stage E. No changes to `frontends/mobile/`, `frontends/browser/`, `backend/`, existing ADRs, glossary, or scoring rules.

## 7. Follow-up

- **Samsung A01 (`R9PN108PDGJ`) check is still to do** (verify 32-bit `armeabi-v7a` `preview` install and launch once the A01 is free).
- Next slice: **A3** (`:core:domain` scoring engine and `Limits.kt`, validated against all 112 cases in `shared/scoring-cases.json`).

## 8. Files changed

- **New under `frontends/android/core/model/`:** `build.gradle.kts`, `gradle.lockfile`, `Ids.kt`, `Enums.kt`, `ColorKey.kt`, `IconKey.kt`, `WeekdayMask.kt`, `Days.kt`, `DateText.kt`, `Text.kt`, `Habit.kt`, `Routine.kt`, `Journal.kt`, `Tags.kt`, `BuiltInPrompt.kt`, and 8 test files (`ColorKeyTest.kt`, `IconKeyTest.kt`, `BuiltInPromptsTest.kt`, `WireDefaultsTest.kt`, `TextTest.kt`, `TagsTest.kt`, `DaysTest.kt`, `DateTextTest.kt`).
- **New under `frontends/android/core/testing/`:** `build.gradle.kts`, `gradle.lockfile`, `SharedFiles.kt`, `MutableClock.kt`, `TestingUtilitiesTest.kt`.
- **New under `frontends/android/build-logic/`:** `CoverageFloors.kt`, `CoverageFloorsTest.kt`.
- **New under `frontends/android/tooling/lint-rules/`:** `LintPaths.kt`, `InterfaceAllowlistDetector.kt`, `ExposedMutableStateDetector.kt`, `GlossaryWordsDetector.kt`, `CodePointLengthDetector.kt`, and 4 test files (`InterfaceAllowlistDetectorTest.kt`, `ExposedMutableStateDetectorTest.kt`, `GlossaryWordsDetectorTest.kt`, `CodePointLengthDetectorTest.kt`).
- **Modified under `frontends/android/`:** `AGENTS.md`, `settings.gradle.kts`, `settings-gradle.lockfile`, `gradle/libs.versions.toml`, `config/test-counts.properties`, `app/build.gradle.kts`, `app/gradle.lockfile`, `app/src/main/kotlin/com/habitspen/app/AppGraph.kt`, `app/src/main/kotlin/com/habitspen/app/MainActivity.kt`, `app/src/main/res/values/strings.xml`, `build-logic/convention/src/main/kotlin/com/habitspen/buildlogic/HabitspenJvmLibraryPlugin.kt`, `build-logic/convention/src/test/kotlin/com/habitspen/buildlogic/ModuleRulesTest.kt`, `tooling/lint-rules/gradle.lockfile`, `tooling/lint-rules/src/main/kotlin/com/habitspen/tooling/lintrules/FileLengthDetector.kt`, `tooling/lint-rules/src/main/kotlin/com/habitspen/tooling/lintrules/HabitsLintRegistry.kt`.
- **Modified docs:** `AGENTS.md`, `docs/architecture/testing.md`, `docs/plans/kotlin-android-rebuild/README.md`.
- **New work log:** `docs/logs/work/2026-12/2026-12-22-kotlin-a2-model.md`.
