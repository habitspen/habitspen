# Google Play Listing Kit (Ready to Paste)

Draft answers for the **free, open-source** Habits Pen (`com.habitspen.app`), checked 17 December 2026 for `4.0.9`, and line by line on 26 December 2026 for the Kotlin app `5.0.0`: no answer changed, because it has the same features and permissions and sends the same data to the same server. See [the closed-test checklist](play-closed-test.md) for the dashboard order, sign-in instructions and tester message. See [the release guide](play-store-release.md) for builds.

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
| **Tags** | Choose only matching options offered by Play, e.g. Productivity, Journal or Habit tracker. Leave unrelated tags blank. |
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
• Choose what each connection can read or change and revoke it in Settings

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

They were rendered by the Flutter app, whose screens the Kotlin app copies; Stage F's walk ([stage-f-compare.md](../plans/kotlin-android-rebuild/stage-f-compare.md)) says if one has to be taken again. That app and its picture tool are gone (last in commit `9482218`): take a new one on a phone, with sample data only. Check each one first: no debug banner, no real names or emails, dates with the month, and only screens that are in the uploaded build.

The tool rendered 1080 × 2400. Each prepared file in `screenshots/play-store/` is **1200 × 2400**. The outermost pixel column on each side continues the background for 60 px. The app image itself is unchanged. Both ratios fit the [standard phone screenshot limits](https://support.google.com/googleplay/android-developer/answer/9866151). Upload them in this order:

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

Its source is `screenshots/play-store/feature-graphic-source/feature.html`. To re-render it, put the Outfit/Urbanist TTFs from `frontends/android/core/designsystem/src/main/res/font/` (named as the page expects) in a `fonts/` folder beside it and `20-today-top-light.png` as `today.png`. Then run Edge headless with `--window-size=1024,500 --force-device-scale-factor=1 --screenshot=...`, and save the result as RGB (no transparency).

### App icon (512 × 512 PNG)

`screenshots/play-store/icon-512.png`, the launcher icon (made by a tool of the Flutter app, last in commit `9482218`; `frontends/browser/public/icon-512.png` is the same mark).

---

## App Content Answers

Policy › App content in Play Console.

| Section | Answer |
|---|---|
| **Privacy policy** | `https://habitspen.com/privacy` |
| **App access** | Some features need sign-in. Guest mode covers local tracking. Provide a dedicated verified account directly in Play Console for sync, account settings and AI connections. [Reviewer instructions](play-closed-test.md#sign-in-details) |
| **Ads** | No, the app has no ads |
| **Content rating** | All other app types (productivity). No built-in mature content, violence, sex, strong language, controlled substances, gambling, public posting, user-to-user chat, location sharing or purchases. Personal sync retrieves the user's own content. Read the precise questions before accepting the IARC terms. |
| **Target audience** | 13 and over (the privacy policy says it's not meant for children under 13); not designed to appeal to children |
| **News app** | No |
| **Health apps** | Proposed answer for a general planner and personal journal is no health features. Review the optional mood selector and statistics against [Google's categories](https://support.google.com/googleplay/android-developer/answer/14738291) before certifying. See below. |
| **Financial features** | None |
| **Government app** | No |
| **Data safety** | See below |
| **Account deletion** | Settings › Account › Delete account or `https://web.habitspen.com/delete-account` with email confirmation. Live content is removed on confirmation. Backups expire within 32 days. Session hashes remain up to 90 days so offline phones can clear their copies on reconnection. |
| **Exact alarm permission** (`SCHEDULE_EXACT_ALARM`) | Habits Pen is a habit tracker whose core feature is reminders the user sets for a routine or habit at an exact minute (Settings › Notifications). Each one rings at the time the user chose, also offline |
| **Foreground services / other sensitive permissions** | None. Other permissions: internet, notifications, restart reminders after reboot, vibration, fingerprint |

---

## Data Safety Answers

Based on [privacy and retention](privacy-and-retention.md) and [Google's definitions and CSV template](https://support.google.com/googleplay/android-developer/answer/10787469). Review the preview against the exact build before saving. The local CSV is a draft. The sample template omits some newer questions.

| Question | Answer | Why |
|---|---|---|
| Does the app collect or share user data? | Yes, collects | Accounts and synced habits and journal |
| Is all data encrypted in transit? | Yes | HTTPS everywhere; release builds refuse `http://` |
| Account creation | Username and password | Email serves as username. Confirm the email during registration. External assistant authorisation does not create a Habits Pen account. |
| Can users request account deletion? | Yes, in Settings or at `https://web.habitspen.com/delete-account` | Enter this URL in the account deletion field |
| Can users delete some data and keep the account? | Yes, individual items in the app | Use a partial-deletion URL only if it explains that option. The account deletion form removes the whole account. |
| Shared with third parties? | Proposed No | Service providers process data for Habits Pen. Confirm that third-party transfers including optional AI access are specifically requested and expected by the user or meet Google's disclosure and consent exception. Reassess any background sharing outside those choices. |
| How is each type handled? | Collected, optional, retained beyond the immediate request | All users can track locally as guests. Signing in enables collection. Google explicitly includes optional sign-in in its examples. |
| Personal info › Email address | Account management, app functionality, security | Sign-in, confirmation and reset emails, security notices |
| Personal info › Name | App functionality, account management | Optional display name |
| Personal info › User IDs | App functionality, account management, security | Account and session identifiers link sync and security events to an account |
| Financial info | Not collected | No purchases of any kind |
| App activity › Other user-generated content | App functionality | Synced habits, routines, check-ins, notes, journals, prompts, mood labels and tags |
| App activity › Other actions | App functionality, security | Settings shows account activity including sign-ins, security changes and imports. No tap or page-view analytics. |
| Device or other IDs | App functionality, security, account management | Random device identifier, device list, IP-based abuse limits and sign-in history |
| Location | Not collected | IP addresses are used for security only, never for location |
| Health and fitness | Review alongside Health apps | The optional mood is one of five labels from Great to Rough. Stats compares those choices with habit scores. The draft treats them as general journal content. If classified as health information, add Health info for app functionality and revisit the Health declaration and policy together. |
| Crash logs, diagnostics, analytics | Not collected | The app sends none; server errors stay on the server and in the error-report service |

- **Guest mode:** without an account, nothing leaves the phone, and Play counts only data sent off the device.
- **Backup and export files:** the phone saves exports where the user chooses. A signed-in import sends parsed records to the server, which is covered under user content.
- **Self-hosted servers:** users choose their own HTTPS server. Include this choice in the review of user-directed transfers.
