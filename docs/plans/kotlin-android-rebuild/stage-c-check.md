# Stage C check and repairs

24–25 December 2026 · Branch `fix/kotlin-stage-c-check` · laptopA. The list was complete before the first repair, except S5, which turned up while a repair was tried. **Verdict: Stage C is good enough to go on to Stage D.** Locations refer to the checked revision `3eba045`. File names are unique under `frontends/android`.

## CHECK evidence

- Read: [stage-c.md](stage-c.md), [stage-c-journal.md](stage-c-journal.md), [stage-c-screens.md](stage-c-screens.md), the three BUILD logs, the changes of chats 1–3, and the matching parts of the Flutter files. **Not read whole:** `journal_screen.dart` and `journal_composer_sheet.dart`.
- Another chat's first pass, from the code only, named three points. All three were tried here and hold: M1, M3, S1.
- Baseline `gradlew check :app:assemblePreview` on unchanged code: passed (12 min 17 s).
- **A01 (`R9PN108PDGJ`)**, samples of a year, of 5,000 entries (13 MB) and of extremes (Urdu names and notes, two entries of 50,000 characters): Stats, Habit page, Journal and its sheets, the writer, Data & sync, 2× text, a real midnight with Stats open, the app closed by Android, a restore cut off by force-stop.
- **A15 (`RF8WC04AAZY`)**, its own data: Appearance, About, Licences, saving a backup, Black and Liquid Glass, the size and name of every button on seven screens.
- **The same backup in both apps:** all days of December, the averages, streaks, habit rows and the mood card are the same. The habits CSV is byte for byte the same; the journal CSV differs only by the one entry deleted in the new app before.
- **After a force-stop 1.6 s into a restore** the old data was whole. That the restore was already writing at that moment is not proven.
- **TalkBack names:** no button without a name on Settings, Appearance, Data & sync, Journal, Filter, the writer and Stats. TalkBack itself was not switched on.

### Speed on the A01 (one run each)

| Action | New app | Today's app |
|---|---|---|
| Restore 13 MB | 3.4 s | 6.4 s |
| Memory with 5,000 entries, on Journal | 80 MB | 245 MB |
| Scroll 5,000 entries, late frames | 5 % | not measured |
| Search 5,000 entries, after the last letter | **about 3 s** (S1), now 1 s | freezes for more than 7 s and drops letters |
| Open an entry of 50,000 characters | **about 7 s** (S2), now 0.5 s | about 1 s |
| One letter in an entry of 50,000 characters | **2–3 s** (K1) | 1–2 s |
| One letter in an ordinary entry | 27 ms (median) | not measured |

## Must fix

### M1 · Deleting a habit from its page leaves *"This habit was deleted"* open

- **Where** `HomeNavHost.kt`, `onEditorDone`; it closes only the editor
- **Reproduce** Stats › a habit › **Edit** › delete. The Habit page stays, empty. Today's app goes back to Stats (`habit_detail_screen.dart`, line 599).
- **Proposed repair** When the editor says the habit was deleted, close the Habit page under it too.
- **Failed before** PageStackTest · `a habit deleted in the editor takes its page along`
- **Outcome** Fixed. Tried on the A01: back on Stats, with *"Water deleted"*.

### M2 · A new journal entry is hidden above the top of the list

- **Where** `JournalList.kt` and `JournalScreen.kt`; the list holds on to the first row it showed
- **Reproduce** At the top of the list write the first entry of a new day. *"Entry saved"*, the count grows, the entry can't be seen. After a restore the list opened at 22 December instead of the top; today's app opened at the top.
- **Proposed repair** A list that stood at the top stays at the top when its days change.
- **Failed before** JournalListTest · `atTheTopANewDayComesIntoView`
- **Outcome** Fixed. Further down the list still holds its place. Tried on the A01.

### M3 · Back during a backup throws the backup away, and says nothing

