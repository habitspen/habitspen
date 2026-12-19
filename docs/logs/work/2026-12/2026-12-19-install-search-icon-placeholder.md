# Direct Install Fix, Lighter Placeholders, Terms Spacing, Journal Keyboard & Habit Icon Row (Android `4.0.20+39` + Web Parity)

## 1. Branch, date and status
19 December 2026, uncommitted working tree on branch `fix/install-search-icon-placeholder` (branched from `main`). Release version: **`4.0.20+39`** (`frontends/mobile/pubspec.yaml` and `frontends/mobile/lib/core/version.dart`). Status: **Complete** — verified across Android unit/widget tests, visual screenshots, Web lint/tests/build, and live 32-bit direct install + launch on the connected Samsung Galaxy A01 (`R9PN108PDGJ`).

## 2. Owner decisions (19 Dec 2026)
- **Login/sign-up motion blur:** Keep as-is (do not reduce).
- **Lighter placeholder text:** Soften placeholder text across all text fields on both Android and Web to clearly light hint tones (`~3.1:1–3.7:1`, `≥ 3.0:1`, visibly softer than `--mute` while field labels stay `≥ 4.5:1`).
- **Sign-up Terms & Privacy Policy spacing:** Narrow the oversized vertical gap between wrapped lines of `"By signing up you agree to the Terms and Privacy Policy."`.
- **Journal search keyboard:** Tapping the search button opens the search bar with the cursor focused inside it and keeps the soft keyboard open (fixing the sudden open-and-close).
- **Habit editor icon row glitch:** Eliminate the chip-row jump/reset, margin-clipping pop during fade-in, and group-switch flicker when creating or editing a habit.
- **PowerShell direct-install tool:** Identify why the direct-installed APK crashed on opening (while Play Store worked) and harden `install_phone_build.ps1` + Gradle packaging against all common failure modes.

## 3. What the app does now
- **Direct-install build & launch reliability (`frontends/mobile/android/app/build.gradle.kts`, `frontends/mobile/tool/install_phone_build.ps1`):**
  - Root cause of the launch crash: `install_phone_build.ps1` ran `adb shell getprop ro.product.cpu.abi` without starting `adb` first or checking exit codes, so first-run daemon startup lines (or `adb` errors) caused it to silently fall back to `android-arm64`. Because a transitive JNI plugin (`libdartjni.so`) still bundled `lib/armeabi-v7a/libdartjni.so` inside the 64-bit APK, Android installed it onto 32-bit phones (such as the Galaxy A01) and crashed immediately on opening (`libflutter.so` missing for `armeabi-v7a`).
  - `build.gradle.kts` now excludes non-target ABI `.so` files when Flutter passes a targeted `-Ptarget-platform` (leaving universal `.aab` and plain universal `.apk` builds unchanged) and accepts Gradle injected signing (`android.injected.signing.*`) in `preReleaseBuild`.
  - `install_phone_build.ps1` now verifies `adb`/`flutter`, starts `adb start-server` first, validates connected/authorized devices upfront, strictly maps `ro.product.cpu.abi`, creates `%USERPROFILE%\.android` before `keytool`, verifies the built APK ZIP contains `lib/<abi>/{libflutter.so,libapp.so,libsqlite3.so}` with zero stray ABIs, reports exact plain-English fixes for Play Store signature clashes / downgrades / Samsung Auto Blocker, and launches the app to verify it stays running cleanly.
- **Lighter placeholder text (`frontends/mobile/lib/ui/hp_theme.dart`, `frontends/browser/src/app/globals.css`):**
  - Updated placeholder colour identically on Android and Web across all 4 themes: Light `#888A98`, Dark `#6F6F7D`, Black `#6B6B78`, and Liquid Glass `#787886` (`3.1:1–3.7:1` on cards, clearly softer than `--mute` labels).
- **Tighter Sign-up Terms & Privacy Policy spacing (`frontends/mobile/lib/ui/login_screen.dart`):**
  - Replaced `minTap: 48` on the inline `Terms` and `Privacy Policy` links inside the wrapping sentence with `HpHitSlop` and natural `1.4` line height (`runSpacing: 2`), eliminating the `~30 dp` blank gap between wrapped lines while preserving easy tapping.
- **Journal search keyboard stays open (`frontends/mobile/lib/ui/journal_screen.dart`):**
  - `_JournalSearchReveal` now keeps an identical widget tree structure across `0.0..1.0` instead of swapping to a bare `child` at `0.999`. Flutter no longer unmounts and recreates the `TextField` 240 ms after tapping Search, so focus stays locked in the search bar and the keyboard opens once and stays open.
- **Glitch-free Habit editor icon row (`frontends/mobile/lib/ui/hp_form_parts.dart`, `habit_form_screen.dart`, `collection_sheet.dart`, `habit_detail_screen.dart`):**
  - `HpRevealIn` now preserves a single stable widget tree across `0.0..1.0` (and editors no longer strip `HpRevealIn` on `_revealCtrl.isCompleted`), so `HpIconPicker` is never disposed and re-initialized when the sheet finishes opening.
  - `HpIconPicker` now accepts `horizontalPadding` so its group chip row scrolls full-bleed inside its own bounded `SingleChildScrollView` (`Clip.hardEdge`), eliminating the 18 dp margin-clipping pop during fade-in.
  - Replaced the single moving `GlobalKey` on the active chip with stable per-group keys and a `ScrollController` that smoothly scrolls tapped groups into view with zero reparenting flicker.

