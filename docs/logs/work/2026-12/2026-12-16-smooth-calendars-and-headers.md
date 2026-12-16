# Sliding calendars, level tab titles, calmer Create button (Android 4.0.4)

## 1. Branch, date and status
16 December 2026. Android only, on `smooth-calendars-headers` from `main` at `807d079`. Not committed. The branch also carries the separate, earlier uncommitted backup-wording change ([2026-12-16-backup-retention-32-days.md](2026-12-16-backup-retention-32-days.md)); its files were not touched here. Committed by the owner as `c31044e`; a follow-up (lighter Create-menu blur, phone install script) is on the same branch, uncommitted.

## 2. Owner decisions (16 Dec 2026)
- The week strip shows exactly 7 days at rest and slides with the finger like a carousel.
- The month calendar's height glides between 5 and 6 rows.
- Tapping a day keeps the month calendar open. With it open, the **Today** pill keeps it open and slides it back to this month.
- The Stats and habit-page calendars get the same finger-following slide.
- The bottom bar's sliding pill is about 20% quicker.
- Tab titles sit level with Today's month name ("Dec."). The owner guessed about 4 px; measured, it was 12–21 dp.
- The Create (+) button turns less and has no bounce.
- Flutter only for now; the web follows in a later piece of work.
- Follow-up, same day: use the lighter blur behind the Create menu, and always keep the latest app installed on the test phone, as close to the release version as possible.

## 3. What the app does now
- **Week strip:** the days follow your finger, and last or next week slides in right beside them as one row of days. Let go past about a third of the way, or flick, and it moves to that week; otherwise it springs back. The incoming week already shows its day picked, so nothing jumps when it lands. **Today** slides home in one smooth move, even from weeks away.
- **Month calendar:** months slide side by side with a small gap, never on top of each other. The height glides between 5- and 6-week months. The month name slides out and the new one slides in, and the big "Dec." title rolls instead of cross-fading. Picking a day no longer closes the calendar. The arrows and the **Today** pill slide too.
- **Stats and habit pages:** their month calendars slide with the finger the same way.
- **Tab titles:** "Tiles.", "Journal.", "Stats." and "Settings." now sit exactly where "Dec." does, in every theme and at larger text sizes. Their buttons (Tiles +, Journal search and filter) line up with the title.
- **Create button:** the + turns a quarter-turn into × (45°, was 135° with a bounce) in 0.26 s. The menu grows gently from 92% instead of popping. The blur behind the open menu is half as strong (4, was 8).
- **Test phone:** the A15 always has the latest app, built as a release build (the same optimised code as the Play version) and installed by `tool/install_phone_build.ps1`, which keeps the app's data. It is signed with a throwaway phone-test key, never the upload key, so the Play version can't be installed over it without uninstalling first.
- **Bottom bar:** the pill slides in 360 ms (was 440 ms), and its colour change takes 250 ms (was 300 ms).
- Version **4.0.4 (23)**.

## 4. What was checked
- `flutter analyze` is clean. `flutter test`: 485 passed, 15 live sync tests skipped as usual.
- New `test/slide_pager_test.dart` checks that pages sit side by side mid-drag and never overlap, the turn and flick thresholds, the stretch at the first and last page, that the parent hears once and only at rest, the height midway between two page heights, far jumps sliding in one page width, and that Reduce motion jumps.
- New checks in `test/smooth_ui_test.dart`:
  - Tab titles are level with "Dec." in all 4 themes at 1.0× and 1.3× text. This test failed on the old code: Today 37 dp vs Tiles 22 dp.
  - The week strip follows the finger, the incoming week shows its day, and the Today pill slides back.
  - The calendar stays open on a pick and comes back to this month.
  - The Stats and habit calendars slide.
  - The Create button never turns past 45°. This check fails at the old 135°.
