# Importing a large backup into an account is fast

## Branch, date and status

`perf/import-speed` (from `main` at `ffc2ce2`) · 26 Dec 2026 · laptopB · **Done. Not committed.** It is the follow-up of [2026-12-26-kotlin-stage-f-chat-2.md](2026-12-26-kotlin-stage-f-chat-2.md#follow-up).

## Owner decisions

The owner asked for it: faster for merge and *Replace all*, with exactly the same result; only `backend/` and its docs. No product decisions.

## What the app does now

Importing a backup into an account takes about a second or two where it took half a minute to a minute and a half on this PC. What ends up in the account, the limits, the refusals and what the phones receive by sync are the same. The same server code serves Kapp, Fapp and the website.

| 14 habits, 3,906 check-ins, 303 journal entries | Before | After | Questions to the database |
|---|---|---|---|
| Merge into an empty account | 32.7, 43.7, 44.1 s | 0.8–1.5 s | 21,635 → 157 |
| *Replace all* on a full account | 79.9, 95.9, 101.3 s | 1.1–1.9 s | 42,500 → 285 |

How: every row is still checked by the same rule code, but new rows are saved up to 1,000 at a time, and *Replace all* deletes up to 10,000 at a time. A row that isn't certain to be new, or that breaks a limit, goes the old way, one by one ([backend-data-and-sync.md](../../../architecture/backend-data-and-sync.md#saving--business-rules-appservicesstorepy)).

## What was checked

- **Old code against new code:** 150 made-up accounts, two imports each, clock and ids fixed. The files had wrong values, days written oddly or missing, the same day twice, unknown habits, lowered limits; the accounts had deleted rows and changes stamped ahead of the server's clock. **150 of 150 the same:** every stored row, its sync number, every answer and refusal, the sync download afterwards. The order of the sync numbers *among rows that Replace all deletes* was never fixed and isn't compared; that each has its own number is. Repeated with batches of 3 and 4 rows, to try the edges: the same.
- **Near the size limit:** 100,000 check-ins and 2,000 journal entries (10.5 MB) in 29 s (merge) and 32 s (*Replace all*), with other tests running beside it.
- **Backend:** 541 passed (532 + 9 new in `test_import.py`: batches against one by one, deletion with a sync number each, a refused row after saved batches changes nothing, few database questions for a long log). Migration check: nothing to migrate.
- **Phone sync against a real server:** Fapp 15 of 15, Kapp 16 of 16.

*Not run:* web, Fapp and Kapp's own tests (nothing of theirs changed), the older phone apps' sync, the browser tests and the image build (GitHub runs all of them), the deploy rehearsal, load and attack tests. No phone was used.

*Not proven:* how fast it is on the live server. It wasn't measured before either.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** No migration, no setting, no script to install on the server.

## Scope

Server code of the import and its docs. No app, website, workflow, deploy file or table. No release version.

## Follow-up

- **Replace all loses day notes (old problem, not changed here).** If the account already has a day note on a day, *Replace all* deletes it and then doesn't save the file's note for that day, but counts it as imported. Tried on the old and the new code: 3 notes before, 3 "imported", 0 left. Cause: the deletion and the new note carry the same time, and the newer change wins. Check-ins and journal entries aren't affected, because they get new ids. The owner asked for an identical result, so it needs their yes. **Repaired the same day** on the owner's yes: [2026-12-26-replace-all-day-notes.md](2026-12-26-replace-all-day-notes.md).
- **An import row with an unreadable day (such as `garbage`) answers with a server error instead of a sentence.** Also as before; nothing is saved then. The apps' own files never hold one. **Repaired the same day** on the owner's yes: [2026-12-26-import-unreadable-day.md](2026-12-26-import-unreadable-day.md).

## Files changed

- `backend/app/services/store.py`, `backend/app/services/importer.py`
- `backend/tests/test_import.py`
- `backend/AGENTS.md`, root `AGENTS.md` (the number of backend tests)
- `docs/architecture/backend-data-and-sync.md`, `testing.md`, `backend-overview-for-learning.md`, this log
