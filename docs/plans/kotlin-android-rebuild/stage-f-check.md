# Stage F check and repairs

LaptopA, 28 December 2026. Kapp 5.0.0 and Fapp 4.1.0 (A01) / 4.1.2 (A15).
Findings 1 to 7 were written down before the first repair, 8 and 9 when they were found, each before its own. Line numbers refer to main at 8f9559e.
See [the walk](stage-f-walk.md), [differences](stage-f-walk-differences.md) and [measurements](stage-f-compare.md).

## Must fix

1. **A cut-off backup can pass the installer.** In `tool/install_phone_build.ps1:42`, a file ending
   just after the format field passes the text search. The script can also remove the earlier copy
   at line 240 before saving the replacement. Parse the file, require supported version and lists,
   keep earlier copies, and still do the full read in Kapp before any replacement.
   **Outcome:** repaired. `tool/test_phone_backup.ps1` hands the script a cut-off, a too new and a malformed file
   with a made-up `adb`; the cut-off one got through before.
2. **The speed tool can send a tap outside the app.** In `tool/measure_speed.py:382–400` give it
   Kapp's window when waiting for Fapp. The shorter package matches both. Even a detected change
   of window allows a final cleanup gesture. Require the exact package and check before each input.
   **Outcome:** repaired. Four tests in `test_measure_speed.py` failed before. The tool also leaves a *Do not
   disturb* alone that was on already.
3. **Unsigned can select the upload key.** In `HabitspenAndroidApplicationPlugin.kt:38–50,112`
   the unsigned flag only relaxes the missing-key check. An existing local signing configuration
   still wins. Keep it out of unsigned and injected phone-test builds. Use synthetic properties in tests.
   **Outcome:** repaired. `UploadPropertiesTest` failed before, with made-up settings. No key was opened.

## Must fix, found later

8. **The biggest backup closes the app on the A01.** Found on the phone after repairs 1 to 6 had begun, and
   written down before this one was touched. Restore
   MaximumBackupTest's 105 MB file on the A01, open Tiles and wait. Android reports an
   OutOfMemoryError at 128 MB. Even with no history the test copy grows as it waits.
   The heap shows 131,072 Routine IDs and 65,536 Today rows for 128 Routines and 512 active
   habits. Share repeated objects in `HabitTable.kt:268`, `RoutineCards.kt:34` and
   `TilesContentBuilder.kt:109`. `NearColumn.kt:144` eventually builds every offscreen
   habit and every stop of `Timeline.kt:112`, including 65,536 chips. Keep only nearby
   rows for dense lists, preserving scroll positions and all data.
   **Outcome:** repaired, and more than first thought was needed. One object is kept for each Routine ID, Today
   row and chip. That alone still reached 130 MB on the phone: a habit's row names all its Routines under each
   other, so with 128 of them each row is taller than the screen, and all 512 were built. Now a list with more
   than 320 habits or 1,024 Routine names, and a timeline with more than 512 chips, keep only what is near the
   screen (`NearRows.keepsFarRows`). Lighter lists work as before: all rows are built in the quiet and stay.
   Tests that failed before: `HeavyTilesTest` (two of its three; the third came with the repair), `HabitOrderTest`, `TodayContentTest`, `TilesViewModelTest`.
   **On the A01 with the same file:** Tiles settles at 48 MB of Java memory (128 is the limit; it closed
   before), Reorder with 512 habits peaks at 84 MB, every tab opens.

## Should fix

4. **A whole swipe can be lost.** In `HpSlideGestures.kt:63–67`, go from 85% to 15% of the width
   in Journal in just down and up, 8 ms apart, as recorded in chat 3. Stats never appears.
   Let an unclaimed horizontal lift finish the gesture, preserving vertical scroll and nested gestures.
   **Outcome:** repaired. `ShellSwipeTest` failed before; a second test holds vertical scrolling. On the A01 14 of 14
   flicks of 60 ms on Journal now reach Stats.
5. **The speed table can report a pass with one run or exactly 5% late on the A15.**
   `measure_speed.py:180–215`. Report incomplete samples explicitly and apply the strict A15 ceiling.
   **Outcome:** repaired. Two tests failed before.
6. **A named but missing font passes.** In `check_release.py:289–308`, remove the font from the
   APK leaving its resource entry, or remove it from the Play bundle alone. Check the files in both.
   **Outcome:** repaired. Two tests failed before. The real release files pass.
7. **Speed still needs evidence.** Follow up the two tables' misses, including the end of tab
   movement, 310 habits and the largest restore. Keep the original thresholds and movement.
   The large import into an account is a separate server issue. Check the existing Kapp route.
   **Outcome:** measured again, no speed repair made: what is left would change how the app looks or moves
   ([stage-f-compare.md §4](stage-f-compare.md#4-making-it-faster)). The table is in the
   [work log](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-check-fix.md). On the A01 the Habit page, Settings
   pages and the writer now pass; the pause after a tab swipe stays (chat 3: nothing on the screen moves in it).
   On the A15 four of the five lines measured again are still *not reached*; its tab swipe was not measured again. The 350 ms picture during the biggest restore was not seen
   again in two tries (longest 33 and 22 ms).
9. **"Update required." is said twice.** Found while its card was shown on a phone for the first time. An app too
   old for the server reads *"Update required. Update required. Install the latest version…"* under **Data &
   sync** (`SyncCard.kt:139`): the server's sentence begins with the same words. Fapp shows its own sentence only.
   **Outcome:** repaired the same way. `SyncCardTest` failed with the server's real answer.

## Small

- Differences 37–88 still listed as open include rounding, Android navigation and accessibility
  wording, keeping text visible, and previous decisions. Keep Back ending the editing mode (58)
  and the intended Group fade (63) pending owner direction.
- A01 rows 93, 95, 97, 99, 105 and 107 cover rounding, text truncation, writer and switch
  spacing, the unselected bars and camera inset. No change to the usable width or legibility for speed.

## Result

Every *must fix* and *should fix* is repaired or answered above, the full check is green, and the release build cleared, replaced and gave back Fapp on both phones without losing a record. What still needs a person's finger is in the [work log](../../logs/work/2026-12/2026-12-28-kotlin-stage-f-check-fix.md) under *Not run*.

**Stage F is good enough to go on:** Kapp 5.0.0 is ready for the owner's own week of use.