## 4. What was checked
- **Android formatting & analysis:** `dart format` on all 12 changed Dart files; `flutter analyze` → **0 issues**.
- **Android automated tests:** `flutter test -j 1` → **571 passed, 0 failed** (15 live-sync skipped), including new regression tests in `journal_screen_test.dart`, `smooth_ui_test.dart`, `app_test.dart`, and `hp_foundation_test.dart`.
- **Android visual screenshots:** `flutter test tool/screenshots_test.dart` → **21/21 passed**; visually inspected `14-signup.png`, `23-login-dark.png`, `23-login-glass.png`, `21-editor-habit-light.png`, and `61-new-habit-a01-light-1.png`.
- **Real 32-bit phone verification (Samsung Galaxy A01, `R9PN108PDGJ`):**
  - Ran `powershell -ExecutionPolicy Bypass -File frontends\mobile\tool\install_phone_build.ps1 -Serial R9PN108PDGJ`.
  - Built `4.0.20+39` (`armeabi-v7a`, `21.1 MB`), verified APK ZIP contains exclusively `lib/armeabi-v7a/{libapp.so,libdartjni.so,libflutter.so,libsqlite3.so}`, verified `apksigner` DN is `CN=Habits Pen phone test build`, installed cleanly, and launched with zero crashes (`PID 19361`).
- **Web parity checks (`frontends/browser/`):** `pnpm dlx prettier@3 --write`, `pnpm lint` (**0 errors, 0 warnings**), `pnpm test` (**52/52 files, 481/481 tests passed**), `pnpm build` (**succeeded**, 38/38 routes, TypeScript clean).
- **Google Play release notes** (451 characters):
  ```
  <en-US>
  Smoother typing, search, and habit editing:
  • Fixed the Journal search keyboard suddenly closing right after tapping the search button; the search bar now opens focused and ready to type.
  • Fixed a jump and clipping glitch on the icon category row when creating or editing a habit.
  • Lightened placeholder text across all themes so hints clearly stand apart from typed text.
  • Tightened the line spacing on the Sign up Terms and Privacy Policy notice.
  </en-US>
  ```

## 5. Owner actions
- Commit, merge, and delete the branch (never run by the agent; do not push until ready to deploy):
  ```powershell
  git add -A
  git commit -m "fix(mobile,web): fix direct install, search keyboard, icon row, hints"
  git switch main
  git merge --no-edit fix/install-search-icon-placeholder
  git branch -d fix/install-search-icon-placeholder
  ```
- Build signed Android **`4.0.20+39`** artifacts for Google Play internal testing (`.aab`) and direct install (`.apk`):
  ```powershell
  cd frontends\mobile
  flutter analyze
  flutter test -j 1
  flutter build appbundle --release   # -> build\app\outputs\bundle\release\app-release.aab (Google Play)
  flutter build apk --release         # -> build\app\outputs\flutter-apk\app-release.apk (direct install)
  ```

## 6. Scope
Android app (`frontends/mobile/`), Web placeholder tokens & contrast test (`frontends/browser/`), and docs only. Zero changes to `backend/`, SQLite schema, sync protocol, or scoring rules.

## 7. Follow-up
- None blocking `4.0.20+39`. When switching a phone between Google Play and `install_phone_build.ps1`, sync/back up first and uninstall the previous copy before installing the other signature.

## 8. Files changed
- **Android app & build/install:**
  - `frontends/mobile/pubspec.yaml`, `frontends/mobile/lib/core/version.dart` (`4.0.20+39`)
  - `frontends/mobile/android/app/build.gradle.kts`
  - `frontends/mobile/tool/install_phone_build.ps1`
  - `frontends/mobile/lib/ui/hp_theme.dart`
  - `frontends/mobile/lib/ui/login_screen.dart`
  - `frontends/mobile/lib/ui/journal_screen.dart`
  - `frontends/mobile/lib/ui/hp_form_parts.dart`
  - `frontends/mobile/lib/ui/habit_form_screen.dart`
  - `frontends/mobile/lib/ui/collection_sheet.dart`
  - `frontends/mobile/lib/ui/habit_detail_screen.dart`
  - `frontends/mobile/test/journal_screen_test.dart`
  - `frontends/mobile/test/smooth_ui_test.dart`
  - `frontends/mobile/test/app_test.dart`
  - `frontends/mobile/test/hp_foundation_test.dart`
- **Web app:**
  - `frontends/browser/src/app/globals.css`
  - `frontends/browser/src/lib/hp-days.test.ts`
- **Docs:**
  - `AGENTS.md`, `frontends/mobile/AGENTS.md`, `docs/logs/work/2026-12/2026-12-19-install-search-icon-placeholder.md` (new)
