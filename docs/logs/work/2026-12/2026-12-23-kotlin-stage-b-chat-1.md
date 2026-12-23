# Kotlin rebuild: Stage B, Chat 1 — colours, icons, controls, and app frame (B1–B3)

## 1. Branch, date and status

Branch `feat/kotlin-b1-look-and-frame`, 23 December 2026. **Done** — Stage B, part BUILD, Chat 1 (slices B1, B2, B3).

- **Prerequisite:** Confirmed today's Flutter app (`com.habitspen.app`, `4.1.0+42`) installed and launching cleanly on both Galaxy A15 (`RF8WC04AAZY`) and Galaxy A01 (`R9PN108PDGJ`).
- **Slice B1 · Colours, type, motion:** Done and green (strict `./gradlew check` + Galaxy A15 check).
- **Slice B2 · Icons and controls:** Done and green (strict `./gradlew check`, 15 Roborazzi screenshots visually inspected, Galaxy A15 check).
- **Slice B3 · The frame:** Done and green (strict `./gradlew check`, 7 `:app` Roborazzi screenshots visually inspected, verified on both Galaxy A15 and Galaxy A01 with 60 Hz display check, `gfxinfo` measurements, and side-by-side Flutter comparisons).

## 2. Owner decisions

- Follows `docs/plans/kotlin-android-rebuild/stage-b.md` (slices B1–B3), `02-system-architecture.md`, `02b-coding-standards-and-slop-ban.md`, `ADR 0005`, K10 (only what Flutter `4.1.0+42` does), and K11 (start fresh).
- Updated `ModuleRules` and `02-system-architecture.md §4` so `:core:testing-android` may depend on `:core:model` (needed for `ThemeId` / `AccentId` in `ScreenshotRule`).

## 3. What the app does now

### Slice B1 · Colours, type, motion
- Added `:core:designsystem` with all 4 themes (Light *Grey mist*, Dark *Graphite*, Black *OLED*, Liquid Glass), all 4 accents (Orange, Blue, Green, Magenta), 9 habit palette colours + dark tones + 5 mood colours, bundled Outfit and Urbanist fonts (`HpFonts`, `HpType`, `HpPageTitle`, `HpTabHeader`), spacing/radii/shadows (`HpSpace`, `HpRadii`, `HpShadows`, `Modifier.hpTopHighlight`, `hpSurface`, `hpRaised`), cached Liquid Glass ambient backdrop (`HpGlassBackdropCache`, `HpBackdrop`), 12 motion curves (`HpEasing`), three-level motion policy (`MotionLevel.FULL` / `FADES` / `NONE`, live `TRANSITION_ANIMATION_SCALE` observer, `HpMotion`), and haptics (`HpHaptics`, `HapticTick`).
- Added `:core:testing-android` (`ScreenshotRule`, `CompositionProbe`, `sampleSnapshot`), offline locked Robolectric runtime (`16-robolectric-13921718-2-i7`), Roborazzi screenshot gate wired into `check`, Compose stability gate G6 (`checkComposeStability`), and custom Lint rules HP02 (`HpColorLiteral`), HP03 (`HpHardcodedText`), and HP10 rows (animation specs, haptics, `HabitStore` in composables).

### Slice B2 · Icons and controls
- Added `frontends/android/tool/icons_from_flutter.py` generating `HpIconName`, `HpHabitIcons` (81 habit icons), `HpUiIcons` (63 bar/routine/UI icons), and 14 vector data files under `:core:designsystem/icons/data/` directly from `hp_icons.dart` and `shared/habit-icons.json`.
- Added `HpIcon` (process-wide `PathParser` cache, `drawBehind`, 1.8 stroke, round caps/joins, active roles `.f`/`.o`/`.os`/`.ko`, `drawProgress` path reveal, bottom-bar motion transforms), `automaticHabitIcon`, `resolveHabitIcon`, `resolveRoutineIconName`, `HpBrandMark`, `HpBrandLockup`, `HpEyeIcon`, and `HpCrownIcon`.
- Built every control of `stage-b.md §5`: `Modifier.hpPress`, `HpSurfaceButton`, `HpRaisedButton`, `HpPillButton`, `HpCircleButton`, `HpScoreRing`, `HpTickCircle`, `HpRollingNumber`, `HpCountUp`, `HpSwitch`, `HpSegmented` (with S1 swipe `position: () -> Float`), `HpWeightBars`, `HpDaysPicker`, `HpTimeStepper` (±15 min + exact-minute picker + 12/24h detection), `HpColorSwatches` (5+4), `HpIconPicker` (6 columns, IconSet chips, 1.5 s long-press bubble), `HpFormSection`, `HpFieldHeader`, `HpFieldValue`, `HpMoreOptions`, `HpNameInput` (using `clampTypedText` moved to `:core:model`), `HpFoldHeading`, `HpSheet` (guarded swipe, scrim, predictive back, IME insets), `HpEditorHeader`, `HpConfirmCard`, `HpDiscardCard`, `HpToastHost`, `HpSlidePager`, and `HpSlideLabel`.

