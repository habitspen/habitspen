# Backups & Restoring

Continuous encrypted PostgreSQL backups with WAL-G to Backblaze B2, point-in-time recovery (PITR), and rebuilding or moving servers.

For rotating `BACKUP_ENCRYPTION_KEY` safely, see [pre-launch-checklist.md#3-rotate-postgres_password--backup_encryption_key](pre-launch-checklist.md#3-rotate-postgres_password--backup_encryption_key).

---

## How Backups Work

- **Continuous archiving + daily snapshots:** PostgreSQL ships every change (WAL archive) via [WAL-G](https://github.com/wal-g/wal-g) to Backblaze B2 within 1 minute (`archive_timeout=60`), plus one full **base backup** every 24 hours. Together they allow restoring to **any timestamp within the last 30 days**.
- **Backup container cadence:** Runs the daily base backup, writes `~/habit-tracker/backup/status/backup.json` every 5 minutes (polling the bucket's backup list only ~6 times/day: on startup, after each base backup, and every 6 hours), and runs a monthly automated restore-and-compare check (`restore-check.json`).
- **Client-side encryption:** All data is compressed and encrypted on the server with `BACKUP_ENCRYPTION_KEY` (libsodium) before leaving the host. Backblaze stores only unreadable ciphertext.
- **Two independent locks against server compromise:**
  1. The server's Backblaze key can list, read, and upload, **never delete or shorten retention**.
  2. The bucket enforces **Object Lock (Governance mode, 30 days)** plus a lifecycle rule hiding files at day 31 and deleting at day 32. Even an attacker with root on the VPS cannot destroy existing backups. Governance mode (vs. Compliance) lets you use the off-server master key to erase early if legally required (e.g. a GDPR erasure request).
- **Why Backblaze B2:** Separate provider from the VPS, S3-compatible, Object Lock, and low cost (first 10 GB free; database is a few MB).

---

## Setting Up Backblaze B2

1. Create a Backblaze B2 account (<https://www.backblaze.com>) in the region nearest the VPS (**EU Central**).
2. **Buckets → Create a Bucket:** unique name (e.g. `habits-backups-<random>`), Files **Private**, Default Encryption **Enable**, Object Lock **Enable** (must be enabled at creation).
3. **Object Lock → Default Retention:** **Governance**, **30 days**.
4. **Lifecycle Settings → Custom lifecycle rules:** empty file prefix, **days till hide = 31**, **days till delete = 1**.
5. Record the **Endpoint** (e.g. `s3.eu-central-003.backblazeb2.com`; region is `eu-central-003`).
6. **Create a non-deleting key via CLI** (Backblaze's web UI only creates keys with delete permission). First generate the **Master Application Key** under **Application Keys** and save it in your password manager (never on the server). Then in PowerShell:
   ```powershell
   python -m venv $env:TEMP\b2cli
   & $env:TEMP\b2cli\Scripts\python -m pip install --quiet b2
   & $env:TEMP\b2cli\Scripts\b2 account authorize          # paste master keyID and applicationKey
   & $env:TEMP\b2cli\Scripts\b2 key create --bucket YOUR-BUCKET habits-server listBuckets,listFiles,readFiles,writeFiles
   ```
   Save the printed key ID and secret in your password manager. Remove `$env:TEMP\b2cli` afterwards.
7. On the server, edit `~/habit-tracker/.env`:
   ```bash
   BACKUP_S3_ENDPOINT=https://s3.eu-central-003.backblazeb2.com
   BACKUP_S3_REGION=eu-central-003
   BACKUP_S3_BUCKET=YOUR-BUCKET
   BACKUP_S3_KEY_ID=<restricted key ID>
   BACKUP_S3_SECRET=<restricted key secret>
   ```
   Leave `BACKUP_S3_FOLDER=habits` and the generated `BACKUP_ENCRYPTION_KEY` untouched.

> **Common setup mistakes:**
> - Never put the **Master** key in `.env` (12-char ID, refused with `"Malformed Access Key Id"`, and holds delete permission). The restricted key ID is ~25 chars starting `00`; its secret is ~31 chars starting `K00`.
> - Keep `https://` at the start of `BACKUP_S3_ENDPOINT`, with no quotes or spaces.
> - If a deploy's storage check fails with access denied on write, recreate the key adding `writeFileRetentions` (allows setting lock, never shortening it).

### Backblaze Limits & WAL-G 3.0.9 Compatibility

- **Free-tier vs. card-on-file:** Accounts without a billing card hit ~2,500 daily Class B (read/head) and Class C (list) limits, returning `403 Forbidden` until 00:00 UTC. Adding a card (done 20 Nov 2026) makes Class B/C requests free, with daily `$0.01` caps on storage/downloads under **Caps & Alerts**. Even without a card, usage stays tiny (~24 reads & 12 listings/day): the backup container caches its listing, `WALG_PREVENT_WAL_OVERWRITE` is off (deploy checks + object lock protect against foreign DBs), and nothing writes to PostgreSQL on a fast timer while idle (verified by `test_production_stack.py` step 5b).
- **Why WAL-G is pinned to 3.0.9 (built from source):** Backblaze B2 does not implement S3 conditional PUT (`If-None-Match`, returning `501 NotImplemented`), which WAL-G `3.0.10` sends before every base backup (tracker P12). [deploy/postgres/Dockerfile](../../deploy/postgres/Dockerfile) compiles WAL-G `3.0.9` from source against a current Go image (updated monthly by Dependabot) with patched dependencies, and the rehearsal's MinIO proxy rejects `If-None-Match` with `501` to guard against regressions.

---

## Checking Backup Status

```bash
bash ~/habit-tracker/backups.sh status       # last_good_backup_at, newest base backup, problems, restore check, list
bash ~/habit-tracker/backups.sh backup-now   # trigger an immediate base backup
bash ~/habit-tracker/backups.sh check        # restore latest backup into throwaway container and verify row-by-row
docker compose logs backup | tail            # 5-minute OK / PROBLEM lines
```

---

## Restoring

Timestamps require an explicit timezone, e.g. `"2026-11-20 14:05:00+05:00"` or `"2026-11-20 09:05:00Z"`. Any moment from ~30 days ago up to the last minute is reachable.

### Point-in-Time Restore (After a Bad Change)

1. **Dry-run without touching production** (restores into a throwaway container and compares row counts):
   ```bash
   bash ~/habit-tracker/backups.sh check "2026-11-20 14:05:00+05:00"
   ```
2. **Replace the live database:**
   ```bash
   bash ~/habit-tracker/backups.sh restore "2026-11-20 14:05:00+05:00"
   ```
   Prompts for `yes`. Stops the site (1–2 min downtime), flushes pending WAL, moves the current DB to `~/habit-tracker/postgres-before-restore-<date>/`, restores, upgrades roles/migrations to match the current release, restarts the site, and takes a fresh base backup. On failure, restores the previous DB automatically.
3. **Clients recover automatically:** The restore mints a new `database_identity`. On next sync, Android drops changes undone by the restore, keeps only unsent offline changes, and re-downloads everything. (Restoring to `latest` sets `after_restore=resend`, so phones upload everything they hold.)
4. **Clean up:** Once verified, remove the set-aside directory: `rm -rf ~/habit-tracker/postgres-before-restore-<date>`.
5. **Re-apply post-timestamp deletions:** Items and accounts deleted *after* the restored timestamp reappear — re-delete them manually via `psql` if needed ([../product/privacy-and-retention.md](../product/privacy-and-retention.md)).

### After Losing the Server (or Moving to a New VPS)

You need your saved `BACKUP_ENCRYPTION_KEY` and the five `BACKUP_S3_*` values from your password manager (`POSTGRES_PASSWORD` and `DB_*_PASSWORD` can be fresh).

> **Moving on purpose — two strict rules:**
> 1. Flush and stop the **old** server first so two servers never archive to the same B2 folder:
>    ```bash
>    cd ~/habit-tracker && docker compose run --rm -T backup habits-backup flush && docker compose down
>    ```
> 2. If copying `.env` lines from the old server, **omit `IMAGE_TAG`** (leave it empty as `setup-server.sh` creates it), so a failed first deploy never rolls back to an old version on an empty DB (tracker P24).

Steps on the new server:
1. Complete Steps 1–7 of [server-setup-and-migrations.md](server-setup-and-migrations.md). At Step 5, put your saved `BACKUP_ENCRYPTION_KEY` and `BACKUP_S3_*` values into `~/habit-tracker/.env`.
2. Add one line to `~/habit-tracker/.env`:
   ```bash
   RESTORE_FROM_BACKUP=latest
   ```
   *(Or a specific timestamp, e.g. `RESTORE_FROM_BACKUP=2026-11-20 14:05:00+05:00`.)*
3. Re-run the latest `main` workflow in GitHub Actions (or push to `main`). The deploy restores PostgreSQL from Backblaze, starts the stack, and removes `RESTORE_FROM_BACKUP` from `.env`.
4. Phones automatically detect the new database identity (`resend`), upload any changes since the last backup, and re-download. Accounts and passwords are restored (skip `create-user`).

Without `RESTORE_FROM_BACKUP`, a deploy to an empty server whose bucket already holds backups refuses to start, preventing accidental empty-database overwrites.
