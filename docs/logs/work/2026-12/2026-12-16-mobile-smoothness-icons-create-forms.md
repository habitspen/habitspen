# Smoother Android app, 81 grouped icons, simpler editors, splash (done)

## 1. Branch, date and status
16–17 December 2026, started on branch `perf/mobile-smoothness-and-create-screens` (from `main` at `7ef8fa6`). The owner committed prompts 1 and 2 on `main` (`cfb0d82`, `2b2a403`, `26a1a81` pushed; `749557a` not yet pushed). Prompt 3's changes (splash hand-over, this log, docs) are in the working tree on `main`, not committed. **Done:** all three prompts in [docs/plans/mobile-smoothness/](../../../plans/mobile-smoothness/README.md). Release version: **`4.0.8+27`** (`pubspec.yaml` and `lib/core/version.dart`).

## 2. Owner decisions (16 Dec 2026)
- Fix frame drops on Android, especially the Today month calendar opened in full, day changes, the + (create) menu and the habit and routine editors. Use caching so busy accounts stay fast.
- Add a splash screen with a small animation.
- Spacing should be consistent and breathable across the app, with Today as the starting point.
- Shorter helper texts.
- **Don't ask for the tile size when creating a habit: new habits get a Full tile** (both apps).
- Simpler habit and routine editors that keep every feature.
- At least 3× more icons, in groups, with each icon's name shown on long-press or hover, in the same drawing style and about 10% bigger. More routine icons too.
- **Keep the PC light (owner, 16 Dec 2026):** the PC has 16 GB of RAM. Run tests in small batches with one worker, and never run two heavy jobs at once. Running Flutter tests with parallel workers alongside vitest filled the RAM and crashed the PC.

## 3. What the app does now (code written; verification status in §4)
- **Icons (server, web, Android):**
  - `shared/habit-icons.json` holds 81 habit icons in 11 groups (the original 24 are kept) and 20 routine icons.
  - Migration `0023_more_icons` widens `ck_habits_icon` and `ck_categories_icon`; it is expand-only.
  - `models.py` and `schemas.py` list the same names, checked by `test_icon_lists_match_shared_file`.
  - Web `icons.tsx`/`hp-days.ts` and Android `hp_icons.dart`/`hp_controls.dart` have every drawing with role parts.
  - `tool/icon_sheet_test.dart` renders all icons to `build/screenshots/icon-sheet.png` (checked by eye).
  - Older apps show their automatic icon for names they don't know.
