# Kapp 5.0.0 · Stage F, CHECK + FIX

## Branch, date and status

`fix/kotlin-stage-f-check`, 28 Dec 2026, laptopA with both phones. **Done, not committed.** Begun by GPT-6.3 Astra, finished by Claude Opus 5.6 after Astra's limit ran out. *Kapp* is the Kotlin app, *Fapp* the Flutter app (4.1.0 on the A01, 4.1.2 on the A15).

## Owner decisions

`K23`: the release may be installed over Fapp once on each phone, as the last step, with a checked backup first and everything put back afterwards.

## What the app does now

- **A very full phone no longer closes the app.** With the biggest backup (512 active habits, each in 128 Routines, 365,000 ticks) Tiles filled the A01's memory and the app closed. Now it stays at well under half of what Android allows. Ordinary lists behave as before.
- **A very quick swipe on a slow phone** always turns the page.
- **"Update required."** stands once under **Data & sync**, not twice.
- **Building:** an unsigned build never looks at the upload key's settings; the phone script refuses a cut-off backup and never throws an earlier copy away; the look into the release files notices a missing font; the speed tool can't tap into another app or pass on a single run.

The findings one by one: [stage-f-check.md](../../../plans/kotlin-android-rebuild/stage-f-check.md).

## What was checked

### Automatic checks, on the final code

- `gradlew check :app:assemblePreview`: **BUILD SUCCESSFUL in 8m 42s**, 1343 actionable tasks; counts in `config/test-counts.properties`.
- `scripts/test_live_sync.py --kotlin`: 17 of 17 against the real server. Run before the *Update required* repair, which changes one sentence on a page.
- Release files, unsigned: `check_release.py`: *Nothing found that doesn't belong there.* `.aab` 12,595,766 bytes, 4.3 MB to download on each chip type, within the budget.
- `tool/`: 55 Python tests and `test_phone_backup.ps1` pass.

### The A01 rows chat 3 left out

[The A01 column](../../../plans/kotlin-android-rebuild/stage-f-walk.md) is filled but for two parts that need a person. The account rows ran in a disposable debug copy (`com.habitspen.app.stagef`, removed again) against a throwaway server on this PC; no mail left it.

