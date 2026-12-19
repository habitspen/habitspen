# Pre-Push Checks for Groups & Runner App Versions

## 1. Branch, date and status
Branch: `test/runner-app-versions` (from `main` after `edf2f76`, the merged Groups work), 19 December 2026. The owner asked for the pre-push checks after [2026-12-19-habit-groups.md](2026-12-19-habit-groups.md). Status: **Complete** for the flood test, the long fuzz run, live sync and the alerts test. The production deploy rehearsal **can't run** in this repository (section 3).

## 2. Owner decisions (19 Dec 2026)
- *"yes, run the pre-push checks"* (the production deploy rehearsal, the flood test and, optionally, live sync). The long Schemathesis fuzz run was added because `backend/AGENTS.md` asks for it before releases that touch schemas.

## 3. What the app does now
Nothing changed in the apps or the server. Three test runners were fixed:
- **The problem:** `scripts/test_flood.py`, `scripts/launch_stack.py` (used by `test_load.py` and `test_attacks.py`) and `scripts/test_alerts.py` still named themselves as Android `3.0.0` or web `1.4.0` (`X-Habits-Client`). The server serves Android from `4.0.0` and web from `2.0.0`, so it answered their app requests with `426` *Update required*. The flood test stopped at its first sign-in (`KeyError: 'token'`), and the others would have hit the same wall.
- **The fix:** they now send `android/4.0.0+19` and `web/2.0.0`, the same as `backend/tests/conftest.py`.
- **Still broken, left for its own task:** `scripts/test_production_stack.py` pins `OLD_VERSION = "eea61cd"` and `PREVIOUS_RELEASE = "3d74324"`, commits from the private repository before the open-source release. They aren't in this repository's history (it starts at `b30ca54`), so the rehearsal stops at once (*"3d74324 lacks deploy files this rehearsal needs"*). Its steps 1–3 replay production's SQLite-to-PostgreSQL history, which can't be rebuilt here. `production_stack_client.py` also still sends `android/3.0.0+15`. Noted in [testing.md](../../../architecture/testing.md), and offered to the owner as a separate session.

## 4. What was checked
- **Flood test** (`scripts/test_flood.py`, 7.3 min, before and after Groups):
  - Every attack was refused by nginx or the API with `429`: e-mails, addresses, passwords, simultaneous requests, huge uploads, spoofed addresses, floods, heavy statistics and exports.
  - The normal user running alongside each attack had `0` refused or failed requests.
  - There were no `5xx` and no `426`, and no API process was stopped for memory (highest 247 MB).
  - A first sync of a 300-habit account (268,726 rows) took 12.4 s.
  - API capacity: 111.7 light requests a second with 2 processes, 89.1 with 1.
- **Long fuzz run** (`HABITS_FUZZ_EXAMPLES=1000 pytest tests/test_random_input.py`, 20.5 min): **81 passed**, including all 6 group routes (`GET`/`POST /api/groups`, `POST /api/groups/reorder`, `POST /api/groups/move`, `PATCH`/`DELETE /api/groups/{group_id}`). No random input made the server fail.
- **Live sync** (`scripts/test_live_sync.py`): **15 passed** against a real server with migration `0024`. The `401`, `426` and refused-row lines in its output are the cases it sets up on purpose.
- **Alerts** (`scripts/test_alerts.py`, 230 s): **17 of 17 passed**, including *Failed sign-ins spiked*, whose wrong-password guesses now send `web/2.0.0` and are counted as failed sign-ins. Discord and e-mail each got exactly one message per problem (7) and one per fix (7).
- **Production deploy rehearsal:** not run (section 3). Migration `0024` was checked forward, back and forward again by `devdb.py check-migrations` in the Groups work, and it only adds a table and a column, so the live version keeps working on it.
- `test_load.py` and `test_attacks.py` (which use `launch_stack.py`) weren't run. They're long, and only needed before a tagged release.

## 5. Owner actions
- Commit, merge and clean up (never run by the agent; no push):
  ```powershell
  git add -A
  git commit -m "test: send supported app versions from test runners"
  git switch main
  git merge --no-edit test/runner-app-versions
  git branch -d test/runner-app-versions
  ```
- Then push `main` when ready (Groups server, migration `0024` and web ship with it), and release Android `4.1.0+42` after the push.

## 6. Scope
Three test runners and one line in `docs/architecture/testing.md`. No app, server, deploy, migration or scoring change. No Android change, so no new app version.

## 7. Follow-up
- Rework `scripts/test_production_stack.py` for this repository: start from a fresh PostgreSQL server running the live version, and fix `production_stack_client.py`'s app version (suggested to the owner as its own session).
- The docs index (`docs/README.md`) and `AGENTS.md` link `docs/trackers/decisions-active.md`, `problems-open.md`, `problems-resolved-*.md` and `docs/logs/README.md`, which aren't in this repository.

## 8. Files changed
`scripts/test_flood.py`, `scripts/launch_stack.py`, `scripts/test_alerts.py`, `docs/architecture/testing.md`, and this log.
