# Kotlin rebuild: Stage A, slice A1 — project, checks, and hello app

## 1. Branch, date and status

Branch `feat/kotlin-a1-project`, 22 December 2026. Done: Stage A, part BUILD, slice A1 (verified on Samsung Galaxy A15; Samsung Galaxy A01 check still to do because another agent was using the A01).

## 2. Owner decisions

None needed, none taken. Follows existing decisions K10, K11, C20, ADR 0001 rules 1–3, and the Stage A plan (`stage-a.md`, `stage-a-setup.md`, `02`, `02b`).

## 3. What the app does now

- **Habits Pen (new)** (`com.habitspen.app.next`, version `5.0.0`, versionCode `5000000`) is a native Kotlin + Jetpack Compose Android app that installs beside today's Flutter app (`com.habitspen.app`) using the same launcher icon and never touches today's app or its data.
- Opening it shows a plain white screen with one centred black line: **Hello from Habits Pen (new)**. No Material library is bundled; the shrunk `arm64-v8a` `preview` APK is **676.7 KB** (multi-ABI `preview` APK: **706.1 KB**).
- All Stage A slice A1 automated gates are active in `frontends/android/` and in GitHub CI (`Kotlin app checks`, non-blocking per C20): compiler warnings as errors (G1), ktlint formatting via detekt (G2), type-aware detekt rules including F28 (G3), Android Lint + custom project checks HP04, HP08, HP09 (G4), module dependency allowlist and banned-dependency checks (G5), unit tests and the test-count ratchet (G7), build hygiene, strict dependency locking, SHA-256 checksums including cross-OS `aapt2`, and Trivy scanning over shipped runtime libraries (G8/G9).

## 4. What was checked

- **Full Kotlin check & preview build** (`.\gradlew.bat check :app:assemblePreview --console=plain` with strict locks, SHA-256 verification, and configuration cache): **passed** (23 unit tests: 15 in `build-logic:convention`, 8 in `:tooling:lint-rules`; 0 warnings, 0 Lint/detekt issues).
- **Trivy vulnerability scan** (`bash scripts/scan_vulnerabilities.sh --android`): **0 vulnerabilities** (`android:releaseRuntimeClasspath: clean`).
- **Workflow & shell lint** (`actionlint` 1.7.12 and `shellcheck` v0.11.0 via pinned Docker images): **passed** with zero warnings on `.github/workflows/ci.yml` and `scripts/scan_vulnerabilities.sh`.
- **Gate violation proofs** (each introduced once, verified red with exit code 1, then undone):
  1. **`!!` (F01 / detekt `UnsafeCallOnNullableType`):** `MainActivity.kt:25:46 Calling !! on a nullable type will throw a NullPointerException at runtime in case the value is null. It should be avoided. [UnsafeCallOnNullableType]`
  2. **Bad formatting (G2 / ktlint):** `MainActivity.kt:23:24 Unexpected spacing after "(" [SpacingAroundParens]` and `[NoMultipleSpaces]`
  3. **`text.trim()` (F28 / type-aware `detektDebug`):** `MainActivity.kt:39:55 The method kotlin.text.trim has been forbidden: F28: use :core:model trimWhiteSpace() instead of Kotlin trim(). [ForbiddenMethodCall]`
  4. **`class DayHelper` (HP04 / custom Lint):** `MainActivity.kt:45: Error: Type DayHelper uses forbidden suffix Helper; name it for what it is (02b F10 / HP04) [HpForbiddenTypeName from com.habitspen.tooling.lintrules]`
  5. **`testImplementation("io.mockk:mockk:1.13.12")` (F18 / G5 `BannedDependencies`):** `Banned dependency io.mockk:mockk in testImplementation: fakes only, no mocking libraries (02b F18, 02 §6)`
  6. **Hardcoded version in `app/build.gradle.kts` (G8 `checkNoHardcodedVersions`):** `Build hygiene check failed (02b G8): app\build.gradle.kts:14: hardcoded version coordinate (use libs.* catalog, 02b G8)`
  7. **Deleted test in `ForbiddenTypeNameDetectorTest.kt` (F17 / G7 test-count ratchet):** `Test-count ratchet failed (02b G7 / F17): :tooling:lint-rules: ran 7 test(s), below recorded floor 8`
