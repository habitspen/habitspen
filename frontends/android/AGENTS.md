# Android App (Kotlin): Notes for Agents

Native Kotlin + Jetpack Compose rebuild of **Habits Pen**, built beside the Flutter app (`frontends/mobile/`, read-only reference). Until Stage F, `debug` and `preview` builds install as **Habits Pen (new)** (`com.habitspen.app.next`) and never touch today's app or its data.

## Where the Rules Live

- **Playbook & stages:** [../../docs/plans/kotlin-android-rebuild/README.md](../../docs/plans/kotlin-android-rebuild/README.md)
- **System architecture & module allowlist:** [../../docs/plans/kotlin-android-rebuild/02-system-architecture.md](../../docs/plans/kotlin-android-rebuild/02-system-architecture.md)
- **Coding standards & automated gates:** [../../docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md](../../docs/plans/kotlin-android-rebuild/02b-coding-standards-and-slop-ban.md)
- **Current stage plan:** [stage-b.md](../../docs/plans/kotlin-android-rebuild/stage-b.md) (look, frame, slices) and [stage-b-screens.md](../../docs/plans/kotlin-android-rebuild/stage-b-screens.md) (each screen)
- **Stage A's plan and the project's setup:** [stage-a.md](../../docs/plans/kotlin-android-rebuild/stage-a.md), [stage-a-setup.md](../../docs/plans/kotlin-android-rebuild/stage-a-setup.md)
- **Stage A verification and regression tests** [stage-a-check.md](../../docs/plans/kotlin-android-rebuild/stage-a-check.md)

## Modules (Stage A, Slices A1–A7)

| Module | Kind | Purpose |
|---|---|---|
| `build-logic/` | Included build | Convention plugins (`habitspen.*`), `ModuleRules`, `BannedDependencies`, `CoverageFloors`, `VersionCode`, root G7/G8 checks |
| `:tooling:lint-rules` | JVM | Custom Android Lint checks (HP04, HP05, HP06, HP08, HP09, HP10, HP11, HP13, HP14) and their unit tests |
| `:core:model` | JVM | Pure records, IDs, colour/icon keys, `WeekdayMask`, days & `SystemZoneClock`, `DateText`, Dart-compatible text rules, journal tags, 24 built-in prompts |
| `:core:domain` | JVM | Pure scoring engine (`Plan`, `HabitLog`, `StreakTable`, scores, streaks, rates, perfect runs, schedule shortening), routine timeline & Current rules, Groups rules/reorder/joins, and server-matched limits, checks, stamps, positions & typing caps |
| `:core:database` | JVM | Bundled SQLite `HabitsDb` (writer + reader connections, WAL, open inspection & `OpenProblem`), schema v1 & Flutter's SQL (`*Sql`, `*Row`, mappers), `WriteGate`, `WriteTx`, `ChangeSet`, `MetaKey` |
| `:core:data` | JVM | Single-writer `HabitStore`, `StoreState`, immutable `Snapshot` with copy-on-write patching, bounded LRU `Figures` cache (`trimMemory`), `WriteResult`, `NewHabit`, `WipeReason`, guest start & wipe maintenance |
| `:core:testing` | JVM (test-only) | `SharedFiles` (`shared/` & `backend/app/` reader), `MutableClock`, and `TempHabitsDb` |
| `:app` | Android app | `HabitsApplication` (`onTrimMemory`, StrictMode), `AppGraph`, `MainActivity` (`core-splashscreen`), `CannotOpenScreen` (`04 §5.3`), Stage A `TrialScreen` & `TrialViewModel`, launcher icons, `debug` / `preview` / `release` variants |

## Commands (From `frontends/android/`)

Set Java in PowerShell first if needed: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`.

```powershell
# 1. Full quality gate (format, type-aware detekt, Lint, unit tests, ratchet, locks, checksums)
.\gradlew.bat check

# 2. Auto-fix Kotlin formatting (ktlint via detekt)
.\gradlew.bat detekt --auto-correct

# 3. Refresh dependency locks and SHA-256 checksums after changing gradle/libs.versions.toml
.\gradlew.bat resolveAllDependencies check :app:assemblePreview --write-locks --write-verification-metadata sha256 --no-configuration-cache

# 4. Build and install Habits Pen (new) on a connected test phone
powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 -Serial <serial>
```
