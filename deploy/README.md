# Deploying Habits Pen

Production architecture, day-to-day server commands, and index of operational runbooks.

## Runbook Index

Where each topic named by server scripts, CI errors and watchdog alerts is explained. The step-by-step guides for a new server, the move to PostgreSQL and the pre-launch checklist are in the old private repository, not here.

| Topic (referenced in scripts/alerts) | Where |
|---|---|
| **One-time setup (a new server)** | [setup-server.sh](setup-server.sh) (what it does is at its top) |
| **Database roles** | [backend-security-and-ops.md](../docs/architecture/backend-security-and-ops.md#database-security-roles--rls) |
| **Backups** (WAL-G, Backblaze B2, limits), **Restoring** (point-in-time), **After losing the server** | [backups-and-restore.md](../docs/operations/backups-and-restore.md) |
| **Email** (Resend SMTP, DNS, budgets), **Monitoring and alerts** (logs, Sentry, watchdog, Discord, UptimeRobot) | [email-and-monitoring.md](../docs/operations/email-and-monitoring.md) |
| **Rate limits** | API: [backend-security-and-ops.md](../docs/architecture/backend-security-and-ops.md#limits-heavy-work--housekeeping-limitspy-housekeepingpy) · nginx: [nginx-habits-limits.conf](nginx-habits-limits.conf) |
| **The deploy key**, **Updating the deploy scripts** | [deploy-install.sh](deploy-install.sh) (what it does is at its top), [checking the key](../docs/operations/vps-hardening.md#2-ssh-hardening--deploy-key-check) |
| **nginx** | [nginx-install.sh](nginx-install.sh) (what it does is at its top) |
| **VPS host hardening** (`ufw`, SSH, `fail2ban`, `sysctl`, swap, DDoS) | [vps-hardening.md](../docs/operations/vps-hardening.md) |

---

## How Zero-Downtime Deploys Work

Every push runs all test suites, including the sync tests of older phone apps against the new server, builds the three Docker images (`api`, `web`, `postgres`), and scans them for known vulnerabilities ([.github/workflows/ci.yml](../.github/workflows/ci.yml)). A passing push to `main` publishes the images privately to `ghcr.io`. The deploy job then asks [scripts/deploy_gate.py](../scripts/deploy_gate.py) whether anything for the server (`backend/`, `frontends/browser/`, `deploy/`, `ci.yml`) changed since the last successful deploy. If not, the server isn't touched. If so, it:

1. Makes **one SSH call** with the restricted deploy key, which can only execute `habits-deploy` (set up by [deploy-install.sh](deploy-install.sh)). It receives the new image tag, a one-time registry token, and [docker-compose.yml](docker-compose.yml), and runs the root-owned [remote-deploy.sh](remote-deploy.sh) already installed on the server.
2. Checks that the API, the web app's sign-in page and the website answer.

`remote-deploy.sh` performs a **true zero-downtime blue/green deploy**:

1. **Pre-flight checks (changing nothing):** Validates `~/habit-tracker/.env`, checks `docker-compose.yml` against [compose-policy.py](compose-policy.py) (only this app's images, folders, network, zero capabilities), reloads nginx once to see that it still takes new settings (`habits-switch-slot check`), pulls new images, and verifies backup bucket read/write access. Any failure stops here with the live site untouched.
2. **Start inactive slot alongside live slot:** Saves the current compose file as `docker-compose.previous.yml`. Leaves PostgreSQL running untouched if its image fingerprint and settings did not change (otherwise updates PostgreSQL first). Runs migrations in a one-off container (`--no-deps`), and starts the new API and web containers in the inactive slot (`blue`: `127.0.0.1:18000`/`13000`; `green`: `127.0.0.1:18001`/`13001`) while the active slot serves all traffic.
3. **Verify, switch atomically, drain:** Waits for the new slot's server-only `/api/health/details` and web response. On failure, tears down only the inactive slot (zero downtime). Once healthy, runs root-owned `habits-switch-slot` to atomically update `/etc/nginx/conf.d/habits-upstreams.conf` and reload nginx gracefully. The switch counts only once nginx has started new worker processes; if it refuses, the old slot stays and the deploy fails. Then it waits 3 seconds for in-flight requests to drain, removes the old slot, updates `watchdog` (and `backup` only if changed), and prints the health summary.

nginx serves `habitspen.com` (with `www` redirecting 301 to apex) and `web.habitspen.com` over HTTPS, routing `/api/` on `web.habitspen.com` to `habits_api_upstream` and everything else to `habits_web_upstream`. Both slots bind `127.0.0.1` only; PostgreSQL publishes no host port.

---

## Server Layout & Container Hardening

| On the server | Purpose |
|---|---|
| `~/habit-tracker/.env` | Secrets and settings (`COMPOSE_PROFILES=blue` or `green` tracks the live slot). Never share. |
| `~/habit-tracker/postgres/` | PostgreSQL data directory |
| `~/habit-tracker/backup/status/` | `backup.json` and `restore-check.json` (mounted read-only into `api` and `watchdog`) |
| `~/habit-tracker/data/` | Legacy pre-PostgreSQL SQLite folder. Nothing reads it any more; it was kept as a fallback, removable from mid-Dec 2026 |
| `~/habit-tracker/backups.sh` | Backup status, restore check, and restore helper (copied from installed deploy scripts each deploy) |
| `/usr/local/lib/habits-deploy/` | Root-owned copies of the five deploy scripts (`habits-deploy`, `remote-deploy.sh`, `compose-policy.py`, `backups.sh`, `habits-switch-slot`) |
| `/usr/local/sbin/habits-reboot`, `/var/lib/habits-deploy/lock` | [habits-reboot](habits-reboot) (installed with the deploy scripts, but not part of their checksum: the deploy key can't run it), and the lock a running deploy holds |
| `/etc/sudoers.d/habits-deploy` | Allows the deploy user to run ONLY `habits-switch-slot blue|green|check` as root |
| `/etc/nginx/sites-available/habitspen.com`, `/etc/nginx/snippets/habits-*.conf`, `/etc/nginx/conf.d/habits-{limits,upstreams}.conf` | Production nginx site, security headers, rate-limit zones, and blue/green upstreams |

Every container runs as the server user with all Linux capabilities dropped, read-only root filesystem, memory limits, capped compressed logs (max 5 × 10 MB; JSON lines for API and watchdog), and its own least-privilege PostgreSQL role.

---

## Day to Day

Run all commands on the server from `~/habit-tracker` (commands targeting the active slot resolve `COMPOSE_PROFILES` automatically; log commands query both slots):

- **Deploy:** Merge or push to `main`. Blue/green switches automatically with zero downtime. To deploy without a server change (say, for operating system security updates): GitHub > Actions > CI/CD > **Run workflow** on `main`.
- **Restart the server:** `sudo habits-reboot`, not `sudo reboot`. It waits for a running deploy (Ctrl+C calls it off), refuses new ones meanwhile, and doesn't restart if nginx or Docker wouldn't come back. A deploy refused this way says *"the server is about to restart"* and changed nothing: re-run that job once the server is back. Ubuntu's own restarts and Contabo's panel don't wait.
- **A red deploy that says the commit is older:** an old run was re-run. Nothing changed on the server.
- **Live logs:** `docker compose logs -f --tail 100` (each container caps logs at ~50 MB). Searching by request reference or errors: [email-and-monitoring.md](../docs/operations/email-and-monitoring.md#looking-at-logs).
- **Detailed health check (server-only):**
  ```bash
  curl -s 127.0.0.1:18000/api/health/details | python3 -m json.tool   # or :18001 when green is active
  cat /etc/nginx/conf.d/habits-upstreams.conf                         # shows active port
  docker compose exec watchdog python -m app.watchdog once
  ```
- **Manual rollback (brief restart of live slot):** Set `IMAGE_TAG=<older commit SHA>` in `.env` (`docker images` lists tags on disk; only versions from `9ff4ffb` / 30 Nov 2026 onward fit the blue/green compose file), then:
  ```bash
  docker compose up -d --no-deps api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) web-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) watchdog
  ```
- **Restart after editing `.env`** (brief few-second interruption, not zero-downtime):
  ```bash
  docker compose up -d --no-deps api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) watchdog
  ```
- **Reset a user's password:**
  ```bash
  docker compose exec api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) python -m app.cli set-password --email you@example.com
  ```
- **Housekeeping (runs hourly automatically):**
  ```bash
  docker compose logs api-blue api-green | grep housekeeping
  docker compose exec api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) python -m app.cli housekeeping
  ```
- **Inspect database as superuser** (bypasses app RLS limits):
  ```bash
  docker compose exec postgres psql -U habits
  ```
- **Check backups:** `bash ~/habit-tracker/backups.sh status`

---

## Good to Know

- **Missing secrets:** If GitHub Actions deploy secrets are unset, test jobs still run and the deploy job stops naming the missing secret.
- **Database changes & rollbacks:** Every migration runs before the new slot starts. Because a failed deploy keeps the previous slot running against the upgraded schema, **every migration must stay backward-compatible with the previous release** ("expand now, contract in a later release"; [../docs/architecture/backend-data-and-sync.md](../docs/architecture/backend-data-and-sync.md#changing-tables--migration-history)).
- **Updating root-owned deploy scripts:** Changing any of the five scripts (`habits-deploy`, `remote-deploy.sh`, `compose-policy.py`, `backups.sh`, `habits-switch-slot`) makes the next deploy stop unchanged until reinstalled via `sudo bash deploy-install.sh` ([deploy-install.sh](deploy-install.sh)).
- **nginx can pass `nginx -t` and still refuse to reload** (a rate-limit zone in use gets another key). It then goes on with its old settings, and the command says nothing. `nginx-install.sh` and the deploy now notice: *"NOT IN USE YET"* or *"nginx does not take its settings"*, with the reason. The cure is `sudo systemctl restart nginx` (every site on the server is away for about a second).
- **A reboot during a deploy** breaks nothing: the server comes back by itself on the version nginx points to, before the switch the old one, after it the new one. The pipeline turns red, and the next push deploys again (rehearsal, step 7b). `systemd-inhibit` doesn't hold back `sudo reboot` (tried on Ubuntu 24.04, 29 Dec 2026).
- **Local rehearsal:** Run `backend\.venv\Scripts\python scripts\test_production_stack.py` after any change in `deploy/` or migrations, before pushing (a full Docker-in-Docker fake server with MinIO + B2-emulating proxy). It sets a new server up with the live version (GitHub's last successful "production" deployment, or `origin/main` if `gh` can't say), deploys your working tree over it with `remote-deploy.sh`, and checks that the live version still works on the migrated tables; nothing to update by hand. Also run `scripts/test_safe_reboot.py` for `habits-reboot` and the deploy's lock, `scripts/test_nginx.py` for nginx changes and `scripts/test_alerts.py` for watchdog changes.
