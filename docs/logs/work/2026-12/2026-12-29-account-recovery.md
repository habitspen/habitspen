# Getting an account back, and names on one line

## Branch, date and status

`fix/account-recovery` (from `main` at `9343a00`) · 29 Dec 2026 · laptopB · **Done. Not committed.**

**The next push deploys the server and the website.** No migration, nothing to install on the server.

## Owner decisions

`Z5` in the [tracker](../../../trackers/decisions-ui-and-product.md): *This wasn't me* blocks the old password at once. `Z6` is a choice of the agent, told to the owner: a line break in a name is refused where someone types it, and becomes a space where a phone or a file brings it.

## What the app does now

- **The *This wasn't me* link in a security email works for its whole 7 days.** Changing the password or the email again no longer switches it off. Pressing it puts the old email address back, and links sent later to the other address then stop working, so nobody can undo that.
- ***This wasn't me* blocks the old password at once.** The emailed code sets a new one. If that email is late, *Forgot password?* sends another straight away, so nobody is locked out. The emails, the page after the button, the help page and the privacy page say so.
- **Asking for a new reset code ends a reset already begun with the older code.**
- **Email addresses with invisible characters are refused,** with the usual sentence about a valid email. Spaces around an address are still ignored, and letters such as *é* still work.
- **Names stand on one line:** habits, routines, groups, journals, titles of journal entries, people, devices and AI connections. The website and AI apps are told when a name has a line break. Descriptions, notes and journal texts keep their lines.
- **Nobody loses anything over it.** Names saved earlier go on working. From a phone or an imported file, a line break in a name becomes a space: a phone deletes a new habit that the server refuses, with everything logged for it, and an import would refuse the whole backup.

## What was checked

| What | Result |
|---|---|
| The proofs of the repaired faults | failed before, pass now |
| Two new tests: names with line breaks from a phone, and in an imported backup | failed before that repair, pass now |
| All server tests; database against the code | 668 passed (8 new); no differences |
| Website: lint; unit tests; every browser check on the built site | clean; 634 passed; no failed checks, no console errors |
| The two pages of *This wasn't me* | looked at in screenshots |
| The phone app against this server (`scripts/test_live_sync.py`) | passes |

**An interruption:** between 16:38 and 16:42 the folder stood on `main` by mistake. Every file was compared afterwards and none differed. The test run started in that time counts for nothing; all results above come from later runs on this branch.

**Not run:** the rehearsal of a whole deploy (`scripts/test_production_stack.py`), nginx, flood, load and attack runs; a real phone.

**Not proven:** the repairs on the real server; a real security email that arrives late (tested with the test mailbox only).

## Owner actions

Run the report's block and push. That deploys the server and the website.

## Scope

Server and website. The Android app wasn't changed: the server does all of this, for every version of the app.

## Follow-up

None.

## Files changed

- **Server:** `backend/app/` (`cli.py`, `emails.py`, `models.py`, `schemas.py`, `routers/account.py`, `routers/auth.py`, `routers/groups.py`, `routers/oauth.py`, `routers/sync.py`, `services/importer.py`, `services/store.py`)
- **Server tests:** `test_accounts.py`, `test_activity.py`, `test_journal.py`, `test_validation.py`
- **Website:** `not-me/page.tsx`, `help/page.tsx`, `privacy/page.tsx`
- **Documents:** `AGENTS.md`, `backend/AGENTS.md`, `docs/architecture/` (`backend-data-and-sync.md`, `backend-overview-for-learning.md`, `backend-security-and-ops.md`, `testing.md`), `docs/product/accounts-and-limits.md`, the tracker, this log
