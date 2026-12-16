# Prompt 3: Measure on the phone, final review, release hand-off

**Run last, after prompts 1 and 2.** Recommended: **Opus 5.5 · high** (Opus 5.5 · xhigh if prompt 1 or 2 left open problems). Don't run another prompt of this wave at the same time.

```text
You are finishing a piece of work on the Habits Pen repo, branch `perf/mobile-smoothness-and-create-screens` (already checked out). Earlier agents' work is uncommitted in the working tree.

Read first, in this order:
1. AGENTS.md (root) and frontends/mobile/AGENTS.md — rules you must follow (never commit/stash/push/deploy; release version, build commands and release notes with every Android change; plain-language report; never ask for the upload key or password).
2. docs/plans/mobile-smoothness/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-16-mobile-smoothness-icons-create-forms.md — everything done so far, the A15 baseline numbers (§4) and what prompts 1 and 2 reported.
4. docs/architecture/mobile-gotchas.md ("Frame Times on a Real Phone" and "Performance Rules").

HARD RULE — the owner's PC has 16 GB RAM and a previous session crashed it: one heavy job at a time (flutter drive, flutter build, flutter test -j 1 with at most 3–4 files, vitest, pytest). Check free memory before each. Stop only processes you started.

The owner's original complaints to judge against: lag when swiping the Today month calendar opened full, frame drops on day changes, on the + (create) menu, in the new habit and new routine editors; the app should stay fast with a lot of data.

Your job:
A. Confirm the starting state: `flutter analyze` clean; run the Android test files in small batches (-j 1) and confirm prompt 1's counts; confirm prompt 2's web/backend results are recorded in the log. If something is red, fix it before measuring.
B. On-phone timing on the Samsung Galaxy A15 (serial RF8WC04AAZY, free to use; keep it awake with `adb shell settings put global stay_on_while_plugged_in 3` and put back 0 afterwards):
   cd frontends\mobile
   $env:HP_WALK_NAME = 'after-heavy'
   flutter drive --profile -d RF8WC04AAZY --driver=test_driver/perf_driver.dart --target=integration_test/walkthrough_test.dart --dart-define=HP_SAMPLE=heavy --dart-define=HP_PARTS=today,tiles
   Compare build\perf\after-heavy.json with the baseline in the log (and C:\Users\sharjeel\dev\walk-before.log): today_month_swipe, today_week_swipe, today_week_strip, today_month_pick, today_create_menu, today_new_habit_form, today_new_routine_form, per theme. Anything still clearly over budget (90 Hz = 11.1 ms) — find the cause (profile build + HP_FRAMES logcat lines, DevTools timeline if needed) and fix it, re-measure. Don't trade away the look; Liquid Glass is known to be heavy (only improve it if cheap). Also try the splash on a cold start a few times (`adb shell am force-stop com.habitspen.app` then launch) and check the hand-over from Android's logo to the Flutter intro doesn't jump or flash; fix size/colour if it does.
C. Final review of the whole branch (`git diff main`), looking for real bugs only: data loss, wrong saves, sync/back-compat (Android ≥4.0.0, web ≥2.0.0), scoring drift (scoring.py / scoring.dart / habits.ts must stay identical), cache invalidation, leaks, accessibility regressions. Fix what you find and re-run the affected tests.
D. Install the latest release build on the phone: `powershell -ExecutionPolicy Bypass -File tool\install_phone_build.ps1 -Serial RF8WC04AAZY`. Delete C:\Users\sharjeel\dev\walk-before.log once the numbers are in the log, and any scratch files.
E. Version is already 4.0.8+27 (pubspec.yaml + lib/core/version.dart; check test/version_test.dart passes). Finish the progress log: before/after timing table, all checks with counts, owner actions (migration 0023 deploys with the push; older apps show their automatic icon for new icon names), follow-ups. Move it to "done". Keep every markdown file under 400 lines. Make sure docs (AGENTS.md test counts, testing.md baselines, mobile-gotchas.md, product docs) match what shipped.
F. Final report to the owner in plain words (they don't read code): what the app does now, what got faster with before → after numbers, anything left. Include:
   1. Release version 4.0.8+27.
   2. Ready-to-run PowerShell commands to build the signed .aab (Google Play internal testing) and .apk (direct install), as documented in docs/product/play-store-release.md.
   3. Google Play release notes in an <en-US>…</en-US> block, under 500 characters, only what shipped (smoother Today/calendar/editors, 81 grouped icons with names on long-press, simpler habit and routine editors, splash animation, new habits start as full tiles, shorter hints, tidier spacing — adjust to what actually shipped).
   4. List of changed files and one Suggested commit message (Conventional Commits, ≤72 chars, suggest only), e.g. `feat(backend,web,mobile): add grouped icons, simpler editors, smoother ui`.
   5. Offer /cleanup (milestone).
```
