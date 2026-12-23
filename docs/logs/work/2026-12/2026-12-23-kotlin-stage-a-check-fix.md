# Kotlin Stage A review and repairs

## 1. Branch, date and status

23 December 2026 · `fix/kotlin-stage-a` from local main (`c80d709`). CHECK completed before FIX. Stage A complete, ready for the owner to try. Changes remain uncommitted.

## 2. Owner decisions

The owner requested one session and one branch for this stage's CHECK and FIX, including tests on both phones. No product decisions changed. The [playbook](../../../plans/kotlin-android-rebuild/README.md) records the exception.

## 3. What the app does now

Unknown or contradictory requests to erase data stop at the recovery screen. A busy database cleanup remains pending. A tick updates the right statistics even when an old calculation is in flight. Changing a value and a note together refreshes both. Rapid taps count in order. Double Add keeps one habit and preserves the next name. Long names stop at 60 characters. The trial list draws only the rows currently needed.

## 4. What was checked

[All findings, reproductions and outcomes](../../../plans/kotlin-android-rebuild/stage-a-check.md). Five must fix and eight should fix, all repaired. The original 335 Kotlin tests passed before the review. The new focused run failed 13 tests against the original code. The Android analysis check failed separately. All passed after repairs.

- Locked `check`, `check :app:assembleDebug` and `check :app:assemblePreview` passed. Final XML totals were 348 tests, zero skipped, zero failures or errors. App 10, data 45, database 40, domain 179, model 33, testing 3, lint rules 20 and build logic 18. Debug, preview and release detekt checks also passed with diagnostic output. During iteration Lint and detekt each had a transient analysis exception. Repeated analysis succeeded without disabling any rule.
- Nine Flutter 4.1.0+42 reference suites passed 159 tests. The 112 shared scoring cases passed in Kotlin. Changing one expected number in a temporary copy made the correct test fail. Restoring the number passed. No tracked fixture, Flutter, backend or scoring change.
- A15 `RF8WC04AAZY` and A01 `R9PN108PDGJ`, debug, separate test databases. The four-habit walkthrough gave 75.0, 100.0 and streak 2. Tested yesterday, clear, reopen, force-stop after tick, background trim, airplane mode, damaged database, unchanged bytes, Try again, name cap and percentage taps. Repeated the four-habit walkthrough after simplifying list drawing.
- A real SQLite file with 365 full-length habit IDs and 1,000 noted days per habit opened on both. Clear and tick moved the count 365 → 364 → 365. Highest A01 heap usage seen in the garbage collector log went from 127 to 44 MB. The final A01 debug render had a largest reported skip of 55 frames. The dedicated full-history test also passed with a 128 MB JVM heap. Stage F still owns formal performance measurements.
- Local screenshots are under `screenshots/stage-a/` (ignored), with `a15-` and `a01-` prefixes and `final-75`, `final-100`, `final-streak`, `final-offline`, `final-corrupt`, `final-retry`, `final-full`, `fixed-percent` and `preview` names.
- Restored both original Kotlin databases and phone settings, then installed 5.0.0 preview with the script below. Verified clean starts, yesterday and today, Coffee on the A15 and the four original habits on the A01. Flutter stayed installed and untouched (A15 4.0.17, A01 4.1.0). The parity reference was the repository's 4.1.0+42 source and tests.

## 5. Owner actions

The current preview is on both phones. To reinstall from the repository root if needed, run these individually.

```powershell
powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial RF8WC04AAZY
powershell -ExecutionPolicy Bypass -File frontends\android\tool\install_phone_build.ps1 -Serial R9PN108PDGJ
```

## 6. Scope

Only Kotlin Stage A and its documentation. All data used for destructive tests was disposable. No release, server access, deployment or change to the scoring rules.

## 7. Follow-up

Try **Habits Pen (new)**. Next prompt after merging is `Read docs/plans/kotlin-android-rebuild/README.md and do Stage B, part PLAN.`

## 8. Files changed

- `AGENTS.md`
- `docs/architecture/testing.md`
- `docs/logs/work/2026-12/2026-12-23-kotlin-stage-a-check-fix.md`
- `docs/plans/kotlin-android-rebuild/04-persistence-and-upgrade.md`
- `docs/plans/kotlin-android-rebuild/README.md`
- `docs/plans/kotlin-android-rebuild/stage-a-check.md`
- `docs/plans/kotlin-android-rebuild/stage-a-setup.md`
- `docs/plans/kotlin-android-rebuild/stage-a.md`
- `frontends/android/AGENTS.md`
- `frontends/android/app/src/main/kotlin/com/habitspen/app/HabitsApplication.kt`
- `frontends/android/app/src/main/kotlin/com/habitspen/app/MainActivity.kt`
- `frontends/android/app/src/main/kotlin/com/habitspen/app/trial/TrialScreen.kt`
- `frontends/android/app/src/main/kotlin/com/habitspen/app/trial/TrialViewModel.kt`
- `frontends/android/app/src/test/kotlin/com/habitspen/app/trial/TrialViewModelTest.kt`
- `frontends/android/config/test-counts.properties`
- `frontends/android/core/data/src/main/kotlin/com/habitspen/core/data/FigureEntries.kt`
- `frontends/android/core/data/src/main/kotlin/com/habitspen/core/data/HabitStore.kt`
- `frontends/android/core/data/src/main/kotlin/com/habitspen/core/data/SnapshotPatcher.kt`
- `frontends/android/core/data/src/main/kotlin/com/habitspen/core/data/StoreMaintenance.kt`
- `frontends/android/core/data/src/test/kotlin/com/habitspen/core/data/SnapshotConsistencyTest.kt`
- `frontends/android/core/data/src/test/kotlin/com/habitspen/core/data/StoreLimitsTest.kt`
- `frontends/android/core/data/src/test/kotlin/com/habitspen/core/data/WipeTest.kt`
- `frontends/android/core/database/src/main/kotlin/com/habitspen/core/database/ChangeSet.kt`
- `frontends/android/core/database/src/main/kotlin/com/habitspen/core/database/EntryTable.kt`
- `frontends/android/core/database/src/main/kotlin/com/habitspen/core/database/HabitsDb.kt`
- `frontends/android/core/database/src/main/kotlin/com/habitspen/core/database/WriteGate.kt`
- `frontends/android/core/database/src/main/kotlin/com/habitspen/core/database/WriteTx.kt`
- `frontends/android/core/database/src/test/kotlin/com/habitspen/core/database/GateStepsTest.kt`
- `frontends/android/core/database/src/test/kotlin/com/habitspen/core/database/OpenProblemTest.kt`
