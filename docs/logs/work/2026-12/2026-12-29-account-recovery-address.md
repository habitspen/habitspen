# An account goes back only to its own address

## Branch, date and status

`fix/account-recovery-address` (from `main` at `a2b4013`) · 29 Dec 2026 · laptopB · **Done. Not committed.**

**The next push deploys the server and the website.** No migration, nothing to install on the server.

## Owner decisions

`Z7` in the [tracker](../../../trackers/decisions-ui-and-product.md) is a choice of the agent, told to the owner: *This wasn't me* trusts the address its email was sent to, and the earliest address wins for the 7 days.

## What the app does now

- **Every *This wasn't me* link puts back the address its email was sent to,** whichever security email it was: a new log-in, a changed password or a changed address. The page names that address before the button is pressed.
- **The 6-digit code goes to that address and nowhere else.**
- **Moving the address back in Settings counts too.** Once the account is back at its earlier address, by the link or in Settings, the links sent since to other addresses stop working. The address left in Settings is told about it in an email without a link.
- **If the old address has an account of its own by then,** the page says so and nothing is changed. The link works again once that account is deleted or has another address.
- **Links sent before this change go on working** until the account's address changes. From then on, the link in the email about that change is the one to use.
- The privacy page and the help page say what is kept and what happens.

## What was checked

| What | Result |
|---|---|
| New tests for each kind of security email, a taken address, an address moved back in Settings, and older links | 9 new: 6 failed before and pass now, 3 guard what already worked. One old test expected the opposite and was replaced |
| All server tests; database against the code | 676 passed (8 more than before); no differences |
| Website: lint; unit tests; formatting | clean; 634 passed; clean |
| Every browser check on the built site | 243 passed, no console errors |
| A walk through the real pages in Edge, with the emails as they arrive | 15 checks pass; pages and the new email looked at, one of them at a phone's width |
| Secret scan of every file as it is now | nothing found |

**Not run:** the phone app against this server (`scripts/test_live_sync.py`; the pipeline runs it), the rehearsal of a whole deploy, nginx, flood, load and attack runs; a real phone.

**Not proven:** the repair on the real server, and with real emails (tested with the test mailbox only).

## Owner actions

Run the report's block and push. That deploys the server and the website.

**For the redesign of the emails (`Z4`):** *Your Habits Pen email address was changed* has two versions now. The one for an account that returns to an earlier address has no button. It must stay without one.

## Scope

Server, and three sentences on the website. The Android app wasn't changed: the server does all of this, for every version of the app.

## Follow-up

Seven days after this goes live, every link sent before it has run out. The few lines for them can go then (`address_changed_since` in `backend/app/activity.py`, and its use in `routers/account.py`).

## Files changed

- **Server:** `backend/app/` (`activity.py`, `emails.py`, `models.py`, `routers/account.py`, `routers/auth.py`)
- **Server tests:** `test_accounts.py`, `test_activity.py`
- **Website:** `help/page.tsx`, `privacy/page.tsx`, `lib/api.ts` (a comment)
- **Documents:** `AGENTS.md`, `backend/AGENTS.md`, `docs/architecture/` (`backend-overview-for-learning.md`, `backend-security-and-ops.md`, `testing.md`), `docs/product/` (`accounts-and-limits.md`, `privacy-and-retention.md`), the tracker, this log
