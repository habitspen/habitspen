# Kotlin UI Test Timing Findings (CI Run `52323918851`, 28 Dec 2026)

Permanent reference summarizing the root-cause investigation and repairs from Part 1 of the 28 Dec 2026 CI investigation (full work log: [2026-12-28-fix-ci-follow-link-test.md](../logs/work/2026-12/2026-12-28-fix-ci-follow-link-test.md)).

---

## 1. What Failed in Run `52323918851`

- **Run & commit:** CI run `52323918851` on `main` (`5f62e8f`, *chore: retire the flutter app and require android 5.0.0*).
- **Failed job:** *Kotlin app checks (tests)* — `1 of 106` tests in `:app:testDebugUnitTest`: `FollowLinkTest > the create menu closes` (`AssertionError` at `FollowLinkTest.kt:154`). Every other test job passed; *Build and scan the server images* and *Deploy to the server* were skipped.
- **Why it pointed to chance:** Commit `5f62e8f` did not touch Today, `FollowLinkTest`, or reminder navigation; the prior run `52287753593` (`9482218`) was green, local runs on `5f62e8f` passed, and the next push `84adc75` (run `52332796546`) passed on GitHub without changing any Kotlin code.

---

## 2. Proven Root Cause (Test Fault, Not App Fault)

1. **Why the test raced:** `TodayViewModel.state` intentionally computes `todayContent(...)` off the main thread (`combine(...).flowOn(Dispatchers.Default)`), so large habit lists (up to 512 habits) never stall scrolling. In `FollowLinkTest > the create menu closes`:
   - Opening the menu waited properly (`compose.waitForDescription("Close create menu")`).
   - Closing the menu via a tapped reminder link called only `compose.waitForIdle()`, then immediately ran `compose.onNodeWithContentDescription("Close create menu").assertDoesNotExist()`.
   - Compose's `waitForIdle()` drains only the main thread and Compose's recomposer; it knows nothing about real background threads in `Dispatchers.Default`.
2. **How `TodayTab.kt` was cleared:** Adding a temporary 50 ms delay on `TodayViewModel`'s `Dispatchers.Default` pipeline reproduced the **exact** failure at `FollowLinkTest.kt:154` 100% of the time. Targeted debug probes confirmed that `TodayOverlay`'s `OnNewNumber(closeSheets)` **did** fire with `isOpen = true` and sent `TodayEvent.LeaveModes`, immediately flipping `session.value.mode` from `MENU` to `BROWSE` on the main thread. The assertion simply ran before `DefaultDispatcher-worker` delivered `BROWSE` back to the UI.
3. **Why local PCs hid it:** On an idle 8-core laptop with 2 test habits, `todayContent(...)` finishes in microseconds (beating a multi-millisecond Robolectric frame pass). On a busy 4-core GitHub runner compiling other modules in parallel, OS scheduling preempts the `Dispatchers.Default` worker past `waitForIdle()`.

---

## 3. Additional Weaknesses Found in the Same Sweep

Running `:app:testDebugUnitTest` and `:feature:tiles:testDebugUnitTest` with the same 50 ms delay across all four UI-driven background ViewModels (`TodayViewModel`, `JournalViewModel`, `TilesViewModel`, `HabitPageViewModel`) surfaced two more latent test races (and proved `OpenDayTest`, `TilesTabTest`, and all synchronous unit tests clean):

