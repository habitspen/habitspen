# Backend Architecture: Security, Accounts, Limits, Ops & Tests

Deep technical reference for PostgreSQL roles & RLS, account routes, email anti-abuse, rate limits, housekeeping, monitoring/watchdog, and the backend test suite.

For concurrency, `store.py`, sync protocol, and migrations, see [backend-data-and-sync.md](backend-data-and-sync.md).

---

## Database Security (Roles & RLS)

Implemented in `app/db_roles.py`, migration `0006`, and `app/gate.py`. Identical across production, local dev, tests, and CI.

- **Six roles (`python -m app.db_roles` runs before Alembic on deploy/dev):**
  - `habits` (superuser): bootstraps roles and performs restores only.
  - `habits_owner`: owns database and tables (`BYPASSRLS`), runs Alembic migrations (`alembic/env.py` rejects any other login). Never used by the API.
  - `habits_app`: API login (`HABITS_DATABASE_URL`). Owns nothing, cannot create objects or temp tables, column/table-level grants only, `statement_timeout=10s`, `idle_in_transaction_session_timeout=30s`, max **40 connections** (`APP_CONNECTIONS`).
  - `habits_housekeeping`: sees only deletion markers and expired leftovers; cannot read live content, emails, password hashes, or tokens.
  - `habits_watchdog`: reads `monitor_counts`, `process_starts` (read/add), `alerts`/`watchdog` (read/write), and housekeeping's two timestamp columns. Zero account data; max 5 connections, 10 s timeout.
  - `habits_backup`: `pg_read_all_data`, `BYPASSRLS`, `pg_read_all_settings`, `EXECUTE` on PG backup functions, `MAINTAIN` for restore-check locks. Changes nothing.
- **Per-transaction account scoping (`db.act_as(db, user_id)`):** Sets `habits.user_id` with `set_config(..., true)` (transaction-local so pooled connections never leak identity). A SQLAlchemy session event (`db._name_the_account`) re-applies it (or clears it to nobody) on every transaction within a request. Policies call inlinable SQL function `habits_user_id()`: unset/empty → `NULL` (zero rows); invalid → error.
- **Who may call `act_as`:** `deps.get_auth` (valid session token), `auth.login` (after password match), link routes (valid secret), signup (new `nextval` ID or replaced unconfirmed row), resend/forgot/delete-request (only to insert a link emailed to that address), and CLI.
- **Forced RLS:** Enabled and `FORCE`d on all 13 account tables: `users`, `sessions`, `email_links`, `categories`, `habits`, `entries`, `day_notes`, `journals`, `journal_entries`, `journal_prompts`, `mcp_connections`, `oauth_codes`, `activity`. Writing another user's row raises `42501` (`500`). Column privileges forbid the API from altering `user_id`, keys, `habits.kind`, `journals.is_main`, `purged_rev`, or the three retired legacy columns left on `users` until dropped in a later release (`alembic/env.py` `RETIRED_COLUMNS`; `INSERT` on `users` is column-level), or hard-deleting synced rows (account deletion cascades as owner). `rate_limits`, `oauth_clients`, and `deleted_account_sessions` hold shared/hashed state without RLS; `database_identity` is read-only for API; `housekeeping` and `alembic_version` are unreachable to API.
- **Pre-sign-in `gate` schema (`app/gate.py`):** Nine `SECURITY DEFINER` functions owned by `habits_owner` with fixed `search_path`, callable only by `habits_app`: `session_account(hash)`, `link_account(hash)`, `sign_in_account(email, address)`, `account_for_email(email)`, `remove_unconfirmed(email)`, `record_failed_sign_in(account, at, address, device, platform)`, `mcp_token_account(hash)`, `mcp_refresh_account(hash)`, and `oauth_code_account(hash)`. Each looks up one exact key and returns minimal fields.
- **Checklist for any new user-data table:** (1) `ondelete="CASCADE"` FK to `users`, (2) entry in `EXPORTED_TABLES` (`routers/stats.py`), (3) `ENABLE` + `FORCE ROW LEVEL SECURITY` + `habits_app` policy + minimal column/table grants (and housekeeping grants if cleaned), (4) index leading with `user_id`, (5) update `tests/test_db_security.py` allowlist and `tests/test_retention.py`.
- **Performance & threat model:** Planner turns `user_id = habits_user_id()` into index scans (`test_indexes_serve_the_policies` verifies with seq scans disabled); overhead is ~5% on full 270k-row stats reads and <1.2 ms elsewhere. *Caveat:* RLS defends against missing `WHERE user_id` bugs, not arbitrary SQL execution (SQLi as `habits_app` could call `set_config`). Remember PG `GRANT` by a non-grantor emits only a WARNING, not an error.

