# Data Retention, Exports & Privacy Facts

Canonical reference for deletion semantics, data exports, and what the live server stores and for how long.

> **Keep in sync with `/privacy`:** The public privacy policy at [frontends/browser/src/app/(info)/privacy/page.tsx](../../frontends/browser/src/app/%28info%29/privacy/page.tsx) (`https://habitspen.com/privacy`) is written from the table below. Whenever one changes, update the other.

---

## Deletion & Offline Purge Behaviour

- **Deleting means deleted:** Deleting a habit (with its log), routine/category, logged entry, or note immediately wipes its text and settings on the server (and on each phone at its next sync). Only a blank marker remains (random ID or day, deletion timestamp, and for a habit its kind and start date) so offline phones learn of the deletion.
- **90-day marker purge:** Hourly housekeeping removes deletion markers older than **90 days**. If a phone edits something offline that another device deleted (within 90 days), the newest timestamp still wins, though a revived habit returns without its old log.
- **A phone offline for more than 90 days (Android):** When it syncs again, the server detects it missed purged markers and instructs it to start fresh: the phone keeps and uploads its offline changes, re-downloads everything live, and drops items deleted elsewhere. An offline edit to an item deleted and purged >90 days ago loses (the item stays deleted, and **Settings › Data & sync** notes `"1 change couldn't be saved on the server: It was deleted on another device."`). A phone offline >14 days signs back in first while keeping its offline changes.

---

## Data Exports (Web & Android, Settings › Data & sync)

