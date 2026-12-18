# Bottom Bar Tap Reliability, Smooth Editor Reveals & Today Section Transitions (Android `4.0.16+35` + Web Parity)

## 1. Branch, date and status
18 December 2026, uncommitted working tree changes on `main` (from `cdd4de3`). Release version: **`4.0.16+35`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Android app, Web app parity, and docs updated; backend, SQLite schema, sync protocol, and scoring rules are unchanged.

## 2. Owner decisions (18 Dec 2026)
- **Bottom navigation bar tap reliability & zero bleed-through:** Tapping anywhere on the bottom navigation bar (including directly on the tab labels and bottom edge) must reliably switch tabs with the page slide, and no tap on or around the bottom bar may ever bleed through to habit tiles underneath.
- **Smooth lightweight hide-to-reveal on editors & detail:** Replace the blank-bordered-box-then-sudden-pop deferral on the Habit editor, Routine editor, and Habit Detail screen with a subtle, GPU-lightweight hide-to-reveal animation (no jitter, low frame-time cost).
- **Smooth Today Incomplete ↔ Completed transitions & strict order preservation:** Completing or uncompleting a habit tile on Today must play a smooth hide-and-reveal while neighbouring tiles glide into place, and untapping a completed habit must always restore it to its exact original index (never appending it to the bottom).
- **Web parity & real-phone video verification:** Mirror the mobile-web bottom bar label padding and Today Incomplete ↔ Completed smooth transitions + order preservation on the web app, and verify all Android flows via live video recording on the connected Samsung Galaxy A15 (`RF8WC04AAZY`).

## 3. What the app does now
- **Bottom navigation bar (`frontends/mobile/lib/ui/home_shell.dart`, `frontends/browser/src/app/app.css`):**
  - `HpBottomBar` wraps the entire bottom dock zone in an opaque `Listener` hit shield (`hp-bottom-bar-hit-shield`) so no tap, press, or drag on the bar, its borders, or its outer margins can ever reach tiles behind it.
  - All bar padding (`10 dp` top, `9 dp` bottom + `12 dp` floating skirt, `5 dp` outer edges) now lives inside each `_NavButton`'s opaque `GestureDetector` while keeping the visual bar and `52×30` pill alignment 100% pixel-identical. Tapping any tab label or bottom edge effortlessly slides to that tab.
  - Mobile web (`.hp-bnav` / `.hp-bnav__tab`) moves vertical `9px 0 8px` padding directly onto each tab link for matching full-height tap targets.
- **Lightweight GPU hide-to-reveal for editors & Habit Detail (`hp_form_parts.dart`, `habit_form_screen.dart`, `collection_sheet.dart`, `habit_detail_screen.dart`):**
  - Added `HpRevealIn`: pure-GPU `FadeTransition` (`0 → 1`) + `10 dp` upward glide over `220 ms` (`Curves.easeOutCubic`) on a `RepaintBoundary` that short-circuits directly to its child once settled (zero scrolling overhead; `120 ms` fade-only under Reduce motion; instant under OS Remove animations).
  - Replaced stark bordered `HpDeferredFormPlaceholder` / `_DeferredDetailPlaceholder` boxes with clean transparent spacers during Frame 1, and triggered deferred section mounting earlier as the sheet/route decelerates (`anim.value >= 0.55` on editors, `>= 0.72` on Habit Detail) so controls glide smoothly into view with zero blank-card stare or sudden pop.
- **Today Incomplete ↔ Completed smooth hide-and-reveal & order preservation (`today_habit_grid.dart`, `frontends/browser/src/components/today/habit-grid.tsx`):**
  - Added a `300 ms` GPU-composited transition for both `Incomplete → Completed` and `Completed → Incomplete` transfers: an isolated non-interactive exiting ghost fades and scales out (`160 ms`), staying tiles glide smoothly into their new slots via **same-frame FLIP offsets** inside `_RenderMasonry` (zero 1-frame snap, zero child repaints, zero mid-animation child relayouts), section heights glide in lockstep (`_AnimatedSectionHeight`, including `0 ↔ 1` section reveal/collapse), and the transferred tile gently reveals (`opacity 0 → 1`, subtle `±8 dp` directional glide) at its exact canonical slot.
  - Rapid consecutive taps interrupt cleanly from current visual rects/heights without snapping or stuck ghosts; Reduce motion uses a calm `120 ms` fade-only; canonical habit order (`position, name`) is strictly preserved so untapping habit #1 always returns it to index 1 at the top.
  - Web `HabitGrid` mirrors the same GPU FLIP neighbor glide + directional reveal via Web Animations API while preserving canonical order.

