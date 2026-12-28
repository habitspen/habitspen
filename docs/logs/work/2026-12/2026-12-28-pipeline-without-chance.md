# A pipeline that never fails by chance

## Branch, date and status

`fix/pipeline-chance-failures` (from `main` at `3f3a0c8`) · 28 Dec 2026 · laptopA · **Done. Not committed.** Began with the red run `52207729245` (*Server tests*, 1 of 639 failed).

**The next push deploys the server:** the order in which it reads and numbers rows is fixed now, and the website with the import window (merged before, stopped by the red run) goes live with it. No database change. Every CI job changes.

## Owner decisions

`O4` ([tracker](../../../trackers/decisions-ui-and-product.md#pipeline-23-december-2026)): *"NOTHING SHOULD FAIL BY CHANCE ... it should fail on actual bugs or threats"*. Minutes on GitHub don't matter (open source). Chosen here, for the owner to object to:

- **One test file of Fapp was added** although Fapp is never changed (`K22`): its tests are part of the pipeline and one failed by chance. The app itself is untouched.
- Random input is the same in every pipeline run, and new every Sunday in a run of its own that stops no deploy.

## What the app does now

For people nothing looks different. The server gives several changed rows their numbers in a fixed order, and lists that were equal in every respect (same position, same name) always come in the same order.

**The pipeline.** What let chance in, how each failed and what holds it off now: [testing-without-chance.md](../../../architecture/testing-without-chance.md). In short:

- **Today's failure:** when an import removes a habit, its journal entries are changed in the order the database happened to hand them out. Repaired, and 11 more reads like it. A guard in every server test now fails, every time, on any read of several rows without a complete order.
- **Next in line, found before they struck:** 40 connections shared by three test workers that may need 45; a test database in memory whose log could outgrow it; a random-input test that could turn red for something old; stopwatches in the import and limit tests; browser checks a fixed time after a click; a web build that gives up on Google Fonts after a second.
- **Earlier red runs explained:** Fapp's *"the grid was rebuilt"* (25 Dec) came when a new minute began during the test. Reproduced by setting the clock to 12:00:59, gone with a clock that stands still.
- **Downloads are tried five times, tests never.**
- **Stricter:** workflows and shell scripts are checked (new job), nginx and its limits are tested with the images just built, 50 random requests per route instead of 25, production's connection limits tested as set, and a missing scanner says so.
- **Faster:** the Kotlin check (13 to 19 minutes, everything waited for it) runs as two halves side by side. Together they do all 1,360 steps of the whole. Steps that cleaned up computers GitHub throws away are gone.
- **New:** [deep-checks.yml](../../../../.github/workflows/deep-checks.yml), Sunday nights: 500 new random requests per route, 150 accounts imported two ways, the browser tests four times slower.

## What was checked

All on laptopA, against what is in the working tree now.

| What | Result |
|---|---|
| Server tests as in the pipeline (3 workers, its database) | 643 of 643 |
| Server tests without the random input, on 1 Jan 2027 at 00:00, and shuffled on 29 Feb 2028 across midnight | 559 of 559, twice |
| Six copies at once of "40 sign-ins at the same moment", three times (failed before: too many connections) | 18 of 18 |
| Browser tests, normal speed and at a quarter of the speed | 242 of 242, both |
| Web lint, unit tests; the unit tests also on five awkward dates and at 0.4 processor | clean, 634 of 634 each |
| Web build with Google Fonts blocked and no cache | stops with the message the retry looks for, and tries again |
| Kapp: both halves of the check, and `:core:data:check` again after its last change | passed |
| Kapp's live sync tests | 17 of 17 (one new) |
| Fapp: tests, live sync | 603 and 15 passed |
| nginx with freshly built images | 58 of 58 |
| Vulnerability scan (libraries of server, web and Kapp, both images) | clean |
| Workflows and shell scripts (`scripts/lint_pipeline.sh`), deploy gate, migrations | clean |

**Failures these runs brought up, all repaired:** a celebration check that looked after the animation had ended; an AI connection used before its permission was saved; Kapp's *"the phone of a deleted account"*, whose phone synced by itself while the account was being deleted. The last one was forced on purpose (a pause of 2 seconds): red with the old set-up, green with the new. The app was right in all three.

**Not run:** the rehearsal of a deploy, floods, alerts, attacks and load (their code didn't change); the Kotlin release build (`release-android.yml`).

**Not proven:** the workflows' new steps have never run on GitHub, nor has `deep-checks.yml`. That nothing is left that can fail by chance can't be proven; what is known is gone, and the two guards (unordered reads, the slowed browser) look for more. One deploy's checkout once took 192 seconds; why is unknown.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** Nothing to install.

## Scope

Tests, their runners, the workflows, and the order of the server's reads. In Kapp only the 0.8 seconds between a change and its sync became a setting that tests can turn off; the app keeps the same 0.8. No scoring, no screen, no script on the server.

## Follow-up

- Watch the first run on GitHub: the workflow's new steps could only be checked for mistakes here, not run there. *(It was red, because of the nginx check added here: [the next log](2026-12-28-nginx-check-and-slow-downloads.md).)*
- `scripts/test_alerts.py` and `scripts/test_attacks.py` could join the Sunday run (roadmap).

## Files changed

- **Workflows:** `.github/workflows/ci.yml`, `deep-checks.yml` (new), `release-android.yml`, `.github/dependabot.yml` (a comment)
- **Scripts:** `scripts/retry.sh`, `ci_database.sh`, `lint_pipeline.sh`, `wait_past_midnight.sh`, `build_web.py` (new), `deploy_gate.py`, `scan_vulnerabilities.sh`, `test_live_sync.py`, `test_nginx.py`, `test_web_e2e.py`, `tool_images.py`
- **Server:** `backend/app/db_roles.py`, `housekeeping.py`, `mcp/tools.py`, `routers/` (`account`, `auth`, `groups`, `habits`, `stats`, `sync`), `services/importer.py`, `services/store.py`, `devdb.py`, `compose.ci.yml`
- **Server tests:** `ordered_reads.py`, `test_ordered_reads.py` (new), `conftest.py`, `test_concurrency.py`, `test_db_security.py`, `test_import.py`, `test_import_background.py`, `test_limits.py`, `test_monitoring.py`, `test_random_input.py`
- **Browser tests:** `frontends/browser/e2e/steady.mjs` (new), `design.mjs`, `imports.mjs`, `routine.mjs`, `web.mjs`, `vitest.config.mts`
- **Kapp's tests:** `AppPhone.kt`, `LockCoversTest.kt`, `OpenDayTest.kt`, `LiveWorld.kt`, `RequestTimesTest.kt`, `SignInLiveTest.kt`, `TilesTabTest.kt`, `gradle-wrapper.properties`
- **Kapp:** `HabitStore.kt`, `SyncEngine.kt` (the setting above)
- **Fapp's tests:** `frontends/mobile/test/flutter_test_config.dart` (new)
- **Documents:** `AGENTS.md`, `backend/AGENTS.md`, `docs/README.md`, `docs/architecture/testing-without-chance.md` (new), `testing.md`, `backend-overview-for-learning.md`, `backend-security-and-ops.md`, `web-verification-and-gotchas.md`, `docs/plans/kotlin-android-rebuild/stage-f-release.md`, `docs/product/roadmap-after-launch.md`, `docs/trackers/decisions-ui-and-product.md`, this log
