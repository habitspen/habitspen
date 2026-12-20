# Kotlin Android & Wear OS Rebuild — 01: Charter, Parity Inventory & Cutover

Step 1 of 12 · written 20 Dec 2026 on branch `docs/kotlin-rebuild-plan` · status: **draft, waiting for the owner's answers in [§9](#9-questions-for-the-owner)**.

This is the charter for rebuilding the Android app (`com.habitspen.app`, today Flutter `4.1.0+42`) as a native Kotlin app with Home Screen widgets, then a Wear OS companion. Implementers build from these documents; testers test against them. Words follow [GLOSSARY.md](../../../GLOSSARY.md). How the directory, version codes and in-place upgrade work is decided in [ADR 0001](adr/0001-directory-and-cutover.md).

---

## 1. Charter

**Goal.** Ship a native Kotlin app that does everything the Flutter app `4.1.0+42` does, the same way, on the same phones, and that upgrades every Flutter install in place without losing anything; then add a watch app on the same foundations.

**Locked owner decisions** (given with this plan, 20 Dec 2026; never re-asked):

| ID | Decision |
|---|---|
| **K1** | The move to native Kotlin Android + Wear OS is final. |
| **K2** | Minimum Android version: **Android 8.0 (API 26)**. |
| **K3** | Same app ID `com.habitspen.app`, in-place Google Play upgrade (`versionCode` above `42`); Flutter `4.x` users keep every habit, journal entry, guest record, unsynced change and Appearance choice, automatically. |
| **K4** | Phone + Home Screen widgets + Wear OS are planned together from day 1; **Milestone 1 = `5.0.0`** (phone + widgets at 100% Flutter parity), then **Milestone 2 = `5.1.0`** (Wear OS). |
| **K5** | `5.0.0` keeps today's Routines exactly (100% server and web compatible); the timed-actions redesign (`G7`/`G8`) comes after the switch. |
| **K6** | With App Lock on, widgets and the watch hide habit details and can't tick, unless the person turns on an opt-in switch in **Settings › Privacy & security**. |

**What "parity" means here.**

1. **The reference is the Flutter app `4.1.0+42` running on a phone.** Specs live in [behaviour.md](../../product/behaviour.md), [accounts-and-limits.md](../../product/accounts-and-limits.md), [privacy-and-retention.md](../../product/privacy-and-retention.md), [mobile-architecture.md](../../architecture/mobile-architecture.md) and [decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md). Where a doc and the running app disagree, the app wins and the doc is corrected (example: [frontends/mobile/AGENTS.md](../../../frontends/mobile/AGENTS.md) rule 5 says there is no server switcher, but the Log in screen has **Self-hosted server**, so Kotlin keeps it).
2. **Same words, numbers, colours, timings and limits.** Every string the person sees is copied exactly; the Flutter source is the place to look it up.
3. **Server and web need no change for `5.0.0`.** The app sends `X-Habits-Client: android/5.0.0`, uses the same endpoints and sync protocol, and passes `min_android_version` (`4.0.0`).
4. **Shared rules are checked against the shared files**, read in place from `shared/` (never copied): `scoring-cases.json`, `routine-cases.json`, `journal-prompts.json`, `habit-icons.json`, `import-cases/`.
5. **A Flutter bug is not copied blindly.** If a tester finds the Flutter app doing something wrong, it goes to the owner, who decides whether `5.0.0` fixes it.

**Out of scope for `5.0.0`** (never advertised until built, [roadmap-after-launch.md](../../product/roadmap-after-launch.md)): the routine redesign (`G7`/`G8`), one-off Tasks (`U1`), Stats by group (`G18`), AI managing groups (`G17`), ticking or snoozing from a notification, Urdu, Health Connect, iOS, desktop. No new server tables or endpoints.

**`5.0.0` is done when every gate passes** (each gate is specified in a later document and runs automatically unless marked):

