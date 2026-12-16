# Product Behaviour

Complete user-facing behaviour of **Habits Pen** across the web app (`web.habitspen.com`), the public site (`habitspen.com`), and the offline-first Android app (`3.1.0+`).

For account lifecycle, security emails, rate limits, and server settings, see [accounts-and-limits.md](accounts-and-limits.md). For deletion retention, exports, and privacy facts, see [privacy-and-retention.md](privacy-and-retention.md).

---

## Core Habit & Scoring Rules

- **Habit types:**
  - *Check-off:* Done (`100`) or not done (`0`/unlogged).
  - *Percentage:* Enter `0` to `100%` (dragging back to `0%` clears the entry to unlogged so live streaks don't snap to `0`).
  - *Avoid:* Explicitly confirm each day that you stayed clean (`100`), or mark a slip (`0`). An unlogged day does **not** count as clean (counts `0` and breaks streak after the day ends). Re-tapping an active `Clean` or `Slip` pill clears the entry back to unlogged. Editor hint: `"Confirm each day that you stayed clean, or mark a slip."`
- **Schedule:** Every day, or chosen weekdays. Changing weekdays applies from that day onward; earlier days keep the schedule they had. A habit's schedule never holds two segments starting on the same day (the server keeps only the segment listed last so all three scoring copies agree).
- **Daily score:** Importance-weighted average of habits due that day (`Low = 1`, `Medium = 2`, `High = 3`). Check-off / clean counts `100`, percentage counts the entered value, unlogged / slipped counts `0`. A day is **perfect** (gold crown, 100% celebration, perfect-day streak) only when `due > 0` and every due habit achieved exact `100` (never `99.95%` rounded).
- **Streaks:** Consecutive scheduled days with a success (percentage habits succeed with any progress `> 0`). Unscheduled days never break a streak, and today does not break a streak until the day ends.
- **Past & future days:** Past days can be opened and edited. Future days are strictly read-only previews and cannot be logged.
- **Archive & Delete:**
  - *Archive* stops a habit from being due while keeping its history in past scores.
  - *Delete* removes the habit and its entire log (values and notes) immediately (see [privacy-and-retention.md](privacy-and-retention.md)).
- **Scoring single source of truth:** Identical rules live in [backend/app/services/scoring.py](../../backend/app/services/scoring.py) and [frontends/mobile/lib/core/scoring.dart](../../frontends/mobile/lib/core/scoring.dart), mirrored in [frontends/browser/src/lib/habits.ts](../../frontends/browser/src/lib/habits.ts) for instant optimistic UI updates. All three suites test against the 122 server-generated cases in [shared/scoring-cases.json](../../shared/scoring-cases.json) (written by `backend/tests/scoring_cases.py`, never edited by hand), and `scripts/test_live_sync.py` compares server vs. phone figures directly.

---

## Offline Sync, Compatibility & Reminders

- **Offline-first (Android):** Every edit saves to local SQLite first and syncs when online. Conflicting edits to the same record resolve newest-wins (`updated_at`). Uploads split into chunks of up to 500 rows (~512 KB); downloads arrive in pages of up to 1,000 rows; lost replies are safely retried.
- **One set of rules:** Server validation applies identically to REST and sync: no logging more than 1 day ahead of server UTC date, habit kind never changes, check/avoid values are `0` or `100` only, dates within `2000–2100`, and strict bounds on all numbers/text. Database `CHECK` constraints enforce the core rules as a second wall.
- **Refused changes (Android):** A bad row is rejected individually while the rest of the upload saves. The phone stops retrying that row (replacing with the server's version or removing its local copy if none exists) and displays the count and reason in **Settings › Data & sync** until dismissed or re-synced manually.
- **Older app versions & Update required:** Both apps send `X-Habits-Client` on every request. Fields an older app omits stay untouched on the server rather than resetting to defaults. Apps below the server's minimum version (`3.0.0` Android / `1.4.0` web, since Plans Prompt 08) receive `426 Update required`:
  - *Android:* Shows a card on Today (`"Update required. Install the latest version of Habits to keep syncing."`) and continues working offline until updated.
  - *Web:* Covers the page with `"Update required"`, `"Reload the page to get the latest version of Habits."`, and a **Reload** button.
- **After a server backup restore (Android):** Phones detect the new database identity automatically:
  - Restored to **latest** (after server loss): phones re-upload everything they hold to recover recent changes, then re-download.
  - Restored to an **earlier time** on purpose: phones discard changes undone by the restore, keep only never-uploaded changes, and re-download.
- **Reminders (Android):**
  - Configured per **routine** (days, sound, vibration) and optionally per **habit**.
  - A timed routine with ≥1 chosen day and ≥1 active habit rings on each chosen day where at least one member habit is due, naming those due habits, using its chosen sound (**Sunrise**, **Chime**, **Soft bell**, **Marimba**, or **Silent**) and vibration (**None**, **Heartbeat**, **Pulse**, **Long wave**, or **Rapid**; `Silent + None` shows a banner only).
  - Untimed (`"Any"`), 0-day muted, or empty routines stay silent. Per-habit reminders ring independently on due days.
  - Tapping a notification opens Today (or the habit's page for a habit reminder). Scheduled locally so they work offline and survive reboots and timezone/clock changes. Android exact-minute delivery requires allowing on-time reminders in **Settings › Notifications**.
  - Both apps' **Settings › Notifications › What rings** list every ringing routine and habit reminder in time order; tapping a row opens its editor.
- **Fingerprint lock (Android):** **Settings › Privacy & security › Lock with fingerprint**. Prompts for fingerprint (or phone PIN/pattern) on every open/resume and blanks the recent-apps preview. Toggling it prompts first; stored locally and cleared on sign-out.

---

## Guest Mode (Android, `3.0.0+`)

- **Welcome screen:** A fresh install (or a phone after sign-out) opens on two equal buttons, **Start without an account** and **Log in / Sign up**, above *"Without an account, your habits stay on this phone only."* Start without an account goes straight to an empty Today.
- **What a guest gets:** The full offline app (Today, Habits, Journal, Stats, reminders, fingerprint lock, Appearance) at the **free** limits from `shared/plan-limits.json` (24 active habits, 6 routines, 1 journal, 3 journal entries a day). A guest never contacts the server: no sync, no *"You were signed out"*. Limit sheets offer **Create a free account** instead of Upgrade.
- **Guest Settings:** The profile card reads **Guest on this phone · No account · this phone only**. the card also holds **Log in** and **Create account** (one **Log in to finish** while a sign-up waits for its link). **Account** explains this and offers the same two buttons; **Plan** shows Free usage and **Create a free account to go Pro** (opens Create account, never the paywall); **Privacy & security** shows only the fingerprint lock (devices and activity need an account); **AI & MCP** says *"Needs an account and Pro."*; **Data & sync** holds the backup file, Log in / Create account and **Delete guest data**.
- **Backup file:** **Save a backup file** writes `habits-pen-backup-YYYY-MM-DD.json` through Android's own file picker (no storage permission), in the shape of the web JSON export plus `"format": "habits-pen-backup", "version": 1`. **Restore from a backup file** checks every row with the server's rules and asks *"Replace everything on this phone with this backup?"* before replacing everything at once and rescheduling reminders. An unreadable, foreign or newer file shows *"This file isn't a Habits Pen backup this app can read."*; one over the free limits shows *"This backup holds more than the free plan includes (24 active habits, 6 routines, 1 journal, 3 journal entries a day), so it can't be restored here."* before any question. Both change nothing. The controls carry *"Anyone with this file can read your habits and journal."* Signed-in phones keep the web export note instead.
- **Create account (`T8`):** Opens **Sign up** (*"Create an account." / "Free. Everything on this phone moves into it."*), sending the phone's main journal ID so the new account's main journal is the phone's own. An address that already has an account shows *"An account already exists on this email. Log in to it, or choose another."* with a **Log in** link. After sign-up the phone stays a guest (showing the pending address) until the address is confirmed and that account logs in. Then *"Moving your phone's data to your account…"* shows while every record uploads once, keeping its ID; afterwards the phone is an ordinary signed-in phone and signs out like any other. Cancelling, failing or being offline at any step leaves the guest and its data untouched.
- **Log in to an existing account (owner's choice, 15 Dec 2026):** Opens **Log in** (*"Log in." / "Your habits on this phone can come with you."*). After the password is accepted, a phone with nothing on it simply signs in. Otherwise a card asks *"Bring this phone's data?"* (*"This phone has 24 habits, 6 routines and 250 journal entries. Add them to you@example.com, or use only what is already in that account."*): **Add them to my account** checks the account has room (if not, nothing moves and the card says e.g. *"Your account has room for 4 more habits; this phone has 10. Nothing was moved."*), then moves everything in like a new account; the phone's journal entries go into the account's main journal and a day note on both sides keeps both texts. **Use only my account's data** asks again (*"Remove this phone's data?"*, with **Save a backup file**) and then removes the phone's data. **Cancel** ends that sign-in and leaves the guest as it was. **Delete guest data** still returns to the welcome screen.

---

## Routines & Icons

*(Called "collections" until 24 Nov 2026; the API and database still use `categories` internally.)*

- Habits can belong to **zero, one, or multiple routines** (e.g., *Drink water* in both *Morning* and *Midday*).
- Each habit picks one of **24 icons** (14 original + `workout`/`dumbbell`, `meal`/`utensils`, `prayer`, `laptop`, `money`/`wallet`, `medicine`/`pill`, `cleaning`/`broom`, `walking`/`walk`, `study`/`graduation`, `flame`; leaving it unset picks one of the 24 automatically).
- Each routine has a name, one of the **9 Habits Pen colours** (dual Light/Dark hex pairs; `gray` draws real neutral grey), an optional start time (15-minute stepper or exact-minute input; untimed shows `"Any"`), an optional **end time** (showing time range + duration on Snap Cards), an optional **icon** (`Auto`, `Morning`, `Day`, `Evening`, `Any time`), and — when timed — `"Rings on"` weekdays, sound, and vibration (`None` for sound only).
- A timed routine with no active habits never rings and shows `"Won't ring without habits"` in **Habits › Routines**.
- Deleting a routine detaches it from its habits without deleting those habits. Older phones keep syncing safely without wiping icons, extra routines, or routine reminder settings.

---

## Journals

- Every account has a **main journal** named `"Journal"` (orange) created automatically at sign-up, plus optional extra journals (1 on Free, up to 8 on Pro; each with a 1–40 character name and one of the 9 Habits Pen colours). The main journal can be renamed and recoloured, never deleted (*"Your main journal can be renamed but not deleted."*).
- **Quiet Journal & Focus Writer (web & Android):** Tappable `"Journal."` header opens the **Journals sheet** (switcher + New/Edit journal); right **Search** & **Filter** buttons; day headers with daily score (`"Today, 8 Dec · 60% · 3 of 6 done"`); entry rows with time, mood dot, optional **Title**, 2-line (or 4-line untitled) Markdown preview, mood/link/journal/`#tag` meta, and orange AI dot (`Added via <source>`). Tapping opens the full-height **Entry sheet** (Edit & instant Delete with 4.5 s Undo). **Focus Writer** offers date toggle, borderless `Title`, prompt quote, Markdown `Body` with inline `#tag` extraction, and `Mood · Link · Prompt · #` toolbar (plus `"N of 3 today"` counter on Free). Deleting a secondary journal confirms *"Delete 'Work' and its 42 entries?"*. Everything works offline on Android.
- Every journal entry belongs to one live journal (omitting `journal_id` lands in the main journal) and can be moved between live journals. Deleting a secondary journal deletes and blanks all of its entries; custom reflection prompts and mood statistics work across all journals (with optional per-journal filtering).

---

## Screens & Visual Design

### Look, Navigation, Dates & Appearance

- **4-Theme Habits Pen design (web `1.5.0` & Android `3.1.0+`):** **Light** (*Grey mist*, Free), **Dark** (*Graphite*, Free), **Black** (*True black for OLED*, Pro), and **Liquid Glass** (*Frosted, see-through* with 3-glow backdrop & blur, Pro). Accent `#EA580C`/`#C2410C` in Light and `#FB923C` in Dark/Black/Liquid Glass; **Outfit** for display headings/tabular numbers, **Urbanist** for copy, never weight `800`, strict `≥ 14 px` text floor everywhere. Saved locally per device (surviving sign-out); Free/Guest accounts can preview Black & Liquid Glass inside **Settings › Appearance** (auto-reverts on leave).
- **Getting around:**
  - *Phones (Android & mobile web `<1024px`):* Floating frosted 5-tab bottom bar (`Today · Tiles · Journal · Stats · Settings`, `52×30` icon-only sliding pill, `14 px` labels, per-tab micro-animations, hidden on Settings sub-pages) over a `120 px` progressive blur strip.
  - *Desktop web (`≥1024px`):* `88 px` left rail with Habits Pen mark, the 5 destinations, and account initials at the bottom (linking to **Settings › Account**).
  - Unsaved errors revert the UI and show a `#0A0A0A` toast at the bottom (`4.5 s`, or `6.5 s` for noted-habit Undo).
- **Dates:** Always include the month (and 4-digit year whenever ambiguous or outside the current year) across week strips, calendars, heatmaps, habit pages, notes, and Recent activity. Weeks start on Monday everywhere. Web Today keyboard shortcuts: `←` / `→` move a day, `T` returns to today.
- **Motion & Appearance:** **Settings › Appearance** provides the 2×2 **Theme** picker, **Celebrations** (`"Celebrate perfect days"`, on by default; off holds the flame and streak badge still) and **Motion** (`"Match device"` or `"Reduce"` for fades only / `0 ms` under OS Reduce Motion), plus **Haptics** (`"Vibrate on ticks"`) on Android. Stored locally per browser/phone.

### Today

- **Responsive layouts:** Single column on phones (`<1024px`); two columns on desktop web (`≥1024px`: title across top, Habits masonry left, Week + stacked full-width Snap Cards + `"Write about today"` right, with clean right-gutter clearance for the Create FAB); `4`-column masonry at `≥1200px` (`max-width 1840 px` at `≥1800px`).
- **Above-the-fold phone layout:**
  1. Short month + orange `.` (`"Dec."`), optional `--rev` **Today** pill when away, raised `44 px` Month calendar toggle, Pro diamond button, and `56 px` **Score ring** (no `%`).
  2. Swipeable 7-day week strip (4 weeks ahead, dynamically back through earliest history, gold crown on exact `100%`, `--rev` selected date circle) that smoothly unfolds into the **Month calendar** (`400 ms` height + fade). On Android (16 Dec 2026; the web follows later) the strip and the calendar follow the finger, the neighbouring week or month slides in beside them (never on top), the calendar's height glides between 5 and 6 rows, picking a day keeps the calendar open, and the **Today** pill slides back to this week (and this month, calendar still open). Past days stay editable; future days show `"Future days are view-only previews."`
  3. Horizontal **Routine Snap Cards** carousel (centred on next routine, `82%` width on phone / stacked full-width on desktop, `13%` tint, live countdown `"Starts in …"` / `"N left"` / `"✓ Done"` / `"Later"`, start–end range + duration or `"Any"`, tap header to expand in-place habit rows).
  4. Two-column masonry habit grid (compact half-width or wide full-width tiles with role-filled icons, animated lit/unlit `🔥` streaks, Check `40 px` TickCircle, 5%-step Percent fill bar, or Clean/Slip sliding pill). Tapping a tile body opens that habit's page. **Edit layout** jiggles tiles, toggles compact/wide sizes, and supports pointer drag FLIP reordering (plus `‹ ›` move buttons).
  5. Dashed `"Write about today"` row (with live `"N entries"` count) and floating `56×56` **Create FAB** opening a 2-row menu (**Routine**, **Habit**; no Tasks).
- **Empty & error states:** `"Rest day — nothing scheduled"` (0 due), `"No habits yet — add your first habit"` (new account), or error + **Try again** on failed load.
- **100% Celebration (today only):** Crossing into exact `100%` (confirmed by server on web) animates 3 shockwave rings, 5 rising embers, and a corner flame on the `56 px` Score ring plus a `"N-day streak"` toast (consecutive exact-`100%` days ending today; nothing-due days neither break nor add). Plays once per new crossing; past `100%` days keep only their crown.

### Tiles & Editors

- **Tiles tab (`/habits` / `Tiles`):** `"Tiles."` + `"N of 24 active habits"` (Free), raised `+` button, 2-way sliding `Habits | Routines` segmented control (no `Tasks`), **Reorder** (`≥2` habits), `Archived · N` fold, and **Today's timeline** vertical rail at the bottom of both segments (live-ticking habit chips synced with Today). All `+` buttons stay enabled so the **Free plan limit** sheet is always reachable on the 25th active habit, restoring at the limit, 7th routine, 2nd journal, 4th entry of a day, or moving an entry into a full day.
- **Habit editor:** Live preview, code-point-counted Name, optional single-line Description (100 typed / 2000 server), 24 role icons, 9 dual-tone colours (`5 + 4` centred), locked `"How you log it"` after creation (`"To log it differently, make a new habit."`), Importance, `"Due on"` (effective today), `"Part of routines"`, own Reminder (15-min stepper + tap time for exact minute), `"Tile on Today"` (`Half` / `Full`), `"View history & stats"`, instant Archive with Undo, and Delete with confirmation.
- **Routine editor:** Live Snap Card preview, Name, `"Start time"` switch + stepper, optional `"End time"` switch + stepper, 5-choice `"Icon"` (`Auto`, `Morning`, `Day`, `Evening`, `Any time`), Card colour, `"Rings on"` days (when timed; 0 days mutes and hides Sound/Vibration), `"Habits in this routine"`, `"Sound"` (live audio preview), `"Vibration"` (`None` + 2×2 grid), and Delete with confirmation.
- **Unsaved changes guard:** Cancel, backdrop click, Escape (web), Android Back, swipe-down (Android), and desktop item switching prompt `"Discard unsaved changes?"`.

### Stats & Habit Detail Page

- **Stats:** `"Stats."` with `"Through <day> <Month> <Year> · averages use completed days"`, 4 count-up tiles (Today, 7-day full-day average + delta vs. prior 7 days, 30-day average, Longest current streak), swipeable Monday-first month calendar on phones (on Android the next month slides in with the finger; 6-shade scale: neutral grey `0%` + 5 orange shades `1%–100%`, outlined nothing-due, orange ring today, tap day for **Open day**), ~53-week year heatmap on desktop/ultra-wide with multi-year `< 2025 | 2026 >` switcher, 7/30/90 **Trends** chart (grey daily line with nothing-due gaps, orange 7-day average + fill, Day-1 empty state, lone-day dots, touch read-out / hover tooltip, **Show as table** newest-first on every size), and **Completion by habit** (percentage habits honestly show 30-day average `average_30`).
- **Habit page (`/habits/<id>` / Android `HabitDetailScreen`):** Contextual Back (`Today`/`Stats`/`Habits`), **Edit**, 4 summary tiles (`30-day average` / `Days with progress` for percent habits), swipeable month calendar (clean 2-state `Done / Missed / Not due` legend for binary habits, 6-shade legend for percent; tap day for **Open day** and inline **Add note** / **Edit note** on logged days), 7/30/90 bars, and clickable notes list (tapping selects that day on this page's calendar). Un-ticking a habit with a note on Today shows `"Cleared <habit> and its note"` with 6.5 s **Undo** restoring both value and note.

### Settings

Eight groups in the same order across both apps (black profile card + 7 rows on phones, sub-pages with orange full stop; 8 gliding pill tabs over one card on desktop web; list + card + `"At a glance"` on ultra-wide):

1. **Account:** Profile (name — clearable back to blank — email, Change email), Password, Sign out, Delete account (shows Google Play cancellation warning + link when `has_active_subscription` is true, also on `/delete-account`).
2. **Plan:** Shows current plan card (**Free**, **Pro · Monthly**, **Pro · Yearly**, **Pro · Free trial until …**, **Lifetime**, **Pro (gift)**), over-limit banner when a downgraded account exceeds free limits (`"You're over the free plan's limits. Everything you have stays — you just can't add more until you upgrade or remove some."`), 5 usage bars (Active habits, Routines, Journals, Journal entries today, Signed-in devices), compact Free/Pro live-feature comparison, USD/PKR prices (monthly, yearly, lifetime), **"Upgrade in the Android app"** (to `/android`) + *"Pro bought on your phone works here too."* for Free accounts on web (or **Upgrade** on Android, opening the upgrade sheet), and **Manage subscription in Google Play** (`manage_url`) for subscribers. Android also checks plan limits locally before saving so offline users get the limit sheet immediately instead of a refused row later.
3. **Appearance:** Celebrations, Motion (`"Match my device"` / `"Reduce motion"`), Haptics (Android; web notes where it is).
4. **Notifications:** Android permission status + **What rings** (tappable time-ordered list of ringing routines and habit reminders on both apps).
5. **Privacy & security:** Fingerprint lock (Android; web notes where it is), New sign-in emails, **Signed-in devices · N of M** (this device first), Recent activity + **Show all activity**.
6. **Data & sync:** Sync status/controls + `web.habitspen.com` export note on Android; JSON, daily log CSV & journal CSV (with `journal` column) export buttons on web.
7. **AI & MCP:** Hosted MCP server URL (`https://web.habitspen.com/mcp`), quick setup guides (Claude, ChatGPT, Cursor, Antigravity, Other MCP apps), connected OAuth apps & Personal Access Keys (secret shown once), live per-connection permission toggles, and one-tap Revoke. On Free accounts, both web and Android dim the section under *"AI connections are a Pro feature."* with an upgrade CTA (**Upgrade in the Android app** on web, **Upgrade** on Android), existing connections show **"Paused — needs Pro"** while Revoke still works, and `/oauth/authorize` refuses with the same note instead of Allow.
8. **About:** Privacy policy, Terms of use, Help & support (`support@habitspen.com`), Open-source licences, Version.

### Signed-Out Pages, Opening Behaviour & Main Website

- **Opening the web app:** Opens straight onto the white page with no startup splash and no loading spinner. If signed out from another device, content stays invisibly hidden (`visibility: hidden`, max 10 s safety net) until `/api/auth/me` answers, then redirects to `/login` so the app never flashes. Android opens immediately offline and switches to login with `"You were signed out"` at its next sync.
- **Signed-out pages (web & Android):** Follow the device's saved theme (`Light` / `Dark` / `Black` / `Liquid Glass`, `U4`) with `"Log in"` / `"Sign out"` wording. Single `"Log in | Sign up"` toggle switches in place (`"Name (optional)"` opens, staggered slide + blur swap; no duplicate bottom button). Desktop web (`≥900px`) splits with floating collage and `"Build the habits you keep."`; ultra-wide (`≥1800px`) uses three columns capped at 2280 px. Android first shows the welcome screen (see **Guest Mode**), fixes server URL to `https://web.habitspen.com`, and shows a themed `"Welcome"` / `"Welcome back"` sync screen on login. Info pages stay forced Light: `/privacy`, `/terms`, `/help`, `/android`.
- **Main website (`habitspen.com`):** Static white landing page (nav, hero with phone preview & floating badges, platform strip, feature cards incl. the Journal and the AI connection, dark 3D routines showcase carousel, 3-step How it works, a **Free · Pro · Lifetime** pricing section (prices from `src/lib/pricing.ts`, USD by default and PKR in the `Asia/Karachi` time zone, a USD / PKR toggle, *"7-day free trial"* on Pro, *"Buy in the Android app"* instead of a buy button, Google Play's local-price footnote), a 6-question FAQ (from `src/lib/site-faq.ts`, the same list as the JSON-LD), orange CTA band, footer with `support@habitspen.com`). Nothing unbuilt is advertised (`T10`), and the Android app is *"coming to Google Play soon"* until the owner confirms a public test has started. `/terms` has **Plans and payments** (`T11`), `/privacy` covers purchases, guest mode and backup files, `/help` answers upgrading, cancelling, restoring, guest → account and backup files. Auth/app paths (`/login`, `/signup`, `/today`, `/settings/*`) on `habitspen.com` redirect to `web.habitspen.com`.
