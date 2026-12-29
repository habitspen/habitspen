# Kotlin Android Rebuild — 01: Charter, Parity Inventory & Cutover

Written 20 Dec 2026 · status: **ready to build**; narrowed 22 Dec 2026 by owner decisions K10 (the same app first) and K11 (start fresh). The order of work and the prompts are in the [README](README.md). No question is open.

This is the charter for rebuilding the Android app (`com.habitspen.app`, today Flutter `4.1.0+42`) as a native Kotlin app that does what the Flutter app does and nothing more. Implementers build from these documents; testers test against them. Words follow [GLOSSARY.md](../../../GLOSSARY.md). Directory, app identity and version codes: [ADR 0001](adr/0001-directory-and-cutover.md) rules 1–3; why nothing is taken over from the Flutter app: [ADR 0014](adr/0014-start-fresh.md).

---

## 1. Charter

**Goal.** Ship a native Kotlin app that does everything the Flutter app `4.1.0+42` does, the same way, on the same phones. It starts with an empty phone: nobody's data has to be taken over (K11). Whatever today's app doesn't have waits until the owner has run and tested the Kotlin build ([after-the-first-version.md](after-the-first-version.md)).

**Locked owner decisions** (given with this plan, 20 Dec 2026, unless dated; never re-asked):

