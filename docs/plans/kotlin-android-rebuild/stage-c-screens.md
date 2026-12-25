# Stage C: Settings, Stats and the Habit page

Written 24 Dec 2026. What these screens do in Flutter `4.1.0+42`, for [Stage C](stage-c.md), slices C6 to C8. Names shared between the chats are in [stage-c.md §3](stage-c.md#3-the-seams-named-exactly). Files are under `frontends/mobile/lib/ui/`. **Where this file gives no number or text, the named source file does; copy it, never invent it.**

---

## 1. For Every Screen

[stage-b-screens.md §1](stage-b-screens.md#1-for-every-screen) holds: shape, texts, refusals, 2× text on 360 × 640 dp, TalkBack, keyboard. In addition:

- **Rounding of shown percentages** is Dart's `round()`: half away from zero, on the unrounded figure. One function, `shownPercent(value: Double): Int`, in `:feature:stats`.
- **Numbers that count up** (`HpCountUp`) do so when the screen comes into view the first time, not at every change; with Reduce motion or *Remove animations* they stand at once.
- **Nothing here is worked out while drawing.** Figures come from `Snapshot` (`habitStats`, `scores`, `dayView`, `earliestDataDay`) on `default`.
- **Midnight and a changed time zone** move "today" while a screen is open, as on Today.
- **Texts at 13 sp in the source** (one line of the import sheet) are 14 here: no text of the app is smaller.

---

## 2. Settings (C6)

Sources: `settings_screen.dart`, `settings_guest.dart`, `settings_cards.dart`, `import_sheet.dart`, `links.dart`.

### 2.1 Index (ST-01)

`SettingsUiState`: `guest: GuestCard` (with `pendingEmail`, which stays null until Stage E), `rows`, `version`.

- "Settings." 40 sp. Profile card, radius 24: 52 dp circle with a phone, *"Guest on this phone"*, *"No account · this phone only"*, chevron. It opens Account. Below it **Log in** (2 parts wide) and **Create account** (3 parts, reversed), 48 dp.
- One card with seven rows of at least 56 dp, title left, value right:

| Row | Value | Opens |
|---|---|---|
| Account | — | §2.4 |
| Appearance | — | §2.2 |
| Notifications | — | **not yet**: the sentence of `notyet`, until Stage D |
| Privacy & security | — (*"Locked"* comes in Stage D) | §2.4 |
| Data & sync | *"Backup file"* | §2.5 |
| AI & MCP | *"Needs account"* | §2.4 |
| About | the version without the build number | §2.3 |

- With large text (14 sp shown as 20 or more) the value stands below the title.
- **Pages:** `SettingsPageKey(page: SettingsPage)`, ordinary entries of the back stack. Fixed header with `BackPill` *"Settings"* (*"Back to Settings"*) and "<Page>." 40 sp; the line under it appears after 2 px. Padding 18, 8, 18, 40. A section is heading 20 sp, muted text 14 sp, 12 dp, its card.
- **Log in** and **Create account** show the *not yet* sentence everywhere in this stage.

### 2.2 Appearance (ST-03)

- **Theme:** 2 × 2 cards, radius 20: a 70 dp preview, name and subtitle. The picked one has a 2 dp accent border; its padding is 1 dp less, so nothing moves. The preview is drawn with the values of `_ThemePreviewArt` and `_GlassMiniPreviewPainter`: the theme's background, a bar of 20 dp with a pill of 28 × 12, for glass three glows (`AccentColors.glassPreviewGlows`). TalkBack: *"<name>: <subtitle>"*, selected.
- **Accent colour:** four swatches of 46 dp with name; a check of 18 dp on the picked one; *"<name> accent colour"*; one tick. Two rows at large text.
- **Motion and feel:** *Celebrate perfect days* / *"Rings and flame at 100%"* · *Motion*, **Match device** or **Reduce**. Its knob glides in 300 ms also when Reduce is on, except under *Remove animations* · *Vibrate on ticks* / *"Android"*, which ticks once when switched on.
- *"Appearance is remembered on this phone."*

Everything goes through `store.settings.set(...)` and is seen at once, with Stage B's cross-fade.

### 2.3 About (ST-08)

| Row | Second line | Opens |
|---|---|---|
| Privacy policy | What Habits Pen keeps about you, for how long, and how to reach us. | `https://web.habitspen.com/privacy` |
| Terms of use | Your account, your data, fair use, and how the service runs. | `/terms` |
| Help & support | Answers to common questions · support@habitspen.com | `/help` |
| Open-source licences | Everything Habits Pen is built with | the page below |
| Version | Habits Pen for Android, version 5.0.0 | — |

The *Server* row shows only with another server, so not before Stage E. Links open in the browser (`ACTION_VIEW`); if there is none: *"Couldn't open a browser. The policy is at https://…"* (*The terms*, *Help*). At the end the mark, 72 dp, and "Habits Pen" with a light, accented "Pen".

**Licences (choice C31).** `Licences.kt` lists by hand: name, who made it, licence. In this stage: AndroidX and Jetpack Compose, Kotlin, kotlinx.coroutines and kotlinx.serialization (Apache 2.0), SQLite (public domain), Outfit and Urbanist (SIL OFL 1.1), and what else reaches the phone. The licence texts are raw resources, each once; a tap on a row shows its text on a page of its own. `LicencesTest` reads `app/gradle.lockfile` and fails when a library group of the release build is in no row.

### 2.4 Guest pages without files (GU-02)

Texts word for word from `settings_guest.dart`.

- **Account:** section *"Guest on this phone"* with the paragraph that begins *"You are using Habits Pen without an account."* · card *"Cloud sync"* with both buttons.
- **Privacy & security:** the note *"Signed-in devices, sign-in emails and recent activity belong to an account, so they are hidden while you use Habits Pen without one."* **The fingerprint section is left out** until Stage D.
- **AI & MCP:** *"AI assistants"* / *"Connect Claude, ChatGPT, Cursor and more to read and update your habits."*, card *"Needs an account."* with both buttons.

### 2.5 Data & sync (GU-06, GU-07, ST-06 for guests)

*"Backup file"* / *"Without an account, nothing is synced. Save everything on this phone as one file, or put a saved one back."* Five outlined pills, 48 dp, 10 dp apart, then the warning *"Anyone with this file can read your habits and journal."*

`DataUiState`: `busy: DataTask?`, `question: DataQuestion?` (Restore, DeleteAll), `import: ImportPreview?`, `problem: FileProblemText?`, `notice`. **One `busy` for everything:** while something runs, all buttons are faded to 0.45 and dead, and the page stays usable otherwise.

| Button | What happens |
|---|---|
| **Save a backup file** | system save window with the name of [04b §2](04b-backup-export-import.md#2-files-in-and-out-storage-access-framework) → `save` → compare length and SHA-256 → *"Backup file saved."*, the unchecked sentence, or *"Couldn't save the backup file. Try again."* |
| **Restore from a backup file** | system window → `stageBackup` → question *"Replace everything on this phone with this backup?"* / *"The file holds 14 habits, 4 routines and 300 journal entries. They replace everything on this phone now."*, over the limits also 04b §3.2's sentence; **Replace** / **Keep what’s here** → `restore` → *"Backup restored."* |
| **Export habits log (CSV)** | save window → `exportHabits` → *"Habits CSV saved."* or *"Could not save the file."* |
| **Export journal (CSV)** | the same → *"Journal CSV saved."* |
| **Import data (JSON, CSV, Loop)** | system window → `stageImport` → the import sheet, §2.6 |

- What can't be read is told **in red under the buttons** for a restore (TalkBack reads it by itself), and as a toast for an import.
- **Long work can be left alone:** staging, saving and restoring run in the ViewModel, so turning the phone doesn't stop them. Leaving the page asks nothing. Saving, restoring, importing and deleting go on to their end (`NonCancellable`, [04c §4](04c-accounts-writes-and-privacy.md#4-the-write-gate)), without a message, as in today's app; only reading a picked file stops (corrected in the check, [M3](stage-c-check.md)).
- A system window that comes back after Android closed the app: the answer is dropped, nothing has been changed.
- **Cloud sync:** *"Sync with the web app and your other devices: log in, or create a free account. This phone’s data comes with you."* and both buttons.
- **Delete guest data** / *"Remove everything from this phone and go back to the first screen."* Red pill → *"Delete everything on this phone?"* / *"Save a backup file first if you may want it."*, with **Save a backup file** inside the card, **Delete**, **Keep my data**. Then `wipe(DELETE_GUEST_DATA)`. Theme, accent and `welcome_seen` stay. *"The first screen"* is Welcome in this stage, because logging in doesn't exist yet; Stage E changes that.

### 2.6 The import sheet

- *"Import Habits CSV"* (or *Journal CSV*, *Habits Pen JSON*, *Loop Habit Tracker*), 24 sp. *"2 routines · 14 habits · 3,210 check-ins · 1 journal · 12 journal entries"*. *"3 row(s) skipped due to missing or invalid fields."*
- **Merge** / **Replace all**, TalkBack *"Merge with existing data"* / *"Replace all existing data"*, with the sentence of [04b §5.7](04b-backup-export-import.md#57-preview-and-applying) below.
- **Cancel** | **Import** → *Importing…*. With *Replace all* the first tap turns the button into **Confirm replace** and shows *"Tap "Confirm replace" to permanently overwrite your current data."*; changing back to Merge takes that away.
- Done: *"Import complete."* and the sheet closes. A refused merge (a limit) stands in the sheet, which stays open. While importing, the sheet can't be closed.

---

## 3. Stats (C7)

Sources: `stats_screen.dart`, `stats_view.dart`, `stats_charts.dart`.

### 3.1 State and figures

`StatsUiState`: `hasHabits`, `through`, `tiles`, `calendar`, `range: StatsRange` (7, 30, 90; 30 at first), `trend`, `completion`, `moods`. Events: `PickRange`, `ShowMonth`, `PickDay`, `OpenDay`, `OpenHabit`, `ManageHabits`. Range and month are in `SavedStateHandle`.

- **Averages leave out today** and days without a score: the mean of the daily scores, half rounded up, worked out in whole numbers (`avgRounded` multiplies by 1,000 first; port it as it is).
- **Longest streak:** the largest current streak among active habits; at a tie the first in Habit order.

Without any habit: *"Nothing to show yet"* / *"Create a habit and log a few days to see your progress."* and nothing else.

### 3.2 The four tiles (S-01)

"Stats." and *"Through 25 November 2026 · averages use completed days"*. Tiles 2 × 2, radius 22, at least 118 dp, number 34 sp counting up, *"–"* when there is none.

| Tile | Number | Below |
|---|---|---|
| **Today** (reversed) | today's score, no unit | *"4 of 5 done"* · *"Nothing due"* |
| **7-day average** | % | *"+5 pts vs prior 7 days"* green, *"−5 pts …"* red (a real minus sign, U+2212), *"0 pts vs prior 7 days"*; without a prior week *"Last 7 full days"* |
| **30-day average** | % | *"Last 30 full days"* |
| **Longest streak** | N day / days | the habit's name · *"No streak running"* |

### 3.3 Calendar (S-02)

Card with ‹ month ›, *"December 2026"*, below it *"avg 74%"*, or *"Tap a day to open it"* in the current month and in months without an average. Six rows always, 48 dp cells, 6 dp apart, and the gaps belong to the nearest cell. `HpSlidePager`, from the month of `earliestDataDay` to the current one.

| Day | Look |
|---|---|
| 0 % | `line`, ink text |
| more | `lerp(background, accent, 0.2 + percent × 0.008)`; text near-black or white, whichever is easier to read |
| nothing due | background (glass: clear), 1.5 dp outline `line2` |
| still to come | 1.5 dp outline `line`, muted text |
| before the first day | no outline, muted at 65 % |
| today · picked | 2 dp ring in ink · in accent |

A tap picks a day, a second one lets go. Below: swatch, *"80% · 4 of 5 done · Thu, 5 Nov"* or *"Nothing due · Thu, 5 Nov"*, and **Open day**. Another month lets go of the day. If the current month is shown at midnight on the 1st, it moves on. TalkBack, with the date from `longDateLabel`: *"Thu, 5 Nov: 80%, 4 of 5 done"*, *"nothing due"*, *"before you started"*, *"still to come"*, with *"(today, in progress)"*. The average of a month leaves out today.

### 3.4 Trends (S-03)

Heading *"Trends"* and **7 days / 30 days / 90 days** for all three cards below.

**Chart** in one `Canvas` of 204 dp, title *"Daily score — last 30 days"*:

- Left 46, right 8, top 10, baseline at 164 dp. Lines and labels at 0, 25, 50, 75, 100 %. Four dates (*"5 Nov"*) at `round(q × (n − 1) / 3)`, the first aligned left, the last right.
- **Daily line** 1.8 dp grey, broken where a day has no score; a day alone is a dot of 3 dp. **7-day average** 3.2 dp accent, joined over gaps, with a fill of 12 % (dark 16 %) down to the baseline; one point alone is a dot of 4 dp.
- Points: the last N finished days, today left out. The average of a day is `avgRounded` of the 7 days that end with it, so scores are fetched from `today − 97`.
- Drawn from left to right in 650 ms, again when the range changes.
- **Touch:** tap or drag takes the nearest day; the same day again or a tap outside lets go. Dashed line, two ring dots, and in place of the legend *"Thu, 5 Nov · Daily 80% · 7-day avg 74%"* (*"–"* where there is none). Untouched: *"7-day average"*, *"Daily score"*, *"Touch the chart to read a day."* A drag up or down scrolls the page.
- **TalkBack:** one adjustable element. *"Daily score, last 30 days. Average 74%. Latest 80% on Yesterday, 24 Nov. Swipe up or down to read each day."* (*"No scores yet."*). Each swipe is one day, starting with the newest: *"Thu, 5 Nov: daily 80%, 7-day average 74%"*, *"not logged"*, *"none"*.
- No finished day yet: *"Trends appear after your first full day"*.

### 3.5 Completion by habit (S-04)

*"Completion by habit — last 30 days"* / *"Share of due days completed (30-day average for percentage habits), with streaks."* One row per active habit: dot, name in one line, *"80%"*, *"Avg 65%"* or *"Not due"*; 8 dp bar in the habit's colour that grows in 560 ms; flame and *"5-day streak · best 12"*, *"No streak · best 12"*, *"No streak yet"*. A percentage habit always shows its 30-day average, whatever the range: *"30-day average: 65% · …"*, *"Not due in 30 days · …"*. A tap opens the Habit page (`BackTo.STATS`). All archived: *"All habits are archived."* and **Manage habits**.

### 3.6 Mood & Journal (S-05)

*"Mood & Journal — last 30 days"* / *"Entry mood distribution and average completed-day habit score."* From `store.reads.moodFigures(today, days)`. Always five rows: `MoodChip`, *"3 entries"*, *"72% avg"* or *"—"*, a bar relative to the most frequent mood. No mood in the range: *"Tag journal entries with a mood to see how your days line up with your habit scores."* TalkBack sums it up as in the source.

---

## 4. The Habit Page (C8)

Source: `habit_detail_screen.dart`. A page behind `HabitPageKey(habitId, from)`.

### 4.1 State

`HabitPageUiState`: `Reading` · `Deleted` · `Shown(header, tiles, calendar, picked, completion, notes, entries)`. Events: `ShowMonth`, `PickDay`, `EditNote`, `TypeNote`, `SaveNote`, `CancelNote`, `Restore`, `PageArrived`. The month, the picked day and a note being typed are in `SavedStateHandle`.

- **Deleted:** *"This habit was deleted"* and **Back**. Deleting in the editor closes the page itself.
- **Two steps:** header and tiles at once; calendar and cards after the page has slid 72 % (`PageArrived`), fading in over 220 ms.

### 4.2 Head (H-01, H-02)

- `BackPill` *Today*, *Tiles*, *Stats* or *Journal* (*"Back to today"*), and **Edit**, reversed. The editor opened here has no *View history & stats*.
- Badge 56 dp in the habit's colour, name 36 sp with an accent full stop, description, and *"Every day · Check-off · High importance · Reminder 07:30 · Since 25 November 2026"*, the time in the phone's 12 or 24 hours. Chips of its Routines in day order.
- **Archived:** *"Archived on 5 December 2026. Its history still counts."* and **Restore**: *"<name> restored"*, or the refusal.

| Tile | Number | Below |
|---|---|---|
| **Current streak** (reversed, flame) | N day / days | *"Running now"* · *"No streak running"* |
| **Best streak** | N day / days | *"All-time best"* |
| **30-day completion** · for percentage **30-day average** | %, *"—"* | *"Share of due days"* · *"Average on due days"* · *"Not due in 30 days"* |
| **Days completed** · for percentage **Days with progress** | `totalDone` | *"Logged all time"* |

Radius 22, padding 16, at least 144 dp times the text size, counting up in 700 ms. From `snapshot.habitStats(today)`.

### 4.3 Calendar and notes (H-03, H-04)

Radius 28, padding 18. *"December 2026"* and *"18 of 24 due days done"* (*"with progress"* for percentages; *"No due days yet"*). Square cells, radius 11, 6 dp apart, six rows. From the earlier of start date and first entry to the current month.

**What a day is** (one pure function, `habitDay(...)`, with a test row for each):

| Day | Status | Shade |
|---|---|---|
| logged; an entry always counts as due | *"Done"*, *"Stayed clean"*, *"65% done"*, *"Slipped"*, *"Not done"* | check and avoid: 5 or 0; percentage: 1 to 5 as in the source |
| due, past, not logged | *"Missed"* | 0 |
| due, today, not logged | *"Due today"*, not counted yet | outline |
| not due | *"Not due"* | outline |
| before the start · after today | *"Before you started"* · *"Still to come"* | 45 %, can't be tapped |

Colours `HpColors.calendarShade(0..5)` and `calendarShadeText`. Today 1.8 dp accent, picked 2.2 dp ink. Legend *"Not due · Missed · Done"*, for percentages *"Not due · Less ▢▢▢▢▢▢ More"*. TalkBack: *"Thu, 5 Nov: done, note: …"*, today with *"(today)"*.

**Picked day,** below the grid: swatch, *"Done · Thu, 5 Nov"*, the note in “ ” (2 lines), **Open day**. On a logged day also **Add note** or **Edit note**, which opens in place: *"Note for Thu, 5 Nov"*, 2 to 5 lines, at most 5,000, hint *"How did it go?"*, **Cancel**, **Save note** (only when the trimmed text differs). It saves with `store.logEntry(habit, day, sameValue, note)`; *"Note saved"* or *"Note removed"*. The value is the stored one when the write runs. If the day was cleared meanwhile, the field closes and nothing is saved.

### 4.4 Cards (H-05)

- **Completion** (*"Average progress"* for percentages) / *"Share of due days it was completed."* or *"Mean percentage across due days."*: last 7, 30 and 90 days, *"80%"* or *"Not due"*, bars growing in 620 ms.
- **Notes** / *"Notes logged for this habit. Tap one to see that day."*: newest first, from `store.reads.notesOf(habit)`. A tap picks the day, shows its month and scrolls up to it in 360 ms. Empty: *"No notes yet. Pick a logged day on the calendar to add one."*
- **Journal entries** / *"Reflections linked to this habit."* with **Write entry** (`onWrite`): from `store.reads.journalEntriesOf(habit)`, date, `MoodChip`, title, the whole body with `JournalBodyText`, *"Added via …"*. A tap opens the writer for it (`onEditEntry`). Empty: *"No journal entries linked to <name> yet."*

Notes and entries are items of the page's `LazyColumn`, not one tall card, though they look like one: the first and last item draw its rounded ends.

---

## 5. Look Hardest At

| What | Why |
|---|---|
| Every figure of the `year` sample on Stats and the Habit page, beside today's app | the reason for this stage |
| A habit whose weekdays changed; one started today; one archived; one never due | the rules meet here |
| The first day of use, the 1st of a month, midnight with Stats open | empty averages, a month that moves on |
| Saving to Google Drive, to the phone and to an SD card; the window closed; the phone turned while it is open | each storage app behaves differently |
| A restore stopped by force (`adb shell am force-stop`) while it writes | all of the old data or all of the new, never a mix |
| The bar and the chart in Liquid Glass and in Black | thin lines on dark |
| 2× text on the A01: the four tiles, the calendar's footer, the segmented control | the narrowest places |
