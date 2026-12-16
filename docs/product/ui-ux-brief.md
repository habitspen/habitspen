# Habits Pen — Product Brief for UI/UX Work

A text-only description of **Habits Pen**: what it does, every screen, and how people move through it. Written for a designer or design agent who has never seen the app. It describes the app as it is on 8 December 2026. Items marked **(planned)** are agreed but not built yet.

The exact wording rules, numbers and edge cases live in [behaviour.md](behaviour.md), [accounts-and-limits.md](accounts-and-limits.md) and [privacy-and-retention.md](privacy-and-retention.md). If this brief and those files disagree, those files win.

---

## 1. What the Product Is

Habits Pen is a personal habit tracker with a daily journal. People list the habits they want to keep, group them into **routines** (Morning, Evening, Workout…), tick them off each day, and see a daily score, streaks and trends. A journal sits beside the habits so people can write about their day, tag a mood, and link an entry to a habit.

- **Platforms:** an Android app (works fully offline, syncs when online), a web app at `web.habitspen.com` (phone and desktop browsers), and a one-page marketing site at `habitspen.com`. No iOS app yet.
- **Audience:** individuals who want a calm, honest tracker. Launch on Google Play is planned for mid-January 2027, for a small audience (hundreds to about a thousand people at first), with Pakistan as an important market (prices are also shown in PKR).
- **Tone:** plain, friendly, honest. No guilt-tripping, no fake urgency, no promises of features that don't exist.
- **AI angle:** people can connect AI assistants (Claude, ChatGPT, Cursor and others) to their account so the assistant can read their habits, tick them, or add journal entries, with permissions the person controls.

## 2. Core Ideas a Designer Needs

| Idea | What it means for the user |
|---|---|
| **Habit** | Something to do (or avoid) on certain days. Has a name, optional one-line description, one of 24 icons, one of 9 colours, an importance, a schedule, and optionally a reminder. |
| **Three ways to log a habit** (chosen once, locked afterwards) | **Check-off:** done or not. **Percentage:** 0–100% with a slider (5% steps). **Avoid:** each day you confirm **Clean** (stayed away) or mark a **Slip**. An avoid habit that isn't confirmed doesn't count as clean. |
| **Importance** | Low, Medium or High. High habits weigh three times as much as Low ones in the daily score. |
| **Schedule** | Every day or chosen weekdays. A habit isn't "due" on other days, and those days never break its streak. |
| **Routine** | A named, coloured group of habits with an optional start time (or "Any"). A habit can sit in zero, one or several routines. A timed routine can ring a reminder on chosen days with a chosen sound and vibration (Android). In the server and API this is called a "category"; users always see "Routine". |
| **Daily score** | One percentage per day: the importance-weighted average of that day's due habits. |
| **Perfect day** | Every due habit fully done (exactly 100%). Gets a gold crown on the week bar, a celebration animation, and counts toward a "perfect-day streak". |
| **Streak** | Days in a row a habit succeeded on the days it was due. Today never breaks a streak until the day is over. |
| **Archive vs delete** | Archive hides a habit from future days but keeps its history in past scores. Delete removes the habit and its whole log. |
| **Notes** | A short note can be attached to a single habit on a single day. |
| **Journal** | Free-writing entries, several a day, each with optional mood, tags, a reflection prompt, and a link to one habit or one routine. People can have more than one journal (Pro). |
| **Past and future days** | Past days can be opened and edited. Future days are view-only previews. |

## 3. Plans and Limits

Everything except a few limits and AI connections is free.

| | Guest (planned, Android only) | Free account | Pro / Lifetime |
|---|---|---|---|
| Active habits | 24 | 24 | 256 |
| Routines | 6 | 6 | 64 |
| Journals | 1 | 1 | 8 |
| Journal entries per day | 3 | 3 | 32 |
| Signed-in devices | this phone | 2 | 8 |
| Cloud sync & web app | No | Yes | Yes |
| AI connections | No | Paused | Yes |

