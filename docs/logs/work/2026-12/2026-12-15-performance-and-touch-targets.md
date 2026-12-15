# 2026-12-15 — Smoother App on Weaker Phones & Easier Calendar Taps

## 1. Branch, Date & Status
- Branch `perf-and-touch` (from `play-release` at `eb6380e`), 15 December 2026. Not committed.
- Status: **done**; Android version raised to `4.0.1+20` for the next Play upload. The web part deploys when the branch is merged.

## 2. Owner's Decisions (15 Dec)
| Question | Answer |
|---|---|
| Perfect-day flame (it flickered forever) | Flicker about 10 s, then rest: still lit, not moving |
| Measuring on the Pixel 7 | A separate test copy (`com.habitspen.app.profile`) beside the Play copy; the owner logged in to it |

## 3. What the App Does Now
- **Liquid Glass no longer blurs cards, tiles, pills and buttons inside a page.** They sit on fixed soft glows, so the blur was invisible but cost a full-screen copy each, every frame. The bottom bar, the strip above it, sheets, the Create / New entry buttons, the confirm overlay and a dragged tile still blur.
- **Light and Dark:** the bottom bar itself no longer blurs (its fill is 94% solid); the strip above it still does.
- **The strip above the tab bar has 4 blur bands instead of 6** (same overall fade; text just above the bar is a touch crisper). Six bands made Impeller copy the page again for every band.
- **The perfect-day flame** flickers about 10 s, then rests lit; it plays again when Today is shown again, the app comes back, or the day newly reaches 100%.
- **Calendar days on Stats and the habit page take taps in the gaps between them**, so a tap between two days opens the nearer one. Nothing moved. Today's week strip and month calendar were already full-column.
- **Web (parity):** the same gap taps on `.hp-cal__day`, `.hp-week__day` and `.hp-mcal__day` (CSS hit layers only, nothing drawn changes).

## 4. What Was Run
- `flutter analyze`: clean. `flutter test`: **458 passed, 14 live sync skipped**. New tests: Glass pages have no in-page blur; Light/Dark bar has none; the flame stops after ~10 s and replays when shown; taps in calendar gaps on a 360 dp phone open the nearer day. Each new test was checked to fail with the old behaviour.
- `pnpm lint`, `pnpm test` (**464 passed**), `pnpm build`, and `scripts/test_web_e2e.py --built`: **210 PASS, 0 FAIL**, no console errors (4 new gap-tap checks). The docs still quote 223 E2E checks; the runner printed 210 PASS lines.
- Screenshots (`tool/screenshots_test.dart`) before vs after, pixel-diffed: no visible change except the strip band edges; worst Glass card-edge deltas are faint anti-aliasing at card borders.
- **Pixel 7 profile builds, 90 Hz, median time to draw a frame (budget 11.1 ms):**

| Screen (scrolling) | Before | After |
|---|---|---|
| Light Today | 13.2 ms, ~97% late frames | 7.0 ms, ~1% late |
| Light Stats | 12.8 ms, ~96% late | 6.2 ms, ~1% late |
| Glass Today | 24.8 ms, 100% late | 11.4 ms, ~80% late (just over budget) |
| Glass Stats | 16.4 ms, ~99% late | 6.6 ms, ~2–3% late |
| Glass habit page | 7.4 ms, ~9% late | 6.2 ms, 0% late |

- Experiments behind the 4-band choice: no strip blur 6.5 ms; 1 or 2 bands ~7 ms; base + 3 bands ~7 ms in Light; base + 4 bands 12.9 ms (the cliff).

## 5. What the Owner Must Do by Hand
- Commit, push, merge (web deploys), then build the `.aab` from `main` with `flutter build appbundle --release` and upload `4.0.1+20` in Play Console with a staged rollout. Check it on the OPPO Reno 5.

## 6. Left Out, and Why
- **Caching the Glass background as an image (plan item A4):** the measured gain left after the blur fixes is small; not worth the risk of a visible change.
- **Raising three 44 dp buttons to 48 dp** (`today_carousel` Current, journal prompt rows and format buttons): it would move layouts by 4 dp; 44 dp is comfortable.
- **Glass Today is still at the budget edge (11.4 ms on a Pixel 7)**. One band configuration (`2.8/1.6/0.7`, 20/18/18 dp) measured 7.2 ms but showed a visible seam; the cost depends on band edges in ways Impeller doesn't document.

## 7. Next Steps & Gotchas
- If Glass still stutters on the Reno 5: try a 2-band strip in Glass only (7 ms measured) and compare screenshots, or tell users to turn off **High refresh rate** (Settings › Appearance), which gives 16.7 ms per frame instead of 11.1.
- The screenshot tool (`tool/screenshots_test.dart`) already failed before this work: some tests still look for the removed "Plan" row in Settings. All 160 images are still written.
- Never add a 5th blur to the strip's `BackdropGroup` without measuring on a phone.

## 8. Files Changed
- Mobile: `lib/ui/hp_theme.dart` (`liftedBlurSigma`, `HpHitSlop`, Glass `surfaceBlurSigma: 0`), `lib/ui/home_shell.dart`, `lib/ui/today_habit_grid.dart`, `lib/ui/today_celebration.dart`, `lib/ui/stats_charts.dart`, `lib/ui/habit_detail_screen.dart`, `lib/core/version.dart`, `pubspec.yaml`, `test/hp_screens_test.dart`, `test/smoothness_test.dart`, `AGENTS.md`.
- Web: `src/app/app.css`, `src/app/today.css`, `src/components/habits/habit-detail-screen.tsx`, `src/lib/a11y-css.test.ts`, `e2e/web.mjs`.
- Docs: `AGENTS.md`, `docs/architecture/mobile-gotchas.md`, `docs/architecture/web-architecture.md`, `docs/architecture/testing.md`, this log.
