# Repairs to passwords, sign-up, AI connections and the web server's log

## Branch, date and status

`fix/account-and-log-repairs` (from `main` at `b91ec83`) · 29 Dec 2026 · laptopB · **Done. Not committed.**

**The next push deploys the server and the website**, with migration `0026`. The new log rules of nginx start only after the owner has installed them ([Owner actions](#owner-actions)).

## Owner decisions

`Z1`–`Z4` in the [tracker](../../../trackers/decisions-ui-and-product.md): a new password disconnects every AI app and key; only the person who opens the emailed link decides the password; AI apps see notes only with the journal permission; the owner redesigns the account emails and the AI connection, so both were left alone apart from these repairs.

## What the app does now

- **A new password disconnects every AI app and access key,** whether it was changed in Settings, reset with the emailed code or set with the server's command line. Before, only *This wasn't me* did that. The screens, the help page and the notice email say so.
- **An address signed up twice with different passwords** asks for the password when the emailed link is opened (*"Choose your password."*). None of the passwords typed before counts, so nobody can choose the password of an account that someone else confirms. Whoever signed up once, or sent the same form twice, notices nothing. Accounts that were waiting in this state when the update arrives are asked too.
- **An account that is confirmed at the very moment someone signs up with its address** can't be overwritten any more.
- **AI apps without the journal permission** get empty notes on days and habits. Everything else they read stays the same.
- **One account's AI calls can't hold up other people.** They wait outside the part of the server that serves everybody; two run at a time per account and server process, 16 more wait for up to 20 seconds, the rest are told that the server is busy.
- **The web server's log keeps the path of a visit only,** not what follows the `?`, such as words searched for in the journal. nginx's error log always names the whole address, so journal searches it can't answer aren't written there at all.
- **Android:** three sentences in Settings and one after a password reset say that AI apps are disconnected. They arrive with the next version of the app; the repairs themselves work with every version, because the server does them.

## What was checked

| What | Result |
|---|---|
| Seven tests that show the first four faults, before and after | 7 failed before; the repairs are now covered by tests of the project |
| All server tests; database against the code | 660 passed (17 new); no differences |
| The two halves of the AI repair, each taken out again | the new tests fail both times, as they should |
| The copy of the production server: one account locked for 7 s while its AI calls wait, another person uses the app | slowest answer 24 ms with 40 calls (4.3 s with 6 before) |
| The same copy: words searched in the journal | in no log line of nginx or the server |
| Website: lint; unit tests; every browser check on the built site | clean; 634 passed; 243 of 243 (1 new), no console errors |
| `scripts/test_nginx.py`, 20 times in a row on a computer like GitHub's | 20 of 20, 70 checks each (6 new) |
| Android: `gradlew check` | passes; 5 reference pictures renewed (the Account page in 4 themes, *Change password*), looked at first: only the new words |
| The phone app against this server (`scripts/test_live_sync.py`) | passes (17 tests) |
| Rehearsal of a whole deploy (`scripts/test_production_stack.py`) | 110 of 110, from the live version: the update with migration `0026` without an interrupted visit, and the way back |
| Workflows and shell scripts; secrets | clean |

**A mistake of the new browser check, repaired:** its two sign-ups used up the four a computer may make, so later steps were refused. It now gives them back in its throwaway database; the server's limit is unchanged.

**Not run:** the flood, load and attack runs; a real phone.

**Not proven:** the repairs on the real server; connecting a real AI app (Claude, ChatGPT) again after a new password. The tests do it with their own.

## Owner actions

1. Run the report's block and push. That deploys the server and the website.
2. Install the nginx files on the server, in two steps. In PowerShell, in the project's folder: copy `nginx-install.sh`, `nginx-habits.conf`, `nginx-habits-headers.conf`, `nginx-habits-api.conf`, `nginx-habits-limits.conf` and `nginx-habits-upstreams.conf` from `deploy\` with `scp`; then sign in with `ssh` and run `sudo bash nginx-install.sh`. Older log files disappear by themselves after 14 days.
3. AI apps and keys of your own have to be connected again after your next password change.

## Scope

Server, website, nginx files, texts of the Android app. The design of the emails and of the AI connection wasn't touched.

## Follow-up

- The owner redesigns the account emails and the AI connection (`Z3`, `Z4`).
- `fail2ban` reads nginx's error log, so it doesn't count refused journal searches any more. nginx refuses them all the same.

## Files changed

- **Server:** `backend/app/` (`cli.py`, `emails.py`, `models.py`, `schemas.py`, `security.py`, `mcp/auth.py`, `mcp/server.py`, `mcp/tools.py`, `routers/account.py`, `routers/auth.py`); new: `ai_connections.py`, `backend/alembic/versions/0026_choose_password.py`
- **Server tests:** `test_accounts.py`, `test_db_security.py`, `test_mcp_auth.py`, `test_mcp_permissions.py`; new: `test_mcp_turns.py`
- **Website:** `verify-email/page.tsx`, `help/page.tsx`, `new-password-form.tsx`, `settings-screen.tsx`, `lib/api.ts`, `e2e/web.mjs`
- **nginx:** `deploy/nginx-habits.conf`, `nginx-habits-api.conf`, `nginx-habits-limits.conf`, `scripts/test_nginx.py`
- **Android:** `feature/auth/.../strings.xml`, `feature/settings/.../strings_account.xml`, `ChangePasswordTest.kt`, 5 pictures in `feature/settings/src/test/screenshots/`
- **Documents:** `AGENTS.md`, `backend/AGENTS.md`, `frontends/browser/AGENTS.md`, `docs/architecture/` (`backend-data-and-sync.md`, `backend-overview-for-learning.md`, `backend-security-and-ops.md`, `testing.md`, `web-verification-and-gotchas.md`), `docs/operations/vps-hardening.md`, `docs/product/` (`accounts-and-limits.md`, `behaviour.md`, `privacy-and-retention.md`), the tracker, this log
