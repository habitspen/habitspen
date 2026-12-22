# Glance may bring Room in for its own use; our code still can't touch it

[02 §6](../02-system-architecture.md#6-tech-stack) chose Jetpack Glance for the widgets and also rejected `androidx.room` in every configuration, transitive ones included. The Gate 1 audit ([H12](../gate-1-audit.md)) suspected that these exclude each other. They do. Google's published package files, read on 22 Dec 2026: `glance-appwidget` 1.2.0 (the newest stable) needs `work-runtime-ktx` 2.7.1, which needs `room-runtime` 2.2.5. Every widget build would have failed.

Numbered with the rebuild plan's ADRs. This record replaces the "no Room anywhere" part of [ADR 0007](0007-sql-ported-from-flutter.md) rule 1 and its last check. Everything ADR 0007 says about `habits.db` stands.

## Decision

1. **The rule protects `habits.db`, not the package list.** No module may declare Room, and no code of ours may use it. Room may be present only because WorkManager needs it, for WorkManager's own file.
2. **Checked on the paths.** Room is rejected in every compile classpath. In a runtime classpath it is allowed only when each path to it goes through `androidx.work`. Room is published with scope `runtime`, so our code can't import it even by mistake. WorkManager itself is declared in `:app` alone, for rule 3.
3. **WorkManager doesn't start with the app.** Its start-up entry (`androidx.work.WorkManagerInitializer`) is removed from the merged manifest, and `HabitsApplication` provides its configuration when a widget first asks.
4. **One WorkManager version**, the newest stable, set by a constraint in the catalog.
5. **What it adds is listed.** WorkManager brings the permissions `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE` (Flutter's app has none of them), and receivers for boot, time and power changes. The manifest allowlist (G9) names each one that stays; the rest are removed.
6. **Glance is proven before it is final.** The widget step starts with a trial: one widget in a release build, with per-ABI download size and cold start measured on the A15 and the A01. If either gate fails, the widgets are built on the platform's `RemoteViews`, which need neither Glance, WorkManager nor Room.

## Considered Options

- **Drop Glance now.** `RemoteViews` would do for two simple widgets, but the cost hasn't been measured. Rule 6 decides with numbers.
- **Exclude Room from the build.** WorkManager would crash when it first opens its file.
- **Lift the ban.** Nothing would stop a second way into `habits.db`.

## Consequences

- Before shrinking, the packages are about 1.2 MB (Glance), 1.5 MB (WorkManager 2.7.1) and 0.6 MB (Room 2.7.0). What is left after R8 is what rule 6 measures.
- People will see no new permission question: all three are granted at install.

## Checks

| Invariant | Check |
|---|---|
| Room is never declared or imported | G5: declared dependencies and compile classpaths |
| Room arrives only through WorkManager | G5 reads the resolved runtime graph and prints the path that breaks the rule |
| No WorkManager work at start-up | G9: `WorkManagerInitializer` absent from the merged manifest; cold-start Macrobenchmark |
| Nothing unlisted reaches the manifest | G9 allowlist |
