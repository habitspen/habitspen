# Kotlin Stage C, BUILD chat 2: the Journal · and Flutter 3.50.4

## 1. Branch, date and status

`feat/kotlin-c2-journal` (from `main` at `ab672a3`, merged) and then `fix/kotlin-journal-hand-checks` (from `main` at `224398f`) · laptopA (A15) · 24 Dec 2026 · Model: Claude Sonnet 5.6.

**Built, tried by hand on the A15, and four faults repaired** (§4, *By hand*). The A15 was locked when the Journal was built; it was tried once unlocked.

## 2. Owner decisions

**K20:** Flutter **3.50.4** on both laptops and on GitHub.

## 3. What the apps do now

**Habits Pen (new), the Kotlin app**

- **The Journal tab (C4).** Entries day by day, newest first, with each day's score. Search, the filter sheet (mood, habit or Routine, tag), a button that jumps to the top or bottom of a long list, the pen. The Journals sheet with a count for each journal, and the editor to add, rename, recolour and delete one.
- **Today.** *Write about today* shows how many entries the day has.
- **An entry (C5).** A tap on a row opens it whole: date and time (a tap picks another day, saved at once), mood, journal, prompt, text, the linked habit or Routine, tags. Edit and delete, with *Undo*.
- **The writer (C5).** Title, text with **bold**, *italic* and underline, `#tags` coloured while typing, journal, day, mood, link to a habit or Routine, a prompt, and your own prompts. It asks before throwing typed words away. What was typed survives a turned phone or a new text size; after Android closed the app it starts on Today without it, as planned ([02 §5.4](../../../plans/kotlin-android-rebuild/02-system-architecture.md#54-start-up)).

**Today's app (Flutter)** looks and behaves as before. It is now built with Flutter 3.50.4 (`4.1.2+44`).

## 4. What was checked

### Flutter 3.50.4

- `flutter analyze`: 64 notices that `package:flutter/material.dart` will move; each import now says so (`// ignore`). *No issues found.*
- `flutter test`: one test failed, *"0 <-> 1 streak roll…"*: the new version reports a loaded font later. The test now loads it before the screen exists. The app's code didn't need a change.
- After that change, the whole suite again: `flutter analyze` *No issues found*, `flutter test` **603 passed, 15 skipped** (the live sync tests, run separately below).
- Phone sync against a real server with 3.50.4: today's app 15 passed, `4.1.0+42` 15 passed, `4.0.0+19` 14 passed.
- Release build installed over today's app on the A15 (`4.1.2`), data kept. The app started and nothing crashed. **Its screen was not seen** (phone locked).

### C4

- Its own tests passed before C5 started. The full `check` was first run after C5, not between the two slices as the plan asks; what it then found in C4's code was repaired (below).

***Next:*** C5.

### C5

- The first full `check` was red: about 40 style and Lint points in both slices (unnamed values, `else` in exhaustive `when`, two `@OptIn` without a reason, `LocalDate.EPOCH` needing Android 14, state that a fade could leave behind when a touch cancelled it). All repaired; no rule was changed or switched off.
- Last `./gradlew check -PupdateTestCounts`: `BUILD SUCCESSFUL in 1m 56s`, `739 actionable tasks: 43 executed, 696 up-to-date`.
- Tests before → after: `:feature:journal` 0 → 75, `:feature:today` 105 → 106. No other module's count or pictures changed.
- 33 pictures of the Journal were recorded and looked at (tab, sheets, entry, writer and panels, four themes, 2× text). Seen there and repaired: the chosen prompt stood too tall, later days in the day picker looked pickable, wrapped pills touched at 2× text.
- Preview build installed and started on the A15.

**Changed from the plan, or where the plan and today's app differ**

- An entry's sheet shows **all** its tags, as today's app does (`stage-c-journal.md §6` says only those not in the text).
- A row shows the source's name only, as today's app does.
- The writer's link panel also offers an archived habit that the entry is already linked to.
- A new entry without a journal named goes into the **main** journal, as today's app does.
- The writer uses the older text field (the plan allows either); Kotlin marks it as dated, and the code says why it stays.
- `HpSheet` can leave out its drag handle, `MonthCalendar` has a latest day (`:core:designsystem`, `:core:ui`).

### By hand on the A15, Samsung keyboard

**Repaired**

- **Enter repeated the corrected word.** *"ok"* and Enter gave *"Ok"*, a new line, *"OK"*: the keyboard sends its correction beside the key. The writer now makes the new line one frame later.
- **Long sheets went under the clock** (the writer with the keyboard up, *Filter* with many habits). Every sheet now stops below the status bar, as today's app does; full-height sheets keep their size.
- **The keyboard stayed over a sheet** (an entry opened from search results). Opening a sheet now takes the cursor from the screen behind.
- **A wide hole in *New journal*** between + and the words.

**Worked:** the empty states; writing with bold, a suggestion, an emoji, a `#tag`, a title, a mood, a link; pasting two lines; the Mood, Link, Prompt and Tag panels and *My prompts* (add, delete); Back closes the keyboard, then asks before discarding; a swipe down on a changed draft asks too; *Add*, *Save*, delete, *Undo*, moving an entry to another day; a new journal and deleting it; search; the *Filter* sheet; 1.3× text with the draft kept; *Remove animations*.

After a sheet opened over the writer or the search box closes, the keyboard comes back with a tap on the text, not by itself. Today's app was not compared here.

**After the repairs:** `./gradlew check -PupdateTestCounts`: `BUILD SUCCESSFUL in 5m 56s`. Tests before → after: `:core:designsystem` 48 → 50, `:feature:journal` 75 → 77. One picture re-recorded (`c4_journal_journals_sheet`). The new tests for Enter and for the cursor were seen to fail without their repair. The final build is on the A15, where Enter (also with a correction, *"im"* → *"I'm"*) and *New journal* were seen again. The phone's stay-awake, text size and animations were put back, and the test entry and journal deleted.

### Not run

- Gboard; swipe typing and voice. A sheet held half-way; the back gesture (the A15 has three buttons); the *Reduce motion* setting of the app.
- The last row above the tab bar and the jump button with many entries; a filter that empties the list during a jump; the `year` and `journal` samples (loading one replaces what is on the phone).
- An entry of 50,000 characters typed into, keyboard with panel and discard card at 2× text, a tag in Arabic or Urdu.
- Screenshots beside today's app; themes other than Light on the phone.
- The A01. Scrolling and search speed with many entries.
- `flutter build appbundle` and the release workflow (needs the upload key; runs on a tag).

### Not proven

- That the new pictures and tests also pass on GitHub's Linux machines, both apps. They ran on Windows only.

***Next:*** the owner merges; then Stage C, CHECK + FIX, once BUILD chat 3 is in `main` too, with *Not run* above.

## For the other laptop

- Flutter is **3.50.4** on both now. The sentence about 3.47.9 in laptopB's *Next* block is out of date.
- `journalEntries` now needs `store`, `clock`, `onToast` and `onDone` as before and opens the real writer: a `JournalWriterKey` with `habitId` from the Habit page links the new entry to it.
- Added in shared places: `CalendarDays.latest`, `TALL_SHEET_METADATA`, `HpSheet(showHandle)`, `HpTallSheet`.
- Every `HpSheet` now stops below the status bar and takes the cursor as it opens: a field in a sheet must ask for it itself. A full-height sheet body uses `HpTallSheet(share = …)`.

## 5. Owner actions

Run the report's commands, then `git push origin main`. Build and upload `4.1.2+44` when wanted:

```powershell
cd C:\Users\sharjeel\dev\habitspen-public\frontends\mobile; flutter build appbundle --release
```

```powershell
cd C:\Users\sharjeel\dev\habitspen-public\frontends\mobile; flutter build apk --release
```

Release notes for Google Play (they repeat `4.1.1`'s line in case it was never uploaded):

```text
<en-US>
Journal: words that are both bold and italic now show correctly, without stray asterisks. Bold that follows straight after italic is no longer lost. Plus behind-the-scenes updates.
</en-US>
```

*Kotlin app checks* of run 51605088262 on GitHub failed because a build tool could not be downloaded; *Re-run* is enough.

For the hand-check repairs only, the report's commands are enough; to put the build on a phone:

```powershell
cd C:\Users\sharjeel\dev\habitspen-public\frontends\android; powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 -Serial RF8WC04AAZY
```

## 6. Scope

`frontends/android/`, `frontends/mobile/` (Flutter upgrade), `.github/workflows/`, root documents and `docs/`. No change to `backend/`, `frontends/browser/`, `shared/`, `scripts/` or `deploy/`.

The hand-check repairs touch `frontends/android/` and `docs/` only: *Kotlin app checks* runs on them, and nothing goes to the server.

**Pipeline (first branch):** `ci.yml` changed, so the next push of `main` **deploys the server** (with unchanged server code). *Phone app*, *Phone sync against a real server*, both *Older phone app* jobs, *Kotlin app checks* and the release workflow use what changed.

## 7. Follow-up

- Flutter 3.50.4 warns that it will soon drop today's app's Gradle 9.3.1, Android build plugin and Kotlin 2.4.10. Nothing fails today.
- A later Flutter removes `package:flutter/material.dart` from the framework; today's app would then take it as a package.

- The picture check lets 0.5% of the pixels differ, so the old *Journals* picture still passed with the button changed. Small moves need a look, not only a green `check`.

## 8. Files changed

**Hand-check repairs:** `core/designsystem` (`HpSheet.kt`, `HpSheetTest.kt`), `feature/journal` (`BodyField.kt`, `RichField.kt`, `WriterScreen.kt`, `EntrySheet.kt`, `JournalsSheet.kt`, two tests, pictures), `feature/tiles` (`EditorSheet.kt`), `config/test-counts.properties`, the rebuild `README.md`, this log. All under `frontends/android/` or `docs/`.

**The first branch:**

- `frontends/android/feature/journal/`: tab, sheets, writer, strings, tests and pictures.
- `frontends/android/feature/today/`: the count on the pill, its test.
- `frontends/android/core/designsystem/`, `core/ui/`: sheet handle, latest calendar day, tall-sheet mark, a type style.
- `frontends/android/app/`: the day handed to the writer, the sheet without a handle.
- `frontends/android/AGENTS.md`, `config/test-counts.properties`.
- `frontends/mobile/`: version, `pubspec.lock`, 64 files with the `// ignore` line, one test, `AGENTS.md`, `README.md`.
- `.github/workflows/ci.yml`, `release-android.yml`; `AGENTS.md`, `README.md`, `CONTRIBUTING.md`.
- `docs/architecture/mobile-gotchas.md`, `docs/plans/kotlin-android-rebuild/` (`README.md`, `two-laptops.md`), `docs/trackers/decisions-ui-and-product.md`, this log.
