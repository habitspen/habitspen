# The database module is a plain Kotlin/JVM library, not Kotlin Multiplatform

[ADR 0002](0002-sqlite-persistence-engine.md) rule 2 made `:core:database` Kotlin Multiplatform with an `android` and a `jvm` target, and [ADR 0007](0007-sql-ported-from-flutter.md) rule 1 kept that. There were two reasons: Room, whose code is generated once per target, and tests on the PC with the phone's own engine. Room is gone, and the second reason doesn't need Multiplatform. What the module uses now is one library, `androidx.sqlite:sqlite-bundled`, which is itself published for Android and for the JVM with the same classes, so Gradle picks the right one for whoever builds: the PC's tests get the JVM version, the app gets the Android version.

While planning Stage A we built both forms in a throwaway project (22 Dec 2026; versions in [stage-a-setup.md §1](../stage-a-setup.md#1-versions)).

Numbered with the rebuild plan's ADRs. ADR 0002 and 0007 are left as written (the owner's rule on existing ADRs); this record replaces "Kotlin Multiplatform" in rule 2 of the first and rule 1 of the second. Everything else in them stands: the bundled engine everywhere, tests on the PC with the phone's engine, opening never destroys.

## Decision

1. **`:core:database` applies `habitspen.jvm.library`,** like `:core:model`, `:core:domain` and `:core:data`. Its code lives in `src/main`, its tests in `src/test`.
2. **It depends on `androidx.sqlite:sqlite-bundled` with `implementation`.** Nothing names a platform: `:app`, an Android application, resolves the Android version with the native libraries for its processors.
3. **There is no `habitspen.kmp.library` plugin.**

## Considered Options

- **Keep Kotlin Multiplatform.** It works too: the trial compiled it for both targets. But it compiles the same code once per target, needs a second kind of module and a plugin for it, and gives nothing here that the plain library doesn't.
- **An Android library.** Its tests on the PC would load the Android version, whose native code doesn't run there, so they would need a phone or another SQLite.

## Consequences

- One kind of module for the whole data core, one compilation of the database code instead of two, one convention plugin less.
- `java.io.File`, `java.time` and `synchronized` are simply there.
- If the code is ever shared with something that isn't Android or a JVM, this module has to change. Nothing like that is planned.

## Checks

| Invariant | Check |
|---|---|
| The phone's engine is the one tested | both versions come from one catalog entry (`androidx-sqlite`); `EveryStatementPreparesTest` on the PC; the preview app reads the file on the A15 and the A01 in slice A5 |
| The app carries the native library for the phone | the phone script looks for `lib/<abi>/libsqliteJni.so` in the APK before installing |
| No Android in the module | `kotlin("jvm")`: an `android.*` import doesn't compile |