---

## Accounts, Reset Codes & Email Guard (`account.py`, `email_guard.py`)

- **Privacy vs. direct signup feedback:** `verify/resend`, `password/forgot`, `delete/request`, and taken-email `change-email` return identical status/text whether or not an account exists. `POST /api/auth/signup` returns `409 email_taken` directly for confirmed accounts with zero email sent (still counting per-IP signup limits); unconfirmed accounts are replaced. Unverified login with the right password returns `403 email_unverified`.
- **Links & 6-digit reset codes:**
  - Links use 256-bit `security.new_session_token()`, stored only as SHA-256 (`EmailLink`), placed after `#` in URLs. `links/check` inspects without consuming; used confirmation links keep answering `"confirmed"` until expiry (mail scanner resilience).
  - Reset codes (`purpose="reset_code"`, `password/forgot` & `"This wasn't me"`) hash `(reset-code, user_id, created_at, code)` so **codes are never looked up by hash alone** (only 1M possibilities). `password/code` counts every attempt first (`limits.RESET_CODE_TRIES`, committed before lookup) regardless of account existence: wrong → `400 code_wrong` with tries left; 5th wrong invalidates code; subsequent tries → `410 code_gone`; valid code swaps for a 30-min `reset` secret (`ResetCodeOut`) so weak passwords can be retried.
- **Locks & passwords:** Public routes acquire the account lock after identifying the account (`_find_link`); signup and email change take an advisory lock on email (`_lock_email`). `app/passwords.py` checks length ≥8 and not email/local part (`422 weak_password`, checked *before* counting a change-password guess); the common-password list was removed on 15 Dec 2026.
- **Deletion (`delete_account`):** Deleting `users` cascades all child tables. Live session token hashes move to `deleted_account_sessions` (90 days) so `deps.get_auth` returns `401 account_deleted` and Android wipes locally. Structured refusals use `errors.Refused` (`{"detail", "code"}`).
- **Email anti-abuse (`app/email_guard.py`):**
  - *Daily UTC budget:* `mail.send` records `rate_limits` counts + `monitor` counters (`emails_sent`/`emails_signup`/`emails_failed`). `check_budget` refuses all callers equally when full (`SIGNUP_PURPOSES`: 60/day; total: 100/day; security notices about completed actions & owner alerts exempt).
  - *No names to unconfirmed addresses:* `emails.verify` & `emails.email_change` greet with `"Hi,"`; reset/deletion use `_name(user)` (blank while unconfirmed).
  - *`"I didn't sign up"` (`POST /auth/verify/refuse`):* Deletes unconfirmed account, blocks sign-up/email-change to that inbox for 30 days (`403` with date), and records a report against `email_links.requested_from` (hashed IP / IPv6 `/64`). Two reports from distinct inboxes within 24 h block that IP from email-request routes (`429` with date) for `1 → 4 → 8 → 30` days (90-day decay; self-reports ignored).