- **Icon picker (Android `hp_form_parts.dart` `HpIconPicker`):** group chips over a 6-column grid. The picked icon's name shows on the right. Long-press shows a name bubble with a haptic tick.
  - Keys: `hp-icon-<name>` (the habit's automatic choice is `hp-icon-auto`) and `hp-routine-icon-<name|auto>`.
  - On the web, the icon grid shows group headings, and each icon has a `title` tooltip.
- **Habit editor (Android):** preview, Name, Type, Icon, Colour and Days up front.
  - **More options** (`HpMoreOptions`, key `hp-more-options`) holds Description, Importance, Routines and Reminder.
  - The "Tile on Today" field is gone: new habits are `wide`, and existing habits keep their size.
- **Routine editor (Android):** preview, Name, Start time, Habits, Icon and Colour up front.
  - More options holds End time, Rings on, Sound and Vibration, and only shows while a start time is set.
  - The preview card no longer uses a blur.
  - The habit grid uses fixed-height rows (no `IntrinsicHeight`).
  - The preview shows at most 8 habit icons, then "+N".
- **Shorter hints (both apps):**
  - Type: "Tap when done." / "Log 0–100%. Partial days count." / "Mark each day clean or slipped."
  - Importance: "Counts 1×/2×/3× in your daily score."
  - Edit layout: "Hold a tile and drag to move it."
- **Web:** the tile field is removed and new habits default to `wide`. Today tile and routine icons are 10% bigger.
  - **Editors match Android (prompt 2):** the habit editor shows preview, Name, Type, Icon, Colour and Days; Description, Importance, Routines and Reminder sit under **More options**. The routine editor shows preview, Name, Time, Habits, Icon (Auto + 20) and Colour; while a start time is set, End time, Rings on, Sound and Vibration sit under More options.
  - More options is folded each time an editor opens, with the same one-line summary as Android (*"Medium importance · no routine · no reminder"*, *"Every day · Chime · Pulse"*). Folding it stops a sound preview.
  - **Icon picker** (`editor-parts.tsx`): group chips (tabs; one row that scrolls on phones, wrapping on computers) over one 6-column grid of the open group; the picked icon's name beside the label; a dot on the chip of the group holding the pick; each icon's name in a bubble on hover or keyboard focus (under the first row, inside the edges). The routine picker is Auto + 20 in one grid.
  - Labels and hints now use Android's words: Type, Days, Routines, Colour, Habits ("N picked"), "Can’t be changed. Make a new habit instead.", "Off · no reminder", "No days picked · it won’t ring.", "Pick a habit for this routine to ring.", "A short cue or goal (optional)". The web keeps one short line saying reminders, sounds and vibration ring on the Android app.
- **Smoothness (Android):**
  - `Repository.dayView(day)` is memoized per day.
  - Past-day streaks come from the per-habit prefix tables `streakStats(day)` and `_StreakTable`, warmed by Today a few at a time (a cancelable timer, only while nothing animates).
  - The + menu draws a frozen picture of the screen, blurred once, instead of a live `BackdropFilter`.
  - Both editors open with `showHpBottomSheet(freezeBackground: true)` (`_HpFrozenSheetRoute`, opaque once open).
  - Details are in [mobile-gotchas.md](../../../architecture/mobile-gotchas.md#performance-rules-311).
- **Splash:**
  - Android's own splash shows the logo on white on every version: `launch_background.xml` (both copies) and `values-night-v31/styles.xml` are new or changed.
  - `lib/ui/launch_intro.dart` then animates for about 0.8 s on a cold start: the logo shrinks, "Habits Pen" slides in, then the intro fades into the app. With Reduce motion on, it is a 0.2 s fade.
  - It is only shown when `HabitsApp(launchIntro: true)` (from `main()`), so tests don't see it.
  - **Hand-over fixed in prompt 3 (seen in screen recordings of cold starts on the A15):** Android 12+ faded its splash out while the intro's logo was already shrinking, so two logos showed for about 40 ms. The intro now holds its first picture (the same as Android's splash) for 160 ms (`hpLaunchIntroHold`), and `MainActivity.onCreate` removes Android's splash at once instead of fading it (`splashScreen.setOnExitAnimationListener { it.remove() }`, Android 12+), which also stops a 2-frame dimming of the logo. Now the hand-over can't be seen: same size, same place, no flash.
- **Sizes and spacing:**
  - Habit and routine icons are about 10% bigger on Today tiles (22→24 in a 44 box), on routine rows and the timeline (16→18), and in the Tiles list and habit page.
  - Today uses one 24 dp gap between sections and a 12 dp gap between tiles.
  - The `HpSpace` scale lives in `hp_theme.dart`.
  - Prompt 1 put the other tabs on the same scale: 16 dp under each tab's title, 12 dp between list rows and grid tiles, 16 dp between stacked cards, 24 dp between sections (Tiles, Journal, Stats, Settings and its pages, the habit page).
- **Fixes from prompt 1 (Android):**
  - **Memory blow-up in tests:** Today's streak warm-up used `scheduleTask(Priority.idle)`. While anything animated, that task re-queued itself without end; widget tests then never finished and grew by about 90 MB a second (the ~7 GB `app_test.dart` and the crashed PC). On the phone it kept the UI thread spinning during animations. It is now a cancelable timer (rule in [mobile-gotchas.md](../../../architecture/mobile-gotchas.md#performance-rules-311)).
  - **Splash:** the "Habits Pen" name had a yellow double underline (Flutter's fallback text style). Fixed.
  - **Icon picker:** the chip of the open group is scrolled into view (new habits open on Outdoors, the 10th group). The name bubble fits its text at any text size, stays inside the edges, and shows under first-row icons so the header can't hide it.
  - **Routine editor at large text:** habit names in the Habits grid were cut off (fixed-height rows). Rows now size for two lines at the person's text size, and at large text (≥1.5×) the list is one column and the days badge moves under the name. Vibration names shrink instead of breaking mid-word ("Heartbe/at").
  - **Habit editor:** "View history & stats" and "Archive habit" ran off the side at 2× text; they wrap now.
  - **TalkBack:** every switch is its own item; the screen reader had merged the routine's Start time switch with the text around it.
- **Walk-through:** `HP_SAMPLE=heavy` sample data (40+10 habits, 12 routines, 18 months). New measured actions `today_new_habit_form` and `today_new_routine_form`.

## 4. What was checked
- `flutter analyze`: no issues (after every change above).
- `test/streak_table_test.dart` (new) passed: the fast streaks equal `scoring.dart` `streaks()` on every day of 18 mixed habits, before and after ticks.
- Backend:
  - `pytest tests/test_habits.py tests/test_validation.py tests/test_mcp_protocol.py`: 45 passed.
  - `devdb.py check-migrations`: no new operations.
  - **Not done: the full backend suite.**
- Web:
  - `pnpm lint` and `tsc --noEmit` are clean.
  - vitest: 470/473. The 3 failures are in `journal-screen.test.tsx`, which this work doesn't touch. They were likely timeouts while the PC was overloaded; **rerun them alone.**
  - **Not done:** `pnpm build` and the web E2E.
- Android tests (prompt 1):
  - Before the fix, every widget test file grew by about 90 MB a second and its first test never ended (the idle-task loop in §3). That was the crash, not a leak in one test.
  - `flutter analyze`: no issues after the last change.
  - `flutter test -j 1`, 35 files in 12 batches of 1–4 files: **507 passed, 15 skipped (live sync), 0 failed.** The biggest single test process peaked at 434 MB (`app_test.dart` had reached about 7 GB before); free memory stayed near 8.7 GB.
  - Updated on purpose for the new editors: `hp_screens_test.dart` (81 icons in 11 groups, More options, new hints, name bubble), `tiles_editors_detail_test.dart` (More options, new habits get Full, existing keep their size, editors at 360×640 with 2× text), `app_test.dart` (opens More options), `smooth_ui_test.dart` (frozen picture instead of a live blur).
  - `tool/screenshots_test.dart`: 18 of 18 passed with no overflow; `tool/icon_sheet_test.dart` passed.
- Screenshots looked at (`build/screenshots/40`–`45`, 4 themes, 360×640 with 2× text and phone size): launch intro, new habit and its More options, icon names bubble, new routine and its More options. Also Tiles, Stats and the habit page after the spacing pass. The faults found are fixed in §3. Left alone: the sheet header shortens "New habit" to "New h…" at 2× text (as before this work).
- **Prompt 2 (backend and web, one heavy job at a time, free memory 5.9–6.7 GB throughout):**
  - Reviewed `0023_more_icons.py`, `models.py`, `schemas.py`, `shared/habit-icons.json`: expand-only, the previous release runs unchanged on it, and downgrade clears unknown icons before restoring the old checks. Older apps (code at `7ef8fa6`): they only send icon names from their own lists or ones the server gave them, all still allowed. Android ≥4.0.0 and web ≥2.0.0 draw their automatic icon for names they don't know (`hpHabitIconNames`, `normalizeRoutineIcon`, `isHabitIcon`, `resolveRoutineIcon`). The old Android habit editor resets an unknown icon to automatic only if that habit is saved there; an old phone resets an unknown routine icon to Auto when it uploads that routine. Nothing breaks.
  - Backend: `pytest -n 2` **502 passed**; `devdb.py check-migrations`: no new operations.
  - Web: the 3 `journal-screen.test.tsx` failures were not real: the file passes alone (8/8) and in the full run.
  - First E2E run (before any web change) stopped at step 7: it pressed "Make Read 20 pages wide", which no longer exists because new habits start wide. Step 7 now checks that the 3 new habits start wide, makes Study compact, and checks both sizes after a reload.
  - After the web editor changes: `pnpm lint` clean, `tsc` clean, vitest (`--maxWorkers=2`) **477 passed in 52 files**, `pnpm build` passed, E2E `--built` **213 of 213 passed, no console errors**. New checks: both editors fold their settings with the right summary, 11 icon groups with one group shown, the name bubble shows on keyboard focus, Type locked with the new hint, "2 picked". Screenshots `e2e/shots/02a`–`02c` (desktop folded and unfolded, phone sheet). Looking at them found one fault, now fixed: a picked icon lost its accent strokes (the sun's rays), which were painted in the habit's colour on a background of the same colour. The old web grid had the same fault. Picked icons now draw every part in the contrast colour.
- **Prompt 3 (17 Dec 2026, one heavy job at a time, free memory 4.1–4.9 GB):**
  - `flutter analyze`: no issues (before and after the splash change).
  - Android tests after the splash change, `flutter test -j 1` in 12 batches of 3 files (all 35 files, `version_test.dart` included): **507 passed, 15 skipped (live sync), 0 failed**; free memory stayed at 2.8–3.0 GB (three release builds' Gradle and Kotlin daemons were still running; stopped afterwards, back to 6.2 GB). `tool/screenshots_test.dart --plain-name "launch intro"` passed with the intro frames moved by the hold.
  - Final review of the wave (`7ef8fa6..HEAD` plus the working tree): repository caches (day views, streak tables, every write path patches or drops them), habit save (new habits `wide`, existing keep size and day history), Today's timers and frozen menu picture (cancelled and disposed), web save payloads, migration `0023` (same pattern as `0014`), models (only new allowed icon names). `scoring.py`, `scoring.dart`, `habits.ts` and `scoring-cases.json` are unchanged. No bugs found.
  - **CI/CD:** the last pushed run (`26a1a81`, run 49868185735) failed only in *Web app in a real browser*: step 7 pressed "Make Read 20 pages wide", which no longer exists because new habits start wide. Every other job passed, including *Android app checks* on the same Android code as now. The unpushed `749557a` already rewrote that step (prompt 2: E2E 213/213). Run again in prompt 3 on the current tree: `scripts/test_web_e2e.py --built` **213 of 213 passed, no console errors** (incl. "new habits start as wide tiles"), no containers left behind.
  - **A15 after-run** (`HP_SAMPLE=heavy`, `HP_PARTS=today,tiles`, all 4 themes, `build\perf\after-heavy.json` against `before-heavy.json`; late frames before → after, 90 Hz budget 11.1 ms):

    | Action | Light | Dark | Black | Liquid Glass |
    |---|---|---|---|---|
    | + menu | 37% → 6% | 39% → 3% | 37% → 2% | 100% → 99% |
    | New-habit editor | 31% → 2% | 77% → 6% | 40% → 4% | 100% → 100% (raster p50 33.5 → 22.8 ms) |
    | New-routine editor | 34% → 4% | 75% → 5% | 41% → 2% | 100% → 99% (raster p50 34.0 → 22.9 ms) |
    | Week swipe | 15% → 12% | 14% → 14% | 9% → 9% | 95% → 91% |
    | Week strip tap | 10% → 12% | 11% → 8% | 10% → 9% | 92% → 87% |
    | Month calendar pick | 12% → 19% (13% on a second run) | 16% → 16% | 6% → 7% | 92% → 91% |
    | Month calendar swipe | 5% → 8% (6% on a second run) | 6% → 7% | 2% → 2% | 96% → 95% |

    - Worst frame on a day change (build max): 63–78 ms → 40–60 ms. The editors' and menu's raster p90 fell from 13–18 ms to about 10 ms.
    - **Where the day-change frame goes:** a temporary timer around Today's data step (day view, streaks, week scores, tiles) measured 2–8 ms per day change, so the remaining 40–55 ms frame is building, laying out and painting all ~50 habit tiles at once (Today's masonry grid isn't lazy). A timeline capture from inside the walk-through can't reach the VM service on the phone (`traceAction`: "Failed to connect to VM Service"), so the split between build, layout and paint wasn't taken. See §7.
    - Month swipes stay at 2–8% late frames with raster p90 about 10.5–10.8 ms, close to the budget, as before this work. Liquid Glass stays raster-bound (known, §7).
  - **Splash:** 9 cold starts recorded with `adb shell screenrecord` (`force-stop`, then `am start -W`: 0.54–0.72 s to the first frame) and checked frame by frame. The fault found and fixed is in §3; after the fix, 3 more recordings showed no flash or jump.
  - **Release build on the phone:** `tool/install_phone_build.ps1 -Serial RF8WC04AAZY` installed `4.0.8+27` (release, phone-test key) after the last change.
- **A15 baseline before this work** (heavy sample, 90 Hz, late frames / all frames):
  - New-habit editor: Light 211/671, Dark 448/579, Black 272/676 (raster p50 10.4–14.3 ms).
  - New-routine editor: Light 236/688, Dark 440/584, Black 278/679.
  - + menu: about 37% late in every theme, raster p90 about 18 ms.
  - Day changes (week swipe, week strip, month pick): build max 63–78 ms. Month swipes: 5–6% late, build max 27 ms.
  - The raw baseline log (`walk-before.log`, outside the repo) was deleted after the comparison; the numbers are kept here and in `build\perf\before-heavy.json`.

## 5. Owner actions
- Commit prompt 3's changes, then push `main`. The push runs CI/CD again: the browser test that failed on `26a1a81` is fixed by `749557a`.
- Migration `0023` deploys with the push and needs nothing extra. No root-owned deploy scripts changed.
- **Order:** let the push's deploy finish before `4.0.8` reaches phones. A server without `0023` refuses the new icon names that `4.0.8` can send.
- Older apps (Android before `4.0.8`, web before this release) show their automatic icon for the new icon names, until they update.
- Build and upload `4.0.8+27` to Google Play (commands in [play-store-release.md](../../../product/play-store-release.md)):
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
  Release notes (403 characters):
  ```
  <en-US>
  Smoother and simpler:
  • Today, the + menu and the habit and routine editors run much more smoothly, even with lots of habits.
  • 81 habit icons in groups, plus 20 routine icons. Hold an icon to see its name.
  • Simpler habit and routine editors: extra settings sit under More options.
  • New habits start as full-width tiles.
  • A short logo animation when the app opens.
  • Shorter hints and tidier spacing.
  </en-US>
  ```

## 6. Scope
Android app, web app (icons, hints, tile default, icon sizes), backend (icon lists, migration `0023`), shared icon list, and docs. Scoring is unchanged. No sync protocol change: new icon names are only new allowed values.

## 7. Follow-up
- ~~Prompt 1: verify and finish the Android part~~ (done 16 Dec 2026, see §3 and §4).
- ~~Prompt 2: verify the web and backend, and simplify the web editors for parity~~ (done 16 Dec 2026, see §3 and §4).
- ~~Prompt 3: on-phone timings against the baseline, release build, final review, and the release hand-off~~ (done 17 Dec 2026, see §3 and §4).
- **Day changes on a busy Today:** one 40–55 ms frame per day change remains with ~50 habits, because Today builds and lays out every habit tile, on screen or not. Building only the tiles on screen (a lazy masonry grid, keeping Edit layout's drag and resize) is the next step; it is a bigger change than this wave. Measure build, layout and paint first with DevTools on a `flutter run --profile` build.
- **Liquid Glass** stays raster-bound on the A15 (raster p50 13.5–15 ms on Today, about 23 ms in the editors): known and accepted; improve only if it can be done cheaply.

## 8. Files changed
- **Backend:** `backend/app/models.py`, `backend/app/schemas.py`, `backend/tests/test_habits.py`, `backend/alembic/versions/0023_more_icons.py` (new).
- **Shared:** `shared/habit-icons.json` (new).
- **Web:**
  - styles: `src/app/app.css`, `src/app/today.css`
  - components: `src/components/habits/editors.tsx`, `src/components/today/habit-grid.tsx`, `src/components/today/routine-carousel.tsx`
  - lib: `src/lib/api.ts`, `src/lib/habits-editor.ts`, `src/lib/hp-days.ts`, `src/lib/icons.tsx`
  - tests: `src/components/habits/habits-screen.test.tsx`, `src/lib/hp-days.test.ts`, `src/lib/icons.test.tsx`
  - prompt 2 added: `src/components/habits/editor-parts.tsx` (new), `editors.tsx`, `habits-screen.tsx`, `src/lib/habits-editor.ts`, `src/app/app.css`; tests `editors-a11y.test.tsx`, `habits-screen.test.tsx`, `src/lib/habits-editor.test.ts`, `src/lib/a11y-css.test.ts`; `e2e/web.mjs`
- **Android:**
  - `lib/core/models.dart`, `lib/core/version.dart`, `lib/data/repository.dart`, `lib/main.dart`
  - `lib/ui/`: `collection_sheet.dart`, `habit_detail_screen.dart`, `habit_form_screen.dart`, `habits_screen.dart`, `hp_controls.dart`, `hp_icons.dart`, `hp_theme.dart`, `today_carousel.dart`, `today_habit_grid.dart`, `today_screen.dart`, `today_timeline.dart`, `today_view.dart`; new: `hp_form_parts.dart`, `launch_intro.dart`
  - Android resources: `res/drawable/launch_background.xml`, `res/drawable-v21/launch_background.xml`, `res/values-night-v31/styles.xml` (new)
  - `integration_test/sample_data.dart`, `integration_test/walkthrough_test.dart`, `pubspec.yaml`
  - tests and tools: `test/hp_foundation_test.dart`, `test/hp_screens_test.dart`, `test/today_view_test.dart`; new: `test/streak_table_test.dart`, `tool/icon_sheet_test.dart`
  - prompt 1 added: `lib/ui/journal_screen.dart`, `stats_screen.dart`, `settings_screen.dart`, `settings_cards.dart` (spacing); `test/app_test.dart`, `test/smooth_ui_test.dart`, `test/tiles_editors_detail_test.dart`; `tool/screenshots_test.dart` (new case *editors, icon picker & launch intro*, 4 themes at 360×640 with 2× text and at phone size)
- **Prompt 3 (17 Dec 2026, not committed):** `frontends/mobile/lib/ui/launch_intro.dart`, `frontends/mobile/android/app/src/main/kotlin/com/habitspen/app/MainActivity.kt`, `frontends/mobile/tool/screenshots_test.dart` (intro frames after the hold), this log, `docs/plans/README.md`, `docs/architecture/mobile-gotchas.md`.
- **Docs:** `AGENTS.md`, `backend/AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/README.md`, `docs/architecture/backend-data-and-sync.md`, `docs/architecture/mobile-architecture.md`, `docs/architecture/mobile-gotchas.md`, `docs/architecture/testing.md`, `docs/architecture/web-architecture.md`, `docs/product/app-overview-for-agents.md`, `docs/product/behaviour.md`, `docs/product/ui-ux-brief.md`, this log, `docs/plans/README.md`, `docs/plans/mobile-smoothness/` (new). Prompt 2 also changed `frontends/browser/AGENTS.md`, `docs/architecture/web-verification-and-gotchas.md` (test counts).
