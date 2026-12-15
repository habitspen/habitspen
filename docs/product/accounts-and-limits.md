# Accounts, Security, Limits & Server Settings

How accounts, emailed codes/links, security activity, plans & limits, rate limits, quotas, and backend environment variables work in **Habits Pen**.

For general app screens and scoring, see [behaviour.md](behaviour.md). For deletion retention and privacy facts, see [privacy-and-retention.md](privacy-and-retention.md). For nginx and server-level limit reasoning, see [../operations/security-nginx-and-limits.md](../operations/security-nginx-and-limits.md).

---

## Account Lifecycle

- **Sign-in & sessions:** Each device stays signed in until explicitly signed out or unused for **14 days**. The number of signed-in devices depends on the plan (**2** free, **8** Pro; see [Plans & Limits](#plans--limits-free--pro)): signing in on one more signs out the least recently used one. **Settings › Privacy & security** lists all devices and can sign out any or all others. Changing the password signs out every other device. A phone signed out remotely keeps unsynced offline changes and uploads them after logging in again.
- **Sign-up:** Open on both web (`/signup`) and Android (`"New here? Create an account"`): email, password, and optional name (`HABITS_SIGNUP_OPEN=false` closes sign-up and hides the UI link).
  - If the email already belongs to a **confirmed** account, sign-up answers directly (`409 email_taken`: `"An account with this email already exists."`) with links to log in or reset password, and sends **no email**.
  - For a new address, the server emails a confirmation link (24 h) opening the web app (`"Email confirmed"`). Signing in before confirmation returns `"Confirm your email address first"` with a resend button.
  - Unconfirmed sign-ups are removed after **7 days**; signing up again with that address replaces it (within the 1-minute per-email cooldown, re-submitting updates name/password silently without sending a second email).
- **Passwords:** At least **8 characters**, not matching the email or its local part. There is no common-password list (the owner removed it on 15 December 2026; sign-in rate limits still slow down guessing). Enforced on sign-up, reset, change password, and CLI. Stored as Argon2id hashes.
- **Forgot password (6-digit code):** Emails a 6-digit code (placed at the start of the subject so phone notifications show it). Entered in 6 animated motion-blur boxes (`FAILED` with tries left / `ACCEPT`), followed by choosing the new password twice.
  - Valid for **15 minutes**; only the newest requested code works; invalidated after **5 wrong tries** (`"Resend code"` waits 60 s, matching the server's 1-minute per-email cooldown).
  - Setting the new password signs out every device (phones keep unsynced changes). Legacy reset links (`/reset-password`) sent before 24 Nov 2026 continue working until expiry. Android apps older than `1.7.0` receive `426 Update required`.
- **Changing email:** **Settings › Account › Change email** (requires current password). Emails a 24 h confirmation link to the new address and notifies the old address immediately and upon completion. Nothing changes until confirmed; changing the password cancels pending requests. Devices stay signed in.
- **Deleting the account:**
  - *In-app (**Settings › Account › Delete account**, requires password):* Immediate and irreversible. Deletes all account rows immediately, sends a goodbye email, and causes every signed-in phone to wipe its local copy at next sync (`"This account was deleted"`). Backup copies expire within ~30–32 days.
  - *Public web page (`/delete-account`, for Google Play):* Emails a 1-hour link leading to a final `"Delete my account"` confirmation button (works without app or password).
- **Emailed links:** Secrets sit in the URL fragment (`#...`), never sent to servers or logs; only SHA-256 hashes are stored. Links are single-use and report expired/used state clearly. `Forgot password`, `resend`, `change email`, and `delete-account` give identical responses whether or not an account exists (only `signup` answers directly for confirmed addresses). Sent from `Habits Pen <noreply@habitspen.com>`.

---

## Plans & Limits (Free / Pro)

One server-side answer decides an account's plan ([backend/app/plans.py](../../backend/app/plans.py)); the apps only show what it says. The numbers live in `PLAN_LIMITS` ([backend/app/config.py](../../backend/app/config.py)) and its hand-written copy [shared/plan-limits.json](../../shared/plan-limits.json), which the web and Android tests read (a backend test fails if the two differ). Owner's decision `T1`, 7 Dec 2026 ([DECISIONS.md](../plans/pricing-and-guest/DECISIONS.md)).

| | **Free** (and guests on Android) | **Pro** (monthly, yearly, Lifetime, or given by hand) |
|---|---|---|
| Active habits (not archived) | 24 | 256 |
| Routines | 6 | 64 |
| Journals | 1 | 8 |
| Journal entries per day (all journals together, by the entry's own date) | 3 | 32 |
| Signed-in devices | 2 | 8 |
| AI & MCP connections | Paused | On |

- **Keep all, block adding (`T4`):** an account over a limit (Pro ended, or over the free limits on launch day) keeps everything. Ticking, editing, archiving, deleting and moving an entry to another journal on the same day are never refused. Only **adding** is refused: a new habit or **restoring an archived one**, a new routine, a new journal, and a journal entry on a day that already has the plan's number (moving an entry **to another day** counts as adding it there). REST answers `403 {"detail", "code": "plan_limit", "limit", "kind"}`; sync refuses just that row (reason `plan_limit`, the same sentence, which older phones show in their refused-changes notice) and saves the rest; MCP answers the sentence as a tool error. Sentences: *"The free plan includes 24 active habits. Upgrade to Pro for up to 256."* / *"Pro includes up to 256 active habits. Archive or delete a habit to add another."* (likewise for routines, journals and journal entries a day).
- **Devices:** a sign-in beyond the plan's number signs out the least recently used device; the hourly housekeeping does the same for accounts whose plan dropped and records *"Signed out 3 devices: the free plan includes 2 signed-in devices"* in Recent activity. Signed-out phones keep unsynced changes.
- **AI & MCP on free: paused, not deleted.** Tool lists are empty and every call answers *"AI connections need Habits Pen Pro."*; new keys and new AI-app approvals are refused with the same sentence (`403 pro_required`). Existing connections stay listed with `paused: true` and work again the moment Pro returns (no reconnecting); the 90-day removal of unused connections still applies.
- **The plan in replies:** `GET /api/plan`, `GET /api/auth/me` (`plan`) and every sync reply (`plan`) carry `{plan, source, pro_until, limits, usage, in_trial, auto_renewing, manage_url, has_active_subscription}`. `source` is `lifetime` / `grant` (by hand), `play_lifetime`, `play_monthly` or `play_yearly` (Google Play, [../operations/google-play-billing.md](../operations/google-play-billing.md)), or `none`. `in_trial` / `auto_renewing` describe the subscription giving Pro; `manage_url` is Google Play's subscriptions page while one can be managed (else `null`); `has_active_subscription` is `true` while Google may still charge (deleting the account doesn't cancel it, `T11`). `usage.journal_entries_per_day` counts the app's own date when it sends one (`GET /api/plan?today=YYYY-MM-DD`, sync `today`), the server's UTC date otherwise.
- **Guests (`T8`, changed 7 Dec 2026):** the Android app holds guests to the free limits offline (a backup file over them can't be restored). Guest data moves into a **brand-new** account by sign-up (`main_journal_id` keeps the phone's main journal), or (since 15 Dec 2026, the owner's choice) into an **existing** account the guest logs in to, after asking: add the phone's data, use only the account's, or cancel. Either way it is an ordinary first sync with no exception to the server's limits; before adding to an existing account the phone checks that everything fits and moves nothing if it doesn't. An existing email at sign-up shows *"An account already exists on this email. Log in to it, or choose another."*
- **Hard ceilings (every plan):** **300 habits** (archived included), **100 routines**, **8 journals**, **365,000 logged days**, **50,000 journal entries**, **100 reflection prompts**.

### Giving Pro by hand (`grant-pro`, `T5`)

`python -m app.cli grant-pro --email X (--lifetime | --until YYYY-MM-DD | --remove) [--note owner]` gives Pro for life, gives it through the end of that day (UTC; it then ends by itself), or takes a hand-given Pro away. It prints the plan the account is on now and adds *"Plan changed to Pro (lifetime)"* (or *"… Pro until 30 June 2027"*, *"… Free"*) to the account's Recent activity. It needs the database's **owner** login, because the API's own login may read an account's plan but never change it. In production only the one-off `migrate` container has that login, so the command runs there (on the live version: `.env`'s `IMAGE_TAG`), not with `docker compose exec` in the API container. On the server, in an interactive SSH session (`ssh` into the VPS first, then):

```bash
cd ~/habit-tracker
docker compose run --rm --no-deps migrate python -m app.cli grant-pro --email you@example.com --lifetime --note owner
```

Use `--until 2027-06-30` or `--remove` in place of `--lifetime` as needed. Locally: `cd backend` then `.venv\Scripts\python -m app.cli grant-pro --email you@example.com --lifetime`.

---

## Recent Activity, Security Emails & Server Errors

- **Recent activity (`Settings › Privacy & security`, both apps):** Lists sign-ins (`"from a new device"` when unknown), failed sign-ins (grouped per IP within 1 hour, e.g., `"3 failed sign-ins"`), password changes and reset requests, email-change requests and completions, device sign-outs (also those for the plan's device limit), exports, public deletion requests, AI connection changes, and plan changes given by hand. Each row shows date + month + time, device, IP address, and `"this device"` when applicable. Settings shows the newest 5; **Show all activity** loads up to 90 days (included in JSON export; requires internet on Android).
- **Security emails & `"This wasn't me"`:**
  - Sent on **new-device sign-ins** only when enabled in **Settings › Privacy & security › Email me about new sign-ins** (off by default; never sent for an account's very first sign-in; Recent activity still records new devices regardless).
  - Always sent on **password changes** and (to the old address) **email changes**.
  - Every security email includes a 7-day single-use `"This wasn't me"` link (`/not-me`). Pressing its button signs out **every** device, cancels pending changes, restores the old email if available, forgets known devices, and emails a 6-digit password reset code requested right on that page. The link itself never sets a password.
  - Devices are identified by `habits_device` cookie (web, `/api/auth` only, 400 days) or persistent encrypted random `device_id` (Android `1.4.0+`).
- **Unexpected server errors:** Answer `"Something went wrong on the server. Reference: <8-char-id>."` tying directly to JSON logs and Sentry reports. Watchdog alerts Discord and email on error spikes, disk >80%, stale backups, failed restore checks, failed sign-in spikes, or restart loops.

---

## Rate Limits, Email Anti-Abuse & Quotas

- **Account-route limits (PostgreSQL, shared across API processes):**
  - Sign-ups per IP: **4** before growing delays (1 min → 1 h), **8/day** cap.
  - Link/code requests per IP: **5** before growing delays.
  - Emails per recipient (any requester): **1 free**, then **1 min → 2 min → 4 min … up to 1 h** cooldown; **8/day** cap.
  - Invalid link/code attempts per IP: **20** before growing delays.
  - Resend confirmations per IP: **20/day**.
  - Email changes per account: **8/day**, **32/month**.
  - Change email & delete account share Change password's **3 free** current-password tries (then 30 s doubling up to 1 h).
- **Server-wide email limits (for Resend's 100/day free tier, UTC day starting 00:00 UTC / 5 AM Pakistan):**
  - **60/day** for sign-up & email-change confirmations, **100/day** total (reserving ≥40/day for existing users' resets/deletions). Security notices about completed actions always send. When full, routes return the real wait time (e.g., `"Try again in about 3 hours."`) without creating accounts. Watchdog alerts at 80%, 100%, and on send failures.
  - **No typed names to unconfirmed addresses:** Emails to unconfirmed addresses greet with plain `"Hi,"`.
  - **`"I didn't sign up"` (`/not-signed-up`):** Second link in confirmation emails. One button deletes the unconfirmed sign-up and blocks sign-up/email-change emails to that address for **30 days**.
  - **IP email-request blocks:** Two reports from *different* inboxes about sign-ups from the same IP (or IPv6 `/64`) within 24 h block that IP from requesting emails for **1 → 4 → 8 → 30 days** (forgotten 90 days after the last block). Signing in and normal app use continue working; self-reports and single reports never block.
- **Wrong sign-in passwords:** Growing delays (**5 s** doubling up to **15 min**, never a lockout) tracked per IP (**8** free/day), per IP+email (**5** free), and per account from unknown IPs (**10** free). Known IPs for an account aren't delayed by strangers guessing elsewhere; unknown emails behave identically to real ones.
- **Per-account quotas & ceilings:**
  - The plan's limits and the hard ceilings: [Plans & Limits](#plans--limits-free--pro).
  - **1,200 requests/min** per account, **300 heavy requests/min** (stats/exports), **20 s/min** of stats/export CPU time (unchanged cached stats are free).
- **Per-address outer wall (nginx):**
  - `/api/`: **25 req/s** (`burst=100`), **40** concurrent connections, **1 MB** max upload body.
  - `/api/auth/` reads: **30 req/min** (`burst=10`).
  - Sensitive auth & Argon2 writes (`/login`, `/signup`, `/password/forgot`, `/password/code`, `/password/reset`, `/password`, `/email`, `/verify/resend`, `/delete/request`, `/delete`): strict **6 req/min** (`burst=5`).
  - nginx error replies (`404`, `413`, `429`, `502`) emit `Cache-Control: no-store`.
- **Busy & timeouts:** Database statements time out at **10 s** (idle transactions at **30 s**); stats/exports run one at a time per API worker with a short queue, returning `503 "The server is busy. Try again in a moment."` instead of stalling other users.
- **Two walls of isolation:** Application queries always scope by signed-in user, and PostgreSQL **Row-Level Security** (forced) enforces it independently under least-privilege roles (`habits_app`, `habits_owner`, `habits_housekeeping`, `habits_backup`, `habits_watchdog`).

---

## Server Settings (`backend/.env`)

Configure via environment variables or `backend/.env` (sign-in backoff steps are fixed in [backend/app/limits.py](../../backend/app/limits.py)):

| Setting | Default | Meaning |
|---|---|---|
| `HABITS_DATABASE_URL` | `postgresql+psycopg://habits_app:habits_app@127.0.0.1:23174/habits` | API database connection (`habits_app` login) |
| `HABITS_HOUSEKEEPING_DATABASE_URL`, `HABITS_OWNER_DATABASE_URL` | Local PG as `habits_housekeeping` / `habits_owner` | Clean-up login and migration login (never used by API) |
| `HABITS_WATCHDOG_DATABASE_URL` | Local PG as `habits_watchdog` | Watchdog read-only monitoring login |
| `HABITS_COOKIE_SECURE` | `false` | Set `true` over HTTPS (production) |
| `HABITS_SESSION_DAYS` | `14` | Idle session expiry (days); devices per account come from the plan (`PLAN_LIMITS`, not a setting) |
| `HABITS_RESET_CODE_MINUTES` / `HABITS_RESET_CODE_TRIES` | `15` / `5` | Reset code TTL (min) and max wrong attempts |
| `HABITS_MAX_HABITS`, `HABITS_MAX_CATEGORIES`, `HABITS_MAX_ENTRIES`, `HABITS_MAX_JOURNAL_ENTRIES`, `HABITS_MAX_JOURNAL_PROMPTS` | `300`, `100`, `365000`, `50000`, `100` | Hard per-account ceilings, whatever the plan (first two mirrored in Android). The plan's own limits are `PLAN_LIMITS` in code, not settings |
| `HABITS_ACCOUNT_REQUESTS_PER_MINUTE`, `HABITS_ACCOUNT_HEAVY_REQUESTS_PER_MINUTE` | `1200`, `300` | Per-account total and stats/export request ceilings |
| `HABITS_ACCOUNT_STATS_SECONDS_PER_MINUTE` | `20` | Per-account stats/export compute budget (seconds/min) |
| `HABITS_STATEMENT_TIMEOUT_MS`, `HABITS_IDLE_IN_TRANSACTION_TIMEOUT_MS` | `10000`, `30000` | DB query and idle-transaction limits (ms) |
| `HABITS_MIN_ANDROID_VERSION`, `HABITS_MIN_WEB_VERSION` | `1.7.0`, `1.1.0` | Oldest supported client versions (older receive `426`) |
| `HABITS_API_DOCS` | `true` | Serve `/api/docs` & `/api/openapi.json` (`false` in prod image) |
| `HABITS_SIGNUP_OPEN` | `true` | Allow new account registration |
| `HABITS_PUBLIC_URL` | `http://localhost:3000` | Base URL for emailed links (prod: `https://web.habitspen.com`) |
| `HABITS_MAIL_PROVIDER` | `folder` | `folder` (`backend/mail`), `smtp` (production), or `off` (prod image default) |
| `HABITS_MAIL_FROM` | `Habits Pen <noreply@habitspen.com>` | Outgoing email sender |
| `HABITS_SMTP_HOST`, `_PORT`, `_SECURITY`, `_USERNAME`, `_PASSWORD` | none, `465`, `ssl` (`starttls` on `587`) | Production SMTP credentials ([../operations/email-and-monitoring.md](../operations/email-and-monitoring.md)) |
| `HABITS_VERIFY_LINK_HOURS`, `HABITS_RESET_LINK_MINUTES`, `HABITS_EMAIL_CHANGE_LINK_HOURS`, `HABITS_DELETE_LINK_MINUTES` | `24`, `30`, `24`, `60` | Emailed link lifetimes |
| `HABITS_UNVERIFIED_ACCOUNT_DAYS` | `7` | Days before unconfirmed sign-ups are purged |
| `HABITS_SIGNUP_EMAILS_PER_DAY`, `HABITS_EMAILS_PER_DAY` | `60`, `100` | Daily UTC email budgets (sign-up & total) |
| `HABITS_DELETED_RETENTION_DAYS` | `90` | Days deletion markers stay before purging |
| `HABITS_HOUSEKEEPING_EVERY_MINUTES` | `60` | Clean-up cadence (`0` = manual/tests only) |
| `HABITS_ACTIVITY_DAYS` / `HABITS_NOT_ME_LINK_DAYS` | `90` / `7` | Recent activity retention and `"This wasn't me"` TTL |
| `HABITS_LOG_FORMAT` | `text` | `json` (prod image) or `text` (local) |
| `HABITS_SENTRY_DSN` | none | Sentry DSN for server crash reports (empty = off) |
| `HABITS_PLAY_PACKAGE_NAME` | `com.sharjeelasif.habits` | The Android app whose Google Play purchases count |
| `HABITS_PLAY_SERVICE_ACCOUNT_JSON` | none | Billing service account's JSON key, base64 (empty = purchases off: billing routes answer `503 billing_off`) ([../operations/google-play-billing.md](../operations/google-play-billing.md)) |
| `HABITS_PLAY_RTDN_AUDIENCE`, `HABITS_PLAY_RTDN_SERVICE_ACCOUNT` | none | Google's notification token: its audience and signer (either empty = notifications refused) |
| `HABITS_STATUS_DIR` | none | Backup status folder (prod: `/status`, read-only) |
| `HABITS_DISCORD_WEBHOOK_URL`, `HABITS_ALERT_EMAIL` | none | Watchdog alert destinations (each off when empty) |
| `HABITS_ALERT_ERRORS`, `_ERROR_PERCENT`, `_DISK_PERCENT`, `_BACKUP_HOURS`, `_FAILED_SIGN_INS`, `_RESTARTS`, `_RESTART_MINUTES`, `_HOUSEKEEPING_HOURS` | `10`, `5`, `80`, `26`, `30`, `3`, `15`, `3` | Watchdog alert thresholds |
