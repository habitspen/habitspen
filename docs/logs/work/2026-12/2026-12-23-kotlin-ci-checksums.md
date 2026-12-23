# Kotlin job on GitHub repaired, and laptopB tested

## 1. Branch, date and status

Branch `fix/kotlin-dependency-checksums` (from `origin/main`, `fcd6ed4`), 23 December 2026, on laptopB. **Done.** Nothing is committed.

## 2. Owner decisions

- The owner asked to test laptopB and repair the pipeline, and to use Docker for the Linux test.
- Commits from laptopB carry the name and e-mail the owner gave for it (name `hp`), not laptopA's "Habits Pen".
- No product decisions.

## 3. What the app does now

The apps, the website and the server are unchanged. Two things were wrong:

- **GitHub: *Kotlin app checks* was red on every push.** Gradle only accepts files whose checksum is in `gradle/verification-metadata.xml`, and four were missing: `guava-parent-33.4.0-jre.pom`, `junit-bom-5.10.2.module`, `junit-bom-5.11.0-M2.module`, `kotlinx-serialization-bom-1.6.3.pom`. The refresh command leaves out files Gradle has already read into its cache, so a laptop that has built before doesn't notice. The list was written again from an empty cache: 8 files added, none removed or changed.
- **laptopB: two tests in `CrashRecoveryTest` failed at random.** They kill a process in the middle of saving and open its database again. Windows can hold the killed process's `-shm` file for a moment, and SQLite then can't empty it (error 1546, `SQLITE_IOERR_TRUNCATE`). The test now waits for that, on Windows only. What it checks is the same. No app code changed.

The instructions for the refresh command now say to start with an empty Gradle folder.

## 4. What was checked

- **The failure, reproduced** on laptopB with an empty cache: the same four files as on GitHub.
- **The four checksums** against files fetched directly from Maven Central, whose published SHA-1 matched.
- **GitHub's command on Linux** (`check :app:assemblePreview`, Docker, `eclipse-temurin:21-jdk`, fresh clone, empty caches): *BUILD SUCCESSFUL in 20m 15s*, 499 tests, 0 failed. The pictures match on Linux at the present limit of 0.5 %.
- **The same command on laptopB:** *BUILD SUCCESSFUL in 8m 48s*, 499 tests, 0 failed.
- **`CrashRecoveryTest` alone on laptopB:** before, 4 of 5 runs failed. With the final way of waiting, 16 of 16 passed.
- **`scan_vulnerabilities.sh --android`,** the job's last step: clean.

**Not run:** server, web and Flutter tests on laptopB (nothing they test changed; they are green on GitHub for `fcd6ed4`). No phone was connected.

**Not proven:** the job on GitHub itself. The first push shows it.

### laptopB

Intel i5-1135G7 (4 cores), 16 GB memory, 72 GB free. It builds and tests the Kotlin app. Against [two-laptops.md §8](../../../plans/kotlin-android-rebuild/two-laptops.md#8-setting-up-laptopb):

| There | Missing |
|---|---|
| Java 21, Android Studio and SDK (platform 37.1 came with the build), long file paths, Docker, GitHub login with full access, `adb` on the path. Set up the same day: Git name and e-mail, `ANDROID_HOME`, Python 3.14.11 | both test keys (this laptop now has a `debug.keystore` of its own, made by the build: replace it), the owner's own rules and the `cleanup` skill |

For later: Flutter is 3.50.4 (the project uses 3.47.9), and `uv` is missing.

## 5. Owner actions

1. Copy from laptopA on a USB stick, as [two-laptops.md §8](../../../plans/kotlin-android-rebuild/two-laptops.md#8-setting-up-laptopb) says: the two test keys, `CLAUDE.md` and the `cleanup` skill without its `state` folder.

2. Commit and merge, one at a time:

   ```powershell
   git add -A
   git commit -m "fix(ci): record missing kotlin dependency checksums"
   git switch main
   git pull --ff-only
   git merge --no-edit fix/kotlin-dependency-checksums
   git branch -d fix/kotlin-dependency-checksums
   ```

3. Push when ready. Only *Kotlin app checks* is affected, and the server is left alone.

## 6. Scope

One checksum list, one test, two documents and this log. `:core:database` is laptopB's module. No library version, app code, workflow, server or deploy file changed.

## 7. Follow-up

- **The monthly update ([habitspen/habitspen#2](https://github.com/habitspen/habitspen/pull/2)) is red for two reasons of its own.** Sentry 3 no longer knows the setting `include_local_variables`, which `backend/app/errortracking.py` uses to keep private values out of error reports, so its replacement has to be checked with care. The new Android plugin and Gradle need new checksums. It also raises Gradle from 9.7 to 9.9 although `dependabot.yml` means to hold that back. Per the plan it waits for a chat of its own on laptopA.
- **A passing file error can be reported as a damaged database.** In the failing runs the app's own check once answered *Corrupt* where the file was only held for a moment (`classifyDbFailure` in `HabitsDb.kt`). It was only seen on Windows. Worth a look before Stage C builds restore.

## 8. Files changed

- `frontends/android/gradle/verification-metadata.xml`
- `frontends/android/core/database/src/test/kotlin/com/habitspen/core/database/CrashRecoveryTest.kt`
- `frontends/android/AGENTS.md`, `docs/plans/kotlin-android-rebuild/stage-a-setup.md`
- New: this log