### Slice B3 · The frame
- Added `:core:data` `DeviceSettings` (`store.settings.set(...)`) behind `WriteGate` covering all 7 per-device `meta` settings (`Theme`, `Accent`, `Celebrations`, `ReduceMotion`, `Haptics`, `TodayCompletedFolded`, `GroupFolded` for Today/Tiles with sorted JSON encoding and no-op revision preservation).
- Extended Lint HP10 to forbid `DeviceSettings`, `HabitWrites`, `RoutineWrites`, and `GroupWrites` inside `@Composable`s and restrict window/display APIs (`FLAG_SECURE`, `preferredDisplayModeId`, `preferredRefreshRate`, `setFrameRate`, `setFlags`, `addFlags`, `clearFlags`) to `:app`.
- Wired Navigation 3 (`1.2.1`) + `kotlin-serialization` with `HomeKey`, explicit `appNavSerializersModule`, `SheetSceneStrategy`, and `AppViewModel` + `AppRoot` + `MainActivity` (edge-to-edge system bar contrast, `SteadyRefreshRate` steady 60 Hz, cold-start-only `HpLaunchIntro`, on-demand `ThemeCrossDissolve`, root `HpToastHost`).
- Built `HomeShell` and the floating frosted 5-tab `HpBottomBar` (`Today · Tiles · Journal · Stats · Settings`) with raised sliding indicator pill, per-tab icon animations, 1:1 finger-following swipe across tabs with edge give, lazy first-visit tab composition (`SaveableStateHolder`), Back-to-Today handling, `notyet` placeholders, Settings "For testing" card (C21), polished `CannotOpenScreen`, and removed the temporary B2 showcase.

## 4. What was checked

