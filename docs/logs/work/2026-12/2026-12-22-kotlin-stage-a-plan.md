# Kotlin rebuild: Stage A planned in seven slices

## 1. Branch, date and status

Branch `docs/kotlin-stage-a`, 22 December 2026, after the [playbook](2026-12-22-kotlin-fresh-start-and-stages.md). Done: Stage A, part PLAN. No Kotlin code exists yet.

## 2. Owner decisions

None needed, none taken. One choice told, to object to: **C20**, the new app's check on GitHub doesn't hold back the website until Stage F.

## 3. What the app does now

Nothing changed in the Android app, the website or the server. What can be done now: paste the line for slice A1.

- **[stage-a.md](../../../plans/kotlin-android-rebuild/stage-a.md):** seven slices, from an app that says hello (A1) to a test screen where a habit is added, ticked and found again after a restart (A7). Each has what to read, its files, its tests and what the phone shows. It also settles what was open: the functions of `HabitStore`, dates as text, which check starts when, and which test proves which parity row and audit answer.
- **[stage-a-setup.md](../../../plans/kotlin-android-rebuild/stage-a-setup.md):** exact versions, the Gradle project, detekt and Lint settings, locking, the phone script, the CI job.
- **[ADR 0015](../../../plans/kotlin-android-rebuild/adr/0015-database-module-is-plain-jvm.md):** the database module is a plain Kotlin/JVM library. ADR 0002 and 0007 are unchanged.
- **Corrected in older documents:** the write gate belongs to `:core:database` everywhere, and the next snapshot is built before `COMMIT`; `compileSdk` 37.1 instead of 37; `MAX_SCHEDULE_SEGMENTS` declared once; lower memory limits for builds; the vulnerability scan covers what reaches the phone; only one connection writes, with the reason.

## 4. What was checked

- **The versions together,** in a throwaway project outside the repository: format, detekt, Lint, 5 tests, coverage and the shrunk app pass with locks and checksums enforced. The table is in [stage-a-setup.md §9](../../../plans/kotlin-android-rebuild/stage-a-setup.md#9-what-was-tried-on-22-dec-2026).
- **What the trial found, each now in the plan:** Compose 1.13.1 needs SDK 37.1; plain `detekt` misses bans that need types; the checksum file misses the resource compiler for GitHub's Linux machines; lock files are saved only by a build that passes, and Lint's own entries only when `check` runs along; 41 known vulnerabilities sit in Google's and detekt's build tools, 0 in what the app ships.
- **SQLite 3.50.1** (inside `androidx.sqlite` 2.7.1) has the WAL-reset bug, by SQLite's own page. The design can't trigger it: one connection does all writing. That rule is now written down with its reason.
- **Facts from Flutter** (date texts, guest start, adding and ticking a habit, main journal) compared with their source lines; the counts of the shared cases (112, 9 and 11) counted.
- Every link and heading link in the changed plan documents resolves; every file is under 400 lines; `git diff --check` is clean.
- **Not run:** the test suites of the apps and the server, because only documents changed.
- **Not proven:** the app on a phone (none was connected) and the CI job on GitHub. Slice A1 does both.

## 5. Owner actions

Commit and merge with the commands in the report. Connect a test phone, then paste the line for slice A1 from the [README](../../../plans/kotlin-android-rebuild/README.md#3-how-one-stage-runs).

## 6. Scope

Plan documents, one new ADR, index pages, one tracker line. No code, no change to existing ADRs, the glossary or the scoring rules. The trial downloaded Gradle 9.7.0 and libraries into `~/.gradle`, where slice A1 uses them again.

## 7. Follow-up

- When `androidx.sqlite` 2.8.0 is stable, take it and ask for its SQLite version again.
- Kotlin 2.5 waits until Google's table for R8 names it.
- Still open from before: the three questions in section 7 of the [last log](2026-12-22-kotlin-fresh-start-and-stages.md#7-follow-up).

## 8. Files changed

- New in `docs/plans/kotlin-android-rebuild/`: `stage-a.md`, `stage-a-setup.md`, `adr/0015-database-module-is-plain-jvm.md`; this log.
- Revised there: `README.md`, `01`, `02`, `02b`, `03`, `03b`, `04`, `04c`.
- `docs/README.md`, `docs/plans/README.md`, `docs/trackers/decisions-ui-and-product.md`.
