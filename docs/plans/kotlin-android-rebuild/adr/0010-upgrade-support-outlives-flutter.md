# The Flutter upgrade code stays when the Flutter app is removed, and each of its steps can be resumed

> **Fully replaced** by [ADR 0014](0014-start-fresh.md).

[ADR 0001](0001-directory-and-cutover.md) plans to remove `frontends/mobile/` about two weeks after `5.0.0` reaches everyone (choice C4), and the exceptions register ended the session reader's exception at the same moment. A phone that was off for a month updates straight from Flutter `4.1.0` to whatever Kotlin version is newest. The Gate 1 audit ([H1, H2, H3, H11](../gate-1-audit.md)) also found upgrade steps that couldn't be repeated safely: a safety copy whose name blocks the next try, and reminders cancelled before their replacements exist.

Numbered with the rebuild plan's ADRs. This record adds to ADR 0001 rules 8–11. Details: [04 §5–§6](../04-persistence-and-upgrade.md#5-opening-and-upgrading).

## Decision

1. **Two lifetimes.** Removing the Flutter app's source needs the owner's approval (C4). Removing upgrade support needs its own owner decision and a new ADR; no date or version ends it.
2. **Upgrade support is:** Flutter's schema steps 2–9, the session reader for `flutter_secure_storage` `11.2.0`, the reminder replacement for `flutter_local_notifications` `23.0.2`, the recognition of unfinished guest moves, and their tests.
3. **The tests stop needing Flutter before Flutter goes.** `FlutterDiffTest` runs Flutter's code from `frontends/mobile`. The change that removes it first freezes that code's output: a database file per version 1–9 with made-up data, its expected dump, and the expected import and export files. The same tests then read the frozen files.
4. **Every release is tested from every starting point,** not only from the release before it.
5. **Safety copies** are written under a temporary name, checked, then renamed. The last good copy of each starting version is kept until a newer good one exists.
6. **Whether a file may be opened for writing is decided on a read-only connection.** A file that is refused is never opened for writing.
7. **Reminders are replaced one by one,** under a marker stored before the first is cancelled. A `JobScheduler` job finishes what the update broadcast can't in its few seconds.

## Considered Options

- **Make people pass through `5.0.x`.** Play offers only the newest version; there is no way to do it.
- **Schedule all new reminders, then cancel all old ones.** No gap, but up to 900 alarms at once, and Android allows an app 500.
- **WorkManager for the job.** It is in the app only because Glance needs it ([ADR 0012](0012-room-only-inside-workmanager.md)). The platform's `JobScheduler` does this one job without it.

## Consequences

- A few hundred lines of upgrade code and some fixture files stay in the repository. They cost no start-up time once `meta.kotlin_upgraded` is set and nothing is left over.
- The exceptions register's X3 no longer ends with C4.

## Checks

| Invariant | Check |
|---|---|
| Any Flutter version → this build | `SkippedVersionTest` in every release's CI: each frozen file opens with the current code |
| Frozen files equal live Flutter output | `FlutterDiffTest` compares them while both exist; removing `frontends/mobile` without them fails the build |
| A copy never blocks a retry | `UpgradeCopyTest`: stopped during the copy, right after it, and in the step after it, twice on one day |
| Reminders survive a stop at any point | `ReminderMoveTest`, and a phone run in which the app is never opened (G10) |
