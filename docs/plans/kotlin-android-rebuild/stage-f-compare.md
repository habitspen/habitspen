# Stage F: The Walk and the Speed

Belongs to [stage-f.md](stage-f.md). §1 is how every screen is compared, §2 to §4 how both apps are measured and what is repaired. *Kapp* and *Fapp* as defined there.

---

## 1. The Walk

**Every row of [01 §6](01-charter-and-parity.md#6-parity-inventory) is looked at on both phones, Kapp beside Fapp.** The result is one file, `stage-f-walk.md`, made by F3 and completed by F8.

### 1.1 The file

One table per part of 01 §6, with its 104 rows in the same order:

| Column | Holds |
|---|---|
| Row | the ID, `T-07` |
| A15 · A01 | **same**, **repaired**, **told** (differs on purpose: the K or C number), or **open** with a number of the list below |
| How it was seen | a few words: *"ticked, un-ticked, streak 6 to 7"*. *"Looks fine"* isn't an answer |

Under the tables, the list of differences: number, row, phone, what Kapp does, what Fapp does, the file and line, outcome. If the file passes 400 lines, the list moves to `stage-f-walk-differences.md`.

**What counts as a difference:** another text, size, colour, place, order, sound, vibration, time or answer to a touch, that a person could notice. Not a difference: how letters are smoothed, a shadow that is one pixel softer, and what a K or C number says. Known ones on purpose, not to be "repaired": K7, K8, C10, C17, C41, C43, C45, and that Fapp's release build sets no reminders at all (its icon was shrunk away; [log](../../logs/work/2026-12/2026-12-25-kotlin-stage-d-chat-1.md)). R-01 to R-05 are therefore compared with Fapp's **source** and with [stage-d-reminders.md](stage-d-reminders.md), not with its phone build.

### 1.2 The same data in both

1. **First save what is there.** In both apps **Settings › Data & sync › Save a backup file**, then `adb pull` into `%TEMP%\habitspen-walk\<serial>\`. An app that is signed in is synced first, stays signed in, and is walked with its own account; its backup isn't needed. These files are the owner's: never into the repository, never shown in a log.
2. `python tool/make_sample_backup.py --size year --today <today>`, push it, restore the same file in both apps. For long lists `heavy`, for the Journal `journal`.
3. **Rows that need an account** (AC-02 to AC-07, GU-03 to GU-05, ST-02, ST-05 to ST-07, SY-02 to SY-06): Kapp against `python scripts/test_live_sync.py --serve` with the debug build where something is deleted, refused or emailed; against the real server only log in, sync and looking, with a test account of `test-accounts.local.md`. Fapp's side is its source and, where it is signed in already, its screens. **No test sends an email to anybody, and no address or password goes into a log, file name or command that a log quotes.**
4. **At the end** both apps get their own backup back, and theme, accent, text size, animation and navigation settings are as they were. The log says so.

### 1.3 The order

One theme is walked completely, the others are walked for what a theme can change. So nobody taps through 104 rows eight times:

| Round | What | Theme |
|---|---|---|
| 1 | every row, in the order Welcome, Today, Tiles, both editors, Habit page, Journal, Stats, Settings and its pages, account, reminders, lock | Light |
| 2 | one picture per screen, sheet, menu, toast and empty state, beside Fapp's | Dark, Black, Liquid Glass |
| 3 | Today, Tiles, both editors, writer, Stats, each page of Settings at 2× text, at the largest display size, and sideways | Light |
| 4 | the same screens with TalkBack's names read from `adb shell uiautomator dump`; TalkBack itself switched on for Today, one editor and the writer | Light |
| 5 | **Reduce motion**; Android's *Remove animations*; gesture navigation, then three buttons | Dark |
| 6 | what earlier logs never saw (§1.4) | any |

Pictures are taken with `adb exec-out screencap -p`, into `%TEMP%\habitspen-walk\`, side by side at the same place of the same data. **A video of both apps for everything that moves** (`adb shell screenrecord`, 60 Hz), looked at picture by picture where the eye isn't sure: sheets, tab change, week and month, tick, celebration, + menu, Edit layout, Reorder, theme change, launch.

### 1.4 What earlier stages left open

Collected from the logs' *Not run* and *Not proven*. A line is done when `stage-f-walk.md` says how. The CHECK + FIX of Stages D and E may have closed some; look there first.

- a sheet held half-way, then let go up and down; a sheet closed with the keyboard open;
- *Open day* and restoring an archived habit, on the phone;
- the chart of Trends followed by a finger;
- App Lock's fade with Reduce motion; the lock with a phone that has no fingerprint sensor (A01: PIN; the owner types it);
- *Silent* without vibration ringing; reminders over at least two days and after a night without use; after a restart of the phone (the A01 waits for its PIN);
- another time zone and a changed clock on a real phone, set back afterwards;
- battery saver, **only with Android's own switch in the quick settings.** Never `settings put global low_power 1`: on Samsung it starts *Maximum power saving* and stops the owner's apps;
- a guest's move with a bad connection, and one that goes on by itself after a restart;
- a full phone: checked by the tests with `freeBytes`; a phone isn't filled on purpose.

Whether a sound is pleasant and a vibration strong enough only a person can say. The report asks the owner to listen to the five sounds, once.

---

## 2. Speed, Measured the Same Way in Both Apps

### 2.1 How

Android's own counter `gfxinfo` doesn't see Flutter, and Google's Macrobenchmark can't look into an installed release app that doesn't allow it. **What both apps have in common is the screen:** Android notes when each picture was shown. `tool/measure_speed.py` reads that from a **Perfetto trace** (`android.surfaceflinger.frametimeline`), one per touch:

```powershell
python tool\measure_speed.py --serial RF8WC04AAZY --apps kapp,fapp --runs 3
python tool\measure_speed.py --serial RF8WC04AAZY --apps kapp --only tab_change --runs 1
```

For each action, ten times:

1. bring the app to the action's start (the steps are in the list), wait 600 ms;
2. start the trace, then the touch (`input swipe` or `input tap`), wait until the screen is still, stop the trace; all in one `adb shell` call so that the cable adds no pauses;
3. count the **screen's** pictures in the trace. A picture that only other windows drew (the status bar) is left out. Fapp draws into a layer of its own that Android doesn't follow by name, so the screen's pictures are counted. Kapp's window is named on every picture it draws, so for Kapp a picture that names no window (a refresh with nothing newly drawn) is left out too; for Fapp it can't be told apart and counts.

**Late** is a gap between two shown pictures of more than 1.5 refreshes **while something moves:** between the first and the last picture of the movement. A gap longer than 250 ms ends a movement if the action lists a pause there; otherwise it counts, and is printed as *longest pause*.

**The share of an action** is late gaps ÷ all gaps of its ten touches. Also printed: number of pictures, longest pause.

- **Why not `dumpsys SurfaceFlinger --latency`,** the method of [stage-b.md §6.2](stage-b.md#62-speed-rules-each-with-a-check) this plan first named: tried 26 Dec 2026 on the A15 (Android 17), where the list only shows a movement's pictures once the **next** movement begins, so every gap it gave was wrong.
- **Package names:** Kapp `com.habitspen.app.next`, `preview` build; Fapp `com.habitspen.app`.
- **Places** are kept in `tool/speed-actions.json`, in pixels per phone, for both apps and where needed for one. They are found once: Kapp's with `uiautomator dump`, Fapp's from a screenshot. TalkBack or `uiautomator` never run during a measurement: both make Flutter do extra work.
- **After each touch the tool proves that it hit:** a picture before and after must differ, and the app must still be in front. If not, the action is *not measured*, never 0 %.
- While it runs the tool fixes the brightness, keeps the screen on and allows no pop-ups; afterwards it puts all three back, also after a run that was stopped.

### 2.2 Fair

- Same phone, same hour, same data (`--size heavy`, restored in both), same theme, same place in the list.
- **Runs alternate:** Kapp, Fapp, Kapp, Fapp, Kapp, Fapp. The middle of three counts. Fewer than three measured runs for either app gives an incomplete comparison. Single runs are useful for diagnosis.
- Screen on 60 Hz, brightness fixed, battery above 40 %, not warm (`dumpsys battery`, under 38 °C; otherwise wait), battery saver off, nothing downloading, other apps closed.
- Both compiled the way Google Play leaves them after a night: `adb shell cmd package compile -m speed-profile -f <package>`, once before the first run. Fapp's Dart code is compiled already; the line is harmless there.
- Light first. Then Liquid Glass, the heaviest, for the actions marked **G**.
- **Time:** an action takes about half a minute for one app; the whole table with three runs of both apps about an hour and a half on each phone. It runs alone in the background; a single action with `--only` answers in under a minute while repairing.

### 2.3 The actions

Taken from Fapp's own walk (`integration_test/walkthrough_test.dart`). Its old numbers were made in another way and are no yardstick.

| Action | What the finger does |
|---|---|
| `today_scroll` **G** | up and down over the whole page |
| `today_week_swipe` **G** | one week back, one forward |
| `today_calendar` | open and close the month calendar |
| `today_month_swipe` | one month back, one forward, calendar open |
| `today_carousel` | next Routine card and back |
| `today_card_open` | a tap that opens a card, one that closes it |
| `tick`, `untick` | a tick on a habit that has a Tile above and below it |
| `percent_drag` | a slow drag from 10 % to 90 % |
| `edit_layout` | in with the button, out with **Done** |
| `create_menu` | open and close + |
| `tab_change` **G** | Today → Tiles → Journal → Stats → Settings → Today by taps, 700 ms apart |
| `tab_swipe` **G** | the same by swipes |
| `tab_far` | Today → Settings → Today |
| `tiles_scroll` | up and down |
| `tiles_routines` | Habits \| Routines and back |
| `editor_habit`, `editor_routine` | open and close |
| `journal_scroll` **G** | fast, with `--size journal` |
| `journal_entry`, `journal_writer` | open and close |
| `stats_scroll`, `stats_month_swipe`, `stats_range` | scroll; a month; 7 → 30 → 90 days |
| `habit_page` | open from a Tile, scroll, back |
| `settings_page` | Appearance in and back |
| `theme_change` | Light → Dark → Light |

**Start:** `adb shell am start -S -W -n <package>/<activity>`, ten times, `TotalTime`; the middle value and the slowest. Android counts to each app's own first picture, for Fapp too. In addition once by eye, from a screen recording: tap to the first real content, because a splash may hide waiting.

**Memory:** `dumpsys meminfo <package>`, *TOTAL PSS*, with the `heavy` file in both: (a) 30 s after the start, on Today; (b) after five tabs, ten scrolls of the Journal and both editors, back on Today, 30 s later; (c) 30 s in the background.

### 2.4 What passes

| | Kapp must |
|---|---|
| late pictures | have at most Fapp's share **+ 1 percentage point** (choice C49); on the A15 also stay under 5 % |
| longest pause | have none above 100 ms that Fapp doesn't have too |
| start, middle of ten | not be slower than Fapp by more than 5 % |
| memory (a), (b), (c) | not need more than Fapp |

Where Fapp itself is above 5 % on the A15, being better than Fapp isn't enough: 5 % holds. On the A01 Fapp is the measure.

**The numbers so far** are a hint where to look, not a result: they come from single runs of older builds.

| Seen before Stage F | Kapp | Fapp | Source |
|---|---|---|---|
| start, A01 | 690–730 ms | 777 ms | logs of 18 and 24 Dec |
| Habits \| Routines, A01 | 6.0 %, pause 167 ms, then repaired | 2.6 % | [stage-b-check.md](stage-b-check.md) |
| Habits \| Routines, A15 | 4.3 % | 0.5–2.1 % | [B, chat 2](../../logs/work/2026-12/2026-12-23-kotlin-stage-b-chat-2.md) |
| scroll Today, A01 | 3.3 % | 0.2 % | stage-b-check.md |
| swipe Routine cards, A15 | 1.8 % | 0.6 % | [B, chat 3](../../logs/work/2026-12/2026-12-23-kotlin-stage-b-chat-3.md) |
| open and close an editor, A01 | 3.8–5.9 % | 3.4–5.0 % | logs of Stage B |
| Edit layout, A15 | 3.0 % | 6.5 % | B, chat 3 |

---

## 3. What Else Is Measured

Only Kapp; the numbers were promised by older documents. Each gets a line in the log and, where a document names a budget, the measured value goes there.

| What | Where asked | How | Passes |
|---|---|---|---|
| **First download of a big account:** time, highest memory, longest pause at its end | [E, chat 1](../../logs/work/2026-12/2026-12-25-kotlin-stage-e-chat-1.md): 274 MB and a pause of 2–3 s in the debug build | F2 on the A15, F7 on the A01: `preview` build, real log-in with the `heavy` account of `test-accounts.local.md`; `meminfo` every second; the action `today_scroll` while it runs | no pause above 250 ms; app never closed by Android; under 200 MB on the A01 |
| the same for a year's backup restored as a guest | the brief | `--size year` | the same |
| first look at Tiles with 310 habits | K9 of [stage-b-check.md](stage-b-check.md) | the extreme sample of that check, F7 | first rows within 300 ms |
| Edit layout and a big Group, A01 | K8 there | F7 | no pause above 150 ms |
| Reorder with 320 habits, moving a Group of 128 | [B leftovers](../../logs/work/2026-12/2026-12-24-kotlin-stage-b-leftovers.md): 0.5 s and 0.3 s on the A15 | F2 | written down; repaired only if a person sees it with 60 habits |
| ten quick taps on far tabs, A01 | 27.7 % by `gfxinfo`, which over-counts | F7, action `tab_far`, taps 150 ms apart | Fapp + 1 point |
| memory after Android asks for some back | [04 §9 and §10](04-persistence-and-upgrade.md#9-memory-pressure) | app in the background, `am send-trim-memory <package> BACKGROUND` five times, then `meminfo` | not above the value at the start + 10 % |
| the budget for figures (at most 16 MB) | 04 §8.1 | the same walk with the extreme sample | lowered only if memory (b) fails |
| the biggest backup, a broken copy of it, a cancelled restore | [04b](04b-backup-export-import.md#6-tests-and-checks) | `MaximumBackupTest`'s file on the A01, F7 | no pause above 100 ms while it works; app not closed |
| 365,000 rows staged | [ADR 0011](adr/0011-large-files-staged-on-disk.md) | the same file | written down |

A walk with a real account: save Kapp's own data first (§1.2), log in, measure, sign out, restore. If Kapp on the A15 is already signed in to an account of the owner, the measurement waits for CHECK + FIX's fresh start instead.

---

## 4. Making It Faster

**In this order.** After each step the affected actions are measured again; a step that brings nothing measurable is taken out again.

1. **The start-up profile (F2).** Android reads from the app file which code it should prepare at installation; without it the first minutes after an update are slow. Libraries bring theirs already, our own code has none.
   - `:benchmark` is a module with the plugins `com.android.test` and `androidx.baselineprofile`. `StartUpProfile` walks: cold start to Today, one scroll, each tab once, one editor, the writer. `ColdStartBenchmark` compares the start with and without the profile.
   - **Its builds get the app ID `com.habitspen.app.bench`.** The plugin makes two more builds of every build type, and those of `release` would be called `com.habitspen.app`: installing one replaces Fapp, and the test run uninstalls it at its end. So the convention plugin sets the suffix `.bench` for every build type whose name starts with `benchmark` or `nonMinified`, only `preview`'s are ever run, and **before the first installation** `aapt2 dump packagename <apk>` has to say `com.habitspen.app.bench`. Afterwards this third app is uninstalled.
   - Making a profile without a rooted phone needs Android 13, so it runs on the A15. The A01 uses the finished file.
   - The result is committed as a text file, so that `check` and GitHub build the same app without a phone. `mergeIntoMain = true`: `release` and `preview` have the same.
   - **If the plugin doesn't work with our build tools** (half an hour, then stop): leave it and `ColdStartBenchmark` out, use the app with the profile Android collects itself. `adb shell cmd package dump-profiles --dump-classes-and-methods com.habitspen.app.next` after the same walk, lines of `com/habitspen/` kept, saved as `app/src/main/baseline-prof.txt`. The Android build plugin packs that file by itself. It needs the real names, so this one `preview` build is made with `-dontobfuscate` in `proguard-rules.pro`, a line that is taken out again.
2. **What §2 shows,** the biggest distance to Fapp first. The reason is looked for before anything is changed: `adb shell perfetto` with the app's name and the categories `gfx view sched freq`. For that `app/src/preview/AndroidManifest.xml` gets `<profileable android:shell="true"/>`; the release never has it. Usual reasons here, from Stages B and C: more is composed than the rule S1–S8 allows; too many rows built in one picture; text measured again; something worked out while composing; a shadow or a clip with round corners on the A01.
3. **The bar's shadow** (suspected for the quick tabs on the A01) and **Glass's glow**: drawn once into a picture and moved, never drawn anew per frame. The look stays the same: compare the screenshots.

**Not allowed for speed:** another look, shorter or fewer movements, less on a screen, a lower refresh rate, a "weak phone" mode (dropped with K10), a silenced rule. If a line can't pass without one of these, it stays in the log as *not reached* and the owner decides.
