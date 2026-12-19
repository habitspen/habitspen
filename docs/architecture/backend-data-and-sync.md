# Backend Architecture: Data, Sync & Migrations

Deep technical reference for PostgreSQL concurrency, `app/services/store.py`, sync protocol & app versions, and Alembic migrations (`0001`–`0024`).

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
- **Account limits (`app/config.py`, `store._quota`):** Every account shares the same limits (no paid tiers). Under the account lock, `_quota`, `_check_active_habits_limit`, and `_check_journal_entries_per_day_limit` run when a write would **add** to a count: a new or revived routine, journal, prompt, or habit, an un-archived habit, or a live journal entry landing on a day it wasn't counted on (new, revived, or moved to another day; counted per day across all journals). Edits, ticks, archives, deletes, and same-day moves between journals are always allowed. Refusal is `Rejected("quota", message)` (`422` on REST; per-row `rejected` in sync). Default limits: `512` active / `1,024` total habits, `128` routines, `32` journals, `128` journal entries/day, `50,000` journal entries, `365,000` logged habit-days, `100` custom prompts ([accounts-and-limits.md](../product/accounts-and-limits.md#limits)). Stored-row allowance for deletion markers is `limit * STORED_FACTOR` (`3×`), except `Entry` (`limit` only) and `Journal` (`JOURNALS_STORED` = `100`).
- **`known` rows (Android `1.3.0+`):** Marks rows the server previously held. If missing on the server, the row was deleted and purged, so the store rejects with `purged` (`"It was deleted on another device"`) instead of recreating it (same reply for another account's ID).

---

## Sync Protocol & App Versions

**Compatibility rule:** Every API and sync change must keep working for all versions `>= min_android_version` / `min_web_version` (`app/config.py`). Only add fields; never rename or drop them. If older apps cannot safely cope, raise the minimum version in the same change so they receive `426 Update required`.

- **`POST /api/sync` (`app/routers/sync.py`):**
  - Uploads capped at `500` rows (`MAX_UPLOAD_ROWS` in `app/schemas.py`), deduplicating stale rows by primary key. Sync table order: `categories`, `habits`, `entries`, `day_notes`, `journals`, `journal_prompts`, `journal_entries`. Invalid rows return in `rejected` (`table`, `index`, `reason`, `message`, server row or `null`) while valid rows commit.
  - Downloads paginate at `1,000` rows (`DOWNLOAD_PAGE_ROWS`), ending cleanly at the 1,000th revision after the cursor (`more: true` triggers next page).
  - A row refused by an account limit comes back in `rejected` with `reason: "quota"` and the readable sentence as `message`.
  - **Guests (`T8`; existing accounts since 15 Dec 2026):** no sync exception. A guest's data moves into a brand-new account (sign-up with optional `main_journal_id`, see `store.start_main_journal`) or an existing account after the user confirms, under the same account limits as an ordinary sync. Unknown request fields are ignored; the optional `today` request field is still accepted for compatibility with older clients.
- **Restore detection (`database: {id, after_restore}`):** Stored in one-row table `database_identity`. `deploy/postgres/habits-backup.sh` (`restore_into`) rotates `id` after every restore with `after_restore` set to `resend` (restored to latest) or `discard` (restored to earlier timestamp).
- **Behind the purge:** Housekeeping records the newest purged revision in `users.purged_rev`. A sync with `0 < cursor < purged_rev` receives `restart: "purged"` with nothing saved or returned (checked before writes and again after reads), triggering a fresh start on Android. Clients below `RESTART_ANDROID_VERSION` (`1.3.0`) receive `426`.
- **App version enforcement (`app/versions.py`):** Returns `426` with `{"detail", "code": "app_outdated", "platform", "min_version"}`. Currently **`min_android_version = "4.0.0"`** and **`min_web_version = "2.0.0"`** (configurable via `HABITS_MIN_ANDROID_VERSION` / `HABITS_MIN_WEB_VERSION`). Test clients send `android/4.0.0+19` and `web/2.0.0`. Both `POST /api/auth/login` and `POST /api/auth/signup` enforce `versions.check`; Android login/sessions missing or spoofing `X-Habits-Client: android/<version>` receive `426`.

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
| `0018_plans` | Historical migration kept for chain continuity: narrowed `habits_app` `INSERT` on `users` to explicit columns, added housekeeping session-revocation / `signed_out` activity policies (`housekeeping_sign_out` / `housekeeping_signed_out`), backfilled missing main journals from 0017's deploy window, and added three now-retired `users` columns plus a legacy activity kind (activity kind retired in `0022`; the three columns stay ignored in `alembic/env.py` `RETIRED_COLUMNS` for one more release so rollback stays safe). |
| `0019_play_purchases` | Historical migration kept for chain continuity: added two legacy tables, a `gate` lookup function, and a legacy activity kind, all dropped by `0022_retire_unused_tables` (downgrade drops them only if still present). |
| `0020_ui_fields` | Expand-only UI rebuild fields: `categories.end_time` (nullable `"HH:MM"`, may cross midnight; cleared in `store.py` when `start_time` is `null`), `categories.icon` (`""` or `sunrise`/`sun`/`moon`/`clock`), and `journal_entries.title` (`String(120)`, default `""`), with `ck_categories_end_time`/`ck_categories_icon`, `GRANT UPDATE` to `habits_app`, `POSTGRES_ONLY`, deletion blanking (`store.blanked` + `housekeeping._BLANK`), and inline `#tag` extraction (`extract_inline_tags`) for REST/MCP when `tags` is omitted or `null`. |
| `0021_import_activity` | Adds `'import'` to `ck_activity_kind` on `activity` (for `POST /api/import` merge/replace records). |
| `0022_retire_unused_tables` | Removes legacy rows and unused objects after moving to the single free, open-source feature set: deletes legacy `plan_changed`/`purchase` rows and drops both kinds from `ck_activity_kind`, and drops `gate.play_purchase_account(text)`, `play_purchases`, and `billing_secret`. The three retired `users` columns stay one more release in `alembic/env.py` `RETIRED_COLUMNS` (expand-now, contract-later) so rollback to the previous release keeps working. |
| `0023_more_icons` | Widens `ck_habits_icon` (24 → 81 names) and `ck_categories_icon` (4 → 20) to the grouped lists in `shared/habit-icons.json`, which `models.py`, `schemas.py`, the web and the Android app all match (`test_icon_lists_match_shared_file`). Expand-only, so the previous release runs unchanged on it; downgrade first clears icons the old lists don't know (`icon = ''`, the automatic icon) and then restores the old checks. Apps older than this release draw their automatic icon for names they don't know, and saving such a habit there resets its icon to automatic. |
| `0024_groups` | New `groups` table (name, position, the usual `updated_at`/`rev`/`deleted`) with forced RLS, the same two policies as the other synced tables and column-level grants; adds nullable `habits.group_id` with no foreign key (like `category_id`, so a habit whose group another device deleted reads as ungrouped). Expand-only: the previous release never reads or writes either, so rolling back the app while the migration stays is safe. Sync keeps a habit's group when an older app (which doesn't send `group_id`) uploads the habit. Downgrade drops both. |
