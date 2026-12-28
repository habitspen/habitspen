# Imports in the background: the server (step 1)

## Branch, date and status

`feat/background-import-server` (from `main` at `3f15d19`) · 27–28 Dec 2026 · laptopA · **Done. Not committed.** Step 1 of the [plan for background imports](../../../plans/background-import/README.md). Step 0 is live since 27 Dec.

**The next push deploys the server, with a database migration** (`0025_imports`: two new tables, nothing existing changes). `backend/` and the website's privacy page changed; the phone apps didn't. CI jobs that meet it: *Server tests*, *Web app checks*, *Web app in a real browser*, *Phone sync* and *Older phone app*, *Kotlin app against a real server*, *Build and scan the server images*, then *Deploy to the server*.

## Owner decisions

`I2`–`I4` of 27 Dec, as far as they concern the server ([tracker](../../../trackers/decisions-ui-and-product.md)). No new ones. The privacy policy now also says that the record of a finished import (when, how it went, how much, which device and address) is kept 7 days, as the plan has it.

## What the app does now

- **An import runs on the server by itself.** The server stores the file, answers, and imports it when it is its turn, one on the whole server at a time, at most 10 waiting. If the server restarts or is updated meanwhile, it begins again (at most three times, and never after an hour). The file is imported exactly once or not at all.
- **The account is usable for most of an import.** It is locked only while the rows are saved.
- **Nothing looks different yet.** The website and the phone apps still wait for the answer, now served by the same new way. If it isn't done after 50 seconds, the server **stops it and says so** (*"The server is busy. Try again in a moment."*), and nothing is imported unseen. Closing the page, Cancel and the states come with step 2 (website) and step 3 (Kapp).
- **Several people importing at once** all get their import. Until now most were told the server is busy.
- **Privacy policy:** an imported file is kept until its import ends and then deleted; the record of the import for 7 days. It is never in a log, and a restored backup doesn't bring a file back.

## What was checked

**The same result as before.** 150 made-up accounts with three files each, saved by `main`'s code and by the new one: rows, numbers, answers and phone downloads are equal in all 450 (346 imported, 104 refused). A first run showed 5 differences. They came from the old rules, which number some rows in the order of random ids (the old code differed from itself in the same way); with ids in order, everything is equal, deleted rows included. 20 accounts of this comparison stay in the test suite, against a row-by-row reference.

**Stopping at any point** (real processes, killed): before, at the beginning, while preparing, before saving, halfway through saving, just before the end, just after. Each time the file was imported exactly once. Also: the same import sent twice at the same moment, two at once, another account's id, the file gone, three failed attempts, an hour-old import, Cancel at each point and racing the save, the account deleted, the password changed, the phone signed out, an app that outlasts the wait.

**Suites:** server 639 passed (562 + 77), migration check clean · website 599 and its code check · sync with the server: Fapp 15, version `4.0.0` 14, `4.1.0` 15, Kapp 16, all passed · attack pass 122 of 123 (the one is the standing note about nginx's log) · browser 229 of 229 · flood test: no normal user refused, before and after · deploy rehearsal from the live version **109 of 109**.

**One test fails on this PC between midnight and 5:** the last full run, at night, gave 638 of 639. `test_color_allowlist_icons_and_vibration_validation` mixes this PC's date with UTC's (known since 26 Dec); in UTC, as on GitHub, it passes.

**In the rehearsal,** eight accounts sent files all through a switch of versions: 18 files, 7 under way when the old version stopped, each imported exactly once, no visitor's request failed. The old version finished its own in time; that another process takes one over is shown by the killed processes above. A backup made while a file waited was restored: the file wasn't in it, and its import says it was interrupted.

**Large imports on the local copy of production** (2 cores, 1,050 accounts, others at 4 visits a second; five accounts send 15.4 MB, 180,000 check-ins, at the same moment):

| | Before | Now |
|---|---|---|
| Imported, *Merge* / *Replace all* | 1 of 5 / 1 of 5, the rest *busy* | 5 of 5 / 5 of 5 (older apps: 4 of 5, one *busy* after 52 s) |
| All answered after | 30 s / 26 s | 53–78 s / 126–143 s |
| One account locked | 26–30 s with the wait for its turn | 6–17 s / 9–34 s |
| API memory at most (limit 768 MB) | 453 / 536 MB | 500 / 622 / 602 / 568 MB |
| Others' statistics *busy*, sampled | 0 of 88 / 0 of 76 | 0 of 363 / 3 of 1,044 |
| Other visits refused | 6 of 2,446 / 0 of 3,009 | 0–5 of about 2,300 / 11–33 of about 3,200 |

- **A first version reached the memory limit** (768 MB) when five older apps sent at once: arriving files were copied side by side. Each process now stores one after the other.
- **Not quite what the plan asked for:** with five full-size *Replace all* one after the other, about 1 in 100 requests of others (statistics) still gets *busy*, for as long as the two minutes last. With *Merge* it is almost none. Before, four of the five imports would have been refused instead.
- The person's own changes can still be refused in the last seconds of a very large *Replace all* (2 of about 100 here), as the plan expects.

*Not run:* the 1,000-example random-input run for the routes this doesn't touch (it passed for the four import requests, the normal run for all), nginx's tests (nothing of nginx changed), the load test's levels, phone tests on a device (no phone app changed).

*Not proven:* anything on the live server, its speed above all. The sync tests of the phone apps don't import a file into an account; that older apps get the same answers as before is checked with their kind of request in the server's tests.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server with the migration.** Nothing to install: nginx, deploy scripts and settings stay as they are.

## Scope

Server, its tests, the website's privacy page, two test runners (`test_production_stack.py`: imports during a switch, a backup made while a file waits; `test_attacks.py`: the new requests), documents. Not touched: the import page (step 2), `frontends/android/`, `frontends/mobile/`, `deploy/`, `.github/`. No new package, setting or release version. Test containers were removed.

## Follow-up

- **Steps 2 and 3** of the plan, each after this is live.
- ~~The date test that fails at night on this PC.~~ Fixed: [2026-12-28-night-date-test.md](2026-12-28-night-date-test.md).
- **An older rule, not changed: *Replace all* can be refused for days that were already deleted.** The limit of 365,000 days counts deleted ones for 90 days. Somebody with 180,000 days who replaces everything twice is told *"… this account has reached that"* although far fewer are visible. Only very large accounts can meet it.
- Statistics of others during several full-size *Replace all* (above), if imports ever become frequent.

## Files changed

- **Server:** `backend/alembic/versions/0025_imports.py` (new), `backend/app/import_jobs.py` (new), `deps.py`, `gate.py`, `housekeeping.py`, `limits.py`, `main.py`, `models.py`, `routers/imports.py`, `services/importer.py`, `services/store.py`
- **Its tests:** `test_import_background.py`, `test_import_same.py`, `import_reference.py` (new), `conftest.py`, `test_concurrency.py`, `test_db_security.py`, `test_import.py`, `test_logs.py`, `test_retention.py`, `test_two_accounts.py`
- **Website:** `frontends/browser/src/app/(info)/privacy/page.tsx`
- **Runners:** `scripts/test_production_stack.py`, `scripts/test_attacks.py`
- **Documents:** `AGENTS.md`, `backend/AGENTS.md`, `docs/README.md`, `docs/architecture/` (`backend-data-and-sync.md`, `backend-overview-for-learning.md`, `backend-security-and-ops.md`, `testing.md`), `docs/plans/README.md`, `docs/plans/background-import/README.md`, `docs/product/` (`accounts-and-limits.md`, `privacy-and-retention.md`), `docs/trackers/decisions-ui-and-product.md`, this log