- **Prices:** Pro $2/month or $12/year (Rs 150 / Rs 1,000), each with a 7-day free trial; Lifetime $40 (Rs 3,500), one-time.
- **Paying happens only in the Android app** through Google Play **(Android purchase screen planned)**. The web shows the plan, the prices and an **"Upgrade in the Android app"** button. Pro belongs to the account, so it works everywhere.
- **Hitting a limit:** "Add" buttons never go grey. Pressing one at the limit opens a **Free plan limit** sheet comparing Free and Pro numbers, with an upgrade action and **Not now**.
- **Going back to Free:** nothing is hidden or deleted. People can still tick, edit, archive and delete everything; they just can't **add** more until they're under the limit. A banner in Settings › Plan explains this. AI connections show **"Paused — needs Pro"**.

## 4. Look and Feel Today

The current design system is called the **Habits Pen design**. A designer may propose changes, but the owner set these rules deliberately:

- **White and calm:** white pages (a very light grey `#F7F7F8` behind white cards on desktop), near-black ink `#0A0A0A`, and **one orange accent** (`#EA580C` for shapes, `#C2410C` for orange text). Routines and journals pick from 9 fixed colours. Gold is used only for perfect-day crowns.
- **Type:** *Outfit* for headings and big numbers, *Urbanist* for everything else. Nothing smaller than 14 px, no extra-bold (800) weight. Page titles end with an orange full stop ("Today.", "Habits.", "Stats.").
- **Retired on purpose:** an older dark "glass" look, gradients, and a user-chosen accent colour. A future dark mode is on the wish list but must follow the same rules.
- **Same app everywhere:** the Android app and the web app must have the same screens, behaviour, colours and wording. Dates always show the month (and the year when it isn't the current one). Weeks start on Monday.
- **Accessibility:** colour contrast meets WCAG AA; there's a **Reduce motion** option and a setting to turn off celebrations; keyboard shortcuts on web Today (← → to change day, T for today).
- **Feedback:** saves are instant. If the server refuses a change, the screen undoes it and a black toast appears at the bottom. Undo toasts appear after archiving and after clearing a habit that had a note.
- **No loading screens:** the web app opens straight onto the page; the Android app opens immediately from its offline copy.

## 5. Navigation

Five destinations: **Today, Habits, Journal, Stats, Settings**.

- **Phones (Android and phone-width web):** a floating dark bottom bar with an icon and a label for each tab. The active tab has a white box that glides between tabs. The bar hides on Settings sub-pages.
- **Desktop web (1024 px and wider):** a black 88 px rail on the left with the Habits Pen mark at the top, the destinations in the middle (active tab: white circle and orange dot), and the person's initials at the bottom (opens Settings › Account).
- **Very wide screens (1800 px and wider):** most pages switch to three columns.
- Habit pages and editors open on top of the current tab and come back to it ("Back to Today", "Back to Stats", …).

## 6. Screens

### 6.1 Today (home)

The daily check-in screen. On a typical phone (390×844), from the top:

1. **Header:** the date, the heading ("Today." or the weekday name when looking at another day), a **+** button (new habit), and one orange ring showing the day's score ("60%"). On the web the header also has a round **Quick journal** button; on Android the same shortcut is a **"Write a quick journal note"** row below the habit grid (it shows the day's entry count once there are entries). This is one of the few places the two apps differ.
2. **Week strip:** swipe between weeks (back to the first day of history, up to 4 weeks ahead). On Android the days follow your finger like a carousel and the next week slides in beside them; **Today** slides back (web follows later). Seven bars show each day's score: orange for today, black with a gold crown for perfect days, grey for other past days, outlined white for future days. Tapping a bar opens that day. A black **Today** pill appears when you're looking at another day.
3. **Summary banner:** one line and a slim bar, e.g. *"3 done · 1 in progress · 1 slipped · 1 to go"*, *"2 missed"* on past days, *"All 6 done"* at 100%.
4. **Routine carousel:** equal-size cards that scroll sideways, one per routine: a status pill (done / now / next / later), the start time or "Any", the name, up to three habit icons plus "+N", a bell only if it really rings, and a pencil to edit. The carousel scrolls to the routine that's happening now.
5. **Habit grid:** two columns of tiles. A tile is either **compact** (half width: icon, name, tap to tick) or **wide** (full width, with this week's dots and, for percentage habits, a slider, or for avoid habits, Clean / Slip buttons). Tapping the tile's body opens the habit's page.
   - **Edit layout** mode makes the tiles jiggle; people can switch each tile between compact and wide and move tiles with ‹ › buttons. The layout syncs across devices.

- **Empty states:** *"Rest day — nothing scheduled"*, *"No habits yet — add your first habit"*, or an error with **Try again**.
- **Celebration:** when today reaches exactly 100%, a tick and three orange rings pop inside the banner, rise into a flame with embers, and a black *"N-day streak"* badge slides in. Plays once; respects Reduce motion and the Celebrations setting.
- **Desktop:** two columns (week and summary on the left, routines card on the right, habits full width below). **Very wide:** three columns, adding **Today's timeline**, a list of routines in time order with statuses like *"Done · 2 of 2"*, *"Now · 1 of 3"*, *"Next · in 1 h 10 m"*.
- **Android only:** if the app is too old for the server, a card says *"Update required…"*; the app keeps working offline.

### 6.2 Habits (list and editors)

Manages habits and routines.

- **Phone:** a **Habits. / Routines.** switch at the top, a black **+** button, and editors that open as bottom sheets. **Desktop:** list on the left, editor panel on the right. **Very wide:** Habits, Routines and the editor side by side.
- **Habit rows:** icon, name, a line describing schedule, type and reminder, routine chips, and importance (Low / Med / High). Free accounts see *"N of 24 active"* in the header.
- **Reorder** mode adds drag handles and move up/down buttons.
- **Archived · N** section at the bottom with an inline **Restore**.
- **Habit editor:** live preview of the tile at the top, then Name, Description, Icon (24), Colour (9), **How you log it** (locked after creation: *"To log it differently, make a new habit."*), Importance, **Due on** weekdays, **Part of routines**, own **Reminder** time, **Tile on Today** (compact or wide), a link to **View history & stats**, **Archive** (instant, with Undo) and **Delete** (asks first).
- **Routine editor:** live preview card in the routine's colour, Name, **Start time** switch with a 15-minute stepper (tap the time to type an exact minute), Card colour, **Rings on** weekdays, **Habits in this routine**, **Sound** (Sunrise, Chime, Soft bell, Marimba, Silent; plays a preview) and **Vibration** (None, Heartbeat, Pulse, Long wave, Rapid; vibrates a preview on Android), and Delete. Deleting a routine keeps its habits. A timed routine with no habits warns *"Won't ring without habits"*.
- **Leaving with unsaved changes** (Cancel, tapping outside, Escape, Android Back, swipe down, switching item on desktop) asks *"Discard unsaved changes?"* with **Keep editing** / **Discard**.

### 6.3 Habit page

One habit's history. Opened from Today, Habits, Stats or Journal.

- Back link to where you came from, **Edit** button.
- Four summary tiles: **Current streak**, **Best streak**, **30-day completion** and **Days completed** (percentage habits show **30-day average** and **Days with progress** instead).
- A month calendar you can swipe. Check-off and avoid habits show **Done / Missed / Not due**; percentage habits use a six-shade orange scale. Tapping a day shows **Open day** and lets you **Add note** / **Edit note**.
- 7 / 30 / 90-day bar chart.
- **Notes** list (tapping a note selects that day on the calendar).
- **Journal entries** card listing journal entries linked to this habit.

### 6.4 Journal

Free writing, organised by day.

- **Journal switcher row:** **All journals**, one coloured chip per journal, **Edit** (when one journal is selected) and **New journal**. Every account has a main journal called "Journal" that can be renamed and recoloured but never deleted. Deleting another journal asks *"Delete 'Work' and its 42 entries?"*.
- **Search and filters:** a search box (*"Search entries, prompts, or tags…"*), **Jump to date** with a small month calendar, and filters for mood, tag, and habit or routine.
- **Entry list:** grouped by day. Each day's header shows the date and that day's habit result, e.g. *"80% · 4 of 5 done"*. Each entry card shows its time, mood, the text (bold, italic and bullet lists are supported), tags as `#work`, the prompt it answered, its linked habit or routine, and (under All journals) a coloured journal badge. Entries added by an AI assistant carry a small *"Added via Claude"* badge. Each card has Edit and Delete.
- **Composer** (sheet; also opens from Today's quick journal shortcut): journal picker, an optional **reflection prompt** (about 24 built-in prompts with **Shuffle**, plus the person's own **My prompts**), a text area (*"Write what's on your mind…"*) with Bold / Italic / Bullet buttons, mood (Great, Good, Okay, Low, Rough), tags with suggestions from past tags, and **Link to habit or routine**. Entries can be backdated, never more than a day ahead.
- **My prompts** sheet: add, edit and delete custom prompts.
- **Android:** the same screen, working offline. Multiple journals on Android are **(planned)**; today Android shows the main journal.

### 6.5 Stats

The big picture. Title *"Stats."* with a note like *"Through 8 December 2026 · averages use completed days"*.

- **Four tiles that count up:** Today's score, 7-day average (with change from the previous 7 days), 30-day average, longest current streak.
- **Calendar:** on phones, a swipeable month calendar shaded by score (grey for 0%, five orange shades up to 100%, outlined when nothing was due, ring around today); tap a day for **Open day**. On desktop, a year heatmap (about 53 weeks) with a year switcher.
- **Trends:** a 7 / 30 / 90-day chart with a grey daily line and an orange 7-day average. Hover or touch shows values; **Show as table** lists the same numbers.
- **Completion by habit:** one row per habit with its completion rate.
- **Mood & Journal:** how often each mood was logged in the chosen range, and the average habit score on days with each mood.

### 6.6 Settings

Eight groups, in the same order on both apps. Phones show a black profile card and a list of rows, each opening its own page; desktop web shows pill tabs over one card; very wide screens add an *"At a glance"* panel.

1. **Account:** name, email, **Change email** (needs password, confirmed by email), **Password**, **Sign out**, **Delete account** (needs password, immediate; warns to cancel any Google Play subscription first).
2. **Plan:** current plan card (Free, Pro · Monthly, Pro · Yearly, Pro · Free trial until …, Lifetime, Pro (gift)), the over-limit banner if needed, five usage bars (active habits, routines, journals, journal entries today, signed-in devices), a Free vs Pro comparison, prices, and either **Upgrade in the Android app** or **Manage subscription in Google Play**.
3. **Appearance:** **Celebrate perfect days**, **Motion** (Match my device / Reduce motion), and **Vibrate on ticks** (Android).
4. **Notifications:** Android permission status, plus **What rings**: every routine and habit reminder in time order; tapping one opens its editor.
5. **Privacy & security:** **Lock with fingerprint** (Android), **Email me about new sign-ins**, **Signed-in devices · N of M** (sign out any or all others), **Recent activity** (sign-ins, failed sign-ins, password and email changes, exports, AI connection changes) with **Show all activity** for 90 days.
6. **Data & sync:** on Android, sync status, a **Sync now** control and any changes the server refused; on web, export buttons (full JSON, daily log CSV, journal CSV). Guests **(planned)**: **Save a backup file**, **Restore from a backup file**, **Delete guest data**.
7. **AI & MCP:** the server address with a Copy button, step-by-step setup for Claude, ChatGPT, Cursor, Antigravity and other apps, the list of connected apps and personal access keys (a key is shown only once), permission switches per connection (read habits is always on; tick habits and create/edit habits are on by default; read journal, write journal and archive habits are off by default; deleting is never possible), and **Revoke**. On Free the whole section is dimmed with *"AI connections are a Pro feature."*
8. **About:** Privacy policy, Terms of use, Help & support, Open-source licences, Version.

### 6.7 Signed-out pages

Same white look.

- **Log in / Sign up:** one card with a **Log in | Sign up** toggle that switches in place; Sign up adds *"Name (optional)"*. On desktop (900 px+) the card sits beside a floating collage and the line *"Build the habits you keep."*
- **Forgot password:** enter email → receive a 6-digit code → type it into six animated boxes (shows *FAILED* with tries left, or *ACCEPT*) → choose a new password twice.
- **Email links** open small single-purpose pages: **Email confirmed**, confirm new email, **This wasn't me** (secures the account), **I didn't sign up** (removes an unwanted sign-up), and **Delete my account** (public page for people without the app).
- **Allow an AI app** (consent screen): shown when an AI assistant asks to connect; lists what it will be able to do, with Allow / Deny (Free accounts see the Pro note instead of Allow).
- **Info pages:** Privacy, Terms, Help, and **Get the Android app**.
- **Android extras:** a short white *"Welcome"* / *"Welcome back"* screen while the first sync runs; a fingerprint lock screen when the lock is on; *"You were signed out"* if another device signed this one out.
- **Web extra:** *"Update required"* covers the page with a **Reload** button if the web app is too old.

### 6.8 Marketing site (`habitspen.com`)

A single static page: navigation, hero with a phone preview and floating badges, platform strip, feature cards, a dark 3D routines carousel, three-step "How it works", pricing (to be updated for Free/Pro/Lifetime **(planned)**), FAQ accordion, an orange call-to-action band, and a footer with the support email. Links to log in or sign up go to the web app.

## 7. Key User Flows

1. **First visit (web or Android with account):** Sign up (email, password, optional name) → confirmation email → tap the link → **Email confirmed** → log in → Today shows *"No habits yet — add your first habit"*.
2. **First open on Android (planned guest mode):** a welcome screen with two equal buttons, **Start without an account** and **Log in / Sign up**, and the line *"Without an account, your habits stay on this phone only."* Guests get the full app offline within the free limits. Later, **Log in** or **Create account** in Settings takes everything along: a new account receives it all; logging in to an existing one asks whether to add the phone's data, use only the account's, or cancel.
3. **Set up habits:** Today **+** or Habits **+** → habit editor → pick name, icon, how to log it, importance, days, routines, optional reminder → Save. Optionally create routines with a start time and ringing days.
4. **Daily check-in:** a reminder rings (Android) → tapping it opens Today → tick check-offs, slide percentages, confirm Clean or mark Slip → score ring and summary update → at 100% the celebration plays.
5. **Catch up on a missed day:** tap a past day in the week strip (or ← on web) → log it → the past score updates. Future days can be viewed but not logged.
6. **Write in the journal:** Today's quick journal shortcut or the Journal tab → optionally pick a prompt → write → pick a mood, tags, a linked habit → Save. The entry appears under its day with that day's score.
7. **Review progress:** Stats for the overall picture → tap a calendar day to open it → tap a habit in Completion by habit to open its page → read its calendar, notes and linked journal entries.
8. **Hit a limit:** press + at 24 active habits → **Free plan limit** sheet → Upgrade (Android) or **Not now**. Archiving a habit frees a place.
9. **Upgrade (planned on Android):** Settings › Plan or the limit sheet → choose monthly, yearly (7-day free trial) or Lifetime → Google Play payment → Pro everywhere, including the web.
10. **Connect an AI assistant (Pro):** Settings › AI & MCP → copy the server address into the assistant → the assistant opens Habits Pen's **Allow** screen → approve → adjust permission switches → Revoke at any time.
11. **Account safety:** an email about a new sign-in or a password change includes **This wasn't me** → one button signs out every device and sends a reset code.
12. **Leave:** Settings › Account › Delete account (immediate), or the public delete page from Google Play; exports are available first on web.

## 8. States Worth Designing For

- **Offline (Android):** everything works; changes sync later. Refused changes are listed in Settings › Data & sync.
- **Empty:** no habits yet; rest day (nothing due); all habits archived; no journal entries; no search matches (*"Try clearing a filter or searching for a different word."*); first day of Stats (no trend yet).
- **Errors:** failed load with **Try again**; server busy (*"The server is busy. Try again in a moment."*); rejected change (UI undoes it and shows a toast).
- **Limits:** the limit sheet; the over-limit banner; paused AI connections.
- **Account edges:** email not confirmed yet (with **Resend**); signed out remotely; update required; deleted account (phone wipes its copy).
- **Long content:** up to 256 habits and 64 routines on Pro, long habit names, many routines on one habit, journal entries up to 10,000 characters, large text sizes on Android (the bottom bar's labels grow up to 1.3×).

## 9. Not Built Yet (Don't Design as If It Exists)

Agreed for launch but not built: Android multiple journals and plan screens, Android Google Play purchase screens, guest mode with backup files, and the new pricing section on `habitspen.com`.

Ideas for after launch (never shown to users until built): home-screen widgets, a desktop app with small pop-out windows, Wear OS, iOS, web payments, ticking or snoozing from the notification, importing from other habit apps, Urdu (right-to-left), dark mode, Health Connect, weekly summaries, and shared habits.
