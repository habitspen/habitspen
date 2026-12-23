# The deploy rehearsal runs in this repository again

## 1. Branch, date and status

Branch `ci/deploy-rehearsal` (from `main`), 23 December 2026, in its own worktree (`.claude/worktrees/deploy-rehearsal`), because the main folder held the uncommitted `ci/safe-push` work. Done, not committed.

## 2. Owner decisions

None new. The task: make `scripts/test_production_stack.py` run again, so that changes to `deploy/` and database migrations are tried before they reach the server.

## 3. What the app does now

Nothing changed in any app, the website or the server. The rehearsal, which builds a pretend server on the PC, works again:

```powershell
backend\.venv\Scripts\python scripts\test_production_stack.py
```

- It asks GitHub which version is live (the last successful "production" deployment; `origin/main` with a warning if `gh` can't say) and sets a new server up with that version. `--live <commit>` picks another.
- It fills that server, then deploys the working tree over it with the real deploy scripts.
- When the new version fails its health check, the old one must still start on the changed database, and write and read: habits, routines, groups, journal, sync, statistics, export, AI access keys, the clean-up job and the watchdog.
- Nobody has to update a commit number in the script any more.
- The SQLite steps are gone. The old version's journey to PostgreSQL happened in the private repository.
- The test client was out of date twice: it named a phone version the server refuses, and it kept the wrong one of the two cookies a browser now gets at sign-in.

## 4. What was checked

| Run | Result |
|---|---|
| Full rehearsal from the live version `10d8a15` | 105 of 105 checks passed, 13.9 min. No new migration: the live version already has all of them. |
| Full rehearsal with `--live ab9cfe7` (deployed 19 Dec, before groups) | 105 of 105 passed, 14.2 min. Migration `0024_groups` applied; the old version kept working on it. |
| The test client against a local server with a deliberately breaking column added | Failed as it should (server error when creating a group). |
| `--skip-build` after the images were built from another version | Refuses to run. |
| `gh` unavailable (simulated) | Falls back to `origin/main` and says to check. |
| Trial merge of `testing.md` and `deploy/README.md` with the `ci/safe-push` edits | No conflicts. |

The first full run stopped at step 3 on the cookie problem above.

**Not run:** the backend, web and phone test suites (no app code changed), and `actionlint`/`shellcheck` (no workflow or shell file changed).

**Not proven:**

- The rehearsal's server is new. The real one has an older `.env`, more data and a longer history.
- `remote-deploy.sh` still has the one-time SQLite copy. It runs only where `~/habit-tracker/data/habits.db` exists, which the pretend server never has. If the real server still has that file, those lines run on every deploy without being rehearsed.
- The old version is tried after a failed deploy, not while requests arrive during the migration itself. The traffic check in that window asks only for health and two pages.

## 5. Owner actions

Commit and merge `ci/safe-push` first, then this branch, with the commands in the report. Nothing to do on the server.

## 6. Scope

The rehearsal runner, its client and two documents. No app code, deploy script or workflow. `scripts/deploy_gate.py` is not on `main` yet (it is in `ci/safe-push`), so the runner asks GitHub for the live version itself.

No CI/CD job runs these two scripts, so none can fail because of them, and nothing here is copied to the server. On `main` as it is today every push deploys, including a push of this; with `ci/safe-push` merged, this change alone would not.

## 7. Follow-up

- Retire the one-time SQLite copy (`remote-deploy.sh`, the `import-sqlite` service, `backend/app/sqlite_import.py`). It needs the deploy scripts reinstalled on the server.
- Seen by reading, not run: after a failed first deploy on a new server, `.env` keeps the failed version's tag, although `setup-server.sh` says it stays empty.

## 8. Files changed

- New: this log.
- `scripts/test_production_stack.py`, `scripts/production_stack_client.py`, `deploy/README.md`, `docs/architecture/testing.md`.
