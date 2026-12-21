# Kotlin Android & Wear OS Rebuild — 02: System Architecture

Step 2 of 12 · written 20 Dec 2026 on branch `docs/kotlin-rebuild-plan` · status: **draft**, builds on [01](01-charter-and-parity.md) (K1–K6, C1–C5).

This is the shape every Kotlin line must fit: the Gradle modules, which may depend on which, how data moves at run time, the libraries and the build. It replaces the first sketch in [01 §4–§5](01-charter-and-parity.md#4-repository-layout--co-existence), which now links here. The rules for code inside this shape, each with the check that enforces it, are in [02b](02b-coding-standards-and-slop-ban.md). Library decisions have their own records: [ADR 0002](adr/0002-sqlite-persistence-engine.md) and [ADR 0007](adr/0007-sql-ported-from-flutter.md) (database), [ADR 0003](adr/0003-networking-and-serialization.md) (network), [ADR 0004](adr/0004-dependency-injection.md) (wiring), [ADR 0005](adr/0005-navigation-and-state.md) (navigation and screen state). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. The Shape in Brief

- **One process, one data core.** Everything the phone knows lives in `habits.db` and in one in-memory copy owned by `HabitStore` (`:core:data`). Every write, from a screen, a widget, an alarm or (M2) the watch, goes through that one object, one at a time. This keeps the Flutter `Repository` + `SyncService` design, whose in-memory reads, patched figures and quiet sync rounds are what made the A01 smooth ([mobile-gotchas.md](../../architecture/mobile-gotchas.md#performance-rules-311)).
- **Rules are plain Kotlin.** Scoring, routines, Groups, limits, the server's message shapes and the file formats are pure Kotlin/JVM modules with no Android on their classpath. They are tested on the PC against `shared/` and reused unchanged by `:widget` and `:wear`.
- **The data core is plain Kotlin too.** `:core:data` and `:core:network` are JVM libraries; `:core:database` is Kotlin Multiplatform with an Android and a JVM target. Sync, the guest move, backups and opening a Flutter `habits.db` are therefore tested on the PC with the same bundled SQLite the phone runs ([ADR 0002](adr/0002-sqlite-persistence-engine.md), [ADR 0007](adr/0007-sql-ported-from-flutter.md)).
- **Screens are islands.** Each `:feature:*` module owns its screens and never sees another feature; `:app` connects them ([ADR 0005](adr/0005-navigation-and-state.md)).
- **System entry points are thin.** The Activity, receivers, widget callbacks and (M2) the watch listener only turn a system event into a `HabitStore` or `Reminders` call.
- **Every rule has a check.** Module edges fail while Gradle configures the build; code rules fail in the compiler, detekt or Android Lint; behaviour fails in tests ([02b §1](02b-coding-standards-and-slop-ban.md#1-the-gate)).

---

## 2. Module Tree

```text
frontends/android/                     one Gradle build: phone, widgets, watch
├── settings.gradle.kts  build.gradle.kts  gradle.properties
├── gradle/            libs.versions.toml · verification-metadata.xml · gradle-daemon-jvm.properties · wrapper/
├── build-logic/       included build: convention plugins and module rules (§7.3)
├── config/            detekt/ · lint/ · compose/stability.conf · test-counts.properties · size-budget.properties
├── tooling/lint-rules/   :tooling:lint-rules       JVM  Android Lint checks HP01–HP14 (02b §4)
├── core/
│   ├── model/            :core:model               JVM  records, IDs, dates, icon and colour keys
│   ├── scoring/          :core:scoring             JVM  day score, perfect day, streaks
│   ├── routine/          :core:routine             JVM  routine rules, timeline, the reminder plan
│   ├── groups/           :core:groups              JVM  Group names, list parts, Habit order
│   ├── limits/           :core:limits              JVM  the one set of limits and refusals
│   ├── sync-protocol/    :core:sync-protocol       JVM  server request/response shapes, upload chunks
│   ├── importer/         :core:importer            JVM  backup, JSON/CSV/Loop import, CSV export formats
│   ├── network/          :core:network             JVM  HTTPS client
│   ├── database/         :core:database            KMP  habits.db (Flutter's SQL, bundled SQLite)
│   ├── data/             :core:data                JVM  HabitStore: single writer, sync, guest, backups
│   ├── security/         :core:security            AND  App Lock, session store, Flutter session move
│   ├── reminders/        :core:reminders           AND  alarms, channels, sounds, vibration
│   ├── designsystem/     :core:designsystem        AND  4 themes × 4 accents, type, icons, controls, motion
│   ├── ui/               :core:ui                  AND  habit-aware composables shared by features
│   ├── testing/          :core:testing             JVM  tests only: fakes, clock, fake server, sample data
│   └── testing-android/  :core:testing-android     AND  tests only: Robolectric helpers, Android fakes
├── feature/  today/ tiles/ journal/ stats/ settings/ auth/ onboarding/        AND each
├── app/          :app          AND application   the phone app, com.habitspen.app
├── widget/       :widget       AND library       Home Screen widgets (Glance), merged into :app
├── wear/         :wear         AND application   Wear OS app (M2)
├── wearlink/     :wearlink     AND library       phone side of the watch link (M2, Play build only)
└── benchmark/    :benchmark    AND test          Macrobenchmark and baseline profiles for :app
```

**Kinds:** JVM = `kotlin("jvm")`, no Android SDK on the classpath; KMP = Kotlin Multiplatform with `android` and `jvm` targets; AND = Android library or application. M2 adds `:wear`, `:wearlink` and `:core:watch-protocol` (JVM: phone↔watch message shapes); their rows in §4 are reserved now so M2 adds modules without moving any.

**Differences from the step brief's module list, on purpose:** `:core:database` is KMP and `:core:network` is JVM, not Android-only, because nothing in them needs Android and it lets their tests run on the PC with the phone's own SQLite engine ([ADR 0002](adr/0002-sqlite-persistence-engine.md), [ADR 0003](adr/0003-networking-and-serialization.md)). `:core:data` is added because the single writer the charter requires (day-1 obligations in [01 §2](01-charter-and-parity.md#2-milestones)) needs a module of its own above the database and the network. `:core:testing`, `:core:testing-android` and `:tooling:lint-rules` are test and build tools that never reach the APK.

---

## 3. What Each Module Holds

| Module | Holds (main public types) | Never holds |
|---|---|---|
| `:core:model` | `Habit`, `Routine`, `Group`, `Entry`, `DayNote`, `Journal`, `JournalEntry`, `JournalPrompt`; IDs as value classes; `HabitKind`; Monday-first day maths; the one date formatter (month in every date, year when not this year); `groupDigits` and the text functions ([ADR 0006](adr/0006-text-follows-flutter.md)); journal tags; the 24 built-in prompts; icon names (checked against `shared/habit-icons.json`) and colour keys; `SystemZoneClock` ([03](03-domain-core-spec.md)) | any library except the Kotlin standard library |
| `:core:scoring` | `core/scoring.dart` ported: success, day score, perfect day, streaks, perfect-day streak, history window; weekday changes and schedule compaction ([03b](03b-domain-rules-spec.md)) | state, I/O |
| `:core:routine` | `data/routine.dart` ported: finished, times, durations, current routine, membership; the reminder **plan** (`planReminders`: due days, *first 3 + N more*, the 450 cap, the two ID ranges) | scheduling alarms |
| `:core:groups` | `core/groups.dart` ported: name rules (40 characters, unique ignoring capitals, never "Completed"), list parts, Habit order, same-name Groups joining on a guest move | UI |
| `:core:limits` | the limits as constants, equal to [`backend/app/config.py`](../../../backend/app/config.py); checks returning `LimitRefusal` or `TextProblem`; typing caps ([03 §7](03-domain-core-spec.md#7-limits-corelimits)) | text shown to people |
| `:core:sync-protocol` | `@Serializable` shapes for every endpoint, shape↔record mapping, upload chunks (≤500 rows, ~512 KB), refused-row and restore decisions, the `X-Habits-Client` value | HTTP |
| `:core:importer` | backup v2 write and read (v1 accepted, 50 MB cap, the server's validation), Habits Pen JSON/CSV and Loop `.csv`/`.zip` parsing with preview, habits-log and journal CSV export | files and URIs: it takes bytes or streams |
| `:core:network` | `HabitsApi`: one `suspend` function per endpoint returning `ApiResult`; HTTPS rule, timeouts, `401`/`426`/`429` mapping, streamed decoding ([ADR 0003](adr/0003-networking-and-serialization.md)) | storage, retries across rounds |
| `:core:database` | `HabitsDb`: Flutter's v9 tables and SQL on `BundledSQLiteDriver`, typed reads and writes with change counts, Flutter's steps 1–9 and Kotlin's from 10, `SchemaCheck`, the open decision and `OpenProblem` ([04](04-persistence-and-upgrade.md), [ADR 0007](adr/0007-sql-ported-from-flutter.md)) | business rules, SQL outside the module |
| `:core:data` | `HabitStore` (state and writes), the sync engine (internal), guest mode and guest move, backup, restore, import and export, `AccountActions` (server-only pages: devices, Recent activity, AI & MCP keys, email and password), the `SessionStore` port, `meta` and Appearance | Android, UI |
| `:core:security` | `AppLock` (lock state; fingerprint or phone PIN through `Authenticator`), `KeystoreSessionStore : SessionStore`, the one-time Flutter session move ([ADR 0001](adr/0001-directory-and-cutover.md) rule 8) | habit data |
| `:core:reminders` | `Reminders` (follows `HabitStore.state`, carries out the plan with `AlarmManager`), the alarm, boot, time and time-zone receivers, channels `habit_reminders` and `routine_v1_<sound>_<vibration>`, the 4 WAVs, 5 vibration patterns and editor previews, the Flutter alarm replacement (ADR 0001 rule 9) | planning rules |
| `:core:designsystem` | `HpTheme` (4 themes × 4 accents), tokens (colour, type, spacing, radii, durations), `HpMotion` (Remove animations / Reduce motion), Outfit and Urbanist, icon painters (81 habit, 20 routine, 5 bar), primitive controls (press, buttons, switch, segmented control, guarded sheet, toast host, score ring), haptic ticks | habit logic |
| `:core:ui` | composables two or more modules share: Tiles, week strip, month calendar, trend chart, perfect-day celebration (Today, Habit page, Stats, the "Try it first" preview); the texts shown for `LimitRefusal` and `TextProblem` | ViewModels |

| Module | Screens and parts (IDs from [01 §6](01-charter-and-parity.md#6-parity-inventory)) |
|---|---|
| `:feature:today` | Today tab, Edit layout, + menu (T-01…T-20) |
| `:feature:tiles` | Tiles tab with Reorder, Group mode and Archived; habit editor and routine editor (TL-*, E-*) |
| `:feature:journal` | Journal tab, Journals sheet, entry sheet, writer, prompts (J-*) |
| `:feature:stats` | Stats tab and the Habit page (S-*, H-*) |
| `:feature:settings` | Settings tab and every sub-page, guest pages, the W-L switch (ST-*, GU-02, GU-06, GU-07, W-L) |
| `:feature:auth` | Log in / Sign up, Self-hosted server, reset code, Welcome back and moving, *Bring this phone's data?*, lock screen (AC-02…AC-07, GU-03…GU-05) |
| `:feature:onboarding` | Welcome screen and the "Try it first" Today preview (AC-01) |
| `:app` | `HabitsApplication`, `AppGraph`, `MainActivity` (class name `com.habitspen.app.MainActivity` kept), 5-tab shell, navigation, notification taps, splash and logo settle, steady 60 Hz, recents privacy, Flutter upgrade runner, the manifest |
| `:widget` | Glance widgets, their receivers and tap callbacks (W-*, W-L) |
| `:wearlink` · `:wear` | M2, specified in the Wear documents |
| `:benchmark` | cold start, tab switch, scroll and tick macrobenchmarks; baseline and startup profile generator |

---

## 4. Module Dependency Allowlist

A module may depend only on what its row lists. `core:` prefixes are dropped in the right-hand column.

| Module | May depend on |
|---|---|
| `:core:model` | — |
| `:core:scoring` | model |
| `:core:routine` | model, scoring |
| `:core:groups` | model |
| `:core:limits` | model |
| `:core:sync-protocol` | model |
| `:core:importer` | model, groups, limits, sync-protocol |
| `:core:watch-protocol` (M2) | model |
| `:core:network` | model, sync-protocol |
| `:core:database` | model |
| `:core:data` | model, scoring, routine, groups, limits, sync-protocol, importer, network, database |
| `:core:security` | model, data |
| `:core:reminders` | model, routine, data |
| `:core:designsystem` | model |
| `:core:ui` | model, limits, designsystem |
| `:feature:*` (each) | model, scoring, routine, groups, limits, importer, data, security, reminders, designsystem, ui |
| `:widget` | model, scoring, routine, data, security, designsystem |
| `:app` | every non-test `:core:*` module, every `:feature:*`, `:widget`; `:wearlink` in the `play` flavour (M2) |
| `:wearlink` (M2) | model, watch-protocol, data, security |
| `:wear` (M2) | model, scoring, routine, watch-protocol, designsystem |
| `:benchmark` | `:app` (as the app under test) |
| `:core:testing` (tests only) | model, scoring, routine, groups, limits, sync-protocol, importer, network, database, data |
| `:core:testing-android` (tests only) | testing, data, security, reminders, designsystem |
| `:tooling:lint-rules` | — (Lint API only; reaches modules through `lintChecks`) |

**Rules that follow from the table:**

1. **Features never meet.** No `:feature:*` depends on another feature, on `:app`, `:core:database`, `:core:network` or `:core:sync-protocol`. They talk to the data core only through `:core:data`.
2. **One writer, one server door.** Only `:core:data` uses `:core:database` and `:core:network`. `:app` sees them only to construct them, in `AppGraph.kt` (lint HP10). Every `401`, `426` and `429` is therefore handled in one place, as Flutter's invariant 3 requires.
3. **`implementation` only.** Project dependencies are never `api`: a module compiles against exactly what it declares, so the table above is the whole truth.
4. **Test-only modules** appear only in configurations whose name contains `test` or `Test`.
5. **Pure means no Android.** JVM modules apply `kotlin("jvm")`; an `android.*` import cannot compile there.
6. **Play services live in `:wearlink` and `:wear` only** (M2), and `:wearlink` only in the `play` flavour; every other module, and every M1 build, builds without them (charter day-1 obligation).

**Enforcement.** `ModuleRules.kt` in `build-logic` holds this table. The `habitspen.quality` plugin registers a hook on every configuration (`dependencies.whenObjectAdded`) that fails the build at configuration time with *"`:feature:today` may not depend on `:feature:journal` (02 §4)"*. A build-logic unit test parses this section's table and fails when it and `ModuleRules.kt` disagree, so the document and the check cannot drift.

---

## 5. Run-Time Architecture

### 5.1 Data flow

```text
 MainActivity ─► Compose: :app shell + :feature:* screens ◄── StateFlow<UiState> ──┐
                     │ events                                                     │
                     ▼                                                            │
              ViewModels (one per screen, internal)  ◄── StateFlow<StoreState> ───┤
                     │ suspend writes                                             │
 Widget taps ──────► │                                                            │
 Alarm/boot ───────► ▼                                                            │
 Watch (M2) ─────► HabitStore (:core:data) ── serial "writer" dispatcher ─────────┘
                     │            │                │
                     ▼            ▼                ▼
               :core:database  :core:network   SessionStore ◄─ :core:security
               (habits.db)     (HTTPS)         (port)
 :core:reminders ── follows StoreState, plans with :core:routine, sets alarms
```

### 5.2 The single-writer contract

1. **One `HabitStore` per process**, made by `AppGraph` and opened once. Nothing declares `android:process`, so widgets, receivers and the M2 watch listener share it (release manifest check, [02b §1](02b-coding-standards-and-slop-ban.md#1-the-gate) G9).
2. **`state: StateFlow<StoreState>`**: `Opening`, `CannotOpen(problem)` or `Ready(snapshot)`. A `Snapshot` is immutable: habits, routines, Groups, journals, prompts, each habit's logged values, Appearance and other `meta` values, the mode (guest, signed in, signed out) and sync status; journal entries and notes are read on demand. Derived figures (scores, streaks, stats, day views) are computed on first use, memoised per snapshot and patched on a tick, as `repository.dart` does ([04 §8](04-persistence-and-upgrade.md#8-the-in-memory-copy)).
3. **Writes are `suspend` functions returning a sealed result** (for example `WriteResult.Saved` or `WriteResult.Refused(refusal)`). Each one checks the pure rules, writes in one transaction on the `writer` dispatcher, then publishes the next snapshot. No other code writes `habits.db`.
4. **Sync runs inside the store**: after changes, on a timer while the app is visible, on resume and on **Sync now**. Each downloaded page is applied in one transaction on `writer`; a round publishes a snapshot only if a row really changed (Flutter's quiet rounds). A sign-out, account switch or stop ends a round's right to write (Flutter's `_generation` guard).
5. **Readers only read `state`.** ViewModels, widgets, `Reminders` and the watch link never keep derived figures across snapshots.
6. **`trimMemory()` drops derived figures, never data** (SH-16), called from `HabitsApplication.onTrimMemory` ([04 §9](04-persistence-and-upgrade.md#9-memory-pressure)).
7. **`CannotOpen` never becomes empty.** If an existing `habits.db` can't be opened or upgraded, the store stays `CannotOpen` and the file is left untouched (ADR 0001 rule 6); the screen for it is in [04 §5.5](04-persistence-and-upgrade.md#55-the-cant-open-screen-choice-c9).

### 5.3 Threads

| Dispatcher | Runs | Made by |
|---|---|---|
| `Main.immediate` | Compose, ViewModels | Android (`viewModelScope`) |
| `writer` = `Dispatchers.IO.limitedParallelism(1)` | every database transaction and every new snapshot | `AppGraph` |
| `io` = `Dispatchers.IO` | network calls and response decoding, backup and export files | `AppGraph` |
| `default` = `Dispatchers.Default` | heavy pure work: imports, CSV, 90-day trends | `AppGraph` |

Dispatchers reach classes only as constructor parameters; `AppGraph.kt` and `WearGraph.kt` are the only files that name `Dispatchers.*` (detekt `InjectDispatcher`). The store owns one process-long scope (`SupervisorJob() + writer`). Receivers use `goAsync()` and finish within Android's 10-second limit.

### 5.4 Start-up

1. `HabitsApplication.onCreate()` builds `AppGraph` (constructors only, no disk or network) and starts `HabitStore.open()` on `writer`.
2. `open()` opens `habits.db` where Flutter left it ([04 §5](04-persistence-and-upgrade.md#5-opening-and-upgrading)), lets `:app`'s Flutter upgrade runner finish any pending step (ADR 0001 rules 8–10; [04 §6](04-persistence-and-upgrade.md#6-the-flutter-upgrade-runner-flutterupgrade-app)), then loads the snapshot.
3. `MainActivity` keeps Android's splash up until the state leaves `Opening`, then follows SH-01 (260 ms hold, logo settle on cold start). The first frame already has the saved theme, accent and motion choices, and the lock screen when App Lock is on.
4. After the first frame: `Reminders` starts following the state and the first sync round starts. Baseline and startup profiles cover steps 1–4 ([02b §1](02b-coding-standards-and-slop-ban.md#1-the-gate) G10).

### 5.5 System entry points

| Entry point | Declared in | Reaches the graph through |
|---|---|---|
| `MainActivity` (launcher, notification taps) | `:app` | `(application as HabitsApplication).graph` |
| `MY_PACKAGE_REPLACED` receiver (Flutter upgrade, ADR 0001 rule 9) | `:app` | same |
| Alarm, boot, time-set and time-zone receivers | `:core:reminders` | `ReminderDependencies` |
| Widget receivers and Glance tap callbacks | `:widget` | `WidgetDependencies` |
| Watch listener service (M2) | `:wearlink` | `WearLinkDependencies` |

Android creates receivers, services and Glance callbacks itself, so they can't take constructor parameters. Each module that has such classes declares one small `<Module>Dependencies` interface listing only what they need; `HabitsApplication` implements all of them by handing out `AppGraph`'s objects ([ADR 0004](adr/0004-dependency-injection.md)).

### 5.6 Lock privacy for widgets and the watch (K6, C2)

Whether App Lock is on and whether the W-L switch is on are `meta` values in the snapshot; whether the app is unlocked right now is `AppLock.state` in `:core:security`. Widgets and the watch link read both from these two core modules, never from a screen, so a locked phone shows "Habits Pen · Locked" on widgets even when no Activity exists.

---

## 6. Tech Stack

| Area | Choice | Decided in |
|---|---|---|
| Language | Kotlin 2.4.x, coroutines and Flow | §7.1 |
| UI | Jetpack Compose (`ui`, `foundation`, `animation`) through the Compose BOM, with the custom Habits Pen design system; **no Material library on the phone** (the look is custom, SH-05…SH-12, and Material would bring its defaults and its size) | here |
| Navigation and screen state | Navigation 3, AndroidX ViewModel, `StateFlow` one-way data flow | [ADR 0005](adr/0005-navigation-and-state.md) |
| Database | `androidx.sqlite` with its bundled SQLite (`sqlite-bundled`), running Flutter's SQL | [ADR 0002](adr/0002-sqlite-persistence-engine.md), [ADR 0007](adr/0007-sql-ported-from-flutter.md) |
| Network and JSON | OkHttp 5, kotlinx.serialization (generated serializers, Okio streaming) | [ADR 0003](adr/0003-networking-and-serialization.md) |
| Wiring | constructor injection and hand-written graphs | [ADR 0004](adr/0004-dependency-injection.md) |
| Dates | `java.time` (native from API 26), an injected `java.time.Clock` | 02b §3.6 |
| Lock | `androidx.biometric`; `MainActivity` is a `FragmentActivity` | security document |
| Splash | `androidx.core:core-splashscreen` | SH-01 |
| Alarms and notifications | platform `AlarmManager` and `NotificationManager` through `androidx.core` | reminders document |
| Widgets | Jetpack Glance (`glance-appwidget`) | widget document |
| Watch (M2) | Compose for Wear OS, Tiles/ProtoLayout, `play-services-wearable` | Wear documents |
| Start-up speed | baseline and startup profiles (`androidx.baselineprofile`, `profileinstaller`), R8 full mode | performance document |
| Tests | JUnit 5 + `kotlin.test` (JUnit 4 only where Robolectric, Compose tests or devices need it, all on the JUnit Platform), `kotlinx-coroutines-test`, MockWebServer 3, Robolectric, Compose UI tests, Macrobenchmark, Kover | testing document |

**Banned dependencies.** The `habitspen.quality` plugin rejects these coordinates in every configuration of every module (Gradle `componentSelection` reject, so a transitive arrival fails too), with the listed exceptions:

| Banned | Why | Exception |
|---|---|---|
| `com.google.android.gms`, `com.google.firebase`, `com.google.android.play` | F-Droid and direct-APK builds ([distribution](../../product/android-distribution-and-self-hosting.md)) | `play-services-wearable` in `:wear`, `:wearlink` (M2) |
| `com.google.android.material`, `androidx.compose.material:material*`, `androidx.compose.material3` | custom design; size | Wear's own `androidx.wear.compose` in `:wear` |
| `com.google.dagger`, `io.insert-koin`, `dev.zacsweers.metro` | [ADR 0004](adr/0004-dependency-injection.md) | — |
| `com.squareup.retrofit2`, `io.ktor`, `com.google.code.gson`, `com.squareup.moshi` | [ADR 0003](adr/0003-networking-and-serialization.md) | — |
| `androidx.room` (2.x), `androidx.room3`, `app.cash.sqldelight`, `io.requery` | [ADR 0007](adr/0007-sql-ported-from-flutter.md) | — |
| `androidx.navigation:navigation-compose` (string routes) | [ADR 0005](adr/0005-navigation-and-state.md) | — |
| `io.mockk`, `org.mockito` | fakes, not mocks (02b F18) | — |
| `org.jetbrains.kotlin:kotlin-reflect` | no reflection at run time | test configurations |
| `androidx.security:security-crypto`, `io.reactivex.*`, `com.jakewharton.timber`, `com.google.accompanist`, `io.sentry` | deprecated, duplicate or sends data away | — |

---

## 7. Build System

### 7.1 Toolchain

| Tool | Version | Where it is fixed |
|---|---|---|
| JDK that runs Gradle and compiles | **21** (Temurin) | `gradle/gradle-daemon-jvm.properties`; CI `actions/setup-java` 21 |
| Bytecode | **17** everywhere: `jvmTarget = 17`, Android `compileOptions` 17, and `-Xjdk-release=17` on JVM modules | `build-logic` |
| Kotlin and Compose compiler | **2.4.x**, the line Flutter's Android build already uses (2.4.0) | `libs.versions.toml` |
| Gradle | **9.x**, at least 9.3.1 (Flutter's wrapper), with `distributionSha256Sum` | `gradle/wrapper/` |
| Android Gradle Plugin | **9.x**, at least 9.1.1; its built-in Kotlin support and new DSL | `libs.versions.toml` |
| SDK levels | `minSdk 26` (Wear 30), `targetSdk 36`, `compileSdk 37` ([01 §3](01-charter-and-parity.md#3-device-support-targets)) | `build-logic` constants |

`-Xjdk-release=17` matters: compiled against JDK 21's library, Kotlin's `list.removeFirst()` binds to a Java 21 method that crashes on Android 14 and older. On Android modules the same mistake is caught by Lint `NewApi`, which also runs over the JVM modules through `:app`'s `checkDependencies`.

### 7.2 Root build files

- `settings.gradle.kts`: `includeBuild("build-logic")`; `repositoriesMode = FAIL_ON_PROJECT_REPOS`; `google()` filtered to `androidx.*`, `com.android.*` and `com.google.*` groups, then `mavenCentral()`; the plugin portal only inside `pluginManagement`; type-safe project accessors (`projects.core.data`).
- `build.gradle.kts` (root): plugin aliases with `apply false`, and the root checks of 02b G8. No `allprojects {}` or `subprojects {}`: modules get settings only from convention plugins.
- `gradle.properties`: configuration cache, build cache and parallel builds on; `org.gradle.jvmargs=-Xmx4g`, `kotlin.daemon.jvmargs=-Xmx2g`, `org.gradle.workers.max=4`, so a full `check` fits the 16 GB PC beside Docker; the app version name (`habitspen.versionName=5.0.0`), the single source for `versionName`, the version code (ADR 0001 rule 3) and `X-Habits-Client`.

### 7.3 Convention plugins (`build-logic/convention`)

| Plugin | Applied to | Sets up |
|---|---|---|
| `habitspen.jvm.library` | pure modules, `:core:network`, `:core:data`, `:core:testing` | `kotlin("jvm")`, explicit API mode, JUnit Platform, Kover, Lint via `com.android.lint` |
| `habitspen.kmp.library` | `:core:database` | Kotlin Multiplatform with `android` + `jvm` targets |
| `habitspen.android.library` | Android core modules, `:widget`, `:wearlink` | AGP library, SDK levels, explicit API mode, Robolectric host tests |
| `habitspen.android.compose` | designsystem, ui, features, `:app`, `:widget`, `:wear` | Compose compiler, `config/compose/stability.conf`, stability reports |
| `habitspen.android.feature` | each `:feature:*` | library + compose + the standard feature dependencies of §4 |
| `habitspen.android.application` | `:app`, `:wear` | SDK levels, version code from the version name (target 0 phone, 1 watch), signing, R8, ABIs, release checks |
| `habitspen.android.test` | `:benchmark` | `com.android.test`, Macrobenchmark, baseline profile producer |
| `habitspen.quality` | applied by every plugin above | detekt, Lint options and `lintChecks(:tooling:lint-rules)`, `ModuleRules`, banned dependencies, dependency locking, test-count ratchet |

The plugins are Kotlin classes (`Plugin<Project>`), not precompiled script plugins, so they compile once and share `ModuleRules.kt`. Module build files hold only their plugin, `namespace` and the dependencies their §4 row allows.

### 7.4 Version catalog policy (`gradle/libs.versions.toml`)

1. **Every version lives in the catalog.** Build files use `libs.*` aliases only; G8 fails on any `"group:name:version"` string in a `*.gradle.kts`.
2. **Stable releases only.** A pre-release needs a row in the exceptions register ([02b §7](02b-coding-standards-and-slop-ban.md#7-exceptions-register)) with a reason and the condition that ends it.
3. **No dynamic versions**: no `+`, ranges, `latest.*` or `-SNAPSHOT`, anywhere in the graph (`failOnNonReproducibleResolution()`).
4. **One version per library family** (`sqlite`, `lifecycle`, `okhttp`…), Compose through its BOM. Aliases are kebab-case by family: `androidx-sqlite-bundled`.
5. **A new library needs** a stack row here or in its ADR, an OSI licence compatible with AGPL-3.0 and F-Droid (no closed binaries), the size gate passing (G9), and refreshed lock and verification files (§7.5).
6. **Updates** come with the existing monthly Dependabot group (a `gradle` entry for `/frontends/android`, added when the build lands). Dependabot doesn't refresh lock or verification files, so CI fails until an agent runs the single refresh command (§7.5) on that branch and reviews the diff; the owner then commits as usual.

### 7.5 Dependency verification and locking

- **Verification:** `gradle/verification-metadata.xml` records a SHA-256 for every artifact and plugin; Gradle refuses any jar not listed or not matching. CI also validates the wrapper jar (Gradle's wrapper-validation action, pinned by commit).
- **Locking:** `dependencyLocking { lockAllConfigurations() }` in strict mode writes a `gradle.lockfile` per module. The lock files make every transitive change visible in review, and they are what Trivy reads: `scripts/scan_vulnerabilities.sh` gains a scan of `frontends/android/**/gradle.lockfile`, so the CI rule *"fail on fixable high/critical CVEs"* covers the Kotlin app too.
- **One refresh command:** `./gradlew resolveAllDependencies --write-locks --write-verification-metadata sha256` (task `resolveAllDependencies` from `build-logic` resolves every configuration).

### 7.6 Build types, signing and output

- **Build types:** `debug` (StrictMode with death penalty; cleartext only to `localhost`, `127.0.0.1` and `10.0.2.2` through a debug network security config) and `release` (R8 full mode, resource shrinking, HTTPS only). Benchmark builds come from the baseline profile plugin.
- **Signing** works as in the Flutter build: `key.properties` or Gradle's injected signing (phone-test installs), and release stops with a message when neither is present. `-Phabitspen.unsignedRelease=true` makes an unsigned release APK for independent and F-Droid builders; there is never a debug-key fallback.
- **ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86_64` (the only native code is the bundled SQLite). Play receives an `.aab`; direct installs get per-ABI APKs.
- **Identity:** `applicationId com.habitspen.app`, `allowBackup="false"`, `fullBackupContent="false"`, launcher `com.habitspen.app.MainActivity` (ADR 0001 rule 2), all checked on the merged release manifest (G9).

---

## 8. Changes to the 01 Sketch

The charter's module names are replaced as follows; [01 §6](01-charter-and-parity.md#6-parity-inventory)'s module column uses the new names.

| 01 said | Now | Why |
|---|---|---|
| `:core:model` held all rules | `:core:model` + `:core:scoring`, `:core:routine`, `:core:groups`, `:core:limits`, `:core:sync-protocol`, `:core:importer` | each rule set is tested alone against its `shared/` file, and `:wear` takes only what it needs |
| `:core:device` | `:core:security` (lock, session), `:core:reminders` (alarms, sounds, vibration), `:app` (60 Hz, recents, file picker) | different owners, different tests |
| `:feature:editors` | inside `:feature:tiles` | the editors manage what the Tiles tab lists; Today, the Habit page and Settings open them through `:app` |
| `:feature:habit` | inside `:feature:stats` | the Habit page is that habit's history and stats |
| `:feature:account` | `:feature:auth` and `:feature:onboarding` | the welcome preview has nothing to do with logging in |
| phone↔watch shapes in `:core:model` | `:core:watch-protocol` (M2) | `:core:model` stays free of every library |
| — | `:core:ui`, `:core:testing`, `:core:testing-android`, `:tooling:lint-rules` | shared composables, shared fakes, project lint checks |

---

## 9. Choices Told & Open Questions

| ID | Choice (object if you disagree) |
|---|---|
| **C6** | When Android closes the app in the background to free memory, the Kotlin app reopens on the page and the unsaved editor text the person left, behind the lock screen when App Lock is on. Flutter `4.1.0+42` restarts on Today instead; nothing else changes ([ADR 0005](adr/0005-navigation-and-state.md)). |
| **C7** | The monthly update pull request will fail CI for the Kotlin app until an agent refreshes its dependency lock files with one command; that check is what blocks a tampered or vulnerable library ([§7.5](#75-dependency-verification-and-locking)). |

- **Q1** (only fixes in Flutter during the rebuild, or new features too) is still open; nothing in this step depends on it.
- **Q3** (watch only with the Google Play version) is still open, and this architecture works either way: with **yes**, `:wearlink` ships only in the `play` flavour; with **no**, the watch would have to reach the server itself, which the Wear documents would add inside `:wear` without changing any phone module.
- **Q2** and **Q4** shape the widget and Wear documents, not the module structure.