- **Where** `FileWork.kt`, `DataViewModel.kt`; the work ends with the page
- **Reproduce** A01, 13 MB: **Save a backup file**, then Back at once. No file, no message. From today's code: the save goes on after the page is left. Not tried in today's app.
- **Proposed repair** What was started runs to its end: saving, restoring, importing, deleting. [stage-c-screens.md §2.5](stage-c-screens.md#25-data--sync-gu-06-gu-07-st-06-for-guests) described the cancelling, so the plan is corrected too.
- **Failed before** GuestDataViewModelTest · `leaving the page lets a save run to its end` and the same for a restore
- **Outcome** Fixed, and the plan with it. On the A01 with 13 MB: Back 0.3 s after **Save**, the file is whole (12,942,940 bytes). As in today's app no message comes once the page is left.

## Should fix

### S1 · Search is slow with many entries

- **Where** `JournalViewModel.kt`, `JournalContentBuilder.kt`; each letter builds the list twice and scores every day of all years again; `StoreReads.kt`, `matches`
- **Reproduce** A01, 5,000 entries: about 3 s after the last letter, 5.6 s of work for four letters. The target was 1 s.
- **Proposed repair** Score the days once per state of the data; build the list only when what it shows changes.
- **Failed before** JournalViewModelTest · `a letter that finds the same entries builds nothing again`
- **Outcome** Fixed: about 1 s. The list was the smaller part; most of the time went into a lowercase copy of every entry and reading its tags. Now letters are compared in place and tags are read only where one can match. TextTest compares the new way with the old one, StoreReadsTest finds the same entries.

### S2 · The longest entry takes 7 seconds to open

- **Where** `EntrySheet.kt`, `JournalBodyText.kt`; all 680 lines and their tags are built at once
- **Reproduce** A01, an entry of 50,000 characters with tags.
- **Proposed repair** Build only the paragraphs on the screen.
- **Failed before** EntrySheetTest · `onlyTheLinesNearTheScreenAreBuilt`
- **Outcome** Fixed: about half a second. Lines without a blank one between them are one paragraph, so a paragraph of more than 24 lines is cut into pieces (JournalPartsTest). Shorter entries are built and read aloud as before.

### S3 · *Add note* doesn't open the keyboard

- **Where** `PickedDay.kt`, `Note`; nothing asks for the focus
- **Reproduce** Habit page › a logged day › **Add note**. The field needs a second tap. Today's field has `autofocus`.
- **Proposed repair** The field takes the focus when it opens.
- **Failed before** HabitPageScreenTest · `the note's field is ready to type in`
- **Outcome** Fixed. Tried on both phones; a note was typed and saved on the A01.

### S4 · With large text the calendar's legend is cut off

- **Where** `HabitCalendarCard.kt`, `Legend`; one row that can't wrap
- **Reproduce** A01, 2× text, Habit page: *"Not due · Missed · Do"*. Today's legend wraps.
- **Proposed repair** Wrap it.
- **Failed before** HabitPageScreenTest · `with large text the calendar's legend wraps`
- **Outcome** Fixed. Looked at on the A01 with 2× text.

### S5 · With the keyboard open, half of what is left of the page is white

- **Where** `AndroidManifest.xml`: `windowSoftInputMode` was missing, which today's app sets to `adjustResize`
- **Reproduce** Habit page, a logged day, **Add note**: a white band as high as the keyboard hides the field's lower half. Android pushes the page up, and the page also makes room itself. Found while S3 was tried on the A15; the same on the A01.
- **Proposed repair** The same line as in today's app.
- **Failed before** KeyboardRoomTest · `Android leaves the room for the keyboard to the page`
- **Outcome** Fixed. Looked at on both phones.

## Small

### K1 · Typing in an entry of 50,000 characters lags

- **Where** `WriterViewModel.kt`, `keep()`; `BodyField.kt`, `RichLook`
- **Reproduce** A01: 2–3 s for a letter; today's app 1–2 s.
- **Proposed repair** None, unless a cheap one turns up: both apps lag there, and an ordinary entry is smooth.
- **Outcome** No, because no cheap one turned up: Android lays out the whole text again at each letter, in both apps.

### K2 · Urdu and Arabic notes lose letters at "…"

- **Where** `PickedDay.kt` (the quoted note), `HabitCards.kt`, `NoteRow`; without `forName`
- **Proposed repair** Use `forName`, as every other typed text does.
- **Outcome** Fixed. No test: the lost letter shows only on a phone.

### K3 · A preview cut at the end of a line shows *"well.…"*

- **Where** `JournalBodyText.kt`, `JournalPreviewText`
- **Reproduce** An entry whose first two lines end exactly at a paragraph. Today's app shows no dots there.
- **Proposed repair** None, unless it is cheap: the dots say truthfully that there is more.
- **Outcome** No, because the dots are right.

### K4 · The restore question groups its numbers

- **Where** `DataPage.kt`, `RestoreCard`: *"5,000 journal entries"*, today *"5000"*
- **Proposed repair** Plain numbers, as today.
- **Outcome** Fixed.

### K5 · Two looks of the Habit page

- **Where** `HabitPageContent.kt`
- **Reproduce** From the code: *"This habit was deleted"* has no card, 22 sp title and reversed **Back**, and the page ends 16 dp above the bottom instead of 40.
- **Proposed repair** As in `habit_detail_screen.dart`, line 394.
- **Outcome** Fixed; the picture `c8_habit_deleted` shows it.

## Looked at, not a fault

- Android closes the app while an entry is being written: it opens on Today and the draft is gone. Decided so in [02 §5.4](02-system-architecture.md#54-start-up), as in today's app.
- A double tap on **Back** in the licences closes two pages; a search for `#` finds every entry with a tag: both as in today's app.
- Room for a sixth week under every month of the calendar: as in today's app.
- A backup with an entry of 50,001 characters is refused, by both apps.
