# Accounts, Security, Limits & Server Settings

How accounts, emailed codes/links, security activity, limits, rate limits, quotas, and backend environment variables work in **Habits Pen**.

For general app screens and scoring, see [behaviour.md](behaviour.md). For deletion retention and privacy facts, see [privacy-and-retention.md](privacy-and-retention.md). For nginx's own limits, see [deploy/nginx-habits-limits.conf](../../deploy/nginx-habits-limits.conf).

---

## Account Lifecycle

- **Sign-in & sessions:** Each device stays signed in until explicitly signed out or unused for **14 days**. An account can be signed in on up to **16** devices ([Limits](#limits)): signing in on one more signs out the least recently used one. One web browser profile holds one active session at a time (`habits_session` cookie); signing in to another account in that browser automatically revokes the previous browser session on the server, and open tabs synchronize sign-in/sign-out changes. **Settings › Privacy & security** lists all devices and can sign out any or all others. Changing the password signs out every other device and disconnects every AI app and access key (since 29 Dec 2026), which have to be connected again. A phone signed out remotely keeps unsynced offline changes and uploads them after logging in again.
- **Sign-up:** Open on both web (`/signup`) and Android (`"New here? Create an account"`): email, password, and optional name (`HABITS_SIGNUP_OPEN=false` closes sign-up and hides the UI link).
  - If the email already belongs to a **confirmed** account, sign-up answers directly (`409 email_taken`: `"An account with this email already exists."`) with links to log in or reset password, and sends **no email**.
  - For a new address, the server emails a confirmation link (24 h) opening the web app (`"Email confirmed"`). Signing in before confirmation returns `"Confirm your email address first"` with a resend button.
  - Unconfirmed sign-ups are removed after **7 days**; signing up again with that address replaces it (within the 1-minute per-email cooldown, without sending a second email).
  - **Only the person who opens the emailed link decides the password** (owner, 29 Dec 2026): anyone can type someone else's address, so if an address was signed up more than once with different passwords, its links ask for the password (*"Choose your password."*) before they confirm it. Whoever signed up once notices nothing.
- **Passwords:** At least **8 characters**, not matching the email or its local part. There is no common-password list (the owner removed it on 15 December 2026; sign-in rate limits still slow down guessing). Enforced on sign-up, reset, change password, and CLI. Stored as Argon2id hashes.
- **Forgot password (6-digit code):** Emails a 6-digit code (placed at the start of the subject so phone notifications show it). Entered in 6 animated motion-blur boxes (`FAILED` with tries left / `ACCEPT`), followed by choosing the new password twice.
  - Valid for **15 minutes**; only the newest requested code works; invalidated after **5 wrong tries** (`"Resend code"` waits 60 s, matching the server's 1-minute per-email cooldown).
  - Setting the new password signs out every device (phones keep unsynced changes) and disconnects every AI app and access key. Legacy reset links (`/reset-password`) sent before 24 Nov 2026 continue working until expiry. Android apps older than `1.7.0` receive `426 Update required`.
- **Changing email:** **Settings › Account › Change email** (requires current password). Emails a 24 h confirmation link to the new address and notifies the old address immediately and upon completion. Nothing changes until confirmed; changing the password cancels pending requests. Devices stay signed in.
- **Deleting the account:**
  - *In-app (**Settings › Account › Delete account**, requires password):* Immediate and irreversible. Deletes all account rows immediately, sends a goodbye email, and causes every signed-in phone to wipe its local copy at next sync (`"This account was deleted"`). Backup copies expire within ~30–32 days.
  - *Public web page (`/delete-account`, for Google Play):* Emails a 1-hour link leading to a final `"Delete my account"` confirmation button (works without app or password).
- **Emailed links:** Secrets sit in the URL fragment (`#...`), never sent to servers or logs; only SHA-256 hashes are stored. Links are single-use and report expired/used state clearly. `Forgot password`, `resend`, `change email`, and `delete-account` give identical responses whether or not an account exists (only `signup` answers directly for confirmed addresses). Sent from `Habits Pen <noreply@habitspen.com>`.

---

## Limits

Habits Pen is free and open source with **no paid tiers** (owner, 16 Dec 2026): every account, and every Android guest, gets every feature (all 4 themes, AI & MCP, journals, routines) and the same limits. They keep the server working for everyone. The server's numbers are settings in [backend/app/config.py](../../backend/app/config.py) (a self-hosted server can change them); the Android app checks the same numbers before saving (`Limits.kt` in `frontends/android/core/domain`), so nothing it can't keep is made offline.

| What one account can have | Limit |
|---|---|
| Active habits (not archived) | **512** |
| Habits in all, archived ones included | **1,024** (512 active + 512 archived) |
| Routines | **128** |
| Groups | **128** |
| Journals | **32** |
| Journal entries a day (all journals together, by the entry's own date) | **128** |
| Journal entries in all | **50,000** |
| Logged habit-days (ticks) in all, cleared ones not counted | **365,000** |
| Reflection prompts of its own | **100** |
| Signed-in devices | **16** |
| AI & MCP connections | **20** |

- **Why 365,000 ticks (owner, 16 Dec 2026):** an account with 2,000,000 made a 373 MB JSON export, which the server builds in memory: more than the API's 768 MB, so one download could stop the site for everyone. 365,000 is about 50 years for someone with 20 daily habits.
- **At a limit:** changing, archiving and deleting always work, and so does ticking until the log itself is full; only **adding** is refused (a new habit or restoring an archived one, a new routine, group, journal or prompt, a journal entry on a full day, one more logged day). REST answers `422` with a sentence such as *"You can have up to 512 active habits. Archive or delete a habit to add a new one."*; sync refuses just that row (reason `quota`, the same sentence) and saves the rest; MCP answers the sentence as a tool error.
- **Deleted rows:** deletion markers (kept 90 days) get room of their own: with them an account may hold 3 times each limit, and 100 journals. So *Replace all* fits even into a full account, twice within 90 days.
- **Devices:** a sign-in beyond 16 signs out the least recently used device; the hourly housekeeping does the same if a self-hosted server lowers the number, and records it in Recent activity. Signed-out phones keep unsynced changes.
- **Text lengths:** habit name 100 characters, description 2,000; routine name 60; a note on a habit's day or a day note 5,000; journal name 40; entry title 120; **entry text 50,000** (owner, 16 Dec 2026; was 10,000); 10 tags an entry of 1–30 characters; custom prompt 300; display name 100; AI connection name 60; password 8 to 200. Names and titles stand on one line: a line break typed into one is refused, and one that arrives from a phone or an imported file becomes a space.
- **Guests (`T8`):** the Android app holds guests to the same limits offline (a backup file over them can't be restored). Guest data moves into a **brand-new** account by sign-up (`main_journal_id` keeps the phone's main journal), or (since 15 Dec 2026, the owner's choice) into an **existing** account the guest logs in to, after asking: add the phone's data, use only the account's, or cancel. Either way it is an ordinary first sync with no exception to the server's limits; before adding to an existing account the phone checks that everything fits and moves nothing if it doesn't. An existing email at sign-up shows *"An account already exists on this email. Log in to it, or choose another."*

---

## Recent Activity, Security Emails & Server Errors

- **Recent activity (`Settings › Privacy & security`, both apps):** Lists sign-ins (`"from a new device"` when unknown), failed sign-ins (grouped per IP within 1 hour, e.g., `"3 failed sign-ins"`), password changes and reset requests, email-change requests and completions, device sign-outs (also those for the device limit), exports and imports, public deletion requests, and AI connection changes. Each row shows date + month + time, device, IP address, and `"this device"` when applicable. Settings shows the newest 5; **Show all activity** loads up to 90 days (included in JSON export; requires internet on Android).
- **Security emails & `"This wasn't me"`:**
  - Sent on **new-device sign-ins** only when enabled in **Settings › Privacy & security › Email me about new sign-ins** (off by default; never sent for an account's very first sign-in; Recent activity still records new devices regardless).
  - Always sent on **password changes** and (to the old address) **email changes**.
  - Every security email includes a 7-day single-use `"This wasn't me"` link (`/not-me`). Pressing its button **blocks the current password at once** (owner, 29 Dec 2026), signs out **every** device, cancels pending changes, puts the account back to the address that email was sent to if it has another one by now, forgets known devices, and emails a 6-digit password reset code to that address, never to another one. The code is entered right on that page. If that email is late, *Forgot password?* sends another straight away. The link itself never sets a password.
  - The link keeps working for its 7 days, whatever happens to the password or the email meanwhile. If its address has a confirmed account of its own by then, nothing is changed: the page says so, and the link works again once that account is deleted or has another address.
  - **The earliest address wins for those 7 days.** Once the account is back there, with such a link or by changing the email back in Settings, the links sent since to other addresses stop working. The address the account leaves by a change back in Settings is told about it in an email without a link.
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
  - What an account can hold: [Limits](#limits).
  - **1,200 requests/min** per account, **300 heavy requests/min** (stats/exports/imports), **6 imports/min** (the same file sent again with the same ID isn't counted) and one import at a time, **20 s/min** of stats/export CPU time (unchanged cached stats are free).
- **Per-address outer wall (nginx, IPv6 grouped by `/64`):**
  - Web pages (`/`): **20 req/s** (`burst=80`).
  - `/api/`: **25 req/s** (`burst=100`), **40** concurrent connections, **1 MB** max upload body (**16 MB** on `/api/import`).
  - `/api/auth/` reads: **30 req/min** (`burst=10`); `/api/auth/logout`: isolated **60 req/min** (`burst=20`).
  - Sensitive auth & Argon2 writes (`/login`, `/signup`, `/password/forgot`, `/password/code`, `/password/reset`, `/password`, `/email`, `/verify/resend`, `/delete/request`, `/delete`): strict **6 req/min** (`burst=5`, `Retry-After: 10`).
  - nginx error replies (`404`, `413`, `429`, `502`) emit `Cache-Control: no-store`.
- **Busy & timeouts:** Database statements time out at **10 s** (idle transactions at **30 s**); stats/exports run one at a time per API worker with a short queue, and imports one at a time on the whole server, in the background, with at most 10 waiting (so an import doesn't hold up other people's statistics), returning `503 "The server is busy. Try again in a moment."` instead of stalling other users.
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
| `HABITS_SESSION_DAYS` / `HABITS_MAX_DEVICES` | `14` / `16` | Idle session expiry (days) and signed-in devices per account |
| `HABITS_RESET_CODE_MINUTES` / `HABITS_RESET_CODE_TRIES` | `15` / `5` | Reset code TTL (min) and max wrong attempts |
| `HABITS_MAX_ACTIVE_HABITS`, `HABITS_MAX_HABITS`, `HABITS_MAX_CATEGORIES`, `HABITS_MAX_JOURNALS`, `HABITS_MAX_JOURNAL_ENTRIES_PER_DAY` | `512`, `1024`, `128`, `32`, `128` | Per-account limits ([Limits](#limits)), the same in the Android app |
| `HABITS_MAX_ENTRIES`, `HABITS_MAX_JOURNAL_ENTRIES`, `HABITS_MAX_JOURNAL_PROMPTS`, `HABITS_MAX_MCP_CONNECTIONS` | `365000`, `50000`, `100`, `20` | Per-account ceilings on logged days, journal entries, own prompts and AI connections |
| `HABITS_ACCOUNT_REQUESTS_PER_MINUTE`, `HABITS_ACCOUNT_HEAVY_REQUESTS_PER_MINUTE` | `1200`, `300` | Per-account total and stats/export request ceilings |
| `HABITS_ACCOUNT_STATS_SECONDS_PER_MINUTE` | `20` | Per-account stats/export compute budget (seconds/min) |
| `HABITS_STATEMENT_TIMEOUT_MS`, `HABITS_IDLE_IN_TRANSACTION_TIMEOUT_MS` | `10000`, `30000` | DB query and idle-transaction limits (ms) |
| `HABITS_MIN_ANDROID_VERSION`, `HABITS_MIN_WEB_VERSION` | `5.0.0`, `2.0.0` | Oldest supported client versions (older receive `426`) |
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
| `HABITS_STATUS_DIR` | none | Backup status folder (prod: `/status`, read-only) |
| `HABITS_DISCORD_WEBHOOK_URL`, `HABITS_ALERT_EMAIL` | none | Watchdog alert destinations (each off when empty) |
| `HABITS_ALERT_ERRORS`, `_ERROR_PERCENT`, `_DISK_PERCENT`, `_BACKUP_HOURS`, `_FAILED_SIGN_INS`, `_RESTARTS`, `_RESTART_MINUTES`, `_HOUSEKEEPING_HOURS` | `10`, `5`, `80`, `26`, `30`, `3`, `15`, `3` | Watchdog alert thresholds |
