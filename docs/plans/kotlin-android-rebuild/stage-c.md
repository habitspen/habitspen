# Stage C: Journal, Stats, Habit page, Settings and backups, in eight slices

Written 24 Dec 2026 from the [brief](stages.md#stage-c--journal-stats-habit-page-settings-and-backups). This file holds the split, everything two chats share, the slices and their proofs. What the screens do is in [stage-c-journal.md](stage-c-journal.md) (Journal) and [stage-c-screens.md](stage-c-screens.md) (Settings, Stats, Habit page). Files, checks and texts of backups and imports are in [04b](04b-backup-export-import.md); this file only adds what 04b leaves open. Flutter files are under `frontends/mobile/lib/`.

**At the end of the stage** a backup saved in today's app opens in the new one, and every tab is real: same scores, streaks, calendars and entries in both apps.

---

## 1. Three Build Chats

| Chat | Laptop | Branch | Slices | What the owner sees at the end |
|---|---|---|---|---|
| **1 · Under the screens** | B | `feat/kotlin-c1-under-the-screens` | C1 journal storage, its text, and the seams · C2 backup and restore · C3 CSV files and imports | a tap on a Tile slides a page in, *Write about today* opens a sheet; both still say *"Comes in a later stage of the new app."* **Load sample data** loads a real backup of today's app, journal included |
| **2 · The Journal** | A | `feat/kotlin-c2-journal` | C4 the Journal tab · C5 entry sheet, writer, prompts | the whole Journal |
| **3 · Settings, Stats, Habit page** | B | `feat/kotlin-c3-settings-stats-habit-page` | C6 Settings with its files · C7 Stats · C8 the Habit page | everything else of the stage |

**The split of [two-laptops.md §2](two-laptops.md#2-who-does-what-and-when) stays as it was.** One thing is added to chat 1: the *seams* (§3). Chats 2 and 3 run at the same time and lead into each other: the Habit page opens the writer, a journal entry leads to the Habit page. So chat 1 makes both doors, with an empty room behind each, and chats 2 and 3 furnish one room each. Neither waits for the other, and nobody has to connect them afterwards.

**Good places to stop** if a model's limit runs out: after any slice. In chat 3, C6 alone is already useful.

---

## 2. Modules and Checks That Arrive

| Module | From slice | Made by | Holds in this stage |
|---|---|---|---|
| `:feature:journal` | C1 (empty rooms), C4 | B, then **A from chat 2 on** | the tab, sheets, writer |
| `:feature:stats` | C1 (empty room), C7 | B | Stats tab and Habit page |
| `:core:importer` | C2 | B | formats ([04b §1](04b-backup-export-import.md#1-who-does-what)); plugin `habitspen.jvm.library`; floor 90 / 85 |
| `:feature:settings` | C6 | B | Settings tab, its pages, the file pickers, the import sheet |

- **`:core:sync-protocol` doesn't start yet.** Its shapes belong to the server's requests (Stage E). The importer has its own field names in `BackupFields`; that they are Flutter's is proven byte by byte (`FlutterAnswersTest`).
- **HP10:** the store types that no composable may take also name `JournalWrites`, `StoreReads`, `Backups` (C1, C2). HP14's *SQL as constants* covers `StageDb` as it is.
- **No new library.** ZIP, SHA-256 and the pickers come with Java and `activity-compose`. `:core:ui` stays without Navigation 3.
- **Charts and calendars of this stage stay inside `:feature:stats`.** Only Stats and the Habit page use them, so [02 §3](02-system-architecture.md#3-what-each-module-holds) no longer promises a trend chart in `:core:ui`.

---

## 3. The Seams, Named Exactly

Everything here is made in chat 1. **Chats 2 and 3 use these names and don't change them.** What is missing goes into a new file ([two-laptops.md §4](two-laptops.md#4-whose-module-is-whose)).

### 3.1 Records and rules

New files, one per block. Types are `public`; lists are immutable.

**`:core:model` · `DayLabels.kt`**

| Function | Gives |
|---|---|
| `journalDayLabel(day, today): String` | "Today, 8 Dec" · "Yesterday, 7 Dec" · "Sunday, 6 Dec", with " 2025" when the year isn't today's |
| `longDateLabel(day, today): String` | "Today, 25 Nov" · "Yesterday, 24 Nov" · "Thu, 5 Nov", with the year in the same way |
| `entryTime(moment, clock, padded): String` | "9:54", or "09:54" when `padded` |

**`:core:domain` · package `journal`** (pure; [stage-c-journal.md §2](stage-c-journal.md#2-the-text-of-an-entry) has the rules)

```kotlin
data class JournalSpan(val text: String, val bold: Boolean, val italic: Boolean, val underline: Boolean, val tag: String?)
sealed interface JournalBlock { val spans: List<JournalSpan>   // Paragraph(spans), Bullet(spans)
}
fun parseJournalText(markdown: String): List<JournalBlock>

enum class TextMark { BOLD, ITALIC, UNDERLINE }
class RichText(val text: String, styles)          // one style per UTF-16 unit, equal by value
fun richTextOf(markdown: String): RichText
fun RichText.toMarkdown(): String
fun RichText.has(mark: TextMark, start: Int, end: Int): Boolean
fun RichText.toggled(mark: TextMark, start: Int, end: Int): RichText
fun RichText.typed(newText: String, typing: Set<TextMark>): RichText   // the difference to the old text
fun RichText.marksBefore(cursor: Int): Set<TextMark>

data class MoodMark(val id: JournalEntryId, val day: LocalDate, val entryAt: Instant, val mood: Mood?)
data class MoodFigures(val counts: Map<Mood, Int>, val moodEntries: Int, val allEntries: Int, val averages: Map<Mood, Double?>)
fun moodFigures(marks: List<MoodMark>, scores: List<DayPoint>, today: LocalDate): MoodFigures
```

`moodFigures` is `Repository.moodStats`: the window is `today − days … today`, both included; every entry counts. The average uses finished days only: of each day the last entry that has a mood (`entry_at`, then ID), and that day's score where there is one; one decimal, with Dart's `toStringAsFixed(1)` rounding.

### 3.2 The store

| Reached as | Functions | Flutter (`repository.dart`) |
|---|---|---|
| `store.journal` : `JournalWrites` | `addJournal(name, color)`, `saveJournal(id, name, color)`, `deleteJournal(id)`, `addEntry(new: NewJournalEntry)`, `saveEntry(id, edit: JournalEntryEdit)`, `deleteEntry(id): WriteResult<JournalEntry>`, `bringBack(entry: JournalEntry)`, `addPrompt(text)`, `deletePrompt(id)` | `addJournal` … `deleteJournalPrompt` |
| `store.reads` : `StoreReads` | `journalRows(): List<JournalRow>`, `searchJournal(query): Set<JournalEntryId>`, `journalEntry(id): JournalEntry?`, `journalEntryCount(day): Int`, `journalEntriesOf(habit): List<JournalEntry>`, `notesOf(habit): List<Entry>`, `moodFigures(today, days): MoodFigures` | `journalEntries`, `journalEntriesForHabit`, `journalEntriesOn`, `notes`, `moodStats` |
| `store.backups` : `Backups` | §3.3 | `backup.dart`, `importers.dart`, `csv_export.dart` |
| `store.settings` | new `DeviceSetting.LastJournal(journal: JournalId?)`; null removes the key | `selectedJournalId` |

All are `suspend`. Writes return `WriteResult` and go through the gate as `GroupWrites` does; reads use `HabitsDb.readOnReader`.

```kotlin
data class NewJournalEntry(val day: LocalDate, val body: String, val title: String = "", val journal: JournalId? = null,
    val mood: Mood? = null, val tags: List<String> = emptyList(), val link: JournalLink? = null, val promptText: String = "")
data class JournalEntryEdit(val day: Change<LocalDate>? = null, val title: Change<String>? = null, …)  // one Change per field, as HabitEdit
data class JournalRow(val id: JournalEntryId, val journal: JournalId?, val day: LocalDate, val entryAt: Instant, val title: String,
    val preview: String, val isCut: Boolean, val mood: Mood?, val tags: List<String>, val tagsNotInBody: List<String>,
    val link: JournalLink?, val promptText: String, val sourceLabel: String)
```

- **Rules of the writes:** checks with `checkNewJournal`, `checkNewJournalEntry`, `checkEditJournalEntry`, `checkNewPrompt` inside the transaction; texts trimmed with `trimWhiteSpace()`; tags through `mergeEntryTags(body, tags)`; `entry_at` is now for a new entry and never changes afterwards; `sourceLabel` is kept; positions with `nextPosition`; stamps with `nextStamp`. An entry without a journal gets the main one. A link to a habit or Routine that is gone is cleared.
- **`deleteJournal`** marks the journal and its entries deleted in one transaction. The main journal can't get there from any screen; calling it for the main one is a programming error (`check`).
- **Delete and Undo.** Flutter hides an entry and deletes it when the toast goes. Here `deleteEntry` deletes at once and returns what it deleted, and **Undo** calls `bringBack`, which writes the same record with a newer stamp and no limit check. On the screen it looks the same, and an app closed within those seconds doesn't bring a deleted entry back.
- **`journalRows` never holds whole bodies.** Rows are read one at a time, newest first (`day DESC, entry_at DESC, id DESC`), and each keeps the first 600 characters (code points) as `preview`. That is more than four lines on the widest screen. `tags` is `mergeEntryTags(body, stored tags)` (Flutter's `allEntryTags`) and `tagsNotInBody` the rest of the stored ones, both worked out from the whole body while it passes.
- **`searchJournal`** also reads row by row, compares with `containsFolded()` (what `foldCase()` would give, without the copy), and can be cancelled at each row. SQL's `LIKE` isn't used: it only knows capitals of plain Latin letters.
- **When to read again:** `journalRows`, counts and mood figures when `snapshot.journalRevision` changes; notes when `notesRevision` does. The old list stays on the screen until the new one is there.
- **Legacy rows** with `journal_id` NULL belong to the main journal, everywhere.
- **GU-01 and SY-07 are built already** (Stage A). C1 proves them: `GuestTest` (a guest gets one main journal, all limits, and no module of this stage has a network class), `DayNoteTest` (one per day; saved, backed up, restored).

### 3.3 Files

`:core:data` · `Backups.kt`. Formats, texts, ceilings and the restore itself are [04b §2 to §7](04b-backup-export-import.md#2-files-in-and-out-storage-access-framework).

```kotlin
class Backups {
    suspend fun save(out: OutputStream): FileResult
    suspend fun exportHabits(out: OutputStream): FileResult
    suspend fun exportJournal(out: OutputStream): FileResult
    suspend fun stageBackup(source: FileSource): StageResult
    suspend fun stageImport(source: FileSource): StageResult
    suspend fun restore(staged: Staged): WriteResult<Unit>
    suspend fun apply(staged: Staged, mode: ImportMode): WriteResult<Unit>     // MERGE, REPLACE_ALL
    suspend fun discard(staged: Staged)
    fun cleanUp()                                                              // at every process start, and in wipe
}
class FileSource(val sizeBytes: Long?, val open: () -> InputStream)
sealed interface FileResult { Written(bytes: Long, sha256: String) · BrokenRow(where: String) · Failed(storageFull: Boolean) }
sealed interface StageResult { Ready(staged: Staged) · Refused(problem: FileProblem) }
data class Staged(val id: Long, val label: String, val counts: FileCounts, val skippedRows: Int, val overLimits: Boolean)
data class FileCounts(val habits: Int, val routines: Int, val groups: Int, val entries: Int, val journals: Int, val journalEntries: Int)
sealed interface FileProblem { NotABackup · Unreadable · NoRoom(neededMb: Int) · TooMany(max: Int, what: CountedThing) · NoData · UnknownColumns · … }
```

- `FileProblem` has one case per refusal text of 04b; `:feature:settings` turns a case into words. `:core:importer` throws nothing across its border ([02b §3.5](02b-coding-standards-and-slop-ban.md#35-errors-and-results)).
- `BrokenRow` is 04b §3.1 item 5: *"Couldn't save the backup file: <habit or entry> can't be written."* has no text in Flutter and must never happen; it is told as choice C33.
- **Checking what was written** needs the document again, so `:feature:settings` compares `Written`'s length and SHA-256, not the store.
- The stage and the cached pick live in `cacheDir/import/`. `AppGraph` passes that folder and the free-space function to `HabitStore`.

### 3.4 Shared drawings (new files in laptopA's `:core:ui`, made in C1)

| File | Holds |
|---|---|
| `journal/JournalBodyText.kt` | `JournalBodyText(markdown, style, modifier, onTag: ((String) -> Unit)? = null)`: the whole entry, blocks apart as in Flutter; `JournalPreviewText(markdown, style, maxLines, modifier)`: the flattened one with `…` |
| `journal/MoodLook.kt` | `moodLook(mood, isDark): MoodLook(tint, text, bar)`, `moodName(mood)` (Great · Good · Okay · Low · Rough), `MoodChip(mood, modifier)`. Values from `journal_mood.dart`: in light themes text is darker than the bar; in dark ones both are `HabitColors.moodTextColor(mood, true)` |
| `page/BackPill.kt` | `BackPill(label, spoken, onClick)`: surface pill with the `CL` icon, min 48 dp |
| `ToastWords.kt` | `data class ToastWords(text: String, undo: (() -> Unit)? = null, isLong: Boolean = false)` |

### 3.5 Doors and rooms

Keys belong to their feature and features never open each other's ([ADR 0005](adr/0005-navigation-and-state.md)); `:app` connects them. C1 makes these with their final names and parameters:

```kotlin
// :feature:journal, package navigation
@Serializable data class JournalWriterKey(val entryId: String? = null, val day: String? = null, val journalId: String? = null, val habitId: String? = null) : JournalKey
data class JournalLinks(val onWrite: (JournalWriterKey) -> Unit, val onOpenHabit: (String) -> Unit, val onToast: (ToastWords) -> Unit)
fun journalViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory
@Composable fun JournalTab(factory: ViewModelProvider.Factory, links: JournalLinks, isShown: Boolean, bottomInset: Dp)
@Composable fun JournalOverlay(factory: ViewModelProvider.Factory, links: JournalLinks)      // its sheets, over the bar
fun EntryProviderScope<NavKey>.journalEntries(store, clock, sheet: Map<String, Any>, onToast: (ToastWords) -> Unit, onDone: () -> Unit)

// :feature:stats, package navigation
enum class BackTo { TODAY, TILES, STATS, JOURNAL }
@Serializable data class HabitPageKey(val habitId: String, val from: BackTo) : StatsKey
data class StatsLinks(val onOpenHabit: (String) -> Unit, val onOpenDay: (LocalDate) -> Unit, val onManageHabits: () -> Unit)
data class HabitPageLinks(val onEdit: (String) -> Unit, val onWrite: (habitId: String) -> Unit, val onEditEntry: (String) -> Unit, val onOpenDay: (LocalDate) -> Unit, val onToast: (ToastWords) -> Unit)
fun statsViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory
@Composable fun StatsTab(factory: ViewModelProvider.Factory, links: StatsLinks, isShown: Boolean, bottomInset: Dp)
fun EntryProviderScope<NavKey>.habitPageEntries(store, clock, links: HabitPageLinks, onBack: () -> Unit)
```

**Only the writer is a key.** The entry sheet, the Journals sheet, the filter and the journal editor belong to the tab: they are state of its ViewModel, drawn by `JournalOverlay` as `TilesOverlay` does it. A tapped `#tag` can so set the tab's filter without a detour. The writer opens above them, and also from Today and the Habit page.

**In `:app`, C1:**

1. **`navigation/PageStack.kt`:** a small class around the back stack, tested without a screen. `open(from, key)` adds `key` only while `from` is on top, so a double tap opens one page; `replace(from, key)` closes a sheet and opens a page in its place; `closeAll()`; `close()`. Every call site names where it stands. The rule *only on `HomeKey`* in `HomeNavHost` goes.
2. **`navigation/PageTransitions.kt`:** pages slide 320 ms in and 280 ms back, forward, back and predictive back, from `_HpPageTransition` in `hp_theme.dart` (lines 1600–1755): solid themes slide over the page below, which moves a little and gets a veil of 14 % black; Liquid Glass slides and fades both. 120 ms fades with Reduce motion, nothing with *Remove animations*. The bar lies on Home, so a page covers it (SH-02).
3. **`navigation/OpenPages.kt`:** builds the links of §3.5 from `PageStack`. `HomeLinks.kt`: `onOpenHabit` → `HabitPageKey(id, TODAY)`, `onWrite` → `JournalWriterKey()`, `onOpenHistory` → `HabitPageKey(id, TILES)`. *View history & stats* in the editor **replaces** the editor with the page, as in Flutter.
4. **Opening a day** from Stats or a Habit page: `closeAll()`, tab Today, that day. `HomeShell` gets `request: TabRequest?` (tab and a number that grows), `TodayTab` gets `openDay: DayRequest?`, which sends `TodayEvent.PickDay`. *Manage habits* uses the same request for Tiles.
5. **Toasts:** `AppToastKind.Words(ToastWords)` and `AppEvent.Say(words)`. The feature's composable looks up the sentence, so `:app` needs no list of them. A toast with Undo from the Journal stays 4.5 s (`HpToastDuration.DEFAULT`), others with an action 6 s.
6. `appNavSerializersModule` registers the new keys. A restored page whose habit is gone shows its own *deleted* state; a restored writer whose entry is gone closes.

**Files of laptopA that C1 changes,** allowed because laptopA has no open chat then and chat 2 begins after it: `AppRoot.kt` (367 lines: move the home part to `HomeNavHost.kt` first), `HomeLinks.kt`, `AppNavKeys.kt`, `AppViewModel.kt`, `MainActivity.kt`, `AppGraph.kt`, `shell/HomeShell.kt`, `notyet/`; in `:feature:today` `TodayTab.kt`; in `:feature:tiles` `TilesNavigation.kt` and `HabitEditorScreen.kt` (`HabitEditorKey` gets `showsHistory: Boolean = true`; from the Habit page it is false, as in Flutter).

**Chats 2 and 3 change in `:app`:** nothing but what §4 lists. If both must touch a file, [two-laptops.md §6](two-laptops.md#6-files-both-laptops-touch) says how it is joined.

---

## 4. The Slices

Every slice ends with `./gradlew check` green, its tests in place and the `preview` build started on a phone, as in [stage-b.md §9](stage-b.md#9-the-slices). *Read* lists documents; the Flutter files named in them always come along.

### Chat 1, laptopB

**Before it:** laptopB's set-up with Flutter 3.47.9 ([two-laptops.md §8](two-laptops.md#8-setting-up-laptopb)). No phone is needed for the tests; with one connected, look at the seams on it. Without one, that goes under *Not run* and laptopA's chat 2 starts with it.

**C1 · Journal storage, its text, and the seams.** *Read:* this file §3, [stage-c-journal.md](stage-c-journal.md) §2, [03 §6–§7](03-domain-core-spec.md#6-journal-tags).
- *Owns:* §3.1, §3.2, §3.4, §3.5; `JournalReads` in `:core:database` (a new file; `HabitsDb.kt` is nearly full); the skeletons of `:feature:journal` and `:feature:stats`.
- *Laptop A's files:* the list at the end of §3.5, and the new files of §3.4.
- *Tests:* `JournalTextTest`, `RichTextTest` (every case of `journal_markdown_test.dart`, then 2,000 random edits: `richTextOf(x.toMarkdown()) == x`), `MoodFiguresTest`, `DayLabelsTest`, `JournalWritesTest` (against `repository_test.dart`, over a real file, the patched snapshot equal to a fresh one), `StoreReadsTest` (order, main journal with NULL rows, search in all four places, cancelled search, 5,000 entries), `GuestTest`, `DayNoteTest`, `PageStackTest`, `NavKeysTest`, `PageTransitionTest`, `OpenDayTest`; pictures of the shared drawings.
- *On the phone:* a Tile's icon slides a page in; **‹ Today** and the back gesture slide it out; the pen pill opens an empty sheet; the bar is hidden on the page.

**C2 · Backup and restore.** *Read:* [04b](04b-backup-export-import.md) §1 to §3 and §6, [ADR 0011](adr/0011-large-files-staged-on-disk.md), [04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate).
- *Owns:* `:core:importer` with `JsonPull`, `DartJsonWriter`, `DartNum`, `BackupReader`, `BackupWriter`; `StageDb`; `Backups.save`, `stageBackup`, `restore`, `discard`, `cleanUp`; Flutter's saved answers (§5); `make_sample_backup.py` with sizes `year` and `journal` (§6).
- *Also:* **Load sample data** on the test card now calls `stageBackup` and `restore` on `sample-backup.json`; `SampleLoader`'s own reading of JSON goes. So a real backup of today's app can be tried from here on.
- *Laptop A's files:* `notyet/SampleLoader.kt`, `AppGraph.kt`, `HabitsApplication.kt` (`cleanUp` at start).
- *Tests:* `FlutterAnswersTest` (backup), `FlutterBackupRestoreTest`, `BackupRoundTripTest`, `MaximumBackupTest`, `BackupRulesTest`, `HostileFileTest` (JSON), `StageCleanupTest`, `RestoreFailureTest`, `DartNumTest`; `WriteGateTest` gains a restore.
- *On the phone:* a backup from today's app loaded into the new one, journals included in the counts.

**C3 · CSV files and imports.** *Read:* [04b](04b-backup-export-import.md) §3.4, §4, §5 and §8; [03 §7.5](03-domain-core-spec.md#75-limits-by-operation).
- *Owns:* `CsvWriter`, `CsvReader`, the three importers, `LoopZip`; `exportHabits`, `exportJournal`, `stageImport`, `apply` for a guest. The signed-in column of 04b §5.7 and 04c §6 waits for Stage E.
- *Tests:* `ImportCasesTest`, `FlutterAnswersTest` (imports, CSV), `CsvExportTest`, `HostileFileTest` (CSV, ZIP), `ImportFailureTest`, `GuestMergeLimitsTest` (each limit, exactly at it and one past it).
- *On the phone:* nothing new. The log says so.

### Chat 2, laptopA

**C4 · The Journal tab.** *Read:* [stage-c-journal.md](stage-c-journal.md) §1 and §3 to §5, this file §3.
- *Owns:* `:feature:journal` from now on: header, search, filter, list, scroll button, pen, Journals sheet, journal editor; Today's pill with its count (T-15): `TodayLinks.onWrite` takes the day shown, `TodayUiState` the count from `store.reads.journalEntryCount(day)`.
- *In `:app`:* `HomeLinks.kt` (the day), `HomeTabContent`'s Journal line is already there.
- *Tests:* `JournalViewModelTest`, `JournalFilterTest`, `JournalListTest` (order, day scores, scroll button), `JournalsSheetTest`, `JournalEditorTest`, `WritePillTest`, pictures, `RecompositionTest`: all from `journal_screen_test.dart`.
- *On the phone:* the tab beside today's app with the `year` sample, then scrolling and searching with the `journal` one.

**C5 · Entry sheet, writer, prompts.** *Read:* [stage-c-journal.md](stage-c-journal.md) §2, §6 to §8.
- *Owns:* the entry sheet, the writer with its toolbar, panels and rich text field, *My prompts*, the day picker sheet; `MonthCalendar` gets `CalendarDays.latest: LocalDate? = null` (laptopA's own file).
- *Tests:* `EntrySheetTest`, `WriterViewModelTest` (every way a draft changes, saved and restored after Android closed the app), `RichTextFieldTest` (typing, autocorrect, paste, composing text, marks across lines), `PromptsTest`, `WriterDraftSizeTest` (50,000 characters under 512 KB of saved state), pictures.
- *On the phone:* writing with the Samsung keyboard and with Gboard: suggestions, autocorrect, swiping, an emoji, voice. This is where a rich text field breaks, and no test sees it.

### Chat 3, laptopB

**C6 · Settings with its files.** *Read:* [stage-c-screens.md](stage-c-screens.md) §1 and §2, [04b](04b-backup-export-import.md) §2, §5.7 and §7, this file §3.3.
- *Owns:* `:feature:settings`: index, Appearance, About with the licences, the guest pages, pickers, import sheet, **Delete guest data**.
- *In `:app`:* the Settings line of `HomeTabContent`; `HomeNavHost` with `settingsEntries`; `settings.gradle.kts`, `app/build.gradle.kts`. **`notyet/` loses the test card and `SampleLoader`** with their tests, and `AppViewModel` the events only they used. What stays there is the *not yet* sentence, for **Log in** and **Create account**, until Stage E, and for Notifications until Stage D.
- *Tests:* `SettingsIndexTest`, `AppearanceTest`, `LinksTest` (from `links_test.dart`), `LicencesTest`, `GuestDataViewModelTest` (busy, each outcome of §3.3, a second tap), `BackupSaveTest` (a provider that drops bytes, one that can't be read, a full disk), `ImportSheetTest`, `DeleteGuestDataTest`; from `stats_settings_auth_test.dart`; pictures.
- *On the phone:* save, delete everything, restore; an import of each kind; the four themes.

**C7 · Stats.** *Read:* [stage-c-screens.md](stage-c-screens.md) §3.
- *Owns:* `StatsTab`, `StatsCalendar`, `TrendChart`, the completion and mood cards.
- *Tests:* `StatsFiguresTest`, `StatsViewModelTest` (midnight, first day, no habits, all archived), `TrendChartTest` (points, gaps, touch, TalkBack steps), `StatsCalendarTest`, pictures, `RecompositionTest`.
- *On the phone:* every number beside today's app with the `year` sample.

**C8 · The Habit page.** *Read:* [stage-c-screens.md](stage-c-screens.md) §4.
- *Owns:* the page behind `HabitPageKey`; then the comparison of everything chat 3 built, on the connected phone, in all themes, at 2× text, with TalkBack.
- *Tests:* `HabitPageViewModelTest`, `HabitCalendarTest` (every status and shade, percent and not), `HabitNoteTest`, pictures: from `tiles_editors_detail_test.dart`.
- *On the phone:* the finished chat 3. **Write entry** opens chat 1's empty sheet unless chat 2 is already in `main`; CHECK + FIX looks at the two together.

---

## 5. Flutter's Own Answers

`frontends/android/tooling/flutter-answers/` is a small Flutter package that uses `frontends/mobile` by path. Nothing in `frontends/mobile` changes, and no Gradle build needs Flutter.

- **Run:** `flutter pub get`, then `flutter test save_answers.dart` in that folder. It has to be `flutter test`, because `backup.dart` reaches Flutter's own packages through `hp_icons.dart`. Its lock file is committed; `build/` and `.dart_tool/` are ignored.
- **What it does:** makes one guest database with fixed IDs and a fixed clock value for each case below, runs `buildBackup`, the two CSV exports, `readBackup` and `parseImportBytes`, and writes what came out. Random IDs of imports are replaced by `<kind>-<number>` in order of appearance, on both sides, before comparing.
- **Where the answers go:** `core/testing/src/main/resources/flutter-answers/`, beside the made-up input files, Loop's `.csv` and `.zip` included. **Not into `shared/`:** a change there makes the pipeline test the server, the website and the old app, for files only the Kotlin tests read. The three files already in `shared/import-cases/` are read where they are.
- **The files in `flutter-answers/imports/` are kept byte for byte** (`.gitattributes`): their line endings are part of what is tested, and Git would otherwise change them on commit. `habits-shapes.csv` mixes both kinds on purpose: CRLF between rows, LF inside a quoted note.
- **Cases:** an empty guest; one of everything; names with emoji, quotes, commas, line breaks, Arabic; formulas in cells; dead links; an entry without a journal; a version 1 file; every file form of [04b §5](04b-backup-export-import.md#5-imports) and every refusal text; Dart's number forms.
- **A case where Kotlin differs on purpose** (04b §8) has its own expected file, named `…-kotlin.json`, with the item's number in it.

---

## 6. The Same Data in Both Apps

`make_sample_backup.py` gains two sizes; `small` and `heavy` give the same files as before. It writes journals, entries, prompts and moods as well.

| Size | Holds | For |
|---|---|---|
| `year` | 14 habits of all kinds, 4 Routines, 3 Groups, two archived habits, a change of weekdays, 365 days with gaps and notes, 3 journals, 300 entries with marks, tags, moods, links | comparing every figure |
| `journal` | 5 habits, 5,000 entries of 20 to 4,000 characters over 6 years, one day with 128, one entry of 50,000 characters | scrolling, searching, memory |

**Comparing:** the file goes into today's app through *Restore from a backup file*, and into the new one through **Load sample data**, from C6 on through its own Restore. A restore replaces everything in today's app. Where it holds more than sample data, save a backup of it first and put that back at the end.

---

## 7. Speed and Memory

[stage-b.md §6.2](stage-b.md#62-speed-rules-each-with-a-check) holds here too. In addition:

| Rule | Checked by |
|---|---|
| No file, database or parsing work on the main thread; figures for Stats and the Habit page are worked out on `default` and arrive as finished state | `StrictMode` in `debug`; the ViewModel tests use a dispatcher that isn't the main one |
| Lists are lazy: Journal by row, not by day; the Habit page's notes and entries as list items | `RecompositionTest`, and scrolling the `journal` sample |
| Charts and calendars draw in one `Canvas` or draw modifier; an animation reads its value while drawing | `RecompositionTest`: a drag over the chart recomposes the read-out only |
| Below-the-fold cards of the Habit page wait until the page has slid 72 % | `HabitPageViewModelTest` with a paused clock |
| 5,000 entries: rows ready in 1.5 s on the A01, a search in 1 s, memory of the app under 160 MB | measured by hand in CHECK + FIX: `dumpsys meminfo`, log lines with times in `debug` |
| 16 calendar months kept at most | `StatsCalendarTest` |

---

## 8. What Proves Each Row

| Rows | Slice | Proof |
|---|---|---|
| GU-01, SY-07 | C1 | `GuestTest`, `DayNoteTest` |
| T-13 | C1, C8 | `PageStackTest`; the page itself in C8 |
| T-15 | C4 | `WritePillTest` |
| J-01 to J-03 | C1, C4 | storage tests; tab and sheet tests |
| J-04 to J-06 | C1, C5 | storage tests; entry, writer and prompt tests |
| GU-06, GU-07 | C2, C6 | backup tests; `BackupSaveTest`; a real file on the phone |
| ST-06 for guests | C3, C6 | export and import tests; `ImportSheetTest` |
| ST-01, ST-03, ST-08, GU-02 without App Lock | C6 | Settings tests |
| S-01 to S-05 | C7 | Stats tests |
| H-01 to H-05 | C8 | Habit page tests |

**For CHECK + FIX, look hardest at** the list in the [brief](stages.md#stage-c--journal-stats-habit-page-settings-and-backups), and at what no single chat could see: a journal entry opening the Habit page, the Habit page opening the writer and coming back to the changed list, **Open day** from both, and Android closing the app with a page under a sheet.

---

## 9. Choices Told (object if you disagree)

| ID | Choice |
|---|---|
| **C29** | Another day for a journal entry is picked in the app's own month calendar, the one Today unfolds, instead of Android's grey date window. The days that can be picked are the same: 1 January 2020 to today. The new app has no other use for the library that window comes from. |
| **C31** | *Open-source licences* is a page of our own that lists each project once with its licence, instead of Flutter's ready-made page with hundreds of rows. |
| **C33** | If a stored habit or entry can't be written into a backup, saving stops and says which one. Today's app would save a file that can't be restored afterwards. |

No questions for the owner: the source and earlier decisions answer everything else.
