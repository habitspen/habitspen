# Prompt 2: Welcome Screen, Multi-Tab Swiping, Sync Counts, Auth Polish & Journal Jump

**Run after Prompt 1 has finished.** Recommended: **Gemini 4 Neon · high** (or Opus · high). Don't run another prompt of this wave at the same time.

```text
You are executing Step 2 of 5 in the Habits Pen Android Smoothness & UX Polish wave on branch `perf/smoothness-v4-wave` (already checked out, uncommitted working tree from Step 1).

Read first, in this order:
1. AGENTS.md (root) and frontends/mobile/AGENTS.md — non-negotiable rules (never commit/amend/merge/rebase/stash/push/deploy; plain-language report; scoring invariant; formatting rules).
2. docs/plans/android-smoothness-v4/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md — what Step 1 completed.
4. docs/architecture/mobile-gotchas.md.

HARD RULE — the owner's PC has 16 GB RAM:
- Run `flutter test -j 1` on at most 3–4 test files per command. Never the whole suite at once, never two heavy jobs at once.
- Check free RAM before each heavy step: `Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`.
- Format ONLY changed Dart files (`dart format <file>`). NEVER format `lib/data/api_client.dart` or `lib/ui/welcome_back_screen.dart`.

Owner goals for Step 2 (must work cleanly on BOTH low-end and high-end phones):
- Welcome screen after a new install: NEVER requires scrolling on any Android phone; "Free, no ads, open source." banner stays removed; tapping "Start without an account" transitions smoothly into Today.
- Continuous multi-page tab swiping across ALL 5 tabs (`Today · Tiles · Journal · Stats · Settings`) in one motion, including when switching fingers mid-swipe (must NEVER get stuck on Tiles or fail to continue to Journal / Stats / Settings).
- Downloading item counts during sync increase smoothly without jerky jumps.
- Self-hosted server toggle sits in the lower-right corner of the login screen as a simple backend server icon matching the Habits Pen design language (no "Self-hosted server" visible text).
- Login and sign-up acceptance micro-animations feel slightly flashier while staying premium and 60 fps on slow phones.
- Journal tab jump button: a SINGLE vertical button on the right side (above the Pen FAB), shown ONLY when there are more than 20 journal entries; flips to "move to top" at the bottom and "move to bottom" at the top (and tracks scroll direction cleanly), with silky-smooth, jitter-free scrolling even on 400+ entries.

Your job:
A. Harden non-scrolling Welcome screen & smooth Welcome → Today transition:
   - Inspect `frontends/mobile/lib/ui/welcome_screen.dart`, `welcome_preview.dart`, and `main.dart`.
   - Confirm no `SingleChildScrollView` and no `"Free, no ads, open source."` copy remain.
   - Test and harden layout across compact/tall phones (`320x568`, `360x640`, `412x915`) at `1.0x` and `2.0x` text scale across all 4 themes so zero overflow or clipped buttons occur and visual hierarchy stays balanced.
   - Verify tapping `"Start without an account"` glides cleanly into `HomeShell` (Today tab) with GPU-only motion and zero Frame-1 hitch.

B. Fix continuous multi-page & finger-switching tab swiping:
   - Inspect `frontends/mobile/lib/ui/home_shell.dart`, `habits_screen.dart`, and `today_carousel.dart`.
   - Replace `HomeShell`'s plain `GestureDetector.onHorizontalDrag*` with a multi-touch-safe `RawGestureDetector` using `HorizontalDragGestureRecognizer` configured for seamless finger handoff (`MultitouchDragStrategy.latestPointer` or a custom pointer-relay recognizer that never jumps or cancels when finger 2 touches down and finger 1 lifts mid-swipe).
   - Check why a user could get stuck at `Tiles` when swiping `Today -> Tiles -> Journal -> Stats -> Settings`: verify `HabitsScreen`'s inner `HpSlidePager` (`yieldAtEdges: true`) and `TodayRoutineCarousel` (`PageView`) cleanly yield horizontal edge drags to `HomeShell` instead of swallowing subsequent swipes.
   - Check `_TabSwipeStage` / `_TabSwipeSlot` in `home_shell.dart`: make sure rolling `_tab` across boundaries (`0 -> 1 -> 2 -> 3 -> 4` and reverse) keeps `HpBottomBar`'s pill synced and avoids heavy synchronous rebuild spikes when an `Offstage` tab wakes up mid-swipe (e.g., avoid rebuilding `TodayScreen` unnecessarily on tab wake-up).
   - Add widget tests proving both single-finger long swipes AND two-finger relay swipes move continuously from Today -> Tiles -> Journal -> Stats -> Settings and back, including starting from inside Tiles.

C. Smoothly increasing sync download counts:
   - Inspect `HpAnimatedCountText` in `frontends/mobile/lib/ui/hp_skeleton.dart`, plus its usage in `HpSyncingBanner`, `welcome_back_screen.dart`, and `settings_cards.dart`.
   - Ensure rapid multi-page sync updates interpolate smoothly and monotonically from the current displayed integer to the new total without restarting awkwardly, jumping backwards, or causing layout jitter (tabular numerals). Add/update widget tests for bursty multi-page updates.

D. Lower-right self-hosted server icon & flashier premium auth acceptance animation:
   - Verify `LoginScreen` (`login_screen.dart`) pins the `44x44` (with `48x48` tap target) `HpIconName.server` button cleanly to the lower-right corner across all 4 themes and screen widths, with zero visible `"Self-hosted server"` text (tooltip + semantics only) and smooth blur-free reveal of the URL input.
   - Inspect `HpAuthSuccessBurst` (`account_screens.dart`), `WelcomeBackScreen` (`welcome_back_screen.dart`), and `_CheckEmailStep` (`login_screen.dart`): refine timing, aura, staggered rings, geometric glints, sheen sweep, and checkmark pop so both login and sign-up acceptance feel slightly flashier yet unmistakably premium, while caching static layers in `RepaintBoundary`s for locked 60 fps on slow phones (remember: edit `welcome_back_screen.dart` by hand, never run `dart format` on it).

E. Make Journal's single right-side jump button silky-smooth and jitter-free:
   - Inspect `frontends/mobile/lib/ui/journal_screen.dart`.
   - Memoize `visibleEntries`, `sortedTags`, `filtered`, and `(days, grouped)` per `(repo.revision, _selectedJournalId, _query, _moodFilter, _tagFilter, _habitFilter, _categoryFilter, _dayFilter, _pendingDeletes.length)` so jumping or scrolling NEVER re-filters and re-groups 400+ entries on the UI thread.
   - Replace `AnimatedBuilder` + `Opacity` wrapping the entire `ListView.builder` (lines ~1433–1445) with `FadeTransition` + `RepaintBoundary` so long jumps never allocate a full-screen offscreen `saveLayer` per frame.
   - Fix `_jumpToEdge` and `_settleToBottomSilently`:
     - Remove the mid-jump `setState(() {})` that rebuilds the entire screen right before fade-in; use a lightweight `ValueNotifier<bool>` if day-view hydration needs to toggle after settling.
     - Make bottom convergence deterministic on large variable-height journals (allow enough settle passes until `maxScrollExtent` stabilizes within 1 px, so jumping to bottom always lands cleanly at the true bottom with zero bounce-back or mid-scroll stutter).
   - Verify the single button stays stacked vertically on the right side above the Pen FAB, appears ONLY when `> 20` entries exist (and the list scrolls), points down (`Scroll to bottom`) at the top and flips to up (`Scroll to top`) at the very bottom.

F. Verify Step 2 (keep RAM light):
   - Format changed Dart files only (excluding `welcome_back_screen.dart` and `api_client.dart`).
   - Run `cd frontends\mobile; flutter analyze`.
   - Run affected tests in small batches (`flutter test -j 1`, max 3–4 files):
     - `flutter test -j 1 test/welcome_screen_test.dart test/smooth_ui_test.dart test/initial_sync_loading_test.dart`
     - `flutter test -j 1 test/journal_screen_test.dart test/stats_settings_auth_test.dart test/app_test.dart`
   - Update `docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md` (§3, §4, §8). Keep every markdown file under 400 lines.

Finish with a short plain-language summary of what improved in Step 2, exact test counts, list of changed files, and one Suggested commit message (suggest only, never commit).
```
