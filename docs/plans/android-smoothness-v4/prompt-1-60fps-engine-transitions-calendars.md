# Prompt 1: Steady 60 fps Foundation, Launch Intro, Page Transitions & Calendar Swipes

**Run first.** Recommended: **Gemini 4 Neon · high** (or Opus · high). Don't run another prompt of this wave at the same time.

```text
You are executing Step 1 of 5 in the Habits Pen Android Smoothness & UX Polish wave.

Read first, in this order:
1. AGENTS.md (root) and frontends/mobile/AGENTS.md — non-negotiable rules (never commit/amend/merge/rebase/stash/push/deploy; plain-language report; scoring invariant; formatting rules).
2. docs/plans/android-smoothness-v4/README.md — this wave and its shared rules.
3. docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md — audit findings and baseline state.
4. docs/architecture/mobile-gotchas.md (Performance Rules & Weak-Phone Simulation).

HARD RULE — the owner's PC has 16 GB RAM:
- Run `flutter test -j 1` on at most 3–4 test files per command. Never the whole suite at once, never two heavy jobs at once.
- Check free RAM before each heavy step: `Get-CimInstance Win32_OperatingSystem | Select FreePhysicalMemory`.
- Format ONLY changed Dart files (`dart format <file>`). NEVER format `lib/data/api_client.dart` or `lib/ui/welcome_back_screen.dart`.

Branch setup:
- From clean `main`, create and switch to branch `perf/smoothness-v4-wave` (`git checkout -b perf/smoothness-v4-wave`). Never commit, stash, or push.

Owner goals for Step 1 (must run smoothly at a steady 60 fps on BOTH low-end and high-end phones):
- High refresh rate is completely removed; the app runs at a steady 60 fps with the lightest possible effects across all 4 themes (Light, Dark, Black, Liquid Glass).
- Controlled, smooth app-open intro animation with minimum dropped frames on slow phones.
- Simple, crisp, smooth page-switching animations everywhere.
- Smooth left/right swiping on BOTH the week strip and full month calendars (Today, Stats, and Habit Detail) on the Galaxy A15 and low-end phones.

Your job:
A. Eliminate remaining live blurs and Frame-1 snapshot freezes:
   - `frontends/mobile/lib/ui/login_screen.dart`: remove live `ImageFiltered(imageFilter: ImageFilter.blur(...))` from `_ModeSwap` and `_BlurReveal` (and remove the unused `ImageFilter` import). Replace with lightweight GPU slide + fade (`FadeTransition` / `Transform.translate`), preserving Reduce motion (`hpNoMotion`) and OS Remove animations (`MediaQuery.disableAnimationsOf`).
   - `frontends/mobile/lib/ui/today_screen.dart`: replace synchronous `HpScreenSnapshot.capture` + `HpScreenSnapshot.blurred` in `_openCreateMenu` with a lightweight non-blur scrim (`tokens.scrim` / solid-translucent overlay) and cached `RepaintBoundary` menu cards so tapping `+` never stalls Frame 1 on low-end GPUs. Keep the live screen clean and responsive, and verify `_CreateMenuOverlay` works in all 4 themes.
   - Verify zero `high_refresh` / `lighter_effects` toggles or live `BackdropFilter` widgets remain anywhere in `frontends/mobile/lib/`. Confirm `MainActivity.kt` keeps the steady 60 Hz lock cleanly.

B. Make cold-start intro and root transitions pure GPU-composited:
   - `frontends/mobile/lib/ui/launch_intro.dart`: replace the full-screen `Opacity(opacity: 1 - out, child: _IntroCard(...))` (which allocates a full-screen offscreen `saveLayer` on every fade-out frame) with `FadeTransition` driven by an animation over a single cached `RepaintBoundary`, keeping the exact controlled 260 ms hold + smooth logo/wordmark settle and fade-out, and respecting `reduceMotion`.
   - `frontends/mobile/lib/main.dart`: wrap `HpBackdrop(child: LockGate(...))` inside a `RepaintBoundary` before applying the subtle `0.985 -> 1.0` settle scale during intro reveal so the underlying page is scaled as one GPU texture. Also clean up `HabitsApp`'s root `AnimatedSwitcher.transitionBuilder` so it never creates fresh undisposed `CurvedAnimation` objects on unrelated `AppController` rebuilds.

C. Fix pushed page transitions (`HpPageTransitionsBuilder`):
   - `frontends/mobile/lib/ui/hp_theme.dart`: inspect `HpPageTransitionsBuilder.delegatedTransition` (line ~1559). Stop delegating non-gesture route transitions to `PredictiveBackPageTransitionsBuilder.delegatedTransition` (which creates a mismatched outgoing transition / extra compositing layer against `_HpPageTransition`), while keeping `route.popGestureInProgress` delegating to Android predictive back (`_flutter` / `_flutterGlass`). Verify both push (forward) and pop (reverse) animate cleanly as pure GPU slides (+ light scrim in Light/Dark/Black; symmetric slide+fade in Liquid Glass) with zero flash or double-animation.

D. Eliminate Drag-Frame-1 calendar swipe work across week flow and full calendar flow:
   - `frontends/mobile/lib/ui/today_screen.dart`: memoize `buildWeekBars(...)` per `(repo.revision, today, weekOffset)` and pre-warm adjacent week bars (`weekOffset - 1`, `weekOffset + 1`, and when idle `± 2`) so `TodayWeekHeader`'s `barsForWeek(offset)` never constructs `Plan(h)` for every habit × 7 days on the first drag frame.
   - `frontends/mobile/lib/ui/today_week_header.dart`: avoid full-calendar `Opacity` `saveLayer` overhead during `_buildMonthCalendar` unfold (`FadeTransition` + `RepaintBoundary` around the calendar body) while keeping `HpHeightReveal` smooth.
   - `frontends/mobile/lib/ui/habit_detail_screen.dart`: memoize `_DetailCalendarMonth` / `buildHabitMonthGrid` per `(repo.revision, habit.id, today, year, month)` and pre-warm the previous/next month when idle so swiping Habit Detail's month calendar never computes on Drag Frame 1.
   - `frontends/mobile/lib/ui/hp_slide_pager.dart`: replace per-frame `Opacity` inside `HpSlideLabel._place` with lightweight compositing (`RepaintBoundary` + `FadeTransition` or alpha-safe label fade) and confirm `RenderSlidePager` stays on its paint-only fast path for all 6-row calendars and week strips. Check `stats_charts.dart` too for any Drag-Frame-1 work.

E. Verify Step 1 (keep RAM light):
   - Format changed Dart files only (`dart format ...`).
   - Run `cd frontends\mobile; flutter analyze` (must be clean).
   - Run affected tests in small batches (`flutter test -j 1`, max 3–4 files per command):
     - `flutter test -j 1 test/lighter_effects_test.dart test/smoothness_test.dart test/smooth_ui_test.dart`
     - `flutter test -j 1 test/hp_foundation_test.dart test/today_polish_test.dart test/hp_screens_test.dart`
     - `flutter test -j 1 test/scoring_cases_test.dart test/version_test.dart`
   - Update/add focused unit/widget tests for zero live blur on `LoginScreen`, clean `HpPageTransitionsBuilder` transitions, and memoized week/month calendar data.
   - Do NOT touch the connected phone yet (Prompt 5 does on-phone profiling and release install) and do NOT bump the app version yet (Prompt 5 bumps to `4.0.15+34`).

F. Update `docs/logs/work/2026-12/2026-12-17-android-smoothness-v4-wave.md` (§3, §4, §8) and `docs/architecture/mobile-gotchas.md` if any performance rule changed. Keep every markdown file under 400 lines.

Finish with a short plain-language summary of what improved in Step 1, exact test counts, list of changed files, and one Suggested commit message (suggest only, never commit).
```