- **Samsung Galaxy A15 (`RF8WC04AAZY`):** ran `frontends/android/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`, installed `5.0.0` (`arm64-v8a` `preview`, 676.7 KB) beside `com.habitspen.app`, verified clean launch (`PID 22710`), captured and inspected screenshot showing centred black text **Hello from Habits Pen (new)** on a white screen, and confirmed today's Flutter app (`com.habitspen.app`) still launches untouched (`PID 23117`).
- **Samsung Galaxy A01 (`R9PN108PDGJ`):** **check is still to do.** Another agent was using the A01 during this session, so the A01 was never touched.
- **Not run:** backend, web, and Flutter test suites (`frontends/mobile/`, `frontends/browser/`, and `backend/` were not edited).

## 5. Owner actions

1. Commit and merge branch `feat/kotlin-a1-project` with the PowerShell commands at the end of the report.
2. When the Samsung A01 is free, run `powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial R9PN108PDGJ` to verify the 32-bit (`armeabi-v7a`) preview build on the A01.
3. Start the next session with the A2 line from [docs/plans/kotlin-android-rebuild/README.md](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Slice A1 only: the Gradle 9.7.0 build under `frontends/android/`, `build-logic` convention plugins and tests, `:tooling:lint-rules` (HP04, HP08, HP09 + tests), minimal `:app`, lockfiles and SHA-256 verification metadata, phone install script, GitHub CI `android` job, Dependabot `gradle` entry, Trivy `--android` mode, `.gitignore`/`.gitattributes`, and updated docs. No changes to `frontends/mobile/`, `frontends/browser/`, `backend/`, existing ADRs, glossary, or scoring rules.

Implementation notes for later slices:
- Gradle 9 rejects enabling `failOnNonReproducibleResolution()` together with `dependencyLocking`, so dynamic versions (`+`, ranges, `latest.*`, `-SNAPSHOT`) are rejected explicitly in `HabitspenQualityPlugin` and `CheckNoHardcodedVersionsTask` (scanning both `*.gradle.kts` and `gradle/libs.versions.toml`).
- `install_phone_build.ps1` verifies single-ABI `libandroidx.graphics.path.so` now and automatically adds the `libsqliteJni.so` check once `core/database/` is created in slice A5.
- `app_name` overrides use per-build-type `strings.xml` (`src/debug` and `src/preview`) rather than `resValue`, avoiding AGP 9's disabled `resValues` feature and override warnings.

## 7. Follow-up

- **Samsung A01 (`R9PN108PDGJ`) check is still to do** (verify 32-bit `armeabi-v7a` `preview` install and launch once the A01 is free).
- Next slice: **A2** (`:core:model` records, days, text helpers, `DateText`, and `:core:testing` `SharedFiles`/`MutableClock`).
- First GitHub CI run will verify SDK Platform 37.1 auto-install and cross-OS `aapt2` checksums on `ubuntu-latest`.

## 8. Files changed

- **New under `frontends/android/`:** `AGENTS.md`, `CLAUDE.md`, `.editorconfig`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `gradle/gradle-daemon-jvm.properties`, `gradle/libs.versions.toml`, `gradle/verification-metadata.xml`, `settings-gradle.lockfile`, `config/detekt/{detekt,detekt-main,detekt-core}.yml`, `config/test-counts.properties`, `build-logic/` (5 plugins, `ModuleRules`, `BannedDependencies`, `VersionCode`, 3 test classes), `tooling/lint-rules/` (`HabitsLintRegistry`, HP04/HP08/HP09 detectors, 3 test classes, `gradle.lockfile`), `app/` (`HabitsApplication`, `AppGraph`, `MainActivity`, manifests, `data_extraction_rules.xml`, debug `network_security_config.xml`, copied launcher icons, `proguard-rules.pro`, `gradle.lockfile`), `tool/install_phone_build.ps1`.
- **Modified:** `.gitignore`, `.gitattributes`, `.github/workflows/ci.yml`, `.github/dependabot.yml`, `scripts/scan_vulnerabilities.sh`, `AGENTS.md`, `docs/README.md`, `docs/architecture/testing.md`, `docs/plans/kotlin-android-rebuild/README.md`.
- **New work log:** `docs/logs/work/2026-12/2026-12-22-kotlin-a1-project.md`.
