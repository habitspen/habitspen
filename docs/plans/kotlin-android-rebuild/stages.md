# Kotlin Android Rebuild: The Six Stages

Written 22 Dec 2026. The brief for each stage: what the PLAN part must decide, and what the CHECK part looks at hardest. How a stage runs, the text to paste for each chat and the rules are in the [README](README.md). CHECK and FIX happen in one chat (K13). Which laptop builds which rows is in [two-laptops.md §2](two-laptops.md#2-who-does-what-and-when). IDs such as `T-07` are rows of the parity list in [01 §6](01-charter-and-parity.md#6-parity-inventory); **a stage is finished when all its rows work like today's app.**

Flutter files are under `frontends/mobile/lib/`.

---

## Stage A · Foundation

**You can try:** a plain, ugly test screen in **Habits Pen (new)**. Add a habit, tick it, see today's score and streak change, close the app, open it again: everything is still there. The screen is thrown away in Stage B; what is under it stays.

**Rows:** SH-13, SH-16 to SH-20, SY-01, and the storage side of SY-07.

**Already specified:** [02](02-system-architecture.md), [02b](02b-coding-standards-and-slop-ban.md), [03](03-domain-core-spec.md), [03b](03b-domain-rules-spec.md), [04](04-persistence-and-upgrade.md), and from [04c](04c-accounts-writes-and-privacy.md) §3 (wiping), §4 (the write gate) and §5 (`meta` keys).

**Read also:** `core/models.dart`, `core/scoring.dart`, `core/dates.dart`, `core/groups.dart`, `data/routine.dart`, `data/local_db.dart`, `data/repository.dart`; `backend/app/services/scoring.py`, `backend/app/config.py`; `shared/scoring-cases.json` (112 cases), `shared/routine-cases.json`; `.github/workflows/ci.yml`.

**PLAN decides:**

1. The slices. A good order: the empty project with its checks, an app that opens and says hello → the rules (`:core:model`, `:core:domain`) against the shared cases → the database, the write gate and `HabitStore` → the test screen.
2. Which modules exist from the start. Only the ones this stage fills; the others arrive with their stage, although [02 §2](02-system-architecture.md#2-module-tree) already names them.
3. The exact library versions, looked up on the day and written into the version catalog.
4. The PC side: one script that builds the `preview` app and installs it on the phone that is connected (`frontends/android/tool/`, like Flutter's `install_phone_build.ps1`, 32-bit for the A01), and one CI job that runs `./gradlew check`.
5. What `AGENTS.md` and `docs/architecture/testing.md` say about the new folder and its commands.

**Not in this stage:** any real screen, the network, reminders, backup files.

**CHECK, look hardest at:**

- every shared case passes, and the tests really read the files in `shared/`;
- two writes at the same moment, a write that is cancelled half-way, the app killed between two writes;
- a tick changes only that habit's figures, and the patched figures equal freshly loaded ones;
- the [Gate 1 answers](gate-1-resolution.md) C3, C6, H2, H9 and H10 in the real code, not on paper;
- modules, layers or checks that cost work and protect nothing yet.

---

## Stage B · The Look, Today and Tiles

**Planned:** [stage-b.md](stage-b.md), [stage-b-screens.md](stage-b-screens.md).

**You can try:** the app without an account, every day. Welcome screen → **Start without an account** → make habits, routines and Groups → tick them on Today. All four themes and four accents.

**Rows:** SH-01 to SH-12, SH-14, T-01 to T-20 except T-13 (opens the Habit page), T-15 (journal) and T-19 (server), TL-01 to TL-08, E-01 to E-06 except the sound and vibration previews, AC-01.

**Read:** `docs/architecture/mobile-architecture.md`, `docs/architecture/mobile-gotchas.md`, `docs/product/behaviour.md`, `docs/product/ui-ux-brief.md`; `ui/hp_*.dart`, `ui/home_shell.dart`, `ui/launch_intro.dart`, `ui/welcome_*.dart`, `ui/today_*.dart`, `ui/habits_screen.dart`, `ui/group_ui.dart`, `ui/habit_form_screen.dart`, `ui/collection_sheet.dart`; `shared/habit-icons.json`; ADR [0005](adr/0005-navigation-and-state.md).

**PLAN decides** (two files: `stage-b.md` for the look and the frame, `stage-b-screens.md` for the screens):

1. **The look as named values:** colours of the 4 themes × 4 accents, the 9 habit colours, type sizes, spacing, corner radii, shadows, durations and curves, each read from `hp_theme.dart`. Outfit and Urbanist from Flutter's assets.
2. **The icons:** 81 habit, 20 routine and 5 bar icons, how they are drawn, and the test that compares their names with `shared/habit-icons.json`.
3. **The controls:** press effect, buttons, switch, segmented control, day picker, time stepper, colour swatches, sheet with its guarded swipe-down, toast with Undo, score ring.
4. **Movement as today:** the same animations and times; **Reduce motion** gives 120 ms fades; Android's *Remove animations* gives none; steady 60 Hz (choice C3). Liquid Glass uses one cached picture of its glow, no live blur.
5. **Speed rules for Compose** that a test or a check can enforce: what may be read while scrolling or dragging, how the five tabs stay instant, how lists keep their identity.
6. **Each screen:** its states (loading, empty, error, guest, archived), its `UiState` and events, its texts, what the keyboard and TalkBack do, and the layout at 360×640 dp with text at 2×.
7. **Screenshot tests:** the tool, and which screens in which themes.

**Not in this stage:** the Journal, Stats and Settings tabs (their buttons are there and say what is coming, in this test build only), reminders (the editors store the times, nothing rings), log in.

**CHECK, look hardest at:**

- side by side with today's app on the A15 and the A01: every Today and Tiles row, every sheet, all themes;
- dragging, swiping between tabs, the percentage bar and Edit layout on the slow A01;
- midnight, a time-zone change, the first day of history, future days;
- text at 2×, TalkBack, *Remove animations*;
- colours, sizes or texts that differ from the Flutter source without a reason.

---

## Stage C · Journal, Stats, Habit Page, Settings and Backups

**You can try:** save a backup in today's app, load it in the new one, and flip between both apps: same scores, same streaks, same calendar, same entries.

**Planned** 24 Dec 2026: [stage-c.md](stage-c.md), [stage-c-journal.md](stage-c-journal.md), [stage-c-screens.md](stage-c-screens.md).

**Rows:** J-01 to J-06, S-01 to S-05, H-01 to H-05, T-13, T-15, ST-01, ST-03, ST-08, the guest side of ST-06, GU-01, GU-02 (without App Lock), GU-06, GU-07, SY-07.

**Already specified:** [04b](04b-backup-export-import.md); limits per operation in [03 §7.5](03-domain-core-spec.md#75-limits-by-operation).

**Read:** `ui/journal_*.dart`, `ui/stats_*.dart`, `ui/habit_detail_screen.dart`, `ui/settings_screen.dart`, `ui/settings_cards.dart`, `ui/settings_guest.dart`, `ui/import_sheet.dart`, `ui/links.dart`; `data/backup*.dart`, `data/csv_export.dart`, `data/importers/`, `core/journal_prompts.dart`; `shared/import-cases/`, `shared/journal-prompts.json`.

**PLAN decides:**

1. Each screen as in Stage B, item 6.
2. The rich text of journal entries: which marks exist, how they are typed and shown, exactly as `journal_markdown.dart`.
3. The charts and calendars: drawn by hand, with their touch read-out and spoken summary.
4. The small script that saves Flutter's own answers for imports and exports ([04 §10](04-persistence-and-upgrade.md#10-tests-and-checks)).

**Not in this stage:** account pages, AI & MCP, Notifications, App Lock.

**CHECK, look hardest at:**

- a real backup from today's app with a year of data, on the A01: complete, and every figure on Stats and the Habit page equal to today's app;
- a full account's worth of data saved and restored ([Gate 1](gate-1-resolution.md) C5, H5, H6, H8);
- damaged, huge and hostile files; cancelling in the middle; a full phone;
- a journal with thousands of entries: scrolling, searching, memory.

---

## Stage D · Reminders and App Lock

**Planned** 24 Dec 2026: [stage-d.md](stage-d.md), [stage-d-reminders.md](stage-d-reminders.md).

**You can try:** a reminder rings at its time with its sound, also after a restart; tapping it opens the right place. With App Lock on, the app asks for your fingerprint and hides itself in the recent-apps list.

**Rows:** R-01 to R-05, SH-15, ST-04, the lock in ST-05 and GU-02, AC-06, the previews of E-05.

**Read:** `data/reminders.dart`, `data/device_feedback.dart`, `data/app_lock.dart`, `data/system_channel.dart`, `ui/lock_screen.dart`, `frontends/mobile/android/app/src/main/` (manifest, `MainActivity.kt`, the WAV files); *Routines Ringing* in `docs/architecture/mobile-architecture.md`; `docs/product/privacy-and-retention.md`.

**PLAN decides:**

1. **From plan to alarm:** `planReminders` ([03b](03b-domain-rules-spec.md)) says what should ring; this stage sets, changes and cancels only the alarms that differ. A plain tick touches none. At most 450 are set, because Android allows an app 500.
2. **The exact moment:** `ZonedDateTime.of(day, time, zone)`. A time that a clock change skips rings after the gap (02:30 → 03:30); a time that happens twice rings the first time only.
3. **What sets them again:** restart, app update, clock and time-zone changes, opening the app.
4. **Permissions:** notifications are asked for once and never at a cold start; without permission for exact alarms they ring a little late instead of failing.
5. Channels `habit_reminders` and `routine_v1_<sound>_<vibration>`, the four sounds, the five vibrations.
6. **App Lock:** when it locks, when it asks, what happens on rotation, on a notification tap and after Android closed the app. The recent-apps picture is hidden exactly as today.
7. The manifest: `allowBackup="false"` and Android 12's rules for moving to a new phone, so habits and journals never end up in a cloud backup.

**Not in this stage:** ticking or snoozing from a notification, widgets.

**CHECK, look hardest at:**

- phone switched off over a reminder's time, permission taken away, battery saver, 450 reminders, both clock changes, a flight across time zones;
- ways around the lock: recent apps, rotation, notification tap, a second window, the app closed by Android;
- anything private in Android's log.

---

## Stage E · Accounts and Sync

**You can try:** log in with a test account and see the same habits as on the website. Change something on either side and watch it arrive on the other. Start as a guest, then move into an account without losing anything.

**Rows:** AC-02 to AC-05, AC-07, GU-03 to GU-05, SY-02 to SY-06, ST-02, ST-07, the rest of ST-05 and ST-06, T-19.

**Already specified:** [04c](04c-accounts-writes-and-privacy.md), [04 §6](04-persistence-and-upgrade.md#6-where-the-sign-in-is-kept-keystoresessionstore--sessionstore), ADRs [0003](adr/0003-networking-and-serialization.md), [0008](adr/0008-session-bound-to-its-account.md), [0009](adr/0009-write-gate.md).

**Read:** `data/api_client.dart`, `data/sync_service.dart`, `data/guest_merge.dart`, `app_controller.dart`, `ui/login_screen.dart`, `ui/account_screens.dart`, `ui/reset_code_screen.dart`, `ui/welcome_back_screen.dart`, `ui/guest_login_sheet.dart`, `ui/settings_sheets.dart`, `ui/settings_ai.dart`, `ui/activity.dart`; `docs/architecture/backend-data-and-sync.md`, `backend/app/routers/sync.py`; `scripts/test_live_sync.py`.

**PLAN decides:**

1. **Every request** the app sends: address, what goes in, what comes back, which screen uses it.
2. **When it syncs, as today:** 0.8 s after a change, every 60 s while the app is open, on returning to it, and on **Sync now**. Nothing runs in the background.
3. **One round of sync**, step by step: upload at most 500 rows and about 512 KB at a time in the server's order (Routines, Groups, habits, entries, day notes, journals, prompts, journal entries), download in pages, store each page and its position together, publish nothing when nothing changed.
4. **The special answers:** `401` (signed out, data kept), `401 account_deleted` (wiped), `426` (update required, goes on offline), `429` (wait as told), refused rows, a server restored from a backup, a phone that was away too long (`restart: "purged"`).
5. **Guests make no request at all** until they tap Log in or Create account.
6. The account screens, as in Stage B, item 6.
7. How `scripts/test_live_sync.py` drives the Kotlin app's sync against a real local server.

**Not in this stage:** background sync, push messages, new account features. A server change only when something can't work without it, and then it keeps the website working (K11).

**CHECK, look hardest at:**

- the connection lost at every step, the same change made on two devices, a tick during a sync round, log out during a round;
- two accounts and two servers on one phone: no request ever carries one account's sign-in with the other's data ([Gate 1](gate-1-resolution.md) C1);
- a guest's move stopped at every step (C2), and into an account that is full (H6);
- an import whose answer is lost (H7);
- `http://` addresses, redirects, tokens or emails in the log.

---

## Stage F · Compare, Speed Up, Release

**You can try:** the finished app. You run it for as long as you like, and what you find is fixed before anything is released.

**Planned** in [stage-f.md](stage-f.md) (split, slices, the owner's decisions), [stage-f-compare.md](stage-f-compare.md) (the walk, the speed) and [stage-f-release.md](stage-f-release.md) (release build, clean start, Google Play). Since K22 the old app is measured as it is installed; no test version of it is built.

**Rows:** all of them, once more.

**Read:** `docs/architecture/testing.md`, `docs/product/play-store-release.md`, `docs/product/play-closed-test.md`, `.github/workflows/release-android.yml`, `frontends/mobile/tool/`.

**PLAN decides:**

1. **The walk:** every row of the parity list, new app beside today's app, 4 themes, A15 and A01, with a list of what differs.
2. **Speed**, measured the same way in both apps: cold start, tab change, scrolling Today and Journal, week and month swipes, a tick, opening an editor, memory with the `heavy` test account. The new app must be at least as smooth ([01 §1](01-charter-and-parity.md#1-charter)).
3. **The release build:** signing with the owner's key, which agents never open; code shrinking; what may be in the app file (gate G9); size per phone type; the commands for the `.aab` and `.apk`; the release workflow.
4. **Installed over the old app:** the clean start of [ADR 0014](adr/0014-start-fresh.md) rule 6, tried on both phones with reminders set and an account signed in.
5. **For Google Play:** release notes that tell testers to save a backup first, the exact-alarm declaration, whether anything in the listing changes.
6. **What the owner decides here:** whether the old app is told to update (`min_android_version` = `5.0.0` on the server), when testers get it, when the Flutter code is removed (choice C4), and which item of [after-the-first-version.md](after-the-first-version.md) comes first.

**CHECK, look hardest at:** the release build itself (not the test build) on both phones; anything the shrinking broke; permissions and open doors in the final manifest; a restored backup with a year of data; a parity row nobody has looked at.
