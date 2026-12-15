# Backend: Notes for Agents

FastAPI + synchronous SQLAlchemy on PostgreSQL 18 via psycopg 3 (Python 3.14 in CI, 3.12 minimum). Project-wide rules are in [../AGENTS.md](../AGENTS.md).

## Architecture Deep-Dives

- **Data, concurrency, `store.py`, sync protocol & migrations (`0001`–`0020`):** [../docs/architecture/backend-data-and-sync.md](../docs/architecture/backend-data-and-sync.md)
- **Database roles/RLS, accounts/email guard, limits, housekeeping, monitoring & test guide:** [../docs/architecture/backend-security-and-ops.md](../docs/architecture/backend-security-and-ops.md)
- **Server environment settings table:** [../docs/product/accounts-and-limits.md#server-settings-backendenv](../docs/product/accounts-and-limits.md#server-settings-backendenv)
- **Google Play purchases (setup, states, troubleshooting):** [../docs/operations/google-play-billing.md](../docs/operations/google-play-billing.md)

---

## Codebase Map

- `app/main.py`: FastAPI entrypoint (sets `sys.setswitchinterval(0.0005)` so heavy stats don't starve light requests; custom safe 422 `_refused` handler; lifespan housekeeping thread). Serves `/api/*`, `/mcp`, and `/.well-known/oauth-*`; `/api/docs` is dev-only (`HABITS_API_DOCS=false` in prod image).
- `app/routers/`: `auth.py`, `account.py`, `habits.py`, `journal.py`, `stats.py`, `sync.py`, `oauth.py`, `mcp_settings.py`, `plan.py` (`GET /api/plan`), `billing.py` (`GET /api/billing/account-tag`, `POST /api/billing/play/verify`, `/play/restore`, and Google's notifications at `/play/rtdn`).
- `app/mcp/`: Hosted stateless Streamable HTTP JSON-RPC 2.0 `/mcp` server (`auth.py`, `schemas.py`, `tools.py`, `server.py`) with 15 tools, live per-connection permissions, hard batch caps, append-only journal (`source_label`), and zero delete tools.
- `app/services/`:
  - `scoring.py` — scoring single source of truth (must stay identical to Android `scoring.dart` and web `habits.ts`; validated by `shared/scoring-cases.json`). Day view and score range both use `counts_on` and `day_totals`.
  - `store.py` — **the only layer that writes user data**; enforces identical business rules for REST and sync.
- `app/billing/` — Google Play purchases: `play.py` (the Play Developer API client over google-auth + stdlib HTTPS, Google's answers in this server's words, the notification token check), `service.py` (verify, bind to one account by HMAC account tag, acknowledge, refresh; never holds a lock while Google answers), `fake.py` (`FakePlayClient`: tests never call Google). The hourly re-check lives in `housekeeping.py`.
- `app/plans.py` — free/Pro plan engine: `effective_plan`, `usage`, `check_can_add` ("keep all, block adding", called by `store.py` under the account lock; no exceptions, not even for guests). Limits are `PLAN_LIMITS` in `app/config.py`, copied by hand to `../shared/plan-limits.json` (a test keeps them equal).
- `app/config.py`, `app/schemas.py`, `app/models.py`, `app/deps.py`, `app/db.py`, `app/db_roles.py`, `app/gate.py`.
- `app/security.py`, `app/passwords.py` (at least 8 characters, not the email address; no common-password list since 15 Dec 2026), `app/versions.py`, `app/limits.py`, `app/email_guard.py`, `app/mail.py`, `app/emails.py`.
- `app/housekeeping.py` (hourly purge job), `app/activity.py` (Recent activity & security emails).
- Monitoring: `app/logs.py`, `app/observe.py`, `app/errortracking.py`, `app/health.py`, `app/monitor.py`, `app/watchdog.py`.
- `app/sqlite_import.py`: One-time SQLite-to-PostgreSQL import (tracks completion in `ops.sqlite_import`, outside Alembic). Any new column added to PostgreSQL tables must be listed in `POSTGRES_ONLY` until legacy SQLite import is retired.
- `app/cli.py`: `.venv/Scripts/python -m app.cli create-user --email ... [--name ...] | set-password --email ... | housekeeping | grant-pro --email ... (--lifetime | --until YYYY-MM-DD | --remove) [--note ...]`. `grant-pro` needs the owner login (production command: [../docs/product/accounts-and-limits.md](../docs/product/accounts-and-limits.md#giving-pro-by-hand-grant-pro-t5)). Expects a migrated DB (never migrates), enforces password rules, and marks addresses confirmed.

---

## Packaging, Headers & Local Database

- **Packages (`uv` only):** `pyproject.toml` holds ranges, `uv.lock` holds exact hashes; `uv sync --locked` populates `.venv` (including dev tools) and fails on drift. Use `uv add <pkg>` (`--dev` for tests) or `uv lock --upgrade-package <pkg>`; never `pip`. `[tool.uv] package = false` (run from `backend/`). `.python-version` is `3.14`.
- **Docker image (`Dockerfile`):** Installs `uv.lock` with `--locked --no-dev`, removes `pip`, applies Debian security updates (`OS_UPDATES`), and sets `HABITS_API_DOCS=false`, `HABITS_LOG_FORMAT=json`, `HABITS_MAIL_PROVIDER=off`.
- **Required client headers:**
  - `X-Habits-Client: android/<version>` or `web/<version>` (`app/versions.py`). Test clients send `PHONE_APP` / `WEB_APP` (`tests/conftest.py`). Android login/signup/sessions without an `android/` header receive `426`.
  - `X-Requested-With: habits` required on all cookie-authenticated writes (CSRF guard, `app/security.py`).
- **Local PostgreSQL (`compose.dev.yml` + `devdb.py`):**
  - Runs on `127.0.0.1:23174` (volume `habits-dev_pgdata`, Docker Desktop required). `devdb.py` creates all production roles with passwords equal to role names and uses `C.UTF-8` builtin locale. Keep PG major/minor version identical to `deploy/postgres/Dockerfile`.
  - Standalone run: `.venv/Scripts/python devdb.py start`, then `.venv/Scripts/python -m uvicorn app.main:app --host 127.0.0.1 --port 8000` (`pnpm dev` in `frontends/browser` runs both automatically).
  - Never experiment on the local `habits` database (owner's dev data): use `devdb.temporary_database()` or `.venv/Scripts/python devdb.py temp -- <command>`.
  - Never edit, delete, or read `backend/data/` (legacy SQLite file) unless explicitly requested.
- **Backups:** Handled outside the API by WAL-G containers ([../docs/operations/backups-and-restore.md](../docs/operations/backups-and-restore.md)).

---

## Non-Negotiable Backend Invariants

1. **Account write locks:** Every write route uses `WriteAuthDep` (locking the `users` row before reading); `tests/test_concurrency.py` fails if a write route uses plain `AuthDep`. Exception: `/api/sync` locks inside `store.py` only when applying writes.
2. **Row-level security & column grants:** API logs in as `habits_app` (`act_as(db, user_id)` per transaction). Any new user table needs forced RLS, policies, explicit grants, `ondelete="CASCADE"`, and `EXPORTED_TABLES` coverage (`test_db_security.py` & `test_retention.py` enforce this). Any new column editable by the API needs `GRANT UPDATE (<col>) TO habits_app`, `store.blanked` + `housekeeping._BLANK` coverage, and `sqlite_import.POSTGRES_ONLY`.
3. **Expand-now, contract-later migrations:** The API never migrates itself. Every migration must keep the previous production release working cleanly on rollback.
4. **Protocol compatibility:** Add fields, never rename/remove them; omitted fields keep server values. Raise `min_android_version` / `min_web_version` in `app/config.py` if older apps cannot cope.
5. **No idle timer writes:** Nothing may write to PostgreSQL on a fast timer while idle (every commit finishes a WAL file within 60 s and ships to Backblaze).
6. **Zero secret leaks in logs/Sentry:** Never log emails, tokens, passwords, cookies, links, or user notes (`tests/test_logs.py` enforces this with planted secrets).

---

## Running Backend Verification

```powershell
cd backend
uv sync --locked
.venv\Scripts\python -m pytest                    # 592 tests on temp PG as habits_app
.venv\Scripts\python devdb.py check-migrations    # fails if models.py drifted from Alembic
```

- Every new route requires a cross-account case in `tests/test_two_accounts.py` (auto-discovered from `app.routes`).
- Regenerate `../shared/scoring-cases.json` only via `.venv/Scripts/python -m tests.scoring_cases` (never edit by hand), then re-run backend, web, and Flutter suites.
- Before releases touching schemas, run the 1,000-example Schemathesis fuzz run, `scripts/test_flood.py`, and `scripts/test_production_stack.py` ([../docs/architecture/testing.md](../docs/architecture/testing.md)).
