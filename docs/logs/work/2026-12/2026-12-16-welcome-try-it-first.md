# Welcome screen "Try it first" redesign (Android)

## 1. Branch, date and status
16 December 2026, on `main` at `2b2d8f0`. Not committed.

## 2. Owner decisions (16 Dec 2026)
- Redesign the Android first-run welcome screen (`welcome_screen.dart`) into a live, interactive **"Try it first"** preview of the Today page above the headline and the two entry buttons, matching the artboard mockup while using the app's real Today widgets, real logo/wordmark, real scoring rules, and 4-theme design tokens.
- Keep exact Today parity on the preview's habit tiles (icon + name on top, flame + count + tick circle on bottom) rather than forking a look-alike copy.
- Android only; do not add a welcome screen to the web app, and do not touch scoring, guest-data, sync, or auth flows.

## 3. What the app does now
- **Live Today preview on the welcome screen (`welcome_preview.dart`):**
  - Shows a white/themed card (radius 30, soft layered shadow, two stacked depth cards peeking underneath) containing Today's header (`Today` + current short month with orange full stop), the `60 dp` `HpScoreRing`, the real `TodayWeekStripRow` (Mon–Sun with today highlighted and animated gold crown slot), and two real side-by-side `TodayHabitTileCard`s (**Drink water** in aqua, already done; **Read 10 pages** in blue, not done).
  - Runs purely in memory with real `dayScore`, `isPerfectDay`, and `streaks` from `lib/core/scoring.dart` — zero reads or writes to SQLite, `Repository`, or sync.
  - Plays a 6-second looping demo on open: a translucent touch indicator glides to **Read 10 pages**, presses it with a blue ripple, ticks it off (filling the checkmark, tinting the tile, igniting the flame and rolling `0 → 1`, counting the ring `50 → 100`), expands a single orange pulse ring at 100, pops the gold crown onto today, springs in the floating **"Perfect day"** pill on the card's top edge, drifts away, holds, and loops.
  - Tapping either tick immediately stops the demo and hands over live control to the user; respects Reduce motion / `MediaQuery.disableAnimations` (static 50% state, instant tap updates); pauses cleanly when backgrounded or when another route is pushed.
- **Redesigned welcome screen (`welcome_screen.dart`):**
  - Centred real `HpBrandLockup` (34 px notebook mark + "Habits Pen"), preview stage, centred `"One small habit\na day."` heading with orange full stop, muted sub-line, bottom-pinned **"Start without an account"** black pill (56 px, 40 px orange arrow circle with press nudge, spring press, `"Setting up…"` loading state with double-tap lock, disabled and orange focus ring states), **"Log in or sign up"** secondary pill (52 px, hairline border, press/disabled/focus states), and `"Free, no ads, open source."` footer.
  - Works in all 4 themes (Light *Grey mist*, Dark *Graphite*, Black *OLED*, Liquid Glass) and fits `360×640` at up to `2.0x` text scale without overflow.
- **Shared Today widgets extracted:**
  - `TodayWeekStripRow` and `TodayWeekDayCell` (with spring crown pop-in / smooth reverse) extracted in `today_week_header.dart`.
  - `TodayHabitTileCard` and `TodayHabitStreak` extracted in `today_habit_grid.dart`.

## 4. What was checked
- `flutter analyze`: no issues found.
- `flutter test`: **497 passed**, 15 live sync skipped, 0 failed (including 8 new tests in `test/welcome_screen_test.dart` covering copy, autoplay loop, user takeover, zero DB/network writes, reduce motion, loading & double-tap guard, routing to guest & login, `360×640 @ 2.0x` across all 4 themes, and WCAG AA contrast).
- `flutter test tool/persona_screenshots_test.dart --plain-name "1 new user: welcome"` & `tool/screenshots_test.dart --plain-name "auth screens"`: both passed; inspected `01-welcome.png` (100% Perfect day) and `12a-welcome.png` (50% resting state) side-by-side against the mockup.
- Updated `screenshots/personas/1-new-user/01-welcome.png` (git-ignored).
- Installed release build on connected Galaxy A15 (`RF8WC04AAZY`) via `tool/install_phone_build.ps1`.

## 5. Owner actions
- None required beyond reviewing and committing the changes when ready.

## 6. Scope
Android app only (`frontends/mobile/`). No changes to `backend/`, `frontends/browser/`, `shared/scoring-cases.json`, `lib/core/scoring.dart`, guest merge, sync, or auth flows.

## 7. Follow-up
- None.

## 8. Files changed
- `frontends/mobile/lib/ui/welcome_preview.dart` (new)
- `frontends/mobile/test/welcome_screen_test.dart` (new)
- `frontends/mobile/lib/ui/welcome_screen.dart` (modified)
- `frontends/mobile/lib/ui/today_week_header.dart` (modified)
- `frontends/mobile/lib/ui/today_habit_grid.dart` (modified)
- `frontends/mobile/lib/ui/hp_controls.dart` (modified)
- `frontends/mobile/lib/ui/hp_icons.dart` (modified)
- `frontends/mobile/lib/ui/hp_theme.dart` (modified)
- `frontends/mobile/test/app_test.dart` (modified)
- `frontends/mobile/tool/persona_screenshots_test.dart` (modified)
- `frontends/mobile/AGENTS.md` (modified)
- `docs/logs/work/2026-12/2026-12-16-welcome-try-it-first.md` (new)
