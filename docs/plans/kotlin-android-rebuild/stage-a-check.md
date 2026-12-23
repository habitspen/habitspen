# Stage A check and repairs

23 December 2026 · Branch `fix/kotlin-stage-a`. The owner requested CHECK and FIX together, in that order. Locations below refer to the checked revision `c80d709`, before repairs. File names are unique under `frontends/android`.

## CHECK evidence

Reviewed the changes from `5f9dd30` through A1 `c1a1696`, A2 `f2da38e`, A3 `e021250`, A4 `6922e69`, A5 `64dae72` and A6–A7 `c80d709` against [Stage A](stage-a.md), [the brief](stages.md) and [Gate 1](gate-1-resolution.md). Each module has a current consumer or a check. The trial UI is intentionally temporary. S8 covers a gap in an active check.

- Baseline `check :app:assembleDebug --rerun-tasks --continue` passed, 335 tests. Nine Flutter reference suites passed, 159 tests across dates, scoring, streak tables, routines, Groups, repository, cache and local database.
- In an isolated copy, `check` passed twice. The second domain test task was up to date. Changing just the first expected result from 81.3 to 81.4 caused `ScoringCasesTest.kt:77` to fail on one_decimal #1. Restoring the original input passed. The tracked generated fixture never changed.
- After adding tests only, the focused run of GateStepsTest, OpenProblemTest, WipeTest, SnapshotConsistencyTest, the full noted history test and TrialViewModelTest failed 13 of 30 tests. The extra diagnostic assertion in S8 failed separately.
- Galaxy A15 RF8WC04AAZY and Galaxy A01 R9PN108PDGJ both opened the preview beside Flutter. The debug build used separate trial databases on both. Added Read, Walk, Water and Stretch. Three ticks gave 75.0, four gave 100.0. A tick yesterday gave streak 2 today. Close and reopen, force-stop right after a tick, BACKGROUND memory trim and airplane-mode clear and tick all preserved the expected result. Replaced only the disposable database with text while stopped. Both showed DB-CORRUPT with unchanged SHA-256. Restoring the test file and tapping Try again showed all four habits. Both also opened 365,000 noted values and showed a 1,000-day streak.

| Row | Reference and result before FIX |
|---|---|
| SH-13 | Flutter `core/dates.dart` and Today and Stats labels match DateTextTest and DaysTest for Monday, months, leap day, year changes and zones. Both phones displayed Wednesday, December 23. |
| SH-16 | Flutter `repository.dart` trim keeps data. TrimMemoryTest covers late results, 1,024 ten-year histories and the byte budget. Phone trim passed. See M5, S3 and S4 for other memory and calculation issues (H9). |
| SH-17 | Flutter `core/scoring.dart`, `repository.dart` and backend `services/scoring.py`. All 112 shared cases passed, including the seven long schedules. Store day cases, streak tables and schedule shortening passed (C6). M5 concerns reuse of an old result. |
| SH-18 | Flutter `data/routine.dart` and `core/models.dart`. Timeline, Current, stable ties and membership covered by RoutineCasesTest and MembershipTest. |
| SH-19 | Flutter `core/groups.dart`. Names, reserved word, missing Groups, empty parts and order covered by GroupsTest and HabitOrderTest. |
| SH-20 | Flutter repository and `ui/hp_controls.dart`, server config, schemas and store. Limit checks, 512/513, 1,024/1,025 and logging at 365,000 passed. See S7. |
| SY-01 | Flutter `data/local_db.dart`, `repository.dart` and `app_controller.dart`. Eight conditional upserts, 1,000 seeded operations with cancellations, 2,000 ticks on four threads, killed child JVM between and during writes and refused files including a newer version in the write log passed (C3, H2). See M1–M4, S2, S5 and S6. |
| SY-07 storage | Flutter day note get, trim, deletion, newer timestamps and quiet empty writes passed. PatchingTest and TickCostTest passed, including note-only changes. S1 concerns a simultaneous entry value and note edit (H10). |

## Must fix

### M1 · Unrecognized recovery instructions can erase habits

- **Where** `StoreMaintenance.kt:25–33, HabitStore.kt:113–118`
- **Reproduce** Save a habit, set `wipe_pending` to `unknown`, reopen. The test habit disappeared. A guest marker for a signed-out wipe is also contradictory. Any unfamiliar mode currently looks signed out to the trial screen.
- **Proposed repair** Require a recognized reason and its matching mode before resuming deletion. Refuse an unfamiliar mode before guest startup. Keep the file and offer Try again.
- **Failed before** WipeTest · `opening rejects unknown`
- **Outcome** Fixed. All four unknown or contradictory combinations now give DB-CORRUPT. The habit survives. The existing interrupted-wipe and guest-start tests still finish legitimate requests.

