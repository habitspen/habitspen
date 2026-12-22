# Kotlin Android & Wear OS Rebuild — 03b: Domain Rules (Scoring, Routines, Groups)

Step 3 of 12 · written 20 Dec 2026 on branch `docs/kotlin-domain-core-spec` · status: **draft**, revised 22 Dec 2026 for the [Gate 1 audit](gate-1-resolution.md), companion to [03](03-domain-core-spec.md).

The rules behind scores, streaks, the routine timeline and Groups, as pure Kotlin. The records, days, text functions and limits they use are in [03](03-domain-core-spec.md). **Scoring must stay identical** to `backend/app/services/scoring.py`, `frontends/mobile/lib/core/scoring.dart` and the web's `habits.ts`: a case that fails is a disagreement with the server, a question for the owner, never settled by changing one copy. Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Day Numbers Inside the Rules

Public functions take and return `LocalDate`. Inside, walks over history use **epoch days** (`toEpochDay().toInt()`, 10,957 to 47,846 within the day bounds), so one step is an integer add: no date object, no map lookup, nothing a time zone or leap year can move. This replaces Flutter's ±1-day memo of `addDays`.

- **Weekday of an epoch day:** `floorMod(epochDay + 3, 7)`, Monday 0 (1970-01-01 was a Thursday). It equals `LocalDate.weekdayIndex` for every day in the bounds (`DayNumbersTest` checks all 36,890).
- **`HabitLog`** (`scoring`): one habit's logged values, immutable: ascending epoch days in an `IntArray` and values 0..100 in a `ByteArray`. `HabitLog.of(entries)`, `valueOn(day): Int?` (binary search), `firstDay: LocalDate?`, `with(day, value: Int?)` (a copy: a tick or an un-tick). `:core:data` builds one per habit from the snapshot and patches only the ticked habit's, as Flutter's `_valuesCache` does.
- **Walks** keep a cursor into the log and into the plan's segments and move both forward (or backward) with the day.

---

## 2. Scoring (`:core:domain`, package `scoring`)

### 2.1 Public API

```kotlin
public const val MAX_HISTORY_DAYS: Int = 3660         // streaks never look further back
public const val MAX_SCHEDULE_SEGMENTS: Int = 60

public class Plan(habit: Habit) {                    // made once per habit per snapshot
    public val kind: HabitKind = habit.kind
    public val importance: Int = habit.importance.wire
    public fun isScheduled(day: LocalDate): Boolean
}
public data class Counted(val kind: HabitKind, val importance: Int, val value: Int?)   // one habit that counts that day
public data class DayTotals(val score: Double?, val due: Int, val done: Int, val complete: Int, val logged: Int) {
    val isPerfect: Boolean get() = due > 0 && complete == due
}
public data class DayItem(val habit: Habit, val value: Int?, val hasNote: Boolean)   // the note's text is read when shown (04 §8.1)
public data class DayView(val day: LocalDate, val items: List<DayItem>, val totals: DayTotals)
public data class DayPoint(val day: LocalDate, val totals: DayTotals)
public data class Streaks(val current: Int, val best: Int)
public data class WindowStats(val rate: Double?, val average: Double?)
public data class HabitStats(
    val streaks: Streaks, val rate7: Double?, val rate30: Double?, val rate90: Double?,
    val average7: Double?, val average30: Double?, val average90: Double?, val totalDone: Int,
)
public data class TileStreak(val count: Int, val lit: Boolean)

public fun oneDecimal(numerator: Long, denominator: Long): Double
public fun isSuccess(kind: HabitKind, value: Int?): Boolean
public fun isComplete(value: Int?): Boolean
public fun dayScore(items: List<Counted>): Double?
public fun dayTotals(items: List<Counted>): DayTotals
public fun dayView(day: LocalDate, habits: List<Habit>, logs: Map<HabitId, HabitLog>, withNote: Set<HabitId>): DayView
public fun dayPoints(habits: List<Habit>, logs: Map<HabitId, HabitLog>, start: LocalDate, end: LocalDate): List<DayPoint>
public fun streaks(plan: Plan, log: HabitLog, today: LocalDate): Streaks
public fun windowStats(plan: Plan, log: HabitLog, today: LocalDate, window: Int): WindowStats
public fun habitStats(habit: Habit, log: HabitLog, today: LocalDate): HabitStats
public fun earliestDataDay(habits: List<Habit>, logs: Map<HabitId, HabitLog>, today: LocalDate): LocalDate
public fun perfectRunBefore(day: LocalDate, habits: List<Habit>, logs: Map<HabitId, HabitLog>): Int
public fun perfectStreakOn(view: DayView?, runBefore: Int): Int
public fun streakBefore(kind: HabitKind, currentStreak: Int, value: Int?): Int
public fun tileStreak(kind: HabitKind, streakBefore: Int, value: Int?): TileStreak
public fun changeWeekdays(schedule: List<ScheduleSegment>, weekdays: WeekdayMask, effectiveFrom: LocalDate): List<ScheduleSegment>
public fun shortenSchedule(schedule: List<ScheduleSegment>, startDate: LocalDate, maxSegments: Int = MAX_SCHEDULE_SEGMENTS): List<ScheduleSegment>?   // null: can't without changing a day
public class StreakTable private constructor(/* first day, runs, bests, plan, log */) {
    public fun on(day: LocalDate): Streaks?
    public companion object { public fun build(plan: Plan, log: HabitLog, today: LocalDate): StreakTable? }
}
```

