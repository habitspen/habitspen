# An import no longer blocks other people's statistics

## Branch, date and status

`fix/import-blocks-statistics` (from `main` at `5de9b45`) · 26–27 Dec 2026 · laptopB · **Done. Not committed.** It repairs the third and fifth points of the [rehearsal log](2026-12-26-import-rehearsals.md)'s *Follow-up*; the fourth is explained below.

**The next push deploys the server** (`backend/app/` changed): the API gets this version. No migration, no setting, no script to install. The website and the phone apps don't change.

## Owner decisions

The task: reproduce first, repair, look at the importing account's own changes and at *Replace all*'s counting and repair them only if simple and safe. Only `backend/` and `docs/`. No change to scoring, the limits people see or what the apps receive. No product decisions.

## What the app does now

- **While someone imports a large backup, everybody else's statistics and exports go on.** They get a little slower, instead of *"The server is busy"*. The importing person's own statistics go on too, and show the account as it was until the import is whole.
- **One large import at a time on the whole server** (before: one in each of the two processes). A few more wait up to 20 seconds, and the rest are told the server is busy, as before. A refused import changes nothing.
- **Large imports use less memory.** A file that waits is no longer taken apart before its turn. Five of the largest size at once used to fill the server's API completely (768 of 768 MB).
- ***Replace all* asks once which habits still have check-ins**, not once per habit.
- An import is still all or nothing, and each row still gets its own sync number.
- One small difference: someone who isn't signed in and sends a broken file is now told *Not signed in* before anything about the file.

How: an import takes a lock of its own in the database, which ends with it. In the process that runs the import, 12 statistics requests may wait instead of 6. Twelve at all times was tried and dropped: without an import it only made a crowded server slower (p95 about 0.95 s against 0.45 s at 8 visits a second).

### Not repaired: the importing account's own changes answer *busy* after 10 seconds

An import locks its account until it ends, because the phones rely on sync numbers appearing strictly in order. A change made meanwhile (a tick, a note, a sign-out) waits 10 seconds and is refused. Nothing already saved is lost: the phone keeps its change and sends it later; on the website it must be done again.

- **Waiting longer is simple but not safe:** each waiting change keeps one of the process's 15 database connections, so one person's phone could use them all up for everyone.
- **What it takes:** receive the file, answer at once, prepare it in the background in tables of its own, and lock the account only for the last step. That is a new table, a small job runner, and a "your import is running" state in the website and the phone app. It would also remove the one-minute limit under *Follow-up*. It is a piece of work of its own.

## What was checked

### Reproduced first

A new test pauses a real import halfway and asks for another account's statistics: *busy* on the old code, answered on the new.

### Large imports on the local test server (2 cores, 1,050 accounts)

The scenarios of the rehearsal log, plus statistics of three other accounts asked once a second in a way that can't be answered from memory. Every finished import left exactly the file's rows, each with its own sync number; every refused one left nothing.

| Others' statistics during imports, *busy* of all sampled | Before | After |
|---|---|---|
| 10 MB, others at 4 visits a second | 12 of 37 | **0 of 98** |
| 16 MB, others at 4 | 34 of 75 | **0 of 157** |
| Three accounts importing at once, others at 4 | 95 of 102 | **0 of 130** |
| 10 MB, others at 6 | not measured | **0 of 107** |
| 10 MB, others at 8 | 16 of 34 | 23 of 109 |

| Server errors among all other visits | Before | After |
|---|---|---|
| 10 MB at 4 / 16 MB at 4 / three at once | 142 / 290 / 445 | 5 / 5 / 0 |
| 10 MB at 6 | not measured | 15 |
| 10 MB at 8 | 232 (18 s of importing) | 573 (71 s of importing) |

- **At 8 visits a second this PC is over its edge without any import** (31–98 *busy* a minute), so an import still makes part of the statistics *busy* there.
- One of the 5 and one of the 15 are a sign-out of the importing account: the load test signs those accounts in and out.

| Merge / *Replace all*, seconds | Before | After |
|---|---|---|
| 0.4 MB, nobody else | 0.8 / 1.0 | 0.8 / 1.0 |
| 10 MB, nobody else | 8.4 / 11.4 | 7.8 / 11.4 |
| 16 MB, nobody else | 14.8 / 26.3 | 14.6 / 22.0 |
| 10 MB, others at 4 | 12.0 / 17.0 | 14.3 / 25.2 (another run 11.6 / 16.5) |
| 16 MB, others at 4 | 20.2 / 32.3 | 21.7 / 39.0 (another run 23.9 / 31.0) |
| 10 MB, others at 8 | 18.4 / refused | 28.7 / 42.7 |
| Three accounts at once | five done, one refused | five done, one refused |

Imports take longer beside busy visitors, because the statistics they used to block now run next to them.

**Memory of the API (limit 768 MB),** measured four times a second: five 16 MB imports at once while two accounts with very long logs read statistics and exports: **768 MB before, 647 and 593 MB after**. In all other scenarios 568 MB at most before and 550 MB after; in a trial run straight after the five imports 645 MB, because the processes keep some memory they no longer use. No crash or restart.

### Tests

- **Backend:** 562 tests (549 + 13 new). In the last full run 561 passed. The other one, `test_color_allowlist_icons_and_vibration_validation`, mixes this PC's date with UTC's and fails between midnight and 5 in the morning here, on the old code too; with the clock set to UTC it passes. Migration check: nothing to migrate.
- **Old code against new code:** 150 made-up accounts with two imports each, odd files included: every stored row, sync number, answer and later phone download the same. 28 broken or odd request bodies: the same answers for signed-in people.
- **Phone sync against a real server:** Fapp 15 of 15, Kapp 16 of 16.

*Not run:* the older phone app's sync tests, web tests, browser tests and image scan (GitHub runs them); the deploy rehearsal, flood, full load and attack tests. No phone was used. The old code was not measured at 6 visits a second.

*Not proven:* anything on the live server.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** Nothing to do on the server.

## Scope

Server code of the import and the statistics' waiting line, their tests, and docs. No app, website, workflow, deploy file, runner or table. No release version. The test containers and their network were removed; the images and build cache are still there.

## Follow-up

- **Correction, 27 Dec 2026:** the next point is true for the phones. **The website stops waiting after 20 seconds already** (`request` in `frontends/browser/src/lib/api.ts`), so there it happens with smaller files. The background import is planned in [plans/background-import/](../../../plans/background-import/README.md).
- **An import that takes over a minute, waiting included, looks failed although it finishes** (older). nginx gives up after 60 seconds, the server carries on, and trying again with *merge* would add everything twice. The largest files come near it: 39 s plus up to 20 s of waiting. The background import above would solve this and the *busy* own changes.
- **`test_color_allowlist_icons_and_vibration_validation` fails at night on this PC** (see *Tests*). GitHub's clock is UTC, so it passes there.
- **The root `AGENTS.md` still says 549 backend tests**, and a comment in `deploy/docker-compose.yml` still says that a process does one statistics request or export at a time, without the import beside it (both outside this work's folders).

## Files changed

- `backend/app/routers/imports.py`, `stats.py`; `backend/app/services/importer.py`, `store.py`
- `backend/tests/test_import.py`, `backend/AGENTS.md`
- `docs/architecture/backend-security-and-ops.md`, `backend-data-and-sync.md`, `testing.md`, `backend-overview-for-learning.md`, `docs/product/accounts-and-limits.md`, this log
