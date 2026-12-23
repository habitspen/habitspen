# Stage A: The Project, Its Checks, the Phone Script and CI

Written 22 Dec 2026 · status: **built and checked** ([results](stage-a-check.md)) · for slice A1 of [stage-a.md](stage-a.md). The shape of the build is in [02 §7](02-system-architecture.md#7-build-system) and the rules in [02b](02b-coding-standards-and-slop-ban.md); this file adds the exact versions and what a trial on this PC taught us. The trial was a throwaway project outside the repository; [§9](#9-what-was-tried-on-22-dec-2026) says what ran and what didn't.

---

## 1. Versions

Looked up on 22 Dec 2026 at Google's Maven repository, Maven Central and services.gradle.org. Every one is a stable release except detekt (exception X1).

| What | Version | Note |
|---|---|---|
| Gradle | **9.7.0** | `distributionSha256Sum=84fbba45c7f4c64abc77460e1c00f541e9f960e3c7ed2538f1ede19eacd873ae` |
| Kotlin, its Compose and serialization plugins | **2.4.21** | |
| Android Gradle Plugin | **9.3.1** | Lint's libraries are `32.3.1`: always the plugin's number + 23 |
| Android SDK | platform **37.1**, build tools **36.0.0** | `compileSdk { version = release(37) { minorApiLevel = 1 } }` |
| JDK | **21** to build, bytecode **17** | |
| detekt and its ktlint wrapper (`dev.detekt`) | **2.0.0-alpha.7** | |
| Kover | **0.9.11** | |
| Compose BOM | **2026.12.00** | brings Compose 1.13.1 |
| `androidx.sqlite` | **2.7.1** | its SQLite is 3.50.1 (asked with `SELECT sqlite_version()`). A rare bug that damages files, fixed in 3.51.3, can't happen here because one connection does all the writing ([04 §2](04-persistence-and-upgrade.md#2-the-file-and-its-connections)). Take 2.8.0 when it is stable and ask for the version again |
| activity-compose · lifecycle · core-splashscreen | **1.13.1** · **2.11.1** · **1.2.0** | |
| kotlinx-coroutines · kotlinx-serialization-json | **1.11.0** · **1.13.0** | in Stage A, serialization is for tests only |
| JUnit | **6.1.3** | Jupiter through its BOM; `junit:junit` 4.13.2 only in `:tooling:lint-rules`, whose test library needs it |

**Why not the newest Kotlin, Gradle and Android plugin.** Three tables have to agree. Kotlin 2.4.21's Gradle plugin names Gradle up to 9.7.0 and the Android plugin up to 9.3.1 as fully supported. Google's table for R8, which shrinks the release app, ends at Kotlin 2.4. detekt alpha.7 is built for Kotlin 2.4. With Kotlin 2.5.0 (2 Dec 2026) R8's support isn't documented yet, and the newest Android plugin (9.5.3) and Gradle (9.9.4) are outside every Kotlin version's range. The step to 2.5 is one of the monthly updates, once R8's table names it. Sources: [Kotlin](https://kotlinlang.org/docs/gradle-configure-project.html), [Android plugin](https://developer.android.com/build/releases/about-agp), [R8](https://developer.android.com/build/kotlin-support), [detekt](https://github.com/detekt/detekt/releases).

**The catalog holds only what a slice uses.** Robolectric comes in Stage B ([versions](stage-b.md#2-modules-libraries-and-checks-that-arrive)), OkHttp in Stage E, each looked up again on its day.

---

## 2. The Gradle Project

The files of [02 §7.2](02-system-architecture.md#72-root-build-files) with these additions.

- **`settings.gradle.kts`:** includes only the modules that exist ([stage-a.md §2.1](stage-a.md#21-modules-from-the-start)). `build-logic/settings.gradle.kts` reads the same catalog with `from(files("../gradle/libs.versions.toml"))`.
- **`gradle.properties`:** `org.gradle.jvmargs=-Xmx2g`, `kotlin.daemon.jvmargs=-Xmx1g`, `org.gradle.workers.max=3`. The trial built the shrunk app with less than that while this PC had 2–3 GB free; the 4 GB and 2 GB written in 02 before would have pushed it into swapping. Raise them when a build runs out of memory, not before.
- **`gradle/gradle-daemon-jvm.properties`:** `toolchainVersion=21`. The Java that *starts* Gradle may be another one: in the trial Android Studio's Java 25 started it, and Gradle ran the build itself on the JDK 21 in `~/.gradle/jdks`. A PC without a JDK 21 needs one installed first.
- **`local.properties`** (git-ignored) holds `sdk.dir`; without it Gradle needs `ANDROID_HOME`, which isn't set on this PC. The phone script writes the file when it is missing.
- **ABIs:** `ndk.abiFilters` = the three of [01 §3](01-charter-and-parity.md#3-device-support-targets), or the one in `-Phabitspen.abi=…` for a phone build. Set in `habitspen.android.application`, never in `app/build.gradle.kts`: Lint reads that file as text, can't work the expression out and reports `ChromeOsAbiSupport` although all three are there.
- **`.gitignore`** gains `frontends/android/**/build/`, `frontends/android/.gradle/`, `frontends/android/.kotlin/`, `frontends/android/build-logic/.gradle/`, `frontends/android/build-logic/.kotlin/`, `frontends/android/local.properties`, `frontends/android/key.properties`. **`.gitattributes`** gains `frontends/android/gradlew text eol=lf`.
- **The wrapper files** are made with `gradle wrapper --gradle-version 9.7.0 --gradle-distribution-sha256-sum …` from a Gradle already in `~/.gradle/wrapper/dists`, never downloaded by hand.

---

## 3. Convention Plugins in Stage A

`habitspen.jvm.library`, `habitspen.android.application`, `habitspen.android.compose` and `habitspen.quality`. The other four of [02 §7.3](02-system-architecture.md#73-convention-plugins-build-logicconvention) come with the first module that needs them.

- **Bytecode 17 while running on 21:** set `jvmTarget` 17 and `-Xjdk-release=17` for Kotlin **and** `sourceCompatibility` / `targetCompatibility` 17 for Java, or Gradle stops because the two differ.
- **Warnings are errors, also in tests.** `advanceUntilIdle` and its neighbours need an opt-in, which would mean an `@OptIn` with a reason in every coroutine test (F16). `habitspen.jvm.library` sets `optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")` for the test compilation, and only in modules that have `kotlinx-coroutines-test`: in one without it (`:core:model`) the compiler reports *Opt-in requirement marker … is unresolved*, which is an error here.
- **`habitspen.quality`** also declares the shared files as inputs of every test task and sets the two system properties of [stage-a.md §2.7](stage-a.md#27-reading-the-shared-files). Test tasks: `maxParallelForks = 1`, `maxHeapSize = "512m"`.
- **JVM modules get Lint** from the plugin `com.android.lint`; `lintChecks(projects.tooling.lintRules)` works in them as in Android modules, but `:tooling:lint-rules` itself must not depend on it.
- **In our own Lint checks** a declaration's name comes from `node.javaPsi.name`; reading it from the UAST node directly fails Lint's own check `UElementAsPsi`.
- **Turned off in Lint,** because the monthly update does it: `GradleDependency`, `NewerVersionAvailable`, `AndroidGradlePluginVersion`. A network look-up that can turn an unchanged project red isn't a check of our code.

---

## 4. detekt and ktlint

All rule names of [02b §2 and §6](02b-coding-standards-and-slop-ban.md#2-forbidden-patterns) exist in 2.0.0-alpha.7 (compared with its default file). **These are off by default and must be switched on,** or the ban they stand for doesn't exist:

`GlobalCoroutineUsage`, `SuspendFunSwallowedCancellation`, `ForbiddenImport`, `ForbiddenMethodCall`, `ForbiddenSuppress`, `ForbiddenAnnotation`, `LateinitUsage`, `ElseCaseInsteadOfExhaustiveWhen`, `DataClassShouldBeImmutable`, `CognitiveComplexMethod`, `UndocumentedPublicClass`, `UndocumentedPublicFunction`, `UndocumentedPublicProperty`.

- **Several exclude tests by default** (`UnsafeCallOnNullableType`, `TooGenericExceptionCaught`, `LateinitUsage`, `TooManyFunctions`, `MagicNumber`, the `Undocumented…` ones). F01 and F20 hold in tests too, so those two get `excludes: []`; for the others the default stays.
- **Setting names in this version:** `allowedLines`, `allowedComplexity`, `allowedDepth`, `allowedConditions`, `allowedFunctionsPerFile`, `allowedFunctionsPerClass`, `allowedFunctionParameters`, `allowedConstructorParameters`. "Allowed 60" means 60 passes and 61 fails.
- **`config.validation: true`** stays on: a misspelt rule name fails instead of being ignored.
- **Composables** are functions with capital names: `FunctionNaming: ignoreAnnotated: ['Composable']`, and in `.editorconfig` `ktlint_function_naming_ignore_when_annotated_with = Composable`.
- **`Dispatchers.IO` as a property of `AppGraph`** is an error (`InjectDispatcher`); as the default value of a constructor parameter it passes: `class AppGraph(…, io: CoroutineDispatcher = Dispatchers.IO)`.
- **`check` must run the type-aware tasks** (`detektMain`, `detektTest`, in `:app` one per variant). The plugin only hangs the plain `detekt` task on `check`, and that one doesn't know types. In the trial a banned `text.trim()` **passed** `detekt` and failed `detektMain`: *"The method `kotlin.text.trim` has been forbidden: F28"*. Without this line most of [02b §2](02b-coding-standards-and-slop-ban.md#2-forbidden-patterns) is switched off and nobody notices, so A1 proves it with that very call.

---

## 5. Locking and Checksums

- **The refresh command,** in one line: `./gradlew resolveAllDependencies check :app:assemblePreview --write-locks --write-verification-metadata sha256 --no-configuration-cache`.
  - The task walks every resolvable configuration (`incoming.resolutionResult.root` and a lenient `artifactView`) and is marked as not compatible with the configuration cache.
  - **`check` and `assemblePreview` belong in it.** Lint fills some configurations (`jvmTestCompileClasspathForLint`) only when its own tasks are set up. Without them they are locked as empty, and the next `check` stops with *"Resolved … which is not part of the dependency lock state"*.
  - **It must end green.** Gradle writes the lock files only after a build that succeeds; a red one leaves the old files without saying so.
  - **Start it with an empty Gradle folder,** or the checksums stay incomplete: Gradle leaves out files (mostly `.pom` and `.module`) it has already read into its cache, and doesn't say so. The build then works on that laptop and stops on GitHub with *"Dependency verification failed"* (23 Dec 2026, [log](../../logs/work/2026-12/2026-12-23-kotlin-ci-checksums.md)). In PowerShell, before the command: `$env:GRADLE_USER_HOME="$env:TEMP\gradle-empty"`; afterwards delete that folder and close the window. It downloads everything again.
- **The metadata must also work on GitHub's Linux machines.** The Android plugin fetches its resource compiler `com.android.tools.build:aapt2` by itself, outside every named configuration, and per operating system. Written on Windows alone, the file misses it, and the next build stops with *"One artifact failed verification: aapt2-9.3.1-15703166.pom"*. `resolveAllDependencies` therefore also fetches `aapt2:9.3.1-15703166` with the classifiers `windows`, `linux` and `osx`. The version stands in the catalog beside the Android plugin's and changes with it.
- Sources and Javadoc files are trusted (`<trust file=".*-(sources|javadoc)[.]jar" regex="true"/>`), or Android Studio can't show library code.
- **Vulnerability scan:** in the trial, Trivy over all lock files reported 41 fixable high or critical findings: Netty, Bouncy Castle and Guava, all inside the build tools of Google and detekt, which we can't update and which never reach a phone. Over what the app ships it reported 0. So the scan reads a copy of `app/gradle.lockfile` that keeps only the lines naming `releaseRuntimeClasspath` (the app's list holds the libraries of every module). `scripts/scan_vulnerabilities.sh --android` makes that copy in a temporary folder and scans it alone; the `android` job runs it as its last step, `images` doesn't.

---

## 6. The Phone Script

`frontends/android/tool/install_phone_build.ps1 [-Serial <serial>] [-BuildType preview|debug]`, built like [Flutter's](../../../frontends/mobile/tool/install_phone_build.ps1), whose checks and messages it keeps. In order:

1. **Java:** `$env:JAVA_HOME` if it has `bin\java.exe`; else Android Studio's `C:\Program Files\Android\Android Studio\jbr`; else the newest `%USERPROFILE%\.gradle\jdks\*21*`; else stop and say which of them to install. Set for this run only.
2. **SDK:** write `local.properties` when it is missing, from `ANDROID_HOME` or `%LOCALAPPDATA%\Android\Sdk`.
3. **Phone**, exactly as Flutter's script: start adb first; none, several, unauthorized or offline each have their own message; the chip is read strictly (`arm64-v8a`, `armeabi-v7a`, `x86_64`), never guessed.
4. `.\gradlew.bat :app:assemblePreview "-Phabitspen.abi=<abi>"`.
5. **Look into the APK:** `lib/<abi>/libsqliteJni.so` is there, and no other processor's folder is.
6. `adb install -r`, with Flutter's four explained failures. The app is `com.habitspen.app.next`, so it never replaces today's app or its data.
7. Start `com.habitspen.app.next/com.habitspen.app.MainActivity`, wait two seconds, check that it still runs and that Android's log has no `FATAL EXCEPTION` or `UnsatisfiedLinkError`.

`preview` is signed with laptopA's Android debug key (`~/.android/debug.keystore`), so no key has to be made; laptopB gets a copy of it ([two-laptops.md §8](two-laptops.md#8-setting-up-laptopb)). The A01 has a screen-lock PIN that agents don't have: if it is locked, ask the owner.

---

## 7. The CI Job

Job `android`, name *Kotlin app checks*, in `.github/workflows/ci.yml`, after `mobile`:

```yaml
  android:
    name: Kotlin app checks
    runs-on: ubuntu-latest
    timeout-minutes: 30
    defaults:
      run:
        working-directory: frontends/android
    steps:
      - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
        with:
          persist-credentials: false
      - uses: gradle/actions/wrapper-validation@e8fca55a592a1b6a1217db26eec54c8faaf5aceb # v6.5.0
      - uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0
        with:
          distribution: temurin
          java-version: "21"
      - run: sh ./gradlew check :app:assemblePreview --console=plain
      - run: bash scripts/scan_vulnerabilities.sh --android
        working-directory: .
```

- **`sh ./gradlew`:** a file added on Windows isn't marked executable in git, so plain `./gradlew` fails on Linux with *Permission denied*.
- **No build cache,** like the other jobs. `gradle/actions/setup-gradle` isn't used: its default cache is closed software with its own terms, and we don't need it.
- **The missing SDK platform installs itself** during the build when its licence is accepted. The trial saw that with this PC's licence files; GitHub's machines should behave the same, and the first run shows it.
- **It doesn't hold anything back** (choice C20): `images` doesn't list it in `needs`. Stage F adds it there.
- **Dependabot:** a `gradle` entry for `/frontends/android` in the monthly group, with the same 7-day wait. Major and minor versions of Kotlin, the Android plugin and Gradle are ignored there: §1's tables have to agree first, so an agent raises them on purpose.

---

## 8. What the Repository's Documents Say

Slice A1 adds these once they are true, with the numbers of that day.

**`AGENTS.md`, folder table:**

> | `frontends/android/` | The same app rebuilt in Kotlin, in progress; on the phone **Habits Pen (new)**, `com.habitspen.app.next` | Kotlin 2.4, Jetpack Compose, SQLite. Rules and stages: [docs/plans/kotlin-android-rebuild/](README.md) |

**`AGENTS.md`, quick test commands:**

> | **Kotlin app** (format, rules, lint, unit tests) | `cd frontends/android && ./gradlew check` (PowerShell: `.\gradlew.bat check`; Java: `$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'`) |

**`AGENTS.md`, release rule:** the version bump, `.aab` and `.apk` commands and Play release notes are for changes in `frontends/mobile/`. A Kotlin slice gives the phone script's command instead, until Stage F.

**`docs/architecture/testing.md`, catalog:** one row for `./gradlew check` (what it runs, how many tests, how long), one for the phone script. **CI part:** the `android` job and that it holds nothing back. **`docs/README.md`:** *being planned* → *being built*.

**`frontends/android/AGENTS.md`** (with a `CLAUDE.md` importing it), at most 60 lines: what the folder is, the three commands (`check`, `detekt --auto-correct`, the refresh command of §5), the module list, links to 02, 02b and the current stage file. No rule is written twice.

---

## 9. What Was Tried on 22 Dec 2026

In a throwaway project outside the repository, on this PC, with the versions of §1: three JVM modules (one with the bundled SQLite), a small Compose app, one Lint check of our own, build plugins as in §3.

| Tried | Result |
|---|---|
| `check` and `:app:assemblePreview` together, locks and checksums enforced, Gradle started by Android Studio's Java | passes; 2 min 47 s with part of the work already done |
| Database module as plain JVM: WAL, a second connection, `changes()`, a file on disk | tests pass on the PC |
| The same module as Kotlin Multiplatform | compiles too; gives nothing extra ([ADR 0015](adr/0015-database-module-is-plain-jvm.md)) |
| `compileSdk` 37.0 | fails: Compose 1.13.1 asks for 37.1. With 37.1 it builds |
| Shrunk app for the A01 (`armeabi-v7a`) | 1.9 MB; holds `libsqliteJni.so` (1.25 MB) and `libandroidx.graphics.path.so` (7 KB) |
| A banned `text.trim()` | plain `detekt` lets it pass, `detektMain` stops it |
| `detekt --auto-correct` | puts the layout right in about 10 s |
| Trivy 0.76.2 | all lock files: 41 findings, build tools only. What the app ships: 0 |

**Not tried, so each is a step of its slice:** the app on a phone (none was connected) → A1, and with the database A5. GitHub's Linux machines → the first run of the CI job. A changed shared case making the tests run again → A2 and the CHECK part. The gates G5, G7 and G8, which we write ourselves → A1.