`habits` is always the snapshot's live habits in Habit order, **archived ones included** (an archived habit still counts on a day it was logged). Importance counts as `Importance.wire` (1, 2, 3), the server's `weight`.

### 2.2 The rules, exactly

| # | Rule | Port of |
|---|---|---|
| 1 | **Plan.** Segments are the habit's (already normalized, [03 §2.3](03-domain-core-spec.md#23-from-the-wire-and-the-database)), or one segment (start date, every day) when it has none. `isScheduled(d)`: false before the start date; false on and after `archivedOn`; otherwise the mask is the **first** segment's (so days between the start date and a later first segment follow that segment), replaced by each segment starting on or before `d`; due when the mask has `d`'s weekday bit. | `Plan` |
| 2 | **Counts on a day:** something is logged, or it is scheduled. | `counts_on` |
| 3 | **`oneDecimal(n, d)`** = `((20n + d) / (2d)) / 10.0` in `Long` integer division; `require(n >= 0 && d > 0)`. Halves round up and no floating-point rounding happens before the last division, so 0.15 gives 0.2 and 99.95 gives 100.0 in all three languages. | `one_decimal` |
| 4 | **`isSuccess`:** nothing logged → false; percentage → value > 0; check-off and avoid → value ≥ 100. | `is_success` |
| 5 | **`isComplete`:** logged and value ≥ 100. | `DayTotals.complete` |
| 6 | **`dayScore`:** total importance 0 → `null`; else `oneDecimal(Σ importance × (value ?: 0), Σ importance)`. Nothing logged counts as 0. | `day_score` |
| 7 | **`dayTotals`:** `due` = habits counted, `done` = successes, `complete` = values ≥ 100, `logged` = values present. **Perfect day** = `due > 0 && complete == due`, never from the rounded score (one habit at 99% among 1,024 shows 100.0 and is not perfect). | `day_totals`, `is_perfect` |
| 8 | **`dayView` / `dayPoints`:** for each habit in order, include it when rule 2 holds; totals by rule 7. `dayPoints` gives every day from `start` to `end` inclusive. | `Repository.dayView`, `scores` |
| 9 | **`streaks`:** `first` = earlier of the start date and the first logged day, but not before `today − 3660`. Walk `d` from `first` to `today`: a success adds 1 to the run; otherwise a scheduled day resets it to 0, **except today when nothing is logged** (today is pending until it is over); `best` = the largest run seen. Days after `today` are ignored. | `streaks` |
| 10 | **`windowStats`:** for each of the `window` days ending today, skip a day with nothing logged that is today or not scheduled; otherwise count it as due, a success as done, and add its value (missing = 0). No due day → (`null`, `null`); else (`oneDecimal(100 × done, due)`, `oneDecimal(total, due)`). | `window_stats` |
| 11 | **`habitStats`:** streaks; rate and average over 7, 30 and 90 days (percentage habits show the 30-day average, H-02, S-04); `totalDone` = successes logged on or before today. | `_statsFor` |
| 12 | **`earliestDataDay`:** the earliest start date or logged day of any habit, at most `today`. | `earliestDataDay` |
| 13 | **`changeWeekdays`:** keep the segments starting before `effectiveFrom`; if the last kept one already has `weekdays`, return them; else append (`effectiveFrom`, `weekdays`). | `change_weekdays` |