| Test | Line | How it failed under background delay | Repair applied (`314ce62`) |
|---|---|---|---|
| `FollowLinkTest > the create menu closes` | `FollowLinkTest.kt:154` | Checked `assertDoesNotExist()` right after `waitForIdle()` before `TodayViewModel` emitted `BROWSE` | Wait with `compose.waitUntilNoDescription("Close create menu")` (60 s limit in `AppPhone.kt`) |
| `FollowLinkTest > from another tab it goes to Today, and a sheet there closes` | `FollowLinkTest.kt:140` | Exact same race against `JournalViewModel`'s `Dispatchers.Default` when closing the Filter sheet (`"Mood"`) | Wait with `compose.waitUntilNoWords("Mood")` |
| `FollowLinkTest.assertPageOf` | `FollowLinkTest.kt:83` | Waited for `BACK` and `PAGE` (`"Edit"`), which can already exist on an outgoing habit page while the new `HabitPageViewModel` loads | Explicitly `compose.waitForDescription(name)` for the target habit name |
| `LockCoversTest > a touch goes no further than the lock` | `LockCoversTest.kt:141` | Polling longer for `TodayViewModel` advanced Compose's clock past `HomeShell`'s 1.5 s `prepareOthersWhenQuiet()` timer, pre-composing the hidden Settings tab offscreen (unplaced, still in semantics), failing `"Appearance".assertDoesNotExist()` | Assert `TODAY_TAB` stays selected, `OPEN_READ` stays displayed, and `"Appearance"` is `assertIsNotDisplayed()` |

Under the exact 50 ms delay that previously caused 100% failure, the repaired `FollowLinkTest` and `LockCoversTest` passed **20 of 20 consecutive runs** (`314ce62`), and full `.\gradlew.bat check` passed all 1,058 tasks.

---

## 4. Separate Follow-Up Noted in `TodayTab.kt` (Not the Cause of Run `52323918851`)

In `frontends/android/feature/today/src/main/kotlin/com/habitspen/feature/today/navigation/TodayTab.kt` (`TodayOverlay`, line 169):

- Currently: `OnNewNumber(closeSheets) { if (isOpen) close() }` reads `isOpen` from the collected UI `state`.
- It did **not** cause run `52323918851` (the menu was already open in `state`).
- However, if a reminder link ever arrives in the few milliseconds right after tapping `+` before `TodayViewModel.state` emits `TodayMode.MENU`, `isOpen` still reads `false` and skips closing, so the menu could pop open afterwards. Replacing that with a direct `TodayEvent.CloseMenu` (matching `TilesOverlay` and `JournalOverlay`) would close that tiny window in a future Kapp change.

---

## 5. Pipeline Gaps Closed in Part 1 (`314ce62`)

1. **Readable Kotlin failure logs:** `HabitspenQualityPlugin.kt` and `build-logic/convention/build.gradle.kts` now configure `TestExceptionFormat.FULL` with `showExceptions`, `showCauses`, and `showStackTraces` on failed tests (proven red on a planted assertion, then green).
2. **Kept test reports on failure:** `ci.yml` (`android`, `android-sync`), `deep-checks.yml` (`kotlin-many-times`), and `release-android.yml` (`check`) upload HTML test reports, XML results, and Roborazzi diffs for 7 days whenever a Kotlin job fails.
3. **Sunday Kotlin repeat job:** `deep-checks.yml` now includes `kotlin-many-times` (*All Kotlin tests, 10 times*), running `run_many_times.sh 10 sh ./gradlew test --rerun testDebugUnitTest --rerun --console=plain` (verified via dry-run and two-pass local execution that both JVM and Android tests actually re-run while compilation stays up to date).

---

## 6. Rules for Future Kotlin UI Tests

- Whenever an action in a Compose UI test flows through a real ViewModel backed by `flowOn(Dispatchers.Default)` (`Today`, `Tiles`, `Journal`, `Stats`, `HabitPage`, `Notifications`), **wait for the expected UI appearance or disappearance** (`waitForDescription`, `waitUntilNoDescription`, `waitForWords`, `waitUntilNoWords` with a 60 s timeout) rather than asserting immediately after `waitForIdle()`.
- Never use `assertDoesNotExist()` on content belonging to another `HomeShell` tab to prove that tab isn't open: `HomeShell.prepareOthersWhenQuiet()` pre-composes hidden tabs unplaced after 1.5 s. Assert the active tab is selected and the hidden tab's content `assertIsNotDisplayed()`.
