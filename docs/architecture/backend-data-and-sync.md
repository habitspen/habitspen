# Backend Architecture: Data, Sync & Migrations

Deep technical reference for PostgreSQL concurrency, `app/services/store.py`, sync protocol & app versions, and Alembic migrations (`0001`–`0020`).

For roles/RLS, accounts, email guard, limits, housekeeping, and monitoring, see [backend-security-and-ops.md](backend-security-and-ops.md).

---

## PostgreSQL Concurrency & Validation Rules

- **Per-account write lock (`WriteAuthDep`):** Every write route uses `WriteAuthDep` (`app/deps.py`), locking the account's `users` row before reading anything; `store.apply_*` acquire it too. Writes for one account serialize cleanly. `tests/test_concurrency.py` fails if any write route uses plain `AuthDep`. Exception: `/api/sync` locks in `store.py` only when applying writes.
- **Sync revision counter (`users.rev`):** Incremented under the account lock so revisions commit strictly in order. Sync pulls read the new cursor **before** reading changed rows (see `services/store.py` & `routers/sync.py`). Reversing either order causes phones to miss changes permanently.
- **Upserts (`store._save`):** Single `INSERT ... ON CONFLICT` per row: updates only rows owned by the account when incoming `updated_at` is newer. Inserts for rows not yet held use `DO NOTHING` (so colliding with another account's UUID writes nothing and returns `"not found"` — PostgreSQL rejects `DO UPDATE` hitting an RLS-hidden row even if `WHERE` skips it). Never do "check if exists, then insert".
- **Read-only snapshots:** `GET` routes run in a single `REPEATABLE READ` snapshot and must never write (writes inside repeatable-read snapshots fail on serialization conflicts).
- **URL UUID validation:** Checked via `schemas.is_uuid` before querying PostgreSQL; non-lowercase-UUIDs return `404` instead of a Postgres cast `500`.
- **NUL-byte protection:** PostgreSQL rejects `\x00` in text. Free-text fields use `Storable` (`app/schemas.py`), answering `422`.
- **Schedule deduplication & compaction:** `HabitIn` sorts schedule segments by start date and keeps only the segment listed last for any duplicate date (owner choice, Prompt 10 / P14) so all three scoring copies agree. `scoring.compact_schedule()` compacts schedules past 60 segments.
- **Input bounds (`app/schemas.py`):** Days `2000-01-01`..`2100-12-31` (`Day`, written `Annotated[Day, Query(...)]` on query params because `= Query()` drops validation), positions `0..100,000`, `updated_at` from 2020 to +1 year from server clock, sync cursor ≤ `2^53 - 1`, bounded list lengths. Response models stay lenient so legacy rows never break reads.
- **Safe 422 echoes (`_refused` in `app/main.py`):** Python's JSON parser accepts unpaired surrogates (`\ud800`) and `NaN`/`Infinity`/`1e400`, which FastAPI's default 422 echo turns into a `500`. `_refused` safely escapes them; `tests/test_validation.py` (`CANT_WRITE_BACK`) verifies every route. Keep any new error handler that echoes input equally safe.
- **Sorting & column types:** Secondary name tie-break ordering is case-insensitive (`func.lower(name), name`, updated in Bug-Fix Prompt 01) while columns retain `"C"` collation. Native `UUID` IDs (read as strings), `JSONB` schedules/lists, millisecond `BIGINT` timestamps, `BIGINT` positions.

---

## Saving & Business Rules (`app/services/store.py`)

- **Single write layer:** Both REST and sync pass through `store.py` and obey identical rules: no day >1 day past server UTC date, habit `kind` never changes, check/avoid values `0` or `100` only, entries belong to a habit of the same account, habits only reference live own routines (otherwise detached). Deletions bypass day/value checks. Merged rows are re-validated against full `*In` schemas before hitting DB `CHECK` constraints.
- **Rejections:** Broken rules raise `store.Rejected(reason, message)`. REST maps `not_found`/`unknown_habit` to `404` and others to `422`; sync records per-row rejections. Another account's ID always answers `"not found"` (never `"already exists"`); creating with your own existing ID returns `409`.
- **Missing fields:** Updates preserve server values for omitted fields; new records require essential fields (`missing_fields`) and fill defaults. Explicit `null` clears optional fields (e.g. reminder, routine). Legacy SQLite positions outside `0..100,000` have no `CHECK` constraint and normalize on next edit.
- **Deletion blanking:** `store.blanked` immediately wipes all user content on deletion (setting `icon=""`, `end_time=None`, `category_ids=[]`, defaults for routine reminder fields, `title=""`, `journal_id=None` on deleted journal entries), keeping only primary key, `deleted=true`, `updated_at`, `rev`, and a habit's `kind`/`start_date`. Deleting a habit blanks and deletes its whole live log (`_delete_log`); later entries for a deleted habit save deleted. Deleting a journal (`_delete_journal_entries`) soft-deletes and blanks all its live entries in the same transaction under the account lock; the main journal cannot be deleted. Deleting a routine (`uncategorise_habits`, called on both REST and synced routine deletes) removes it from `category_id` and `category_ids` across all live habits, shifting `category_id` to the first remaining routine or `None`. Sync returns blanked deletions to clients so older phones wipe local text too. Newest timestamp still revives a deleted record (requiring explicit `deleted: false`), without its old log. **Any new user-content field must be added to `store.blanked`, `housekeeping._BLANK`, and `tests/test_retention.py`.**
- **Icons, vibrations, colours & multi-routines:**
  - `habits.icon`: `""` (auto) or one of 24 `models.HABIT_ICONS` (`ck_habits_icon`, `schemas.HabitIcon`).
  - `categories.vibration`: one of 5 `models.ROUTINE_VIBRATIONS` (`none`, `heartbeat`, `pulse`, `long_wave`, `rapid`).
  - `schemas.Color`: strict 24-value allowlist (`schemas.COLORS`: 9 Habits Pen palette keys + 15 legacy aliases).
  - `habits.category_ids`: ordered, deduplicated JSONB array of live own routine UUIDs; `category_id` always mirrors `category_ids[0]` (or `None`). `POST`/`PATCH /api/categories` accept optional `habit_ids` to update membership atomically under the account lock.
  - **Older-phone merge rule (`store._resolve_categories`):** When a client omits `category_ids` and sends only `category_id` on an existing habit: (a) unchanged `category_id` preserves all `category_ids`; (b) changed `category_id` replaces only `category_ids[0]` while keeping extra routines (deduplicated); (c) `null` removes only the old front routine and shifts `category_id` to the next remaining one. Explicit `category_ids` is authoritative.
- **Plan limits (`app/plans.py`, prompt 02):** Before `_quota`, `store._plan_allows` calls `plans.check_can_add` under the account lock, but only when a row would **add** to a count: a new or revived routine, journal or active habit, an un-archived habit, or a live journal entry landing on a day it wasn't counted on (new, revived, or moved to another day; counted per day across all journals). Edits, ticks, archives, deletes and same-day moves between journals never consult the plan. Refusal is `PlanLimitError` (a `Rejected` with `reason = "plan_limit"` plus `limit` and `kind`), answered `403` by REST. Hard ceilings (`_quota`) still apply after it on every plan. There are no exceptions. Journals have their own stored-rows allowance (`store.JOURNALS_STORED` = 100, deleted markers included) instead of 3 × 8.
- **`known` rows (Android `1.3.0+`):** Marks rows the server previously held. If missing on the server, the row was deleted and purged, so the store rejects with `purged` (`"It was deleted on another device"`) instead of recreating it (same reply for another account's ID).

---

## Sync Protocol & App Versions

**Compatibility rule:** Every API and sync change must keep working for all versions `>= min_android_version` / `min_web_version` (`app/config.py`). Only add fields; never rename or drop them. If older apps cannot safely cope, raise the minimum version in the same change so they receive `426 Update required`.

- **`POST /api/sync` (`app/routers/sync.py`):**
  - Uploads capped at `500` rows (`MAX_UPLOAD_ROWS` in `app/schemas.py`), deduplicating stale rows by primary key. Sync table order: `categories`, `habits`, `entries`, `day_notes`, `journals`, `journal_prompts`, `journal_entries`. Invalid rows return in `rejected` (`table`, `index`, `reason`, `message`, server row or `null`) while valid rows commit.
  - Downloads paginate at `1,000` rows (`DOWNLOAD_PAGE_ROWS`), ending cleanly at the 1,000th revision after the cursor (`more: true` triggers next page).
  - Every reply carries `plan` (`{plan, source, pro_until, limits, usage}`, the same as `GET /api/plan`); a row refused by the plan comes back in `rejected` with `reason: "plan_limit"`, the readable sentence as `message`, and extra `limit` / `kind` fields (older apps ignore them and show `message`).
  - **Guests (`T8`, changed 7 Dec 2026):** no sync exception. A guest's data goes only to a brand-new account (sign-up with optional `main_journal_id`, see `store.start_main_journal`) and already fits the free plan, so its first upload is an ordinary sync. Unknown request fields (such as the withdrawn draft `guest_merge`) are ignored. The optional request field `today` (the phone's date) makes the reply's `plan.usage.journal_entries_per_day` count that day.
- **Restore detection (`database: {id, after_restore}`):** Stored in one-row table `database_identity`. `deploy/postgres/habits-backup.sh` (`restore_into`) rotates `id` after every restore with `after_restore` set to `resend` (restored to latest) or `discard` (restored to earlier timestamp).
- **Behind the purge:** Housekeeping records the newest purged revision in `users.purged_rev`. A sync with `0 < cursor < purged_rev` receives `restart: "purged"` with nothing saved or returned (checked before writes and again after reads), triggering a fresh start on Android. Clients below `RESTART_ANDROID_VERSION` (`1.3.0`) receive `426`.
- **App version enforcement (`app/versions.py`):** Returns `426` with `{"detail", "code": "app_outdated", "platform", "min_version"}`. Currently **`min_android_version = "3.0.0"`** and **`min_web_version = "1.4.0"`** (raised in Plans Prompt 08 / `T12`: the first versions that know plans, multiple journals and, on Android, guest mode; before that `1.7.0` from Bug-Fix Prompt 02 / D7, and `1.1.0`). Test clients and the `scripts/` runners send `android/3.0.0+15` and `web/1.4.0`. Both `POST /api/auth/login` and `POST /api/auth/signup` enforce `versions.check`; Android login/sessions missing or spoofing `X-Habits-Client: android/<version>` receive `426`.

---

## Changing Tables & Migration History

- **Workflow:** Edit `app/models.py` → `.venv/Scripts/python devdb.py new-migration "what changed"` → review `alembic/versions/` → verify with `.venv/Scripts/python devdb.py check-migrations`.
- **Separate execution:** The API never runs migrations. Production runs a one-off `migrate` container (`python -m app.db_roles` as superuser, then `alembic upgrade head` as `habits_owner`, guarded by an Alembic advisory lock in `alembic/env.py`); locally `devdb.py` does the same.
- **Expand now, contract in a later release:** Because a failed deploy rolls back to the previous image running against the upgraded tables, migrations may add tables, nullable columns, columns with server defaults, and indexes, but must **never** drop/rename in-use columns or add constraints the previous release violates. Test risky migrations with `scripts/test_production_stack.py`.

### Migration Reference (`backend/alembic/versions/`)

| Revision | Summary & Security / Compatibility Notes |
|---|---|
| `0001_postgresql_baseline` | Fresh PostgreSQL baseline (UUIDs, JSONB schedules, BIGINT timestamps/positions; legacy SQLite migrations removed). |
| `0002_sync_rules` | `CHECK` constraints (`NOT VALID` first, then validated) matching `schemas.py` + `database_identity` table. |
| `0003_rate_limits` | UNLOGGED `rate_limits` table shared across API workers. |
| `0004_accounts` | `users.email_verified` (default `true` for pre-existing/CLI rows), `email_links`, `deleted_account_sessions`. |
| `0005_data_retention` | `users.purged_rev`, `housekeeping` bookkeeping row, relaxed deleted-row name `CHECK`s, blanks pre-existing deleted rows under account lock. |
| `0006_database_security` | Forced RLS on account tables, `habits_user_id()`, per-column/table grants for `habits_app`/`habits_housekeeping`/`habits_backup`, `gate` SECURITY DEFINER functions (requires `app.db_roles` first). |
| `0007_monitoring_activity` | `activity` (forced RLS), `gate.record_failed_sign_in`, UNLOGGED `monitor_counts`, `process_starts`, `alerts`, `watchdog`, `not_me` link purpose, `habits_watchdog` grants. |
| `0008_email_abuse` | `email_links.requested_from` (hashed requester IP for `"I didn't sign up"` IP blocking). |
| `0009_collection_start_time` | `categories.start_time` (`"HH:MM"` or null), `GRANT UPDATE (start_time)` to `habits_app`, deletion blanking. |
| `0010_reset_codes_sign_in_emails` | `reset_code` link purpose + `users.sign_in_emails` (default `false`) + `GRANT UPDATE (sign_in_emails)`. |
| `0011_habit_tile_size` | `habits.tile_size` (`compact`\|`wide`, default `compact`) + `GRANT UPDATE (tile_size)` + `POSTGRES_ONLY`. |
| `0012_habit_icons_multi_routines` | `habits.icon`, `habits.category_ids` (backfilled from `category_id`), `GRANT UPDATE`, `POSTGRES_ONLY`, plus one-time per-account locked recolour of live `gray` routines → `orange`. |
| `0013_routine_reminders` | `categories.weekdays` (default `127`, `0..127`), `sound` (`chime`), `vibration` (`pulse`), `GRANT UPDATE`, `POSTGRES_ONLY`, blanked on delete. |
| `0014_icons_vibration_colors` | Expands `ck_habits_icon` (14 → 24 `HABIT_ICONS`) and `ck_categories_vibration` (4 → 5 adding `'none'`); safe downgrade, unchanged RLS/grants. Shipped alongside strict 24-value `schemas.Color`, exact `is_perfect`, schedule compaction, 10-col CSV + `\n` escape, and redesigned Habits Pen HTML emails. |
| `0015_journal_entries_and_prompts` | Adds `journal_entries` & `journal_prompts` (forced RLS, `habits_app`/`habits_housekeeping` grants, `POSTGRES_ONLY`), additive `POST /api/sync` tables, `habit_id`/`category_id` unlink on delete, and `/api/stats/mood`. |
| `0016_mcp_connections_and_oauth` | Adds `mcp_connections`, `oauth_clients`, `oauth_codes`, expands `ck_activity_kind` with 4 MCP kinds, forced RLS + grants, and 3 `gate` SECURITY DEFINER token/code lookup functions. |
| `0017_journals` | Adds `journals` (forced RLS, `habits_app`/`habits_housekeeping` grants, partial unique main-journal index) and nullable `journal_entries.journal_id`, backfilling one main journal (`"Journal"`, `orange`) per existing account and linking live entries. |
| `0018_plans` | `users.pro_lifetime` (default `false`), `pro_granted_until` (nullable ms), `pro_note` (`String(60)`, default `""`). `habits_app` keeps `SELECT` but loses table-wide `INSERT` on `users` (column `INSERT` on the pre-0018 columns only, so the API can't set a plan even on sign-up); only `python -m app.cli grant-pro` (owner login) writes them. Housekeeping may read the two plan columns, set `sessions.revoked_at` on live sessions only, and insert `signed_out` activity rows (policies `housekeeping_sign_out` / `housekeeping_signed_out`). Adds `plan_changed` to `ck_activity_kind`. Repairs 0017's deploy window: accounts without a main journal get one, and live entries with no journal join it (only `rev` moves, never `updated_at`, so offline phone edits still win). |
| `0019_play_purchases` | Google Play purchases: `play_purchases` (forced RLS; product `habitspen_pro` with base plan `monthly`/`yearly`, or `habitspen_lifetime`; `token_hash` unique, so a purchase is bound to one account for good; `habits_app` may `SELECT`, `INSERT` and update only what Google reports; housekeeping may read all but `token_hash` and update the same columns for its hourly re-check) and `billing_secret` (one row: a random 32-byte key made here, the HMAC key for each account's Google Play tag; read-only to the API). `gate.play_purchase_account(token_hash)`. Adds `purchase` to `ck_activity_kind`. Downgrade drops both tables, the function and `purchase` activity rows. |
| `0020_ui_fields` | Expand-only UI rebuild fields: `categories.end_time` (nullable `"HH:MM"`, may cross midnight; cleared in `store.py` when `start_time` is `null`), `categories.icon` (`""` or `sunrise`/`sun`/`moon`/`clock`), and `journal_entries.title` (`String(120)`, default `""`), with `ck_categories_end_time`/`ck_categories_icon`, `GRANT UPDATE` to `habits_app`, `POSTGRES_ONLY`, deletion blanking (`store.blanked` + `housekeeping._BLANK`), and inline `#tag` extraction (`extract_inline_tags`) for REST/MCP when `tags` is omitted or `null`. |
