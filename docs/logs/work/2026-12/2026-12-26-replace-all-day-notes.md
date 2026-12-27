# Replace all keeps the file's day notes

## Branch, date and status

`fix/replace-day-notes` (from `main` at `e265d17`) · 26 Dec 2026 · laptopB · **Done. Not committed.** It is the follow-up of [2026-12-26-import-speed.md](2026-12-26-import-speed.md#follow-up).

## Owner decisions

I1 ([tracker](../../../trackers/decisions-ui-and-product.md)): fix it, as separate work on a branch of its own.

## What the app does now

- ***Replace all* keeps every day note of the file.** Before, a note was lost on each day that already had one in the account, although it was counted as imported. The deletion and the new note carried the same time, and only a newer change wins. The file's notes now come just after anything the account's day notes held.
- **That also holds for a note from a phone whose clock is ahead.** It used to stay, and the file's note for that day was dropped.
- **Phones get the file's notes** with their next sync.
- **Still fast:** with 365 day notes, 14 habits, 3,906 check-ins and 303 journal entries, a merge takes 0.9–1.0 s and *Replace all* 1.2–1.3 s.
- **One new refusal:** a file with a day note that isn't text (`null`, a number) is now also refused by *Replace all* when the account already has a note on that day; before, that note was skipped unread. On a day without a note it was always refused. The apps don't write such files.

Notes already lost by an earlier *Replace all* don't come back by themselves. Importing the same file again with *Replace all* brings them back, but also replaces everything logged since.

## What was checked

- **Two new tests** failed before the change and pass now. The test that compares batches with one by one now also changes existing day notes and replaces all.
- **Old code against new code:** 102 made-up accounts, 204 imports, most with day notes, in batches of 3 and 4 rows. The right day notes were worked out separately from the app: **the new code had them right every time, the old one wrong 33 times.** Everything else is the same, except 3 imports that come from two files with a day note that isn't text (the refusal above). Merges are the same in every detail. After a *Replace all* the sync numbers move, because the notes are saved, and weren't compared; that each row has its own is.
- **Backend:** 543 passed (541 + 2 new). Migration check: nothing to migrate.
- **Phone sync against a real server:** Fapp 15 of 15, Kapp 16 of 16.

*Not run:* web, Fapp and Kapp's own tests (nothing of theirs changed), the older phone apps' sync, the browser tests and the image build (GitHub runs all of them), the deploy rehearsal, load and attack tests. No phone was used.

*Not proven:* anything on the live server.

## Owner actions

Run the report's block, then `git push origin main`. **That push deploys the server.** No migration, no setting, no script to install on the server.

## Scope

Server code of the import and its docs. No app, website, workflow, deploy file or table. No release version.

## Follow-up

- **An import row with an unreadable day answers with a server error instead of a sentence.** Old, not changed here; nothing is saved then. **Repaired the same day** on the owner's yes: [2026-12-26-import-unreadable-day.md](2026-12-26-import-unreadable-day.md).

## Files changed

- `backend/app/services/store.py`, `backend/app/services/importer.py`
- `backend/tests/test_import.py`
- `backend/AGENTS.md`, root `AGENTS.md` (the number of backend tests)
- `docs/architecture/backend-data-and-sync.md`, `testing.md`, `backend-overview-for-learning.md`
- `docs/trackers/decisions-ui-and-product.md`, the log of the import's speed, this log
