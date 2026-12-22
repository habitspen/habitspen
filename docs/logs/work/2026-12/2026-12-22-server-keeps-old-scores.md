# The server never changes old scores when a habit's days change

## 1. Branch, date and status

Branch `fix/keep-old-scores`, 22 December 2026. Done. Made in a second working folder (`habitspen-old-scores`), because another session was planning Stage A in the main one.

## 2. Owner decisions

"Yes to all" to three questions: this server fix (K7), one pointer line on the rebuild's ADRs 0001, 0007, 0008 and 0010, and pausing the Flutter app and Google Play's closed test until the Kotlin app is ready (K12).

## 3. What the app does now

A habit remembers up to 60 changes of its weekdays. Past that, the server shortens the list only where no day changes. When that isn't enough:

- **Website and AI edits:** the change is declined: *"The days of Gym have changed too many times to change them again without changing your past. Its days stay as they are."* Nothing in that save is stored; an AI edit of several habits is undone whole.
- **Import:** *"The days of Gym have changed too many times to save the habit without changing its past."* Nothing is imported, and a replace deletes nothing.

Phones syncing: unchanged. The server already accepted at most 60 parts from them. Scores of existing habits don't change.

## 4. What was checked

- Backend: 540 tests passed (4 new: website, AI edit, import refused, import shortened). Migration check clean.
- `shared/scoring-cases.json` was generated again: only its explanation changed, no expected answer. The web and mobile suites were therefore not run.
- The website's editor stays open and shows the server's reason: read in `editors.tsx`, not tried in a browser.

## 5. Owner actions

Commit and merge with the commands in the report. The fix goes live with the next push to `main`.

## 6. Scope

Server, its tests, documents. No database change, no change to the website, the Android app or the deploy scripts.

## 7. Follow-up

None. Days already changed by the old shortening can't be brought back; it needed more than 60 changes on one habit.

## 8. Files changed

- `backend/app/services/scoring.py`, `store.py`; `backend/app/routers/habits.py`; `backend/app/mcp/tools.py`.
- `backend/tests/`: `scoring_cases.py`, `test_scoring_cases.py`, `test_habits.py`, `test_import.py`, `test_mcp_guardrails.py`; `shared/scoring-cases.json`.
- Rebuild folder: `01`, `03b`, `gate-1-resolution.md`, ADRs 0001, 0007, 0008, 0010 (one line each).
- Test count: `AGENTS.md`, `backend/AGENTS.md`, `docs/architecture/testing.md`, `backend-overview-for-learning.md`. Also `docs/architecture/backend-data-and-sync.md`, `docs/product/behaviour.md`, `docs/product/play-closed-test.md`, `docs/trackers/decisions-ui-and-product.md`, this log.
