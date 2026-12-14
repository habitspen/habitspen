# Email, Monitoring & Alerts

Transactional email via Resend SMTP, structured JSON logging, Sentry error tracking, the watchdog alert container, Discord/email notifications, and external uptime monitoring.

For internal implementation details (`logs.py`, `observe.py`, `watchdog.py`, `email_guard.py`), see [../architecture/backend-security-and-ops.md](../architecture/backend-security-and-ops.md).

---

## Email

Sign-up confirmation, 6-digit password reset codes, email changes, security emails, and `/delete-account` use [backend/app/mail.py](../../backend/app/mail.py) and [backend/app/emails.py](../../backend/app/emails.py). Until SMTP is configured in `.env`, the production image starts with `HABITS_MAIL_PROVIDER=off` (email flows answer `503` politely while in-app account deletion and everything else keep working).

- **Provider: Resend** (free tier: 3,000 emails/month, 100/day; simple DNS setup; plain SMTP so switching to Postmark or Amazon SES later is only an `.env` change).
- **Sender:** `Habits Pen <noreply@habitspen.com>`. Resend places SPF/MX on `send.habitspen.com`, keeping the apex inbox (`support@habitspen.com`) untouched.

### Setting Up Email (Once)

1. **Resend account:** Sign up at <https://resend.com> → **Domains → Add domain → `habitspen.com`** (pick the **EU** region).
2. **DNS records at GoDaddy** (`habitspen.com` → DNS; omit `.habitspen.com` from host names, copy exact values from Resend):

   | Type | Host | Example Value | Purpose |
   |---|---|---|---|
   | `TXT` | `resend._domainkey` | `p=MIGfMA0GCSq...` | DKIM authenticity |
   | `MX` | `send` | `feedback-smtp.eu-west-1.amazonses.com` (priority `10`) | Bounce handling |
   | `TXT` | `send` | `v=spf1 include:amazonses.com ~all` | SPF for bounce subdomain |

   Keep GoDaddy's existing `_dmarc` TXT record (`p=quarantine; adkim=r; aspf=r; ...`); do not add a duplicate. Click **Verify** in Resend.
3. **Disable tracking:** Resend → Domains → `habitspen.com` → Configuration: keep **Open tracking** and **Click tracking** **OFF** (click tracking would expose secret URL fragments to Resend).
4. **API Key:** Resend → API Keys → Create `habitspen-server` (`Sending access`, domain `habitspen.com`). Copy the `re_...` key into your password manager.
5. **Server `.env`:** Edit `~/habit-tracker/.env`:
   ```bash
   HABITS_MAIL_PROVIDER=smtp
   HABITS_SMTP_HOST=smtp.resend.com
   HABITS_SMTP_PORT=465
   HABITS_SMTP_SECURITY=ssl
   HABITS_SMTP_USERNAME=resend
   HABITS_SMTP_PASSWORD=re_the_key_from_step_4
   ```
   Defaults already match `HABITS_MAIL_FROM=Habits Pen <noreply@habitspen.com>` and `HABITS_PUBLIC_URL=https://web.habitspen.com`. Set `HABITS_SIGNUP_OPEN=false` to close sign-up without a deploy.
6. **Apply:**
   ```bash
   cd ~/habit-tracker && docker compose up -d --no-deps api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env)
   ```
7. **Verify:** Sign up at `https://web.habitspen.com/signup` with a test address (or try Forgot password). If nothing arrives, check `docker compose logs --tail 50 api-blue api-green` for `email 'verify' not sent`. If port `465` is blocked, switch to `HABITS_SMTP_PORT=587` + `HABITS_SMTP_SECURITY=starttls`.

### Email Day to Day

- Emails send asynchronously after HTTP response with up to 3 retries; nothing is stored on the server after sending (Resend retains copies for 30 days in the US; links expire in 15 min–24 h).
- **Daily UTC budgets (reset 00:00 UTC / 5 AM Pakistan):** `HABITS_SIGNUP_EMAILS_PER_DAY=60` and `HABITS_EMAILS_PER_DAY=100` (40 reserved for existing accounts; security notices exempt). Watchdog alerts at 80%, 100%, and send failures. When upgrading to a paid plan (e.g. Resend Pro 50k/mo), raise both in `.env` (e.g. `1200` / `1600`) and run:
  ```bash
  cd ~/habit-tracker && docker compose up -d --no-deps api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) watchdog
  ```
