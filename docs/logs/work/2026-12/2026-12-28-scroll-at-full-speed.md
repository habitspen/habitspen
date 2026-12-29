# Scrolling at the screen's full speed (Kapp `5.0.1`)

## Branch, date and status

`perf/scroll-at-full-speed` (from `main` at `5f62e8f`) · 28 Dec 2026 · laptopA · **Done, merged by the owner.** The Galaxy A15 was measured on 29 Dec 2026 (branch `docs/scroll-measured-on-a15`, only this log). Part 2 of the plan whose part 1 is [the Flutter app's end](2026-12-28-retire-flutter-app.md). Made in a separate folder (a git worktree), because another agent worked in the main one.

## Owner decisions

`K26`: fast only while scrolling, everything else at 60 Hz, weak phones notice by themselves, no switch in Settings. `SH-14` and choice C3 of the Kotlin plan are marked as changed.

## What the app does now

- **While a page scrolls** the screen runs at its full speed: 90 pictures a second on a Pixel 7, up to 120 on phones that have it. It speeds up as soon as the finger moves up or down, and goes back to 60 one second after the last movement. A tap or a swipe to the side leaves it at 60.
- **A phone that can't keep up** goes one step slower (120, 90, 60). The app measures its own scrolling: after five scrolls to warm up, three in a row with more than 15 % late pictures. It remembers this on the phone for two weeks or until the next version, then tries again.
- **A 60 Hz phone** behaves as before.
- **The cause of the choppiness** was the app's own wish for steady 60 Hz (`SteadyRefreshRate`, taken over from Fapp). The drawing was never too slow: at 60 Hz the app itself was late for 0 to 1 % of the pictures.
- **The start-up profile** is recorded with ten habits and real flings on every tab. Before, one habit was all there was, and hardly a page scrolled.
- **`scripts/test_live_sync.py --app-at <commit>`** runs an older Kapp against today's server.

## What was checked

Late pictures (more than one and a half times the time a picture may take) while flinging, 60 habits, or 5,000 entries for the Journal. The goal was under 5 %.

| Screen | Pixel 7 before, 60 Hz | Pixel 7 now, 90 Hz | A15 now, 90 Hz | A01, 60 Hz |
|---|---|---|---|---|
| Today | 3.2 % | 3.0 % (Liquid Glass 4.3 %) | 2.6 % (Glass 2.6 %) | 3.5 % |
| Tiles | 3.2 % | 3.2 % (Glass 3.0 %) | 2.7 % (Glass 2.8 %) | 2.6 % |
| Stats | 1.1 % | 1.3 % (Glass 1.5 %) | 1.5 % (Glass 1.7 %) | 1.9 % |
| Journal | not measured | 3.7 % in Dark (Glass 3.2 %) | Glass 2.2 % | not measured |
| Settings | fits on the screen | fits on the screen | 0.2 % (Glass 0.2 %) | 0 % |

The share stays the same, but at half as many pictures again each second.

| What | Result |
|---|---|
| Speed asked of the phone (Pixel 7) | 60 at rest, 90 while scrolling, 60 again afterwards; a tap and a sideways swipe stay at 60. The change costs one late picture at the very start |
| Right after an installation, nothing compiled yet | Pixel 7: Today 5.0 %, Tiles 3.2 %, Stats 2.1 %. A15: Today 4.1 %, Tiles 2.3 %, Stats 1.6 %, Settings 0.5 % |
| The A15 (29 Dec 2026, build of `main` at `5b571a5`) | 60 at rest, 90 while scrolling, 60 again; it never stepped down and nothing crashed. The change costs one or two late pictures at the start. Not measured there: `5.0.0`, for a before and after |
| A phone that can't keep up: a throwaway build that was slowed by 12 ms a picture | went to 60 after exactly 5 + 3 scrolls; the normal build put over it remembered that; `5.0.1` over `5.0.0` began again at 90 |
| A capable phone with 24 busy programs beside the app | stays at 90: no false alarm |
| Kapp: `gradlew check` | passes |
| Kapp now against a real server (`test_live_sync.py`); workflow and shell check | 17 of 17; fine |
| Together with the pipeline repair that reached `main` meanwhile (`314ce62`): `gradlew check`, workflow and shell check | passes; merges without a conflict |
| Unsigned release build, `check_release.py`, the tools' tests | nothing in it that doesn't belong there, within the size budget; 55 of 55 |
| Released `5.0.0` against today's server (`--app-at 9482218`) | 17 of 17 on this PC; twenty times in a row, 17 of 17 each, on a computer like GitHub's |
| New start-up profile | recorded on the Pixel 7, five rounds, both builds. **No measurable gain** in scrolling there |

**Not run:** the full `measure_speed.py` (a shorter measurement of the scrolls alone was used); server and website tests, because nothing there changed.

**Not proven:**

- **A real 120 Hz phone.** There is none here.
- The changed `ci.yml` on GitHub itself.

## Owner actions

1. Run the report's block. The next push deploys the server, because `ci.yml` changed.
2. Build and upload `5.0.1` ([the release guide](../../../product/play-store-release.md#each-google-play-upload), with its release notes).

## Scope

The Android app, one step in the pipeline and its two scripts. The server, the website and the database are unchanged.

## Follow-up

- `install_phone_build.ps1` still has `-ReplaceFapp` and `-PutFappBack`, and `measure_speed.py` still compares with Fapp and has no places for the Pixel 7. Harmless.
- When `5.0.1` is out, its commit gets a line in the job `android-sync`.

## Files changed

- **App:** `app/.../scroll/` (`ScrollRefreshRate`, `ScreenSpeeds`, `ScrollWatch`, `ScrollJudge`, `ScrollLimit`) and its test; `MainActivity.kt`, `AppViewModel.kt`; `SteadyRefreshRate.kt` removed; `DeviceSettings.kt`, `StoreState.kt`, `MetaKey.kt` and their tests (the remembered speed); `gradle.properties` (`5.0.1`); `config/parity-without-test.properties` (SH-14 has tests now)
- **Start-up profile:** `benchmark/` (`Walk.kt`, `StartUpProfile.kt`), `app/src/main/generated/baselineProfiles/`
- **Pipeline and scripts:** `.github/workflows/ci.yml` (job `android-sync`), `scripts/test_live_sync.py` (`--app-at`), `scripts/test_like_github.py` (`--commit`)
- **Documents:** `frontends/android/AGENTS.md`, `docs/architecture/testing.md`, `docs/product/play-store-release.md`, `docs/product/app-overview-for-agents.md`, the Kotlin plan (`01-charter-and-parity.md`, `stage-b.md`, `after-the-first-version.md`), the decisions tracker, this log
