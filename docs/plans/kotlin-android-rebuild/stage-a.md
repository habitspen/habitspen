# Stage A: Foundation, Slice by Slice

Written 22 Dec 2026 · status: **built, checked and repaired** ([results](stage-a-check.md)) · brief: [stages.md](stages.md#stage-a--foundation). For the sessions that build and check Stage A. The versions, the Gradle project, the checks, the phone script and the CI job are in [stage-a-setup.md](stage-a-setup.md). This file says what each slice builds and settles what the older documents left open. It repeats none of them: a rule named here with a link is written there.

---

## 1. What Stage A Ends With

**Habits Pen (new)** opens on a plain test screen. You type a habit's name, tick it, see the day's score and the habit's streak change, go back a day and tick that one too, close the app, open it again: everything is still there. The screen is deleted in Stage B. The project, the rules, the database and `HabitStore` stay.

**Rows:** SH-13, SH-16 to SH-20, SY-01, the storage side of SY-07. Where each is proven: [§4](#4-what-proves-it).

---

## 2. What Is Decided Here

### 2.1 Modules from the start

Only modules that Stage A fills. The others in [02 §2](02-system-architecture.md#2-module-tree) are not created, not even empty.

| Module | From slice | Kind |
|---|---|---|
| `build-logic`, `:tooling:lint-rules`, `:app` | A1 | included build · JVM · Android application |
| `:core:model`, `:core:testing` (tests only) | A2 | JVM |
| `:core:domain` | A3 | JVM |
| `:core:database` | A5 | JVM ([ADR 0015](adr/0015-database-module-is-plain-jvm.md)) |
| `:core:data` | A6 | JVM |

### 2.2 Who does what when something is saved

| Part | Module | Does | Never does |
|---|---|---|---|
| `HabitsDb` | `:core:database` | opens and checks the file, owns the two connections, holds all SQL, turns rows into records | decide a rule |
| `WriteGate`, `WriteTx`, `ChangeSet`, `MetaKey` | `:core:database` | one write at a time; begins, commits or rolls back; notes what really changed | know what a snapshot is |
| `HabitStore`, `Snapshot`, `Figures` | `:core:data` | checks limits, calls the gate, builds and publishes the snapshot, keeps the figures | contain SQL |

The gate's shape is in [04c §4.1](04c-accounts-writes-and-privacy.md#41-shape). `HabitsDb`'s constructor only stores its parameters (`file`, `io`, `freeBytes`); the file is opened inside `exclusive { open() }`, so building `AppGraph` touches no disk.

### 2.3 Without an account from the first start

Stage A has no Welcome screen and no log-in, so the test screen calls `startGuest()` when the phone is signed out. That is what **Start without an account** does today (`app_controller.dart`, `startGuest`), and Stage B's Welcome screen will call the same function.

- `mode` absent → `Mode.SIGNED_OUT`; `mode = guest` → `Mode.GUEST`. `SIGNED_IN` arrives with Stage E, and with it the session check of [04c §1.2](04c-accounts-writes-and-privacy.md#12-what-each-open-does-identitymatrixtest-one-case-per-row). Until then `open()` goes from *finish a cut-short wipe* straight to *load the snapshot*.
- At every open of a guest's phone a missing main journal is made, as `AppController.start` does: name `Journal`, colour orange, main, position 0, unsent (`dirty = 1`). A missing `welcome_seen` is set to `1` there too.

### 2.4 `HabitStore` in Stage A

```kotlin
public class HabitStore(db: HabitsDb, clock: Clock, writer: CoroutineDispatcher, figureBudgetBytes: Long)
```

No network and no session parameter: [ADR 0004](adr/0004-dependency-injection.md)'s sample shows them, and Stage E adds them.

| Function | Does exactly | Flutter |
|---|---|---|
| `state: StateFlow<StoreState>` | `Opening`, `CannotOpen(problem)`, `Ready(snapshot)` | — |
| `open()` | starts opening in the store's own scope and returns; does nothing while `Opening` runs or when `Ready`. **Try again** calls it too | `AppController.start` |
| `suspend startGuest()` | nothing unless signed out. One `exclusive`: the wipe of [04 §7](04-persistence-and-upgrade.md#7-wipe-and-account-switch), and **in the same transaction as its deletes** `welcome_seen = 1`, `mode = guest` and the main journal, so a stop in between can't leave half | `startGuest` |
| `suspend addHabit(new: NewHabit)` | `ActiveHabits(ADD)`, then `Habits`; name and description trimmed; one schedule part from `startDate`; position after the highest one, archived habits included, at most 100,000; stamped; unsent | `addHabit` |
| `suspend logEntry(habit, day, value, note = null)` | value held to 0..100; check-off and avoid store 100 from 100 up, else 0; `note = null` keeps the note that is there; stamp newer than the old one; never refused for a limit | `logEntry` |
| `suspend clearEntry(habit, day)` | stores the deletion and gives back the entry that was there, for Undo; nothing logged → nothing written, nothing published | `clearEntry` |
| `suspend setDayNote(day, note)` | trimmed; empty = deletion; empty with none stored → nothing | `setDayNote` |
| `suspend dayNote(day)`, `suspend entryNote(habit, day)` | read on the reader connection | `db.dayNote`, `db.entry` |
| `suspend wipe(reason)` | [04 §7](04-persistence-and-upgrade.md#7-wipe-and-account-switch). Stage A knows two reasons: `DELETE_GUEST_DATA`, `START_WITHOUT_ACCOUNT`; the others of [04c §3](04c-accounts-writes-and-privacy.md#3-when-data-may-be-deleted) come with Stage E | `_wipePhone` |
| `trimMemory()` | [04 §9](04-persistence-and-upgrade.md#9-memory-pressure); runs in the store's scope | `trimMemory` |

- **`WriteResult<T>`**, sealed: `Saved(value: T)`, `Refused(refusal: LimitRefusal)`, `Failed(problem: OpenProblem)`, and `Gone`: the habit was deleted between the tap and its turn at the gate. Nothing is written then; Flutter would store an entry for a habit that no longer exists.
- **`NewHabit`**: `name`, `kind`, `weekdays`, `startDate`, and with Flutter's defaults `importance` (Medium), `description` (empty), `reminderTime` (none), `color` (blue), `icon` (automatic), `tileSize` (compact), `routineIds` (none), `groupId` (none).
- **`Snapshot`** offers the figures as functions, named as `Repository` names them: `dayView(day)`, `scores(start, end)`, `habitStats(today)`, `streaksOn(day)` (Flutter `streakStats`), `perfectRunBefore(day)`, `earliestDataDay(today)`. Each asks `Figures` first ([04 §8.1](04-persistence-and-upgrade.md#81-what-a-snapshot-holds)). Mood figures come with Stage C.
- **`figureBudgetBytes`** is worked out by `AppGraph`: `min(memoryClass × 1 MB / 16, 16 MB)`.
- **Not here:** editing, archiving, deleting and reordering habits, and every write for routines, Groups, journals and prompts. They come with the screen that calls them (Stages B and C). The tables, upserts and `ChangeSet` flags for all of them are in A5, so patching is tested with every kind of row now.

### 2.5 Dates as text (SH-13)

`DateText.kt` in `:core:model`. English names from fixed lists, as in Flutter, never `DateTimeFormatter` with a locale: its short names differ between Java and Android versions (*Sep* or *Sept*).

| Function | Gives | Flutter | First used |
|---|---|---|---|
| `dayMonthYear(day)` | `14 Jan 2027` | `dates.dart` `dayMonthYear` | E |
| `dateTimeShort(moment, clock)` | `Nov 19, 14:05`; other year: `Nov 19, 2025, 14:05` | `dates.dart` `dateTimeShort` | E |
| `dayMonth(day)` | `5 Nov` | `stats_view.dart` `shortDateLabel` | C |
| `dayMonthYearLong(day)` | `25 November 2026` | `stats_view.dart` `throughDate` | C |
| `monthYear(month: YearMonth)` | `November 2026` | `monthTitle`, `monthYearLabel` | B |
| `monthDay(day, withYear)` | `Nov 15`, `Nov 15, 2025` | `today_view.dart` `shortMonthDay` | B |
| `weekdayMonthDay(day, today)` | `Sunday, November 15`; other year: `Sunday, November 15, 2025` | `today_view.dart` `longWeekdayMonthDay` | **A2** |
| `weekRange(first, last, today)` | `Nov 9 – Nov 15`; both in one other year: `Nov 9 – Nov 15, 2025`; across a new year: `Dec 29, 2025 – Jan 4, 2026` | `today_view.dart` `weekRangeText` | B |
| `WEEKDAY_SHORT`, `WEEKDAY_LONG`, `MONTH_SHORT`, `MONTH_LONG` | `Mon`…, `Monday`…, `Jan`…, `January`… | the lists in the same files | A2 |

The dash in `weekRange` is an en dash with a space on each side. **Texts that contain other words** are string resources and come with their screen, built on the functions above: *Every day / Weekdays / Weekends* (`describeWeekdays`, B), *This week / Last week* (`weekLabel`, B), *Today, 25 Nov / Yesterday, 24 Nov* (`longDateLabel`, C), *just now / 5 minutes ago* (`timeAgo`, C).

### 2.6 Which checks exist when

A check is written in the first slice whose code it can catch. Gates and rule IDs: [02b](02b-coding-standards-and-slop-ban.md).

| Slice | Gates switched on | Project lint checks |
|---|---|---|
| A1 | G1, G2, G3, G4, G5, G8; G7 with the test-count ratchet; in CI also the wrapper check | HP04 names · HP08 reasons for suppressing · HP09 file length |
| A2 | Kover floor 90 / 85 for `:core:model` | HP05 interfaces · HP06 exposed mutable state · HP11 glossary words · HP13 code points |
| A3 | the same floor for `:core:domain` | — |
| A5 | floor 80 / 70 for `:core:database` | HP14 SQL constants · HP10 with the rows `androidx.sqlite`, `HabitsDb`, the phone's own SQLite, `Mutex` / `synchronized`, `CoroutineScope` / `Channel` / `MutableSharedFlow` |
| A6 | floor 80 / 70 for `:core:data` | — |

**Waiting, with the stage that needs them:** G6 Compose stability, HP01, HP02, HP03, HP12, Robolectric and screenshot tests → B. HP07 log messages → the first `Log` call. Each other HP10 row → the stage its API arrives. G9's merged-manifest check → D (receivers and permissions). G9's size budget and G10 → F. Empty checks would cost work and catch nothing.

### 2.7 Reading the shared files

The tests read `shared/` and three server files where they are. Two system properties are set by `habitspen.quality` for every test task: `habitspen.shared` (`<repo>/shared`) and `habitspen.backend` (`<repo>/backend/app`). `SharedFiles` in `:core:testing` is the only code that reads them.

**The files are declared as inputs of the test task.** Without that, Gradle sees unchanged Kotlin code and skips the tests, or takes their result from its cache, after `scoring-cases.json` has changed: green without having looked. The CHECK part tries it: change one expected number, run `check` again, see it fail, put the number back.

---

## 3. The Slices

Every slice: read [02b](02b-coding-standards-and-slop-ban.md) and the documents named (three at most), build only what is listed, finish with `./gradlew check` green and the `preview` build opened on a phone ([stage-a-setup.md §6](stage-a-setup.md#6-the-phone-script)). Branch names: `feat/kotlin-a1-project` and so on. A slice whose test finds that this plan is wrong stops and says so.

### A1 · The project, its checks, an app that says hello

- **Read:** [stage-a-setup.md](stage-a-setup.md), [02 §4, §6, §7](02-system-architecture.md#7-build-system), [ADR 0001](adr/0001-directory-and-cutover.md) rules 1–3.
- **Owns:** everything under `frontends/android/` that isn't `core/`; the `android` job in `.github/workflows/ci.yml`; the `gradle` entry in `.github/dependabot.yml`; `.gitignore`, `.gitattributes`; the documents of [stage-a-setup.md §8](stage-a-setup.md#8-what-the-repositorys-documents-say).
- **The app:** `HabitsApplication` (StrictMode with `penaltyDeath` in `debug`), `AppGraph` (empty but for the dispatchers), `MainActivity` with one centred line, *Hello from Habits Pen (new)*, white background, black text, no Material. Label **Habits Pen (new)** for `debug` and `preview`, today's launcher icon copied from `frontends/mobile/android/app/src/main/res/` (Lint stops a build without one). The manifest also names `android:dataExtractionRules`, a file that excludes everything from cloud backup and from phone-to-phone transfer: Lint asks for it from Android 12 on, where `allowBackup="false"` alone doesn't stop a transfer.
- **Tests:** a Lint unit test per check, with one case it flags and one it allows; `ModuleRulesTest` and `BannedDependenciesTest` in `build-logic` (a forbidden edge and a banned coordinate fail with the message of [02 §4](02-system-architecture.md#4-module-dependency-allowlist)); `VersionCodeTest` (`5.0.0` → 5000000).
- **Prove each gate once by breaking it,** then undo: a `!!`, a badly formatted line, a class called `DayHelper`, `testImplementation` of `io.mockk`, a version string in a build file, a deleted test. The log lists what each one printed.
- **On the phone:** *Habits Pen (new)* beside today's app; it opens on both the A15 and the A01.

### A2 · Records, days, texts (`:core:model`)

- **Read:** [03 §1–§6 and §8](03-domain-core-spec.md), this file §2.5 and §2.7, [ADR 0006](adr/0006-text-follows-flutter.md).
- **Owns:** `core/model/`, `core/testing/` (`SharedFiles`, `MutableClock`), four lint checks, their `ModuleRules` rows.
- **Leave out:** `StoredSession` (Stage E).
- **Tests:** `ColorKeyTest`, `IconKeyTest`, `BuiltInPromptsTest`, `WireDefaultsTest`, `TextTest`, `TagsTest`, `DaysTest` ([03 §8](03-domain-core-spec.md#8-tests-and-checks)), and `DateTextTest`: every example of §2.5, each month and weekday name, 29 Feb 2028, 31 Dec and 1 Jan, `dateTimeShort` under two time zones.
- **On the phone:** the hello line becomes today's date, for example *Tuesday, December 22*. After changing the phone's date it is right again when the app is reopened.

### A3 · Scores and streaks (`:core:domain`, packages `scoring`, `limits`)

- **Read:** [03b §1, §2, §5](03b-domain-rules-spec.md), [03 §7.1](03-domain-core-spec.md#71-numbers), `backend/app/services/scoring.py`.
- **Owns:** `core/domain/` package `scoring`, and `Limits.kt` in package `limits` with the numbers of 03 §7.1.
- **Tests:** `ScoringCasesTest` (all 112 cases, one test each), `StreakTableTest`, `ShortenScheduleTest`, `PerfectRunTest`, `TileStreakTest`, `DayNumbersTest`, `LimitsMatchServerTest`. Port the inputs of Flutter's `streak_table_test.dart` and of *perfectRunBefore caps history* in `repository_test.dart`.
- **Never** make a failing shared case pass by changing the case, the server or the tolerance. It goes to the owner.
- **On the phone:** a second line, worked out by the real rule on the phone's processor: *3 of 4 habits done: 75.0*.

### A4 · Routines, Groups, limits (`:core:domain`)

- **Read:** [03b §3, §4, §5](03b-domain-rules-spec.md), [03 §2.1, §7.2, §7.4](03-domain-core-spec.md#72-checks-in-flutters-order).
- **Owns:** packages `routine`, `groups`; the checks, `nextPosition`, `nextStamp` and `clampTypedText` in `limits`.
- **Leave out:** `planReminders` (Stage D), the texts of refusals (Stage B, `:core:ui`), the by-operation limits of 03 §7.5 that need files or a server (C, E).
- **Tests:** `RoutineCasesTest` (9 timeline and 11 Current cases), `MembershipTest`, `GroupsTest`, `LimitChecksTest`, `ClampTypedTextTest`, `DomainPackagesTest`. Port `routine_test.dart` and the *names* and *parts* groups of `groups_test.dart`.
- **On the phone:** nothing new; the app still opens.

### A5 · The database and the write gate (`:core:database`)

- **Read:** [04 §2–§5, §7, §10](04-persistence-and-upgrade.md), [04c §4, §5](04c-accounts-writes-and-privacy.md#4-the-write-gate), [ADR 0009](adr/0009-write-gate.md).
- **Owns:** `core/database/`: `HabitsDb`, one file per table with its `*Sql` object, row and mapper, `Schema.kt`, `OpenDecision.kt`, `OpenProblem.kt`, `WriteGate.kt`, `WriteTx.kt`, `ChangeSet.kt`, `MetaKey.kt`; `TempHabitsDb` in `:core:testing`; two lint checks.
- **SQL to port from `local_db.dart`:** the eight `_put` upserts, the snapshot reads of [04 §4](04-persistence-and-upgrade.md#4-reading-and-writing-rows), one entry with its note, one day note, `meta` get, set and remove, the wipe in Flutter's table order.
- **Leave out until it is called:** `markUploaded`, `startFresh`, `dirtyCount` and the guest-move statements (E), journal pages and counts (C), the stage file (C), schema steps above 1.
- **Tests:** `SchemaTest`, `OpenDecisionTest`, `OpenProblemTest`, `CrashRecoveryTest`, `UpsertSqlTest`, `QuietWriteTest`, `EveryStatementPreparesTest`, `HabitOrderTest`, `MetaKeyTest`, `GateStepsTest` ([04 §10](04-persistence-and-upgrade.md#10-tests-and-checks), [04c §4.5](04c-accounts-writes-and-privacy.md#45-tests)). `CrashRecoveryTest` also starts a second Java process that writes rows, is killed with `destroyForcibly()` between two commits and in the middle of one, and reopens the file: every committed row is there, no half one. `OpenProblemTest` also shows that the reader refuses an `INSERT` and a checkpoint ([04 §2](04-persistence-and-upgrade.md#2-the-file-and-its-connections)).
- **On the phone:** a third line, *Habits saved: 0*, read from the real file. This is the first time the bundled SQLite runs on both phones, and the A01 needs the 32-bit one.

### A6 · `HabitStore`: the copy in memory (`:core:data`)

- **Read:** this file §2.2–§2.4, [04 §7–§10](04-persistence-and-upgrade.md#7-wipe-and-account-switch), [04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate).
- **Owns:** `core/data/`: `HabitStore`, `StoreState`, `Snapshot`, `Figures`, `WriteResult`, `NewHabit`, `WipeReason`.
- **Tests:**
  - `DayViewStoreTest`: the 8 `days` cases through the store.
  - `PatchingTest`: port of `repository_cache_test.dart`, plus rows of all eight tables arriving mixed in one turn, note-only changes, a habit deleted with its entries and linked journal entries. After every step the patched figures equal those of a store freshly opened on the same file.
  - `TickCostTest`: after a tick, every list and every other habit's log is the same object as before, and `Figures` recomputed only the ticked habit (counted through its hook, not timed).
  - `WriteGateTest`: 1,000 seeded orders with cancellations. `WriteGateThreadsTest`: 2,000 ticks from four real threads, then the reopened file equals the snapshot.
  - `StoreLimitsTest`: habit 512 and 513, 1,024 and 1,025, restored room after archiving; a tick with 365,000 stored values is saved.
  - `TrimMemoryTest`, `WipeTest`, `LongScheduleStoreTest` (Stage A part), `StartGuestTest` (stopped at each step and reopened), `DayNoteTest` (SY-07).
  - Port from `repository_test.dart`: *day view scores by importance*, *every change is queued*, *editing the value keeps the note*, *check and avoid values are stored as 0 or 100*, *each edit gets a newer timestamp*, *clearEntry hands back*, *addHabit clamps position*.
- **On the phone:** *Habits saved: 0* now comes from the store; nothing else changes.

### A7 · The test screen and the "can't open" screen (`:app`)

- **Read:** this file §2.3 and §2.4, [04 §5.3](04-persistence-and-upgrade.md#53-the-cant-open-screen-choice-c9), [02 §5.2–§5.4](02-system-architecture.md#52-the-single-writer-contract).
- **Owns:** `:app` packages `trial` (deleted in Stage B) and `cannotopen` (stays).
- **The test screen,** plain text and boxes, one scrolling column: `◀` date `▶` (`weekdayMonthDay`, not past today) · *Score 75.0*, or *Nothing due* · *x of y done* · *Perfect-day streak: n* · per habit its name, type, value, *streak n* and one button · a name box, a type button (Check-off → Percentage → Avoid) and **Add**. The button gives a check-off or avoid habit 100, a percentage habit 10 more (after 100 it starts at 0), and a second button clears the day. New habits are due every day and start today. A refusal shows its class name; the real texts come in Stage B.
- **The "can't open" screen** exactly as 04 §5.3, its texts in `strings.xml`.
- **Splash:** `core-splashscreen` stays up until the state leaves `Opening`. The logo's own animation is Stage B.
- **`onTrimMemory`** as [04 §9](04-persistence-and-upgrade.md#9-memory-pressure).
- **Tests:** `OpenProblemTextTest`: each `OpenProblem` gives its text and code. `TrialViewModelTest`: add, tick, step back a day, tick, clear.
- **On both phones, written in the log with screenshots:**
  1. Add four habits, tick three: *75.0*. Tick the fourth: *100.0*, and the streaks say 1. Go back a day, tick: today's streak says 2.
  2. Close the app and open it. Then `adb shell am force-stop com.habitspen.app.next` right after a tick, and open it: the tick is there.
  3. Aeroplane mode on: everything works the same (SY-01).
  4. `debug` build: overwrite `databases/habits.db` with text through `run-as`, open: *Habits Pen can't open your data*, code `DB-CORRUPT`, and the file's bytes are unchanged. Put the old file back, **Try again**: the habits are there.
  5. Today's app and its data are untouched beside it.

---

## 4. What Proves It

| Row or question | Slice | Test |
|---|---|---|
| SH-13 dates | A2 | `DateTextTest`, `DaysTest` |
| SH-16 memory | A6, A7 | `TrimMemoryTest`; on the phone `adb shell am send-trim-memory com.habitspen.app.next BACKGROUND`, same figures after |
| SH-17 scoring | A3, A6 | `ScoringCasesTest`, `StreakTableTest`, `DayViewStoreTest` |
| SH-18 routines · SH-19 Groups | A4 | `RoutineCasesTest`, `MembershipTest` · `GroupsTest` |
| SH-20 limits | A3, A4, A6 | `LimitsMatchServerTest`, `LimitChecksTest`, `StoreLimitsTest` |
| SY-01 saved on the phone first | A5–A7 | `CrashRecoveryTest`, `WriteGateTest`, phone steps 2 and 3 |
| SY-07 day notes, storage | A5, A6 | `DayNoteTest`, `PatchingTest` |
| shared cases really read | A2, A3 | `SharedFiles` with declared inputs (§2.7); the CHECK trial there |
| two writes at once, a cancelled write, killed between two | A5, A6 | `WriteGateThreadsTest`; `GateStepsTest`, `WriteGateTest`; `CrashRecoveryTest`, phone step 2 |
| a tick changes one habit's figures; patched = fresh | A6 | `TickCostTest`, `PatchingTest` |
| Gate 1 **C3** exclusive writes | A5, A6 | the compiler (a `suspend` call in `turn { }` doesn't compile), the gate tests |
| **C6** the past never changes | A3, A6 | `long_schedules` in `ScoringCasesTest`, `ShortenScheduleTest`, `LongScheduleStoreTest` |
| **H2** refused files untouched | A5 | `OpenProblemTest`, `CrashRecoveryTest` |
| **H9** figures within a budget | A6 | `TrimMemoryTest` with 1,024 habits of ten years |
| **H10** value and note changes apart | A5, A6 | `QuietWriteTest`, `PatchingTest` |

---

## 5. Choice Told

| ID | Choice (object if you disagree) |
|---|---|
| **C20** | The check of the new app runs on GitHub with every push but doesn't hold back the website: until Stage F nobody depends on this app, so a mistake in it shouldn't stop a repair of the server. From Stage F on it does, like the check of today's app ([stage-a-setup.md §7](stage-a-setup.md#7-the-ci-job)). |

No questions for the owner.
