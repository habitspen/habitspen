# Kotlin Stage C, BUILD chat 3: Settings, Stats and the Habit page

## 1. Branch, date and status

`feat/kotlin-c3-settings-stats-habit-page` · laptopB · 24 Dec 2026 · C6, C7 and C8 built, and joined with BUILD chat 2 (the Journal) and Flutter 3.50.4 from the other laptop (§4, *The join*). Some hand checks on the phone are still open (§4). Model: Claude Sonnet 5.6.

## 2. Owner decisions

None.

## 3. What the app does now

- **C6.** The Settings tab replaces the test page. Its rows open pages over the tab bar: Account (what a guest has), Appearance (four themes, four accent colours, celebrations, reduce motion, vibration), Privacy, Data (save a backup, the two CSV files, restore, import with a preview, delete everything), AI, About and the open-source licences. Things that need an account or come in a later stage say so. *Load sample data* is gone: a backup file is restored through **Data** instead.
- **C7.** The Stats tab: today's score, the 7 and 30-day averages and the longest streak; a month calendar that shades each day by its score, with *Open day*; a 7, 30 or 90-day chart that reads a day under your finger; how each habit is doing over that stretch; and moods beside habit scores. The figures are worked out only while the tab is on screen.
- **C8.** The Habit page: what the habit is and its Routines (or *Restore* if it is archived), four figures (running streak, best streak, last 30 days, days completed), a month calendar where a picked day can be opened or given a note, completion over 7, 30 and 90 days (average progress for a percentage habit), its notes and the journal entries linked to it, and *Edit*. *Write entry* opens the writing sheet, which still says it comes in a later stage (BUILD chat 2 builds it).

## 4. What was checked

### The full check

`./gradlew :feature:stats:recordRoborazziDebug check :app:assemblePreview -PupdateTestCounts`: `BUILD SUCCESSFUL in 5m 28s`, `1060 actionable tasks: 98 executed, 962 up-to-date` (the last run, on the final code).

Tests before → after: `:feature:settings` new, 52; `:feature:stats` new, 58; `:app` 46 → 46.

### C6, on the A01

- A 13 MB backup (5 habits, 3 Routines, 5,000 journal entries) was saved, everything deleted through *Delete guest data*, the app started again without an account, the file restored and saved again: every section was the same as in the first file.
- Imports of a Habits Pen file, a habits CSV, a journal CSV, Loop's CSV and Loop's ZIP each showed the right counts and were taken in; a text file was refused with a message.
- The four themes look right on Appearance; the last row can be reached with three-button navigation.
- The data was still there after installing the app again; it opened in 1 to 2 seconds and used about 60 MB of memory.

### C7, on the A01, beside today's app (v4.1.0)

With a year of sample use (14 habits, 3,906 logged days, 300 entries) in both apps: every tile, every December day of the calendar and the words of the trend, completion and mood cards were the same at 7, 30 and 90 days. One difference, the order of the words a screen reader says for today, was fixed.

### C8, on the A01, beside today's app

*Morning run* (check), *Read 20 pages* (percent) and *No phone in bed* (avoid): every figure and every calendar day were the same. The differences were in layout and spoken labels and were brought in line: the head, the figure tiles, the month header, the line above a picked day, the outline of rest days, the completion rows, and the boxed note and journal rows. The outline of rest days, the completion rows, the boxed rows and today's ring were changed after the A01 dropped off the computer: they have been seen in the test pictures only.

### Not run, because the A01 dropped off the computer

- The final build has not been installed on it.
- By hand: 2× text, TalkBack, gesture navigation, *Reduce motion* and *Remove animations*, closing and reopening the app, Back on the Habit page, adding and editing a note, *Restore* on an archived habit, and Black and Liquid Glass on Stats and the Habit page.
- **The A01 is not yet back as it was.** Today's app holds the year sample; its own earlier data is in `Download/habits-pen-backup-2026-12-24.json` on the phone, to be brought back with *Restore from a backup file*. Habits Pen (new) holds the year sample too, in place of the earlier journal sample. *Stay awake while charging* is on and was off before.

### Not proven

- How long a large import or restore takes on the A01.
- Frame rate while dragging over the trend chart (a test shows that only the reading and the legend are drawn again).

***Next:*** Stage D, BUILD chat 1 (laptopB), once this is in `main`.

## For the other laptop

- New file in your `:core:designsystem`: `theme/ThemePreviewLook.kt` (the look of a theme, for the Appearance cards).
- Hook-in lines in your `:app`: the Settings tab and its pages, the Habit page's doors. `notyet/NotYetScreens.kt`, `notyet/SampleLoader.kt`, its test and the test card's picture are deleted.
- `config/compose/stability.conf` has new lines for the import's refusals.
- The writing sheet that *Write entry* and a journal row on the Habit page open is `JournalWriterKey`, still the *not yet* sheet in `:feature:journal`.

### The join

*Write entry* and a journal row on the Habit page now open the real writer, not the *comes in a later stage* sheet described above.

- Two conflicts (`frontends/android/AGENTS.md`, `config/test-counts.properties`): both sides' rows and counts kept.
- One app test still waited for the old placeholder sheet; it now looks for the writer's *Cancel*.
- The plan's *laptopB* block no longer lists Flutter 3.47.9 as open.
- `./gradlew check :app:assemblePreview`: `BUILD SUCCESSFUL`.
- *Not run:* the joined build on a phone.

## 5. Owner actions

Run the report's last commands, then `git push origin main`.

## 6. Scope

`frontends/android/` and `docs/` only.

## 7. Follow-up

- **A fault in today's app:** the Habit page says *Current streak: 1 days*. The new app says *1 day*.

## 8. Files changed

In `frontends/android/`:

- `feature/settings/` (new module): the Settings tab, its pages, the backup, export and import screens, and their tests and pictures.
- `feature/stats/`: the Stats tab, the Habit page, and their tests and pictures.
- `core/designsystem/`: one new file, `ThemePreviewLook.kt`.
- `app/`: the wiring; the test card and the sample loader removed.
- `AGENTS.md`, `config/test-counts.properties`, `config/compose/stability.conf`, `settings.gradle.kts`, `tool/make_sample_backup.py`, the new module's lock file.

In `docs/`: `plans/kotlin-android-rebuild/README.md` (laptopB's *Next*) and this log.