### M2 · A finished write can leave the previous screen visible

- **Where** `WriteGate.kt:88–90, 111–122, 174–176`
- **Reproduce** Throw in the hook immediately after commit. The database contains `h` but the published list stays empty. Separately, force an SQL failure reading back an exclusive write. It runs twice, and a failed wipe readback can leave Ready showing old data.
- **Proposed repair** Publish in a finally block after commit. Attempt exclusive readback once, including on cancellation. If it fails, move the store to CannotOpen until a successful reload.
- **Failed before** GateStepsTest · `post-commit failure` and `exclusive readback failure`
- **Outcome** Fixed. Both kinds of write publish despite a throwing post-commit hook. The failed exclusive read runs once, the committed row survives and the store reports CannotOpen on a failed mode change.

### M3 · A busy cleanup reports success

- **Where** `HabitsDb.kt:146–170, StoreMaintenance.kt:78–83`
- **Reproduce** Hold another read transaction across a write. SQLite reports a busy checkpoint as a result row. Both cleanup paths returned success with a nonempty write log, allowing the retry marker to be removed prematurely.
- **Proposed repair** Check the result of every truncate and keep the pending cleanup for the next open on failure.
- **Failed before** OpenProblemTest · `blocked truncate`
- **Outcome** Fixed. Both paths report the blocked cleanup. Once the reader closes, the retry succeeds with zero bytes in the write log.

### M4 · Storage checks can run on the screen thread after a failed save

- **Where** `WriteGate.kt:130–144`
- **Reproduce** Run an invalid statement through each protected write path from a different thread. The free-space check ran on the caller. In debug this risks a StrictMode crash while handling a disk error.
- **Proposed repair** Keep failure classification on the database dispatcher.
- **Failed before** GateStepsTest · `failed writes inspect storage`
- **Outcome** Fixed. Both storage checks ran on the injected writer thread. The failure result reached the caller.

### M5 · A tick can leave stale statistics

- **Where** `SnapshotPatcher.kt:222–244, FigureEntries.kt:134–139`
- **Reproduce** Cache statistics for one day. Read the next day from the old snapshot while a tick is being prepared. Its streak stayed 0 until memory was trimmed, then became 1.
- **Proposed repair** At publication discard affected statistics that arrived too late for the update. Keep updates for days already prepared.
- **Failed before** SnapshotConsistencyTest · `stats first cached`
- **Outcome** Fixed. The newly cached day agrees with a fresh calculation. The older snapshot still shows its own figures. TickCostTest still sees just the ticked habit recomputed.

## Should fix

### S1 · A changed note can be missed

- **Where** `EntryTable.kt:182–189, ChangeSet.kt:64–65 and 114–123, SnapshotPatcher.kt:128–132`
- **Reproduce** Change 10 and First to 20 and Second together. The file has Second but the number telling readers to refresh did not change. A second write to the same cell can mask an earlier note edit too.
- **Proposed repair** Track a text edit independently from value and presence changes. Notify readers once per save.
- **Failed before** SnapshotConsistencyTest · `changing both value`
- **Outcome** Fixed. Both forms of mixed edit advance the note revision once. A later value-only edit keeps the note and the revision.

### S2 · The count of unreadable dates drifts

- **Where** `EntryTable.kt:172, SnapshotPatcher.kt:114`
- **Reproduce** Insert an entry for 30 February, reload, add a habit and delete the bad entry. Counts were 0, 1, 0, 0 instead of 1, 1, 1, 0.
- **Proposed repair** Account for invalid entry dates and retain their count when the habit list changes.
- **Failed before** SnapshotConsistencyTest · `skipped entry count`
- **Outcome** Fixed. Inserting or removing a malformed entry triggers a reload. A habit change also recounts while skipped rows exist. The sequence now gives 1, 1, 1, 0.

### S3 · Loading and editing a full history makes unnecessary copies

