# Kotlin Android Rebuild — 03: Domain Core (Records, Days, Text, Limits)

Written 20 Dec 2026 · status: **ready to build**, revised 22 Dec 2026 for the [Gate 1 audit](gate-1-resolution.md), builds on [02](02-system-architecture.md) and [02b](02b-coding-standards-and-slop-ban.md).

The pure-Kotlin core that every screen and alarm share: the records, the day and clock rules, the text rules, journal tags and the one set of limits. Scoring, routines and Groups are in [03b](03b-domain-rules-spec.md). Why text is handled the Dart way, not the Kotlin way: [ADR 0006](adr/0006-text-follows-flutter.md). Words follow [GLOSSARY.md](../../../GLOSSARY.md).

---

## 1. Scope and Ground Rules

| Module | Holds | Ported from (`frontends/mobile/lib/`) | Checked against |
|---|---|---|---|
| `:core:model` | records, IDs, keys, days and the clock, text rules, tags, built-in prompts | `core/models.dart`, `core/dates.dart`, `core/journal_prompts.dart` | `shared/habit-icons.json`, `shared/journal-prompts.json`, `backend/app/schemas.py` |
| `:core:domain`, package `limits` | the numbers, the checks, typing caps, `nextPosition` | `data/repository.dart`, `ui/hp_controls.dart` | `backend/app/config.py`, `backend/app/schemas.py` |
| `:core:domain`, packages `scoring`, `routine`, `groups` | see [03b](03b-domain-rules-spec.md) | `core/scoring.dart`, `data/routine.dart`, `core/groups.dart` | `shared/scoring-cases.json`, `shared/routine-cases.json` |

