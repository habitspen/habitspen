# The server test that failed at night

## Branch, date and status

`fix/night-date-test` (from `main` at `c40f349`) · 28 Dec 2026 · laptopA · **Done. Not committed.** Follows [2026-12-27-background-import-server.md](2026-12-27-background-import-server.md).

**The next push deploys the server again**, because a file in `backend/` changed, but nothing on the server behaves differently: only a test changed. *Server tests* is the CI job that runs it.

## Owner decisions

The owner asked for the fix and for the pipeline of the pushed import work to be watched. No product decision.

## What the app does now

The same as before. `test_color_allowlist_icons_and_vibration_validation` asked for "today" by this PC's date, while the server counts days in UTC. Between midnight and 5:00 in Pakistan the two are a day apart, and the test failed. It now uses the UTC date, as the server does.

## What was checked

- With the PC's clock set 23 hours ahead of UTC (the date a day ahead, as at night here) the test failed before the fix. After it, the whole server suite passes: **639**.
- With the clock 5 hours behind UTC, all test files that use the PC's date pass (224), and `test_validation.py` with the normal clock (8).
- **Pipeline of the import work** (`c40f349`, run 52199561483): all 12 jobs green, deployed on 28 Dec at 01:29 UTC. From outside, both sites and the health check answer, the privacy page has its new date, and the new import address exists (it asks for a sign-in). *Kotlin app checks* took 19 minutes instead of 13; its limit is 30.

*Not run:* the other suites, because nothing they test changed.

*Not proven:* a real import on the live server. None was made.

## Owner actions

Run the report's block. The push can wait for the next server change.

## Scope

One test and this log. The app's code is untouched.

## Follow-up

- Still open: an outdated comment in `deploy/docker-compose.yml`.

## Files changed

`backend/tests/test_validation.py`, `docs/logs/work/2026-12/2026-12-27-background-import-server.md`, this log
