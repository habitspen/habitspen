# Kotlin Stage F, chat 2: the release build, the clean start, the pipeline

## Branch, date and status

`feat/kotlin-f2-release` · 26 Dec 2026 · laptopB, A01 · **F4, F5 and F6 built. Not committed.** *Kapp* is the Kotlin app (`frontends/android`, 5.0.0), *Fapp* the Flutter app (`frontends/mobile`, 4.1.0 on the A01). Fapp was only read.

## Owner decisions

None new. Question 1 of [stage-f.md §6](../../../plans/kotlin-android-rebuild/stage-f.md#6-what-the-owner-decides) (may CHECK + FIX replace Fapp once on both phones?) is needed before CHECK + FIX.

## What the app does now

- **One command makes the file for Google Play**, one more looks into it: name, version, chip types, sounds, icon, nothing left over from tests, size.
- **Installed over Fapp, Kapp first clears what Fapp kept on the phone,** once. As soon as Kapp has habits of its own, it never clears anything again.
- **A log-in, sign-up, new access key or import no longer fails because the server had closed a quiet connection.** Found on the way, see F4.
- **On GitHub** Kapp has three jobs, and a red one stops a deploy.

## What was checked

### F4 The release build

- `:app:bundleRelease :app:assembleRelease "-Phabitspen.unsignedRelease=true"`: green in 4 min 33 s on the final code (9 min 27 s from nothing). `python tool\check_release.py --unsigned`: *Nothing found that doesn't belong there.* `.aab` 10,747,772 bytes, `.apk` 8,161,983.
- **Size:** 4.2 MB to download on each chip type (`config/size-budget.properties`). Fapp's by the same rule: 11.1 MB.
- `tool/test_check_release.py`: 29 tests, on Windows and in an Ubuntu container.
- **The shrunk `preview` walked on the A01:** five tabs, both editors, a backup (14 habits, 4 Routines, 3,906 check-ins, 303 journal entries), CSV export, log-in and sync, the account pages, an access key, an import into the account, licences. No crash. The log-in ran against a throwaway server on this PC, with a one-time build that allowed plain http; that door is out of the source again.
- **Found by that log-in, repaired:** *Can't reach the server* although it was there. A server that closes quiet connections after 5 s (uvicorn's own setting, so self-hosted ones) broke the first request after a pause, and OkHttp doesn't repeat a request that may arrive only once. Such a request now gets a new connection (`ApiCalls`). `ClosedConnectionTest` failed before. The live site keeps connections for 30 s and is less likely to show it.
- The phone script refuses `-BuildType release` without `-ReplaceFapp`; tried again with the final version. Nothing was built or installed.

### F5 The clean start

On the A01 with the debug build and a file `files/habits.db` like Fapp's:

| Tried | Happened |
|---|---|
| the old file beside Kapp's own database, app started | nothing cleared: habit, sign-in and 7 alarms still there |
| the old file and no database of Kapp's, app started | cleared 2.5 s later; no files, no alarms; the next start shows Welcome and clears nothing |
| the same, by an update, app not opened | cleared 2 s after the update |
| the same, by an alarm | cleared 2 s after it; nothing rang |

`OldAppCleanupTest`: 7 tests.

### F6 Pipeline and papers

- `actionlint` clean for both workflows. `scripts/test_live_sync.py --kotlin`, the pipeline's own command: **16 of 16**, 1 min 39 s.
- `checkParityRows`: *104 rows, 1 without a test of their own* (SH-14, with its reason in `config/parity-without-test.properties`). Row numbers in the comments of 36 test files were added or corrected.

### `check`

```text
BUILD SUCCESSFUL in 1m 41s
1005 actionable tasks: 51 executed, 954 up-to-date
```

The full run before it took 15 min 46 s and was red only in `:app`, from this chat's own new test; that was repaired. Tests: `:app` 91 → 99, `:core:network` 24 → 25, `build-logic` 21 → 30.

### By hand on the A01, final shrunk `preview`

