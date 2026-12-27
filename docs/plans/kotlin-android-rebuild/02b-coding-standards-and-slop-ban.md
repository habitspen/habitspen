# Kotlin Android Rebuild — 02b: Coding Standards & the Slop Ban

Written 20 Dec 2026 · status: **ready to build**, revised 22 Dec 2026 for the [Gate 1 audit](gate-1-resolution.md) and owner decision K11.

The constitution for every module in [02](02-system-architecture.md). Each rule has an ID, the reason in one line, and the automated check that enforces it. **A rule without a check does not belong here**: it gets a check or it is dropped. `./gradlew check` runs every gate except G9 (CI) and G10 (phones), and nothing is handed to the owner red. Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. The Gate

| Gate | What runs | Fails when |
|---|---|---|
| **G1** Compiler | Kotlin with `allWarningsAsErrors` and `progressiveMode`; explicit API mode in every library module | any warning; a library declaration without a visibility modifier |
| **G2** Format | ktlint rules (`ktlint_official`, `.editorconfig`, 120 columns) through detekt's ktlint wrapper; `./gradlew detekt --auto-correct` fixes them | any difference from the format |
| **G3** detekt | detekt with type resolution (`detektMain`, `detektTest`), `config/detekt/detekt.yml` on top of the defaults, `maxIssues: 0` | any finding (§2, §6) |
| **G4** Android Lint | every module (JVM ones through `com.android.lint`) with `warningsAsErrors`, `abortOnError`, `checkTestSources`, and `checkDependencies` from `:app`; built-in checks, the Compose libraries' own checks, the HP checks (§4) | any warning, including `NewApi` against `minSdk 26` |
| **G5** Module rules | `ModuleRules` and banned dependencies at configuration time ([02 §4](02-system-architecture.md#4-module-dependency-allowlist), [§6](02-system-architecture.md#6-tech-stack)) | a forbidden edge or coordinate |
| **G6** Compose stability | `checkComposeStability` reads the Compose compiler's class reports | a `*UiState` class, or a type it holds, is reported `unstable` |
| **G7** Tests | JVM, Robolectric and Compose host tests; Kover floors and the test-count ratchet (§3.8) | a failure, coverage below a floor, fewer tests than recorded |
| **G8** Build hygiene | root tasks of `build-logic` | a `lint-baseline.xml` or `detekt-baseline.xml`; a version string outside the catalog; a dynamic version; a lock or checksum mismatch ([02 §7.4–7.5](02-system-architecture.md#74-version-catalog-policy-gradlelibsversionstoml)) |
| **G9** CI only | release build; merged-manifest check (no `android:process`, no cleartext, `allowBackup="false"`, launcher `com.habitspen.app.MainActivity`, exported components and permissions equal to the lists in `MergedManifestTest`, which `check` runs too); `tool/check_release.py` over the finished files ([stage-f-release.md §3](stage-f-release.md#3-what-may-be-in-the-file-check_releasepy)), with the size budget (calculated per phone type, at most 2% above `config/size-budget.properties`); Trivy over the libraries that reach the phone ([stage-a-setup.md §5](stage-a-setup.md#5-locking-and-checksums)); wrapper validation | any check fails |
| **G10** Phones | agents run `tool/measure_speed.py` for both apps on the A15 and the A01 in Stage F ([stage-f-compare.md §2](stage-f-compare.md#2-speed-measured-the-same-way-in-both-apps); Google's Macrobenchmark can't look into the installed Flutter app), and a first install and a restored Flutter backup | less smooth than the installed Flutter app by more than C49 allows; anything missing after the restore |

---

## 2. Forbidden Patterns

| ID | Never | Instead | Check |
|---|---|---|---|
| F01 | `!!` | types that can't be null; `checkNotNull(x) { "why" }` where null is a bug | detekt `UnsafeCallOnNullableType` |
| F02 | `GlobalScope`, `@DelicateCoroutinesApi` | the owner's scope (§3.4) | detekt `GlobalCoroutineUsage`, `ForbiddenImport` |
| F03 | `runBlocking`, in any source set | `suspend` all the way; `runTest` in tests | detekt `ForbiddenMethodCall` |
| F04 | catching `CancellationException`, `Exception`, `Throwable` or `RuntimeException`; `runCatching`; an empty or log-only `catch` | catch the specific type at the boundary that can handle it (§3.5) | detekt `SuspendFunSwallowedCancellation`, `TooGenericExceptionCaught`, `SwallowedException`, `ForbiddenMethodCall` |
| F05 | `SimpleDateFormat`, `DateFormat`, `Date`, `Calendar`, `TimeZone`, Android's `DateFormat` and `DateUtils`, `java.util.Timer` | `java.time` and `:core:model`'s formatter | detekt `ForbiddenImport` |
| F06 | reading the wall clock: `now()` and `now(ZoneId)` on the `java.time` types, `Clock.system*()`, `ZoneId.systemDefault()`, `System.currentTimeMillis()` | the injected `Clock`: `LocalDate.now(clock)`, `clock.instant()`; only `SystemZoneClock` reads the system (X2; [03 §4](03-domain-core-spec.md#4-days-times-and-the-clock)) | detekt `ForbiddenMethodCall` |
| F07 | `Thread.sleep`; real-time waits in tests | virtual time: `runTest`, `advanceUntilIdle`, Compose `mainClock` | detekt `ForbiddenMethodCall`, `SleepInsteadOfDelay` |
| F08 | naming `Dispatchers.IO`, `Default` or `Unconfined` | an injected `CoroutineDispatcher` ([02 §5.3](02-system-architecture.md#53-threads)) | detekt `InjectDispatcher`; `AppGraph.kt` exempt |
| F09 | god classes: one ViewModel for several screens, one class doing storage, rules and UI | one ViewModel per screen; rules in the pure modules; the limits in §6 | detekt `LargeClass`, `TooManyFunctions`, `LongParameterList`, `CognitiveComplexMethod`; HP09, HP12 |
| F10 | one-line layers and vague names: `*UseCase`, `*Interactor`, `*Impl`, `*Helper`, `*Manager`, `*Util`, `*Utils`, abstract or open `Base*` | call `HabitStore` or the pure rule function directly; name a class for what it is | HP04 |
| F11 | an interface with one implementation | a concrete class; seams only from §5 | HP05 |
| F12 | string routes; Navigation 2 | typed `@Serializable` `NavKey`s ([ADR 0005](adr/0005-navigation-and-state.md)) | G5 bans `navigation-compose`; detekt `ForbiddenImport` |
| F13 | colour literals outside `:core:designsystem` | `HpTheme` tokens | HP02 |
| F14 | text a person sees written in Kotlin | `strings.xml` in the module, copied verbatim from Flutter | HP03; Lint `HardcodedText` |
| F15 | exposed mutable state: non-private `MutableStateFlow`, `MutableSharedFlow`, `MutableState` or mutable collections; any `var` in `:core:model` | a private backing value behind a read-only type | HP06; detekt `DataClassShouldBeImmutable` |
| F16 | `@Suppress`, `@SuppressLint` or `@OptIn` without a reason; suppressing a gate rule; baseline files | `// Reason: …` on the line above; or fix the code | HP08; detekt `ForbiddenSuppress`; G8 |
| F17 | skipped or weakened tests: `@Ignore`, `@Disabled`, `assume*`, deleting tests, lowering a floor | fix the code or the test's setup | detekt `ForbiddenImport`, `ForbiddenAnnotation`; G7 ratchet and floors |
| F18 | mocking libraries | real objects, `:core:testing` fakes, MockWebServer, a temporary `habits.db` | G5 bans `io.mockk`, `org.mockito` |
| F19 | `TODO`, `FIXME`, `HACK`, `XXX`; temporary workarounds | fix it now, or record it in the problems tracker | detekt `ForbiddenComment` |
| F20 | `lateinit` | constructor parameters, `lazy` | detekt `LateinitUsage` |
| F21 | `println`, `printStackTrace`, log text built from data (habit names, journal text, emails and tokens must never reach logcat) | `Log` with a constant message | detekt `ForbiddenMethodCall`, `PrintStackTrace`; HP07 |
| F22 | reflection at run time: `kotlin-reflect`, `Class.forName`, reflective JSON | generated serializers, explicit wiring | G5; detekt `ForbiddenMethodCall` |
| F23 | a platform or store API outside its owner (§4, HP10 table) | call the owning module | HP10; `implementation`-only dependencies ([02 §4](02-system-architecture.md#4-module-dependency-allowlist) rule 3) |
| F24 | `collectAsState()` | `collectAsStateWithLifecycle()` | detekt `ForbiddenMethodCall` |
| F25 | `else` in a `when` over a sealed type | list every case, so a new case fails to compile | detekt `ElseCaseInsteadOfExhaustiveWhen` |
| F26 | animation specs outside the design system | `HpMotion`, which obeys Remove animations and Reduce motion (SH-10) | HP10 |
| F27 | the glossary's avoided words in code names: `Category` (outside server and table shapes), `Task`, `Goal`, `EditMode`, `SelectMode`, `HabitGroup`, `IconGroup`, `DoneSection`, `IncompleteSection`, `SortOrder`, `Rearrange` | `Routine`, `Group`, `IconSet`, `EditLayout`, `GroupMode`, `CompletedSection`, `HabitOrder`, `Reorder` | HP11 |
| F28 | Kotlin's own text rules: `trim()`, `trimStart()`, `trimEnd()`, `isBlank()`, `isNotBlank()`, `lowercase()`, `equals(…, ignoreCase = true)`; `String.length` against a limit | `:core:model`'s `trimWhiteSpace()`, `foldCase()`, `codePointLength()`, which behave as Flutter does ([ADR 0006](adr/0006-text-follows-flutter.md)) | detekt `ForbiddenMethodCall` (main sources); HP13 |

---

## 3. Required Conventions

### 3.1 Names

| Thing | Pattern | Example |
|---|---|---|
| Gradle module | kebab-case | `:core:sync-protocol` |
| Package and Android `namespace` | `com.habitspen.<group>.<module without dashes>` | `com.habitspen.core.syncprotocol`; the app is `com.habitspen.app` |
| Record (`:core:model`) | glossary noun | `Habit`, `Routine`, `Group`, `JournalEntry` |
| Database row (`:core:database`) | `<Thing>Row`; table names stay Flutter's | `RoutineRow` for table `categories` |
| Server shape (`:core:sync-protocol`) | `<Thing>Dto`; JSON names stay the server's | `RoutineDto` with `@SerialName("category_id")` |
| Mapping | extension `to<Target>()` in the module that sees both | `RoutineRow.toRoutine()` |
| Screen | `<Name>Screen` (holds the ViewModel), `<Name>Content` (stateless) | `TodayScreen`, `TodayContent` |
| Tab entry | `<Name>Tab` | `TodayTab` |
| ViewModel, state, events | `<Screen>ViewModel`, `<Screen>UiState`, `<Screen>Event` | `HabitEditorEvent.Save` |
| Navigation | sealed `<Feature>Key`, keys `<Page>Key`, entries `<feature>Entries` | `JournalKey`, `JournalWriterKey`, `journalEntries` |
| Results and refusals | `<Operation>Result`, `<Thing>Refusal`, `<Thing>Failure` | `WriteResult`, `LimitRefusal`, `ApiFailure` |
| Seams' dependencies | `<Module>Dependencies` | `ReminderDependencies` |
| Test doubles | `Fake<Seam>` | `FakeSessionStore` |
| Tests | class `<Subject>Test`, device tests `<Subject>DeviceTest`; functions are backtick sentences | `` `ticking a past day saves the entry` `` |
| String resources | `<module>_<screen>_<purpose>` | `today_empty_rest_day` |

### 3.2 Visibility

1. Explicit API mode in every library module: each declaration says `public`, `internal` or `private` (G1).
2. In `:feature:*`, everything is `internal` except the `navigation` package: the sealed `<Feature>Key` and its keys, one `<feature>Entries(...)` function, and `<Name>Tab` for tab features (HP01).
3. In `:core:*`, `public` only what another module uses, each with KDoc (detekt `UndocumentedPublicClass`, `UndocumentedPublicFunction`, `UndocumentedPublicProperty`, active for core modules).

### 3.3 Screen state

The contract ([ADR 0005](adr/0005-navigation-and-state.md) explains why):

```kotlin
internal class TodayViewModel(
    private val store: HabitStore,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val state: StateFlow<TodayUiState> = /* store.state + local state */
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())
    fun onEvent(event: TodayEvent) { when (event) { /* every case */ } }
}
internal data class TodayUiState(/* stable types only, defaults draw the first frame */)
internal sealed interface TodayEvent { data class Tick(val habit: HabitId) : TodayEvent /* … */ }

@Composable internal fun TodayScreen(viewModel: TodayViewModel, onOpenHabit: (HabitId) -> Unit /* … */)
@Composable internal fun TodayContent(state: TodayUiState, onEvent: (TodayEvent) -> Unit, modifier: Modifier = Modifier)
```

1. One ViewModel per screen or tab; its only public members are `state` and `onEvent`; at most 6 constructor parameters (HP12).
2. `UiState` is an immutable data class (or a sealed interface when the whole screen changes mode) holding only stable types (G6).
3. One-off outcomes (a toast with **Undo**, closing an editor after **Save**) are state fields cleared by an event such as `MessageShown`; no `Channel` or `SharedFlow` carries UI events (HP10).
4. Navigation happens in the `Screen` composable through lambdas that `:app` passes in; a ViewModel never navigates.
5. What the person typed (drafts, search text, the picked day) goes in `SavedStateHandle`; data from the store never does, because it reloads. After Android closed the app the first version starts fresh on Today ([02 §5.4](02-system-architecture.md#54-start-up) step 3), so nothing is restored then.
6. Composables never receive `HabitStore`, `AccountActions` or `AppLock`; only ViewModels, graphs, receivers and callbacks do (HP10).

### 3.4 Coroutines

1. **Scopes:** ViewModels use `viewModelScope`; the data core its one process-long scope; receivers `goAsync()`; composables `rememberCoroutineScope()` for UI work only. `CoroutineScope(…)` is created only in graphs and `:core:data` (HP10).
2. **Dispatchers** are constructor parameters named `writer`, `io` and `default` (F08).
3. **Main-safe:** every public `suspend` function in a core module moves to its own dispatcher. Debug builds run StrictMode with `detectAll().penaltyDeath()`, so disk or network work on the main thread crashes every device test and walk-through.
4. **Flows:** `StateFlow` for state, cold `Flow` for streams, `stateIn(WhileSubscribed(5_000))` in ViewModels.
5. **Tests** pass `StandardTestDispatcher(testScheduler)`, collect in `backgroundScope`, and set Main through `:core:testing`'s `MainDispatcherExtension` (F03, F07).
6. **A dispatcher is not a lock.** Whatever must not overlap takes the write gate ([ADR 0009](adr/0009-write-gate.md)); its turns can't suspend, nothing inside asks for the gate again, and the order is gate, then reader. Network calls stay outside. `Mutex(…)` and `synchronized` appear only in `WriteGate.kt`, `HabitsDb.kt` and `Figures.kt` (HP10).

### 3.5 Errors and results

1. **Expected failures are values.** An operation that can fail returns a sealed result owned by the module that produces it: `WriteResult`, `ApiResult<T>` with `ApiFailure`, `ImportResult`, `LimitRefusal`, `OpenProblem`.
2. **Bugs crash** with a message: `require`, `check`, `error()` (detekt `UseRequire`, `UseCheckOrError`).
3. **Exceptions are converted once**, at the boundary that understands them: `:core:network` turns `IOException` into `ApiFailure.Offline` or `Timeout`; `:core:database` turns open failures into `OpenProblem`; `:core:importer` turns bad input into `ImportResult.Unreadable`. Nothing above a boundary catches (F04).
4. **"Unknown" is a result of its own.** An operation whose answer can get lost after it took effect (an import, a saved file that can't be read back) says so instead of claiming either outcome, and is never repeated by itself.
5. **Nothing is deleted because something failed.** Code that meets a failure it can't name keeps the data, the key or the file and reports; deleting needs the person, the server's word or a verified replacement.
6. **The UI maps every failure to a string resource** in an exhaustive `when` (F25).
7. **`401`, `426` and `429` are handled only in `:core:data`**: sign-out or `account_deleted` wipe (both only for a session that matches the phone's data, [04c §1.2](04c-accounts-writes-and-privacy.md#12-what-each-open-does-identitymatrixtest-one-case-per-row)), the Update required state, waiting for `Retry-After` ([02 §4](02-system-architecture.md#4-module-dependency-allowlist) rule 2).

### 3.6 Time, numbers and text

1. Days are `LocalDate`, times of day `LocalTime`, moments `Instant`; server strings are parsed only in `:core:sync-protocol`.
2. "Now" comes from the injected `Clock`: `SystemZoneClock` in production (it re-reads the zone, so time-zone changes apply at once), `MutableClock` from `:core:testing` in tests (F06).
3. Weeks start on Monday, and every date shown goes through `:core:model`'s formatter (month always, year when not this year); its tests cover month starts, year ends and leap days, as Flutter's do.
4. Numbers shown to people use `groupDigits` (comma groups, as Flutter), never locale formatting. Text is trimmed, folded, measured and sorted with `:core:model`'s functions (F28, [03 §5](03-domain-core-spec.md#5-text)).
5. Every visible string is a resource, with `<plurals>` for counts (F14).

### 3.7 Compose

1. A composable that emits UI takes `modifier: Modifier = Modifier` as its first optional parameter (Compose Lint `ModifierParameter`).
2. Colours, type, spacing, radii and durations come from `:core:designsystem` (F13, F26; detekt `MagicNumber` with the named-constant exemption).
3. Every `Content` composable has screenshot tests at 360×640 dp: its main state in all 4 themes and with 2× text, its other states in Light. Tool and gate: [stage-b.md §8](stage-b.md#8-screenshot-tests) (G7).

### 3.8 Tests

1. **Real objects first:** pure functions directly; `HabitStore` over a temporary `habits.db` file (`TempHabitsDb`) on the JVM's bundled SQLite, because WAL, the second connection and reopening don't exist for an in-memory database (single-connection tests of one query may use one), with MockWebServer driven by `:core:testing`'s `FakeHabitsServer` (the twin of Flutter's `test/support/guest_server.dart`); fakes only for §5 seams (F18).
2. **Shared cases** are read in place from `shared/`, and the server's limits from `backend/app/`, through system properties that `habitspen.quality` sets, with the files declared as inputs of the test task so a changed case always runs again ([stage-a.md §2.7](stage-a.md#27-reading-the-shared-files)); never copied ([01 §1](01-charter-and-parity.md#1-charter) parity rule 4).
3. **Where tests run:** JVM for pure modules, `:core:network`, `:core:database` and `:core:data` (no Robolectric); Robolectric for Android core modules and features; devices for the Keystore and Macrobenchmarks. Robolectric test tasks run one fork at a time to keep the PC's memory free.
4. **Coverage floors** (Kover, lines / branches): pure rule modules 90% / 85%; `:core:data`, `:core:database`, `:core:network` 80% / 70%. Floors live in `build-logic` and only rise (G7). Classes with `@Serializable` aren't counted: their branches are written by the serialization plugin.
5. **Test-count ratchet:** `config/test-counts.properties` records each module's test count; fewer tests fail G7; `-PupdateTestCounts` rewrites the file, so a drop shows in review.
6. Each test of a parity row names its ID from [01 §6](01-charter-and-parity.md#6-parity-inventory) in its KDoc (`T-14`); the parity gate counts them (`ParityRowsCheck`, [stage-f-release.md §7](stage-f-release.md#7-the-pipeline)).

---

## 4. Project Lint Checks (`:tooling:lint-rules`)

Android Lint checks written for this project (official Lint API, type-aware, run by G4 in every module). Each ships with Lint unit tests of what it flags and what it allows, and is written **when the first code it can catch lands**, in the same change. For the core the slices are in [stage-a.md §2.6](stage-a.md#26-which-checks-exist-when); HP02 and HP03 come with the design system, HP01 and HP12 with the first feature, HP07 with the first `Log` call, each row of HP10 with its API.

| ID | Check | Flags | Applies to |
|---|---|---|---|
| HP01 | `HpFeaturePublicApi` | a `public` declaration outside `<feature>.navigation` | `:feature:*` |
| HP02 | `HpColorLiteral` | `Color(…)`, `Color.Red`-style constants, hex colour numbers, `android.graphics.Color` | all but `:core:designsystem` |
| HP03 | `HpHardcodedText` | a string literal or template passed to `Text(…)` or to a `text`, `contentDescription`, `label`, `title`, `placeholder`, `onClickLabel` or `stateDescription` parameter | UI modules, main sources |
| HP04 | `HpForbiddenTypeName` | the names in F10 | all |
| HP05 | `HpInterfaceAllowlist` | a non-`sealed`, non-`fun` interface missing from §5 | main sources |
| HP06 | `HpExposedMutableState` | F15 | all |
| HP07 | `HpLogMessage` | a `Log.*` call whose message isn't a constant string | main sources |
| HP08 | `HpSuppressReason` | `@Suppress`, `@SuppressLint` or `@OptIn` without `// Reason:` on the line above; suppressing a gate rule (G5–G9, any HP check) | all |
| HP09 | `HpFileLength` | a Kotlin file over 400 lines (600 in tests) | all |
| HP10 | `HpApiOwner` | an API used outside its owner (table below) | all |
| HP11 | `HpGlossaryWords` | F27 | main sources |
| HP12 | `HpViewModelShape` | a `ViewModel` that isn't `internal`, has public members other than `state` and `onEvent`, or more than 6 constructor parameters | `:feature:*` |
| HP13 | `HpCodePointLength` | `String.length` or `CharSequence.length` compared with, or passed as, a `MAX_*` constant (F28) | main sources |
| HP14 | `HpSqlConstant` | SQL text that isn't a `const val` in a table's `*Sql` object, and any string passed to `prepare` or `execSQL` that isn't one of them ([ADR 0007](adr/0007-sql-ported-from-flutter.md)) | `:core:database` |

**HP10 owners:**

| API | Only in |
|---|---|
| `androidx.sqlite` (connections, statements, `BundledSQLiteDriver`) | `:core:database`, `AppGraph.kt` (makes the driver) |
| `HabitsDb` | `:core:database`, `:core:data`, `AppGraph.kt` |
| `android.database.sqlite`, `AndroidSQLiteDriver` (the phone's own SQLite) | test sources only ([ADR 0002](adr/0002-sqlite-persistence-engine.md), [ADR 0007](adr/0007-sql-ported-from-flutter.md)) |
| `HabitsApi` and its parts | `:core:network`, `:core:data`, `AppGraph.kt` |
| `okhttp3` | `:core:network`, `AppGraph.kt`, `:core:testing` |
| `Json` of kotlinx.serialization | `:core:sync-protocol`, `:core:network`, `:core:database`, `:core:data`, a ViewModel's saved draft |
| `java.security.KeyStore`, `javax.crypto`, `androidx.biometric`, `android.content.SharedPreferences` | `:core:security` |
| `AlarmManager`, `NotificationManager(Compat)`, `Notification.Builder`, `NotificationChannel`, `MediaPlayer`, `Vibrator` | `:core:reminders` (haptic ticks: `:core:designsystem`); alarms and notifications also in tests, which set what the phone allows |
| `HabitStore`, `AccountActions`, `AppLock` as a composable's parameter or inside a composable | nowhere |
| `tween`, `spring`, `keyframes`, `snap`, `infiniteRepeatable`; `animate*AsState`, `AnimatedVisibility`, `AnimatedContent` without a spec argument | `:core:designsystem` |
| `CoroutineScope(…)`, `Channel(…)`, `MutableSharedFlow(…)` | graphs and `:core:data` |
| `Mutex(…)`, `synchronized` | the three files of §3.4 rule 6 (the first two in `:core:database`, `Figures.kt` in `:core:data`) |
| window flags, display modes, `Surface.setFrameRate` | `:app` |

---

## 5. Interface Allowlist

An interface earns a place here only when it has a production implementation and a test double from the day it is written.

| Interface | Declared in | Why it is a seam | Test double |
|---|---|---|---|
| `SessionStore` | `:core:data` (a port; `:core:security` implements it) | the Android Keystore exists neither on the JVM nor in Robolectric | `FakeSessionStore` (`:core:testing`) |
| `Authenticator` | `:core:security` | fingerprint or PIN needs a person | `FakeAuthenticator` (`:core:testing-android`) |
| `ReminderDependencies` | `:core:reminders` | Android creates receivers without constructor parameters ([02 §5.5](02-system-architecture.md#55-system-entry-points)) | the test `Application` |

Always allowed, with no row: `sealed interface` (results, events, states, navigation keys) and `fun interface`. Implementing a library's interface (`NavKey`) is not declaring one.

---

## 6. detekt Thresholds

| Rule | Setting |
|---|---|
| `LongMethod` | 60 lines |
| `CyclomaticComplexMethod` | 12; simple `when` entries ignored |
| `CognitiveComplexMethod` | 15 |
| `NestedBlockDepth` | 4 |
| `ComplexCondition` | 4 |
| `LargeClass` | 300 lines (files: HP09) |
| `TooManyFunctions` | 15 per class, 25 per file; private ones not counted (`ignorePrivate`), so splitting a long function costs nothing. A class over it is split by subject (the API: five; the database: one file per table), never with a layer that only forwards calls ([ADR 0013](adr/0013-fewer-modules-cohesive-classes.md)) |
| `LongParameterList` | 6 for functions, 7 for constructors; parameters with defaults not counted |
| `ReturnCount` | 3; guard clauses excluded |
| `ThrowsCount` | 2 |
| `MaxLineLength` | 120 |
| `MagicNumber` | on; named constants, `:core:designsystem` token files and tests exempt |
| Rule sets `coroutines`, `exceptions`, `potential-bugs` | every rule active |
| `UndocumentedPublicClass`, `UndocumentedPublicFunction`, `UndocumentedPublicProperty` | active in `:core:*` |

---

## 7. Exceptions Register

| ID | Exception | Why | Ends when |
|---|---|---|---|
| **X1** | detekt from its **2.0 pre-release line** (the version is in [stage-a-setup.md §1](stage-a-setup.md#1-versions)), pinned to one exact version | the stable 1.23 line analyses Kotlin 2.0 code, not the Kotlin this app is written in; detekt runs only at build time and never reaches the APK | 2.0.0 stable: the monthly update moves to it |
| **X2** | `SystemZoneClock` reads the system clock (`@Suppress` with a reason) | the one real clock (F06) | never |
| **X4** | the 24 built-in journal prompts are Kotlin data in `:core:model` (`BUILT_IN_PROMPTS`), not `strings.xml` (F14) | a prompt's text is stored on the entry and synced, so it must equal `shared/journal-prompts.json` on every phone language; `BuiltInPromptsTest` reads that file ([03 §2.2](03-domain-core-spec.md#22-the-records)) | never |
| **X6** | `:benchmark` may hold Moshi, and Dagger in Android's test runner on the PC (both banned by [02 §6](02-system-architecture.md#6-tech-stack)) | `androidx.benchmark` and the runner bring them for their own use; the module makes the start-up profile and is never part of the app | they stop bringing them |

---

## 8. Changing a Rule

A rule changes only in this file, together with its check in the same change. New detekt and Lint checks start as errors, never warnings. Loosening a threshold, raising the size budget or adding an exception is written in that work's log in plain words for the owner.
