# Stage B: the look, the frame, and the eight slices

Written 23 Dec 2026 from the [brief](stages.md#stage-b--the-look-today-and-tiles). This file holds the look, the frame around the screens, the rules for speed and tests, and the slices. What each screen does is in [stage-b-screens.md](stage-b-screens.md). Flutter files are under `frontends/mobile/lib/`; `hp_theme.dart` and its neighbours are in `ui/`.

**At the end of the stage** the app can be used every day without an account: Welcome → **Start without an account** → habits, Routines and Groups → ticking them on Today, in all 4 themes and 4 accents.

---

## 1. Three Build Chats

Eight slices, built in order. One chat does its slices one after the other, gets `check` green after each, and comes back to the owner **once**, at its end ([README §3](README.md#3-how-one-stage-runs)).

| Chat | Branch | Slices | What the owner sees at the end |
|---|---|---|---|
| **1 · The look and the frame** | `feat/kotlin-b1-look-and-frame` | B1 colours, type, motion · B2 icons and controls · B3 the frame | the logo opening, five tabs that follow the finger, 4 themes × 4 accents. Today still holds Stage A's test screen |
| **2 · Tiles and the editors** | `feat/kotlin-b2-tiles-and-editors` | B4 saving, both editors · B5 the Tiles tab | real habits, Routines and Groups can be made, changed, sorted, archived and ticked in Today's timeline |
| **3 · Today and Welcome** | `feat/kotlin-b3-today-and-welcome` | B6 Today's header and Tiles · B7 Routine cards, parts, Edit layout, celebration · B8 Welcome and the full comparison | the finished Stage B |

Tiles comes before Today because Today needs habits to show, and only the editors make them.

---

## 2. Modules, Libraries and Checks That Arrive

| Module | From slice | Holds in this stage |
|---|---|---|
| `:core:designsystem` | B1 | `HpTheme`, tokens, `HpMotion`, type and fonts, icons, controls, sheet, toast host, `HpSlidePager`, haptic ticks |
| `:core:testing-android` (tests only) | B1 | the screenshot rule (§8), `CompositionProbe` test double, `sampleSnapshot` |
| `:core:ui` | B4 | texts for refusals, schedule and time texts, later the habit Tile, week strip, month calendar, score ring with celebration |
| `:feature:tiles` | B4 | habit and Routine editor, Tiles tab |
| `:feature:today` | B6 | Today tab |
| `:feature:auth` | B8 | Welcome |

New convention plugins: `habitspen.android.library` (B1), `habitspen.android.feature` (B4), as [02 §7.3](02-system-architecture.md#73-convention-plugins-build-logicconvention) describes them.

**Versions**, tried together on 23 Dec 2026 with this project's Kotlin 2.4.21, Android plugin 9.3.1, Gradle 9.7.0, Compose BOM 2026.12.00 and SDK 37.1 (§10). Look for newer stable ones on the day, but these are known to work.

| Library | Version | Reaches the phone |
|---|---|---|
| `androidx.navigation3:navigation3-ui`, `-runtime` | 1.2.1 | yes |
| `androidx.lifecycle:lifecycle-viewmodel-navigation3` | the catalog's `lifecycle`, 2.11.1 | yes |
| Kotlin serialization compiler plugin | the catalog's `kotlin` | build only |
| `org.robolectric:robolectric` | 4.18.1 (4.19 is a beta) | tests |
| `org.robolectric:android-all-instrumented` | `16-robolectric-13921718-2-i7` | tests |
| `io.github.takahirom.roborazzi` plugin, `roborazzi`, `roborazzi-compose` | 1.82.0 | tests |
| `androidx.compose.ui:ui-test-junit4`, `ui-test-manifest` | from the BOM | tests |

- **Robolectric fetches its 210 MB copy of Android while the tests run,** past our locked list of libraries. So `build-logic` names it in a configuration of its own, copies it to `build/robolectric`, and sets `robolectric.offline=true` and `robolectric.dependency.dir`. Then it is locked and checksummed like everything else.
- **Checks that start now** ([02b §4](02b-coding-standards-and-slop-ban.md#4-project-lint-checks-toolinglint-rules)): HP02, HP03, G6 and HP10's rows for animation specs, haptics and `HabitStore` in composables with B1; HP10's row for window flags and display modes with B3; HP01 and HP12 with B4. Each comes with its own tests, as in Stage A.
- **`:app`'s `trial` package** loses its place in B6 and is deleted there with its tests. `cannotopen` stays and gets the real look in B3.

---

## 3. The Look as Named Values

Every value is copied from the Dart source. **Nobody types them from this document:** the tables name where they are and what they are called in Kotlin.

| Kotlin (`:core:designsystem`) | Flutter source | Notes |
|---|---|---|
| `HpColors` (one immutable class, ~40 roles), `lightColors`, `darkColors`, `blackColors`, `glassColors` | `HpTokens`, its four constants | same role names, spelled out: `background`, `card`, `ink`, `muted`, `accent`, `accentText`, `barAccent`, `callToAction`, … with the Dart name in KDoc |
| `AccentColors` × 4, `HpColors.withAccent(id)` | `_accentSpecs`, `forTheme` | Orange, Blue, Green, Magenta; the light and dark value of each |
| `HabitColors` for the 9 `ColorKey`s | `hpPalette` | light, dark, tint, deep. On dark themes the tint is the colour at 16% |
| `HpType.display` (Outfit), `HpType.body` (Urbanist) | `HpType` | tabular figures (`tnum`) in Outfit; never under 14; never heavier than Bold |
| `HpSpace` 4 · 8 · 12 · 16 · 24 · 32; `PAGE_PADDING` 20; `TAB_PADDING` 18 | `HpSpace`, screens | |
| `HpRadii` | read per control | 14, 17, 18, 20, 22, 24, 26, 28 and full |
| `HpShadows` | `raiseShadows` and the ones written inside controls | `Modifier.dropShadow` with blur, spread and offset; Black has none |
| `HpEasing` | `HpCurves` | the 12 curves, as `CubicBezierEasing`. Those above 1 (`spring…`) really overshoot |

- **`HpTheme(theme, accent, motion) { … }`** hands them down through static composition locals. Screens ask `HpTheme.colors`, never the theme's ID, except where Flutter's code does too (a shadow that Black leaves out); that choice lives in the design system as well.
- **`FlutterLookTest`** reads `hp_theme.dart` and compares every role of the 4 themes, the 4 accents, the 9 habit colours and the curves with Kotlin's. A typing mistake can't pass. `habitspen.quality` gives tests that folder like it gives them `shared/`. The test goes when the Flutter code goes (C4).
- **Contrast (SH-12):** `ContrastTest` checks text roles against the surfaces they are used on, 4.5:1, in all 16 combinations.
- **Text that sits like Flutter's:** `includeFontPadding = false` and `LineHeightStyle(Proportional, Trim.None)`; Flutter's `letterSpacing` in pixels becomes `sp`. Bar labels grow to 1.3× at most, everything else follows the phone's text size.
- **`HpPageTitle`:** Outfit SemiBold 40, letter spacing −0.8, line height 1.04, and its last `.` `?` `!` `…` in the accent colour; a full stop is added when there is none.
- **Tab header:** 30 dp above, 56 dp title row, so the title doesn't jump from tab to tab.

**Liquid Glass.** The background is three soft circles (`glassGlows`: at 15%/10%, 90%/35%, 30%/85% of the screen) drawn once into a bitmap of the screen's size and then only shown. The bitmap is dropped when the person leaves Glass or the size changes. Bar and sheets are solid `#14141A`. No blur anywhere, in any theme: today's app sets all of them to 0.

---

## 4. Icons

81 habit icons, 20 Routine icons, the 5 of the bar, and the ones buttons use. They are in `hp_icons.dart` as SVG paths on a 24 × 24 grid, in parts with a role (stroke, fill, stroke on fill, accent) and, for the bar, a movement.

1. **`frontends/android/tool/icons_from_flutter.py`** reads the Dart file and writes Kotlin data files, one per Icon set plus Routines, bar and controls, so each stays under 400 lines. It is kept beside the phone script; the files it wrote are ordinary source afterwards.
2. **`HpIcon(icon, size, active, tint, accent)`** parses each path once (`PathParser`), keeps it in a process-wide map, and draws with `drawBehind`. Stroke 1.8, round ends. An icon that is on is filled as in `HpIcon` today.
3. **`IconNamesTest`:** the names, labels, sets and their order equal `shared/habit-icons.json`, and every name `:core:model` knows has a drawing. **`IconShapesTest`:** every part's path equals the Dart file's.
4. **Automatic icons:** `automaticHabitIcon(kind, color)` is `hpHabitIcon`; Routines use `resolveRoutineIcon` from Stage A.
5. An unknown name from another version is drawn as the automatic icon and kept as it is.

---

## 5. Controls

All in `:core:designsystem`, each reading only its parameters. Sizes, colours and times come from the class named; the last column is what tests check besides the screenshot.

| Kotlin | Flutter | Must |
|---|---|---|
| `Modifier.hpPress` | `HpPress` | shrink to 0.96 in 150 ms (other values where the caller has them), answer for at least 48 dp, say "button" |
| `HpSurfaceButton`, `HpRaisedButton`, `HpPillButton`, `HpCircleButton` | same names | grow with large text; disabled 35% opaque |
| `HpScoreRing` | `HpScoreRing` | 56 dp, 5 dp stroke, 700 ms; "Daily score 75 percent", no `%` drawn |
| `HpTickCircle` | `HpTickCircle` | 40 or 32 dp; on 520 ms, off 220 ms; report "done / not done" as a state |
| `HpRollingNumber`, `HpCountUp` | same names | 380 ms a digit; 520 ms |
| `HpSwitch`, `HpSegmented`, `HpWeightBars` | same names | the segment's knob can be driven by a swipe (`position: () -> Float`) |
| `HpDaysPicker`, `HpTimeStepper`, `HpColorSwatches` | same names | days say "Monday, on"; the time moves by 15 minutes, a tap on it sets the exact minute, 12 or 24 hours as the phone is set |
| `HpIconPicker`, `HpFormSection`, `HpMoreOptions` | `hp_form_parts.dart` | six columns; a held icon shows its name for 1.5 s |
| `HpNameInput` | `HpNameInput`, `hpClampEditorName` | count code points with Stage A's `clampTypedText`; caption past the soft limit |
| `HpFoldHeading` | `group_ui.dart` | 48 dp tall; announce expanded or folded |
| `HpSheet` | `showHpBottomSheet` | §5.1 |
| `HpConfirmCard`, `HpDiscardCard` | `HpConfirmOverlay`, `HpDiscardOverlay` | keep the focus inside; Back closes only the card |
| `HpToastHost` | `showHpToast` | §5.2 |
| `HpSlidePager`, `HpSlideLabel` | `hp_slide_pager.dart` | one pager for the week strip, the calendar, the tabs' neighbours and Habits \| Routines; its spring, fling and edge values. `keptPages` keeps a few heavy pages built (Habits \| Routines). A swipe reads the whole way of the finger, also what Android hands over in one piece |

**Texts in controls:** the design system has no words of its own except those of the controls themselves (*"15 minutes earlier"*, *"Keep editing"*), in its `strings.xml`.

### 5.1 The sheet

Radius 28, grab bar, 340 ms in and 260 ms out, over the theme's scrim. Swiping down closes it only when it may close: `canClose = false` lets it follow the finger a little, springs back in 240 ms and calls `onCloseBlocked`, which shows *"Discard unsaved changes?"*. Back, predictive back, the scrim and **Cancel** all take that same way (E-06). The keyboard pushes the sheet's content, never the screen behind.

- **Editors are places:** they are Navigation 3 entries drawn by `SheetSceneStrategy`, an `OverlayScene` ([ADR 0005](adr/0005-navigation-and-state.md) rule 4). The trial in §10 opens one.
- **Small sheets that answer one question** (*Move to*, a Group's name) and the confirm cards are state of the screen that asks, and use the same `HpSheet`.
- Flutter shows a frozen picture behind the sheet, because repainting the live screen was slow. Compose keeps the screen below as it was drawn; if the A01 drops frames while a sheet moves, freeze it with a `GraphicsLayer` picture.

### 5.2 The toast

One host in `:app`, above every page and sheet. Black `#0A0A0A` card, 4.5 s, 6 s with an action, 6.5 s for Undo of a cleared note. It keeps 14 dp above the bar, or 24 dp above the bottom edge where there is no bar. A new toast replaces the old one. It is a polite live region, so TalkBack reads it, and its action stays reachable.

A screen that has closed can't undo anything, so results of editors go to `:app` as a value (`EditorOutcome.Archived(habit, name)`); `AppViewModel` shows the toast and carries out Undo.

---

## 6. Movement and Speed

### 6.1 Movement

- **`HpMotion` knows three levels.** `Full`; `Fades` for the app's **Reduce motion**: 120 ms fades, no sliding, scaling, counting or celebration; `None` for Android's **Remove animations** (`TRANSITION_ANIMATION_SCALE` 0, as Flutter reads it, followed live).
- **Every spec comes from `HpMotion`** (`motion.slide(240)`, `motion.spring()`), which answers for the level. Outside the design system `tween` and `spring` are lint errors.
- **Pages:** 320 ms in, 280 ms out: full width, the page below moves 22% and darkens 14%; on Glass 18%, 12% and fades. Predictive back follows the finger.
- **Theme or accent change (SH-07):** the old picture fades away over the new one, 360 ms; `Fades` 120 ms; `None` at once.
- **Haptics (SH-02 and others)** go through `HpHaptics`, which obeys the setting: light = `VIRTUAL_KEY`, medium = `KEYBOARD_TAP`, heavy = `CONTEXT_CLICK`. These are what Flutter's three strengths call on Android.
- **60 Hz (SH-14, C3; since `5.0.1` replaced by `ScrollRefreshRate`, `K26`):** `:app`'s `SteadyRefreshRate` ports `setSteadyRefreshRate`: the 60 Hz display mode at the screen's own size, and `preferredRefreshRate = 60`; at start, resume and focus. Flutter's extra vote on its own drawing surface has no counterpart, because Compose draws into the window. Check with `dumpsys display` on the A15, which has a 90 Hz screen.

### 6.2 Speed rules, each with a check

| # | Rule | Checked by |
|---|---|---|
| S1 | What changes every frame (scroll, drag, an animation's value) is read inside `offset {}`, `graphicsLayer {}` or a draw block, never as a composable's parameter. Such values are passed as `() -> Float` | `RecompositionTest` per screen: with `CompositionProbe`, dragging a tab, the bar, a tile or the jiggle recomposes nothing but what the row says |
| S2 | Every type a composable receives is stable. `config/compose/stability.conf` names `java.time.*`, `com.habitspen.core.model.*`, `com.habitspen.core.domain.**` and Kotlin's read-only collections, all immutable by our rules | G6 reads the compiler's reports: no `UiState`, nor a type it holds, is unstable |
| S3 | A tick rebuilds one Tile, one Routine card and the header, not the page. Tiles keep their identity (`key(habit.id)`) and are compared by value | `RecompositionTest`: one tick with 50 Tiles recomposes 1 Tile |
| S4 | Figures and `UiState`s are worked out on `default`, never while composing. Neighbouring weeks and days are prepared while nothing moves, as `_warmAdjacentWeeks` does | StrictMode; `TodayViewModelTest` counts the days computed |
| S5 | A tab is composed at its first visit, the other four in quiet moments after the start. A hidden tab keeps its scroll position, draws nothing, runs no animation and doesn't collect state | `ShellTest` |
| S6 | No `clip` with rounded corners on Tiles or rows (it costs the A01 a third of its drawing time); round shapes are drawn as backgrounds. Only the Slip stripes and the Welcome ripple clip | review, and the phone measurement |
| S7 | Tiles far from the screen are drawn as empty boxes of their last size, in Edit layout and while a Group opens or closes too (24 Dec 2026) | `TodayGridTest`, `TodayRecompositionTest` |
| S8 | Tiles is one scrolling column with a key for each row, and a change composes only its own row. Not a `LazyColumn` (corrected 23 Dec 2026, chat 2): the two panes slide side by side, so neither can be a lazy list of its own. Its lists are `NearColumn`s: the first look builds what can be seen, the rest follows in the quiet and stays (24 Dec 2026) | `TilesRecompositionTest`, `ManyTilesTest` |

**Measured on both phones** at the end of each chat, with the sample data of §7.2, `preview` build: one action ten times, then the share of late frames in `dumpsys SurfaceFlinger --latency` for the app's layer (a gap of more than 1.5 screen refreshes while something moves). Not `gfxinfo`: it calls far too many of the A01's frames late, and it doesn't see Flutter, so the two apps can't be compared with it. **The aim: under 5% on the A15 and never worse to the eye than today's app beside it on the A01.** The numbers go into the work log. Real benchmarks come with Stage F; a number above the aim is written down and repaired in CHECK + FIX, not hidden.

---

## 7. The Frame (`:app`)

**Start (SH-01).** Android's splash stays 260 ms and until the store is ready. Then, at a cold start only, the logo settles: `launch_intro.dart`'s 780 ms, ending in the first screen growing from 0.985 to 1. `Fades`: 200 ms fade. `None`: nothing. The first frame already has the saved theme and accent.

**What is shown** follows `StoreState`: `CannotOpen` → its screen · signed out → Welcome · guest → Home. Until B8, a signed-out phone starts as a guest by itself, as in Stage A. Changing from Welcome to Home is `main.dart`'s 420 ms move.

**Home** is the one root entry (`HomeKey`); five tabs live inside it with a `SaveableStateHolder`. From `home_shell.dart`:

| What | How |
|---|---|
| Sides | everything stays clear of the camera and of the phone's own buttons when it is turned sideways (`hpSideInsets()`); backgrounds fill the screen |
| Bar | 68 dp high, 12 dp from the edges, at most 440 dp wide, radius 26; pill 52 × 30; 14 px labels; each tab's icon has its own movement (620 or 880 ms). Nothing under the bar's whole zone can be touched through it |
| Tap | 240 ms slide side by side; light tick; "Today, tab 1 of 5" |
| Swipe | follows the finger 1:1, may cross several tabs in one go, tick at each. Let go: past 30% or faster than 300 dp/s goes on. The outer edges give at most 8%. `Fades`: nothing moves until the finger lets go |
| Inner pagers | week strip, calendar, Routine cards and Habits \| Routines take the swipe first and hand it to the tabs at their edge |
| Edit layout, Reorder, Group mode | switch tab swiping off while their own tab is in view. A tab tells the shell what ends its mode (`onMode`), and Back calls that (`HomeShell(openPart)`) |
| Today tapped while open | back to today and to the top of the strip |
| Back | first closes what is open on the tab, then goes to Today, then leaves the app |

**After Android closed the app** it starts on Today (C6; `MainActivity` already drops the saved state of an earlier process). A rotation or a change of text size keeps the page, the draft and the scroll position.

**Keys** ([ADR 0005](adr/0005-navigation-and-state.md)): `HomeKey` in `:app`; `HabitEditorKey(habit: HabitId?)`, `RoutineEditorKey(routine: RoutineId?)` in `:feature:tiles`. Features reach them through lambdas (`onEditHabit`). HP01 also allows, in `navigation`, the values such a lambda carries (`EditorOutcome`).

### 7.1 What isn't built yet

- **Journal and Stats tabs:** title, and one line: *"Comes in a later stage of the new app."* **Log in or sign up**, *"Write about today"*, a tap on a Tile's icon and *"View history & stats"* show the same line as a toast. They live in `:app`'s package `notyet`, which Stages C and E empty; Stage F's release check refuses a build that still has it.
- **Settings tab: a card "For testing"** (choice C21): theme, accent, Reduce motion, Celebrate perfect days, Vibrate on ticks, and *Load sample data*. The switches write the same `meta` values Stage C's real pages will.
- **Permission to notify is not asked for** when a time is saved. Nothing rings yet; the question comes with Stage D.

### 7.2 The same data in both apps

`frontends/android/tool/make_sample_backup.py --size small|heavy --today YYYY-MM-DD` writes a backup file in Flutter's own format ([04b §3.1](04b-backup-export-import.md#31-writing-habitstorebackup)). The same options always give the same file.

| Size | Holds |
|---|---|
| small | 9 habits (every type, both sizes, one long name, one with emoji), 3 Routines (morning, evening, "Any"), 2 Groups, 1 archived habit, 30 days |
| heavy | 50 active and 10 archived habits, 12 Routines, 4 Groups, 60 days |

- **Today's app** restores it: `adb push` to `Download`, then **Settings › Data & sync**.
- **The new app** loads it with *Load sample data* on the test card, from its own files folder (`adb push` to `/sdcard/Android/data/com.habitspen.app.next/files/`; if the A15's Android 17 refuses that, the `debug` build and `run-as`). The button is there only while the app has no habits, so it can't mix with the owner's. The small reader behind it is thrown away when Stage C builds the real one.
- **Never clear or uninstall Habits Pen (new) on the A15** after chat 2: the owner may be using it. Fresh starts are tried on the A01.

---

## 8. Screenshot Tests

Roborazzi with Robolectric's native drawing: real fonts, real shadows, no phone. Pictures are in each module's `src/test/screenshots/` and are part of the change, so the owner can open them too.

- **For each `Content`:** its main state at 360 × 640 dp in the 4 themes, and in Light with text at 2×. Every other state (empty, future day, Group mode, an error…) in Light only.
- **For the design system:** one sheet of all controls and one of all icons, at rest and on, per theme; the accents on one sheet.
- **`check` compares** (`verifyRoborazzi`), and fails above 0.5% of changed pixels. New pictures: `./gradlew recordRoborazziDebug`. **The agent looks at every changed picture before handing over.**
- **Windows and GitHub's Linux may smooth edges differently.** If the first run there fails for that alone, raise the limit to what the edges need, at most 1.5%, and write the reason in the log.
- **Steps of an animation:** let the screen settle first, then `mainClock.autoAdvance = false`, act, `advanceTimeByFrame()`, `advanceTimeBy(…)`. Stopping the clock before the first frame gives a picture in which nothing has moved, and the test passes all the same (seen in the trial). So such a test also checks a size or a position.
- **Use `ui.test.junit4.v2.createComposeRule`;** the old one is deprecated. JUnit 4 only for these tests, on the JUnit Platform. One fork at a time.

**By the owner's eye:** at the end of each chat, pairs of screenshots from both phones (today's app left, new app right) go into `build/compare/` and are sent with the report. They aren't committed.

---

## 9. The Slices

Every slice ends with `./gradlew check` green, its rows' tests in place (each names its row in KDoc, [02b §3.8](02b-coding-standards-and-slop-ban.md#38-tests)), and the `preview` build started on a phone. *Read* lists documents; the Flutter files named in the sections above always come with them.

### Chat 1

**First of all: today's app on both phones.** On 23 Dec 2026 `com.habitspen.app` is on **neither** phone, so there is nothing to keep and nothing to uninstall.

1. `frontends/mobile/tool/install_phone_build.ps1 -Serial RF8WC04AAZY` (A15), then `-Serial R9PN108PDGJ` (A01).
2. On **each**: `adb -s <serial> shell dumpsys package com.habitspen.app` must show `versionName=4.1.0` and `versionCode=42`. Anything else: stop and repair it before comparing a single screen.
3. If an older copy has come back that a different key signed, installing over it fails. Uninstalling deletes its data: ask the owner first.
4. If the A01 is locked, do everything on the A15 and say in the one report what is still to be looked at on the A01.

**B1 · Colours, type, motion.** *Read:* this file, [02 §7](02-system-architecture.md#7-build-system), [02b](02b-coding-standards-and-slop-ban.md).
- *Owns:* `:core:designsystem` (theme, type, spacing, shadows, motion, haptics), `:core:testing-android`, both new checks HP02 and HP03, G6, the screenshot setup, Robolectric's locked copy of Android.
- *Tests:* `FlutterLookTest`, `ContrastTest`, `MotionLevelTest`, `GlassBackdropTest` (drawn once; dropped on leaving).
- *On the phone:* the test screen in the app's own fonts and colours.

**B2 · Icons and controls.** *Read:* this file §4 and §5, [03 §5](03-domain-core-spec.md#5-text).
- *Owns:* icon data and its script, every control of §5, `HpSlidePager`.
- *Tests:* `IconNamesTest`, `IconShapesTest`; for each control its screenshot and its *Must*; `HpSlidePagerTest` ported from `slide_pager_test.dart`; `HpSheetTest` (guarded swipe, Back, scrim, keyboard).
- *On the phone:* a page with all controls, opened from the test screen; it leaves in B3.

**B3 · The frame.** *Read:* this file §6 and §7, [ADR 0005](adr/0005-navigation-and-state.md).
- *Owns:* `:app`: shell, bar, navigation, start, `SteadyRefreshRate`, toast host, `AppViewModel`, the test card, `DeviceSettings` writes in `:core:data` (§9.1), `cannotopen` in the real look.
- *Tests:* `ShellTest` (tap, swipe over several tabs, edges, Back, hidden tabs), `NavKeysTest` (every key is saved and read back), `LaunchTest`, `ThemeChangeTest`, `DeviceSettingsTest`.
- *On the phone:* the whole of chat 1's row in §1.

### Chat 2

**B4 · Saving, and both editors.** *Read:* [stage-b-screens.md](stage-b-screens.md) §1, §5 and §6, [03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten).
- *Owns:* the writes of §9.1, `:core:ui` with its texts, `:feature:tiles` with both editors, their keys.
- *Tests:* `HabitWritesTest`, `RoutineWritesTest`, `GroupWritesTest` (each write against Flutter's `repository_test.dart` and `groups_test.dart`, over a real file, and the patched snapshot equal to a freshly loaded one); `KeepThePastTest` (a weekday change alters no earlier day; the one that can't is declined and changes nothing); `RefusalTextTest`; the editors' ViewModel, UI and screenshot tests.
- *Mind:* `SheetSceneStrategy` closes every sheet without asking so far. The editors need `HpSheet`'s `canClose` and `onCloseBlocked` passed through it, for *"Discard unsaved changes?"* (§5.1, E-06), and a test with the keyboard open.
- *On the phone:* **+** on the Tiles tab opens the editors; the saved habits appear in a plain list until B5.

**B5 · The Tiles tab.** *Read:* [stage-b-screens.md](stage-b-screens.md) §4, [03b §4](03b-domain-rules-spec.md).
- *Owns:* `TilesTab` with rows, Group mode, Reorder, Archived, Routines, Today's timeline; `make_sample_backup.py` and *Load sample data*.
- *Tests:* `TilesViewModelTest`, `ReorderTest` and `GroupModeTest` ported from `groups_ui_test.dart` and `tiles_editors_detail_test.dart`, screenshots, `RecompositionTest`.
- *On the phone:* the whole tab, side by side with today's app, both with the small sample data, then the heavy one.

### Chat 3

**On laptopA** ([two-laptops.md](two-laptops.md)). It is the biggest chat of the whole rebuild, about twice chat 2. B6 and B7 are good places to stop if the model's limit runs out: both end with an app that works.

- **Before B6:** look at GitHub's first run of *Kotlin app checks*. If it is red only because Linux draws edges differently, §8 says what to do; that is repaired first.
- **If the A01 is on laptopB,** do everything on the A15. What only the A01 can show (moving Tiles in B7, its speed, its side of the comparison in B8) goes into the log under *Not run*, and CHECK + FIX begins with it.
- **laptopB plans Stage C meanwhile and then writes in `:core:model`, `:core:database` and `:core:data`.** If Today needs something new there, it goes into a new file.

**B6 · Today's header and Tiles.** *Read:* [stage-b-screens.md](stage-b-screens.md) §2, this file §6.2.
- *Owns:* `:feature:today` with header, week strip, month calendar, the grid with the three kinds of Tile, ticking, Undo; the shared Tile, strip and ring in `:core:ui`. Deletes `trial`.
- *Tests:* `TodayViewTest` from `today_view_test.dart`; `TodayViewModelTest` (midnight, zone change, first day of history, future day, Undo); `TilePackingTest`; UI and screenshot tests; `RecompositionTest`.
- *On the phone:* ticking, sliding and swiping through weeks on Today.

**B7 · Routine cards, parts, Edit layout, celebration.** *Read:* [stage-b-screens.md](stage-b-screens.md) §2 and §3.
- *Owns:* the carousel, Groups and the Completed section on Today, Edit layout, the create menu, the celebration.
- *Tests:* from `today_parts_test.dart` and `today_polish_test.dart`; `EditLayoutTest` (a Tile never leaves its part or Group); `CelebrationTest` (once per crossing, only today, both settings).
- *On the phone:* a perfect day; moving Tiles on the A01 with the heavy sample.

**B8 · Welcome, and everything beside today's app.** *Read:* [stage-b-screens.md](stage-b-screens.md) §7 and §8.
- *Owns:* `:feature:auth` with Welcome and its preview; the automatic guest start goes. Then the comparison: every row of §11 on both phones in all themes, at 2× text, with TalkBack, Reduce motion and Remove animations; what differs is repaired in this chat.
- *Tests:* from `welcome_screen_test.dart`; `ModeTest` (Welcome shows on a fresh install only).
- *On the phone:* the finished stage.

### 9.1 New writes in `:core:data`

`HabitStore` would pass 15 functions, so writes are split by subject ([ADR 0013](adr/0013-fewer-modules-cohesive-classes.md)); all share its one gate. Opening, logging, notes and wiping stay where they are. Each write is one transaction, stamps and sends only rows that really changed, and equals the Flutter function named.

| Reached as | Functions | Flutter (`repository.dart`) |
|---|---|---|
| `store.habits` | `add(new, newGroup?)` (moved from `addHabit`), `save(id, edit, today, newGroup?)`, `archive(id, today)`, `restore(id)`, `delete(id)`, `setTileSize(id, size)`, `arrange(order, groupOf)` | `addHabit`, `saveHabit`, `archiveHabit`, `restoreHabit`, `deleteHabit`, `setTileSize`, `arrangeHabits`, `reorderHabits` |
| `store.routines` | `add(new, habits)`, `save(id, edit, habits)`, `delete(id)` | `addCategory`, `updateCategory`, `deleteCategory` |
| `store.groups` | `add(name, habits)`, `rename(id, name)`, `delete(id)`, `reorder(order)`, `move(habits, group?)` | `addGroup`, `renameGroup`, `deleteGroup`, `reorderGroups`, `moveHabitsToGroup` |
| `store.settings` | `set(setting)`: theme, accent, celebrations, reduce motion, haptics, Completed folded, one Group folded on Today or on Tiles | `setCelebrationsEnabled` … `setGroupFolded` |

- **`WriteResult.Refused` carries a `WriteProblem`** instead of only a `LimitRefusal`, so a Group's name and declined days fit too. New: `WriteProblem.DaysCantChange(habit)` (K7, text in [03b §2.3](03b-domain-rules-spec.md#23-schedules-normalize-change-shorten)).
- **A habit saved with a new Group** is one write here. Flutter makes two, so a stop in between could leave the habit without its Group.
- **Saving works on the row as it is now,** not on the copy the editor opened with: only fields the person changed are written. A row deleted meanwhile gives `Gone`; the editor closes with nothing changed.
- **HP10's row for `HabitStore`** also names the four new classes.

---

## 10. What Was Tried on 23 Dec 2026

In a throwaway project outside the repository: the versions of §2 build together. Robolectric draws Outfit, a `dropShadow` with a spread and text at 2×. A second run gives the same pictures. Navigation 3 opens an `OverlayScene` as a sheet over its page. A movement can be stopped half-way and measured (50 → 157 → 200 dp). Robolectric runs offline from its locked copy. No banned library arrives in the test classpath. Four tests took 20 s with a warm Gradle.

**Not tried:** the same pictures on Linux, and locks and checksums with the new libraries. Slice B1 does both.

---

## 11. What Proves Each Row

| Rows | Slice | Proof |
|---|---|---|
| SH-05, SH-06, SH-08, SH-10, SH-12 | B1, B2 | `FlutterLookTest`, `ContrastTest`, `MotionLevelTest`, control tests, sheets of controls |
| SH-09 | B2 | `IconNamesTest`, `IconShapesTest`, picker test |
| SH-11 | B2, B3 | `HpSheetTest`, `HpToastTest` |
| SH-01 to SH-04, SH-07, SH-14 | B3 | `LaunchTest`, `ShellTest`, `ThemeChangeTest`; `dumpsys display` on the A15 |
| E-01 to E-06 | B4 | editor tests; without the sound and vibration previews of E-05 (Stage D) |
| TL-01 to TL-08 | B5 | Tiles tests, screenshots |
| T-01 to T-04, T-06 to T-09, T-14, T-20 | B6 | Today tests, screenshots |
| T-05, T-10 to T-12, T-16 to T-18 | B7 | parts, Edit layout and celebration tests |
| AC-01 | B8 | Welcome tests |
| T-13 (Habit page), T-15 (journal), T-19 (server) | — | Stages C and E |

---

## 12. Choices Told (object if you disagree)

| ID | Choice |
|---|---|
| **C21** | Until Stage C builds the real Settings, the Settings tab of the test build has a small card with the theme, accent and motion switches and a button that loads sample habits. It disappears with Stage C. |
| **C22** | Tiles and the editors are built before Today, so that Today has real habits when it arrives. Until chat 3, Today shows Stage A's plain test screen. |
| **C23** | If saving fails, the new app says so and keeps what was typed (*"Couldn't save. Try again."*, or that the phone is out of space). Today's app has no sentence for this. |