| What | Result |
|---|---|
| Sheet dragged a little and let go; flicked down | springs back; closes |
| Sheet closed with Back half-way in | turns round and leaves |
| Sheet with the keyboard open | Back closes the keyboard first; a flick closes both |
| Swipe let go before the middle, flicked back, over a tab with two sides, tap on a far tab | each ends on the right page |
| Back with a sheet, a menu, nothing open | closes the sheet, closes the menu, leaves the app |
| Archive, then Undo | the toast comes over the closing sheet; the habit is back in its old place |
| Last row above the tab bar | reached with three buttons and with gestures |
| *Remove animations*; Reduce motion | everything appears at once, nothing half-drawn |
| Ended by Android, opened again | opens in 0.8 s with its data |

**Seen once, not repaired:** see *For the other laptop*.

### Not run

- Anything on the A15 (laptopA). Clearing there while notifications are refused: Android 12 on the A01 has no such permission.
- Kapp over the real Fapp: only in CHECK + FIX, after the owner's yes.
- A **signed** release: the upload key isn't on laptopB.
- Backend, web, Fapp and deploy tests: nothing of theirs changed.
- Screenshots next to Fapp's: Stage F's chat 1 compares every screen.

### Not proven

- The new GitHub jobs themselves and how long they take, until the first push.

## Owner actions

1. The commands from the report, then `git push origin main`. **This push deploys**: `.github/workflows/ci.yml` counts as a server path. The server's code is the same.
2. Before CHECK + FIX: answer question 1 of [stage-f.md §6](../../../plans/kotlin-android-rebuild/stage-f.md#6-what-the-owner-decides).

## Scope

Nothing in `backend/`, `frontends/browser/`, `frontends/mobile/`, `shared/` or `deploy/`. Outside the Kotlin folder: two workflows, `scripts/test_live_sync.py`, root `AGENTS.md`, `docs/`.

## Follow-up

- **Importing a large backup into an account is slow on the server.** The A01's file (3,906 check-ins, 303 journal entries) took 31 s to merge into an empty account and 89 s to replace a full one on this PC, measured with a profiler. The server asks the database about five questions per check-in, and *Replace all* goes over everything twice (`backend/app/services/importer.py`, `store.apply_entry`). Kapp waits 60 s, and so does nginx; then the app says it isn't sure and asks to check first, and the data arrived every time. The same server code serves Fapp and the website. How fast the live server is wasn't measured. Not part of Kapp.
- **CHECK + FIX:** the clean start with notifications refused on the A15, and over the real Fapp on both phones.

## For the other laptop

- **`:app`, `MainActivity`:** with a dark phone and a light theme in the app, changing Android's navigation style while the app is open leaves the clock and icons at the top white on white, until the app is started again. Android builds the window anew then, and the bars lose the app's colours. Turning the phone, text size, dark mode, Back and being ended by Android don't do it.
- **Comments only** (parity rows) changed in tests of `:app`, `:core:designsystem`, `:core:ui`, `:feature:auth`, `:feature:tiles`, `:feature:today`. `RoutineSoundStopsTest.kt` also had one broken byte.
- **New in `:app`:** `OldAppCleanup`, and its call at the start of `HabitsApplication`. A test that starts the real `HabitsApplication` must hand it a phone that isn't debuggable.
- **A new test of a parity row** names the row in its comment, or `checkParityRows` is red.

## Files changed

- **Release:** `app/build.gradle.kts`, `gradle.properties`, `HabitspenAndroidApplicationPlugin.kt`, `VersionCode.kt` and its test, `MergedManifestTest.kt`, `tool/check_release.py`, `tool/test_check_release.py`, `tool/install_phone_build.ps1`, `config/size-budget.properties`
- **Connection:** `ApiCalls.kt`, `ClosedConnectionTest.kt`
- **Clean start:** `OldAppCleanup.kt`, `HabitsApplication.kt`, `OldAppCleanupTest.kt`
- **Pipeline:** `.github/workflows/ci.yml`, `release-android.yml`, `scripts/test_live_sync.py`, `ParityRowsCheck.kt` and its test, `HabitspenRootPlugin.kt`, `config/parity-without-test.properties`, `config/test-counts.properties`, 36 test files (comments)
- **Papers:** root and Kotlin `AGENTS.md`, `docs/architecture/testing.md`, `docs/product/play-store-release.md`, `play-closed-test.md`, `play-store-listing.md`, and in the plan's folder `README.md`, `stage-f-release.md`, `after-the-first-version.md`

***Next:*** Stage F, BUILD chat 3 on laptopB, once chats 1 and 2 are both in `main`.