## 4. What was checked
- **Android formatting & static analysis:** `dart format` on all 7 changed Dart files; `flutter analyze` → **0 issues**.
- **Android automated tests (`flutter test -j 1`):** **267 passed, 0 failed** across `smooth_ui_test.dart` (38 tests, incl. 3 new tests for bottom bar label/edge/bleed-through, transparent placeholders + reveal, and Incomplete ↔ Completed animation + exact order restoration + rapid taps), `today_polish_test.dart`, `today_view_test.dart`, `version_test.dart`, `scoring_cases_test.dart`, `hp_screens_test.dart`, `hp_foundation_test.dart`, `smoothness_test.dart`, and `tiles_editors_detail_test.dart`.
- **Web checks (`frontends/browser/`):** `pnpm dlx prettier@3 --write`, `pnpm lint` (**0 errors, 0 warnings**), `pnpm exec vitest run --maxWorkers=2` (**480 passed, 0 failed** across 52 test files, incl. new canonical order restoration test in `today-screen.test.tsx`), `pnpm build` (**succeeded**, 38/38 routes, TypeScript clean).
- **Real Samsung Galaxy A15 (`RF8WC04AAZY`, release build `4.0.16+35`, Liquid Glass, 38 active habits):**
  - Installed via `tool/install_phone_build.ps1 -Serial RF8WC04AAZY` (`23.4 MB` arm64 release APK).
  - Recorded 4 live `adb screenrecord` videos and visually inspected `ffmpeg` contact sheets: (1) bottom bar margin taps over `Drink water`/`Meditate` (zero bleed-through) + direct label taps (`Tiles`, `Journal`, `Stats`, `Settings`, `Today`) + bottom-edge skirt taps (`y=2165`) switching tabs cleanly; (2) Today `Incomplete` ↔ `Completed` mid-animation ghost hide + neighbour glide + `Morning run` restored to top index; (3) `HabitDetailScreen` and `Edit routine` smooth reveal with zero blank bordered boxes; (4) `Edit habit` (`Drink water`) clean open & close.
  - `adb logcat -d -s flutter:E AndroidRuntime:E`: **0 errors**. Restored phone settings (`stayon false`, Today tab restored) with `4.0.16+35` installed.

## 5. Owner actions
- Review and commit the working tree changes on `main` (never committed by the agent).
- Build and upload Android **`4.0.16+35`** (signed with your upload key in `frontends/mobile/android/key.properties`):
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play internal testing)
  flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```
- **Google Play release notes** (396 characters):
  ```
  <en-US>
  Smoother taps and transitions on Today and editors:
  • Tapping any bottom bar label or bottom edge now switches tabs effortlessly, with zero accidental taps bleeding through to tiles behind the bar.
  • Habit details, Habit editors, and Routine editors now glide in with a light hide-to-reveal animation instead of popping in from blank boxes.
  • Completing or uncompleting a habit on Today now smoothly hides, glides neighbours into place, and restores untapped habits to their exact original position.
  </en-US>
  ```

## 6. Scope
Android app (`frontends/mobile/`), Web app parity (`frontends/browser/`), and documentation only. Zero changes to `backend/`, SQLite schema, sync protocol (`>= 4.0.0` Android / `>= 2.0.0` Web), or scoring rules (`scoring.py`, `scoring.dart`, `habits.ts`).

## 7. Follow-up
- None blocking `4.0.16+35`; consider `/cleanup` (milestone) to tidy local caches if desired.

## 8. Files changed
- **Android app:**
  - `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/core/version.dart` (`4.0.16+35`)
  - `frontends/mobile/lib/ui/home_shell.dart`
  - `frontends/mobile/lib/ui/hp_form_parts.dart`
  - `frontends/mobile/lib/ui/habit_form_screen.dart`
  - `frontends/mobile/lib/ui/collection_sheet.dart`
  - `frontends/mobile/lib/ui/habit_detail_screen.dart`
  - `frontends/mobile/lib/ui/today_habit_grid.dart`
  - `frontends/mobile/test/smooth_ui_test.dart`
- **Web app:**
  - `frontends/browser/src/app/app.css`
  - `frontends/browser/src/components/today/habit-grid.tsx`
  - `frontends/browser/src/components/today/today-screen.test.tsx`
  - `frontends/browser/src/lib/hp-days.test.ts`
- **Docs:**
  - `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/logs/work/2026-12/2026-12-18-bottom-bar-editor-reveal-today-transitions.md`