- **JSON export:** Full account snapshot — profile, routines/categories, groups, habits, logged entries, day notes, journals, journal entries, custom journal prompts, AI/MCP connection metadata (with the app's client ID and the last IP; never secret hashes), signed-in devices (with last IP), emailed links' purposes and timestamps (never secrets), Recent activity, and how each import of the last 7 days went (`imports`: state, size, counts, times, device, IP; never the file). `tests/test_retention.py` fails for a column that nobody decided about.
- **CSV export:** 11 columns: `day,habit,kind,value,note,routines,weight,color,icon,tile_size,group`. Several routines share a cell with `;` between them; inside a name, `;` is written `\;` and `\` is written `\\`.
- **Journal CSV export:** 11 columns: `day,journal,entry_at,mood,tags,linked_type,linked_name,prompt,source,title,body` (formula-escaped like the habits CSV).
- **Spreadsheet formula safety:** A CSV cell that a spreadsheet could run as a formula is prefixed with `'`, so it shows as plain text: one that starts with `=`, `+`, `-` or `@`, also behind spaces, or with a tab (`\t`), line feed (`\n`) or carriage return (`\r`). A cell that already has a `'` there gets a second one, and the website's import takes one off again.
- **What each file brings back:** [behaviour.md](behaviour.md#settings), *Data & sync*.

---

## What Is Kept, and for How Long (Privacy Policy Facts)

*"Removed"* means deleted from the live database; encrypted backup copies expire up to ~32 days later (see **Backups** below). Durations reflect default server settings.

| Data | Kept | Why |
|---|---|---|
| **Account:** email address, optional display name, Argon2 password hash (never plaintext), creation time, confirmation flag | Until account deletion (unconfirmed sign-ups removed after 7 days) | Signing in |
| **User content:** routines (name, icon, colour, start & end time, weekdays, sound, vibration, order); groups (name, order); habits (name, description, icon, kind, importance, schedule, reminder time, tile size, routines, group, colour, order, start & archive dates); entries (value + note per habit/day); day notes; journals (name, colour, main flag, order); journal entries (journal link, title, body, day & time, optional mood, tags, habit/routine link, prompt snapshot, AI `source_label`); custom reflection prompts | Until user deletes item or account | Core app functionality |
| **Optional AI & MCP connections:** connection name, OAuth client ID / prefix, SHA-256 hash of token/key (never plaintext), chosen permissions, created/last-used timestamps, last IP; short-lived PKCE OAuth codes (hashed) | Until user revokes or deletes account (revoking stops access immediately; revoked/unused connections purged after 90 days; OAuth codes purged after 1 day). Data is never sent to AI unless user authorizes a connection | User-authorized MCP integrations |
| **Deleted items** | Text/settings wiped immediately; blank marker kept 90 days, then purged within the hour | Syncing deletions to offline devices |
| **Signed-in devices:** device name (e.g. `"Pixel 7"`, `"Edge on Windows"`), platform, browser User-Agent, last IP address, sign-in & last-used timestamps, session token hash | While signed in (expires after 14 days idle or manual sign-out); removed 30 days after ending | Device list in Settings; recognising known IPs for sign-in limits |
| **Emailed links & codes:** SHA-256 hash of secret/code, purpose, sent/expiry/used timestamps; new address for email changes; the address a `"This wasn't me"` link was sent to; hashed requester IP for sign-up confirmations (`"I didn't sign up"`) | Until used or expired (15 min reset codes; 30 min–24 h links; 7 days `"This wasn't me"` links), purged within the hour (used verify links stay until expiry) | Verification, password reset, email change, public deletion |
| **Rate-limit counters:** SHA-256 hash of IP and/or tried email, count, timestamps | At most 1 day after last attempt (30 days for monthly email-change cap) | Slowing brute-force guessing and floods |
| **Email anti-abuse:** UTC day's email counts; hashed address that clicked `"I didn't sign up"`; hashed reported/blocked IPs & escalation step | Day counts: until the end of the next UTC day; refused address: 30 days; report: 1 day; IP block: block length; step history: 90 days after last block | Stopping spam and email-quota abuse |
| **Recent activity:** sign-ins, failed sign-ins, password/email changes (with new email), reset & deletion-link requests, sign-outs, exports, imports; timestamp, device, platform, IP, and hashed device ID for sign-ins | 90 days, purged within the hour (or immediately on account deletion) | Security audit trail in Settings; new-device email alerts |
| **Imports into an account:** the file as it arrived (`import_files`); the record of the import (`imports`): state, size, times, how many rows of each kind, the reason if it was refused (it can name a habit), device, platform, IP | File: until its import ends (done, refused, cancelled or given up; at most about an hour), then deleted; the table isn't written to the WAL and is empty after a restore. Record: 7 days after the import ended, purged within the hour | Importing in the background, and showing how it went on every device |
| **Deleted account** | Everything removed immediately; only session token hashes kept 90 days (`deleted_account_sessions`) | Telling offline signed-in phones to wipe their local copy |
| **Server logs:** method, path, status, duration, request ID (no IP, bodies, emails, tokens, or notes); error stack traces; watchdog findings | Log rotation cap: max 50 MB per container (5 × 10 MB), typically days to weeks | Operations & debugging |
| **Error reports (Sentry):** exception + stack, route (no query), release, request ID; scrubbed (no user, IP, cookies, headers, body, locals, or secret-like text) | Per Sentry plan retention; stored in Sentry EU region | Fixing crashes |
| **Monitoring counts:** aggregate per-minute request, 5xx, and failed sign-in counts (no IPs/accounts); process starts; watchdog alerts | Counts 2 days, starts 30 days, alerts until superseded | Watchdog Discord/email alerts (never name individuals) |
| **nginx access logs** (server `/etc/logrotate.d/nginx`, Ubuntu default checked 19 Nov 2026): IP, timestamp, path (without what follows the `?`, such as words searched for in the journal; the same for the page it came from), User-Agent, request ID. The error log names the whole address of a request nginx couldn't answer, except for journal searches | Rotated daily, kept 14 days (compressed after day 1) | Operations & abuse investigation |
| **Emails (Resend):** recipient address & email content (containing short-lived link/code) | Server stores nothing once sent. Resend retains email + content + delivery events for 30 days (+ 7 days backups) **in the United States** regardless of sending region (Resend terms, Nov 2026; open/click tracking disabled). Links/codes expire in 15 min–24 h, `"This wasn't me"` links after 7 days | Delivering account & security emails |
| **Backups (Backblaze B2, client-side encrypted):** full database snapshots + WAL archives | 30-day object lock (Governance), lifecycle hides at day 31 and deletes at day 32 (~32 days max) | Disaster & point-in-time recovery |
| **On the phone (Android):** local SQLite copy of account data + random device ID in encrypted storage | Account data until sign-out or deletion (blanked on delete); device ID until app uninstall | Offline functionality & known-device detection |
| **Guest on the phone (Android, no account):** habits, routines, logs, notes, journals and journal entries in the phone's local SQLite only | Stays on the phone only; nothing is sent to the server until the guest taps **Log in** or **Create account** and its data moves into that account (then as account data above). Removed by **Delete guest data** or uninstalling the app | Using the app without an account |
| **Backup file (Android guests):** `habits-pen-backup-YYYY-MM-DD.json`, the same content as the JSON export (no profile, devices or activity), unencrypted, saved where the user picks through Android's file picker | Until the user deletes the file; Habits Pen never uploads or reads it unless the user restores from it | Keeping or moving a guest's data |
| **In the browser:** httpOnly session cookie, `habits_device` cookie (400 days, `/api/auth` only), and `localStorage` display preferences (theme, accent colour, `celebrations=off`, `motion=reduce`, folded lists; legacy dark-look keys auto-cleaned) | Session cookie until sign-out/expiry; device cookie 400 days; preferences until cleared | Staying signed in, known-device detection, UI preferences |

---

## Additional Operational Privacy Notes

- **PostgreSQL storage reuse:** Old versions of updated/deleted rows remain on disk inside PostgreSQL heap files until routine `VACUUM` reuses space (usually minutes to hours); they are unreadable through the app.
- **Restoring from backup:** A point-in-time restore reverts the database to that moment, bringing back items and accounts deleted *after* that time. After an intentional rollback, manually re-delete any data or accounts deleted since that timestamp ([../operations/backups-and-restore.md](../operations/backups-and-restore.md)).
- **Data outside the EU:** Emails and recipient addresses are stored by Resend in the United States (named in `/privacy` for EU users). Resend can stop retaining message bodies (keeping delivery metadata only) after a month on a paid plan upon request to support. Server (Contabo) and backup (Backblaze B2) locations follow their EU regions.
