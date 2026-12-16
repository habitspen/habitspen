# Instant bottom bar icon animations on tab swipes (Android 4.0.7)

## 1. Branch, date and status
16 December 2026. Android and documentation, working tree on `main` at `c2bfd20`. Not committed.

## 2. Owner decisions (16 Dec 2026)
- Fix the delay after swiping between pages before the bottom navigation bar icon's micro-animation plays, and keep timing crisp and consistent across all five bottom bar icons (`Today`, `Tiles`, `Journal`, `Stats`, `Settings`).

## 3. What the app does now
- **Zero-delay bottom bar icon animations on swipe:** As soon as you release a horizontal swipe that switches tabs, the destination tab lights up, plays its haptic tick, and triggers its icon micro-animation right away in lockstep with the sliding pill—matching tapping a tab—instead of waiting ~300–550 ms for the page spring's sub-pixel settle tail to finish.
- **Smooth chained swipes & edge safety:** Starting another swipe before the previous page has fully settled re-bases cleanly with zero jump so consecutive swipes stay instant and never get stuck. High-velocity swipes also clamp page and pill offsets to `[-1, 1]` so neither overshoots past the edge, and cancelling a short drag back to the starting tab never triggers a false icon animation.
- **Version:** **4.0.7+26**.

## 4. What was checked
- `dart format` run on `frontends/mobile/lib/ui/home_shell.dart` and `frontends/mobile/test/smooth_ui_test.dart`.
- `flutter analyze`: clean (0 issues).
- `flutter test`: **506 passed**, 15 live sync tests skipped, 0 failed.
  - Added tests in `frontends/mobile/test/smooth_ui_test.dart` verifying immediate micro-animation start on swipe release for all 5 tabs (`Today`, `Tiles`, `Journal`, `Stats`, `Settings`), clean completion without re-triggering on spring settle, no false triggers on cancelled short drags, and rapid chained swipes mid-settle.
- Built release APK (`4.0.7+26`) and installed on the connected **Samsung Galaxy A15** (`RF8WC04AAZY`) via `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY`, then launched `com.habitspen.app` and verified clean startup with zero runtime errors in `adb logcat`.

## 5. Owner actions
- Try the `4.0.7+26` build already installed on the Galaxy A15 by swiping across all 5 tabs (including quick flicks, slow drags, and rapid consecutive swipes).
- Commit the working tree changes, then build the signed `.aab` (for Google Play internal testing) and `.apk` (for direct install). Play release notes:

```
<en-US>
Swiping between the main tabs now triggers each bottom navigation bar icon's animation and haptic feedback right away with no pause after the page settles. Rapid consecutive swipes between tabs also glide smoothly without interruption.
</en-US>
```

## 6. Scope
Android app (`HomeShell` tab swipe & bottom navigation bar timing) and documentation only. No scoring, database schema, sync, backend, or web changes.

## 7. Follow-up
- None.

## 8. Files changed
- `frontends/mobile/lib/ui/home_shell.dart`
- `frontends/mobile/test/smooth_ui_test.dart`
- `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/core/version.dart`
- `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/architecture/mobile-architecture.md`
- `docs/logs/work/2026-12/2026-12-16-tab-swipe-icon-timing.md` (new)
