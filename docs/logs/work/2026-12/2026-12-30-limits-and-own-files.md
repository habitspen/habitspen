# Limits that fit together, and exports that come back whole

## Branch, date and status

`fix/limits-and-exports` (from `main` at `b435e34`) · 30 Dec 2026 · laptopB · **Done. Not committed.**

**The next push deploys the server and the website, with migration `0027`** (one rule of the database is widened; the version before it goes on working if a deploy has to go back). Nothing to install on the server.

## Owner decisions

`I6`, `I7` and `I8` in the [tracker](../../../trackers/decisions-ui-and-product.md) are choices of the agent, told to the owner: groups come back with an import, a CSV of our own brings back all that is in it, and only logged days count towards the 365,000.

## What the app does now

**Files that Habits Pen wrote itself**

- **A JSON backup brings its groups back,** with the habits in them. On *Merge*, a group the account already has by that name is used instead of a second one.
- **The website reads the two CSV files it exports,** and the Android app's habits CSV: notes, routines, groups, importance, colours, icons, tile sizes, journal titles, times, moods and tags. Exported again, the file is the same as before.
- **The dialog says what a journal CSV can't bring back:** *"2 entries lose their links to a habit or routine. Only a JSON backup brings links back."*
- **The JSON export also holds** how each import of the last 7 days went, and from which address an AI connection was last used.
- **Cells that a spreadsheet could run as a formula** are made harmless also with spaces in front. The import undoes it.

**Limits**

- *Replace all* works in a full account: the blank marks of the days it replaces no longer count towards the 365,000.
- A habit can be in all 128 routines (more than 100 failed with an error), and an account with 501 to 512 active habits can reorder them.
- No two groups with one name, also when an accent is typed another way. A name of nothing but spaces is refused with the same sentence everywhere.

**Files from elsewhere**

- A ZIP archive that unpacks to more than 50 MB, or is damaged, is refused with a sentence instead of filling the memory of the browser.
- Days that don't exist (31 February) or can't be logged are left out and counted. Before, one of them had the whole file refused.
- At most 10 tags for an entry, as everywhere else. A CSV with only the columns `date` and `habit` isn't taken for a Loop file any more.

The privacy page says that groups, routine times and icons, journal titles and that address are kept.

## What was checked

| What | Result |
|---|---|
| A test for each fault, on the code as it was | failed, for the reason expected; all pass now |
| All server tests; database against the code | 701 passed (25 more than before); no differences |
| The new server tests, 20 times in a row | 460 of 460 |
| 150 made-up accounts with three files each, now with groups, imported in the background and row by row | the same rows, numbers, answers and phone downloads |
| 1,000 random requests for each of the 84 routes | no server error |
| Website: lint; unit tests; build; formatting | clean; 649 passed (15 more); done; clean |
| Every browser check on the built site | 246 passed (3 new), no console errors |
| The import checks in a browser six times slower | 16 of 16 |
| There and back in Edge with an account full of commas, quotes, line breaks and emoji: the JSON backup into an empty account | the same counts of everything, groups included |
| In Edge: a habit moved among 512 active ones; an archive of 61 KB that unpacks to 60 MB | saved, and there on a fresh page; refused in 0.2 s |
| The phone app against this server, as it is and as released in `5.0.0` | 17 of 17 each |
| The app's own limits against the server's | the same |
| Rehearsal of a whole deploy (`scripts/test_production_stack.py`), also one that fails: the live version works on with the changed database | 116 of 116 |
| An account with 200,000 logged days, all replaced by 170,000 others | done; refused before |
| Floods and guessed passwords, on `main` and on this version (`scripts/test_flood.py`) | stopped at the same limits; no normal request refused, waiting times as before |

**Not run:** the load and attack runs, nginx's checks (nothing of nginx changed), Firefox, Safari, a real phone.

**Not proven:** the change on the real server; files from Excel, Google Sheets or LibreOffice (tried with the files as the apps write them, not after a spreadsheet had saved them).

## Owner actions

Run the report's block and push. That deploys the server and the website.

## Scope

Server and website. The Android app wasn't changed; its released versions keep working with the new server.

## Follow-up

None in these files. The Android app keeps its own copy of the import; whoever works on it next finds the rules in [backend-data-and-sync.md](../../../architecture/backend-data-and-sync.md) (*There and back*).

## Files changed

- **Server:** `backend/app/` (`models.py`, `schemas.py`, `routers/groups.py`, `routers/stats.py`, `services/importer.py`, `services/store.py`), migration `0027_routines_of_a_habit.py`
- **Server tests:** `import_reference.py`, `test_groups.py`, `test_import.py`, `test_import_background.py`, `test_import_same.py`, `test_limits.py`, `test_retention.py`, `test_validation.py`
- **Website:** `lib/importers/` (all of it; `rules.ts` is new), `lib/groups.ts`, `lib/api.ts`, `settings/import-modal.tsx`, `privacy/page.tsx`, and their tests
- **Browser checks:** `e2e/imports.mjs`, `e2e/web.mjs`, `scripts/test_web_e2e.py`
- **Shared:** `shared/import-cases/own-csv.json` (new)
- **Documents:** `AGENTS.md`, `backend/AGENTS.md`, `frontends/browser/AGENTS.md`, `docs/architecture/` (`backend-data-and-sync.md`, `backend-overview-for-learning.md`, `backend-security-and-ops.md`, `testing.md`, `web-architecture.md`, `web-verification-and-gotchas.md`), `docs/product/` (`accounts-and-limits.md`, `app-overview-for-agents.md`, `behaviour.md`, `privacy-and-retention.md`), the tracker, this log
