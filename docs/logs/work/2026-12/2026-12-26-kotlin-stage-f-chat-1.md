# Kotlin Stage F, BUILD chat 1: speed, and the walk on the A15

## Branch, date and status

`feat/kotlin-f1-speed`, 26 and 27 Dec 2026, laptopA. F1, F2 and F3 built, committed by the owner on this branch and joined there with chat 2 of the other laptop. The owner's last commands finish the join and merge into `main` (**Owner actions**).

## Owner decisions

None so far.

## What the app does now

Habits Pen (new), Kapp `5.0.0`, looks and behaves as today's app, Fapp `4.1.2`, does on the screens of the walk:

- **Looks:** line heights, letter widths, headings, borders, the Trends chart, the theme fade and many small spacings are as in Fapp, also at twice the text size and the largest display size.
- **Sheets** close after the same pull or flick as in Fapp; a sheet turned sideways is as narrow.
- **For TalkBack** the bottom bar says each tab once and a Tile is one stop.
- **Speed:** it starts in about half Fapp's time and needs less memory. Where it is still behind, the tables below say so.

Nothing was added and no behaviour of Flutter `4.1.0+42` was left out on purpose; what still differs is listed in [stage-f-walk-differences.md](../../../plans/kotlin-android-rebuild/stage-f-walk-differences.md).

## What was checked

### F1 · Both apps on the A15, before anything was repaired

