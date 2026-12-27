# Rehearsal, load and attack tests after the import changes, and a repair

## Branch, date and status

`test/import-rehearsals` (from `main` at `d24b9d9`) · 26 Dec 2026 · laptopB · **Done. Not committed.** It runs what the three import logs of the day had not run ([speed](2026-12-26-import-speed.md), [day notes](2026-12-26-replace-all-day-notes.md), [unreadable day](2026-12-26-import-unreadable-day.md)).

**The next push deploys the server** (`backend/app/services/store.py` changed). Those three commits are already live (GitHub shows their deployments as successful), so **the live server has the bug repaired here**.

## Owner decisions

The task: run the three runners one at a time, compare with the last records, try a large import while others are active, repair only what the day's import changes broke (failing test first), report older problems. Only `backend/` and `docs/`. No product decisions.

## What the app does now

- ***Replace all* on a large account no longer runs out of time.** Importing a 16 MB file and then replacing all, while others used the server, ended in *"The server is busy"*. Nothing was lost: a refused import changes nothing. It now finishes (29.7 s).
- Why: just after many rows arrive, the database still believes the account has almost none, and compared every row with every other. Two statements of the day's speed change did this:
  - deleting day notes and journal entries (about 600,000 rows handled for 300);
  - finding the habits without a log (4.3 million rows handled and 7 s for about 2,400 to 24,000 check-ins, close to the 10 s limit).

## What was checked

### Deploy rehearsal

From `ffc2ce2` (before the import changes; the live version is the same code as `main`, so the default would have tested nothing new): **105 of 105**, 24.9 min, no failed request in the live traffic during deploys. Last record: 106 of 106 in 15.4 min (that version changed the deploy scripts); the 23 Dec runs without such a change had 105, in 14 min.

### Load test

laptopB has 8 CPUs; `launch_stack.py` asks for cores 2–11, so it was run through a wrapper in the scratch folder with cores 2–7. It was on mains power, but with under 1 GB of the 16 GB free (browsers and others open).

| Mixed visits, p95 ms (errors) | Recorded (22 Nov) | `main` | `ffc2ce2`, same PC |
|---|---|---|---|
| 6 a second | fine | 161 (0) | 165 (1) |
| 8 a second | 143–161 (0) | 434 (52) | 358 (31) |
| 8 a second, three more runs | | 384, 301, 243 (53, 16, 8) | 325, 381, 288 (22, 49, 8) |
| 10 a second | degrading: 242–507 | not reached | 1,233 (629) |
| Sign-ins 8 a second | 151 | 388 | 474 |
| Sign-ins 10 a second | 2,200–6,700 | 6,065 | 7,839 |

The record is not reached on this PC, **but the import changes are not why**: old and new code are alike (79 and 77 errors in the repeated runs). The API used at most 298 MB and the database 387 MB (recorded 242 and 313).

### Attack test

**110 of 113** as they should be, 4.7 min (no earlier count is recorded here). The three: `/auth/me` also returns `sign_in_emails` (an account setting the script's list doesn't know), and two sections **stopped early because the script is out of date** (see Follow-up). A corrected copy in the scratch folder ran them: cross-account 11 of 11 (with an import naming another account's ids, also on the repaired server), and no planted secret in any log.

### Large imports on the test server (2 cores, 1,000 other accounts)

Every finished import left exactly the file's rows, each with its own sync number.

| Merge / *Replace all*, seconds | Before the repair | After |
|---|---|---|
| 0.4 MB (3,906 check-ins), nobody else | 0.5 / 0.8 | 0.5 / 0.6 |
| 10 MB (100,000), nobody else | 7.6 / 11.2 | 7.3 / 10.3 |
| 16 MB (180,000), nobody else | 13.7 / 30.3 | 13.6 / 24.6 |
| 10 MB, others at 4 visits a second | 10.1 / 17.5 | 8.7 / 15.6 |
| 10 MB, others at 8 | refused (queue) / 20.4 | 14.9 / 30.9 |
| 16 MB, others at 4 | 20.3 / **failed after 10.7** | 17.7 / 29.7 |
| Three accounts at once (two 10 MB, one small) | all done, 34 at most | four done, two refused (queue) |

While imports ran, other people's phone syncs, ticks and lists stayed under 0.6 s (p95). Part of their statistics requests got *busy* (none without an import). The importing account's own changes got *busy* after 10 s. The API reached 514 of its 768 MB; no crash or restart. Whether an import is refused because of the queue varies from run to run.

### Tests

- **Two new tests** in `test_import.py`, failing before: they give the database old statistics and count the rows its statements handle.
- **Backend:** 549 passed (547 + 2). Migration check: nothing to migrate.

*Not run:* web, Fapp and Kapp's own tests, the live and older-app sync tests (the repair touches only the import), browser tests, image build and scan (GitHub runs these). The rehearsal and load test ran before the repair and were not repeated. No phone was used.

*Not proven:* anything on the live server, including how often its database is caught with old statistics. Why this PC falls short of the 22 Nov load figures (another PC, or server changes since then).

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** No migration, no setting, no script to install on the server.

## Scope

Two queries of the import's server code, their tests, and docs. No app, website, workflow, deploy file, runner or table. No release version. Test containers and their network were removed; the images and build cache are still there.

## Follow-up

All older than the day's import changes, none changed:

- **`scripts/test_attacks.py` no longer checks what matters most.** Its cross-account section stops at the group routes and its log section at the old service name `api`, both reported only as *info* and the runner still ends successfully. Its list of public addresses and of `/auth/me` fields is also old.
- **`test_load.py` and `test_attacks.py` don't start on an 8-CPU PC.**
- **While an import runs, other people's statistics can answer *busy*:** an import holds its process's one heavy turn until it ends.
- **The importing account's own changes answer *busy* after 10 s** of waiting for the import.
- ***Replace all* still counts the whole log once per habit.** No failure seen.
- **Root `AGENTS.md` still says 547 backend tests** (outside this work's folders).

## Files changed

- `backend/app/services/store.py`, `backend/tests/test_import.py`, `backend/AGENTS.md`
- `docs/architecture/backend-data-and-sync.md`, `testing.md`, `backend-overview-for-learning.md`, this log
