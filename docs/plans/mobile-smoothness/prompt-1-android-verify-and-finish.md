# Prompt 1: Verify and finish the Android part

**Run first.** Recommended: **Opus 5.5 · high** (or Sonnet 5.5 · xhigh). Don't run another prompt of this wave at the same time.

```text
You are continuing unfinished work on the Habits Pen repo, branch `perf/mobile-smoothness-and-create-screens` (already checked out). The previous agent ran out of room partway; its work is uncommitted in the working tree.

Read first, in this order:
1. AGENTS.md (root) and frontends/mobile/AGENTS.md — rules you must follow (never commit/stash/push; plain-language report; version and release rules).
2. docs/plans/mobile-smoothness/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-16-mobile-smoothness-icons-create-forms.md — what was written and what is NOT verified yet.
4. docs/architecture/mobile-gotchas.md (Performance Rules) and docs/architecture/mobile-architecture.md.

HARD RULE — the owner's PC has 16 GB RAM and the last session crashed it:
- Run `flutter test -j 1` with at most 3–4 test files per command (e.g. `flutter test -j 1 test/hp_screens_test.dart`). Never the whole suite in one command, never parallel workers, never two heavy jobs at once.
- Check free memory before each batch (PowerShell: `Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`). If one flutter_tester grows past ~2 GB, stop it and investigate (the log says app_test.dart used ~7 GB of commit memory — find out whether a test, possibly one touched by this branch, leaks or loops).
- Stop only processes you started.

Your job:
A. Review the Android changes on this branch with fresh eyes (git diff main -- frontends/mobile). Check especially:
   - habit_form_screen.dart and collection_sheet.dart (rewritten editors using lib/ui/hp_form_parts.dart): every field still saves exactly as before, dirty/discard checks still include every field, new habits default to tile_size 'wide', existing habits keep theirs.
   - hp_controls.dart `showHpBottomSheet(freezeBackground:)` and `_HpFrozenSheetRoute`, hp_theme.dart `HpScreenSnapshot`, today_screen.dart + menu backdrop: images are disposed, nothing breaks when the screen behind changes while a sheet is open, back gestures and keyboard still work, fallback path in widget tests.
   - repository.dart `dayView` memo, `streakStats`/`_StreakTable`: caches are invalidated on every write path (ticks, notes, habit edits, archive, delete, sync, restore). Scoring behaviour must stay identical to lib/core/scoring.dart.
   - launch_intro.dart + main.dart: plays only on cold start, never blocks input after it ends, respects Reduce motion.
   Fix real bugs you find; don't rewrite working code for style.
B. Run `flutter analyze`, then all test files in small batches as above. Update tests that fail only because the editors changed on purpose (log §4 lists the expected ones: open "More options" via key `hp-more-options` where a field moved there; icon counts are now 81 habit / 20 routine; new hint texts). Fix code for any other failure. Report final counts (passed / skipped / failed).
C. Screenshots: run `flutter test tool/screenshots_test.dart` (alone) and `flutter test tool/icon_sheet_test.dart`, and add screenshot cases if needed for: new habit editor (collapsed and with More options open), new routine editor (both states), the icon picker with the long-press name bubble, and the launch intro's first and middle frames. Look at them in all 4 themes at 360×640 and text scale 2.0; fix overflows, cramped or uneven spacing, and anything that looks off next to the rest of the app.
D. Spacing pass on the remaining tabs: Tiles (habits_screen.dart), Journal, Stats, Settings and the habit page, using the `HpSpace` scale in hp_theme.dart (xs 4, s 8, m 12, l 16, xl 24, xxl 32; tab side margin 18, sheet side margin 20) the way Today now does (24 between sections, 12 between cards). Keep the look; only make gaps consistent and breathable. Verify with screenshots. Keep any helper text you touch to one short line.
E. Keep `flutter analyze` clean and re-run the affected test batches. Don't touch the phone (prompt 3 does on-phone timing and the release install) and don't touch web/backend (prompt 2).
F. Update the progress log (§3, §4, §8) and docs you changed; every markdown file under 400 lines. Delete stray scratch files you create.

Finish with a short plain-language report: what you verified, what you fixed, test counts, what still worries you. Suggest a Conventional Commit message (suggest only). Don't give release notes — prompt 3 does that.
```