Galaxy A15 (`RF8WC04AAZY`, Android 17, 60 Hz), Kapp `5.0.0` (`preview`) and Fapp `4.1.2`, both as guests with the same `heavy` sample file, Light, three runs of each in turn, the middle one counts ([stage-f-compare.md §2](../../../plans/kotlin-android-rebuild/stage-f-compare.md#2-speed-measured-the-same-way-in-both-apps)). *Late* is the share of late pictures, *longest* the longest pause while something moved. *Passes* is [§2.4 there](../../../plans/kotlin-android-rebuild/stage-f-compare.md#24-what-passes).

| Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |
|---|---|---|---|---|---|
| `today_scroll` | 1.61 % | 1.57 % | 33.4 ms | 47.3 ms | yes |
| `today_week_swipe` | 0.77 % | 0.55 % | 33.2 ms | 47.0 ms | yes |
| `today_calendar` | 2.23 % | 1.2 % | 46.8 ms | 33.4 ms | late |
| `today_month_swipe` | 2.3 % | 0.26 % | 33.4 ms | 33.3 ms | late |
| `today_carousel` | 2.11 % | 1.43 % | 499.4 ms | 33.3 ms | pause |
| `today_card_open` | 1.12 % | 2.58 % | 33.3 ms | 132.8 ms | yes |
| `tick` | 0.91 % | 1.94 % | 33.3 ms | 49.9 ms | yes |
| `untick` | 0.22 % | 1.47 % | 33.3 ms | 99.1 ms | yes |
| `percent_drag` | 0.44 % | 0.62 % | 98.3 ms | 33.3 ms | yes |
| `edit_layout` | 1.69 % | 2.22 % | 49.8 ms | 938.6 ms | yes |
| `create_menu` | 2.31 % | 2.88 % | 699.0 ms | 333.2 ms | yes |
| `tab_change` | 1.42 % | 1.28 % | 50.1 ms | 33.4 ms | yes |
| `tab_swipe` | 1.24 % | 0.48 % | 150.1 ms | 49.9 ms | pause |
| `tab_far` | 1.51 % | 2.12 % | 249.7 ms | 49.9 ms | pause |
| `tiles_scroll` | 0.83 % | 0.76 % | 33.3 ms | 33.3 ms | yes |
| `tiles_routines` | 1.49 % | 1.72 % | 199.8 ms | 99.9 ms | pause |
| `editor_habit` | 3.61 % | 1.94 % | 35.6 ms | 33.4 ms | late |
| `editor_routine` | 4.98 % | 2.39 % | 216.4 ms | 516.9 ms | late |
| `stats_scroll` | 0.46 % | 0.9 % | 33.4 ms | 49.9 ms | yes |
| `stats_month_swipe` | 2.56 % | 0.83 % | 66.6 ms | 33.3 ms | late |
| `stats_range` | 0.24 % | 0.0 % | 27.4 ms | 21.2 ms | yes |
| `habit_page` | 3.42 % | 0.96 % | 283.0 ms | 33.4 ms | late, pause |
| `settings_page` | 3.79 % | 0.54 % | 316.1 ms | 46.9 ms | late, pause |
| `theme_change` | 9.72 % | 9.32 % | 68.5 ms | 183.1 ms | late |

With the `journal` sample (5,000 entries), Light:

| Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |
|---|---|---|---|---|---|
| `journal_scroll` | 0.7 % | 1.01 % | 33.3 ms | 33.3 ms | yes |
| `journal_entry` | 3.43 % | 1.7 % | 80.2 ms | 33.3 ms | late |
| `journal_writer` | 2.07 % | 1.08 % | 50.1 ms | 33.8 ms | yes |

| Start (`am start -S -W`, ten times) | Kapp | Fapp |
|---|---|---|
| middle | 330 ms | 603 ms |
| slowest | 356 ms | 649 ms |

| Memory (*TOTAL PSS*) | Kapp | Fapp |
|---|---|---|
| 30 s after the start | 103 MB | 171 MB |
| after the walk | 134 MB | 184 MB |
| 30 s in the background | 98 MB | 144 MB |

Liquid Glass, the actions marked **G**, `heavy` sample (the first row with the `journal` sample), same unrepaired build:

| Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |
|---|---|---|---|---|---|
| `journal_scroll` | 0.56 % | 0.5 % | 33.3 ms | 83.2 ms | yes |
| `today_scroll` | 1.98 % | 0.59 % | 33.4 ms | 33.4 ms | late |
| `today_week_swipe` | 1.28 % | 0.27 % | 33.4 ms | 33.3 ms | late |
| `tab_change` | 1.42 % | 1.28 % | 50.0 ms | 33.3 ms | yes |
| `tab_swipe` | 1.08 % | 0.16 % | 150.5 ms | 33.3 ms | pause |

| Liquid Glass | Kapp | Fapp |
|---|---|---|
| start, middle / slowest | 357 / 375 ms | 590 / 625 ms |
| memory 30 s after the start | 148 MB | 185 MB |
| memory after the walk | 162 MB | 200 MB |
| memory 30 s in the background | 122 MB | 160 MB |

### Differences in looks found and repaired so far

Each has a test that failed before.

- **Lines of text** were closer together than in Fapp: every text now has Fapp's 1.43 line height unless Fapp replaces it there (`InheritedTypeTest`).
- **Letters** were rounded to whole pixels, so lines broke elsewhere than in Fapp: they are now measured unrounded (`InheritedTypeTest`).
- **Headings** on Stats, the Habit page, a journal entry and the Routine preview were set looser than Fapp's: they are now as tight (`its headings are drawn as tight…`, `theTitleIs…`, `RoutinePreviewTest`).
- **Stats' number boxes:** words stand 1 dp further in, as in Fapp (`StatsScreenTest`).
- **Text fields**, the Stats calendar's month title, a day's header and a cut entry in the Journal, the writer's top bar and paddings: as in Fapp.
- **Boxes:** Fapp moves what is in a bordered box in by its border, Compose doesn't: cards, tiles, chips and rows now do too (`hpInsideEdge`; four tests of where a heading, a card's words and a switch card's words stand). The back pill, the accent circles and the toast's action were matched by eye and are looked at again in the walk.

### F2 · The start-up profile

`:benchmark` walks a copy of the app (`com.habitspen.app.bench`, uninstalled afterwards) and writes `app/src/main/generated/baselineProfiles/`, which `release` and `preview` pack. `ColdStartBenchmark` on the A15, ten starts each, middle one: **729 ms without the profile, 593 ms with it** (slowest 760 and 615 ms). These are first starts of a freshly installed app, so they are longer than F1's.

### F2 · What the slow actions were, traced before anything was changed

- **Counting tool.** A half-second "pause" in the card swipe was a refresh with nothing drawn by any app, counted as Kapp's. Android names Kapp's window on every picture it draws, so unnamed ones are now left out for Kapp (test failed first). Fapp's are never named and count as before, so Fapp's figures may include a few such refreshes.
- **A turned phone.** Auto-rotate turned the screen during a run and every tap after that missed. The tool now holds the screen upright and puts the setting back.
- **Counting numbers** (Stats, Habit page, "rows downloaded") cut off decimals, so the last number came only at the very end, after a hang of about a quarter second: they now round, as Fapp does (two tests failed first).
- **`tab_swipe`, 200 ms:** the Tiles list waits 12 still pictures before it builds the rows far below the screen, and drawing them is one more picture. The screen 0.5 s after the swipe is identical to the screen 2.5 s after: nothing a person can see.

### F2 · The speed table after all repairs

27 Dec 2026, the same phone, data and rules as F1, both apps compiled first, the journal lines with the `journal` sample. Three runs of each, the middle one counts.

| Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |
|---|---|---|---|---|---|
| `today_scroll` | 1.82 % | 1.57 % | 33.3 ms | 97.0 ms | yes |
| `today_week_swipe` | 0.0 % | 0.82 % | 18.5 ms | 33.3 ms | yes |
| `today_calendar` | 0.39 % | 1.59 % | 132.9 ms | 33.4 ms | **not reached**: one long pause, not seen again (1) |
| `today_month_swipe` | 0.0 % | 0.52 % | 23.6 ms | 49.6 ms | yes |
| `today_carousel` | 1.24 % | 1.2 % | 33.3 ms | 49.8 ms | yes |
| `today_card_open` | 1.54 % | 1.61 % | 699.3 ms | 33.3 ms | **not reached**: one long pause, not seen again (1) |
| `tick` | 0.46 % | 1.78 % | 33.3 ms | 49.9 ms | yes |
| `untick` | 0.23 % | 0.89 % | 33.3 ms | 249.6 ms | yes |
| `percent_drag` | 0.09 % | 0.62 % | 33.3 ms | 33.3 ms | yes |
| `edit_layout` | 0.5 % | 1.24 % | 49.9 ms | 33.4 ms | yes |
| `create_menu` | 0.0 % | 3.57 % | 22.6 ms | 33.4 ms | yes |
| `tab_change` | 0.62 % | 1.27 % | 83.1 ms | 33.5 ms | yes |
| `tab_swipe` | 0.32 % | 0.49 % | 199.8 ms | 33.3 ms | **not reached**: the pause shows nothing (2) |
| `tab_far` | 0.0 % | 1.06 % | 18.5 ms | 383.2 ms | yes |
| `tiles_scroll` | 1.18 % | 0.38 % | 33.3 ms | 33.4 ms | yes |
| `tiles_routines` | 3.46 % | 1.31 % | 33.5 ms | 80.1 ms | **not reached**: late (3) |
| `editor_habit` | 4.28 % | 1.96 % | 38.1 ms | 33.4 ms | **not reached**: late |
| `editor_routine` | 4.86 % | 2.93 % | 66.3 ms | 730.7 ms | **not reached**: late |
| `stats_scroll` | 0.46 % | 1.09 % | 33.3 ms | 49.8 ms | yes |
| `stats_month_swipe` | 0.26 % | 0.55 % | 33.1 ms | 33.4 ms | yes |
| `stats_range` | 0.0 % | 0.5 % | 20.2 ms | 199.7 ms | yes |
| `habit_page` | 4.0 % | 1.67 % | 50.1 ms | 112.9 ms | **not reached**: late |
| `settings_page` | 5.21 % | 1.09 % | 49.9 ms | 233.3 ms | **not reached**: late, above 5 % |
| `theme_change` | 4.6 % | 8.93 % | 50.1 ms | 149.7 ms | yes |
| `journal_scroll` | 0.71 % | 0.17 % | 33.4 ms | 33.3 ms | yes |
| `journal_entry` | 2.05 % | 2.2 % | 33.3 ms | 99.9 ms | yes |
| `journal_writer` | 2.63 % | 1.66 % | 33.3 ms | 682.5 ms | yes |

| Light | Kapp | Fapp | Passes |
|---|---|---|---|
| Start, middle / slowest of ten | 296 / 381 ms | 582 / 680 ms | yes |
| Memory 30 s after the start | 95 MB | 164 MB | yes |
| Memory after the walk | 120 MB | 175 MB | yes |
| Memory 30 s in the background | 100 MB | 130 MB | yes |

Liquid Glass, the actions marked **G**:

| Action | Kapp late | Fapp late | Kapp longest | Fapp longest | Passes |
|---|---|---|---|---|---|
| `today_scroll` | 1.82 % | 1.19 % | 33.3 ms | 33.4 ms | yes |
| `today_week_swipe` | 0.0 % | 0.82 % | 21.3 ms | 33.4 ms | yes |
| `tab_change` | 0.62 % | 0.84 % | 83.3 ms | 166.4 ms | yes |
| `tab_swipe` | 0.48 % | 0.65 % | 198.3 ms | 50.0 ms | **not reached**: the pause shows nothing (2) |
| `journal_scroll` | 1.13 % | 0.17 % | 33.4 ms | 33.3 ms | yes |

| Liquid Glass | Kapp | Fapp | Passes |
|---|---|---|---|
| Start, middle / slowest of ten | 322 / 353 ms | 600 / 669 ms | yes |
| Memory 30 s after the start | 142 MB | 178 MB | yes |
| Memory after the walk | 153 MB | 188 MB | yes |
| Memory 30 s in the background | 115 MB | 150 MB | yes |

1. **The calendar and the Routine card:** in this run two of three rounds had one long wait (133 to 816 ms). Measured again, three rounds each with the tool, neither paused (longest 24 and 34 ms), nor did about 200 single taps. What drew the late picture is **not proven**.
2. **`tab_swipe`:** the Tiles list waits 12 still pictures before it builds the rows far below the screen. The screen 0.5 s after the swipe is identical to the screen 2.5 s after: nothing a person can see.
3. **Tiles to Routines** was 1.49 % before the repairs; measured twice now, 3.46 % both times. In the late pictures the graphics chip takes 10 to 17 ms of the 16.7 there are while the new half is built. Which repair made the difference is **not proven**.

**Why the late ones are late:** in almost every late picture the graphics chip took 10 to 19 ms while two screens or halves slide or cross-fade. The first picture of a page or sheet also builds it (about 45 ms, once). The only repairs seen change how it looks or moves, which [§4](../../../plans/kotlin-android-rebuild/stage-f-compare.md#4-making-it-faster) rules out.

**How four lines were measured:** `tick`, `untick` and `stats_range` were measured again after the main run (the repairs had moved Kapp's range buttons; the tool now taps them where they are). `percent_drag` dragged *Walk 4*'s bar instead of *Walk 2*'s, which this data has already done on Friday, the same bar in both apps.

### F3 · The walk on the A15

Both apps as guests with the `journal` sample, Light, then Dark, Black and Liquid Glass. Each row and how it was seen: [stage-f-walk.md](../../../plans/kotlin-android-rebuild/stage-f-walk.md). Every difference, repaired, told or open: [stage-f-walk-differences.md](../../../plans/kotlin-android-rebuild/stage-f-walk-differences.md); it goes on from the list above, and each repair there has a test that failed before. Since that list: the Trends chart's legend and daily line, and the curve of the theme fade. At **twice the text size** four more: the chart's labels grew into each other (`TrendLooksTest`), letters stood wider apart than in Fapp so lines broke earlier (`InheritedTypeTest`), one theme card stood in a row (`AppearanceTest`), and the low buttons grew taller (`TodayScreenTest`). About's rows had 4 less room for their words (`AboutPageTest`). At the **largest display size** two more: an accent's name broke in two (`AppearanceTest`, two tests), and behind it every bottom sheet turned out to have a grey hairline all round, at every size and also on Light, where Fapp has none (`SheetLooksTest`).

Then, each with its own test where Kapp was repaired:

- **Turned sideways:** a bottom sheet ran the whole width (`SheetLooksTest`).
- **TalkBack,** compared by each screen's tree of names (TalkBack itself can't be steered from the PC): the bottom bar said each tab twice and a Tile was three stops (`ShellTest`, `TileSpokenTest`).
- **Reduce motion, Remove animations:** Appearance's Motion switch looked unlike Fapp's (`FeelCardTest`), and a ticked Tile faded out under the one taking its place (`LeavingTileTest`).
- **Gesture navigation and three buttons** in Dark, and **Back**: the same, but for rows 58 and 83.
- **A reminder** rang at its time and its tap opened the habit's page.

**The account, guest and sync rows:** Kapp as a `debug` build, signed in to the throwaway server of `test_live_sync.py --serve` on this PC over `adb reverse`; no mail left the PC, and the server, its database and its mail folder are gone. Fapp's release build can't reach such a server, so its screens were compared by its code: a script looked for each of Kapp's 315 account sentences there. The 22 it didn't find as written are split differently in Fapp's code, or are the C14 questions and the *"We're not sure the import went through"* message.

**By hand on the A15** (README §5), Kapp beside Fapp:

- **Sheets held half-way:** they follow the finger alike. Timed, Kapp's editors closed only past a quarter of their height and its other sheets on a slower flick than Fapp's: repaired (86, `HpSheetPullTest`, six tests), and the two apps then closed at the same pulls and flicks.
- **A sheet and the keyboard:** in the writer the first **Back** hides the keyboard and the second closes; **Cancel** closes both at once. Alike.
- **Swipes between tabs:** short of half-way, past it, out and back, a flick, a flick and back, a tap on a far tab: the same tab afterwards. While one is held, Kapp lets animations run and Fapp stops them (open, 88).
- **Delete an entry, then Undo:** the same toast, and the entry comes back.
- **Back** closes what is open first; it differs only in rows 58 and 83.
- **The last row above the tab bar**, with gestures and with three buttons: reachable.
- **Reduce motion and Remove animations:** above.
- **Closed by force, and removed by Android in the background:** both apps open on **Today**; the journal picked before is still picked.
- **The clock and icons at the top** (a fault the other laptop found on the A01, Android 12: white on white after the navigation style is changed, with a dark phone and Light in Kapp): **not reproduced** on the A15 (Android 17) with the app in front or behind, in both directions. Not repaired; no emulator here.

**What else was measured** ([stage-f-compare §3](../../../plans/kotlin-android-rebuild/stage-f-compare.md#3-what-else-is-measured)), Kapp's preview build on the A15, longest frames by `gfxinfo`:

| What | Result | Passes |
|---|---|---|
| A year's backup restored as a guest (also the heavy one) | longest frame 57 ms (32 ms); memory 158 MB before, 110 MB after. Over in less than a second, so no scroll fits into it | yes |
| Memory after Android asks for some back | start 92 MB, after the tabs 111 MB, after the requests 83 MB (allowed 101 MB). Android refuses a repeat of the same level, so five requests are one that counts | yes |
| Reorder with 320 habits | opens with a longest frame of 117 ms (0.5 s in December's Stage B) | written down |
| Moving a Group of 128 | 0.5 s (0.3 s in Stage B) | written down |
| The same with 60 habits | opening 93 ms, moving a Group 89 ms: nothing to see, so not repaired | yes |

The first download of a big account was not measured: it needs a log-in to habitspen.com with a password, which an agent doesn't type.

The 252 re-recorded test pictures (four themes and large text) were looked at in contact sheets: nothing broken.

### Joined with the other laptop's chat 2

Joined with `origin/main` up to `0a642f3`: chat 2 (`ffc2ce2`), and backend, website and document commits that don't touch the Android app. First tried in a copy outside the repository, then, after the owner's commit, on this branch.

- Two files clashed, `frontends/android/AGENTS.md` and `config/test-counts.properties`; both now keep what each laptop added.
- On the joined tree: `check :app:assemblePreview` **BUILD SUCCESSFUL** in 23 min 1 s, **1634 tests**; the release bundle and APK (unsigned) build; the tool tests, 44, pass.
- **The download limit is raised** in `config/size-budget.properties`: `arm64-v8a=4301820`, `armeabi-v7a=4283010`, `x86_64=4299979` (4.3 MB; Fapp's is 11.1 MB), about 2 % more than before. The cause is the start-up profile: Android's build then splits the app's code into two files (about 115 KB); built without the split it was within the old limit. The split is part of what makes the start faster. `check_release.py --unsigned` then finds nothing.
- The joined `preview` was installed on the A15 over Habits Pen (new): the data stayed, and the five tabs and About were looked at. That build was from the copy; only blank lines have changed since, and the phone was not connected for another install.

### The last check, and how the phones were left

```text
BUILD SUCCESSFUL in 5m 3s
1051 actionable tasks: 69 executed, 2 from cache, 980 up-to-date
```

`check` on this branch, 27 Dec, on the final files: **1616 tests**, the counts in `config/test-counts.properties`; the speed tool's own 15 tests pass.

The A15 was left with the joined `preview` of Habits Pen (new), each app holding its own backup again (50 active and 10 archived habits), Light, no test server address (it had stayed saved from the account walk and was removed from the database with a temporary `debug` build), the phone's settings as before, and the measuring files deleted. Fapp was not rebuilt or replaced. The A01 is with laptopB.

### Not run

- On the A15: the last step of unlocking App Lock (your finger or PIN); refused changes, a restored server, *Update required* and *too many requests* on screen (tests only).

### Not proven

- A request that must not be sent twice (a new access key, a changed password) failed once with *"Can't reach the server"* against the test server, which drops an idle connection after 5 seconds. Chat 2, on the other laptop, found the same and repaired it; the two come together when the branches are joined.

## Owner actions

1. **Try Habits Pen (new)** on the A15: it is installed, joined with chat 2, with what you had in it before.
2. **Choose two behaviours** (rows 58 and 63 of [stage-f-walk-differences.md](../../../plans/kotlin-android-rebuild/stage-f-walk-differences.md)): in *Reorder* or *Group* mode, should **Back** end the mode (Kapp) or go to **Today** (Fapp)? Should a folding Group fade out (Kapp) or fold at once (Fapp)? As built, Kapp stays as it is.
3. **Unlock App Lock once** with your finger, and **listen to the five Routine sounds once**: neither can be done from the PC.
4. **The first download of a big account** ([stage-f-compare §3](../../../plans/kotlin-android-rebuild/stage-f-compare.md#3-what-else-is-measured)): a log-in on Habits Pen (new) with the `heavy` test account, watching that it doesn't freeze.
5. Run the last block of the report (it finishes the join and merges into `main`), then `git push origin main`.

## Scope

- Only `frontends/android/` and `docs/`. Nothing in `backend/`, `frontends/browser/`, `frontends/mobile/`, `shared/`, `scripts/`, `deploy/` or `.github/` changed by this chat.
- **For the other laptop:** this chat changed files in your modules: `:feature:settings` (its screens' looks: `AccentCard`, `ThemeCards`, `FeelCard`, `AboutPage`, `GuestPages` and others, with their tests and pictures), `:feature:stats` (the chart, the Habit page, `HabitTiles` and `NoteField` split off), and the `gradle.lockfile` of `:core:model`, `:core:domain`, `:core:database`, `:core:data` and `:core:testing` (new build tools for the start-up profile).
- **New module** `:benchmark` (never packed into the app) and `tool/measure_speed.py`.
- **For the other laptop, also:** the download limit in `config/size-budget.properties` was raised (above), and the white clock and icons you reported didn't happen on the A15: left for CHECK + FIX on the A01.
- Difference numbers in use: up to 88. No new decision (K) or told choice (C) numbers.

## Follow-up

- **For CHECK + FIX, on the A01:** the white clock and icons after a change of navigation style (above; `MainActivity` sets the bars' colours when the window is built).
- The speed lines marked *not reached* (**F2**).
- The open rows of [stage-f-walk-differences.md](../../../plans/kotlin-android-rebuild/stage-f-walk-differences.md), most recommended to stay as Kapp has them.
- Moving a Group of 128 takes 0.5 s (0.3 s in December): nothing to see with 60 habits.
- A Google Messages sign-in screen came up on the A15 while a test script was swiping outside Kapp. Nothing on it was pressed; **Home** closed it. The scripts now stop if Kapp isn't in front.

## Files changed

The full list is `git status`. All of it is in `frontends/android/` and `docs/`:

- **Looks and behaviour** (with their tests and 252 test pictures): `core/designsystem`, `core/ui`, `core/testing-android`, `feature/auth`, `feature/journal`, `feature/settings`, `feature/stats`, `feature/tiles`, `feature/today`, `app`. New source files: `HpSheetBody.kt`, `HabitTiles.kt`, `NoteField.kt`, `TextStyleProbe.kt`.
- **Speed:** the new module `benchmark/`, `app/src/main/generated/baselineProfiles/`, `app/src/preview/AndroidManifest.xml`, `tool/measure_speed.py`, `tool/speed-actions.json`, `tool/test_measure_speed.py` and `tool/testdata/`.
- **Build:** `build-logic/`, `build.gradle.kts`, `settings.gradle.kts`, `gradle/libs.versions.toml`, the lock and checksum files, `config/test-counts.properties`, `AGENTS.md`.
- **Documents:** this log, `stage-f-walk.md` and `stage-f-walk-differences.md` (new), and `README.md`, `02-system-architecture.md`, `02b-coding-standards-and-slop-ban.md`, `stage-f.md`, `stage-f-compare.md` of the rebuild plan.

***Next:*** the owner runs the last commands; then Stage F, part CHECK + FIX, once chat 3 of the other laptop is in `main` too.
