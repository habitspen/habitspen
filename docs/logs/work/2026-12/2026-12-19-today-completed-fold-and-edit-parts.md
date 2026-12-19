# Today Polish: Completed Fold & Edit Layout Parts (Android `4.0.22+41` + web)

## 1. Branch, date and status
Branch: `fix/today-polish` (from `main` after `55b1669`), 19 December 2026. Step 1 of the approved [today-polish-and-groups](../../../plans/today-polish-and-groups/README.md) plan (`G1`–`G4`, plus the web's light-grey selected date from `G27`). Release version: **`4.0.22+41`** (Android); the web ships on push. Status: **Complete**, see section 4.

## 2. Owner decisions (19 Dec 2026)
All agreed in the design session and approved with *"Approved, committed the docs, start step 1"*:
- **G2:** no Incomplete heading, badge, divider or spacing; the Completed heading keeps its words but loses its count, and gets the Archived fold's arrow at the right end (down when open, right when folded). Tapping the heading folds or opens the done habits; the choice is remembered on that phone or browser and starts open. About 12 more points above *Write about today*.
- **G3:** Edit layout keeps not-done and done habits apart: a drag or a ‹ › move stays inside its own part and stops at its edge. Ticking stays off while editing.
- **G4:** the web gets the same, plus the 19 Dec Android-only Today changes it lacked: centred empty states with no grey box, a centred *Write about today · N* pill, and a floating **Done** pill in place of the **+** while editing. (Today on the web never had an Archive button.)
- **G27 (web part):** the selected date is light grey with black numbers in the Light theme, as on Android.

## 3. What the app does now
- **Today, both apps:** habits not done yet start right under the *Habits* title, with no heading. Done habits sit under **Completed** (no number) with an arrow at the right end; tapping the row folds them away with a short slide and fade, and opening them brings them back. The phone remembers this in its own settings (kept across sign-out); the browser remembers it in its own storage. Future days still show one list with no heading.
- **Edit layout, both apps:** the two parts stay where they were, with the Completed heading between them, so entering Edit layout moves nothing. A dragged tile only swaps with tiles of its own part; past the top or bottom of its part it goes first or last and the lifted tile stops about 16 points past the edge. The ‹ › move buttons and arrow keys only reach neighbours in the same part. If Completed is folded, its tiles stay hidden while editing.
- **Android:** the title row is now as tall as the Edit layout button (48), so hiding that button while editing no longer moves the tiles up 8 points. *Write about today* sits 36 points below the tiles (was 24).
- **Web:**
  - Edit layout: the top **Edit layout** button hides in place and the *Drag to reorder* hint line is gone (as on Android), so nothing above the tiles moves. The **+** turns into a floating **Done** (same spot, check mark in the accent colour), the keyboard focus moves to Done, and Done or Escape ends Edit layout and puts the focus back on **Edit layout**. Each tile's label still tells screen readers how to move it.
  - Write pill and empty states: a populated day ends with a centred *Write about today · 2* pill, the old dashed row is gone. An empty day shows one quiet line (*Rest day — nothing scheduled* or *No habits yet — add your first habit*) above **Create habit** and the Write pill, with no grey box. The Journal's empty state is boxless too: *Your journal is empty* with **New entry**, or *No matches* with **Clear filters**.
  - Selected date: light grey (`--seld`/`--seldi` tokens) in Light, reversed as before in Dark, Black and Liquid Glass.
- Nothing changed on the server, in syncing, in backups or in scoring.

## 4. What was checked
- `flutter analyze`: no issues. `flutter test -j 1`: **579 passed**, 15 live-sync skipped, 0 failed. New `test/today_parts_test.dart` (6 tests): no Incomplete heading, count-free Completed heading between the parts, Write pill ≥ 36 below the grid, fold/open saved and restored, entering Edit layout moves nothing (heading and tiles within 1 point), drags clamp to their part and reorder only within it, and accessible move actions stay inside the part. Two old-design tests in `smooth_ui_test.dart` updated.
- Web: `pnpm lint` clean, `tsc` clean, `pnpm test` **482 passed** (one new test for folding and remembering Completed; the split, Edit layout, Write pill and empty-state tests updated for the parts, the floating Done, no hint line and part-bound moves), `pnpm build` succeeded.
- Web E2E (`scripts/test_web_e2e.py --built`): **215 passed**, no console errors. Two new checks: *"Edit layout: a floating Done replaces the + and the parts stay apart"* and *"Completed (no count) folds away from its heading and opens again"*, with screenshots `03b-today-edit-layout.png` and `03c-today-completed-folded.png` (inspected), plus `10-today-phone.png` and `22-today-desktop.png` (light-grey selected date, centred Write pill). The hint line was removed after this run; unit tests, lint and the build were run again afterwards.
- Android screenshots (`flutter test tool/screenshots_test.dart`): **21 passed** after fixing two stale steps (below); inspected `20-today-habits-light.png`, `20-today-edit-layout-light.png`, `20-today-edit-layout-glass.png` and `60-screens-a01-light-1.png` (A01 size): no Incomplete heading, count-free Completed with its arrow, done tiles kept under Completed in Edit layout with the floating Done, *Write about today · 1* centred.
- Stale test steps fixed: `tool/screenshots_test.dart` (two places) and `integration_test/walkthrough_test.dart` still left Edit layout by tapping the top Edit layout button, which has been hidden while editing since `4.0.21`; they now tap the floating Done (`hp-edit-layout-done`).
- Phone: release build `4.0.22+41` (32-bit, phone-test key) built and installed on the Samsung Galaxy A01 (`R9PN108PDGJ`) with `tool/install_phone_build.ps1`; it launched cleanly and the phone reports `versionName=4.0.22`, `versionCode=41`. Its copy has no habits, so the screen showed the centred empty state (*Create habit* + *Write about today*). No phone settings were changed. `test/version_test.dart` passes.

## 5. Owner actions
- Commit, merge and clean up (never run by the agent; no push):
  ```powershell
  git add -A
  git commit -m "fix(mobile,web): fold completed habits and keep edit layout parts apart"
  git switch main
  git merge --no-edit fix/today-polish
  git branch -d fix/today-polish
  ```
- Build Android **`4.0.22+41`**, signed with the upload key in `frontends/mobile/android/key.properties`:
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- Google Play release notes:
  ```
  <en-US>
  A tidier Today screen:
  • Habits you still have to do start right under the title, with no extra heading.
  • Done habits sit under a Completed heading. Tap it to fold them away; the app remembers.
  • Edit layout keeps done and not-done habits apart, so dragging never mixes them.
  • A little more room above Write about today.
  </en-US>
  ```

## 6. Scope
Android Today (`today_habit_grid.dart`, `today_screen.dart`, one phone setting in `app_controller.dart`), web Today and Journal (`habit-grid.tsx`, `today-screen.tsx`, `journal-screen.tsx`, `today.css`, `app.css`, `globals.css`), tests and docs. No server, sync, backup, database or scoring change; the web version stays `2.0.0`.

## 7. Follow-up
- Step 2 (Groups, `G5`–`G27`) on its own branch `feat/groups`, as planned.
- Try folding Completed and dragging in Edit layout on the A01 (`4.0.22+41` installed).

## 8. Files changed
- Android: `frontends/mobile/lib/ui/today_habit_grid.dart`, `lib/ui/today_screen.dart`, `lib/app_controller.dart`, `pubspec.yaml` and `lib/core/version.dart` (`4.0.22+41`), `test/today_parts_test.dart` (new), `test/smooth_ui_test.dart`, `tool/screenshots_test.dart`, `integration_test/walkthrough_test.dart`.
- Web: `frontends/browser/src/components/today/habit-grid.tsx`, `today-screen.tsx`, `today-screen.test.tsx`, `src/components/journal/journal-screen.tsx`, `src/app/today.css`, `app.css`, `globals.css`, `e2e/web.mjs` (2 new checks), `AGENTS.md`.
- Docs: `AGENTS.md` (version and test counts), `frontends/mobile/AGENTS.md`, `docs/architecture/testing.md` and `docs/architecture/web-verification-and-gotchas.md` (test counts), `docs/product/behaviour.md`, `docs/product/app-overview-for-agents.md`, `docs/architecture/web-architecture.md`, `docs/architecture/mobile-architecture.md`, `docs/trackers/decisions-ui-and-product.md` (`G1`–`G4` Done), `docs/plans/today-polish-and-groups/README.md`, `docs/plans/README.md`, and this log.
