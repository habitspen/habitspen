# Habits Pen: App Overview for Agents

Context for an agent that has never seen Habits Pen, written for redesign work (especially the first screen after a fresh install). It describes **this repository as it is on 16 December 2026**: Android app `4.0.4+23`, web app `2.0.0`. The screenshots it points to show three kinds of user: someone who has just installed the app, someone two weeks in, and someone more than a year in.

If anything here disagrees with the code, the code wins. Detailed rules live in [behaviour.md](behaviour.md), [accounts-and-limits.md](accounts-and-limits.md) and [privacy-and-retention.md](privacy-and-retention.md).

---

## 1. What the Product Is

Habits Pen is a calm, honest habit tracker with a daily journal. People list habits, group them into **routines** (Morning, Evening, Gym…), tick them off each day, and see a daily score, streaks and trends. A journal sits beside the habits: several entries a day, each with an optional mood, tags, a reflection prompt and a link to one habit or routine.

- **Platforms:** an offline-first Android app (Flutter), a web app at `web.habitspen.com` (Next.js), and a one-page marketing site at `habitspen.com`. No iOS app.
- **Business model of this repo:** 100% free, ad-free, open source (AGPL-3.0). Every feature is unlocked for everyone: all 4 themes, multiple journals, AI & MCP connections. There are no plans, prices, trials or purchases.
- **Accounts are optional on Android.** A **guest** uses the whole app with data on the phone only, and can later log in or create an account and take that data along.
- **AI angle:** AI assistants (Claude, ChatGPT, Cursor, others) can connect over MCP and read or tick habits or add journal entries, with permissions the person controls. Nothing can be deleted through AI.
- **Tone:** plain and friendly. No guilt-tripping, no fake urgency, no promises of features that don't exist.

### Watch out: stale text in older docs

This repo is a public export of a private repo (`scripts/export_public_repo.py`). Several files still describe the private version's **Free/Pro/Lifetime plans, Google Play billing, `PLAN_LIMITS`, `shared/plan-limits.json`, "Pro themes", the Plan settings page and the limit/upgrade sheets**. That includes the root `AGENTS.md`, `frontends/*/AGENTS.md` and [ui-ux-brief.md](ui-ux-brief.md). **None of that exists in this code.** The real limits are generous safety ceilings in `backend/app/config.py`: 512 active habits, 128 routines, 32 journals, 128 journal entries a day. The Android app has its own lower ceilings in `lib/data/repository.dart`: 256 active habits, 64 routines, 8 journals, 32 entries a day. Also, the old brief calls the second tab "Habits"; it is now **Tiles** on both apps.

---

## 2. Core Ideas

