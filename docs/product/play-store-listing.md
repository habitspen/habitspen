# Google Play Listing Kit (Ready to Paste)

Everything the owner pastes into Play Console for the **free, open-source** Habits Pen (`com.habitspen.app`, `4.0.5+24`): store listing, graphics, App content answers and Data safety. Written 14 December 2026 (updated 16 December 2026) from what the app does today. Builds, uploads and the order of steps: [play-store-release.md](play-store-release.md).

**Rules for this listing (owner, 14 Dec 2026):**
- Say it's free, ad-free and open source, with the GitHub link.
- **No donation links** (Patreon, Buy Me a Coffee, GitHub Sponsors, Substack), in the listing or in the app. Google Play is strict about apps pointing to payments outside Google Play.
- Advertise only what's built. No widgets, desktop app, watch app, iOS or web payments ([roadmap-after-launch.md](roadmap-after-launch.md)).
- No promotional words in the name or short description ("Free", "No ads", "Best", "#1", prices, rankings).

Before pasting, check every line is still true in the build being uploaded. Character counts were measured by script.

---

## Store Listing (Grow › Store presence › Main store listing)

| Field | Paste this |
|---|---|
| **App name** (≤ 30) | `Habits Pen: Habit Tracker` (25 characters) |
| **Short description** (≤ 80) | `Tick off habits, plan routines with reminders and keep a journal, even offline.` (79 characters) |
| **App category** (Store settings) | Productivity |
| **Tags** | Habit tracker, Productivity, Journal |
| **Email** | `support@habitspen.com` |
| **Website** | `https://habitspen.com` |
| **Privacy policy** | `https://habitspen.com/privacy` |

### Full description (≤ 4,000 characters; this text is 2,307)

```text
Habits Pen is a simple, private habit tracker. Tick off your habits, plan your day in routines that remind you, write a few lines in your journal, and watch your streaks grow. Every feature is included, there are no ads, and the app is open source.

THREE KINDS OF HABITS
• Check-off habits for the things you do every day
• Percentage habits for things you do partly, like reading 20 pages
• Avoid habits that count the days you stay clear of something

ROUTINES THAT REMIND YOU
• Group habits into routines with a start and optional end time, an icon, and the days they're due
• See what's next on Today and on Today's timeline
• Each routine can ring with its own sound and vibration pattern, even offline
• Give a single habit its own reminder time too

A SCORE THAT'S FAIR
• Every day gets a score weighted by how much each habit matters to you, so one hard day doesn't undo a good week
• Streaks, calendars and stats for every habit and routine

A JOURNAL BESIDE YOUR HABITS
• Write in Markdown with optional titles, moods and #tags, or link an entry to a habit or routine
• 24 built-in reflection prompts, or write your own
• Up to 32 journals, each with its own colour
• Mood stats show how your mood lines up with your habit score

WORKS OFFLINE, WITH OR WITHOUT AN ACCOUNT
• Everything is saved on your phone first and works without signal
• Start without an account: your data stays on this phone
• Create an account to sync with the web app at web.habitspen.com, or connect to your own self-hosted Habits Pen server

YOUR DATA, YOUR WAY
• Export everything as JSON or CSV whenever you like
• Import from a Habits Pen backup, a CSV spreadsheet or Loop Habit Tracker
• Delete your account at any time, in the app or on the web

CONNECT YOUR AI ASSISTANT
• Connect Claude, ChatGPT, Cursor or another MCP app to your habits
• You choose what each connection may do, and it can never delete anything

MADE TO FEEL CALM
• Four themes: Light, Dark, OLED Black and Liquid Glass
• Fingerprint lock (or your phone's PIN)
• No ads, no tracking, no analytics, nothing sold

OPEN SOURCE
Habits Pen's code is public under the GNU AGPL v3.0, so anyone can check what it does or run their own server: github.com/habitspen/habitspen

Privacy policy: https://habitspen.com/privacy
Questions: support@habitspen.com
```

---

## Graphics

Ready-made files are in the git-ignored folder `screenshots/play-store/` at the repo root (re-create them with the commands below).

### Phone screenshots (8)

Made by `cd frontends\mobile; flutter test tool/screenshots_test.dart` (written to `build/screenshots/`, sample data only). Check each one first: no debug banner, no real names or emails, dates with the month, and only screens that are in the uploaded build.

The test renders 1080 × 2400 (9 : 20), but Play refuses phone screenshots whose long side is more than twice the short side. So each file in `screenshots/play-store/` is widened to **1200 × 2400**: the outermost pixel column on each side is stretched 60 px, which continues the background. The app image itself is unchanged. Upload them in this order:

| # | File in `screenshots/play-store/` | Made from | Shows |
|---|---|---|---|
| 1 | `1-today.png` | `20-today-top-light.png` | Today: routine card, score ring, habit tiles |
| 2 | `2-today-liquid-glass.png` | `20-today-top-glass.png` | The same screen in Liquid Glass |
| 3 | `3-tiles-habits.png` | `21-tiles-habits-light.png` | Every habit with kind, schedule and routine |
| 4 | `4-timeline-dark.png` | `21-tiles-timeline-dark.png` | Today's timeline in Dark |
| 5 | `5-habit-detail.png` | `21-habit-detail-light.png` | A habit's streaks and calendar |
| 6 | `6-journal.png` | `22-journal-light.png` | The journal with moods and #tags |
| 7 | `7-stats.png` | `23-stats-light.png` | Score averages, streak and month calendar |
| 8 | `8-themes.png` | `23-appearance-light.png` | The four themes in Settings › Appearance |

Play has no caption field for screenshots; the order tells the story.

### Feature graphic (1024 × 500, PNG, no transparency)

`screenshots/play-store/feature-graphic.png`: white background, ink `#0A0A0A`, one orange accent `#EA580C`, Outfit headline **"Build the habits you keep."**, the logo and wordmark on the left, the Today screen on a tilted phone on the right with the orange tick badge. Text and logo stay at least 60 px from every edge (Play may crop or overlay). No prices, no "free", no rankings, no other companies' logos.

Its source is `screenshots/play-store/feature-graphic-source/feature.html`. To re-render it, put the Outfit/Urbanist TTFs from `frontends/mobile/assets/fonts/` in a `fonts/` folder beside it and `20-today-top-light.png` as `today.png`. Then run Edge headless with `--window-size=1024,500 --force-device-scale-factor=1 --screenshot=...`, and save the result as RGB (no transparency).

### App icon (512 × 512 PNG)

`screenshots/play-store/icon-512.png`, the launcher icon (`flutter test tool/icons_test.dart` makes it; `frontends/browser/public/icon-512.png` is the same mark).

---

## App Content Answers

Policy › App content in Play Console.

| Section | Answer |
|---|---|
| **Privacy policy** | `https://habitspen.com/privacy` |
| **App access** | "All or some functionality is restricted": explain that **Start without an account** opens every screen with no log-in, and give a reviewer test account (email + password of an account made for Google, with a few habits) for sync and the web app |
| **Ads** | No, the app has no ads |
| **Content rating** | Category: Utility, productivity, communication or other. Answer **No** to violence, sexual content, language, controlled substances, gambling. Users can't talk to or share content with each other; no location sharing; no purchases of digital goods |
| **Target audience** | 13 and over (the privacy policy says it's not meant for children under 13); not designed to appeal to children |
| **News app** | No |
| **Health apps** | No, not a health app (habit tracking and a journal; no medical claims) |
| **Financial features** | None |
| **Government app** | No |
| **Data safety** | See below |
| **Account deletion** | In the app (Settings › Account › Delete account) and on the web without logging in: `https://web.habitspen.com/delete-account`. Deletion is immediate; encrypted backups expire within 32 days |
| **Exact alarm permission** (`SCHEDULE_EXACT_ALARM`) | Habits Pen is a habit tracker whose core feature is reminders the user sets for a routine or habit at an exact minute (Settings › Notifications). Each one rings at the time the user chose, also offline |
| **Foreground services / other sensitive permissions** | None. Other permissions: internet, notifications, restart reminders after reboot, vibration, fingerprint |

---

## Data Safety Answers

Taken from what the app and server do today ([privacy-and-retention.md](privacy-and-retention.md)). Check Play's own help text for wording changes while filling it in.

| Question | Answer | Why |
|---|---|---|
| Does the app collect or share user data? | Yes, collects | Accounts and synced habits and journal |
| Is all data encrypted in transit? | Yes | HTTPS everywhere; release builds refuse `http://` |
| Can users ask for their data to be deleted? | Yes: in the app and at `https://web.habitspen.com/delete-account` | Deletion is immediate |
| Shared with third parties? | No | The hosting, backup, email and error-report companies act as service providers for Habits Pen |
| Personal info › Email address | Collected, required; account management, app functionality, security | Sign-in, confirmation and reset emails, security notices |
| Personal info › Name | Collected, optional; app functionality | Optional display name |
| Financial info | Not collected | No purchases of any kind |
| App activity › Other user-generated content | Collected, required; app functionality | Habits, routines, entries, notes, journals and journal entries (text, mood, tags) |
| App activity › Other actions | Not collected | No analytics |
| Device or other IDs | Collected, required; security, account management | Random device ID and sign-in IP addresses (device list, Recent activity, rate limits) |
| Location | Not collected | IP addresses are used for security only, never for location |
| Health and fitness | Not collected | The journal mood is the user's own words, declared as user-generated content (re-check Play's definitions) |
| Crash logs, diagnostics, analytics | Not collected | The app sends none; server errors stay on the server and in the error-report service |

- **Guest mode:** without an account, nothing leaves the phone, and Play counts only data sent off the device.
- **Backup and export files:** saved only where the user chooses with Android's file picker; the app never uploads them.
- **Self-hosted servers:** data goes to the server the user typed in, which Habits Pen doesn't run. Mention it in the description, not in Data safety.