- **Where** `SnapshotPatcher.kt:37–51, 193–195, EntryTable.kt:234–245`
- **Reproduce** Open 365 habits with 1,000 noted days each, then add a habit. The entire note index is rebuilt. On the A01, opening with full-length IDs reached 127 of 128 MB in debug. It eventually succeeded.
- **Proposed repair** Group note flags directly while reading, reuse repeated IDs and retain the index across habit-only writes. Do not retain note text.
- **Failed before** StoreLimitsTest · `full noted history`
- **Outcome** Fixed. The store reads the index grouped by day, shares repeated IDs and keeps the same index when adding a habit. The 365,000-entry regression passed in a separate 128 MB JVM run and in the normal suite. In the corresponding debug run the highest A01 post-collection heap reading observed fell from 127 to 44 MB. This is a sample, not a peak-heap guarantee.

### S4 · Typing a name repeats the whole day's calculations

- **Where** `TrialViewModel.kt:82–92, 141–145`
- **Reproduce** Edit only the draft name. The store clock is read again for streaks. The screen also calculates the entire history on the main thread, especially costly on the A01.
- **Proposed repair** Calculate figures on the injected background dispatcher and combine the draft afterwards.
- **Failed before** TrialViewModelTest · `typing a name`. The A01 debug run at `TrialScreen.kt:86–114` also skipped 397 frames with 365 rows. After moving calculation off Main, drawing all rows still skipped 656 frames. Repeat the same first render with only visible rows composed and check for a pause of 300 frames or more (a local diagnostic, not a Stage F target).
- **Outcome** Fixed. Statistics run on the background dispatcher, typing leaves the calculation alone and the trial list draws only the rows needed for the screen. On the A01 the largest reported skip in the repeat was 55 frames.

### S5 · Rapid percentage taps lose progress

- **Where** `TrialViewModel.kt:211–226`
- **Reproduce** Tap +10% three times before the writer finishes. The value was 10 instead of 30. A clear followed immediately by a tick can use the old value too.
- **Proposed repair** Apply tap operations in order and read the current value when each runs, preserving the day tapped.
- **Failed before** TrialViewModelTest · `rapid percentage taps`
- **Outcome** Fixed. Three taps now give 30. Clear then tick gives 10. Each operation remembers its date.

### S6 · Double Add duplicates a habit and can clear new typing

- **Where** `TrialViewModel.kt:188–207`
- **Reproduce** Submit Walk twice before the first save completes and type Water. Walk was saved twice. Success clears whichever name is now on screen.
- **Proposed repair** Accept a draft once and apply the result only to its own draft.
- **Failed before** TrialViewModelTest · `adding twice`
- **Outcome** Fixed. Only one Walk was saved and Water remained in the text box.

### S7 · The trial name field bypasses the typing limit

- **Where** `TrialViewModel.kt:100, TrialScreen.kt:229–258`
- **Reproduce** Paste 59 letters, an orange emoji and four more letters. All 64 code points were saved. Flutter's editor stops at 60.
- **Proposed repair** Apply the existing typing rule to both the visible draft and saved value.
- **Failed before** TrialViewModelTest · `new habit name`
- **Outcome** Fixed. The existing clamp handles both the text box and the submitted name. Both phones saved exactly 60 characters from a 64-letter input. The emoji test passed.

### S8 · Android source analysis reports an unresolved debug flag

- **Where** `HabitsApplication.kt:44`
- **Reproduce** Run `:app:detektDebug --rerun` with detekt debug output and fail on `error: unresolved reference`. The diagnostic names `BuildConfig` in all three variants even though the build succeeds.
- **Proposed repair** Use the installed application's debuggable flag. Repeat the diagnostic check on all variants.
- **Failed before** CLI · `detekt source analysis`
- **Outcome** Fixed. StrictMode uses the installed debuggable flag. Debug, preview and release analysis all ran with diagnostic output and no unresolved references.

The repeatable S8 check from `frontends/android` uses the compiler-error summary that detekt prints even on a successful build. Adding detekt debug output identified the reference at line 44.

```powershell
$report = .\gradlew.bat :app:detektDebug --rerun :app:detektPreview --rerun :app:detektRelease --rerun --console=plain 2>&1
if ($LASTEXITCODE -ne 0 -or ($report -match 'compiler errors found during analysis')) {
    throw 'Android source analysis incomplete'
}
```

## Small

No separate small findings. Gradle reports its general Gradle 10 deprecation notice on the pinned 9.7 build.

**CHECK verdict** Stage A should wait for the repairs above before moving on to Stage B.

## FIX verification

All 13 new regression tests passed. The locked Kotlin check now runs 348 tests. The separate source-analysis assertion and A01 rendering check also passed. See the [work log](../../logs/work/2026-12/2026-12-23-kotlin-stage-a-check-fix.md) for the device runs and screenshots.

**Final verdict** Stage A is ready for Stage B planning.