1. **Flutter `4.1.0+42` is the reference** ([01 §1](01-charter-and-parity.md#1-charter)). Where Flutter and the server differ, Kotlin follows Flutter, except the told choices in [§9](#9-choices-told--questions).
2. **Pure.** These modules use only the Kotlin standard library and `java.time`, `java.util`, `java.text`; no I/O, no clock reads, no Android ([02 §4](02-system-architecture.md#4-module-dependency-allowlist) rule 5).
3. **Records hold live data only.** A deleted habit, routine, Group, entry, note, journal or prompt is never a record: deletion markers, `dirty` and `known` exist only as database rows and server shapes (`:core:database`, `:core:sync-protocol`). Flutter's `deleted` field and its `deletion()` copies are therefore not ported, and no rule has to skip deleted items.
4. **Wire strings become types at the edges.** Row and DTO mappers call the functions in [§2.3](#23-from-the-wire-and-the-database); inside the app there are no day strings, colour strings or time strings.
5. **Glossary names in code** (F27, HP11): `Group` (the brief's `HabitGroup`, a banned name), `Routine` (wire `categories`), `Habit.routineIds` (Flutter's `effectiveCategoryIds`), `importance` (wire `weight`), `PromptTopic` (the prompts file's `category`).

---

## 2. Records (`:core:model`, package `com.habitspen.core.model`)

### 2.1 IDs, stamps and positions

- **IDs are value classes over the wire string:** `HabitId`, `RoutineId`, `GroupId`, `JournalId`, `JournalEntryId`, `PromptId`, each `@JvmInline value class X(val value: String)`. They don't validate: test cases use IDs such as `"fajr"`; the server's UUID rule is checked where files and server replies are read (`:core:importer`, `:core:sync-protocol`).
- **New IDs:** `X.random()` returns `UUID.randomUUID().toString()`: a lowercase version-4 UUID from a secure random source, the same form as Flutter's `newId()`.
- **Change stamps:** `updatedAt: Long`, milliseconds since 1970 UTC, never shown. A write stamps `nextStamp(nowMs, previous) = max(nowMs, (previous ?: 0) + 1)` (Flutter `_stamp`), with `nowMs = clock.millis()`.
- **Positions:** a new habit, routine, Group, journal or prompt goes last: `nextPosition(existing) = if (existing.isEmpty()) 0 else min(existing.max() + 1, MAX_POSITION)` with `MAX_POSITION = 100_000` (`limits`).

### 2.2 The records

Every record is a `data class` of `val`s with read-only lists (F15); the Compose stability config lists `com.habitspen.core.model.**` and `kotlin.collections.List` as stable (G6).

```kotlin
public data class ScheduleSegment(val start: LocalDate, val weekdays: WeekdayMask) // due on these weekdays from start on

public data class Habit(
    val id: HabitId,
    val name: String,                                // trimmed, 1..100 code points
    val kind: HabitKind,                             // fixed once saved
    val startDate: LocalDate,
    val schedule: List<ScheduleSegment>,             // starts strictly ascending; empty = every day from startDate
    val routineIds: List<RoutineId> = emptyList(),   // ordered, distinct; wire category_ids (category_id = first)
    val groupId: GroupId? = null,                    // a Group that no longer exists reads as none (03b §4)
    val description: String = "",
    val importance: Importance = Importance.MEDIUM,  // wire weight
    val reminderTime: LocalTime? = null,
    val color: ColorKey = ColorKey.BLUE,
    val icon: IconKey = IconKey.AUTOMATIC,
    val tileSize: TileSize = TileSize.COMPACT,       // the habit editor gives new habits WIDE (E-03)
    val position: Int = 0,                           // with name: the Habit order (03b §4)
    val archivedOn: LocalDate? = null,               // first day no longer due; history kept
    val updatedAt: Long = 0,
) {
    init { require(schedule.isNormalizedSchedule()); require(routineIds.distinct().size == routineIds.size) }
    val isArchived: Boolean get() = archivedOn != null
    val currentWeekdays: WeekdayMask get() = schedule.lastOrNull()?.weekdays ?: WeekdayMask.EVERY_DAY
}

public data class RoutineTime(val start: LocalTime, val end: LocalTime? = null) // end before start: runs past midnight

public data class Routine(
    val id: RoutineId,
    val name: String,                                // trimmed, 1..60 code points
    val color: ColorKey = ColorKey.GRAY,             // GRAY draws in the accent
    val position: Int = 0,
    val time: RoutineTime? = null,                   // null: no start time ("Any"), so no end time either
    val icon: IconKey = IconKey.AUTOMATIC,           // AUTOMATIC: picked from the start time (03b §3)
    val ringDays: WeekdayMask = WeekdayMask.EVERY_DAY, // wire weekdays; NONE = muted
    val sound: RoutineSound = RoutineSound.CHIME,
    val vibration: RoutineVibration = RoutineVibration.PULSE,
    val updatedAt: Long = 0,
)

public data class Group(val id: GroupId, val name: String, val position: Int = 0, val updatedAt: Long = 0)

public data class Entry(                             // what was logged for one habit on one day
    val habitId: HabitId,
    val day: LocalDate,
    val value: Int,                                  // 0..100; check-off and avoid habits only 0 or 100
    val note: String = "",                           // up to 5,000 code points
    val updatedAt: Long = 0,
) { init { require(value in 0..100) } }

public data class DayNote(val day: LocalDate, val note: String, val updatedAt: Long = 0) // never empty: empty = deleted

public data class Journal(
    val id: JournalId, val name: String, val color: PaletteColor = PaletteColor.ORANGE,
    val isMain: Boolean = false, val position: Int = 0, val updatedAt: Long = 0,
)

public sealed interface JournalLink {                // "a habit or a routine, not both" by construction
    public data class ToHabit(val habitId: HabitId) : JournalLink        // wire habit_id
    public data class ToRoutine(val routineId: RoutineId) : JournalLink  // wire category_id
}

public data class JournalEntry(
    val id: JournalEntryId,
    val journalId: JournalId?,                       // null: the main journal (older rows)
    val day: LocalDate,
    val entryAt: Instant,                            // wire entry_at, milliseconds
    val body: String,                                // trimmed, 1..50,000 code points
    val title: String = "",                          // trimmed, up to 120
    val mood: Mood? = null,
    val tags: List<String> = emptyList(),            // normalizeTags (§6)
    val link: JournalLink? = null,
    val promptText: String = "",                     // trimmed, clamped to 300 code points
    val sourceLabel: String = "",                    // "Added via …" (AI); kept on every edit
    val updatedAt: Long = 0,
)

public data class JournalPrompt(val id: PromptId, val text: String, val position: Int = 0, val updatedAt: Long = 0)
public data class BuiltInPrompt(val id: String, val text: String, val topic: PromptTopic)
public val BUILT_IN_PROMPTS: List<BuiltInPrompt> // the 24 of shared/journal-prompts.json, same order (exception X4)
```

Not ported, because nothing in `4.1.0+42` calls them: `Habit.withPrimaryCategory`, `HabitCategory.copyWith`'s clear flags (replaced by `RoutineTime?`), `MoodBucket`/`MoodStats` (they belong to the Stats document).

### 2.3 From the wire and the database

One function per field, called by every Row and DTO mapper and by `:core:importer`, so a value reads the same from the server, from `habits.db` and from a file. Defaults are Flutter's `fromJson` defaults.

| Wire field | Missing, null or unknown becomes | Function |
|---|---|---|
| `schedule` | segments sorted by start; of two with the same start, the one listed **last** wins (the server's `HabitIn` rule) | `normalizeSchedule(raw)` |
| `category_ids` + `category_id` | non-empty IDs, duplicates dropped, order kept; if none, `[category_id]` when that is non-empty | `normalizeRoutineIds(ids, legacyFirst)` |
| `kind` | `CHECK` | `HabitKind.fromWire` |
| `weight` | `MEDIUM` (missing, or outside 1..3) | `Importance.fromWire` |
| habit `color` / routine `color` | `BLUE` / `GRAY` (case-insensitive match first) | `ColorKey.fromWire(s, fallback)` |
| journal `color` | `ORANGE` (trimmed, case-insensitive) | `PaletteColor.fromWire` |
| habit `icon` | kept as sent (an unknown name draws as automatic, and is never erased) | `IconKey(s ?: "")` |
| routine `icon` | `AUTOMATIC` unless one of the 20 routine icons | `IconKey.routineFromWire` |
| `tile_size` | `COMPACT` unless exactly `"wide"` | `TileSize.fromWire` |
| routine `weekdays` | `EVERY_DAY` unless 0..127 | `WeekdayMask.ringDaysFromWire` |
| `sound` / `vibration` | `CHIME` / `PULSE` | `RoutineSound.fromWire`, `RoutineVibration.fromWire` |
| `start_time` + `end_time` | `null` when the start is missing or not `HH:MM`; the end is dropped then, and when not `HH:MM` | `RoutineTime.fromWire(start, end)` |
| `reminder_time` | `null` unless `HH:MM` | `parseWireTime` |
| `mood` | `null` unless one of the 5 | `Mood.fromWire` |
| `tags` | `normalizeTags` (§6) | — |
| `habit_id` / `category_id` (entry) | `ToHabit` if `habit_id` is set, else `ToRoutine` if `category_id` is set, else none | `JournalLink.fromWire` |
| `position`, `description`, `note`, `title`, `prompt_text`, `source_label`, `is_main` | `0`, `""`, `false` | — |

Writing back reverses each: `category_id` = first of `routineIds`; `end_time` only with a start time; every enum writes its `wire` string; days as `YYYY-MM-DD`, times as `HH:MM`. One deliberate difference: Flutter keeps a colour outside the 24 as it came (and draws the fallback); Kotlin stores the fallback it draws, because the server accepts only the 24, so Flutter's copy could never be uploaded again. Nothing on screen differs.

---

## 3. Keys and Enums

Every enum has `val wire: String` (or `Int`) and `fromWire`. Declaration order is the picker order where there is a picker.

| Type | Values (wire) | Notes |
|---|---|---|
| `HabitKind` | `check`, `percent`, `avoid` | check-off and avoid log 0 or 100; percentage 0..100 |
| `Importance` | `LOW(1)`, `MEDIUM(2)`, `HIGH(3)` | how much the habit counts in the Daily score (1×, 2×, 3×) |
| `TileSize` | `compact`, `wide` | half or full width on Today |
| `Mood` | `great`, `good`, `okay`, `low`, `rough` | labels are string resources |
| `PromptTopic` | `gratitude`, `energy`, `friction`, `habits`, `focus`, `wind_down` | 4 built-in prompts each |
| `RoutineSound` | `sunrise`, `chime`, `soft_bell`, `marimba`, `silent` | channel and WAV choice: [stage-d-reminders.md §4](stage-d-reminders.md#4-channels-sounds-vibrations-r-03-r-04) |
| `RoutineVibration` | `none`, `heartbeat`, `pulse`, `long_wave`, `rapid` | patterns: the same |
| `PaletteColor` | `blue`, `orange`, `aqua`, `yellow`, `magenta`, `green`, `violet`, `red`, `gray` | the 9 colours drawn; journals use only these |
| `ColorKey` | the 9 above, then `sky`, `teal`, `cyan`, `purple`, `indigo`, `pink`, `rose`, `amber`, `gold`, `emerald`, `lime`, `grey`, `slate`, `zinc`, `neutral` | **exactly** the server's 24 (`schemas.py` `COLORS`, same order); `palette` maps the 15 older names: sky, teal, cyan → aqua; purple, indigo → violet; pink → magenta; rose → red; amber, gold → yellow; emerald, lime → green; grey, slate, zinc, neutral → gray (Flutter `_legacyColorMap`) |
| `WeekdayMask` | value class over `Int` 0..127, bit 0 = Monday … bit 6 = Sunday | `EVERY_DAY` 127, `WEEKDAYS` 31, `WEEKENDS` 96, `NONE` 0; `contains(DayOfWeek)`, `days`; schedule segments use 1..127 |
| `IconKey` | value class over the wire name; `AUTOMATIC = ""` | `IconSet` (11 sets in picker order: Health, Fitness, Mind, Food & drink, Learning & work, Home, Money, People, Hobbies, Outdoors, Cut back) holds the **81** habit icons; `ROUTINE_ICONS` the **20** routine icons; `isHabitIcon`, `isRoutineIcon`. Labels and drawings live in `:core:designsystem` |

---

## 4. Days, Times and the Clock

1. **A day is a `LocalDate`**: a calendar date with no time zone, so daylight-saving changes and leap years can't move it. Wire and database form `YYYY-MM-DD`: `LocalDate.toString()`, read back with `parseWireDay(s)`, which accepts only `^\d{4}-\d{2}-\d{2}$` naming a real date.
2. **Day bounds:** `FIRST_DAY = 2000-01-01`, `LAST_DAY = 2100-12-31` (the server's `Day`); `isInDayBounds()`. The week strip starts no earlier than `FIRST_DAY`; files and replies outside the bounds are refused where they are read.
3. **Weeks start on Monday.** `LocalDate.weekdayIndex` = `dayOfWeek.ordinal` (Monday 0 … Sunday 6), the bit index of `WeekdayMask`.
4. **Times of day are `LocalTime`**, whole minutes. `parseWireTime(s)` accepts exactly `^([01]\d|2[0-3]):[0-5]\d$` (the server's `ClockTime`); `minuteOfDay` = `hour * 60 + minute`.
5. **The brief's `AppClock` is `java.time.Clock`**, injected everywhere ([02b §3.6](02b-coding-standards-and-slop-ban.md#36-time-numbers-and-text)); no wrapper type. Production uses `SystemZoneClock` (`:core:model`): `instant()` reads the system clock and `getZone()` re-reads `ZoneId.systemDefault()` on every call, so travelling across time zones moves "today" at once (exception X2). Tests use `MutableClock` from `:core:testing`.
6. **Reading "now"**: `LocalDate.now(clock)`, `LocalTime.now(clock)`, `clock.instant()`, `clock.millis()`. detekt `ForbiddenMethodCall` (F06) lists the overloads that read the device itself: `now()` and `now(ZoneId)` on `LocalDate`, `LocalTime`, `LocalDateTime`, `ZonedDateTime`, `OffsetDateTime` and `Instant`; `Clock.system*`; `ZoneId.systemDefault()`; `System.currentTimeMillis()` (all allowed only in `SystemZoneClock`).
7. **Day arithmetic is calendar arithmetic** (`plusDays`, `toEpochDay`), never a number of milliseconds. Inside the rules, walks over history use epoch-day integers ([03b §1](03b-domain-rules-spec.md#1-day-numbers-inside-the-rules)), the Kotlin form of Flutter's ±1-day memo.
8. **Dates as text** (month always, year when not this year) also live in `:core:model` ([02 §3](02-system-architecture.md#3-what-each-module-holds)); each form, with its Flutter source, is in [stage-a.md §2.5](stage-a.md#25-dates-as-text-sh-13).

---

## 5. Text

Lengths, trimming and capitals follow Dart exactly, because Flutter is the reference and the defaults of Kotlin differ ([ADR 0006](adr/0006-text-follows-flutter.md)). `:core:model` `Text.kt`:

| Function | Does | Differs from the Kotlin default because |
|---|---|---|
| `codePointLength()` | `codePointCount(0, length)`; an emoji counts once, as on the server (Python `len`) and in Flutter (`runes.length`) | `String.length` counts UTF-16 units: 👍🏽 is 4, not 2 |
| `takeCodePoints(n)` | the first `n` code points, never half a surrogate pair (Flutter `_clampCodePoints`) | — |
| `trimWhiteSpace()` | removes, at both ends, U+0009–000D, 0020, 0085, 00A0, 1680, 2000–200A, 2028, 2029, 202F, 205F, 3000, FEFF (Dart `trim`, checked by running Dart 3 on 20 Dec 2026) | `trim()` also removes U+001C–001F and keeps U+0085 and U+FEFF |
| `foldCase()` | each code point through `Character.toLowerCase(int)`: `İstanbul` → `istanbul`, `ΟΔΟΣ` → `οδοσ` (Dart `toLowerCase`, checked the same way) | `lowercase()` gives `i̇stanbul` (two code points) and a final `ς` |
| `groupDigits(n)` | a comma between groups of three digits, `-` kept: `1024` → `1,024` (Flutter `groupDigits`; never locale formatting) | — |
| `compareCodePoints(a, b)` | code point by code point: the order SQLite's `BINARY` collation gives the UTF-8 names Flutter sorts by | `compareTo` compares UTF-16 units and puts emoji before U+E000–U+FFFF |

**Check (new rule F28, HP13):** detekt `ForbiddenMethodCall` rejects `trim()`, `trimStart()`, `trimEnd()`, `isBlank()`, `isNotBlank()`, `lowercase()` and `equals(…, ignoreCase = true)` in main sources; Lint HP13 flags a `String.length` compared with a `MAX_*` constant. There is no exempt module: the same detekt rule carries F06, so a path exemption would lift the clock ban too.

---

## 6. Journal Tags

The server, Flutter and the web agree on every case below (server and Dart run on 20 Dec 2026).

- **`INLINE_TAG`** = `(?<![A-Za-z0-9_/])#([A-Za-z0-9][A-Za-z0-9_-]{0,29})(?![A-Za-z0-9_-])`, copied character for character (`schemas.py` `_INLINE_TAG`, `models.dart`). `java.util.regex` reads every construct in it the same way.
- **`extractInlineTags(body)`**: every match's group 1 in order, `foldCase()`d, duplicates dropped, stopping at 10.
- **`normalizeTags(raw)`**: each item `trimWhiteSpace()` + `foldCase()`, then every leading `#` removed; kept only if it matches `^[a-z0-9][a-z0-9_-]{0,29}$`, else skipped (never an error); duplicates dropped; at most 10 (`MAX_TAGS`). The server refuses what Flutter skips, so Kotlin never sends a bad tag.
- **`mergeEntryTags(body, tags)`** = `normalizeTags(extractInlineTags(body) + tags)`: the entry's tags, inline ones first. **`tagsNotInBody(entry)`**: stored tags with no inline match, in order (Flutter `legacyTagsNotInBody`).

| Body | Tags |
|---|---|
| `#Gym and #gym, #run-5k` | `gym`, `run-5k` |
| `a#b x/#no http://x.y/#frag #ok_1` | `ok_1` |
| `(#paren) [#br] 👍#emoji é#accent #über` | `paren`, `br`, `emoji`, `accent` |
| `##double #-dash #_under` | `double` |
| `#1 #2 … #11` | `1` … `10` |
| `#` + 31 letters | none (31 is too long, and the next character may not be a letter) |

---

## 7. Limits (`:core:domain`, package `limits`)

### 7.1 Numbers

The same for every account and every guest (free and open source: no tiers). `LimitsMatchServerTest` parses `backend/app/config.py`, `schemas.py` and `services/store.py` (`STORED_FACTOR`, `JOURNALS_STORED`) in place and fails on any difference. `MAX_SCHEDULE_SEGMENTS` is declared here and nowhere else; `scoring` reads it.

| Constant | Value | Server name |
|---|---|---|
| `MAX_ACTIVE_HABITS` / `MAX_HABITS` (archived included) | 512 / 1,024 | `max_active_habits` / `max_habits` |
| `MAX_ROUTINES` / `MAX_GROUPS` / `MAX_GROUPS_STORED` (deleted included) | 128 / 128 / 384 | `max_categories` / `max_groups` / `STORED_FACTOR` × 128 |
| `MAX_JOURNALS` / `MAX_JOURNALS_STORED` | 32 / 100 | `max_journals` / `JOURNALS_STORED` |
| `MAX_JOURNAL_ENTRIES_PER_DAY` / `MAX_JOURNAL_ENTRIES` | 128 / 50,000 | `max_journal_entries_per_day` / `max_journal_entries` |
| `MAX_LOGGED_HABIT_DAYS` | 365,000 | `max_entries` |
| `MAX_PROMPTS` / `MAX_POSITION` / `MAX_TAGS` | 100 / 100,000 / 10 | `max_journal_prompts` / `MAX_POSITION` / `_normalize_tags` |
| `MAX_ROUTINES_PER_HABIT` / `MAX_SCHEDULE_SEGMENTS` | 128 / 60 | `HabitIn.category_ids` / `HabitIn.schedule` |
| `MAX_DEVICES` (the server enforces it; the app only shows *N of 16*) / `MAX_IMPORT_REQUEST_BYTES` | 16 / 16,777,216 | `max_devices` / `max_import_bytes` |
| Text, in code points: habit name 100, description 2,000, routine name 60, journal name 40, entry title 120, **entry body 50,000**, prompt 300, note 5,000, source label 60, tag 30. (Group name 40, 60 from sync: in package `groups`, [03b §4](03b-domain-rules-spec.md#4-groups-coredomain-package-groups)) | | `HabitName`, `Description`, `CategoryName`, `JournalName`, `JournalTitle`, `JournalBody`, `JournalCustomPromptText`, `Note`, `SourceLabel` |

Where each number is checked, and against which count, is in [§7.5](#75-limits-by-operation). As in Flutter, a tick is not checked against `MAX_LOGGED_HABIT_DAYS` on the phone: ticking is never refused.

### 7.2 Checks, in Flutter's order

Each returns `null` or a refusal: `LimitRefusal` (sealed: `ActiveHabits(Action.ADD | RESTORE)`, `Habits`, `Routines`, `Groups`, `GroupsStored`, `Journals`, `JournalsStored`, `JournalEntriesOnDay`, `JournalEntries`, `Prompts`) or `TextProblem` (sealed: `Empty(field)`, `TooLong(field, max)` with `TextField` = `JOURNAL_NAME`, `ENTRY_TITLE`, `ENTRY_BODY`, `PROMPT`). Text is trimmed with `trimWhiteSpace()` and measured with `codePointLength()` first. The first problem found wins.

| Write | Checks, in order | Counts |
|---|---|---|
| New habit | `ActiveHabits(ADD)`, `Habits` | live habits not archived; live habits |
| Restore a habit (or save one un-archived) | `ActiveHabits(RESTORE)` | live habits not archived |
| New routine | `Routines` | live routines |
| New Group | Group name ([03b §4](03b-domain-rules-spec.md#4-groups-coredomain-package-groups)), `Groups`, `GroupsStored` | live Groups; all Group rows, deletion markers included |
| New journal | `Empty`, `TooLong(40)`, `Journals`, `JournalsStored` | live journals; all journal rows |
| Rename a journal | `Empty`, `TooLong(40)` | — |
| New journal entry | title `TooLong(120)`, body `Empty`, body `TooLong(50,000)`, `JournalEntriesOnDay`, `JournalEntries` | live entries on that day; all live entries |
| Edit an entry | title, body as above; `JournalEntriesOnDay` only when the day changes | live entries on the new day |
| New prompt / edit a prompt | `Empty`, `TooLong(300)`, then `Prompts` for a new one | live custom prompts |

Changing, ticking, archiving and deleting are never refused (only adding is: [accounts-and-limits.md](../../product/accounts-and-limits.md#limits)). A prompt's text stored on an entry is trimmed and clamped to 300 code points, never refused.

### 7.3 Refusal texts

Copied from Flutter verbatim into `:core:ui`'s `strings.xml` (`ui_limit_*`); every number goes through `groupDigits`. `:core:ui` gains `limits` in its [02 §4](02-system-architecture.md#4-module-dependency-allowlist) row, because Tiles, the Habit page and the journal all show them.

| Refusal | Text |
|---|---|
| `ActiveHabits(ADD)` / `(RESTORE)` | *You can have up to 512 active habits. Archive or delete one to add a new one.* / *… to restore this one.* |
| `Habits` | *You can have up to 1,024 habits, archived ones included. Delete a habit to add a new one.* |
| `Routines` · `Groups` · `Journals` | *You can have up to 128 routines. Delete a routine to add a new one.* (likewise *128 groups … a group*, *32 journals … a journal*) |
| `GroupsStored` | *This phone holds 384 groups, deleted ones included, which is the most it can store.* |
| `JournalsStored` | *You can have up to 100 journals. Delete a journal to add a new one.* |
| `JournalEntriesOnDay` · `JournalEntries` | *You can have up to 128 journal entries per day.* · *You can have up to 50,000 journal entries. Delete an entry to add a new one.* |
| `Prompts` | *You can have up to 100 custom prompts. Delete a prompt to add a new one.* |
| `LoggedDays` | *You can log up to 365,000 habit-days in total.* (the server's sentence; a file taken in on a guest phone is the only way there) |
| `Empty` | *Journal name cannot be empty.* · *Journal entry body cannot be empty.* · *Prompt text cannot be empty.* |
| `TooLong` | *Journal name cannot exceed 40 characters.* · *Journal entry title cannot exceed 120 characters.* · *Journal entry body cannot exceed 50,000 characters.* · *Prompt text cannot exceed 300 characters.* |

### 7.4 Typing caps

`clampTypedText(next, previous, softMax, hardMax)` (Flutter `hpClampEditorName`): new typing stops at `softMax` code points; a saved text already longer (up to `hardMax`) stays and can be shortened, never grown; nothing is cut inside an emoji (whole characters as `java.text.BreakIterator.getCharacterInstance()` finds them, never half a surrogate pair). The editors keep the cursor as Flutter's `hpClampEditorValue` does (editors document).

| Box | `softMax` / `hardMax` |
|---|---|
| Habit name | 60 / 100 |
| Routine name | 40 / 60 |
| Habit description | 100 / 2,000 |
| Journal entry title | 120 / 120 |

### 7.5 Limits by operation

*Live* = not deleted. *Stored* = deletion markers included, which is what the server counts for logged habit-days (365,000), Groups (384) and journals (100).

| Operation | Checked on the phone | What happens above a limit |
|---|---|---|
| Add or un-archive (§7.2) | live counts; stored ones for Groups and journals | refused with §7.3's text |
| Tick, edit, archive, reorder, delete | nothing | always allowed |
| **Restore a backup** (guest) | nothing but [04b §3.4](04b-backup-export-import.md#34-ceilings-while-reading)'s ceilings | **everything comes back, even above the limits** (owner, K8); only adding stays refused until the count is below the limit again |
| Merge a file, guest | the merged live counts, entries a day, and logged habit-days | refused before anything is written (C11) |
| Replace all from a file, guest | the file's own counts, the same list | refused before anything is written |
| Import into an account | the same list against the account's data (Merge) or alone (Replace all); each habit's schedule; the request's bytes | refused before it is sent ([04c §6](04c-accounts-writes-and-privacy.md#6-imports-into-an-account-three-outcomes)); the server's own answer stays the last word |
| Guest move, new or existing account | Flutter's `guestDataDoesNotFit` list, now for new accounts too, plus the phone's logged habit-days alone against 365,000 and each habit's schedule | refused by name and number; the phone stays a guest's, nothing moved |
| Upload | nothing | rows the server refuses with `quota`: below |

**Refused for room (`quota`) is not refused for good.** Flutter removes a row the server refuses when the server has no copy of it. For the other refusals that stays (SY-03). For `quota` Kotlin keeps the row, still unsent, with every row that depends on it (a habit's entries and linked journal entries, a journal's entries, which the server then refuses as `unknown_habit` or the like), and lists it once in **Data & sync**: *"Your account is full: N habits are only on this phone."* That table's new rows stop uploading until **Sync now**, a restart, or a deletion that makes room; other changes go on syncing (choice C17).

**A phone above a limit** (after restoring a backup made by Flutter, whose guest Merge could pass 1,024 habits, or one with more than 365,000 logs) opens, shows, ticks, backs up and restores everything. Such a guest can't move into an account until it fits, and the refusal says by how much.

---

## 8. Tests and Checks

All JVM tests (JUnit), reading `shared/` and `backend/` in place through `habitspen.shared` and `habitspen.backend` ([02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests)); `kotlinx-serialization-json` is a test-only dependency for reading them.

| Invariant | Check |
|---|---|
| `ColorKey` is the server's 24, in order; `PaletteColor` its 9 journal colours | `ColorKeyTest` parses `COLORS` and `JOURNAL_COLORS` in `schemas.py` |
| Icon sets, the 81 habit and 20 routine icons, names and order | `IconKeyTest` reads `shared/habit-icons.json` |
| The 24 built-in prompts: id, text, topic, order | `BuiltInPromptsTest` reads `shared/journal-prompts.json` |
| Every limit equals the server's | `LimitsMatchServerTest` (§7.1) |
| Limits by operation: each row of §7.5 at the limit, one below and one above, with live and stored counts apart; quota refusals keep the row and what depends on it, and go up once there is room | `LimitsByOperationTest` (`:core:data`, `FakeHabitsServer`) |
| Each check's order and refusal; counts at 511/512, 1,023/1,024, 127/128, 383/384, 31/32, 99/100, 127/128 a day, 49,999/50,000 | `LimitChecksTest` |
| Refusal texts equal Flutter's | `RefusalTextTest` (Robolectric, `:core:ui`) compares each resource, numbers filled, with the strings above |
| Wire defaults of §2.3, including duplicate schedule starts (last wins), `category_id` fallback, unknown colours, icons, sizes, sounds, times | `WireDefaultsTest` |
| Text functions | `TextTest`: the trim set, both case examples, 👍🏽 = 2 code points, `takeCodePoints` never splits a pair, `groupDigits` of 0, 999, 1,000, 1,024, 50,000, 365,000, −1,234, `compareCodePoints` of an emoji against U+E000 |
| Tags | `TagsTest`: the table in §6, 10-tag cap, `normalizeTags` of `" ##Gym "`, `"bad tag"`, 31 characters |
| Typing caps | `ClampTypedTextTest`: the clamp cases of Flutter's `hp_screens_test.dart` and `repository_test.dart`, plus ZWJ family, flag and skin-tone emoji at the cap |
| Days: bounds, Monday index, leap day 2028-02-29, DST Sundays in Europe, a `MutableClock` moving across midnight and across a time-zone change | `DaysTest` |
| No clock reads, no Kotlin trimming or case changes | detekt `ForbiddenMethodCall` (F06, F28); HP13 |
| Records stay immutable | HP06 and detekt `DataClassShouldBeImmutable` (F15) |

Coverage floors 90% lines / 85% branches for `:core:model` and `:core:domain` (02b §3.8). Each test names its parity row (SH-13, SH-20) in its KDoc.

---

## 9. Choices Told & Questions

| ID | Choice (object if you disagree) |
|---|---|
| **C8** (rewritten 22 Dec 2026 after the owner's answer K7, *never change the past*) | When a habit's weekdays have been changed so many times that its history would pass 60 parts, the phone removes only parts that change no day. If that isn't enough it declines that one weekday change, says why, and leaves everything as it was. Flutter sends the 61st part, the server refuses the habit, and the change is lost. The website still shortens in its own way, which can change old days, until that is fixed separately ([03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten)). |
| **C17** (approved by the owner, 22 Dec 2026) | When an account is full, what doesn't fit stays on the phone and is listed, instead of being removed from the phone as Flutter does (§7.5). |

No questions for the owner: everything else follows `4.1.0+42` or the server.
