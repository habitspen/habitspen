# Repair FollowLinkTest timing race and close Kotlin CI gaps (Part 1)

## Branch, date and status

`fix/ci-follow-link-test` (from `main` at `84adc75`) · 28 Dec 2026 · **Done. Not committed.** Part 1 of the red-pipeline repair and hardening plan; Part 2 (full workflow threat review, secret scanning, and workflow security check) starts on its own branch after Part 1 is on `main`.

**Pipeline & deploy impact:** `.github/workflows/ci.yml`, `.github/workflows/deep-checks.yml`, and `.github/workflows/release-android.yml` change. Because `.github/workflows/ci.yml` is in `SERVER_PATHS` (`scripts/deploy_gate.py`), **the next push to `main` will rebuild and deploy the server images** (even though no server or web code changed; no database migration and no root-owned deploy script changed). Affected CI jobs: `Kotlin app checks (tests)`, `Kotlin app checks (code)`, `Kotlin app against a real server`, `Check Android release`, and the new Sunday job `All Kotlin tests, 10 times` in `deep-checks.yml`.

## Owner decisions

Follows `O4` (nothing in the pipeline may fail by chance) and `O5` (repair red runs with the `fixing-ci` skill) in [decisions-ui-and-product.md](../../../trackers/decisions-ui-and-product.md#pipeline-23-december-2026). No new product decisions were needed.

## What the app does now

The Android app, website, and server behave identically to before (no production app code changed).

**What failed in run `52323918851` (commit `5f62e8f`) and why:**
- **Kind:** Chance, inside the **test**, not the app.
- **Root cause:** `TodayViewModel.state` intentionally builds the Today screen's state on a background worker pool (`Dispatchers.Default`). In `FollowLinkTest > the create menu closes`, after simulating a tapped reminder link, the test called `compose.waitForIdle()` and immediately asserted that `"Close create menu"` no longer existed (`FollowLinkTest.kt:154`). Compose's `waitForIdle()` only waits for the main thread and Compose's recomposer, not for `Dispatchers.Default`. Debug probes confirmed that `TodayOverlay`'s `OnNewNumber(closeSheets)` did run with `isOpen = true` and sent `TodayEvent.LeaveModes` (switching `session` to `BROWSE`), so `TodayTab.kt` worked properly; the test simply checked before the background thread emitted the updated state.
- **Why it passed on this PC before:** On a two-habit test dataset on an idle 8-core machine, the background calculation finishes in microseconds (faster than a Robolectric frame pass), whereas on a busy 4-core GitHub runner running multiple Gradle tasks side by side, thread preemption delays it past `waitForIdle()`.

**What is repaired:**
- **`FollowLinkTest.kt` & `AppPhone.kt`:** Added `waitUntilNoDescription` and `waitUntilNoWords` (up to 60 s, matching rule 2 of [testing-without-chance.md](../../../architecture/testing-without-chance.md)). Repaired `the create menu closes` (`FollowLinkTest.kt:154`), `from another tab it goes to Today, and a sheet there closes` (`FollowLinkTest.kt:140`, which had the exact same race against `JournalViewModel`'s `Dispatchers.Default`), and `assertPageOf` (now explicitly waits for the target habit name from `HabitPageViewModel`).
- **`LockCoversTest.kt`:** Repaired `a touch goes no further than the lock` (`LockCoversTest.kt:141`), which failed under the same background-state delay because polling longer let `HomeShell`'s 1.5 s quiet pre-loader compose the hidden Settings tab offscreen (unplaced, still in semantics). It now checks that Today stays selected and displayed while `"Appearance"` is not displayed.
- **Pipeline gaps closed:**
  - Every Kotlin Gradle `Test` task (`HabitspenQualityPlugin.kt` and `build-logic/convention/build.gradle.kts`) now prints the full failure reason, cause, and stack trace directly in the console log (`TestExceptionFormat.FULL`).
  - Failed Kotlin jobs in `ci.yml` (`android`, `android-sync`), `deep-checks.yml` (`kotlin-many-times`), and `release-android.yml` (`check`) now keep HTML test reports, XML test results, and Roborazzi diff images as workflow artifacts for 7 days.
  - `deep-checks.yml` now runs all Kotlin JVM and Android unit/UI tests 10 times in a row every Sunday night (`kotlin-many-times`, using `run_many_times.sh 10 sh ./gradlew test --rerun testDebugUnitTest --rerun --console=plain`) so timing races surface before blocking a push.

## What was checked

| What | Result |
|---|---|
| Evidence from CI run `52323918851` (commit `5f62e8f`), last green run `52287753593` (`9482218`), and subsequent green run `52332796546` (`84adc75`) | Confirmed `FollowLinkTest > the create menu closes` at line 154 was the only failing job (`Kotlin app checks (tests)`) and passed unchanged on `84adc75` |
| Unmodified `FollowLinkTest` locally: 1 run, 10 runs under 8-core CPU load, 10 runs pinned to 1 core with 4 CPU burners, plus full `:app:testDebugUnitTest` | Passed locally (fast 2-habit compute beat Robolectric frame time) |
| Reproduction with temporary 50 ms delay in `TodayViewModel.state` + `[DEBUG-f1]` probes | Failed 100% with the exact CI error (`FollowLinkTest.kt:154`); trace proved `TodayOverlay` fired `LeaveModes` and the assertion ran before `DefaultDispatcher-worker` emitted `BROWSE` |
| Same 50 ms delay across `TodayViewModel`, `JournalViewModel`, `TilesViewModel`, and `HabitPageViewModel` on `:app:testDebugUnitTest` and `:feature:tiles:testDebugUnitTest` | Found and reproduced all 3 failures: `FollowLinkTest.kt:154`, `FollowLinkTest.kt:140`, and `LockCoversTest.kt:141`; `OpenDayTest` and `TilesTabTest` stayed green |
| Repaired `FollowLinkTest` and `LockCoversTest` under the same 50 ms background delay | **20 of 20 consecutive passes** (0 failures) |
| Planted failing assertion in `FollowLinkTest` after adding `TestExceptionFormat.FULL` | Red, printing full exception type, expected/actual message, and stack trace directly in Gradle console output; green once removed |
| Clean runs of `FollowLinkTest` and `LockCoversTest` without delays + two-pass `--rerun` verification on `:core:model:test` and `:app:testDebugUnitTest` | Passed; second pass confirmed both JVM and Android test tasks re-executed (`2 executed, 250 up-to-date`) |
| Full Kotlin quality gate (`.\gradlew.bat check`) | Passed (all 1,058 tasks: ktlint, type-aware detekt, Android Lint + HP rules, Compose stability, all tests, Roborazzi, Kover, test-count ratchet, locks/checksums, `:build-logic:convention:check`) |
| Workflow YAML syntax (`yaml.safe_load`) and `scripts/test_deploy_gate.py` | Valid YAML on all 3 edited workflows; 6 of 6 deploy-gate tests passed |
| Threat check of touched workflows against `.agents/skills/fixing-ci/references/threats.md` | None found (read-only permissions, pinned SHAs, `persist-credentials: false`, no secrets or untrusted inputs, artifact uploads only on failure and never consumed by deploy) |

**Not run:**
- `bash scripts/lint_pipeline.sh` (`actionlint` + `shellcheck` in Docker): Docker Desktop was not running on this laptop during the session.
- `scripts/test_live_sync.py`, backend pytest, web tests, and Docker stack tests: no backend, web, or deploy-script code changed (only Kotlin tests, Gradle test logging, and workflow files).

**Not proven:**
- The updated `.github/workflows/ci.yml`, `deep-checks.yml`, and `release-android.yml` have not run on GitHub Actions yet (including the `actions/upload-artifact` failure upload and the Sunday 10-run `kotlin-many-times` job's wall-clock duration on `ubuntu-latest`).
- That no other intermittent timing race exists anywhere else in the Kotlin suite (only the `Dispatchers.Default` UI test seam was artificially delayed; Sunday's 10-run job will watch the full suite on real GitHub runners).

## Owner actions

1. Before running `git add -A`, remove the stale git-ignored Flutter cache folder left on this PC after `5f62e8f` removed its `.gitignore` (otherwise `git add -A` will commit `.dart_tool/`):
   ```powershell
   Remove-Item -Recurse -Force frontends\android\tooling\flutter-answers
   ```
2. Optionally start Docker Desktop and run `bash scripts/lint_pipeline.sh` in Git Bash to run `actionlint` on the edited workflows before merging.
3. Run the report's single PowerShell block to commit, merge into `main`, and delete the branch.
4. Remember that pushing `main` will deploy the server because `.github/workflows/ci.yml` changed. Once Part 1 is on `main`, let the agent know to start Part 2 on a fresh branch.

## Scope

Kotlin test reliability (`AppPhone`, `FollowLinkTest`, `LockCoversTest`), Gradle test failure logging (`HabitspenQualityPlugin`, `build-logic/convention/build.gradle.kts`), Kotlin CI artifact upload and Sunday repeat job (`ci.yml`, `deep-checks.yml`, `release-android.yml`), and pipeline documentation. No production app, backend, web, or deploy-script behaviour changed.

## Follow-up

- **Part 2** (on a fresh branch after Part 1 is on `main`): full threat review of all workflows with `threats.md`, secret scanner and workflow security scanner pinned by digest and proven red/green + 20× via `scripts/test_like_github.py`, and list of remaining gaps with benefit/cost.
- **Latent tiny race in `TodayTab.kt` (`TodayOverlay`, line 169):** `OnNewNumber(closeSheets) { if (isOpen) close() }` checks the lagging UI `state.mode == TodayMode.MENU` instead of sending a dedicated `TodayEvent.CloseMenu` directly to `TodaySession` (unlike `TilesOverlay` and `JournalOverlay`). It did **not** cause run `52323918851`, because the menu was already open in `state`, but if a notification link ever arrived in the milliseconds right after tapping `+` before `Dispatchers.Default` emitted `MENU`, `isOpen` could still read `false` and skip closing. Worth tightening in a small future Kapp change.

## Files changed

- **Kotlin tests:** `frontends/android/app/src/test/kotlin/com/habitspen/app/AppPhone.kt`, `FollowLinkTest.kt`, `LockCoversTest.kt`
- **Gradle test logging:** `frontends/android/build-logic/convention/src/main/kotlin/com/habitspen/buildlogic/HabitspenQualityPlugin.kt`, `frontends/android/build-logic/convention/build.gradle.kts`
- **Workflows:** `.github/workflows/ci.yml`, `.github/workflows/deep-checks.yml`, `.github/workflows/release-android.yml`
- **Docs & skill notes:** `.agents/skills/fixing-ci/references/habitspen.md`, `docs/architecture/testing-without-chance.md`, `docs/architecture/testing.md`, this log
