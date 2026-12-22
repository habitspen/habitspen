# One module for the rules, and size limits that don't force forwarding layers

The first architecture had 27 modules before the watch, four of them a few hundred lines of pure rules each, and counted private functions towards a limit of 15 functions per class. The Gate 1 audit ([M2, M3](../gate-1-audit.md)) noted two costs: build files and rules to maintain before the first screen exists, and an API class with about forty endpoints that could only pass the limit by adding classes that forward calls.

Numbered with the rebuild plan's ADRs. This record replaces "one hand-written class" in [ADR 0003](0003-networking-and-serialization.md) rule 2. The module tree is in [02 §2](../02-system-architecture.md#2-module-tree).

## Decision

1. **`:core:domain`** holds scoring, routines, Groups and limits as four packages (`com.habitspen.core.domain.scoring`, `.routine`, `.groups`, `.limits`). The watch takes it whole; it is small and pure.
2. **`:feature:auth`** also holds the welcome screen and its preview. `:feature:onboarding` is gone.
3. **That leaves 23 modules before the watch.** A module is split when two parts have different users, or when a measured build time asks for it. The reason goes in the log.
4. **The API is one class per subject:** `SyncApi`, `AuthApi`, `AccountApi`, `AiApi` and `ImportApi`, over one `ApiCaller` that owns headers, timeouts and failures. `HabitsApi` is the plain holder of the five.
5. **The database has one file per table**, all inside `:core:database`. `HabitsDb` opens connections and hands out transactions.
6. **`TooManyFunctions` doesn't count private functions.** Splitting a function into private steps no longer costs anything. Method length and complexity limits stay as they were.
7. **Lint checks arrive with what they protect.** A project check is written when the first module it covers lands, not all fourteen before the first screen.

## Considered Options

- **Keep the modules, share build files.** The convention plugins already do; the cost is in the rules, the graph and moving code between them.
- **One module for everything.** Features could then see each other, and nothing would keep Android out of the rules.
- **An exception per large class.** Each would need a reason comment for a limit that was wrong.

## Checks

| Invariant | Check |
|---|---|
| Module edges | G5 (`ModuleRules.kt`) |
| Packages of `:core:domain` keep their order (`limits` and `groups` don't use `scoring`; nothing uses `routine`) | `DomainPackagesTest` reads the imports |
| Build time, APK size and cold start | recorded separately: a build scan per step, G9's size budget, G10's cold start |
