# Kotlin rebuild: Stage C, CHECK + FIX

## 1. Branch, date and status

Branch `fix/kotlin-stage-c-check` (from `main`, `3eba045`), night of 24 to 25 December 2026, on laptopA with both phones, without the owner. **Done.** Nothing is committed. Only `frontends/android/` and `docs/` changed. `origin/main` had not moved before the report.

The findings, with their outcomes: [stage-c-check.md](../../../plans/kotlin-android-rebuild/stage-c-check.md).

***Next:*** the owner runs the block of commands and pushes.

## 2. Owner decisions

No new ones. Where the plan and today's app differed, today's app won (K10); the plan is corrected in two places (search, and leaving the page during a backup).

## 3. What the app does now

In **Habits Pen (new)**:

- Deleting a habit from its own page goes back to Stats, instead of leaving *"This habit was deleted"* open.
- A new journal entry is visible at once at the top of the list. It was hidden above it.
- Leaving the page during a backup no longer throws the backup away.
- Search in 5,000 entries answers after about 1 second on the slow phone (3 before).
- The longest possible entry opens in about half a second there (7 seconds before).
- *Add note* opens the keyboard, and no white band covers the field any more.
- With large text the calendar's legend wraps instead of being cut off.
- Smaller things: Arabic and Urdu notes keep their letters at "…", numbers in the restore question and two looks of the Habit page are as in today's app.

## 4. What was checked

- **`./gradlew check`:** *BUILD SUCCESSFUL in 6m 29s*, 997 tests (was 982). The build for the phones (`:app:assemblePreview`) succeeded on the same code.
- **One test got more time afterwards:** `StoreLimitsTest` with 365,000 entries takes 30 to 50 seconds alone and stopped at 60 on a busy PC. It checks no speed. Now 5 minutes, as its neighbour has 3.
- Every *must fix* and *should fix* has a test that failed on the unrepaired code. K2 has none: the lost letter shows only on a phone.
- **On the A01, final build:** search with thousands of hits and with none, the longest entry, the legend at 2× text, a note typed and saved. On the build before it: deleting a habit from its page, a new entry at the top, Back during a 13 MB backup.
- **On the A15, final build:** *Add note*, the writer.
- **Both apps side by side on the A01, same backup:** December's days, averages, streaks, the mood card and the habit rows compared are the same. The habits CSV of both apps is the same byte for byte.
- Restore stopped by force leaves the old data whole. Real midnight with Stats open. All four themes, 2× text, Undo after deleting, importing a CSV as an addition.

The measured times stand in the [list](../../../plans/kotlin-android-rebuild/stage-c-check.md#speed-on-the-a01-one-run-each).

### Not run

- Reduce motion and *Remove animations* on the new screens, Android's gestures instead of the three buttons, a full phone, restoring an archived habit on the phone, a sheet held half-way, *Open day* on the phone.
- TalkBack's voice. Restarting a phone (the A01 has a PIN).
- How smoothly the chart follows a finger, measured.
- Backend, web and Flutter suites: none of their code changed.

### Not proven

- The pictures on GitHub's Linux machines, until the push.
- Times were measured once or twice each, and taps were sent by `adb`, not by a finger.

## 5. Owner actions

- Run the block of commands from the report, then push.
- **Phones:** the state after the whole night stands in the log of Stage D, chat 1.

## 6. Scope

Stage C, part CHECK + FIX. `frontends/mobile/` was read, not edited. No scoring, ADR, `GLOSSARY.md`, version or lint rule changed.

## 7. Follow-up

- **K1:** typing in an entry of 50,000 characters lags, in today's app as well. No repair.
- **K3:** a preview cut at the end of a line shows *"well.…"*, today's app no dots. Left as it is, since text does follow.

## 8. Files changed

Under `frontends/android/` unless said.

- **`app/`:** `AndroidManifest.xml`, `HomeNavHost`, `PageStack`; `PageStackTest`, `KeyboardRoomTest` (new).
- **`core/`:** `StoreReads`, `Text`, `JournalBodyText`; `StoreReadsTest`, `StoreLimitsTest`, `TextTest`, `JournalPartsTest` (new).
- **`feature/journal/`:** `EntrySheet`, `JournalContentBuilder`, `JournalScreen`, `JournalViewModel`; tests.
- **`feature/settings/`:** the *Data* page and its view model; tests.
- **`feature/stats/`:** the Habit page's screen, calendar, note rows and texts; tests, one picture.
- `config/test-counts.properties`, `AGENTS.md`.
- **Docs:** `docs/plans/kotlin-android-rebuild/{README.md,stage-c.md,stage-c-screens.md,stage-c-check.md}` (the last one new), this log.