| Idea | What it means |
|---|---|
| **Habit** | Something to do or avoid on chosen days. It has a name (≤ 60), an optional description (≤ 100), one of 81 icons (in 11 groups), one of 9 colours, an importance, a schedule, optional routines and an optional reminder of its own. |
| **Type: how you log it** (chosen once, locked afterwards) | **Check-off:** done or not. **Percentage:** 0–100% on a bar. **Avoid:** each day you confirm **Clean** or mark a **Slip**; an unconfirmed avoid day doesn't count as clean. |
| **Importance** | Low, Medium or High. High counts three times as much as Low in the daily score. |
| **Schedule** | Every day, weekdays, weekends, or chosen days. Days it isn't due never break its streak. |
| **Routine** | A named, coloured group of habits with an icon (sunrise, sun, moon, clock), an optional start and end time, ringing days, a sound (Sunrise, Chime, Soft bell, Marimba, Silent) and a vibration (None, Heartbeat, Pulse, Long wave, Rapid). A habit can be in several routines. The server and API call it a **category**; users always see **Routine**. |
| **Daily score** | One percentage per day: the importance-weighted average of that day's due habits. Shown as an orange ring. |
| **Perfect day** | Every due habit fully done. Gets a gold crown on the week strip and a one-time celebration (rings, flame, streak badge). |
| **Streak** | Due days in a row that the habit succeeded (shown with a flame and a number on its tile). Today never breaks a streak until the day ends. |
| **Archive vs delete** | Archive hides a habit from future days and keeps its history (shown as "History and streaks kept", with **Restore**). Delete removes it and its log. |
| **Notes** | A note on one habit on one day, and a note on a whole day. |
| **Journal** | Free writing with Markdown-style bold, italic and lists, a title, mood (Great, Good, Okay, Low, Rough), `#tags`, a prompt (24 built-in prompts plus the person's own) and a link to a habit or routine. Several journals are possible; the main one, "Journal", can't be deleted. Entries added by AI show a small *"Claude"* source label. |
| **Past and future days** | Past days can be opened and edited. Future days are view-only. |

---

## 3. Look and Feel

- **Four themes**, all free: **Light** *Grey mist* (the default), **Dark** *Graphite*, **Black** *True black for OLED*, **Liquid Glass** *Frosted, see-through*. The marketing site and info pages always stay Light.
- **One accent colour at a time:** Orange by default (`#EA580C`, `#FB923C` on dark), or Blue, Green or Magenta, picked per device. Routines, habits and journals use 9 fixed colours: blue, orange, aqua, yellow, magenta, green, violet, red, gray. Gold is only for perfect-day crowns.
- **Type:** *Outfit* for headings and big numbers, *Urbanist* for everything else. Nothing under 14 px, no 800 weight. Page titles end in an accent-coloured full stop ("Tiles.", "Stats."). Today's title is the short month ("Dec.").
- **Navigation:** a floating frosted 5-tab bar: **Today · Tiles · Journal · Stats · Settings**. A white pill glides to the active tab. Desktop web uses a dark left rail instead.
- **Accessibility:** WCAG AA contrast in all 4 themes, a **Reduce motion** setting, a **Celebrate perfect days** switch, and larger text sizes supported.
- **Feedback:** saves are instant. A rejected change is undone and explained in a toast. Undo toasts follow archiving.
- **Parity rule:** Android and web must show the same screens, behaviour, colours and wording, and dates always include the month.

---

## 4. The Three Personas and Their Screenshots

Generated by `frontends/mobile/tool/persona_screenshots_test.dart`, which renders the real Android screens (real fonts, Pixel 7 size, 1080 × 2400) with seeded data. The clock is pinned to **Wednesday 16 December 2026**, so every run gives the same pictures. The images live in `screenshots/personas/<persona>/`. That folder is git-ignored, so re-create it with:

```powershell
cd frontends\mobile
flutter test tool/persona_screenshots_test.dart --dart-define=SHOTS_DIR=C:/path/to/habitspen-public/screenshots/personas
```

`screenshots/personas/overview-<persona>.png` puts every image of a persona on one labelled sheet.

| Persona | Who | Data | Time of day |
|---|---|---|---|
| **1-new-user** | Fresh install, no account | Nothing. Then, after a few minutes, 1 routine and 3 habits | 09:05 |
| **2-two-weeks** | "Aisha", signed in, 15 days in | 2 routines (Morning 7–8 AM, Evening 9:30–10:30 PM), 6 habits of all three kinds, 4 journal entries, 2 notes, 5-day streaks, two crowns this week | 07:40 (Morning is under way) |
| **3-one-year** | "Bilal", signed in on phone and web, 400 days in | 5 routines (incl. weekdays-only and Mon/Wed/Fri), 12 active and 4 archived habits, 3 journals (Journal, Work, Gratitude) with ~265 entries, 2 own prompts, a 95-day streak, 2 AI connections | 20:50 (Wind down starts in 40 min) |

### Images

**1-new-user:** `01-welcome` · `02-log-in` · `03-sign-up` · `04-sign-up-check-email` · `05-today-empty` · `06-create-menu` · `07-new-habit`, `08-new-habit-lower` · `09-new-routine` · `10-tiles-empty` · `11-journal-empty` · `12-stats-empty` · `13-settings-guest` · `14-settings-guest-account` · `15-settings-guest-data` · `16-settings-appearance` · `17-today-first-habits`, `18-today-first-habits-lower` · `19-stats-day-one`

**2-two-weeks and 3-one-year (same tour):** `01-today-top` · `02-today-habits` · `03-today-bottom` · `04-today-routine-open` · `05-today-month-calendar` · `06-create-menu` · `07-tiles-habits`, `08-tiles-habits-lower` · `09-tiles-routines` · `10-habit-editor`, `11-habit-editor-lower` · `12-habit-page`, `13-habit-page-lower` · `14-journal`, `15-journal-lower` · `16-journal-switcher` · `17-journal-composer` · `18-stats` · `19-stats-trends` · `20-stats-by-habit` · `21-stats-mood` · `22-settings` · `23-settings-appearance` · `24-settings-notifications` · `25-settings-privacy` · `26-settings-data` · `27-settings-ai`

**3-one-year only:** `28-tiles-archived` · `29-journal-search` · `30-theme-light-today`, `30-theme-dark-today`, `30-theme-black-today`, `30-theme-glass-today`

---

## 5. Screens (Android, as rendered)

### 5.1 First run: welcome and account screens (`1-new-user/01`–`04`)

- **Welcome** (the very first screen after install): the Habits Pen logo and name, the headline *"One small habit a day."*, the line *"Track habits, routines and a journal. Start now, or use your account."*, two **equal black buttons**, **Start without an account** and **Log in / Sign up**, and under them *"Without an account, your habits stay on this phone only."* The lower half of the screen is empty. There is no preview of the app, no feature list, no tour and no setup step.
- **Log in / Sign up** is one screen with a sliding **Log in | Sign up** switch. Log in: *"Welcome back."*, email, password (with a show/hide eye), **Forgot password?**, and a small **Self-hosted server** link (point the app at your own server). Sign up: *"Start fresh."*, optional name, email, password (*"At least 8 characters"*), and the Terms/Privacy line.
- **After sign-up:** *"Check your email."* with the address, a 24-hour link, **Back to log in** and **Send it again in 60s**. The account works only after the emailed link is opened.
- **Forgot password:** email → a 6-digit code typed into six boxes → a new password.
- Also: **Welcome back** (a short screen while the first sync runs), *"Moving your phone's data…"* (guest to account), the fingerprint **lock screen**, and *"You were signed out"*.

### 5.2 Today (home), `05`, `17`, `18` and `01`–`06` of the others

From the top:
1. **Header:** the big month title ("Dec."), a **calendar** button that folds a month calendar open under the header, and the **score ring** (shows "–" when nothing is logged yet).
2. **Week strip:** Monday to Sunday, today in a black circle, gold crowns over perfect days. It follows your finger to other weeks. A **Today** pill appears when you're elsewhere.
3. **Routine carousel:** one large card per routine, in its colour, centred on the routine happening now. It shows the icon, name, a status pill (*"1 left"*, *"Starts in 40 min"*, *"Done"*, *"Later"*), the time window (*"9:30 – 10:45 PM · 1 h 15 m"*) and *"2 of 3 habits · Tap to open"*. Tapping opens it in place into a tickable list of its habits. Dots plus a **Current** button jump back to now.
4. **Habits** grid with **Edit layout:** two columns of tiles, each with an icon, name, flame + streak number and a control. A **compact** tile is half width; a **wide** tile spans both columns. Check-off tiles have a round tick; percentage tiles show "80%" and a slider bar; avoid tiles have **Clean** and **Slip**. Tapping a tile's body opens the habit page. Habits not done yet come first with no heading; done ones sit under a **Completed** heading whose arrow folds them away. Edit layout makes tiles jiggle so they can be resized and moved, each within its own part, with a floating **Done** in place of the +.
5. **Write about today:** a centred pill that opens the journal composer (*"Write about today · 2"* once there are entries).
6. A floating orange **+** opens the **Create** menu (blurred background): **Routine** *"Timed group of habits"* or **Habit** *"Something to do or avoid"*.

- **Empty (fresh install):** the routine carousel is missing, and a grey card says *"No habits yet — add your first habit"*, *"Habits you add show up here, ready to tick off."*, with a black **New habit** button. Most of the screen is blank.
- **First day with habits** (`17`): the ring shows 20, the Morning card says *"Done · 1 of 1 habit"*, and new tiles show streak 0 or 1.

### 5.3 Habit and routine editors (`07`–`09`, `10`–`11`)

Bottom sheets with **Cancel**, a title and **Add/Save**. **Habit editor (Android 4.0.8):** a live preview tile, then Name, Type (Tick off / Percentage / Avoid, locked after creation), Icon (81 in 11 groups: group chips over a 6-across grid, the picked icon's name on the right, any icon's name on long-press), Colour (9) and Days. **More options** (folded, with a one-line summary) holds Description, Importance (*"Counts 2× in your daily score."*), Routines and its own Reminder. New habits get a full-width tile on Today without being asked (resize it with Edit layout). When editing: **View history & stats**, **Archive habit** and **Delete habit**. **Routine editor:** a live preview card, Name, Start time, Habits, Icon (Auto + 20 routine icons) and Colour; **More options** holds End time, ringing days, Sound and Vibration (with previews). The web editor still shows every field at once (follow-up). Leaving with unsaved changes asks first.

### 5.4 Tiles (`07`–`09`, `10-tiles-empty`, `28`)

The management tab. The title *"Tiles."* with *"12 active habits"*, a **+**, and a **Habits | Routines** switch.
- **Habits:** **Reorder**, then one row per habit: icon, name, a line like *"Every day · Percentage · Morning, Deep work"* or *"Mon, Wed, Fri · Check-off · Gym"*, and importance dots. At the bottom, **Archived · 4** opens rows with **Restore**.
- **Routines:** one row per routine with *"6:00–7:30 AM · 3 habits · rings every day"*, a dashed **New routine** row, and a line explaining ringing.
- **Today's timeline** (under both lists): every routine in time order on a vertical line, each with status (*"1 left"*, *"Done"*, *"Later"*) and its habits as tickable chips.
- **Empty:** *"No habits yet. Add your first habit to start tracking your daily score and streaks."* plus **New habit**, and *"No routines scheduled for today."*

### 5.5 Habit page (`12`–`13`)

A back link (*"Today"*), **Edit**, the big name, *"Every day · Check-off · High importance · Since 11 November 2025"*, routine chips, and four tiles: **Current streak** (black), **Best streak**, **30-day completion**, **Days completed**. Below: a swipeable month calendar (Done in orange, Missed, Not due), **Completion** bars for the last 7 / 30 / 90 days, **Notes** (tap one to jump to its day), and **Journal entries** linked to the habit with **Write entry**.

### 5.6 Journal (`11-journal-empty`, `14`–`17`, `29`)

The title *"Journal."* with a dropdown arrow (switch journals), *"All journals · 266 entries"*, **search** and **filter** buttons. Entries are grouped by day. Each day header shows the date and that day's habit result (*"Yesterday, 15 Dec · 100% · 10 of 10 done"*). Each entry shows its time, a mood dot, the prompt (orange), the text, then *"Rough · #work · #stress"* plus its linked habit or routine and journal. A floating pencil writes a new entry.
- **Journal switcher** (sheet): **All journals** with a count, one row per journal (colour dot, count, edit pencil), **New journal**.
- **Composer** (full-screen "focus writer"): **Cancel**, a journal picker, **Add**; the date and time (*"Today, 16 Dec · now"*, can be backdated); Title; *"What's on your mind? Type #tag to tag it. - for a list."*; a bottom toolbar: **Bold · Italic · Underline**, then **Mood · Link · Prompt · #** (on Android behind **…**).
- **Search:** *"Search entries, prompts, or #tags"*, with a result count.
- **Empty:** centred, with no box: *"Your journal is empty"* plus **New entry** (or *"No matches"* plus **Clear filters** when filtered).

### 5.7 Stats (`12-stats-empty`, `19-stats-day-one`, `18`–`21`)

*"Stats."* with *"Through 16 December 2026 · averages use completed days"*. Four tiles: **Today** (black, *"6 of 11 done"*), **7-day average** (with *"+3 pts vs prior 7 days"*), **30-day average**, **Longest streak** (and which habit). A month calendar shaded from grey to five oranges by score (tap a day to open it). **Trends:** 7 / 30 / 90 days, a daily-score line plus an orange 7-day average, touch to read a day. **Completion by habit — last 30 days:** a coloured bar per habit with *"10-day streak · best 12"*. **Mood & Journal — last 30 days:** entries per mood and the average habit score on those days.
- **Empty:** *"Nothing to show yet. Create a habit and log a few days to see your progress."* On day one: a score of 20, dashes for the averages, *"Longest streak 1 day"*.

### 5.8 Settings (`13`–`16`, `22`–`27`)

A profile card (an initial in an orange circle, name, email), then rows: **Account · Appearance · Notifications · Privacy & security · Data & sync** (*"Up to date"*) **· AI & MCP** (*"Enabled"*) **· About** (*"4.0.4"*). Each opens its own page.
- **Account:** name, email, change email, password, sign out, delete account.
- **Appearance:** a 2 × 2 theme grid, **Celebrate perfect days**, **Motion** (Match device / Reduce), **Vibrate on ticks**, **High refresh rate**, **Lighter effects** (`4.0.9`: plainer effects and 60 Hz, on by default on phones weaker than a Galaxy A15). Appearance is kept on the phone, not synced.
- **Notifications:** permission status (*"Reminders are on"*), **What rings** (every routine and habit reminder in time order, with sound and days), **Change times on Habits**.
- **Privacy & security:** **Lock with fingerprint**, **Email me about new sign-ins**, **Signed-in devices · 2 of 8** (sign out one or all others), **Recent activity**.
- **Data & sync:** sync status and **Sync now**; **Export everything (JSON)**, **Export habits log (CSV)**, **Export journal (CSV)**, **Import data (JSON, CSV, Loop)**; a note that the web can do the same.
- **AI & MCP:** the server URL (`https://web.habitspen.com/mcp`) with **Copy URL**, quick setup tabs (Claude, ChatGPT, Cursor, Antigravity, Other MCP apps) with numbered steps, then **Connected apps & keys** with per-connection permission switches and revoke.
- **Guest version** (`13`–`15`): the profile card reads *"Guest on this phone · No account · this phone only"* with **Log in** and **Create account**. Account explains where guest data lives. Data & sync becomes **Backup file** (save, restore, export, import, *"Anyone with this file can read your habits and journal."*), **Cloud sync** (log in or create an account; *"This phone's data comes with you"*) and **Delete guest data**. AI & MCP shows *"Needs account"*.

---

## 6. What a New User Meets Today (input for the welcome redesign)

Facts from `1-new-user`, not decisions:
1. The welcome screen asks for a choice (guest or account) before showing anything the app does. Both buttons look identical, and the only explanation of the difference is the small grey line underneath.
2. **Start without an account** lands straight on an empty Today: the week strip, a "–" score ring, one empty-state card and the journal row. No routine card, no examples, no suggested habits, no explanation of routines, scores or streaks.
3. The only guidance is *"No habits yet — add your first habit"* and the create menu's subtitles. **Routine** is offered first in that menu.
4. The habit editor is long. It asks for icon, colour, logging type, importance, days, routines and reminder up front (with defaults set), so a first habit can be saved after typing only a name.
5. Tiles, Journal and Stats all have their own empty-state cards. Stats needs a few days of data before it says anything.
6. Notification permission isn't asked during first run. Android asks the first time a reminder is turned on and saved in an editor. The fingerprint lock is found later in Settings › Privacy & security.
7. A guest's data is only on the phone until they create an account or save a backup file.

Redesign constraints: guests must still be able to use everything without an account. Keep the 4 themes, the 4 accent colours, the fonts and the ≥ 14 px rule. Any new screen must also be built on the web app (parity).

---

## 7. Web App (`frontends/browser/`)

Next.js 16 (App Router, Cache Components), React 19, TanStack Query. Plain CSS (`hp-*` classes); Tailwind only for its reset; no component library; custom SVG charts. pnpm only.
- **Signed-in pages** `(app)/`: Today (`/`), Tiles (`/habits`), habit page (`/habits/[id]`), Journal, Stats, Settings (`/settings/[group]`, incl. `ai`). The same 5 tabs and behaviour as Android. On desktop: a left rail, two-column and (≥ 1800 px) three-column layouts. Keyboard shortcuts on Today (← → change day, T for today).
- **Account pages** `(account)/`: login, signup, forgot/reset password, verify and confirm email, delete account, *not me*, *not signed up*, and `/oauth/authorize` (the consent screen when an AI app connects).
- **Info pages** `(info)/`: privacy, terms, help, android. **Marketing site** `site/` is served on `habitspen.com` by host routing (`src/proxy.ts`).
- The web app has no guest mode: it always needs an account. Imports and exports are in Settings › Data & sync.
- Key libraries: `src/lib/api.ts` (typed client), `queries.ts` (optimistic updates), `habits.ts` (scoring mirror), `routine.ts`, `importers/`.

## 8. Android App (`frontends/mobile/`)

Flutter, offline-first. Every change goes to local SQLite first (`lib/data/local_db.dart`, `repository.dart`, schema v9), then `sync_service.dart` uploads and downloads in the background. Modes: signed out, **guest** (never calls the server), signed in. Reminders are local notifications per routine, with their own channels, sounds and vibrations. Also: a fingerprint lock, guest backup files (JSON), importers (Habits Pen JSON, CSV, Loop Habit Tracker `.csv`/`.zip`), and moving guest data into a new or existing account. The UI is in `lib/ui/` (`today_*.dart`, `habits_screen.dart` = Tiles, `journal_*.dart`, `stats_*.dart`, `settings_*.dart`, `welcome_screen.dart`, `login_screen.dart`). The server URL is fixed at build time, but a user can choose a self-hosted server on the log-in screen.

## 9. Backend (`backend/`)

Python 3.14, FastAPI, synchronous SQLAlchemy on PostgreSQL 18 (psycopg 3), Alembic migrations `0001`–`0024`, uv.
- **Routers:** `auth` (login, logout, me, password, sessions, activity), `account` (signup, email verify, reset codes, change email, delete, *not me*), `habits` (categories = routines, habits, reorder, entries, days, day notes), `journal` (journals, prompts, entries), `stats` (scores, per-habit, mood, JSON/CSV exports), `imports`, `sync` (`POST /api/sync`), `oauth` (OAuth 2.1 for AI apps), `mcp_settings` (connections and personal keys).
- **MCP server** (`app/mcp/`, at `/mcp`): 15 tools (`get_today`, `list_habits`, `list_routines`, `get_stats`, `log_habit_entries`, `create_habits`, `update_habits`, `create_routines`, `update_routines`, `archive_habits`, `list_journals`, `list_journal_entries`, `get_mood_stats`, `list_journal_prompts`, `add_journal_entries`). Per-connection permissions, batch caps, append-only journal, no delete tools.
- **Rules:** `services/store.py` is the only code that writes user data (the same rules for REST and sync). `services/scoring.py` is the scoring source of truth. The API connects as a least-privilege role with forced row-level security. It is a two-process server, so shared state lives in PostgreSQL. Older apps stay supported down to `min_android_version` `4.0.0` / `min_web_version` `2.0.0`. Deleted data is kept for 90 days for offline sync, then purged.
- **Production:** blue/green Docker Compose behind nginx, read-only containers, WAL-G encrypted backups (`deploy/`, [../self-hosting.md](../self-hosting.md)).

## 10. Tests and CI

| Suite | Command | What it covers |
|---|---|---|
| Backend (~590 tests incl. parametrised) | `cd backend; uv sync --locked; .venv\Scripts\python -m pytest` + `devdb.py check-migrations` | API, sync rules, RLS/security, two-account isolation of every route, MCP protocol/permissions, imports, retention, logs never leaking secrets, random-input fuzzing, shared scoring cases |
| Web (~440 unit tests + lint + build) | `cd frontends\browser; pnpm lint; pnpm test; pnpm build` | Scoring mirror, timeline, contrast/a11y, journal, importers, marketing page |
| Web E2E (223 browser checks) | `backend\.venv\Scripts\python scripts\test_web_e2e.py --built` | Real browser against a temporary server: every screen, 4 themes, desktop layouts, OAuth consent |
| Android (~485 unit/widget tests) | `cd frontends\mobile; flutter analyze; flutter test` | Scoring cases, repository, local DB, sync, guest move, reminders, backups/imports, every screen's widgets, smoothness budgets |
| Android live sync (15) | `backend\.venv\Scripts\python scripts\test_live_sync.py` | The phone's sync code against a real throwaway server |
| Screenshots | `flutter test tool/screenshots_test.dart` (every screen, 4 themes) and `tool/persona_screenshots_test.dart` (the three personas above) | Visual review, not pass/fail |
| Ops runners | `scripts/test_production_stack.py`, `test_nginx.py`, `test_flood.py`, `test_alerts.py`, `test_load.py`, `test_attacks.py`, `scan_vulnerabilities.sh` | Deploy rehearsal, headers, rate limits, alerts, k6 load, OWASP pass, CVEs |

**Shared fixtures** in `shared/`: `scoring-cases.json` (generated, never hand-edited; all three apps must agree), `routine-cases.json`, `journal-prompts.json`, `import-cases/`. **CI** (`.github/workflows/ci.yml`): server tests, web checks, Android checks, phone sync against a real server, web E2E, image build + Trivy scan, then deploy from `main` only. Test counts come from [../architecture/testing.md](../architecture/testing.md) and drift slightly between docs.

## 11. Rules Any Redesign Must Respect

1. **Scoring never changes** (`scoring.py`, `scoring.dart`, `habits.ts` must agree with `shared/scoring-cases.json`).
2. **Android and web stay in step:** same screens, wording, colours, and dates with the month.
3. **Guests keep the full app offline**, and their data is never wiped without asking.
4. **No advertising of unbuilt features** (widgets, iOS, watch, desktop app…).
5. **Design system:** 4 themes, 4 accent colours, the 9 palette colours, Outfit + Urbanist, ≥ 14 px text, WCAG AA in every theme, Reduce motion respected.
6. **Sync compatibility:** only add fields to the API; never rename or remove them.

## 12. Read Next

[../README.md](../README.md) (documentation hub) · [behaviour.md](behaviour.md) · [../architecture/mobile-architecture.md](../architecture/mobile-architecture.md) · [../architecture/web-architecture.md](../architecture/web-architecture.md) · [../architecture/backend-data-and-sync.md](../architecture/backend-data-and-sync.md) · [../architecture/testing.md](../architecture/testing.md)
