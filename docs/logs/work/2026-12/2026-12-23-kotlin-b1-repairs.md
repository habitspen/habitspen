# Kotlin rebuild: repairs to Stage B, chat 1

## 1. Branch, date and status

Branch `fix/kotlin-b1-repairs`, 23 December 2026. **Done**, not committed. Stage B itself is **not** finished: chats 2 and 3 are still to come.

## 2. Owner decisions

- **K14:** Claude Sonnet builds, not Gemini. PLAN stays with Claude Opus, CHECK + FIX with GPT-6.3 Astra.
- **K15:** the Kotlin app stays in its folder in this repository. An agent that changes the Flutter app, the website, the server or the pipeline must warn the owner.

## 3. What the app does now

| # | Was | Now |
|---|---|---|
| 1 | An editor sheet popped up and vanished at once | slides in (340 ms) and out (260 ms), also when it is opened as a page of its own |
| 2 | Being on Today already ran the "close what is open" step without Back | Back asks first, and closes only when pressed (`hasOpenPart`, `onCloseOpenPart`) |
| 3 | Leaving a tab threw it away; a tap on a far tab ran through all tabs between | tabs are kept once shown, the others are prepared in quiet moments; a tap slides straight to the target |
| 4 | Flicking back during a tab drag still changed the tab | it stays |
| 5 | The same in the week slider; one drag could pass only one page | it stays; one long drag passes several weeks. A finger that stood still for 40 ms doesn't flick |
| 6 | Start animation: logo too small, off centre, wrong timing; a jump under Reduce motion | as today's app: 183.5 to 112 dp, lifted 30 dp, name in size 30 |
| 7 | A toast vanished in one frame | fades out with its text; radius, margins, tick and weights as today's app |
| 8 | The code checker skipped part of `:app` without failing ("1 compiler errors") | reads all of it (`serializer<HomeKey>()`) |
| 9 | Chat 1's log named the wrong work for chat 2 | corrected |

Found on the way and repaired: a grey tile behind the splash logo on the A15; Tiles, Journal and Stats icons moved for 620 ms and Settings for 880 (it is the other way round); an icon flashed finished for one frame; the bar's press, tilt, colour fade and background fade; Reduce motion now fades between tabs; the keyboard closes on a tab change.

## 4. What was checked

- `./gradlew check`: green, **426 tests** (was 412), 0 failed. Every fault got a test; those for 1 to 5 and 7 and the icon flash were seen failing on the old code first.
- Six `:app` pictures re-recorded and compared: only the fade behind the bar changed.
- **On the phones,** filmed: start animation on both, beside today's app; on the A01 the toast in and out, taps on far tabs, a flick between tabs.
- **Reduce motion** (a short fade, nothing slides) and **2× text** on the A01's Settings tab; both put back afterwards.
- **Tab speed on the A01,** ten taps: 0 of 490 frames late (before the repairs 2 to 3%); today's app 2 of 293.
- **Not run:** anything outside `frontends/android/`, because nothing there changed.
- **Not proven:** the sheet and the week slider on a phone (no screen uses them yet, only tests do); TalkBack on a phone; a sheet with the keyboard open; tab speed on the A15.

## 5. Owner actions

Commit and merge with the commands in the report. Then Stage B, BUILD chat 2, with Claude Sonnet.

## 6. Scope

Only `frontends/android/` and documents. Server, website, Flutter app and pipeline: unchanged.

**What the next push does** (`.github/workflows/ci.yml`): the pipeline already has a *Kotlin app checks* job. Every push to `main` deploys, with no exception for Kotlin or documents, and a red Kotlin job doesn't stop it. `main` also holds earlier unpushed commits, among them the server change "never change past days when shortening a schedule" (`a62add5`) and changes to `ci.yml`.

## 7. Follow-up

- **Chat 2:** `SheetSceneStrategy` must pass on `canClose` and `onCloseBlocked` for the editors, with a keyboard test (noted in `stage-b.md`, B4).
- **Small, left as it is:** on the A01 the strip behind Android's own buttons is `#F4F4F5`, in today's app `#FEFEFE`.
- **Possible, not done:** let pushes that only touch Kotlin or documents skip the deploy. It changes the pipeline, so it is the owner's choice.

## 8. Files changed

- **`:app`:** `shell/{HomeShell,HpBottomBar,HomeTab}.kt`, new `shell/{ShellController,TabIcon}.kt`, `launch/HpLaunchIntro.kt`, `navigation/AppNavKeys.kt`, `res/values/themes.xml`; tests `ShellTest`, `LaunchTest`, new `ShellSwipeTest`, `SheetSceneTest`; six screenshots.
- **`:core:designsystem`:** `controls/{HpSheet,HpSlidePager,HpSlideGestures,HpToastHost}.kt`, new `controls/SlidePagerHolder.kt`, `motion/HpMotion.kt`; tests `HpSheetTest`, `HpSlidePagerTest`, new `HpToastTest`.
- `config/test-counts.properties`, `frontends/android/AGENTS.md`.
- **Documents:** root `AGENTS.md`, `docs/plans/kotlin-android-rebuild/{README,01-charter-and-parity,stage-b}.md`, `docs/trackers/decisions-ui-and-product.md`, chat 1's log, this log.