- **Per-IP/recipient limits & `"I didn't sign up"`:** See [../product/accounts-and-limits.md](../product/accounts-and-limits.md#rate-limits-email-anti-abuse--quotas). Locally/in tests, `HABITS_MAIL_PROVIDER=folder` writes `.eml` files to `backend/mail/`.

---

## Monitoring and Alerts

Four components:
1. **Structured JSON logs:** API and watchdog emit one JSON object per line with nginx's 32-char `X-Request-ID` (also returned in header, error JSON `request_id`, and nginx access log). Server 500s display `"Something went wrong on the server. Reference: <first 8 chars>."`. Passwords, tokens, cookies, links, emails, and notes are never logged (verified by `tests/test_logs.py`).
2. **Error tracking (Sentry EU, server only):** Enabled via `HABITS_SENTRY_DSN`. Sends stack trace, route, release, and `request_id`; scrubbed of user, IP, cookies, headers, body, query string, and locals. Web and Android apps send nothing.
3. **Health checks:** Public `/api/health` returns `{"status": "ok"}`. Server-only `/api/health/details` (blocked with 404 by both nginx and any request bearing `X-Forwarded-For`/`X-Real-IP`) reports DB latency, disk usage, backup & restore status, housekeeping, watchdog, and 10-min metrics.
4. **Watchdog container:** Uses the API image with no ports, no Docker socket, and its own read-only DB role (`habits_watchdog`). Checks every minute and notifies **Discord** and **email** once when a problem opens and once when it resolves (with hysteresis to prevent flapping).

### What You Are Told About

| Alert | Trigger (configurable via `HABITS_ALERT_*`) | First look |
|---|---|---|
| The database isn't answering | PostgreSQL unreachable 3 minutes in a row (ignores brief restarts) | `docker compose ps`; `docker compose logs --tail 50 postgres` |
| The API / web app isn't answering | Unreachable 3 minutes in a row | `docker compose ps`; `docker compose logs --tail 50 api-blue api-green` (or `web-blue web-green`) |
| Server errors jumped | ≥10 5xx in 10 min AND ≥5% of requests | Sentry; grep reference in `api-blue api-green` logs |
| Failed sign-ins spiked | ≥30 failed or slowed sign-ins in 10 min | Check nginx access log for offending IPs |
| Disk N% full | Database disk >80% full | `df -h`; `docker system df`; `docker image prune -a` |
| Backups are behind | Latest backup or daily base backup >26 h old, or status stale | `bash ~/habit-tracker/backups.sh status`; `docker compose logs --tail 50 backup` |
| Monthly restore check failed / overdue | `restore-check.json` failed or >33 days old | `bash ~/habit-tracker/backups.sh status` |
| A part keeps restarting | API, DB, backup, or watchdog started ≥3 times in 15 min | `docker compose ps`; `docker compose logs --tail 100 <part>` |
| The clean-up job isn't running | Housekeeping hasn't completed in >3 hours | `docker compose logs api-blue api-green \| grep housekeeping` |
| Sign-up emails 80% / 100% / failing | Daily sign-up budget ≥80%, full, or SMTP failures in last hour | Check Resend dashboard & `api-blue api-green` logs |

*(Note: Known watchdog blind spots from Prompt 9 — a web container OOM-restarting between 1-min probes isn't counted as a restart loop; a single uvicorn worker respawn inside a running API container shares the same supervisor PID; Next.js logs are plain text without Sentry.)*

### Setting It Up (Once)

1. **Pre-requisites on server** (already completed on live VPS): run `setup-server.sh` (adds `DB_WATCHDOG_PASSWORD`), `sudo bash deploy-install.sh`, and `sudo bash nginx-install.sh`, then merge/deploy `main`.
2. **Discord webhook** (owner does not use Telegram — never suggest Telegram):
   - Create a private Discord server → `#general` → **Edit Channel → Integrations → Create Webhook** → copy URL (`https://discord.com/api/webhooks/...`, treat as secret).
   - On phone Discord app: Server settings → **Notifications → All Messages** (watchdog sends zero `@mentions`).
   - Add `HABITS_DISCORD_WEBHOOK_URL=https://discord.com/api/webhooks/...` to `~/habit-tracker/.env`.
3. **Email alerts:** Add `HABITS_ALERT_EMAIL=you@example.com` to `.env` (requires Email setup above).
4. **Apply & test both channels:**
   ```bash
   cd ~/habit-tracker
   docker compose up -d --no-deps api-$(sed -n 's/^COMPOSE_PROFILES=//p' .env) watchdog
   docker compose exec watchdog python -m app.watchdog test
   docker compose exec watchdog python -m app.watchdog once
   ```
5. **Sentry:** Sign up at <https://sentry.io> (free Developer plan, select **EU** data region) → create Python/FastAPI project `habits` → enable **Data Scrubber** and **Prevent Storing of IP Addresses** → put DSN in `.env` as `HABITS_SENTRY_DSN=https://...` → restart `api` + `watchdog`.
6. **Outside uptime monitor (UptimeRobot free, 5-min interval):**
   - Monitor 1 (type **Keyword**): `https://web.habitspen.com/api/health`, keyword `"status":"ok"` (alerts if missing).
   - Monitor 2 (type **HTTP(s)**): `https://web.habitspen.com/login` (optionally a 3rd on `https://habitspen.com`).
   - Attach email alerts (and optional Discord webhook + SSL cert expiry alerts).

### Looking at Logs

```bash
cd ~/habit-tracker
docker compose logs --tail 100 api-blue api-green                       # newest API lines
docker compose logs --no-log-prefix api-blue api-green | grep 1a2b3c4d  # trace a user's error reference
docker compose logs --no-log-prefix api-blue api-green | grep '"level": "error"'
docker compose logs watchdog                                            # watchdog checks & alerts
sudo grep 1a2b3c4d /var/log/nginx/access.log                            # IP, timestamp, browser for that request
```
