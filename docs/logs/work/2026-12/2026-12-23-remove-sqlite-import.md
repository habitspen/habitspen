# The one-time SQLite copy is removed

## 1. Branch, date and status

Branch `chore/remove-sqlite-import` (from `main` at `75ed744`), 23 December 2026. Done on this PC, not committed. The server needs the new deploy scripts before the next deploy goes through.

## 2. Owner decisions

No new product decision. Production has run on PostgreSQL since the move, so the copy from the old SQLite database is retired. The owner allowed the deletion of the two copy files and the edits to the deploy files and documents after auto mode had blocked them once.

## 3. What the app does now

Nothing changes for anyone using the apps or the website.

- A deploy no longer looks for the old database file, and no longer has a step that stops the running version to copy it.
- The deploy's safety check no longer lets a new compose file read the server's old `data/` folder.
- A new server is set up without that folder.
- No data file was read or deleted, here or on a server. The old folder on the server and the copy's bookkeeping table (`ops.sqlite_import`) in the database stay as they are; nothing uses them.

## 4. What was checked

| Run | Result |
|---|---|
| Server tests | 532 passed (8 fewer: the copy's own tests) |
| Database layout check (`devdb.py check-migrations`) | No difference |
| Production rehearsal, from the live version `10d8a15` | 106 of 106 passed, 15.4 min. It included: a deploy before the new scripts are installed stops and changes nothing; after installing them this version takes over; a failed deploy goes back to the live version. |
| `shellcheck` on `remote-deploy.sh` and `setup-server.sh` | Clean |
| `compose-policy.py` on the new compose file, then with a `data/` mount added | Allowed, then refused |

**Not run:** web, phone, live sync, older-app and browser tests (nothing they test changed), the vulnerability scan (no dependency changed), `actionlint` (no workflow change).

**Not proven:** the rehearsal's server is new and has no old `data/habits.db`; the real one may still have it. The new scripts never look for it.

## 5. Owner actions

The next push deploys only after the new scripts are on the server. Do this after committing and merging, and before pushing. From PowerShell at the repository root (put in your own user and server):

```powershell
scp deploy/deploy-install.sh deploy/habits-deploy deploy/remote-deploy.sh deploy/compose-policy.py deploy/backups.sh deploy/habits-switch-slot YOUR_USER@YOUR_SERVER:~/
```

```powershell
ssh YOUR_USER@YOUR_SERVER
```

Then, on the server:

```bash
sudo bash deploy-install.sh
```

If you log in as a different user from the one GitHub deploys as, add `--user <deploy user>`. The site keeps running unchanged during this. `setup-server.sh` and the nginx files don't need to be run or copied.

If you push first, the deploy job goes red with "the deploy scripts on the server are not the ones this version needs" and the site keeps its old version; install, then re-run the job.

## 6. Scope

Removed: `backend/app/sqlite_import.py`, its tests, the `import-sqlite` service, the copy steps in `remote-deploy.sh`, `data/` in `compose-policy.py` and `setup-server.sh`. Comments and documents that described the copy were updated. Old database migrations keep their historical notes, and so does the code that still tidies old values (very large positions, a habit's single routine).

No app version change, no database migration.

CI/CD on the next push: *Server tests* runs 8 tests fewer, *Build and scan the server images* builds the server image without the copy, and *Deploy to the server* stops until the scripts are installed (above).

## 7. Follow-up

- `~/habit-tracker/data/` on the server still holds the accounts as they were before the move. It was kept as a fallback, removable from mid-December 2026. Deleting it is the owner's call.
- `remote-deploy.sh` points to a "Moving to PostgreSQL" section of `deploy/README.md` that isn't in this repository (seen by reading).
- The comment at the top of `deploy-install.sh` says four files; there are five (seen by reading).

## 8. Files changed

- New: this log.
- Deleted: `backend/app/sqlite_import.py`, `backend/tests/test_sqlite_import.py`.
- `deploy/remote-deploy.sh`, `deploy/docker-compose.yml`, `deploy/compose-policy.py`, `deploy/setup-server.sh`, `deploy/README.md`.
- `backend/app/config.py`, `db.py`, `db_roles.py`, `housekeeping.py`, `models.py` (comments only).
- `AGENTS.md`, `backend/AGENTS.md`, `docs/architecture/backend-overview-for-learning.md`, `docs/architecture/backend-security-and-ops.md`, `docs/architecture/testing.md`, `docs/plans/today-polish-and-groups/README.md`.