- The updated `today_view_test.dart` now expects the calendar to stay open.
- Screenshots (`tool/screenshots_test.dart` › *sliding calendars, tab headers & Create*, files `24-*`) cover the four themes mid-swipe, the four tab headers and the Create menu part-way open.
- Galaxy A15 (90 Hz, 11.1 ms a frame), profile walk-through `HP_PARTS=today,stats`, all 4 themes, before → after (late frames, raster p50/p90 ms). The phone's stay-awake setting was put back to 0 afterwards, and the test app was gone from the phone.

  | Action | Light | Dark | Black | Glass |
  |---|---|---|---|---|
  | Week strip swipes | 7% → 9%, 9.4/10.6 → 9.2/10.9 | 10% → 11% | 5% → 5% | 97% → 97% |
  | Month calendar swipes | 9% → 8%, 8.3/10.7 → 7.8/10.5 | 13% → 5% | 4% → 3% | 98% → 96% |
  | Pick a day, Today | 18% → 17% | 13% → 23%¹ | 5% → 5% | 98% → 96% |
  | Stats calendar swipes | 1% → 2% | 1% → 3% | 1% → 2% | 97% → 89% |
  | Create menu | 38% → 38%, p90 15.9 → 15.0 | 36% → 39% | 24% → 21% | 100% → 100% |
  | All tab switches | 5% → 7% | 2% → 2% | 1% → 1% | 84% → 89% |

  The sliding pages cost about what the old swap did, while now drawing two pages moving. Run-to-run noise on this phone is a few percent. ¹ The calendar now stays open after a pick, so this action has more on screen and a longer slide (372 frames vs 304). Glass was over budget before and still is (known). The Create menu is over budget in every theme because of its full-screen blur; that hasn't changed (see section 7).

## 5. Owner actions
- Try it on the A15: swipe the week strip and the open calendar, tap days, use **Today**, swipe the Stats and habit calendars, and open **Create**.
- Commit, then build and upload 4.0.4 (23) as usual. Play release notes:

```
<en-US>
Smoother calendars: the week strip and month calendars now slide with your finger, the next week or month glides in beside them, and Today slides back. Picking a day keeps the month calendar open. Page titles line up across all tabs, the Create button opens more calmly, and the bottom bar is quicker.
</en-US>
```

## 6. Scope
No scoring, data, sync or server change. Web untouched.

## 7. Follow-up
- **Web parity:** the finger-following week strip and calendars, the calendar staying open on a pick, the 45° Create button and the level tab titles. The web pill stays at 380 ms.
- **Create menu on budget phones:** the owner chose the lighter blur. Measured on the A15 afterwards (Today, Light/Dark/Black), the menu's late frames did not drop: Light 38% → 37%, Dark 39% → 38%, Black 21% → 36%. Every action in that run was slower, including ones the change doesn't touch (Dark scrolling 8% → 14%), which points to a warm phone after back-to-back runs. Even so, there is no gain. The phone's graphics engine shrinks the screen more before blurring when the blur is stronger, so a softer blur isn't cheaper; the cost is having a full-screen blur at all. If the menu should be smooth on budget phones, the remaining options are a plain dimmed backdrop (on all phones, or only on slow ones) or blurring a still picture of the screen once.

## 8. Files changed
- `frontends/mobile/lib/ui/hp_slide_pager.dart` (new)
- `frontends/mobile/lib/ui/today_week_header.dart`, `today_screen.dart`, `home_shell.dart`, `hp_theme.dart`
- `frontends/mobile/lib/ui/habits_screen.dart`, `journal_screen.dart`, `stats_screen.dart`, `stats_charts.dart`, `settings_screen.dart`, `habit_detail_screen.dart`
- `frontends/mobile/test/slide_pager_test.dart` (new), `test/smooth_ui_test.dart` (new), `test/today_view_test.dart`, `test/hp_screens_test.dart`
- `frontends/mobile/integration_test/walkthrough_test.dart`, `frontends/mobile/tool/screenshots_test.dart`, `frontends/mobile/tool/install_phone_build.ps1` (new, follow-up)
- `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/core/version.dart`
- `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/architecture/mobile-architecture.md`, `docs/architecture/mobile-gotchas.md`, `docs/architecture/testing.md`, `docs/product/behaviour.md`, `docs/product/ui-ux-brief.md`
- `docs/logs/work/2026-12/2026-12-16-smooth-calendars-and-headers.md`