- **Mail delivery (`app/mail.py`, `app/emails.py`):** Rendered in white Habits Pen HTML + plain text. Providers: `folder` (`.eml` files in `HABITS_MAIL_FOLDER`; tests read via `conftest.sent()`), `smtp` (production Resend), `off` (`503 mail_off`, reported by `GET /auth/features`). Sent in FastAPI background tasks; never log addresses or links.

---

## Recent Activity & Security Emails (`app/activity.py`)

- Stored in `activity` (90 days, in JSON export), served via `GET /auth/activity?offset=&limit=` newest-first (`title` rendered directly by both apps).
- **Kinds (`models.ACTIVITY_KINDS`):** sign-ins (`detail="new"` for unknown device), failed sign-ins (via `gate.record_failed_sign_in`, grouped per IP within 1 h; called for unknown emails too for timing parity), password changes (`settings`/`reset`), reset requests, email-change requests (without target email), email changes (with new email), sign-outs (including housekeeping's device-limit trim, inserted as `habits_housekeeping`), exports (`json`/`csv`), imports (`merge`/`replace`; one row, written when it is saved), deletion requests, and MCP events (`mcp_connected`, `mcp_key_created`, `mcp_permissions_changed`, `mcp_revoked`). New kinds require updating DB `CHECK`, `ACTIVITY_KINDS`, `title()`, and both apps' `activity.{ts,dart}` icons.
- **New devices & `"This wasn't me"`:** Tracks `device_key` (SHA-256 of Android `device_id`, web `habits_device` cookie, or name+platform). Emails on new device only when `users.sign_in_emails` is enabled (off by default; never on very first sign-in). Security emails (new device, password change, old-email change) include 7-day `not_me` link (`POST /auth/not-me`: revokes all sessions, consumes open links, restores old email if free, forgets known devices, emails fresh 6-digit reset code).

---

## Limits, Heavy Work & Housekeeping (`limits.py`, `housekeeping.py`)

- **Rate limits (`app/limits.py`, UNLOGGED `rate_limits` table):**
  - Sign-in delays (5 s → 15 min): IP (`SIGN_IN_ADDRESS` = 8, not cleared on success), IP+email (`5`), unknown-IP account (`SIGN_IN_ACCOUNT` = 10). Counted *before* password check, refunded on success.
  - Password check (`PASSWORD_CHECK`): 3 free (shared by change-password, change-email, delete-account).
  - Account routes: `SIGN_UP_ADDRESS` (4), `EMAIL_REQUESTS` (5), `EMAILS_TO` (1 free then 1m→1h; silent update on unconfirmed re-signup within cooldown; cleared on verify/delete), `LINK_TRIES` (20, refunded on success), plus daily/monthly caps (`SIGN_UPS_PER_DAY=8`, `RESENDS_PER_DAY=20`, `EMAILS_TO_PER_DAY=8`, `EMAIL_CHANGES_PER_DAY=8`/`_PER_MONTH=32`).
  - Per-account ceilings: `1,200/min`, `300/min` on `HEAVY_PATHS`, `20 s/min` compute budget. Every `429` includes `Retry-After` and user-facing `detail`.
- **Heavy work & concurrency:** Stats/exports serialize 1 per worker (`heavy_turn`, `503 busy` beyond short queue), read via `yield_per` in one `REPEATABLE READ` snapshot, close DB transaction, then compute (cached per `(account, rev, params)`). JSON export streams byte-identically to `json.dumps(..., indent=2, ensure_ascii=False)`. Argon2 checks serialize 1 per worker (`64 MB` each). `sys.setswitchinterval(0.0005)` in `main.py` prevents CPU-heavy stats from starving light requests.
- **Imports have a turn of their own, one on the whole server** (`import_jobs.py`; how they run: [backend-data-and-sync.md](backend-data-and-sync.md)). Statistics and exports don't wait for it. At most 10 files wait (`WAITING_AT_MOST`, 160 MB of disk), one unfinished import per account; others get `503 busy` or `409` (`code: "import_running"`). **A file is only read as JSON once it is the import's turn:** taken apart, a 16 MB file is 100–200 MB, and five sent at once used to fill the container. So the route takes the bytes, and `openapi_extra` describes the body. On its way into the database a file is in memory more than once, so each process stores one at a time (`_storing`); side by side, five reached the 768 MB limit. An import slows the statistics of its own process, whose line is 12 instead of 6 meanwhile (`stats.beside_an_import`); a line of 12 at all times only made a crowded server slower. The import's `message` can name a habit, so it is never logged; an unexpected error is logged with its kind and the lines of our own code, never its text.
- **Timeouts & `FORWARDED_ALLOW_IPS`:** Statement timeout 10 s, idle tx 30 s (cancelled statement or pool limit → `503`). Migrations/import/housekeeping lift limits via `db.no_time_limits`. Trust `X-Forwarded-For` only from Docker gateway (`FORWARDED_ALLOW_IPS`, never `*`).
- **Housekeeping (`app/housekeeping.py`):** Daemon thread per worker (starts 1–3 min, polls every 5 min, runs hourly under session advisory lock `LOCK` as `habits_housekeeping` with no idle pool). Blanks legacy deleted markers, purges markers >90 d under account locks (updating `users.purged_rev`), ended sessions >30 d, used/expired links, expired rate limits, unconfirmed accounts >7 d, deleted-account session hashes >90 d, activity >90 d, monitor counts >2 d, process starts >30 d. Then **device-limit trim** (`trim_devices`): one read finds accounts with more live sessions than `settings.max_devices` (default `16`, catching a lowered cap on a self-hosted instance); each gets a locked transaction that sets `revoked_at` on the least recently used surplus sessions and inserts one `signed_out` activity row ("Signed out N devices: up to M signed-in devices are allowed"; no device names, which housekeeping can't read). Nothing is written when no account is over (idle-DB WAL rule). Its session/activity grants: `SELECT (created_at)` + `UPDATE (revoked_at)` on `sessions` under policy `housekeeping_sign_out` (live → revoked only), `INSERT (user_id, at, kind, detail)` on `activity` under policy `housekeeping_signed_out` (kind `signed_out` only). Uses `synchronize_session=False` on blind deletes; logs counts only. Finished imports go after 7 days (`IMPORTS_KEPT_DAYS`), and any file whose import is over at once (none should be left).

---

## Monitoring, Scrubbing & Watchdog

- **Logs (`logs.py`):** JSON in prod (`uvicorn-log.json`), text locally. Every line carries `request_id` (from nginx `X-Request-ID`). `scrub()` redacts emails, tokens, `password=`/`token=`/`private_key=`, Bearer/cookies, prefixed MCP/OAuth secrets (`hp_pat_*`, `hp_mcp_*`, `hp_mrf_*`, `hp_oc_*`), `/tokens/` URL path segments, PEM private keys, JWTs, long base64 blobs, `#` link fragments, and PG row details; engines set `hide_parameters=True`.
- **Request middleware (`observe.py`, pure ASGI so streaming works):** Sets `Cache-Control: no-store` on every response without one (incl. crashes), attaches `request_id` header & error body field, logs 1 line per request (skipping `/api/health*`), records metrics, and turns unhandled exceptions into `500 "Something went wrong on the server. Reference: <8 chars>."` + Sentry report.
- **Sentry (`errortracking.py`):** Active when `HABITS_SENTRY_DSN` is set; all PII/locals/bodies/tracing disabled; `scrub_event` strips query strings and secrets; tags `part` and `request_id`.
- **Counts, Health & Watchdog (`monitor.py`, `health.py`, `watchdog.py`):**
  - Workers flush aggregate counts to UNLOGGED `monitor_counts` every `monitor_flush_seconds` (10 s; `0` in tests) and record starts in `process_starts` using supervisor start time (`/proc/1/stat` field 22) so multi-worker API counts as one start.
  - `/api/health/details` returns `404` if `X-Forwarded-For`/`X-Real-IP` is present, `503` if DB fails.
  - Watchdog (`python -m app.watchdog run|once|test`) runs every minute as `habits_watchdog`: requires 3 consecutive failures for DB/API/web (ignores deploy restarts), checks 5xx spikes, failed sign-ins, daily email budgets/failures, disk (`shutil.disk_usage(HABITS_STATUS_DIR)`), backup/restore JSON files, housekeeping lag, and restart loops. Uses hysteresis, persists open alerts in `alerts` (retried on send failure), sends Discord webhook (with custom `USER_AGENT` so Cloudflare/Discord doesn't `403` error 1010; never suggest Telegram) and email.
  - **Idle-DB WAL rule:** Never write on a fast timer when idle — every commit forces a WAL archive to Backblaze within 60 s. Health probes aren't counted (`QUIET_PATHS`); watchdog saves its timestamp only every 10 min (`SAVE_EVERY_MS`) or on alert state change (tested by `test_production_stack.py` step 5b). Note: column-level `SELECT` without `id` requires `LIMIT 1` rather than `WHERE id = 1`.

---

## Backend Test Suite Guide (`backend/tests/`)

639 tests using temporary PostgreSQL databases (auto-dropped; orphaned >6 h auto-cleaned). Tests run the app as `habits_app` / `habits_housekeeping` and use `conftest.OwnerSession` for setup/inspection (`conftest.without_id` strips `request_id` for exact error comparisons; `_clean` resets monitoring/rate-limit/cache state per test).

- `test_db_security.py`: raw SQL isolation without `WHERE user_id`, unset account → 0 rows, transaction scoping, role privileges, forced RLS on all user tables, `gate` functions, housekeeping/backup boundaries, policy index scans.
- `test_two_accounts.py`: auto-discovers every route in `app.routes` and verifies Account B cannot touch Account A's IDs.
- `test_scoring_cases.py`: validates `scoring.py` and API endpoints against `../shared/scoring-cases.json` + duplicate-date schedule dedup.
- `test_sync_rules.py` & `test_validation.py`: unified REST/sync rules, partial rejection, missing fields, paging, restore IDs, `426` versions, input ranges, `CANT_WRITE_BACK` surrogates/`NaN`.
- `test_retention.py`: immediate blanking, habit log deletion, housekeeping job, behind-the-purge fresh start & `known`, full DB text scan for leaked deleted text, migration `0005`, export completeness & CSV formula neutralization.
- `test_accounts.py` & `test_email_guard.py`: all account/reset-code/link flows, privacy parity, daily budgets, `"I didn't sign up"`, 2-reporter IP blocks, watchdog email alerts.
- `test_activity.py`, `test_logs.py`, `test_monitoring.py`: Recent activity, `"This wasn't me"`, planted-secret log/Sentry redaction, `Cache-Control: no-store`, `/api/health/details`, watchdog hysteresis & fake Discord/SMTP delivery (tests override disk threshold if PC disk >80%).
- `test_limits.py`: all rate limits and account limits using controllable `Clock` & `setting` helper (plus `test_auth.py` for the 16-device trim, `test_journals.py` for the 32-journal cap, `test_import.py` for atomic merge/replace imports and what goes on beside one, `test_import_background.py` for processes killed halfway, Cancel, resends and older apps, `test_import_same.py` for the same result as row by row, and `test_retention.py` for migration `0022`).
- `test_mcp_*.py`: MCP authentication, guardrails, live permissions, and Streamable HTTP protocol.
- `test_concurrency.py`: real multi-threaded sync/upsert tests verifying cursor ordering, account locks, and `ON CONFLICT`.
- `test_random_input.py` & `test_api_docs.py`: Schemathesis fuzzing against in-process `app.openapi()`, and `/api/docs` hidden when `HABITS_API_DOCS=false`.