| Gate | Proves |
|---|---|
| Parity | Every row of [§6](#6-parity-inventory) has a passing test or a signed-off screenshot comparison with Flutter `4.1.0+42` in all 4 themes. |
| Upgrade | Real Flutter `4.1.0+42` installs (guest, signed in with unsynced changes, App Lock on, non-default theme and accent, reminders set) become `5.0.0` with nothing lost, on the A15 and the A01 ([§7](#7-in-place-upgrade-guarantee)). |
| Rules | Kotlin passes every case in the shared files; local limits equal `backend/app/config.py`. |
| Sync | The live sync suite (`scripts/test_live_sync.py` equivalents) passes against a real server. |
| Security | HTTPS-only release, no secrets in the APK, token in Android Keystore-backed storage, App Lock and recents privacy hold, lock privacy on widgets. |
| Speed | On the A15 and the A01, cold start, tab switches, scrolling and ticks are at least as smooth as Flutter `4.1.0+42` measured the same way. |
| Reach | Every phone on Android 8+ that can install `4.1.0+42` from Play is offered `5.0.0` (same ABIs, no new required hardware features). |

---

## 2. Milestones

| Milestone | Version | Contains | Ships when |
|---|---|---|---|
| **M1** | `5.0.0` | Phone app at 100% parity + Home Screen widgets + the lock-privacy switch | All gates in §1 pass, then a staged Play rollout |
| **M2** | `5.1.0` | Wear OS app + the phone's watch link | Right after M1 is fully rolled out and stable |

**Day-1 obligations so M2 never forces a rewrite** (each enforced by a check named in the architecture documents):

- The data core (`:core:data`) runs without any screen: a widget tap, an alarm or a watch message can read and write while no Activity exists, in the same process, through the same single writer.
- Lock state and the "show on widgets and watch while locked" switch are readable from that core, not from a screen.
- The phone↔watch message shapes live in the pure-Kotlin `:core:model`, so the watch never depends on phone UI.
- Google Play services (needed for the watch link) are confined to `:wearlink` and `:wear`; the phone core, widgets and every M1 feature build and run without them, keeping F-Droid and direct-APK builds possible ([android-distribution-and-self-hosting.md](../../product/android-distribution-and-self-hosting.md)).

---

## 3. Device Support Targets

| Target | Value | Why |
|---|---|---|
| `minSdk` (phone, widgets) | **26** (Android 8.0) | Owner decision K2. |
| `targetSdk` | **36** (Android 16) | Same as Flutter `4.1.0+42` today (`flutter.targetSdkVersion` = 36), so the rewrite doesn't also change platform behaviour. Raised to 37 in its own release before Play's 2027 deadline. |
| `compileSdk` | **37** | What the Flutter build already compiles against (`build.gradle.kts`). |
| `minSdk` (Wear) | **30** (Wear OS 3), confirmed in the Wear documents | Oldest Wear OS that current watches and Wear Compose support. |
| ABIs | `arm64-v8a`, `armeabi-v7a`, `x86_64` | Same as a Flutter release bundle today; `x86_64` keeps Chromebooks and emulators. The only native code expected is a bundled SQLite. |
| Smallest layout | **360×640 dp at 2.0× font scale**, every screen, all 4 themes | The Flutter app's current floor; nothing clipped or overlapping. |
| Weakest phone | **Samsung Galaxy A01** (`R9PN108PDGJ`): 2 GB RAM, 32-bit, Snapdragon 439, 360×760 dp, Android 10–12 | Must run every screen smoothly; it is the speed gate's floor. |
| Main phone | **Samsung Galaxy A15** (`RF8WC04AAZY`) | Reference for comparisons with Flutter numbers already logged. |
| Text sizes | Follows the phone's font size; bottom bar labels capped at 1.3× | As today. |

**Consequence of K2, told:** the Flutter app's floor is API 24, so phones on Android 7.0–7.1 are not offered `5.0.0` and stay on `4.1.x`, which keeps working until the server's `min_android_version` is raised above it.

---

## 4. Repository Layout & Co-existence

```text
frontends/
├── mobile/            Flutter 4.x — untouched, still the shipping app until 5.0.0 passes every gate
└── android/           Kotlin — one Gradle build for phone, widgets and watch (new)
    ├── app/  widget/  wear/  wearlink/  benchmark/
    ├── core/   model/ database/ network/ data/ device/ designsystem/
    ├── feature/ today/ tiles/ editors/ habit/ journal/ stats/ settings/ account/
    └── build-logic/   gradle/libs.versions.toml
```

- **Co-existence rules:** the two apps share nothing at build time except `shared/` fixtures and the bundled assets copied once (fonts, WAVs, launcher icons). The Flutter app keeps its CI jobs and releases until the owner approves its removal ([ADR 0001](adr/0001-directory-and-cutover.md)).
- **Flutter changes during the rebuild:** every change that ships in Flutter after `4.1.0+42` gets a row in §6 in the same change (policy for new features: question Q1).
- **Commands, toolchain and CI jobs** for `frontends/android/` are specified in the build-and-CI document, and added to `AGENTS.md` when the first Kotlin code lands.

---

## 5. Module Map

| Module | Holds | May depend on |
|---|---|---|
| `:core:model` | Pure Kotlin (no Android): records, dates (Monday weeks, month-in-every-date), scoring, routine and group rules, limits, backup/import validation rules, phone↔watch messages | nothing in the app |
| `:core:database` | The `habits.db` file: schema `v9` → newer, queries, transactions, upgrade from Flutter | model |
| `:core:network` | HTTPS client, request/response shapes, `X-Habits-Client`, `401`/`426`/`429` handling | model |
| `:core:data` | The single writer: in-memory read model, local limits, sync, guest mode and guest move, backup, import, CSV export, account actions | model, database, network |
| `:core:device` | Reminders (alarms, channels, boot/time changes), sounds and vibration, App Lock, session token store, file picker, recents privacy, 60 Hz request | model, data |
| `:core:designsystem` | 4 themes × 4 accents, fonts, habit and routine icons, controls, motion rules, toasts, sheets, calendars | model |
| `:feature:*` | One screen family each (table below); never depend on each other — `:app` wires navigation | core modules |
| `:app` | Phone application: Activity, 5-tab shell, navigation, wiring, manifest, Flutter upgrade steps | everything above |
| `:widget` | Home Screen widgets (M1) | data, device, designsystem, model |
| `:wearlink` | Phone side of the watch link (M2, Play builds only) | data, device, model |
| `:wear` | Wear OS app (M2) | model (+ shared design tokens) |
| `:benchmark` | Startup and frame benchmarks, baseline profiles | app |

---

## 6. Parity Inventory

Every Flutter `4.1.0+42` feature, with a stable ID for tests and reviews. "Flutter source" is under `frontends/mobile/lib/`. Behaviour details are in the linked specs, not repeated here.

### 6.1 Shell, look & shared rules — `:app`, `:core:designsystem`, `:core:model`

| ID | What the person gets | Flutter source | Kotlin module |
|---|---|---|---|
| SH-01 | Opens straight onto the offline copy; Android splash held 260 ms, then the logo settle (cold start only) | `main.dart`, `ui/launch_intro.dart` | app |
| SH-02 | Floating 5-tab bar `Today · Tiles · Journal · Stats · Settings`: sliding pill, per-tab icon motion, 14 px labels ≤1.3×, TalkBack "Today, tab 1 of 5", haptic tick; hidden on Settings sub-pages | `ui/home_shell.dart` | app, designsystem |
| SH-03 | Tab change by tap (240 ms slide) and by horizontal swipe following the finger; tabs keep their scroll position | `ui/home_shell.dart` | app |
| SH-04 | Back (incl. predictive back) returns to Today before leaving; pages slide over the tab with "Back to …" labels | `ui/home_shell.dart`, `ui/hp_theme.dart` | app |
| SH-05 | 4 themes: Light *Grey mist*, Dark *Graphite*, Black *OLED*, Liquid Glass (glow backdrop, solid `#14141A` bar and sheets) | `ui/hp_theme.dart` | designsystem |
| SH-06 | 4 accents per device (Orange default `#EA580C`/`#FB923C`, Blue, Green, Magenta) | `ui/hp_theme.dart`, `app_controller.dart` | designsystem, data |
| SH-07 | Theme/accent change cross-fades (360 ms; 120 ms Reduce; instant with Remove animations) | `main.dart` | app |
| SH-08 | Outfit + Urbanist bundled, text ≥14 px, never weight 800, titles end with an accent full stop | `ui/hp_theme.dart` | designsystem |
| SH-09 | 81 habit icons in 11 Icon sets, 20 routine icons, body tints when done, name on long-press | `ui/hp_icons.dart`, `ui/hp_controls.dart` | designsystem (list from `shared/habit-icons.json`) |
| SH-10 | Motion rules: OS Remove animations → none; **Reduce motion** → 120 ms fades only | `ui/hp_theme.dart` | designsystem |
| SH-11 | Toasts (`#0A0A0A`, 4.5 s; Undo 6 s / 6.5 s), sheets (28 dp radius, guarded swipe-down) | `ui/hp_theme.dart`, `ui/hp_controls.dart` | designsystem |
| SH-12 | WCAG AA colours in every theme; 48 dp touch targets; TalkBack labels everywhere | `ui/hp_*.dart` | designsystem |
| SH-13 | Dates always show the month (year when not this year), weeks start Monday | `core/dates.dart` | model |
| SH-14 | Steady 60 Hz requested on start, resume and focus | `data/system_channel.dart`, `MainActivity.kt` | device |
| SH-15 | Notification tap opens Today on the routine, or the Habit page (`routine:<id>`, `habit:<id>`) after unlock | `ui/home_shell.dart`, `data/reminders.dart` | app, device |
| SH-16 | Memory warnings drop derived figures, never data | `data/repository.dart` | data |
| SH-17 | Scoring (daily score, perfect day, streaks, perfect-day streak) identical to the server | `core/scoring.dart` | model (`shared/scoring-cases.json`) |
| SH-18 | Routine rules (current routine, membership) | `data/routine.dart` | model (`shared/routine-cases.json`) |
| SH-19 | Group rules (names, list parts, order) | `core/groups.dart` | model |
| SH-20 | One set of limits for everyone (512 + 512 habits, 128 routines, 128 groups, 32 journals, 128 entries a day, 50,000 entries, 365,000 logged habit-days, 100 prompts, 50,000-char entries), refusals with comma-grouped numbers | `data/repository.dart` | model, data |

### 6.2 Today — `:feature:today` ([behaviour.md › Today](../../product/behaviour.md#today), `G1`–`G4`, `G24`–`G27`)

| ID | What the person gets | Flutter source |
|---|---|---|
| T-01 | Header: short month + accent ".", **Today** pill when away, Month calendar button, 56 dp score ring (no `%`) | `ui/today_screen.dart`, `ui/today_view.dart` |
| T-02 | Week strip following the finger, back to the first day of history and 4 weeks ahead, gold crown on exact 100%, picked day fades in 180 ms | `ui/today_week_header.dart` |
| T-03 | Month calendar unfolds (400 ms), months slide, height glides 5↔6 rows, stays open after picking; **Today** brings strip and calendar back | `ui/today_week_header.dart`, `ui/hp_slide_pager.dart` |
| T-04 | Past days editable; future days view-only (*"Future days are view-only previews."*) | `ui/today_screen.dart` |
| T-05 | Routine carousel: 82% width, live countdown, time range + duration or "Any", "x of y habits", tap to open/close the habit rows, **Current** pill on today | `ui/today_carousel.dart` |
| T-06 | Habit grid: two columns, compact and wide Tiles; compact layout changes under 380 dp and 340 dp | `ui/today_habit_grid.dart` |
| T-07 | Check-off Tile: tick circle animation, streak number rolls, flame lights/goes out | `ui/today_habit_grid.dart` |
| T-08 | Percentage Tile: bar follows the finger, saves in 5% steps, back to 0% clears | `ui/today_habit_grid.dart` |
| T-09 | Avoid Tile: Clean / Slip sliding pill; tapping the active one clears | `ui/today_habit_grid.dart` |
| T-10 | Not-done Tiles (no heading), then the **Completed section** with its fold arrow, remembered per device, open by default; future days have no Completed section | `ui/today_habit_grid.dart`, `app_controller.dart` |
| T-11 | Groups on Today: ungrouped first, group headings that fold (remembered apart from Tiles), a group with nothing left hides; done Tiles go to the Completed section in group order | `ui/today_habit_grid.dart`, `core/groups.dart` |
| T-12 | **Edit layout**: by button or 300 ms hold; jiggle; compact/wide badge; drag and ‹ › stay inside their own part and Group; no ticking; floating **Done** | `ui/today_habit_grid.dart`, `ui/today_screen.dart` |
| T-13 | Tile body opens the Habit page ("Back to Today") | `ui/today_habit_grid.dart` |
| T-14 | Un-ticking a habit with a note: *"Cleared <habit> and its note"* with 6.5 s **Undo** | `ui/today_screen.dart` |
| T-15 | "Write about today · N" pill opens the journal writer for that day | `ui/today_screen.dart` |
| T-16 | Create button: + turns into ×, menu **Routine** / **Habit**, light scrim | `ui/today_screen.dart` |
| T-17 | Empty and error states: *"Rest day — nothing scheduled"*, *"No habits yet — add your first habit"* + **Create habit**, error + **Try again** | `ui/today_view.dart` |
| T-18 | Perfect-day celebration (3 rings, 5 embers, corner flame, *"N-day streak"*, 1.3 s; flame flickers ~10 s then rests); obeys Celebrations and motion settings | `ui/today_celebration.dart` |
| T-19 | **Update required** card after a `426`, app keeps working offline | `ui/hp_theme.dart`, `data/sync_service.dart` |
| T-20 | Countdown refresh every minute; day rollover at midnight and on resume | `ui/today_screen.dart` |

### 6.3 Tiles, editors & Habit page — `:feature:tiles`, `:feature:editors`, `:feature:habit`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| TL-01 | "Tiles." + "N active habits", + button, **Habits \| Routines** switch tied to swipe (continues to Today / Journal past the edges) | `ui/habits_screen.dart` | tiles |
| TL-02 | Habit rows: icon, name, schedule/type/reminder line, Routine chips, importance | `ui/habits_screen.dart` | tiles |
| TL-03 | **Reorder**: drag handles and ↑ ↓ for habits and Group headings; a Group moves with its habits; a habit dragged past a heading changes Group | `ui/habits_screen.dart`, `ui/group_ui.dart` | tiles |
| TL-04 | **Group mode**: select rows, **Move N to a group** (New group…, Groups, No group), *"Moved 2 habits to Health"*, pencil to rename or delete (asks first) | `ui/habits_screen.dart`, `ui/group_ui.dart` | tiles |
| TL-05 | Group names: 40 characters, unique ignoring capitals, never "Completed"; empty Groups show *"No habits"* | `core/groups.dart`, `ui/group_ui.dart` | tiles, model |
| TL-06 | **Archived · N** fold with **Restore** (back into its Group) | `ui/habits_screen.dart` | tiles |
| TL-07 | Routines list: done shading + check badge, *"Won't ring without habits"* | `ui/habits_screen.dart` | tiles |
| TL-08 | Today's timeline rail under both lists, ticking live | `ui/today_timeline.dart` | tiles |
| E-01 | Habit editor: live preview, Name (code-point limit as in Flutter), Type locked after saving, Icon by Icon set, Colour (5 + 4), Days | `ui/habit_form_screen.dart`, `ui/hp_form_parts.dart` | editors |
| E-02 | **More options** with summary line: Description (100), Importance, Group (+ New group), Routines, Reminder (15-min stepper, tap for exact minute) | `ui/habit_form_screen.dart` | editors |
| E-03 | New habits get a wide Tile; **View history & stats**, **Archive** (Undo), **Delete** (asks) | `ui/habit_form_screen.dart` | editors |
| E-04 | Routine editor: preview, Name, **Start time** switch + stepper, Habits, Icon (Auto + 20), Colour | `ui/collection_sheet.dart` | editors |
| E-05 | Routine **More options**: End time, **Rings on** days (0 mutes), Sound (5, plays a preview), Vibration (5, buzzes a preview); Delete keeps its habits | `ui/collection_sheet.dart` | editors, device |
| E-06 | *"Discard unsaved changes?"* on Back, swipe-down, tapping outside, Cancel | `ui/hp_controls.dart` | editors |
| H-01 | Habit page: contextual Back, **Edit**, Archived banner + Restore | `ui/habit_detail_screen.dart` | habit |
| H-02 | 2×2 tiles (percentage habits: *30-day average*, *Days with progress*) | `ui/habit_detail_screen.dart` | habit |
| H-03 | Swipeable month calendar (Done/Missed/Not due or 6 shades), **Open day** | `ui/habit_detail_screen.dart` | habit |
| H-04 | Add/edit the note of a logged day inline; Notes list selects its day | `ui/habit_detail_screen.dart` | habit |
| H-05 | 7 / 30 / 90-day bars; linked journal entries card | `ui/habit_detail_screen.dart` | habit |

### 6.4 Journal & Stats — `:feature:journal`, `:feature:stats`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| J-01 | "Journal." opens the Journals sheet: All journals or one, New / Edit journal (1–40 chars, 9 colours); main journal renamable, never deletable; deleting another asks with its count | `ui/journal_screen.dart` | journal |
| J-02 | Search and Filter (mood, tag, habit, routine, day); last journal remembered per device | `ui/journal_screen.dart` | journal |
| J-03 | Day headers with the day's score; rows with time, mood dot, title, 2/4-line rich-text preview, tags, AI dot (*"Added via …"*); lazy list for years of entries; jump button past 20 entries | `ui/journal_screen.dart`, `ui/journal_markdown.dart` | journal |
| J-04 | Entry sheet: full height, tappable `#tags`, Edit, instant Delete with 4.5 s Undo | `ui/journal_editor_sheet.dart` | journal |
| J-05 | Writer: date (backdate, never >1 day ahead), Title (120), prompt, rich-text body (50,000 chars), inline `#tags`, `Mood · Link · Prompt · #` toolbar, move to another journal | `ui/journal_composer_sheet.dart`, `ui/journal_mood.dart` | journal |
| J-06 | Prompts: 24 built-in with Shuffle + **My prompts** (add, edit, delete; max 100) | `core/journal_prompts.dart` | journal (`shared/journal-prompts.json`) |
| S-01 | "Stats." + *"Through <date> · averages use completed days"*, 4 count-up tiles | `ui/stats_screen.dart` | stats |
| S-02 | Month calendar with 6 shades, today's ring, **Open day** | `ui/stats_view.dart` | stats |
| S-03 | 7/30/90 Trends chart: daily line, 7-day average, Day-1 message, lone dots, touch read-out, TalkBack summary | `ui/stats_charts.dart` | stats |
| S-04 | Completion by habit (percentage habits show 30-day average), opens the Habit page | `ui/stats_screen.dart` | stats |
| S-05 | Mood & Journal card for the chosen range | `ui/stats_screen.dart` | stats |

### 6.5 Settings, account & guest — `:feature:settings`, `:feature:account`, `:core:data`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| ST-01 | Profile card (email, *"No account · this phone only"* or the pending address) + 7 rows with live values; sub-pages pin "← Settings" | `ui/settings_screen.dart` | settings |
| ST-02 | **Account**: display name, email, Change email (password, confirm by email), Change password (signs out others), Sign out, Delete account | `ui/settings_cards.dart`, `ui/settings_sheets.dart` | settings |
| ST-03 | **Appearance**: Theme 2×2, Accent colour, Celebrate perfect days, Motion (Match device / Reduce), Vibrate on ticks | `ui/settings_cards.dart` | settings |
| ST-04 | **Notifications**: permission state, allow once (never on cold start), on-time (exact) reminders, **What rings** in time order opening each editor | `ui/settings_cards.dart` | settings, device |
| ST-05 | **Privacy & security**: Fingerprint lock (asks first), New sign-in emails, Signed-in devices N of M (sign out one / all others), Recent activity + Show all (90 days) | `ui/settings_cards.dart`, `ui/activity.dart` | settings |
| ST-06 | **Data & sync**: status, **Sync now**, refused changes until dismissed; Export everything (JSON), habits log CSV (with `group`), journal CSV; Import (JSON, CSV, Loop `.csv`/`.zip`) with preview, merge or replace (asks) | `ui/settings_screen.dart`, `ui/import_sheet.dart`, `data/csv_export.dart`, `data/importers/` | settings, data |
| ST-07 | **AI & MCP**: server address + Copy, quick setup (Claude, ChatGPT, Cursor, Antigravity, Other), connected apps and keys, new key shown once, 5 permission switches, Revoke | `ui/settings_ai.dart` | settings |
| ST-08 | **About**: Privacy policy, Terms of use, Help & support, Open-source licences, Version, Server | `ui/settings_cards.dart`, `ui/links.dart` | settings |
| AC-01 | Welcome screen on first install only: **Start without an account**, **Log in / Sign up**, "Try it first" live Today preview | `ui/welcome_screen.dart`, `ui/welcome_preview.dart` | account |
| AC-02 | Log in \| Sign up in place (Name optional), password dots, Show/Hide, unconfirmed email → **Resend** | `ui/login_screen.dart`, `ui/account_screens.dart` | account |
| AC-03 | **Self-hosted server** on Log in (HTTPS only in release builds; server checked first) | `ui/login_screen.dart` | account, network |
| AC-04 | Forgot password: email → 6-digit code boxes (*FAILED* with tries left / *ACCEPT*) → new password twice | `ui/reset_code_screen.dart` | account |
| AC-05 | *"Welcome"* / *"Welcome back"* while the first sync runs (≤12 s), *"Moving your phone's data…"* | `ui/welcome_back_screen.dart` | account |
| AC-06 | Lock screen (fingerprint or phone PIN) on open and resume; recents preview blanked while locked | `ui/lock_screen.dart`, `data/app_lock.dart` | account, device |
| AC-07 | *"You were signed out"*: plain `401` keeps data and clears reminders; `account_deleted` wipes; another account or server wipes at log-in, the same account keeps unsynced edits | `app_controller.dart` | data |
| GU-01 | Guest: full app offline, same limits, main journal made, **zero** server calls | `app_controller.dart` | data |
| GU-02 | Guest Settings pages: Account (Log in / Create account), Privacy (lock only), AI (*"Needs an account."*), Data & sync (backup, CSV exports, import, **Delete guest data**) | `ui/settings_guest.dart` | settings |
| GU-03 | Create account from guest (phone's main journal ID sent; *"An account already exists…"* + Log in; **Log in to finish** while waiting) | `app_controller.dart`, `ui/login_screen.dart` | data, account |
| GU-04 | Log in to the pending address moves everything (download first, adopt main journal, join day notes, same IDs) | `data/local_db.dart`, `data/sync_service.dart` | data |
| GU-05 | Log in to another account: empty phone signs in; otherwise *"Bring this phone's data?"* → Add (room check first) / Use only my account's (asks again, offers backup) / Cancel; same-name Groups become one | `data/guest_merge.dart`, `ui/guest_login_sheet.dart` | data, account |
| GU-06 | Save a backup file (`habits-pen-backup-YYYY-MM-DD.json`, version 2, system file picker, no storage permission) | `data/backup.dart`, `data/backup_files.dart` | data, device |
| GU-07 | Restore a backup file (server's rules, limits, 50 MB cap, version 1 accepted, asks, replaces at once, re-plans reminders) | `data/backup.dart` | data |

### 6.6 Sync & reminders — `:core:data`, `:core:network`, `:core:device`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| SY-01 | Every change saved on the phone first; works fully offline | `data/repository.dart`, `data/local_db.dart` | data, database |
| SY-02 | Sync after changes, on a timer, on resume and on **Sync now**; uploads ≤500 rows/~512 KB, downloads by pages; lost replies retried safely | `data/sync_service.dart` | data, network |
| SY-03 | Refused rows settled (server copy or removed) and listed in Settings | `data/sync_service.dart` | data |
| SY-04 | Server restore detection (`resend` / `discard`) and purge fresh start | `data/sync_service.dart`, `data/local_db.dart` | data |
| SY-05 | `426` keeps working offline with the Update required card; `429` waits for `Retry-After` | `data/sync_service.dart` | data, network |
| SY-06 | `X-Habits-Client: android/<version>` on every request; release builds refuse `http://` | `data/api_client.dart` | network |
| SY-07 | Day notes (one per day) stored, synced, backed up and joined on guest move; no Android screen edits them | `data/local_db.dart` | data |
| R-01 | Routine reminders on chosen weekdays when ≥1 member habit is due, naming due habits (*first 3 + N more*) | `data/reminders.dart` | device |
| R-02 | Habit reminders on due days | `data/reminders.dart` | device |
| R-03 | Channels `habit_reminders` and `routine_v1_<sound>_<vibration>`, unused routine channels pruned, small icon `ic_stat_habit` | `data/reminders.dart` | device |
| R-04 | 4 bundled WAVs and 5 vibration patterns; editor previews play even on silent | `data/device_feedback.dart`, `MainActivity.kt` | device |
| R-05 | Exact when allowed, otherwise inexact; at most 450 scheduled; survive reboot, time-zone and clock changes; nothing re-planned on a plain tick | `data/reminders.dart` | device |

### 6.7 New in `5.0.0` and `5.1.0`

| ID | What the person gets | Module | Spec |
|---|---|---|---|
| W-01… | Home Screen widgets (which ones: question Q2) reading the phone's own data, for guests and accounts alike, offline | widget | widget document |
| W-L | **Settings › Privacy & security** switch: show habits on widgets and the watch while the app is locked (off by default) | settings, device | K6 |
| WO-01… | Wear OS app (contents: question Q4) | wear, wearlink | Wear documents |

---

## 7. In-Place Upgrade Guarantee

When Google Play replaces Flutter `4.x` with Kotlin `5.0.0` on a phone, the person opens the app and finds it exactly as they left it: same mode (guest, signed in or signed out), same habits, history, Groups, journals and unsynced changes, same theme, accent and motion choices, same lock, same folds, still signed in, and reminders that kept ringing even if they never opened the app after the update. Nothing is copied or re-imported: Kotlin opens the Flutter app's own database file where it is and only adds to it. The mechanics (identity, version codes, the database, the session token, reminders, a failed upgrade, rollback) are in [ADR 0001](adr/0001-directory-and-cutover.md); the step-by-step upgrade spec and its tests come in a later document.

---

## 8. Agent's Choices, Told (object before Step 2 if you disagree)

| ID | Choice |
|---|---|
| C1 | `5.0.0` targets Android 16 like today's app; Android 17's changes come in their own later release. |
| C2 | While locked (and the W-L switch is off), widgets and the watch show only "Habits Pen · Locked": no score, no names, no ticking. Tapping opens the lock screen. |
| C3 | Steady 60 Hz stays, as in `4.1.0+42`, until phone measurements show higher refresh rates are just as smooth. |
| C4 | The Flutter code is removed only after `5.0.0` reaches 100% of Play users with two weeks free of upgrade problems, in its own change, with your approval. |
| C5 | Importing a Habits Pen JSON file brings habits in without their Groups, as Flutter, the web and the server do today (restoring a guest backup keeps them). `5.0.0` keeps this; changing it is a separate decision. |

## 9. Questions for the Owner

| ID | Question (plain words) | Needed before | Recommended |
|---|---|---|---|
| **Q1** | While the Kotlin app is being built, should the current app get **only fixes and launch work**, or also **new features** (each new feature then has to be built twice)? | Step 2 | Only fixes and launch work. |
| **Q2** | Which **Home Screen widgets** should `5.0.0` have? And on a widget, what should tapping an *avoid* or *percentage* habit do? | Widget document | Two widgets: a small **Today's score** ring, and a resizable **Today's habits** list. Tapping a check-off habit ticks it right there; avoid and percentage habits open the app on that habit, since they need a choice or a slider. |
| **Q3** | The watch needs Google's Play services, which F-Droid doesn't allow. Is it fine that **the watch works only with the Google Play version** of the phone app (everything else works in every version)? | Architecture document | Yes. |
| **Q4** | What should the **watch** do in `5.1.0`? | Wear documents | A tile with today's score and the next routine, a list of today's not-done habits to tick (check-off and avoid), and the score as a watch-face complication. Routine reminders already show on the watch by themselves. |