| What was done | What happened |
|---|---|
| A guest with a year of data signs up, confirms, logs in | *Log in to finish* on both pages, the moving screen, *Downloading your history*, then *Up to date* |
| Offline tick, then **Sign out** | the question says that 1 change would be lost |
| Log in without a server | *Can't reach the server. Check your connection.* |
| Password changed; reset by code, first a wrong one | *4 tries left*, then *Password changed.* |
| A guest logs in to an account that exists | *Bring this phone's data?*; *Use only* asks again; *Add* brings the tick |
| Server too busy, server too new (a stand-in gave the server's own answers) | the wait is shown and kept; the *Update required* card. Finding 9 |
| Server rolled back to an older copy (on the A15) | the tick made in between came back to the server |
| Account deleted; signed out | phone emptied; 77 alarms before, 0 after |
| First download of the big account | at most 114 MB, in the debug build (200 allowed) |
| A reminder with the app closed; tapped | rang within 4 seconds of its minute; opened the habit's page |
| Restore in Archived; empty pages; un-tick with a note and Undo; the last tick of the day; start, theme change, Reduce motion, Remove animations | as in Fapp |

### The biggest backup on the A01 (`preview`)

Read in 65 s, replaced in 34 s, longest picture 22 ms. Java memory (128 MB is the limit): Tiles 48 MB once settled, Stats 57 MB, Reorder 84 MB. Before: closed at 128 MB.

### Speed, measured again

Three runs of each app in turn, the middle one counts, `heavy` sample (the writer: `journal`), Light. These were measured before the memory repair, which doesn't touch lists of this size.

| Phone | Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |
|---|---|---|---|---|---|---|
| A01 | `habit_page` | 7.38 % | 8.03 % | 66.8 ms | 99.9 ms | yes |
| A01 | `settings_page` | 3.59 % | 9.27 % | 66.9 ms | 50.5 ms | yes |
| A01 | `journal_writer` | 3.76 % | 18.75 % | 50.4 ms | 83.5 ms | yes |
| A01 | `tab_swipe` | 0.5 % | 3.22 % | 183.8 ms | 50.1 ms | **not reached**: pause |
| A15 | `editor_habit` | 4.28 % | 3.81 % | 33.4 ms | 482.7 ms | yes |
| A15 | `tiles_routines` | 2.69 % | 0.0 % | 33.5 ms | 23.4 ms | **not reached**: late |
| A15 | `editor_routine` | 4.32 % | 1.46 % | 50.0 ms | 33.4 ms | **not reached**: late |
| A15 | `habit_page` | 5.11 % | 1.2 % | 50.7 ms | 33.4 ms | **not reached**: late |
| A15 | `settings_page` | 4.66 % | 1.08 % | 49.9 ms | 83.2 ms | **not reached**: late |

On the A01 Kapp's numbers are about those of chat 3; it is Fapp that swings (the writer 1.81 % then, 18.75 % now), so a *yes* there says less than it seems.

### The release over Fapp, on both phones

[stage-f-release.md §6](../../../plans/kotlin-android-rebuild/stage-f-release.md#6-installed-over-fapp-in-check--fix), signed with the throwaway phone-test key.

| Step | A01 (Android 12) | A15 (Android 17) |
|---|---|---|
| Fapp's backup, saved again right before | 60 habits, 2,418 check-ins, the same records as the copy Kapp had read | the same |
| Update, app not opened | Android's log: cleared within a second | cleared within a second, with notifications refused |
| First opening | Welcome, nothing of before | Welcome, notifications not allowed |
| A habit with a reminder, app closed | rang in its minute | rang 81 s late: Android 17 rings to the minute only after **Allow on-time reminders**, which the Notifications page offers |
| The same release again, force stop | habit there; one clearing in all | habit there; one clearing in all |
| Fapp's backup restored, ten days' scores | all ten as in Fapp | all ten as in Fapp |
| Every tab, CSV exports, a new backup, licences | work; the backup holds the same records | work, also with a year of data; two Routine sounds play |
| Both editors, a CSV import | work | not done |
| **Fapp put back** | 4.1.0, the same records, Light, Blue | 4.1.2, the same records, Light, Orange |

Fapp's settings a backup doesn't hold (celebration, motion) are at their first values. Kapp *(new)* on both phones is the final `preview` with its own data back.

### Not run

- **After a restart of the phone:** both have a screen lock, and a phone waiting for its PIN could not have been given Fapp back. So also: the release started first by a restart or an alarm.
- **App Lock's unlock** (finger or PIN), and a **log-in in the release build**: it takes only `https`, and an agent doesn't type a real password.
- **TalkBack switched on** on the A01 (it asks to manage phone calls); refused changes on the screen; another time zone; reminders over two days.
- Backend, web, Fapp and deploy tests: nothing of theirs changed.

### Not proven

- The first download of the big account in a release build.
- What the 184 ms at the end of a tab swipe on the A01 are; chat 3 saw nothing move in them.

## Owner actions

1. Commit and merge with the block in the report, then `git push origin main`.
2. By hand, in Habits Pen (new): unlock App Lock once; restart a phone, unlock it, and see whether a reminder still rings; log in with the `heavy` test account.
3. Rows 58 and 63 of [the differences](../../../plans/kotlin-android-rebuild/stage-f-walk-differences.md) are still yours to choose; as built, Kapp stays as it is.
4. Questions 2 to 6 of [stage-f.md §6](../../../plans/kotlin-android-rebuild/stage-f.md#6-what-the-owner-decides).

## Scope

`frontends/android/` and `docs/` only. Nothing in `backend/`, `frontends/browser/`, `frontends/mobile/`, `shared/`, `scripts/`, `deploy/` or `.github/`.

**For the other laptop,** changed in its modules: `:core:database` (`HabitTable`, `HabitOrderTest`), `:feature:settings` (`SyncCard`, `SyncViewModel`, `strings_account.xml`, `SyncCardTest`).

## Follow-up

- Importing a large backup into an account goes the slow way in 5.0.0; the [background import](../../../plans/background-import/README.md) comes after it (I4).
- `%TEMP%\habitspen-walk` (1.1 GB, with today's four original backups), `%TEMP%\habitspen-fapp` and a left-over test folder `%TEMP%\habitspen-maximum-…` (313 MB) can go with `/cleanup` once you are content with both phones.

## Files changed

- **App:** `HpSlideGestures.kt`; `HabitTable.kt`; `RoutineCards.kt`; `NearColumn.kt`, `HabitsPane.kt`, `Timeline.kt`, `TilesContentBuilder.kt`; `SyncCard.kt`, `SyncViewModel.kt`, `strings_account.xml`
- **Build and tools:** `HabitspenAndroidApplicationPlugin.kt`, `tool/check_release.py`, `tool/install_phone_build.ps1`, `tool/measure_speed.py`, `config/test-counts.properties`
- **Tests:** `HeavyTilesTest`, `UploadPropertiesTest`, `test_phone_backup.ps1` (new); `ShellSwipeTest`, `HabitOrderTest`, `TilesViewModelTest`, `TodayContentTest`, `SyncCardTest`, `test_check_release.py`, `test_measure_speed.py`
- **Papers:** `stage-f-check.md` (new), this log, `README.md`, `stage-f-compare.md`, `stage-f-release.md`, `stage-f-walk.md`, `stage-f-walk-differences.md` of the plan, `decisions-ui-and-product.md`, `frontends/android/AGENTS.md`
