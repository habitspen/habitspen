# Constructor injection with hand-written graphs, no DI framework

> **Partly replaced:** what keeps writes apart (the `writer` in rule 2) by [ADR 0009](0009-write-gate.md).

The app has about thirty long-lived objects (the store, the database, the HTTP client, `AppLock`, `Reminders`, the clock, the dispatchers) plus one ViewModel per screen. We want no framework start-up and no reflection during cold start on the A01, fakes that drop straight into tests, wiring errors that read like ordinary compiler errors, and a way for classes Android creates itself (receivers, Glance callbacks, the M2 watch service) to reach the same objects. We chose plain constructor injection with one hand-written graph per app.

## Decision

1. **Every class takes its dependencies as constructor parameters.** Nothing fetches them: no service locator, no `object` holding state, no `CompositionLocal` for services.
2. **`:app` has one `AppGraph`**, the composition root. Each process-wide object is a property, `by lazy` where it can wait; `HabitsApplication.onCreate()` only constructs the graph. It is the only file in `:app` that names concrete dispatchers or touches `:core:database` and `:core:network` types (detekt `InjectDispatcher`, HP10). `:wear` gets its own `WearGraph` in M2.

   ```kotlin
   class AppGraph(private val app: Application) {
       val clock: Clock = SystemZoneClock()
       private val writer = Dispatchers.IO.limitedParallelism(1)
       private val database by lazy { openHabitsDatabase(File(app.filesDir, "habits.db"), BundledSQLiteDriver()) }
       private val api by lazy { HabitsApi(httpClient(release = !BuildConfig.DEBUG), BuildConfig.VERSION_NAME) }
       val sessionStore by lazy { KeystoreSessionStore(app) }
       val store by lazy { HabitStore(database, api, sessionStore, clock, writer = writer, io = Dispatchers.IO) }
       val appLock by lazy { AppLock(store, clock) }
       val reminders by lazy { Reminders(app, store, clock) }
   }
   ```

3. **ViewModels are made where their screen is**, with AndroidX's initializer: `viewModel { TodayViewModel(store, clock, createSavedStateHandle()) }`, inside the feature's entry function, which receives `store` and `clock` as parameters from `:app`. No factory classes.
4. **Classes Android creates** reach the graph through one small interface per module (`ReminderDependencies`, `WidgetDependencies`, M2 `WearLinkDependencies`) that lists only what they need. `HabitsApplication` implements each by returning `AppGraph`'s objects; the module reads it in one internal function, `context.applicationContext as ReminderDependencies` ([02 §5.5](../02-system-architecture.md#55-system-entry-points)).
5. **Tests construct objects directly** with fakes ([02b §5](../02b-coding-standards-and-slop-ban.md#5-interface-allowlist)); Robolectric tests use a test `Application` that implements the `*Dependencies` interfaces.

## Considered Options

- **Hilt.** Official and checked at compile time, but it brings annotation processing to every module, a Gradle plugin that rewrites Android entry classes, `@EntryPoint` access for receivers and Glance callbacks, a custom test runner, and generated components that don't exist in the repository for an agent to read; mistakes surface as Dagger graph errors. For thirty objects the machinery outweighs the graph.
- **Metro 1.x** (a compiler plugin, stable since April 2026). Compile-time graph, quick builds, no KSP. Not now: it is a third-party plugin bound to Kotlin compiler internals (each Kotlin release waits for a matching Metro; 1.1.1 already dropped Kotlin 2.2.20–2.2.21), and its generated code is invisible. Worth revisiting if the graph passes about a hundred objects.
- **Koin.** Resolves at run time: a missing binding is a crash on a phone, not a compile error.
- **`CompositionLocal`s as a locator.** Hides dependencies inside the UI tree and is unreachable from receivers.

## Consequences

- The wiring is a few hundred lines of plain Kotlin; a missing dependency is a compile error at the constructor call.
- A new process-wide object means editing `AppGraph` (and a `*Dependencies` interface if a receiver needs it).
- Cold start does no injection work beyond the constructors its first frame needs.

## Checks

| Invariant | Check |
|---|---|
| No DI framework | G5 bans Dagger, Hilt, Koin and Metro |
| Dispatchers and concrete core types only in graphs | detekt `InjectDispatcher` (F08); HP10 |
| No field injection | detekt `LateinitUsage` (F20) |
| Interfaces only where a seam is listed | HP05 and [02b §5](../02b-coding-standards-and-slop-ban.md#5-interface-allowlist) |
| Every system-created class reaches the graph | Robolectric test in `:app` delivers each receiver's intents and runs each Glance callback once with the real `HabitsApplication` |
| No injection cost at start-up | cold-start Macrobenchmark on the A15 and the A01 (G10) |