- **Full strict Gradle gate:** `.\gradlew.bat check --console=plain` (319 tasks) and post-fix `:app:check` (165 tasks) passed with 0 warnings, 0 Lint/detekt issues, strict dependency locks, SHA-256 checksum verification, Compose stability gate G6, Kover floors, and configuration cache stored.
- **Automated tests (412 total across 9 modules, up from 348 in Stage A):** `:app` (24), `:core:data` (47), `:core:database` (40), `:core:designsystem` (37), `:core:domain` (179), `:core:model` (34), `:core:testing` (3), `:tooling:lint-rules` (27), `build-logic:convention` (21).
- **Roborazzi screenshots (22 golden PNGs, all visually inspected):** 15 in `:core:designsystem` + 7 in `:app` (`b3_home_shell_{light,dark,black,glass,light_2x}.png`, `b3_settings_testing_light.png`, `b3_cannot_open_light.png`). Visual inspection caught and fixed the floating bar surface/pill tokens (matching Flutter's `surface`/`sheetBackground` + raised pill + `onSurfaceStrong`/`offSurface`) and 2×-text clipping on the temporary trial row and Settings tab label.
- **Galaxy A15 (`RF8WC04AAZY`, `arm64-v8a`, 90 Hz screen):**
  - Installed `preview` build (`5.0.0`) via `install_phone_build.ps1`.
  - **Steady 60 Hz verified** after fixing Samsung One UI `supportedModes` filtering (`preferredDisplayModeId = 0`, `preferredRefreshRate = 60.0`): `dumpsys display` reports `mActiveModeId=2`, `mActiveRenderFrameRate=60.0`, `mDisplayModeSpecs` `(60.0 60.0)`; `dumpsys SurfaceFlinger` reports `activeMode={id=1, vsyncRate=60.00 Hz}` and `renderRate=60.00 Hz`.
  - **Frame jank (`dumpsys gfxinfo com.habitspen.app.next`)** after 10 tab switches: `Total frames rendered: 732`, `Janky frames: 1 (0.14%)`, `50th: 12ms`, `90th: 21ms`, `95th: 22ms`, `99th: 32ms` (well under the 5% target; 10 mixed taps+swipes: `838` frames, `Janky frames: 1 (0.12%)`).
  - Exercised cold-start launch intro, 5 tabs (tap + swipe), Light/Dark/Black/Glass theme cross-dissolve, accent swatches, toggles, and "Load sample data" toast; left clean Light + Orange state.
- **Galaxy A01 (`R9PN108PDGJ`, `armeabi-v7a`, 360×760 dp):**
  - Installed 32-bit `preview` build (`5.0.0`) via `install_phone_build.ps1` and launched cleanly (`PID 16264`).
  - **Idle check:** `0` frames rendered over 3 s (zero ambient redraws).
  - **Frame jank (`dumpsys gfxinfo`):** Single tab switch `39` frames, `1 (2.56%)` janky, `50th: 18ms`, `90th: 20ms`, `99th: 30ms`. Rapid 10 back-to-back tab taps: `404` frames, `112 (27.72%)` janky (`Slow issue draw commands: 97`), `50th: 18ms`, `90th: 28ms`, `99th: 36ms` (after removing idle `GraphicsLayer` recording from `ThemeCrossDissolve`, which had caused 77.65% jank on A01). Worth keeping an eye on A01's draw-command cost during Stage F speed tuning.
- **Side-by-side comparison PNGs (uncommitted in `frontends/android/build/compare/`, Flutter left / Kotlin right, all visually inspected):** `compare-a15-home-light.png`, `compare-a15-settings-light.png`, `compare-a01-home-light.png`, plus A15 Dark, Glass, and Toast captures.
- **Not run (out of scope for Kotlin-only changes):** Backend pytest/migrations, web lint/unit/E2E, Flutter `flutter analyze`/`flutter test`, deploy/nginx/flood/Trivy scripts.

## 5. Owner actions

- Review the app on both connected phones (`Habits Pen (new)` is already installed and open on A15 and A01).
- Commit and merge `feat/kotlin-b1-look-and-frame` into `main` using the PowerShell commands in the final report (never push automatically).
- Start Stage B, part BUILD, chat 2 using the prompt in `docs/plans/kotlin-android-rebuild/README.md §3`.

## 6. Scope

Stage B, part BUILD, Chat 1 (slices B1, B2, B3) per `docs/plans/kotlin-android-rebuild/stage-b.md`. Did not touch `frontends/mobile/`, `backend/`, `shared/`, existing ADRs, or `GLOSSARY.md`.

## 7. Follow-up

- **Stage B, BUILD chat 2** (branch `feat/kotlin-b2-tiles-and-editors`): slices B4 (saving, and both editors) and B5 (the Tiles tab), as in [stage-b.md §9](../../../plans/kotlin-android-rebuild/stage-b.md). *Corrected 23 Dec 2026: this line named Today and Welcome, which are chat 3.*
- Nine faults were found in this chat's work afterwards and repaired: [2026-12-23-kotlin-b1-repairs.md](2026-12-23-kotlin-b1-repairs.md).
- Note for Stage F phone speed work: Galaxy A01's 10-tap rapid tab switching shows elevated `Slow issue draw commands` (`97` of `404` frames, `27.7%` jank) due to the floating bar drop shadow + vector icon redraws on 32-bit Adreno 308; single-tap transitions are already `2.56%`.

## 8. Files changed

- **Design system & Android test support (new modules):** `frontends/android/core/designsystem/` (themes, accents, palette, typography, spacing/shadows, Glass backdrop, motion/haptics, `HpIcon` + 14 generated icon data files + brand marks, all `stage-b.md §5` controls, `HpSlidePager`, `strings.xml`, 37 tests, 15 Roborazzi PNGs); `frontends/android/core/testing-android/` (`ScreenshotRule`, `CompositionProbe`, `sampleSnapshot`); `frontends/android/tool/icons_from_flutter.py`.
- **App frame (`:app`):** `AppRoot.kt`, `AppViewModel.kt`, `SteadyRefreshRate.kt`, `MainActivity.kt`, `launch/HpLaunchIntro.kt`, `navigation/AppNavKeys.kt`, `theme/ThemeCrossDissolve.kt`, `shell/{HomeTab,HpBottomBar,HomeShell}.kt`, `notyet/NotYetScreens.kt`, `cannotopen/CannotOpenScreen.kt`, `trial/TrialScreen.kt`, `res/values/strings.xml`, `build.gradle.kts`, `gradle.lockfile`, plus `:app` tests (`NavKeysTest`, `ShellTest`, `LaunchTest`, `ThemeChangeTest`, `AppShellScreenshotTest`, `robolectric.properties`, 7 Roborazzi PNGs).
- **Data, model, domain & testing:** `core/data/DeviceSettings.kt`, `HabitStore.kt`, `StoreState.kt`, `DeviceSettingsTest.kt`, `core/model/{Enums,Text}.kt`, `ClampTypedTextModelTest.kt`, `core/domain/limits/TypingCaps.kt`, `core/testing/{SharedFiles,TempHabitStore}.kt`.
- **Build logic, Lint, locks & docs:** `build-logic/convention/` (`HabitspenAndroidLibraryPlugin`, `ComposeStabilityChecker`, `RobolectricSetup`, plugin updates, `ModuleRules`), `config/compose/stability.conf`, `config/test-counts.properties`, `gradle/{libs.versions.toml,verification-metadata.xml}`, `settings.gradle.kts`, `build.gradle.kts`, `tooling/lint-rules/` (`ColorLiteralDetector`, `HardcodedTextDetector`, `ApiOwnerDetector`, `ApiOwnerRules`, `HabitsLintRegistry`, and tests), `docs/plans/kotlin-android-rebuild/{02-system-architecture.md,README.md}`, `frontends/android/AGENTS.md`, `AGENTS.md`, and this log.