| ID | Decision |
|---|---|
| **K1** | The move to native Kotlin Android + Wear OS is final. |
| **K2** | Minimum Android version: **Android 8.0 (API 26)**. |
| **K3** | **Changed by K11.** Was: Flutter `4.x` users are upgraded in place through Google Play and keep everything automatically. What stays: the same app ID `com.habitspen.app`, with version codes above `42`. |
| **K4** | **Changed by K10.** Was: phone, Home Screen widgets and Wear OS planned together from day 1, `5.0.0` with widgets, then `5.1.0` with the watch. |
| **K5** | `5.0.0` keeps today's Routines exactly (100% server and web compatible); the timed-actions redesign (`G7`/`G8`) comes after the switch. |
| **K6** | **On hold until widgets are discussed (K10).** With App Lock on, widgets and the watch hide habit details and can't tick, unless the person turns on an opt-in switch in **Settings › Privacy & security**. |
| **K7** (22 Dec 2026) | **Never change the past.** The app shortens a habit's list of weekday changes only where no day changes. Where that isn't possible it declines that one weekday change, says why and changes nothing ([03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten)). The server follows the same rule for the website, AI edits and imports. |
| **K8** (22 Dec 2026) | **Restore it all.** A backup the app made always restores completely, even above the limits; only adding stays blocked until the phone is below them again ([04b §3](04b-backup-export-import.md#3-the-backup-file)). |
| **K9** (22 Dec 2026) | One pointer line may be added at the top of this plan's ADRs 0001–0004, naming the record that replaces part of each. Nothing else in them changes. Later that day also approved for 0001, 0007, 0008 and 0010, pointing to ADR 0014. |
| **K10** (22 Dec 2026) | **The same app first, everything else later.** The goal is the app running in Kotlin just the way it runs in Flutter. Everything today's app doesn't include is skipped: no widgets, no watch, no new features. Remaining features and polishing come after the Kotlin build is ready for the owner to run and test; widgets are discussed when they are about to be built. |
| **K11** (22 Dec 2026) | **Start fresh.** There are no users to protect yet, so testers simply start over. Nothing is taken over from the Flutter app on the phone, the server may be changed when that helps, and it is fine if old app versions stop working. Smooth upgrades, and care for people on older versions, come back when there are real users ([ADR 0014](adr/0014-start-fresh.md)). |
| **K12** (22 Dec 2026) | **The Flutter app pauses.** Until the Kotlin app is ready only something that breaks is repaired there, and Google Play's closed test waits. |
| **K13** (23 Dec 2026) | **Fewer, longer chats.** From Stage B on, a stage is built in at most 3 BUILD chats, each reporting once at its end, and CHECK and FIX share one chat ([README §3](README.md#3-how-one-stage-runs)). |
| **K14** (23 Dec 2026) | **Changed by K17** the same day: the owner picks for each chat, and this stays the recommendation. Was: **Claude Sonnet builds.** Every BUILD chat uses Claude Sonnet instead of Gemini. PLAN stays with Claude Opus, CHECK + FIX with GPT-6.3 Astra. |
| **K15** (23 Dec 2026) | **One repository, and a warning.** The Kotlin app stays in its own folder here, `frontends/android/`. A chat that changes the Flutter app, the website, the server or the pipeline says so first in its report ([README §4](README.md#4-rules-for-every-session)). |
| **K16** (23 Dec 2026) | **Two laptops at the same time.** laptopA has the Galaxy A15, laptopB the Galaxy A01. The work is split so that they clash as little as possible, and no quality is given up for speed ([two-laptops.md](two-laptops.md)). |
| **K17** (23 Dec 2026) | **The owner picks the model for each chat,** and its depth: Claude Opus 5.6, Claude Sonnet 5.6 or Gemini 4 Neon. Every plan must work with each of them ([two-laptops.md §7](two-laptops.md#7-any-model-the-same-result)). |
| **K18** (23 Dec 2026) | **Git commands come in one single block** that adds, commits, merges and deletes the branch, from every agent, never as separate one-liners. |

**What "parity" means here.**

1. **The reference is the Flutter app `4.1.0+42` running on a phone.** Specs live in [behaviour.md](../../product/behaviour.md), [accounts-and-limits.md](../../product/accounts-and-limits.md), [privacy-and-retention.md](../../product/privacy-and-retention.md), [mobile-architecture.md](../../architecture/mobile-architecture.md) and [decisions-ui-and-product.md](../../trackers/decisions-ui-and-product.md). Where a doc and the running app disagree, the app wins and the doc is corrected (example: [frontends/mobile/AGENTS.md](../../../frontends/mobile/AGENTS.md) rule 5 says there is no server switcher, but the Log in screen has **Self-hosted server**, so Kotlin keeps it).
2. **Same words, numbers, colours, timings and limits.** Every string the person sees is copied exactly; the Flutter source is the place to look it up.
3. **The server is used as it is.** The app sends `X-Habits-Client: android/5.0.0` and uses the same endpoints and sync protocol as today. A server change is allowed when it removes real work or a real fault (K11); it must keep the website working, and it raises `min_android_version` in the same change if the Flutter app can't cope. None is needed so far.
4. **Shared rules are checked against the shared files**, read in place from `shared/` (never copied): `scoring-cases.json`, `routine-cases.json`, `journal-prompts.json`, `habit-icons.json`, `import-cases/`.
5. **A Flutter bug is not copied blindly.** If a tester finds the Flutter app doing something wrong, it goes to the owner, who decides whether `5.0.0` fixes it. The fixes told so far only stop habits, entries or sign-ins from being lost or mixed up, or an untrue message: K7, K8, C8–C14 and C16–C18.

**Out of scope for `5.0.0`** (never advertised until built, [roadmap-after-launch.md](../../product/roadmap-after-launch.md)): Home Screen widgets, Wear OS and everything else in [after-the-first-version.md](after-the-first-version.md), the routine redesign (`G7`/`G8`), one-off Tasks (`U1`), Stats by group (`G18`), AI managing groups (`G17`), ticking or snoozing from a notification, Urdu, Health Connect, iOS, desktop.

**`5.0.0` is done when every gate passes** (each gate is specified in a later document and runs automatically unless marked):

| Gate | Proves |
|---|---|
| Parity | Every row of [§6](#6-parity-inventory) has a passing test or a signed-off screenshot comparison with Flutter `4.1.0+42` in all 4 themes. |
| Fresh start | A first install works on the A15 and the A01; a backup file saved by Flutter `4.1.0+42` restores completely; installed over the Flutter app, `5.0.0` leaves nothing of it behind ([§7](#7-starting-fresh)). |
| Rules | Kotlin passes every case in the shared files; local limits equal `backend/app/config.py`. |
| Sync | The live sync suite (`scripts/test_live_sync.py` equivalents) passes against a real server. |
| Security | HTTPS-only release, no secrets in the APK, token in Android Keystore-backed storage, App Lock and recents privacy hold; no request ever carries one account's sign-in with another's data ([04c](04c-accounts-writes-and-privacy.md)). |
| Speed | On the A15 and the A01, cold start, tab switches, scrolling and ticks are at least as smooth as Flutter `4.1.0+42` measured the same way. |
| Reach | Every phone on Android 8+ that can install `4.1.0+42` from Play can install `5.0.0` (same ABIs, no new required hardware features). |

---

## 2. Milestones

| Milestone | Version | Contains | Ships when |
|---|---|---|---|
| **A build after every stage** | **Habits Pen (new)**, beside today's app on the test phones | What the stages so far have built ([README](README.md)) | each stage ends |
| **Owner's test build** | the same, complete | The phone app with every row of §6 | The owner has run and tested it |
| **Release** | `5.0.0` | The same app with what the owner's test turned up fixed | All gates in §1 pass; then Play's test track |

What comes after `5.0.0`, and in which order, is decided then (K10).

**What the app needs without any screen** (how it is met and checked: [02 §5](02-system-architecture.md#5-run-time-architecture)):

- The data core (`:core:data`) runs while no Activity exists, in the same process and through the same single writer, because reminders must survive a restart, a time-zone change and an app update.
- Nothing uses Google Play services, which keeps F-Droid and direct-APK builds possible ([android-distribution-and-self-hosting.md](../../product/android-distribution-and-self-hosting.md)).

---

## 3. Device Support Targets

| Target | Value | Why |
|---|---|---|
| `minSdk` | **26** (Android 8.0) | Owner decision K2. |
| `targetSdk` | **36** (Android 16) | Same as Flutter `4.1.0+42` today (`flutter.targetSdkVersion` = 36), so the rewrite doesn't also change platform behaviour. Raised to 37 in its own release before Play's 2027 deadline. |
| `compileSdk` | **37.1** | The newest stable Compose (1.13.1) doesn't build against less ([stage-a-setup.md §1](stage-a-setup.md#1-versions)). It changes nothing on phones; Flutter compiles against 37.0. |
| ABIs | `arm64-v8a`, `armeabi-v7a`, `x86_64` | Same as a Flutter release bundle today; `x86_64` keeps Chromebooks and emulators. The only native code expected is a bundled SQLite, and 7 KB that Compose brings for drawing paths. |
| Smallest layout | **360×640 dp at 2.0× font scale**, every screen, all 4 themes | The Flutter app's current floor; nothing clipped or overlapping. |
| Weakest phone | **Samsung Galaxy A01** (`R9PN108PDGJ`): 2 GB RAM, 32-bit, Snapdragon 439, 360×760 dp, Android 10–12 | Must run every screen smoothly; it is the speed gate's floor. |
| Main phone | **Samsung Galaxy A15** (`RF8WC04AAZY`) | Reference for comparisons with Flutter numbers already logged. |
| Text sizes | Follows the phone's font size; bottom bar labels capped at 1.3× | As today. |

**Consequence of K2, told:** the Flutter app's floor is API 24, so phones on Android 7.0–7.1 can't install `5.0.0`.

---

## 4. Repository Layout & Co-existence

```text
frontends/
├── mobile/            Flutter 4.x — untouched, still the shipping app until 5.0.0 passes every gate
└── android/           Kotlin — one Gradle build (new; module tree in 02 §2)
```

- **Co-existence rules:** the two apps share nothing at build time except `shared/` fixtures and the bundled assets copied once (fonts, WAVs, launcher icons). The Flutter app is the working example to compare with, so it stays until the owner is happy with the Kotlin app (choice C4).
- **Flutter changes during the rebuild:** every change that ships in Flutter after `4.1.0+42` gets a row in §6 in the same change (new features wait: K10, Q1).
- **Commands, toolchain and CI jobs** for `frontends/android/` are specified in [stage-a-setup.md](stage-a-setup.md) (release and pipeline: [stage-f-release.md](stage-f-release.md)), and added to `AGENTS.md` when the first Kotlin code lands.

---

## 5. Module Map

Moved to [02-system-architecture.md](02-system-architecture.md): the module tree (§2), what each module holds (§3) and which module may depend on which (§4). [02 §8](02-system-architecture.md#8-changes-to-the-01-sketch) lists how the names changed from this charter's first sketch; the module column of §6 below uses the new names.

---

## 6. Parity Inventory

Every Flutter `4.1.0+42` feature, with a stable ID for tests and reviews. "Flutter source" is under `frontends/mobile/lib/`. Behaviour details are in the linked specs, not repeated here.

### 6.1 Shell, look & shared rules — `:app`, `:core:designsystem`, the pure rule modules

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
| SH-09 | 81 habit icons in 11 Icon sets, 20 routine icons, body tints when done, name on long-press | `ui/hp_icons.dart`, `ui/hp_controls.dart` | model (names, from `shared/habit-icons.json`), designsystem (drawings) |
| SH-10 | Motion rules: OS Remove animations → none; **Reduce motion** → 120 ms fades only | `ui/hp_theme.dart` | designsystem |
| SH-11 | Toasts (`#0A0A0A`, 4.5 s; Undo 6 s / 6.5 s), sheets (28 dp radius, guarded swipe-down) | `ui/hp_theme.dart`, `ui/hp_controls.dart` | designsystem |
| SH-12 | WCAG AA colours in every theme; 48 dp touch targets; TalkBack labels everywhere | `ui/hp_*.dart` | designsystem |
| SH-13 | Dates always show the month (year when not this year), weeks start Monday | `core/dates.dart` | model |
| SH-14 | Steady 60 Hz requested on start, resume and focus. **Changed by `K26`** (28 Dec 2026, from `5.0.1`): full speed while a page scrolls, 60 Hz otherwise | `data/system_channel.dart`, `MainActivity.kt` | app |
| SH-15 | Notification tap opens Today, or the Habit page for a habit's reminder (`routine:<id>`, `habit:<id>`), after unlock; it doesn't pick out the routine | `ui/home_shell.dart`, `data/reminders.dart` | app, reminders |
| SH-16 | Memory warnings drop derived figures, never data | `data/repository.dart` | data |
| SH-17 | Scoring (daily score, perfect day, streaks, perfect-day streak) identical to the server | `core/scoring.dart` | domain (`shared/scoring-cases.json`) |
| SH-18 | Routine rules (current routine, membership) | `data/routine.dart` | domain (`shared/routine-cases.json`) |
| SH-19 | Group rules (names, list parts, order) | `core/groups.dart` | domain |
| SH-20 | One set of limits for everyone (512 + 512 habits, 128 routines, 128 groups, 32 journals, 128 entries a day, 50,000 entries, 365,000 logged habit-days, 100 prompts, 50,000-char entries, 128 routines per habit, 16 devices), refusals with comma-grouped numbers; which limit applies when: [03 §7.5](03-domain-core-spec.md#75-limits-by-operation) | `data/repository.dart` | domain, data |

### 6.2 Today — `:feature:today` ([behaviour.md › Today](../../product/behaviour.md#today), `G1`–`G4`, `G24`–`G27`)

| ID | What the person gets | Flutter source |
|---|---|---|
| T-01 | Header: short month + accent ".", **Today** pill when away, Month calendar button, 56 dp score ring (no `%`) | `ui/today_screen.dart`, `ui/today_view.dart` |
| T-02 | Week strip following the finger, back to the first day of history and 4 weeks ahead, gold crown on exact 100%, picked day fades in 180 ms | `ui/today_week_header.dart` |
| T-03 | Month calendar unfolds (400 ms), months slide, always six rows so the height stays the same, stays open after picking; **Today** brings strip and calendar back | `ui/today_week_header.dart`, `ui/hp_slide_pager.dart` |
| T-04 | Past days editable; future days view-only (*"Future days are view-only previews."*) | `ui/today_screen.dart` |
| T-05 | Routine carousel: 82% width, live countdown, time range + duration or "Any", "x of y habits", tap to open/close the habit rows, **Current** pill on today | `ui/today_carousel.dart` |
| T-06 | Habit grid: two columns, compact and wide Tiles; compact layout changes under 380 dp and 340 dp | `ui/today_habit_grid.dart` |
| T-07 | Check-off Tile: tick circle animation, streak number rolls, flame lights/goes out | `ui/today_habit_grid.dart` |
| T-08 | Percentage Tile: bar follows the finger, saves in 5% steps, back to 0% clears | `ui/today_habit_grid.dart` |
| T-09 | Avoid Tile: Clean / Slip sliding pill; tapping the active one clears | `ui/today_habit_grid.dart` |
| T-10 | Not-done Tiles (no heading), then the **Completed section** with its fold arrow, remembered per device, open by default; future days have no Completed section | `ui/today_habit_grid.dart`, `app_controller.dart` |
| T-11 | Groups on Today: ungrouped first, group headings that fold (remembered apart from Tiles), a group with nothing left hides; done Tiles go to the Completed section in group order | `ui/today_habit_grid.dart`, `core/groups.dart` |
| T-12 | **Edit layout**: by button or by holding a Tile (Android's long press, 500 ms); jiggle; a Tile lifts after 180 ms; compact/wide badge; drag and ‹ › stay inside their own part and Group; no ticking; floating **Done** | `ui/today_habit_grid.dart`, `ui/today_screen.dart` |
| T-13 | Tile body opens the Habit page ("Back to Today") | `ui/today_habit_grid.dart` |
| T-14 | Un-ticking a habit with a note: *"Cleared <habit> and its note"* with 6.5 s **Undo** | `ui/today_screen.dart` |
| T-15 | "Write about today · N" pill opens the journal writer for that day | `ui/today_screen.dart` |
| T-16 | Create button: + turns into ×, menu **Routine** / **Habit**, light scrim | `ui/today_screen.dart` |
| T-17 | Empty and error states: *"Rest day — nothing scheduled"*, *"No habits yet — add your first habit"* + **Create habit**. Today has no error text of its own | `ui/today_view.dart` |
| T-18 | Perfect-day celebration (3 rings, 5 embers, corner flame, *"N-day streak · 100% today"*, 1.3 s; the flame then stays lit and still); obeys Celebrations and motion settings | `ui/today_celebration.dart` |
| T-19 | **Update required** card after a `426`, app keeps working offline | `ui/hp_theme.dart`, `data/sync_service.dart` |
| T-20 | Countdown refresh every minute; day rollover at midnight and on resume | `ui/today_screen.dart` |

### 6.3 Tiles, editors & Habit page — `:feature:tiles` (Tiles, editors), `:feature:stats` (Habit page)

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| TL-01 | "Tiles." + "N active habits", + button, **Habits \| Routines** switch tied to swipe (continues to Today / Journal past the edges) | `ui/habits_screen.dart` | tiles |
| TL-02 | Habit rows: icon, name, schedule/type/reminder line, Routine chips, importance | `ui/habits_screen.dart` | tiles |
| TL-03 | **Reorder**: drag handles and ↑ ↓ for habits and Group headings; a Group moves with its habits; a habit dragged past a heading changes Group | `ui/habits_screen.dart`, `ui/group_ui.dart` | tiles |
| TL-04 | **Group mode**: select rows, **Move N to a group** (New group…, Groups, No group), *"Moved 2 habits to Health"*, pencil to rename or delete (asks first) | `ui/habits_screen.dart`, `ui/group_ui.dart` | tiles |
| TL-05 | Group names: 40 characters, unique ignoring capitals, never "Completed"; empty Groups show *"No habits"* | `core/groups.dart`, `ui/group_ui.dart` | tiles, domain |
| TL-06 | **Archived · N** fold with **Restore** (back into its Group) | `ui/habits_screen.dart` | tiles |
| TL-07 | Routines list: done shading + check badge, *"Won't ring without habits"* | `ui/habits_screen.dart` | tiles |
| TL-08 | Today's timeline rail under both lists, ticking live | `ui/today_timeline.dart` | tiles |
| E-01 | Habit editor: live preview, Name (code-point limit as in Flutter), Type locked after saving, Icon by Icon set, Colour (5 + 4), Days | `ui/habit_form_screen.dart`, `ui/hp_form_parts.dart` | tiles |
| E-02 | **More options** with summary line: Description (100), Importance, Group (+ New group), Routines, Reminder (15-min stepper, tap for exact minute) | `ui/habit_form_screen.dart` | tiles |
| E-03 | New habits get a wide Tile; **View history & stats**, **Archive** (Undo), **Delete** (asks) | `ui/habit_form_screen.dart` | tiles |
| E-04 | Routine editor: preview, Name, **Start time** switch + stepper, Habits, Icon (Auto + 20), Colour | `ui/collection_sheet.dart` | tiles |
| E-05 | Routine **More options**: End time, **Rings on** days (0 mutes), Sound (5, plays a preview), Vibration (5, buzzes a preview); Delete keeps its habits | `ui/collection_sheet.dart` | tiles, reminders |
| E-06 | *"Discard unsaved changes?"* on Back, swipe-down, tapping outside, Cancel | `ui/hp_controls.dart` | tiles |
| H-01 | Habit page: contextual Back, **Edit**, Archived banner + Restore | `ui/habit_detail_screen.dart` | stats |
| H-02 | 2×2 tiles (percentage habits: *30-day average*, *Days with progress*) | `ui/habit_detail_screen.dart` | stats |
| H-03 | Swipeable month calendar (Done/Missed/Not due or 6 shades), **Open day** | `ui/habit_detail_screen.dart` | stats |
| H-04 | Add/edit the note of a logged day inline; Notes list selects its day | `ui/habit_detail_screen.dart` | stats |
| H-05 | 7 / 30 / 90-day bars; linked journal entries card | `ui/habit_detail_screen.dart` | stats |

### 6.4 Journal & Stats — `:feature:journal`, `:feature:stats`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| J-01 | "Journal." opens the Journals sheet: All journals or one, New / Edit journal (1–40 chars, 9 colours); main journal renamable, never deletable; deleting another asks with its count | `ui/journal_screen.dart` | journal |
| J-02 | Search and Filter (one mood, one tag, one habit or routine); last journal remembered per device | `ui/journal_screen.dart` | journal |
| J-03 | Day headers with the day's score; rows with time, mood dot, title, 2/4-line rich-text preview, tags, AI dot (*"Added via …"*); lazy list for years of entries; a button to the top or the end once more than 10 entries are scrolled past | `ui/journal_screen.dart`, `ui/journal_markdown.dart` | journal |
| J-04 | Entry sheet: full height, tappable `#tags`, Edit, instant Delete with 4.5 s Undo | `ui/journal_editor_sheet.dart` | journal |
| J-05 | Writer: date (1 January 2020 to today), Title (120), prompt, rich-text body (50,000 chars), inline `#tags`, toolbar **B** *I* U and **…** (Mood, Link, Prompt, Tag), move to another journal | `ui/journal_composer_sheet.dart`, `ui/journal_mood.dart` | journal |
| J-06 | Prompts: 24 built-in with Shuffle + **My prompts** (add, delete; max 100) | `core/journal_prompts.dart` | journal (`shared/journal-prompts.json`) |
| S-01 | "Stats." + *"Through <date> · averages use completed days"*, 4 count-up tiles | `ui/stats_screen.dart` | stats |
| S-02 | Month calendar with 6 shades, today's ring, **Open day** | `ui/stats_view.dart` | stats |
| S-03 | 7/30/90 Trends chart: daily line, 7-day average, Day-1 message, lone dots, touch read-out, TalkBack summary | `ui/stats_charts.dart` | stats |
| S-04 | Completion by habit (percentage habits show 30-day average), opens the Habit page | `ui/stats_screen.dart` | stats |
| S-05 | Mood & Journal card for the chosen range | `ui/stats_screen.dart` | stats |

### 6.5 Settings, account & guest — `:feature:settings`, `:feature:auth`, `:core:data`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| ST-01 | Profile card (email, *"No account · this phone only"* or the pending address) + 7 rows with live values; sub-pages pin "← Settings" | `ui/settings_screen.dart` | settings |
| ST-02 | **Account**: display name, email, Change email (password, confirm by email), Change password (signs out others), Sign out, Delete account | `ui/settings_cards.dart`, `ui/settings_sheets.dart` | settings |
| ST-03 | **Appearance**: Theme 2×2, Accent colour, Celebrate perfect days, Motion (Match device / Reduce), Vibrate on ticks | `ui/settings_cards.dart` | settings |
| ST-04 | **Notifications**: permission state, allow once (never on cold start), on-time (exact) reminders, **What rings** in time order opening each editor | `ui/settings_cards.dart` | settings, reminders |
| ST-05 | **Privacy & security**: Fingerprint lock (asks first), New sign-in emails, Signed-in devices N of M (sign out one / all others), Recent activity + Show all (90 days) | `ui/settings_cards.dart`, `ui/activity.dart` | settings, security |
| ST-06 | **Data & sync**: status, **Sync now**, refused changes until dismissed; Export everything (JSON), habits log CSV (with `group`), journal CSV; Import (JSON, CSV, Loop `.csv`/`.zip`) with preview, merge or replace (asks) | `ui/settings_screen.dart`, `ui/import_sheet.dart`, `data/csv_export.dart`, `data/importers/` | settings, data, importer |
| ST-07 | **AI & MCP**: server address + Copy, quick setup (Claude, ChatGPT, Cursor, Antigravity, Other), connected apps and keys, new key shown once, 5 permission switches, Revoke | `ui/settings_ai.dart` | settings |
| ST-08 | **About**: Privacy policy, Terms of use, Help & support, Open-source licences, Version, Server | `ui/settings_cards.dart`, `ui/links.dart` | settings |
| AC-01 | Welcome screen on first install only: **Start without an account**, **Log in or sign up**, live Today preview | `ui/welcome_screen.dart`, `ui/welcome_preview.dart` | auth |
| AC-02 | Log in \| Sign up in place (Name optional), password dots, Show/Hide, unconfirmed email → **Resend** | `ui/login_screen.dart`, `ui/account_screens.dart` | auth |
| AC-03 | **Self-hosted server** on Log in (HTTPS only in release builds; server checked first) | `ui/login_screen.dart` | auth, network |
| AC-04 | Forgot password: email → 6-digit code boxes (*FAILED* with tries left / *ACCEPT*) → new password twice | `ui/reset_code_screen.dart` | auth |
| AC-05 | *"Welcome"* / *"Welcome back"* while the first sync runs (≤12 s), *"Moving your phone's data…"* | `ui/welcome_back_screen.dart` | auth |
| AC-06 | Lock screen (fingerprint or phone PIN) on open and resume; recents preview blanked while locked | `ui/lock_screen.dart`, `data/app_lock.dart` | auth, security |
| AC-07 | *"You were signed out"*: plain `401` keeps data and clears reminders; `account_deleted` wipes; another account or server wipes at log-in (asks first when a guest's move is unfinished, C14), the same account keeps unsynced edits | `app_controller.dart` | data |
| GU-01 | Guest: full app offline, same limits, main journal made, **zero** server calls | `app_controller.dart` | data |
| GU-02 | Guest Settings pages: Account (Log in / Create account), Privacy (lock only), AI (*"Needs an account."*), Data & sync (backup, CSV exports, import, **Delete guest data**) | `ui/settings_guest.dart` | settings |
| GU-03 | Create account from guest (phone's main journal ID sent; *"An account already exists…"* + Log in; **Log in to finish** while waiting) | `app_controller.dart`, `ui/login_screen.dart` | data, auth |
| GU-04 | Log in to the pending address moves everything (download first, adopt main journal, join day notes, same IDs) | `data/local_db.dart`, `data/sync_service.dart` | data |
| GU-05 | Log in to another account: empty phone signs in; otherwise *"Bring this phone's data?"* → Add (room check first) / Use only my account's (asks again, offers backup) / Cancel; same-name Groups become one | `data/guest_merge.dart`, `ui/guest_login_sheet.dart` | data, auth |
| GU-06 | Save a backup file (`habits-pen-backup-YYYY-MM-DD.json`, version 2, system file picker, no storage permission) | `data/backup.dart`, `data/backup_files.dart` | data, importer, settings |
| GU-07 | Restore a backup file (server's rules, version 1 accepted, any size and above the limits (K8; Flutter: 50 MB and within the limits), asks, replaces at once, re-plans reminders) | `data/backup.dart` | data, importer |

### 6.6 Sync & reminders — `:core:data`, `:core:network`, `:core:reminders`

| ID | What the person gets | Flutter source | Module |
|---|---|---|---|
| SY-01 | Every change saved on the phone first; works fully offline | `data/repository.dart`, `data/local_db.dart` | data, database |
| SY-02 | Sync after changes, on a timer, on resume and on **Sync now**; uploads ≤500 rows/~512 KB, downloads by pages; lost replies retried safely | `data/sync_service.dart` | data, network |
| SY-03 | Refused rows settled (server copy or removed; kept on the phone when the account is only full, C17) and listed in Settings | `data/sync_service.dart` | data |
| SY-04 | Server restore detection (`resend` / `discard`) and purge fresh start | `data/sync_service.dart`, `data/local_db.dart` | data |
| SY-05 | `426` keeps working offline with the Update required card; `429` waits for `Retry-After` | `data/sync_service.dart` | data, network |
| SY-06 | `X-Habits-Client: android/<version>` on every request; release builds refuse `http://` | `data/api_client.dart` | network |
| SY-07 | Day notes (one per day) stored, synced, backed up and joined on guest move; no Android screen edits them | `data/local_db.dart` | data |
| R-01 | Routine reminders on chosen weekdays when ≥1 member habit is due, naming due habits (*first 3 + N more*) | `data/reminders.dart` | domain (plan), reminders |
| R-02 | Habit reminders on due days | `data/reminders.dart` | domain (plan), reminders |
| R-03 | Channels `habit_reminders` and `routine_v1_<sound>_<vibration>`, unused routine channels pruned, small icon `ic_stat_habit` | `data/reminders.dart` | reminders |
| R-04 | 4 bundled WAVs and 5 vibration patterns; editor previews play even on silent | `data/device_feedback.dart`, `MainActivity.kt` | reminders |
| R-05 | Exact when allowed, otherwise inexact; at most 450 scheduled; survive reboot, time-zone and clock changes; nothing re-planned on a plain tick | `data/reminders.dart` | domain (plan), reminders |

### 6.7 New in `5.0.0`

Nothing (K10). The rows for widgets (W-…), the lock-privacy switch (W-L) and the watch (WO-…) moved to [after-the-first-version.md](after-the-first-version.md); their IDs stay reserved.

---

## 7. Starting Fresh

The Kotlin app begins with an empty database and the welcome screen, like any first install (K11, [ADR 0014](adr/0014-start-fresh.md)).

| Who | How their data gets there |
|---|---|
| Someone with an account | logs in; the first sync brings everything the server has. Changes the old app hadn't synced yet are not carried over |
| Someone without an account | saves a backup file in the old app (**Settings › Data & sync**) and restores it in the new one |
| Everyone | sets theme, accent, lock and notification permission again |

- **While it is being built** the app is called **Habits Pen (new)** and has its own app ID, so it sits beside today's app and both can be compared on one phone.
- **At the release** it takes the real app ID. Installed over the old app, it clears what that app kept on the phone before it starts (choice C19, [04 §6.1](04-persistence-and-upgrade.md#61-what-the-old-app-left-oldappcleanup-app-choice-c19)). The release notes tell testers to save a backup first.

---

## 8. Agent's Choices, Told (object if you disagree)

| ID | Choice |
|---|---|
| C1 | `5.0.0` targets Android 16 like today's app; Android 17's changes come in their own later release. |
| C2 | On hold with widgets and the watch ([after-the-first-version.md](after-the-first-version.md)). |
| C3 | Steady 60 Hz stays, as in `4.1.0+42`, until phone measurements show higher refresh rates are just as smooth. **Changed by `K26`** (28 Dec 2026): full speed while a page scrolls, measured on the Pixel 7. |
| C4 | The Flutter code is removed once you are happy with the Kotlin app, in its own change, with your approval. Until then it is the example every screen is compared with. |
| C5 | Importing a Habits Pen JSON file brings habits in without their Groups, as Flutter, the web and the server do today (restoring a guest backup keeps them). `5.0.0` keeps this; changing it is a separate decision. |

## 9. Questions for the Owner

None is open. Q2 (which widgets), Q3 (the watch needs the Google Play version) and Q4 (what the watch does) are asked when that work starts ([after-the-first-version.md](after-the-first-version.md)).

| ID | Question (plain words) | Answer |
|---|---|---|
| **Q1** | While the Kotlin app is being built, should the current app get **only fixes and launch work**, or also **new features** (each new feature then has to be built twice)? | Only fixes and launch work, read from K10: remaining features come after the Kotlin build has been tested. |
