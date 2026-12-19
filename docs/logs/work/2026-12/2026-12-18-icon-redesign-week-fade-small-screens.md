# Icon Redesign, Week Highlight Fade & Small-Screen Pass (Android `4.0.18+37` + Web Icons)

## 1. Branch, date and status
18 December 2026, uncommitted working-tree changes on branch `feat/icons-week-fade-small-screens` (from `main`). Release version: **`4.0.18+37`** (web stays `2.0.0`). Status: **Complete**. All checks below pass. The on-phone check of the new fade stopped at the A01's screen lock (see Follow-up).

## 2. Owner decisions (18 Dec 2026)
- **Icons:** Every icon in the new-habit and new-routine pickers, plus the archive icon, is redrawn in the bottom bar's style. Phone and web stay identical.
- **Week row:** The sliding highlight is replaced by a **fade swap**. The old day's highlight fades out in place, and the new day's fades in with a slight grow (about 180 ms). With reduce motion on, it swaps at once.
- **Test phones:** The **Samsung Galaxy A01** (`SM-A015F`, `R9PN108PDGJ`, 360×760 dp, 32-bit) **joins** the A15 (`RF8WC04AAZY`, still the main phone) as the small, slow test phone. This rule is recorded in `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/architecture/testing.md` and `mobile-gotchas.md`. This repo has no `docs/trackers/` folder, so this log is where the decisions are recorded.

## 3. What the app does now
- **New icons (phone and web):** All 81 habit icons, the routine-only `clock` and `archive` follow the bottom-bar style: chunky rounded shapes, a body that fills with a soft tint when done, and one accent piece that turns the accent colour. 54 icons were redrawn from scratch. The rest already used that style and were cleaned up. Journal, calendar and trash were kept, because they already are bar/UI icons. Both apps' icons are generated from one list. A new web test checks every habit and routine icon and archive against the phone shape by shape, and checks that each has an accent piece. The new icons show everywhere habits show: Today, Tiles, habit pages, Stats and the editors.
- **Week row:** Tapping a day no longer slides a pill across the row. The old highlight fades away where it is, and the new one fades in with a small grow (180 ms). Reduce motion swaps it instantly. Swiping between weeks is unchanged.
- **Small screens:** At 360 dp (the A01) every screen and both editors fit without clipping. On even narrower screens, compact habit tiles use a smaller icon (36 dp) below 380 dp, and put the name under the icon below 340 dp, so names no longer break mid-word. The week highlight shrinks to fit a narrow column. Nothing changes on wider phones.
- **Phone install script:** `tool/install_phone_build.ps1` reads the phone's chip and builds 32-bit for the A01 by itself.
- **Developer tools:** The icon sheet now starts with the bottom-bar icons as the style reference. `tool/screenshots_test.dart` has an A01-sized pass (Light and Liquid Glass: every tab, the month calendar, both editors).

## 4. What was checked
- `flutter analyze`: no issues. `flutter test -j 1`: **563** checks passed, 15 live-sync checks skipped. This includes the new `test/week_fade_test.dart`: the new day fades in where it is with nothing sliding, and reduce motion swaps at once.
- `tool/icons_test.dart`, `hp_foundation_test`, `hp_screens_test`: 114 passed. The icon sheet and the A01 screenshot pass rendered and were inspected.
- Web: `pnpm lint` clean, `pnpm test` **481** passed (52 files), and `pnpm build` OK. `scripts/test_web_e2e.py --built`: **213 PASS, 0 FAIL**, no console errors, and no leftover containers.
- **Samsung Galaxy A01 (`R9PN108PDGJ`):** Release `4.0.18+37` (32-bit `armeabi-v7a`, 21.3 MB, phone-test key) was installed over the existing copy, keeping its data. The installed version is 4.0.18. The temporary `svc power stayon` setting was restored to off. The A15 was not connected.

## 5. Owner actions
- Review and commit the working tree (never committed by the agent). Suggested: `feat(mobile,web): redesign habit icons, fade week highlight, fit small screens`.
- Build and upload Android **`4.0.18+37`**, signed with your upload key in `frontends/mobile/android/key.properties`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test
  flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- **Google Play release notes** (298 characters):
  ```
  <en-US>
  Fresh icons and smoother small screens:
  • Every habit and routine icon, and the archive icon, is redrawn to match the bottom bar.
  • Picking a day in the week row now fades the highlight in place instead of sliding.
  • Habit tiles and the week row fit better on small, narrow phones.
  </en-US>
  ```
- Unlock the A01 and tap a few days on Today to see the new fade. The agent doesn't have its PIN.

## 6. Scope
Android UI (icons, week row, compact tiles), web icons (`icons.tsx` plus its test), developer tools and docs. No server, sync, scoring or database change. Icon names are unchanged, so stored habits keep their icons.

## 7. Follow-up
- On-device viewing of the fade on the A01 stopped at its screen-lock PIN. The fade is covered by widget tests.
- The release build's logcat still shows `Reminders unavailable: PlatformException(invalid_icon … ic_stat_habit)`. This was already there before this work and is not touched here.
- The icon picker's fixed 6 columns can leave one icon alone on a row. That happens on every phone size, so it was left as it is.
- At 360 dp the bottom bar is tight around "Settings" (about 4–5 dp to spare), but nothing clips.
- The web icon picker's layout is unchanged; only its icons changed.

## 8. Files changed
- Android: `lib/ui/hp_icons.dart` (generated icons, offset support removed), `lib/ui/today_week_header.dart` (fade swap), `lib/ui/today_habit_grid.dart` (compact tiles below 380/340 dp), `test/week_fade_test.dart` (new), `tool/icon_sheet_test.dart`, `tool/screenshots_test.dart`, `tool/install_phone_build.ps1`, `pubspec.yaml` and `lib/core/version.dart` (`4.0.18+37`), `AGENTS.md`.
- Web: `src/lib/icons.tsx`, `src/lib/icons.test.tsx`.
- Docs: `AGENTS.md`, `docs/architecture/testing.md`, `mobile-gotchas.md`, `mobile-architecture.md`, `web-architecture.md`, `web-verification-and-gotchas.md`, `docs/product/behaviour.md`, and this log.