### 2.3 Schedules: normalize, change, shorten

- **Normalize** (`:core:model`): of two segments starting on the same day the one listed last wins, then ascending by start: the server's `HabitIn` rule (owner's choice, prompt 10, recorded in `schemas.py`), and what Flutter's sort gives. Every `Habit` holds a normalized schedule ([03 §2.2](03-domain-core-spec.md#22-the-records)).
- **Change:** a weekday edit applies `changeWeekdays` from the day chosen in the editor, so earlier days keep their old schedule and past scores never move. **The owner made this absolute on 22 Dec 2026 (K7): the app never changes a past day.**
- **Shorten (K7, choice C8):** the server stores at most 60 parts per habit. A weekday edit saves `changeWeekdays(…)` as it is up to 60 parts; from the 61st on it saves `shortenSchedule(changeWeekdays(…), habit.startDate)`. These are the steps of the server's `compact_schedule` that can't change a day, and only those:
  1. Keep the last segment per start day; sort ascending.
  2. Of the segments starting on or before the start date keep only the last, then all later ones.
  3. Drop each segment whose weekdays equal the previous one's.
  4. From `i = 1`, while `i < size − 1` and too many: if segment `i` changes no due day inside its own window (`sameWindowDue`: when its window `[start_i, start_{i+1})` is 7 days or longer, its weekdays equal the previous segment's; when shorter, they agree on each weekday that occurs in the window), remove it, repeat step 3 and set `i = max(1, i − 1)`; else `i++`.
  5. Still too many → `null`.
- **Left out on purpose:** the server's other two steps, which drop parts older than 3,660 days before *tomorrow in UTC* and then the oldest parts. Both change which past days were due, and the first gives another answer from one day to the next. The phone therefore doesn't always store what the website would; it never needs to, because the server keeps any valid schedule of up to 60 parts as sent.
- **When it answers `null`:** the edit isn't saved and nothing changes: *"The days of <habit> have changed too many times to change them again without changing your past. Its days stay as they are."* Everything else in the editor can still be saved.

**Habits that already have more than 60 parts** (Flutter saves the 61st and the server then refuses the habit):

| Where | What Kotlin does |
|---|---|
| on the phone | read, shown, scored and ticked with every part; the file isn't rewritten at the upgrade |
| upload | `shortenSchedule` first; the shortened schedule is saved with a new stamp in the turn that reads the row. `null` → the habit and its entries wait on the phone, out of the upload, and **Data & sync** lists it: *"<habit> can't sync: its days changed too many times."* Never deleted |
| guest move, import into an account | shortened the same way; `null` → refused before anything is sent, naming the habit |
| backup and restore | written and read with every part, up to 4,000 ([04b §3.2](04b-backup-export-import.md#32-reading-and-checking-backupreader)) |

- **Fixtures (was prerequisite P1, done 22 Dec 2026):** `shared/scoring-cases.json` has the group `long_schedules`, generated by `backend/tests/scoring_cases.py`: 7 schedules of 60 and 61 parts, each with its `shortened` answer (or `null`) and the days that must be due, or not, both before and after. Backend tests also check 150 random schedules day by day.

### 2.4 `StreakTable`: O(1) streaks for any picked day

Today shows each Tile's streak as of the picked day. For today it uses `habitStats`; for any other day it reads the habit's table, so changing the day costs a lookup per habit, not a walk through its history (Flutter: 65 ms per day change on the A15 with 50 habits and 540 days before tables).

- **Build** `StreakTable.build(plan, log, today)`: `first` = earlier of the start date and the first logged day. Returns `null` when `first` is after today, **or when `first` is more than 3,660 days before today** (such a table could answer only days over ten years old, and every recent day falls back anyway; Flutter builds it and then falls back, with the same results and more memory). Otherwise two `ShortArray`s over `first..today` (at most 3,661 days, so values fit): walking forward, a success adds 1 to `run`, any other scheduled day resets it (here even an unlogged today: `on` corrects the last day), and `runs[i]`, `bests[i]` record the run and the best so far.
- **Lookup** `on(day)`: before `first` → (0, 0); `first` more than 3,660 days before `day`, or `day` after the table → `null`. Else with `i = day − first`: `runBefore` and `bestBefore` are `runs[i − 1]`, `bests[i − 1]` (0 when `i = 0`); `value` = the day's value; `current` = `runBefore + 1` on a success, 0 when the day is scheduled and logged without success, else `runBefore`; `best` = larger of `current` and `bestBefore`.
- **The caller** (`:core:data`) does `table?.on(day) ?: streaks(plan, log, day)`; results equal `streaks` on every day (§5).
- **Lifetime:** built lazily per habit, kept in the process's one figure cache; a tick drops only that habit's table; `trimMemory()` drops them all (SH-16). Worst case, archived habits included: 1,024 × 2 × 3,661 × 2 bytes ≈ 15 MB, so the cache's byte budget decides how many stay ([04 §8.1](04-persistence-and-upgrade.md#81-what-a-snapshot-holds)); a dropped table is rebuilt when next needed.

### 2.5 Perfect-day streak and Tile streaks

- **`perfectRunBefore(day)`:** 0 with no habits. `earliest` = earliest start date or logged day, not before `day − 3660`; 0 if that is after `day − 1`. Walk backward from `day − 1` to `earliest`: a day where no habit counts is skipped (neither breaks nor adds); a day that is not a perfect day stops the walk; a perfect day adds 1. (Owner's choice, 26 Nov 2026.)
- **`perfectStreakOn(view, runBefore)`:** no view or nothing due → `runBefore`; a perfect day → `runBefore + 1`; else 0. It is the *"N-day streak"* of the celebration (T-18).
- **`streakBefore(kind, current, value)`:** the streak before the picked day, from `habitStats` as of that day: nothing logged → `current`; a success → `max(0, current − 1)`; else 0.
- **`tileStreak(kind, before, value)`** (the flame and number on a Tile, T-07; matches web `streak.ts`):

| Kind | Lit, `before + 1` | Unlit, 0 | Unlit, `before` |
|---|---|---|---|
| Check-off | logged at 100 | — | anything else |
| Percentage | logged above 0 | — | anything else |
| Avoid | logged clean (100) | logged slip (0) | nothing logged |

### 2.6 Three different "done"s

| Function | True when | Drives |
|---|---|---|
| `isSuccess(kind, value)` (`scoring`) | percentage above 0; check-off or avoid at 100 | streaks, rates, `done`, the lit flame |
| `isComplete(value)` (`scoring`) | value at 100, any kind | *"x of y done"*, the Completed section, the perfect day and crown |
| `isFinished(kind, value)` (`routine`) | avoid logged either way; others at 100 | the routine timeline and cards (*"Done"*, *"x of y habits"*) |

A slipped avoid habit is finished for its routine but neither complete nor a success; a percentage habit at 40 is a success but neither complete nor finished.

---

## 3. Routines (`:core:domain`, package `routine`)

```kotlin
public fun isFinished(kind: HabitKind, value: Int?): Boolean
public enum class StopMark { NONE, NOW, NEXT }
public data class RoutineStop(                      // routine == null: the "Other" stop
    val routine: Routine?, val items: List<DayItem>, val mark: StopMark, val passed: Boolean, val featured: Boolean,
) {
    val total: Int get() = items.size
    val finished: Int get() = items.count { isFinished(it.habit.kind, it.value) }
    val left: Int get() = total - finished
    val complete: Boolean get() = left == 0
}
public fun routineTimeline(items: List<DayItem>, routines: List<Routine>, minute: Int?): List<RoutineStop>
public fun inDayOrder(routines: List<Routine>): List<Routine>
public fun currentRoutineIndex(routines: List<Routine>, minute: Int, due: Set<RoutineId>?): Int?
public fun routineDurationMinutes(time: RoutineTime?): Int?
public fun freeColor(routines: List<Routine>, colors: List<ColorKey>): ColorKey
public fun autoRoutineIcon(start: LocalTime?): IconKey
public fun resolveRoutineIcon(routine: Routine): IconKey
```

1. **Membership (multi-routine):** a habit belongs to every routine in its `routineIds` that still exists, and appears and counts in each of those stops. IDs of routines that no longer exist are ignored; a habit in no existing routine goes to the **Other** stop (`routine = null`).
2. **Timeline order** (`routineTimeline`, Flutter `routine()`): `routines` arrive in their stored order (position, name). Stops with habits and a start time, by start minute (equal times keep the routines' own order); then stops with habits and no start time, in that order; then Other if it has habits. Routines with no habits that day don't appear.
3. **A day other than today** (`minute == null`): every stop is passed, none marked or featured.
4. **Today, no timed stops:** the first stop that isn't complete is `NEXT` and featured.
5. **Today, timed stops:** `current` = the last timed stop starting at or before `minute` (−1 if none). Timed stops before `current` are passed. `current`, if not complete, is `NOW` and featured. The first not-complete timed stop after `current` is `NEXT`, featured only when there is no `current` or `current` is complete. Untimed stops and Other are never passed or marked today.
6. **`inDayOrder`:** routines with a start time by time (ties keep their order), then the rest in their order: Tiles, the Habit page, the habit editor and Today's cards list routines this way.
7. **`currentRoutineIndex`** (the **Current** pill, owner's choice 12 Dec 2026): the pool is the routines whose IDs are in `due`, or all when `due` is null or none are due. Of the pool's timed routines (none → `null`: callers use the featured card, else the first): a routine *runs* when it started at or before `minute` and has no end, an end equal to its start, an end before its start (it runs past midnight, so until midnight), or `minute` before its end. Pick the latest-starting running one; else the earliest one starting after `minute`; else the latest-starting one. Ties go to the earlier card.
8. **`routineDurationMinutes`:** end − start; 0 or no end → `null`; negative → + 1,440 (22:30–01:00 = 150). The editor writes *"4 h"*, *"1 h 30 m"*, *"45 m"* from string resources.
9. **`freeColor`:** the first of `colors` no routine has; `GRAY` (the accent) once all are taken.
10. **`autoRoutineIcon`:** no start → `clock`; before 05:00 or from 18:00 → `moon`; before 12:00 → `sunrise`; else `sun`. **`resolveRoutineIcon`:** the routine's icon when it is one of the 20, else `autoRoutineIcon(start)`.
11. **The reminder plan** (`planReminders`: due days, *first 3 + N more*, the 450 cap, ID ranges) also lives here ([02 §3](02-system-architecture.md#3-what-each-module-holds)) and is specified in the reminders document.

---

## 4. Groups (`:core:domain`, package `groups`)

As [ADR 0001 (groups)](../../adr/0001-groups-separate-from-routines.md) and owner decisions G5–G27 ([decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md)) say: a Group has only a name; a habit is in one Group or none; Groups arrange the habit list on Tiles and Today and nothing else.

```kotlin
public const val MAX_GROUP_NAME: Int = 40            // typed; schemas.py GroupName
public const val MAX_SYNC_GROUP_NAME: Int = 60       // accepted from sync; schemas.py SyncGroupName
public const val RESERVED_GROUP_NAME: String = "Completed"
public sealed interface GroupNameProblem {
    public data object Missing : GroupNameProblem; public data object TooLong : GroupNameProblem
    public data object Reserved : GroupNameProblem; public data class Taken(val existing: Group) : GroupNameProblem
}
public fun groupNameProblem(name: String, groups: List<Group>, renaming: GroupId? = null): GroupNameProblem?
public fun liveGroupId(habit: Habit, liveIds: Set<GroupId>): GroupId?
public data class HabitPart<T>(val group: Group?, val items: List<T>) {
    val key: String get() = group?.id?.value ?: "ungrouped"
}
public fun <T> habitParts(items: List<T>, groups: List<Group>, keepEmptyGroups: Boolean, groupOf: (T) -> GroupId?): List<HabitPart<T>>
public fun <T> inParts(items: List<T>, groups: List<Group>, groupOf: (T) -> GroupId?): List<T>
public sealed interface ReorderLine {
    public data class HabitLine(val habit: Habit) : ReorderLine; public data class Heading(val group: Group) : ReorderLine
}
public sealed interface ReorderResult {
    public data class Groups(val order: List<GroupId>) : ReorderResult
    public data class Habits(val order: List<HabitId>, val groupOf: Map<HabitId, GroupId?>) : ReorderResult
}
public fun reorderLines(habits: List<Habit>, groups: List<Group>): List<ReorderLine>
public fun reorderResult(lines: List<ReorderLine>, from: Int, to: Int): ReorderResult?
public fun movedGroupIds(groups: List<Group>, id: GroupId, by: Int): List<GroupId>?
public val HABIT_ORDER: Comparator<Habit>; public val GROUP_ORDER: Comparator<Group>; public val ROUTINE_ORDER: Comparator<Routine>
public fun sameNameJoins(account: List<Group>, phone: List<Group>): Map<GroupId, GroupId>
```

1. **Names** (G16, TL-05): with `t = name.trimWhiteSpace()`: empty → `Missing`; more than 40 code points → `TooLong`; `t.foldCase() == "completed"` → `Reserved`; another Group (not `renaming`) whose trimmed, case-folded name equals `t`'s → `Taken`. Renaming a Group to its own name in other capitals is fine. Texts (Flutter, verbatim, `:feature:tiles`): *"Type a name for the group."* · *"A group name can be up to 40 characters."* · *"\"Completed\" is used for done habits on Today. Choose another name."* · *"You already have a group called %1$s."* (the existing Group's name as stored). Up to 60 characters are accepted from sync (`SyncGroupName`), so a name typed elsewhere is never refused.
2. **A Group that no longer exists reads as none:** `liveGroupId` returns the habit's Group only when it is among the live ones.
3. **Parts** (G19): ungrouped habits first, when there are any, with no heading (key `"ungrouped"`); then each Group in Group order with its habits in the order given. Tiles keeps empty Groups (*"No habits"*, G15); Today leaves them out.
4. **Today** (G24, T-11): `inParts` sorts Tiles by part (ungrouped, then each Group in order), keeping their order inside a part. It orders both the not-done Tiles and the Completed section, which has one heading and no Group headings. Which Tiles are done: `isComplete` ([§2.6](#26-three-different-dones)).
5. **Order:** `HABIT_ORDER` = position, then name by `compareCodePoints`, then ID. `GROUP_ORDER` and `ROUTINE_ORDER` are the same on their own fields: Flutter's `ORDER BY position, name[, id]`. The database's queries use the same order ([04 §4](04-persistence-and-upgrade.md#4-reading-and-writing-rows)); the comparators order lists the store patches in memory. The added ID only fixes the order of two habits with equal position and name, which Flutter leaves to SQLite. **Known difference between the apps:** Groups with the *same position* can show in another order on the web, which sorts such names by the browser's language, and in the server's own list, which ignores capitals first. Kotlin follows Flutter; Reorder gives every Group its own position, so it only shows until the next Reorder.
6. **Reorder** (TL-03, G23): `reorderLines` = each part's heading (for a Group) followed by its habits. After moving line `from` to `to` (`null` when `to` is out of range or equal): a moved heading gives `Groups` with the headings' new order (its habits travel with it), or `null` when that order is unchanged; a moved habit gives `Habits`, the habits' new order with each habit in the Group of the last heading above it (none above: ungrouped). `movedGroupIds` (↑ ↓ on a heading) swaps a Group with its neighbour, `null` at an end.
7. **Same-name joining on a guest move** (GU-05, G27): the account's Groups in `GROUP_ORDER`; the first one per case-folded trimmed name wins. Each phone Group whose folded name matches maps to it; the store moves those habits there and removes the phone Group in one transaction (Flutter `joinSameNamedGroups`). If two offline devices create the same name, both Groups are kept (G27): nothing joins outside a guest move.

---

## 5. Tests and Checks

| Invariant | Check |
|---|---|
| All 112 cases of `shared/scoring-cases.json` pass: `one_decimal` 24, `is_success` 12, `scheduled` 14, `change_weekdays` 7, `long_schedules` 7, `day_score` 9, `days` 8, `streaks` 21, `window_stats` 10 | `ScoringCasesTest`: a JUnit 5 `@TestFactory`, one test per case named `<group>: <name>`, or `<group> #<index>` with the case's note when it has no name (the 24 `one_decimal` and 12 `is_success` cases don't); names unique, checked (the ratchet counts them); `value_runs` expanded first, then `values` win; numbers compared exactly as `Double`; `days` compares `counted` **in order** (the server's test does; Flutter's compares a set) |
| A group added to the file can't be skipped | the same test fails on any top-level key it doesn't read (besides `about`), and on any group with fewer than 5 cases |
| `StreakTable` equals `streaks` | each of the 21 `streaks` cases also through `build(…)?.on(today) ?: streaks(…)`; `StreakTableTest` (Flutter `streak_table_test.dart`): 18 habits of every kind, late starts, weekday changes, archiving, 60% random logs with a fixed seed, every habit on every day of 212, then again after two ticks; plus a habit started 4,000 days ago (no table, same numbers) |
| The day view through the real store | `DayViewStoreTest` (`:core:data`): the 8 `days` cases through `HabitStore` over a temporary `habits.db` file, as Flutter's test goes through its repository |
| Shortening never changes a day (K7) | the `long_schedules` group in `ScoringCasesTest`; `ShortenScheduleTest`: 1,000 seeded schedules of 61–200 parts compared day by day, with scores, before and after |
| A habit over 60 parts is kept everywhere | `LongScheduleStoreTest` (`:core:data`): opened from a Flutter file, ticked, edited, backed up, restored, uploaded shortened, held back when it can't be, refused by name in a guest move |
| Perfect-day streak, Tile streaks | `PerfectRunTest` (skipped empty days, 3,660-day cap, a day at 100.0 that isn't perfect), `TileStreakTest` (every kind × nothing, 0, 40, 100) |
| Epoch-day weekdays | `DayNumbersTest`: all 36,890 days in the bounds, under the zones `UTC`, `Pacific/Apia` (30 Dec 2011 doesn't exist there; the calendar day is still a Friday, as on the server and in Flutter), `Pacific/Kiritimati` and `America/New_York`: the same answers. The web counts that one day in Samoa as a Saturday: reported to the owner, not changed here |
| The 9 timeline and 11 Current cases of `shared/routine-cases.json` | `RoutineCasesTest`, routines sorted by position as Flutter's test does; plus Flutter's own `routine_test.dart` checks (day order of the shared routines, `freeColor`, times, the 22:30–01:00 duration) |
| Multi-routine membership | `MembershipTest`: a habit in two routines in both stops and counted in each; an unknown routine ID ignored; only unknown IDs → Other |
| Group rules | `GroupsTest` (Flutter `groups_test.dart` names and parts): `" HEALTH "` taken by `Health`; `İstanbul` taken by `istanbul`; `"completed"` reserved; 40 and 41 code points with emoji; renaming to own name; empty Groups on Tiles only; `reorderResult` and `movedGroupIds` cases of the web's `groups.test.ts`; same-name joins with two account Groups of one name; `MAX_GROUP_NAME` and `MAX_SYNC_GROUP_NAME` parsed from `schemas.py` |
| Habit order equals the database's | `HabitOrderTest` (`:core:database`): random names with emoji and U+E000–U+FFFF, equal positions; the query order equals `HABIT_ORDER`, `GROUP_ORDER` and `ROUTINE_ORDER` |
| No disagreement is "fixed" in one copy | a failing shared case blocks G7; the owner decides ([01 §1](01-charter-and-parity.md#1-charter) rule 5) |

Coverage floors 90% / 85% (02b §3.8). Each test's KDoc names its parity row: SH-17 scoring, SH-18 routines, SH-19 Groups, T-07, T-11, T-18, TL-03, GU-05.
