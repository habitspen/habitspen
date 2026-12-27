# An import with an unreadable day answers with a sentence

## Branch, date and status

`fix/import-unreadable-day` (from `main` at `d07e8ca`) · 26 Dec 2026 · laptopB · **Done. Not committed.** It is the follow-up of [2026-12-26-import-speed.md](2026-12-26-import-speed.md#follow-up).

## Owner decisions

The owner said yes to repairing it. No product decisions.

## What the app does now

Importing a file in which a check-in or a day note has no day, or one that can't be read (`garbage`, `2026-02-30`, a number), now says:

> A check-in in this file has no day, or one that can't be read. A day looks like 2026-12-26.

(or *A day note in this file …*). Before, it was *Something went wrong on the server*. As before, nothing of such a file is saved, in both ways of importing. Journal entries already had a sentence of their own and keep it. The apps' own files never hold such a row.

Cause: these rows were looked up in the database by their day before any rule had checked it, and the database's error came through. The database reads more ways of writing a day than the rules do, so the server now asks it first, only for a day not written like `2026-12-26`. The speed for normal files doesn't change.

## What was checked

- **Two new tests** (four with both tables) in `test_import.py`: nine unreadable days, both ways of importing, nothing changed in the account (failed before); days written another way are still read (passed before and after).
- **Every answer before and after:** 22 ways of writing a day × check-ins, day notes and journal entries × merge and *Replace all* = 132 imports. The 48 server errors became the sentence, the other 84 answers are word for word the same.
- **The import's speed before this change** was measured again, old code (`ffc2ce2`) against `d07e8ca`, with 14 habits, 3,906 check-ins and 303 journal entries: merge 96.0 → 2.3 s, *Replace all* 215.9 → 3.1 s. In 38 imports the only differences were the day notes the old code lost, and the sync numbers they move.
- **Backend:** 547 passed (543 + 4 new). Migration check: nothing to migrate.
- **Phone sync against a real server:** Fapp 15 of 15, Kapp 16 of 16.

*Not run:* web, Fapp and Kapp's own tests (nothing of theirs changed), the older phone apps' sync, the browser tests and the image build (GitHub runs all of them), the deploy rehearsal, load and attack tests. No phone was used.

*Not proven:* anything on the live server.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** No migration, no setting, no script to install on the server.

## Scope

Server code of the import and its docs. No app, website, workflow, deploy file or table. No release version.

## Follow-up

None.

## Files changed

- `backend/app/services/store.py`, `backend/tests/test_import.py`
- `backend/AGENTS.md`, root `AGENTS.md` (the number of backend tests)
- `docs/architecture/backend-data-and-sync.md`, `testing.md`, `backend-overview-for-learning.md`
- the logs of the import's speed and of the day notes, this log
